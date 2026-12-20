package org.teslasoft.assistant.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.activities.recoveredDraft
import org.teslasoft.assistant.stt.LocalWhisperFailure

class LocalWhisperFailureReportTest {

    private fun failure(kind: LocalWhisperFailure.Kind, code: Int? = null) = LocalWhisperFailure(
        kind = kind, whisperCode = code, errorClass = null, modelId = "small.en",
        audioMs = 4210, decoder = "beam(5)", stateBuildMs = 14, turn = 3
    )

    @Test fun memoryFailuresGetTheMemoryMessageAndEveryOtherFailureTheFinishMessage() {
        assertEquals(
            R.string.local_whisper_transcription_failed_memory,
            LocalWhisperFailureReport.messageRes(LocalWhisperFailure.Kind.STATE_BUILD_FAILED)
        )
        assertEquals(
            R.string.local_whisper_transcription_failed_memory,
            LocalWhisperFailureReport.messageRes(LocalWhisperFailure.Kind.MEMORY_ALLOCATION_FAILED)
        )
        for (kind in listOf(
            LocalWhisperFailure.Kind.ABORTED,
            LocalWhisperFailure.Kind.DECODE_FAILED,
            LocalWhisperFailure.Kind.NATIVE_ERROR
        )) {
            assertEquals(
                R.string.local_whisper_transcription_failed_other,
                LocalWhisperFailureReport.messageRes(kind)
            )
        }
    }

    @Test fun theErrorLogEntryIsOneLineWithTheCauseTheCodeAndWhatHappened() {
        val entry = LocalWhisperFailureReport.errorLogEntry(
            failure(LocalWhisperFailure.Kind.STATE_BUILD_FAILED),
            LocalWhisperFailureReport.Mode.PUSH_TO_TALK
        )
        assertEquals(
            "On-device transcription failed: outcome=state-build-failed whisperCode=none " +
                "detail=\"whisper_init_state returned null; transcription did not start\" " +
                "model=small.en decoder=beam(5) audio=4210ms stateBuild=14ms turn=3 " +
                "mode=push-to-talk; the failure pop-up was shown",
            entry
        )
        assertFalse(entry.contains('\n'))
    }

    @Test fun handsFreeEntriesSayTheConversationStopped() {
        val entry = LocalWhisperFailureReport.errorLogEntry(
            failure(LocalWhisperFailure.Kind.DECODE_FAILED, -8),
            LocalWhisperFailureReport.Mode.HANDS_FREE
        )
        assertEquals(
            "On-device transcription failed: outcome=decode-failed whisperCode=-8 " +
                "detail=\"whisper_full returned -8\" model=small.en decoder=beam(5) audio=4210ms " +
                "stateBuild=14ms turn=3 mode=hands-free; the hands-free conversation was stopped",
            entry
        )
        assertEquals(
            "on-device transcription failed: decode-failed",
            LocalWhisperFailureReport.handsFreeStopReason(failure(LocalWhisperFailure.Kind.DECODE_FAILED, -8))
        )
    }

    @Test fun pressureBeforeDecodeIsNotANativeException() {
        val stopped = failure(LocalWhisperFailure.Kind.NATIVE_ERROR).copy(
            preparationFailure="low-memory-601-need-696-decode")
        assertEquals(R.string.local_whisper_transcription_failed_memory,
            LocalWhisperFailureReport.messageRes(stopped))
        assertFalse(stopped.detail.contains("threw"))
        assertEquals("low-memory-601-need-696-decode",stopped.outcome)
    }

    @Test fun retryDistinguishesMemoryFailuresAndPreservesExistingDrafts() {
        val failed = failure(LocalWhisperFailure.Kind.NATIVE_ERROR)
        for (reason in listOf(failed.copy(preparationFailure = "low-memory-210-need-719-decode"),
            failed.copy(errorClass = "OutOfMemoryError"),
            failure(LocalWhisperFailure.Kind.STATE_BUILD_FAILED))) {
            assertEquals(R.string.local_whisper_retry_memory, LocalWhisperFailureReport.retryMessageRes(reason))
        }
        assertEquals(R.string.local_whisper_retry_other, LocalWhisperFailureReport.retryMessageRes(failed))
        assertEquals("first second", recoveredDraft("first", "second"))
        assertEquals("first\nsecond", recoveredDraft("first\n", "second"))
        assertEquals("second", recoveredDraft(null, "second"))
    }
}
