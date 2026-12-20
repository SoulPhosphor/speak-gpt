package org.teslasoft.assistant.conversation.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchModelVoiceYieldTest {

    private var available = 3_000L
    private var lowMemory = false
    private var working: Long? = 690
    private var searchSize: Long? = 300
    private var loaded = true
    private var held = false
    private var limited = false
    private var unloads = 0
    private var reloads = 0
    private val notes = ArrayList<String>()

    private val yielder = SearchModelVoiceYield(
        memory = { SearchModelVoiceYield.Reading(available, lowMemory) },
        whisperWorkingMb = { working },
        searchModelMb = { searchSize },
        searchModelLoaded = { loaded },
        unload = { unloads++; loaded = false },
        reload = { reloads++; if (!held) loaded = true },
        hold = { held = it },
        report = { notes += it },
        limitedChanged = { limited = it }
    )

    private fun turn() { yielder.transcriptionStarting(); yielder.transcriptionEnded() }

    @Test fun coldWhisperAndAudioNeedMoreRoomThanTheAlreadyLoadedWeights() {
        available = 900
        yielder.transcriptionStarting(693)
        assertEquals(0, unloads)
        yielder.transcriptionStarting(1159)
        yielder.transcriptionStarting(1159)
        assertEquals(1, unloads)
        yielder.transcriptionEnded()
        assertEquals(1, reloads)
    }

    @Test fun enoughMemoryChangesNothing() {
        yielder.handsFreeStarted(this)
        repeat(3) { turn() }
        assertEquals(0, unloads)
        assertTrue(notes.isEmpty())
    }

    @Test fun slightlyUnderAGigabyteIsNotPressureWhenWhispersWorkingMemoryFits() {
        available = 900
        yielder.handsFreeStarted(this)
        repeat(3) { turn() }
        assertEquals("no unload and reload every turn", 0, unloads)
    }

    @Test fun outsideHandsFreeTheModelMakesRoomAndComesBackRightAfter() {
        available = 500
        yielder.transcriptionStarting()
        assertEquals(1, unloads)
        assertFalse("no hold outside Hands-Free", held)
        assertFalse(limited)
        yielder.transcriptionEnded()
        assertEquals(1, reloads)
        assertTrue(loaded)
        assertEquals("Search model unloaded during voice transcription: free=500MB lowMemory=false trim=none", notes.single())
    }

    @Test fun androidsLowMemoryOrACriticalTrimIsPressureEvenWithoutAMeasuredWhisperModel() {
        working = null
        available = 100
        turn()
        assertEquals("free memory alone is not used for an unmeasured model", 0, unloads)
        lowMemory = true
        turn()
        assertEquals(1, unloads)
        lowMemory = false
        yielder.trimmed("RUNNING_CRITICAL", critical = true)
        turn()
        assertEquals(2, unloads)
        assertTrue(notes.last().endsWith("trim=RUNNING_CRITICAL"))
        turn()
        assertEquals("a trim counts once, for the next transcription only", 2, unloads)
    }

    @Test fun inHandsFreeTheModelStaysOffAndMemoryFunctionsAreLimitedUntilTheConversationEnds() {
        val session = Any()
        yielder.handsFreeStarted(session)
        available = 500
        yielder.transcriptionStarting()
        assertTrue(held); assertTrue(limited); assertTrue(yielder.limited())
        assertEquals(1, unloads)
        yielder.transcriptionEnded()
        repeat(3) { turn() }
        assertEquals("never unloaded again, never reloaded", 1, unloads)
        assertEquals(0, reloads)
        yielder.handsFreeEnded(session)
        assertFalse(held); assertFalse(limited)
        assertEquals(1, reloads)
        assertTrue(loaded)
    }

    @Test fun itComesBackAfterTwoTurnsInARowWithRoomForBoth() {
        yielder.handsFreeStarted(this)
        available = 500
        turn()
        assertTrue(held)
        available = 1_000 // a game was closed: room for 690 + 300
        turn()
        assertTrue("one roomy turn could be a blip", held)
        available = 900
        turn()
        assertTrue("the count starts again after a tight turn", held)
        available = 1_000
        turn(); assertTrue(held)
        turn()
        assertFalse("two roomy turns in a row bring it back", held)
        assertFalse(limited)
        assertEquals(1, reloads)
        assertTrue(loaded)
        // It can be unloaded and come back again in the same conversation.
        available = 400
        turn()
        assertTrue(held)
        assertEquals(2, unloads)
        available = 2_000
        turn(); turn()
        assertFalse(held)
        assertEquals(2, reloads)
    }

    @Test fun withoutBothMeasurementsItWaitsForTheConversationToEnd() {
        yielder.handsFreeStarted(this)
        lowMemory = true
        turn()
        lowMemory = false
        searchSize = null
        available = 10_000
        repeat(4) { turn() }
        assertTrue(held)
        searchSize = 300; working = null
        repeat(4) { turn() }
        assertTrue(held)
        yielder.handsFreeEnded(this)
        assertFalse(held)
    }

    @Test fun androidsLowMemoryFlagIsNeverARoomyTurn() {
        yielder.handsFreeStarted(this)
        lowMemory = true
        turn()
        available = 10_000
        repeat(4) { turn() }
        assertTrue(held)
    }

    @Test fun nothingHappensWhenTheSearchModelIsNotLoaded() {
        loaded = false
        available = 10
        lowMemory = true
        yielder.handsFreeStarted(this)
        repeat(2) { turn() }
        assertEquals(0, unloads)
        assertFalse(held)
        assertTrue(notes.isEmpty())
    }

    @Test fun aConversationEndingDuringATranscriptionBringsItBackOnce() {
        yielder.handsFreeStarted(this)
        available = 500
        yielder.transcriptionStarting()
        yielder.handsFreeEnded(this)
        assertFalse(held)
        yielder.transcriptionEnded()
        assertEquals(1, reloads)
    }
}
