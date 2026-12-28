/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.damaged

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.SnapshotRegistry
import org.teslasoft.assistant.preferences.backup.ChatRestoreManager
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.preferences.username.DefaultUsernameFill
import java.io.File
import java.security.MessageDigest

/**
 * Repair of the chats in the Damaged Chat Files log (owner rulings, Oct 12
 * 2026). Try Repair works on every damaged chat at once, with no backup
 * step asked of the user, and a chat
 * replacement from a backup uses the same per-chat transaction.
 *
 * Every attempt first copies the chat's file into the preserved-copies
 * folder and verifies the copy byte for byte; nothing is changed when that
 * copy cannot be made. The original is never the only copy at risk, and no
 * readable message is ever given up: recovered or backup messages are merged
 * into the chat's current readable messages, never put in their place.
 *
 * Direct repair methods:
 *  - reading the chat again: a chat whose saved contents could not be
 *    decrypted is repaired when they read correctly now (a passing glitch);
 *  - recovering messages: a chat whose contents could not be parsed was
 *    already saved aside and reset; every complete, valid message in that
 *    saved copy is merged back into the chat.
 * A chat is irreparable only when these were tried and failed. Open chats,
 * locked storage, a restore in progress or a failed save leave the chat
 * untouched and in the log, to be tried again.
 */
object DamagedChatRepair {

    data class Result(val repaired: Set<String>, val remaining: Set<String>)

    private enum class Outcome { REPAIRED, FAILED, NOT_ATTEMPTED }

    private val messagesType = object : TypeToken<ArrayList<HashMap<String, Any>>>() {}.type

    /** Try Repair: every damaged chat in the log. */
    fun repairAll(context: Context): Result {
        val targets = DamagedChatLog.activeDetections(context).flatMap { d -> d.chats.map { it.chatId } }.distinct()
        return finish(context, targets.associateWith { repairOne(context, it) })
    }

    /** The same direct repair as Try Repair, for [chatIds] only: used when
     *  the Memory Scanner finds a damaged chat (owner decision, Stage 6A
     *  question 9). The log records the result exactly as Try Repair does. */
    fun repairChats(context: Context, chatIds: Collection<String>): Result =
        finish(context, chatIds.distinct().associateWith { repairOne(context, it) })

    /** A replacement from a backup for [replacements] (chat id to the backup
     *  copy's messages); other damaged chats are not touched. */
    fun replaceFromBackup(context: Context, replacements: Map<String, List<HashMap<String, Any>>>): Result =
        finish(context, replacements.mapValues { (id, messages) -> replaceOne(context, id, messages) })

    internal fun replaceSelected(
        context: Context, ids: List<String>, load: (String) -> List<HashMap<String, Any>>?
    ): Result = finish(context, ids.associateWith { id ->
        val messages = try { load(id) } catch (_: Exception) { null }
        if (messages == null) Outcome.NOT_ATTEMPTED else replaceOne(context, id, messages)
    })

    private fun finish(context: Context, outcomes: Map<String, Outcome>): Result {
        val repaired = outcomes.filterValues { it == Outcome.REPAIRED }.keys
        DamagedChatLog.markIrreparable(context, outcomes.filterValues { it == Outcome.FAILED }.keys)
        // A verified repair stays in the log as resolved repair history.
        DamagedChatLog.markRepaired(context, repaired)
        return Result(repaired, outcomes.keys - repaired)
    }

