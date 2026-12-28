package org.teslasoft.assistant.preferences.backup

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import java.io.File
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.backup.portable.*
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStore
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.memory.DatabaseKeys

/** Disposable instrumentation only. Refuse to start over an existing database or key. */
internal class ChatDatabaseRecoveryChecks(private val context: Context) {
    private val active = context.getDatabasePath(ChatStore.DATABASE_NAME)
    private val id = UUID.randomUUID().toString()
    private val other = UUID.randomUUID().toString()
    private val replace = ChatDatabaseRestore.Choices(PortableRestoreMode.REPLACE)
    private val merge = ChatDatabaseRestore.Choices(PortableRestoreMode.MERGE)
    private val root = File(context.cacheDir, "chat-check-$id")

    private fun disposable(ids: List<String> = listOf(id, other), run: () -> Unit) {
        check(!active.exists() && !DirectDatabaseRestoreCoordinator.hasPending(context))
        check(DatabaseKeys.readState(context, DatabaseKeys.KEY_CHATS) === DatabaseKeys.StoredKeyState.Absent)
        check(root.mkdirs())
        val recovery = File(context.filesDir, "storage_recovery")
        val before = recovery.list().orEmpty().toSet()
        try {
            check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
            run()
        } finally {
            DirectDatabaseRestoreJournal.root(context, BackupType.CHATS).deleteRecursively()
            context.deleteDatabase(ChatStore.DATABASE_NAME)
            DatabaseKeys.clearExisting(context, DatabaseKeys.KEY_CHATS)
            ChatStorageAuthority.clearForTest(context)
            ids.forEach { SecurePrefs.get(context, "settings.$it").edit().clear().commit() }
            recovery.listFiles()?.filter { it.name.startsWith("chats.pre-restore-") && it.name !in before }
                ?.forEach { it.delete() }
            root.deleteRecursively()
        }
    }

    private fun read(block: (ChatStore) -> Unit) {
        val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
        val store = ChatStore.open(context, key, ChatStore.CloseOnCorruption)
        try {
            assertTrue(store.integrityOk())
            block(store)
        } finally { store.close() }
    }

    fun largeRoundTrip(file: File, ids: List<String>) = disposable(ids) {
        for (choices in listOf(replace, merge)) {
            val result = ChatDatabaseRestore.restore(context, file, choices)
            assertTrue(result.toString(), result.ok)
            read { store ->
                assertEquals(ids, store.listChats().map { it.chatId })
                for (chat in ids) {
                    val saved = SecurePrefs.get(context, "chat_$chat").getString("chat", null)
                    assertEquals(saved != null, checkNotNull(store.getChat(chat)).historySaved)
                    val messages = JSONArray(saved ?: "[]")
                    var position = 0
                    store.forEachMessageRef(chat) {
                        assertEquals(messages.getJSONObject(position++).toString(), it.payloadJson())
                        true
                    }
                    assertEquals(messages.length(), position)
                }
            }
        }
    }

    private fun message(body: String) = JSONObject().put("message", body).put("isBot", false)
    private fun artifact(body: String, chatId: String = id): File {
        val chat = JSONObject().put("chat_id", chatId).put("list_id", chatId).put("name", "Example")
            .put("history_saved", true).put("messages", JSONArray().put(message(body)))
            .put("settings", JSONArray().put(JSONObject().put("k", "model").put("t", "s").put("v", body)))
        return File(root, "$body.json").apply {
            writeText(JSONObject().put("format", ChatLogicalSerializer.FORMAT_V3).put("complete", true)
                .put("folders", JSONArray()).put("chats", JSONArray().put(chat)).toString())
        }
    }

    private fun exact(body: String) {
        read { store ->
            assertEquals(listOf(id), store.listChats().map { it.chatId })
            assertEquals(message(body).toString(), store.messageAt(id, 0)?.payloadJson)
            assertEquals(1, store.messageCount(id))
        }
        assertEquals(body, ChatDatabasePublication.currentSettings(context, id)["model"])
    }

