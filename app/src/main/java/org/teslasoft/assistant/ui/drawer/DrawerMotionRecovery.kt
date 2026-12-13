package org.teslasoft.assistant.ui.drawer

import androidx.drawerlayout.widget.DrawerLayout

/**
 * Remembers where an in-flight drawer motion was meant to finish. DrawerLayout
 * does not make its children interactive until it reaches IDLE; if drawing is
 * interrupted while it is settling, the fully visible panel can otherwise
 * keep intercepting taps indefinitely.
 */
internal class DrawerMotionRecovery {
    enum class Target { OPEN, CLOSED }

    private var requested: Target? = null
    private var awaitingMotion = false
    private var moving = false
    private var visibleFraction = 0f

    fun requested(target: Target) {
        requested = target
        // A reversed command can replace a settle without producing another
        // state callback because DrawerLayout was already moving.
        awaitingMotion = !moving
    }

    /** DrawerLayout reports a new moving state synchronously when a request starts. */
    fun requestDispatched() {
        if (awaitingMotion) requested = null
        awaitingMotion = false
    }

    /** Only an animation may time out; a user may hold a drag as long as they want. */
    fun stateChanged(state: Int): Boolean {
        moving = state != DrawerLayout.STATE_IDLE
        if (moving) {
            awaitingMotion = false
        } else {
            requested = null
            awaitingMotion = false
        }
        return state == DrawerLayout.STATE_SETTLING
    }

    fun slid(offset: Float) {
        visibleFraction = offset.coerceIn(0f, 1f)
    }

    /**
     * The requested endpoint wins for button-driven motion. A gesture has no
     * request, so finish toward the nearer endpoint from its visible position.
     */
    fun recoveryTarget(visible: Boolean): Target? {
        if (!moving) return null
        requested?.let { return it }
        if (!visible) return Target.CLOSED
        return if (visibleFraction >= 0.5f) Target.OPEN else Target.CLOSED
    }
}
