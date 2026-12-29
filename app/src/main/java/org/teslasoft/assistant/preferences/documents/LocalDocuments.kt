package org.teslasoft.assistant.preferences.documents

import android.content.Context
import android.system.Os
import java.security.MessageDigest
import org.teslasoft.assistant.preferences.chatstore.ChatListStorage
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.HistoryStorage
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.conversation.PendingConversationState
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Serializes database opening, first key creation and deletion cleanup on IO workers.
 * Never hold the chat list lock while opening SQLCipher or copying a large response. */
internal object LocalDocuments {
    const val OWNER = "document_owner"
    private const val FILE = "editable_documents.db"
    fun draftKey(chatId: String) = "pending_document_owner.$chatId"
    fun pendingKey(chatId: String) = "deleted_document_owner.$chatId"

    fun stagedKey(owner: String) = "restored_documents.$owner"

    // Backup may already hold the chat list lock. Never acquire the editor
    // monitor here. SQL provides a single consistent current/history snapshot.
    fun backup(context: Context, owner: String): String? {
        val prefs = ChatListStorage.get(context)
        check(!prefs.locked())
        prefs.getString(stagedKey(owner), null)?.let { return it }
        check(context.getDatabasePath(FILE).exists())
        return open(context).use { it.snapshot(owner) }
    }

    private fun hydrate(context: Context, store: EditableDocumentStore, owner: String) {
        val prefs = ChatListStorage.get(context)
        check(!prefs.locked())
        val key = stagedKey(owner)
        val data = prefs.getString(key, null) ?: return
        store.restore(owner, data)
        check(prefs.edit().remove(key).commit(rollback = true))
    }

    private fun open(context: Context): EditableDocumentStore {
        val key = checkNotNull(DatabaseKeys.getOrCreate(
            context, DatabaseKeys.KEY_DOCUMENTS, context.getDatabasePath(FILE).exists()
        ))
        return EditableDocumentStore(context, key, FILE)
    }

    // Only the inactive database path retains a header connection. The editor,
    // backups and deletion continue to own and close their own handles. Never
    // cache the summaries, permissions or owner across calls.
    private class HeaderConnection(
        val path: String, val device: Long, val inode: Long,
        val key: ByteArray, val store: EditableDocumentStore
    )
    private var header: HeaderConnection? = null

    @Synchronized
    internal fun closeHeader() {
        val old = header ?: return
        header = null
        try { old.store.close() } finally { old.key.fill(0) }
    }

