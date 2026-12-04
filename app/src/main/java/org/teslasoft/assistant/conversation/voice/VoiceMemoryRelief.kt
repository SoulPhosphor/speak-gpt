/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.voice

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import java.io.File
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
            SearchModelVoiceYield.Reading(info.availMem / (1024L * 1024L), info.lowMemory)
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

    /** Longest wait for a running search read to end before Whisper goes ahead anyway. */
    private const val ROOM_WAIT_MILLIS = 10_000L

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
            unload = { Librarian.ifCreated()?.unloadForVoice() },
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
        WhisperActivity.shared.onAwaitRoom { Librarian.ifCreated()?.awaitVoiceUnload(ROOM_WAIT_MILLIS) }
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
