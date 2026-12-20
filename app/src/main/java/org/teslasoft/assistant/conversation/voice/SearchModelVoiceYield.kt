/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.voice

/**
 * Makes room for on-device Whisper's transcription by unloading the on-device
 * search model when the phone is actually short of memory (Owner, Part A).
 *
 * When a transcription starts with the search model loaded, it is unloaded
 * only if Android reports low memory, a critical memory trim arrived since the
 * previous transcription started, or free memory is below the working memory
 * the active Whisper model was measured to need. Otherwise nothing changes.
 *
 * Outside Hands-Free the model is loaded again as soon as the transcription
 * ends. In a Hands-Free conversation it stays unloaded (and is not loaded by
 * anything) so it is not unloaded and loaded on every turn: memory functions
 * use keyword search meanwhile, and the notification says so. It comes back
 * when the conversation ends, or earlier once two turns in a row, checked as
 * each transcription ends, show free memory for both the search model (as
 * measured when it last loaded on this phone) and Whisper's working memory.
 * Without both measurements it waits for the conversation to end. Memory is
 * read only at those moments; nothing runs in the background.
 *
 * Pure Kotlin; [VoiceMemoryRelief] connects it to the app.
 */
class SearchModelVoiceYield(
    private val memory: () -> Reading?,
    /** The active Whisper model's measured working memory in MB, or null. */
    private val whisperWorkingMb: () -> Long?,
    /** The search model's memory in MB, measured when it last loaded, or null. */
    private val searchModelMb: () -> Long?,
    private val searchModelLoaded: () -> Boolean,
    private val unload: () -> Unit,
    /** Loads the search model again in the background. */
    private val reload: () -> Unit,
    /** True: nothing may load the search model, and background work waits. */
    private val hold: (Boolean) -> Unit,
    /** Receives the approved Memory Usage line. */
    private val report: (String) -> Unit,
    /** Whether memory functions are limited now, for the Hands-Free notification. */
    private val limitedChanged: (Boolean) -> Unit
) {
    class Reading(val availableMb: Long, val lowMemory: Boolean, val thresholdMb: Long = 0)

    private val lock = Any()
    private val handsFree = HashSet<Any>()
    private var held = false
    private var reloadAfterTranscription = false
    private var roomyTurns = 0
    private var criticalTrimSinceLastTurn = false
    private var lastTrim: String? = null

    /** Whether memory functions are limited now. */
    fun limited(): Boolean = synchronized(lock) { held }

    /** Android trimmed memory; [critical] for the levels that mean real pressure. */
    fun trimmed(level: String, critical: Boolean) = synchronized(lock) {
        lastTrim = level
        if (critical) criticalTrimSinceLastTurn = true
    }

    fun handsFreeStarted(key: Any) = synchronized(lock) { handsFree += key; Unit }

    fun handsFreeEnded(key: Any) {
        val release = synchronized(lock) {
            handsFree -= key
            handsFree.isEmpty() && held.also { if (it) held = false }
        }
        if (release) lift()
    }

    /** Called just before Whisper transcribes. */
    fun transcriptionStarting(requiredMb: Long? = null) {
        val note: String
        val holdNow: Boolean
        synchronized(lock) {
            val critical = criticalTrimSinceLastTurn
            criticalTrimSinceLastTurn = false
            if (held || reloadAfterTranscription || !searchModelLoaded()) return
            val reading = memory() ?: return
            val working = requiredMb ?: whisperWorkingMb()
            val pressure = reading.lowMemory || critical || (working != null && reading.availableMb < working)
            if (!pressure) return
            holdNow = handsFree.isNotEmpty()
            if (holdNow) { held = true; roomyTurns = 0 } else reloadAfterTranscription = true
            note = unloadedNote(reading.availableMb, reading.lowMemory, lastTrim ?: "none")
        }
        // Held before the unload, so nothing loads it again in between.
        if (holdNow) { hold(true); limitedChanged(true) }
        unload()
        report(note)
    }

    /** Called when the transcription has ended, whatever its outcome. */
    fun transcriptionEnded() {
        var reloadOnly = false
        val bringBack = synchronized(lock) {
            if (reloadAfterTranscription) {
                reloadAfterTranscription = false
                reloadOnly = !held
                return@synchronized false
            }
            if (!held) return@synchronized false
            val working = whisperWorkingMb()
            val search = searchModelMb()
            val reading = if (working != null && search != null) memory() else null
            val roomy = reading != null && working != null && search != null &&
                !reading.lowMemory && reading.availableMb >= working + search
            roomyTurns = if (roomy) roomyTurns + 1 else 0
            if (roomyTurns < ROOMY_TURNS) return@synchronized false
            held = false
            roomyTurns = 0
            true
        }
        if (bringBack) lift() else if (reloadOnly) reload()
    }

    private fun lift() {
        hold(false)
        limitedChanged(false)
        reload()
    }

    companion object {
        /** Owner, Part A: two turns in a row with room before the search model comes back. */
        const val ROOMY_TURNS = 2

        /** Owner wording, Part A. */
        fun unloadedNote(freeMb: Long, lowMemory: Boolean, trim: String): String =
            "Search model unloaded during voice transcription: free=${freeMb}MB lowMemory=$lowMemory trim=$trim"
    }
}
