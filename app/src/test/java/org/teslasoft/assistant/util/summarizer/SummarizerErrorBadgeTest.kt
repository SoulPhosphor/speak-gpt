package org.teslasoft.assistant.util.summarizer

import org.junit.Assert.assertEquals
import org.junit.Test
import org.teslasoft.assistant.util.summarizer.SummarizerErrorBadge.State

class SummarizerErrorBadgeTest {
    @Test fun successfulCompactionHidesTheBadgeEvenWithUnseenHistoricalErrors() {
        assertEquals(State.HIDDEN, SummarizerErrorBadge.state(false, 1, "", true))
        assertEquals(State.HIDDEN, SummarizerErrorBadge.state(false, 5, "", false))
    }

    @Test fun anotherCompactionFailureShowsTheAlertAgain() {
        assertEquals(State.ALERT, SummarizerErrorBadge.state(false, 2, "UNEXPECTED", true))
        assertEquals(State.NEUTRAL, SummarizerErrorBadge.state(false, 2, "UNEXPECTED", false))
    }

    @Test fun anEmptyLogHasNoBadgeRegardlessOfEpisode() {
        for (automatic in listOf(false, true)) {
            assertEquals(State.HIDDEN, SummarizerErrorBadge.state(automatic, 0, "UNEXPECTED", true))
        }
    }

    @Test fun automaticSummarizerKeepsItsExistingHistoricalErrorReminder() {
        assertEquals(State.ALERT, SummarizerErrorBadge.state(true, 1, "", true))
        assertEquals(State.NEUTRAL, SummarizerErrorBadge.state(true, 1, "", false))
    }
}
