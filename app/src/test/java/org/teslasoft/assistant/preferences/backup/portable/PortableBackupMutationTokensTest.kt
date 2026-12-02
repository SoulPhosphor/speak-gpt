package org.teslasoft.assistant.preferences.backup.portable

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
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

    @Test fun chatIndexBookkeepingUpdatedAfterASaveIsNotAChangeToTheBackedUpData() {
        File(prefsDir, "settings.xml").writeText("<map><string name=\"a\">1</string></map>")
        File(prefsDir, "enc.chat_list.xml").writeText("<map>list</map>")
        File(prefsDir, "chat_list_details_pending.xml").writeText("<map>pending chat 1</map>")
        File(prefsDir, "enc.chat_search_journal.xml").writeText("<map>dirty chat 1</map>")
        val before = tokens()
        // The indexes catch up in the background: queues drain, Android keeps a write copy.
        File(prefsDir, "chat_list_details_pending.xml").writeText("<map/>")
        File(prefsDir, "chat_list_details_pending.xml.bak").writeText("<map>pending chat 1</map>")
        File(prefsDir, "enc.chat_search_journal.xml").writeText("<map/>")
        File(prefsDir, "enc.chat_search_journal.xml.bak").writeText("<map>dirty chat 1</map>")
        assertEquals(before, tokens())
    }

    @Test fun realSettingsAndChatChangesStillInvalidateTheCapture() {
        File(prefsDir, "settings.xml").writeText("<map><string name=\"a\">1</string></map>")
        File(prefsDir, "enc.chat_list.xml").writeText("<map>list</map>")
        File(prefsDir, "enc.chat_abc.xml").writeText("<map>message 1</map>")
        File(prefsDir, "enc.settings.abc.xml").writeText("<map>chat settings 1</map>")
        File(prefsDir, "logit_bias_config.xml").writeText("<map/>")
        val edits = listOf(
            "settings.xml" to "<map><string name=\"a\">2</string></map>",
            "enc.chat_list.xml" to "<map>list renamed</map>",
            "enc.chat_abc.xml" to "<map>message 1 edited</map>",
            "enc.settings.abc.xml" to "<map>chat settings 2</map>",
            "logit_bias_config.xml" to "<map>bias</map>",
            "enc.chat_new.xml" to "<map>a new chat</map>"
        )
        for ((name, content) in edits) {
            val before = tokens()
            File(prefsDir, name).writeText(content)
            assertNotEquals(name, before["shared_preferences"], tokens()["shared_preferences"])
        }
    }

    @Test fun onlyTheLogsAndTheTwoIndexBookkeepingFilesAreSkipped() {
        assertEquals(
            setOf(
                "logs.xml", "logs.xml.bak",
                "chat_list_details_pending.xml", "chat_list_details_pending.xml.bak",
                "enc.chat_search_journal.xml", "enc.chat_search_journal.xml.bak"
            ),
            PortableBackupMutationTokens.notBackupContent(context)
        )
    }
}
