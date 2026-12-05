package org.teslasoft.assistant.ui.chat.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchTextTest {
    private fun found(text: String, query: String) =
        ChatSearchText.find(text, query).map { text.substring(it.start, it.end) }

    @Test fun capitalLettersDoNotMatterAndOnlyTheTypedLettersAreFound() {
        assertEquals(listOf("Gard", "gard"), found("Garden and garden", "gard"))
        assertEquals(ChatSearchText.Range(0, 4), ChatSearchText.find("Garden", "gARD").single())
    }

    @Test fun matchesDoNotOverlap() {
        assertEquals(2, ChatSearchText.find("aaaa", "aa").size)
        assertEquals(1, ChatSearchText.find("aaa", "aa").size)
    }

    @Test fun blankSearchesFindNothing() {
        assertTrue(ChatSearchText.find("a garden", "").isEmpty())
        assertTrue(ChatSearchText.find("a garden", "   ").isEmpty())
    }

    @Test fun spacesAreSearchedAsTyped() {
        assertEquals(listOf("the garden"), found("in the garden", "the garden"))
        assertTrue(ChatSearchText.find("the\ngarden", "the garden").isEmpty())
    }

    @Test fun charactersTheChatInsertsForDisplayAreSkippedAndRangesPointIntoTheShownText() {
        // The direction isolates around a paragraph and the code block Copy
        // placeholder are not part of what the message says.
        val shown = "⁦My gar⁩\n￼\nden grows⁩"
        val plain = "My gar\nden grows"
        assertEquals(ChatSearchText.find(plain, "grow").size, ChatSearchText.find(shown, "grow").size)
        val range = ChatSearchText.find("⁦garden⁩", "garden").single()
        assertEquals(ChatSearchText.Range(1, 7), range)
        val split = "gar⁦den"
        val across = ChatSearchText.find(split, "garden").single()
        assertEquals(0, across.start)
        assertEquals(split.length, across.end)
    }

    @Test fun theSameMessageFindsTheSameCountFromStorageOrFromItsRow() {
        val stored = "One garden.\nTwo gardens.\n```\ngarden()\n```"
        val row = "⁦One garden.⁩\n⁦Two gardens.⁩\n￼\ngarden()"
        assertEquals(3, ChatSearchText.find(stored, "garden").size)
        assertEquals(3, ChatSearchText.find(row, "garden").size)
    }
}
