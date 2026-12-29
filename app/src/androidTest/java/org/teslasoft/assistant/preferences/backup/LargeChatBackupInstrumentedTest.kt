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

package org.teslasoft.assistant.preferences.backup

import org.teslasoft.assistant.preferences.backup.portable.BackupSourceChangeProbe
import org.teslasoft.assistant.preferences.backup.portable.ChatDatabaseRestoreStage
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.documents.LocalDocuments
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.backup.portable.ChatFolderPortableCodec
import org.teslasoft.assistant.preferences.backup.portable.UnifiedPortableRestore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.StringWriter
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.conversation.PendingConversationState
import org.teslasoft.assistant.preferences.backup.portable.ChatsArtifactWriter
import org.teslasoft.assistant.preferences.chatstore.ChatSource
import org.teslasoft.assistant.preferences.ChatStorageHealth.ReadState
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.chatstore.LegacyChatSource
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.ModelEndpointStateGenerationStore
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.portable.ChatLogicalSerializer
import org.teslasoft.assistant.preferences.backup.portable.ChatsArtifactScanner
import org.teslasoft.assistant.preferences.backup.portable.PortablePackage
import org.teslasoft.assistant.preferences.backup.portable.PortableRecoverySemanticValidator
import org.teslasoft.assistant.preferences.backup.portable.PortableRecoveryWriter
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogStore
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.profileimages.ProfileImageDb

@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class StorageCeiling

/**
 * A Recovery Backup of a chat set larger than the old 64 MiB ceiling is
 * created and verified from today's chat storage (chat-storage-and-backup-plan.md
 * §5), keeps never-saved and empty histories apart and passes through both
 * database and encrypted preference restoration with full content checks.
 */
