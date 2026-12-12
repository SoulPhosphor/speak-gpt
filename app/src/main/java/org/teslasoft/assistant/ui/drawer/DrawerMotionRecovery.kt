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

    fun requested(target: Target) {
        requested = target
        awaitingMotion = true
    }

    /** DrawerLayout reports a new moving state synchronously when a request starts. */
    fun requestDispatched() {
        if (awaitingMotion) requested = null
        awaitingMotion = false
    }

    fun stateChanged(state: Int) {
        moving = state != DrawerLayout.STATE_IDLE
        if (moving) {
            awaitingMotion = false
        } else {
            requested = null
            awaitingMotion = false
        }
    }

    /**
     * The requested endpoint wins for button-driven motion. A gesture has no
     * request, so finish toward the nearer endpoint from its visible position.
     */
    fun recoveryTarget(drawerLeft: Int, drawerWidth: Int, visible: Boolean): Target? {
        if (!moving) return null
        requested?.let { return it }
        if (!visible || drawerWidth <= 0) return Target.CLOSED
        return if (drawerLeft >= -(drawerWidth / 2)) Target.OPEN else Target.CLOSED
    }
}
