package org.teslasoft.assistant.preferences.backup.portable

import android.app.Application
import android.content.Context
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.SystemPromptsPreferences
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupExporter
import org.teslasoft.assistant.preferences.memory.MemoryStore

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class PortableBackupMutationTokensTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun tokens() = requireNotNull(PortableBackupMutationTokens.read(context))
    private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    @Test fun runtimeFilesAndAndroidWriteCopiesDoNotAffectCapture() {
        val before = tokens()
        val dir = File(context.dataDir, "shared_prefs").apply { mkdirs() }
        for (name in listOf("logs", "chat_list_details_pending", "enc.chat_search_journal",
            "enc.hands_free_recovery", "summarizer_runs", "future_runtime_journal")) {
            File(dir, "$name.xml").writeText("<map>changed</map>")
            File(dir, "$name.xml.bak").writeText("<map>previous</map>")
        }
        // Disk-flush/encryption changes aren't logical settings changes either.
        File(dir, "settings.xml.bak").writeText("<map>write copy</map>")
        assertEquals(before, tokens())
    }

    @Test fun mixedStoresWatchPortableValuesAndIgnoreBookkeepingAndCredentials() {
        val before = tokens()
        prefs("storage_health").edit().putLong("backup.auto_last_attempt", 123L)
            .putString("health.memory.notice", "checked").commit()
        prefs("settings").edit().putString("api_key", "new credential")
            .putString("pending_example", "runtime").commit()
        assertEquals(before, tokens())
        prefs("storage_health").edit().putString("backup.auto_frequency", "weekly").commit()
        assertNotEquals(before["app_settings"], tokens()["app_settings"])
        val next = tokens()
        prefs("settings").edit().putBoolean("pinned_chats_as_folder", true).commit()
        assertNotEquals(next["app_settings"], tokens()["app_settings"])
        val again = tokens()
        SecurePrefs.get(context, "settings.").edit().putString("tts_voice", "narrator").commit()
        assertNotEquals(again["app_settings"], tokens()["app_settings"])
    }

    @Test fun promptLibraryChangesAreWatchedButUnknownFieldsAreNot() {
        val before = tokens()
        prefs("system_prompts").edit().putString("runtime_status", "updated").commit()
        assertEquals(before, tokens())
        // Use the same owner as the UI and exporter. Robolectric can keep
        // its singleton alive while replacing the test application's context.
        val prompts = SystemPromptsPreferences.getSystemPromptsPreferences(context)
        val id = prompts.add("Narrator", "Tell the story")
        assertEquals("Tell the story", prompts.getById(id)?.body)
        assertTrue(CompanionBackupExporter.capturePreferences(context).systemPrompts.any { it.id == id })
        assertNotEquals(before["companion_preferences"], tokens()["companion_preferences"])
    }

    @Test fun chatsAreGuardedAtTheirOwnCaptureBoundaryRatherThanTheWholeRun() {
        val before = tokens()
        SecurePrefs.get(context, "chat_active").edit().putString("chat", "[]").commit()
        SecurePrefs.get(context, "settings.active").edit().putString("chat_outlines", "outline").commit()
        assertEquals(before, tokens())
        val settings = requireNotNull(PortableBackupPreferenceTokens.chatSettings(context, listOf("active")))
        SecurePrefs.get(context, "settings.active").edit().putString("api_key", "changed").commit()
        assertEquals(settings, PortableBackupPreferenceTokens.chatSettings(context, listOf("active")))
        SecurePrefs.get(context, "settings.active").edit().putString("chat_outline_tags", "wolf").commit()
        assertNotEquals(settings, PortableBackupPreferenceTokens.chatSettings(context, listOf("active")))
    }

    @Test fun readingADatabaseIsNotAChangeButWritingItIs() {
        val db = context.getDatabasePath(MemoryStore.DATABASE_NAME)
        db.parentFile!!.mkdirs()
        db.writeText("pages")
        File(db.path + "-wal").writeText("frames")
        File(db.path + "-shm").writeText("read marks 1")
        val before = tokens()
        File(db.path + "-shm").writeText("read marks 2")
        assertEquals(before, tokens())
        File(db.path + "-wal").writeText("frames and one more")
        val afterWal = tokens()
        assertNotEquals(before["memory_database"], afterWal["memory_database"])
        db.writeText("pages changed")
        assertNotEquals(afterWal["memory_database"], tokens()["memory_database"])
        val afterPages = tokens()
        File(db.path + "-journal").writeText("rollback journal")
        assertNotEquals(afterPages["memory_database"], tokens()["memory_database"])
    }

    @Test fun fingerprintsIgnoreObjectOrderButKeepArrayOrderAndTypes() {
        fun digest(value: String) = PortableBackupPreferenceTokens.digestJson(value)
        assertEquals(digest("""{"a":1,"b":2}"""), digest("""{"b":2,"a":1}"""))
        assertNotEquals(digest("[1,2]"), digest("[2,1]"))
        assertNotEquals(digest("1"), digest("\"1\""))
    }

    @Test fun reorderingAStringSetDoesNotChangeTheExportedChatSettings() {
        val settings = SecurePrefs.get(context, "settings.active")
        settings.edit().putStringSet("labels", linkedSetOf("wolf", "writing")).commit()
        val before = PortableBackupPreferenceTokens.chatSettings(context, listOf("active"))
        settings.edit().putStringSet("labels", linkedSetOf("writing", "wolf")).commit()
        assertEquals(before, PortableBackupPreferenceTokens.chatSettings(context, listOf("active")))
        settings.edit().putStringSet("labels", linkedSetOf("writing", "new label")).commit()
        assertNotEquals(before, PortableBackupPreferenceTokens.chatSettings(context, listOf("active")))
    }
}
