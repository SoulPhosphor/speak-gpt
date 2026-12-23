package org.teslasoft.assistant.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.teslasoft.assistant.providers.ProviderDiagnosticSnapshot
import org.teslasoft.assistant.providers.ProviderDiagnosticEvent
import org.teslasoft.assistant.providers.ProviderDiagnosticSource
import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy
import org.teslasoft.assistant.providers.ProviderFailureLoggingPolicy.Destination
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationErrorServerEvidenceTest {

    @Test fun explicitProviderStatusesAreExclusiveToProviderLog() {
        for (status in listOf(400, 401, 402, 403, 404, 413, 429, 500, 502, 503, 504)) {
            val result = GenerationErrorClassifier.classify(
                IllegalStateException("HTTP provider failure"),
                ProviderDiagnosticSnapshot("attempt", outerHttpStatus = status)
            )
            assertEquals(Destination.PROVIDER_FAILURE_LOG,
                ProviderFailureLoggingPolicy.generationDestination(result, null, true, true))
            assertEquals(Destination.NONE,
                ProviderFailureLoggingPolicy.generationDestination(result, null, true, false))
        }
    }

    @Test fun streamedUpstreamErrorStillRoutesToProviderLogWithHttp200() {
        val evidence = ProviderDiagnosticSnapshot("attempt", outerHttpStatus = 200, events = listOf(
            ProviderDiagnosticEvent(ProviderDiagnosticSource.SSE_EVENT, isError = true, isWarning = false,
                message = "Service temporarily overloaded", embeddedHttpStatus = 503)
        ))
        val result = GenerationErrorClassifier.classify(IllegalStateException("stream failure"), evidence)
        assertEquals(Destination.PROVIDER_FAILURE_LOG,
            ProviderFailureLoggingPolicy.generationDestination(result, evidence, true, true))
    }

    @Test fun localFailuresAndPreDispatchFailuresRemainInErrorLog() {
        val successResponse = ProviderDiagnosticSnapshot("attempt", outerHttpStatus = 200)
        for (code in listOf(GenErrorCode.S2, GenErrorCode.U0, GenErrorCode.N1, GenErrorCode.N4, GenErrorCode.C1)) {
            assertEquals(Destination.ERROR_LOG, ProviderFailureLoggingPolicy.generationDestination(
                GenErrorResult(code, 200), successResponse, true, true))
        }
        assertEquals(Destination.ERROR_LOG, ProviderFailureLoggingPolicy.generationDestination(
            GenErrorResult(GenErrorCode.M1, null), null, false, true))
    }

    @Test fun localParserFailureWithoutHttpEvidenceIsNotProviderFailure() {
        assertFalse(GenErrorResult(GenErrorCode.S2, httpStatus = null).reachedServer())
    }

    @Test fun unknownFailureWithoutHttpEvidenceIsNotProviderFailure() {
        assertFalse(GenErrorResult(GenErrorCode.U0, httpStatus = null).reachedServer())
    }

    @Test fun explicitHttpResponseIsServerEvidenceEvenForParserBucket() {
        assertTrue(GenErrorResult(GenErrorCode.S2, httpStatus = 502).reachedServer())
    }

    @Test fun structuredProviderLimitIsServerEvidenceWithoutScrapedStatus() {
        assertTrue(
            GenErrorResult(
                GenErrorCode.Q1,
                httpStatus = null,
                providerLimit = ProviderLimitKind.QUOTA_OR_SPENDING
            ).reachedServer()
        )
    }
}
