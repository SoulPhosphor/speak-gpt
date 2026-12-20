package org.teslasoft.assistant.stt

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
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
        assertEquals("No no Do not call Sam.", text)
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
}
