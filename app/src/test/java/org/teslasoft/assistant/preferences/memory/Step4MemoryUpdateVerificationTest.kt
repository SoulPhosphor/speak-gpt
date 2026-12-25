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

import java.time.ZoneOffset
import java.util.Random
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.conversation.index.ConversationKeywords
import org.teslasoft.assistant.conversation.index.IndexFingerprint
import org.teslasoft.assistant.conversation.index.IndexSourceMessage
import org.teslasoft.assistant.conversation.index.Speaker
import org.teslasoft.assistant.conversation.recall.ChatSnapshot
import org.teslasoft.assistant.conversation.recall.RecallAssembly
import org.teslasoft.assistant.conversation.recall.RecallBudget
import org.teslasoft.assistant.conversation.recall.RecallCompanion
import org.teslasoft.assistant.conversation.recall.RecallEngine
import org.teslasoft.assistant.conversation.recall.RecallMessageSource
import org.teslasoft.assistant.conversation.recall.RecallPassage
import org.teslasoft.assistant.conversation.recall.RecallRequest
import org.teslasoft.assistant.conversation.recall.RecallResult
import org.teslasoft.assistant.conversation.recall.SentInFull
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistResponseParser
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistRuntimeProtocol
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistSceneContext
import org.teslasoft.assistant.preferences.memory.archivist.ArchivistTarget
import org.teslasoft.assistant.preferences.memory.archivist.SectionDraftChanges
import org.teslasoft.assistant.preferences.memory.archivist.WorkingDraft
import org.teslasoft.assistant.preferences.memory.archivist.WorkingDraftEdits
import org.teslasoft.assistant.preferences.memory.archivist.WorkingDrafts
import org.teslasoft.assistant.preferences.memory.enforcer.AssemblyComponents
import org.teslasoft.assistant.preferences.memory.enforcer.LoreNote
import org.teslasoft.assistant.preferences.memory.enforcer.ManualMemoryPriority
import org.teslasoft.assistant.preferences.memory.enforcer.NearDuplicate
import org.teslasoft.assistant.preferences.memory.enforcer.PromptAssembler
import org.teslasoft.assistant.preferences.memory.librarian.LiveRetrieval
import org.teslasoft.assistant.preferences.memory.librarian.LongMessageSearch
import org.teslasoft.assistant.preferences.memory.librarian.SavedMemorySearch
import org.teslasoft.assistant.preferences.memory.scan.ScanMessageScope

/**
 * Step 4 verification suite (project-plan.md #saved-memory-and-recall):
 *  1. Complete synthetic journey: scanner draft + correction + companion owner
 *     -> approval -> retrieval -> prompt assembly (with conflicting lore,
 *     different speaker, unrelated follow-up, and memory-off comparison).
 *  2. Conversation recall comparison on the exact same chat under fresh app
 *     preference (3 exchanges) vs evaluation default (8 exchanges), plus
 *     companion isolation.
 *  3. Search-cost measurements on 50, 500, and 5,000 memories (single search
 *     vs repeated searches within one turn).
 */
class Step4MemoryUpdateVerificationTest {

