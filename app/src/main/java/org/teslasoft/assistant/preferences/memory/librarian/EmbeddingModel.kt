/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.preferences.memory.librarian

/**
 * The librarian's swappable brain. EmbeddingGemma is the default, but nothing
 * outside this package may depend on a specific model — the memory-system plan
 * (D3) requires the model be replaceable/upgradeable (and a future Windows
 * build uses a larger one). Anything that needs a vector goes through this
 * interface; the sidecar keys stored vectors by [tag] so switching models is a
 * re-embed, never a schema or code change.
 *
 * Implementations must be safe to call from a background thread and must fail
 * soft: a load or inference error surfaces as an exception the Librarian
 * catches and degrades from (keyword fallback), never a crash.
 */
interface EmbeddingModel {

    /** Stable identifier stored in embeddings.embedding_model, e.g.
     *  "embeddinggemma-300m-q4-256". Changing the model or its output dim
     *  changes the tag, which is what triggers an automatic re-index. */
    val tag: String

    /** Output vector length after any Matryoshka truncation. */
    val dimensions: Int

    /** Most tokens read for the message being sent and for other texts read
     *  while the user waits. Longer texts are cut to this length. */
    val messageTokenLimit: Int

    /** Most tokens read for stored text: a saved memory's retrieval document
     *  (conversation_recall_plan.md G33). Never above what the model accepts. */
    val storedTextTokenLimit: Int

    /**
     * How many tokens the model would read for [text] with no limit,
     * counting the instruction prefix chosen by [isQuery] and the template's
     * special tokens. Nothing is cut.
     */
    fun countTokens(text: String, isQuery: Boolean): Int

    /**
     * Embed one text into a normalized vector of length [dimensions], reading
     * at most [tokenLimit] tokens. [isQuery] lets models that use asymmetric
     * prompts (EmbeddingGemma's "search query:" vs "title: none | text:")
     * pick the right prefix. A model that can stop a running read does so
     * through [control] and then throws [EmbeddingQueue.ReadStoppedException].
     */
    fun embed(
        text: String,
        isQuery: Boolean,
        tokenLimit: Int,
        control: EmbeddingQueue.ReadControl? = null
    ): FloatArray

    /**
     * How many tokens the model reads for [modelInput] exactly as given: the
     * caller has already added any instruction prefix. Special tokens are
     * counted; nothing is cut.
     */
    fun countExactInputTokens(modelInput: String): Int =
        throw UnsupportedOperationException("$tag cannot read an exact input")

    /**
     * Embed [modelInput] exactly as given, with no prefix added, into a
     * normalized vector of length [dimensions]. Never cut: an input longer
     * than [tokenLimit] (special tokens included) throws
     * [InputTooLongException] before the model reads anything. Stops through
     * [control] like [embed].
     */
    fun embedExactInput(
        modelInput: String,
        tokenLimit: Int,
        control: EmbeddingQueue.ReadControl? = null
    ): FloatArray = throw UnsupportedOperationException("$tag cannot read an exact input")

    /** Embed with [messageTokenLimit]. */
    fun embed(text: String, isQuery: Boolean): FloatArray =
        embed(text, isQuery, messageTokenLimit)

    /** Batch convenience; default is a simple loop (models may override for
     *  a genuine batched session run). */
    fun embedAll(texts: List<String>, isQuery: Boolean): List<FloatArray> =
        texts.map { embed(it, isQuery) }

    /** Release native sessions. Safe to call more than once. */
    fun close()

    /**
     * After [close]: waits until the native sessions are actually released (a
     * read still running releases them when it ends), or [timeoutMillis]
     * passed. True when released.
     */
    fun awaitReleased(timeoutMillis: Long): Boolean = true
}

/** An input that does not fit the model's limit; it was not read, not cut. */
class InputTooLongException(val tokens: Int, val limit: Int) :
    IllegalArgumentException("input has $tokens tokens, limit $limit")
