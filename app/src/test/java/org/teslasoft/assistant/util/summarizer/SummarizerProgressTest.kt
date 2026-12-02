package org.teslasoft.assistant.util.summarizer

import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.R
import org.teslasoft.assistant.util.summarizer.SummarizerProgress.Stage

class SummarizerProgressTest {
    @Test fun aLongWaitAndStreamingFragmentsKeepTheirActualStartTimes() {
        val start = SummarizerProgress(1, 1000)
        val sent = start.nextChunk("fixture").advance(Stage.SENDING, 2000)
        val waiting = sent.advance(Stage.WAITING, 2500)
        assertEquals(84_000L, waiting.stepElapsed(86_500))
        assertEquals(85_500L, waiting.totalElapsed(86_500))
        val receiving = waiting.advance(Stage.RECEIVING, 90_000)
        assertSame(receiving, receiving.advance(Stage.RECEIVING, 91_000))
        assertEquals(2000L, receiving.stepElapsed(92_000))
        assertEquals(91_000L, receiving.totalElapsed(92_000))
    }

    @Test fun chunkReductionAndParameterRetriesKeepTheChunkAndResetTheAttempt() {
        val first = SummarizerProgress(2, 0).nextChunk("fixture").advance(Stage.SENDING, 100)
        val retry = first.advance(Stage.WAITING, 200).advance(Stage.REDUCING, 300)
            .advance(Stage.RETRYING, 400)
        assertEquals(1, retry.chunk)
        assertEquals(2, retry.attempt)
        assertEquals(50L, retry.stepElapsed(450))
        val parameterRetry = retry.advance(Stage.WAITING, 500).advance(Stage.RETRYING, 600)
        assertEquals(1, parameterRetry.chunk)
        assertEquals(3, parameterRetry.attempt)
        // An immediately repeated dispatch is still a new attempt, even with the same label.
        val again = parameterRetry.advance(Stage.RETRYING, 700)
        assertEquals(4, again.attempt)
        assertEquals(10L, again.stepElapsed(710))
        val second = again.nextChunk("fixture").advance(Stage.SENDING, 800)
        assertEquals(2, second.chunk)
        assertEquals(0L, second.stepElapsed(800))
        assertEquals(800L, second.totalElapsed(800))
    }

    @Test fun aNonStreamingReplyGoesStraightToProcessingAndSaving() {
        val waiting = SummarizerProgress(3, 0).nextChunk("fixture")
            .advance(Stage.SENDING, 100).advance(Stage.WAITING, 200)
        val saving = waiting.advance(Stage.PROCESSING, 300).advance(Stage.SAVING_COMPACTION, 400)
        assertEquals(Stage.SAVING_COMPACTION, saving.stage)
        assertEquals(400L, saving.totalElapsed(400))
    }

    @Test fun completionFreezesBothClocksAndCannotBeAdvancedByLateEvents() {
        val complete = SummarizerProgress(4, 100).advance(Stage.SAVING_OUTLINE, 500).finish(900)
        assertEquals(800L, complete.totalElapsed(50_000))
        assertEquals(400L, complete.stepElapsed(50_000))
        assertSame(complete, complete.finish(60_000))
        assertSame(complete, complete.advance(Stage.RECEIVING, 70_000))
        assertSame(complete, complete.nextChunk("other"))
    }

    @Test fun outlineTagRequestsKeepContextWithoutCreatingAnotherTextChunk() {
        val tags = SummarizerProgress(5, 0).nextChunk("fixture").copy(outlineTags = true)
        for (stage in listOf(Stage.SENDING, Stage.RETRYING, Stage.PROCESSING)) {
            assertEquals(R.string.summarizer_progress_generating_tags, tags.advance(stage, 100).label())
        }
        assertEquals(R.string.summarizer_progress_waiting, tags.advance(Stage.WAITING, 100).label())
        assertEquals(R.string.summarizer_progress_receiving, tags.advance(Stage.RECEIVING, 100).label())
        assertEquals(1, tags.chunk)
    }

    @Test fun eachNewOperationStartsAtOneAndDisplayTimeNeverBecomesNegative() {
        val next = SummarizerProgress(6, 900).nextChunk("fixture").advance(Stage.SENDING, 1000)
        assertEquals(1, next.chunk)
        assertEquals(0L, next.totalElapsed(0))
        assertEquals(0L, next.stepElapsed(0))
        assertEquals("8s", SummarizerProgress.duration(8000))
        assertEquals("1m 24s", SummarizerProgress.duration(84_000))
        assertEquals("1h 2m 15s", SummarizerProgress.duration(3_735_000))
    }
}
