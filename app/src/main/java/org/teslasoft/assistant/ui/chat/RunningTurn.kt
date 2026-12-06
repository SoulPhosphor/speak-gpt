package org.teslasoft.assistant.ui.chat

/**
 * Whether a chat screen reattaching to a running conversation should show
 * the progress indicator for a turn still in progress.
 *
 * A reply's "sent to the provider" mark stays on after the reply ends (it
 * describes that reply, not the screen), so it only counts while that
 * reply has not ended; otherwise a stopped or finished reply would leave
 * the indicator spinning with nothing on its way.
 */
object RunningTurn {
    fun isRunning(
        preparingRequest: Boolean,
        requestActive: Boolean,
        replyDispatched: Boolean,
        replyEnded: Boolean,
        toolTurnWaiting: Boolean,
        replyJobActive: Boolean
    ): Boolean = preparingRequest || requestActive || (replyDispatched && !replyEnded) ||
        toolTurnWaiting || replyJobActive
}
