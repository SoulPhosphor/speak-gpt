package org.teslasoft.assistant.conversation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Transaction-order and idempotency contract for the encrypted first commit. */
class PendingConversationCommitTest {
    private val source: String = run {
        val path = "src/main/java/org/teslasoft/assistant/preferences/ChatPreferences.kt"
        listOf(File(path), File("app/$path")).firstOrNull { it.isFile }?.readText()
            ?: error("Missing ChatPreferences.kt")
    }

    @Test
    fun firstCommitJournalsThenWritesPayloadSettingsAndVisibleRow() {
        val body = source.substringAfter("fun commitPendingConversation(")
            .substringBefore("fun checkDuplicate(")
        val storage = java.io.File("src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatListStorage.kt")
        val list = (if (storage.isFile) storage else File("app", storage.path)).readText()
        assertOrdered(list, "changes[\"data\"] = Gson().toJson(it)", "editor.putString(key, value)", "return editor.commit()")
        assertOrdered(body, "journal.edit().putString(chatId, journalPayload).commit()",
            "HistoryStorage.save(context, chatId, messages", "SEARCH_REVISION_KEY to searchRevision",
            "pending = true", "if (!historyCommitted)", "putBoolean(PendingConversationState.PENDING_KEY, false)", "if (!settingsCommitted)",
            "HistoryStorage.publish(context, row, listResult.chats.size)", "if (!listCommitted)",
            "journal.edit().remove(chatId).commit()")
        assertOrdered(
            body,
            "pending_conversation_journal",
            "putString(\"chat\", Gson().toJson(messages))",
            "ChatSearchIndexManager.SEARCH_REVISION_KEY",
            "putBoolean(PendingConversationState.PENDING_KEY, false)",
            "if (!settingsCommitted)",
            "ChatListStorage.get(context).edit().rows(listResult.chats + listOf(row)).commit()",
            "if (!listCommitted)",
            "journal.edit().remove(chatId).commit()"
        )
    }

    @Test
    fun stableIdMakesRetryIdempotent() {
        val body = source.substringAfter("fun commitPendingConversation(")
            .substringBefore("fun checkDuplicate(")
        assertTrue(body.contains("firstOrNull { storedChatId(it) == chatId }"))
        assertTrue(body.contains("PendingConversationCommitResult.AlreadyCommitted"))
        assertTrue(body.contains("putBoolean(PendingConversationState.PENDING_KEY, true)"))
    }

    private fun assertOrdered(text: String, vararg markers: String) {
        var prior = -1
        markers.forEach { marker ->
            val next = text.indexOf(marker, prior + 1)
            assertTrue("Missing or out-of-order marker: $marker", next > prior)
            prior = next
        }
    }
}
