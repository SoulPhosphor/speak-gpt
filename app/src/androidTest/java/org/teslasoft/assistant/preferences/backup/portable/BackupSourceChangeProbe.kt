package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import java.io.File
import java.security.MessageDigest

/**
 * Test-only: describes which backup sources, and which files under the app's
 * preferences and databases, changed while [block] ran, so a backup refused
 * with SOURCE_CHANGED_DURING_CAPTURE names what changed in the test failure.
 */
object BackupSourceChangeProbe {

    fun <T> around(context: Context, block: () -> T): Pair<T, String> {
        val app = context.applicationContext
        val tokensBefore = PortableBackupMutationTokens.read(app)
        val filesBefore = files(app)
        val result = block()
        val tokensAfter = PortableBackupMutationTokens.read(app)
        val filesAfter = files(app)
        val changedTokens = (tokensBefore.orEmpty().keys + tokensAfter.orEmpty().keys)
            .filter { tokensBefore?.get(it) != tokensAfter?.get(it) }
        val changedFiles = (filesBefore.keys + filesAfter.keys).sorted()
            .filter { filesBefore[it] != filesAfter[it] }
            .map { "$it (${filesBefore[it] ?: "absent"} -> ${filesAfter[it] ?: "absent"})" }
        return result to "changed sources: $changedTokens; changed files: $changedFiles"
    }

    private fun files(app: Context): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        for (dir in listOf("shared_prefs", "databases")) {
            File(app.dataDir, dir).walkTopDown().filter(File::isFile).forEach { file ->
                out["$dir/${file.relativeTo(File(app.dataDir, dir)).invariantSeparatorsPath}"] = describe(file)
            }
        }
        return out
    }

    private fun describe(file: File): String = try {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        "${file.length()}B " + digest.digest().take(4).joinToString("") { "%02x".format(it) }
    } catch (e: Exception) {
        "unreadable ${e.javaClass.simpleName}"
    }
}
