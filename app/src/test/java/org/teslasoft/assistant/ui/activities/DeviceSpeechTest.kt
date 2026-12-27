package org.teslasoft.assistant.ui.activities

import org.junit.Assert.*
import org.junit.Test

class DeviceSpeechTest {
    private val starts = mutableListOf<(Boolean) -> Unit>()
    private val configs = mutableListOf<Pair<String, (String?) -> Unit>>()
    private val deadlines = mutableListOf<() -> Unit>()
    private val closed = mutableListOf<Int>()
    private val played = mutableListOf<String>()
    private var voice: String? = "first"
    private var failures = 0
    private val speech = DeviceSpeech<Int, String>(
        open = {
            starts.add(it)
            starts.size
        },
        configure = { _, settings, done -> configs.add(settings to done) },
        dispose = { closed.add(it) },
        deadline = { expire ->
            deadlines.add(expire)
            val cancel: () -> Unit = { deadlines.remove(expire) }
            cancel
        }
    )

    private fun read(text: String = "reply") {
        speech.prepare(text, { voice }, { failures++ }) { engine, spoken, _, _ ->
            played.add("$engine $voice $spoken")
        }
    }

    @Test fun idleThenFirstReadOnceAndMoreChunksWithoutAnotherLookup() {
        assertNull(speech.ready)
        assertTrue(starts.isEmpty())
        read()
        assertTrue(speech.pending)
        starts.single()(true)
        starts.single()(true)
        assertNull(speech.ready)
        configs.single().second(null)
        configs.single().second(null)
        read("next")
        assertEquals(listOf("1 first reply", "1 first next"), played)
        assertEquals(1, configs.size)
        assertTrue(deadlines.isEmpty())
        assertFalse(speech.pending)
    }

    @Test fun stopDuringStartAndLateSuccessCannotStealReplacement() {
        read("old")
        assertEquals("old", speech.pendingText)
        speech.cancelPending()
        assertNull(speech.pendingText)
        read("new")
        starts.first()(true)
        assertTrue(configs.isEmpty())
        starts.last()(true)
        configs.single().second(null)
        assertEquals(listOf("2 first new"), played)
        assertEquals(listOf(1), closed)
    }

    @Test fun resetDuringLookupAndInvalidSessionBothDiscardResults() {
        read()
        starts.single()(true)
        speech.reset()
        configs.single().second(null)
        read()
        starts.last()(true)
        voice = null
        configs.last().second(null)
        assertTrue(played.isEmpty())
        assertEquals(listOf(1, 2), closed)
        assertFalse(speech.pending)
    }

    @Test fun failureAndTimeoutReleaseTheEngineAndAllowFreshRetry() {
        read()
        starts.single()(false)
        read()
        deadlines.single()()
        starts.last()(true)
        assertEquals(2, failures)
        assertEquals(listOf(1, 2), closed)
        assertFalse(speech.pending)
        read()
        starts.last()(true)
        configs.single().second(null)
        assertEquals(listOf("3 first reply"), played)
    }

    @Test fun recheckSettingsAfterLookupAndBeforeLaterPlayback() {
        read()
        starts.single()(true)
        voice = "second"
        configs.single().second(null)
        assertTrue(played.isEmpty())
        configs.last().second(null)
        voice = "third"
        read()
        configs.last().second(null)
        assertEquals(listOf("first", "second", "third"), configs.map { it.first })
        assertEquals(listOf("1 second reply", "1 third reply"), played)
    }

    @Test fun temporarilyMissingCatalogDoesNotPoisonTheCache() {
        read()
        starts.single()(true)
        configs.single().second("unavailable")
        read()
        assertEquals(2, configs.size)
        configs.last().second(null)
        assertEquals(2, played.size)
    }
}
