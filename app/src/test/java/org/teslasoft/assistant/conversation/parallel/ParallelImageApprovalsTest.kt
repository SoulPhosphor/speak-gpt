package org.teslasoft.assistant.conversation.parallel

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.usage.ProviderUsageAttempt

class ParallelImageApprovalsTest {
    private fun group(): ResponseGroup {
        val part = ParallelChatSnapshot.text("user", "input")
        return ParallelInput.freeze(java.util.UUID.randomUUID().toString(), java.util.UUID.randomUUID().toString(), "full_history", emptyList(), listOf(part),
            (0 until 3).map { index -> ParallelSlotInput(ResponseModelAssignment("model-$index", "Model $index",
                "endpoint-$index", "https://fixture.invalid/", "chat_completions", emptyMap(), emptyMap(), emptyMap(), emptyMap()), listOf(part)) }, 0, 100)
    }

    private fun request(group: ResponseGroup, index: Int): ParallelRequest {
        val slot = group.slots[index]
        val version = slot.versions.single()
        val attempt = version.attempts.single()
        return ParallelRequest(ResponseGroupTarget("chat", group.assistantMessageId, group.groupId), slot.slotId,
            version.versionId, attempt.requestId, slot.assignment, emptyList(), emptyMap(),
            ProviderUsageAttempt(slot.assignment.modelId, "Not Reported", slot.assignment.endpoint, attempt.requestId))
    }

    @Test fun everyRequestCanWaitAndTheLeftmostModelComesFirstRegardlessOfArrivalOrder() = runBlocking {
        withTimeout(5_000) {
            val group = group()
            val changed = ArrayList<ResponseGroupTarget>()
            val approvals = ParallelImageApprovals { changed += it }
            val last = async(start = CoroutineStart.UNDISPATCHED) { approvals.request(request(group, 2), "last prompt") }
            val first = async(start = CoroutineStart.UNDISPATCHED) { approvals.request(request(group, 0), "first prompt") }
            val items = approvals.forGroup(group)
            assertEquals(listOf(group.slots[0].slotId, group.slots[2].slotId), items.map { it.request.slotId })
            assertEquals(listOf("first prompt", "last prompt"), items.map { it.prompt })
            assertFalse(first.isCompleted)
            assertFalse(last.isCompleted)
            assertTrue(approvals.decide(items[0], false))
            assertFalse(first.await())
            assertEquals(listOf(items[1]), approvals.snapshot())
            assertFalse(approvals.decide(items[0], true))
            assertTrue(approvals.decide(items[1], true))
            assertTrue(last.await())
            assertTrue(approvals.snapshot().isEmpty())
            assertTrue(changed.all { it.groupId == group.groupId })
        }
    }

    @Test fun stoppingARequestRemovesItsHighlightAndRejectsALateApprovalWithoutAnsweringItsSibling() = runBlocking {
        val group = group()
        val approvals = ParallelImageApprovals { }
        val stopped = async(start = CoroutineStart.UNDISPATCHED) { approvals.request(request(group, 0), "stop me") }
        val sibling = async(start = CoroutineStart.UNDISPATCHED) { approvals.request(request(group, 1), "keep me") }
        val item = approvals.forGroup(group)[0]
        stopped.cancelAndJoin()
        assertFalse(approvals.decide(item, true))
        val left = approvals.snapshot().single()
        assertEquals(group.slots[1].slotId, left.request.slotId)
        assertFalse(sibling.isCompleted)
        approvals.decide(left, false)
        assertFalse(sibling.await())
    }
}
