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

package org.teslasoft.assistant.preferences.memory

import android.content.Context
import org.json.JSONArray
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.preferences.memory.librarian.RetrievalDocument
import org.teslasoft.assistant.preferences.memory.librarian.VectorMath

/**
 * The full Possible Match set for a pending draft: the deterministic exact layer
 * ([MemoryStore.deterministicMatchesForDraft]), validated Archivist relationship
 * hints, and the differently-worded semantically-related layer found by the
 * installed LOCAL embedding model.
 *
 * Design (owner ruling, Step 1.5):
 *  - Deterministic matching (exact normalized duplicates, placement, type,
 *    status) always runs — with or without a model.
 *  - The local embedding model finds semantically related existing memories.
 *    Its hits are Possible Match CANDIDATES only: they never classify, merge,
 *    replace, delete, or supersede anything.
 *  - Without a usable embedding model the semantic layer is simply UNAVAILABLE
 *    ([Result.semanticAvailable] = false). Exact matching still works. There is
 *    NO text/token-overlap substitute standing in for semantic matching.
 *  - No online or external AI request is ever made — only the on-device model
 *    already used for Associative Search.
 *
 * Two distinct embedding uses, kept separate on purpose (owner ruling, Step
 * 1.5):
 *  - Chat retrieval stays ACTIVE-ONLY and reads the STORED index.
 *  - Possible Match comparison may reach ACTIVE, ARCHIVED, and SUPERSEDED
 *    memories. Active rows are scored from their stored vectors; archived and
 *    superseded rows carry no stored vector (the archive rule), so the finder
 *    regenerates one ON DEMAND from the same semantic document — purely for
 *    comparison. Nothing is persisted, and archived/superseded memories stay
 *    barred from chat injection regardless.
 */
object PossibleMatchFinder {

    /**
     * Cosine at or above which the embedding model's hit is surfaced as a
     * semantic Possible Match candidate. A shade below the enforcer's 0.85
     * near-duplicate bar because a Possible Match is deliberately broader than a
     * duplicate (it must also catch differently-worded updates and
     * contradictions), and the user, not the score, makes the final call.
     * Internal tunable; calibration against an on-device corpus is future work
     * (counterplan §5.7).
     */
    const val SEMANTIC_COSINE_THRESHOLD = 0.80f

    /**
     * @param matches the combined Possible Matches — deterministic first, then
     *   semantic (de-duplicated against the deterministic ids).
     * @param semanticAvailable whether the embedding layer actually ran. False
     *   means no usable model (or embedding failed): the caller should tell the
     *   user semantic detection is unavailable until a model is installed;
     *   [matches] then holds deterministic matches and any validated Archivist
     *   relationship hints.
     */
    data class Result(
        val matches: List<MemoryMatch.Match>,
        val semanticAvailable: Boolean
    )

    /** Deterministic/semantic evidence is ordered first and owns the relation
     * for duplicate ids; AI hints add only otherwise-missing review targets. */
    fun mergeRelationshipHints(
        localMatches: List<MemoryMatch.Match>,
        relationshipHints: List<MemoryMatch.Match>
    ): List<MemoryMatch.Match> {
        val seen = localMatches.mapTo(HashSet()) { it.memoryId }
        return localMatches + relationshipHints.filter { seen.add(it.memoryId) }
    }

    fun find(context: Context, draftId: String): Result {
        val store = MemoryStore.getInstance(context)
        val draft = store.getMemory(draftId)?.takeIf { it.status == "draft" }
            ?: return Result(emptyList(), semanticAvailable = false)

        return find(context, draft)
    }

    fun find(context: Context, draft: MemoryRecord): Result {
        val store = MemoryStore.getInstance(context)
        val draftId = draft.memoryId
        val deterministic = store.deterministicMatchesForReview(draft)
        val relationshipHints = store.relationshipHintsForDraft(draftId)

        val librarian = Librarian.getInstance(context)
        val tag = librarian.activeTag()
        if (tag == null || !librarian.hasUsableModel()) {
            return Result(
                mergeRelationshipHints(deterministic, relationshipHints),
                semanticAvailable = false
            )
        }

        val current = store.getMemory(draftId)
        val comparison = draft.copy(embeddingText = if (current != null) current.embeddingText else draft.embeddingText)
        val doc = org.teslasoft.assistant.preferences.memory.librarian.MemoryTokenBudget.Input
            .forEdit(current, comparison).document()
        val queryVec = librarian.embedComparisonCached(doc)
            ?: run {
                return Result(
                    mergeRelationshipHints(deterministic, relationshipHints),
                    semanticAvailable = false
                )
            }

        val alreadyMatched = deterministic.mapTo(HashSet()) { it.memoryId }
        val semantic = ArrayList<MemoryMatch.Match>()

        // Active comparable memories: score from the STORED index (fast, no
        // re-embedding). An active memory missing its vector — a transiently
        // incomplete index — is simply absent here, exactly as it would be
        // absent from chat retrieval until the repair job re-embeds it.
        val activeIds = store.comparableActiveMemoryIds(draft).filter { it !in alreadyMatched }
        val activeVectors = store.embeddingsForMemories(activeIds, RetrievalDocument.effectiveKey(tag))
        for ((id, blob) in activeVectors) {
            val score = VectorMath.cosine(queryVec, VectorMath.fromBlob(blob))
            if (score >= SEMANTIC_COSINE_THRESHOLD) {
                semantic.add(MemoryMatch.Match(id, MemoryMatch.Relation.SEMANTIC_NEAR, score))
            }
        }

        // Archived / superseded comparable memories: no stored vector exists, so
        // regenerate one ON DEMAND from the same semantic document and compare.
        // Nothing is persisted; these memories remain barred from chat retrieval.
        for (cmp in store.comparableInactiveDocsForReview(draft)) {
            if (cmp.memoryId in alreadyMatched) continue
            val text = RetrievalDocument.semanticDocument(cmp.content, cmp.embeddingText, parseTags(cmp.tagsJson))
            val vec = librarian.embedComparisonCached(text) ?: continue
            val score = VectorMath.cosine(queryVec, vec)
            if (score >= SEMANTIC_COSINE_THRESHOLD) {
                semantic.add(MemoryMatch.Match(cmp.memoryId, MemoryMatch.Relation.SEMANTIC_NEAR, score))
            }
        }
        // Local deterministic/semantic evidence wins for an id that also has
        // an AI hint. The hint only adds an otherwise-missing review candidate;
        // it can never suppress a stronger safety classification.
        return Result(
            mergeRelationshipHints(deterministic + semantic, relationshipHints),
            semanticAvailable = true
        )
    }

    private fun parseTags(tagsJson: String): List<String> = try {
        val arr = JSONArray(tagsJson)
        (0 until arr.length()).map { arr.getString(it) }
    } catch (_: Exception) {
        emptyList()
    }
}
