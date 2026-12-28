package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.security.MessageDigest
import org.json.JSONObject
import org.teslasoft.assistant.preferences.backup.ChatDatabasePublication
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.documents.LocalDocuments

/** Reuse the portable conflict rules without rebuilding a collection of histories. */
internal object ChatDatabaseMerge {
    private class History(
        val store: ChatStore, val row: ChatStore.StoredChat,
        val pdfs: List<ChatsArtifactScanner.PdfRef>? = null,
        val images: List<ChatsArtifactScanner.SnapshotImageRef>? = null
    ) :
        ChatLogicalImportPlan.StoredHistory {
        val id get() = row.chatId
        override val digest: String
        override val latest: Long
        val count: Int

        init {
            val hash = MessageDigest.getInstance("SHA-256")
            var time = 0L
            var size = 0
            store.forEachMessageRef(id) { ref ->
                val payload = ref.payloadJson()
                hash.update(payload.toByteArray(Charsets.UTF_8))
                hash.update(0.toByte())
                val message = JSONObject(payload)
                time = maxOf(time, message.optLong("messageTime", 0),
                    message.optLong(ChatMergePlanner.MESSAGE_MODIFIED_AT_KEY, 0))
                size++
                true
            }
            latest = time
            count = size
            digest = hash.digest().joinToString("") { "%02x".format(it) }
        }

        override fun visit(action: (JSONObject) -> Boolean) {
            store.forEachMessageRef(id) { ref -> action(JSONObject(ref.payloadJson())) }
        }

        override fun historyJson(): String = buildString {
            append('[')
            var size = 0
            store.forEachMessageRef(id) { ref ->
                if (size++ > 0) append(',')
                append(ref.payloadJson())
                true
            }
            check(size == count)
            append(']')
        }

        override fun sameMessages(other: ChatLogicalImportPlan.StoredHistory): Boolean {
            if (other !is History || count != other.count || digest != other.digest) return false
            var position = 0
            var after = Long.MIN_VALUE
            var equal = true
            store.forEachMessageRef(id) { ref ->
                val right = checkNotNull(other.store.firstAfter(other.id, after))
                after = right.seq
                position++
                equal = ref.payloadJson() == right.payloadJson && ref.messageId == right.messageId &&
                    ref.isBot == right.isBot && store.includeTextIds(id, ref.seq) ==
                    other.store.includeTextIds(other.id, right.seq) &&
                    store.includeTextIds(id, ref.seq).all { part ->
                        store.readIncludeText(id, ref.seq, part) == other.store.readIncludeText(other.id, right.seq, part)
                    }
                equal
            }
            return equal && position == count
        }
    }

    // Scanner references follow the source even when Keep Both assigns a new ID.
    fun pdfs(chat: ChatLogicalImportPlan.ChatPlan) = (chat.storedHistory as? History)?.pdfs
    fun images(chat: ChatLogicalImportPlan.ChatPlan) = (chat.storedHistory as? History)?.images

    fun plan(
        store: ChatStore, stage: ChatDatabaseRestoreStage.Prepared? = null, settings: (String) -> Map<String, *>
    ): PortableChatRestorePlan.Plan {
        val pdfs = stage?.pdfs?.groupBy { it.chatId }
        val images = stage?.images?.groupBy { it.chatId }
        val chats = store.listChats().map { row ->
            check(row.readable)
            val fields = JSONObject(row.listRowJson)
            val listRow = fields.keys().asSequence().associateWith { fields.getString(it) }.toMutableMap()
            val documents = listRow.remove(LocalDocuments.OWNER)?.let { owner ->
                TypedValueCodec.decodeValue(checkNotNull(store.getListState(LocalDocuments.stagedKey(owner)))) as String
            }
            val history = History(store, row, pdfs?.getOrDefault(row.chatId, emptyList()),
                images?.getOrDefault(row.chatId, emptyList()))
            val entries = settings(row.chatId).toSortedMap().map { (key, value) ->
                val encoded = checkNotNull(TypedValueCodec.encodeValue(value))
                ChatLogicalImportPlan.SettingEntry(key, JSONObject(encoded).getString("t"), checkNotNull(value))
            }
            ChatLogicalImportPlan.ChatPlan(row.chatId, listRow, "[]", history.count, entries,
                row.historySaved, documents, history)
        }
        return PortableChatRestorePlan.Plan(chats, folders(store))
    }

    fun folders(store: ChatStore): List<PortableChatRestorePlan.FolderPlan> {
        val raw = store.getListState(ChatNavigationRepository.FOLDERS_KEY)
        return if (raw == null) emptyList() else checkNotNull(
            ChatFolderPortableCodec.decodeStored(TypedValueCodec.decodeValue(raw) as String)
        ).map { PortableChatRestorePlan.FolderPlan(it.id, it.name, it.pinned) }
    }

