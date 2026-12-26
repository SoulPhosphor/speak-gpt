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

package org.teslasoft.assistant.preferences.memory.enforcer

import com.aallam.openai.api.chat.ChatMessage
import com.aallam.openai.api.chat.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.RetrievableMemory
import org.teslasoft.assistant.preferences.memory.ScoredMemory

import java.time.LocalDate
import java.time.ZoneId
import java.time.Instant
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.RepeatDate
import org.teslasoft.assistant.preferences.memory.MentionDate
import org.teslasoft.assistant.preferences.memory.MemorySeedCodec
import org.teslasoft.assistant.preferences.memory.PendingReview
import org.teslasoft.assistant.preferences.memory.PendingReviewCodec
import org.teslasoft.assistant.preferences.memory.MemoryMatch

class SavedMemoryDeliveryTest {
    private val christmas = LocalDate.of(2026, 12, 25)

    @Test fun calendarBoundaries() {
        val instant = Instant.parse("2026-12-25T06:00:00Z")
        val today = instant.atZone(ZoneId.of("America/Chicago")).toLocalDate()
        val west = instant.atZone(ZoneId.of("America/Los_Angeles")).toLocalDate()
        assertEquals("Date: Fri, Dec 25, 2026", MemoryDate.header(today))
        assertEquals("[Tomorrow]", MemoryDate(today).timing(west).tag)
        assertEquals("[Today]", MemoryDate(today).timing(today).tag)
        val leap = MemoryDate(LocalDate.of(2024, 2, 29), RepeatDate.YEARLY)
        assertEquals("[Today]", leap.timing(LocalDate.of(2027, 2, 28)).tag)
        assertEquals("[Tomorrow]", leap.timing(LocalDate.of(2028, 2, 28)).tag)
        val end = MemoryDate(LocalDate.of(2026, 1, 31), RepeatDate.MONTHLY)
        assertEquals("[Today]", end.timing(LocalDate.of(2026, 2, 28)).tag)
        assertEquals("[In 2 days]", end.timing(LocalDate.of(2026, 3, 29)).tag)
        assertEquals("[In 3 days]", MemoryDate(LocalDate.of(2020, 1, 2), RepeatDate.YEARLY)
            .timing(LocalDate.of(2026, 12, 30)).tag)
        assertTrue(MemoryDate(today).timing(today.plusDays(2)).due)
        assertFalse(MemoryDate(today).timing(today.plusDays(3)).due)
    }

    @Test fun firstReminderAfterMidnightMovesAndDisappearsWithoutBullets() {
        val original = retrievable("d", "Dentist appointment").copy(importantDate = MemoryDate(christmas.plusDays(3)))
        fun live(day: LocalDate, item: RetrievableMemory) = SavedMemoryDelivery.LiveState(
            true, mapOf("d" to item), { null }, emptyMap(), "No Type",
            today = day, shareToday = true, dateReminders = true)
        val start = deliveryOf()
        val history = listOf(ChatMessage(role = ChatRole.User, content = "Hi"))
        val before = start.revalidateWith(live(christmas.minusDays(1), original)) as SavedMemoryDelivery.Revalidation.Updated
        val first = start.applyTo(history, before)
        assertEquals("Date: Thu, Dec 24, 2026", first.first().content)
        val due = before.delivery.revalidateWith(live(christmas, original)) as SavedMemoryDelivery.Revalidation.Updated
        val second = before.delivery.applyTo(first, due)
        assertEquals("Date: Fri, Dec 25, 2026\n[In 3 days] Dentist appointment", second.first().content)
        assertEquals(2, second.size)
        val moved = original.copy(importantDate = MemoryDate(christmas.plusDays(9)))
        val changed = due.delivery.revalidateWith(live(christmas, moved)) as SavedMemoryDelivery.Revalidation.Updated
        assertEquals("Date: Fri, Dec 25, 2026", due.delivery.applyTo(second, changed).first().content)
        assertTrue(changed.memoryReferences.isEmpty())
        val overlap = deliveryOf(auto = listOf(original))
        val once = overlap.revalidateWith(live(christmas, original)) as SavedMemoryDelivery.Revalidation.Updated
        assertEquals(1, once.memoryReferences.size)
        assertNull(once.prompt)
        val disabled = once.delivery.revalidateWith(live(christmas, original).copy(
            shareToday = false, dateReminders = false)) as SavedMemoryDelivery.Revalidation.Updated
        assertNull(disabled.delivery.datePrefix)
        assertTrue(disabled.prompt!!.contains("[In 3 days] Dentist appointment"))
        val returned = once.delivery.applyTo(second, disabled)
        assertEquals(2, returned.size)
        assertEquals(disabled.prompt, returned.first().content)
    }

