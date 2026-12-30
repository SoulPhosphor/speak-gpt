package org.teslasoft.assistant.preferences.backup

import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.os.Debug
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.app.ChatMigrationStartup
import org.teslasoft.assistant.preferences.ModelEndpointStateGenerationStore
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.portable.*
import org.teslasoft.assistant.preferences.chatstore.*
import org.teslasoft.assistant.preferences.documents.LocalDocuments
import org.teslasoft.assistant.preferences.generatedimages.GeneratedImageCatalogStore
import org.teslasoft.assistant.preferences.includes.ImageImporter
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.memory.*
import org.teslasoft.assistant.preferences.profileimages.ProfileImageDb

@RunWith(AndroidJUnit4::class)
class IndependentRecoveryTest {
    private lateinit var app: Context
    private lateinit var root: File
    private lateinit var legacy: LegacyRecoveryChecks
    private val ids = List(7) { UUID(22, it.toLong()).toString() }
    private val folder = UUID(33, 4).toString()
    private val owner = UUID(33, 5).toString()
    private val folders = ChatFolderPortableCodec.encodeStored(
        listOf(PortableChatRestorePlan.FolderPlan(folder, "Research", true)))
    private val docs = """[{"id":"${UUID(33, 1)}","title":"Draft","access":"AVAILABLE","versions":[{"revision":2,"time":20,"author":"USER","text":"second 🌙"},{"revision":1,"time":10,"author":"USER","text":"first"}]}]"""
    private val memoryId = "m-${UUID(33, 2)}"
    private val now = "2026-12-28T00:00:00Z"
    private val memory get() = MemoryStore.getInstance(app)
    private val group by lazy { JSONArray(asset("history.json").toString(Charsets.UTF_8)) }
    private val link by lazy {
        MemorySource("src-${UUID(33, 3)}", memoryId, MemorySource.KIND_CHAT_MESSAGE,
            chatId = ids.first(), messageId = group.getJSONObject(1).getString("message_id"),
            speaker = MemorySource.SPEAKER_USER, statedAt = now, attachedAt = now,
            attachedBy = MemorySource.ATTACHED_MEMORY_ASSISTANT)
    }

    private fun asset(name: String) = StorageRehearsal.runner.context.assets
        .open("response-groups/$name").use { it.readBytes() }

    private fun assets() = ResponseGroupAttachmentBackup.attachments(group.getJSONObject(2)).map { ref ->
        val pdf = ref.store == "pdf"
        val dir = if (pdf) PdfAttachmentStore.chatPdfsDir(app, ids.first())
            else ImageImporter.chatImagesDir(app, ids.first())
        File(dir, ref.fileName) to asset(if (pdf) "document.pdf" else "image.png")
    }

    private val persona = "p-${UUID(33, 6)}"
    private val profiles get() = org.teslasoft.assistant.preferences.PersonaPreferences.getPersonaPreferences(app)
    private val outline = """[{"name":"Chapter One","text":"North 🌙","promptId":"","customName":true}]"""
    private fun seedMemory() {
        memory.readableDatabase
        profiles.setPersona(org.teslasoft.assistant.preferences.dto.PersonaObject(
            "Kite", prompt = "Synthetic compass", id = persona, autoLoadLastLoreBooks = true))
        val companion = checkNotNull(MemoryCompanionSync.ensureCompanionForPersona(app, persona))

        memory.insertMemory(MemoryRecord(memoryId, "global", "Synthetic memory", null, "[]", 0,
            emptyList(), emptyList(), emptyList(), emptyList(), null, "[]", now, null,
            "active", null, listOf(companion.companionId), emptyList(), emptyList()))
        val db = memory.writableDatabase
        db.delete("memory_sources", "memory_id = ?", arrayOf(memoryId))
        db.insertOrThrow("memory_sources", null, ContentValues().apply {
            put("source_id", link.sourceId)
            put("memory_id", memoryId)
            put("kind", link.kind)
            put("chat_id", link.chatId)
            put("message_id", link.messageId)
            put("speaker", link.speaker)
            put("stated_at", now)
            put("attached_at", now)
            put("attached_by", link.attachedBy)
        })
    }

