package org.teslasoft.assistant.conversation.parallel

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.ResponseLifecycle
import org.teslasoft.assistant.ui.chat.CancelledReplyTerminal
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.util.GenerationLogEntries
import org.teslasoft.assistant.util.reachedServer

/**
 * The Response Lifecycle records of a Parallel Responses turn: one record per
 * request, with the same facts and classification a regular reply's record
 * has, written together as ONE log entry once every request of the send (or
 * regeneration) has ended, so its Copy takes every model of that turn.
 */
internal class ParallelLifecycleLog(
    context: Context,
    private val write: (String) -> Unit = { body -> Logger.logResponseLifecycleAsync(context.applicationContext, body) }
) {
    private val app = context.applicationContext
    private class Record(val slotId: String, val order: Long, val text: String)
    private class Turn(var launches: Int = 0, val slots: MutableList<String> = ArrayList(), val records: MutableList<Record> = ArrayList())
    private val turns = HashMap<String, Turn>()

    fun launchStarted(target: ResponseGroupTarget, slotIds: List<String>) = synchronized(turns) {
        val turn = turns.getOrPut(target.groupId) { Turn() }
        turn.launches += 1
        slotIds.forEach { if (it !in turn.slots) turn.slots += it }
    }

    fun launchEnded(target: ResponseGroupTarget) {
        val records = synchronized(turns) {
            val turn = turns[target.groupId] ?: return
            turn.launches -= 1
            if (turn.launches > 0) return
            turns.remove(target.groupId)
            // In the models' order; a model's continuation follows its first request.
            turn.records.sortedWith(compareBy({ turn.slots.indexOf(it.slotId) }, { it.order })).map { it.text }
        }
        if (records.isNotEmpty()) write(records.joinToString("\n\n"))
    }

    suspend fun ended(request: ParallelRequest, state: String, detail: String?, error: Throwable?,
                      evidence: ParallelRequestEvidence.Entry?) {
        val r = evidence?.recorder ?: return
        val record = withContext(NonCancellable) {
            r.markFinalized()
            r.awaitProviderObservation(250L)
            val ending = ending(request, state, error, evidence)
            ResponseLifecycle.format(
                turnId = r.turnId, phase = r.phase, apiProvider = r.apiProvider,
                apiEndpoint = r.apiEndpoint, actualModelProvider = r.actualModelProvider,
                model = r.model, outcome = ending.outcome, finishReasonDisplay = ending.finish,
                streamClosed = ending.streamClosed, termination = ending.termination,
                requestedMaxOutput = r.requestedMaxOutput, promptTokens = r.promptTokens,
                completionTokens = r.completionTokens, totalTokens = r.totalTokens,
                receivedCharacters = r.receivedCharacters,
                durationMs = SystemClock.uptimeMillis() - r.startUptimeMs,
                generationId = r.generationId, errorText = ending.error, attemptId = r.attemptId
            ) + (request.assignment.capabilities[ParallelChatSnapshot.ROUTING_LINE] ?: "") +
                GenerationLogEntries.reasoningLines(
                    request.assignment.capabilities[ParallelChatSnapshot.REASONING_OUTBOUND], evidence.reasoningInbound)
        }
        synchronized(turns) {
            turns.getOrPut(request.target.groupId) { Turn() }.records += Record(request.slotId, evidence.order, record)
        }
    }

    private class Ending(
        val outcome: ResponseLifecycle.Outcome, val termination: ResponseLifecycle.Termination,
        val finish: String, val streamClosed: Boolean, val error: String?
    )

    /** The same outcome and termination a regular reply's record gives the same ending. */
    private suspend fun ending(request: ParallelRequest, state: String, error: Throwable?,
                               evidence: ParallelRequestEvidence.Entry): Ending {
        val r = evidence.recorder!!
        fun normal(finish: String?, characters: Int) = (if (r.nonStreamingResponse)
            ResponseLifecycle.classifyNonStreamingCompletion(finish, characters)
            else ResponseLifecycle.classifyNormalCompletion(finish, characters))
            .let { Ending(it.outcome, it.termination, it.finishReasonDisplay, it.streamClosed, null) }
        return when (state) {
            MessageCompletionState.DONE -> normal(r.lastFinishReason, r.receivedCharacters)
            MessageCompletionState.STOPPED, MessageCompletionState.INTERRUPTED -> {
                val plan = CancelledReplyTerminal.plan(
                    userStop = state == MessageCompletionState.STOPPED, destroying = true,
                    replyStarted = true, requestDispatched = evidence.dispatched,
                    screenClosedReason = app.getString(R.string.gen_interrupt_reason_screen_closed))
                Ending(plan.outcome, plan.termination, r.lastFinishReason ?: "missing", true, plan.lifecycleError)
            }
            else -> {
                val failure = error as? ParallelTransportFailure
                val e = failure?.cause ?: error ?: ParallelTransportFailure("transport_failure")
                val snapshot = request.usage.diagnosticSnapshot()
                val genError = GenerationErrorClassifier.classify(e, snapshot)
                val text = snapshot.errorMessages.joinToString("\n").ifBlank { null } ?: e.message ?: "error"
                when (failure?.category) {
                    // The stream closed or ended empty: classified from what arrived, as a regular reply's is.
                    "incomplete_stream", "empty_response" -> normal(r.lastFinishReason, r.receivedCharacters)
                    else -> Ending(ResponseLifecycle.Outcome.INCOMPLETE, when {
                        !evidence.dispatched -> ResponseLifecycle.Termination.REQUEST_NOT_SENT
                        genError.reachedServer() || failure?.category == "provider_error" -> ResponseLifecycle.Termination.PROVIDER_ERROR
                        (e::class.java.name + " " + (e.message ?: "")).contains("timeout", ignoreCase = true) ->
                            ResponseLifecycle.Termination.CLIENT_TIMEOUT
                        failure?.category in setOf("malformed_response", "malformed_tool_call") ||
                            e::class.java.name.contains("Serialization", ignoreCase = true) ->
                            ResponseLifecycle.Termination.PARSER_ERROR
                        else -> ResponseLifecycle.Termination.NETWORK_ERROR
                    }, snapshot.finishReason ?: r.lastFinishReason ?: "missing", true, text)
                }
            }
        }
    }
}
