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

package org.teslasoft.assistant.preferences.memory.context

import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.ScoredMemory
import org.teslasoft.assistant.preferences.memory.librarian.SavedMemorySearch

/**
 * Code-based context assistance: subject tracking (conversation_recall_plan.md
 * G.9, Owner 2026-11-16), exactly the evaluated `subject_anchor` method of
 * recall_carryover_holdout/final_methods.json. Its numbers are not tuned.
 *
 *  - A user message sets the subject when it has a confident match of its own:
 *    a memory it matched by meaning and keywords together, by meaning with a
 *    stand-out of at least [CONFIDENT_STANDOUT], or through a section of a long
 *    message. Those memories become the chat's subject.
 *  - A message with no confident match of its own is sent its own matches,
 *    then the subject's memories it did not already find.
 *  - A later confident match replaces the subject. There is no turn limit.
 *
 * A +3 memory matched only through the top-match rule fails the meaning gate,
 * so it never sets the subject by itself.
 *
 * The subject lives only in [SubjectStore], in memory, per chat and embedding
 * model. A carried memory is always the memory as stored now: one that was
 * deleted, disabled, edited out of scope or is otherwise no longer eligible is
 * never carried, and an edit applies at once.
 *
 * After the app restarts (or when the helper is first turned on) a chat has no
 * known subject. The first time such a chat sends a message with no confident
 * match, up to [REBUILD_MESSAGES] earlier user messages are searched, newest
 * first, and the first with a confident match sets the subject. This costs
 * those extra searches once per chat per app run, and only when needed.
 */
class CodeBasedAssistant(private val store: SubjectStore = SubjectStore.shared) : ContextAssistant {

    companion object {
        val CONFIDENT_STANDOUT get() = MemoryConfiguration.EMBEDDING_GEMMA.calibration.savedMemory.confidentSubjectStandout
        val REBUILD_MESSAGES get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.contextAssistance.rebuildMessages

        /** The message's own confident matches, in its own order. */
        fun confident(result: SavedMemorySearch.Result, standout: Double = CONFIDENT_STANDOUT): List<ScoredMemory> {
            val numbers = result.whole.explanations.associateBy { it.memory.memoryId }
            return result.ranked.filter { scored ->
                val id = scored.memory.memoryId
                val e = numbers[id]
                id in result.sectionIds || (e != null && e.passedMeaning &&
                    (e.passedKeyword || (e.standout ?: 0.0) >= standout))
            }
        }

        /**
         * One message under subject tracking, without any stored state: the
         * subject after this message, and the memories it adds. [subject] is
         * the chat's subject before this message (empty for none).
         */
        fun step(
            own: SavedMemorySearch.Result, subject: List<ScoredMemory>, standout: Double = CONFIDENT_STANDOUT
        ): Pair<List<ScoredMemory>, List<ScoredMemory>> {
            val confident = confident(own, standout)
            if (confident.isNotEmpty()) return confident to emptyList()
            val have = own.ranked.map { it.memory.memoryId }.toSet()
            return subject to subject.filter { it.memory.memoryId !in have }
        }
    }

