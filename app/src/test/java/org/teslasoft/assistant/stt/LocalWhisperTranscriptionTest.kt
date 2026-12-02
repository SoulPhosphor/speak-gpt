package org.teslasoft.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalWhisperTranscriptionTest {

    private fun out(status: Long, code: Long = 0, build: Long = 0, inference: Long = 0) =
        longArrayOf(status, code, build, inference)

    private fun failureOf(result: WhisperNativeResult) =
        LocalWhisperFailure.fromNative(result, "small.en", 4000, "beam(5)", 3)

    @Test fun aSuccessKeepsItsTextEvenWhenEmpty() {
        val ok = WhisperNativeResult.read(out(0, build = 21, inference = 900), " hello")
        assertEquals(WhisperNativeResult.Status.SUCCESS, ok.status)
        assertEquals(" hello", ok.text)
        assertEquals(21L, ok.stateBuildMs)
        assertEquals(900L, ok.inferenceMs)
        assertNull(failureOf(ok))

        val empty = WhisperNativeResult.read(out(0), "")
        assertEquals(WhisperNativeResult.Status.SUCCESS, empty.status)
        assertEquals("", empty.text)
    }

    @Test fun everyNativeStatusIsReadAsItsOwnOutcome() {
        val cases = mapOf(
            1L to "aborted",
            2L to "state-build-failed",
            3L to "memory-allocation-failed",
            4L to "decode-failed"
        )
        for ((status, outcome) in cases) {
            val result = WhisperNativeResult.read(out(status, code = if (status == 2L) 0 else -8), null)
            assertNull(result.text)
            assertEquals(outcome, failureOf(result)!!.outcome)
        }
    }

    @Test fun aResultThatCannotBeReadIsAFailureNeverAnEmptyTranscript() {
        // Text missing from a reported success, or an unknown status.
        assertEquals("decode-failed", failureOf(WhisperNativeResult.read(out(0), null))!!.outcome)
        assertEquals("decode-failed", failureOf(WhisperNativeResult.read(out(99), "text"))!!.outcome)
        assertNull(WhisperNativeResult.read(out(99), "text").text)
    }

    @Test fun theDetailNamesTheTechnicalCauseAndCode() {
        val build = failureOf(WhisperNativeResult.read(out(2), null))!!
        assertEquals("whisper_init_state returned null; transcription did not start", build.detail)
        assertNull(build.whisperCode)

        val memory = failureOf(WhisperNativeResult.read(out(3, code = -7), null))!!
        assertEquals(-7, memory.whisperCode)
        assertEquals("whisper_full returned -7: the attention cache could not be allocated", memory.detail)

        val decode = failureOf(WhisperNativeResult.read(out(4, code = -8), null))!!
        assertEquals("whisper_full returned -8", decode.detail)
        assertEquals(
            "the native transcription returned no result",
            failureOf(WhisperNativeResult.read(out(4), null))!!.detail
        )

        val aborted = failureOf(WhisperNativeResult.read(out(1, code = -6), null))!!
        assertEquals("whisper_full returned -6 after the transcription was asked to stop", aborted.detail)
    }

    @Test fun aThrownNativeCallNamesItsErrorClass() {
        val failure = LocalWhisperFailure(
            kind = LocalWhisperFailure.Kind.NATIVE_ERROR, whisperCode = null,
            errorClass = "UnsatisfiedLinkError", modelId = "small.en", audioMs = 1, decoder = "greedy",
            stateBuildMs = 0, turn = 1
        )
        assertEquals("native-error-UnsatisfiedLinkError", failure.outcome)
        assertEquals("the native transcription call threw UnsatisfiedLinkError", failure.detail)
    }

    @Test fun theStatusCodesMatchTheNativeEnum() {
        // loaded_whisper_model.h: Success 0, Aborted 1, StateBuildFailed 2,
        // MemoryAllocationFailed 3, DecodeFailed 4.
        assertEquals(
            listOf(0L, 1L, 2L, 3L, 4L),
            listOf(
                WhisperNativeResult.Status.SUCCESS, WhisperNativeResult.Status.ABORTED,
                WhisperNativeResult.Status.STATE_BUILD_FAILED,
                WhisperNativeResult.Status.MEMORY_ALLOCATION_FAILED,
                WhisperNativeResult.Status.DECODE_FAILED
            ).map { it.code }
        )
        assertEquals(12, WhisperNativeResult.RESULT_SIZE)
    }
}
