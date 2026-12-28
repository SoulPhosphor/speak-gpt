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

package org.teslasoft.assistant.preferences

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.*
import org.teslasoft.assistant.preferences.documents.LocalDocuments
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.teslasoft.assistant.preferences.damaged.DamagedChatCause
import org.teslasoft.assistant.preferences.damaged.DamagedChatLog
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.imagegen.ImageGenerationJobRegistry
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogStore
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexJournal
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.chatsearch.SearchableMessageProjection
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.backup.portable.PortableRestoreProcessGate
import org.teslasoft.assistant.util.Hash
import java.lang.Exception
import java.lang.reflect.Type
import androidx.core.content.edit
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.conversation.PendingConversationCommitResult

class ChatPreferences private constructor() {
    companion object {
        private var preferences: ChatPreferences? = null

        /** Existing IDs are authoritative. The fallback only reads legacy entries
         *  with no ID; it never rewrites or migrates them. */
        fun storedChatId(chat: Map<String, String>): String =
            chat["id"] ?: Hash.hash(chat["name"].toString())

        internal fun chatNameForId(
            chats: List<Map<String, String>>,
            chatId: String
        ): String = chats.firstOrNull { storedChatId(it) == chatId }
            ?.get("name")
            .orEmpty()

        internal fun hasChatTitle(
            chats: List<Map<String, String>>,
            title: String,
            excludingChatId: String? = null
        ): Boolean = chats.any {
            storedChatId(it) != excludingChatId && it["name"] == title
        }

        /** The internal placeholder title a chat carries until it is auto-titled.
         *  Displayed as "Untitled chat"; interchangeable, so a collision may be
         *  renumbered instead of refusing to save the conversation. */
        internal val AUTONAME_PLACEHOLDER = Regex("^_autoname_\\d+$")

        internal fun nextAutonameNumber(chats: List<Map<String, String>>): String {
            var number = 1
            while (chats.any { it["name"] == "_autoname_$number" }) number++
            return number.toString()
        }

        fun getChatPreferences() : ChatPreferences {
            if (preferences == null) preferences = ChatPreferences()
            return preferences!!
        }

        /**
         * The Logger channel the corrupt-data preservation notice is written
         * to. It used to pass "error", which is NOT one of Logger's channels
         * (crash/event/memory/performance) so the notice was silently dropped
         * by `Logger.log`'s unknown-type guard. The user-facing Error Log
         * (the "crash" channel) is the semantically correct home for a
         * data-integrity notice. Exposed so a test can assert it is a real
         * persistent channel — see LoggerTypeTest.
         */
        const val CORRUPT_DATA_LOG_TYPE = "crash"
        const val CHAT_CONTENT_MODIFIED_AT_KEY = "content_modified_at"

        /**
         * The single monitor every chat-list read-modify-write holds — both
         * the normal mutations here (add/delete/pin/timestamp/rename) and
         * the startup outage reconciliation's list merge
         * (SecurePrefs.reconcileOutageAtStartup passes this same object into
         * OutageReconciler). Without it, a list write landing between the
         * merge's verify and its outage-file delete could permanently erase
         * freshly reconciled entries, stranding their histories invisibly.
         * Lock ordering: this monitor may be held while taking
         * RenameJournal's monitor (editChat does), never the reverse —
         * RenameJournal.reconcile reads the list without mutating it and
         * takes no list lock.
         */
        @JvmField val CHAT_LIST_LOCK = Any()
    }

    /** Result of a chat-list read: the caller-visible storage state plus
     *  the entries (empty unless state is OK). LOCKED/CORRUPT/FAILED must
     *  never be treated as "no chats exist" — that is the exact masquerade
     *  Round 4 exists to end. */
    data class ChatListResult(
        val state: ChatStorageHealth.ReadState,
        val chats: ArrayList<HashMap<String, String>>
    )

    /** Result of a chat-history read; same contract as [ChatListResult]. */
    data class ChatHistoryResult(
        val state: ChatStorageHealth.ReadState,
        val messages: ArrayList<HashMap<String, Any>>
    )

