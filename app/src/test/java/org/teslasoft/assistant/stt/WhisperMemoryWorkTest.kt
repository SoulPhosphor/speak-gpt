package org.teslasoft.assistant.stt

import org.junit.Assert.*
import org.junit.Test

class WhisperMemoryWorkTest {
    @Test fun loadingDuringRecordingAndFiveMinuteDecodeAreDistinct() {
        val tracker = WhisperMemoryWork()
        tracker.loading("small.en")
        val recording = tracker.fields(500, true, 4_800_000, true)
        assertTrue(recording.contains("whisperBufferMs=300000"))
        assertTrue(recording.contains("whisperLoading=small.en"))
        assertTrue(recording.contains("whisperDecoding=false"))
        tracker.loading(null)
        val work = WhisperMemoryWork.Decode(24, 300_000, 1000, 512)
        tracker.decoding(work)
        assertTrue(work.needsCheckpoint)
        val decode = tracker.fields(3_500, false, 0, true)
        for (field in listOf("whisperRecording=false", "whisperDecoding=true", "whisperTurn=24",
            "whisperAudioMs=300000", "whisperDecodeElapsedMs=2500", "whisperNativeBeforeMB=512",
            "searchModelHold=true")) assertTrue(field, decode.contains(field))
        tracker.decoding(null)
        assertFalse(tracker.fields(5000, false, 0, false).contains("whisperTurn"))
        assertFalse(tracker.isCurrent(work))
    }

    @Test fun delayedSampleCannotBeAttributedToTheNextTurn() {
        val tracker = WhisperMemoryWork()
        val old = WhisperMemoryWork.Decode(1, 60_000, 0, 12)
        val next = WhisperMemoryWork.Decode(2, 59_999, 100, 12)
        tracker.decoding(old)
        assertTrue(tracker.isCurrent(old))
        assertTrue(old.needsCheckpoint)
        tracker.decoding(next)
        assertFalse(tracker.isCurrent(old))
        assertFalse(next.needsCheckpoint)
    }
}