    private fun row(index: Int) = JSONObject().put("id", ids[index]).put("name", "Same title").apply {
        if (index == 0) put("folder_id", folder).put("pinned", "true").put("custom", "🌙")
    }

    // Regenerate the oracle one chat at a time, independently of either reader or package.
    // Rows 1 and 2 intentionally share every payload byte, including message IDs.
    private fun history(index: Int): JSONArray? {
        if (index == 0) return group
        if (index == ids.lastIndex) return null
        if (index == ids.lastIndex - 1) return JSONArray()
        val n = maxOf(index, 2)
        val text = java.util.Random(n.toLong()).let { rng -> CharArray(4096) { (32 + rng.nextInt(90)).toChar() }.concatToString() }
        return JSONArray().apply {
            repeat(16) { i ->
                put(JSONObject().put("message_id", UUID.nameUUIDFromBytes("$n/$i".toByteArray()).toString())
                    .put("isBot", i % 2 == 1).put("messageTime", 1700000000000L + i)
                    .put("message", "$n $i 🌙 $text"))
            }
        }
    }

    private fun seed() {
        ProfileImageDb.getInstance(app).readableDatabase.rawQuery("SELECT 1", null).use { check(it.moveToFirst()) }
        GeneratedImageCatalogStore.ensureAvailableForRegistration(app)
        ModelEndpointStateGenerationStore.get(app).read()
        seedMemory()
        val rows = JSONArray()
        ids.forEachIndexed { index, id ->
            rows.put(row(index).apply { if (index == 0) put(LocalDocuments.OWNER, owner) })
            val data = history(index) ?: return@forEachIndexed
            check(SecurePrefs.get(app, "chat_$id").edit().putString("chat", data.toString()).commit())
            legacy.releaseFixtureHandles(listOf(id))
        }
        check(SecurePrefs.get(app, "chat_list").edit().putString("data", rows.toString())
            .putString("folders", folders).putInt("chat_navigation_schema_version", 1)
            .putString(LocalDocuments.stagedKey(owner), docs).commit())
        check(SecurePrefs.get(app, "settings.${ids.first()}").edit().putBoolean("experimental_mode", true)
            .putString("persona_id", persona).putString("chat_outlines", outline).putString("chat_outline_tags", "test").commit())
        val files = assets()
        check(files.size >= 2 && files.any { it.first.extension == "pdf" } && files.any { it.first.extension == "png" })
        files.forEach { (file, bytes) -> file.writeBytes(bytes) }
    }

    private fun compare(database: Boolean, migrated: Boolean = false) {
        assertEquals(listOf(link), memory.memorySources(memoryId))
        assertEquals("Synthetic memory", memory.getMemory(memoryId)?.content)
        assets().forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        fun listValue(key: String) = if (database) ChatListStorage.get(app).getString(key, null)
            else legacy.published("chat_list", key)
        assertEquals(folders, listValue("folders"))
        val rows = if (database) ChatSources.withInstalled(app) { store ->
            assertTrue(store.integrityOk())
            store.listChats().map { JSONObject(it.listRowJson) }
        } else JSONArray(checkNotNull(listValue("data"))).let { array ->
            List(array.length()) { array.getJSONObject(it) }
        }
        assertEquals(ids, rows.map { it.getString("id") })
        val expectedSettings = mapOf("experimental_mode" to true, "persona_id" to persona, "chat_outlines" to outline, "chat_outline_tags" to "test")
        if (database) assertEquals(expectedSettings, ChatDatabasePublication.currentSettings(app, ids.first()))
        else assertEquals(expectedSettings, legacy.publishedValues("settings.${ids.first()}"))
        rows.forEachIndexed { index, actual ->
            if (index == 0) {
                val restoredOwner = actual.remove(LocalDocuments.OWNER) as String
                if (migrated) assertEquals(owner, restoredOwner) else assertNotEquals(owner, restoredOwner)
                assertEquals(docs, listValue(LocalDocuments.stagedKey(restoredOwner)))
            }
            fun fields(obj: JSONObject) = obj.keys().asSequence().associateWith { obj.get(it) }
            assertEquals(fields(row(index)), fields(actual))
        }
        if (database) ChatSources.withInstalled(app) { store ->
            ids.forEachIndexed { index, id ->
                val expected = history(index)
                assertEquals(expected != null, store.getChat(id)!!.historySaved)
                var pos = 0
                store.forEachMessageRef(id) { ref ->
                    val original = expected!!.getJSONObject(pos++)
                    assertEquals(original.getString("message_id"), ref.messageId)
                    assertEquals(original.getBoolean("isBot"), ref.isBot)
                    assertTrue("payload $index/$pos", original.toString() == JSONObject(ref.payloadJson()).toString())
                    true
                }
                assertEquals(expected?.length() ?: 0, pos)
            }
        } else ids.forEachIndexed { index, id ->
            assertTrue("published history $index", history(index)?.toString() == legacy.published("chat_$id", "chat"))
        }
    }

