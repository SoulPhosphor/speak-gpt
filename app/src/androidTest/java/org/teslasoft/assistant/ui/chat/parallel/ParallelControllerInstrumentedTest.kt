package org.teslasoft.assistant.ui.chat.parallel

import android.content.Context
import android.content.Intent
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.gson.Gson
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.conversation.parallel.*
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.conversation.setup.*
import org.teslasoft.assistant.preferences.*
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.*
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.ui.activities.TokenPricingDetailsActivity
import org.teslasoft.assistant.usage.*
import org.teslasoft.assistant.util.*
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** Production screen controller and turn preparation, guarded storage and fake owned transports. */
@RunWith(AndroidJUnit4::class)
class ParallelControllerInstrumentedTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private fun id() = UUID.randomUUID().toString()

    @Test fun pendingImageRequestsSurviveReopenAndRefuseASendWithoutChangingItsDraft() = fixture { activity, host ->
        val first = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    val index = request.assignment.modelId.substringAfterLast('-').toInt()
                    if (index == 1 || index == 3) {
                        val allow = ParallelReplyRuns.find(host.chatId)!!.imageApprovals.request(request, "image prompt $index")
                        out.text("image allowed=$allow")
                    } else out.text("whole answer")
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        eventually { ParallelReplyRuns.find(host.chatId)?.imageApprovals?.snapshot()?.size == 2 }
        withContext(Dispatchers.Main.immediate) { first.close() }
        val reopened = Host(host.chatId).apply { rawInput = "Keep this unsent prompt exactly." }
        val second = withContext(Dispatchers.Main.immediate) {
            reopened.messages.addAll(ChatPreferences.getChatPreferences()
                .getChatByIdResult(context, host.chatId, DamagedChatOperation.OPENING_A_CHAT).messages)
            ParallelChatController(activity, reopened) { _, _ -> error("Reuse the existing requests") }
                .also { assertTrue(it.attachRunning(HashSet()) { true }) }
        }
        try {
            val approvals = ParallelReplyRuns.find(host.chatId)!!.imageApprovals
            withContext(Dispatchers.Main.immediate) {
                assertEquals(2, second.pendingImageSlots(1).size)
                assertTrue(second.beforeSend { error("The pending request must block sending") })
                assertEquals("Keep this unsent prompt exactly.", reopened.rawInput)
                assertEquals(2, reopened.messages.size)
                assertEquals(reopened.group().slots[1].slotId, reopened.group().foregroundSlotId)
            }
            val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
            assertNotNull(device.wait(Until.findObject(By.text("Multiple Models Requested to Make an Image")), 5_000))
            device.wait(Until.findObject(By.res("android:id/button1")), 5_000)!!.click()
            assertTrue("Dismiss the reminder before tapping the model tab",
                device.wait(Until.gone(By.text("Multiple Models Requested to Make an Image")), 5_000))
            device.waitForIdle()
            withContext(Dispatchers.Main.immediate) {
                val group = reopened.group()
                second.browseModel(1, group.slots[1].slotId, group.slots[1].foregroundVersionId)
            }
            assertNotNull(device.wait(Until.findObject(By.text("image prompt 1")), 5_000))
            device.wait(Until.findObject(By.res("android:id/button2")), 5_000)!!.click()
            eventually { second.pendingImageSlots(1).size == 1 }
            assertEquals("Keep this unsent prompt exactly.", reopened.rawInput)
            val remaining = approvals.snapshot().single()
            assertEquals("fixture-3", remaining.request.assignment.modelId)
            approvals.decide(remaining, true)
            reopened.finished.await()
            assertEquals("Keep this unsent prompt exactly.", reopened.rawInput)
            assertTrue(second.pendingImageSlots(1).isEmpty())
            assertEquals("image allowed=false", reopened.group().slots[1].versions.single().fields["message"])
            assertEquals("image allowed=true", reopened.group().slots[3].versions.single().fields["message"])
            // Regenerate, then browse the previous version while its model waits for approval.
            val prior = reopened.group().slots[1]
            withContext(Dispatchers.Main.immediate) {
                reopened.finished = CompletableDeferred()
                assertTrue(second.regenerate(1))
            }
            eventually { approvals.snapshot().size == 1 }
            val waiting = approvals.snapshot().single()
            withContext(Dispatchers.Main.immediate) {
                second.browse(1, prior.slotId, prior.foregroundVersionId)
                assertEquals(prior.foregroundVersionId, reopened.group().slots[1].foregroundVersionId)
                assertEquals(setOf(prior.slotId), second.pendingImageSlots(1))
                second.browseModel(1, prior.slotId, prior.foregroundVersionId)
                assertEquals(waiting.request.versionId, reopened.group().slots[1].foregroundVersionId)
            }
            assertNotNull(device.wait(Until.findObject(By.text("image prompt 1")), 5_000))
            device.wait(Until.findObject(By.res("android:id/button2")), 5_000)!!.click()
            reopened.finished.await()
            assertTrue(second.pendingImageSlots(1).isEmpty())
            assertEquals("Keep this unsent prompt exactly.", reopened.rawInput)
        } finally { withContext(Dispatchers.Main.immediate) {
            ParallelReplyRuns.find(host.chatId)?.coordinator?.signalCancelAll()
            second.close()
        } }
    }

    @Test fun outOfOrderFailureStopBrowsingAndOneSlotRegenerationKeepTheirOwners() = fixture { activity, host ->
        val gates = List(4) { CompletableDeferred<Unit>() }
        val started = Channel<ParallelRequest>(Channel.UNLIMITED)
        val seen = CopyOnWriteArrayList<ParallelRequest>()
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> error("No binary fixture") }, { request -> ParallelTransport { r, out ->
                    val index = r.assignment.modelId.substringAfterLast('-').toInt()
                    val original = seen.none { it.slotId == r.slotId }
                    seen += r
                    val durable = host.stored()
                    assertTrue(durable.slots.flatMap { it.versions }.flatMap { it.attempts }.any { it.requestId == r.requestId })
                    r.usage.beginObservation()
                    try {
                        r.usage.noteTypedUsage(10 + index, 2, 12 + index)
                        out.text(if (original) "answer-$index" else "regenerated-$index")
                        out.reasoning("reasoning-$index")
                        started.send(r)
                        if (original) gates[index].await()
                        if (original && index == 1) throw ParallelTransportFailure("fixture_failure")
                    } finally { r.usage.finishObservation() }
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }
        }
        try {
            withContext(Dispatchers.Main.immediate) { assertTrue(controller.send("current message")) }
            repeat(4) { started.receive() }
            val initial = withContext(Dispatchers.Main.immediate) { host.group() }
            withContext(Dispatchers.Main.immediate) {
                controller.browse(1, initial.slots[3].slotId, initial.slots[3].foregroundVersionId)
                controller.stop(1, initial.slots[2].slotId)
            }
            for (index in listOf(3, 1, 0)) gates[index].complete(Unit)
            host.finished.await()
            val settled = withContext(Dispatchers.Main.immediate) { host.group() }
            assertEquals(listOf("done", "failed", "stopped", "done"), settled.slots.map { it.versions.single().fields["state"] })
            assertEquals("answer-0", host.storedRow()["message"])
            assertEquals("answer-3", ParallelResponseSelection.display(host.storedRow())["message"])
            assertEquals(4, ResponseGroupEdits.usage(settled).map { it.requestId }.distinct().size)
            assertEquals(1, host.preparations)
            assertEquals(1, host.contextCommits)
            assertEquals(1, host.titleTurns.size)
            assertEquals(settled.groupId, host.titleTurns.single())
            assertSame(host.committedUserRow, withContext(Dispatchers.Main.immediate) { host.messages.first() })
            withContext(Dispatchers.Main.immediate) {
                host.finished = CompletableDeferred()
                assertTrue(controller.regenerate(1))
            }
            val retry = started.receive()
            host.finished.await()
            val after = host.stored()
            assertEquals(5, seen.size)
            val original = seen.first { it.slotId == retry.slotId }
            assertNotEquals(original.requestId, retry.requestId)
            assertEquals(original.assignment, retry.assignment)
            assertEquals(original.prompt, retry.prompt)
            assertEquals(settled.slots.take(3), after.slots.take(3))
            assertEquals(2, after.slots[3].versions.size)
            assertEquals(5, ResponseGroupEdits.usage(after).size)
            assertSame(host.committedUserRow, withContext(Dispatchers.Main.immediate) { host.messages.first() })
            assertEquals(1, host.preparations)
            assertEquals(1, host.contextCommits)
            assertEquals(1, host.titleTurns.size)
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun closingTheScreenKeepsRequestsRunningAndSavesTheirFinishedRepliesWithoutResending() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        val release = CompletableDeferred<Unit>()
        val requests = CopyOnWriteArrayList<ParallelRequest>()
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    requests += request
                    out.text("retained partial ${request.assignment.modelId}")
                    started.send(Unit)
                    release.await()
                    out.text(" and the rest")
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        repeat(4) { started.receive() }
        val before = host.stored()
        withContext(Dispatchers.Main.immediate) {
            controller.browse(1, before.slots[3].slotId, before.slots[3].foregroundVersionId)
            controller.close()
        }
        // The replies arrive after the screen closed.
        release.complete(Unit)
        var saved = host.stored()
        while (ParallelResponseSelection.running(saved)) { delay(20); saved = host.stored() }
        assertEquals(4, requests.size)
        assertEquals(before.slots[3].slotId, saved.foregroundSlotId)
        assertEquals(before.slots.flatMap { it.versions }.flatMap { it.attempts }.map { it.requestId },
            saved.slots.flatMap { it.versions }.flatMap { it.attempts }.map { it.requestId })
        assertTrue(saved.slots.all { it.versions.single().fields["state"] == MessageCompletionState.DONE })
        saved.slots.forEach { slot ->
            assertEquals("retained partial ${slot.assignment.modelId} and the rest", slot.versions.single().fields["message"])
        }
        assertFalse(ResponseGroupRecovery.reconcile(host.storedRow()))
        eventually { ParallelReplyRuns.find(host.chatId) == null }
    }

    @Test fun aReopenedScreenShowsWhatWasSavedMeanwhileAndReceivesTheRestWithoutResending() = fixture { activity, host ->
        val started = Channel<ParallelRequest>(Channel.UNLIMITED)
        val gates = List(4) { CompletableDeferred<Unit>() }
        val requests = CopyOnWriteArrayList<ParallelRequest>()
        val first = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    requests += request
                    val index = request.assignment.modelId.substringAfterLast('-').toInt()
                    out.text("answer-$index")
                    started.send(request)
                    gates[index].await()
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        repeat(4) { started.receive() }
        withContext(Dispatchers.Main.immediate) { first.close() }
        // One reply finishes while no screen shows the chat.
        gates[0].complete(Unit)
        eventually { host.stored().slots[0].versions.single().fields["state"] == MessageCompletionState.DONE }

        // The chat is opened again: a new screen reads it and links itself.
        val reopened = Host(host.chatId)
        val running = HashSet<String>()
        val second = withContext(Dispatchers.Main.immediate) {
            reopened.messages.addAll(ChatPreferences.getChatPreferences()
                .getChatByIdResult(context, host.chatId, DamagedChatOperation.OPENING_A_CHAT).messages)
            ParallelChatController(activity, reopened) { _, _ -> error("The running requests are reused, never made again") }
                .also { assertTrue(it.attachRunning(running) { true }) }
        }
        try {
            val assistantId = withContext(Dispatchers.Main.immediate) { reopened.messages.last()["message_id"] as String }
            assertEquals(setOf(assistantId), running)
            withContext(Dispatchers.Main.immediate) {
                assertTrue(second.busy)
                assertEquals(MessageCompletionState.DONE, reopened.group().slots[0].versions.single().fields["state"])
            }
            gates.forEach { it.complete(Unit) }
            reopened.finished.await()
            withContext(Dispatchers.Main.immediate) {
                assertFalse(second.busy)
                assertTrue(reopened.group().slots.all { it.versions.single().fields["state"] == MessageCompletionState.DONE })
            }
            assertEquals(reopened.group().slots.map { it.versions.single().fields["message"] }, host.stored().slots.map { it.versions.single().fields["message"] })
            assertEquals(4, requests.size)
        } finally { withContext(Dispatchers.Main.immediate) { second.close() } }
    }

    @Test fun deletingTheChatWhileNoScreenShowsItStopsItsRequestsAndWritesNothingMore() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        val stopped = CompletableDeferred<Unit>()
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, out ->
                    out.text("partial")
                    started.send(Unit)
                    try { awaitCancellation() } finally { stopped.complete(Unit) }
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        repeat(4) { started.receive() }
        withContext(Dispatchers.Main.immediate) { controller.close() }
        val before = host.storedRow()
        ParallelReplyRuns.markChatsDeleted(setOf(host.chatId))
        stopped.await()
        assertNull(ParallelReplyRuns.find(host.chatId))
        delay(200)
        assertEquals(before, host.storedRow())
    }

    @Test fun deletingOnlyTheVisibleUserKeepsRegenerationAndTheNextTurnUsable() = fixture { activity, host ->
        val requests = CopyOnWriteArrayList<ParallelRequest>()
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    requests += request
                    out.text("owned answer")
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            host.finished.await()
            val original = host.stored()
            withContext(Dispatchers.Main.immediate) {
                // Message deletion of the user row only.
                val removed = listOf(host.messages[0])
                controller.abandonForDeletion()
                controller.keepDeletedGroups(removed)
                host.messages.removeAt(0)
                assertTrue(host.save())
                host.finished = CompletableDeferred()
                assertTrue(controller.regenerate(0))
            }
            host.finished.await()
            val regenerated = host.stored()
            assertEquals(original.userMessageId, regenerated.userMessageId)
            assertEquals(original.input, regenerated.input)
            assertEquals(5, requests.size)
            assertEquals(requests.first().prompt, requests.last().prompt)
            withContext(Dispatchers.Main.immediate) {
                host.finished = CompletableDeferred()
                host.rawInput = "next message"
                assertTrue(controller.send("next message"))
            }
            host.finished.await()
            assertEquals(9, requests.size)
            assertEquals(3, withContext(Dispatchers.Main.immediate) { host.messages.size })
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun ordinaryRegenerationCannotFallThroughAndTruncateLiveParallelRequests() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        var calls = 0
        val ordinary = hashMapOf<String, Any>("message_id" to id(), "isBot" to true, "message" to "ordinary reply", "state" to "done")
        withContext(Dispatchers.Main.immediate) {
            host.messages += hashMapOf<String, Any>("message_id" to id(), "isBot" to false, "message" to "earlier user")
            host.messages += ordinary
            assertTrue(host.save())
        }
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, out ->
                    synchronized(host) { calls++ }
                    out.text("live parallel")
                    started.send(Unit)
                    awaitCancellation()
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            repeat(4) { started.receive() }
            withContext(Dispatchers.Main.immediate) {
                assertTrue(controller.regenerate(1))
                assertEquals(4, host.messages.size)
                assertSame(ordinary, host.messages[1])
                assertTrue(ParallelResponseSelection.running(host.group()))
                controller.stop(3, null)
            }
            host.finished.await()
            assertEquals(4, calls)
            assertFalse(ParallelResponseSelection.running(host.stored()))
            withContext(Dispatchers.Main.immediate) { assertFalse(controller.regenerate(1)) }
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun stopAllSignalsEverySlotBeforeWaitingForTheFirstSlotsCleanup() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        val cancelled = List(4) { CompletableDeferred<Unit>() }
        val releaseFirst = CompletableDeferred<Unit>()
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    val index = request.assignment.modelId.substringAfterLast('-').toInt()
                    out.text("partial-$index")
                    started.send(Unit)
                    try { awaitCancellation() }
                    finally {
                        cancelled[index].complete(Unit)
                        if (index == 0) withContext(NonCancellable) { releaseFirst.await() }
                    }
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            repeat(4) { started.receive() }
            withContext(Dispatchers.Main.immediate) { controller.stop(1, null) }
            cancelled.forEach { it.await() }
            assertFalse(host.finished.isCompleted)
            releaseFirst.complete(Unit)
            host.finished.await()
            assertTrue(host.stored().slots.all { it.versions.single().fields["state"] == "stopped" })
            assertEquals(4, ResponseGroupEdits.usage(host.stored()).size)
        } finally {
            releaseFirst.complete(Unit)
            withContext(Dispatchers.Main.immediate) { controller.close() }
        }
    }

    @Test fun stoppingPreparationPreservesTheDraftAndNeverDispatches() = fixture { activity, host ->
        host.preparationGate = CompletableDeferred()
        var calls = 0
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, _ -> calls++ } },
                    { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            withContext(Dispatchers.Main.immediate) {
                assertTrue(controller.busy)
                controller.stopAll()
            }
            host.finished.await()
            assertEquals(0, calls)
            assertEquals("current message", host.rawInput)
            assertTrue(host.messages.isEmpty())
            assertFalse(withContext(Dispatchers.Main.immediate) { controller.busy })
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun failedInitialCommitLeavesTheDraftAndLaunchesNoProviderRequests() = fixture { activity, host ->
        host.failCommit = true
        var calls = 0
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, _ -> calls++ } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            host.finished.await()
            assertEquals(0, calls)
            assertEquals("current message", host.rawInput)
            assertTrue(host.messages.isEmpty())
            assertEquals(0, host.contextCommits)
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun deletingAnActiveGroupFreesTheNextTurnAtOnceAndKeepsItsFinalUsageOutOfTheChat() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        val requests = CopyOnWriteArrayList<ParallelRequest>()
        var hold = true
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    requests += request
                    request.usage.beginObservation()
                    try {
                        out.text("owned partial")
                        started.send(Unit)
                        if (hold) awaitCancellation()
                    } finally {
                        request.usage.noteTypedUsage(13, 5, 18)
                        request.usage.finishObservation()
                    }
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            repeat(4) { started.receive() }
            val ids = host.stored().slots.flatMap { it.versions }.flatMap { it.attempts }.map { it.requestId }.toSet()
            withContext(Dispatchers.Main.immediate) {
                // Message deletion: nothing waits for the four running requests.
                val removed = ArrayList(host.messages)
                controller.abandonForDeletion()
                controller.keepDeletedGroups(removed)
                host.messages.clear()
                assertTrue(host.save())
                assertFalse(controller.busy)
                hold = false
                host.rawInput = "next message"
                assertTrue(controller.send("next message"))
            }
            repeat(4) { started.receive() }
            host.finished.await()
            assertEquals(8, requests.size)
            assertTrue(host.stored().slots.flatMap { it.versions }.flatMap { it.attempts }.none { it.requestId in ids })
            assertFalse(withContext(Dispatchers.Main.immediate) { controller.busy })
            // The deleted group's final usage went to the usage log, never back into the chat.
            eventually { host.deletedRows.lastOrNull()?.let { ResponseGroupEdits.usage(groupOf(it)).map { r -> r.requestId }.toSet() } == ids }
            val deleted = groupOf(withContext(Dispatchers.Main.immediate) { host.deletedRows.last() })
            assertFalse(ParallelResponseSelection.running(deleted))
            assertTrue(ResponseGroupEdits.usage(deleted).all { it.inputTokens == 13 && it.outputTokens == 5 })
            assertTrue(deleted.slots.all { it.versions.single().fields["state"] == "stopped" })
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun deletionProceedsWhileSavesFailAndNeverResendsRequests() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        var calls = 0
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, out ->
                    synchronized(host) { calls++ }
                    out.text("retained evidence")
                    started.send(Unit)
                    awaitCancellation()
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            repeat(4) { started.receive() }
            val original = host.stored()
            withContext(Dispatchers.Main.immediate) {
                // A confirmed deletion is not refused or delayed by failing saves.
                host.failSave = true
                val removed = ArrayList(host.messages)
                controller.abandonForDeletion()
                controller.keepDeletedGroups(removed)
                host.messages.clear()
                assertTrue(host.messages.isEmpty())
                assertFalse(controller.busy)
            }
            val ids = original.slots.flatMap { it.versions }.flatMap { it.attempts }.map { it.requestId }
            eventually { host.deletedRows.lastOrNull()?.let { !ParallelResponseSelection.running(groupOf(it)) } == true }
            val deleted = groupOf(withContext(Dispatchers.Main.immediate) { host.deletedRows.last() })
            assertEquals(ids, deleted.slots.flatMap { it.versions }.flatMap { it.attempts }.map { it.requestId })
            assertEquals(4, ResponseGroupEdits.usage(deleted).size)
            withContext(Dispatchers.Main.immediate) {
                assertTrue(host.messages.isEmpty())
                assertFalse(controller.busy)
            }
            assertEquals(4, calls)
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun editingAnActiveAlternativeStopsOnlyThatVersionAndKeepsItsDialogTarget() = fixture { activity, host ->
        val started = Channel<Unit>(Channel.UNLIMITED)
        val gates = List(4) { CompletableDeferred<Unit>() }
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { request, out ->
                    val index = request.assignment.modelId.substringAfterLast('-').toInt()
                    out.text("provider-$index")
                    started.send(Unit)
                    gates[index].await()
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            repeat(4) { started.receive() }
            val original = host.stored()
            withContext(Dispatchers.Main.immediate) {
                val selected = original.slots[3]
                controller.browse(1, selected.slotId, selected.foregroundVersionId)
                val target = ParallelReplyEditing.target(host.group())
                controller.browse(1, original.slots[1].slotId, original.slots[1].foregroundVersionId)
                controller.editReply(target, "edited alternative")
            }
            while (withContext(Dispatchers.Main.immediate) { host.group().slots[3].versions.single().fields["message"] != "edited alternative" }) delay(20)
            val edited = host.stored()
            assertEquals(ResponseGroupEdits.canonicalFields(original)["message"], host.storedRow()["message"])
            assertEquals(original.slots[1].slotId, edited.foregroundSlotId)
            assertEquals("stopped", edited.slots[3].versions.single().fields["state"])
            assertEquals("provider-3", edited.slots[3].versions.single().attempts.single().partialFields["message"])
            assertEquals(0, host.canonicalEdits)
            assertTrue(edited.slots.take(3).all { it.versions.single().fields["state"] == "streaming" })
            (0 until 3).forEach { gates[it].complete(Unit) }
            host.finished.await()
            assertEquals("provider-0", host.storedRow()["message"])
            withContext(Dispatchers.Main.immediate) {
                val settledGroup = host.group()
                val primary = settledGroup.slots.single { it.slotId == settledGroup.primarySlotId }
                controller.browse(1, primary.slotId, primary.canonicalVersionId)
                controller.editReply(ParallelReplyEditing.target(host.group()), "edited canonical")
            }
            while (withContext(Dispatchers.Main.immediate) { host.canonicalEdits == 0 }) delay(20)
            assertEquals(1, host.canonicalEdits)
            assertEquals("edited canonical", host.storedRow()["message"])
            assertTrue(ResponseGroupCodec.read(host.storedRow()) is ResponseGroupRead.Valid)
            assertEquals(4, ResponseGroupEdits.usage(host.stored()).size)
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun delayedImageSummaryUsesTheLatestOwnedRowAndFailedSavesLeaveItRetryable() = fixture { activity, host ->
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, out -> out.text("answer") } },
                    { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            host.finished.await()
            withContext(Dispatchers.Main.immediate) {
                val original = host.group()
                val slot = original.slots[3]
                val imageId = id()
                val meta = org.teslasoft.assistant.imagegen.GeneratedImageMetadata(imageId, null, "image/png", 32, 32,
                    "fixture", "fixture", "original prompt", "description", 100L, "complete", null)
                val imaged = original.copy(slots = original.slots.map { selected ->
                    if (selected.slotId != slot.slotId) selected else selected.copy(versions = selected.versions.map { version ->
                        version.copy(attempts = version.attempts.mapIndexed { index, attempt ->
                            if (index != version.attempts.lastIndex) attempt else attempt.copy(imageJobId = imageId, imageResult = meta.toJson())
                        })
                    })
                })
                host.messages[1] = ResponseGroupEdits.install(host.messages[1], imaged)
                assertTrue(host.save())
                controller.browse(1, slot.slotId, slot.foregroundVersionId)
                controller.editImageSummary(1, "user edit while summarizing")
                assertFalse(controller.applyImageSummary(imageId, meta.prompt, "late automatic summary"))
                assertEquals("user edit while summarizing", host.stored().slots[3].versions.single().imageSummaryEdited)
                controller.editImageSummary(1, null)
                controller.browse(1, original.primarySlotId, original.slots.first().foregroundVersionId)
                val before = host.group()
                host.failSave = true
                assertFalse(controller.applyImageSummary(imageId, meta.prompt, "automatic reminder"))
                assertEquals(before, host.group())
                assertEquals(before, host.stored())
                host.failSave = false
                assertTrue(controller.applyImageSummary(imageId, meta.prompt, "automatic reminder"))
                val saved = host.stored()
                assertEquals("automatic reminder", saved.slots[3].versions.single().imageSummary)
                assertEquals(before.primarySlotId, saved.primarySlotId)
                assertEquals(before.foregroundSlotId, saved.foregroundSlotId)
                assertEquals(before.slots.take(3), saved.slots.take(3))
                assertEquals(before.slots[3].versions.single().attempts, saved.slots[3].versions.single().attempts)
                assertEquals(before.input, saved.input)
                host.messages.clear()
                assertFalse(controller.applyImageSummary(imageId, meta.prompt, "after deletion"))
            }
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    @Test fun failedTitleReceiptUsesVisibleSaveOnlyRetryWithoutRepeatingPaidRequests() = fixture { activity, host ->
        val requestId = id()
        val receipt = UsageLogEntry(requestId, UsageCategory.SUMMARIZING, null, 100L,
            TurnUsageRecord(model = "fixture-title", provider = "fixture-provider", requestId = requestId,
                inputTokens = 17, outputTokens = 3, totalTokens = 20, totalCost = 0.02), UsageFunction.SUMMARIZING)
        val prefs = Preferences.getPreferences(context, host.chatId)
        assertTrue(UsageLogStore.putRequest(prefs, receipt.copy(record = receipt.record.copy(
            inputTokens = null, outputTokens = null, totalTokens = null, totalCost = null))))
        host.pendingTitleReceipt = receipt
        val calls = java.util.concurrent.atomic.AtomicInteger()
        var writes = 0
        val controller = withContext(Dispatchers.Main.immediate) {
            ParallelChatController(activity, host, titleUsageWriter = { entry ->
                writes++
                assertEquals(receipt, entry)
                UsageLogStore.putRequest(prefs, entry)
            }) { owner, store ->
                ParallelRequestCoordinator(owner, store, { _, _ -> null }, { ParallelTransport { _, out ->
                    calls.incrementAndGet(); out.text("answer")
                } }, { TokenPricingCatalog(it.assignment.modelId) })
            }.also { it.send("current message") }
        }
        try {
            host.finished.await()
            withContext(Dispatchers.Main.immediate) {
                assertTrue(controller.busy)
                assertTrue(controller.unsaved(1))
                val controls = android.view.LayoutInflater.from(activity).inflate(
                    org.teslasoft.assistant.R.layout.view_parallel_response_controls, null)
                ParallelResponseTabs.bind(controls, host.messages.last(), true, { _, _ -> }, {},
                    controller.unsaved(1), controller::retrySave)
                assertEquals(android.view.View.VISIBLE, controls.findViewById<android.view.View>(
                    org.teslasoft.assistant.R.id.parallel_retry_save).visibility)
                assertTrue(controls.findViewById<android.widget.TextView>(
                    org.teslasoft.assistant.R.id.parallel_response_status).text.contains("could not be saved"))
                assertEquals(0, writes)
                host.finished = CompletableDeferred()
                controller.retrySave()
            }
            host.finished.await()
            assertFalse(withContext(Dispatchers.Main.immediate) { controller.busy })
            assertFalse(withContext(Dispatchers.Main.immediate) { controller.unsaved(1) })
            assertEquals(1, writes)
            assertEquals(4, calls.get())
            assertEquals(1, host.titleTurns.size)
            val saved = UsageLogStore.read(prefs).entries.filter { it.id == requestId }
            assertEquals(1, saved.size)
            assertEquals(receipt, saved.single())
        } finally { withContext(Dispatchers.Main.immediate) { controller.close() } }
    }

    private inner class Host(override val chatId: String) : ParallelChatController.Host {
        override val messages = arrayListOf<HashMap<String, Any>>()
        override var rawInput = "current message"
        override val includes = emptyList<ChatInclude>()
        override val manualMemoryIds = emptyList<String>()
        override val unavailable = false
        var preparations = 0
        var preparationGate: CompletableDeferred<Unit>? = null
        var contextCommits = 0
        var failCommit = false
        var canonicalEdits = 0
        val titleTurns = arrayListOf<String>()
        var committedUserRow: HashMap<String, Any>? = null
        var failSave = false
        var finished = CompletableDeferred<Unit>()
        val deletedRows = CopyOnWriteArrayList<HashMap<String, Any>>()
        override fun deletedGroupSettled(row: HashMap<String, Any>) { deletedRows += row }
        override suspend fun prepareBase(raw: String, setup: ExperimentalSetup): ParallelTurnBase {
            preparations++
            preparationGate?.await()
            return ParallelTurnBase(FrozenChatPayload("fixture-0", listOf(
                FrozenPayloadMessage("system", "shared instructions and memory"), FrozenPayloadMessage("user", raw)
            ), 0, null, null, null, null, null, null), emptyList(), emptyList(), 1, emptyMap()) { contextCommits++ }
        }
        override fun commitTurn(raw: String, base: ParallelTurnBase, group: ResponseGroup): Boolean {
            if (failCommit) return false
            val user = hashMapOf<String, Any>("message_id" to group.userMessageId, "isBot" to false, "message" to (base.storedMessage ?: raw))
            committedUserRow = user
            messages.add(user)
            messages.add(ResponseGroupEdits.install(mapOf("message_id" to group.assistantMessageId, "isBot" to true), group))
            if (!save()) return false
            rawInput = ""
            return true
        }
        override fun save() = !failSave && ChatPreferences.getChatPreferences().saveChatHistory(context, chatId, messages, synchronous = true) == ChatStorageHealth.WriteOutcome.OK
        override fun changed(position: Int, canonical: Boolean) {}
        override fun busy(value: Boolean) {}
        override suspend fun adopt(position: Int, discardDescendants: Boolean) = false
        override suspend fun beforeRegenerate(position: Int, action: suspend () -> Unit) = action()
        override fun canonicalEdited() { canonicalEdits++ }
        override fun settled() { finished.complete(Unit) }
        var pendingTitleReceipt: UsageLogEntry? = null
        override suspend fun nameTurn(group: ResponseGroup, retainUsage: (UsageLogEntry) -> Unit) {
            titleTurns += group.groupId
            pendingTitleReceipt?.let(retainUsage)
        }
        fun group() = (ResponseGroupCodec.read(messages.last()) as ResponseGroupRead.Valid).group
        fun storedRow() = ChatPreferences.getChatPreferences().getChatByIdResult(context, chatId, DamagedChatOperation.OPENING_A_CHAT).messages.last()
        fun stored() = (ResponseGroupCodec.read(storedRow()) as ResponseGroupRead.Valid).group
    }

    private fun groupOf(row: Map<String, Any>) = (ResponseGroupCodec.read(row) as ResponseGroupRead.Valid).group

    private suspend fun eventually(check: () -> Boolean) {
        while (!withContext(Dispatchers.Main.immediate) { check() }) delay(20)
    }

    private fun fixture(action: suspend (FragmentActivity, Host) -> Unit) = runBlocking {
        withTimeout(60_000) {
            val host = Host(id())
            val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(context)
            val models = (0 until 4).map { index ->
                val endpoint = ApiEndpointObject("Fixture $index", "https://fixture-$index.invalid/v1", "synthetic-not-a-credential", id = "stage4-${id()}")
                endpoints.setApiEndpoint(context, endpoint)
                SetupModel(id(), endpoint.id, "fixture-$index", endpoint.host, endpoint.chatEndpoint, endpoint.authType, endpoint.identity,
                    Gson().toJson(FavoriteModelObject("fixture-$index", endpoint.id, streaming = false)))
            }
            val prefs = Preferences.getPreferences(context, host.chatId)
            prefs.setChatApplyModelRules(false)
            assertTrue(prefs.saveExperimentalSetup(ExperimentalSetup(ExperimentalSetup.Mode.PARALLEL, false, models, models.first().id, false)))
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val activity = instrumentation.startActivitySync(Intent(context, TokenPricingDetailsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as FragmentActivity
            try { action(activity, host) }
            finally {
                withContext(Dispatchers.Main.immediate) { activity.finish() }
                models.forEach { endpoints.deleteApiEndpoint(context, it.endpointId) }
                SecurePrefs.get(context, "chat_${host.chatId}").edit().clear().commit()
                SecurePrefs.get(context, "settings.${host.chatId}").edit().clear().commit()
            }
        }
    }
}
