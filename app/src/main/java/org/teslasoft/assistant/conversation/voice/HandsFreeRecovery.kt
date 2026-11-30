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

package org.teslasoft.assistant.conversation.voice

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest

/**
 * A hands-free conversation that was running, saved so that a conversation
 * Android ended (the app's process killed) can be recovered.
 *
 * It is written when a hands-free conversation starts and cleared whenever
 * one ends while the app runs (Hang Up, Stop, an error, the chat deleted).
 * Only a conversation the process ended with still finds it. Nothing in it
 * resends anything: recovery reopens the chat, finishes the reply it was
 * reading aloud where that can be done exactly, and listens again.
 */
data class HandsFreeRecoveryState(
    val chatId: String,
    val chatName: String,
    val interruptionId: String = java.util.UUID.randomUUID().toString(),
    val ownerSessionId: String = interruptionId,
    /** The user dismissed the Conversation Interrupted notification: nothing recovers. */
    val dismissed: Boolean = false,
    /** The Conversation Interrupted notification was already posted for this interruption. */
    val notified: Boolean = false,
    /** The reply being read aloud when the conversation was ended, if any. */
    val readback: Readback? = null
) {
    enum class Voice { DEVICE, API }

    /**
     * How far the reply was read. [offset] is a position in the spoken text
     * where reading can start again without repeating what was finished: the
     * start of the sentence being read, or of the part handed to the speech
     * engine when the engine reported no finer position.
     */
    data class Readback(
        val voice: Voice,
        val messageId: String,
        val textFingerprint: String,
        val offset: Int
    )

    /** Whether the next opening of the app goes to this chat and recovers it. */
    val recovers: Boolean get() = !dismissed && chatId.isNotBlank()

    fun encode(): String = JSONObject().apply {
        put("version", VERSION)
        put("chatId", chatId)
        put("chatName", chatName)
        put("interruptionId", interruptionId)
        put("ownerSessionId", ownerSessionId)
        put("dismissed", dismissed)
        put("notified", notified)
        readback?.let {
            put("readback", JSONObject().apply {
                put("voice", it.voice.name)
                put("messageId", it.messageId)
                put("textFingerprint", it.textFingerprint)
                put("offset", it.offset)
            })
        }
    }.toString()

    companion object {
        private const val VERSION = 1

        /** The saved state, or null when none is saved or it cannot be read. */
        fun decode(raw: String?): HandsFreeRecoveryState? {
            if (raw.isNullOrBlank()) return null
            return try {
                val root = JSONObject(raw)
                if (root.optInt("version") != VERSION) return null
                val chatId = root.optString("chatId")
                if (chatId.isBlank()) return null
                val readback = root.optJSONObject("readback")?.let {
                    Readback(
                        voice = Voice.valueOf(it.getString("voice")),
                        messageId = it.getString("messageId"),
                        textFingerprint = it.getString("textFingerprint"),
                        offset = it.getInt("offset").coerceAtLeast(0)
                    )
                }
                HandsFreeRecoveryState(
                    chatId = chatId,
                    chatName = root.optString("chatName"),
                    interruptionId = root.optString("interruptionId", "legacy:$chatId"),
                    ownerSessionId = root.optString("ownerSessionId", root.optString("interruptionId", "legacy:$chatId")),
                    dismissed = root.optBoolean("dismissed"),
                    notified = root.optBoolean("notified"),
                    readback = readback
                )
            } catch (_: Exception) {
                null
            }
        }

        /** A fingerprint of spoken text, so recovery can prove the reply has not changed. */
        fun fingerprint(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}

/** What recovery does about the reply that was being read aloud. */
sealed interface ReadbackRecovery {
    /** Nothing was being read: listen. */
    data object None : ReadbackRecovery
    /** Read [text] (the unfinished part of the reply) with the phone's voice, then listen. */
    data class Device(val text: String, val offset: Int) : ReadbackRecovery
    /** Play the preserved audio from where it stopped, then listen. */
    data object PreservedAudio : ReadbackRecovery
    /** The reply cannot be finished exactly (it changed, or its audio is gone): listen. */
    data object Skip : ReadbackRecovery
}

/** The decisions of hands-free recovery, kept apart from Android so they are tested directly. */
object HandsFreeRecoveryRules {

    /** After Android restarted the app's service on its own: post the notification? */
    fun notifiesAfterRestart(state: HandsFreeRecoveryState?, conversationRunning: Boolean): Boolean =
        state != null && state.recovers && !state.notified && !conversationRunning

    /** The chat the next opening of the app goes to, when it still exists. */
    fun launchChat(state: HandsFreeRecoveryState?, chatExists: (String) -> Boolean): String? =
        state?.takeIf { it.recovers && chatExists(it.chatId) }?.chatId

    /**
     * What to do about the reply being read aloud. [spokenNow] is the reply's
     * spoken text as stored now (null when the reply is gone);
     * [preservedAudioMatches] whether the preserved API audio is that reply's,
     * made with the voice settings that apply now. Nothing is ever
     * synthesized again: API audio that cannot be reused is skipped.
     */
    fun readback(
        saved: HandsFreeRecoveryState.Readback?,
        spokenNow: String?,
        preservedAudioMatches: Boolean
    ): ReadbackRecovery {
        saved ?: return ReadbackRecovery.None
        if (spokenNow == null || HandsFreeRecoveryState.fingerprint(spokenNow) != saved.textFingerprint) {
            return ReadbackRecovery.Skip
        }
        return when (saved.voice) {
            HandsFreeRecoveryState.Voice.API ->
                if (preservedAudioMatches) ReadbackRecovery.PreservedAudio else ReadbackRecovery.Skip
            HandsFreeRecoveryState.Voice.DEVICE -> {
                val offset = saved.offset.coerceIn(0, spokenNow.length)
                val rest = spokenNow.substring(offset)
                if (rest.isBlank()) ReadbackRecovery.None else ReadbackRecovery.Device(rest, offset)
            }
        }
    }
}

/** Where reading aloud can start again without repeating a finished sentence. */
object SentenceStarts {

    /**
     * The start of the sentence that contains [position] in [text]: just after
     * the last sentence end (. ! ? or a line break, with any closing quotes
     * or brackets and the spaces after it) before [position].
     */
    fun startOfSentence(text: String, position: Int): Int {
        val pos = position.coerceIn(0, text.length)
        var i = pos - 1
        while (i >= 0) {
            val c = text[i]
            if (c == '\n' || ((c == '.' || c == '!' || c == '?' || c == '…') && endsSentence(text, i, pos))) {
                var start = i + 1
                while (start < pos && (text[start] in CLOSERS)) start++
                while (start < pos && text[start].isWhitespace()) start++
                return start
            }
            i--
        }
        return 0
    }

    private val CLOSERS = setOf('"', '\'', ')', ']', '”', '’', '»')

    /** A terminator ends a sentence when what follows it (before [limit]) is a space or a closer then a space. */
    private fun endsSentence(text: String, index: Int, limit: Int): Boolean {
        var j = index + 1
        while (j < limit && text[j] in CLOSERS) j++
        return j < limit && text[j].isWhitespace()
    }
}

/**
 * The saved recovery state, in the app's encrypted preferences (it names the
 * chat). Every call is safe to make on any thread and never throws.
 */
object HandsFreeRecoveryStore {
    private const val STORE = "hands_free_recovery"
    private const val KEY = "state"

    private val lock = Any()
    private var generation = 0L
    private val sessionVersions = HashMap<Pair<String, String>, Long>()
    private val chatVersions = HashMap<String, Long>()
    private val writes = java.util.concurrent.Executors.newSingleThreadExecutor()
    fun later(write: () -> Unit) { writes.execute { runCatching(write) } }
    /** Clears invalidate work already queued, before that work can recreate recovery. */
    fun laterFor(chatId: String, sessionId: String? = null, write: () -> Unit) {
        val stamp = synchronized(lock) { Triple(generation, chatVersions[chatId] ?: 0L, sessionVersions[chatId to sessionId.orEmpty()] ?: 0L) }
        writes.execute { synchronized(lock) {
            if (stamp == Triple(generation, chatVersions[chatId] ?: 0L, sessionVersions[chatId to sessionId.orEmpty()] ?: 0L)) runCatching(write)
        } }
    }
    private fun prefs(context: Context) = org.teslasoft.assistant.preferences.SecurePrefs.get(context.applicationContext, STORE)
    fun read(context: Context): HandsFreeRecoveryState? = synchronized(lock) {
        try { HandsFreeRecoveryState.decode(prefs(context).getString(KEY, null)) } catch (_: Throwable) { null }
    }
    fun started(context: Context, chatId: String, chatName: String, sessionId: String = java.util.UUID.randomUUID().toString()) = synchronized(lock) {
        sessionVersions[chatId to sessionId] = (sessionVersions[chatId to sessionId] ?: 0L) + 1L
        write(context, HandsFreeRecoveryState(chatId, chatName, ownerSessionId = sessionId), synchronous = true)
    }
    fun reading(context: Context, chatId: String, readback: HandsFreeRecoveryState.Readback, sessionId: String? = null) = synchronized(lock) {
        val current = read(context)?.takeIf { it.chatId == chatId && (sessionId == null || it.ownerSessionId == sessionId) } ?: return
        if (current.readback == readback) return
        write(context, current.copy(readback = readback), synchronous = false)
    }
    fun readingEnded(context: Context, chatId: String, sessionId: String? = null) = synchronized(lock) {
        val current = read(context)?.takeIf { it.chatId == chatId && (sessionId == null || it.ownerSessionId == sessionId) && it.readback != null } ?: return
        write(context, current.copy(readback = null), synchronous = false)
    }
    fun clear(context: Context) = synchronized(lock) {
        generation++
        try { prefs(context).edit().remove(KEY).commit() } catch (_: Throwable) { }
    }
    fun clearFor(context: Context, chatId: String, sessionId: String? = null) = synchronized(lock) {
        if (sessionId == null) chatVersions[chatId] = (chatVersions[chatId] ?: 0L) + 1L
        else sessionVersions[chatId to sessionId] = (sessionVersions[chatId to sessionId] ?: 0L) + 1L
        val state = read(context)
        if (state?.chatId == chatId && (sessionId == null || state.ownerSessionId == sessionId)) prefs(context).edit().remove(KEY).commit()
        Unit
    }
    fun consume(context: Context, interruptionId: String): Boolean = synchronized(lock) {
        val current = read(context) ?: return false
        if (current.interruptionId != interruptionId || !current.recovers) return false
        clear(context)
        true
    }
    fun announce(context: Context, interruptionId: String, post: () -> Unit) = synchronized(lock) {
        val current = read(context)?.takeIf { it.interruptionId == interruptionId && it.recovers && !it.notified } ?: return
        post()
        write(context, current.copy(notified = true), synchronous = true)
    }
    fun markNotified(context: Context) = synchronized(lock) {
        val current = read(context) ?: return
        write(context, current.copy(notified = true), synchronous = true)
    }
    /** Cancels automatic recovery for this interruption; never touches chat content. */
    fun dismissed(context: Context, interruptionId: String? = null) = synchronized(lock) {
        val current = read(context)?.takeIf { interruptionId == null || it.interruptionId == interruptionId } ?: return
        write(context, current.copy(dismissed = true), synchronous = true)
    }
    fun chatsRemoved(context: Context, chatIds: Set<String>?) = synchronized(lock) {
        if (chatIds == null) clear(context) else chatIds.forEach { clearFor(context, it) }
    }

    private fun write(context: Context, state: HandsFreeRecoveryState, synchronous: Boolean) {
        try {
            val editor = prefs(context).edit().putString(KEY, state.encode())
            if (synchronous) editor.commit() else editor.apply()
        } catch (_: Throwable) { }
    }
}
