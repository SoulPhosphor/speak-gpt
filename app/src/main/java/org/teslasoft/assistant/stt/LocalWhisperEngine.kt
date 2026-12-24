/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.stt

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import org.teslasoft.assistant.conversation.voice.VoiceMemoryReadings
import org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.service.HandsFreeService
import org.teslasoft.assistant.util.MemoryDiagnostics
import org.teslasoft.assistant.util.ResourceDiagnostics

/**
 * Owns the audio-capture + whisper.cpp transcription path for "on-device
 * Whisper". Process-wide singleton because the loaded model context costs
 * ~150 MB (base.en) to ~1 GB (large-v3-turbo) of native RAM — we don't
 * want to reload it on every mic tap.
 *
 * Lifecycle:
 *   - [startRecording] opens AudioRecord at 16 kHz mono PCM-16, kicks off
 *     a coroutine that appends samples to an in-memory buffer.
 *   - [stopAndTranscribe] stops capture, ensures the context for the
 *     active model is loaded (lazy / swap-on-change), then runs
 *     whisper_full and returns the joined transcript.
 *   - [cancel] discards an in-flight recording without transcribing.
 *   - [release] frees the native context. Call from Activity.onDestroy
 *     of the last UI surface that may use STT, or just leave it for
 *     process death — it's not a resource leak that grows over time.
 */
class LocalWhisperEngine private constructor() {

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val TAG = "LocalWhisperEngine"

        // Energy-based voice-activity-detection tuning lives in VadTuning
        // (user-editable in advanced voice settings); the engine only carries
        // it through to the detector and the diagnostics log lines.

        // On-device Whisper output filter. Whisper emits non-speech annotations
        // for ambient sound — "[Music]", "(applause)", "[wind blowing]",
        // "[coughs]", and ♪ glyphs for music — which the user (a) didn't say
        // and (b) doesn't want sent as a chat message. Strip them by default,
        // but keep expressive vocal sounds that carry intent: laughter,
        // sighs, gasps, sobs/crying. Cloud Whisper output is not touched.
        private val NON_SPEECH_TOKEN = Regex("""[\[(]([^\])]+)[\])]""")
        private val MUSIC_GLYPHS = Regex("[♪♫♬♩]")
        private val EXPRESSIVE_KEYWORDS = listOf(
            "laugh", "chuckl", "gigg", "sigh", "gasp", "sob", "cry"
        )

        private fun filterNonSpeechMarkers(text: String): String {
            val withoutGlyphs = text.replace(MUSIC_GLYPHS, "")
            val filtered = NON_SPEECH_TOKEN.replace(withoutGlyphs) { m ->
                val inner = m.groupValues[1].lowercase()
                if (EXPRESSIVE_KEYWORDS.any { inner.contains(it) }) m.value else ""
            }
            return filtered.replace(Regex("\\s+"), " ").trim()
        }

        // A read() that returns 0 doesn't block, so a stream that only ever
        // returns 0 used to busy-spin this loop forever with the UI stuck on
        // "Listening". Bounded (with a short delay per empty read) so a dead
        // stream becomes an explicit READ_FAILED instead of a silent spin.
        private const val EMPTY_READ_LIMIT = 400
        private const val EMPTY_READ_DELAY_MS = 5L

        // Digital dead air: a frame whose peak never leaves ±4 (of 32767)
        // carried nothing at all. A live microphone in even a silent room has
        // a noise floor well above this — the only way to get frames this flat
        // is an input link that isn't delivering, which in practice is the
        // Bluetooth SCO mic during its warm-up/handover after a mid-capture
        // route switch. Those frames must not count as the user "being silent"
        // (they kept talking; the link just wasn't live — owner cut-off report,
        // July 10 2026: 11 of 27 health frames near-zero, end-of-turn fired
        // mid-sentence). Capped so a genuinely dead mic still times out
        // instead of listening forever.
        private const val DEAD_AIR_PEAK = 4
        private const val DEAD_AIR_SKIP_CAP_MS = 10_000L

        private fun rmsOfShort(buf: ShortArray, len: Int): Double {
            if (len <= 0) return 0.0
            var sum = 0.0
            for (i in 0 until len) { val s = buf[i].toDouble(); sum += s * s }
            return kotlin.math.sqrt(sum / len)
        }

        // Persistent Event-log line from inside the engine, ungated by the
        // diagnostics toggles — used only for the bounded watchdog / abnormal-
        // exit events (at most a couple per session), never per-frame data.
        // Lives here (not in ChatActivity) so a trace is written even when the
        // UI that armed the mic is already gone.
        private fun logAlways(context: Context?, message: String) {
            Log.w(TAG, message)
            if (context == null) return
            try {
                Logger.log(context, "event", "WhisperCapture", "warning", message)
            } catch (_: Throwable) { /* diagnostics must never break capture */ }
        }

        @Volatile private var instance: LocalWhisperEngine? = null