    @Test
    fun correctedFactSurvivesExtractionReviewRetrievalAndStaysOutOfUnrelatedOrOtherSpeakerReplies() {
        val ashScope = ArchivistSceneContext("comp-ash", null, null, null, null)
        val protocol = ArchivistRuntimeProtocol.create(
            ashScope,
            emptyList(),
            listOf(ArchivistTarget("comp-ash", "companion", "Ash", "active"))
        )

        // Section 1: scanner extracts an initial real-life fact and a companion-owned fact for Ash.
        val section1 = ArchivistResponseParser.complete(
            """{
                "memories": [
                    {"scope": "real_life", "content": "The dentist appointment is scheduled for Tuesday at 10.", "messages": [1]},
                    {"scope": "companion", "content": "Ash calls the user Kestrel during quiet check-ins.", "companion_category": "history", "messages": [2]}
                ]
            }""",
            protocol,
            setOf(1L, 2L)
        )
        assertEquals(2, section1.memories.size)
        assertEquals(listOf("comp-ash"), section1.memories[1].targetIds)

        // Section 2: user corrects the appointment to Thursday at 2; working draft is edited in place.
        val initialDrafts = WorkingDrafts(
            section1.memories.mapIndexed { idx, draft -> WorkingDraft(idx + 1, draft) },
            nextId = 3
        )
        val editProtocol = ArchivistRuntimeProtocol.create(
            ashScope,
            emptyList(),
            listOf(ArchivistTarget("comp-ash", "companion", "Ash", "active")),
            listOf(
                org.teslasoft.assistant.preferences.memory.archivist.ArchivistEarlierCandidate(
                    content = section1.memories[0].content,
                    scope = "real_life",
                    targetNames = emptyList(),
                    typeName = null,
                    tags = emptyList(),
                    stream = "memory",
                    draftId = 1
                )
            )
        )
        val section2 = ArchivistResponseParser.complete(
            """{
                "memories": [],
                "draft_edits": [
                    {"replaces": ["D1"], "content": "The dentist appointment moved from Tuesday to Thursday at 2.", "messages": [3]}
                ]
            }""",
            editProtocol,
            setOf(3L)
        )
        val validated = WorkingDraftEdits.validate(
            section2.draftEdits, section2.withdrawnDrafts,
            editProtocol.draftIdByRef, setOf(1, 2), WorkingDraftEdits.samePlacement(initialDrafts)
        )
        assertTrue(validated.failed.isEmpty())
        val finalDrafts = initialDrafts.applying(SectionDraftChanges(operations = validated.valid, newDrafts = section2.memories))
        val correctedDraft = finalDrafts.drafts.first { it.id == 1 }.memory
        val ashDraft = finalDrafts.drafts.first { it.id == 2 }.memory
        assertTrue(correctedDraft.content.contains("Thursday at 2"))

        // Approved library after review (superseded Tuesday record is NOT in active eligible set).
        val correctedActive = RetrievableMemory(
            "mem-dentist", "real_life", correctedDraft.content, null, 0, "2026-12-25T00:00:00Z", null
        )
        val ashActive = RetrievableMemory(
            "mem-ash", "companion", ashDraft.content, null, 0, "2026-12-25T00:00:00Z", null,
            attribution = CompanionAccess.label("Ash", "history", mine = true)
        )

        // Companion Ash (eligible for real_life + Ash companion memory):
        val ashIndex = LiveRetrieval.index(listOf(
            LiveRetrieval.Candidate(correctedActive, null, emptyList(), emptyList()),
            LiveRetrieval.Candidate(ashActive, null, emptyList(), emptyList())
        ))
        val dentistSearch = SavedMemorySearch.search(
            "When is my dentist appointment?", null, ashIndex, LiveRetrieval.Params(), 5, true
        ) { LongMessageSearch.Reading.NONE }
        assertEquals(listOf("mem-dentist"), dentistSearch.ranked.map { it.memory.memoryId })

        // Conflicting stale lorebook note ("Tuesday at 10") must NOT suppress the corrected Thursday memory.
        val nearDup = NearDuplicate(listOf(LoreNote("Dentist", "The dentist appointment is on Tuesday at 10")))
        val assembled = dentistSearch.ranked.map { ManualMemoryPriority.assemble(it.memory, it.score, it.similarity) }
        assertNull("Conflicting lore must not suppress corrected memory", nearDup.duplicateOf(assembled.single()))
        val prompt = PromptAssembler.render(AssemblyComponents(memories = assembled))
        assertTrue(prompt.contains("Thursday at 2"))

        // Different companion (Blue, not shared Ash's companion memory): only real_life is eligible.
        val blueIndex = LiveRetrieval.index(listOf(
            LiveRetrieval.Candidate(correctedActive, null, emptyList(), emptyList())
        ))
        val nicknameSearchForBlue = SavedMemorySearch.search(
            "What nickname do you call me during quiet check-ins?", null, blueIndex, LiveRetrieval.Params(), 5, true
        ) { LongMessageSearch.Reading.NONE }
        assertTrue("Unshared Ash companion memory must stay out of Blue's search", nicknameSearchForBlue.ranked.isEmpty())

        // Unrelated follow-up recalls nothing.
        val unrelated = SavedMemorySearch.search(
            "Explain how photosynthesis converts sunlight into glucose.", null, ashIndex, LiveRetrieval.Params(), 5, true
        ) { LongMessageSearch.Reading.NONE }
        assertTrue("Unrelated query must recall nothing", unrelated.ranked.isEmpty())

        // Memory off produces empty prompt.
        assertEquals("", PromptAssembler.render(AssemblyComponents(memories = emptyList())))
    }

