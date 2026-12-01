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

import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import org.teslasoft.assistant.preferences.memory.ImportanceRanking
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.ScoredMemory
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * Live chat memory search (`Memory System/dynamic_memory_plan.md`, Part B and
 * B.5). Pure Kotlin, unit tested in LiveRetrievalTest.
 *
 * Every message runs meaning search (embedding similarity) and keyword search
 * (rare-word matching) together. A memory is sent only when it passes the
 * relevance gate:
 *  - its similarity clears a fixed floor AND stands out from this message's
 *    other similarities (median / median-absolute-deviation, so a topic with
 *    many relevant memories does not raise the bar for all of them); or
 *  - its keyword strength (how much of the message's informative wording
 *    it covers, weighted by rarity) clears a minimum.
 * Passing nothing is a valid result. Relevance orders the result; importance
 * is a capped nudge that can never overturn a clear relevance lead. Scope only
 * decides which memories are in [search]'s corpus — it adds nothing to the
 * score — and freshness plays no part.
 *
 * The Memory Assistant's reconciliation search deliberately stays on
 * [Librarian.searchCore]; this object is used only for live chat retrieval.
 */
object LiveRetrieval {

    /**
     * Every tunable number. Defaults are starting values measured against the
     * app's default model (plan Part A); they are read from the stored
     * `retrieval_policy` record's `live_search` object when present, so they
     * can be tuned without new code.
     */
    data class Params(
        /** Meaning search: similarity a memory must reach before it can pass. */
        val similarityFloor: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.similarityFloor,
        /** Meaning search: how far above this message's typical similarity a
         *  memory must stand, in robust spreads (median absolute deviation). */
        val standoutMin: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.standoutMin,
        /** Keyword search: share (0..1) of the message's informative words,
         *  weighted by rarity, that a memory must contain to pass on keywords
         *  alone. */
        val keywordMin: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.keywordMin,
        /** Smallest spread used for the stand-out measure, so a small or
         *  uniform library cannot make tiny differences look large. */
        val minSpread: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.minSpread,
        /** Below this many searchable memories the stand-out measure is not
         *  meaningful; only [smallLibraryFloor] is used. */
        val smallLibrarySize: Int = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.smallLibrarySize,
        /** Similarity floor used alone for small libraries. */
        val smallLibraryFloor: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.smallLibraryFloor,
        /** Similarity treated as full meaning strength when ordering. */
        val fullStrengthSimilarity: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.fullStrengthSimilarity,
        /** Extra relevance when meaning and keyword search agree. */
        val agreementBonus: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.agreementBonus,
        /** Largest importance nudge, up or down, on the 0..1 relevance scale. */
        val importanceWeight: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.importanceWeight,
        /** Internal model calibration, not a persisted Memory Search Test override. */
        val topMatchStandout: Double = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.topMatchStandout
    ) {
        /** A relevance lead larger than this always wins over any importance
         *  difference (importance moves a score by at most ±[importanceWeight]). */
        val clearLead: Double get() = 2 * importanceWeight

        companion object {
            const val KEY_SIMILARITY_FLOOR = "similarity_floor"
            const val KEY_STANDOUT_MIN = "standout_min"
            const val KEY_KEYWORD_MIN = "keyword_min"
            const val KEY_MIN_SPREAD = "min_spread"
            const val KEY_SMALL_LIBRARY_SIZE = "small_library_size"
            const val KEY_SMALL_LIBRARY_FLOOR = "small_library_floor"
            const val KEY_FULL_STRENGTH_SIMILARITY = "full_strength_similarity"
            const val KEY_AGREEMENT_BONUS = "agreement_bonus"
            const val KEY_IMPORTANCE_WEIGHT = "importance_weight"

            /**
             * Builds params from stored raw numbers (missing keys keep their
             * defaults). Each value is clamped to a sane range so corrupt or
             * hand-edited data cannot disable the gate; a substituted value is
             * reported in the returned list.
             */
            fun bounded(raw: Map<String, Double?>, defaults: Params = Params()): Pair<Params, List<String>> {
                val d = defaults
                val notes = ArrayList<String>()
                fun pick(key: String, default: Double, lo: Double, hi: Double): Double {
                    if (!raw.containsKey(key)) return default
                    val v = raw[key]
                    if (v == null || !v.isFinite()) {
                        notes.add("live search $key is malformed — using default $default")
                        return default
                    }
                    if (v < lo || v > hi) {
                        val c = v.coerceIn(lo, hi)
                        notes.add("live search $key ($v) is out of range — using $c")
                        return c
                    }
                    return v
                }
                val floor = pick(KEY_SIMILARITY_FLOOR, d.similarityFloor, 0.0, 0.95)
                val p = defaults.copy(
                    similarityFloor = floor,
                    standoutMin = pick(KEY_STANDOUT_MIN, d.standoutMin, 0.0, 10.0),
                    keywordMin = pick(KEY_KEYWORD_MIN, d.keywordMin, 0.05, 1.01),
                    minSpread = pick(KEY_MIN_SPREAD, d.minSpread, 0.001, 0.5),
                    smallLibrarySize = pick(KEY_SMALL_LIBRARY_SIZE, d.smallLibrarySize.toDouble(), 0.0, SearchTuning.SMALL_LIBRARY_SIZE_MAX.toDouble()).toInt(),
                    smallLibraryFloor = pick(KEY_SMALL_LIBRARY_FLOOR, d.smallLibraryFloor, 0.0, 0.95),
                    fullStrengthSimilarity = pick(KEY_FULL_STRENGTH_SIMILARITY, d.fullStrengthSimilarity, 0.01, 1.0)
                        .coerceAtLeast(floor + 0.01),
                    agreementBonus = pick(KEY_AGREEMENT_BONUS, d.agreementBonus, 0.0, 1.0),
                    importanceWeight = pick(KEY_IMPORTANCE_WEIGHT, d.importanceWeight, 0.0, 0.5)
                )
                return p to notes
            }
        }
    }

