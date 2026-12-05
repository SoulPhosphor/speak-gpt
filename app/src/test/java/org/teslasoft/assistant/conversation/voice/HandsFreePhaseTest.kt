package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import org.teslasoft.assistant.R

class HandsFreePhaseTest {
    @Test fun eachPhaseHasItsOwnTitle() {
        assertEquals(R.string.hands_free_state_listening, HandsFreeNotificationText.titleRes(HandsFreePhase.LISTENING))
        assertEquals(R.string.hands_free_state_transcribing, HandsFreeNotificationText.titleRes(HandsFreePhase.TRANSCRIBING))
        assertEquals(R.string.hands_free_state_generating, HandsFreeNotificationText.titleRes(HandsFreePhase.GENERATING))
        assertEquals(R.string.hands_free_state_reading, HandsFreeNotificationText.titleRes(HandsFreePhase.READING))
    }

    @Test fun theMemoryNoticeSitsUnderTheStateAboveTheChatOnlyWhileMemoryFunctionsAreLimited() {
        val limited = HandsFreeNotificationText.lines("Trip plans", memoryLimited = true, limitedNotice = "Memory Functions Limited Due to Low Memory")
        org.junit.Assert.assertEquals(listOf("Memory Functions Limited Due to Low Memory", "Trip plans"), limited.lines)
        org.junit.Assert.assertEquals(0, limited.notice)
        val normal = HandsFreeNotificationText.lines("Trip plans", memoryLimited = false, limitedNotice = "Memory Functions Limited Due to Low Memory")
        org.junit.Assert.assertEquals(listOf("Trip plans"), normal.lines)
        org.junit.Assert.assertEquals(-1, normal.notice)
    }
}