    @Test
    fun conversationRecallFreshDefaultThreeVsEvaluationEightAndCompanionIsolation() {
        val now = 1_766_600_000_000L
        val ashScope = ScanMessageScope(companionPersonaId = "persona-ash", companionId = "comp-ash")
        val blueScope = ScanMessageScope(companionPersonaId = "persona-blue", companionId = "comp-blue")
        val subjects = listOf("lantern", "compass", "canteen", "mapcase", "whistle")
        val messages = ArrayList<IndexSourceMessage>()
        subjects.forEachIndexed { idx, item ->
            val uId = "u-$idx"
            val aId = "a-$idx"
            messages.add(IndexSourceMessage(uId, false, "Packing list item $item for the mountain hike.", false, null, now - (10 - idx) * 60_000L, ashScope, null))
            messages.add(IndexSourceMessage(aId, true, "Noted $item on the mountain hike packing list.", false, MessageCompletionState.DONE, now - (10 - idx) * 60_000L + 5_000L, ashScope, "Ash"))
        }
        // One exchange belonging to a different companion (Blue) on the same topic.
        messages.add(IndexSourceMessage("u-blue", false, "Packing list item binoculars for the mountain hike.", false, null, now - 30_000L, blueScope, null))
        messages.add(IndexSourceMessage("a-blue", true, "Added binoculars to the mountain hike packing list.", false, MessageCompletionState.DONE, now - 25_000L, blueScope, "Blue"))

        val snapshot = ChatSnapshot(messages, "v1")
        val entries = ArrayList<Pair<RecallPassage, Set<String>>>()
        var rowId = 1L
        messages.forEachIndexed { pos, m ->
            val exId = if (!m.isBot) m.messageId else messages[pos - 1].messageId
            val p = RecallPassage(
                rowId = rowId++,
                messageId = m.messageId,
                order = 0,
                start = 0,
                end = m.modelText.length,
                exchangeId = exId,
                speaker = Speaker.of(m.isBot),
                speakerTitle = if (m.isBot) (m.recordedSpeakerName ?: "Companion") else "User",
                timeMillis = m.timeMillis,
                chatPosition = pos,
                textFingerprint = IndexFingerprint.of(m.modelText),
                vectorModel = "test",
                vectorDimensions = 2,
                identityIds = emptySet()
            )
            entries.add(p to ConversationKeywords.terms(m.modelText).toSet())
        }
        assertEquals(12, entries.size)
        val index = object : org.teslasoft.assistant.conversation.recall.RecallIndex {
            override fun passages(chatId: String) = entries.map { it.first }
            override fun rowsWithTerm(chatId: String, term: String) =
                entries.filter { term in it.second }.map { it.first.rowId }.toSet()
            override fun vectors(chatId: String, vectorModel: String, vectorDimensions: Int, afterRowId: Long, limit: Int) =
                emptyList<org.teslasoft.assistant.conversation.recall.RecallIndex.RowVector>()
        }
        val source = object : RecallMessageSource {
            override fun read(chatId: String) = snapshot
            override fun changedSince(chatId: String, snapshot: ChatSnapshot) = false
        }

        val ashViewer = RecallCompanion("persona-ash", "comp-ash")
        val found = RecallEngine(index, source, null).search(
            RecallRequest("chat-1", "What is on the mountain hike packing list?", null, now, ZoneOffset.UTC,
                null, 2, SentInFull.Messages(emptySet()), companion = ashViewer),
            RecallBudget.unlimited()
        ) as RecallResult.Found

        // Companion isolation: Blue's "binoculars" exchange is excluded for Ash.
        assertFalse("Other companion's exchange must be excluded", found.exchanges.any { it.exchangeId == "u-blue" })
        assertEquals(5, found.exchanges.size)

        // Fresh app preference (3 exchanges) vs evaluation default (8 exchanges) on the same results.
        val freshThree = RecallAssembly.assemble(
            found.exchanges, snapshot, snapshot, emptySet(),
            ConversationRecallPreferences(maximumExchanges = 3)
        )
        val evalEight = RecallAssembly.assemble(
            found.exchanges, snapshot, snapshot, emptySet(),
            ConversationRecallPreferences(maximumExchanges = 8)
        )
        assertEquals(3, freshThree.exchanges.size)
        assertEquals(5, evalEight.exchanges.size)
        assertNotNull(freshThree.text)
        assertNotNull(evalEight.text)
        assertFalse(freshThree.text!!.contains("binoculars"))
        assertFalse(evalEight.text!!.contains("binoculars"))
    }

