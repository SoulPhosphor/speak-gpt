/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.stt

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Whether on-device Whisper is recording or transcribing right now. While it
 * is, background work of the on-device search model (conversation indexing
 * vectors, saved-memory vector repair and re-reading, recall's warm-up) stops
 * at its next safe point and does not load the model, so the two models never
 * overlap at Whisper's memory peak (Owner, Step 4). Work the user is waiting
 * on, such as the search for the message being sent, is never held.
 *
 * Background work that found Whisper busy is continued once Whisper is idle:
 * the refusal is remembered in the same locked step that the change to idle
 * reads it, so none is missed, and nothing is started when nothing waited.
 *
 * Pure Kotlin; [LocalWhisperEngine] reports to [shared].
 */
class WhisperActivity {
    private val lock = Object()
    private var recording = false
    private var transcriptions = 0
    /** Background work was held since Whisper last became busy. Guarded by [lock]. */
    private var held = false

    @Volatile var busy: Boolean = false
        private set

    private val changeListeners = CopyOnWriteArrayList<() -> Unit>()
    private val idleListeners = CopyOnWriteArrayList<() -> Unit>()

    /**
     * Checked by background model work at every safe point. False while
     * Whisper is busy, and the work is then continued by [onIdleAfterHold].
     */
    fun mayRunBackground(): Boolean {
        if (!busy) return true
        return synchronized(lock) {
            if (busy) { held = true; false } else true
        }
    }

    /** Called, outside any lock, whenever [busy] may have changed. Must only signal: [busy] is read again. */
    fun onChange(listener: () -> Unit) { changeListeners += listener }

    /** Called once, outside any lock, when Whisper becomes idle after background work was held. */
    fun onIdleAfterHold(listener: () -> Unit) { idleListeners += listener }

    /** Blocks the calling background thread while Whisper is busy. */
    fun awaitIdle() {
        if (!busy) return
        synchronized(lock) {
            while (busy) {
                held = true
                lock.wait()
            }
        }
    }

    fun recording(on: Boolean) = change { recording = on }

    /** Runs [block], a transcription, as Whisper's busy time. */
    inline fun <T> transcribing(block: () -> T): T {
        transcriptionStarted()
        try {
            return block()
        } finally {
            transcriptionEnded()
        }
    }

    fun transcriptionStarted() = change { transcriptions++ }

    fun transcriptionEnded() = change { if (transcriptions > 0) transcriptions-- }

    private fun change(update: () -> Unit) {
        var changed: Boolean
        var continueHeld: Boolean
        synchronized(lock) {
            val before = busy
            update()
            busy = recording || transcriptions > 0
            changed = before != busy
            continueHeld = changed && !busy && held
            if (continueHeld) held = false
            if (changed && !busy) lock.notifyAll()
        }
        if (!changed) return
        changeListeners.forEach { runSafely(it) }
        if (continueHeld) idleListeners.forEach { runSafely(it) }
    }

    private fun runSafely(listener: () -> Unit) {
        try { listener() } catch (_: Exception) { /* a listener never breaks voice */ }
    }

    companion object {
        val shared = WhisperActivity()
    }
}
