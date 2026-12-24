package org.teslasoft.assistant.stt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.voice.SearchModelVoiceYield
import org.teslasoft.assistant.conversation.voice.VoiceMemoryRelief

class SpeechWindowsTest {
    private val second = SpeechWindows.SECOND
    private fun recording(seconds: Int) = RecordingSamples().apply {
        repeat(seconds) { append(ShortArray(second) { 500 }, second) }
    }

    private fun piece(text: String, vararg times: Int): SpeechWindows.Piece {
        val positions = IntArray(2048)
        Regex("\\S+").findAll(text).forEachIndexed { i, match ->
            positions[i * 2] = text.substring(0,match.range.last + 1).toByteArray(Charsets.UTF_8).size
            positions[i * 2 + 1] = times[i] * 100
        }
        return checkNotNull(SpeechWindows.Piece.from(text, positions, 0))
    }

    @Test fun aPeriodIsNotAStopAndTheLastReadIsIncluded() = runBlocking {
        val audio = recording(29)
        val session = SpeechWindows()
        assertNull(session.process(audio, false) { _, _ ->
            piece("No no do not call Sam", 2, 3, 25, 26, 27, 28)
        })
        audio.append(shortArrayOf(42), 1)
        val text = session.process(audio, true) { pcm, start ->
            assertEquals(25 * second, start)
            assertEquals(42, pcm.last().toInt())
            piece("Do not call Sam.", 25, 26, 27, 28)
        }
        assertEquals("No no do not call Sam.", text)
    }

    @Test fun mismatchedNumbersNegationOrLocationKeepTheWholeRecording() = runBlocking {
        for (other in listOf("I did call 14", "I did not call 40", "I did not call 14")) {
            val audio = recording(30)
            val session = SpeechWindows()
            session.process(audio, false) { _, _ -> piece("I did not call 14", 25, 26, 27, 27, 28) }
            assertNull(session.process(audio, true) { _, _ -> piece(other, 26, 27, 28, 28, 29) })
            assertEquals("uncertain-join", session.failure)
            assertArrayEquals(ShortArray(30 * second) { 500 }, audio.consolidate())
        }
    }

    @Test fun pauseAndContinuousSpeechHaveBoundedWindows() = runBlocking {
        for (seconds in listOf(5, 300, 420)) {
            val audio = RecordingSamples()
            val session = SpeechWindows()
            var runs = 0
            val decode: suspend (ShortArray, Int) -> SpeechWindows.Piece = { pcm, start ->
                assertTrue(pcm.size <= SpeechWindows.WINDOW)
                val at = start / second
                val end = at + pcm.size / second
                runs++
                piece((at until end).joinToString(" ") { "word$it" }, *(at until end).toList().toIntArray())
            }
            repeat(seconds) { s ->
                audio.append(ShortArray(second) { if (s == 25) 0 else 500 }, second)
                session.process(audio, false, decode)
                if (s == 28) assertTrue(session.through in 26 * second until 27 * second)
            }
            if (seconds == 5) {
                assertEquals(0, runs)
                continue
            }
            assertTrue(runs > 1)
            val joined = session.process(audio, true, decode)
            assertEquals((0 until seconds).joinToString(" ") { "word$it" }, joined)
            assertEquals(audio.count, session.through)
        }
    }

    @Test fun cancellationCannotCommitAndRestartUsesFreshState() = runBlocking {
        val audio = recording(29)
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val old = SpeechWindows()
        val job = launch {
            old.process(audio, false) { _, _ ->
                entered.complete(Unit)
                release.await()
                piece("old", 0)
            }
        }
        entered.await()
        job.cancelAndJoin()
        assertEquals(0, old.through)
        val next = SpeechWindows()
        next.process(audio, false) { _, _ -> piece("next", 0) }
        assertEquals("next", next.process(audio, true) { _, _ -> error("duplicate decode") })
    }

    @Test fun pressureAndFailureNeverPublishAPrefix() = runBlocking {
        val audio = recording(59)
        val slow = SpeechWindows()
        assertNull(slow.process(audio, false) { _, _ -> error("too far behind") })
        assertEquals("backlog", slow.failure)
        val broken = SpeechWindows()
        val turn = recording(30)
        broken.process(turn, false) { _, _ -> piece("partial", 0) }
        assertNull(broken.process(turn, true) { _, _ -> null })
        assertEquals("no-alignment", broken.failure)
        assertEquals(30 * second, turn.count)
        assertEquals(693L, VoiceMemoryRelief.requiredMb(690, 0, SpeechWindows.WINDOW))
        assertEquals(1159L, VoiceMemoryRelief.requiredMb(690, 466, SpeechWindows.WINDOW))
    }