    /** One searchable memory: its stored vector (null = missing or stale),
     *  parsed tags, and the display names of the things it is linked to. */
    data class Candidate(
        val memory: RetrievableMemory,
        val vector: FloatArray?,
        val tags: List<String>,
        val aliases: List<String>
    )

    /** What one search did, for diagnostics. [meaningRan] is false when no
     *  query vector was available (no model, or the query embed failed). */
    data class Diagnostics(
        val eligible: Int,
        val withVector: Int,
        val meaningRan: Boolean,
        val passed: Int
    )

    /** Every number behind one memory's result, for diagnostics. */
    data class Explanation(
        val memory: RetrievableMemory,
        /** Embedding similarity, or null when this memory had no vector or
         *  meaning search did not run. */
        val similarity: Double?,
        val standout: Double?,
        val keywordStrength: Double,
        /** The message's informative words found in this memory. */
        val matchedTerms: List<String>,
        val passedMeaning: Boolean,
        val passedKeyword: Boolean,
        val relevance: Double,
        val importanceBonus: Double,
        val score: Double,
        /** A +3 memory that failed the gate but matches under the owner's
         *  top-match rule (conversation_recall_plan.md G.10, G40): only set by
         *  [search] for the whole message, never for a section. */
        val passedTopMatch: Boolean = false
    ) {
        val passed: Boolean get() = passedMeaning || passedKeyword || passedTopMatch
    }

    data class Result(
        val ranked: List<ScoredMemory>,
        val explanations: List<Explanation>,
        val diagnostics: Diagnostics
    )

    /**
     * The keyword side of one library, worked out once: every memory's
     * searchable words and how rare each word is. One message can be searched
     * several times (the whole message, then its sections in
     * [LongMessageSearch]) against the same index without reading the
     * memories' words again.
     */
    class Index internal constructor(
        val corpus: List<Candidate>,
        internal val queryMinTermLength: Int
    ) {
        internal val docs: Map<String, Set<String>> =
            corpus.associate { c -> c.memory.memoryId to documentTerms(c) }
        internal val idf: Map<String, Double> = inverseDocumentFrequency(docs.values)
        /** Weight of a message word that no memory contains. */
        internal val unseenWeight: Double = ln(1.0 + (docs.size - 0.5) / 1.5)
        val withVector: Int = corpus.count { it.vector != null }

        /** How rare [term] is in this library, or null when no memory has it. */
        fun rarity(term: String): Double? = idf[term]
    }

