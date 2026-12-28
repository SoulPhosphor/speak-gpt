package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.backup.RecoveryOperationGate
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource.Inventory
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource.Snapshot

/** Builds only the disposable migration stage. No startup trigger, authority
 * write, live database swap or preference repair belongs here. */
internal class ChatMigrationStage(
    context: Context,
    private val available: () -> Long = { context.filesDir.usableSpace },
    private val boundary: (Boundary, Int) -> Unit = { _, _ -> }
) {
    enum class Boundary { LIST, MESSAGE, VERIFIED, COMMITTED, RECHECKED }
    data class Result(val copied: Int, val resumed: Int, val unreadable: Int)

    private val app = context.applicationContext
    private val legacy = LegacyChatSource(app, isolatedReads = true)

    fun prepare(key: ByteArray, progress: (Int, Int) -> Unit = { _, _ -> }): Result =
        build(key, progress, verifyNow = true)

    // The journaled publisher performs the final comparison on the reopened file.
    internal fun build(key: ByteArray, progress: (Int, Int) -> Unit, verifyNow: Boolean): Result =
        RecoveryOperationGate.runExclusive {
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                requireLegacy()
                check(key.isNotEmpty() && available() > 0)
                val inventory = legacy.inventory()
                val stage = StagedChatDatabase.resumeMigration(app, key)
                try {
                    // A stage is replaceable. Never remove a live or original file.
                    if (!stage.validate()) {
                        check(stage.discard())
                        error("Invalid migration stage")
                    }
                    copy(stage.store, inventory, progress).also { if (verifyNow) recheck(stage.store) }
                } finally {
                    stage.close()
                }
            }
        }

    private fun requireLegacy() {
        check(ChatStorageAuthority.current(app) == ChatStorageAuthority.Authority.LEGACY)
        check(!ChatHistoryWriteOrder.shared.hasBackgroundWork())
    }

    private fun copy(store: ChatStore, inventory: Inventory, progress: (Int, Int) -> Unit): Result {
        val entries = inventory.list.chats
        val ids = entries.mapTo(hashSetOf()) { it.chatId }
        store.inTransaction {
            for (row in store.listChats()) if (row.chatId !in ids) store.forgetStagedChat(row.chatId)
            store.replaceStagedList(inventory.list.state != ReadState.MISSING, inventory.values)
            store.setMeta("migration.list", listToken(inventory))
        }
        boundary(Boundary.LIST, 0)
        var copied = 0
        var unreadable = 0
        progress(0, entries.size)
        entries.forEachIndexed { index, entry ->
            check(available() > 0)
            val snapshot = legacy.snapshot(entry.chatId)
            val row = row(entry, index, snapshot)
            if (!row.readable) unreadable++
            val marker = "verified.${row.chatId}"
            val token = token(row, snapshot)
            if (store.getMeta(marker) != token || !legacy.matches(store, row, snapshot)) {
                store.inTransaction {
                    store.forgetStagedChat(row.chatId)
                    store.putChat(row)
                    val replies = ReplyStatus()
                    var position = 0L
                    if (snapshot.state == ReadState.OK) legacy.visit(checkNotNull(snapshot.json)) { message ->
                        replies.add(message.isBot, message.completion)
                        store.insertStreamed(row.chatId, position++, message)
                        boundary(Boundary.MESSAGE, index)
                        true
                    }
                    replies.save(store, row.chatId)
                    check(legacy.matches(store, row, snapshot))
                    store.setMeta(marker, token)
                    boundary(Boundary.VERIFIED, index)
                }
                copied++
            }
            boundary(Boundary.COMMITTED, index)
            progress(index + 1, entries.size)
        }
        check(store.integrityOk())
        return Result(copied, entries.size - copied, unreadable)
    }

    /** Repeat under the same gate immediately before journaled publication. */
    internal fun recheck(store: ChatStore) {
        requireLegacy()
        val current = legacy.inventory()
        check(store.getMeta("migration.list") == listToken(current))
        check(store.listSaved() == (current.list.state != ReadState.MISSING))
        check(store.listStateKeys().toSet() == current.values.keys)
        for ((name, value) in current.values) {
            check(TypedValueCodec.decodeValue(checkNotNull(store.getListState(name))) == value)
        }
        check(store.listChats().map { it.chatId } == current.list.chats.map { it.chatId })
        current.list.chats.forEachIndexed { index, entry ->
            val snapshot = legacy.snapshot(entry.chatId)
            val expected = row(entry, index, snapshot)
            check(store.getMeta("verified.${entry.chatId}") == token(expected, snapshot))
            check(legacy.matches(store, expected, snapshot))
        }
        boundary(Boundary.RECHECKED, current.list.chats.size)
        requireLegacy()
    }

    private fun row(entry: ChatSource.ChatEntry, index: Int, snapshot: Snapshot) =
        ChatStore.StoredChat(entry.chatId, index.toLong(), entry.listRowJson,
            checkNotNull(TypedValueCodec.encodeMap(snapshot.values)), ChatStorageHealth.isAuthoritative(snapshot.state),
            0L, snapshot.state != ReadState.MISSING)

    private fun token(row: ChatStore.StoredChat, snapshot: Snapshot) =
        legacy.fingerprint(snapshot.state.name, snapshot.json.orEmpty(), row.listRowJson, row.prefsJson)

    private fun listToken(inventory: Inventory): String {
        val fields = mutableListOf(inventory.list.state.name, inventory.list.chats.size.toString())
        for (entry in inventory.list.chats) fields.add(legacy.fingerprint(entry.listRowJson))
        for ((name, value) in inventory.values.toSortedMap()) {
            fields.add(legacy.fingerprint(name, checkNotNull(TypedValueCodec.encodeValue(value))))
        }
        return legacy.fingerprint(*fields.toTypedArray())
    }
}

internal fun LegacyChatSource.matches(store: ChatStore, expected: ChatStore.StoredChat, snapshot: Snapshot): Boolean {
    val actual = store.getChat(expected.chatId) ?: return false
    if (actual.copy(revision = 0L) != expected || TypedValueCodec.decodeMap(actual.prefsJson) != snapshot.values) return false
    var position = 0L
    try {
        if (snapshot.state == ReadState.OK) visit(checkNotNull(snapshot.json)) { message ->
            store.compareStreamed(expected.chatId, position++, message)
            true
        }
    } catch (_: IllegalStateException) {
        return false
    }
    return position == store.messageCount(expected.chatId).toLong()
}
