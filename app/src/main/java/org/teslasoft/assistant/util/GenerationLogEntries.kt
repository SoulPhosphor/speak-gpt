package org.teslasoft.assistant.util

import android.content.Context
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot

/**
 * The Error Log entry text for a failed reply (the GenError entry) and the
 * provider facts it carries. One source for every chat reply path, so a
 * regular reply and a Parallel Responses reply are logged identically.
 */
internal object GenerationLogEntries {

    /** The provider an OpenRouter request asked for, or null when it asked for none. */
    fun requestedRoutedProvider(favorite: FavoriteModelObject?): String? =
        when (favorite?.routingType ?: FavoriteModelObject.ROUTING_AUTOMATIC) {
            FavoriteModelObject.ROUTING_ONLY -> favorite?.selectedProvider?.trim()?.ifBlank { null }
            FavoriteModelObject.ROUTING_PREFERRED -> favorite?.providerOrder
                ?.filter { it.isNotBlank() }?.joinToString(", ")?.ifBlank { null }
            // Automatic routing requests no particular provider. Reporting a
            // placeholder here would read like a provider name and would hide
            // the fact that the response-derived serving provider is the only
            // provider fact that exists for this attempt.
            else -> null
        }

    /** The Response Lifecycle entry's outbound reasoning facts: what the request body carried. */
    fun reasoningOutbound(
        bodyChanged: Boolean,
        paramAttached: Boolean,
        resolved: org.teslasoft.assistant.reasoning.ResolvedReasoning,
        isOpenRouter: Boolean,
        capability: org.teslasoft.assistant.reasoning.ReasoningCapability,
        continuationAttached: Boolean
    ): String {
        if (!bodyChanged) return if (!capability.isReasoningCapable) {
            "no reasoning fields (model not known to reason)"
        } else {
            "no reasoning fields (Auto / provider default)"
        }
        // On OpenRouter, a visible summary is positively requested whenever
        // reasoning is wanted for display and not being disabled. Report it so
        // the request shape is explicit in the log.
        val summaryRequested = isOpenRouter && resolved.showReasoning && !resolved.disablesReasoning
        return buildString {
            append(
                if (paramAttached) {
                    "reasoning attached (effort=${resolved.effort.serialized}, show=${resolved.showReasoning}, " +
                        "summary_requested=$summaryRequested, " +
                        "source=${resolved.source}, capability=${capability.source})"
                } else {
                    "no reasoning param (Auto / provider default)"
                }
            )
            if (continuationAttached) append("; reasoning_details echoed on tool-call continuation")
            resolved.clampedFrom?.let { append(", dropped unsupported=${it.serialized}") }
        }
    }

    /** The Response Lifecycle entry's inbound reasoning facts: presence and count only, never the text. */
    fun reasoningInbound(inbound: org.teslasoft.assistant.reasoning.InboundReasoningDiagnostics, shown: Boolean): String =
        "reasoning=${inbound.reasoning}, " +
            "reasoning_content=${inbound.reasoningContent}, " +
            "reasoning_details=${inbound.reasoningDetails}, " +
            "summary_field=${inbound.summaryField}, " +
            "chars=${inbound.characters}, " +
            "shown=$shown"

    /** The reasoning lines appended to a Response Lifecycle entry. */
    fun reasoningLines(outbound: String?, inbound: String?): String =
        "\nReasoning (outbound intent): ${outbound ?: "reasoning hook did not run"}" +
            "\nReasoning (inbound observed): ${inbound ?: "not observed (display off or no reasoning observation this turn)"}"

