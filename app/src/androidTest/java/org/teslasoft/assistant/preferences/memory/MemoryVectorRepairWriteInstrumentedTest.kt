package org.teslasoft.assistant.preferences.memory

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The missing-vector repair's write against real SQLCipher storage (Step 4):
 * its read can wait while Whisper is busy, so a memory edited or archived
 * meanwhile is never given the old text's vector.
 */
@RunWith(AndroidJUnit4::class)
class MemoryVectorRepairWriteInstrumentedTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val key = "repair-write-instrumented-test-key".toByteArray()
    private val name = "repair_write_test_${System.nanoTime()}.db"
    private val model = "test-model"

    @Before fun loadNative() = System.loadLibrary("sqlcipher")

    @After fun cleanup() {
        listOf("", "-wal", "-shm").forEach { runCatching { ctx.getDatabasePath(name + it).delete() } }
    }

    private fun mem(id: String, content: String) = MemoryRecord(
        memoryId = id, scope = "global", content = content, embeddingText = null, tagsJson = "[]",
        importance = 0, worldIds = emptyList(), roleplayCharacterIds = emptyList(),
        campaignIds = emptyList(), projectIds = emptyList(), protectionJson = null, modeHintsJson = "[]",
        createdAt = "2026-12-03T00:00:00Z", updatedAt = null, status = "active",
        supersedes = null, companionIds = emptyList(), entityRefs = emptyList(), changeLog = emptyList()
    )

    @Test fun aVectorIsWrittenOnlyForTheTextItWasReadFrom() {
        val store = MemoryStore.openForTest(ctx, name, key)
        store.insertMemory(mem("m1", "read text"))
        val vector = byteArrayOf(1, 2, 3, 4)

        // Edited while the vector was being read: nothing is written.
        assertEquals(false, store.upsertEmbeddingIfCurrent("m1", model, vector) { it.content == "text before the edit" })
        assertFalse(store.embeddingsForMemories(listOf("m1"), model).containsKey("m1"))

        // Unchanged: the missing vector is written.
        assertEquals(true, store.upsertEmbeddingIfCurrent("m1", model, vector) { it.content == "read text" })
        assertArrayEquals(vector, store.embeddingsForMemories(listOf("m1"), model)["m1"])

        // Archived meanwhile: nothing is written.
        store.insertMemory(mem("m2", "archived text"))
        store.setMemoryStatus("m2", "archived", null)
        assertNull(store.upsertEmbeddingIfCurrent("m2", model, vector) { true })
        assertTrue(store.embeddingsForMemories(listOf("m2"), model).isEmpty())
    }
}
