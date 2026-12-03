package org.teslasoft.assistant.preferences.memory.librarian

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/** Shares the installed tokenizer with inference; counting never loads an ONNX session. */
object EmbeddingTokenCounter {
    /** The loaded tokenizer and the file state it was loaded from, replaced together. */
    private class Kept(val key: String, val tokenizer: HfTokenizer)

    @Volatile private var kept: Kept? = null

    /** Never loads the tokenizer just to report its retained vocabulary. */
    fun cachedVocabularySize(): Int? = kept?.tokenizer?.vocabSize
    private val revision = AtomicLong()
    private val modelChanges = MutableStateFlow(0L)
    val changes = modelChanges.asStateFlow()

    /**
     * Signal model install/removal without waiting for tokenization on the UI
     * thread, and let go of the loaded vocabulary: a removed model's tokenizer
     * must not stay in memory, and the next use loads the installed one. A load
     * still running when this is called finishes for its caller but is not kept.
     */
    fun invalidate() {
        modelChanges.value = revision.incrementAndGet()
        kept = null
    }

    @Synchronized
    fun tokenizer(context: Context, model: EmbeddingModels.Model): HfTokenizer =
        tokenizer(EmbeddingModelStorage.tokenizerFile(context, model))

    @Synchronized
    internal fun tokenizer(file: File, load: (File) -> HfTokenizer = HfTokenizer::load): HfTokenizer {
        val key = "${file.absolutePath}|${file.length()}|${file.lastModified()}"
        kept?.takeIf { it.key == key }?.let { return it.tokenizer }
        val loadedAt = revision.get()
        return load(file).also {
            val replacement = Kept(key, it)
            kept = replacement
            // A change signalled during the load drops what was just kept, so the
            // signal that came after it is never undone.
            if (revision.get() != loadedAt && kept === replacement) kept = null
        }
    }

    /** Called off the main thread. Null means no embedding model is installed. */
    fun reader(context: Context): MemoryTokenBudget.Reader? {
        val model = EmbeddingModelStorage.activeModel(context) ?: return null
        val tokenizer = tokenizer(context, model)
        return MemoryTokenBudget.Reader(model.embeddingTag, model.storedTextMaxTokens) { document ->
            tokenizer.countTokens(model.documentPrefix + document)
        }
    }
}
