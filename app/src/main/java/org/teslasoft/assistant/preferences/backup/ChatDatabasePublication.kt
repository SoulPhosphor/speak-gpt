package org.teslasoft.assistant.preferences.backup

import android.content.Context
import java.io.File
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Run with the direct-restore gate held. Never open a missing file as a new store. */
internal object ChatDatabasePublication {
    fun healthy(context: Context): Boolean = synchronized(
        org.teslasoft.assistant.preferences.ChatPreferences.CHAT_LIST_LOCK
    ) {
        try {
            org.teslasoft.assistant.preferences.chatstore.ChatSources.invalidateInstalled()
            withInstalled(context) { store, _ -> store.integrityOk() }
        } catch (_: Exception) { false }
    }

    private fun <T> withInstalled(context: Context, read: (ChatStore, ByteArray) -> T): T {
        check(ChatStorageAuthority.current(context) == ChatStorageAuthority.Authority.DATABASE)
        val file = context.getDatabasePath(ChatStore.DATABASE_NAME)
        check(file.isFile && file.length() > 0)
        val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
        try {
            val store = ChatStore.open(context, key.copyOf(), ChatStore.CloseOnCorruption)
            return try { read(store, key) } finally { store.close() }
        } finally { key.fill(0) }
    }

    fun currentSettings(context: Context, id: String): Map<String, *> {
        val name = "settings.$id"
        val current = SecurePrefs.get(context, name).all
        check(!SecurePrefs.isLockedName(name))
        return current.filterKeys { it != "api_key" }
    }

    /** Retry after a committed interruption. The encrypted sidecar is immutable.
     * Applying the same values again also retries failed preference commits. */
    fun finish(context: Context, settingsFile: File): Boolean = withInstalled(context) { chats, key ->
        check(settingsFile.canonicalFile == context.getDatabasePath(settingsFile.name).canonicalFile)
        val ids = chats.listChats().mapTo(LinkedHashSet()) { it.chatId }
        val settings = ChatStore.open(context, key.copyOf(), ChatStore.CloseOnCorruption, settingsFile.name)
        try {
            check(settings.integrityOk())
            // Outer rollback also reverses settings written for incoming-only IDs.
            // Those IDs must never become visible chats or enter the search index.
            val targets = LinkedHashSet(ids)
            settings.getMeta("rollbackIds")?.let { encoded ->
                val extra = org.json.JSONArray(encoded)
                for (i in 0 until extra.length()) targets.add(extra.getString(i))
            }
            for (id in targets) {
                val values = checkNotNull(TypedValueCodec.decodeMap(checkNotNull(settings.getMeta("settings.$id"))))
                check("api_key" !in values)
                val current = currentSettings(context, id)
                val editor = SecurePrefs.get(context, "settings.$id").edit()
                for (old in current.keys - values.keys) editor.remove(old)
                for ((name, value) in values) when (value) {
                    is String -> editor.putString(name, value)
                    is Boolean -> editor.putBoolean(name, value)
                    is Int -> editor.putInt(name, value)
                    is Long -> editor.putLong(name, value)
                    is Float -> editor.putFloat(name, value)
                    is Set<*> -> editor.putStringSet(name, value.mapTo(linkedSetOf()) { it as String })
                    else -> error("unsupported type")
                }
                check(editor.commit() && currentSettings(context, id) == values)
            }
        } finally { settings.close() }
        ChatSetReplacementCoordinator.onAuthoritativeChatSetReplaced(context, ids).ok
    }
}
