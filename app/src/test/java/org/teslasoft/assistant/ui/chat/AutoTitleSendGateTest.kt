package org.teslasoft.assistant.ui.chat

import kotlinx.coroutines.Job
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AutoTitleSendGateTest {
    @Test fun cancelledTitleRequestDoesNotCancelCompletedReplyOwner() = runBlocking {
        val gate = AutoTitleSendGate()
        val owner = checkNotNull(coroutineContext[Job])
        val started = CompletableDeferred<Unit>()
        gate.begin(owner)
        val title = async {
            gate.runRequest {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        var nextSent = false
        assertTrue(gate.deferSend { nextSent = true })
        assertNull(title.await())
        assertTrue(owner.isActive)
        assertFalse(nextSent)
        gate.finish(owner)?.invoke()
        assertTrue(nextSent)
    }

    @Test fun ordinarySendIsNotDeferred() {
        val gate = AutoTitleSendGate()
        assertFalse(gate.deferSend { error("Unexpected send") })
    }

    @Test fun nextSendCancelsOnlyTitleRequestAndRunsOnceAfterReplySettles() {
        val gate = AutoTitleSendGate()
        val reply = Job()
        val title = Job(reply)
        var sent = 0
        gate.begin(reply)
        assertTrue(gate.attachRequest(title))
        assertTrue(gate.deferSend { error("Superseded send") })
        assertTrue(gate.deferSend { sent++ })
        assertTrue(title.isCancelled)
        assertTrue(reply.isActive)
        assertEquals(0, sent)
        assertNull(gate.finish(Job()))
        gate.detachRequest(title)
        gate.finish(reply)?.invoke()
        assertEquals(1, sent)
        assertNull(gate.finish(reply))
        assertFalse(gate.deferSend { error("Gate was not released") })
        reply.complete()
    }

    @Test fun sendDuringLocalRenameWaitsAndPreventsAnotherTitleRequest() {
        val gate = AutoTitleSendGate()
        val reply = Job()
        val title = Job(reply)
        gate.begin(reply)
        assertTrue(gate.attachRequest(title))
        title.complete()
        gate.detachRequest(title)
        var sent = false
        assertTrue(gate.deferSend { sent = true })
        assertFalse(title.isCancelled)
        assertFalse(gate.attachRequest(Job()))
        assertFalse(sent)
        gate.finish(reply)?.invoke()
        assertTrue(sent)
        reply.complete()
    }

    @Test fun retirementReleasesGateBeforeOldReplyFinishesAndCannotStealNewOwner() {
        val gate = AutoTitleSendGate()
        val retired = Job()
        val oldRequest = Job(retired)
        gate.begin(retired)
        assertTrue(gate.attachRequest(oldRequest))
        assertTrue(gate.deferSend { error("Retired send must not run") })
        gate.retire(retired)
        assertFalse(gate.deferSend { error("New send must not be queued on retired owner") })
        assertTrue(oldRequest.isCancelled)

        val fresh = Job()
        val freshRequest = Job(fresh)
        gate.begin(fresh)
        assertTrue(gate.attachRequest(freshRequest))
        gate.detachRequest(oldRequest)
        assertNull(gate.finish(retired))
        gate.retire(retired)
        var sent = false
        assertTrue(gate.deferSend { sent = true })
        assertTrue(freshRequest.isCancelled)
        gate.finish(fresh)?.invoke()
        assertTrue(sent)
        retired.cancel()
        fresh.complete()
    }

    @Test fun cancelledOwnerCannotCaptureAnotherSendBeforeFinalization() {
        val gate = AutoTitleSendGate()
        val owner = Job()
        gate.begin(owner)
        owner.cancel()
        assertFalse(gate.deferSend { error("Cancelled owner cannot accept send") })
        assertNull(gate.finish(owner))
    }

    @Test fun completedTitleWithoutQueuedSendLeavesNothingToReplay() {
        val gate = AutoTitleSendGate()
        val reply = Job()
        gate.begin(reply)
        assertNull(gate.finish(reply))
        assertFalse(gate.sendQueued)
        assertFalse(gate.deferSend {})
        reply.complete()
    }
}