    private fun unpack(file: File, dir: File, secret: ByteArray): PortablePackage.ValidateResult.Ok {
        val decoded = PortablePackage.decodeWithSecret(file, secret, dir)
        check(decoded is PortablePackage.DecodeResult.Ok && decoded.authenticated) { decoded.toString() }
        val result = PortablePackage.validateAndExtract(decoded.innerZip, dir)
        check(result is PortablePackage.ValidateResult.Ok) { result.toString() }
        val valid = PortableRecoverySemanticValidator.validate(app, result.artifacts,
            result.declaredCategories, result.explicitlyEmptyCategories, result.categoryRecordCounts)
        check(valid is PortableRecoverySemanticValidator.Result.Valid) { valid.toString() }
        return result
    }

    private fun restorePreferences(file: File, secret: ByteArray) {
        val work = File(root, "unified").apply { check(mkdirs()) }
        val checked = unpack(file, work, secret)
        val request = UnifiedPortableRestore.Request(
            listOf(PortableRestoreCategory.CHATS, PortableRestoreCategory.MEMORIES, PortableRestoreCategory.COMPANIONS).map {
                PortableRestoreSelectionPlan.Selection(it, PortableRestoreMode.REPLACE)
            }, explicitlyEmptyCategories = checked.explicitlyEmptyCategories,
            declaredRecordCounts = checked.categoryRecordCounts)
        val plan = UnifiedPortableRestore.build(app, checked.artifacts, request, work)
        check(plan is UnifiedPortableRestore.BuildResult.Ready) { plan.toString() }
        check(plan.categoryFailures.isEmpty()) { plan.categoryFailures.toString() }
        check(UnifiedPortableRestore.sourceGenerationsMatch(app, plan, work))
        check(PortableRestoreProcessGate.mark(app, PortableRestoreProcessGate.Phase.APPLYING))
        val outcome = UnifiedPortableRestore.execute(UnifiedPortableRestore.journalRoot(app), plan,
            beforeCleanup = { PortableRestoreProcessGate.mark(app, PortableRestoreProcessGate.Phase.RESTART_PENDING) })
        check(outcome == SelectedCategoryRestoreTransaction.Result.Success) {
            "$outcome ${plan.chatParticipant?.failureDetail()}"
        }
        compare(database = false)
    }


    private fun start() {
        app = StorageRehearsal.fresh()
        root = File(app.cacheDir, "audit").apply { check(mkdirs()) }
        legacy = LegacyRecoveryChecks(app, root)
    }