    @Test fun aQuietStartAvoidsCuttingTheFirstWord() = runBlocking {
        val samples = ShortArray(29*second) { 500 }
        samples.fill(0, 24*second, 24*second+second/4)
        val audio = RecordingSamples().apply { append(samples,samples.size) }
        val session = SpeechWindows()
        session.process(audio,false) { _,_ -> piece("she saw it coming",25,26,27,28) }
        assertTrue(session.nextStart in 24*second..24*second+second/4)
        assertEquals(29*second,session.through)
    }

    @Test fun alignedWordsCanTolerateOneDriftingEdgeButNeverAChangedWord() = runBlocking {
        for (word in listOf("can","cannot","can’t")) {
            val audio = recording(30)
            val session = SpeechWindows()
            session.process(audio,false) { _,_ -> piece("Wait. We can do this",1,24,26,27,28) }
            val text = session.process(audio,true) { _,_ -> piece("We $word do this.",25,26,27,28) }
            if (word == "can") assertEquals("Wait. We can do this.",text)
            else assertNull(text)
        }
    }

    @Test fun coldLoadAndDecodeUseSeparateReadings() {
        assertEquals(866L,VoiceMemoryRelief.stageNeedMb(690,466,983040,false,400))
        assertEquals(696L,VoiceMemoryRelief.stageNeedMb(690,466,983040,true,400))
        assertTrue(VoiceMemoryRelief.stageNeedMb(690,466,983040,false,700) > 1093)
    }

    @Test fun loadedFinalDecodeIsNotRefusedByTheSpeculativeEstimate() {
        val samples = 311040 * 16
        val need = VoiceMemoryRelief.stageNeedMb(690, 466, samples, true, 216)
        assertEquals(719L, need)
        for (available in listOf(697L, 599L)) {
            val reading = SearchModelVoiceYield.Reading(available, false, 216)
            assertFalse(VoiceMemoryRelief.shouldDefer(reading, need, duringCapture = false))
            assertTrue(VoiceMemoryRelief.shouldDefer(reading, need, duringCapture = true))
        }
        val pressure = SearchModelVoiceYield.Reading(210, true, 216)
        assertTrue(VoiceMemoryRelief.shouldDefer(pressure, need, duringCapture = false))
        val cold = VoiceMemoryRelief.stageNeedMb(690, 466, samples, false, 216)
        assertTrue(VoiceMemoryRelief.shouldDefer(SearchModelVoiceYield.Reading(599, false, 216),
            cold, duringCapture = true))
        assertFalse(VoiceMemoryRelief.shouldDefer(SearchModelVoiceYield.Reading(599, false, 216),
            cold, duringCapture = false))
    }

    @Test fun fourthWindowCanRecoverWithoutRepeatingTheFirstThreeOrLosingTheTail() = runBlocking {
        val audio = RecordingSamples()
        val session = SpeechWindows()
        val starts = mutableListOf<Int>()
        val decode: suspend (ShortArray, Int) -> SpeechWindows.Piece = { pcm, start ->
            val at = start / second
            starts += at
            val times = at until at + pcm.size / second
            val words = times.joinToString(" ") { if (at == 75 && it == at) "clipped" else "word$it" }
            piece(words, *times.toList().toIntArray())
        }
        repeat(311) {
            audio.append(ShortArray(second) { 500 }, second)
            assertNull(session.process(audio, false, decode))
        }
        assertEquals(listOf(0, 25, 50, 75, 71), starts.take(5))
        assertTrue(session.through > 290 * second)
        assertEquals((0 until 311).joinToString(" ") { "word$it" }, session.process(audio, true, decode))
        assertEquals(audio.count, session.through)
    }

    @Test fun aSecondDisagreementRequiresTheUntouchedOriginal() = runBlocking {
        val session = SpeechWindows()
        val audio = recording(54)
        var attempts = 0
        session.process(audio, false) { _, start ->
            attempts++
            if (start == 0) piece("Please do not call 14", 1, 25, 26, 27, 28)
            else piece("do not call 40", 25, 26, 27, 28)
        }
        assertEquals(3, attempts)
        assertEquals("uncertain-join", session.failure)
        assertNull(session.process(audio, true) { _, _ -> error("no partial result") })
        assertArrayEquals(ShortArray(54 * second) { 500 }, audio.consolidate())
    }

    @Test fun pressureDefersOnlyThePendingRangeAndStopFinishesIt() = runBlocking {
        var stopping = false
        val session = SpeechWindows { stopping }
        val audio = recording(54)
        session.process(audio, false) { _, start ->
            if (start == 0) piece("Wait do not call Sam", 1, 25, 26, 27, 28)
            else {
                session.deferWindow()
                null
            }
        }
        assertNull(session.failure)
        assertEquals(29 * second, session.through)
        stopping = true
        session.process(audio, false) { _, _ -> error("no early work after Stop") }
        val result = session.process(audio, true) { _, start ->
            assertEquals(25 * second, start)
            piece("do not call Sam twice.", 25, 26, 27, 28, 51)
        }
        assertEquals("Wait do not call Sam twice.", result)
    }

