package org.teslasoft.assistant.tts.api

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.*
import org.teslasoft.assistant.preferences.ModelEndpointStateGenerationStore
import org.teslasoft.assistant.preferences.tts.SavedTtsSourcesPreferences
import java.io.File

/** A separate instance per consumer. Stop invalidates HTTP, prepared callbacks and playback. */
class TtsPlayback(
    context: Context,
    private val resolver: TtsSourceResolver = TtsAndroidServices.resolver(context),
    private val transport: TtsSpeechTransport = TtsSpeechTransport(),
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val newPlayer: () -> MediaPlayer = { MediaPlayer() }
) {
    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + dispatcher)
    private val gate = TtsRequestGate()
    private var job: Job? = null
    private val epoch = java.util.concurrent.atomic.AtomicLong()
    private var player: MediaPlayer? = null
    private var audioFile: File? = null
    private var stateChanged: (MediaPlayer?) -> Unit = {}
    private val main = Handler(Looper.getMainLooper())
    private val profilePrefs = app.getSharedPreferences("api_endpoint", Context.MODE_PRIVATE)
    @Volatile private var activeSourceId: String? = null
    @Volatile private var activeEndpointId: String? = null
    private var invalidatedCallback: () -> Unit = {}
    private val profileListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        val endpointId = activeEndpointId
        if (endpointId != null && key != null &&
            (key == ModelEndpointStateGenerationStore.ACTIVE_GENERATION_KEY ||
                key in speechProfileKeys.map { endpointId + it })
        ) invalidate()
    }
    private val removeSourceObserver = SavedTtsSourcesPreferences.observeChanges { changed ->
        if (activeSourceId in changed) invalidate()
    }

    init { profilePrefs.registerOnSharedPreferenceChangeListener(profileListener) }

    private fun invalidate() {
        // Cancel synchronously, even if the UI cleanup is queued behind a prepared callback.
        val invalidated = epoch.get()
        gate.cancel()
        main.post { if (epoch.get() == invalidated) { stop(); invalidatedCallback() } }
    }

    fun play(sourceId: String, voiceId: String, text: String, operation: TtsOperation,
        stillCurrent: () -> Boolean = { true },
        onPlayer: (MediaPlayer?) -> Unit = {},
        onStart: () -> Unit = {}, onDone: () -> Unit = {},
        onFailure: (TtsFailure) -> Unit,
        onPlaybackError: (Int, Int) -> Unit = { _, _ -> }, onInvalidated: () -> Unit = {},
        /** Runs on a background thread once per synthesis the service charged for, as soon
         *  as valid audio arrives: before playback, and even if Stop or a player error follows. */
        onSynthesized: (TtsBilledSynthesis) -> Unit = {},
        /** The reply this speech reads: its preserved audio is reused when it is still the
         *  same speech, and a new synthesis becomes the preserved audio (PreservedVoiceAudio). */
        preserveFor: PreservedVoiceAudio.Owner? = null,
        /** Play only preserved audio, from where it stopped; when there is none that matches,
         *  [onUnavailable] runs and nothing is synthesized or charged. */
        onlyPreserved: Boolean = false,
        onUnavailable: () -> Unit = {}) {
        stop()
        val audioGeneration = PreservedVoiceAudio.generation()
        stateChanged = onPlayer
        invalidatedCallback = onInvalidated
        activeSourceId = sourceId
        val token = gate.begin()
        job = scope.launch {
            var target = TtsTarget("", sourceId = sourceId, voiceId = voiceId)
            var endpointName = ""
            var staged: File? = null
            var keptFile: File? = null
            var playingRecord: PreservedVoiceAudio.Record? = null
            var startAtMs = 0
            var preparing = false
            try {
                // Keep ownership in this coroutine until Main accepts the file. Cancellation
                // between dispatchers must not orphan it or let a late response start playback.
                withContext(ioDispatcher) {
                    val source = resolver.saved(sourceId, voiceId).getOrThrow()
                    target = source.target
                    activeEndpointId = source.endpoint.id
                    endpointName = source.endpoint.label
                    val speech = PreservedVoiceAudio.speechFingerprint(source)
                    val reusable = preserveFor?.let { PreservedVoiceAudio.playbackCopy(app, it, text, speech, onlyPreserved, audioGeneration) }
                    if (reusable != null) {
                        // The same speech is already on the device: no new synthesis or charge.
                        keptFile = reusable.second
                        staged = reusable.second
                        playingRecord = reusable.first
                        if (onlyPreserved) startAtMs = reusable.first.positionMs
                    } else if (onlyPreserved) {
                        throw PreservedAudioUnavailable()
                    } else {
                        val audio = transport.synthesize(source, text, token, operation, onBilled = { billed ->
                            // Accounting can never break speech.
                            runCatching { onSynthesized(TtsBilledSynthesis(source, text, operation, billed)) }
                        })
                        token.check()
                        val latest = resolver.saved(sourceId, voiceId).getOrThrow()
                        if (latest.target != source.target || !latest.endpoint.sameConfiguration(source.endpoint))
                            throw CancellationException()
                        val kept = preserveFor?.let {
                            PreservedVoiceAudio.keep(app, it, text, speech, audio.extension, audio.bytes, audioGeneration)
                        }
                        val snapshot = if (kept != null) preserveFor?.let {
                            PreservedVoiceAudio.playbackCopy(app, it, text, speech, resume = false, expectedGeneration = audioGeneration)
                        } else null
                        keptFile = snapshot?.second
                        staged = snapshot?.second
                        playingRecord = snapshot?.first
                        if (keptFile == null) {
                            staged = File.createTempFile("tts-audio-", audio.extension, app.cacheDir)
                            staged!!.writeBytes(audio.bytes)
                        }
                    }
                }
                token.deliver {
                    if (!stillCurrent()) return@deliver
                    preparing = true
                    // Playback owns a temporary copy; the latest paid source stays preserved.
                    audioFile = staged
                    staged = null
                    preservedPlaying = playingRecord
                    val next = newPlayer()
                    player = next
                    stateChanged(next)
                    next.setDataSource((keptFile ?: audioFile!!).absolutePath)
                    next.setOnPreparedListener { ready ->
                        token.deliver {
                            if (!stillCurrent()) { stop(); return@deliver }
                            try {
                                if (startAtMs > 0 && startAtMs < ready.duration) ready.seekTo(startAtMs)
                                ready.start(); onStart(); trackPosition()
                            }
                            catch (_: Exception) {
                                gate.cancel()
                                releaseAudio()
                                onFailure(TtsFailure(operation, target, endpointName, TtsFailureKind.PLAYBACK))
                            }
                        }
                    }
                    next.setOnCompletionListener {
                        token.deliver { gate.cancel(); releaseAudio(); if (stillCurrent()) onDone() }
                    }
                    next.setOnErrorListener { _, what, extra ->
                        token.deliver {
                            gate.cancel()
                            releaseAudio()
                            if (stillCurrent()) {
                                onPlaybackError(what, extra)
                                onFailure(TtsFailure(operation, target, endpointName, TtsFailureKind.PLAYBACK))
                            }
                        }
                        true
                    }
                    next.prepareAsync()
                }
            } catch (_: CancellationException) {
                // Stop and changed targets are not failures or implicit retries.
            } catch (_: PreservedAudioUnavailable) {
                token.deliver { gate.cancel(); releaseAudio(); if (stillCurrent()) onUnavailable() }
            } catch (error: Exception) {
                val failure = (error as? TtsException)?.failure?.copy(operation = operation)
                    ?: TtsFailure(operation, target, endpointName,
                        if (preparing) TtsFailureKind.PLAYBACK else TtsFailureKind.UNKNOWN)
                TtsAndroidServices.recordProviderFailure(app, failure)
                token.deliver { gate.cancel(); releaseAudio(); if (stillCurrent()) onFailure(failure) }
            } finally { staged?.delete() }
        }
    }

    fun stop() {
        epoch.incrementAndGet()
        gate.cancel()
        job?.cancel(); job = null
        activeSourceId = null; activeEndpointId = null
        releaseAudio()
    }

    /** No preserved audio matches the speech asked for (see [play]'s onlyPreserved). */
    private class PreservedAudioUnavailable : Exception()

    /** The preserved audio being played and its reply, so how far it got is saved. */
    private var preservedPlaying: PreservedVoiceAudio.Record? = null

    /** Saves how far preserved audio has played, about every second, while it plays. */
    private fun trackPosition() {
        val record = preservedPlaying ?: return
        val current = player ?: return
        val poll = object : Runnable {
            override fun run() {
                if (player !== current || preservedPlaying != record) return
                val position = runCatching { if (current.isPlaying) current.currentPosition else -1 }.getOrDefault(-1)
                if (position >= 0) scope.launch(ioDispatcher) {
                    runCatching { PreservedVoiceAudio.savePosition(app, record.owner, position, record.audioId, record.playbackId) }
                }
                main.postDelayed(this, POSITION_SAVE_MS)
            }
        }
        main.postDelayed(poll, POSITION_SAVE_MS)
    }

    private fun releaseAudio() {
        preservedPlaying = null
        player?.let {
            runCatching {
                it.setOnPreparedListener(null); it.setOnCompletionListener(null); it.setOnErrorListener(null)
            }
            runCatching { it.release() }
        }
        player = null
        audioFile?.delete(); audioFile = null
        stateChanged(null)
    }

    private companion object {
        const val POSITION_SAVE_MS = 1_000L
        val speechProfileKeys = setOf("_label", "_host", "_api_key", "_speech_endpoint", "_auth_type",
            "_timeout", "_response_timeout", "_provider_discovery_path", "_identity")
    }

    fun shutdown() {
        stop()
        removeSourceObserver()
        profilePrefs.unregisterOnSharedPreferenceChangeListener(profileListener)
        scope.cancel()
        main.removeCallbacksAndMessages(null)
    }
}
