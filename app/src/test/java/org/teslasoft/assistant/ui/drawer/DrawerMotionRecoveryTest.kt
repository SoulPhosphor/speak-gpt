package org.teslasoft.assistant.ui.drawer

import androidx.drawerlayout.widget.DrawerLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DrawerMotionRecoveryTest {
    @Test
    fun aNormalFinishedMotionNeedsNoRepair() {
        val recovery = DrawerMotionRecovery()
        recovery.requested(DrawerMotionRecovery.Target.OPEN)
        recovery.stateChanged(DrawerLayout.STATE_SETTLING)
        recovery.stateChanged(DrawerLayout.STATE_IDLE)

        assertNull(recovery.recoveryTarget(0, 1_000, visible = true))
    }

    @Test
    fun aRequestThatStartedNoMotionDoesNotAffectTheNextGesture() {
        val recovery = DrawerMotionRecovery()
        recovery.requested(DrawerMotionRecovery.Target.OPEN)
        recovery.requestDispatched()
        recovery.stateChanged(DrawerLayout.STATE_DRAGGING)

        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(-600, 1_000, visible = true)
        )
    }

    @Test
    fun anInterruptedButtonMotionFinishesAtItsRequestedEndpoint() {
        val recovery = DrawerMotionRecovery()
        recovery.requested(DrawerMotionRecovery.Target.OPEN)
        recovery.stateChanged(DrawerLayout.STATE_SETTLING)
        recovery.requestDispatched()
        assertEquals(
            DrawerMotionRecovery.Target.OPEN,
            recovery.recoveryTarget(-900, 1_000, visible = true)
        )

        recovery.requested(DrawerMotionRecovery.Target.CLOSED)
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(0, 1_000, visible = true)
        )
    }

    @Test
    fun anInterruptedGestureFinishesAtTheNearestEndpoint() {
        val recovery = DrawerMotionRecovery()
        recovery.stateChanged(DrawerLayout.STATE_DRAGGING)

        assertEquals(
            DrawerMotionRecovery.Target.OPEN,
            recovery.recoveryTarget(-400, 1_000, visible = true)
        )
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(-600, 1_000, visible = true)
        )
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(0, 0, visible = false)
        )
    }
}