        private val idleTimer = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "whisper-idle-release").apply { isDaemon = true }
        }

        /** Frees the model after 5 idle minutes outside Hands-Free (Owner, Part A). */
        val idleRelease = WhisperIdleRelease(WhisperIdleRelease.IDLE_MILLIS,
            schedule = { delay, task ->
                val future = idleTimer.schedule(task, delay, java.util.concurrent.TimeUnit.MILLISECONDS)
                ({ future.cancel(false); Unit })
            },
            release = { instance?.releaseIdle() })

        init {
            WhisperActivity.shared.onChange { idleRelease.whisperActiveChanged(WhisperActivity.shared.whisperActive) }
        }

        fun get(): LocalWhisperEngine {
            instance?.let { return it }
            return synchronized(this) {
                instance ?: LocalWhisperEngine().also { instance = it }
            }
        }
    }

    // The loaded model context and its locks. Loading, switching and
    // releasing are serialized so a warm-up preload and a real transcribe
    // can't both load the same model and leak a handle, or double-free on a
    // swap. whisper_full is serialized too: a whisper_context is NOT
    // thread-safe, and running two transcriptions on the same loaded model
    // at once corrupts native memory and crashes the process with no Java
    // exception (the app just vanishes back to the previous app). The UI's
    // "cancel" only stops the coroutine awaiting the result — the native
    // call keeps running — so without this a user who gives up and
    // re-records would kick off a second concurrent whisper_full. A context
    // is only ever freed while no transcription is using it.
    private val memoryWork = WhisperMemoryWork()

    internal fun memoryFields(): String = memoryWork.fields(
        SystemClock.elapsedRealtime(), isCapturing, activeCapture?.audio?.count ?: 0, WhisperActivity.shared.searchModelHold
    )

    private val modelContext = WhisperModelContext(object : WhisperModelContext.NativeOps {
        override fun libraryReady(): Boolean = LocalWhisperNative.ensureLoaded()

        override fun init(modelId: String, path: String): Long {
            val startedAt = SystemClock.elapsedRealtime()
            val handle = try {
                memoryWork.loading(modelId)
                LocalWhisperNative.initContextNative(path)
            } catch (t: Throwable) {
                Log.w(TAG, "initContextNative threw", t)
                0L
            } finally {
                memoryWork.loading(null)
            }
            if (handle == 0L) {
                Log.w(TAG, "initContextNative returned 0 for $path")
                return 0L
            }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            Log.i(TAG, "Loaded whisper model $modelId in ${elapsed}ms")
            return handle
        }

        override fun free(handle: Long) = LocalWhisperNative.releaseContextNative(handle)
        override fun signalAbort() = LocalWhisperNative.signalAbort()
        override fun clearAbort() = LocalWhisperNative.clearAbort()
    })

    // Runs a requested release off the caller's thread: freeing has to wait
    // for a running transcription to stop, which must not block the UI.
    private val releaseScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private data class WindowOptions(
        val model: String, val beam: Boolean, val size: Int, val temperature: Float,
        val blank: Boolean, val single: Boolean, val previous: Boolean,
        val punctuationGuidance: Boolean, val prompt: String
    )

    private fun windowOptions(p: Preferences) = WindowOptions(
        p.getActiveLocalWhisperModel(), p.getWhisperDecoder() != "greedy", p.getWhisperBeamSize(),
        p.getWhisperTemperature(), p.getWhisperSuppressBlank(), p.getWhisperSingleSegment(),
        p.getWhisperUsePrevContext(), p.getWhisperPunctuationGuidance(), p.getWhisperInitialPrompt()
    )

    private inner class EarlyDecode(val capture: ActiveCapture, val app: Context) {
        val windows = SpeechWindows { capture.stopping }
        var pressureRetries = 0
        var backupObserved = org.teslasoft.assistant.preferences.backup.AutoBackupController.isRunning()
        val ready = Channel<Unit>(Channel.CONFLATED)
        var nextSignal = SpeechWindows.WINDOW
        var options: WindowOptions? = null
        @Volatile var attempted = 0
        var nativeMs = 0L
        var waitMs = 0L
        var maxPendingMs = 0L
        var failedStart = 0
        var minFree = Long.MAX_VALUE
        var thermal = "none"
        var stateMs = 0L
        var slowestMs = 0L
        var slowestStart = 0
        @Volatile var atStop = 0
        @Volatile var completed = 0
        val job = releaseScope.launch {
            for (signal in ready) {
                if (capture.stopping || capture.closed.isClaimed()) break
                if (capture.audio.count - windows.nextStart < SpeechWindows.WINDOW) continue
                runWindows(false)
                if (windows.failure != null) break
            }
        }

        fun abort(reason: String) {
            job.cancel()
            if (attempted == 0) return
            LocalWhisperNative.signalAbort()
            // Wait off the capture thread so a last result cannot race the summary.
            job.invokeOnCompletion {
                releaseScope.launch {
                    try {
                        if (Preferences.getPreferences(app, "").getWhisperPerfLogging()) {
                            Logger.logAsync(app, "whisper_perf", "WhisperPerf", "info",
                                "turn=${capture.turn} outcome=$reason windows=${windows.windows}/$attempted " +
                                    "windowNative=${nativeMs}ms rangeStart=${failedStart / 16}ms")
                        }
                    } catch (_: Exception) { /* diagnostics only */ }
                }
            }
        }

        fun offer() {
            if (capture.audio.count >= nextSignal) {
                nextSignal = capture.audio.count + SAMPLE_RATE / 4
                ready.trySend(Unit)
            }
        }

        suspend fun runWindows(final: Boolean): String? {
            try {
                val prefs = Preferences.getPreferences(app, "")
                val config = windowOptions(prefs)
                if (options == null) options = config
                if (config != options || config.previous || config.single) {
                    windows.abandon(if (config != options) "settings-changed" else "context-or-single")
                    return null
                }
                backupObserved = backupObserved || org.teslasoft.assistant.preferences.backup.AutoBackupController.isRunning()
                val backlog = capture.audio.count - windows.through
                maxPendingMs = maxOf(maxPendingMs, backlog / 16L)
                if (!final && capture.stopping) return null
                val result = windows.process(capture.audio, final) { pcm, start ->
                    completed = windows.through
                    failedStart = start
                    val model = config.model
                    thermal = MemoryDiagnostics.thermalStatus(app)
                    if (thermal in setOf("severe", "critical", "emergency", "shutdown")) {
                        windows.abandon("thermal-$thermal")
                        return@process null
                    }
                    val since = SystemClock.elapsedRealtime()
                    suspend fun safe(): Boolean {
                        var problem = VoiceMemoryRelief.room(app, model, pcm.size, isModelLoaded(model), !final)
                        // A brief background spike must not disable the worker for
                        // the entire recording. Only the decoder waits, never capture.
                        while (!final && !capture.stopping &&
                            !windows.behind(capture.audio.count) &&
                            problem?.startsWith("low-memory") == true) {
                            pressureRetries++
                            delay(250L * pressureRetries.coerceAtMost(4))
                            if (capture.stopping) break
                            problem = VoiceMemoryRelief.room(app, model, pcm.size, isModelLoaded(model), true)
                        }
                        if (!final && (capture.stopping || problem?.startsWith("low-memory") == true)) {
                            windows.deferWindow()
                            return false
                        }
                        if (config != windowOptions(prefs)) {
                            windows.abandon("settings-changed")
                            return false
                        }
                        if (problem != null) windows.abandon(problem)
                        return problem == null
                    }
                    if (!safe()) return@process null
                    if (!isModelLoaded(model)) {
                        if (!ensureContext(app, model)) {
                            windows.abandon("model-unavailable")
                            return@process null
                        }
                        if (!safe()) return@process null
                    }
                    VoiceMemoryReadings.available(app)?.let { minFree = minOf(minFree, it.availableMb) }
                    val owner = currentCoroutineContext()
                    modelContext.withTranscription(model) { handle ->
                        owner.ensureActive()
                        if (handle == 0L) {
                            windows.abandon("missing-handle")
                            return@withTranscription null
                        }
                        val begin = SystemClock.elapsedRealtime()
                        waitMs += begin - since
                        attempted++
                        val positions = IntArray(8192)
                        val out = WhisperNativeResult.newOutArray()
                        val effectivePrompt = WhisperPromptPolicy.effectiveInitialPrompt(
                            config.prompt, config.punctuationGuidance, "en"
                        )
                        memoryWork.decoding(WhisperMemoryWork.Decode(capture.turn, pcm.size / 16L,
                            begin, ResourceDiagnostics.nativeHeapMb()))
                        val text = try {
                            LocalWhisperNative.transcribeNative(handle, pcm, SAMPLE_RATE, "en",
                                config.beam, config.size, config.temperature, config.blank,
                                false, true, effectivePrompt, out, positions)
                        } finally {
                            val elapsed = SystemClock.elapsedRealtime() - begin
                            nativeMs += elapsed
                            if (elapsed > slowestMs) {
                                slowestMs = elapsed
                                slowestStart = start
                            }
                            memoryWork.decoding(null)
                        }
                        owner.ensureActive()
                        val decoded = WhisperNativeResult.read(out, text)
                        stateMs += decoded.stateBuildMs
                        if (decoded.status != WhisperNativeResult.Status.SUCCESS) {
                            windows.abandon("native-${decoded.status}-${decoded.whisperCode}")
                            null
                        } else SpeechWindows.Piece.from(text.orEmpty(), positions, start)
                    }
                }
                completed = windows.through
                return result
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (_: OutOfMemoryError) {
                windows.abandon("low-memory-audio-copy")
                return null
            } catch (error: Exception) {
                windows.abandon("window-${error.javaClass.simpleName}")
                return null
            }
        }

        fun fields(total: Int): String {
            if (options == null && windows.failure == null) return "path=whole"
            val path = if (windows.failure == null && windows.windows > 0) "incremental" else "whole"
            return "windowPressureRetries=$pressureRetries backupObserved=$backupObserved ${windows.joinFields()} path=$path windows=${windows.windows}/$attempted pendingAtStop=${(total - atStop) / 16}ms " +
                "maxPending=${maxPendingMs}ms windowNative=${nativeMs}ms windowWait=${waitMs}ms " +
                "windowBuild=${stateMs}ms slowest=${slowestMs}ms at=${slowestStart / 16}ms " +
                "assembly=${windows.assemblyNs / 1000}us windowThermal=$thermal " +
                (if (minFree == Long.MAX_VALUE) "" else "minAvailable=${minFree}MB ") +
                (windows.failure?.let { "recovery=$it rangeStart=${failedStart / 16}ms" } ?: "")
        }
    }

    /**
     * One live recording session. Exists so that every teardown path —
     * user-initiated (stopAndTranscribe / cancel), abnormal (the capture loop
     * died), and stale-recovery (a later startRecording finds the corpse) —
     * funnels through ONE idempotent cleanup ([closeCapture]) with the
     * [closed] latch guaranteeing it runs exactly once per session, no matter
     * how many paths race. [onError] is the session's typed failure callback,
     * captured per-session (not an engine field) so a dying old loop can never
     * fire a NEWER session's callback.
     */
    private class ActiveCapture(
        val record: AudioRecord,
        val turn: Int,
        /** Application context for the ungated Event-log trace on abnormal
         *  exits — kept on the session (not the engine) so a trace is written
         *  even when the UI that armed the mic is already gone. */
        val logContext: Context?,
        val onError: ((CaptureErrorReason, String) -> Unit)?
    ) {
        val closed = OnceFlag()
        val audio = RecordingSamples()
        var releaseRouteListener: (() -> Unit)? = null
        var reader: Job? = null
        @Volatile var stopping = false
        var early: EarlyDecode? = null
        var silenceAtEndMs = 0L
    }

    @Volatile private var activeCapture: ActiveCapture? = null
    private var collection: Job? = null
    // Reported to [WhisperActivity], which holds background search-model work while Whisper records.
    @Volatile private var isCapturing: Boolean = false
        set(value) {
            field = value
            WhisperActivity.shared.recording(value)
        }

    @Volatile private var turnNumber = 0

    // Snapshot of the detector's stats taken when a no-speech timeout fires, so
    // the UI can show the user why WebRTC heard nothing. Read on the main thread.
    @Volatile private var lastVadDiagnostics: String = ""

    /** Detector stats from the most recent no-speech timeout (may be empty). */
    fun lastVadDiagnostics(): String = lastVadDiagnostics

    // Snapshot of microphone input-health stats taken when a turn ends (the
    // optional "Audio Health" diagnostic). Independent of the VAD snapshot so
    // the two can be reported together or separately. Read on the main thread.
    @Volatile private var lastAudioHealthDiagnostics: String = ""

    /** Audio-input health stats from the most recent turn end (may be empty). */
    fun lastAudioHealthDiagnostics(): String = lastAudioHealthDiagnostics

    // Application context retained only while a mic-routing override is active,
    // so we can release Bluetooth SCO when capture ends. Application context
    // ONLY — never an Activity — because the engine is a process-wide singleton
    // and would otherwise leak the chat screen.
    @Volatile private var routeAppContext: Context? = null

    // Plain-words description of the input device chosen for the most recent
    // startRecording: the requested route plus the actual active device before
    // and after the mic opened. The UI reads this after startRecording returns
    // and writes it to the event log, so the user can confirm which mic is
    // really in use (e.g. that a connected Bluetooth headset is being captured
    // from, not the built-in mic). Read on the main thread.
    @Volatile private var lastMicRouteDiagnostics: String = ""

    /** Input-device routing summary from the most recent startRecording (may be
     *  empty when no Context was supplied to choose/route the input). */
    fun lastMicRouteDiagnostics(): String = lastMicRouteDiagnostics

    private fun describeRoute(record: AudioRecord, route: MicRouteSelector.Result, applied: Boolean): String {
        val actual = runCatching { record.routedDevice }.getOrNull()
        return "requested ${route.requestedLabel} " +
            "(Bluetooth headset ${if (route.bluetoothAvailable) "connected" else "not connected"}); " +
            "communication route before selection ${route.beforeLabel}, active input ${MicRouteSelector.label(actual)}" +
            if (applied) "" else " (input preference rejected)"
    }

    /**
     * Voice-activity-detection config for hands-free capture. Recreates the
     * end-of-speech behaviour the platform SpeechRecognizer gives Google STT
     * (which whisper.cpp lacks): the capture loop owns the [silenceMs] /
     * [noSpeechMs] timers and fires [onEndOfTurn] once the user has spoken
     * and then gone quiet for the silence window, or [onNoSpeechTimeout] if
     * they never start. [method] selects which detector answers the per-frame
     * "is this speech?" question (see [VadMethods]); the timer behaviour is
     * identical across methods. Each callback fires at most once per recording.
     * [webRtcMode] is the WebRTC-only aggressiveness (libfvad 0..3); ignored by
     * the other detectors.
     */
    data class VadConfig(
        val silenceMs: Long,
        val noSpeechMs: Long,
        val method: String = VadMethods.DEFAULT,
        val webRtcMode: Int = VadMethods.WEBRTC_DEFAULT_MODE,
        val graceMs: Long = 0L,
        val logging: Boolean = false,
        /** Energy gate / threshold tuning, user-editable in advanced settings. */
        val tuning: VadTuning = VadTuning(),
        /** Detected speech must accumulate this long before the turn counts as
         *  started; 0 = first speech frame starts it (historic behaviour). */
        val minSpeechMs: Long = 0L,
        /** When true, collect per-turn microphone input-health stats (the
         *  "Audio Health" diagnostic). Independent of [logging]. */
        val audioHealth: Boolean = false
    )

    /** True iff the context for [activeModelId] is already resident in RAM. */
    fun isModelLoaded(activeModelId: String): Boolean =
        modelContext.isLoaded(activeModelId)

    /** The model resident in memory right now, or null. */
    fun loadedModelId(): String? = modelContext.current()?.modelId

    /**
     * Loads the model context into native RAM ahead of time. Safe to call
     * repeatedly and concurrently with [stopAndTranscribe]; the heavy load
     * happens once. Intended to be fired the moment recording starts so the
     * (multi-second, for the larger models) load overlaps with the user
     * speaking instead of blocking after they stop.
     */
    suspend fun preload(context: Context, activeModelId: String): Boolean =
        withContext(Dispatchers.IO) {
            isModelLoaded(activeModelId) ||
                (VoiceMemoryRelief.room(context, activeModelId, SpeechWindows.WINDOW, false, true) == null &&
                    ensureContext(context, activeModelId))
        }

    /** True iff there's a recording session in progress. */
    fun isRecording(): Boolean = isCapturing

    /**
     * Starts mic capture. Returns false if AudioRecord couldn't be
     * initialized (e.g. mic permission missing, mic in use) — or if a capture
     * is genuinely still active (it used to return true then, claiming a new
     * listening turn that didn't exist); a stale session (flag stuck, loop
     * dead) is recovered and a fresh session started. Caller must have
     * already verified RECORD_AUDIO permission.
     *
     * [onCaptureError] is the typed failure channel: if the capture loop dies
     * on its own (AudioRecord read failure, a crash inside the loop, or a
     * watchdog abort), the engine cleans everything up and reports the reason
     * here, at most once per session, on the capture (IO) thread. Engine
     * failure is never delivered as silence, a null transcript, or an empty
     * transcript.
     *
     * [context] enables Bluetooth-first input routing: when supplied, a
     * connected Bluetooth headset is selected as the capture device (else the
     * built-in mic), re-evaluated on every call so a headset connecting or
     * dropping between turns is honoured. It also lets us record which input is
     * actually live before/after the mic opens (see [lastMicRouteDiagnostics]).
     * Null keeps the legacy behaviour (whatever the OS routes by default).
     */
    @SuppressLint("MissingPermission")
    @Synchronized
    fun startRecording(
        context: Context? = null,
        vad: VadConfig? = null,
        onEndOfTurn: (() -> Unit)? = null,
        onNoSpeechTimeout: (() -> Unit)? = null,
        onCaptureError: ((CaptureErrorReason, String) -> Unit)? = null
    ): Boolean {
        val vadLog = vad?.logging == true
        val audioHealth = vad?.audioHealth == true
        if (activeCapture?.stopping == true) return false
        if (isCapturing) {
            // A previous session's flag is still set. This used to return true
            // — reporting a successful new listening turn that did not exist
            // (no new callbacks, no new capture). Recover a provably-dead
            // session; refuse a live one so the caller's failure path runs.
            val existing = activeCapture
            val loopAlive = existing != null && existing.reader?.isActive == true && !existing.closed.isClaimed()
            when (StaleCapturePolicy.decide(isCapturing, loopAlive)) {
                StaleCapturePolicy.Decision.BUSY -> {
                    Log.w(TAG, "[Turn $turnNumber] startRecording called while a capture is genuinely active — refusing")
                    return false
                }
                StaleCapturePolicy.Decision.RECOVER_STALE -> {
                    Log.w(TAG, "[Turn $turnNumber] startRecording found a stale capture (flag set, loop dead) — recovering")
                    existing?.let { closeCapture(it, keepBufferAndRouting = false) }
                    // A stuck flag with no session at all (shouldn't happen,
                    // but the whole point here is distrusting that assumption).
                    isCapturing = false
                    activeCapture = null
                }
                StaleCapturePolicy.Decision.PROCEED -> { /* flag flipped under us; carry on */ }
            }
        }
        collection?.let { it.cancel(); LocalWhisperNative.signalAbort() }
        turnNumber++
        lastVadDiagnostics = ""
        lastAudioHealthDiagnostics = ""
        lastMicRouteDiagnostics = ""
        if (vadLog) Log.i(TAG, "[Turn $turnNumber] START: silenceMs=${vad?.silenceMs} noSpeechMs=${vad?.noSpeechMs} " +
                "graceMs=${vad?.graceMs} method=${vad?.method} webRtcMode=${vad?.webRtcMode}")

        // Bluetooth-first input routing. Re-run every turn (cheap, idempotent
        // when the device is already selected) so a headset that connects or
        // drops between turns is honoured without restarting the loop. Done
        // before the AudioRecord opens so capture lands on the chosen device.
        val micRoute = context?.let {
            routeAppContext = it.applicationContext
            MicRouteSelector.selectPreferredInput(it)
        }

        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            Log.w(TAG, "AudioRecord.getMinBufferSize returned $minBuf")
            clearMicRouting()
            return false
        }
        val bufferBytes = minBuf * 4
        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferBytes
            )
        } catch (t: Throwable) {
            Log.w(TAG, "AudioRecord ctor failed", t)
            clearMicRouting()
            return false
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            Log.w(TAG, "AudioRecord not initialized: state=${record.state}")
            record.release()
            clearMicRouting()
            return false
        }

        // Point this specific recorder at the chosen device too. The
        // communication device selected above starts/owns the Bluetooth SCO
        // link; this nudges the AudioRecord onto it (best-effort — null/unset
        // just leaves OS default routing).
        val preferenceAccepted = micRoute?.let { MicRouteSelector.applyInput(record, it) }

        val capture = ActiveCapture(record, turnNumber, context?.applicationContext, onCaptureError)
        activeCapture = capture
        try {
            record.startRecording()
        } catch (t: Throwable) {
            Log.w(TAG, "startRecording threw", t)
            record.release()
            activeCapture = null
            clearMicRouting()
            return false
        }

        isCapturing = true

        // Record which input is actually live the instant the mic opened. With
        // Bluetooth this may still read "built-in mic" for a beat while SCO
        // connects — the AudioHealthMonitor's periodic re-check logs the switch
        // when it lands — but capturing the requested route plus the before/
        // after device here makes "which mic" explicit in the event log, which
        // is the whole point of this line.
        if (micRoute != null) {
            lastMicRouteDiagnostics = describeRoute(record, micRoute, preferenceAccepted == true)
            var pendingId = micRoute.pendingOutputId
            capture.logContext?.let { app ->
                capture.releaseRouteListener = MicRouteSelector.watch(app) {
                    synchronized(this@LocalWhisperEngine) {
                        // A queued callback can outlive stop, cancellation or replacement.
                        if (activeCapture !== capture || capture.stopping || capture.closed.isClaimed() ||
                            routeAppContext == null) return@synchronized
                        val route = MicRouteSelector.selectPreferredInput(app, pendingId)
                        pendingId = route.pendingOutputId
                        val applied = MicRouteSelector.applyInput(record, route)
                        lastMicRouteDiagnostics = describeRoute(record, route, applied)
                    }
                }
            }
        }

        val readSize = bufferBytes / 2 // shorts per read
        // Build the detector once per recording, off the main thread. The
        // capture loop owns the silence/no-speech timers (so the user's
        // configured timings behave identically no matter which detector is
        // chosen); the detector only answers "is this frame speech?".
        val cfg = vad
        val detector = cfg?.let { VadFactory.create(it.method, SAMPLE_RATE, it.webRtcMode, it.tuning) }
        detector?.reset()
        // Silence and no-speech windows are measured in *audio* time — the
        // number of samples actually captured — not wall-clock time. The
        // capture loop can stall (CPU contention while the Whisper model
        // cold-loads on the first turn, GC, the device under load, etc.). With
        // a wall-clock timer that stall keeps "elapsing" even though no audio
        // was read, so the instant the loop resumed it saw more than the
        // silence window had passed and fired end-of-turn — cutting the user
        // off mid-sentence ("dropped like a hot potato", worst on the first
        // turn). Counting samples makes the timers immune to that: a stall just
        // pauses the audio clock. AudioRecord may drop samples on overflow
        // during a stall, so this can only ever under-count — it never invents
        // phantom silence — which is exactly the safe direction.
        val silenceSampleTarget = (cfg?.silenceMs ?: 0L) * SAMPLE_RATE / 1000
        // The shortened "natural pause" window used after the watchdog's soft
        // limit arms (10-min turn still mid-speech): finish at the next real
        // pause instead of waiting the full configured silence window.
        val softLimitPauseSampleTarget = CaptureWatchdog.SOFT_LIMIT_PAUSE_MS * SAMPLE_RATE / 1000
        val noSpeechSampleTarget = (cfg?.noSpeechMs ?: 0L) * SAMPLE_RATE / 1000
        val graceSampleTarget = (cfg?.graceMs ?: 0L) * SAMPLE_RATE / 1000
        val minSpeechSampleTarget = (cfg?.minSpeechMs ?: 0L) * SAMPLE_RATE / 1000
        val tuning = cfg?.tuning ?: VadTuning()
        val tn = turnNumber
        // Wall-clock watchdog for VAD-driven (hands-free) turns only. Manual
        // push-to-talk is deliberately unwatched: the user explicitly owns
        // start/stop there, and a cap would cut off intended long dictation.
        val watchdog = if (cfg != null) CaptureWatchdog() else null
        val startedAtMs = SystemClock.elapsedRealtime()
        capture.logContext?.let { capture.early = EarlyDecode(capture, it) }
        capture.reader = CoroutineScope(Dispatchers.IO).launch {
            // The effective speech gate for log lines — mirrors the detectors'
            // own computation so the logs show the user's tuned values, not
            // stale hardcoded defaults. "enter/exit" when hysteresis is on.
            fun gateOf(floor: Double): String {
                if (!tuning.gateEnabled) return "off"
                val enter = maxOf(floor * tuning.floorFactor, tuning.minSpeechRms)
                    .coerceAtMost(tuning.energyCeiling)
                return if (tuning.hysteresisEnabled) {
                    "${enter.toInt()}/${(enter * tuning.hysteresisExitRatio).toInt()}"
                } else {
                    "${enter.toInt()}"
                }
            }
            val readBuffer = ShortArray(readSize)
            // Optional microphone input-health monitor for this turn (the "Audio
            // Health" diagnostic). Only built when the user turned it on, so
            // there's zero per-frame cost otherwise. Tracks every received frame
            // — independent of the VAD detector — so it still reports when the
            // detector heard nothing.
            val audioHealthMonitor = if (audioHealth) AudioHealthMonitor(record) else null
            var speechStarted = false
            var silenceSamples = 0L
            var preSpeechSamples = 0L
            // Contiguous run of speech frames; a turn only "starts" once this
            // reaches minSpeechSampleTarget, so a door slam / cough can't open
            // a turn when the user has raised the minimum speech duration.
            var speechRunSamples = 0L
            var graceSamples = 0L
            var graceComplete = graceSampleTarget <= 0
            var vadFired = false
            var totalSamplesRead = 0L
            var lastHeartbeatSamples = 0L
            val heartbeatIntervalSamples = SAMPLE_RATE * 2L
            // Mid-capture input-route tracking (~1 check/second, same pacing as
            // AudioHealthMonitor). When the OS moves capture to a different mic
            // mid-turn (Bluetooth SCO coming live after warm-up, or a headset
            // dropping), the detector's calibration belongs to the OLD mic and
            // any handover glitch must not be billed to the user as silence —
            // so the detector recalibrates and the silence clock restarts.
            var lastRouteCheckSamples = 0L
            var routedDeviceId = Int.MIN_VALUE
            // Samples excluded from the VAD clocks as digital dead air (see
            // DEAD_AIR_PEAK); capped so a dead mic can't listen forever.
            var deadAirSkippedSamples = 0L
            var deadAirLogged = false
            val deadAirSkipCapSamples = DEAD_AIR_SKIP_CAP_MS * SAMPLE_RATE / 1000
            // Wall-clock moment the VAD fired (0 = hasn't) — feeds the
            // watchdog's "end-of-turn was never collected" guard.
            var vadFiredAtMs = 0L
            var consecutiveEmptyReads = 0
            // Non-null = this loop is dying abnormally; set before break so the
            // finally block runs the one idempotent cleanup + error callback.
            var exitError: Pair<CaptureErrorReason, String>? = null
            try {
                while (isActive && isCapturing && !capture.closed.isClaimed()) {
                    val read = try {
                        record.read(readBuffer, 0, readBuffer.size)
                    } catch (t: Throwable) {
                        Log.w(TAG, "AudioRecord.read threw", t)
                        exitError = CaptureErrorReason.READ_FAILED to
                                "AudioRecord.read threw ${t.javaClass.simpleName}: ${t.message}"
                        break
                    }
                    when (AudioReadClassifier.classify(read)) {
                        AudioReadClassifier.Outcome.ERROR -> {
                            // A negative return used to be silently ignored by
                            // the old `if (read > 0)` — the loop busy-spun on a
                            // dead AudioRecord forever with the UI stuck on
                            // "Listening". Now it is an explicit failure.
                            exitError = CaptureErrorReason.READ_FAILED to
                                    "AudioRecord.read returned ${AudioReadClassifier.describe(read)}"
                            break
                        }
                        AudioReadClassifier.Outcome.EMPTY -> {
                            // read()==0 doesn't block, so an endless stream of
                            // empty reads was also a silent busy-spin. Pause
                            // briefly and give up after the bounded run.
                            consecutiveEmptyReads++
                            if (consecutiveEmptyReads >= EMPTY_READ_LIMIT) {
                                exitError = CaptureErrorReason.READ_FAILED to
                                        "AudioRecord.read returned no data $consecutiveEmptyReads times in a row"
                                break
                            }
                            delay(EMPTY_READ_DELAY_MS)
                        }
                        AudioReadClassifier.Outcome.DATA -> consecutiveEmptyReads = 0
                    }
                    if (read > 0) {
                        capture.audio.append(readBuffer, read)
                        capture.early?.offer()
                        if (!isActive || capture.closed.isClaimed()) break
                        totalSamplesRead += read

                        // Audio Health tracks all received frames, regardless of
                        // VAD state, so it can report a dead/clipping mic even on
                        // a turn where the detector never fired.
                        audioHealthMonitor?.accept(readBuffer, read, totalSamplesRead)

                        if (detector != null && !vadFired) {
                            // Re-check which device is actually feeding capture
                            // about once a second (cheap). On a mid-turn switch
                            // (Bluetooth SCO coming live, a headset dropping),
                            // recalibrate the detector for the NEW mic and
                            // restart the silence clock: the glitch around a
                            // handover is the link's doing, not the user's.
                            if (totalSamplesRead - lastRouteCheckSamples >= SAMPLE_RATE) {
                                lastRouteCheckSamples = totalSamplesRead
                                val dev = try { record.routedDevice } catch (_: Throwable) { null }
                                val id = dev?.id ?: -1
                                if (routedDeviceId == Int.MIN_VALUE) {
                                    routedDeviceId = id
                                } else if (id != routedDeviceId) {
                                    routedDeviceId = id
                                    detector.reset()
                                    silenceSamples = 0L
                                    speechRunSamples = 0L
                                    if (vadLog) Log.i(TAG, "[Turn $tn] ROUTE_CHANGE: input now ${MicRouteSelector.label(dev)} — detector reset, silence clock cleared")
                                }
                            }
                            val frameRms = if (vadLog) rmsOfShort(readBuffer, read) else 0.0
                            // Digital dead air (see DEAD_AIR_PEAK): the input
                            // link delivered nothing this frame, so no VAD clock
                            // may advance — the same principle as the audio-time
                            // stall note above: never invent silence the user
                            // didn't produce. The detector isn't fed either (a
                            // stream of true zeros would drag the energy
                            // detector's noise floor to nothing).
                            var framePeak = 0
                            for (i in 0 until read) {
                                val s = readBuffer[i].toInt()
                                val a = if (s < 0) -s else s
                                if (a > framePeak) framePeak = a
                            }
                            if (framePeak <= DEAD_AIR_PEAK && deadAirSkippedSamples < deadAirSkipCapSamples) {
                                deadAirSkippedSamples += read
                                if (vadLog && !deadAirLogged) {
                                    deadAirLogged = true
                                    Log.w(TAG, "[Turn $tn] DEAD_AIR: input delivering digital silence (peak<=$DEAD_AIR_PEAK) — VAD clocks paused (cap ${DEAD_AIR_SKIP_CAP_MS}ms)")
                                }
                            } else if (!graceComplete) {
                                detector.accept(readBuffer, read)
                                graceSamples += read
                                preSpeechSamples += read
                                if (graceSamples >= graceSampleTarget) {
                                    graceComplete = true
                                    detector.reset()
                                    if (vadLog) Log.i(TAG, "[Turn $tn] GRACE_DONE: graceMs=${graceSamples * 1000 / SAMPLE_RATE} " +
                                            "lastFrameRms=${frameRms.toInt()} — detector reset, calibrating from ambient")
                                }
                            } else {
                                val wasSpeech = speechStarted
                                val isSpeech = detector.accept(readBuffer, read)
                                lastVadDiagnostics = detector.diagnostics()
                                if (isSpeech) {
                                    speechRunSamples += read
                                    if (speechStarted || speechRunSamples >= minSpeechSampleTarget) {
                                        if (vadLog && !wasSpeech) {
                                            val floor = detector.currentNoiseFloor()
                                            Log.i(TAG, "[Turn $tn] SPEECH_START: rms=${frameRms.toInt()} floor=${floor.toInt()} " +
                                                    "threshold=${gateOf(floor)} preSpeechMs=${preSpeechSamples * 1000 / SAMPLE_RATE} " +
                                                    "totalMs=${totalSamplesRead * 1000 / SAMPLE_RATE}")
                                        }
                                        speechStarted = true
                                        silenceSamples = 0L
                                    } else {
                                        // Speech heard but not yet long enough to
                                        // open the turn — still pre-speech time.
                                        preSpeechSamples += read
                                    }
                                } else if (speechStarted) {
                                    silenceSamples += read
                                } else {
                                    speechRunSamples = 0L
                                    preSpeechSamples += read
                                }
                                // The configured silence window is authoritative;
                                // it only shrinks to the short natural-pause
                                // window once the watchdog's 10-min soft limit
                                // armed mid-speech (never lengthens).
                                val effectiveSilenceTarget = watchdog?.effectiveSilenceTargetSamples(
                                    silenceSampleTarget, softLimitPauseSampleTarget
                                ) ?: silenceSampleTarget
                                if (speechStarted && silenceSamples >= effectiveSilenceTarget) {
                                    capture.silenceAtEndMs = silenceSamples * 1000 / SAMPLE_RATE
                                    if (vadLog) {
                                        val floor = detector.currentNoiseFloor()
                                        Log.w(TAG, "[Turn $tn] FINALIZE END_OF_TURN: rms=${frameRms.toInt()} " +
                                                "floor=${floor.toInt()} threshold=${gateOf(floor)} " +
                                                "speechStarted=$speechStarted silenceMs=${silenceSamples * 1000 / SAMPLE_RATE} " +
                                                "targetSilenceMs=${silenceSampleTarget * 1000 / SAMPLE_RATE} " +
                                                "totalAudioMs=${totalSamplesRead * 1000 / SAMPLE_RATE} " +
                                                "graceMs=${graceSamples * 1000 / SAMPLE_RATE} " +
                                                "diag=${detector.diagnostics()}")
                                    }
                                    if (audioHealthMonitor != null) lastAudioHealthDiagnostics = audioHealthMonitor.summarize(vadHeardSpeech = true)
                                    vadFired = true
                                    vadFiredAtMs = SystemClock.elapsedRealtime()
                                    if (!capture.closed.isClaimed()) onEndOfTurn?.invoke()
                                } else if (!speechStarted && preSpeechSamples >= noSpeechSampleTarget) {
                                    if (vadLog) {
                                        val floor = detector.currentNoiseFloor()
                                        Log.w(TAG, "[Turn $tn] FINALIZE NO_SPEECH: rms=${frameRms.toInt()} " +
                                                "floor=${floor.toInt()} threshold=${gateOf(floor)} " +
                                                "preSpeechMs=${preSpeechSamples * 1000 / SAMPLE_RATE} " +
                                                "targetNoSpeechMs=${noSpeechSampleTarget * 1000 / SAMPLE_RATE} " +
                                                "totalAudioMs=${totalSamplesRead * 1000 / SAMPLE_RATE} " +
                                                "diag=${detector.diagnostics()}")
                                    }
                                    if (audioHealthMonitor != null) lastAudioHealthDiagnostics = audioHealthMonitor.summarize(vadHeardSpeech = false)
                                    vadFired = true
                                    vadFiredAtMs = SystemClock.elapsedRealtime()
                                    if (!capture.closed.isClaimed()) onNoSpeechTimeout?.invoke()
                                }
                                if (vadLog && totalSamplesRead - lastHeartbeatSamples >= heartbeatIntervalSamples) {
                                    lastHeartbeatSamples = totalSamplesRead
                                    val floor = detector.currentNoiseFloor()
                                    Log.d(TAG, "[Turn $tn] HEARTBEAT: rms=${frameRms.toInt()} floor=${floor.toInt()} " +
                                            "threshold=${gateOf(floor)} speechStarted=$speechStarted " +
                                            "silenceMs=${silenceSamples * 1000 / SAMPLE_RATE} " +
                                            "totalMs=${totalSamplesRead * 1000 / SAMPLE_RATE}")
                                }
                            }
                        }
                    }

                    // Wall-clock watchdog (VAD turns only). The VAD's own
                    // timers run on audio time and stay AUTHORITATIVE — this
                    // is only the backup for the states where they can't be
                    // trusted (lost callbacks, paused clocks, a noise-pinned
                    // detector). Healthy continuous speech is never cut off:
                    // the 10-min soft limit arms finish-at-next-pause, and
                    // even the 12-min absolute ceiling ends the turn through
                    // the NORMAL transcribe-and-submit path — recorded speech
                    // is never discarded by a time limit. The only outcome
                    // reported as a failure is an end-of-turn nobody collected.
                    if (watchdog != null) {
                        val now = SystemClock.elapsedRealtime()
                        val sinceFired = if (vadFiredAtMs == 0L) 0L else now - vadFiredAtMs
                        when (watchdog.check(now - startedAtMs, speechStarted, vadFired, sinceFired)) {
                            CaptureWatchdog.Action.CONTINUE -> {}
                            CaptureWatchdog.Action.ARM_SOFT_LIMIT -> {
                                logAlways(capture.logContext, "[Turn $tn] ${CaptureWatchdog.MAX_TURN_MS / 60_000}-minute listening limit reached mid-speech — the turn will finish at the next natural pause; nothing said is lost")
                            }
                            CaptureWatchdog.Action.FORCE_END_OF_TURN -> {
                                logAlways(capture.logContext, "[Turn $tn] absolute ${CaptureWatchdog.HARD_LIMIT_MS / 60_000}-minute listening limit ended the turn — everything captured is transcribed and submitted as usual")
                                if (audioHealthMonitor != null) lastAudioHealthDiagnostics = audioHealthMonitor.summarize(vadHeardSpeech = true)
                                detector?.let { lastVadDiagnostics = it.diagnostics() }
                                vadFired = true
                                vadFiredAtMs = now
                                if (!capture.closed.isClaimed()) onEndOfTurn?.invoke()
                            }
                            CaptureWatchdog.Action.FORCE_NO_SPEECH -> {
                                logAlways(capture.logContext, "[Turn $tn] wall-clock backup limit reached with no speech registered (the configured no-speech window should have ended this turn) — ending the listening turn")
                                if (audioHealthMonitor != null) lastAudioHealthDiagnostics = audioHealthMonitor.summarize(vadHeardSpeech = false)
                                detector?.let { lastVadDiagnostics = it.diagnostics() }
                                vadFired = true
                                vadFiredAtMs = now
                                if (!capture.closed.isClaimed()) onNoSpeechTimeout?.invoke()
                            }
                            CaptureWatchdog.Action.ABORT_TURN_NOT_COLLECTED -> {
                                exitError = CaptureErrorReason.TURN_NOT_COLLECTED to
                                        "end-of-turn fired ${sinceFired / 1000}s ago but nothing collected the audio — releasing the microphone"
                            }
                        }
                        if (exitError != null) break
                    }
                }
            } catch (c: kotlinx.coroutines.CancellationException) {
                // Owner-initiated teardown (stopAndTranscribe / cancel): the
                // owner runs the cleanup. Rethrow so the job ends cancelled.
                throw c
            } catch (t: Throwable) {
                // Anything thrown inside the loop body (detector, health
                // monitor, chunk handling) used to kill the loop with only
                // detector.close() behind it — mic held, flag stuck, UI
                // "listening" forever. Route it through the same funnel.
                Log.w(TAG, "capture loop crashed", t)
                exitError = CaptureErrorReason.CAPTURE_CRASHED to
                        "capture loop crashed: ${t.javaClass.simpleName}: ${t.message}"
            } finally {
                detector?.close()
                // Abnormal exit: no owner tore this session down, so everything
                // it holds — the AudioRecord, the mic/Bluetooth route, the
                // buffer, the "listening" flag — is released HERE, and the UI
                // told via the typed error callback, exactly once.
                if (exitError != null) {
                    closeCapture(capture, keepBufferAndRouting = false, error = exitError)
                }
            }
        }
        return true
    }

    /**
     * The single idempotent teardown for one capture session. Every exit path
     * funnels here; the session's [ActiveCapture.closed] latch makes the first
     * caller win outright, so cleanup and the error callback can never run
     * twice and racing paths can't double-release. [keepBufferAndRouting] is
     * the stopAndTranscribe path: the captured samples are about to be
     * transcribed, and the Bluetooth route deliberately stays up between
     * hands-free turns. Abnormal exits ([error] != null) discard the buffer —
     * engine failure must never flow downstream disguised as silence or an
     * empty transcript — release the routing, and fire the session's typed
     * error callback exactly once.
     */
    @Synchronized
    private fun closeCapture(
        capture: ActiveCapture,
        keepBufferAndRouting: Boolean,
        error: Pair<CaptureErrorReason, String>? = null
    ): Boolean {
        if (!capture.closed.tryClaim()) return false
        if (!keepBufferAndRouting || error != null) {
            capture.early?.abort(error?.first?.toString() ?: "cancelled")
        }
        capture.releaseRouteListener?.invoke()
        capture.releaseRouteListener = null
        try { capture.record.stop() } catch (_: Throwable) {}
        try { capture.record.release() } catch (_: Throwable) {}
        if (activeCapture === capture) {
            if (!keepBufferAndRouting || error != null) clearMicRouting()
            activeCapture = null
            isCapturing = false
        }
        if (error != null) {
            logAlways(capture.logContext, "[Turn ${capture.turn}] capture ended abnormally — ${error.first}: ${error.second}")
            try {
                capture.onError?.invoke(error.first, error.second)
            } catch (_: Throwable) { /* a UI callback must never break cleanup */ }
        }
        return true
    }

    /** Coarse phases reported to the UI so the user knows what they're waiting on. */
    enum class Phase { LOADING_MODEL, TRANSCRIBING }

    /**
     * Stops capture and transcribes the accumulated samples.
     *
     * Returns [LocalWhisperTranscription.Text] with the trimmed transcript;
     * [LocalWhisperTranscription.NoTranscript] when Whisper produced no usable
     * speech or there was no audio; and
     * [LocalWhisperTranscription.Failed] when Whisper itself could not finish
     * (its working memory could not be created, the run was stopped, or it
     * failed) — never an empty transcript in that case.
     *
     * [onPhase] is invoked on the caller's dispatcher (Main when launched
     * from a UI coroutine) as the work moves from loading the model to
     * running transcription, so the caller can surface a status to the user.
     */
    suspend fun stopAndTranscribe(
        context: Context,
        activeModelId: String,
        language: String = "en",
        onPhase: ((Phase) -> Unit)? = null
    ): LocalWhisperTranscription = coroutineScope {
        val owner = coroutineContext[Job]!!
        val capture = synchronized(this@LocalWhisperEngine) {
            val current = activeCapture
            if (current == null || !isCapturing || current.stopping) return@coroutineScope LocalWhisperTranscription.NoTranscript("not-recording")
            current.stopping = true
            current.early?.let { it.atStop = it.completed }
            collection = owner
            current
        }
        try {
            // Keep the search hold across shutdown, copy and decode.
            WhisperActivity.shared.transcribing {
                val recording = StoppedRecording(capture.audio, capture.turn, capture.silenceAtEndMs)
                try {
                    transcribeCapture(capture, recording, context, activeModelId, language, onPhase)
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    // Once capture is sealed, even an unexpected preparation exception
                    // can return the original audio. Never offer a live or cancelled turn.
                    currentCoroutineContext().ensureActive()
                    if (!capture.closed.isClaimed() || recording.count == 0) throw error
                    LocalWhisperTranscription.Failed(LocalWhisperFailure(
                        LocalWhisperFailure.Kind.NATIVE_ERROR, null, error.javaClass.simpleName,
                        activeModelId, recording.count / 16L, "unknown", 0L, recording.turn
                    )).also { it.recording = recording }
                }
            }
        } finally {
            synchronized(this@LocalWhisperEngine) {
                // Also release on cancellation during join. Never close a replacement.
                if (activeCapture === capture) {
                    capture.reader?.cancel()
                    closeCapture(capture, keepBufferAndRouting = false)
                }
                capture.early?.job?.cancel()
                if (collection === owner) collection = null
            }
        }
    }

    /** Retry owns the same decoder slot and search hold, without opening the mic. */
    internal suspend fun retryTranscription(
        context: Context, activeModelId: String, recording: StoppedRecording,
        onPhase: (Phase) -> Unit
    ): LocalWhisperTranscription = coroutineScope {
        val owner = coroutineContext[Job]!!
        synchronized(this@LocalWhisperEngine) {
            if (activeCapture != null || collection != null) {
                return@coroutineScope LocalWhisperTranscription.NoTranscript("busy")
            }
            collection = owner
        }
        try {
            WhisperActivity.shared.transcribing {
                transcribeCapture(null, recording, context, activeModelId, "en", onPhase)
            }
        } finally {
            synchronized(this@LocalWhisperEngine) {
                if (collection === owner) collection = null
            }
        }
    }

    private suspend fun transcribeCapture(
        capture: ActiveCapture?,
        recording: StoppedRecording,
        context: Context,
        activeModelId: String,
        language: String,
        onPhase: ((Phase) -> Unit)?
    ): LocalWhisperTranscription {
        val totalStartMs = SystemClock.elapsedRealtime()
        val captureTurn = recording.turn
        val appContext = context.applicationContext
        val prefs = Preferences.getPreferences(appContext, "")
        val audioHealthLog = prefs.getAudioHealthLogging()

        fun logAudioHealthTiming(level: String = "debug", message: String) {
            if (!audioHealthLog) return
            try {
                Logger.logAsync(appContext, "event", "AudioHealth", level, message)
            } catch (_: Throwable) { /* diagnostics must never break STT */ }
        }

        // Write the boundary before stopping capture so a stall in
        // cancelAndJoin/AudioRecord shutdown still leaves a useful trace.
        logAudioHealthTiming(
            message = "Transcription requested: turn=$captureTurn model=$activeModelId " +
                    HandsFreeService.wakeLockDiagnostics().asLogFields()
        )

        val captureShutdownStartMs = SystemClock.elapsedRealtime()
        // Include a successful read already in flight when Stop was pressed.
        if (capture != null) {
            checkNotNull(capture.reader).cancelAndJoin()
            check(closeCapture(capture, keepBufferAndRouting = true)) { "Recording closed before collection" }
        }
        val captureShutdownMs = SystemClock.elapsedRealtime() - captureShutdownStartMs
        val early = capture?.early
        val totalSamples = recording.count
        val perfLog = prefs.getWhisperPerfLogging()
        val backupAtStop = org.teslasoft.assistant.preferences.backup.AutoBackupController.isRunning()
        var roomRetries = 0
        val availableAtStop = VoiceMemoryReadings.available(appContext)
        fun timing() = "stopToText=${SystemClock.elapsedRealtime() - totalStartMs}ms " +
            "backupAtStop=$backupAtStop roomRetries=$roomRetries availAtStop=${availableAtStop?.availableMb}MB " +
            "androidLow=${availableAtStop?.lowMemory} threshold=${availableAtStop?.thresholdMb}MB " +
            "shutdown=${captureShutdownMs}ms silence=${recording.silenceMs}ms " +
            (early?.fields(totalSamples) ?: "path=whole")

        fun report(outcome: String) {
            if (!perfLog) return
            try {
                Logger.logAsync(appContext, "whisper_perf", "WhisperPerf", "info",
                    "turn=$captureTurn outcome=$outcome model=$activeModelId audio=${totalSamples / 16}ms " + timing())
            } catch (_: Exception) { /* diagnostics must not block delivery */ }
        }

        suspend fun roomProblem(): String? = withContext(Dispatchers.IO) {
            VoiceMemoryRelief.room(appContext, activeModelId, totalSamples, isModelLoaded(activeModelId))
        }

        fun failed(failure: LocalWhisperFailure) = LocalWhisperTranscription.Failed(failure).also {
            if (recording.count > 0) it.recording = recording
        }

        fun unavailable(reason: String, reportNow: Boolean = true): LocalWhisperTranscription {
            if (reportNow) report(reason)
            return failed(LocalWhisperFailure(
                LocalWhisperFailure.Kind.NATIVE_ERROR, null, null, activeModelId,
                totalSamples / 16L, prefs.getWhisperDecoder(), 0L, captureTurn, preparationFailure = reason))
        }

        if (early != null) {
            early.ready.close()
            try {
                early.job.join()
                if (early.windows.windows > 0 && early.windows.failure == null) {
                    if (early.options?.model != activeModelId || language != "en") {
                        early.windows.abandon("model-or-language-changed")
                    } else {
                        onPhase?.invoke(Phase.TRANSCRIBING)
                        val text = withContext(Dispatchers.IO) {
                            early.runWindows(true)?.let {
                                if (prefs.getWhisperCleanupTranscript()) filterNonSpeechMarkers(it) else it.trim()
                            }
                        }
                        currentCoroutineContext().ensureActive()
                        if (text != null && text.any { it.isLetterOrDigit() }) {
                            report("success")
                            logAudioHealthTiming(message = "Transcription end: turn=$captureTurn outcome=success " +
                                "total=${SystemClock.elapsedRealtime() - totalStartMs}ms captureShutdown=${captureShutdownMs}ms " +
                                HandsFreeService.wakeLockDiagnostics().asLogFields())
                            return LocalWhisperTranscription.Text(text)
                        }
                        early.windows.abandon("empty-result")
                    }
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                early.job.cancel()
                early.job.invokeOnCompletion { report("cancelled") }
                throw cancel
            }
        }
        // A competing load may be transient. Keep the original blocks while
        // waiting and keep cancellation responsive even during recovery.
        suspend fun awaitRoom(): String? {
            var problem = roomProblem()
            for (retry in 1..4) {
                if (problem?.startsWith("low-memory") != true) break
                roomRetries++
                delay(250L * retry)
                problem = roomProblem()
            }
            return problem
        }
        if (totalSamples > 0) awaitRoom()?.let { return unavailable(it) }
        val copyStartMs = SystemClock.elapsedRealtime()
        val samples = try {
            recording.samples()
        } catch (_: OutOfMemoryError) {
            return unavailable("low-memory-audio-copy")
        }
        val audioCopyMs = SystemClock.elapsedRealtime() - copyStartMs
        val audioMs = samples.size * 1000L / SAMPLE_RATE
        logAudioHealthTiming(
            message = "Transcription audio ready: turn=$captureTurn audio=${audioMs}ms " +
                    "captureShutdown=${captureShutdownMs}ms audioCopy=${audioCopyMs}ms model=$activeModelId " +
                    HandsFreeService.wakeLockDiagnostics().asLogFields()
        )
        if (samples.isEmpty()) {
            report("empty-audio")
            logAudioHealthTiming(
                message = "Transcription end: turn=$captureTurn outcome=empty-audio " +
                        "total=${SystemClock.elapsedRealtime() - totalStartMs}ms " +
                        "captureShutdown=${captureShutdownMs}ms audioCopy=${audioCopyMs}ms modelPrep=0ms mutexWait=0ms " +
                        "nativeDecode=0ms " + HandsFreeService.wakeLockDiagnostics().asLogFields()
            )
            return LocalWhisperTranscription.NoTranscript("empty-audio")
        }

        // Time the model-load phase separately from decode: a cold load (model
        // not resident yet) can add multiple seconds, and the whole point of the
        // Whisper performance log is to tell that apart from a genuinely slow
        // decode. loadMs is ~0 when the context was already warm.
        // Memory the search model gave up for this transcription is really free first.
        val loadStart = SystemClock.elapsedRealtime()
        if (!isModelLoaded(activeModelId)) onPhase?.invoke(Phase.LOADING_MODEL)
        if (!ensureContext(context, activeModelId)) {
            val modelPrepMs = SystemClock.elapsedRealtime() - loadStart
            logAudioHealthTiming(
                level = "warning",
                message = "Transcription end: turn=$captureTurn outcome=model-unavailable " +
                        "total=${SystemClock.elapsedRealtime() - totalStartMs}ms " +
                        "captureShutdown=${captureShutdownMs}ms audioCopy=${audioCopyMs}ms modelPrep=${modelPrepMs}ms " +
                        "mutexWait=0ms nativeDecode=0ms " +
                        HandsFreeService.wakeLockDiagnostics().asLogFields()
            )
            return unavailable("model-unavailable")
        }
        val loadMs = SystemClock.elapsedRealtime() - loadStart
        awaitRoom()?.let { return unavailable(it) }

        onPhase?.invoke(Phase.TRANSCRIBING)

        // Decode parameters come straight from the (global) advanced voice
        // settings. Read here, in the single funnel every transcription flows
        // through, so the chat, the assistant overlay and any future caller
        // all honour them without per-call-site plumbing.
        val useBeam = prefs.getWhisperDecoder() != "greedy"
        val beamSize = prefs.getWhisperBeamSize()
        val temperature = prefs.getWhisperTemperature()
        val suppressBlank = prefs.getWhisperSuppressBlank()
        val singleSegment = prefs.getWhisperSingleSegment()
        val noContext = !prefs.getWhisperUsePrevContext()
        val punctuationGuidance = prefs.getWhisperPunctuationGuidance()
        val initialPrompt = prefs.getWhisperInitialPrompt()
        val effectivePrompt = WhisperPromptPolicy.effectiveInitialPrompt(
            initialPrompt, punctuationGuidance, language
        )
        val cleanup = prefs.getWhisperCleanupTranscript()
        val debugParams = prefs.getWhisperDebugParams()

        return withContext(Dispatchers.IO) {
            // Ask any still-running transcription to bail. If a previous run
            // is hung (the model is slow and the user gave up), this lets us
            // take the lock promptly instead of blocking behind it — and,
            // critically, guarantees we never run two whisper_full calls on
            // the same context at once.
            val mutexWaitStartMs = SystemClock.elapsedRealtime()
            // We become the only transcription; the abort raised for an
            // earlier run is cleared before ours starts. The handle is read
            // under that same lock, so it cannot be freed while we use it.
            modelContext.withTranscription(activeModelId) { handle ->
                coroutineContext.ensureActive()
                val mutexWaitMs = SystemClock.elapsedRealtime() - mutexWaitStartMs
                val decoder = if (useBeam) "beam($beamSize)" else "greedy"
                var nativeMs = 0L
                var stateBuildMs = 0L
                var inferenceMs = 0L
                var performance = WhisperRunPerformance()
                val thermalBefore = if (perfLog) MemoryDiagnostics.thermalStatus(appContext) else "?"
                var nativeBeforeDecodeMb = 0L
                var outcome = "native-error"
                val nativeStartedAtMs = SystemClock.elapsedRealtime()
                try {
                    if (handle == 0L) {
                        // Released or switched away after it was ensured above.
                        outcome = "model-handle-missing"
                        return@withTranscription unavailable(outcome, reportNow = false)
                    }
                    nativeBeforeDecodeMb = ResourceDiagnostics.nativeHeapMb()
                    val out = WhisperNativeResult.newOutArray()
                    val work = WhisperMemoryWork.Decode(captureTurn, audioMs, nativeStartedAtMs, nativeBeforeDecodeMb)
                    memoryWork.decoding(work)
                    val text = try {
                        if (work.needsCheckpoint) {
                            (appContext as? org.teslasoft.assistant.app.MainApplication)
                                ?.scheduleWhisperSample(memoryWork, work)
                        }
                        LocalWhisperNative.transcribeNative(
                            handle, samples, SAMPLE_RATE, language,
                            useBeam, beamSize, temperature,
                            suppressBlank, singleSegment, noContext, effectivePrompt, out
                        )
                    } finally {
                        memoryWork.decoding(null)
                    }
                    nativeMs = SystemClock.elapsedRealtime() - nativeStartedAtMs
                    val result = WhisperNativeResult.read(out, text)
                    stateBuildMs = result.stateBuildMs
                    inferenceMs = result.inferenceMs
                    performance = result.performance
                    val failure = LocalWhisperFailure.fromNative(
                        result, activeModelId, audioMs, decoder, captureTurn
                    )
                    if (failure != null) {
                        outcome = failure.outcome
                        return@withTranscription failed(failure)
                    }
                    val transcript = result.text.orEmpty()
                    val summary = "model=$activeModelId audio=${audioMs}ms decode=${inferenceMs}ms " +
                            "decoder=$decoder temp=$temperature " +
                            "suppressBlank=$suppressBlank singleSegment=$singleSegment noContext=$noContext " +
                            "prompt=${if (initialPrompt.isBlank()) "none" else "${initialPrompt.length} chars"} " +
                            "cleanup=$cleanup"
                    Log.i(TAG, "Transcribed: $summary")
                    if (debugParams) {
                        try {
                            Logger.log(context.applicationContext, "event", "WhisperParams", "debug", summary)
                        } catch (_: Throwable) { /* diagnostics must never break STT */ }
                    }
                    // After stripping non-speech markers, Whisper-generated
                    // punctuation around them ("[Music].", "♪♪♪…") can leave
                    // a content-less remainder like "." or "…". Treat that as
                    // empty so hands-free re-arms the mic instead of submitting
                    // bare punctuation as a "real" transcript.
                    val filtered = if (cleanup) filterNonSpeechMarkers(transcript) else transcript.trim()
                    if (filtered.any { it.isLetterOrDigit() }) {
                        outcome = "success"
                        LocalWhisperTranscription.Text(filtered)
                    } else {
                        outcome = "empty-transcript"
                        // An empty retry must not silently consume the failed recording.
                        if (capture == null || (early?.windows?.windows ?: 0) > 0) {
                            failed(LocalWhisperFailure(LocalWhisperFailure.Kind.DECODE_FAILED, null,
                                modelId = activeModelId, audioMs = audioMs, decoder = decoder,
                                stateBuildMs = stateBuildMs, turn = captureTurn))
                        } else LocalWhisperTranscription.NoTranscript(outcome)
                    }
                } catch (t: Throwable) {
                    Log.w(TAG, "transcribeNative threw", t)
                    val failure = LocalWhisperFailure(
                        kind = LocalWhisperFailure.Kind.NATIVE_ERROR,
                        whisperCode = null,
                        errorClass = t.javaClass.simpleName,
                        modelId = activeModelId,
                        audioMs = audioMs,
                        decoder = decoder,
                        stateBuildMs = stateBuildMs,
                        turn = captureTurn
                    )
                    outcome = failure.outcome
                    failed(failure)
                } finally {
                    if (nativeMs == 0L) {
                        nativeMs = SystemClock.elapsedRealtime() - nativeStartedAtMs
                    }
                    // Whisper performance logging (opt-in, Performance Log): one
                    // line per transcription that reached the model, whatever its
                    // outcome, isolating audio length / model-load / working-
                    // state build / decode, with a compact memory snapshot so a
                    // slow or failed decode can be read against the phone's
                    // memory pressure at that instant.
                    if (!coroutineContext.isActive) outcome = "cancelled"
                    if (perfLog) {
                        try {
                            val perfLine = "turn=$captureTurn outcome=$outcome " +
                                    "sessionMin=${MemoryDiagnostics.processUptimeMinutes()} " +
                                    "audio=${audioMs}ms load=${loadMs}ms stateBuild=${stateBuildMs}ms " +
                                    "decode=${inferenceMs}ms model=$activeModelId decoder=$decoder " +
                                    "nativeBefore=${nativeBeforeDecodeMb}MB | " +
                                    MemoryDiagnostics.snapshotCompact(appContext) + " | " +
                                    performance.asLogFields() + " thermalBefore=$thermalBefore " + timing()
                            Logger.log(appContext, "whisper_perf", "WhisperPerf", "info", perfLine)
                        } catch (_: Throwable) { /* diagnostics must never break STT */ }
                    }
                    logAudioHealthTiming(
                        // A missing model handle or any failure is a warning.
                        level = if (outcome == "success" || outcome == "empty-transcript") "debug" else "warning",
                        message = "Transcription end: turn=$captureTurn outcome=$outcome " +
                                "total=${SystemClock.elapsedRealtime() - totalStartMs}ms " +
                                "captureShutdown=${captureShutdownMs}ms audioCopy=${audioCopyMs}ms modelPrep=${loadMs}ms " +
                                "mutexWait=${mutexWaitMs}ms nativeDecode=${nativeMs}ms " +
                                HandsFreeService.wakeLockDiagnostics().asLogFields()
                    )
                }
            }
        }
    }

    /** Aborts the current recording (if any) without transcribing. */
    @Synchronized
    fun cancel() {
        // Stop a transcription that's already running natively, too — the
        // coroutine layer can't interrupt it on its own.
        collection?.cancel()
        LocalWhisperNative.signalAbort()
        activeCapture?.let {
            it.reader?.cancel()
            closeCapture(it, keepBufferAndRouting = false)
        }
        // Capture is over (abort / no-speech / user stop). Release any Bluetooth
        // SCO routing so a headset isn't left in call mode. Normal end-of-turn
        // goes through stopAndTranscribe instead, which keeps the route up so a
        // continuous hands-free loop doesn't re-negotiate SCO every turn.
        clearMicRouting()
    }

    /**
     * Releases any Bluetooth SCO / communication-device routing taken for
     * capture, returning input to the OS default (built-in). Safe to call when
     * nothing was routed. Exposed so the hands-free loop can tear routing down
     * when it stops without going through [cancel].
     */
    @Synchronized
    fun clearMicRouting() {
        val ctx = routeAppContext ?: return
        routeAppContext = null
        try { MicRouteSelector.clear(ctx) } catch (_: Throwable) {}
    }

    /**
     * Frees the loaded whisper context. Safe to call multiple times and from
     * any thread. Returns at once; the free itself waits for a running
     * transcription to stop (it is asked to abort). Frees the context loaded
     * at the time of this call, or still loading then; a model whose load
     * starts after this call is kept. Subsequent transcribe calls will
     * reload from disk.
     */
    fun release(reason: String = "requested", keep: (() -> Boolean)? = null) {
        // An idle release ([keep] given) never stops a recording or transcription.
        if (keep == null) cancel()
        val ticket = modelContext.requestRelease()
        releaseScope.launch {
            val nativeBefore = ResourceDiagnostics.nativeHeapMb()
            val freed = modelContext.releaseLoadedBefore(ticket) { keep?.invoke() == true }
            val context = logContext
            if (context != null && freed != null) {
                logWhisperModel(
                    context,
                    "model released: model=${freed.modelId} reason=$reason " +
                        "nativeBefore=${nativeBefore}MB nativeAfter=${ResourceDiagnostics.nativeHeapMb()}MB"
                )
            }
        }
    }

    /**
     * Frees the model after Whisper was idle ([idleRelease]). Unlike a plain
     * [release] it never stops anything: a model that is recording or
     * transcribing again by the time the free runs is kept.
     */
    private fun releaseIdle() = release("idle") { WhisperActivity.shared.whisperActive }

    /**
     * Loads the model file for [activeModelId] into native memory if
     * needed. If a different model was previously loaded, releases it
     * first. Runs on IO; safe to await from a coroutine.
     */
    private suspend fun ensureContext(context: Context, activeModelId: String): Boolean =
        withContext(Dispatchers.IO) {
            val appContext = context.applicationContext
            logContext = appContext
            val before = modelContext.current()
            val nativeBefore = ResourceDiagnostics.nativeHeapMb()
            val startedAt = SystemClock.elapsedRealtime()
            val ready = modelContext.ensure(activeModelId) {
                val model = LocalWhisperModels.byId(activeModelId) ?: return@ensure null
                val file = LocalWhisperStorage.fileFor(context, model)
                if (!file.exists() || file.length() == 0L) {
                    Log.w(TAG, "Model file missing for $activeModelId at ${file.absolutePath}")
                    return@ensure null
                }
                file.absolutePath
            }
            val after = modelContext.current()
            if (after != null && after !== before) {
                val loadMs = SystemClock.elapsedRealtime() - startedAt
                val nativeAfter = ResourceDiagnostics.nativeHeapMb()
                logWhisperModel(
                    appContext,
                    if (before == null) {
                        "model loaded: model=${after.modelId} loadTime=${loadMs}ms " +
                            "nativeBefore=${nativeBefore}MB nativeAfter=${nativeAfter}MB"
                    } else {
                        "model switched: from=${before.modelId} to=${after.modelId} loadTime=${loadMs}ms " +
                            "nativeBefore=${nativeBefore}MB nativeAfter=${nativeAfter}MB"
                    }
                )
            }
            ready
        }

    // Application context for the model load/release lines, which can be
    // written from release() where no caller context is passed in.
    @Volatile private var logContext: Context? = null

    /** Whisper Performance Log line about the resident model; only while
     *  Whisper performance logging is on. */
    private fun logWhisperModel(context: Context, message: String) {
        try {
            if (!Preferences.getPreferences(context, "").getWhisperPerfLogging()) return
            Logger.log(context, "whisper_perf", "WhisperModel", "info", message)
        } catch (_: Throwable) { /* diagnostics must never break STT */ }
    }
}

