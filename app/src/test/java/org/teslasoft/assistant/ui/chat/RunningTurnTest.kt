package org.teslasoft.assistant.ui.chat

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunningTurnTest {

    private fun running(
        preparing: Boolean = false,
        active: Boolean = false,
        dispatched: Boolean = false,
        ended: Boolean = false,
        toolTurn: Boolean = false,
        job: Boolean = false
    ) = RunningTurn.isRunning(preparing, active, dispatched, ended, toolTurn, job)

    @Test
    fun aStoppedOrFinishedReplyNoLongerShowsTheIndicatorWhenTheChatIsReopened() {
        assertFalse(running(dispatched = true, ended = true))
    }

    @Test
    fun aReplyStillBeingReceivedShowsTheIndicator() {
        assertTrue(running(dispatched = true, ended = false))
    }

    @Test
    fun nothingSentAndNothingRunningShowsNoIndicator() {
        assertFalse(running())
    }

    @Test
    fun workStillGoingOnShowsTheIndicatorEvenAfterAnEarlierReplyEnded() {
        assertTrue(running(preparing = true, dispatched = true, ended = true))
        assertTrue(running(active = true, dispatched = true, ended = true))
        assertTrue(running(toolTurn = true, dispatched = true, ended = true))
        assertTrue(running(job = true, dispatched = true, ended = true))
    }
}
