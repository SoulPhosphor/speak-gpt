package org.teslasoft.assistant.ui.chat.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSearchNavigationTest {
    private val matches = listOf(
        ChatSearchMatch(1, "a", 0),
        ChatSearchMatch(1, "a", 1),
        ChatSearchMatch(4, "b", 0),
        ChatSearchMatch(9, "c", 0)
    )

    @Test fun aNewSearchStartsAtTheOldestMatch() {
        val results = ChatSearchResults.startingAtOldest(matches)
        assertEquals(matches.first(), results.current)
        assertEquals(ChatSearchStatus.Counting(1, 4), ChatSearchStatus.of("garden", results))
    }

    @Test fun previousFromTheOldestGoesToTheNewestAndNextFromTheNewestGoesToTheOldest() {
        val oldest = ChatSearchResults.startingAtOldest(matches)
        val newest = oldest.previous()
        assertEquals(matches.last(), newest.current)
        assertEquals(ChatSearchStatus.Counting(4, 4), ChatSearchStatus.of("garden", newest))
        assertEquals(matches.first(), newest.next().current)
    }

    @Test fun nextMovesDownAndPreviousMovesUpOneMatchAtATime() {
        val oldest = ChatSearchResults.startingAtOldest(matches)
        assertEquals(matches[1], oldest.next().current)
        assertEquals(matches[2], oldest.next().next().current)
        assertEquals(matches[1], oldest.next().next().previous().current)
    }

    @Test fun oneMatchStaysOnItselfAndTheArrowsStillWork() {
        val one = ChatSearchResults.startingAtOldest(matches.take(1))
        assertEquals(matches.first(), one.next().current)
        assertEquals(matches.first(), one.previous().current)
        assertTrue(ChatSearchStatus.of("garden", one).arrowsEnabled)
    }

    @Test fun nothingTypedShowsNoCountAndNoMatchesDimsTheArrows() {
        assertEquals(ChatSearchStatus.Idle, ChatSearchStatus.of("", ChatSearchResults.EMPTY))
        assertEquals(ChatSearchStatus.Idle, ChatSearchStatus.of("  ", ChatSearchResults.EMPTY))
        assertFalse(ChatSearchStatus.Idle.arrowsEnabled)
        val none = ChatSearchResults.startingAtOldest(emptyList())
        assertEquals(ChatSearchStatus.NoMatches, ChatSearchStatus.of("zzz", none))
        assertFalse(ChatSearchStatus.NoMatches.arrowsEnabled)
        assertNull(none.next().current)
        assertNull(none.previous().current)
    }

    @Test fun aChatChangeKeepsTheCounterOnTheSameMatchEvenWhenRowsMove() {
        val atB = ChatSearchResults.startingAtOldest(matches).next().next()
        // A message was added above; every row moved down by one.
        val moved = matches.map { it.copy(position = it.position + 1) } + ChatSearchMatch(12, "d", 0)
        val kept = atB.reconciledWith(moved)
        assertEquals("b", kept.current?.messageId)
        assertEquals(ChatSearchStatus.Counting(3, 5), ChatSearchStatus.of("garden", kept))
    }

    @Test fun whenTheMatchIsGoneTheCounterMovesToTheNextOneBelowOrTheLast() {
        val atB = ChatSearchResults.startingAtOldest(matches).next().next()
        val withoutB = matches.filterNot { it.messageId == "b" }
        assertEquals("c", atB.reconciledWith(withoutB).current?.messageId)
        val atC = ChatSearchResults.startingAtOldest(matches).previous()
        val withoutC = matches.filterNot { it.messageId == "c" }
        assertEquals("b", atC.reconciledWith(withoutC).current?.messageId)
        assertNull(atC.reconciledWith(emptyList()).current)
    }

    @Test fun aSearchWithNoMatchesThatGainsOneStartsAtTheOldest() {
        val none = ChatSearchResults.startingAtOldest(emptyList())
        assertEquals(matches.first(), none.reconciledWith(matches).current)
    }
}
