package org.teslasoft.assistant.conversation.recall

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecallMeaningScoreTest {
    private val tuning = RecallTuning()

    private fun meaning(similarity: Double) = RecallMeaningScore.of(similarity, tuning.similarityFloor, tuning.fullStrengthSimilarity)

    @Test fun aStrongMatchScoresClearlyAboveAMediocreOne() {
        // Both were full strength when the scale ended at 0.55.
        assertTrue(meaning(0.80) - meaning(0.56) > 0.5)
        assertTrue(meaning(0.70) > meaning(0.60))
    }

    @Test fun theScaleRunsFromTheFloorToFullStrengthAndStaysWithinIt() {
        assertEquals(0.0, meaning(tuning.similarityFloor), 1e-9)
        assertEquals(0.0, meaning(0.10), 1e-9)
        assertEquals(1.0, meaning(tuning.fullStrengthSimilarity), 1e-9)
        assertEquals(1.0, meaning(0.95), 1e-9)
        assertEquals(0.5, meaning((tuning.similarityFloor + tuning.fullStrengthSimilarity) / 2), 1e-9)
    }
}
