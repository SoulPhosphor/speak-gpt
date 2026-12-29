package org.teslasoft.assistant.preferences.backup

import android.content.Context
import org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeForm
import org.teslasoft.assistant.preferences.backup.portable.SelectedCategoryRestoreTransaction as Transaction
import org.teslasoft.assistant.preferences.SnapshotRegistry
import org.teslasoft.assistant.preferences.damaged.DamagedChatRepair
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.chatstore.HistoryStorage
import org.teslasoft.assistant.preferences.chatstore.ChatListStorage
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.conversation.NewConversationCoordinator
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
            ChatSources.invalidateInstalled()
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
        ChatSources.invalidateInstalled()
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

    private fun unified(
        file: File, mode: PortableRestoreMode = PortableRestoreMode.REPLACE,
        assets: List<PortablePackage.ValidatedArtifact> = emptyList()
    ): UnifiedPortableRestore.BuildResult.Ready {
        val artifact = PortablePackage.ValidatedArtifact("chats.json", PortablePackage.TYPE_CHATS_JSON,
            file, null, null, 3)
        val request = UnifiedPortableRestore.Request(listOf(
            PortableRestoreSelectionPlan.Selection(PortableRestoreCategory.CHATS, mode)),
            chatResolutions = mapOf(id to ChatMergePlanner.ChatResolution.KeepBoth))
        val built = UnifiedPortableRestore.build(context, listOf(artifact) + assets, request, root)
        check(built is UnifiedPortableRestore.BuildResult.Ready) { built.javaClass.simpleName }
        checkNotNull(built.chatParticipant)
        assertTrue(UnifiedPortableRestore.sourceGenerationsMatch(context, built, root))
        return built
    }

    fun unifiedRollback() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("before"), replace).ok)
        val original = SecurePrefs.get(context, "settings.$id")
        check(original.edit().putString("chat_outlines", "[1]").putString("chat_outline_tags", "tag").commit())
        check(SecurePrefs.get(context, "settings.$other").edit().putLong("local", 42).commit())
        val file = artifact("after", other)
        val journal = File(root, "outer")
        val pdf = File(root, "asset.pdf").apply { writeText("%PDF-1.4 disposable") }
        val hash = PdfAttachmentPortableBackup.sha256(pdf)
        val attachment = ChatInclude("pdf", "asset.pdf", IncludeKind.PDF, IncludeForm.FULL, "",
            pdfFileHash = hash, pdfByteSize = pdf.length())
        val data = JSONObject(file.readText())
        data.getJSONArray("chats").getJSONObject(0).getJSONArray("messages").getJSONObject(0)
            .put("includes", JSONArray().put(attachment.toJson()).toString())
        file.writeText(data.toString())
        val asset = PortablePackage.ValidatedArtifact("chat_pdfs/$other/$hash.pdf",
            PortablePackage.TYPE_CHAT_PDF_ASSET, pdf, null, null, 1)
        val target = checkNotNull(PdfAttachmentStore.pdfFile(context, other, hash))
        check(!target.exists())
        val built = unified(file, assets = listOf(asset))
        val interrupted = runCatching {
            Transaction.execute(journal, built.participants, Transaction.InterruptionPoint.AFTER_FIRST_APPLY)
        }
        check(interrupted.exceptionOrNull()?.javaClass?.simpleName == "SimulatedInterruption") {
            interrupted.toString() + built.chatParticipant?.failureDetail()
        }
        read { assertEquals(listOf(other), it.listChats().map { row -> row.chatId }) }
        assertArrayEquals(pdf.readBytes(), target.readBytes())
        assertEquals("after", ChatDatabasePublication.currentSettings(context, other)["model"])
        val restart = ChatRestoreParticipant(context, file, PortableRestoreMode.REPLACE, emptyMap(), File(root, "chats"))
        val participants = mapOf(restart.categoryKey to restart)
        check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.LEGACY))
        assertFalse(Transaction.recover(journal, participants))
        check(ChatStorageAuthority.setForTest(context, ChatStorageAuthority.Authority.DATABASE))
        assertTrue(Transaction.recover(journal, participants))
        assertFalse(target.exists())
        exact("before")
        assertEquals(42L, ChatDatabasePublication.currentSettings(context, other)["local"])
        assertNull(ChatDatabasePublication.currentSettings(context, other)["model"])
        val settings = ChatDatabasePublication.currentSettings(context, id)
        assertEquals("[1]", settings["chat_outlines"])
        assertEquals("tag", settings["chat_outline_tags"])
    }

    fun unifiedMerge() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("before"), replace).ok)
        val journal = File(root, "outer")
        val failure = object : Transaction.Participant {
            override val categoryKey = "later"
            override fun validate() = true
            override fun stage() = true
            override fun apply(): Boolean {
                exact("after")
                return false
            }
            override fun rollback() = true
            override fun cleanup() = Unit
        }
        val failed = Transaction.execute(journal, unified(artifact("after")).participants + failure)
        check(failed is Transaction.Result.Failed && failed.categoryKey == "later") { failed.toString() }
        exact("before")
        val empty = PortableChatRestorePlan.FolderPlan(UUID.randomUUID().toString(), "Empty", true)
        read { store ->
            check(store.putIncludeText(id, 0L, "document", "retained text"))
            store.putListState(ChatNavigationRepository.FOLDERS_KEY,
                checkNotNull(TypedValueCodec.encodeValue(ChatFolderPortableCodec.encodeStored(listOf(empty)))))
        }
        val built = unified(artifact("after"), PortableRestoreMode.MERGE)
        assertEquals(Transaction.Result.Success, UnifiedPortableRestore.execute(journal, built))
        read { store ->
            assertEquals(listOf(empty), ChatDatabaseMerge.folders(store))
            assertEquals("retained text", store.readIncludeText(id, 0L, "document"))
            val copy = store.listChats().map { it.chatId }.single { it != id }
            assertEquals(message("before").toString(), store.messageAt(id, 0)?.payloadJson)
            assertEquals(message("after").toString(), store.messageAt(copy, 0)?.payloadJson)
            assertEquals("after", ChatDatabasePublication.currentSettings(context, copy)["model"])
            SecurePrefs.get(context, "settings.$copy").edit().clear().commit()
        }
    }

    fun unifiedRefusals() = disposable {
        val file = artifact("incoming")
        fun refuses() {
            LegacyRestorePlans(context).use { plans ->
                assertTrue(runCatching { plans.current(root) }.isFailure)
            }
        }
        refuses()
        assertFalse(active.exists())
        check(ChatDatabaseRestore.install(context, artifact("before"), replace).ok)
        val built = unified(file)
        val result = Transaction.execute(File(root, "outer"), built.participants,
            faultInjector = Transaction.FaultInjector { boundary, _ ->
                if (boundary == Transaction.Boundary.AFTER_PARTICIPANT_STARTED) {
                    check(SecurePrefs.get(context, "settings.$id").edit().putString("chat_outlines", "[2]").commit())
                }
            })
        check(result is Transaction.Result.Failed && result.reason == Transaction.Failure.APPLY_FAILED)
        exact("before")
        assertEquals("[2]", ChatDatabasePublication.currentSettings(context, id)["chat_outlines"])
        val key = checkNotNull(DatabaseKeys.readExisting(context, DatabaseKeys.KEY_CHATS))
        check(DatabaseKeys.clearExisting(context, DatabaseKeys.KEY_CHATS))
        refuses()
        check(DatabaseKeys.replaceExisting(context, DatabaseKeys.KEY_CHATS, key))
        key.fill(0)
        val damaged = "broken database".toByteArray()
        ChatSources.invalidateInstalled()
        active.writeBytes(damaged)
        refuses()
        assertArrayEquals(damaged, active.readBytes())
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
    fun missingOriginal() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("original"), replace).ok)
        check(!SecurePrefs.encryptedFile(context, "chat_$other").exists())
        read { store ->
            val metadata = checkNotNull(org.teslasoft.assistant.preferences.chatstore.TypedValueCodec
                .encodeMap(mapOf("retained" to 19L)))
            store.putChat(ChatStore.StoredChat(other, 1, JSONObject().put("id", other)
                .put("name", "Missing").toString(), metadata, false, 0))
        }
        val chats = ChatPreferences.getChatPreferences()
        val operation = DamagedChatOperation.OPENING_A_CHAT
        val replacement = listOf(hashMapOf<String, Any>("message" to "restored", "isBot" to false))
        assertEquals(ChatStorageHealth.ReadState.FAILED, chats.getChatByIdResult(context, other, operation).state)
        assertEquals(ChatStorageHealth.WriteOutcome.FAILED, chats.saveChatHistory(context, other, replacement))
        assertTrue(DamagedChatRepair.replaceFromBackup(context, mapOf(other to replacement)).repaired.contains(other))
        assertEquals("restored", chats.getChatByIdResult(context, other, operation).messages.single()["message"])
        assertEquals(19L, HistoryStorage.values(context, other)["retained"])
        assertFalse(SecurePrefs.encryptedFile(context, "chat_$other").exists())
    }

    fun combinedRepair() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("original"), replace).ok)
        val original = SecurePrefs.get(context, "chat_$other")
        val name = "chat_${other}_corrupt_${SnapshotRegistry.uniqueSuffix()}"
        val saved = SecurePrefs.get(context, name)
        try {
            read { store ->
                store.putChat(ChatStore.StoredChat(other, 1, JSONObject().put("id", other)
                    .put("name", "Damaged").toString(), "{}", false, 0))
            }
            val partial = "[${message("second")},"
            check(original.edit().putString("chat", partial).putInt("typed", 97).commit())
            check(saved.edit().putString("chat", "[${message("first")},").commit())
            SnapshotRegistry.record(context, name, "chat_$other", SnapshotRegistry.ORIGIN_CORRUPT_JSON, "test", other)
            val chats = ChatPreferences.getChatPreferences()
            val operation = DamagedChatOperation.OPENING_A_CHAT
            assertEquals(ChatStorageHealth.ReadState.CORRUPT, chats.getChatByIdResult(context, other, operation).state)
            assertTrue(DamagedChatRepair.repairChats(context, listOf(other)).repaired.contains(other))
            val result = chats.getChatByIdResult(context, other, operation)
            assertEquals(listOf("first", "second"), result.messages.map { it["message"] })
            assertEquals(97, HistoryStorage.values(context, other)["typed"])
            assertEquals(partial, original.getString("chat", null))
            assertEquals(ChatStorageHealth.WriteOutcome.OK,
                chats.saveChatHistory(context, other, result.messages.drop(1), synchronous = true))
            assertTrue(DamagedChatRepair.repairChats(context, listOf(other)).repaired.contains(other))
            assertEquals("second", chats.getChatByIdResult(context, other, operation).messages.single()["message"])
        } finally {
            original.edit().clear().commit()
            saved.edit().clear().commit()
        }
    }

    fun lifecycle() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("original"), replace).ok)
        val chats = ChatPreferences.getChatPreferences()
        val coordinator = NewConversationCoordinator(context)
        val navigation = ChatNavigationRepository.get(context)
        val operation = DamagedChatOperation.OPENING_A_CHAT
        val blank = coordinator.createPendingConversation(NewConversationCoordinator.StartRequest("Blank"))
        assertEquals(ChatStorageHealth.ReadState.EMPTY, chats.getChatByIdResult(context, blank.id, operation).state)
        assertEquals(listOf(id), chats.getChatListResult(context, false).chats.map { it["id"] })
        assertTrue(coordinator.abandonPendingConversation(blank.id))
        read { assertNull(it.getChat(blank.id)) }

        val interrupted = coordinator.createOrRestoreStartupPendingConversation()
        check(HistoryStorage.abandon(context, interrupted.id))
        val pending = coordinator.createOrRestoreStartupPendingConversation()
        assertEquals(interrupted.id, pending.id)
        val settings = SecurePrefs.get(context, "settings.${pending.id}")
        val legacy = SecurePrefs.get(context, "chat_${pending.id}")
        try {
            check(settings.edit().putString("chat_outlines", "[1]").putString("chat_outline_tags", "tag").commit())
            check(legacy.edit().putString("chat", "[]").commit())
            val attachment = """[{"type":"pdf","fallback":"${"🌙".repeat(70000)}","extra":true}]"""
            val rows = arrayListOf(hashMapOf<String, Any>("message" to "original", "isBot" to false,
                "message_id" to UUID.randomUUID().toString(), "includes" to attachment))
            assertTrue(coordinator.commitPendingConversation(pending, rows).succeeded)
            val version = HistoryStorage.token(context, pending.id)
            rows.add(hashMapOf("message" to "retry", "isBot" to true, "state" to "failed",
                "variants" to """["a","b"]""", "unknown" to "round trip"))
            assertEquals(ChatStorageHealth.WriteOutcome.OK,
                chats.saveChatHistory(context, pending.id, rows, synchronous = true, bookmarkChanged = true))
            assertNotEquals(version, HistoryStorage.token(context, pending.id))
            val preview = chats.getChatList(context).single { it["id"] == pending.id }
            assertEquals("original", preview["first_message"])
            assertEquals("true", preview["no_good_reply"])
            val saved = chats.getChatByIdResult(context, pending.id, operation).messages
            assertEquals(attachment, saved.first()["includes"])
            assertEquals("round trip", saved.last()["unknown"])
            assertEquals(rows.last()["variants"], saved.last()["variants"])
            assertEquals("[]", legacy.getString("chat", null))
            assertTrue(chats.editChat(context, "Renamed", pending.name, pending.id))
            assertEquals("[1]", settings.getString("chat_outlines", null))
            assertEquals("tag", settings.getString("chat_outline_tags", null))
            val folder = (navigation.createFolder("Examples") as ChatNavigationResult.Success).value
            assertTrue(navigation.moveChat(pending.id, folder.id) is ChatNavigationResult.Success)
            assertTrue(navigation.setChatPinned(pending.id, true) is ChatNavigationResult.Success)
            val metadata = chats.getChatListResult(context, false).chats.single { it["id"] == pending.id }
            assertEquals("Renamed", metadata["name"])
            assertEquals(folder.id, metadata["folder_id"])
            assertEquals("true", metadata["pinned"])
            assertFalse(ChatListStorage.get(context).edit().rows(emptyList()).commit())
            assertTrue(navigation.removeChatMetadataBatch(setOf(pending.id), folder.id) is ChatNavigationResult.Success)
            read {
                assertNull(it.getChat(pending.id))
                assertEquals(1, it.messageCount(id))
                assertEquals(0, it.messageCount(pending.id))
            }
            assertEquals(ChatStorageHealth.WriteOutcome.FAILED, chats.saveChatHistory(context, pending.id, rows))
        } finally {
            settings.edit().clear().commit()
            legacy.edit().clear().commit()
        }
    }

    fun recoveredOriginal() = disposable {
        check(ChatDatabaseRestore.install(context, artifact("original"), replace).ok)
        val chats = ChatPreferences.getChatPreferences()
        val operation = DamagedChatOperation.OPENING_A_CHAT
        val original = SecurePrefs.get(context, "chat_$other")
        try {
            read { store ->
                store.putChat(ChatStore.StoredChat(other, 1, JSONObject().put("id", other)
                    .put("name", "Recovered").toString(), "{}", false, 0))
            }
            val json = JSONArray().put(message("rescued")).toString()
            check(original.edit().putString("chat", json).putLong("typed", 77L).commit())
            assertEquals("rescued", chats.getChatByIdResult(context, other, operation).messages.single()["message"])
            assertEquals(77L, HistoryStorage.values(context, other)["typed"])
            check(original.edit().putString("chat", "[]").commit())
            assertEquals("rescued", chats.getChatByIdResult(context, other, operation).messages.single()["message"])
            read { assertTrue(checkNotNull(it.getChat(other)).readable) }
        } finally { original.edit().clear().commit() }
    }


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
        ChatSources.invalidateInstalled()
        active.writeBytes(damaged)
        assertEquals(DatabaseHealthChecker.Status.DAMAGED, DatabaseHealthChecker.checkChats(context).status)
        val repaired = DatabaseRepairManager.repairChatDatabase(context, backup, password)
        assertTrue(repaired.toString(), repaired.ok)
        assertEquals(DatabaseHealthChecker.Status.OK, DatabaseHealthChecker.checkChats(context).status)
        assertArrayEquals(damaged, File(checkNotNull(repaired.quarantinePath)).readBytes())
        read { assertEquals(message("verified").toString(), it.messageAt(id, 0)?.payloadJson) }
    }
}