    fun prepare(
        context: Context, current: ChatStore, incoming: ChatDatabaseRestoreStage.Prepared, key: ByteArray,
        folders: Map<String, ChatMergePlanner.FolderResolution>,
        chats: Map<String, ChatMergePlanner.ChatResolution>,
        options: ChatMergePlanner.Options,
        protectedIds: Set<String>
    ): ChatDatabaseRestoreStage.Prepared {
        check(current.integrityOk())
        val generation = current.generation()
        val live = plan(current) { ChatDatabasePublication.currentSettings(context, it) }
        val backup = plan(incoming.store, incoming, incoming::settingsFor)
        val result = ChatMergePlanner.plan(live, backup, folders, chats, options, protectedIds)
        check(result is ChatMergePlanner.Result.Ready)
        val prepared = materialize(context, result.plan, key, current, incoming)
        if (current.generation() != generation) {
            prepared.discard()
            error("chat source changed")
        }
        return prepared
    }

    /** The unified planner already resolved conflicts, including links across categories.
     * Do not plan a second time or allocate another ID for Keep Both. */
    fun materialize(
        context: Context, plan: PortableChatRestorePlan.Plan, key: ByteArray,
        current: ChatStore?, incoming: ChatDatabaseRestoreStage.Prepared? = null,
        captured: PortableChatRestorePlan.Plan? = null
    ): ChatDatabaseRestoreStage.Prepared {
        val retained = captured?.chats?.associateBy { it.chatId }
        val target = StagedChatDatabase.create(context, "merge", key.copyOf())
        var settings: StagedChatDatabase? = null
        try {
            val side = StagedChatDatabase.create(context, "mergesettings", key.copyOf())
            settings = side
            val prepared = ChatDatabaseRestoreStage.Prepared(target, side)
            val restored = plan.chats.mapNotNull { selected ->
                val origin = selected.storedHistory as History
                if (origin.store === incoming?.store) origin.id to selected.chatId else null
            }.toMap()
            prepared.pdfs = incoming?.pdfs.orEmpty().mapNotNull { ref ->
                restored[ref.chatId]?.let { ref.copy(chatId = it) }
            }
            prepared.images = incoming?.images.orEmpty().mapNotNull { ref ->
                restored[ref.chatId]?.let { ref.copy(chatId = it) }
            }
            val output = target.store
            output.inTransaction {
                output.markListSaved()
                if (current != null) for (name in current.listStateKeys()) {
                    output.putListState(name, checkNotNull(current.getListState(name)))
                }
                val catalog = ChatFolderPortableCodec.encodeStored(plan.folders)
                output.putListState(ChatNavigationRepository.FOLDERS_KEY, checkNotNull(TypedValueCodec.encodeValue(catalog)))
                output.putListState(ChatNavigationRepository.SCHEMA_VERSION_KEY,
                    checkNotNull(TypedValueCodec.encodeValue(ChatNavigationRepository.SCHEMA_VERSION)))
                plan.chats.forEachIndexed { order, selected ->
                    val selectedHistory = selected.storedHistory as History
                    val id = selected.chatId
                    // Portable capture omits private metadata, preview and the live
                    // document owner. Keep the exact row for a retained conversation.
                    val original = if (current != null && retained?.get(id)?.storedHistory === selectedHistory)
                        checkNotNull(current.getChat(id)) else null
                    val source = if (original != null) History(checkNotNull(current), original) else selectedHistory
                    val fields = LinkedHashMap(selected.listRow)
                    if (original == null) selected.documents?.let { docs ->
                        val owner = JSONObject(source.row.listRowJson).getString(LocalDocuments.OWNER)
                        fields[LocalDocuments.OWNER] = owner
                        output.putListState(LocalDocuments.stagedKey(owner), checkNotNull(TypedValueCodec.encodeValue(docs)))
                    }
                    val row = original?.copy(listOrder = order.toLong()) ?: source.row.copy(chatId = id, listOrder = order.toLong(),
                        listRowJson = JSONObject(fields).toString())
                    output.putChat(row)
                    output.setMeta("failedReplies.$id", source.store.getMeta("failedReplies.${source.id}") ?: "0")
                    source.store.forEachMessageRef(source.id) { ref ->
                        val seq = output.appendMessage(id, ChatStore.MessageRow(ref.messageId, ref.isBot, ref.payloadJson()))
                        for (part in source.store.includeTextIds(source.id, ref.seq)) {
                            val text = checkNotNull(source.store.readIncludeText(source.id, ref.seq, part))
                            check(output.putIncludeText(id, seq, part, text))
                        }
                        true
                    }
                    val stored = checkNotNull(output.getChat(id))
                    check(stored.copy(revision = row.revision) == row)
                    check(source.sameMessages(History(output, stored)))
                    val values = selected.settings.associate { it.key to it.value }
                    side.store.setMeta("settings.$id", checkNotNull(TypedValueCodec.encodeMap(values)))
                    check(prepared.settingsFor(id) == values)
                }
            }
            check(target.validate() && side.validate())
            return prepared
        } catch (failure: Throwable) {
            settings?.discard()
            target.discard()
            throw failure
        }
    }
}