/**
 * Per-recording microphone input-health monitor for the optional "Audio Health"
 * diagnostic. Where the VAD detectors answer "was there speech?", this answers
 * "did the microphone deliver usable audio?" — a muted/dead mic shows up as
 * near-silent frames, input that's too hot shows up as clipped frames, and an
 * input-route change mid-capture (e.g. a Bluetooth/SCO headset connecting or
 * dropping) is flagged. Built only when the user enables Audio Health, so it
 * costs nothing otherwise; one cheap pass over each captured frame.
 *
 * The summary line is shaped to sit cleanly next to a VAD line — it carries its
 * own "Audio Health" label — and, like the detectors, ends with plain-words
 * hints that name the likely problem and what to try.
 */
private class AudioHealthMonitor(private val record: AudioRecord) {
    private var frames = 0L
    private var samples = 0L
    private var rmsSum = 0.0
    private var rmsMax = 0.0
    private var peakMax = 0
    private var nearZeroFrames = 0L
    private var clippedFrames = 0L

    private var routeKnown = false
    private var initialRouteId = -1
    private var initialRouteLabel = "unavailable"
    private var initialRouteType = -1
    private var currentRouteLabel = "unavailable"
    private var currentRouteType = -1
    private var routeChanged = false
    private var bluetoothSeen = false
    private var lastRouteCheckSamples = 0L

