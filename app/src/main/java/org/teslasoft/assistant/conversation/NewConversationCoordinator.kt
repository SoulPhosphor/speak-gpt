/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 *************************************************************************/

package org.teslasoft.assistant.conversation

import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import android.content.Context
import com.google.gson.JsonParser
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.chatstore.HistoryStorage
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.documents.LocalDocuments
import org.teslasoft.assistant.preferences.SecurePrefs
import java.util.UUID
import java.util.concurrent.ExecutionException

internal val blankChats = BlankChatHandoff<PendingConversationState>(ChatPreferences.CHAT_LIST_LOCK)

/**
 * The one new-conversation initialization and first-commit entry point.
 *
 * A provisional conversation owns a stable UUID and its ordinary per-chat
 * settings/history stores, but it is deliberately absent from chat_list until
 * [commitPendingConversation] durably records the first user action.
 */
class NewConversationCoordinator(private val context: Context) {
    data class StartRequest(
        val name: String,
        val endpointId: String = "",
        val model: String = "",
        val avatarType: String = "",
        val avatarId: String = "",
        val assistantName: String = ""
    )

    private val app = context.applicationContext

    fun createDefaultPendingConversation(): PendingConversationState = try {
        startBlankChat().get()
    } catch (failure: ExecutionException) {
        throw failure.cause ?: failure
    }

    // Name selection and initialization run together so overlapping launches
    // cannot reserve the same placeholder. The backup only sees listed IDs.
    internal fun startBlankChat() = blankChats.submit {
        createPendingConversation(StartRequest(nextPlaceholderName()))
    }

    /**
     * The next unused "_autoname_N" placeholder. A provisional conversation has
     * no chat-list row yet, so the list alone is not enough: the startup blank
     * chat and a drawer New Chat would both be handed "_autoname_1", and
     * whichever committed second would be rejected as a duplicate title and
     * then discarded with its messages. Live provisional titles count too.
     */
    private fun nextPlaceholderName(): String {
        val taken = HashSet<String>()
        ChatPreferences.getChatPreferences()
            .getChatListResult(app, includeFirstMessage = false)
            .chats.mapNotNullTo(taken) { it["name"] }
        pendingConversationIds().mapNotNullTo(taken) { id ->
            retainedName(id).takeIf { it.isNotBlank() }
        }
        var number = 1
        while ("_autoname_$number" in taken) number++
        return "_autoname_$number"
    }