    @Synchronized
    fun headerForChat(context: Context, chatId: String): List<DocumentSummary> {
        if (ChatStorageAuthority.current(context) != ChatStorageAuthority.Authority.DATABASE) {
            closeHeader()
            return withChat(context, chatId) { db, owner -> db.list(owner) }.orEmpty()
        }
        try {
            val chats = ChatPreferences.getChatPreferences()
            val owner = chats.documentOwner(context, chatId, false) ?: return emptyList()
            val file = context.getDatabasePath(FILE)
            if (!file.isFile || file.length() == 0L) {
                // First creation and staging still use the normal key/restore path.
                closeHeader()
                return open(context).use { db ->
                    hydrate(context, db, owner)
                    val items = db.list(owner)
                    if (chats.documentOwner(context, chatId, false) == owner) items else emptyList()
                }
            }
            val stat = Os.stat(file.path)
            val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_DOCUMENTS))
            val db = try {
                check(key.isNotEmpty())
                val old = header
                if (old != null && old.path == file.absolutePath && old.device == stat.st_dev &&
                    old.inode == stat.st_ino && MessageDigest.isEqual(old.key, key)) {
                    old.store
                } else {
                    closeHeader()
                    EditableDocumentStore(context, key, FILE).also {
                        header = HeaderConnection(file.absolutePath, stat.st_dev, stat.st_ino, key, it)
                    }
                }
            } finally { if (header?.key !== key) key.fill(0) }
            hydrate(context, db, owner)
            val items = db.list(owner)
            return if (chats.documentOwner(context, chatId, false) == owner) items else emptyList()
        } catch (failure: Throwable) {
            closeHeader()
            throw failure
        }
    }

    @Synchronized
    fun <T> withChat(context: Context, chatId: String, action: (EditableDocumentStore, String) -> T): T? {
        val owner = ChatPreferences.getChatPreferences().documentOwner(context, chatId, false) ?: return null
        return open(context).use {
            hydrate(context, it, owner)
            action(it, owner)
        }
    }

    @Synchronized
    fun <T : Any> modelBatch(context: Context, chatId: String, create: Boolean,
                             action: (EditableDocumentStore, String) -> T): T {
        val chats = ChatPreferences.getChatPreferences()
        val owner = checkNotNull(chats.documentOwner(context, chatId, create))
        return open(context).use { store ->
            hydrate(context, store, owner)
            store.writableDatabase
            check(chats.documentOwner(context, chatId, false) == owner)
            action(store, owner)
        }
    }

    fun saveResponse(
        context: Context, settings: Preferences, chatId: String, generation: Long, markdown: String
    ): DocumentCreation = if (markdown.isBlank()) DocumentCreation.Unavailable
        else create(context, settings, chatId, generation, markdown, DocumentAuthor.MODEL)

    @Synchronized
    fun create(
        context: Context, settings: Preferences, chatId: String, generation: Long, markdown: String,
        author: DocumentAuthor = DocumentAuthor.USER, title: String = "", allowed: () -> Boolean = { true }
    ): DocumentCreation {
        if (chatId.isBlank() || !settings.getDocumentsEnabled() ||
            generation != ChatSetSourceGeneration.current(context)
        ) return DocumentCreation.Unavailable
        val chats = ChatPreferences.getChatPreferences()
        val owner = chats.documentOwner(context, chatId, create = true, allowPending = author == DocumentAuthor.USER)
            ?: return DocumentCreation.Unavailable
        return open(context).use { store ->
            hydrate(context, store, owner)
            store.writableDatabase
            if (!settings.getDocumentsEnabled() || generation != ChatSetSourceGeneration.current(context) ||
                chats.documentOwner(context, chatId, create = false) != owner
            ) return DocumentCreation.Unavailable
            store.create(owner, markdown, author, title, allowed).also { result ->
                if (result is DocumentCreation.Saved && title.isNotBlank() &&
                    NewConversationCoordinator(context).isPending(chatId)) {
                    SecurePrefs.get(context, "settings.$chatId").edit()
                        .putBoolean("imported.${result.document.id}", true).apply()
                }
            }
        }
    }

    data class Draft(val owner: String, val items: List<DocumentSummary>)

    @Synchronized
    fun draft(context: Context, chat: String): Draft? {
        val prefs = SecurePrefs.get(context, "settings.$chat")
        check(!SecurePrefs.isLockedName("settings.$chat"))
        val owner = prefs.getString(draftKey(chat), null) ?: return null
        if (!NewConversationCoordinator(context).isPending(chat)) return null
        val items = checkNotNull(withChat(context, chat) { db, key ->
            check(key == owner)
            db.list(key)
        })
        if (items.isEmpty()) {
            check(prefs.edit().remove(draftKey(chat)).commit())
            return null
        }
        return Draft(owner, items)
    }

    @Synchronized
    fun resolveDraft(context: Context, chat: String, expected: Draft, save: Boolean): Boolean {
        if (draft(context, chat) != expected) return false
        val coordinator = NewConversationCoordinator(context)
        val prefs = SecurePrefs.get(context, "settings.$chat")
        val title = expected.items.firstOrNull { prefs.getBoolean("imported.${it.id}", false) }
            ?.title ?: context.getString(org.teslasoft.assistant.R.string.doc_empty_chat)
        if (save) return coordinator.commitPendingConversation(
            PendingConversationState(chat, title, ConversationMode.CHAT), arrayListOf(), expected.owner
        ).succeeded
        // Open before taking the list lock. A concurrent first send promotes
        // this same owner, so recheck under the lock before deleting anything.
        return open(context).use { db ->
            db.writableDatabase
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                val list = ChatPreferences.getChatPreferences().getChatListResult(context, false)
                if (!ChatStorageHealth.isAuthoritative(list.state) ||
                    list.chats.any { ChatPreferences.storedChatId(it) == chat || it[OWNER] == expected.owner } ||
                    !coordinator.isPending(chat) || coordinator.hasCommitJournal(chat) ||
                    prefs.getString(draftKey(chat), null) != expected.owner ||
                    !HistoryStorage.emptyPending(context, chat)
                ) return@synchronized false
                db.deleteOwner(expected.owner)
                prefs.edit().remove(draftKey(chat)).commit()
            }
        }
    }

    // The deletion journal retries this operation. The token was moved out of the
    // live row atomically, so even a recreated chat with the same ID is independent.
    @Synchronized
    fun cleanup(context: Context, chatId: String): Boolean {
        val prefs = ChatListStorage.get(context)
        if (prefs.locked()) return false
        val key = pendingKey(chatId)
        val owner = prefs.getString(key, null) ?: return true
        if (context.getDatabasePath(FILE).exists()) {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                val list = ChatPreferences.getChatPreferences().getChatListResult(context, false)
                if (!ChatStorageHealth.isAuthoritative(list.state) ||
                    list.chats.any { it[OWNER] == owner }
                ) return false
            }
            open(context).use { it.deleteOwner(owner) }
        }
        return prefs.edit().remove(key).remove(stagedKey(owner)).commit(rollback = true)
    }
}
