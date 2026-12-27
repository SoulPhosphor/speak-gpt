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
import org.teslasoft.assistant.preferences.backup.portable.*
import org.teslasoft.assistant.preferences.backup.portable.SelectedCategoryRestoreTransaction as Transaction

/** Runs only inside the disposable large-backup instrumentation fixture. */
internal class LegacyRecoveryChecks(private val context: Context, private val root: File) {
    private val directory = File(context.dataDir, "shared_prefs")
    private val master = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()

    // Read the published bytes under a unique Android cache name. The production
    // process restarts after publication and cannot use pre-swap preference handles.
    private fun published(name: String, key: String): String? {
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
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM).getString(key, null)
        } finally { context.deleteSharedPreferences(temporary) }
    }

    private fun originals() = checkNotNull(directory.listFiles())
        .filter { ChatRestorePlanner.isChatStorageFileName(it.name) }
        .associate { it.name to PdfAttachmentPortableBackup.sha256(it) }

    private fun fingerprint(value: String?) = value?.let {
        MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).toList()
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
        val runtime = Runtime.getRuntime()
        val running = AtomicBoolean(true)
        var peak = 0L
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
            running.set(false)
            sampler.join()
            android.util.Log.i("LegacyRecoveryChecks", "decoded=" + source.length() +
                " peakJava=" + peak + " maxJava=" + runtime.maxMemory())
        }
    }
}
