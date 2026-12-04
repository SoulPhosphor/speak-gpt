package org.teslasoft.assistant.stt

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Whether background search-model work may run while Whisper records or transcribes (Step 4). */
class WhisperActivityTest {

    private val whisper = WhisperActivity()

    @Test fun recordingAndTranscribingAreBusyAndNothingElseIs() {
        assertFalse(whisper.busy)
        assertTrue(whisper.mayRunBackground())
        whisper.recording(true)
        assertTrue(whisper.busy)
        assertFalse(whisper.mayRunBackground())
        whisper.recording(false)
        assertFalse(whisper.busy)
        whisper.transcribing { assertTrue("busy while transcribing", whisper.busy) }
        assertFalse(whisper.busy)
    }

    @Test fun thereIsNoIdleMomentBetweenRecordingEndingAndTranscribing() {
        val changes = mutableListOf<Boolean>()
        whisper.onChange { changes += whisper.busy }
        whisper.recording(true)
        whisper.transcribing {
            // The engine stops recording inside its transcription.
            whisper.recording(false)
            assertTrue(whisper.busy)
        }
        assertEquals("busy once, idle once", listOf(true, false), changes)
    }

    @Test fun aTranscriptionThatFailsStillEndsTheBusyTime() {
        try {
            whisper.transcribing { throw IllegalStateException("native failure") }
        } catch (_: IllegalStateException) { }
        assertFalse(whisper.busy)
    }

    @Test fun workHeldWhileBusyIsContinuedOnceWhenWhisperBecomesIdle() {
        val continued = AtomicInteger()
        whisper.onIdleAfterHold { continued.incrementAndGet() }
        whisper.recording(true)
        assertFalse(whisper.mayRunBackground())
        assertFalse(whisper.mayRunBackground())
        whisper.recording(false)
        assertEquals(1, continued.get())
        whisper.recording(true)
        whisper.recording(false)
        assertEquals("nothing is started when nothing waited", 1, continued.get())
    }

    @Test fun nothingIsContinuedWhileATranscriptionStillRuns() {
        val continued = AtomicInteger()
        whisper.onIdleAfterHold { continued.incrementAndGet() }
        whisper.recording(true)
        assertFalse(whisper.mayRunBackground())
        whisper.transcribing {
            whisper.recording(false)
            assertEquals(0, continued.get())
        }
        assertEquals(1, continued.get())
    }

    @Test fun aBackgroundThreadWaitsUntilWhisperIsIdle() {
        whisper.recording(true)
        val done = CountDownLatch(1)
        Thread {
            whisper.awaitIdle()
            done.countDown()
        }.apply { isDaemon = true; start() }
        assertFalse(done.await(100, TimeUnit.MILLISECONDS))
        whisper.recording(false)
        assertTrue(done.await(5, TimeUnit.SECONDS))
    }

    @Test fun aListenerThatFailsNeverBreaksVoice() {
        val after = AtomicInteger()
        whisper.onChange { throw IllegalStateException("listener") }
        whisper.onChange { after.incrementAndGet() }
        whisper.recording(true)
        whisper.recording(false)
        assertEquals(2, after.get())
        assertFalse(whisper.busy)
    }

    @Test fun holdingTheSearchModelKeepsBackgroundWorkWaitingBetweenTurnsAndContinuesItWhenLifted() {
        val continued = AtomicInteger()
        whisper.onIdleAfterHold { continued.incrementAndGet() }
        whisper.holdSearchModel(true)
        assertTrue(whisper.searchModelHold)
        assertFalse("not Whisper itself", whisper.whisperActive)
        assertFalse(whisper.mayRunBackground())
        whisper.recording(true); whisper.recording(false)
        assertTrue("Whisper idle again, but the hold continues", whisper.busy)
        assertEquals(0, continued.get())
        whisper.holdSearchModel(false)
        assertFalse(whisper.busy)
        assertEquals(1, continued.get())
    }

    @Test fun whisperGoingIdleDuringAHoldIsStillReported() {
        val active = mutableListOf<Boolean>()
        whisper.onChange { active += whisper.whisperActive }
        whisper.holdSearchModel(true)
        whisper.recording(true)
        whisper.recording(false)
        assertEquals(listOf(false, true, false), active)
    }

    @Test fun roomIsMadeBeforeATranscriptionAndCheckedAfterIt() {
        val events = mutableListOf<String>()
        whisper.onTranscription(
            starting = { events += "starting busy=${whisper.whisperActive}" },
            ended = { events += "ended busy=${whisper.whisperActive}" })
        whisper.transcribing { events += "transcribing" }
        assertEquals(listOf("starting busy=false", "transcribing", "ended busy=false"), events)
    }
}