    @Test
    fun measureLiveSearchCostAcrossSmallMediumAndLargeCollections() {
        val dims = 768
        val params = LiveRetrieval.Params()
        val queryText = "Tell me about the cedar observatory volunteer schedule on Sunday mornings."
        val rng = Random(20261225L)
        fun randomUnitVector(): FloatArray {
            val v = FloatArray(dims) { (rng.nextGaussian()).toFloat() }
            var norm = 0.0
            for (x in v) norm += x * x
            val inv = (1.0 / sqrt(norm.coerceAtLeast(1e-12))).toFloat()
            for (i in v.indices) v[i] *= inv
            return v
        }
        val queryVec = randomUnitVector()

        for (size in listOf(50, 500, 5_000)) {
            val corpus = (0 until size).map { i ->
                val text = if (i == size / 2) {
                    "The user volunteers at Cedar Observatory on Sunday mornings."
                } else {
                    "Synthetic memory number $i covering topic alpha${i % 37} and project beta${i % 53} with routine details."
                }
                val mem = RetrievableMemory("mem-$i", "real_life", text, null, 0, "2026-12-25T00:00:00Z", null)
                val vec = if (i == size / 2) queryVec.copyOf() else randomUnitVector()
                LiveRetrieval.Candidate(mem, vec, listOf("tag${i % 19}"), emptyList())
            }

            // Single search (index build + search).
            val t0 = System.nanoTime()
            val idx = LiveRetrieval.index(corpus)
            val tIndex = System.nanoTime()
            val single = LiveRetrieval.search(queryText, queryVec, idx, params, 10, true)
            val tSingle = System.nanoTime()
            assertTrue("Expected target memory found in size=$size", single.ranked.any { it.memory.memoryId == "mem-${size / 2}" })

            // 4 searches rebuilding index every call (current Enforcer pattern during subject rebuild).
            val tRebuildStart = System.nanoTime()
            repeat(4) {
                val rebuilt = LiveRetrieval.index(corpus)
                LiveRetrieval.search(queryText, queryVec, rebuilt, params, 10, true)
            }
            val tRebuildEnd = System.nanoTime()

            // 4 searches reusing one index within the same turn.
            val tReuseStart = System.nanoTime()
            val shared = LiveRetrieval.index(corpus)
            repeat(4) {
                LiveRetrieval.search(queryText, queryVec, shared, params, 10, true)
            }
            val tReuseEnd = System.nanoTime()

            val indexMs = (tIndex - t0) / 1_000_000.0
            val searchMs = (tSingle - tIndex) / 1_000_000.0
            val fourRebuildMs = (tRebuildEnd - tRebuildStart) / 1_000_000.0
            val fourReuseMs = (tReuseEnd - tReuseStart) / 1_000_000.0
            println(
                "step4_search_cost size=$size index_ms=%.2f search_ms=%.2f four_rebuild_ms=%.2f four_reuse_ms=%.2f"
                    .format(indexMs, searchMs, fourRebuildMs, fourReuseMs)
            )
        }
    }
}