    private fun checkProfile() {
        val record = profiles.getPersonasList().single { it.id == persona }
        check(record.prompt == "Synthetic compass" && record.label == "Kite" && record.autoLoadLastLoreBooks)
        val companion = checkNotNull(memory.findCompanionByAppCharacterId(persona))
        assertEquals(listOf(companion.companionId), memory.getMemory(memoryId)?.companionIds)
        check(org.teslasoft.assistant.util.summarizer.ChatOutlines.fromJson(outline).single().text == "North 🌙")
    }


    @Test fun automatic() {
        start()
        seed()
        checkProfile()
        val secret = ByteArray(RecoveryCode.SECRET_BYTES).also { java.security.SecureRandom().nextBytes(it) }
        val uri = android.provider.DocumentsContract.buildTreeDocumentUri(
            RecoveryTestDocumentsProvider.AUTHORITY, RecoveryTestDocumentsProvider.ROOT_ID)
        val dir = File(app.filesDir, RecoveryTestDocumentsProvider.DIRECTORY)
        fun refused() {
            val rejected = AutomaticPortableBackupWriter.create(app, uri, true)
            check(rejected == AutomaticPortableBackupWriter.Result.Failed(BackupFailureCategory.SOURCE))
            check(dir.listFiles().isNullOrEmpty())
        }
        check(RecoveryBackupState.getLastRecoveryProtected(app))
        refused()
        check(RecoveryKeyStore.setSecret(app, secret))
        refused()
        check(RecoveryKeyStore.markConfirmed(app))
        File(app.filesDir, "saved.code").writeText(RecoveryCode.encode(secret))
        secret.fill(0)
        val state = AutoBackupStatusPresenter.present(true, true, true, false, 1L, 1L, null)
        check(AutoBackupScheduler.isDue(1L, System.currentTimeMillis(), BackupFrequency.DAILY))
        StorageRehearsal.report("automatic missingAndUnconfirmedRefused=true overdueKind=${state.kind}")
        check(ChatMigration(app).run().unreadable == 0)
        compare(database = true, migrated = true)
        check(LocalDocuments.withChat(app, ids.first()) { db, key -> db.snapshot(key) } == docs)
        check(ChatListStorage.get(app).getString(LocalDocuments.stagedKey(owner), null) == null)
        check(LocalDocuments.headerForChat(app, ids.first()).size == 1)
        fun hashes() = dir.listFiles().orEmpty().associate { it.name to PdfAttachmentPortableBackup.sha256(it) }
        var previous = hashes()
        check(previous.isEmpty())
        val source = ChatSources.withInstalled(app) { it.storeId() }
        repeat(4) { i ->
            val result = StorageRehearsal.measure("auto_db_$i") {
                AutomaticPortableBackupWriter.create(app, uri, true)
            }
            check(result is AutomaticPortableBackupWriter.Result.Success) { result.toString() }
            val after = hashes()
            check(previous.all { (k,v) -> after[k] == v })
            val key = (after.keys - previous.keys).single()
            val out = File(dir, key)
            check(key.contains("Automatic-Recovery-Protected") && key.endsWith(".zip"))
            check(out.length() == result.sizeBytes)
            val receipt = checkNotNull(RecoveryBackupReceipt.latest(app))
            check(receipt.source.storage == RecoveryBackupReceipt.STORAGE_DATABASE)
            check(receipt.source.storeId == source && receipt.source.generation != null)
            previous = after
            if (i == 3) out.copyTo(File(app.filesDir,"saved.sgbak"))
            StorageRehearsal.report("verified_auto_$i bytes=${result.sizeBytes} retained=${after.size}")
        }
        val last = RecoveryBackupReceipt.latest(app)
        check(DatabaseKeys.clearExisting(app, DatabaseKeys.KEY_DOCUMENTS))
        check(runCatching { LocalDocuments.headerForChat(app, ids.first()) }.isFailure)
        val result = AutomaticPortableBackupWriter.create(app, uri, true)
        StorageRehearsal.report("unreadable_document rejected=${result is AutomaticPortableBackupWriter.Result.Failed} unchanged=${hashes()==previous} sameReceipt=${last==RecoveryBackupReceipt.latest(app)}")
        check(result is AutomaticPortableBackupWriter.Result.Failed)
        check(hashes()==previous && last==RecoveryBackupReceipt.latest(app))
        check(DatabaseKeys.readState(app, DatabaseKeys.KEY_DOCUMENTS) === DatabaseKeys.StoredKeyState.Absent)
        StorageRehearsal.report("saved_auto count=${previous.size} liveDocument=true")
    }