    private fun repairOne(context: Context, chatId: String): Outcome {
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val preserved = prepare(context, chatId) ?: return Outcome.NOT_ATTEMPTED
            val chats = ChatPreferences.getChatPreferences()
            val operation = DamagedChatLog.operationFor(context, chatId) ?: DamagedChatOperation.OPENING_A_CHAT
            val current = chats.getChatByIdResult(context, chatId, operation)
            val damagedOriginal = current.state == ChatStorageHealth.ReadState.CORRUPT &&
                !ChatStorageAuthority.legacy(context)
            if (current.state == ChatStorageHealth.ReadState.LOCKED) return Outcome.NOT_ATTEMPTED
            if (!damagedOriginal && !ChatStorageHealth.isAuthoritative(current.state)) return Outcome.FAILED
            // Reads correctly now. A chat reset after a parse failure still
            // has its saved-aside contents to recover.
            // Saved copies an earlier successful repair already merged are
            // kept on disk but not replayed, so a message deleted since then
            // is never brought back.
            val consumed = consumedCopies(context)
            val savedCopies = SnapshotRegistry.entries(context)
                .filter { it.chatId == chatId && it.origin == SnapshotRegistry.ORIGIN_CORRUPT_JSON && it.id !in consumed }
                .sortedBy { it.createdAt }
            if (savedCopies.isEmpty() && !damagedOriginal) return Outcome.REPAIRED
            var merged = if (damagedOriginal) salvageOriginal(context, chatId) else current.messages
            var recoveredAny = damagedOriginal && merged.isNotEmpty()
            for (copy in savedCopies) {
                val prefs = SecurePrefs.get(context, copy.snapshotName)
                if (SecurePrefs.isLockedName(copy.snapshotName)) return Outcome.NOT_ATTEMPTED
                val recovered = DamagedChatSalvage.salvage(
                    try { prefs.getString("chat", null) } catch (_: Exception) { null }
                )
                if (recovered.isNotEmpty()) recoveredAny = true
                merged = DamagedChatSalvage.merge(recovered, merged)
            }
            if (!recoveredAny) return Outcome.FAILED
            val outcome = if (!damagedOriginal && merged.size == current.messages.size) {
                Outcome.REPAIRED // everything recovered is already in the chat
            } else {
                writeVerified(context, chatId, operation, ArrayList(merged), rollbackTo = if (damagedOriginal) null else current.messages, preserved)
            }
            // The chat leaves the log only once its saved copies are durably
            // recorded as used; otherwise it stays to be tried again.
            if (outcome == Outcome.REPAIRED && !markConsumed(context, savedCopies.map { it.id })) {
                Outcome.NOT_ATTEMPTED
            } else {
                outcome
            }
        }
    }

    private fun salvageOriginal(context: Context, id: String) = try {
        DamagedChatSalvage.salvage(LegacyChatSource(context, isolatedReads = true).snapshot(id).json)
    } catch (_: Exception) { emptyList<HashMap<String, Any>>() }

    private fun replaceOne(context: Context, chatId: String, backupMessages: List<HashMap<String, Any>>): Outcome {
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val preserved = prepare(context, chatId) ?: return Outcome.NOT_ATTEMPTED
            val chats = ChatPreferences.getChatPreferences()
            val operation = DamagedChatLog.operationFor(context, chatId) ?: DamagedChatOperation.OPENING_A_CHAT
            val current = chats.getChatByIdResult(context, chatId, operation)
            val readable = ChatStorageHealth.isAuthoritative(current.state)
            if (current.state == ChatStorageHealth.ReadState.LOCKED) return Outcome.NOT_ATTEMPTED
            // Saved-aside contents not yet used by a repair are merged in too,
            // then recorded as used, so a later repair never replays them and
            // brings back messages deleted after this replacement.
            val consumed = consumedCopies(context)
            val savedCopies = SnapshotRegistry.entries(context)
                .filter { it.chatId == chatId && it.origin == SnapshotRegistry.ORIGIN_CORRUPT_JSON && it.id !in consumed }
                .sortedBy { it.createdAt }
            val original = when {
                readable -> current.messages
                !ChatStorageAuthority.legacy(context) && current.state == ChatStorageHealth.ReadState.CORRUPT ->
                    salvageOriginal(context, chatId)
                else -> emptyList()
            }
            var merged = DamagedChatSalvage.merge(backupMessages, original)
            for (copy in savedCopies) {
                val prefs = SecurePrefs.get(context, copy.snapshotName)
                if (SecurePrefs.isLockedName(copy.snapshotName)) return Outcome.NOT_ATTEMPTED
                val recovered = DamagedChatSalvage.salvage(
                    try { prefs.getString("chat", null) } catch (_: Exception) { null }
                )
                merged = DamagedChatSalvage.merge(recovered, merged)
            }
            if (!readable) {
                // The unreadable contents are preserved (verified copy above);
                // this explicit replacement is what lifts the write block.
                ChatStorageHealth.clearReadFailure(context, "chat_$chatId")
            }
            val outcome = writeVerified(context, chatId, operation, merged, rollbackTo = if (readable) current.messages else null, preserved)
            if (outcome == Outcome.REPAIRED && !markConsumed(context, savedCopies.map { it.id })) {
                Outcome.NOT_ATTEMPTED
            } else {
                outcome
            }
        }
    }

    /**
     * Saves [messages] and reads them back. On a mismatch the chat is put back
     * as it was: through a normal save of the readable [rollbackTo] contents
     * when that save succeeds and reads back exactly; otherwise (unreadable
     * before, or the undo itself blocked or failed) the verified copy is
     * written back over the file and writes stay blocked. A failed attempt is
     * not proof the chat cannot be repaired, so it is left to be tried again.
     */
    private fun writeVerified(
        context: Context,
        chatId: String,
        operation: DamagedChatOperation,
        messages: ArrayList<HashMap<String, Any>>,
        rollbackTo: ArrayList<HashMap<String, Any>>?,
        preserved: Preserved
    ): Outcome {
        if (saveAndVerify(context, chatId, operation, messages)) return Outcome.REPAIRED
        // A database repair compares every message and typed value before commit.
        // The original preference file is evidence, never a rollback destination.
        if (!ChatStorageAuthority.legacy(context))
            return Outcome.NOT_ATTEMPTED
        val undone = rollbackTo != null && saveAndVerify(context, chatId, operation, rollbackTo)
        if (!undone) {
            // Writes stay blocked whether or not the copy went back; when it
            // did not, the verified copy is still kept in saved copies.
            restoreOriginal(context, "chat_$chatId", preserved.copy)
            ChatStorageHealth.recordReadFailure(context, "chat_$chatId", null)
        }
        return Outcome.NOT_ATTEMPTED
    }

    private fun saveAndVerify(
        context: Context,
        chatId: String,
        operation: DamagedChatOperation,
        messages: ArrayList<HashMap<String, Any>>
    ): Boolean {
        val chats = ChatPreferences.getChatPreferences()
        if (chats.repairHistory(context, chatId, messages) != ChatStorageHealth.WriteOutcome.OK) {
            return false
        }
        // Database writes already verified exact serialized payloads and typed
        // values inside the transaction. Parsing the result again would coerce
        // integral message numbers to Double and produce a false mismatch.
        if (!ChatStorageAuthority.legacy(context)) return true
        val back = chats.getChatByIdResult(context, chatId, operation)
        return ChatStorageHealth.isAuthoritative(back.state) &&
            Gson().toJson(back.messages) == Gson().toJson(messages)
    }

    private const val STATE_FILE = "damaged_chat_repair"
    private const val KEY_CONSUMED = "consumed_saved_copies"

    private fun consumedCopies(context: Context): Set<String> = try {
        context.applicationContext.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
            .getStringSet(KEY_CONSUMED, null).orEmpty().toSet()
    } catch (_: Exception) {
        emptySet()
    }

    private fun markConsumed(context: Context, ids: List<String>): Boolean {
        if (ids.isEmpty()) return true
        return try {
            val prefs = context.applicationContext.getSharedPreferences(STATE_FILE, Context.MODE_PRIVATE)
            prefs.edit().putStringSet(KEY_CONSUMED, HashSet(consumedCopies(context) + ids)).commit()
        } catch (_: Exception) {
            false
        }
    }

    /** The verified copy taken before a change; [copy] is null when the
     *  chat had no file, so there was nothing to lose. */
    private class Preserved(val copy: File?)

    /** Null unless the chat may be changed: it still exists (listed, or a new
     *  chat not yet in the list), is not open on
     *  screen, no restore is running, and its file was copied aside and
     *  verified byte for byte. */
    private fun prepare(context: Context, chatId: String): Preserved? {
        if (PortableRestoreProcessGate.blocksCurrentProcess(context)) return null
        // An unfinished chat restore would copy its staged chats over this
        // one on the next start, undoing the repair.
        if (ChatRestoreManager.hasPendingRecovery(context)) return null
        if (DefaultUsernameFill.isOpen(chatId)) return null
        val listed = ChatPreferences.getChatPreferences().getChatListResult(context, includeFirstMessage = false)
        if (!ChatStorageHealth.isAuthoritative(listed.state)) return null
        if (listed.chats.none { ChatPreferences.storedChatId(it) == chatId } &&
            !DamagedChatLog.isProvisional(context, chatId)
        ) return null
        return preserveVerified(context, "chat_$chatId")
    }

    private fun preserveVerified(context: Context, name: String): Preserved? = try {
        val source = SecurePrefs.encryptedFile(context, name)
        if (!source.exists()) {
            Preserved(null)
        } else {
            val dir = SecurePrefs.recoveryDir(context)
            if (!dir.exists() && !dir.mkdirs()) {
                null
            } else {
                val copy = File(dir, "${source.nameWithoutExtension}.${SnapshotRegistry.uniqueSuffix()}.xml")
                source.copyTo(copy, overwrite = false)
                if (sha256(source).contentEquals(sha256(copy))) {
                    SnapshotRegistry.record(context, copy.name, name, SnapshotRegistry.ORIGIN_PRE_REPAIR, "before_repair")
                    Preserved(copy)
                } else {
                    copy.delete()
                    null
                }
            }
        }
    } catch (_: Exception) {
        null
    }

    /** Puts the chat's file back exactly as it was and reports whether it
     *  verifiably is. The copy is written to a temporary file beside the
     *  chat's file, checked byte for byte, and only then renamed over it, so
     *  the live file is never left half-written; the result is checked again
     *  after the rename. When the chat had no file, the attempt's file is
     *  removed. The verified copy itself is always kept. */
    private fun restoreOriginal(context: Context, name: String, copy: File?): Boolean = try {
        val target = SecurePrefs.encryptedFile(context, name)
        val restored = if (copy == null) {
            !target.exists() || target.delete()
        } else {
            val expected = sha256(copy)
            (1..2).any { restoreOnce(copy, target, expected) }
        }
        SecurePrefs.invalidateCache(listOf(name))
        restored
    } catch (_: Exception) {
        false
    }

    private fun restoreOnce(copy: File, target: File, expected: ByteArray): Boolean = try {
        val temp = File(target.parentFile, "${target.name}.restore")
        copy.copyTo(temp, overwrite = true)
        val placed = sha256(temp).contentEquals(expected) && temp.renameTo(target)
        if (!placed) temp.delete()
        placed && sha256(target).contentEquals(expected)
    } catch (_: Exception) {
        false
    }

    private fun sha256(file: File): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest()
    }

    /** The messages of a backup chat (its stored JSON list). */
    fun parseMessages(json: String): List<HashMap<String, Any>>? = try {
        Gson().fromJson<ArrayList<HashMap<String, Any>>>(json, messagesType)
    } catch (_: Exception) {
        null
    }
}
