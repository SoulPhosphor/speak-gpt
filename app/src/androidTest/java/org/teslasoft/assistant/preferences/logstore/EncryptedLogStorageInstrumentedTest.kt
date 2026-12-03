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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    private fun store(key: LogStoreKey) = EncryptedLogStore(dir, DiagnosticLogs.Entries, key::get)

    @Test fun theKeyIsKeptForTheNextProcessAndADamagedKeyFileIsNeverReplaced() {
        val keyFile = File(dir, "key")
        val first = LogStoreKey(app, keyFile).get()
        assertNotNull(first)
        assertArrayEquals("a new process reads the same key", first!!.encoded, LogStoreKey(app, keyFile).get()!!.encoded)

        val writer = store(LogStoreKey(app, keyFile))
        val line = Logger.splitEntries("[2026-12-03 4:15 PM] [Test] [INFO] kept\n").single()
        assertTrue(writer.append("crash", line, wide))
        assertEquals(line, store(LogStoreKey(app, keyFile)).read("crash", wide))

        val damaged = keyFile.readBytes().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        keyFile.writeBytes(damaged)
        val unreadable = store(LogStoreKey(app, keyFile))
        assertNull(unreadable.read("crash", wide))
        assertFalse(unreadable.append("crash", line, wide))
        assertArrayEquals("the damaged key file is left as it was", damaged, keyFile.readBytes())
    }

    @Test fun logsInTheOldEncryptedFileAreMovedWithTheirExactTextAndThenRemovedFromIt() {
        val errors = "[2026-12-03 4:15 PM] [Chat] [ERROR] failed\n  at a trace line\n[2026-12-03 4:16 PM] [Chat] [INFO] retried\n"
        val voice = "[2026-12-03 4:17 PM] [VoiceDebug] [INFO] turn=1\n"
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "crash", errors))
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "event", voice))
        assertTrue(EncryptedPreferences.setEncryptedPreferenceCommit(app, oldFile, "last_exit_ts", "123"))
        val target = store(LogStoreKey(app, File(dir, "key")))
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