    // A Bluetooth SCO mic link takes a beat to come up after capture starts, so
    // the first second or so is captured on the built-in mic and Android then
    // switches the route to the headset. That built-in→SCO transition is normal
    // warm-up, NOT the user (dis)connecting anything — distinguishing it from the
    // opposite SCO→built-in transition (the headset actually dropping) is the
    // difference between a reassuring note and a misleading "disconnect your
    // headset" hint for a headset the user kept on the whole time.
    private val scoWarmUp: Boolean
        get() = routeChanged && !MicRouteSelector.isHeadset(initialRouteType) &&
                MicRouteSelector.isHeadset(currentRouteType)
    private val scoDropped: Boolean
        get() = routeChanged && MicRouteSelector.isHeadset(initialRouteType) &&
                !MicRouteSelector.isHeadset(currentRouteType)

    init {
        // Capture the route at the start of the turn (called right after
        // startRecording, so the input route has settled).
        checkRoute()
    }

    /** Fold one captured frame into the running stats. [totalSamplesRead] is the
     *  turn's running sample count, used only to pace the (cheap) route checks. */
    fun accept(buf: ShortArray, len: Int, totalSamplesRead: Long) {
        if (len <= 0) return
        frames++
        samples += len
        var peak = 0
        var sumSq = 0.0
        for (i in 0 until len) {
            val s = buf[i].toInt()
            val a = if (s < 0) -s else s
            if (a > peak) peak = a
            sumSq += s.toDouble() * s.toDouble()
        }
        val rms = kotlin.math.sqrt(sumSq / len)
        rmsSum += rms
        if (rms > rmsMax) rmsMax = rms
        if (peak > peakMax) peakMax = peak
        if (peak <= NEAR_ZERO_PEAK) nearZeroFrames++
        if (peak >= CLIP_PEAK) clippedFrames++
        // Re-check the input route ~once a second: cheap, and enough to catch a
        // headset (dis)connecting mid-turn without querying every frame.
        if (totalSamplesRead - lastRouteCheckSamples >= record.sampleRate.toLong()) {
            lastRouteCheckSamples = totalSamplesRead
            checkRoute()
        }
    }

