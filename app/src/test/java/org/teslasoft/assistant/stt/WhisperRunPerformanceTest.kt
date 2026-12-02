package org.teslasoft.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhisperRunPerformanceTest {
    @Test fun nativeMeasurementsAreAppendedAsFieldsWithMillisecondsAndAnUnambiguousRetryCount() {
        val result = WhisperNativeResult.read(longArrayOf(0, 0, 17, 900, 10, 20, 30, 40, 50, 60, 3, 1700), "hello")
        assertEquals("hello", result.text)
        assertEquals(900L, result.inferenceMs)
        assertEquals(
            "mel=10ms encode=20ms tokenDecode=30ms batchDecode=40ms promptDecode=50ms " +
                "search=60ms fallbackRetries=3 processCpu=1700ms",
            result.performance.asLogFields()
        )
    }

    @Test fun missingAndUnavailableMeasurementsAreUnknownWhileMeasuredZeroIsPreserved() {
        assertEquals(WhisperRunPerformance(), WhisperRunPerformance.read(longArrayOf(4, -8, 0, 0)))
        val out = WhisperNativeResult.newOutArray()
        assertEquals(WhisperRunPerformance(), WhisperRunPerformance.read(out))
        out[4] = 0
        assertEquals(0L, WhisperRunPerformance.read(out).melMs)
        assertNull(WhisperRunPerformance.read(out).fallbackRetries)
    }

    @Test fun partialMeasurementsSurviveAFailureWithoutTurningItIntoASuccess() {
        val result = WhisperNativeResult.read(longArrayOf(4, -8, 20, 50, 1, 2, 3, 4, 5, 6, 2, 100), null)
        assertEquals(WhisperNativeResult.Status.DECODE_FAILED, result.status)
        assertNull(result.text)
        assertEquals(2L, result.performance.fallbackRetries)
        assertEquals(100L, result.performance.processCpuMs)
    }
}