    override fun assist(input: ContextAssistant.Input): ContextAssistant.Assistance {
        val tag = input.modelTag
        val configuration = MemoryConfiguration.forTag(tag)
        val standout = configuration.calibration.savedMemory.confidentSubjectStandout
        val ownConfident = confident(input.own, standout)
        if (ownConfident.isNotEmpty()) {
            val anchor = input.message.takeIf { it.isNotBlank() }
            return ContextAssistant.Assistance(
                ContextAssistant.Output.Nothing,
                commit = { store.put(input.chatId, tag, ownConfident, configuration.processing.contextAssistance.subjectMaxChats, anchor) }
            )
        }

        var entry = store.getEntry(input.chatId, tag)
        if (entry == null) {
            val rebuilt = input.earlierUserMessages.asSequence()
                .take(configuration.processing.contextAssistance.rebuildMessages)
                .mapNotNull { text ->
                    input.searchEarlier(text)?.let { confident(it, standout) }
                        ?.takeIf { it.isNotEmpty() }
                        ?.let { text to it }
                }
                .firstOrNull()
            entry = if (rebuilt != null) SubjectStore.Snapshot(rebuilt.second, rebuilt.first)
            else SubjectStore.Snapshot(emptyList(), null)
        }

        val subject = entry.subject
        val anchor = entry.anchorMessage ?: input.earlierUserMessages.firstOrNull()
        var rescoredLoaded = false
        var rescoredById: Map<String, ScoredMemory> = emptyMap()
        fun rescore(memoryId: String): ScoredMemory? {
            if (!rescoredLoaded) {
                rescoredLoaded = true
                rescoredById = anchor?.takeIf { it.isNotBlank() }
                    ?.let { input.searchEarlier(it) }
                    ?.let { confident(it, standout).associateBy { s -> s.memory.memoryId } }
                    .orEmpty()
            }
            return rescoredById[memoryId]
        }

        val refreshedSubject = ArrayList<ScoredMemory>(subject.size)
        for (carried in subject) {
            val current = input.eligible[carried.memory.memoryId] ?: continue
            if (searchableTextSame(carried.memory, current)) {
                refreshedSubject.add(carried.copy(memory = current))
            } else {
                // Searchable wording or tags changed since this memory anchored the
                // subject: re-verify against the anchor message so minor wording
                // updates stay carried with a fresh score, while edits to an
                // unrelated topic are dropped instead of keeping the stale score.
                rescore(current.memoryId)?.let { fresh ->
                    refreshedSubject.add(fresh.copy(memory = current))
                }
            }
        }

        val have = input.own.ranked.map { it.memory.memoryId }.toSet()
        val current = refreshedSubject.filter { it.memory.memoryId !in have }
        val output = if (current.isEmpty()) ContextAssistant.Output.Nothing
        else ContextAssistant.Output.Carry(current, anchor)
        val nextAnchor = if (refreshedSubject.isEmpty()) null else entry.anchorMessage
        return ContextAssistant.Assistance(
            output,
            commit = { store.put(input.chatId, tag, refreshedSubject, configuration.processing.contextAssistance.subjectMaxChats, nextAnchor) }
        )
    }

    private fun searchableTextSame(previous: RetrievableMemory, current: RetrievableMemory): Boolean =
        previous.content == current.content &&
            (previous.embeddingText ?: "") == (current.embeddingText ?: "") &&
            previous.tagsJson == current.tagsJson
}

/**
 * Each chat's current subject for Code-based context assistance, kept in
 * memory for the app process only and never written to disk. An entry belongs
 * to one chat and one embedding model: a different model's subject is
 * dropped, and a deleted chat's subject is removed ([forget]). Bounded to the
 * most recently used [MAX_CHATS] chats.
 */
class SubjectStore {
    companion object {
        val MAX_CHATS get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.contextAssistance.subjectMaxChats
        val shared = SubjectStore()
    }

    data class Snapshot(val subject: List<ScoredMemory>, val anchorMessage: String? = null)

    private class Entry(val modelTag: String?, val snapshot: Snapshot)

    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)

    /** The chat's subject, empty when it has none, or null when it is not
     *  known in this app run for this model. */
    @Synchronized
    fun get(chatId: String, modelTag: String?): List<ScoredMemory>? = getEntry(chatId, modelTag)?.subject

    @Synchronized
    internal fun getEntry(chatId: String, modelTag: String?): Snapshot? {
        val entry = entries[chatId] ?: return null
        if (entry.modelTag != modelTag) {
            entries.remove(chatId)
            return null
        }
        return entry.snapshot
    }

    @Synchronized
    fun put(
        chatId: String,
        modelTag: String?,
        subject: List<ScoredMemory>,
        maximumChats: Int = MAX_CHATS,
        anchorMessage: String? = null
    ) {
        entries[chatId] = Entry(modelTag, Snapshot(subject, anchorMessage))
        while (entries.size > maximumChats.coerceAtLeast(0)) entries.remove(entries.keys.first())
    }

    @Synchronized
    fun forget(chatId: String) {
        entries.remove(chatId)
    }

    @Synchronized
    fun clear() {
        entries.clear()
    }
}
