package org.teslasoft.assistant.providers

import org.teslasoft.assistant.util.GenErrorCode
import org.teslasoft.assistant.util.GenErrorResult
import org.teslasoft.assistant.util.ProviderLimitKind


internal object ProviderFailureLoggingPolicy {
    fun hasProviderFailure(evidence: ProviderDiagnosticSnapshot): Boolean =
        evidence.errorEvents.isNotEmpty() ||
            evidence.outerHttpStatus?.let { it !in 200..299 } == true

    enum class Destination { ERROR_LOG, PROVIDER_FAILURE_LOG, NONE }

    /** Route once. An HTTP success alone is not proof of a provider failure:
     * local decoding and unexpected client failures can happen after a 200.
     * Provider logging being disabled must not silently reroute those failures
     * to the Error Log. A pre-dispatch failure is always local. */
    fun generationDestination(
        result: GenErrorResult, evidence: ProviderDiagnosticSnapshot?,
        dispatched: Boolean, logProviders: Boolean
    ): Destination {
        if (!dispatched || result.code in setOf(
                GenErrorCode.N1, GenErrorCode.N2, GenErrorCode.N3, GenErrorCode.N4, GenErrorCode.C1
            )) return Destination.ERROR_LOG

        val explicitFailure = result.httpStatus?.let { it in 400..599 } == true ||
            result.embeddedProviderStatus?.let { it in 400..599 } == true ||
            evidence?.outerHttpStatus?.let { it in 400..599 } == true ||
            evidence?.embeddedHttpStatus?.let { it in 400..599 } == true ||
            evidence?.errorEvents?.isNotEmpty() == true ||
            (result.providerLimit != null && result.providerLimit != ProviderLimitKind.UNIDENTIFIED)
        // The classifier also recognizes specific provider rejections when
        // an SDK exposes their type/message but not an HTTP status.
        val knownProviderFailure = result.code != GenErrorCode.S2 && result.code != GenErrorCode.U0
        if (!explicitFailure && !knownProviderFailure) return Destination.ERROR_LOG
        return if (logProviders) Destination.PROVIDER_FAILURE_LOG else Destination.NONE
    }

    /** A diagnostic write must not replace the original request failure. */
    fun writeSafely(write: () -> Unit): Boolean = try {
        write()
        true
    } catch (_: Exception) {
        false
    }
}