    fun immutableAttachment() = disposable {
        val file = File(root, "sample.pdf").apply { writeText("%PDF-1.4 disposable sample") }
        val hash = PdfAttachmentPortableBackup.sha256(file)
        val asset = PortablePackage.ValidatedArtifact("chat_pdfs/$id/$hash.pdf",
            PortablePackage.TYPE_CHAT_PDF_ASSET, file, null, null, 1)
        val assets = ChatRestoreAssets(listOf(asset))
        val stage = ChatDatabaseRestoreStage.build(context, artifact("attachment"), PackageCrypto.newDek())
        val target = checkNotNull(PdfAttachmentStore.pdfFile(context, id, hash))
        check(!target.exists())
        try {
            stage.pdfs = listOf(ChatsArtifactScanner.PdfRef(id, hash, file.length()))
            assets.install(context, stage)
            assets.install(context, stage)
            assertArrayEquals(file.readBytes(), target.readBytes())
            target.writeText("preserve these bytes")
            assertTrue(runCatching { assets.install(context, stage) }.isFailure)
            assertEquals("preserve these bytes", target.readText())
        } finally {
            target.delete()
            stage.discard()
        }
    }

    private class Interrupted : Error()

    fun interruptions() = disposable {
        val unrelated = StagedChatDatabase.create(context, "migration", PackageCrypto.newDek())
        try {
            unrelated.store.markListSaved()
            for (purpose in listOf("restore", "settings", "merge", "mergesettings")) {
                val orphan = StagedChatDatabase.create(context, purpose, PackageCrypto.newDek())
                orphan.store.markListSaved()
                orphan.close()
                assertTrue(orphan.file.exists())
                assertTrue(DirectDatabaseRestoreCoordinator.recoverAll(context))
                assertFalse(orphan.file.exists())
                assertTrue(unrelated.file.exists())
            }
        } finally { unrelated.discard() }
        val old = artifact("original")
        val next = artifact("desired")
        for (point in DirectDatabaseRestoreCoordinator.Boundary.entries) {
            assertTrue(ChatDatabaseRestore.install(context, old, replace).ok)
            try {
                ChatDatabaseRestore.install(context, next, replace) { if (it == point) throw Interrupted() }
                fail(point.name)
            } catch (_: Interrupted) { }
            assertTrue(point.name, DirectDatabaseRestoreCoordinator.recoverAll(context))
            assertFalse(DirectDatabaseRestoreCoordinator.hasPending(context))
            exact("desired")
        }
        assertTrue(ChatDatabaseRestore.install(context, old, replace).ok)
        try {
            ChatDatabaseRestore.install(context, next, replace) {
                if (it == DirectDatabaseRestoreCoordinator.Boundary.AFTER_PREPARED) throw Interrupted()
            }
            fail()
        } catch (_: Interrupted) { }
        val record = checkNotNull(DirectDatabaseRestoreJournal.read(context, BackupType.CHATS))
        assertTrue(File(record.stagedPath).delete())
        assertTrue(DirectDatabaseRestoreCoordinator.recoverAll(context))
        exact("original")
        val added = artifact("added", other)
        repeat(2) { assertTrue(ChatDatabaseRestore.install(context, added, merge).ok) }
        read { store ->
            assertEquals(listOf(id, other), store.listChats().map { it.chatId })
            assertEquals(message("original").toString(), store.messageAt(id, 0)?.payloadJson)
            assertEquals(message("added").toString(), store.messageAt(other, 0)?.payloadJson)
        }
    }

