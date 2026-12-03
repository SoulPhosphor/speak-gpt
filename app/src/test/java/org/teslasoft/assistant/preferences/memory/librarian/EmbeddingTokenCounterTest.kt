package org.teslasoft.assistant.preferences.memory.librarian

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EmbeddingTokenCounterTest {

    @get:Rule val folder = TemporaryFolder()

    private val json = """
        {
          "added_tokens": [{"id": 0, "content": "<unk>", "special": true}],
          "normalizer": null,
          "pre_tokenizer": null,
          "post_processor": null,
          "model": {"type": "BPE", "unk_token": "<unk>", "vocab": {"<unk>": 0, "a": 1, "b": 2}, "merges": []}
        }
    """.trimIndent()

    private lateinit var file: File
    private var loads = 0
    private val load: (File) -> HfTokenizer = { loads++; HfTokenizer.fromJson(json) }

    @Before fun start() {
        EmbeddingTokenCounter.invalidate()
        file = folder.newFile("tokenizer.json").apply { writeText(json) }
    }

    @Test fun theSameTokenizerFileIsLoadedOnce() {
        val first = EmbeddingTokenCounter.tokenizer(file, load)
        assertSame(first, EmbeddingTokenCounter.tokenizer(file, load))
        assertEquals(1, loads)
    }

    @Test fun aModelChangeLetsGoOfTheLoadedVocabularyAndTheNextUseLoadsAgain() {
        EmbeddingTokenCounter.tokenizer(file, load)
        assertNotNull(EmbeddingTokenCounter.cachedVocabularySize())
        EmbeddingTokenCounter.invalidate()
        assertNull(EmbeddingTokenCounter.cachedVocabularySize())
        EmbeddingTokenCounter.tokenizer(file, load)
        assertEquals(2, loads)
    }

    @Test fun aLoadRunningWhenTheModelChangesServesItsCallerButIsNotKept() {
        val during: (File) -> HfTokenizer = { loads++; EmbeddingTokenCounter.invalidate(); HfTokenizer.fromJson(json) }
        assertNotNull(EmbeddingTokenCounter.tokenizer(file, during))
        assertNull(EmbeddingTokenCounter.cachedVocabularySize())
        EmbeddingTokenCounter.tokenizer(file, load)
        assertEquals(2, loads)
    }
}