    @Test fun clean() {
        start()
        check(memory.getMemory(memoryId) == null)
        check(profiles.getPersonasList().none { it.id == persona })
        val file = File(app.filesDir, "saved.sgbak")
        val bad = File(root, "bad").apply { check(mkdirs()) }
        check(PortablePackage.decodeWithSecret(file, ByteArray(RecoveryCode.SECRET_BYTES), bad)
            is PortablePackage.DecodeResult.Failed)
        check(LegacyChatSource(app).readList().chats.isEmpty())
        val decoded = RecoveryCode.decode(File(app.filesDir, "saved.code").readText())
        check(decoded is RecoveryCode.DecodeResult.Ok)
        StorageRehearsal.measure("clean_protected_restore") { restorePreferences(file, decoded.secret) }
        decoded.secret.fill(0)
        checkProfile()
        check(DatabaseKeys.readState(app, DatabaseKeys.KEY_CHATS) === DatabaseKeys.StoredKeyState.Absent)
        check(PortableRestoreProcessGate.blocksCurrentProcess(app))
        val inProcess = org.teslasoft.assistant.preferences.ChatPreferences.getChatPreferences().getChatListResult(app,false)
        StorageRehearsal.report("before_restart blocked=true cachedRows=${inProcess.chats.size} publishedRows=7")
        StorageRehearsal.report("clean_install wrongRejected=true chats=${ids.size} files=${assets().size} docs=2 outline=1 memory=1 companion=1 links=true restoredFromAuto=true")
    }

    @Test fun reopened() {
        check(InstrumentationRegistry.getArguments().getString("disposableStorage") == "true")
        check(android.os.Build.SUPPORTED_ABIS.first() == "x86_64")
        app = StorageRehearsal.runner.targetContext.applicationContext
        check(app.packageName == "com.soulphosphor.phosphorshines")
        check(File(app.filesDir, "saved.sgbak").isFile)
        check(PortableRestoreProcessGate.awaitStartupRecovery())
        check(!PortableRestoreProcessGate.blocksCurrentProcess(app))
        val storage = org.teslasoft.assistant.preferences.ChatPreferences.getChatPreferences()
        val list = storage.getChatListResult(app,false)
        StorageRehearsal.report("after_restart rows=${list.chats.size} state=${list.state}")
        check(list.chats.map { it["id"] } == ids)
        checkProfile()
        check(memory.memorySources(memoryId) == listOf(link))
        assets().forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        val newOwner = checkNotNull(list.chats.first()[LocalDocuments.OWNER])
        check(newOwner != owner)
        val staged = LocalDocuments.stagedKey(newOwner)
        val pending = ChatListStorage.get(app).getString(staged,null)
        check(pending == null || pending == docs)
        ids.forEachIndexed { n,id ->
            val actual = storage.getChatByIdResult(app,id,org.teslasoft.assistant.preferences.damaged.DamagedChatOperation.OPENING_A_CHAT)
            val expected = history(n)
            check(actual.messages.size == (expected?.length() ?: 0))
            actual.messages.forEachIndexed { i,msg ->
                check(msg["message_id"] == expected!!.getJSONObject(i).getString("message_id"))
            }
        }
        val opened = LocalDocuments.withChat(app, ids.first()) { db, key -> db.snapshot(key) }
        check(opened == docs)
        check(LocalDocuments.headerForChat(app, ids.first()).size == 1)
        check(ChatListStorage.get(app).getString(staged,null) == null)
        StorageRehearsal.report("rehydrated documentStore=true stagedBefore=${pending!=null} versions=2 relationships=true")
    }
}
