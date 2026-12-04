package org.teslasoft.assistant.preferences.memory.librarian

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A saved memory's vector is written only for the text it was made from (re-reads after a save, Rebuild Index). */
class CurrentTextVectorTest {

    /** One memory: its text now (null: not active) and the vector stored for it. */
    private var text: String? = "first save"
    private var stored: Pair<String, FloatArray>? = null
    private val reads = ArrayList<String>()

    private fun vectorOf(t: String) = floatArrayOf(t.length.toFloat())

    private fun write(beforeWrite: (Int) -> Unit = {}) = CurrentTextVector.write(3,
        currentText = { text },
        read = { t -> reads += t; beforeWrite(reads.size); vectorOf(t) },
        writeIfCurrent = { t, vector ->
            val now = text
            when {
                now == null -> CurrentTextVector.Write.GONE
                now != t -> CurrentTextVector.Write.CHANGED
                else -> { stored = t to vector; CurrentTextVector.Write.WRITTEN }
            }
        })

    @Test fun anUnchangedMemoryIsWrittenOnce() {
        assertTrue(write())
        assertEquals(listOf("first save"), reads)
        assertEquals("first save", stored!!.first)
    }

    @Test fun aSlowerEarlierReadNeverReplacesANewerEditsVector() {
        // The second save lands while the first save's read runs.
        assertTrue(write { if (it == 1) text = "second save" })
        assertEquals(listOf("first save", "second save"), reads)
        assertEquals("second save", stored!!.first)
        assertEquals(vectorOf("second save")[0], stored!!.second[0])
    }

    @Test fun aMemoryArchivedDuringTheReadGetsNoVector() {
        assertFalse(write { text = null })
        assertNull(stored)
    }

    @Test fun aMemoryThatKeepsChangingIsLeftToItsNextSaveWithoutAnOldVector() {
        assertFalse(write { text = "edit $it" })
        assertEquals(3, reads.size)
        assertNull(stored)
    }
}
