package org.teslasoft.assistant.preferences.documents

import android.content.Context
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.PreferenceCommitRollback
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Serializes database opening, first key creation and deletion cleanup on IO workers.
 * Never hold the chat list lock while opening SQLCipher or copying a large response. */
internal object LocalDocuments {
    const val OWNER = "document_owner"
    private const val FILE = "editable_documents.db"
    fun pendingKey(chatId: String) = "deleted_document_owner.$chatId"

    fun stagedKey(owner: String) = "restored_documents.$owner"

    // Backup may already hold the chat list lock. Never acquire the editor
    // monitor here. SQL provides a single consistent current/history snapshot.
    fun backup(context: Context, owner: String): String? {
        val prefs = SecurePrefs.get(context, "chat_list")
        check(!SecurePrefs.isLockedName("chat_list"))
        prefs.getString(stagedKey(owner), null)?.let { return it }
        check(context.getDatabasePath(FILE).exists())
        return open(context).use { it.snapshot(owner) }
    }

    private fun hydrate(context: Context, store: EditableDocumentStore, owner: String) {
        val prefs = SecurePrefs.get(context, "chat_list")
        check(!SecurePrefs.isLockedName("chat_list"))
        val key = stagedKey(owner)
        val data = prefs.getString(key, null) ?: return
        store.restore(owner, data)
        check(PreferenceCommitRollback.commit(prefs, prefs.edit().remove(key), setOf(key)))
    }

    private fun open(context: Context): EditableDocumentStore {
        val key = checkNotNull(DatabaseKeys.getOrCreate(
            context, DatabaseKeys.KEY_DOCUMENTS, context.getDatabasePath(FILE).exists()
        ))
        return EditableDocumentStore(context, key, FILE)
    }

    @Synchronized
    fun <T> withChat(context: Context, chatId: String, action: (EditableDocumentStore, String) -> T): T? {
        val owner = ChatPreferences.getChatPreferences().documentOwner(context, chatId, false) ?: return null
        return open(context).use {
            hydrate(context, it, owner)
            action(it, owner)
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
        val owner = chats.documentOwner(context, chatId, create = true)
            ?: return DocumentCreation.Unavailable
        return open(context).use { store ->
            hydrate(context, store, owner)
            store.writableDatabase
            if (!settings.getDocumentsEnabled() || generation != ChatSetSourceGeneration.current(context) ||
                chats.documentOwner(context, chatId, create = false) != owner
            ) return DocumentCreation.Unavailable
            store.create(owner, markdown, author, title, allowed)
        }
    }

    // The deletion journal retries this operation. The token was moved out of the
    // live row atomically, so even a recreated chat with the same ID is independent.
    @Synchronized
    fun cleanup(context: Context, chatId: String): Boolean {
        val prefs = SecurePrefs.get(context, "chat_list")
        if (SecurePrefs.isLockedName("chat_list")) return false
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
        return PreferenceCommitRollback.commit(prefs, prefs.edit().remove(key).remove(stagedKey(owner)),
            setOf(key, stagedKey(owner)))
    }
}