    @Test fun restrictionsAndDateOnlyEditsSurviveReviewAndRestore() {
        val date = MemoryDate(christmas, remind = false, mention = MentionDate.OTHER, rule = "Keep it casual")
        assertEquals("[In 2 days | Rule: Keep it casual]", date.timing(christmas.minusDays(2)).tag)
        assertEquals("[Today | Only if user brings it up]", date.copy(mention = MentionDate.USER_FIRST).timing(christmas).tag)
        assertFalse(date.timing(christmas).due)
        val old = record("meeting", "Meeting", "draft")
        val updated = old.copy(importantDate = date)
        val restored = PendingReviewCodec.decode(PendingReviewCodec.encode(PendingReview(old, updated)))
        assertEquals(date, restored.edited.importantDate)
        assertNull(restored.original.importantDate)
        assertEquals(date, MemorySeedCodec.decodeSingleMemory(MemorySeedCodec.encodeSingleMemory(updated))?.importantDate)
        assertFalse(PendingReview.fingerprint(old) == PendingReview.fingerprint(updated))
        val candidate = MemoryMatch.Candidate("Meeting", "real_life", null, emptyList(), date)
        val existing = MemoryMatch.Existing("old", "Meeting", "real_life", null, "active", emptyList(), date)
        assertEquals(MemoryMatch.Relation.ALREADY_PRESENT, MemoryMatch.relate(candidate, existing))
        assertTrue(MemoryMatch.classify(candidate.copy(importantDate = date.copy(date = christmas.plusDays(1))),
            listOf(existing)) is MemoryMatch.Outcome.Possible)
    }


    private fun retrievable(
        id: String,
        content: String,
        scope: String = "real_life",
        tagsJson: String = "[]",
        embeddingText: String? = null
    ) = RetrievableMemory(id, scope, content, embeddingText, 0, "2026-12-25T00:00:00Z", null, tagsJson = tagsJson)

    private fun record(id: String, content: String, status: String = "active") = MemoryRecord(
        memoryId = id, scope = "real_life", content = content, embeddingText = null,
        tagsJson = "[]", importance = 0, worldIds = emptyList(), roleplayCharacterIds = emptyList(),
        campaignIds = emptyList(), projectIds = emptyList(), protectionJson = null, modeHintsJson = "[]",
        createdAt = "2026-12-25T00:00:00Z", updatedAt = null, status = status, supersedes = null,
        companionIds = emptyList(), entityRefs = emptyList(), changeLog = emptyList()
    )

    private fun deliveryOf(
        auto: List<RetrievableMemory> = emptyList(),
        manual: List<RetrievableMemory> = emptyList()
    ): SavedMemoryDelivery {
        val autoAssembled = auto.map { ManualMemoryPriority.assemble(it, 0.8f, 0.7f) }
        val manualAssembled = manual.map { ManualMemoryPriority.assemble(it, 1f, 1f) }
        val kept = manualAssembled + autoAssembled
        val prompt = PromptAssembler.render(AssemblyComponents(memories = kept)).takeIf { it.isNotBlank() }
        val refs = kept.map {
            ActiveMemoryReference(ActiveMemoryReference.SOURCE_MEMORY, it.memoryId, "No Type", PromptAssembler.renderMemoryLine(it))
        }
        return SavedMemoryDelivery(
            prompt = prompt,
            chatId = "chat-1",
            manualMemoryIds = manual.map { it.memoryId },
            automaticMemories = autoAssembled,
            manualMemories = manualAssembled,
            references = refs,
            automaticSnapshots = auto.associate { it.memoryId to SavedMemoryDelivery.SearchableSnapshot.of(it) },
            selectionQueries = listOf("When is the meeting?")
        )
    }

