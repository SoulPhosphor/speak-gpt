package org.teslasoft.assistant.preferences.logstore

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.EncryptedPreferences
import org.teslasoft.assistant.preferences.Logger

/** The log storage on a real device: its Keystore-protected key, moving the old logs, and the Logger on top. */
@RunWith(AndroidJUnit4::class)
class EncryptedLogStorageInstrumentedTest {

    private val app: Context = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
    private lateinit var dir: File
    private val oldFile = "logs_move_test_" + UUID.randomUUID().toString().take(8)
    private val wide = LogRetention(500, 30)

    @Before fun setUp() {
        dir = File(app.cacheDir, "log-store-test-" + UUID.randomUUID()).apply { mkdirs() }
    }

    @After fun tearDown() {
        dir.deleteRecursively()
        DiagnosticLogs.LOGS.forEach { EncryptedPreferences.removeEncryptedPreferenceCommit(app, oldFile, it) }
    }

    private val notes = ArrayList<String>()

    /** A store with its own two-copy key, as the app wires it. */
    private fun store(): EncryptedLogStore {
        lateinit var created: EncryptedLogStore
        val key = LogStoreKey(app, File(dir, "key"), File(dir, "log_key.bak"),
            logsExist = { created.hasLogFiles() }, quarantine = { created.quarantineAll("test") },
            report = { synchronized(notes) { notes += it } })
        created = EncryptedLogStore(dir, DiagnosticLogs.Entries, key::get)
        return created
    }

    private fun damage(file: File) {
        file.setWritable(true)
        file.writeBytes(file.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() })
    }

    private val line = Logger.splitEntries("[2026-12-03 4:15 PM] [Test] [INFO] kept\n").single()

    @Test fun theKeyIsKeptInTwoReadOnlyCopiesForTheNextProcess() {
        assertTrue(store().append("crash", line, wide))
        val primary = File(dir, "key"); val backup = File(dir, "log_key.bak")
        assertTrue(primary.exists() && backup.exists())
        assertFalse("written once, then read-only", primary.canWrite() || backup.canWrite())
        assertEquals("a new process reads the same key", line, store().read("crash", wide))
        assertTrue(notes.isEmpty())
    }

    @Test fun aDamagedOrMissingCopyIsRestoredFromTheOtherAndNoLogIsLost() {
        assertTrue(store().append("crash", line, wide))
        val primary = File(dir, "key"); val backup = File(dir, "log_key.bak")
        damage(primary)
        assertEquals("read through the backup's own Keystore key", line, store().read("crash", wide))
        assertTrue(primary.canRead() && !primary.canWrite())
        primary.delete()
        assertEquals("a missing primary is restored, never replaced by a new key", line, store().read("crash", wide))
        damage(backup)
        assertEquals(line, store().read("crash", wide))
        assertEquals(3, notes.size)
        assertTrue(notes.all { it.endsWith("it was restored from the other copy.") })
        assertFalse(File(dir, "quarantine").exists())
    }

    @Test fun onlyWhenBothCopiesAreLostAreTheLogsQuarantinedAndLoggingStartsAgain() {
        assertTrue(store().append("crash", line, wide))
        val oldBytes = File(dir, "crash.log").readBytes()
        damage(File(dir, "key")); damage(File(dir, "log_key.bak"))
        val reopened = store()
        assertTrue("logging works again with a new key", reopened.append("crash", line, wide))
        assertEquals(line, reopened.read("crash", wide))
        assertArrayEquals("the unreadable log is kept, unchanged", oldBytes,
            File(File(File(dir, "quarantine"), "test"), "crash.log").readBytes())
        assertTrue(notes.single().endsWith("a new key was made and unreadable logs were quarantined."))
    }

    @Test fun logsInTheOldEncryptedFileAreMovedWithTheirExactTextAndThenRemovedFromIt() {
        val errors = "[2026-12-03 4:15 PM] [Chat] [ERROR] failed\n  at a trace line\n[2026-12-03 4:16 PM] [Chat] [INFO] retried\n"
        val voice = "[2026-12-03 4:17 PM] [VoiceDebug] [INFO] turn=1\n"
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "crash", errors))
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "event", voice))
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "last_exit_ts", "123"))
        val target = store()
        val moved = LogMigration(target, DiagnosticLogs.Entries, File(dir, "moved"), DiagnosticLogs.LOGS,
            oldValues = { EncryptedPreferences.snapshotStrings(app, oldFile) },
            removeOld = { names -> names.all { EncryptedPreferences.removeEncryptedPreferenceCommit(app, oldFile, it) } }
        ).run()
        assertTrue(moved)
        assertEquals(errors, target.read("crash", wide))
        assertEquals(voice, target.read("event", wide))
        val left = EncryptedPreferences.snapshotStrings(app, oldFile)
        assertFalse(left.containsKey("crash"))
        assertFalse(left.containsKey("event"))
        assertEquals("values that are not logs stay", "123", left["last_exit_ts"])
    }

    @Test fun handsFreeEndBelongsOnlyToVoiceDebug() {
        val marker = "stop-" + UUID.randomUUID()
        org.teslasoft.assistant.util.ResourceDiagnostics.handsFreeEnded(app, marker)
        val deadline = android.os.SystemClock.elapsedRealtime() + 5000
        while (!Logger.getEventLog(app).contains(marker) && android.os.SystemClock.elapsedRealtime() < deadline) {
            Thread.sleep(50)
        }
        assertTrue(Logger.getEventLog(app).contains("hands-free ended: reason=$marker"))
        assertFalse(Logger.getSystemLog(app).contains(marker))
    }

    @Test fun theLoggerWritesReadsAndClearsThroughTheLogStore() {
        val marker = "log-store-check-" + UUID.randomUUID()
        Logger.log(app, "performance", "LogStoreTest", "info", marker)
        assertTrue(Logger.getPerformanceLog(app).contains(marker))
        assertTrue(DiagnosticLogs.fileOf(app, "performance").length() > 0)
        assertFalse("the old shared file no longer holds the log",
            EncryptedPreferences.snapshotStrings(app, Logger.LOG_PREFERENCES_FILE).containsKey("performance"))
        Logger.clearPerformanceLog(app)
        assertFalse(Logger.getPerformanceLog(app).contains(marker))

        val durable = "durable-check-" + UUID.randomUUID()
        assertTrue(Logger.logCrashDurable(app, "LogStoreTest", "info", durable))
        assertTrue(Logger.getCrashLog(app).contains(durable))
        assertTrue(Logger.exportSnapshot(app, setOf("crash")).getValue("crash")!!.contains(durable))
    }
}
