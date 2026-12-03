package org.teslasoft.assistant.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.MessageBookmarks

class ChatBookmarkListTest {
    private fun message(text: String, number: Int? = null, title: String? = null, notes: String? = null) =
        hashMapOf<String, Any>("message" to text).apply {
            if (number != null || title != null) put(MessageBookmarks.KEY, true)
            number?.let { put(MessageBookmarks.KEY_NUMBER, it) }
            title?.let { put(MessageBookmarks.KEY_TITLE, it) }
            notes?.let { put(MessageBookmarks.KEY_NOTES, it) }
        }

    @Test fun bookmarksAreListedInChatOrderWhateverTheirNumbers() {
        val messages = arrayListOf(message("a", 3), message("b"), message("c", 1), message("d", 2))
        val entries = ChatBookmarkList.entries(messages)
        assertEquals(listOf("a", "c", "d"), entries.map { it.message["message"] })
        assertEquals(listOf(3, 1, 2), entries.map { it.number })
    }

    @Test fun anEditIsAChangeOnlyWhenTheTitleOrNotesDiffer() {
        val entry = ChatBookmarkList.entries(arrayListOf(message("a", 1, "Trip", "Notes"))).single()
        assertFalse(ChatBookmarkList.Edit(entry, " Trip ", "Notes").changed)
        assertTrue(ChatBookmarkList.Edit(entry, "Trip", "Notes!").changed)
        assertTrue(ChatBookmarkList.Edit(entry, "", "Notes").changed)
    }

    @Test fun savingWritesEditsAndNumbersAnOldBookmarkByTheTitleItWasShownWith() {
        val old = hashMapOf<String, Any>("message" to "old", MessageBookmarks.KEY to true)
        val messages = arrayListOf(old, message("b", 4, "Kept"))
        val entries = ChatBookmarkList.entries(messages)
        ChatBookmarkList.apply(messages, entries.map { ChatBookmarkList.Edit(it, it.title, it.notes) })
        assertEquals(1, MessageBookmarks.number(old))
        val edited = ChatBookmarkList.Edit(entries[1], "", "New notes")
        ChatBookmarkList.apply(messages, listOf(edited))
        // A cleared title falls back to the bookmark's own number.
        assertEquals("", MessageBookmarks.title(messages[1]))
        assertEquals(4, MessageBookmarks.number(messages[1]))
        assertEquals("New notes", MessageBookmarks.notes(messages[1]))
    }

    @Test fun aBookmarkRemovedOrDeletedWhileThePageWasOpenIsNotWritten() {
        val removed = message("a", 1, "One")
        val deleted = message("b", 2, "Two")
        val messages = arrayListOf(removed, deleted)
        val edits = ChatBookmarkList.entries(messages).map { ChatBookmarkList.Edit(it, "Changed", "") }
        MessageBookmarks.set(removed, false)
        messages.remove(deleted)
        assertTrue(ChatBookmarkList.apply(messages, edits).isEmpty())
        assertFalse(MessageBookmarks.isBookmarked(removed))
        assertEquals("Two", MessageBookmarks.title(deleted))
    }

    @Test fun aFailedSavePutsEveryRecordBackExactly() {
        val messages = arrayListOf(message("a", 1, "One", "First"), message("b"))
        val before = messages.map { HashMap(it) }
        val applied = ChatBookmarkList.apply(messages,
            ChatBookmarkList.entries(messages).map { ChatBookmarkList.Edit(it, "", "Other") })
        ChatBookmarkList.rollBack(applied)
        assertEquals(before, messages)
    }
}