    @Test
    fun unchangedMemoriesReturnUnchangedWithoutReverifying() {
        val m1 = retrievable("m1", "The meeting is on Thursday.")
        val delivery = deliveryOf(auto = listOf(m1))
        var reverifyCalls = 0
        val res = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = true,
            eligibleAutomatic = mapOf("m1" to m1),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type",
            reverifyEditedAutomatic = { reverifyCalls++; null }
        ))
        assertTrue(res is SavedMemoryDelivery.Revalidation.Unchanged)
        assertEquals(0, reverifyCalls)
    }

    @Test
    fun automaticMemoryEditedOnSameTopicDuringWaitRefreshesPromptAndReferences() {
        val m1 = retrievable("m1", "The meeting is on Tuesday.")
        val delivery = deliveryOf(auto = listOf(m1))
        val edited = retrievable("m1", "The meeting moved to Thursday.")
        val res = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = true,
            eligibleAutomatic = mapOf("m1" to edited),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type",
            reverifyEditedAutomatic = { current -> ScoredMemory(current, 0.82f, 0.91f) }
        )) as SavedMemoryDelivery.Revalidation.Updated

        assertTrue(res.prompt!!.contains("Thursday"))
        assertFalse(res.prompt!!.contains("Tuesday"))
        assertEquals("- The meeting moved to Thursday.", res.memoryReferences.single().sentText)
        assertEquals(0.91f, res.delivery.automaticMemories.single().score, 0.001f)
        assertEquals(
            SavedMemoryDelivery.SearchableSnapshot.of(edited),
            res.delivery.automaticSnapshots["m1"]
        )

        val msgs = listOf(
            ChatMessage(ChatRole.System, "Base system"),
            ChatMessage(ChatRole.System, delivery.prompt!!),
            ChatMessage(ChatRole.User, "When is the meeting?")
        )
        val updatedMsgs = delivery.applyTo(msgs, res.prompt)
        assertEquals(3, updatedMsgs.size)
        assertEquals(res.prompt, updatedMsgs[1].content)
    }

    @Test
    fun automaticMemoryRewrittenToUnrelatedTextDuringWaitIsDropped() {
        val m1 = retrievable("m1", "The meeting is on Tuesday.")
        val delivery = deliveryOf(auto = listOf(m1))
        val rewritten = retrievable("m1", "Private vault combination is 849201.")

        // Failing relevance re-check (or default fail-closed callback) drops the rewritten memory.
        val dropped = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = true,
            eligibleAutomatic = mapOf("m1" to rewritten),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        )) as SavedMemoryDelivery.Revalidation.Updated

        assertNull(dropped.prompt)
        assertTrue(dropped.memoryReferences.isEmpty())
        assertTrue(dropped.delivery.automaticMemories.isEmpty())
    }

    @Test
    fun automaticMemoryWithChangedTagsOrEmbeddingTextMustReverifyRelevance() {
        val m1 = retrievable("m1", "The meeting is on Tuesday.", tagsJson = "[\"meeting\"]")
        val delivery = deliveryOf(auto = listOf(m1))
        val retagged = retrievable("m1", "The meeting is on Tuesday.", tagsJson = "[\"unrelated\"]")
        var reverifyCalls = 0
        val res = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = true,
            eligibleAutomatic = mapOf("m1" to retagged),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type",
            reverifyEditedAutomatic = { reverifyCalls++; null }
        )) as SavedMemoryDelivery.Revalidation.Updated

        assertEquals(1, reverifyCalls)
        assertNull(res.prompt)
        assertTrue(res.memoryReferences.isEmpty())
    }

    @Test
    fun retiredDeletedOrDisabledAutomaticMemoryIsStrippedBeforeDispatch() {
        val m1 = retrievable("m1", "Old plan on Tuesday.")
        val delivery = deliveryOf(auto = listOf(m1))

        // Deleted / retired / moved out of scope -> absent from eligibleAutomatic
        val stripped = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = true,
            eligibleAutomatic = emptyMap(),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        )) as SavedMemoryDelivery.Revalidation.Updated
        assertNull(stripped.prompt)
        assertTrue(stripped.memoryReferences.isEmpty())

        // Memory toggled off or companion set to None -> automaticAllowed = false
        val disabled = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = false,
            eligibleAutomatic = mapOf("m1" to m1),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        )) as SavedMemoryDelivery.Revalidation.Updated
        assertNull(disabled.prompt)
        assertTrue(disabled.memoryReferences.isEmpty())

        val msgs = listOf(
            ChatMessage(ChatRole.System, "Base system"),
            ChatMessage(ChatRole.System, delivery.prompt!!),
            ChatMessage(ChatRole.User, "Hi")
        )
        val cleaned = delivery.applyTo(msgs, disabled.prompt)
        assertEquals(2, cleaned.size)
        assertEquals("Base system", cleaned[0].content)
        assertEquals("Hi", cleaned[1].content)
    }

    @Test
    fun manuallyAttachedSupersededMemoryStaysAllowedWhileDeletedOrArchivedIsRejected() {
        val mManual = retrievable("manual-1", "User explicitly attached this historical note.")
        val delivery = deliveryOf(manual = listOf(mManual))

        // Superseded manual attachment remains allowed (owner decision: conscious user choice).
        val supersededResult = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = false,
            eligibleAutomatic = emptyMap(),
            loadManual = { record("manual-1", "User explicitly attached this historical note.", status = "superseded") },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        ))
        assertTrue(supersededResult is SavedMemoryDelivery.Revalidation.Unchanged)

        // Archived or deleted manual attachment is rejected.
        val archivedResult = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = false,
            eligibleAutomatic = emptyMap(),
            loadManual = { record("manual-1", "User explicitly attached this historical note.", status = "archived") },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        ))
        assertTrue(archivedResult is SavedMemoryDelivery.Revalidation.InvalidManual)

        val deletedResult = delivery.revalidateWith(SavedMemoryDelivery.LiveState(
            automaticAllowed = false,
            eligibleAutomatic = emptyMap(),
            loadManual = { null },
            typeNames = emptyMap(),
            fallbackTypeLabel = "No Type"
        ))
        assertTrue(deletedResult is SavedMemoryDelivery.Revalidation.InvalidManual)
    }
}
