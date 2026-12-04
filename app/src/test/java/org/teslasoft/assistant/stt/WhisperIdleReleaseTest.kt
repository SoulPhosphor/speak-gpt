package org.teslasoft.assistant.stt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhisperIdleReleaseTest {

    /** Tasks scheduled but not yet run; the test runs them when time passes. */
    private val pending = ArrayList<Pair<Long, () -> Unit>>()
    private var releases = 0
    private val idle = WhisperIdleRelease(WhisperIdleRelease.IDLE_MILLIS,
        schedule = { delay, task ->
            val entry = delay to task
            pending += entry
            ({ pending.remove(entry); Unit })
        },
        release = { releases++ })

    private fun timePasses() = pending.toList().also { pending.clear() }.forEach { it.second() }

    @Test fun theModelIsFreedFiveMinutesAfterAVoiceTypingTranscriptionEnds() {
        idle.whisperActiveChanged(true)
        assertFalse("never while Whisper records or transcribes", idle.waiting())
        idle.whisperActiveChanged(false)
        assertEquals(5L * 60_000L, pending.single().first)
        timePasses()
        assertEquals(1, releases)
        assertFalse(idle.waiting())
    }

    @Test fun aNewRecordingBeforeTheFiveMinutesKeepsTheModel() {
        idle.whisperActiveChanged(true); idle.whisperActiveChanged(false)
        val stale = pending.single().second
        idle.whisperActiveChanged(true)
        assertTrue("the wait was stopped", pending.isEmpty())
        stale()
        assertEquals("a wait that was stopped never frees the model", 0, releases)
        idle.whisperActiveChanged(false)
        timePasses()
        assertEquals(1, releases)
    }

    @Test fun whisperStaysLoadedForTheWholeHandsFreeConversation() {
        val session = Any()
        idle.handsFreeStarted(session)
        // Listening, transcribing, then waiting for the reply and hearing it read aloud.
        idle.whisperActiveChanged(true); idle.whisperActiveChanged(false)
        assertFalse("no wait while the conversation runs, between turns too", idle.waiting())
        idle.handsFreeStarted(session)
        assertFalse(idle.waiting())
        idle.handsFreeEnded(session)
        assertTrue("the wait starts when the conversation ends", idle.waiting())
        timePasses()
        assertEquals(1, releases)
    }

    @Test fun theWaitStartsOnlyWhenTheLastConversationEnds() {
        val a = Any(); val b = Any()
        idle.handsFreeStarted(a); idle.handsFreeStarted(b)
        idle.handsFreeEnded(a)
        assertFalse(idle.waiting())
        idle.handsFreeEnded(b)
        assertTrue(idle.waiting())
    }

    @Test fun aConversationStartingDuringTheWaitStopsIt() {
        idle.whisperActiveChanged(true); idle.whisperActiveChanged(false)
        val stale = pending.single().second
        idle.handsFreeStarted(Any())
        stale()
        assertEquals(0, releases)
    }
}
