package org.teslasoft.assistant.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemorySamplingWindowTest {
    @Test fun startingTheAppOrReadingLogsWithoutUsingAChatProducesNoHeartbeatEntries() {
        val window = MemorySamplingWindow()
        assertFalse(window.shouldLog(0, false))
        assertFalse(window.shouldLog(1_000_000, false))
    }

    @Test fun leavingAChatAllowsFiveMinutesAndCheckingTheLogsNeverExtendsIt() {
        val window = MemorySamplingWindow()
        window.chatUsed(1_000)
        assertTrue(window.shouldLog(1_000, false))
        assertTrue(window.shouldLog(300_999, false))
        assertFalse(window.shouldLog(301_000, false))
        assertFalse(window.shouldLog(900_000, false))
    }

    @Test fun backgroundVoiceAndLongTranscriptionKeepSamplingUntilTheWorkEnds() {
        val window = MemorySamplingWindow()
        assertTrue(window.shouldLog(0, true))
        assertTrue(window.shouldLog(1_000_000, true))
        assertTrue(window.shouldLog(1_299_999, false))
        assertFalse(window.shouldLog(1_300_000, false))
    }

    @Test fun returningToAChatStartsANewWindow() {
        val window = MemorySamplingWindow()
        window.chatUsed(0)
        assertFalse(window.shouldLog(600_000, false))
        window.chatUsed(700_000)
        assertTrue(window.shouldLog(700_000, false))
        assertTrue(window.shouldLog(999_999, false))
        assertFalse(window.shouldLog(1_000_000, false))
    }
}
