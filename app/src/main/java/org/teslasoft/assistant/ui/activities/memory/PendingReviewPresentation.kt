package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.ReviewDecision

/** Resource choices stay pure and JVM-testable. */
internal object PendingReviewPresentation {
    fun status(status: String): Int = when(status) {
        "active" -> R.string.pending_review_status_active
        "archived" -> R.string.pending_review_status_archived
        "superseded" -> R.string.pending_review_status_retired
        else -> error("Pending pairs use their specialized controls")
    }
    fun middle(status: String): Int = if (status == "active") R.string.pending_review_retire else R.string.pending_review_connect
    fun help(status: String, decision: ReviewDecision): Int = when(decision) {
        ReviewDecision.KEEP -> if(status == "active") R.string.pending_review_keep_active else R.string.pending_review_keep_inactive
        ReviewDecision.RETIRE -> R.string.pending_review_retire_help
        ReviewDecision.CONNECT -> R.string.pending_review_connect_help
        ReviewDecision.DELETE -> R.string.pending_review_delete_help
    }
}
