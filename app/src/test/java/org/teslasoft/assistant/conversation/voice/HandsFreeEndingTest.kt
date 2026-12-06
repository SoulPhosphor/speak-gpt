package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class HandsFreeEndingTest {

    @Test
    fun eachStopNamesThePartOfTheConversationItEnded() {
        assertEquals(
            "Hands-free conversation ended through stop button pressed during reply.",
            HandsFreeEnding.logLine(HandsFreeEnding.stopPressedDuring(HandsFreePhase.GENERATING))
        )
        assertEquals(
            "Hands-free conversation ended through stop button pressed during transcription.",
            HandsFreeEnding.logLine(HandsFreeEnding.stopPressedDuring(HandsFreePhase.TRANSCRIBING))
        )
        assertEquals(
            "Hands-free conversation ended through stop button pressed during listening.",
            HandsFreeEnding.logLine(HandsFreeEnding.stopPressedDuring(HandsFreePhase.LISTENING))
        )
        assertEquals(
            "Hands-free conversation ended through stop button pressed during readback.",
            HandsFreeEnding.logLine(HandsFreeEnding.stopPressedDuring(HandsFreePhase.READING))
        )
    }

    @Test
    fun theHangUpNotificationIsNamedInLowerCase() {
        assertEquals(
            "Hands-free conversation ended through hang up notification.",
            HandsFreeEnding.logLine(HandsFreeEnding.HANG_UP_NOTIFICATION)
        )
    }
}