    @Test fun anExtraWordInTheMiddleOfTheOverlapCannotSlipPastMatchingWords() = runBlocking {
        val session = SpeechWindows()
        val audio = recording(30)
        session.process(audio, false) { _, _ ->
            piece("do not ever call Sam", 25, 26, 27, 27, 28)
        }
        assertNull(session.process(audio, true) { _, _ -> piece("ever call Sam today", 27, 27, 28, 29) })
        assertEquals("uncertain-join", session.failure)
    }

    @Test fun cancellingTheRepairCannotCommitTheFailedJoin() = runBlocking {
        val session = SpeechWindows()
        val audio = recording(54)
        val started = CompletableDeferred<Unit>()
        val job = launch {
            session.process(audio, false) { _, start ->
                when (start / second) {
                    0 -> piece("Wait do not call Sam", 1, 25, 26, 27, 28)
                    25 -> piece("call Sam now", 27, 28, 29)
                    else -> {
                        started.complete(Unit)
                        kotlinx.coroutines.awaitCancellation()
                    }
                }
            }
        }
        kotlinx.coroutines.withTimeout(5000) { started.await() }
        job.cancelAndJoin()
        assertEquals(1, session.windows)
        assertEquals(29 * second, session.through)
        assertEquals(54 * second, audio.count)
    }

    @Test fun aFailedTurnKeepsOneExactRecordingBeforeAndAfterConsolidation() = runBlocking {
        val input = ShortArray(311040 * 16) { (it % 65536 - 32768).toShort() }
        val blocks = RecordingSamples()
        for (start in input.indices step 7680) {
            val block = input.copyOfRange(start, minOf(input.size, start + 7680))
            blocks.append(block, block.size)
        }
        val turn = StoppedRecording(blocks, 2, 5280)
        assertEquals(input.size, turn.count)
        val first = turn.samples()
        assertEquals(0, blocks.count)
        assertArrayEquals(input, first)
        assertSame(first, turn.samples())
        assertEquals(input.size, turn.count)
        assertEquals(2, turn.turn)
        assertEquals(5280L, turn.silenceMs)
    }

    // Both normal and shifted reads clip the first word. Only the two-window
    // pass sees the intact phrase, including the earlier accepted boundary.
    private fun pairedPiece(start: Int, length: Int, seam: Int, damage: Int? = null): SpeechWindows.Piece {
        val times = start until start + length
        val text = times.joinToString(" ") { t ->
            when {
                t == damage -> "changed"
                t == seam && start >= seam - 4 -> "scription"
                t == seam -> "transcription"
                else -> "word$t"
            }
        }
        return piece(text, *times.toList().toIntArray())
    }

    @Test fun pairRepairsOnlyTheNeighborsAndContinuesToTheLastSample() = runBlocking {
        for (seam in listOf(25, 75)) {
            val audio = RecordingSamples()
            val session = SpeechWindows()
            val calls = mutableListOf<Pair<Int, Int>>()
            val decode: suspend (ShortArray, Int) -> SpeechWindows.Piece = { pcm, offset ->
                val start = offset / second
                val length = pcm.size / second
                calls.add(start to length)
                pairedPiece(start, length, seam)
            }
            repeat(204) {
                audio.append(ShortArray(second) { 500 }, second)
                session.process(audio, false, decode)
            }
            val text = session.process(audio, true, decode)
            assertEquals(pairedPiece(0, 204, seam).text, text)
            assertEquals(listOf((seam - 25) to 54), calls.filter { it.second > 29 })
            assertEquals(1, calls.count { it == (0 to 29) })
            assertEquals(audio.count, session.through)
        }
    }

    @Test fun damagedPairMustNeverReplaceTheVerifiedPrefixOrLoseTheTail() = runBlocking {
        for (damage in listOf(25, 50, 78)) {
            val audio = recording(54)
            val session = SpeechWindows()
            val decode: suspend (ShortArray, Int) -> SpeechWindows.Piece = { pcm, offset ->
                pairedPiece(offset / second, pcm.size / second, 50,
                    if (pcm.size > SpeechWindows.WINDOW) damage else null)
            }
            session.process(audio, false, decode)
            audio.append(ShortArray(25 * second) { 500 }, 25 * second)
            session.process(audio, false, decode)
            assertEquals("uncertain-join", session.failure)
            assertNull(session.process(audio, true, decode))
            assertEquals(79 * second, audio.count)
        }
    }