    fun index(
        corpus: List<Candidate>,
        queryMinTermLength: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.savedMemory.queryMinTermLength
    ): Index = Index(corpus, queryMinTermLength)

    /** The informative words of a message, as keyword search uses them. */
    fun queryTerms(
        query: String,
        minTermLength: Int = MemoryConfiguration.EMBEDDING_GEMMA.processing.savedMemory.queryMinTermLength
    ): Set<String> = KeywordText.terms(query).filter { it.length >= minTermLength }.toSet()

    /**
     * Searches [corpus] for [query]. [queryVector] is the query's embedding,
     * or null when meaning search is unavailable — keyword search then runs
     * alone with the same gate. Returns the memories that passed the gate,
     * best first, at most [limit] plus any relevant +3 memories beyond it
     * ([includeMandatoryImportance]).
     */
    fun search(
        query: String,
        queryVector: FloatArray?,
        corpus: List<Candidate>,
        params: Params,
        limit: Int,
        useImportanceRatings: Boolean = true,
        includeMandatoryImportance: Boolean = true,
        plusThreeTopMatch: Boolean = true
    ): Result = search(
        query, queryVector, index(corpus), params, limit,
        useImportanceRatings, includeMandatoryImportance, plusThreeTopMatch
    )

    /** [search] against an [Index] made once for this library. */
    fun search(
        query: String,
        queryVector: FloatArray?,
        index: Index,
        params: Params,
        limit: Int,
        useImportanceRatings: Boolean = true,
        includeMandatoryImportance: Boolean = true,
        plusThreeTopMatch: Boolean = true
    ): Result {
        val corpus = index.corpus
        if (corpus.isEmpty()) {
            return Result(emptyList(), emptyList(), Diagnostics(0, 0, queryVector != null, 0))
        }
        // Best first before the top-match rule, so a tie in similarity is
        // settled the same way as in the measured evaluation.
        val explained = explain(query, queryVector, index, params, useImportanceRatings)
            .sortedByDescending { it.score }
        val explanations = if (plusThreeTopMatch && includeMandatoryImportance && useImportanceRatings) {
            applyTopMatch(explained, params)
        } else explained
        val meaningRan = queryVector != null && index.withVector > 0

        val passed = explanations.filter { it.passed }.sortedByDescending { it.score }
        val ranked = ImportanceRanking.includeMandatory(passed, limit) { e ->
            includeMandatoryImportance &&
                ImportanceRanking.isMandatory(e.memory.importance.toDouble(), useImportanceRatings)
        }.map { e -> ScoredMemory(e.memory, (e.similarity ?: 0.0).toFloat(), e.score.toFloat()) }

        return Result(
            ranked = ranked,
            explanations = explanations.sortedByDescending { it.score },
            diagnostics = Diagnostics(corpus.size, index.withVector, meaningRan, passed.size)
        )
    }

    /** Stand-out a +3 memory needs under the top-match rule (G.10, G40). */
    val TOP_MATCH_STANDOUT get() = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.topMatchStandout

    /**
     * The owner's +3 top-match rule (conversation_recall_plan.md G.10, G40;
     * measured as `lower_bar_top_match_only`). A +3 memory that failed the
     * relevance gate still matches when it is the single most similar memory
     * to the message, its similarity is at least the ordinary floor, and its
     * stand-out is at least [TOP_MATCH_STANDOUT]. It applies to the whole
     * message only, and only while importance ratings are used.
     */
    fun applyTopMatch(explanations: List<Explanation>, params: Params): List<Explanation> {
        val top = explanations.filter { it.similarity != null }.maxByOrNull { it.similarity!! } ?: return explanations
        if (top.passed || !ImportanceRanking.isMandatory(top.memory.importance.toDouble(), true)) return explanations
        val similarity = top.similarity ?: return explanations
        if (similarity < params.similarityFloor || (top.standout ?: 0.0) < params.topMatchStandout) return explanations
        return explanations.map { if (it === top) it.copy(passedTopMatch = true) else it }
    }

