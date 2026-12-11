package org.teslasoft.assistant.ui.activities.memory

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.ReviewDecision

class PendingReviewPresentationTest {
    @Test fun inactiveKeepNeverPromisesActivationAndItsMiddleActionIsConnect() {
        for(status in listOf("archived","superseded")) {
            assertEquals(R.string.pending_review_connect,PendingReviewPresentation.middle(status))
            assertEquals(R.string.pending_review_keep_inactive,PendingReviewPresentation.help(status,ReviewDecision.KEEP))
            assertEquals(R.string.pending_review_connect_help,PendingReviewPresentation.help(status,ReviewDecision.CONNECT))
        }
        assertEquals(R.string.pending_review_status_retired,PendingReviewPresentation.status("superseded"))
        assertEquals(R.string.pending_review_retire,PendingReviewPresentation.middle("active"))
        assertEquals(R.string.pending_review_keep_active,PendingReviewPresentation.help("active",ReviewDecision.KEEP))
        assertEquals(R.string.pending_review_retire_help,PendingReviewPresentation.help("active",ReviewDecision.RETIRE))
        assertEquals(R.string.pending_review_delete_help,PendingReviewPresentation.help("active",ReviewDecision.DELETE))
    }
    @Test(expected=IllegalStateException::class) fun pendingNeverGetsFiledMemoryActions() { PendingReviewPresentation.status("draft") }
}