    private fun checkRoute() {
        val dev = try { record.routedDevice } catch (_: Throwable) { null }
        val id = dev?.id ?: -1
        val label = deviceLabel(dev)
        if (dev != null && MicRouteSelector.isHeadset(dev.type)) bluetoothSeen = true
        val type = dev?.type ?: -1
        if (!routeKnown) {
            routeKnown = true
            initialRouteId = id
            initialRouteLabel = label
            initialRouteType = type
            currentRouteLabel = label
            currentRouteType = type
        } else if (id != initialRouteId) {
            routeChanged = true
            currentRouteLabel = label
            currentRouteType = type
        }
    }

    /**
     * One-line summary + hints, parallel in shape to the detectors' diagnostics().
     *
     * Hints are deliberately attributed to a *cause* — device/OS, settings, or
     * input level — instead of always telling the user to speak louder. The
     * key signal is the cross-check with [vadHeardSpeech]: if the mic delivered
     * a healthy, audible signal but the detector still found no speech, that is
     * a detection-settings problem, not the mic and not how the user spoke.
     */
    fun summarize(vadHeardSpeech: Boolean): String {
        val rate = record.sampleRate
        val tenths = if (rate > 0) samples * 10 / rate else 0L
        val avgRms = if (frames > 0) (rmsSum / frames).toInt() else 0
        val ch = record.channelCount
        val chLabel = when (ch) {
            1 -> "mono"
            2 -> "stereo"
            else -> "$ch-channel"
        }
        val routeText = when {
            scoWarmUp -> "$initialRouteLabel → $currentRouteLabel (Bluetooth connected after recording started)"
            scoDropped -> "$initialRouteLabel → $currentRouteLabel (Bluetooth headset dropped mid-recording)"
            routeChanged -> "$initialRouteLabel → $currentRouteLabel (changed mid-capture)"
            else -> initialRouteLabel
        }
        var s = "Audio Health ${tenths / 10}.${tenths % 10}s: $frames frames received, " +
                "RMS avg $avgRms/max ${rmsMax.toInt()}, peak max $peakMax, " +
                "near-zero $nearZeroFrames, clipped $clippedFrames, " +
                "$rate Hz, $ch ch ($chLabel), route $routeText"

        val nearSilent = frames > 0 && nearZeroFrames * 2 >= frames && peakMax <= NEAR_ZERO_PEAK * 4
        // "Healthy" = real, audible audio arrived and most frames carried signal.
        val inputHealthy = frames > 0 && peakMax > QUIET_PEAK && nearZeroFrames * 2 < frames

        // Hints are written for a non-technical reader: plain words, the real
        // on-screen setting names and where to find them, an explicit "this
        // isn't you" when it's the phone or the settings, and one concrete
        // thing to do. The raw numbers above are for bug reports; these lines
        // are the part a person acts on. Most likely/severe first.
        val hints = ArrayList<String>()

        if (frames == 0L) {
            hints.add("No sound reached the app at all. This is the phone or another app, not you: usually the microphone permission is off, or a call/another recording app grabbed the mic. What to do: in Android Settings > Apps > SpeakGPT > Permissions make sure Microphone is allowed, close other apps that record audio, then try again.")
        } else if (nearSilent) {
            hints.add("The microphone was on but picked up almost nothing the whole time — so this is the phone, not how loudly you spoke. What to do: check SpeakGPT has microphone permission, make sure nothing is covering the mic, and close other apps that might be using it. On a Bluetooth headset, try the phone's own mic.")
        }
        if (frames > 0 && rate != LocalWhisperEngine.SAMPLE_RATE) {
            hints.add("The mic recorded at the wrong speed ($rate Hz, not the ${LocalWhisperEngine.SAMPLE_RATE / 1000} kHz the app needs) — an Android/phone audio problem, not a setting you changed. What to do: restart the app, and the phone if it keeps happening.")
        }
        if (!vadHeardSpeech && inputHealthy && clippedFrames == 0L) {
            hints.add("Your mic worked fine and clearly picked up sound, but the app decided none of it was speech and stopped listening. This is a settings problem, not you or your mic — voice detection is set too strict. Easiest fix: Settings > Voice & speech > Voice detection method > Silero (it's best at telling speech from background noise). Or, in Settings > Voice & speech > Advanced & debugging, turn down 'Minimum speech energy' (if you use the Energy method) or 'Silero speech threshold' (if you use Silero).")
        }
        if (clippedFrames > 0) {
            hints.add("The sound was so loud it distorted (it 'clipped'). What to do: hold the phone a little farther from your mouth — you don't need to speak right onto the mic.")
        } else if (!nearSilent && peakMax in (NEAR_ZERO_PEAK + 1)..QUIET_PEAK) {
            hints.add("The sound coming in was quite quiet (but not silent) — could be the mic, the distance, or a quiet room, not necessarily you. What to do: move the phone a bit closer; or if you're often far away, turn down 'Minimum speech energy' in Settings > Voice & speech > Advanced & debugging so quiet speech still counts.")
        }
        if (scoWarmUp) {
            // Healthy warm-up (the routine per-turn case) is one factual line;
            // the incident-style paragraph only appears when the audio on this
            // warm-up turn was actually unhealthy. Selection is pure and
            // unit-tested — see AudioHealthWording.
            hints.add(AudioHealthWording.bluetoothWarmUpHint(inputHealthy, clippedFrames))
        } else if (scoDropped) {
            hints.add("Your Bluetooth headset dropped partway through and recording fell back to the phone's microphone, which can chop the recording. This one IS a real drop, not warm-up. What to do: check the headset's battery and that it stays in range; if it keeps dropping, turn it off and use the phone's own mic.")
        } else if (routeChanged) {
            hints.add("The audio switched to a different microphone partway through, which can chop the recording in half. What to do: connect or disconnect headsets before you start talking, not while you speak.")
        } else if (bluetoothSeen) {
            hints.add("You're recording through a Bluetooth headset (SCO), which is low quality and drops out easily. What to do: if recognition is poor, turn the headset off and use the phone's own microphone.")
        }
        if (ch != 1) {
            hints.add("The mic gave $ch-channel audio when the app expects mono — an unusual Android quirk. It may still work; if recognition is poor, it's worth reporting.")
        }

        // Nothing wrong worth flagging: say so, so a healthy turn doesn't read
        // as a non-answer.
        if (hints.isEmpty() && frames > 0) {
            hints.add("The microphone input looks healthy — no problem with the audio itself.")
        }

        // One hint per line so several plain-language tips stay readable.
        if (hints.isNotEmpty()) s += "\n  - " + hints.joinToString("\n  - ")
        return s
    }

    // Shared with the mic-open route line so both always name a device the
    // same way (and pick up the headset's product name when available).
    private fun deviceLabel(dev: AudioDeviceInfo?): String = MicRouteSelector.label(dev)

    private companion object {
        // Peak amplitude at/below this (out of 32767) is treated as digital
        // silence — a frame that carried essentially nothing.
        const val NEAR_ZERO_PEAK = 4
        // A frame touching the 16-bit rail is clipping (range -32768..32767).
        const val CLIP_PEAK = 32767
        // Peak below this is "very quiet" (~ -36 dBFS) but not silent.
        const val QUIET_PEAK = 500
    }
}