    /**
     * Called when a stored JSON blob fails to parse. Copies the raw payload
     * into a timestamped backup preferences file (committed synchronously)
     * and resets the original slot, so the next save can no longer overwrite
     * the only remaining copy of the data. Previously a parse failure was
     * silently turned into an empty list and the corrupt-but-recoverable
     * data was destroyed by the next save.
     *
     * @return true if a backup was made (i.e. there was real data to save).
     */
    private fun preserveCorruptData(context: Context, prefsName: String, key: String, raw: String?, what: String): Boolean {
        if (raw.isNullOrBlank() || raw == "[]" || raw == "null") return false

        val backupName = "${prefsName}_corrupt_${SnapshotRegistry.uniqueSuffix()}"
        SecurePrefs.get(context, backupName)
            .edit(commit = true) { putString(key, raw) }
        SnapshotRegistry.record(
            context, backupName, prefsName,
            SnapshotRegistry.ORIGIN_CORRUPT_JSON, "unparseable_json"
        )
        // Reset only after the backup is committed.
        SecurePrefs.get(context, prefsName)
            .edit(commit = true) { putString(key, "[]") }

        Logger.log(
            context, CORRUPT_DATA_LOG_TYPE, "ChatPreferences", "error",
            "Stored $what failed to parse. The raw data was preserved in the encrypted preferences file $backupName and the broken entry was reset."
        )

        Handler(Looper.getMainLooper()).post {
            try {
                Toast.makeText(
                    context.applicationContext,
                    "Stored $what was corrupted. A backup copy was kept on the device (see event log).",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: Exception) { /* notification is best-effort */ }
        }

        return true
    }

    /**
     * Phase 3 storage-only cleanup. Visible chat-list/folder metadata is
     * removed by ChatNavigationRepository before this runs. Keeping this
     * operation free of UI and name lookups makes every deletion caller go
     * through the shared ownership/Lock decision coordinator.
     */
    internal fun cleanupDeletedChatData(context: Context, chatId: String): Boolean {
        if (chatId.isBlank()) return false
        ChatListIndex.chatDeleted(context, chatId)
        val historyName = "chat_$chatId"
        val settingsName = "settings.$chatId"
        return try {
            val history = if (ChatStorageAuthority.legacy(context)) SecurePrefs.get(context, historyName) else null
            val settings = SecurePrefs.get(context, settingsName)
            if ((history != null && SecurePrefs.isLockedName(historyName)) || SecurePrefs.isLockedName(settingsName)) {
                return false
            }
            org.teslasoft.assistant.util.summarizer.SummarizerControllerRegistry.cancel(chatId)
            val documentsCleared = LocalDocuments.cleanup(context, chatId)
            val historyCleared = history?.edit()?.clear()?.commit() ?: true
            val settingsCleared = settings.edit().clear().commit()
            val includesCleared = org.teslasoft.assistant.preferences.includes.ImageImporter
                .deleteChatImagesForDeletion(context, chatId)
            val pdfsCleared = org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
                .deleteChatPdfs(context, chatId)
            if (historyCleared) ChatStorageHealth.clearReadFailure(context, historyName)
            if (settingsCleared) ChatStorageHealth.clearReadFailure(context, settingsName)
            historyCleared && settingsCleared && includesCleared && pdfsCleared && documentsCleared
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Retrieves a list of all available chats.
     *
     * @param context The context of the application.
     * @return An ArrayList of HashMap objects, where each HashMap represents a chat with key-value pairs for the chat name and ID.
     */
    /**
     * Result-typed chat-list read (Round 4 correction). LOCKED and CORRUPT
     * come back as explicit states with an empty payload — callers that make
     * decisions on the list (rename reconciliation, backfill, export, UI
     * gates) must check the state; only OK/EMPTY/MISSING are authoritative
     * views of what exists (ChatStorageHealth.isAuthoritative).
     */
    fun getChatListResult(context: Context, includeFirstMessage: Boolean = true): ChatListResult {
        if (!ChatStorageAuthority.legacy(context)) return HistoryStorage.list(context, includeFirstMessage)
        val settings: SharedPreferences = SecurePrefs.get(context, "chat_list")
        if (SecurePrefs.isLockedName("chat_list")) {
            return ChatListResult(ChatStorageHealth.ReadState.LOCKED, arrayListOf())
        }

        val keyPresent = try { settings.contains("data") } catch (_: Exception) { true }
        val json = try {
            settings.getString("data", "[]")
        } catch (e: Exception) {
            // The stored value exists but cannot be DECRYPTED — a different
            // state from a parse failure of decrypted JSON (handled below).
            // Preserve the ciphertext file before any later save can replace
            // the only copy, record the unreadable state persistently, and
            // surface CORRUPT — never plain empty.
            onUndecryptableValue(context, "chat_list", "chat list", e)
            return ChatListResult(ChatStorageHealth.ReadState.CORRUPT, arrayListOf())
        }
        ChatStorageHealth.clearReadFailure(context, "chat_list")

        val gson = Gson()
        val type: Type = TypeToken.getParameterized(ArrayList::class.java, HashMap::class.java).type
        var list: ArrayList<HashMap<String, String>>? = try {
            @Suppress("UNCHECKED_CAST")
            gson.fromJson<Any>(json, type) as ArrayList<HashMap<String, String>>
        } catch (e: Exception) {
            preserveCorruptData(context, "chat_list", "data", json, "chat list")
            return ChatListResult(ChatStorageHealth.ReadState.CORRUPT, arrayListOf())
        }

        // Bugfix for R8 minifier, yes It make no sense for regular programmer, but it's a bug in R8 minifier
        if (list == null) list = arrayListOf()

        val state = ChatStorageHealth.readStateFor(
            locked = false, decryptFailed = false, parseFailed = false,
            keyPresent = keyPresent, hasEntries = list.isNotEmpty()
        )
        if (list.isEmpty()) return ChatListResult(state, arrayListOf())

        // Computing first_message reads and parses each chat's ENTIRE history —
        // O(all conversations on the device). Only the chat-list UI displays it.
        // Callers that need just the list's state or its id/metadata (the
        // auto-export availability gate, rename recovery, the one-time backfill)
        // pass includeFirstMessage = false and skip that whole-store parse. It
        // is load-bearing: this loop used to run on EVERY app start via the
        // export's availability check on the background thread, contending with
        // the main thread's own list load on the encrypted-prefs monitor and
        // freezing the UI past the ANR threshold once histories grew large.
        if (includeFirstMessage) {
            for (chat in list) {
                val messagesList = getChatById(context, storedChatId(chat), DamagedChatOperation.CHAT_LIST)

                if (messagesList.isNotEmpty()) {
                    val firstMessage = messagesList[0]["message"].toString()
                    chat["first_message"] = firstMessage
                } else {
                    chat["first_message"] = "No messages yet."
                }

                // Mark chats whose only reply so far failed so the row shows
                // the error avatar instead of the Companion picture/glyph.
                // Computed here (this loop already parses each chat's history)
                // so the list read carries it with no extra store parse.
                chat["no_good_reply"] =
                    if (MessageCompletionState.chatShowsErrorAvatar(messagesList)) "true" else "false"
            }
        }

        return ChatListResult(state, list)
    }

    /**
     * Legacy list read. Delegates to [getChatListResult] and returns only
     * the payload — safe ONLY for display paths that sit behind the
     * locked-storage UI gates (MainActivity/ChatActivity redirect to the
     * locked screen before any of them run). Anything that DECIDES based on
     * emptiness must call [getChatListResult] and check the state.
     */
    fun getChatList(context: Context) : ArrayList<HashMap<String, String>> =
        getChatListResult(context).chats

    /**
     * Chat-list metadata only. Mutations and id/name lookups must use this path:
     * asking for display previews would synchronously parse every chat history.
     */
    private fun getChatMetadataList(context: Context): ArrayList<HashMap<String, String>> =
        getChatListResult(context, includeFirstMessage = false).chats

    fun switchPinState(context: Context, chatId: String) {
        if (chatWriteBlocked(context, "chat_list", "pin or unpin a chat")) return
        synchronized(CHAT_LIST_LOCK) {
            val list = getChatMetadataList(context)

            for (map in list) {
                if (storedChatId(map) == chatId) {
                    if (map["pinned"] == "true") {
                        map["pinned"] = "false"
                    } else {
                        map["pinned"] = "true"
                    }
                    break
                }
            }

            ChatListStorage.get(context).edit().rows(list).commit(async = true)
        }
    }

    /** Preserve the creation date separately from the mutable sort timestamp. */
    fun rememberChatStartDate(context: Context, chatId: String, startedAt: Long?) {
        if (startedAt == null || startedAt <= 0 || chatWriteBlocked(context, "chat_list", "save chat start date")) return
        synchronized(CHAT_LIST_LOCK) {
            val list = getChatMetadataList(context)
            val row = list.firstOrNull { storedChatId(it) == chatId } ?: return
            if (row["created_at"]?.toLongOrNull()?.let { it > 0 } == true) return
            row["created_at"] = startedAt.toString()
            ChatListStorage.get(context).edit().rows(list).commit(async = true)
        }
    }

    /**
     * The one-time fill of start dates for chats saved before chats recorded
     * one when created. Saves every missing date that [startedAt] knows in one
     * write. Returns true when no chat is left waiting for its date; a chat
     * whose date [startedAt] cannot tell yet (null) is filled on a later pass.
     */
    fun fillMissingStartDates(context: Context, startedAt: (String) -> StartDate?): Boolean {
        if (chatWriteBlocked(context, "chat_list", "save chat start dates")) return false
        synchronized(CHAT_LIST_LOCK) {
            val result = getChatListResult(context, includeFirstMessage = false)
            if (!ChatStorageHealth.isAuthoritative(result.state)) return false
            val fill = applyStartDates(result.chats, startedAt)
            if (fill.changed && !ChatListStorage.get(context).edit().rows(result.chats).commit()
            ) return false
            return !fill.waiting
        }
    }

    class StartDateFill(val changed: Boolean, val waiting: Boolean)

    /** Sets the start date of each row that has none and whose date is known. */
    internal fun applyStartDates(
        rows: List<HashMap<String, String>>,
        startedAt: (String) -> StartDate?
    ): StartDateFill {
        var waiting = false
        var changed = false
        for (row in rows) {
            if (row["created_at"]?.toLongOrNull()?.let { it > 0 } == true) continue
            when (val date = startedAt(storedChatId(row))) {
                null -> waiting = true
                is StartDate.Known -> {
                    row["created_at"] = date.millis.toString()
                    changed = true
                }
                StartDate.None -> Unit
            }
        }
        return StartDateFill(changed, waiting)
    }

    /** What a chat's own messages say about its start date. */
    sealed class StartDate {
        data class Known(val millis: Long) : StartDate()
        /** The chat has no dated message, so there is nothing to save. */
        object None : StartDate()
    }

    fun putTimestampToChatById(context: Context, chatId: String) {
        val timestamp = System.currentTimeMillis().toString()

        putMetadataToChatById(context, chatId, "timestamp", timestamp)
    }

    // A legacy rename may change the chat ID. This opaque key travels with the
    // row and is never derived from the title, copied into messages or reused.
    internal fun documentOwner(context: Context, chatId: String, create: Boolean,
                               allowPending: Boolean = false): String? =
        synchronized(CHAT_LIST_LOCK) {
            val result = getChatListResult(context, includeFirstMessage = false)
            if (!ChatStorageHealth.isAuthoritative(result.state)) return@synchronized null
            val matches = result.chats.filter { storedChatId(it) == chatId }
            if (matches.isEmpty()) {
                val settings = SecurePrefs.get(context, "settings.$chatId")
                if (!settings.getBoolean(ConversationMode.PENDING_KEY, false)) return@synchronized null
                val key = LocalDocuments.draftKey(chatId)
                val existing = settings.getString(key, null)
                if (existing != null) return@synchronized existing.takeIf { value ->
                    value.isNotBlank() && result.chats.none { it[LocalDocuments.OWNER] == value }
                }
                if (!create || !allowPending || chatWriteBlocked(context, "settings.$chatId", "save a document"))
                    return@synchronized null
                val owner = java.util.UUID.randomUUID().toString()
                return@synchronized owner.takeIf {
                    PreferenceCommitRollback.commit(settings, settings.edit().putString(key, owner), setOf(key))
                }
            }
            val row = matches.singleOrNull() ?: return@synchronized null
            val key = LocalDocuments.OWNER
            val existing = row[key]
            if (existing != null) return@synchronized existing.takeIf {
                it.isNotBlank() && result.chats.count { candidate -> candidate[key] == it } == 1
            }
            if (!create || chatWriteBlocked(context, "chat_list", "save a document")) return@synchronized null
            val owner = java.util.UUID.randomUUID().toString()
            row[key] = owner
            owner.takeIf { ChatListStorage.get(context).edit().rows(result.chats).commit(rollback = true) }
        }

    private fun putMetadataToChatById(context: Context, chatId: String, key: String, value: String) {
        if (chatWriteBlocked(context, "chat_list", "update chat metadata")) return
        synchronized(CHAT_LIST_LOCK) {
            val list = getChatMetadataList(context)

            for (map in list) {
                if (storedChatId(map) == chatId) {
                    map[key] = value
                    break
                }
            }

            ChatListStorage.get(context).edit().rows(list).commit(async = true)
        }
    }

    /**
     * Retrieves all chat messages for a given chat ID.
     *
     * @param context The context of the application.
     * @param chatId The ID of the chat to retrieve messages for.
     * @return An ArrayList of HashMap objects, where each HashMap represents a message with key-value pairs for the message content and sender ID.
     */
    /**
     * Result-typed history read (Round 4 correction) — same contract as
     * [getChatListResult]: LOCKED/CORRUPT are explicit states, never a plain
     * empty conversation. ChatActivity shows the owner-approved "Chat
     * unavailable" state on CORRUPT and blocks saving into that chat.
     */
    fun getChatByIdResult(
        context: Context,
        chatId: String,
        detectedDuring: DamagedChatOperation
    ): ChatHistoryResult {
        // A confirmed message deletion whose save has not landed yet is what
        // the chat now holds; never serve the stored copy it replaced.
        ChatHistoryWriteOrder.shared.beforeRead(chatId)?.let { kept ->
            return ChatHistoryResult(
                ChatStorageHealth.readStateFor(
                    locked = false, decryptFailed = false, parseFailed = false,
                    keyPresent = true, hasEntries = kept.isNotEmpty()
                ),
                kept
            )
        }
        val name = "chat_$chatId"
        if (!ChatStorageAuthority.legacy(context)) return HistoryStorage.read(context, chatId, detectedDuring)
        val chat: SharedPreferences = SecurePrefs.get(context, name)
        if (SecurePrefs.isLockedName(name)) {
            return ChatHistoryResult(ChatStorageHealth.ReadState.LOCKED, arrayListOf())
        }

        val keyPresent = try { chat.contains("chat") } catch (_: Exception) { true }
        val json = try {
            chat.getString("chat", "[]")
        } catch (e: Exception) {
            // Decrypt failure on an open encrypted file (the outer catch here
            // used to swallow this into a silent empty chat, and the next save
            // then overwrote the only ciphertext copy). Preserve the encrypted
            // file first, record the unreadable state, and surface CORRUPT —
            // the chat stays write-blocked until an explicit user action
            // (see chatWriteBlocked) resolves it.
            onUndecryptableValue(context, name, "chat history", e)
            DamagedChatLog.record(context, chatId, detectedDuring, DamagedChatCause.CANNOT_UNLOCK)
            return ChatHistoryResult(ChatStorageHealth.ReadState.CORRUPT, arrayListOf())
        }
        ChatStorageHealth.clearReadFailure(context, name)

        var list: ArrayList<HashMap<String, Any>>? = try {
            val gson = Gson()
            val type: Type = TypeToken.getParameterized(ArrayList::class.java, HashMap::class.java).type
            @Suppress("UNCHECKED_CAST")
            gson.fromJson<Any>(json, type) as ArrayList<HashMap<String, Any>>
        } catch (e: Exception) {
            // The detection is saved first: preserving the data resets the
            // history, after which the damage could not be found again. If
            // the log cannot be saved, the history is left as it is so the
            // next read finds it again.
            if (DamagedChatLog.record(context, chatId, detectedDuring, DamagedChatCause.CONTENTS_DAMAGED)) {
                preserveCorruptData(context, name, "chat", json, "chat history")
            }
            return ChatHistoryResult(ChatStorageHealth.ReadState.CORRUPT, arrayListOf())
        }

        // Bugfix for R8 minifier
        if (list == null) list = arrayListOf()

        val state = ChatStorageHealth.readStateFor(
            locked = false, decryptFailed = false, parseFailed = false,
            keyPresent = keyPresent, hasEntries = list.isNotEmpty()
        )
        return ChatHistoryResult(state, list)
    }

    /** Legacy history read — payload only; see [getChatList]'s contract note. */
    fun getChatById(
        context: Context,
        chatId: String,
        detectedDuring: DamagedChatOperation
    ) : ArrayList<HashMap<String, Any>> =
        getChatByIdResult(context, chatId, detectedDuring).messages

    /** Validates an imported transcript, then routes it through the guarded
     * source/revision commit so Search never has an unobservable import path. */
    fun importChatHistoryJson(context: Context, chatId: String, json: String): Boolean {
        val messages = try {
            val type: Type = TypeToken.getParameterized(ArrayList::class.java, HashMap::class.java).type
            @Suppress("UNCHECKED_CAST")
            (Gson().fromJson<Any>(json, type) as? ArrayList<HashMap<String, Any>>) ?: arrayListOf()
        } catch (_: Exception) { return false }
        return saveChatHistory(context, chatId, messages, synchronous = true) ==
            ChatStorageHealth.WriteOutcome.OK
    }

    /**
     * Shared handling for a value that exists but cannot be decrypted even
     * though its file opened (Keystore valid, ciphertext damaged — storage
     * state distinct from LOCKED and from corrupt-JSON). The ciphertext
     * file is copied aside before anything can overwrite it, the state is
     * recorded durably, and one persistent Error Log line is written per
     * process. Nothing is deleted here, ever — and while the read-failure
     * record stands, every write to this file is refused
     * ([chatWriteBlocked]) so the unreadable value cannot be replaced just
     * because its read presented no messages.
     */
    private fun onUndecryptableValue(context: Context, prefsName: String, what: String, e: Exception) {
        SecurePrefs.preserveEncryptedFileCopy(context, prefsName)
        ChatStorageHealth.recordReadFailure(context, prefsName, e)
        if (ChatStorageHealth.shouldLogOnce("readfail.$prefsName")) {
            Logger.log(
                context, CORRUPT_DATA_LOG_TYPE, "ChatPreferences", "error",
                "Stored $what exists but could not be decrypted. A copy of the encrypted file was preserved on the device; the original was not modified or deleted, and saving to it is paused."
            )
        }
    }

    /**
     * The write gate (Round 4 correction): every chat-content mutation
     * checks it first. Locked storage and preserved-but-unresolved corrupt
     * values are never overwritten; the refusal is logged once per process
     * per file (never silent) and recorded nowhere else — the data already
     * has its journal entry.
     */
    private fun chatWriteBlocked(context: Context, prefsName: String, operation: String): Boolean {
        if (prefsName.startsWith("chat_") && !ChatStorageAuthority.legacy(context))
            return ChatStorageAuthority.current(context) != ChatStorageAuthority.Authority.DATABASE
        SecurePrefs.get(context, prefsName) // classify on first touch
        val locked = SecurePrefs.isLockedName(prefsName)
        val readFailed = prefsName in ChatStorageHealth.readFailureNames(context)
        if (ChatStorageHealth.writeAllowed(locked, readFailed)) return false
        if (ChatStorageHealth.shouldLogOnce("writeblock.$prefsName")) {
            Logger.log(
                context, CORRUPT_DATA_LOG_TYPE, "ChatPreferences", "error",
                "Refused to $operation: storage for '$prefsName' is " +
                    (if (locked) "locked" else "preserved after a failed read") +
                    " and must not be overwritten."
            )
        }
        return true
    }

    /**
     * Guarded history save — THE way chat content is persisted
     * (ChatActivity.saveSettings goes through here). Returns an explicit
     * outcome instead of silently writing into a locked or corrupt slot.
     */
    fun saveChatHistory(
        context: Context,
        chatId: String,
        messages: List<HashMap<String, Any>>,
        synchronous: Boolean = false,
        bookmarkChanged: Boolean = false,
        responseGroupChanged: Boolean = false
    ): ChatStorageHealth.WriteOutcome = persistHistory(context, chatId, messages, synchronous,
        bookmarkChanged, responseGroupChanged, repair = false)

    internal fun repairHistory(context: Context, chatId: String, messages: List<HashMap<String, Any>>) =
        persistHistory(context, chatId, messages, true, false, false, repair = true)

    private fun persistHistory(
        context: Context, chatId: String, messages: List<HashMap<String, Any>>,
        synchronous: Boolean, bookmarkChanged: Boolean, responseGroupChanged: Boolean, repair: Boolean
    ): ChatStorageHealth.WriteOutcome {
        if (!ChatStorageAuthority.legacy(context)) return try {
            ChatSources.withInstalled(context) {
                writeHistory(context, chatId, messages, synchronous, bookmarkChanged, responseGroupChanged, repair)
            }
        } catch (_: Exception) { ChatStorageHealth.WriteOutcome.FAILED }
        return writeHistory(context, chatId, messages, synchronous, bookmarkChanged, responseGroupChanged, repair)
    }

    private fun writeHistory(
        context: Context, chatId: String, messages: List<HashMap<String, Any>>,
        synchronous: Boolean, bookmarkChanged: Boolean, responseGroupChanged: Boolean, repair: Boolean
    ): ChatStorageHealth.WriteOutcome {
        synchronized(CHAT_LIST_LOCK) {
            if (PortableRestoreProcessGate.blocksCurrentProcess(context)) {
                return ChatStorageHealth.WriteOutcome.FAILED
            }
            val name = "chat_$chatId"
            val prefs = if (ChatStorageAuthority.legacy(context)) SecurePrefs.get(context, name) else null
            if (prefs != null && SecurePrefs.isLockedName(name)) {
                chatWriteBlocked(context, name, "save chat history")
                return ChatStorageHealth.WriteOutcome.LOCKED
            }
            if (prefs != null && name in ChatStorageHealth.readFailureNames(context)) {
                chatWriteBlocked(context, name, "save chat history")
                return ChatStorageHealth.WriteOutcome.BLOCKED_CORRUPT
            }
            var rollbackJournal: (() -> Unit)? = null
            return try {
                val values = if (prefs == null) HistoryStorage.values(context, chatId, repair).toMutableMap() else null
                fun previousString(key: String) = prefs?.getString(key, null) ?: values?.get(key) as String?
                assignMessageNumbers(context, chatId, messages)
                val groupFingerprint = org.teslasoft.assistant.conversation.responsegroups.ResponseGroupHistory.fingerprint(messages)
                val previousGroupFingerprint = previousString("response_group_fingerprint")
                val groupChanged = responseGroupChanged || groupFingerprint != previousGroupFingerprint
                if (groupChanged) {
                    val previousType = object : TypeToken<List<HashMap<String, Any>>>() {}.type
                    val previous: List<HashMap<String, Any>> = if (prefs != null)
                        Gson().fromJson<List<HashMap<String, Any>>>(prefs.getString("chat", "[]"), previousType) ?: emptyList()
                    else if (repair && ChatSources.withInstalled(context) { it.getChat(chatId)?.readable == false })
                        emptyList() // values() already verified a corrupt or missing original
                    else {
                        val saved = HistoryStorage.read(context, chatId, DamagedChatOperation.OPENING_A_CHAT)
                        check(ChatStorageHealth.isAuthoritative(saved.state))
                        saved.messages
                    }
                    org.teslasoft.assistant.conversation.responsegroups.ResponseGroupHistory.validateSavedTransition(previous, messages)
                }
                val fingerprint = SearchableMessageProjection.projectionFingerprint(messages)
                val previousFingerprint = previousString(ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY)
                val searchableChanged = fingerprint != previousFingerprint
                val revision = if (searchableChanged) ChatSearchIndexManager.newRevision() else null
                val journal = revision?.let { ChatSearchIndexJournal.get(context) }
                val previousJournalRevision = if (bookmarkChanged || groupChanged) journal?.revision(chatId) else null
                rollbackJournal = {
                    if (revision != null) {
                        if ((bookmarkChanged || groupChanged) && previousJournalRevision != null) journal?.record(chatId, previousJournalRevision)
                        else journal?.clearExact(chatId, revision)
                    }
                }
                if (revision != null && journal?.record(chatId, revision) != true) {
                    if (bookmarkChanged || groupChanged) rollbackJournal.invoke()
                    return ChatStorageHealth.WriteOutcome.FAILED
                }
                val now = System.currentTimeMillis()
                val modifiedAt = if (groupChanged) maxOf(now, Math.addExact(
                    prefs?.getLong(CHAT_CONTENT_MODIFIED_AT_KEY, 0L) ?: values?.get(CHAT_CONTENT_MODIFIED_AT_KEY) as Long? ?: 0L, 1L)) else now
                val committed = if (prefs == null) {
                    checkNotNull(values)
                    if (groupChanged) {
                        if (groupFingerprint == null) values.remove("response_group_fingerprint")
                        else values["response_group_fingerprint"] = groupFingerprint
                    }
                    if (revision != null) {
                        values[ChatSearchIndexManager.SEARCH_REVISION_KEY] = revision
                        values[ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY] = fingerprint
                    }
                    if (revision != null || bookmarkChanged || groupChanged)
                        values[CHAT_CONTENT_MODIFIED_AT_KEY] = modifiedAt
                    HistoryStorage.save(context, chatId, messages, values, repair = repair)
                } else {
                    val editor = prefs.edit().putString("chat", Gson().toJson(messages))
                    if (groupChanged) {
                        if (groupFingerprint == null) editor.remove("response_group_fingerprint")
                        else editor.putString("response_group_fingerprint", groupFingerprint)
                    }
                    if (revision != null) editor
                        .putString(ChatSearchIndexManager.SEARCH_REVISION_KEY, revision)
                        .putString(ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY, fingerprint)
                        .putLong(CHAT_CONTENT_MODIFIED_AT_KEY, modifiedAt)
                    if (bookmarkChanged || groupChanged) editor.putLong(CHAT_CONTENT_MODIFIED_AT_KEY, modifiedAt)
                    if (bookmarkChanged || groupChanged) PreferenceCommitRollback.commit(
                        prefs, editor, setOf(
                            "chat", "response_group_fingerprint", ChatSearchIndexManager.SEARCH_REVISION_KEY,
                            ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY, CHAT_CONTENT_MODIFIED_AT_KEY
                        )
                    ) else if (synchronous || searchableChanged) editor.commit() else {
                        editor.apply()
                        true
                    }
                }
                if (!committed) {
                    rollbackJournal.invoke()
                    ChatStorageHealth.WriteOutcome.FAILED
                } else {
                    if (revision != null) {
                        if (bookmarkChanged || groupChanged) {
                            // The durable bookmark is saved; derived-index work can retry from its journal.
                            runCatching { ChatSearchIndexManager.get(context).scheduleChatRefresh(chatId, revision) }
                        } else ChatSearchIndexManager.get(context).scheduleChatRefresh(chatId, revision)
                    }
                    ChatListIndex.contentChanged(context, chatId)
                    org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatSaved(context, chatId)
                    ChatStorageHealth.WriteOutcome.OK
                }
            } catch (_: Exception) {
                runCatching { rollbackJournal?.invoke() }
                ChatStorageHealth.WriteOutcome.FAILED
            }
        }
    }

    /**
     * Gives new message slots their permanent number ([MessageNumbers]) as
     * they are first saved. The highest number ever assigned is kept in the
     * chat's settings, which travel with its backups. It is updated (in
     * memory at once, on disk without waiting) only when it moves, so a
     * failed history save can only leave a gap, never a reused number.
     */
    /** Gives [messages] their permanent IDs and numbers now, on the caller's
     *  thread, so a snapshot saved later holds the same values as the live rows. */
    internal fun prepareForSave(context: Context, chatId: String, messages: List<HashMap<String, Any>>) {
        MessageIdentity.ensure(messages)
        assignMessageNumbers(context, chatId, messages)
    }

    private fun assignMessageNumbers(context: Context, chatId: String, messages: List<HashMap<String, Any>>) {
        // Already-numbered messages (an imported or restored chat) still
        // raise the counter, so a number is never reused after a deletion.
        if (messages.isEmpty()) return
        val settings = try {
            SecurePrefs.get(context, "settings.$chatId")
        } catch (_: Exception) {
            null
        }
        val stored = try {
            settings?.getLong(MessageNumbers.COUNTER_KEY, 0L) ?: 0L
        } catch (_: Exception) {
            0L
        }
        val highest = MessageNumbers.syncCounter(messages, stored)
        if (highest > stored && settings != null && !SecurePrefs.isLockedName("settings.$chatId")) {
            try {
                settings.edit().putLong(MessageNumbers.COUNTER_KEY, highest).apply()
            } catch (_: Exception) { /* the numbers in the history still hold */ }
        }
    }

    // The upstream fork's clear-chat operations (erase a chat's messages but
    // keep the chat) were removed by owner ruling, July 29 2026: deleting the
    // chat is the only content-removal action.

    /**
     * Generates a unique chat ID for a new chat.
     *
     * @param context The context of the application.
     * @return A unique chat ID as a String.
     */
    fun getAvailableChatId(context: Context) : String {
        var x = 1

        val list = getChatMetadataList(context)

        while (true) {
            var isFound = false
            for (map: HashMap<String, String> in list) {
                if (map["name"] == "New chat $x") {
                    isFound = true
                    break
                }
            }

            if (!isFound) break

            x++
        }

        return x.toString()
    }

    /**
     * Generates a unique chat ID for a new chat.
     *
     * @param context The context of the application.
     * @param prefix The prefix to use for the chat name.
     * @return A unique chat ID as a String.
     */
    fun getAvailableChatIdByPrefix(context: Context, prefix: String) : String {
        var x = 1

        val list = getChatMetadataList(context)

        while (true) {
            var isFound = false
            for (map: HashMap<String, String> in list) {
                if (map["name"] == "$prefix $x") {
                    isFound = true
                    break
                }
            }

            if (!isFound) break

            x++
        }

        return x.toString()
    }

    fun editMessage(context: Context, chatId: String, position: Int, newMessage: String) {
        if (chatWriteBlocked(context, "chat_$chatId", "edit a message")) return
        val list = getChatById(context, chatId, DamagedChatOperation.OPENING_A_CHAT)

        // The position comes from the in-memory adapter list, which can briefly
        // be longer than the persisted list (e.g. a pending turn added in memory
        // before the next save, or after a failed generation). Indexing blindly
        // crashed the whole app with IndexOutOfBoundsException; bail out instead.
        if (position < 0 || position >= list.size) return

        list[position]["message"] = newMessage

        // A user edit finalizes an assistant reply: the user has taken ownership
        // of the text, so it is no longer a truncated fragment. Clear any
        // incomplete completion state (and its diagnostic/error fields) so the
        // message is treated as done everywhere — model context, transcript,
        // export. Harmless on user messages (they never carry state).
        if (list[position]["isBot"] == true &&
            !MessageCompletionState.isComplete(list[position][MessageCompletionState.KEY_STATE]?.toString())
        ) {
            list[position][MessageCompletionState.KEY_STATE] = MessageCompletionState.DONE
            list[position].remove(MessageCompletionState.KEY_STATE_DETAIL)
            list[position].remove(MessageCompletionState.KEY_ERROR_TEXT)
        }

        saveChatHistory(context, chatId, list, synchronous = true)
    }

    fun deleteMessage(context: Context, chatId: String, position: Int) {
        if (chatWriteBlocked(context, "chat_$chatId", "delete a message")) return
        val list = getChatById(context, chatId, DamagedChatOperation.OPENING_A_CHAT)

        // Same desync guard as editMessage: removeAt(position) on a stale/shorter
        // persisted list threw IndexOutOfBoundsException (Index N out of bounds
        // for length N) and crashed the app while editing/deleting a message.
        if (position < 0 || position >= list.size) return

        list.removeAt(position)

        saveChatHistory(context, chatId, list, synchronous = true)

        // Summarizer bookmark alignment: the fold-in bookmark counts the
        // chat's oldest stored messages. Deleting one of THOSE shifts every
        // later index down by one, so the bookmark shrinks with it —
        // otherwise the first not-yet-folded message would be skipped. The
        // summary text itself deliberately keeps what it already absorbed
        // (fold-once design, conversation-summary-plan.md §6.2).
        try {
            val chatSettings = SecurePrefs.get(context, "settings.$chatId")
            val folded = chatSettings.getString("summarizer_folded", "0")?.toIntOrNull() ?: 0
            val manualBoundary = chatSettings
                .getString("manual_compaction_boundary", "0")?.toIntOrNull() ?: 0
            val summaryLock = chatSettings
                .getString("summary_regeneration_lock_boundary", null)?.toIntOrNull()
                ?: folded
            val compactionLock = chatSettings
                .getString("compaction_regeneration_lock_boundary", null)?.toIntOrNull()
                ?: manualBoundary
            if ((position < folded && folded > 0) ||
                (position < manualBoundary && manualBoundary > 0) ||
                (position < summaryLock && summaryLock > 0) ||
                (position < compactionLock && compactionLock > 0)
            ) {
                chatSettings.edit(commit = true) {
                    if (position < folded && folded > 0) {
                        putString("summarizer_folded", (folded - 1).toString())
                    }
                    if (position < manualBoundary && manualBoundary > 0) {
                        putString(
                            "manual_compaction_boundary",
                            (manualBoundary - 1).toString()
                        )
                    }
                    if (position < summaryLock && summaryLock > 0) {
                        putString(
                            "summary_regeneration_lock_boundary",
                            (summaryLock - 1).toString()
                        )
                    }
                    if (position < compactionLock && compactionLock > 0) {
                        putString(
                            "compaction_regeneration_lock_boundary",
                            (compactionLock - 1).toString()
                        )
                    }
                    putString("condensed_regeneration_lock_migrated", "true")
                }
            }
        } catch (_: Exception) { /* clamped at read time as a backstop */ }
    }

    /**
     * Generates a unique chat ID for a new chat (auto-name).
     *
     * @param context The context of the application.
     * @return A unique chat ID as a String.
     */
    fun getAvailableChatIdForAutoname(context: Context) : String {
        var list = getChatMetadataList(context)

        // R8 Bugfix
        if (list == null) list = arrayListOf()

        // Dumb things goes gere
        if (list.isEmpty()) list = arrayListOf()

        return nextAutonameNumber(list)
    }

    /**
     * Phase 5's one first-user-action transaction. The provisional history and
     * per-chat settings already exist, but the conversation is not discoverable
     * until this method synchronously commits the first payload, durable mode,
     * and chat-list row. The journal makes retries/process-death recovery
     * idempotent; a row with the same stable UUID is never appended twice.
     */
    fun commitPendingConversation(
        context: Context,
        chatId: String,
        chatName: String,
        mode: ConversationMode,
        messages: ArrayList<HashMap<String, Any>>,
        documentOwnerToSave: String? = null
    ): PendingConversationCommitResult {
        if (chatId.isBlank() || chatName.isBlank() || (messages.isEmpty() && documentOwnerToSave == null)) {
            return PendingConversationCommitResult.CommitFailed
        }
        val historyName = "chat_$chatId"
        val settingsName = "settings.$chatId"
        if (chatWriteBlocked(context, "chat_list", "commit a new conversation") ||
            chatWriteBlocked(context, historyName, "commit a new conversation") ||
            chatWriteBlocked(context, settingsName, "commit a new conversation")
        ) {
            return PendingConversationCommitResult.StorageUnavailable
        }

        synchronized(CHAT_LIST_LOCK) {
            val listResult = getChatListResult(context, includeFirstMessage = false)
            if (!ChatStorageHealth.isAuthoritative(listResult.state)) {
                return PendingConversationCommitResult.StorageUnavailable
            }
            val existing = listResult.chats.firstOrNull { storedChatId(it) == chatId }
            if (existing != null) {
                // The row is the commit. Its title may legitimately differ by
                // now (auto-titling renames a placeholder), and identity is the
                // id, so this is done rather than a failure to retry forever.
                SecurePrefs.get(context, "pending_conversation_journal")
                    .edit().remove(chatId).commit()
                return PendingConversationCommitResult.AlreadyCommitted
            }
            val settings = SecurePrefs.get(context, settingsName)
            val draftKey = LocalDocuments.draftKey(chatId)
            val draftOwner = settings.getString(draftKey, null)
            if (draftOwner != null && (draftOwner.isBlank() || listResult.chats.any { it[LocalDocuments.OWNER] == draftOwner }))
                return PendingConversationCommitResult.CommitFailed
            if (documentOwnerToSave != null) {
                // The pending history is already initialized. Never overwrite it
                // with an empty array or create an empty first-turn journal.
                if (draftOwner != documentOwnerToSave || messages.isNotEmpty() ||
                    !settings.getBoolean(ConversationMode.PENDING_KEY, false) ||
                    !HistoryStorage.emptyPending(context, chatId) ||
                    SecurePrefs.get(context, "pending_conversation_journal").contains(chatId)
                ) return PendingConversationCommitResult.CommitFailed
                val title = generateSequence(1) { it + 1 }
                    .map { if (it == 1) chatName else "$chatName ($it)" }
                    .first { !hasChatTitle(listResult.chats, it) }
                val now = System.currentTimeMillis().toString()
                val row = hashMapOf(
                    "name" to title, "id" to chatId, "timestamp" to now, "created_at" to now,
                    CHAT_CONTENT_MODIFIED_AT_KEY to now, "pinned" to "false",
                    "search_title_revision" to ChatSearchIndexManager.newRevision(),
                    ConversationMode.MODE_KEY to mode.storedValue,
                    ConversationMode.MODE_VERSION_KEY to ConversationMode.SCHEMA_VERSION.toString(),
                    LocalDocuments.OWNER to documentOwnerToSave
                )
                val published = if (ChatStorageAuthority.legacy(context))
                    ChatListStorage.get(context).edit().rows(listResult.chats + listOf(row)).commit(rollback = true)
                else HistoryStorage.publish(context, row, listResult.chats.size)
                if (!published)
                    return PendingConversationCommitResult.CommitFailed
                settings.edit().putBoolean(ConversationMode.PENDING_KEY, false)
                    .remove(ConversationMode.PENDING_NAME_KEY).remove(draftKey).commit()
                ChatListIndex.chatCreated(context, chatId)
                org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatSaved(context, chatId)
                return PendingConversationCommitResult.Ok
            }
            // Two provisional conversations can be handed the same placeholder
            // title before either owns a row. Take the next free placeholder
            // instead of refusing the commit and stranding the conversation.
            // A title the user actually chose still may not be duplicated.
            val committedName =
                if (!hasChatTitle(listResult.chats, chatName)) chatName
                else if (AUTONAME_PLACEHOLDER.matches(chatName)) {
                    "_autoname_${nextAutonameNumber(listResult.chats)}"
                } else return PendingConversationCommitResult.CommitFailed

            val journal = SecurePrefs.get(context, "pending_conversation_journal")
            val journalPayload = Gson().toJson(
                mapOf("id" to chatId, "name" to committedName, "mode" to mode.storedValue)
            )
            if (!journal.edit().putString(chatId, journalPayload).commit()) {
                return PendingConversationCommitResult.CommitFailed
            }

            val searchRevision = ChatSearchIndexManager.newRevision()
            if (!ChatSearchIndexJournal.get(context).record(chatId, searchRevision)) {
                return PendingConversationCommitResult.CommitFailed
            }
            val legacy = ChatStorageAuthority.legacy(context)
            val historyCommitted = if (!legacy) try {
                HistoryStorage.save(context, chatId, messages, HistoryStorage.values(context, chatId) + mapOf(
                    ChatSearchIndexManager.SEARCH_REVISION_KEY to searchRevision,
                    ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY to
                        SearchableMessageProjection.projectionFingerprint(messages)
                ), pending = true)
            } catch (_: Exception) { false } else SecurePrefs.get(context, historyName).edit()
                .putString("chat", Gson().toJson(messages))
                .putString(ChatSearchIndexManager.SEARCH_REVISION_KEY, searchRevision)
                .putString(
                    ChatSearchIndexManager.SEARCH_PROJECTION_FINGERPRINT_KEY,
                    SearchableMessageProjection.projectionFingerprint(messages)
                ).commit()
            if (!historyCommitted) return PendingConversationCommitResult.CommitFailed

            val settingsCommitted = settings.edit()
                .putString(ConversationMode.MODE_KEY, mode.storedValue)
                .putInt(ConversationMode.MODE_VERSION_KEY, ConversationMode.SCHEMA_VERSION)
                .putBoolean(ConversationMode.PENDING_KEY, false)
                .remove(ConversationMode.PENDING_NAME_KEY)
                .commit()
            if (!settingsCommitted) return PendingConversationCommitResult.CommitFailed

            val createdAt = System.currentTimeMillis().toString()
            val row = hashMapOf(
                "name" to committedName,
                "id" to chatId,
                "timestamp" to createdAt,
                "created_at" to createdAt,
                CHAT_CONTENT_MODIFIED_AT_KEY to createdAt,
                "pinned" to "false",
                "search_title_revision" to ChatSearchIndexManager.newRevision(),
                ConversationMode.MODE_KEY to mode.storedValue,
                ConversationMode.MODE_VERSION_KEY to ConversationMode.SCHEMA_VERSION.toString()
            )
            if (draftOwner != null) row[LocalDocuments.OWNER] = draftOwner
            val listCommitted = if (legacy)
                ChatListStorage.get(context).edit().rows(listResult.chats + listOf(row)).commit()
            else HistoryStorage.publish(context, row, listResult.chats.size)
            if (!listCommitted) {
                // Keep the payload/settings for a safe retry, but make the
                // provisional state explicit again because no visible row exists.
                settings.edit().putBoolean(ConversationMode.PENDING_KEY, true).commit()
                return PendingConversationCommitResult.CommitFailed
            }

            if (draftOwner != null) settings.edit().remove(draftKey).commit()
            journal.edit().remove(chatId).commit()
            ChatSearchIndexManager.get(context).scheduleChatRefresh(chatId, searchRevision)
            ChatListIndex.chatCreated(context, chatId)
            org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatSaved(context, chatId)
            return PendingConversationCommitResult.Ok
        }
    }

    /**
     * Checks if a chat with the given name already exists in the chat list.
     *
     * @param context The context of the application.
     * @param chatName The name of the chat to check for duplicates.
     * @return True if a chat with the given name already exists in the chat list, false otherwise.
     */
    fun checkDuplicate(context: Context, chatName: String, renamingChatId: String? = null) : Boolean {
        return hasChatTitle(getChatMetadataList(context), chatName, renamingChatId)
    }

    fun getChatName(context: Context, chatId: String) : String {
        return chatNameForId(getChatMetadataList(context), chatId)
    }

    /** Changes only the title for every row with an explicit stable ID. The
     * caller supplies that existing ID, so history, settings, attachments and
     * memory records stay at it. A pre-ID legacy row remains on its historical
     * title-hash compatibility path: its files move transactionally to the new
     * title hash, without writing an ID into the row. */
    fun editChat(context: Context, chatName: String, previousName: String, chatId: String): Boolean {
        if (chatName == previousName) return true

        val oldId = chatId
        var newId = oldId

        // Preserve the existing write gates for the list and chat history.
        // A title-only rename writes only the list.
        // Refusal is the documented "nothing changed" contract (returns
        // false, chat intact under the old name).
        if (chatWriteBlocked(context, "chat_list", "rename a chat") ||
            chatWriteBlocked(context, "chat_$oldId", "rename a chat") ||
            chatWriteBlocked(context, "chat_$newId", "rename a chat")
        ) {
            return false
        }

        val outcome: ChatRenameTransaction.Outcome
        var titleSearchRevision: String? = null
        synchronized(CHAT_LIST_LOCK) {
            val list = getChatMetadataList(context)
            val entry = list.firstOrNull { storedChatId(it) == oldId } ?: return false
            if (entry["name"] != previousName) return false
            if (!entry.containsKey("id")) newId = Hash.hash(chatName)
            if (oldId != newId && list.any { it !== entry && storedChatId(it) == newId }) return false

            // Preserve unique titles, independently of the existing IDs.
            // Auto-naming may retry with another title.
            if (list.any { it !== entry && it["name"] == chatName }) {
                Logger.log(
                    context, "crash", "ChatPreferences", "error",
                    "Rename refused: a chat named \"$chatName\" already exists; \"$previousName\" was left unchanged."
                )
                return false
            }

            val revision = ChatSearchIndexManager.newRevision()
            if (!ChatSearchIndexJournal.get(context).record(oldId, revision)) return false
            titleSearchRevision = revision
            entry["name"] = chatName
            entry["search_title_revision"] = revision
            entry[CHAT_CONTENT_MODIFIED_AT_KEY] = System.currentTimeMillis().toString()

            // Only the retained legacy ID-move path needs a recovery journal.
            if (oldId != newId) RenameJournal.record(context, oldId, newId)

            outcome = try {
                if (ChatStorageAuthority.legacy(context))
                    ChatRenameTransaction.rename(securePrefsFileAccess(context), oldId, newId, Gson().toJson(list))
                else HistoryStorage.rename(context, oldId, newId, entry, securePrefsFileAccess(context))
            } catch (e: Exception) {
                ChatRenameTransaction.Outcome(false, "unexpected error: ${e.message}")
            }
        }

        if (!outcome.success) {
            titleSearchRevision?.let { ChatSearchIndexJournal.get(context).clearExact(oldId, it) }
            // The pointer never flipped: the old chat is still authoritative,
            // so the journal entry would drive no re-point anyway (recovery
            // sees the old id live) — drop it now to keep the journal clean.
            if (oldId != newId) RenameJournal.clear(context, oldId, newId)
            // Never silent: a failed rename is recorded in the user-facing
            // Error Log even though the data itself is safe.
            Logger.log(
                context, "crash", "ChatPreferences", "error",
                "Renaming \"$previousName\" to \"$chatName\" failed at ${outcome.failedStage}. " +
                    "The chat and its settings are untouched under the old name."
            )
            return false
        }
        for (warning in outcome.warnings) {
            Logger.log(context, "crash", "ChatPreferences", "warning", "Chat rename: $warning")
        }

        // Title-only renames never enter the legacy cross-ID move path below.
        // Keep that path untouched here; no migration or cleanup is performed.
        // The image UUID/ownership stays immutable. Only its retained
        // origin-chat display label follows a successful title rename.
        // Startup maintenance re-synchronizes it after a catalog outage.
        if (oldId == newId) try {
            ImageGenerationJobRegistry.updateOriginChatName(oldId, chatName)
            GeneratedImageCatalogStore.renameOriginChat(context, oldId, chatName)
        } catch (_: Exception) { }
        if (oldId == newId) {
            ChatSearchIndexManager.get(context).scheduleTitleRefresh(oldId, titleSearchRevision!!)
            return true
        }

        // A no-ID legacy row necessarily follows its historical title-hash
        // storage contract. Keep the same live generation and the same catalog
        // ownership attached while the compatibility transaction moves that
        // one chat from the old fallback hash to the new fallback hash.
        try {
            ImageGenerationJobRegistry.rename(oldId, newId)
            org.teslasoft.assistant.conversation.reply.ReplyRunRegistry.rename(oldId, newId)
            ChatHistoryWriteOrder.shared.rename(oldId, newId)
            org.teslasoft.assistant.conversation.parallel.ParallelChatScopes.rename(oldId, newId)
            ImageGenerationJobRegistry.updateOriginChatName(newId, chatName)
            GeneratedImageCatalogStore.repointOriginChat(context, oldId, newId, chatName)
        } catch (_: Exception) { }

        // Attachment image bytes live in a directory keyed by chat id. The
        // rename copied the include records (with their image hashes) to the
        // new id above; move the files so those hashes resolve again. Done
        // after the pointer flip so a failure here is a recoverable orphan,
        // never a half-renamed chat.
        try {
            org.teslasoft.assistant.preferences.includes.ImageImporter
                .moveChatImages(context, oldId, newId)
            org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
                .moveChatPdfs(context, oldId, newId)
        } catch (e: Exception) {
            Logger.log(
                context, "crash", "ChatPreferences", "warning",
                "Chat rename: image files could not be moved (${e.message}); " +
                    "they will be reconciled on next open."
            )
        }

        org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatRenamed(context, oldId, newId)
        org.teslasoft.assistant.util.summarizer.SummarizerRunRecords.chatRenamed(context, oldId, newId)

        // The rename is now authoritative (chat list names the new id). Complete
        // the cross-store re-point of the memory rows. repointChat is one atomic
        // DB transaction and idempotent; on success the journal entry is dropped.
        // On failure (or a death here) the entry is LEFT for startup recovery to
        // retry — the rename still succeeds and the chat is fully usable under
        // the new name; only the memory re-point is deferred, and past
        // transcripts stay preserved under the old id until it completes. We do
        // NOT pretend the two stores committed together.
        var repointed = false
        try {
            if (MemoryStore.isProvisioned(context)) {
                MemoryStore.getInstance(context).repointChat(oldId, newId)
            }
            repointed = true // provisioned + moved, or nothing to move (no store)
        } catch (e: Exception) {
            Logger.log(
                context, "crash", "ChatPreferences", "error",
                "Renamed \"$previousName\" to \"$chatName\", but moving its memory records failed (${e.message}). " +
                    "It is queued for retry on the next app start; past messages stay preserved under the old name."
            )
        }
        if (repointed) RenameJournal.clear(context, oldId, newId)

        return true
    }

    /**
     * SharedPreferences-backed storage for [ChatRenameTransaction]. All
     * writes are synchronous commits — the transaction's ordering guarantee
     * (new data durable before the pointer flips, pointer durable before the
     * old data clears) only holds if nothing here is apply()-deferred.
     */
    private fun securePrefsFileAccess(context: Context) = object : ChatRenameTransaction.FileAccess {
        override fun readAll(fileName: String): Map<String, Any?> =
            SecurePrefs.get(context, fileName).all

        override fun readString(fileName: String, key: String): String? =
            SecurePrefs.get(context, fileName).getString(key, null)

        override fun replaceAll(fileName: String, entries: Map<String, Any?>): Boolean {
            val editor = SecurePrefs.get(context, fileName).edit()
            editor.clear()
            for ((key, value) in entries) {
                when (value) {
                    is String -> editor.putString(key, value)
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is Set<*> -> @Suppress("UNCHECKED_CAST") editor.putStringSet(key, value as Set<String>)
                }
            }
            return editor.commit()
        }

        override fun writeString(fileName: String, key: String, value: String): Boolean =
            SecurePrefs.get(context, fileName).edit().putString(key, value).commit()

        override fun clear(fileName: String): Boolean =
            SecurePrefs.get(context, fileName).edit().clear().commit()
    }

}
