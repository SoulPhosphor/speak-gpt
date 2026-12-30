package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import com.google.gson.Gson
import com.google.gson.stream.JsonToken
import org.teslasoft.assistant.preferences.*
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.chatsearch.SearchableMessageProjection
import org.teslasoft.assistant.preferences.damaged.*

/** Database operations share the app's list lock. Only rows explicitly marked
 * unreadable may consult their original file. Pending rows have no list position. */
internal object HistoryStorage {
    private val gson = Gson()
    private const val PENDING = -1L

    fun initialize(context: Context, id: String): Boolean {
        if (ChatStorageAuthority.legacy(context))
            return SecurePrefs.get(context, "chat_$id").edit().putString("chat", "[]").commit()
        return ChatSources.withInstalled(context) { store ->
            check(store.getChat(id) == null)
            store.putChat(ChatStore.StoredChat(id, PENDING, gson.toJson(mapOf("id" to id)), "{}", true, 0))
            true
        }
    }

    fun resumeBlank(context: Context, id: String): Boolean = ChatSources.withInstalled(context) { store ->
        if (store.getChat(id) == null) initialize(context, id) else emptyPending(context, id)
    }

    fun emptyPending(context: Context, id: String): Boolean {
        if (ChatStorageAuthority.legacy(context))
            return SecurePrefs.get(context, "chat_$id").getString("chat", null) == "[]"
        return ChatSources.withInstalled(context) { store ->
            store.getChat(id)?.listOrder == PENDING && store.messageCount(id) == 0
        }
    }

    fun abandon(context: Context, id: String): Boolean {
        if (ChatStorageAuthority.legacy(context))
            return SecurePrefs.get(context, "chat_$id").edit().clear().commit()
        return ChatSources.withInstalled(context) { store ->
            val row = store.getChat(id) ?: return@withInstalled true
            row.listOrder == PENDING && store.messageCount(id) == 0 && store.deleteChat(id)
        }
    }

    fun publish(context: Context, row: Map<String, String>, order: Int): Boolean = try {
        ChatSources.withInstalled(context) { store ->
            val old = checkNotNull(store.getChat(ChatPreferences.storedChatId(row)))
            check(old.listOrder == PENDING && old.readable)
            store.putChat(old.copy(listOrder = order.toLong(), listRowJson = gson.toJson(row)))
            true
        }
    } catch (_: Exception) { false }

    @Suppress("UNCHECKED_CAST")
    fun list(context: Context, preview: Boolean): ChatPreferences.ChatListResult = try {
        ChatSources.withInstalled(context) { store ->
            val rows = arrayListOf<HashMap<String, String>>()
            fun decode(id: String, json: String): HashMap<String, String> {
                val map = gson.fromJson(json, HashMap::class.java) as HashMap<String, String>
                check(ChatPreferences.storedChatId(map) == id)
                rows.add(map)
                return map
            }
            if (preview) {
                for (row in store.listChats()) {
                    val map = decode(row.chatId, row.listRowJson)
                    if (!row.readable) importRecovered(context, store, row)
                    val first = store.messageAt(row.chatId, 0)
                    map["first_message"] = if (first == null) "No messages yet."
                        else gson.fromJson(first.payloadJson, HashMap::class.java)?.get("message").toString()
                    map["no_good_reply"] = (store.getMeta("failedReplies.${row.chatId}") == "1").toString()
                }
            } else store.visitListRows { id, json -> decode(id, json) }
            ChatPreferences.ChatListResult(ChatStorageHealth.readStateFor(false, false, false,
                rows.isNotEmpty() || store.listSaved(), rows.isNotEmpty()), rows)
        }
    } catch (_: Exception) { ChatPreferences.ChatListResult(ReadState.FAILED, arrayListOf()) }

