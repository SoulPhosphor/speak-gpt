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

/** Each class gets a fresh CI emulator sandbox. Never run on an existing installation. */
internal object StorageRehearsal {
    val runner get() = InstrumentationRegistry.getInstrumentation()

    fun fresh(): Context {
        check(InstrumentationRegistry.getArguments().getString("disposableStorage") == "true")
        check(android.os.Build.SUPPORTED_ABIS.first() == "x86_64")
        val app = runner.targetContext.applicationContext
        check(app.packageName == "com.soulphosphor.phosphorshines")
        assertEquals("ART heap limit", 256L * 1024 * 1024, Runtime.getRuntime().maxMemory())
        check(app.getSystemService(android.os.UserManager::class.java)?.isUserUnlocked == true) {
            "Emulator credential storage is locked"
        }
        check(ChatStorageAuthority.confirmLegacy(app)) { "Initial authority: ${ChatStorageAuthority.current(app)}" }
        check(!app.getDatabasePath(ChatStore.DATABASE_NAME).exists())
        check(DatabaseKeys.readState(app, DatabaseKeys.KEY_CHATS) === DatabaseKeys.StoredKeyState.Absent)
        check(!DirectDatabaseRestoreCoordinator.hasPending(app))
        val list = LegacyChatSource(app).readList()
        check(org.teslasoft.assistant.preferences.ChatStorageHealth.isAuthoritative(list.state) && list.chats.isEmpty())
        ChatMigrationStartup.begin(app)
        check(!ChatMigrationStartup.running)
        return app
    }

    fun report(value: String) = runner.sendStatus(0, Bundle().apply { putString("storage_d", value) })

    // Occupancy includes collectible objects. Native allocations do not count against ART's limit.
    fun <T> measure(label: String, work: () -> T): T {
        val runtime = Runtime.getRuntime()
        fun used() = runtime.totalMemory() - runtime.freeMemory()
        val start = used()
        var peak = start
        var native = Debug.getNativeHeapAllocatedSize()
        val running = AtomicBoolean(true)
        val sampler = thread(name = "readiness-sample") {
            while (running.get()) {
                peak = maxOf(peak, used())
                native = maxOf(native, Debug.getNativeHeapAllocatedSize())
                Thread.sleep(20)
            }
        }
        val began = SystemClock.elapsedRealtime()
        try {
            return work()
        } finally {
            val elapsed = SystemClock.elapsedRealtime() - began
            val end = used()
            running.set(false)
            sampler.join()
            peak = maxOf(peak, end)
            report("$label ms=$elapsed start=$start peak=$peak free=${runtime.maxMemory() - peak} " +
                "limit=${runtime.maxMemory()} native=$native")
        }
    }
}

