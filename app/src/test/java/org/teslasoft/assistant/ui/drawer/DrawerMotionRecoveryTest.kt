package org.teslasoft.assistant.ui.drawer

import androidx.drawerlayout.widget.DrawerLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawerMotionRecoveryTest {
    @Test
    fun onlyASettlingAnimationReceivesATimeout() {
        val recovery = DrawerMotionRecovery()

        assertFalse(recovery.stateChanged(DrawerLayout.STATE_DRAGGING))
        assertTrue(recovery.stateChanged(DrawerLayout.STATE_SETTLING))
        assertFalse(recovery.stateChanged(DrawerLayout.STATE_IDLE))
    }

    @Test
    fun aNormalFinishedMotionNeedsNoRepair() {
        val recovery = DrawerMotionRecovery()
        recovery.requested(DrawerMotionRecovery.Target.OPEN)
        recovery.stateChanged(DrawerLayout.STATE_SETTLING)
        recovery.stateChanged(DrawerLayout.STATE_IDLE)

        assertNull(recovery.recoveryTarget(visible = true))
    }

    @Test
    fun aRequestThatStartedNoMotionDoesNotAffectTheNextGesture() {
        val recovery = DrawerMotionRecovery()
        recovery.requested(DrawerMotionRecovery.Target.OPEN)
        recovery.requestDispatched()
        recovery.stateChanged(DrawerLayout.STATE_DRAGGING)
        recovery.slid(0.4f)

        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(visible = true)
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
            recovery.recoveryTarget(visible = true)
        )

        recovery.requested(DrawerMotionRecovery.Target.CLOSED)
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(visible = true)
        )
    }

    @Test
    fun aCommandCanRedirectMotionThatWasAlreadySettling() {
        val recovery = DrawerMotionRecovery()
        recovery.stateChanged(DrawerLayout.STATE_SETTLING)
        recovery.slid(0.8f)
        recovery.requested(DrawerMotionRecovery.Target.CLOSED)
        recovery.requestDispatched()

        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(visible = true)
        )
    }

    @Test
    fun anInterruptedGestureFinishesAtTheNearestEndpoint() {
        val recovery = DrawerMotionRecovery()
        recovery.stateChanged(DrawerLayout.STATE_DRAGGING)

        recovery.slid(0.6f)
        assertEquals(
            DrawerMotionRecovery.Target.OPEN,
            recovery.recoveryTarget(visible = true)
        )
        recovery.slid(0.4f)
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(visible = true)
        )
        assertEquals(
            DrawerMotionRecovery.Target.CLOSED,
            recovery.recoveryTarget(visible = false)
        )
    }
}
