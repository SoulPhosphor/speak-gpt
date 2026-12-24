package org.teslasoft.assistant.conversation.parallel

import android.content.Context
import com.google.gson.Gson
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.ui.chat.CancelledReplyTerminal
import org.teslasoft.assistant.util.DeviceStateDiagnostics
import org.teslasoft.assistant.util.GenerationErrorClassifier
import org.teslasoft.assistant.util.GenerationLogEntries
import org.teslasoft.assistant.util.chatMessage
import org.teslasoft.assistant.util.providerDetailBlock
import org.teslasoft.assistant.util.providerLimitMessage
import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy

/**
 * Writes a Parallel Responses request's ending to the same logs, with the
 * same entries, as a regular reply's: one destination for a failed reply,
 * respecting the Provider Failure Log toggle, and the Error Log's entry for a reply the app
 * interrupted. A Stop by the user writes nothing, as for a regular reply.
 */
internal class ParallelFailureLog(
    context: Context,
    private val chatId: () -> String,
    private val logChatFailures: (String) -> Boolean = { Preferences.getPreferences(context.applicationContext, it).getLogChatFailures() },
    private val sink: Sink = LoggerSink(context.applicationContext)
) {
    private val app = context.applicationContext

    /** A Provider Failure Log entry's fields, exactly as a regular reply passes them. */
    data class ProviderFailure(
        val apiProvider: String, val modelServiceProvider: String, val model: String, val function: String,
        val providerError: String, val requestedRoutedProvider: String?, val outerHttpStatus: Int?,
        val embeddedProviderStatus: Int?, val providerCode: String?, val providerType: String?,
        val providerErrorType: String?, val contentFilterSide: String?, val attemptId: String?
    )

    /** Where the entries go: the app's logs, or a test's record. */
    interface Sink {
        fun errorLog(tag: String, text: String)
        fun providerFailureLog(entry: ProviderFailure)
    }

    private class LoggerSink(private val app: Context) : Sink {
        override fun errorLog(tag: String, text: String) = Logger.log(app, "crash", tag, "error", text)
        override fun providerFailureLog(entry: ProviderFailure) = Logger.logProviderFailure(
            app, entry.apiProvider, entry.modelServiceProvider, entry.model, entry.function, entry.providerError,
            requestedRoutedProvider = entry.requestedRoutedProvider, outerHttpStatus = entry.outerHttpStatus,
            embeddedProviderStatus = entry.embeddedProviderStatus, providerCode = entry.providerCode,
            providerType = entry.providerType, providerErrorType = entry.providerErrorType,
            contentFilterSide = entry.contentFilterSide, attemptId = entry.attemptId
        )
    }

    /** [evidence] is what the request observed; returns the cause shown under the reply. */
    suspend fun ended(request: ParallelRequest, state: String, detail: String?, error: Throwable?,
                      retrying: Boolean = false, evidence: ParallelRequestEvidence.Entry? = null): String? =
        if (retrying) null else when (state) {
            MessageCompletionState.FAILED -> failed(request, error ?: ParallelTransportFailure(detail ?: "transport_failure"), evidence)
            MessageCompletionState.INTERRUPTED -> interrupted(request)
            else -> null
        }

    private fun endpoint(request: ParallelRequest) = try {
        ApiEndpointPreferences.getApiEndpointPreferences(app).getApiEndpoint(app, request.assignment.endpointProfileId)
            .takeIf { it.id == request.assignment.endpointProfileId }
    } catch (_: Exception) { null }

    /** Returns the cause shown under the reply: the app's explanation and the provider's detail, as a regular reply shows them. */
    private suspend fun failed(request: ParallelRequest, error: Throwable, observed: ParallelRequestEvidence.Entry?): String {
        // The transport keeps what actually failed as the cause.
        val e = (error as? ParallelTransportFailure)?.cause ?: error
        val evidence = request.usage.diagnosticSnapshot()
        val genError = GenerationErrorClassifier.classify(e, evidence)
        val endpoint = endpoint(request)
        val configured = endpoint?.label?.trim()?.ifBlank { null } ?: request.assignment.endpoint.trim().ifBlank { null }
        val favorite = try {
            request.assignment.routing["settings"]?.let { Gson().fromJson(it, FavoriteModelObject::class.java) }
        } catch (_: Exception) { null }
        val requestedRouted = if (endpoint?.isOpenRouterRouting() == true) GenerationLogEntries.requestedRoutedProvider(favorite) else null
        val model = request.assignment.modelId
        val destination = ProviderFailureLoggingPolicy.generationDestination(
            genError, evidence, observed?.dispatched ?: evidence.providerResponded, logChatFailures(chatId())
        )
        if (destination == ProviderFailureLoggingPolicy.Destination.ERROR_LOG) try {
            sink.errorLog("GenError", GenerationLogEntries.genError(
                app, genError, e, endpoint?.label, request.assignment.endpoint, model,
                voiceLive = false, trigger = "message",
                screen = DeviceStateDiagnostics.screen(app),
                network = DeviceStateDiagnostics.network(app),
                powerSave = DeviceStateDiagnostics.powerSave(app),
                // The network at send and at failure, and every change between.
                failureSnapshot = observed?.failureSnapshot, providerEvidence = evidence,
                configuredProvider = configured, requestedRoutedProvider = requestedRouted, voiceContext = null))
        } catch (_: Throwable) { /* never let diagnostics crash the error path */ }

        val notReported = app.getString(R.string.provider_value_not_reported)
        val apiProvider = configured ?: notReported
        val modelServiceProvider = evidence.actualServingProvider?.trim()?.ifBlank { null } ?: notReported
        val modelName = model.trim().ifBlank { null } ?: notReported
        val function = app.getString(R.string.provider_function_chat)
        // Recorded only when the log is on AND the server actually answered.
        if (destination == ProviderFailureLoggingPolicy.Destination.PROVIDER_FAILURE_LOG) {
            val providerErrorRaw = evidence.errorMessages.joinToString("\n").ifBlank { null }
                ?: e.message?.trim()?.ifBlank { null } ?: "(no message)"
            try {
                sink.providerFailureLog(ProviderFailure(
                    apiProvider, modelServiceProvider, modelName, function, providerErrorRaw,
                    requestedRouted, evidence.outerHttpStatus ?: genError.httpStatus, evidence.embeddedHttpStatus ?: genError.embeddedProviderStatus,
                    evidence.providerCode, evidence.providerType, evidence.providerErrorType,
                    evidence.contentFilterSide?.wire, evidence.attemptId))
            } catch (_: Throwable) { }
        }
        val noErrorLog = destination != ProviderFailureLoggingPolicy.Destination.ERROR_LOG
        return (genError.providerLimitMessage(app, forErrorLog = noErrorLog) ?: genError.chatMessage(app, forErrorLog = noErrorLog)) + "\n" +
            genError.providerDetailBlock(app, e.message, apiProvider, modelServiceProvider, modelName, function,
                rawProviderMessage = evidence.errorMessages.joinToString("\n"), providerEvidence = evidence,
                requestedRoutedProvider = requestedRouted)
    }

    /** Returns the known reason shown under the reply. */
    private fun interrupted(request: ParallelRequest): String? {
        val plan = CancelledReplyTerminal.plan(
            userStop = false, destroying = true, replyStarted = true, requestDispatched = true,
            screenClosedReason = app.getString(R.string.gen_interrupt_reason_screen_closed)
        )
        if (!plan.logAsError) return plan.reason
        try {
            sink.errorLog(plan.errorTag,
                plan.errorSummary +
                    "\nModel: ${request.assignment.modelId.ifBlank { "unknown" }}" +
                    "\nScreen: ${DeviceStateDiagnostics.screen(app)}" +
                    "\nNetwork: ${DeviceStateDiagnostics.network(app)}")
        } catch (_: Throwable) { }
        return plan.reason
    }
}

/** Each ending is routed to its diagnostic log and to the turn's Response Lifecycle entry. */
internal class ParallelEndings(
    private val evidence: ParallelRequestEvidence,
    private val failures: ParallelFailureLog,
    private val lifecycle: ParallelLifecycleLog
) : ParallelEndingReport {
    override suspend fun ended(request: ParallelRequest, state: String, detail: String?, error: Throwable?, retrying: Boolean): String? {
        val observed = evidence.take(request.requestId)
        try { lifecycle.ended(request, state, detail, error, observed) } catch (_: Throwable) { }
        return failures.ended(request, state, detail, error, retrying, observed)
    }
    override fun launchStarted(target: org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget, slotIds: List<String>) =
        lifecycle.launchStarted(target, slotIds)
    override fun launchEnded(target: org.teslasoft.assistant.conversation.responsegroups.ResponseGroupTarget) = lifecycle.launchEnded(target)
}