@RunWith(AndroidJUnit4::class)
class StorageCycleInstrumentedTest {
    private lateinit var app: Context
    private lateinit var root: File
    private lateinit var legacy: LegacyRecoveryChecks
    private val ids = List(37) { UUID.randomUUID().toString() }
    private val folder = UUID.randomUUID().toString()
    private val owner = UUID.randomUUID().toString()
    private val folders = ChatFolderPortableCodec.encodeStored(
        listOf(PortableChatRestorePlan.FolderPlan(folder, "Research", true)))
    private val docs = """[{"id":"${UUID.randomUUID()}","title":"Draft","access":"DETACHED","versions":[{"revision":2,"time":20,"author":"USER","text":"second 🌙"},{"revision":1,"time":10,"author":"USER","text":"first"}]}]"""
    private val memoryId = MemoryId.generate(MemoryId.Type.ASSOCIATIVE)
    private val now = "2026-12-28T00:00:00Z"
    private val memory get() = MemoryStore.getInstance(app)
    private val group by lazy { JSONArray(asset("history.json").toString(Charsets.UTF_8)) }
    private val link by lazy {
        MemorySource("src-${UUID.randomUUID()}", memoryId, MemorySource.KIND_CHAT_MESSAGE,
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

    private fun seedMemory() {
        memory.insertMemory(MemoryRecord(memoryId, "global", "Synthetic memory", null, "[]", 0,
            emptyList(), emptyList(), emptyList(), emptyList(), null, "[]", now, null,
            "active", null, emptyList(), emptyList(), emptyList()))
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
        val text = "a".repeat(132_000)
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
            .putString("chat_outlines", "[1]").putString("chat_outline_tags", "test").commit())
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
        val expectedSettings = mapOf("experimental_mode" to true, "chat_outlines" to "[1]", "chat_outline_tags" to "test")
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

    private fun backup(name: String, expected: RecoveryBackupReceipt.Source): File {
        val file = File(root, "$name.sgbak")
        val written = PortableRecoveryWriter.createPackage(app, file, null, null, "readiness")
        check(written is PortableRecoveryWriter.Result.Ok) { written.toString() }
        assertEquals(ids.size, written.chatCount)
        val source = checkNotNull(written.chatSource)
        assertEquals(expected, source)
        // Stand in for the Save As destination after reopening the final copy.
        val dir = File(root, name).apply { check(mkdirs()) }
        try {
            val checked = unpack(file, dir)
            val length = checked.artifacts.single { it.type == PortablePackage.TYPE_CHATS_JSON }.stagedFile.length()
            assertTrue(length > 64L * 1024 * 1024)
            StorageRehearsal.report("$name decoded=$length package=${file.length()}")
            val time = System.currentTimeMillis()
            check(RecoveryBackupReceipt.record(app, source, time))
            assertEquals(RecoveryBackupReceipt.Receipt(expected, time), RecoveryBackupReceipt.latest(app))
        } finally { dir.deleteRecursively() }
        return file
    }

    private fun unpack(file: File, dir: File): PortablePackage.ValidateResult.Ok {
        val decoded = PortablePackage.decodeWithSecret(file, ByteArray(0), dir)
        check(decoded is PortablePackage.DecodeResult.Ok) { decoded.toString() }
        val result = PortablePackage.validateAndExtract(decoded.innerZip, dir)
        check(result is PortablePackage.ValidateResult.Ok) { result.toString() }
        val valid = PortableRecoverySemanticValidator.validate(app, result.artifacts,
            result.declaredCategories, result.explicitlyEmptyCategories, result.categoryRecordCounts)
        check(valid is PortableRecoverySemanticValidator.Result.Valid) { valid.toString() }
        return result
    }

    private fun interruptedCapture(before: File) {
        val receipt = checkNotNull(RecoveryBackupReceipt.latest(app))
        val partial = File(root, "partial.sgbak")
        before.copyTo(partial)
        RandomAccessFile(partial, "rw").use { it.setLength(it.length() / 2) }
        val result = ChatDatabaseRestore.restore(app, partial, replace)
        assertFalse(result.ok)
        assertFalse(DirectDatabaseRestoreCoordinator.hasPending(app))
        var interrupted = false
        val sink = object : java.io.Writer() {
            var left = 1024
            override fun write(cbuf: CharArray, off: Int, len: Int) {
                left -= len
                if (left < 0) {
                    interrupted = true
                    throw java.io.IOException("interrupted destination")
                }
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        val capture = runCatching {
            ChatSources.authoritative(app) { ChatsArtifactWriter.write(app, it.source, sink) }
        }
        check(interrupted && capture.getOrNull() !is ChatsArtifactWriter.Result.Ok)
        assertEquals(receipt, RecoveryBackupReceipt.latest(app))
    }

    private val replace = ChatDatabaseRestore.Choices(PortableRestoreMode.REPLACE)
    private fun restoreDatabase(file: File) {
        val result = ChatDatabaseRestore.restore(app, file, replace)
        check(result.ok) { result.toString() }
        compare(database = true)
    }

    // Manifest 3 predates the settings category. Use the production checksums,
    // limits and sizes and reproduce its inventory with just one chat.
    private fun preSettings(artifact: PortablePackage.Artifact, zip: File) {
        val current = File(root, "inventory.zip")
        val declarations = PortableRestoreCategory.entries.map { category ->
            if (category == PortableRestoreCategory.CHATS)
                PortablePackage.CategoryDeclaration(category, PortablePackage.CategoryRepresentation.ARTIFACTS,
                    setOf(artifact.entryName), 1L)
            else PortablePackage.CategoryDeclaration(category, PortablePackage.CategoryRepresentation.EMPTY,
                emptySet(), 0L)
        }
        PortablePackage.buildInnerZip(listOf(artifact), now, current, categoryDeclarations = declarations)
        ZipFile(current).use { input ->
            val manifest = input.getInputStream(input.getEntry(PortablePackage.MANIFEST_ENTRY))
                .bufferedReader().use { JSONObject(it.readText()) }
            val categories = manifest.getJSONArray("categories")
            val keep = JSONArray()
            repeat(categories.length()) {
                val item = categories.getJSONObject(it)
                if (item.getString("category") != PortableRestoreCategory.SETTINGS.key) keep.put(item)
            }
            manifest.put("manifest_version", 3).put("categories", keep)
            ZipOutputStream(zip.outputStream()).use { output ->
                output.putNextEntry(ZipEntry(artifact.entryName))
                artifact.file.inputStream().use { it.copyTo(output) }
                output.putNextEntry(ZipEntry(PortablePackage.MANIFEST_ENTRY))
                output.write(manifest.toString().toByteArray())
            }
        }
    }

    private fun olderPackages() {
        for ((index, format) in listOf(ChatLogicalSerializer.FORMAT_V1, ChatLogicalSerializer.FORMAT_V2,
            ChatLogicalSerializer.FORMAT_V3).withIndex()) {
            val id = UUID.randomUUID().toString()
            val payload = JSONObject().put("message", "Older $index 🌙").put("isBot", false)
            val entry = JSONObject().put("name", "Earlier").put("chat_id", id).put("list_id", id)
                .put("messages", JSONArray().put(payload)).put("settings", JSONArray())
            if (index == 2) entry.put("history_saved", true)
            val json = File(root, "older.json").apply {
                writeText(JSONObject().put("format", format).put("complete", true).put("folders", JSONArray())
                    .put("chats", JSONArray().put(entry)).toString())
            }
            val zip = File(root, "older.zip")
            val old = File(root, "older.sgbak")
            val artifact = PortablePackage.Artifact("chats.json", PortablePackage.TYPE_CHATS_JSON, json, null, null, index + 1)
            if (index == 2) preSettings(artifact, zip)
            else PortablePackage.buildInnerZip(listOf(artifact), now, zip,
                restoreCategories = if (index == 0) null else setOf(PortableRestoreCategory.CHATS))
            PortablePackage.envelope(zip, old, now, "earlier", null, null)
            val restored = ChatDatabaseRestore.restore(app, old, replace)
            check(restored.ok) { "$format $restored" }
            ChatSources.withInstalled(app) {
                assertEquals(listOf(id), it.listChats().map { chat -> chat.chatId })
                assertEquals(payload.toString(), it.messageAt(id, 0)?.payloadJson)
            }
        }
    }

    private fun restorePreferences(file: File) {
        check(ChatStorageAuthority.setForTest(app, ChatStorageAuthority.Authority.LEGACY))
        // Distinguish replacement from a no-op, including the separate memory participant.
        check(SecurePrefs.get(app, "chat_${ids[1]}").edit().putString("chat", "[]").commit())
        check(SecurePrefs.get(app, "settings.${ids.first()}").edit().putString("chat_outlines", "changed").commit())
        assertEquals(1, memory.writableDatabase.delete("memory_sources", "memory_id = ?", arrayOf(memoryId)))
        val work = File(root, "unified").apply { check(mkdirs()) }
        val checked = unpack(file, work)
        val request = UnifiedPortableRestore.Request(
            listOf(PortableRestoreCategory.CHATS, PortableRestoreCategory.MEMORIES).map {
                PortableRestoreSelectionPlan.Selection(it, PortableRestoreMode.REPLACE)
            }, explicitlyEmptyCategories = checked.explicitlyEmptyCategories,
            declaredRecordCounts = checked.categoryRecordCounts)
        val plan = UnifiedPortableRestore.build(app, checked.artifacts, request, work)
        check(plan is UnifiedPortableRestore.BuildResult.Ready) { plan.toString() }
        check(plan.categoryFailures.isEmpty()) { plan.categoryFailures.toString() }
        check(UnifiedPortableRestore.sourceGenerationsMatch(app, plan, work))
        val outcome = UnifiedPortableRestore.execute(File(work, "journal"), plan)
        check(outcome == SelectedCategoryRestoreTransaction.Result.Success) {
            "$outcome ${plan.chatParticipant?.failureDetail()}"
        }
        compare(database = false)
    }

    @Test fun migrationAndBothRestoreTargetsPreserveOriginals() {
        app = StorageRehearsal.fresh()
        root = File(app.cacheDir, "readiness").apply { check(mkdirs()) }
        legacy = LegacyRecoveryChecks(app, root)
        try {
            StorageRehearsal.measure("seed") { seed() }
            fun originals() = (ids.map { "chat_$it" } + "chat_list").associateWith {
                SecurePrefs.encryptedFile(app, it).takeIf(File::isFile)?.let(PdfAttachmentPortableBackup::sha256)
            }
            val unsaved = "chat_${ids.last()}"
            val seeded = originals()
            assertEquals(setOf(unsaved), seeded.filterValues { it == null }.keys)
            val before = StorageRehearsal.measure("legacy_backup") {
                backup("legacy", RecoveryBackupReceipt.Source(RecoveryBackupReceipt.STORAGE_LEGACY))
            }
            // The legacy capture reader opens SecurePrefs.get for a missing file.
            // AndroidX provisions its keysets. Verify zero application values and
            // pin those bytes too before the migration is allowed to start.
            val initial = originals()
            for ((name, hash) in seeded) {
                if (name != unsaved) assertEquals(name, hash, initial.getValue(name))
            }
            if (initial.getValue(unsaved) != null) {
                check(checkNotNull(legacy.publishedValues(unsaved)).isEmpty())
            }
            val migration = StorageRehearsal.measure("migration") { ChatMigration(app).run() }
            assertEquals(ids.size, migration.copied)
            assertEquals(0, migration.unreadable)
            ChatStorageAuthority.forgetCachedForTest()
            assertEquals(ChatStorageAuthority.Authority.DATABASE, ChatStorageAuthority.current(app))
            StorageRehearsal.measure("migration_compare") { compare(database = true, migrated = true) }
            StorageRehearsal.measure("interruption") { interruptedCapture(before) }
            val source = ChatSources.withInstalled(app) {
                RecoveryBackupReceipt.Source(RecoveryBackupReceipt.STORAGE_DATABASE,
                    checkNotNull(it.storeId()), it.generation())
            }
            val after = StorageRehearsal.measure("database_backup") { backup("database", source) }
            assertEquals(initial, originals())
            StorageRehearsal.measure("older_packages") { olderPackages() }
            StorageRehearsal.measure("pre_migration_restore") { restoreDatabase(before) }

            // Only the disposable database and its generated assets are reset.
            // Retain the original encrypted histories and check their bytes again.
            ChatSources.invalidateInstalled()
            check(app.deleteDatabase(ChatStore.DATABASE_NAME))
            check(DatabaseKeys.clearExisting(app, DatabaseKeys.KEY_CHATS))
            check(SecurePrefs.get(app, "settings.${ids.first()}").edit().clear().commit())
            assets().forEach { (file, _) -> check(file.delete()) }
            check(!app.getDatabasePath(ChatStore.DATABASE_NAME).exists())
            StorageRehearsal.measure("clean_database_restore") { restoreDatabase(after) }
            assertEquals(initial, originals())
            StorageRehearsal.measure("existing_preferences_restore") { restorePreferences(after) }
        } finally {
            ChatSources.invalidateInstalled()
            ChatStorageAuthority.clearForTest(app)
            root.deleteRecursively()
        }
    }
}
