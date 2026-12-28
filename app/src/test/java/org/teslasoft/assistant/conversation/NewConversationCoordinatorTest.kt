package org.teslasoft.assistant.conversation

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NewConversationCoordinatorTest {
    private val source = source("conversation/NewConversationCoordinator.kt")
    private val dialog = source("ui/fragments/dialogs/AddChatDialogFragment.kt")

    @Test
    fun coordinatorOwnsStableProvisionalUuidAndDoesNotSaveAListRow() {
        assertTrue(source.contains("UUID.randomUUID().toString()"))
        assertTrue(source.contains("ConversationMode.PENDING_KEY, true"))
        assertTrue(source.contains("HistoryStorage.initialize(app, chatId)"))
        val initialize = source("preferences/chatstore/HistoryStorage.kt")
            .substringAfter("fun initialize(").substringBefore("fun resumeBlank(")
        assertTrue(initialize.contains("putString(\"chat\", \"[]\").commit()"))
        assertTrue(initialize.contains("ChatStore.StoredChat(id, PENDING,"))
        assertTrue(initialize.contains("check(store.getChat(id) == null)"))
        assertFalse(source.contains("Hash.hash(request.name)"))
        assertFalse(source.contains("addChat("))
    }

    @Test
    fun legacyAddChatUsesTheSharedCoordinator() {
        assertTrue(dialog.contains("NewConversationCoordinator(requireActivity()).createPendingConversation"))
        assertFalse(dialog.contains("chatPreferences?.addChat"))
    }

    @Test
    fun launcherSessionCanBeRestoredWithoutCreatingAnotherBlankConversation() {
        assertTrue(source.contains("fun createOrRestoreStartupPendingConversation()"))
        assertTrue(source.contains("return PendingConversationState(id, name, readMode(id))"))
        assertTrue(source.contains("clearStartupSession(state.id)"))
        assertTrue(source.contains("clearStartupSession(chatId)"))
    }

    @Test
    fun firstSaveRecoveryDoesNotDependOnReflectivePrivateDtoFields() {
        assertTrue(source.contains("JsonParser.parseString(raw).asJsonObject"))
        assertFalse(source.contains("Gson().fromJson(raw, PendingJournalEntry::class.java)"))
    }

    private fun source(relative: String): String {
        val path = "src/main/java/org/teslasoft/assistant/$relative"
        return listOf(File(path), File("app/$path"))
            .firstOrNull { it.isFile }?.readText() ?: error("Missing $relative")
    }
}