    /** Rich technical facts shared by Error Log errors and warnings. */
    fun appendProviderEvidence(
        out: StringBuilder,
        snapshot: ProviderDiagnosticSnapshot?,
        configuredProvider: String?,
        requestedRoutedProvider: String?
    ) {
        val notReported = "Not Reported"
        out.append("Attempt ID: ").append(snapshot?.attemptId ?: notReported).append('\n')
        out.append("Configured API Provider: ")
            .append(configuredProvider ?: notReported).append('\n')
        // Only present when a provider was actually requested; automatic routing
        // asks for none, and an absent line is truthful where a placeholder is not.
        requestedRoutedProvider?.let {
            out.append("Requested/Routed Model Provider: ").append(it).append('\n')
        }
        out.append("Actual Serving Model Provider: ")
            .append(snapshot?.actualServingProvider ?: notReported).append('\n')
        out.append("Outer HTTP Status: ").append(snapshot?.outerHttpStatus ?: notReported).append('\n')
        out.append("Embedded Provider Status: ")
            .append(snapshot?.embeddedHttpStatus ?: notReported).append('\n')
        out.append("Provider Code: ").append(snapshot?.providerCode ?: notReported).append('\n')
        out.append("Provider Type: ").append(snapshot?.providerType ?: notReported).append('\n')
        out.append("Provider Error Type: ")
            .append(snapshot?.providerErrorType ?: notReported).append('\n')
        out.append("Content Filter Side: ")
            .append(snapshot?.contentFilterSide?.wire ?: notReported).append('\n')
        out.append("Finish Reason: ").append(snapshot?.finishReason ?: notReported).append('\n')
        out.append("Generation ID: ").append(snapshot?.generationId ?: notReported).append('\n')
        out.append("Partial Content Characters: ")
            .append(snapshot?.partialContentCharacters ?: 0).append('\n')
        out.append("Reasoning Characters Received: ")
            .append(snapshot?.reasoningCharacters ?: 0).append('\n')
        out.append("Prompt Tokens: ").append(snapshot?.promptTokens ?: notReported).append('\n')
        out.append("Completion Tokens: ").append(snapshot?.completionTokens ?: notReported).append('\n')
        out.append("Total Tokens: ").append(snapshot?.totalTokens ?: notReported).append('\n')
        out.append("Malformed Provider Payloads: ")
            .append(snapshot?.malformedPayloadCount ?: 0).append('\n')
        // Field NAMES only. Paired with the provider's own rejection message,
        // this is what identifies which parameter a request was refused over.
        out.append("Outbound Request Fields: ")
            .append(
                snapshot?.outboundFieldNames?.takeIf { it.isNotEmpty() }?.joinToString(", ")
                    ?: notReported
            ).append('\n')
        val messages = snapshot?.errorMessages.orEmpty()
        out.append("Provider Message: ")
            .append(messages.takeIf { it.isNotEmpty() }?.joinToString("\n") ?: notReported)
        snapshot?.events?.mapNotNull { it.rawPayload }?.distinct()?.takeIf { it.isNotEmpty() }?.let {
            out.append("\nRaw Provider Payload(s):\n").append(it.joinToString("\n---\n"))
        }
    }

    /** The GenError entry's text. Device facts are read by the caller. */
    fun genError(
        context: Context,
        result: GenErrorResult,
        e: Throwable,
        profile: String?,
        baseUrl: String?,
        model: String,
        voiceLive: Boolean,
        trigger: String,
        screen: String,
        network: String,
        powerSave: String,
        failureSnapshot: GenerationFailureSnapshot?,
        providerEvidence: ProviderDiagnosticSnapshot?,
        configuredProvider: String?,
        requestedRoutedProvider: String?,
        voiceContext: String?
    ): String {
        val sb = StringBuilder()
        if (result.code == GenErrorCode.U0) {
            sb.append("[U0] Unclassified generation failure.")
        } else {
            // Error Log copy: no sentence telling the reader that details
            // were saved to the Error Log they are already reading.
            sb.append(
                result.providerLimitMessage(context, forErrorLog = true)
                    ?: result.chatMessage(context, forErrorLog = true)
            )
        }
        sb.append('\n')
        sb.append("Application Classification: ").append(result.code.code).append('\n')
        sb.append("Profile: ${profile ?: "unknown"}\n")
        sb.append("Base URL: ${baseUrl ?: "unknown"}\n")
        sb.append("Model: ${model.ifBlank { "unknown" }}\n")
        sb.append("Voice: ${if (voiceLive) "active" else "inactive"}\n")
        sb.append("Trigger: $trigger\n")
        sb.append("Screen: $screen\n")
        if (failureSnapshot != null) {
            failureSnapshot.asLogLines().forEach { line ->
                sb.append(line).append('\n')
            }
        } else {
            sb.append("Network: $network\n")
        }
        sb.append("Power save: $powerSave")
        sb.append('\n')
        appendProviderEvidence(sb, providerEvidence, configuredProvider, requestedRoutedProvider)
        if (voiceLive && voiceContext != null) sb.append('\n').append(voiceContext)
        if (result.code.includeStackTrace) {
            sb.append("\n\n").append(e.stackTraceToString())
        } else {
            e.message?.takeIf { it.isNotBlank() }?.let { sb.append("\nDetail: $it") }
        }
        return sb.toString()
    }
}