@RunWith(AndroidJUnit4::class)
class LargeChatBackupInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val created = ArrayList<File>()
    private val chatIds = ArrayList<String>()

    @Before
    fun prepare() {
        ChatStorageAuthority.clearForTest(context)
        SecurePrefs.get(context, "chat_list").edit().clear().commit()
        MemoryStore.getInstance(context).readableDatabase.rawQuery("SELECT 1", null).use { it.moveToFirst() }
        ProfileImageDb.getInstance(context).readableDatabase.rawQuery("SELECT 1", null).use { it.moveToFirst() }
        GeneratedImageCatalogStore.ensureAvailableForRegistration(context)
        ModelEndpointStateGenerationStore.get(context).read()
    }

    @After
    fun cleanup() {
        chatIds.forEach { SecurePrefs.get(context, "chat_$it").edit().clear().commit() }
        SecurePrefs.get(context, "chat_list").edit().clear().commit()
        created.forEach { it.deleteRecursively() }
    }

    @Test
    fun blankChatIsReadyBeforeHistoryCaptureEndsAndStaysOutsideTheSnapshot() {
        val id = UUID.randomUUID().toString().also(chatIds::add)
        val rows = JSONArray().put(JSONObject().put("id", id).put("name", "Long chat"))
        val paragraph = "A long hands-free conversation reply with a few sentences in it. ".repeat(24)
        val history = JSONArray()
        repeat(601) { i ->
            history.put(JSONObject().put("message", "$i $paragraph").put("isBot", i % 2 == 1)
                .put("message_id", UUID.randomUUID().toString()))
        }
        val original = history.toString()
        val saved = SecurePrefs.get(context, "chat_$id")
        assertTrue(saved.edit().putString("chat", original).commit())
        assertTrue(SecurePrefs.get(context, "chat_list").edit().putString("data", rows.toString()).commit())

        val coordinator = NewConversationCoordinator(context)
        val idle = coordinator.createDefaultPendingConversation()
        val caller = Executors.newSingleThreadExecutor()
        var requested: FutureTask<PendingConversationState>? = null
        val out = StringWriter()
        val stored = LegacyChatSource(context)
        val source = object : ChatSource by stored {
            override fun readHistory(
                chatId: String,
                detectedDuring: DamagedChatOperation,
                action: (ChatSource.Message) -> Boolean
            ): ReadState {
                var position = 0
                return stored.readHistory(chatId, detectedDuring) { message ->
                    if (position++ == 300) {
                        // Ask from another worker midway through a real encrypted history.
                        requested = caller.submit<FutureTask<PendingConversationState>> {
                            coordinator.startBlankChat()
                        }.get(10, TimeUnit.SECONDS)
                        assertTrue(!requireNotNull(requested).isDone)
                    }
                    val keepReading = action(message)
                    if (position == 301) {
                        assertTrue("Blank still waiting after record", requireNotNull(requested).isDone)
                    }
                    keepReading
                }
            }
        }
        try {
            assertEquals(ChatsArtifactWriter.Result.Ok(1, 601L),
                ChatsArtifactWriter.write(context, source, out))
            val blank = requireNotNull(requested).get()
            assertTrue(blank.id != idle.id && blank.name != idle.name)
            for (chat in listOf(idle, blank)) {
                assertTrue(coordinator.isPending(chat.id))
                assertEquals("[]", SecurePrefs.get(context, "chat_${chat.id}").getString("chat", null))
            }
            val chats = JSONObject(out.toString()).getJSONArray("chats")
            assertEquals(1, chats.length())
            assertEquals(id, chats.getJSONObject(0).getString("chat_id"))
            assertEquals(history.toString(), chats.getJSONObject(0).getJSONArray("messages").toString())
            assertEquals(original, saved.getString("chat", null))
        } finally {
            caller.shutdownNow()
            coordinator.abandonPendingConversation(idle.id)
            requested?.get(10, TimeUnit.SECONDS)?.let { coordinator.abandonPendingConversation(it.id) }
        }
    }

    @Test
    @StorageCeiling
    fun chatSetOverTheOldCeilingBacksUpAndVerifies() {
        verifyChatSet(FULL_CHATS, paragraphRepeats = 2_500, firstMessageCopies = 36, minimumBytes = 64L * 1024 * 1024)
    }

    @Test
    fun compactChatSetRoundTripsThroughBothStores() {
        // Two populated chats plus empty and never-saved histories. The format
        // test below separately exercises split messages for all three versions.
        verifyChatSet(2, paragraphRepeats = 25, firstMessageCopies = 4, minimumBytes = 40_000L)
    }

    private fun verifyChatSet(populated: Int, paragraphRepeats: Int, firstMessageCopies: Int, minimumBytes: Long) {
        val text = "A long companion conversation paragraph. ".repeat(paragraphRepeats)
        val rows = JSONArray()
        var expectedMessages = 0L
        repeat(populated) { index ->
            val id = UUID.randomUUID().toString().also(chatIds::add)
            rows.put(JSONObject().put("name", "Chat $index").put("id", id))
            val history = JSONArray()
            repeat(MESSAGES_PER_CHAT) { position ->
                history.put(
                    JSONObject()
                        .put("message", if (index == 0 && position == 0) text.repeat(firstMessageCopies) else "$position $text")
                        .put("isBot", position % 2 == 1)
                        .put("message_id", UUID.randomUUID().toString())
                )
            }
            expectedMessages += MESSAGES_PER_CHAT
            assertTrue(SecurePrefs.get(context, "chat_$id").edit().putString("chat", history.toString()).commit())
        }
        val emptyId = UUID.randomUUID().toString().also(chatIds::add)
        rows.put(JSONObject().put("name", "Empty").put("id", emptyId))
        assertTrue(SecurePrefs.get(context, "chat_$emptyId").edit().putString("chat", "[]").commit())
        val neverSavedId = UUID.randomUUID().toString().also(chatIds::add)
        rows.put(JSONObject().put("name", "Never saved").put("id", neverSavedId))
        assertTrue(SecurePrefs.get(context, "chat_list").edit().putString("data", rows.toString()).commit())

        val output = tempFile("large.sgbak")
        val (written, changes) = BackupSourceChangeProbe.around(context) {
            PortableRecoveryWriter.createPackage(context, output, null, null, "large-chat-test")
        }
        assertTrue("writer result: $written; $changes", written is PortableRecoveryWriter.Result.Ok)
        written as PortableRecoveryWriter.Result.Ok
        assertEquals(populated + 2, written.chatCount)
        assertEquals(RecoveryBackupReceipt.STORAGE_LEGACY, written.chatSource?.storage)

        val decodeRoot = tempDirectory("large-decode")
        val decoded = PortablePackage.decodeWithSecret(output, ByteArray(0), decodeRoot)
            as PortablePackage.DecodeResult.Ok
        val validated = PortablePackage.validateAndExtract(
            decoded.innerZip, File(decodeRoot, "artifacts").apply { mkdirs() }
        ) as PortablePackage.ValidateResult.Ok
        val chats = validated.artifacts.single { it.type == PortablePackage.TYPE_CHATS_JSON }.stagedFile
        assertTrue(
            "chats artifact is ${chats.length()} bytes",
            chats.length() > minimumBytes
        )

        val summary = (chats.bufferedReader().use { ChatsArtifactScanner.scan(it) }
            as ChatsArtifactScanner.Result.Ok).summary
        assertEquals(ChatLogicalSerializer.FORMAT_V3, summary.format)
        assertEquals(populated + 2, summary.chatCount)
        assertEquals(expectedMessages, summary.messageCount)
        assertEquals(1, occurrences(chats, "\"history_saved\":false"))
        assertEquals(populated + 1, occurrences(chats, "\"history_saved\":true"))

        val full = PortableRecoverySemanticValidator.validate(
            context, validated.artifacts, validated.declaredCategories,
            validated.explicitlyEmptyCategories, validated.categoryRecordCounts
        )
        assertTrue("full check: $full", full is PortableRecoverySemanticValidator.Result.Valid)

        val stage = ChatDatabaseRestoreStage.build(context, chats, disposableKey())
        try {
            assertEquals(chatIds, stage.store.listChats().map { it.chatId })
            for (id in chatIds) {
                val source = SecurePrefs.get(context, "chat_$id").getString("chat", null)
                assertEquals(source != null, checkNotNull(stage.store.getChat(id)).historySaved)
                val expected = JSONArray(source ?: "[]")
                var seen = 0
                stage.store.forEachMessageRef(id) { ref ->
                    val original = expected.getJSONObject(seen++)
                    assertEquals(original.toString(), ref.payloadJson())
                    assertEquals(original.getString("message_id"), ref.messageId)
                    assertEquals(original.getBoolean("isBot"), ref.isBot)
                    true
                }
                assertEquals(expected.length(), seen)
            }
        } finally {
            assertTrue(stage.discard())
        }

        ChatDatabaseRecoveryChecks(context).largeRoundTrip(output, chatIds)
        // Enter through the same package gate as the restore screen.
        assertTrue(
            PortableRecoverySemanticValidator.validatePackage(
                validated.artifacts, validated.declaredCategories, validated.explicitlyEmptyCategories
            ) is PortableRecoverySemanticValidator.Result.Valid
        )
        LegacyRecoveryChecks(context, tempDirectory("legacy")).exercise(validated.artifacts, chatIds)
    }

    @Test
    fun chatsOnlyRestoreDetectsMemoryLinksWithoutReadingConversationText() {
        val stage = StagedChatDatabase.create(context, "linktest", disposableKey())
        try {
            val db = stage.store.writableDatabase
            db.execSQL("CREATE TABLE memory_sources(chat_id TEXT, body TEXT)")
            db.execSQL("INSERT INTO memory_sources VALUES ('first', 'unrelated'), (NULL, 'ignored')")
            db.execSQL("CREATE TABLE scan_chat_progress(chat_id TEXT)")
            db.execSQL("INSERT INTO scan_chat_progress VALUES ('second')")
            assertEquals(setOf("first", "second"), UnifiedPortableRestore.memoryChatLinks(db))
        } finally {
            assertTrue(stage.discard())
        }
    }

    @Test
    fun unifiedDatabaseRestartRestoresSettingsAndPdfTree() {
        ChatDatabaseRecoveryChecks(context).unifiedRollback()
    }

    @Test
    fun unifiedDatabaseLaterFailureAndKeepBoth() {
        ChatDatabaseRecoveryChecks(context).unifiedMerge()
    }

    @Test
    fun unifiedDatabasePreservesConcurrentEditAndRefusesUnavailableSources() {
        ChatDatabaseRecoveryChecks(context).unifiedRefusals()
    }

    @Test
    fun databaseChatLifecyclePreservesIdentityAndAttachments() {
        ChatDatabaseRecoveryChecks(context).lifecycle()
    }

    @Test
    fun databaseReplacementRecoversMissingOriginalAndMetadata() {
        ChatDatabaseRecoveryChecks(context).missingOriginal()
    }

    @Test
    fun databaseRepairMergesOriginalAndEarlierSnapshotsOnce() {
        ChatDatabaseRecoveryChecks(context).combinedRepair()
    }

    @Test
    fun databaseImportsRecoveredOriginalOnce() {
        ChatDatabaseRecoveryChecks(context).recoveredOriginal()
    }

    @Test
    fun chatAttachmentsKeepOriginalBytes() {
        ChatDatabaseRecoveryChecks(context).immutableAttachment()
    }

    @Test
    fun databaseInterruptionsAndRollbackKeepExactContent() {
        ChatDatabaseRecoveryChecks(context).interruptions()
    }

    @Test
    fun databaseRepairChecksPasswordsSpaceKeysAndOriginals() {
        ChatDatabaseRecoveryChecks(context).repair()
    }

    private fun disposableKey() = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }

    @Test
    fun stageReadsAllFormatsIncludingSplitMessagesAndRejectsTruncation() {
        val id = UUID.randomUUID().toString()
        val message = JSONObject().put("message", "snow 🌙".repeat(160_000)).put("isBot", true)
            .put("other", JSONObject().put("unknown", 17))
        val file = tempFile("chats.json")
        for (format in listOf(ChatLogicalSerializer.FORMAT_V1, ChatLogicalSerializer.FORMAT_V2,
                ChatLogicalSerializer.FORMAT_V3)) {
            val row = JSONObject().put("messages", JSONArray().put(message)).put("name", "Test")
                .put("chat_id", id).put("list_id", id).put("history_saved", true)
                .put("settings", JSONArray().put(JSONObject().put("k", "model").put("t", "s").put("v", "sample")))
            file.writeText(JSONObject().put("format", format).put("complete", true)
                .put("folders", JSONArray()).put("chats", JSONArray().put(row)).toString())
            val stage = ChatDatabaseRestoreStage.build(context, file, disposableKey())
            try {
                val chat = checkNotNull(stage.store.getChat(id))
                assertTrue(checkNotNull(TypedValueCodec.decodeMap(chat.prefsJson)).isEmpty())
                assertEquals("sample", stage.settingsFor(id)["model"])
                assertEquals(message.toString(), stage.store.messageAt(id, 0)?.payloadJson)
            } finally {
                assertTrue(stage.discard())
            }
            LegacyRecoveryChecks(context, tempDirectory("publish")).verifyFormat(file, id, message)
        }
        java.io.RandomAccessFile(file, "rw").use { it.setLength(it.length() - 3) }
        assertTrue(runCatching { ChatDatabaseRestoreStage.build(context, file, disposableKey()) }.isFailure)
    }

    @Test
    fun stagedLegacyAliasesKeepStableIdentityAndActualPreview() {
        LegacyRecoveryChecks(context, tempDirectory("legacy-aliases")).verifyAliases()
    }

    @Test
    fun stagedFoldersAndDraftsStayWithTheirConversation() {
        val id = UUID.randomUUID().toString()
        val folder = UUID.randomUUID().toString()
        val draft = """[{"id":"$id","title":"Draft","access":"DETACHED","versions":[{"revision":1,"time":1,"author":"USER","text":"private"}]}]"""
        val row = JSONObject().put("chat_id", id).put("list_id", id).put("name", "Example")
            .put("list_folder_id", folder).put("history_saved", true)
            .put("messages", JSONArray()).put("settings", JSONArray())
            .put("editable_documents_v1", draft).put("list_document_owner", "untrusted")
        val folderRow = JSONObject().put("id", folder).put("name", "Research").put("pinned", true)
        val file = tempFile("folders.json")
        file.writeText(JSONObject().put("format", ChatLogicalSerializer.FORMAT_V3).put("complete", true)
            .put("folders", JSONArray().put(folderRow)).put("chats", JSONArray().put(row)).toString())
        val stage = ChatDatabaseRestoreStage.build(context, file, disposableKey())
        try {
            val stored = JSONObject(checkNotNull(stage.store.getChat(id)).listRowJson)
            assertEquals(folder, stored.getString(ChatNavigationRepository.FOLDER_ID_KEY))
            val owner = stored.getString(LocalDocuments.OWNER)
            assertTrue(owner != "untrusted")
            fun read(key: String) = TypedValueCodec.decodeValue(checkNotNull(stage.store.getListState(key))) as String
            assertEquals(draft, read(LocalDocuments.stagedKey(owner)))
            val folders = checkNotNull(ChatFolderPortableCodec.decodeStored(read(ChatNavigationRepository.FOLDERS_KEY)))
            assertEquals(ChatFolderPortableCodec.Folder(folder, "Research", true), folders.single())
        } finally {
            assertTrue(stage.discard())
        }
    }

    /** Count [needle] in [file] a block at a time, never reading it whole. */
    private fun occurrences(file: File, needle: String): Int {
        var count = 0
        var carry = ""
        file.bufferedReader().use { reader ->
            val buffer = CharArray(64 * 1024)
            while (true) {
                val read = reader.read(buffer)
                if (read < 0) break
                val window = carry + String(buffer, 0, read)
                var from = 0
                while (true) {
                    val at = window.indexOf(needle, from)
                    if (at < 0) break
                    count++
                    from = at + needle.length
                }
                // Shorter than the needle, so no match is ever counted twice.
                carry = window.takeLast(needle.length - 1)
            }
        }
        return count
    }

    private fun tempFile(name: String): File =
        File(context.cacheDir, "large-chat-${System.nanoTime()}-$name").also(created::add)

    private fun tempDirectory(name: String): File =
        File(context.cacheDir, "large-chat-${System.nanoTime()}-$name").apply { mkdirs() }.also(created::add)

    private companion object {
        const val FULL_CHATS = 36
        const val MESSAGES_PER_CHAT = 20
    }
}
