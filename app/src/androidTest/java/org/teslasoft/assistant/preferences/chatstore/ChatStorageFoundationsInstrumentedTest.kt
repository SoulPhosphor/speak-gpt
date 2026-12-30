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

package org.teslasoft.assistant.preferences.chatstore

import android.content.Context
import org.teslasoft.assistant.preferences.backup.readable.ReadableBackupCategory
import org.teslasoft.assistant.preferences.backup.readable.ReadableBackupState
import org.teslasoft.assistant.preferences.backup.readable.ReadableChatBackup
import org.teslasoft.assistant.preferences.backup.readable.ReadableDataBackup
import org.teslasoft.assistant.preferences.memory.MemoryExporter
import android.content.SharedPreferences
import org.teslasoft.assistant.preferences.backup.ChatMigration
import org.teslasoft.assistant.preferences.backup.verifyExportDuringWrite
import org.teslasoft.assistant.preferences.backup.BackupType
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreCoordinator
import org.teslasoft.assistant.preferences.backup.DirectDatabaseRestoreJournal
import org.teslasoft.assistant.preferences.memory.DatabaseKeys
import org.teslasoft.assistant.app.ChatMigrationStartup
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex
import org.teslasoft.assistant.preferences.chatnavigation.ChatListIndex.Part
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.archivist.Archivist
import org.teslasoft.assistant.preferences.memory.scan.ChatScanSource
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.gson.JsonParser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation

/**
 * The shared chat-storage interfaces (chat-storage-and-backup-plan.md §4.2):
 * both [ChatSource] implementations give the same answers for the same chats,
 * damaged data is never presented as empty, and the authority flag and staged
 * databases behave as the later steps rely on.
 */