    fun repair() = disposable {
        assertNull(ChatSources.authoritative(context) { it.receiptSource })
        assertFalse(active.exists())
        val original = artifact("original")
        assertTrue(ChatDatabaseRestore.install(context, original, replace).ok)
        val next = artifact("desired")
        assertFalse(ChatDatabaseRestore.install(context, next, replace, available = { 0L }).ok)
        val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
        assertTrue(DatabaseKeys.clearExisting(context, DatabaseKeys.KEY_CHATS))
        assertNull(ChatSources.authoritative(context) { it.receiptSource })
        assertFalse(ChatDatabaseRestore.install(context, next, replace).ok)
        assertTrue(DatabaseKeys.replaceExisting(context, DatabaseKeys.KEY_CHATS, key))
        exact("original")

        check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.LEGACY))
        val list = SecurePrefs.get(context, "chat_list")
        val history = SecurePrefs.get(context, "chat_$id")
        val backup = File(root, "repair.sgbak")
        val password = "disposable test password".toCharArray()
        try {
            check(list.edit().putString("data", JSONArray().put(JSONObject().put("id", id)
                .put("name", "Example")).toString()).commit())
            check(history.edit().putString("chat", JSONArray().put(message("verified")).toString()).commit())
            val secret = PackageCrypto.newRecoverySecret()
            val salt = PackageCrypto.newKdfSalt()
            val iterations = PackageCrypto.KDF_MIN_ITERATIONS
            val kek = PackageCrypto.derivePasswordKey(password, salt, iterations)
            val blob = PortablePackageFormat.PasswordBlob(PackageCrypto.KDF_ALG, salt, iterations,
                PackageCrypto.KDF_KEY_BYTES, PackageCrypto.wrapRecoverySecret(kek, secret))
            val result = PortableRecoveryWriter.createPackage(context, backup, secret, blob, "repair-test")
            assertTrue(result.toString(), result is PortableRecoveryWriter.Result.Ok)
            assertFalse(DatabaseRepairManager.repairChatDatabase(context, backup, password).ok)

            // Keep contradictory legacy data on disk during the database capture.
            check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
            val captured = File(root, "database.sgbak")
            assertTrue(runCatching { LegacyRestorePlans.capture(context, root, null) }.isFailure)
            val saved = PortableRecoveryWriter.createPackage(context, captured, secret, blob, "database-test")
            assertTrue(saved.toString(), saved is PortableRecoveryWriter.Result.Ok)
            read { store ->
                assertEquals(RecoveryBackupReceipt.Source(RecoveryBackupReceipt.STORAGE_DATABASE,
                    store.storeId(), store.generation()), (saved as PortableRecoveryWriter.Result.Ok).chatSource)
            }
            assertTrue(ChatDatabaseRestore.install(context, next, replace).ok)
            assertTrue(ChatDatabaseRestore.restore(context, captured, replace, secret = secret).ok)
            exact("original")
        } finally {
            list.edit().clear().commit()
            history.edit().clear().commit()
            check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
        }
        assertFalse(DatabaseRepairManager.repairChatDatabase(context, backup, "wrong".toCharArray()).ok)
        val truncated = File(root, "damaged.sgbak")
        backup.copyTo(truncated)
        java.io.RandomAccessFile(truncated, "rw").use { it.setLength(it.length() / 2) }
        assertFalse(DatabaseRepairManager.repairChatDatabase(context, truncated, password).ok)
        exact("original")
        val damaged = ByteArray(4096) { 7 }
        active.writeBytes(damaged)
        assertEquals(DatabaseHealthChecker.Status.DAMAGED, DatabaseHealthChecker.checkChats(context).status)
        val repaired = DatabaseRepairManager.repairChatDatabase(context, backup, password)
        assertTrue(repaired.toString(), repaired.ok)
        assertEquals(DatabaseHealthChecker.Status.OK, DatabaseHealthChecker.checkChats(context).status)
        assertArrayEquals(damaged, File(checkNotNull(repaired.quarantinePath)).readBytes())
        read { assertEquals(message("verified").toString(), it.messageAt(id, 0)?.payloadJson) }
    }
}