    /**
     * Every memory's numbers for [query], in library order: the relevance
     * gate and the ordering score, before anything is ranked or limited.
     */
    fun explain(
        query: String,
        queryVector: FloatArray?,
        index: Index,
        params: Params,
        useImportanceRatings: Boolean = true
    ): List<Explanation> {
        val corpus = index.corpus
        // Meaning search over every memory that has a current vector. A
        // missing vector removes only that memory from meaning search.
        val sims: Map<String, Double> = if (queryVector == null) emptyMap() else {
            corpus.mapNotNull { c ->
                c.vector?.let { v -> c.memory.memoryId to VectorMath.cosine(queryVector, v).toDouble() }
            }.toMap()
        }
        val small = sims.size < params.smallLibrarySize
        val median = if (sims.isEmpty()) 0.0 else median(sims.values.toList())
        val spread = if (sims.isEmpty()) params.minSpread else max(
            1.4826 * median(sims.values.map { abs(it - median) }),
            params.minSpread
        )

        // Keyword search over every memory, meaning search or not.
        val docs = index.docs
        val idf = index.idf
        val queryTerms = queryTerms(query, index.queryMinTermLength)
        // Keyword strength is coverage: the rarity-weighted share of the
        // message's informative words that a memory contains. A word no
        // memory contains weighs as much as the rarest library word, so one
        // accidental match in a longer message cannot reach full strength,
        // while a short message about one name ("tell me about Pepper") can.
        val queryWeight = queryTerms.sumOf { idf[it] ?: index.unseenWeight }.coerceAtLeast(1e-9)

        return corpus.map { c ->
            val id = c.memory.memoryId
            val sim = sims[id]
            val standout = sim?.let { (it - median) / spread }
            val passedMeaning = sim != null && if (small) {
                sim >= max(params.similarityFloor, params.smallLibraryFloor)
            } else {
                sim >= params.similarityFloor && standout!! >= params.standoutMin
            }
            val doc = docs.getValue(id)
            val matched = queryTerms.filter { it in doc }
            val kw = (matched.sumOf { idf[it] ?: 0.0 } / queryWeight).coerceIn(0.0, 1.0)
            val passedKeyword = kw >= params.keywordMin

            val strengthRange = (params.fullStrengthSimilarity - params.similarityFloor).coerceAtLeast(1e-6)
            val meaningStrength = sim?.let {
                ((it - params.similarityFloor) / strengthRange).coerceIn(0.0, 1.0)
            } ?: 0.0
            val relevance = max(meaningStrength, kw) +
                params.agreementBonus * min(meaningStrength, kw)
            val importanceBonus = if (useImportanceRatings) {
                params.importanceWeight *
                    ImportanceRanking.normalizedRankingImportance(c.memory.importance.toDouble())
            } else 0.0
            Explanation(
                memory = c.memory,
                similarity = sim,
                standout = standout,
                keywordStrength = kw,
                matchedTerms = matched.sorted(),
                passedMeaning = passedMeaning,
                passedKeyword = passedKeyword,
                relevance = relevance,
                importanceBonus = importanceBonus,
                score = relevance + importanceBonus
            )
        }
    }

    /** The searchable words of one memory: its content, its condensed hint,
     *  its tags, and the names of what it is linked to. */
    private fun documentTerms(c: Candidate): Set<String> {
        val out = HashSet<String>()
        out.addAll(KeywordText.terms(c.memory.content))
        c.memory.embeddingText?.takeIf { it.isNotBlank() }?.let { out.addAll(KeywordText.terms(it)) }
        for (t in c.tags) out.addAll(KeywordText.terms(t))
        for (a in c.aliases) out.addAll(KeywordText.terms(a))
        return out
    }

    /** BM25's inverse document frequency for every term in [docs]. */
    private fun inverseDocumentFrequency(docs: Collection<Set<String>>): Map<String, Double> {
        val df = HashMap<String, Int>()
        for (d in docs) for (t in d) df[t] = (df[t] ?: 0) + 1
        val n = docs.size
        return df.mapValues { (_, f) -> ln(1.0 + (n - f + 0.5) / (f + 0.5)) }
    }

    private fun median(values: List<Double>): Double {
        if (values.isEmpty()) return 0.0
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2.0
    }
}
