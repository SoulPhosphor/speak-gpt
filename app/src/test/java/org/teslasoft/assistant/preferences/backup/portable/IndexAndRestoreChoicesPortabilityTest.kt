package org.teslasoft.assistant.preferences.backup.portable

import android.app.Application
import android.content.Context
import java.nio.file.Files
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.teslasoft.assistant.conversation.index.ConversationIndexSetting

@RunWith(RobolectricTestRunner::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Config(manifest = Config.NONE, application = Application::class, sdk = [28])
class IndexAndRestoreChoicesPortabilityTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun indexPrefs() = context.getSharedPreferences("conversation_index", Context.MODE_PRIVATE)
    private fun restorePrefs() = context.getSharedPreferences("portable_restore_options", Context.MODE_PRIVATE)
    private fun capture() = AppSettingsPortableStore.capture(context).getOrThrow()

    @Before @After fun reset() {
        ConversationIndexSetting.overrideForTest = null
        ConversationIndexSetting.set(context, false)
    }

    @Test fun captureUsesTheSavedChoiceAndExcludesLocalIndexFailureFlags() {
        ConversationIndexSetting.set(context, true)
        ConversationIndexSetting.overrideForTest = false
        ChatRestorePreferences.setAlwaysUseNewer(context, false)
        ChatRestorePreferences.setKeepBoth(context, true)
        indexPrefs().edit().putBoolean("recovery_failed", true)
            .putString("model_problem", "CANNOT_LOAD").commit()
        val data = capture()
        assertEquals(true, data.indexConversations)
        assertEquals(ChatMergePlanner.Options(false, true), data.chatRestoreOptions)
        val encoded = AppSettingsPortableCodec.encode(data)
        assertFalse(encoded.contains("recovery_failed"))
        assertFalse(encoded.contains("CANNOT_LOAD"))
    }

    @Test fun applyAndRollbackRestoreBothChoicesAndRefreshTheCachedSwitch() {
        ConversationIndexSetting.set(context, false)
        ChatRestorePreferences.setAlwaysUseNewer(context, true)
        ChatRestorePreferences.setKeepBoth(context, false)
        val current = capture()
        val desired = current.copy(indexConversations = true,
            chatRestoreOptions = ChatMergePlanner.Options(false, true))
        indexPrefs().edit().putString("model_problem", "CANNOT_LOAD").commit()
        restorePrefs().edit().putString("unrelated_local_value", "kept").commit()
        val root = Files.createTempDirectory("index-settings-restore").toFile()
        try {
            val participant = AppSettingsRestoreParticipant(context, root,
                AppSettingsRestoreParticipant.PreparedPlan(current, desired))
            assertTrue(participant.validate())
            assertTrue(participant.stage())
            assertTrue(participant.apply())
            assertTrue(ConversationIndexSetting.isOn(context))
            assertTrue(indexPrefs().getBoolean("index_conversations", false))
            assertEquals(desired.chatRestoreOptions, ChatRestorePreferences.options(context))
            assertEquals("CANNOT_LOAD", indexPrefs().getString("model_problem", null))
            assertEquals("kept", restorePrefs().getString("unrelated_local_value", null))
            assertTrue(participant.rollback())
            assertFalse(ConversationIndexSetting.isOn(context))
            assertEquals(current.chatRestoreOptions, ChatRestorePreferences.options(context))
            assertEquals("CANNOT_LOAD", indexPrefs().getString("model_problem", null))
            participant.cleanup()
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun olderBackupLeavesTheExistingSwitchAndMergeChoicesAlone() {
        val oldJson = JSONObject(AppSettingsPortableCodec.encode(capture())).apply {
            remove("index_conversations")
            remove("chat_restore_options")
        }
        val old = (AppSettingsPortableCodec.parse(oldJson.toString()) as AppSettingsPortableCodec.Result.Ok).data
        ConversationIndexSetting.set(context, true)
        ChatRestorePreferences.setAlwaysUseNewer(context, false)
        ChatRestorePreferences.setKeepBoth(context, true)
        assertTrue(AppSettingsPortableStore.replace(context, old))
        assertTrue(ConversationIndexSetting.isOn(context))
        assertEquals(ChatMergePlanner.Options(false, true), ChatRestorePreferences.options(context))
    }

    @Test fun onlyUserChoicesInvalidateTheBackupFingerprint() {
        val before = PortableBackupMutationTokens.read(context)
        assertNotNull(before)
        indexPrefs().edit().putBoolean("recovery_failed", true).putBoolean("model_problem_noticed", true).commit()
        restorePrefs().edit().putString("local_bookkeeping", "changed").commit()
        assertEquals(before, PortableBackupMutationTokens.read(context))
        ConversationIndexSetting.set(context, true)
        val changedIndex = requireNotNull(PortableBackupMutationTokens.read(context))
        assertNotEquals(before, changedIndex)
        ChatRestorePreferences.setAlwaysUseNewer(context, false)
        val changedNewer = requireNotNull(PortableBackupMutationTokens.read(context))
        assertNotEquals(changedIndex, changedNewer)
        ChatRestorePreferences.setKeepBoth(context, true)
        assertNotEquals(changedNewer, PortableBackupMutationTokens.read(context))
    }

    @Test fun unreadableSwitchFailsCaptureInsteadOfUsingTheCachedDefault() {
        assertFalse(ConversationIndexSetting.isOn(context))
        indexPrefs().edit().putString("index_conversations", "unreadable type").commit()
        assertTrue(AppSettingsPortableStore.capture(context).isFailure)
    }
}
