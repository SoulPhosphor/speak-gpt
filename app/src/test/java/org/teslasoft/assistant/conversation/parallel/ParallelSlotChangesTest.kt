package org.teslasoft.assistant.conversation.parallel

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.SetupModel
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.MessageBookmarks
import org.teslasoft.assistant.preferences.ModelBookmarks

class ParallelSlotChangesTest {
    private fun history(): List<HashMap<String, Any>> = Gson().fromJson(
        javaClass.classLoader!!.getResource("response-groups/history.json")!!.readText(),
        object : TypeToken<List<HashMap<String, Any>>>() {}.type)

    private fun replacement(group: ResponseGroup): ParallelSlotInput {
        val old = group.slots.single { it.slotId == group.foregroundSlotId }
        val parts = group.input.parts.associateBy { it.partId }
        return ParallelSlotInput(old.assignment.copy(modelId = "new-model", capabilities = mapOf("replacement" to "true")),
            old.promptPartIds.map {
                val part = parts.getValue(it)
                part.text?.let { text -> ParallelInputPart.Text(text) } ?: ParallelInputPart.Attachment(part.attachment!!)
            })
    }

    @Test fun removingFailedSlotKeepsOtherBookmarksHistoryAndAssignments() {
        val rows = history()
        val stopped = ResponseGroupEdits.interrupted(ModelBookmarks.group(rows[2])!!)
        val failed = stopped.slots[2]
        val group = ResponseGroupEdits.browse(stopped, failed.slotId, failed.versions.last().versionId)
        val row = ResponseGroupEdits.install(rows[2], group)
        MessageBookmarks.setDetails(row, "Keep", "Primary", 1)
        ModelBookmarks.update(row, failed.slotId, hashMapOf("bookmark" to true))
        val changed = ParallelSlotChanges.change(group, null, 42)
        val saved = ParallelSlotChanges.row(row, group, changed)
        assertEquals(group.slots - failed, changed.slots)
        assertEquals(group.primarySlotId, changed.primarySlotId)
        assertEquals("Keep", MessageBookmarks.title(saved))
        assertEquals(setOf(group.primarySlotId), ModelBookmarks.read(saved, changed).keys)
        ResponseGroupHistory.validateSavedTransition(rows.mapIndexed { i, r -> if (i == 2) row else r },
            rows.mapIndexed { i, r -> if (i == 2) saved else r })
    }

    @Test fun replacingPrimaryOnlyStartsOneRequestAndNeverTruncatesLaterTurns() {
        val rows = history()
        val stopped = ResponseGroupEdits.interrupted(ModelBookmarks.group(rows[2])!!)
        val group = stopped.copy(foregroundSlotId = stopped.primarySlotId)
        val row = ResponseGroupEdits.install(rows[2], group)
        val changed = ParallelSlotChanges.change(group, replacement(group), 42)
        val saved = ParallelSlotChanges.row(row, group, changed)
        val before = rows.mapIndexed { i, r -> if (i == 2) row else r }
        val after = rows.mapIndexed { i, r -> if (i == 2) saved else r }
        ResponseGroupHistory.validateSavedTransition(before, after)
        val new = changed.slots.single { it.slotId == changed.primarySlotId }
        assertEquals("new-model", new.assignment.modelId)
        assertEquals("streaming", new.versions.single().attempts.single().state)
        assertEquals(group.slots.filterNot { it.slotId == group.primarySlotId }, changed.slots - new)
        val result = ResponseGroupHistory.replace("chat", after,
            ResponseGroupTarget("chat", group.assistantMessageId, group.groupId),
            saved[ResponseGroupCodec.KEY] as String, ResponseGroupEdits.interrupted(changed))
        assertTrue(result.removed.isEmpty())
        assertEquals(rows.drop(3), result.messages.drop(3))
    }

    @Test fun olderReplacementCanReserveItsOwnRetryButCannotBranch() {
        val rows = history()
        val base = ResponseGroupEdits.interrupted(ModelBookmarks.group(rows[2])!!)
        val group = base.copy(foregroundSlotId = base.primarySlotId)
        val fresh = ParallelSlotChanges.change(group, replacement(group), 42)
        val target = ResponseGroupTarget("chat", group.assistantMessageId, group.groupId)
        val slot = fresh.slots.single { it.slotId == fresh.primarySlotId }
        val version = slot.versions.single()
        val first = version.attempts.single().copy(state = "failed", endedAtMs = 43L)
        fun withAttempts(attempts: List<ResponseAttempt>): ResponseGroup {
            val next = version.copy(fields = version.fields + ("state" to attempts.last().state), attempts = attempts)
            return fresh.copy(slots = fresh.slots.map { if (it == slot) it.copy(versions = listOf(next)) else it })
        }
        val failed = withAttempts(listOf(first))
        val saved = ResponseGroupEdits.install(ParallelSlotChanges.row(ResponseGroupEdits.install(rows[2], group), group, fresh), failed)
        val after = rows.mapIndexed { i, r -> if (i == 2) saved else r }
        val retry = ResponseAttempt.pending(44).copy(parentRequestId = first.requestId, withoutTools = true)
        fun reserve(attempt: ResponseAttempt) = ResponseGroupHistory.replace("chat", after, target,
            saved[ResponseGroupCodec.KEY] as String, withAttempts(listOf(first, attempt)))
        assertEquals(rows.drop(3), reserve(retry).messages.drop(3))
        assertThrows(IllegalArgumentException::class.java) { reserve(retry.copy(parentRequestId = null)) }
    }

    @Test fun replacementKeepsPrimaryPositionAndDoesNotOverwriteUnrelatedQuickSettings() {
        val group = ModelBookmarks.group(history()[2])!!
        val old = group.slots.single { it.slotId == group.primarySlotId }
        fun model(name: String) = SetupModel(name, old.assignment.endpointProfileId, name,
            "https://example.org", "/chat", "Bearer", "endpoint",
            Gson().toJson(FavoriteModelObject(name, old.assignment.endpointProfileId)))
        val first = model(old.assignment.modelId)
        val sibling = model("sibling")
        val setup = ExperimentalSetup(ExperimentalSetup.Mode.PARALLEL, false, listOf(first, sibling), first.id, true)
        val updated = ParallelSlotChanges.setup(setup, old, model("replacement"))
        assertEquals(first.id, updated.primaryId)
        assertEquals(first.id, updated.models.first().id)
        assertEquals("replacement", updated.models.first().modelId)
        assertEquals(sibling, updated.models.last())
        assertEquals(updated, ParallelSlotChanges.setup(updated, old, model("different")))
    }

    @Test fun cannotRemoveLastResponseOrMutateLiveGroup() {
        val group = ModelBookmarks.group(history()[2])!!
        assertThrows(IllegalArgumentException::class.java) { ParallelSlotChanges.change(group, null, 42) }
        var current = ResponseGroupEdits.interrupted(group)
        while (current.slots.size > 1) current = ParallelSlotChanges.change(current, null, 42)
        assertThrows(IllegalArgumentException::class.java) { ParallelSlotChanges.change(current, null, 42) }
    }
}