    /** A crash can leave pending settings after an empty row was discarded.
     * Recreate only a still-provisional blank, never a journaled first turn. */
    private fun resumeBlank(id: String, history: ChatPreferences.ChatHistoryResult): Boolean {
        if (!ChatStorageHealth.isAuthoritative(history.state) || history.messages.isNotEmpty()) return false
        if (org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority.legacy(app)) return true
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            if (!isPending(id) || hasCommitJournal(id)) return@synchronized false
            HistoryStorage.resumeBlank(app, id)
        }
    }

    /** Reuse the same hidden blank session after launcher/task process restoration. */
    fun createOrRestoreStartupPendingConversation(): PendingConversationState {
        // A closed screen's cleanup of this same blank chat may still be
        // queued; let it finish before deciding whether to reuse the chat.
        PendingConversationCleanup.awaitQueued()
        val session = SecurePrefs.get(app, STARTUP_SESSION_FILE)
        val id = session.getString(STARTUP_SESSION_ID, "").orEmpty()
        val name = session.getString(STARTUP_SESSION_NAME, "").orEmpty()
        if (id.isNotBlank() && name.isNotBlank() && isPending(id)) {
            val saved = ChatPreferences.getChatPreferences()
                .getChatListResult(app, includeFirstMessage = false)
                .chats.any { ChatPreferences.storedChatId(it) == id }
            val history = ChatPreferences.getChatPreferences().getChatByIdResult(app, id, DamagedChatOperation.NEW_CHAT)
            if (!saved && ChatStorageHealth.isAuthoritative(history.state)) {
                if (resumeBlank(id, history)) return PendingConversationState(id, name, readMode(id))
                if (history.messages.isNotEmpty()) {
                    // The retained blank session ended up holding real turns (its
                    // first commit never ran, or failed). Releasing the pointer here
                    // used to leave that conversation on disk with no chat-list row
                    // and no way back to it. Finish its commit instead, then open a
                    // genuinely new blank chat.
                    commitPendingConversation(
                        PendingConversationState(id, name, readMode(id)),
                        history.messages
                    )
                }
            }
        }
        // A drawer-created draft can also survive process death.
        pendingConversationIds().firstOrNull { hasDraft(it) }?.let { draft ->
            val history = ChatPreferences.getChatPreferences().getChatByIdResult(app, draft, DamagedChatOperation.NEW_CHAT)
            if (resumeBlank(draft, history))
                return PendingConversationState(draft, retainedName(draft), readMode(draft))
        }
        session.edit().clear().commit()
        return createDefaultPendingConversation().also { pending ->
            check(
                session.edit()
                    .putString(STARTUP_SESSION_ID, pending.id)
                    .putString(STARTUP_SESSION_NAME, pending.name)
                    .commit()
            ) { "Unable to retain startup pending conversation" }
        }
    }

    fun createPendingConversation(request: StartRequest): PendingConversationState {
        // A provisional conversation's per-chat stores (settings.<id>, chat_<id>)
        // are chat storage: a whole-chat-set restore quarantines and replaces
        // exactly those files. Creating them under CHAT_LIST_LOCK — the same lock
        // every other chat mutation takes, and always OUTSIDE the SecurePrefs
        // monitor the writes below acquire — makes this creation atomic against
        // that restore, so a provisional can never be half-created while the
        // restore holds the lock and re-checks, and a fully-created one is seen
        // and refused rather than swept (Phase 9.1 TOCTOU closure). The chat-list
        // reads inside (allocateUniqueId) do not take this lock, so there is no
        // reentrancy or ordering hazard.
        synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            val chatId = allocateUniqueId()
            initializeSettings(chatId, request)
            val initialized = SecurePrefs.get(app, "settings.$chatId").edit()
                .putString(ConversationMode.MODE_KEY, ConversationMode.CHAT.storedValue)
                .putInt(ConversationMode.MODE_VERSION_KEY, ConversationMode.SCHEMA_VERSION)
                .putBoolean(ConversationMode.PENDING_KEY, true)
                // Stored with the chat, not only in the launching Intent, so a
                // recovery pass can still finish this conversation's first commit
                // under its real title after the screen and its Intent are gone.
                .putString(ConversationMode.PENDING_NAME_KEY, request.name)
                .commit()
            check(initialized) { "Unable to initialize pending conversation settings" }
            indexPendingConversation(chatId, request.name)
            check(
                HistoryStorage.initialize(app, chatId)
            ) { "Unable to initialize pending conversation history" }
            return PendingConversationState(chatId, request.name, ConversationMode.CHAT)
        }
    }

    fun commitPendingConversation(
        state: PendingConversationState,
        messages: ArrayList<HashMap<String, Any>>,
        documentOwnerToSave: String? = null
    ): PendingConversationCommitResult {
        val result = ChatPreferences.getChatPreferences().commitPendingConversation(
            app,
            state.id,
            state.name,
            state.mode,
            messages,
            documentOwnerToSave
        )
        if (result.succeeded) {
            clearStartupSession(state.id)
            clearPendingIndex(state.id)
        }
        return result
    }

    fun setPendingMode(chatId: String, mode: ConversationMode): Boolean =
        SecurePrefs.get(app, "settings.$chatId").edit()
            .putString(ConversationMode.MODE_KEY, mode.storedValue)
            .putInt(ConversationMode.MODE_VERSION_KEY, ConversationMode.SCHEMA_VERSION)
            .commit()

    fun readMode(chatId: String): ConversationMode = ConversationMode.fromStored(
        SecurePrefs.get(app, "settings.$chatId")
            .getString(ConversationMode.MODE_KEY, ConversationMode.CHAT.storedValue)
    )

    private fun hasDraft(chatId: String) = SecurePrefs.get(app, "settings.$chatId")
        .contains(LocalDocuments.draftKey(chatId))

    fun isPending(chatId: String): Boolean =
        SecurePrefs.get(app, "settings.$chatId")
            .getBoolean(ConversationMode.PENDING_KEY, false)

    fun hasCommitJournal(chatId: String): Boolean =
        SecurePrefs.get(app, "pending_conversation_journal").contains(chatId)

    /**
     * Any first-conversation commit still journaled (Phase 9.1 settle-or-refuse):
     * a first user action recorded but not yet folded into the chat list. A chat
     * set replacement must settle these first so no half-committed conversation
     * is stranded when the current files are quarantined and replaced.
     */
    fun hasPendingFirstCommit(): Boolean = try {
        SecurePrefs.get(app, "pending_conversation_journal").all.isNotEmpty()
    } catch (_: Exception) {
        // Unreadable is treated as "possibly pending" — the safe answer for a
        // gate that must refuse rather than replace over unexamined work.
        true
    }

    /**
     * Whether a conversation may still join the chat list later with turns
     * already in it: a first commit still journaled, or a provisional
     * conversation outside the list whose history is not provably empty
     * (unreadable, or holding turns that orphan recovery could not commit).
     * Unreadable or locked state counts as unsettled.
     */
    fun hasUnsettledProvisionalTurns(): Boolean = try {
        if (hasPendingFirstCommit()) {
            true
        } else {
            val listed = ChatPreferences.getChatPreferences()
                .getChatListResult(app, includeFirstMessage = false)
            if (!ChatStorageHealth.isAuthoritative(listed.state)) {
                true
            } else {
                val listedIds = listed.chats.mapTo(HashSet()) { ChatPreferences.storedChatId(it) }
                // A locked store reads as empty rather than failing, so check
                // the lock state of the index and each candidate's settings.
                val indexed = pendingIndex().all.keys.filter { it.isNotBlank() && it != INDEX_BACKFILLED_KEY }
                val metadataLocked = SecurePrefs.isLockedName(PENDING_INDEX_FILE) ||
                    indexed.any { chatId ->
                        val settings = "$SETTINGS_PREFIX$chatId"
                        SecurePrefs.get(app, settings)
                        SecurePrefs.isLockedName(settings)
                    }
                metadataLocked || pendingConversationIds().any { chatId ->
                    if (chatId in listedIds) return@any false
                    val history = ChatPreferences.getChatPreferences()
                        .getChatByIdResult(app, chatId, DamagedChatOperation.NEW_CHAT)
                    hasDraft(chatId) || !ChatStorageHealth.isAuthoritative(history.state) || history.messages.isNotEmpty()
                }
            }
        }
    } catch (_: Exception) {
        true
    }

    /**
     * A provisional conversation still open (Phase 9.1 settle-or-refuse): the
     * retained startup blank session, or any indexed conversation still flagged
     * provisional. Its per-chat files live in chat storage and would be swept by
     * the wholesale replacement, so the coordinator settles or refuses on it.
     */
    fun hasProvisionalSession(): Boolean {
        val startupPointer = try {
            SecurePrefs.get(app, STARTUP_SESSION_FILE)
                .getString(STARTUP_SESSION_ID, "").orEmpty().isNotBlank()
        } catch (_: Exception) {
            true
        }
        return startupPointer || pendingConversationIds().isNotEmpty()
    }

    /**
     * Settle the automatic blank conversation created when the app launches.
     * Merely opening the app must not block a restore: if this retained startup
     * placeholder is authoritatively empty, discard it; if it contains turns,
     * [abandonPendingConversation] commits them instead. An unreadable session
     * remains pending and therefore still blocks. Drawer-created provisional
     * conversations have no startup pointer and are deliberately untouched.
     */
    fun settleStartupPlaceholder() {
        val session = SecurePrefs.get(app, STARTUP_SESSION_FILE)
        val id = try {
            session.getString(STARTUP_SESSION_ID, "").orEmpty()
        } catch (_: Exception) {
            return
        }
        if (id.isBlank()) return
        if (!isPending(id)) {
            clearStartupSession(id)
            clearPendingIndex(id)
            return
        }
        val name = try {
            session.getString(STARTUP_SESSION_NAME, "").orEmpty()
        } catch (_: Exception) {
            ""
        }
        abandonPendingConversation(id, name)
    }

    /**
     * Settle every provisional conversation before startup restore recovery.
     *
     * This is deliberately narrower than ordinary replacement preparation.
     * It is called only in a new process while a durable portable restore
     * journal already requires recovery. At that point no Activity can still
     * own unsent editor text. Conversations with durable turns are committed,
     * authoritatively empty conversations are discarded, and unreadable or
     * otherwise unsettled conversations remain pending so recovery still
     * refuses rather than replacing over unexamined data.
     */
    fun settleProvisionalSessionsAfterProcessRestart() {
        recoverPendingCommits()
        settleStartupPlaceholder()
        adoptUnindexedPendingConversations()
        pendingConversationIds().forEach { chatId ->
            abandonPendingConversation(chatId, retainedName(chatId))
        }
    }

    /** Resume first commits that crossed the payload boundary before process death. */
    fun recoverPendingCommits() {
        val journal = SecurePrefs.get(app, "pending_conversation_journal")
        journal.all.forEach { (journalId, encoded) ->
            val raw = encoded as? String ?: return@forEach
            val entry = decodePendingJournalEntry(raw) ?: return@forEach
            if (entry.id != journalId || entry.id.isBlank() || entry.name.isBlank()) return@forEach
            val history = ChatPreferences.getChatPreferences().getChatByIdResult(app, entry.id, DamagedChatOperation.NEW_CHAT)
            if (!ChatStorageHealth.isAuthoritative(history.state) || history.messages.isEmpty()) {
                return@forEach
            }
            commitPendingConversation(
                PendingConversationState(entry.id, entry.name, ConversationMode.fromStored(entry.mode)),
                history.messages
            )
        }
        recoverOrphanedPendingConversations()
    }

    /**
     * Rescue conversations that hold real turns but never reached the journal.
     *
     * A provisional conversation writes its history under its own id from the
     * first turn onward, but it only becomes a listed chat when its first
     * commit runs. Any path that recorded turns without running that commit
     * left a complete conversation on disk that no screen could reach. This
     * pass finds those stores, commits them under their retained title, and
     * touches nothing that is already listed, already blank, or unreadable.
     */
    private fun recoverOrphanedPendingConversations() {
        adoptUnindexedPendingConversations()
        val listed = ChatPreferences.getChatPreferences()
            .getChatListResult(app, includeFirstMessage = false)
        if (!ChatStorageHealth.isAuthoritative(listed.state)) return
        val listedIds = listed.chats.mapTo(HashSet()) { ChatPreferences.storedChatId(it) }
        pendingConversationIds().forEach { chatId ->
            if (chatId in listedIds) return@forEach
            val history = ChatPreferences.getChatPreferences().getChatByIdResult(app, chatId, DamagedChatOperation.NEW_CHAT)
            if (!ChatStorageHealth.isAuthoritative(history.state) || history.messages.isEmpty()) {
                return@forEach
            }
            val name = retainedName(chatId).ifBlank { nextPlaceholderName() }
            commitPendingConversation(
                PendingConversationState(chatId, name, readMode(chatId)),
                history.messages
            )
        }
    }

    /**
     * Ids of the conversations that are still provisional.
     *
     * Read from a small index rather than by scanning every per-chat settings
     * file: opening one encrypted store per chat would put the whole chat
     * corpus on the app-start path. The index lists candidates; the per-chat
     * flag stays the authority, so a stale entry is filtered out here.
     */
    private fun pendingConversationIds(): List<String> {
        val indexed: List<String> = try {
            pendingIndex().all.keys.toList()
        } catch (_: Exception) {
            emptyList()
        }
        return indexed.filter { it.isNotBlank() && it != INDEX_BACKFILLED_KEY && isPending(it) }
    }

    private fun pendingIndex() = SecurePrefs.get(app, PENDING_INDEX_FILE)

    private fun indexPendingConversation(chatId: String, name: String) {
        try { pendingIndex().edit().putString(chatId, name).commit() } catch (_: Exception) { }
    }

    private fun clearPendingIndex(chatId: String) {
        try { pendingIndex().edit().remove(chatId).commit() } catch (_: Exception) { }
    }

    /** The provisional title, from the index or from the chat's own settings. */
    private fun retainedName(chatId: String): String {
        val indexed = try {
            pendingIndex().getString(chatId, "").orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (indexed.isNotBlank()) return indexed
        return SecurePrefs.get(app, "$SETTINGS_PREFIX$chatId")
            .getString(ConversationMode.PENDING_NAME_KEY, "").orEmpty()
    }

    /**
     * One-time adoption of provisional conversations created before the index
     * existed. Scans the per-chat settings stores once, records what is still
     * provisional, and never runs again. Without it, a conversation orphaned by
     * an earlier build would stay unreachable forever.
     */
    private fun adoptUnindexedPendingConversations() {
        val index = pendingIndex()
        if (index.getBoolean(INDEX_BACKFILLED_KEY, false)) return
        SecurePrefs.encryptedNamesStartingWith(app, SETTINGS_PREFIX)
            .map { it.removePrefix(SETTINGS_PREFIX) }
            .filter { it.isNotBlank() && isPending(it) }
            .forEach { chatId ->
                val name = SecurePrefs.get(app, "$SETTINGS_PREFIX$chatId")
                    .getString(ConversationMode.PENDING_NAME_KEY, "").orEmpty()
                indexPendingConversation(chatId, name)
            }
        try { index.edit().putBoolean(INDEX_BACKFILLED_KEY, true).commit() } catch (_: Exception) { }
    }

    /**
     * Idempotent cleanup for a blank activity that is deliberately abandoned.
     *
     * Only a conversation that is provably EMPTY is discarded. If it holds
     * turns, its first commit is finished here instead, so leaving the screen
     * can never destroy a conversation the user actually had. An unreadable
     * store is left exactly as it is.
     */
    /**
     * [abandonPendingConversation] for a screen or conversation that is
     * closing on the main thread. It reads and writes chat storage under the
     * chat list lock, which a disk commit or a backup can hold for seconds, so
     * it runs on [PendingConversationCleanup]'s own thread instead of making
     * the app stop responding. The whole decision runs under the chat list
     * lock, so a restore or a first commit of the same chat cannot interleave
     * with it; a process that ends first leaves the chat pending, exactly as
     * a process ending before this call would.
     */
    fun abandonPendingConversationInBackground(chatId: String, chatName: String = "") {
        PendingConversationCleanup.run { abandonPendingConversation(chatId, chatName) }
    }

    fun abandonPendingConversation(chatId: String, chatName: String = ""): Boolean {
        if (!isPending(chatId)) return false
        val stillSaved = ChatPreferences.getChatPreferences()
            .getChatListResult(app, includeFirstMessage = false)
            .chats.any { ChatPreferences.storedChatId(it) == chatId }
        if (stillSaved) {
            clearPendingIndex(chatId)
            return false
        }
        val stored = ChatPreferences.getChatPreferences().getChatByIdResult(app, chatId, DamagedChatOperation.NEW_CHAT)
        if (!ChatStorageHealth.isAuthoritative(stored.state)) return false
        if (stored.messages.isNotEmpty()) {
            val name = chatName.ifBlank { retainedName(chatId) }.ifBlank { nextPlaceholderName() }
            commitPendingConversation(
                PendingConversationState(chatId, name, readMode(chatId)),
                stored.messages
            )
            return false
        }
        return synchronized(ChatPreferences.CHAT_LIST_LOCK) {
            if (!isPending(chatId) || hasDraft(chatId)) return@synchronized false
            val history = HistoryStorage.abandon(app, chatId)
            if (!history) return@synchronized false
            val settings = SecurePrefs.get(app, "$SETTINGS_PREFIX$chatId").edit().clear().commit()
            val abandoned = history && settings
            if (abandoned) {
                clearStartupSession(chatId)
                clearPendingIndex(chatId)
            }
            abandoned
        }
    }

    private fun allocateUniqueId(): String {
        val existing = ChatPreferences.getChatPreferences()
            .getChatListResult(app, includeFirstMessage = false)
            .chats.mapTo(HashSet()) { ChatPreferences.storedChatId(it) }
        var id: String
        do id = UUID.randomUUID().toString() while (id in existing)
        return id
    }

    private data class PendingJournalEntry(
        val id: String = "",
        val name: String = "",
        val mode: String = ConversationMode.CHAT.storedValue
    )

    /**
     * The journal survives process death in release builds, so decode its
     * stable wire fields explicitly. A private Gson DTO can be reduced to `{}`
     * by R8 when only reflective construction reaches its fields, which loses
     * the only recovery path for a first chat save interrupted mid-commit.
     */
    private fun decodePendingJournalEntry(raw: String): PendingJournalEntry? = runCatching {
        val json = JsonParser.parseString(raw).asJsonObject
        PendingJournalEntry(
            id = json.get("id")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
            name = json.get("name")?.takeUnless { it.isJsonNull }?.asString.orEmpty(),
            mode = json.get("mode")?.takeUnless { it.isJsonNull }?.asString
                ?: ConversationMode.CHAT.storedValue
        )
    }.getOrNull()

    private fun clearStartupSession(chatId: String) {
        val session = SecurePrefs.get(app, STARTUP_SESSION_FILE)
        if (session.getString(STARTUP_SESSION_ID, "") == chatId) {
            session.edit().clear().commit()
        }
    }

    private companion object {
        const val SETTINGS_PREFIX = "settings."
        const val PENDING_INDEX_FILE = "pending_conversation_index"
        const val INDEX_BACKFILLED_KEY = "index_backfilled"
        const val STARTUP_SESSION_FILE = "pending_startup_conversation"
        const val STARTUP_SESSION_ID = "id"
        const val STARTUP_SESSION_NAME = "name"
    }

    /** Exact extraction of the legacy AddChatDialogFragment initialization. */
    private fun initializeSettings(chatId: String, request: StartRequest) {
        val defaults = Preferences.getPreferences(app, "")
        val endpointId = request.endpointId.ifBlank { defaults.getApiEndpointId() }
        val profile = ApiEndpointPreferences.getApiEndpointPreferences(app)
            .getApiEndpoint(app, endpointId)
        val created = Preferences.getPreferences(app, chatId)

        created.setPreferences(chatId, app)
        created.resetNewChatInheritance()
        created.initializeNewChatQuickSettings()
        created.setResolution(defaults.getResolution())
        // The speech-to-text engine is a single global setting, so a new chat
        // neither copies it nor writes a cached per-chat default back.
        // Maximum response tokens are read live from the chat's active API
        // endpoint profile at request time so profile edits apply immediately.
        created.setModel(request.model.ifBlank { profile.model })
        created.setPrefix(profile.prefix)
        created.setEndSeparator(profile.endSeparator)
        created.setPrompt(defaults.getPrompt())
        created.setSystemMessage(defaults.getSystemMessage())
        created.setAutoLangDetect(defaults.getAutoLangDetect())
        created.setApiEndpointId(endpointId)
        created.setLogitBiasesConfigId(defaults.getLogitBiasesConfigId())
        created.setTemperature(profile.temperature)
        created.setTopP(profile.topP)
        created.setFrequencyPenalty(profile.frequencyPenalty)
        created.setPresencePenalty(profile.presencePenalty)
        created.setStreaming(defaults.getStreaming())
        // With Enable Model Settings on, the chosen model starts with its own
        // saved parameters (or the API profile's defaults).
        org.teslasoft.assistant.preferences.FavoriteModelParameters
            .applyToChat(app, created, created.getModel(), endpointId)
        created.setAvatarType(request.avatarType.ifBlank { defaults.getAvatarType() })
        created.setAvatarId(request.avatarId.ifBlank { defaults.getAvatarId() })
        created.setAssistantName(request.assistantName.ifBlank { defaults.getAssistantName() })
    }
}