    @Test fun aFailedLastJoinAtStopOnlyReplaysTheLastTwoWindows() = runBlocking {
        val audio = recording(54)
        val session = SpeechWindows()
        session.process(audio, false) { pcm, start -> pairedPiece(start / second, pcm.size / second, 50) }
        audio.append(ShortArray(16 * second) { 500 }, 16 * second)
        val calls = mutableListOf<Int>()
        val text = session.process(audio, true) { pcm, start ->
            calls.add(start / second)
            pairedPiece(start / second, pcm.size / second, 50)
        }
        assertEquals(listOf(50, 25), calls)
        assertEquals(pairedPiece(0, 70, 50).text, text)
    }

    @Test fun speechArrivingDuringThePairIsIncludedWithoutRestarting() = runBlocking {
        val audio = recording(54)
        val session = SpeechWindows()
        var pairs = 0
        val decode: suspend (ShortArray, Int) -> SpeechWindows.Piece = { pcm, start ->
            if (pcm.size > SpeechWindows.WINDOW) {
                pairs++
                audio.append(ShortArray(60 * second) { 500 }, 60 * second)
            }
            pairedPiece(start / second, pcm.size / second, 25)
        }
        session.process(audio, false, decode)
        assertEquals(1, pairs)
        assertEquals(pairedPiece(0, 114, 25).text, session.process(audio, true, decode))
        assertEquals(audio.count, session.through)
    }

    @Test fun cancellingThePairDoesNotPublishIt() = runBlocking {
        val session = SpeechWindows()
        val audio = recording(54)
        val entered = CompletableDeferred<Unit>()
        val job = launch {
            session.process(audio, false) { pcm, start ->
                if (pcm.size > SpeechWindows.WINDOW) {
                    entered.complete(Unit)
                    kotlinx.coroutines.awaitCancellation()
                }
                pairedPiece(start / second, pcm.size / second, 25)
            }
        }
        kotlinx.coroutines.withTimeout(5000) { entered.await() }
        job.cancelAndJoin()
        assertEquals(1, session.windows)
        assertEquals(29 * second, session.through)
        assertEquals(54 * second, audio.count)
    }

    @Test fun splicePreservesEarlierPeriodAndDropsColdStartCapitalOrLeadingPunctuation() = runBlocking {
        // Window 1 has full left context and places a period after "work."
        // Window 2 starts cold with stray leading ellipsis and omits the period.
        val audio = recording(30)
        val session = SpeechWindows()
        session.process(audio, false) { _, _ ->
            piece("We finished the work. Then we went to the store", 1, 2, 25, 25, 26, 26, 27, 27, 28, 28)
        }
        val text = session.process(audio, true) { _, _ ->
            piece("... The work then we went to the store and bought milk.", 25, 25, 25, 26, 26, 27, 27, 28, 28, 29, 29, 29)
        }
        assertEquals("We finished the work. Then we went to the store and bought milk.", text)
    }

    @Test fun spliceKeepsPeriodFromLaterWindowWhenEarlierWindowEndedMidSentence() = runBlocking {
        // Window 1 ended right after "milk" without seeing the next sentence;
        // Window 2 saw the pause and placed the period after "milk."
        val audio = recording(30)
        val session = SpeechWindows()
        session.process(audio, false) { _, _ ->
            piece("I went to the store and bought milk", 1, 2, 25, 26, 26, 27, 28, 28)
        }
        val text = session.process(audio, true) { _, _ ->
            piece("To the store and bought milk. Then we drove home.", 25, 26, 26, 27, 28, 28, 29, 29, 29, 29)
        }
        assertEquals("I went to the store and bought milk. Then we drove home.", text)
    }

    @Test fun curlyAndStraightApostrophesMatchAcrossOverlap() = runBlocking {
        val audio = recording(30)
        val session = SpeechWindows()
        session.process(audio, false) { _, _ ->
            piece("Honestly I can’t believe it worked", 1, 25, 26, 26, 27, 28)
        }
        val text = session.process(audio, true) { _, _ ->
            piece("I can't believe it worked today.", 25, 26, 26, 27, 28, 29)
        }
        assertEquals("Honestly I can’t believe it worked today.", text)
    }

    @Test fun spliceCarriesPeriodAndCapitalizesNextWordWhenEveryInteriorGapDisagrees() = runBlocking {
        val audio = recording(30)
        val session = SpeechWindows()
        session.process(audio, false) { _, _ ->
            piece("We left. Now. Run", 25, 26, 27, 28)
        }
        val text = session.process(audio, true) { _, _ ->
            piece("left now run home.", 26, 27, 28, 29)
        }
        assertEquals("We left. Now run home.", text)
    }
}
