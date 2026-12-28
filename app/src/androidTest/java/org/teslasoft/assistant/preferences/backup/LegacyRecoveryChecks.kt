package org.teslasoft.assistant.preferences.backup

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatMigrationStage
import org.teslasoft.assistant.preferences.chatstore.StagedChatDatabase
import org.teslasoft.assistant.preferences.backup.portable.*
import org.teslasoft.assistant.preferences.backup.portable.SelectedCategoryRestoreTransaction as Transaction

/** Runs only inside the disposable large-backup instrumentation fixture. */
internal class LegacyRecoveryChecks(private val context: Context, private val root: File) {
    private val directory = File(context.dataDir, "shared_prefs")
    private val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()

    // Read the published bytes under a unique Android cache name. The production
    // process restarts after publication and cannot use pre-swap preference handles.
    internal fun published(name: String, key: String): String? = publishedValues(name)?.get(key) as String?

    internal fun publishedValues(name: String): Map<String, *>? {
        val source = SecurePrefs.encryptedFile(context, name)
        if (!source.exists()) return null
        val temporary = "proof_" + UUID.randomUUID()
        val isolated = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
                baseContext.getSharedPreferences(temporary, mode)
        }
        try {
            source.copyTo(File(directory, "$temporary.xml"))
            return EncryptedSharedPreferences.create(isolated, "enc.$name", master,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM).all
        } finally { context.deleteSharedPreferences(temporary) }
    }

    private fun originals() = checkNotNull(directory.listFiles())
        .filter { ChatRestorePlanner.isChatStorageFileName(it.name) }
        .associate { it.name to PdfAttachmentPortableBackup.sha256(it) }

    private fun fingerprint(value: String?) = value?.let {
        MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toList()
    }

    fun verifyAliases() {
        val original = org.teslasoft.assistant.util.Hash.hash("First")
        val first = JSONObject().put("message", "Opening").put("isBot", false).put("messageTime", 107L)
        val history = JSONArray().put(first)
        val row = JSONObject().put("chat_id", original).put("name", "First")
            .put("messages", history).put("settings", JSONArray())
        val source = File(root, "old.json")
        fun convert(): String {
            source.writeText(JSONObject().put("format", ChatLogicalSerializer.FORMAT_V1)
                .put("complete", true).put("chats", JSONArray().put(row).put(row)).toString())
            val inline = (ChatLogicalImportPlan.parse(source.readText()) as ChatLogicalImportPlan.Result.Ok).plan
            LegacyRestorePlans(context).use { stages ->
                val captured = stages.read(source)
                val converted = ChatLogicalImportPlan.convert(captured.chats, captured.duplicateRowsConsolidated)
                assertEquals(1, converted.duplicateRowsConsolidated)
                val chat = converted.chats.single()
                assertEquals(inline.chats.single().chatId, chat.chatId)
                assertEquals(history.toString(), chat.historyJson())
                assertEquals("Opening", JSONArray(chat.preview().messagesJson).getJSONObject(0).getString("message"))
                assertTrue(ConvertedChatRecoveryArchive.write(context, converted, File(root, "converted.zip")))
                return chat.chatId
            }
        }
        val id = convert()
        history.put(JSONObject().put("message", "Reply").put("isBot", true))
        row.put("name", "Renamed").put("list_id", original)
        assertEquals(id, convert())
    }

    fun verifyFormat(file: File, id: String, message: JSONObject) {
        val before = originals()
        val participant = ChatRestoreParticipant(context, file, PortableRestoreMode.REPLACE, emptyMap(), File(root, "work"))
        try {
            check(participant.validate()) { participant.failureDetail().orEmpty() }
            check(participant.stage()) { participant.failureDetail().orEmpty() }
            check(participant.apply()) { participant.failureDetail().orEmpty() }
            try {
                assertEquals(JSONArray().put(message).toString(), published("chat_$id", "chat"))
                assertEquals("sample", published("settings.$id", "model"))
            } finally { assertTrue(participant.rollback()) }
            assertEquals(before, originals())
        } finally { participant.cleanup() }
    }

    // Drop the fixture writer's cached ciphertext to exercise a cold restore.
    // Only the generated histories from this disposable test are detached.
    internal fun releaseFixtureHandles(ids: List<String>) {
        val names = ids.map { "chat_$it" }
        SecurePrefs.invalidateCache(names)
        for (name in names) {
            val xml = SecurePrefs.encryptedFile(context, name)
            if (!xml.isFile) continue
            val saved = File(directory, "fixture_" + UUID.randomUUID())
            check(xml.renameTo(saved))
            try { context.deleteSharedPreferences("enc.$name") }
            finally { check(saved.renameTo(xml)) }
        }
    }

    fun exercise(artifacts: List<PortablePackage.ValidatedArtifact>, ids: List<String>) {
        val source = artifacts.single { it.type == PortablePackage.TYPE_CHATS_JSON }.stagedFile
        val expected = ids.associateWith { fingerprint(published("chat_$it", "chat")) }
        val extra = UUID.randomUUID().toString()
        val list = SecurePrefs.get(context, "chat_list")
        val rows = JSONArray(checkNotNull(list.getString("data", null)))
        rows.put(JSONObject().put("id", extra).put("name", "Local only"))
        assertTrue(list.edit().putString("data", rows.toString()).putString("local_only", "rollback").commit())
        SecurePrefs.get(context, "chat_$extra")
        SecurePrefs.get(context, "settings.$extra")
        val before = originals()
        releaseFixtureHandles(ids)
        assertEquals(before, originals())
        val runtime = Runtime.getRuntime()
        runtime.gc()
        val migrationKey = ByteArray(32).also { java.security.SecureRandom().nextBytes(it) }
        val started = System.nanoTime()
        var sampled = 0L
        try {
            val outcome = ChatMigrationStage(context).prepare(migrationKey) { _, _ ->
                sampled = maxOf(sampled, runtime.totalMemory() - runtime.freeMemory())
            }
            assertEquals(ids.size + 1, outcome.copied)
            assertEquals(0, outcome.unreadable)
            val stage = StagedChatDatabase.resumeMigration(context, migrationKey)
            try {
                assertEquals(ids + extra, stage.store.listChats().map { it.chatId })
                for (id in ids) {
                    val original = published("chat_$id", "chat")
                    assertEquals(original != null, stage.store.getChat(id)!!.historySaved)
                    val history = JSONArray(original ?: "[]")
                    var index = 0
                    stage.store.forEachMessageRef(id) { message ->
                        assertEquals(history.getJSONObject(index++).toString(), message.payloadJson())
                        true
                    }
                    assertEquals(history.length(), index)
                }
            } finally { stage.close() }
            assertEquals(before, originals())
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(0,
                android.os.Bundle().apply {
                    putString("migration_metrics", "artifact=${source.length()} sampledJava=$sampled " +
                        "maxJava=${runtime.maxMemory()} elapsedMs=${(System.nanoTime() - started) / 1_000_000}")
                })
        } finally {
            assertTrue(StagedChatDatabase.discardLeftover(context, StagedChatDatabase.MIGRATION_NAME))
        }
        runtime.gc()
        val baseline = runtime.totalMemory() - runtime.freeMemory()
        val running = AtomicBoolean(true)
        var peak = 0L
        ChatRestoreManager.observeSwapFailure = { android.util.Log.e("LegacyRecoveryChecks", "Swap failed", it) }
        val sampler = thread {
            while (running.get()) {
                peak = maxOf(peak, runtime.totalMemory() - runtime.freeMemory())
                Thread.sleep(25)
            }
        }
        try {
            for (mode in listOf(PortableRestoreMode.REPLACE, PortableRestoreMode.MERGE)) {
                val work = File(root, mode.name).apply { mkdirs() }
                val journal = File(work, "journal")
                val request = UnifiedPortableRestore.Request(listOf(
                    PortableRestoreSelectionPlan.Selection(PortableRestoreCategory.CHATS, mode)))
                val built = UnifiedPortableRestore.build(context, artifacts, request, work)
                check(built is UnifiedPortableRestore.BuildResult.Ready) { built.javaClass.simpleName }
                val participant = checkNotNull(built.chatParticipant)
                assertTrue(UnifiedPortableRestore.sourceGenerationsMatch(context, built, work))
                val failure = runCatching {
                    Transaction.execute(journal, built.participants, Transaction.InterruptionPoint.AFTER_FIRST_APPLY)
                }
                check(failure.exceptionOrNull()?.javaClass?.simpleName == "SimulatedInterruption") {
                    failure.toString() + " " + participant.failureDetail()
                }
                try {
                    val restored = JSONArray(checkNotNull(published("chat_list", "data")))
                    val wanted = if (mode == PortableRestoreMode.REPLACE) ids else ids + extra
                    assertNull(published("chat_list", "local_only"))
                    assertFalse(originals().getValue("enc.chat_list.xml") == before.getValue("enc.chat_list.xml"))
                    assertEquals(wanted, (0 until restored.length()).map { restored.getJSONObject(it).getString("id") })
                    for ((id, hash) in expected) {
                        assertEquals(id, hash, fingerprint(published("chat_$id", "chat")))
                    }
                } finally {
                    val restart = ChatRestoreParticipant(context, source, mode, emptyMap(), File(work, "chats"))
                    val result = Transaction.recoverDetailed(journal, mapOf(restart.categoryKey to restart))
                    assertEquals(Transaction.RecoveryResult.Success, result)
                }
                assertEquals(before, originals())
                assertEquals("rollback", published("chat_list", "local_only"))
            }
        } finally {
            ChatRestoreManager.observeSwapFailure = null
            running.set(false)
            sampler.join()
            val metrics = "decoded=" + source.length() + " baselineJava=" + baseline + " peakJava=" + peak + " maxJava=" + runtime.maxMemory()
            android.util.Log.i("LegacyRecoveryChecks", metrics)
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().sendStatus(
                2, android.os.Bundle().apply { putString("legacy_recovery_metrics", metrics) }
            )
        }
    }
}
