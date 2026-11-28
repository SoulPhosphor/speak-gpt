package org.teslasoft.assistant.preferences.backup.portable

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.Logger
import java.io.File

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = Application::class, sdk = [36])
class PortableBackupMutationTokensTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefsDir = File(context.dataDir, "shared_prefs").apply { mkdirs() }

    private fun tokens() = assertNotNullAndGet(PortableBackupMutationTokens.read(context))

    private fun assertNotNullAndGet(value: Map<String, String>?): Map<String, String> {
        assertNotNull(value)
        return value!!
    }

    @Test fun aDiagnosticLogWrittenDuringACaptureIsNotAChangeToTheBackedUpData() {
        File(prefsDir, "settings.xml").writeText("<map><string name=\"a\">1</string></map>")
        val before = tokens()
        // A log line, the minute memory sample, or Android's copy kept while writing it.
        File(prefsDir, "${Logger.LOG_PREFERENCES_FILE}.xml").writeText("<map>log line</map>")
        File(prefsDir, "${Logger.LOG_PREFERENCES_FILE}.xml.bak").writeText("<map>older</map>")
        assertEquals(before, tokens())
    }

    @Test fun anyOtherPreferencesChangeIsStillDetected() {
        File(prefsDir, "settings.xml").writeText("<map><string name=\"a\">1</string></map>")
        val before = tokens()
        File(prefsDir, "settings.xml").writeText("<map><string name=\"a\">2</string></map>")
        assertNotEquals(before["shared_preferences"], tokens()["shared_preferences"])
        val again = tokens()
        File(prefsDir, "chat_1.xml").writeText("<map/>")
        assertNotEquals(again["shared_preferences"], tokens()["shared_preferences"])
    }

    @Test fun readingADatabaseIsNotAChangeButWritingItIs() {
        val db = context.getDatabasePath(org.teslasoft.assistant.preferences.memory.MemoryStore.DATABASE_NAME)
        db.parentFile!!.mkdirs()
        db.writeText("pages")
        File(db.path + "-wal").writeText("frames")
        File(db.path + "-shm").writeText("read marks 1")
        val before = tokens()
        // A reader updates SQLite's shared-memory index; nothing is written.
        File(db.path + "-shm").writeText("read marks 2")
        assertEquals(before, tokens())
        // A committed write lands in the log, or (after a checkpoint) the file.
        File(db.path + "-wal").writeText("frames and one more")
        val afterWal = tokens()
        assertNotEquals(before["memory_database"], afterWal["memory_database"])
        db.writeText("pages changed")
        assertNotEquals(afterWal["memory_database"], tokens()["memory_database"])
        File(db.path + "-journal").writeText("rollback journal")
        assertNotEquals(afterWal["memory_database"], tokens()["memory_database"])
    }

    @Test fun onlyTheLogFileAndItsWriteCopyAreSkipped() {
        assertTrue(PortableBackupMutationTokens.isDiagnosticLogFile("logs.xml"))
        assertTrue(PortableBackupMutationTokens.isDiagnosticLogFile("logs.xml.bak"))
        assertFalse(PortableBackupMutationTokens.isDiagnosticLogFile("logs_other.xml"))
        assertFalse(PortableBackupMutationTokens.isDiagnosticLogFile("settings.xml"))
        assertFalse(PortableBackupMutationTokens.isDiagnosticLogFile("nested/logs.xml"))
    }
}