    internal fun importRecovered(context: Context, store: ChatStore, row: ChatStore.StoredChat): ReadState {
        val legacy = LegacyChatSource(context, isolatedReads = true)
        val snapshot = legacy.snapshot(row.chatId)
        if (!ChatStorageHealth.isAuthoritative(snapshot.state)) return snapshot.state
        // An unreadable original cannot become a verified empty chat merely
        // because its file disappeared.
        if (snapshot.state == ReadState.MISSING) return ReadState.FAILED
        val restored = row.copy(readable = true, revision = 0, historySaved = true,
            prefsJson = checkNotNull(TypedValueCodec.encodeMap(snapshot.values)))
        store.inTransaction {
            check(store.messageCount(row.chatId) == 0)
            store.putChat(restored)
            val replies = ReplyStatus()
            var position = 0L
            if (snapshot.state == ReadState.OK) legacy.visit(checkNotNull(snapshot.json)) {
                replies.add(it.isBot, it.completion)
                store.insertStreamed(row.chatId, position++, it)
                true
            }
            replies.save(store, row.chatId)
            check(legacy.matches(store, restored, snapshot))
        }
        return snapshot.state
    }

    fun read(context: Context, id: String, operation: DamagedChatOperation): ChatPreferences.ChatHistoryResult {
        fun empty(state: ReadState) = ChatPreferences.ChatHistoryResult(state, arrayListOf())
        return try {
            ChatSources.withInstalled(context) { store ->
                Lab.mark("state")
                var row = store.historyState(id) ?: return@withInstalled empty(ReadState.MISSING)
                if (!row.readable) {
                    val state = importRecovered(context, store, checkNotNull(store.getChat(id)))
                    if (!ChatStorageHealth.isAuthoritative(state)) {
                        if (state == ReadState.CORRUPT)
                            DamagedChatLog.record(context, id, operation, DamagedChatCause.CONTENTS_DAMAGED)
                        return@withInstalled empty(state)
                    }
                    ChatStorageHealth.clearReadFailure(context, "chat_$id")
                    row = checkNotNull(store.historyState(id))
                    check(row.readable)
                }
                val messages = arrayListOf<HashMap<String, Any>>()
                Lab.mark("rows")
                val any = store.visitPayloads(id) { payload ->
                    // Legacy lists can contain explicit null elements. Skip only
                    // those, never an empty, damaged or multi-value payload.
                    val reader = gson.newJsonReader(payload)
                    if (reader.peek() == JsonToken.NULL) reader.nextNull()
                    else {
                        @Suppress("UNCHECKED_CAST")
                        val message = gson.fromJson(reader, HashMap::class.java) as HashMap<String, Any>?
                        messages.add(checkNotNull(message))
                    }
                    check(reader.peek() == JsonToken.END_DOCUMENT)
                }
                Lab.mark("decoded")
                if (store.revision(id) != row.revision) return@withInstalled empty(ReadState.FAILED)
                val state = when {
                    any -> ReadState.OK
                    row.historySaved -> ReadState.EMPTY
                    else -> ReadState.MISSING
                }
                ChatPreferences.ChatHistoryResult(state, messages)
            }
        } catch (_: Exception) { empty(ReadState.FAILED) }
    }

    fun rename(context: Context, old: String, new: String, entry: Map<String, String>,
               files: ChatRenameTransaction.FileAccess): ChatRenameTransaction.Outcome =
        ChatSources.withInstalled(context) { store ->
            val row = checkNotNull(store.getChat(old))
            check(row.listOrder >= 0)
            val json = gson.toJson(entry)
            if (old == new) store.putChat(row.copy(listRowJson = json))
            else {
                check(store.getChat(new) == null)
                if (!row.readable) check(ChatStorageHealth.isAuthoritative(importRecovered(context, store, row)))
                val source = "settings.$old"
                val target = "settings.$new"
                val values = files.readAll(source).filterValues { it != null }
                val before = files.readAll(target)
                check(!SecurePrefs.isLockedName(source) && !SecurePrefs.isLockedName(target))
                try {
                    check(files.replaceAll(target, values) && files.readAll(target) == values)
                    check(store.renameChatId(old, new, json))
                } catch (failure: Exception) {
                    files.replaceAll(target, before)
                    throw failure
                }
            }
            ChatRenameTransaction.Outcome(true)
        }

