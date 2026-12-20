/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.voice

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import java.io.File
import kotlinx.coroutines.sync.withLock
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.service.HandsFreeService
import org.teslasoft.assistant.stt.LocalWhisperEngine
import org.teslasoft.assistant.stt.LocalWhisperModels
import org.teslasoft.assistant.stt.WhisperActivity

/** Memory readings for voice's memory decisions; each one cheap call, made only when asked. */
object VoiceMemoryReadings {
    fun available(context: Context): SearchModelVoiceYield.Reading? {
        return try {
            val info = ActivityManager.MemoryInfo()
            val manager = context.getSystemService(ActivityManager::class.java) ?: return null
            manager.getMemoryInfo(info)
            SearchModelVoiceYield.Reading(info.availMem / (1024L * 1024L), info.lowMemory, info.threshold / (1024L * 1024L))
        } catch (_: Exception) { null }
    }

    /** This process's resident memory (VmRSS) in MB, or null. */
    fun residentMb(): Long? = try {
        File("/proc/self/status").useLines { lines ->
            lines.firstOrNull { it.startsWith("VmRSS:") }
                ?.substringAfter(':')?.trim()?.substringBefore(' ')?.toLongOrNull()?.let { it / 1024L }
        }
    } catch (_: Exception) { null }
}

/**
 * Connects the voice memory rules to the app (Owner, Part A): Whisper's
 * 5-minute idle unload ([LocalWhisperEngine.idleRelease]) and the search
 * model making room for transcription ([SearchModelVoiceYield]). The chat
 * reports Hands-Free conversations starting and ending; Whisper reports its
 * transcriptions; the application reports memory trims.
 */
object VoiceMemoryRelief {
    @Volatile private var yielder: SearchModelVoiceYield? = null

    /** Bound the release wait. An unconfirmed close cannot authorize decoding. */
    private const val ROOM_WAIT_MILLIS = 10_000L

    private val releases = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val roomLock = kotlinx.coroutines.sync.Mutex()

    internal fun requiredMb(working: Int, coldWeights: Int, samples: Int): Long =
        working.toLong() + coldWeights + (samples * 6L + 1048575L) / 1048576L

    // A cold load allocates weights first. Android can reclaim pages during that
    // load. Keep its low-memory reserve available, then measure again before decode.
    internal fun stageNeedMb(working: Int, weights: Int, samples: Int, loaded: Boolean, threshold: Long): Long =
        if (loaded) requiredMb(working, 0, samples)
        else weights.toLong() + threshold.coerceAtLeast(0)

    // The measured working set tells us when to yield search or defer speculative work.
    // It is not an allocation failure. After Stop, allow both model loading and
    // transcription, subject to Android's pressure signal and the search shutdown barrier.
    internal fun shouldDefer(reading: SearchModelVoiceYield.Reading, needMb: Long,
                             duringCapture: Boolean): Boolean =
        reading.lowMemory || (duringCapture && reading.availableMb < needMb)

    // The original PCM and any resident weights already reduce Android's
    // available reading. Reserve just the range copy and native float buffer.
    internal suspend fun room(context: Context, id: String, samples: Int, loaded: Boolean, duringCapture: Boolean = false): String? =
        roomLock.withLock {
            val spec = LocalWhisperModels.byId(id) ?: return@withLock "unknown-model"
            val need = requiredMb(spec.workingMemoryMb ?: 0, if (loaded) 0 else spec.sizeMb, samples)
            val librarian = Librarian.ifCreated()
            if (librarian != null) {
                // FIFO with shutdown. A simultaneous Gemma load may finish while
                // queued, so check the budget again after its publication.
                val barrier = releases.submit { librarian.voiceBarrier() }
                try {
                    kotlinx.coroutines.runInterruptible {
                        barrier.get(ROOM_WAIT_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                    if (WhisperActivity.shared.whisperActive && !duringCapture) yielder?.transcriptionStarting(need)
                    val check = releases.submit<Boolean> { librarian.awaitVoiceUnload(ROOM_WAIT_MILLIS) }
                    val released = kotlinx.coroutines.runInterruptible {
                        check.get(ROOM_WAIT_MILLIS, java.util.concurrent.TimeUnit.MILLISECONDS)
                    }
                    if (!released) return@withLock if (librarian.voiceCloseFailed()) "close-failed" else "release-timeout"
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: java.util.concurrent.TimeoutException) {
                    return@withLock "release-timeout"
                } catch (_: Exception) {
                    return@withLock "release-error"
                }
            }
            val now = VoiceMemoryReadings.available(context) ?: return@withLock "unknown-memory"
            val stageNeed = stageNeedMb(spec.workingMemoryMb ?: 0, spec.sizeMb, samples, loaded, now.thresholdMb)
            if (shouldDefer(now, stageNeed, duringCapture))
                "low-memory-${now.availableMb}-need-$stageNeed-${if (loaded) "decode" else "load"}"
            else null
        }

    fun install(context: Context) {
        val app = context.applicationContext
        val created = SearchModelVoiceYield(
            memory = { VoiceMemoryReadings.available(app) },
            whisperWorkingMb = {
                val active = try { Preferences.getPreferences(app, "").getActiveLocalWhisperModel() } catch (_: Exception) { "" }
                LocalWhisperModels.byId(active)?.workingMemoryMb?.toLong()
            },
            searchModelMb = { Librarian.ifCreated()?.loadedMemoryMb },
            searchModelLoaded = { Librarian.ifCreated()?.isModelLoaded() == true },
            unload = { releases.execute { Librarian.ifCreated()?.unloadForVoice() } },
            reload = { Librarian.getInstance(app).warmUpForRecall() },
            hold = { WhisperActivity.shared.holdSearchModel(it) },
            report = { note ->
                val on = try { Preferences.getPreferences(app, "").getMemoryUsageLogging() } catch (_: Exception) { false }
                if (on) Logger.logAsync(app, "memory_usage", "VoiceMemory", "warning", note)
            },
            limitedChanged = { HandsFreeService.memoryLimitedChanged(app) }
        )
        yielder = created
        // A search still reading the unloaded model frees it when it ends; Whisper
        // waits for that, but never longer than a send's own search may take.
        WhisperActivity.shared.onTranscription(
            starting = { created.transcriptionStarting() },
            ended = { created.transcriptionEnded() }
        )
    }

    /** Whether memory functions are limited for lack of memory now (Hands-Free notification). */
    fun limited(): Boolean = limitedForTest ?: (yielder?.limited() == true)

    /** Instrumented tests only: shows the notification's memory line without real memory pressure. */
    @androidx.annotation.VisibleForTesting
    @Volatile internal var limitedForTest: Boolean? = null

    fun handsFreeStarted(key: Any) {
        LocalWhisperEngine.idleRelease.handsFreeStarted(key)
        yielder?.handsFreeStarted(key)
    }

    fun handsFreeEnded(key: Any) {
        LocalWhisperEngine.idleRelease.handsFreeEnded(key)
        yielder?.handsFreeEnded(key)
    }

    @Suppress("DEPRECATION")
    fun trimmed(level: Int, name: String) {
        val critical = level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE
        yielder?.trimmed(name, critical)
    }
}
