package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import android.content.SharedPreferences
import com.google.gson.Gson
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.PreferenceCommitRollback
import org.teslasoft.assistant.preferences.SecurePrefs

/** One edit covers rows, folders and document ownership. Never infer deletion
 * from an empty or partial read. Only the deletion coordinator supplies IDs. */
internal class ChatListStorage private constructor(
    private val context: Context?,
    private val fixed: SharedPreferences?
) {
    constructor(prefs: SharedPreferences) : this(null, prefs)

    companion object {
        fun get(context: Context) = ChatListStorage(context.applicationContext, null)
    }

    // A navigation repository can outlive the authority it was created under.
    private val legacy: SharedPreferences?
        get() = fixed ?: context?.takeIf { ChatStorageAuthority.legacy(it) }
            ?.let { SecurePrefs.get(it, "chat_list") }

    fun locked() = legacy != null && SecurePrefs.isLockedName("chat_list")
    private fun value(key: String): Any? = ChatSources.withInstalled(checkNotNull(context)) { store ->
        store.getListState(key)?.let { checkNotNull(TypedValueCodec.decodeValue(it)) }
    }

    fun contains(key: String) = legacy?.contains(key) ?: (value(key) != null)
    fun getInt(key: String, default: Int) = legacy?.getInt(key, default) ?: (value(key) as Int? ?: default)
    fun getString(key: String, default: String?): String? {
        val prefs = legacy
        return if (prefs != null) prefs.getString(key, default) else value(key) as String? ?: default
    }

    fun edit() = Edit()
    inner class Edit {
        private val changes = linkedMapOf<String, Any?>()
        private var rows: List<Map<String, String>>? = null
        private var removed = emptySet<String>()
        fun putString(key: String, text: String) = apply { changes[key] = text }
        fun putInt(key: String, number: Int) = apply { changes[key] = number }
        fun remove(key: String) = apply { changes[key] = null }
        fun rows(list: List<Map<String, String>>, deleted: Set<String> = emptySet()) = apply {
            rows = list
            removed = deleted
        }

        fun commit(rollback: Boolean = false, async: Boolean = false): Boolean {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) { return commitLocked(rollback, async) }
        }

        private fun commitLocked(rollback: Boolean, async: Boolean): Boolean {
            val legacy = legacy
            if (legacy != null) {
                val editor = legacy.edit()
                rows?.let { changes["data"] = Gson().toJson(it) }
                changes.forEach { (key, value) ->
                    when (value) {
                        null -> editor.remove(key)
                        is String -> editor.putString(key, value)
                        is Int -> editor.putInt(key, value)
                        else -> error("Unsupported list value")
                    }
                }
                if (rollback) return PreferenceCommitRollback.commit(legacy, editor, changes.keys)
                if (!async) return editor.commit()
                editor.apply()
                return true
            }
            return try {
                ChatSources.withInstalled(checkNotNull(context)) { store ->
                    store.inTransaction {
                        rows?.let { list ->
                            val existing = store.listChats().associateBy { it.chatId }.toMutableMap()
                            for (id in removed) {
                                check(existing.remove(id) != null && store.deleteChat(id))
                            }
                            val gson = Gson()
                            list.forEachIndexed { index, row ->
                                val id = ChatPreferences.storedChatId(row)
                                val old = checkNotNull(existing.remove(id))
                                val json = gson.toJson(row)
                                if (old.listOrder != index.toLong() || old.listRowJson != json)
                                    store.putChat(old.copy(listOrder = index.toLong(), listRowJson = json))
                            }
                            check(existing.isEmpty())
                            if (!store.listSaved()) store.markListSaved()
                        }
                        changes.forEach { (key, value) ->
                            if (value == null) store.removeListState(key)
                            else store.putListState(key, checkNotNull(TypedValueCodec.encodeValue(value)))
                        }
                    }
                }
                true
            } catch (_: Exception) { false }
        }
    }
}