    fun values(context: Context, id: String, repair: Boolean = false): Map<String, Any> = ChatSources.withInstalled(context) { store ->
        val row = checkNotNull(store.getChat(id))
        if (!row.readable && repair) {
            val snapshot = LegacyChatSource(context, isolatedReads = true).snapshot(id)
            // Only explicit repair can replace an absent original. The row
            // may retain typed values captured before that file disappeared.
            check(snapshot.state == ReadState.CORRUPT || snapshot.state == ReadState.MISSING)
            checkNotNull(TypedValueCodec.decodeMap(row.prefsJson)) + snapshot.values
        } else {
            check(row.readable)
            checkNotNull(TypedValueCodec.decodeMap(row.prefsJson))
        }
    }

    fun token(context: Context, id: String): String = ChatSources.withInstalled(context) { store ->
        DatabaseChatSource(store, LegacyChatSource(context)).changeToken(id) ?: "missing"
    }

    /** Never build a JSON array for the conversation. Each message uses the
     * same splitting and attachment representation as the staging reader. */
    fun save(context: Context, id: String, messages: List<HashMap<String, Any>>,
             values: Map<String, Any>, pending: Boolean = false, repair: Boolean = false): Boolean =
        ChatSources.withInstalled(context) { store ->
            val row = checkNotNull(store.getChat(id))
            check(row.readable || repair)
            if (pending) check(row.listOrder == PENDING)
            store.inTransaction {
                store.putChat(row.copy(prefsJson = checkNotNull(TypedValueCodec.encodeMap(values)), readable = true))
                fun messageAt(index: Int): ChatSource.Message {
                    val map = messages[index]
                    return object : ChatSource.Message(
                        map[SearchableMessageProjection.MESSAGE_ID_KEY] as? String, map["isBot"].toString() == "true"
                    ) {
                        override val payloadJson get() = gson.toJson(map)
                        override fun copyPayloadTo(out: Appendable) = StreamingJson.writeMap(gson, map, out)
                    }
                }
                if (repair) {
                    store.replaceAllMessages(id, emptySequence())
                    for (index in messages.indices) {
                        val message = messageAt(index)
                        store.insertStreamed(id, index.toLong(), message)
                        store.compareStreamed(id, index.toLong(), message)
                    }
                } else {
                    store.syncHistory(id, messages.size, { index, savedId, bot, reader ->
                        val map = messages[index]
                        savedId == (map[SearchableMessageProjection.MESSAGE_ID_KEY] as? String) &&
                            bot == (map["isBot"].toString() == "true") &&
                            map == gson.fromJson(reader, HashMap::class.java)
                    }, ::messageAt)
                }
                store.setMeta("failedReplies.$id", if (MessageCompletionState.chatShowsErrorAvatar(messages)) "1" else "0")
                if (repair) {
                    check(store.messageCount(id) == messages.size)
                    check(TypedValueCodec.decodeMap(checkNotNull(store.getChat(id)).prefsJson) == values)
                }
                true
            }
        }
}

/** Derive the avatar while a migration or restore is already walking messages.
 * Drawing a preview then needs just the first payload and this flag. */
internal class ReplyStatus {
    private var complete = false
    private var failed = false
    fun add(bot: Boolean, state: String?) {
        if (!bot || complete) return
        complete = MessageCompletionState.isComplete(state)
        if (MessageCompletionState.isTerminalFailure(state)) failed = true
    }

    fun save(store: ChatStore, id: String) =
        store.setMeta("failedReplies.$id", if (failed && !complete) "1" else "0")
}
