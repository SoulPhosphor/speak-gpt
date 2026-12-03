package org.teslasoft.assistant.preferences.memory.librarian

import org.junit.Assert.*
import org.junit.Test

class EmbeddingRuntimeDiagnosticsTest {
    @Test fun cooperativeQueueStopsAreDistinguishedFromInferenceFailures() {
        val state = EmbeddingRuntimeDiagnostics()
        state.readStarted("passage", 256)
        state.readFinished(false, stoppedForQueue = true)
        assertTrue(state.fields().contains("embeddingStopped=1"))
        assertTrue(state.fields().contains("embeddingFailed=0"))
        assertTrue(state.fields().contains("embeddingReads=0"))
    }
    @Test fun sampleDistinguishesLoadingReadyAndAnActiveReadWithoutCreatingAModel() {
        var now = 0L
        val state = EmbeddingRuntimeDiagnostics { now }
        assertTrue(state.fields().contains("embeddingState=unloaded"))
        assertTrue(state.fields().contains("embeddingSessions=0"))
        state.modelState("embeddinggemma-q4", "loading")
        now += 50_000_000
        assertTrue(state.fields().contains("embeddingStateMs=50"))
        state.sessionOpened()
        state.modelState("embeddinggemma-q4", "ready")
        state.readStarted("query", 1024)
        state.recallMode("hybrid")
        assertTrue(state.fields().contains("embeddingInput=query:1024"))
        assertTrue(state.fields().contains("embeddingReads=1"))
        now += 700_000_000
        state.readFinished(false)
        assertTrue(state.fields().contains("embeddingReads=0"))
        assertTrue(state.fields().contains("embeddingFailed=1"))
        assertTrue(state.fields().contains("embeddingReadMs=700"))
        assertTrue(state.fields().contains("embeddingPeakTokens=1024"))
    }

    @Test fun aRetiredSessionIsCountedUntilNativeReleaseActuallyFinishes() {
        val state = EmbeddingRuntimeDiagnostics()
        state.sessionOpened()
        state.sessionOpened()
        assertTrue(state.fields().contains("embeddingSessions=2"))
        state.sessionClosed(false)
        assertTrue(state.fields().contains("embeddingSessions=2"))
        assertTrue(state.fields().contains("embeddingCloseFailures=1"))
        state.sessionClosed(true)
        assertTrue(state.fields().contains("embeddingSessions=1"))
    }
}
