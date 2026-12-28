package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.UUID
import org.json.JSONObject
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.documents.LocalDocuments

/** Builds an isolated encrypted database from an extracted chats.json.
 * The caller owns a successful stage and must discard it after use.
 * No storage authority, production key or live chat file is changed here.
 */
internal object ChatDatabaseRestoreStage {
    class Rejected(val reason: PortableChatRestorePlan.Reason) : Exception()

    private data class Selection(val index: Int, val saved: Boolean)

    // Settings belong to settings.<id>, never to chat history preferences.
    // Keep them encrypted beside the chat stage until both can be committed together.
    class Prepared(val chats: StagedChatDatabase, internal val settings: StagedChatDatabase) {
        internal var format = ChatLogicalSerializer.FORMAT_V3
        internal var duplicateRows = 0
        internal var pdfs = emptyList<ChatsArtifactScanner.PdfRef>()
        internal var images = emptyList<ChatsArtifactScanner.SnapshotImageRef>()
        val store: ChatStore get() = chats.store

        fun settingsFor(id: String): Map<String, Any> =
            checkNotNull(TypedValueCodec.decodeMap(checkNotNull(settings.store.getMeta("settings.$id"))))

        fun close() {
            chats.close()
            settings.close()
        }

        fun discard(): Boolean {
            val removed = settings.discard()
            return chats.discard() && removed
        }
    }

    fun build(context: Context, artifact: File, key: ByteArray): Prepared =
        build(context, key) { artifact.inputStream() }

    fun build(context: Context, key: ByteArray, open: () -> InputStream): Prepared {
        require(key.isNotEmpty())
        // Validate before writing. Headers (including history_saved) may follow messages.
        // Keep just the winning row index for each identity, in original list order.
        val winners = linkedMapOf<String, Selection>()
        val sourceHash = scan(open(), object : ChatsArtifactScanner.Sink {
            override fun selected(index: Int, identity: PortableChatRestorePlan.IdentityResult.Ok,
                                  settings: List<ChatLogicalImportPlan.SettingEntry>, count: Int, digest: String) {
                require(identity.historySaved || count == 0)
                winners[identity.declaredId] = Selection(index, identity.historySaved)
            }
        }).first
        val stage = StagedChatDatabase.create(context, "restore", key.copyOf())
        var sidecar: StagedChatDatabase? = null
        try {
            val settingsStage = StagedChatDatabase.create(context, "settings", key.copyOf())
            sidecar = settingsStage
            val prepared = Prepared(stage, settingsStage)
            settingsStage.store.markListSaved()
            val store = stage.store
            val byIndex = winners.entries.associate { it.value.index to it.key }
            val retainedFolders = HashSet<String>()
            store.inTransaction {
                store.markListSaved()
                winners.entries.forEachIndexed { order, (id, selection) ->
                    store.putChat(ChatStore.StoredChat(id, order.toLong(), JSONObject().put("id", id).toString(),
                        "{}", true, 0L, selection.saved))
                }
                val replies = mutableMapOf<String, org.teslasoft.assistant.preferences.chatstore.ReplyStatus>()
                val (readHash, summary) = scan(open(), object : ChatsArtifactScanner.Sink {
                    override fun message(index: Int, message: JSONObject) {
                        val id = byIndex[index] ?: return
                        replies.getOrPut(id) { org.teslasoft.assistant.preferences.chatstore.ReplyStatus() }
                            .add(message.optBoolean("isBot", false), message.optString("state", ""))
                        val messageId = if (message.isNull("message_id")) null else message.getString("message_id")
                        store.appendMessage(id, ChatStore.MessageRow(messageId,
                            message.optBoolean("isBot", false), message.toString()))
                    }

                    override fun selected(index: Int, identity: PortableChatRestorePlan.IdentityResult.Ok,
                                          settings: List<ChatLogicalImportPlan.SettingEntry>, count: Int, digest: String) {
                        val id = byIndex[index] ?: return
                        check(id == identity.declaredId)
                        replies.remove(id)?.save(store, id)
                        val row = LinkedHashMap(identity.listRow)
                        row[ChatNavigationRepository.FOLDER_ID_KEY]?.let { retainedFolders.add(it) }
                        identity.documents?.let { data ->
                            val owner = UUID.randomUUID().toString()
                            row[LocalDocuments.OWNER] = owner
                            saveValue(store, LocalDocuments.stagedKey(owner), data)
                        }
                        val values = settings.associate { it.key to it.value }
                        check(values.size == settings.size)
                        val prefs = checkNotNull(TypedValueCodec.encodeMap(values))
                        settingsStage.store.setMeta("settings.$id", prefs)
                        check(prepared.settingsFor(id) == values)
                        val chat = checkNotNull(store.getChat(id)).copy(listRowJson = JSONObject(row).toString())
                        store.putChat(chat)
                        val actual = checkNotNull(store.getChat(id))
                        check(actual.copy(revision = chat.revision) == chat)
                        check(actual.historySaved == identity.historySaved)
                        verifyMessages(store, id, count, digest, identity.documents)
                    }
                })
                check(sourceHash.contentEquals(readHash))
                prepared.format = summary.format
                prepared.duplicateRows = summary.duplicateRows
                prepared.pdfs = summary.pdfRefs
                prepared.images = summary.snapshotImageRefs
                val folders = summary.folders.filter { it.id in retainedFolders }
                saveValue(store, ChatNavigationRepository.FOLDERS_KEY, ChatFolderPortableCodec.encodeStored(folders))
                saveValue(store, ChatNavigationRepository.SCHEMA_VERSION_KEY, ChatNavigationRepository.SCHEMA_VERSION)
            }
            check(stage.validate() && settingsStage.validate())
            return prepared
        } catch (failure: Throwable) {
            sidecar?.discard()
            stage.discard()
            throw failure
        }
    }

    private fun saveValue(store: ChatStore, key: String, value: Any) {
        store.putListState(key, checkNotNull(TypedValueCodec.encodeValue(value)))
        check(TypedValueCodec.decodeValue(checkNotNull(store.getListState(key))) == value)
    }

    private fun scan(input: InputStream, sink: ChatsArtifactScanner.Sink): Pair<ByteArray, ChatsArtifactScanner.Summary> {
        val hash = MessageDigest.getInstance("SHA-256")
        val result = DigestInputStream(input, hash).bufferedReader().use {
            ChatsArtifactScanner.scan(it, sink)
        }
        if (result is ChatsArtifactScanner.Result.Rejected) throw Rejected(result.reason)
        check(result is ChatsArtifactScanner.Result.Ok)
        return hash.digest() to result.summary
    }

    /** Recompute the scanner's ordered history digest from database payloads, including split rows. */
    private fun verifyMessages(store: ChatStore, id: String, count: Int, expected: String, documents: String?) {
        val hash = MessageDigest.getInstance("SHA-256")
        var seen = 0
        store.forEachMessageRef(id) { ref ->
            check(ref.seq == seen.toLong())
            if (seen++ > 0) hash.update(','.code.toByte())
            hash.update(ref.payloadJson().toByteArray(Charsets.UTF_8))
            true
        }
        documents?.let { hash.update(it.toByteArray(Charsets.UTF_8)) }
        check(seen == count && hash.digest().joinToString("") { "%02x".format(it) } == expected)
    }
}
