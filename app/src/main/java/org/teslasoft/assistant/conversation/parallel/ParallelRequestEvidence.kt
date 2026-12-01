package org.teslasoft.assistant.conversation.parallel

import android.content.Context
import android.os.SystemClock
import org.teslasoft.assistant.preferences.ResponseLifecycle
import org.teslasoft.assistant.preferences.ResponseLifecycleRecorder
import org.teslasoft.assistant.service.GenerationForegroundService
import org.teslasoft.assistant.service.HandsFreeService
import org.teslasoft.assistant.util.GenerationFailureSnapshot
import org.teslasoft.assistant.util.GenerationNetworkMonitor
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/**
 * What each Parallel Responses request observed, kept with the same precision
 * as a regular reply's: whether it was sent, the network around it (at send,
 * at failure, and every change between), the keep-alive state at failure, and
 * the Response Lifecycle facts when that log is on. Fed by the transport and
 * read once when the request ends. Holds no reply text.
 */
internal class ParallelRequestEvidence(
    context: Context,
    private val chatId: () -> String,
    private val lifecycleLogging: (String) -> Boolean
) {
    private val app = context.applicationContext
    private val order = AtomicLong()
    private val entries = ConcurrentHashMap<String, Entry>()

    class Entry(val order: Long, val recorder: ResponseLifecycleRecorder?) {
        @Volatile var dispatched = false
            internal set
        @Volatile internal var network: GenerationNetworkMonitor? = null
        @Volatile var failureSnapshot: GenerationFailureSnapshot? = null
            internal set
        /** The inbound reasoning line's facts, as a regular reply's entry reports them. */
        @Volatile var reasoningInbound: String? = null
            internal set
    }

    /** Called as the transport starts the request. */
    fun begin(request: ParallelRequest): Entry {
        val recorder = try {
            if (!lifecycleLogging(chatId())) null else ResponseLifecycleRecorder(
                turnId = request.target.groupId,
                phase = if (request.continuationMessages.isNotEmpty()) ResponseLifecycle.PHASE_TOOL_CONTINUATION
                    else ResponseLifecycle.PHASE_PRIMARY,
                apiProvider = request.assignment.capabilities[ParallelChatSnapshot.PROVIDER_LABEL]
                    ?: request.assignment.endpoint,
                apiEndpoint = request.assignment.endpoint,
                model = request.assignment.modelId,
                requestedMaxOutput = requestedMaxOutput(request),
                startUptimeMs = SystemClock.uptimeMillis(),
                attemptId = request.usage.attemptId
            )
        } catch (_: Throwable) { null }
        return Entry(order.incrementAndGet(), recorder).also { entries[request.requestId] = it }
    }

    /** The output limit the request body asks for, if any. */
    private fun requestedMaxOutput(request: ParallelRequest): Int? = try {
        val options = com.google.gson.JsonParser.parseString(
            request.assignment.parameters.getValue(ParallelChatSnapshot.OPTIONS)).asJsonObject
        listOf("max_tokens", "max_completion_tokens", "max_output_tokens").firstNotNullOfOrNull { key ->
            options.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asInt
        }
    } catch (_: Exception) { null }

    /** The request is about to leave the device: its network is watched from here. */
    fun dispatching(entry: Entry) {
        entry.dispatched = true
        entry.network = try { GenerationNetworkMonitor(app) } catch (_: Throwable) { null }
    }

    /** The request failed: the same failure facts a regular reply records. */
    fun failed(entry: Entry) {
        entry.failureSnapshot = try {
            val network = entry.network?.snapshot() ?: org.teslasoft.assistant.util.GenerationNetworkSnapshot(
                atDispatch = "not observed",
                atFailure = org.teslasoft.assistant.util.DeviceStateDiagnostics.network(app),
                transitions = emptyList(), transitionTrackingAvailable = false)
            GenerationFailureSnapshot(voiceLive = false, network = network,
                generationKeepAlive = GenerationForegroundService.diagnostics(),
                handsFreeKeepAlive = HandsFreeService.connectionDiagnostics())
        } catch (_: Throwable) { null }
    }

    /** The transport is done with the request; its network is no longer watched. */
    fun finished(entry: Entry) {
        entry.network?.close()
    }

    /** [requestId]'s evidence, once, when the request ended. */
    fun take(requestId: String): Entry? = entries.remove(requestId)?.also { it.network?.close() }
}
