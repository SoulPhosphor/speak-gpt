package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import org.teslasoft.assistant.R

class HandsFreePhaseTest {
    @Test fun transcriptionHasItsOwnStateEvenWhileTheRecordingFlagIsStillBeingCleared() {
        assertEquals(HandsFreePhase.TRANSCRIBING, HandsFreePhase.of(
            readingAloud = false, hearingUser = true, turnInProgress = true, transcribing = true))
        assertEquals(HandsFreePhase.TRANSCRIBING, HandsFreePhase.of(
            readingAloud = false, hearingUser = false, turnInProgress = false, transcribing = true))
        assertEquals(R.string.hands_free_state_transcribing,
            HandsFreeNotificationText.titleRes(HandsFreePhase.TRANSCRIBING))
    }

    @Test fun transcriptionWinsUntilItFinishesThenReadbackAndTheNextPhaseCanShow() {
        // The actual transcription takes priority while an old readback flag
        // settles; once transcription ends, an active readback shows Reading.
        assertEquals(HandsFreePhase.TRANSCRIBING, HandsFreePhase.of(
            readingAloud = true, hearingUser = false, turnInProgress = true, transcribing = true))
        assertEquals(HandsFreePhase.READING, HandsFreePhase.of(
            readingAloud = true, hearingUser = false, turnInProgress = true, transcribing = false))
        assertEquals(HandsFreePhase.GENERATING, HandsFreePhase.of(
            readingAloud = false, hearingUser = false, turnInProgress = true, transcribing = false))
        assertEquals(HandsFreePhase.LISTENING, HandsFreePhase.of(
            readingAloud = false, hearingUser = true, turnInProgress = false, transcribing = false))
    }
}