@RunWith(AndroidJUnit4::class)
class ChatStorageFoundationsInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val key = "chat-foundations-test-key".toByteArray()
    private val chatIds = listOf("fa1", "fa2", "fa3")
    private val stores = ArrayList<ChatStore>()
    @Test
    fun migrationBlocksChatEntryAndUsesSharedProgressLayout() {
        androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val themed = android.view.ContextThemeWrapper(context, org.teslasoft.assistant.R.style.UI_Material)
            val view = android.view.LayoutInflater.from(themed).inflate(org.teslasoft.assistant.R.layout.chat_migration, null)
            assertNotNull(view.findViewById<android.view.View>(org.teslasoft.assistant.R.id.migration_bar))
            try {
                ChatMigrationStartup.progress.value = ChatMigrationStartup.Progress(1, 3)
                val factory = org.teslasoft.assistant.app.ChatStartupFactory()
                for (name in listOf("MainActivity", "ChatActivity", "ChatOutlineActivity")) {
                    val activity = factory.instantiateActivity(context.classLoader,
                        "org.teslasoft.assistant.ui.activities.$name", android.content.Intent())
                    assertTrue(activity is org.teslasoft.assistant.app.MigrationProgressActivity)
                }
            } finally { ChatMigrationStartup.finish() }
        }
    }

    private class PowerLoss : Error()

    private fun disposableMigration(test: () -> Unit) {
        check(!context.getDatabasePath(ChatStore.DATABASE_NAME).exists())
        check(!DirectDatabaseRestoreCoordinator.hasPending(context))
        check(DatabaseKeys.readState(context, DatabaseKeys.KEY_CHATS) === DatabaseKeys.StoredKeyState.Absent)
        try {
            writeLegacy()
            test()
        } finally {
            ChatMigrationStartup.finish()
            DirectDatabaseRestoreJournal.root(context, BackupType.CHATS).deleteRecursively()
            ChatSources.invalidateInstalled()
            context.deleteDatabase(ChatStore.DATABASE_NAME)
            DatabaseKeys.clearExisting(context, DatabaseKeys.KEY_CHATS)
            ChatStorageAuthority.clearForTest(context)
            clearMigration()
        }
    }

    @Test
    fun migrationRestartsOnEitherSideOfAuthorityCommit() {
        ChatMigrationStartup.begin(context)
        assertFalse(ChatMigrationStartup.running)
        for (stop in ChatMigration.Step.values()) disposableMigration {
            val list = ChatListStorage.get(context)
            val progress = mutableListOf<Int>()
            try {
                ChatMigration(context) { if (it == stop) throw PowerLoss() }.run { done, total ->
                    assertEquals(3, total)
                    progress.add(done)
                }
                error("Missed interruption")
            } catch (_: PowerLoss) {}
            assertEquals(listOf(0, 1, 2, 3), progress)
            ChatStorageAuthority.forgetCachedForTest()
            assertTrue(DirectDatabaseRestoreCoordinator.recoverAll(context))
            assertFalse(DirectDatabaseRestoreCoordinator.hasPending(context))
            if (stop != ChatMigration.Step.PUBLISHED) {
                assertTrue(ChatStorageAuthority.legacy(context))
                assertFalse(context.getDatabasePath(ChatStore.DATABASE_NAME).exists())
                assertEquals(3, ChatMigration(context).run().resumed)
            }
            assertEquals(ChatStorageAuthority.Authority.DATABASE, ChatStorageAuthority.current(context))
            assertTrue(list.edit().putInt("post_migration", 42).commit())
            assertFalse(SecurePrefs.get(context, "chat_list").contains("post_migration"))
            assertEquals(history1, SecurePrefs.get(context, "chat_fa1").getString("chat", null))
            ChatSources.withInstalled(context) { store ->
                assertTrue(store.integrityOk())
                assertEquals(chatIds, store.listChats().map { it.chatId })
                assertEquals(3, store.messageCount("fa1"))
                assertEquals(42, list.getInt("post_migration", 0))
            }
        }
    }

    @Test
    fun migrationRefusesPendingWorkSpaceAndMissingKey() = disposableMigration {
        assertTrue(runCatching { ChatMigration(context, { 1L }).run() }.isFailure)
        val pending = SecurePrefs.get(context, "pending_conversation_journal")
        check(pending.edit().putString("fa1", "unsettled").commit())
        try {
            assertTrue(runCatching { ChatMigration(context).run() }.isFailure)
        } finally { check(pending.edit().remove("fa1").commit()) }
        check(DatabaseKeys.replaceExisting(context, DatabaseKeys.KEY_CHATS, key))
        ChatMigrationStage(context).prepare(key)
        check(DatabaseKeys.clearExisting(context, DatabaseKeys.KEY_CHATS))
        assertTrue(runCatching { ChatMigration(context).run() }.isFailure)
        assertTrue(ChatStorageAuthority.legacy(context))
        check(DatabaseKeys.replaceExisting(context, DatabaseKeys.KEY_CHATS, key))
        val active = context.getDatabasePath(ChatStore.DATABASE_NAME)
        active.writeText("damaged")
        assertTrue(runCatching { ChatMigration(context).run() }.isFailure)
        assertEquals("damaged", active.readText())
        assertTrue(ChatStorageAuthority.legacy(context))
    }

    @Test
    fun migrationRejectsNewerSourceAndAlteredStage() = disposableMigration {
        val history = SecurePrefs.get(context, "chat_fa1")
        val changed = ChatMigration(context) { step ->
            if (step == ChatMigration.Step.INSTALLED)
                check(history.edit().putLong("content_modified_at", 42L).commit())
        }
        assertTrue(runCatching { changed.run() }.isFailure)
        assertTrue(ChatStorageAuthority.legacy(context))
        assertFalse(DirectDatabaseRestoreCoordinator.hasPending(context))
        val altered = ChatMigration(context) { step ->
            if (step == ChatMigration.Step.STAGED) {
                val password = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
                val stage = StagedChatDatabase.resumeMigration(context, password)
                try { check(stage.store.deleteChat("fa1")) } finally { stage.close(); password.fill(0) }
            }
        }
        assertTrue(runCatching { altered.run() }.isFailure)
        assertTrue(ChatStorageAuthority.legacy(context))
        assertEquals(42L, history.getLong("content_modified_at", 0L))
        assertEquals(1, ChatMigration(context).run().copied)
    }

    @Test
    fun migratedNullBetweenMessagesDoesNotHideTheConversation() = disposableMigration {
        val history = """[{"message":"first","isBot":false},null,{"message":"last","isBot":true}]"""
        check(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", history).commit())
        ChatMigration(context).run()
        fun read() = HistoryStorage.read(context, "fa1", DamagedChatOperation.OPENING_A_CHAT)
        val result = read()
        assertEquals(ReadState.OK, result.state)
        assertEquals(listOf("first", "last"), result.messages.map { it["message"] })
        ChatSources.withInstalled(context) { store ->
            assertEquals(3, store.messageCount("fa1"))
            assertEquals("null", store.messageAt("fa1", 1)?.payloadJson)
            store.writableDatabase.execSQL(
                "UPDATE messages SET payload_json = 'null {}' WHERE chat_id = 'fa1' AND seq = 1")
        }
        assertEquals(ReadState.FAILED, read().state)
    }

    @Test
    fun exportKeepsOneVersionWhileARealSaveWaits() = disposableMigration {
        val cases = listOf("fa1" to 41, "fa2" to 4001)
        for ((chat, count) in cases) {
            val rows = (1..count).joinToString(prefix = "[", postfix = "]") { n ->
                """{"message":"row $n 🌙","isBot":${n % 2 == 0},"message_id":"${java.util.UUID(count.toLong(), n.toLong())}","messageNumber":$n}"""
            }
            check(SecurePrefs.get(context, "chat_$chat").edit().putString("chat", rows).commit())
        }
        ChatMigration(context).run()
        for ((chat, count) in cases) {
            verifyExportDuringWrite(context, chat, "recovery_$count")
        }
    }

    @Test
    fun migrationSerializesAWaitingFolderWriter() = disposableMigration {
        val list = ChatListStorage.get(context)
        val started = java.util.concurrent.CountDownLatch(1)
        val write = java.util.concurrent.FutureTask<Boolean> {
            started.countDown()
            list.edit().putInt("waiting", 7).commit()
        }
        ChatMigration(context) { step ->
            if (step == ChatMigration.Step.PREPARED) {
                Thread(write).start()
                assertTrue(started.await(5, java.util.concurrent.TimeUnit.SECONDS))
                assertFalse(write.isDone)
            }
        }.run()
        assertTrue(write.get(5, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(7, list.getInt("waiting", 0))
        assertFalse(SecurePrefs.get(context, "chat_list").contains("waiting"))
    }

    private val stages = ArrayList<StagedChatDatabase>()

    private val history1 = """[
        {"message":"Hello 😀 <b>","isBot":false,"messageTime":1.7E12,"message_id":"m-1"},
        {"message":"Hi","isBot":true,"variants":"[\"a\",\"b\"]","unknown":{"nested":[1,2.50,null]}},
        null
    ]"""

    @Before
    fun prepare() {
        clearMigration()
        resetLegacyFiles()
        ChatStorageAuthority.clearForTest(context)
    }

    @After
    fun cleanup() {
        clearMigration()
        stores.forEach { runCatching { it.close() } }
        stages.forEach { runCatching { it.discard() } }
        resetLegacyFiles()
        ChatStorageAuthority.clearForTest(context)
    }

    private fun resetLegacyFiles() {
        SecurePrefs.get(context, LegacyChatSource.LIST_FILE).edit().clear().commit()
        chatIds.forEach { SecurePrefs.get(context, LegacyChatSource.historyFile(it)).edit().clear().commit() }
    }

    private fun writeLegacy() {
        assertTrue(SecurePrefs.get(context, LegacyChatSource.LIST_FILE).edit()
            .putString(LegacyChatSource.LIST_KEY, """[
                {"name":"First","id":"fa1","pinned":"true"},
                {"name":"Second","id":"fa2"},
                {"name":"Third","id":"fa3"}
            ]""")
            .putString("folders", """[{"id":"f1","name":"Stories"}]""")
            .putLong("list_revision", 7L)
            .commit())
        assertTrue(SecurePrefs.get(context, "chat_fa1").edit()
            .putString(LegacyChatSource.HISTORY_KEY, history1)
            .putLong("content_modified_at", 1_700_000_000_123L)
            .putBoolean("flag", true)
            .putStringSet("tags", setOf("x", "y"))
            .commit())
        assertTrue(SecurePrefs.get(context, "chat_fa2").edit()
            .putString(LegacyChatSource.HISTORY_KEY, "[]")
            .commit())
        // fa3 has never been saved: its history key is missing.
    }

    private fun openStore(): ChatStore =
        ChatStore.open(context, key, ChatStore.CloseOnCorruption, "chat-foundations-${System.nanoTime()}.db")
            .also { stores.add(it) }

    /** A message as read during the visit (payloads must be read then). */
    private data class Read(val payloadJson: String, val messageId: String?, val isBot: Boolean)

    private fun messages(source: ChatSource, chatId: String): Pair<ReadState, List<Read>> {
        val out = ArrayList<Read>()
        val state = source.readHistory(chatId, DamagedChatOperation.RECOVERY_BACKUP) {
            out.add(Read(it.payloadJson, it.messageId, it.isBot))
            true
        }
        return state to out
    }


    /** Copy everything [legacy] holds into [store], the way migration will. */
    private fun copyInto(store: ChatStore, legacy: ChatSource) {
        val list = legacy.readList()
        assertEquals(ReadState.OK, list.state)
        list.chats.forEachIndexed { index, entry ->
            val values = legacy.readChatValues(entry.chatId)
            assertEquals(ReadState.OK, values.state)
            val (state, read) = messages(legacy, entry.chatId)
            assertTrue(state == ReadState.OK || state == ReadState.EMPTY || state == ReadState.MISSING)
            store.putChat(ChatStore.StoredChat(
                entry.chatId, index.toLong(), entry.listRowJson,
                TypedValueCodec.encodeMap(values.values)!!, readable = true, revision = 0,
                historySaved = state != ReadState.MISSING
            ))
            if (state != ReadState.MISSING) {
                store.replaceAllMessages(entry.chatId, read.asSequence().map {
                    ChatStore.MessageRow(it.messageId, it.isBot, it.payloadJson)
                })
            }
        }
        val listValues = legacy.readListValues()
        assertEquals(ReadState.OK, listValues.state)
        listValues.values.forEach { (k, v) -> store.putListState(k, TypedValueCodec.encodeValue(v)!!) }
    }

    @Test
    fun metadataAndCombinedDrawerReads() {
        ChatListIndex.runOnWorkerForTest {
            val chats = ChatPreferences.getChatPreferences()
            val list = SecurePrefs.get(context, LegacyChatSource.LIST_FILE)
            val titles = """[{"name":"Same","id":"fa1"},{"name":"Same","id":"fa2"},{"name":"Third","id":"fa3"}]"""
            assertTrue(list.edit().putString("data", titles).commit())
            val body = "x".repeat(8192)
            val json = """[{"message":"$body","isBot":false,"bookmark":true,"messageTime":12345}]"""
            val size = json.toByteArray().size
            val files = chatIds.map { "chat_$it" }
            files.forEach { assertTrue(SecurePrefs.get(context, it).edit().putString("chat", json).commit()) }

            // Count only our three encrypted handles and value reads. Android
            // may already have the XML in memory even on a handle miss.
            @Suppress("UNCHECKED_CAST")
            val cache = SecurePrefs::class.java.getDeclaredField("cache").apply { isAccessible = true }
                .get(SecurePrefs) as MutableMap<String, SharedPreferences>
            val report = android.os.Bundle()
            fun measure(label: String, ids: List<String>, handles: Int) {
                val start = System.nanoTime()
                ids.forEach { assertEquals(1, chats.getChatById(context, it, DamagedChatOperation.CHAT_LIST).size) }
                val elapsed = System.nanoTime() - start
                assertEquals(handles, synchronized(SecurePrefs) { files.count { it in cache } })
                report.putString(label, "$handles handles, $elapsed ns")
            }
            SecurePrefs.invalidateCache(files)
            measure("first", listOf("fa1"), 1)
            measure("repeat", listOf("fa1", "fa1"), 1)
            measure("distinct", listOf("fa2", "fa3"), 3)
            measure("reopen", chatIds, 3)

            var reads = 0
            var bytes = 0
            fun checkReads(label: String, expected: Int) {
                assertEquals(label, expected, reads)
                assertEquals(label, expected * size, bytes)
                report.putString(label, "$reads reads, $bytes bytes")
                reads = 0
                bytes = 0
            }
            val db = "drawer-test-${System.nanoTime()}.db"
            val store = MemoryStore.openForTest(context, db, key)
            val order = ChatHistoryWriteOrder.shared
            try {
                synchronized(SecurePrefs) {
                    for (file in files) {
                        val prefs = cache.getValue(file)
                        cache[file] = object : SharedPreferences by prefs {
                            override fun getString(key: String?, defValue: String?): String? {
                                val value = prefs.getString(key, defValue)
                                if (key == "chat") {
                                    reads++
                                    bytes += value?.toByteArray()?.size ?: 0
                                }
                                return value
                            }
                        }
                    }
                }
                assertEquals(body, chats.getChatList(context).first()["first_message"])
                checkReads("preview", 3)
                val names = requireNotNull(Archivist.liveChatNamesById(context))
                assertEquals(mapOf("fa1" to "Same", "fa2" to "Same", "fa3" to "Third"), names)
                assertTrue(list.edit().putString("data", titles.replaceFirst("Same", "Renamed")).commit())
                assertEquals("Renamed", Archivist.liveChatNamesById(context)?.get("fa1"))
                checkReads("names", 0)

                val source = ChatListIndex.ChatSource(context, store)
                val both = setOf(Part.CONTENT, Part.MEMORY)
                // Exercise the old two production paths independently on the same input.
                val content = requireNotNull(source.read("fa1", setOf(Part.CONTENT))?.content)
                val memory = requireNotNull(source.read("fa1", setOf(Part.MEMORY))?.memory)
                checkReads("separate", 2)
                assertTrue(content.hasBookmarks)
                assertEquals(12345L, content.startedAt)
                assertEquals("pending", memory.state)
                assertEquals(ChatListIndex.Update(content = content, memory = memory), source.read("fa1", both))
                checkReads("combined", 1)

                val rows = listOf(hashMapOf<String, Any>("message" to " ", MessageIdentity.KEY to "saved"),
                    hashMapOf<String, Any>("message" to "waiting", "messageTime" to 333L))
                assertEquals(listOf("saved", "unsaved:1"), ChatScanSource.peekMessages(rows).map { it.id })
                assertFalse(rows.last().containsKey(MessageIdentity.KEY))
                order.saveInBackground("fa1", order.claim("fa1"), rows, false) { _, _, _ -> false }
                val queued = requireNotNull(source.read("fa1", both))
                assertEquals(333L, queued.content?.startedAt)
                assertFalse(requireNotNull(queued.content).hasBookmarks)
                assertEquals("pending", queued.memory?.state)
                checkReads("pendingStorage", 0)
                androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(2, report)
            } finally {
                order.discard(listOf("fa1"))
                SecurePrefs.invalidateCache(files)
                store.close()
                context.deleteDatabase(db)
            }
        }
    }

    @Test
    fun legacySource_readsListHistoryAndValuesAsStored() {
        writeLegacy()
        val legacy = LegacyChatSource(context)

        val list = legacy.readList()
        assertEquals(ReadState.OK, list.state)
        assertEquals(chatIds, list.chats.map { it.chatId })
        assertEquals("""{"name":"First","id":"fa1","pinned":"true"}""", list.chats[0].listRowJson)

        val (state, read) = messages(legacy, "fa1")
        assertEquals(ReadState.OK, state)
        val expected = JsonParser.parseString(history1).asJsonArray.map { it.toString() }
        assertEquals(expected, read.map { it.payloadJson })
        assertTrue(read[0].payloadJson.contains("1.7E12"))
        assertEquals("m-1", read[0].messageId)
        assertFalse(read[0].isBot)
        assertTrue(read[1].isBot)
        assertNull(read[1].messageId)

        assertEquals(ReadState.EMPTY, messages(legacy, "fa2").first)
        assertEquals(ReadState.MISSING, messages(legacy, "fa3").first)

        val values = legacy.readChatValues("fa1")
        assertEquals(ReadState.OK, values.state)
        assertFalse(values.values.containsKey(LegacyChatSource.HISTORY_KEY))
        assertEquals(1_700_000_000_123L, values.values["content_modified_at"])
        assertEquals(true, values.values["flag"])
        assertEquals(setOf("x", "y"), values.values["tags"])

        val listValues = legacy.readListValues()
        assertEquals(ReadState.OK, listValues.state)
        assertFalse(listValues.values.containsKey(LegacyChatSource.LIST_KEY))
        assertEquals(7L, listValues.values["list_revision"])
    }

    @Test
    fun readHistory_stopsWhenAsked() {
        writeLegacy()
        var visits = 0
        LegacyChatSource(context).readHistory("fa1", DamagedChatOperation.RECOVERY_BACKUP) { visits++; false }
        assertEquals(1, visits)
    }

    @Test
    fun databaseSource_givesTheSameAnswersAsLegacy() {
        writeLegacy()
        val legacy = LegacyChatSource(context)
        val store = openStore()
        copyInto(store, legacy)
        val database = DatabaseChatSource(store, legacy)

        assertEquals(
            legacy.readList().chats.map { it.chatId to it.listRowJson },
            database.readList().chats.map { it.chatId to it.listRowJson }
        )
        for (id in chatIds) {
            val a = messages(legacy, id)
            val b = messages(database, id)
            assertEquals(a.first, b.first)
            assertEquals(a.second.map { it.payloadJson }, b.second.map { it.payloadJson })
            assertEquals(a.second.map { it.messageId }, b.second.map { it.messageId })
            assertEquals(a.second.map { it.isBot }, b.second.map { it.isBot })
            assertEquals(legacy.readChatValues(id).values, database.readChatValues(id).values)
        }
        assertEquals(legacy.readListValues().values, database.readListValues().values)
        assertEquals(ReadState.MISSING, messages(database, "not-a-chat").first)
    }

    @Test
    fun databaseSource_reportsAChangeDuringTheReadAsFailed() {
        val store = openStore()
        val database = DatabaseChatSource(store, LegacyChatSource(context))
        store.putChat(ChatStore.StoredChat("fa1", 0, "{}", "{}", readable = true, revision = 0))
        store.replaceAllMessages("fa1", (0 until 5).asSequence().map {
            ChatStore.MessageRow(null, false, """{"message":"m$it"}""")
        })
        val state = database.readHistory("fa1", DamagedChatOperation.RECOVERY_BACKUP) { message ->
            if (message.payloadJson.contains("m0")) {
                store.appendMessage("fa1", ChatStore.MessageRow(null, false, """{"message":"late"}"""))
            }
            true
        }
        assertEquals(ReadState.FAILED, state)
        assertEquals(ReadState.OK, messages(database, "fa1").first)
    }

    @Test
    fun databaseSource_keepsAnUnsavedListMissing() {
        val store = openStore()
        val database = DatabaseChatSource(store, LegacyChatSource(context))
        assertEquals(ReadState.MISSING, LegacyChatSource(context).readList().state)
        assertEquals(ReadState.MISSING, database.readList().state)
        store.markListSaved()
        assertEquals(ReadState.EMPTY, database.readList().state)
    }

    @Test
    fun databaseSource_keepsMissingDistinctFromEmpty() {
        val store = openStore()
        val database = DatabaseChatSource(store, LegacyChatSource(context))
        store.putChat(ChatStore.StoredChat("fa3", 0, "{}", "{}", readable = true, revision = 0, historySaved = false))
        assertEquals(ReadState.MISSING, messages(database, "fa3").first)
        val seq = store.appendMessage("fa3", ChatStore.MessageRow(null, false, """{"message":"first"}"""))
        assertEquals(ReadState.OK, messages(database, "fa3").first)
        store.deleteMessage("fa3", seq)
        assertEquals(ReadState.EMPTY, messages(database, "fa3").first)
        // Updating list metadata from the original, unsaved StoredChat keeps it saved.
        store.putChat(ChatStore.StoredChat("fa3", 0, "{\"name\":\"x\"}", "{}", readable = true, revision = 0, historySaved = false))
        assertEquals(ReadState.EMPTY, messages(database, "fa3").first)
    }

    @Test
    fun databaseSource_readsUnmovedChatsFromTheirOriginalFile() {
        writeLegacy()
        val legacy = LegacyChatSource(context)
        val store = openStore()
        store.putChat(ChatStore.StoredChat("fa1", 0, "{}", "{}", readable = false, revision = 0))
        val database = DatabaseChatSource(store, legacy)

        assertEquals(
            messages(legacy, "fa1").second.map { it.payloadJson },
            messages(database, "fa1").second.map { it.payloadJson }
        )
        assertEquals(legacy.readChatValues("fa1").values, database.readChatValues("fa1").values)
        assertEquals(legacy.changeToken("fa1"), database.changeToken("fa1"))
    }

    @Test
    fun changeTokens_followContentAndNeverCrossSources() {
        writeLegacy()
        val legacy = LegacyChatSource(context)
        val before = legacy.changeToken("fa1")
        assertNotNull(before)
        assertEquals(before, legacy.changeToken("fa1"))
        SecurePrefs.get(context, "chat_fa1").edit()
            .putString(LegacyChatSource.HISTORY_KEY, """[{"message":"changed"}]""").commit()
        assertNotEquals(before, legacy.changeToken("fa1"))

        val store = openStore()
        copyInto(store, legacy)
        val database = DatabaseChatSource(store, legacy)
        val dbBefore = database.changeToken("fa1")
        assertNotNull(dbBefore)
        assertNotEquals(legacy.changeToken("fa1"), dbBefore)
        store.appendMessage("fa1", ChatStore.MessageRow(null, false, """{"message":"more"}"""))
        assertNotEquals(dbBefore, database.changeToken("fa1"))
        assertNull(database.changeToken("not-a-chat"))
    }

    @Test
    fun isolatedMetadataDoesNotRetainHistoriesAndTokensRespectPresenceAndUnicode() {
        writeLegacy()
        val source = LegacyChatSource(context, isolatedReads = true)
        val missing = source.changeToken("fa3")
        assertNotNull(missing)
        assertTrue(SecurePrefs.get(context, "chat_fa3").edit().putString("chat", "[]").commit())
        assertNotEquals(missing, source.changeToken("fa3"))

        val prefix = "[{\"message\":\""
        val json = prefix + "x".repeat(8191 - prefix.length) + "🌙" + "\"}]"
        assertTrue(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", json).commit())
        SecurePrefs.invalidateCache(listOf("chat_fa1"))
        val expected = java.security.MessageDigest.getInstance("SHA-256").digest(json.toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("legacy:$expected", source.changeToken("fa1"))
        val values = source.readChatValues("fa1")
        assertEquals(ReadState.OK, values.state)
        assertEquals(setOf("x", "y"), values.values["tags"])
        assertFalse(values.values.containsKey("chat"))
        val cache = SecurePrefs::class.java.getDeclaredField("cache").apply { isAccessible = true }
            .get(SecurePrefs) as Map<*, *>
        assertFalse(synchronized(SecurePrefs) { cache.containsKey("chat_fa1") })
    }

    @Test
    fun damagedLegacyHistory_isReportedThroughTheAppsOwnHandlingNeverAsEmpty() {
        writeLegacy()
        SecurePrefs.get(context, "chat_fa1").edit()
            .putString(LegacyChatSource.HISTORY_KEY, """[{"message":"cut off""").commit()
        var delivered = 0
        val state = LegacyChatSource(context)
            .readHistory("fa1", DamagedChatOperation.RECOVERY_BACKUP) { delivered++; true }
        assertEquals(ReadState.CORRUPT, state)
        assertEquals(0, delivered)
    }

    @Test
    fun unreadableLegacyHistory_hasNoChangeToken() {
        writeLegacy()
        SecurePrefs.get(context, "chat_fa1").edit()
            .putString(LegacyChatSource.HISTORY_KEY, """[{"message":"cut off""").commit()
        assertNull(LegacyChatSource(context).changeToken("fa1"))
    }

    @Test
    fun historyOnlyTheAppsReaderAccepts_failsWithoutChangingIt() {
        writeLegacy()
        // Gson reads a map written as [key, value] pairs; the streaming check
        // refuses it. The result must be FAILED with the value left alone.
        val stored = """[[["message","pairs"]]]"""
        SecurePrefs.get(context, "chat_fa1").edit()
            .putString(LegacyChatSource.HISTORY_KEY, stored).commit()
        var delivered = 0
        val state = LegacyChatSource(context)
            .readHistory("fa1", DamagedChatOperation.RECOVERY_BACKUP) { delivered++; true }
        assertEquals(ReadState.FAILED, state)
        assertEquals(0, delivered)
        assertEquals(stored, SecurePrefs.get(context, "chat_fa1").getString(LegacyChatSource.HISTORY_KEY, null))
    }

    @Test
    fun authority_defaultsToLegacyAndNeverGuessesAnUnknownValue() {
        assertEquals(ChatStorageAuthority.Authority.LEGACY, ChatStorageAuthority.current(context))

        assertTrue(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
        ChatStorageAuthority.forgetCachedForTest()
        assertEquals(ChatStorageAuthority.Authority.DATABASE, ChatStorageAuthority.current(context))

        context.getSharedPreferences("chat_storage_authority", Context.MODE_PRIVATE)
            .edit().putString("authority", "something-newer").commit()
        ChatStorageAuthority.forgetCachedForTest()
        assertEquals(ChatStorageAuthority.Authority.UNREADABLE, ChatStorageAuthority.current(context))

        assertFalse(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.UNREADABLE))
    }

    @Test
    fun stagedDatabase_validatesAndDiscardsCompletely() {
        val stage = StagedChatDatabase.create(context, "test", key).also { stages.add(it) }
        stage.store.putChat(ChatStore.StoredChat("s", 0, "{\"id\":\"s\"}", "{}", readable = true, revision = 0))
        stage.store.appendMessage("s", ChatStore.MessageRow(null, false, """{"message":"staged"}"""))
        assertTrue(stage.validate())
        assertTrue(stage.databaseName in StagedChatDatabase.leftovers(context))
        assertTrue(stage.discard())
        assertFalse(stage.file.exists())
        assertFalse(stage.databaseName in StagedChatDatabase.leftovers(context))
    }

    @Test
    fun stagedDatabase_leftoverFromAnInterruptionCanBeFoundAndDiscarded() {
        val stage = StagedChatDatabase.create(context, "test", key)
        stage.store.putChat(ChatStore.StoredChat("s", 0, "{\"id\":\"s\"}", "{}", readable = true, revision = 0))
        stage.close()
        assertTrue(stage.databaseName in StagedChatDatabase.leftovers(context))
        assertTrue(StagedChatDatabase.discardLeftover(context, stage.databaseName))
        assertFalse(stage.file.exists())
    }

    private fun clearMigration() {
        check(StagedChatDatabase.discardLeftover(context, StagedChatDatabase.MIGRATION_NAME))
    }

    private fun inspectMigration(block: (ChatStore) -> Unit) {
        val stage = StagedChatDatabase.resumeMigration(context, key)
        try { block(stage.store) } finally { stage.close() }
    }

    @Test
    fun migrationRetainsOutlineAndTagsInOriginalEncryptedSettings() {
        writeLegacy()
        val name = "settings.fa1"
        val settings = SecurePrefs.get(context, name)
        val outline = """[{"text":"A lantern","message_id":"m-1"}]"""
        val tags = "lantern, night"
        try {
            check(settings.edit().putString("chat_outlines", outline)
                .putString("chat_outline_tags", tags).commit())
            val file = SecurePrefs.encryptedFile(context, name)
            val original = file.readBytes()
            ChatMigrationStage(context).prepare(key)
            inspectMigration { store ->
                assertEquals("fa1", store.getChat("fa1")?.chatId)
                assertEquals("m-1", store.messageAt("fa1", 0)?.messageId)
            }
            assertTrue(original.isNotEmpty() && original.contentEquals(file.readBytes()))
            assertEquals(outline, settings.getString("chat_outlines", null))
            assertEquals(tags, settings.getString("chat_outline_tags", null))
        } finally {
            settings.edit().remove("chat_outlines").remove("chat_outline_tags").commit()
        }
    }

    @Test
    fun interruptedMigrationReopensAndRechecksEveryRecord() {
        writeLegacy()
        val legacy = LegacyChatSource(context)
        val before = messages(legacy, "fa1")
        val files = (chatIds.map { "chat_$it" } + "chat_list").map { SecurePrefs.encryptedFile(context, it) }
        val originals = files.map { it.readBytes() }
        for (stop in ChatMigrationStage.Boundary.entries) {
            clearMigration()
            var reached = false
            val attempt = ChatMigrationStage(context) { step, _ ->
                if (step == stop) {
                    reached = true
                    error("interrupted")
                }
            }
            assertTrue(runCatching { attempt.prepare(key) }.isFailure)
            assertTrue(reached)
            ChatStorageAuthority.forgetCachedForTest()
            val result = ChatMigrationStage(context).prepare(key)
            assertEquals(3, result.copied + result.resumed)
            assertEquals(0, result.unreadable)
            assertEquals(3, ChatMigrationStage(context).prepare(key).resumed)
            inspectMigration { store ->
                val database = DatabaseChatSource(store, legacy)
                assertEquals(before, messages(database, "fa1"))
                assertEquals(ReadState.EMPTY, messages(database, "fa2").first)
                assertEquals(ReadState.MISSING, messages(database, "fa3").first)
                assertEquals(legacy.readChatValues("fa1").values, database.readChatValues("fa1").values)
                assertEquals(legacy.readListValues().values, database.readListValues().values)
            }
            files.forEachIndexed { i, file -> assertTrue(originals[i].contentEquals(file.readBytes())) }
            assertEquals(ChatStorageAuthority.Authority.LEGACY, ChatStorageAuthority.current(context))
        }
    }

    @Test
    fun migrationPreservesDistinctCopiesAndRemovesOnlyDeletedStagedRecords() {
        writeLegacy()
        val first = SecurePrefs.get(context, "chat_fa1")
        val second = SecurePrefs.get(context, "chat_fa2")
        val list = SecurePrefs.get(context, "chat_list")
        assertTrue(second.edit().putString("chat", history1).commit())
        val engine = ChatMigrationStage(context)
        assertEquals(3, engine.prepare(key).copied)
        inspectMigration { store ->
            assertEquals(3, store.messageCount("fa1"))
            assertEquals(3, store.messageCount("fa2"))
            // Valid JSON and identical counts are insufficient evidence.
            store.replaceMessage("fa1", 0, ChatStore.MessageRow("m-1", false, """{"message":"wrong"}"""))
        }
        assertEquals(1, engine.prepare(key).copied)
        assertTrue(first.edit().putLong("revision", 27L).commit())
        assertEquals(1, engine.prepare(key).copied)
        assertTrue(second.edit().putString("chat", """[{"message":"changed"}]""").commit())
        assertTrue(list.edit().remove("folders").putString("data",
            """[{"id":"fa2","name":"After","pinned":"true"},{"id":"fa1","name":"After"}]""").commit())
        engine.prepare(key)
        inspectMigration { store ->
            assertEquals(listOf("fa2", "fa1"), store.listChats().map { it.chatId })
            assertNull(store.getMeta("verified.fa3"))
            assertNull(store.getListState("folders"))
            assertEquals("""{"message":"changed"}""", store.messageAt("fa2", 0)?.payloadJson)
            assertEquals(27L, TypedValueCodec.decodeMap(store.getChat("fa1")!!.prefsJson)?.get("revision"))
        }
        val changing = ChatMigrationStage(context) { step, index ->
            if (step == ChatMigrationStage.Boundary.COMMITTED && index == 1) {
                assertTrue(second.edit().putBoolean("changedAgain", true).commit())
            }
        }
        assertTrue(runCatching { changing.prepare(key) }.isFailure)
        assertEquals(1, engine.prepare(key).copied)
    }

    @Test
    fun migrationRefusesDamagedListAndPreservesDamagedHistoryForRepair() {
        writeLegacy()
        val prefs = SecurePrefs.get(context, "chat_fa1")
        val broken = """[{"message":"""
        assertTrue(prefs.edit().putString("chat", broken).commit())
        val engine = ChatMigrationStage(context)
        assertTrue(runCatching { ChatMigrationStage(context, available = { 0L }).prepare(key) }.isFailure)
        assertTrue(runCatching { engine.prepare(byteArrayOf()) }.isFailure)
        assertEquals(1, engine.prepare(key).unreadable)
        assertEquals(broken, prefs.getString("chat", null))
        inspectMigration {
            assertFalse(it.getChat("fa1")!!.readable)
            assertEquals(0, it.messageCount("fa1"))
        }
        assertTrue(prefs.edit().putString("chat", history1).commit())
        assertEquals(0, engine.prepare(key).unreadable)
        val list = SecurePrefs.get(context, "chat_list")
        assertTrue(list.edit().putString("data", broken).commit())
        assertTrue(runCatching { engine.prepare(key) }.isFailure)
        assertEquals(broken, list.getString("data", null))
        inspectMigration { assertEquals(3, it.messageCount("fa1")) }
    }

    @Test
    fun migrationReassemblesEveryAttachmentAndLongReplyThroughBothReadPaths() {
        writeLegacy()
        val gson = com.google.gson.Gson()
        val book = "界🌙\n".repeat(125000)
        val includes = gson.toJson(listOf(mapOf("id" to "doc", "full" to book),
            mapOf("id" to "pdf", "pdfFallbackText" to "fallback", "pdfFileHash" to "pdf-ref"),
            mapOf("id" to "image", "imageFileHash" to "img-ref")))
        val history = gson.toJson(listOf(
            mapOf("message" to "字".repeat(200000), "includes" to includes, "message_id" to "human",
                "isBot" to false, "bookmark" to true, "unknown" to mapOf("includes" to "nested")),
            mapOf("message" to "a".repeat(1500000), "isBot" to true, "message_id" to "reply",
                "messageTime" to 1700000000123L, "responseGroup" to "group", "variants" to "[1,2]")))
        assertTrue(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", history).commit())
        val engine = ChatMigrationStage(context)
        engine.prepare(key)
        val legacy = LegacyChatSource(context)
        val expected = messages(legacy, "fa1")
        inspectMigration { store ->
            assertEquals(expected, messages(DatabaseChatSource(store, legacy), "fa1"))
            assertEquals(expected.second.map { it.payloadJson }, store.readPage("fa1", 0, 2).map { it.payloadJson })
            val parts = store.readableDatabase.rawQuery("SELECT COUNT(*) FROM include_text_parts", null)
                .use { it.moveToFirst(); it.getInt(0) }
            assertTrue(parts > 1)
            store.writableDatabase.execSQL("DELETE FROM include_text_parts WHERE part_index = 1")
            assertFalse(store.integrityOk())
        }
        assertTrue(runCatching { engine.prepare(key) }.isFailure)
        engine.prepare(key)
        inspectMigration { assertEquals(expected, messages(DatabaseChatSource(it, legacy), "fa1")) }
    }

    @Test
    fun longConversationKeepsPositionsAndTimestamps() {
        writeLegacy()
        val count = 20000
        fun message(i: Int) = """{"message":"reply $i","message_id":"m$i","messageTime":${1700000000000L + i},"isBot":${i % 2 == 1}}"""
        val json = (0 until count).joinToString(",", "[", "]") { message(it) }
        assertTrue(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", json).commit())
        ChatMigrationStage(context).prepare(key)
        inspectMigration { store ->
            var index = 0
            store.forEachMessageRef("fa1") { ref ->
                assertEquals(index.toLong(), ref.seq)
                assertEquals(message(index++), ref.payloadJson())
                true
            }
            assertEquals(count, index)
        }
    }

    @Test
    fun damagedEncryptedFileStaysUntouchedWhileAmbiguousBackupsBlockTheStage() {
        writeLegacy()
        val name = "chat_fa1"
        val xml = SecurePrefs.encryptedFile(context, name)
        val original = xml.readBytes()
        val pending = java.io.File(xml.path + ".bak")
        assertFalse(pending.exists())
        SecurePrefs.invalidateCache(listOf(name))
        try {
            for (bytes in listOf(byteArrayOf(), "<map><string".toByteArray())) {
                xml.writeBytes(bytes)
                val result = ChatMigrationStage(context).prepare(key)
                assertEquals(1, result.unreadable)
                assertTrue(bytes.contentEquals(xml.readBytes()))
                inspectMigration { store ->
                    assertFalse(store.getChat("fa1")!!.readable)
                    assertTrue(store.getChat("fa2")!!.readable)
                    assertTrue(store.getChat("fa3")!!.readable)
                }
            }
            pending.writeBytes(original)
            assertTrue(runCatching { ChatMigrationStage(context).prepare(key) }.isFailure)
            assertTrue(original.contentEquals(pending.readBytes()))
            @Suppress("UNCHECKED_CAST")
            val locked = SecurePrefs::class.java.getDeclaredField("lockedThisProcess").apply { isAccessible = true }
                .get(SecurePrefs) as MutableSet<String>
            val plain = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            check(synchronized(SecurePrefs) { locked.add(name) })
            try {
                assertTrue(runCatching { ChatMigrationStage(context).prepare(key) }.isFailure)
                assertTrue(pending.delete())
                xml.writeBytes(original)
                assertEquals(1, ChatMigrationStage(context).prepare(key).unreadable)
                check(plain.edit().putBoolean("pending_plain_fixture", true).commit())
                assertTrue(runCatching { ChatMigrationStage(context).prepare(key) }.isFailure)
            } finally {
                synchronized(SecurePrefs) { locked.remove(name) }
                check(plain.edit().remove("pending_plain_fixture").commit())
            }
        } finally {
            xml.writeBytes(original)
            pending.delete()
        }
        assertEquals(0, ChatMigrationStage(context).prepare(key).unreadable)
    }

    private fun readable(file: java.io.File, all: Boolean, thinking: Boolean = false) =
        ReadableDataBackup.build(context, file, all, ReadableChatBackup.Format.BOTH,
            setOf(ReadableBackupCategory.CHATS), true, thinking)

    @Test
    fun readableAndMemoryExportsUseTheSameAuthorityAndVerifiedBaseline() = disposableMigration {
        val file = java.io.File(context.cacheDir, "c5.zip")
        val previous = ReadableBackupState.getFileBaseline(context)
        val prefs = SecurePrefs.get(context, "settings.fa1")
        val username = "chat_username_override"
        val oldName = prefs.getString(username, null)
        val rows = """[
            {"message_id":"m1","isBot":false,"message":"🌙","messageTime":1700000000123,"includes":"[{\"id\":\"doc\",\"full\":\"book\"}]"},
            {"message":"echo","isBot":true,"reasoningText":"private","variants":"[{\"message\":\"other\"}]","responseGroup":"{\"slots\":[],\"version\":3}"},
            {"message":"echo","isBot":true}
        ]"""
        val folder = java.util.UUID.randomUUID().toString()
        check(SecurePrefs.get(context, "chat_list").edit()
            .putString("folders", """{"version":1,"folders":[{"id":"$folder","name":"Stories"}]}""")
            .putString("data", """[{"id":"fa1","name":"Same"},{"id":"fa2","name":"Same"},
                {"id":"fa3","name":"Empty","folder_id":"$folder"}]""").commit())
        check(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", rows).commit())
        check(SecurePrefs.get(context, "chat_fa2").edit().putString("chat", rows).commit())
        try {
            var prior = ""
            for (database in listOf(false, true)) {
                if (database) {
                    ChatMigration(context).run()
                    // A stale original must never supply the export.
                    check(SecurePrefs.get(context, "chat_fa1").edit().putString("chat", "[]").commit())
                }
                check(prefs.edit().putString(username, "Reader").commit())
                val result = readable(file, !database)
                check(result is ReadableDataBackup.Result.Ok) { "database=$database result=${result.javaClass.simpleName}" }
                java.util.zip.ZipFile(file).use { zip ->
                    fun entry(name: String) = zip.getInputStream(zip.getEntry("chats/$name")).bufferedReader().use { it.readText() }
                    assertEquals(6, zip.size())
                    val chat = org.json.JSONObject(entry("Same.json"))
                    assertEquals("phosphor-readable-chat", chat.getString("format"))
                    assertEquals(1, chat.getInt("format_version"))
                    assertEquals("fa1", chat.getString("chat_id"))
                    assertEquals("fa2", org.json.JSONObject(entry("Same-2.json")).getString("chat_id"))
                    assertEquals("Empty\n", entry("Stories/Empty.txt"))
                    assertEquals("Stories", org.json.JSONObject(entry("Stories/Empty.json")).getString("folder_name"))
                    assertTrue(entry("Same.txt").contains("Reader"))
                    assertFalse(entry("Same.txt").contains("private"))
                    val messages = chat.getJSONArray("messages")
                    assertEquals(3, messages.length())
                    val first = messages.getJSONObject(0)
                    assertEquals("m1", first.getString("message_id"))
                    assertEquals("🌙", first.getString("text"))
                    assertEquals(1700000000123L, first.getLong("timestamp"))
                    assertTrue(first.getString("includes").contains("book"))
                    val second = messages.getJSONObject(1)
                    assertFalse(second.has("timestamp"))
                    assertEquals("assistant", second.getString("role"))
                    assertEquals(1, second.getInt("index"))
                    assertTrue(second.getString("variants").contains("other"))
                    assertTrue(second.getString("responseGroup").contains("slots"))
                    assertFalse(second.toString().contains("private"))
                    val derived = second.getString("message_id")
                    assertNotEquals(derived, messages.getJSONObject(2).getString("message_id"))
                    if (database) assertEquals(prior, derived)
                    prior = derived
                }
                val out = java.io.ByteArrayOutputStream()
                MemoryExporter.writeHistory(context, out, org.json.JSONObject("""{"schema_version":1,"links":[{"chat_id":"fa1"}]}"""))
                val memory = org.json.JSONObject(out.toString("UTF-8"))
                val exported = memory.getJSONArray("app_chats").getJSONObject(0)
                assertEquals(memory.getJSONArray("links").getJSONObject(0).getString("chat_id"), exported.getString("chat_id"))
                assertEquals("private", exported.getJSONArray("messages").getJSONObject(1).getString("reasoningText"))
                ReadableBackupState.setFileBaseline(context, result.fingerprints)
                assertEquals(ReadableDataBackup.Result.NothingNew, readable(file, false))
                assertFalse(file.exists())
                check(prefs.edit().putString(username, "Edited").commit())
                assertTrue(readable(file, false) is ReadableDataBackup.Result.Ok)
                java.util.zip.ZipFile(file).use { assertEquals(2, it.size()) }
                assertTrue(readable(file, false, true) is ReadableDataBackup.Result.Ok)
                java.util.zip.ZipFile(file).use { assertEquals(6, it.size()) }
                assertEquals(result.fingerprints, ReadableBackupState.getFileBaseline(context))
            }
        } finally {
            file.delete()
            prefs.edit().putString(username, oldName).commit()
            ReadableBackupState.setFileBaseline(context, previous)
        }
    }

    @Test
    fun readableRefusesDamageUnavailableAuthorityAndFailedWrites() {
        writeLegacy()
        check(SecurePrefs.get(context, "chat_list").edit().remove("folders").commit())
        val file = java.io.File(context.cacheDir, "failed-c5.zip")
        val baseline = ReadableBackupState.getFileBaseline(context)
        try {
            check(SecurePrefs.get(context, "chat_fa2").edit().putString("chat", "[{").commit())
            assertEquals(ReadableDataBackup.Result.ChatsUnreadable, readable(file, true))
            assertFalse(file.exists())
            assertFalse(java.io.File(file.path + ".parts").exists())
            check(file.mkdir())
            assertEquals(ReadableDataBackup.Result.Failed, readable(file, true))
            check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
            assertEquals(ReadableDataBackup.Result.ChatsUnreadable, readable(file, true))
            assertFalse(file.exists())
            assertEquals(baseline, ReadableBackupState.getFileBaseline(context))
        } finally { file.delete() }
    }

    @Test
    fun readableStreamsLargeRepeatedHistories() {
        val file = java.io.File(context.cacheDir, "large-c5.zip")
        val ids = (1..24).map { "c5large$it" }
        val history = """[{"message":"${"x".repeat(1024 * 1024)}","isBot":false}]"""
        try {
            val rows = ids.joinToString(",", "[", "]") { """{"id":"$it","name":"Story"}""" }
            check(SecurePrefs.get(context, "chat_list").edit().putString("data", rows).commit())
            for (id in ids) {
                check(SecurePrefs.get(context, "chat_$id").edit().putString("chat", history).commit())
            }
            assertTrue(readable(file, true) is ReadableDataBackup.Result.Ok)
            java.util.zip.ZipFile(file).use { zip ->
                assertEquals(48, zip.size())
                assertTrue(zip.getEntry("chats/Story-24.txt").size > 1024 * 1024)
                assertTrue(zip.getEntry("chats/Story-24.json").size > 2 * 1024 * 1024)
            }
        } finally {
            file.delete()
            ids.forEach { SecurePrefs.get(context, "chat_$it").edit().clear().commit() }
        }
    }
}
