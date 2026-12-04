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
 * During a Hands-Free conversation in which the search model had to be
 * unloaded for lack of memory ([holdSearchModel]), the same hold continues
 * between turns: background model work waits as it does while Whisper is
 * busy, and continues when the hold ends.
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
    private var searchModelHeld = false
    /** Background work was held since Whisper last became busy. Guarded by [lock]. */
    private var held = false

    /** Background search-model work must wait: Whisper is busy, or the search model is held for voice. */
    @Volatile var busy: Boolean = false
        private set

    /** Whisper itself records or transcribes right now. */
    @Volatile var whisperActive: Boolean = false
        private set

    /** The search model must not be loaded now (Hands-Free under memory pressure). */
    @Volatile var searchModelHold: Boolean = false
        private set

    private val changeListeners = CopyOnWriteArrayList<() -> Unit>()
    private val idleListeners = CopyOnWriteArrayList<() -> Unit>()
    private val startingListeners = CopyOnWriteArrayList<() -> Unit>()
    private val endedListeners = CopyOnWriteArrayList<() -> Unit>()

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

    /** Called, outside any lock, whenever [busy] or [whisperActive] may have changed. Must only signal: they are read again. */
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

    fun transcriptionStarted() {
        // Before the transcription starts using memory, so room can be made first.
        startingListeners.forEach { runSafely(it) }
        change { transcriptions++ }
    }

    fun transcriptionEnded() {
        change { if (transcriptions > 0) transcriptions-- }
        endedListeners.forEach { runSafely(it) }
    }

    /** [starting] runs just before each transcription, [ended] just after it; on the transcribing thread. */
    fun onTranscription(starting: () -> Unit, ended: () -> Unit) {
        startingListeners += starting
        endedListeners += ended
    }

    private val roomWaiters = CopyOnWriteArrayList<() -> Unit>()

    /** [waiter] blocks until memory freed for a transcription is really free. */
    fun onAwaitRoom(waiter: () -> Unit) { roomWaiters += waiter }

    /** Called on a background thread just before Whisper loads or transcribes. */
    fun awaitRoom() = roomWaiters.forEach { runSafely(it) }

    /** Holds the search model off (no load, background work waits) until called with false. */
    fun holdSearchModel(on: Boolean) = change { searchModelHeld = on }

    private fun change(update: () -> Unit) {
        var changed: Boolean
        var continueHeld: Boolean
        synchronized(lock) {
            val before = busy
            val activeBefore = whisperActive
            update()
            whisperActive = recording || transcriptions > 0
            searchModelHold = searchModelHeld
            busy = whisperActive || searchModelHeld
            changed = before != busy || activeBefore != whisperActive
            continueHeld = before && !busy && held
            if (continueHeld) held = false
            if (before && !busy) lock.notifyAll()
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
