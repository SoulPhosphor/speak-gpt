/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.stt

/**
 * Frees on-device Whisper's model after it has been idle for [delayMillis]
 * (Owner, Part A: 5 minutes), so its weights are not kept in memory when
 * voice is not in use.
 *
 * Whisper stays loaded for a whole Hands-Free conversation, including while
 * the AI replies or its reply is read aloud. The wait starts when the last
 * Hands-Free conversation ends, or when Whisper stops recording or
 * transcribing outside one; any new recording, transcription or Hands-Free
 * conversation stops it. A model freed this way is loaded again when
 * recording next starts, while the speech is already being recorded.
 *
 * Pure Kotlin; [schedule] runs a task later and returns its cancellation.
 */
class WhisperIdleRelease(
    private val delayMillis: Long,
    private val schedule: (delayMillis: Long, task: () -> Unit) -> (() -> Unit),
    private val release: () -> Unit
) {
    private val lock = Any()
    private val handsFree = HashSet<Any>()
    private var whisperActive = false
    private var cancelWait: (() -> Unit)? = null
    /** Changes whenever a wait is started or stopped, so a stale task does nothing. */
    private var generation = 0L

    fun whisperActiveChanged(active: Boolean) = update { whisperActive = active }

    /** A Hands-Free conversation, identified by [key], started. Repeats are harmless. */
    fun handsFreeStarted(key: Any) = update { handsFree += key }

    fun handsFreeEnded(key: Any) = update { handsFree -= key }

    /** Whether the wait is running now; for tests and diagnostics. */
    fun waiting(): Boolean = synchronized(lock) { cancelWait != null }

    private fun update(change: () -> Unit) {
        synchronized(lock) {
            val wasIdle = idle()
            change()
            val nowIdle = idle()
            if (wasIdle == nowIdle) return
            cancelWait?.invoke()
            cancelWait = null
            val mine = ++generation
            if (nowIdle) cancelWait = schedule(delayMillis) { fire(mine) }
        }
    }

    private fun idle() = !whisperActive && handsFree.isEmpty()

    private fun fire(mine: Long) {
        synchronized(lock) {
            if (mine != generation || !idle()) return
            cancelWait = null
        }
        release()
    }

    companion object {
        /** Owner, Part A. */
        const val IDLE_MILLIS = 5L * 60L * 1000L
    }
}
