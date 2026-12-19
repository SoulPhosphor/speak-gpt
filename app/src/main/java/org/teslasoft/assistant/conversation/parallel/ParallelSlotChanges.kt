package org.teslasoft.assistant.conversation.parallel

import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.SetupModel
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.ModelBookmarks
import java.util.UUID

/** Only explicit menu actions can retire a slot. Ordinary request updates still
 * go through the immutable assignment and receipt checks in ResponseGroupEdits. */
internal object ParallelSlotChanges {
    fun setup(setup: ExperimentalSetup, old: ResponseSlot, model: SetupModel): ExperimentalSetup {
        val updated = setup.copy(models = setup.models.map {
            if (it.endpointId == old.assignment.endpointProfileId && it.modelId == old.assignment.modelId)
                model.copy(id = it.id) else it
        })
        updated.validate()
        return updated
    }

    fun change(group: ResponseGroup, replacement: ParallelSlotInput?, now: Long): ResponseGroup {
        require(group.slots.none { slot -> slot.versions.any { version ->
            version.attempts.any { it.state == MessageCompletionState.STREAMING }
        } })
        val old = group.foregroundSlotId
        val parts = group.input.parts.toMutableList()
        val existing = parts.associateByTo(HashMap()) { it.text to it.attachment }
        val fresh = replacement?.let { selected ->
            require(group.slots.none { it.assignment.endpointProfileId == selected.assignment.endpointProfileId &&
                it.assignment.modelId == selected.assignment.modelId })
            fun id() = UUID.randomUUID().toString()
            val refs = selected.prompt.map { part ->
                val frame = when (part) {
                    is ParallelInputPart.Text -> ResponseSnapshotPart(id(), text = part.value)
                    is ParallelInputPart.Attachment -> ResponseSnapshotPart(id(), attachment = part.value)
                }
                existing.getOrPut(frame.text to frame.attachment) { parts.add(frame); frame }.partId
            }
            val version = ResponseVersion(id(), selected.attribution + mapOf("message" to "",
                "state" to MessageCompletionState.STREAMING), listOf(ResponseAttempt.pending(now)))
            ResponseSlot(id(), selected.assignment, refs, listOf(version), version.versionId, version.versionId)
        }
        val slots = group.slots.mapNotNull { if (it.slotId == old) fresh else it }
        require(slots.isNotEmpty())
        val primary = if (old != group.primarySlotId) group.primarySlotId else fresh?.slotId
            ?: slots.firstOrNull { s -> s.versions.any { it.versionId == s.canonicalVersionId &&
                it.fields["state"] == MessageCompletionState.DONE } }?.slotId ?: slots.first().slotId
        val used = (slots.flatMap { it.promptPartIds } + group.input.contextPartIds + group.input.currentTurnPartIds).toSet()
        return group.copy(slots = slots, primarySlotId = primary, foregroundSlotId = fresh?.slotId ?: primary,
            input = group.input.copy(parts = parts.filter { it.partId in used })).also(ResponseGroupCodec::validate)
    }

    const val RETIRED = "retiredParallelSlot"

    /** A save may retire exactly one finished slot. Siblings and the original
     * prompt must remain identical, even if a different model is now primary. */
    fun validate(before: ResponseGroup, after: ResponseGroup, retired: String) {
        require(before.groupId == after.groupId && before.assistantMessageId == after.assistantMessageId &&
            before.userMessageId == after.userMessageId && before.input.contextMode == after.input.contextMode &&
            before.input.contextPartIds == after.input.contextPartIds && before.input.currentTurnPartIds == after.input.currentTurnPartIds)
        val index = before.slots.indexOfFirst { it.slotId == retired }
        require(index >= 0 && before.slots[index].versions.none { v -> v.attempts.any { it.state == MessageCompletionState.STREAMING } })
        val remaining = before.slots.filterNot { it.slotId == retired }
        val fresh = after.slots.filter { slot -> before.slots.none { it.slotId == slot.slotId } }
        require(fresh.size <= 1 && after.slots.filterNot { it in fresh } == remaining)
        if (before.primarySlotId != retired) require(after.primarySlotId == before.primarySlotId)
        fresh.singleOrNull()?.let { slot ->
            require(after.slots[index] == slot && slot.slotId == after.foregroundSlotId &&
                slot.assignment.capabilities["replacement"] == "true" &&
                slot.versions.single().attempts.single().state == MessageCompletionState.STREAMING)
        }
        val kept = (remaining.flatMap { it.promptPartIds } + before.input.contextPartIds + before.input.currentTurnPartIds).toSet()
        require(before.input.parts.filter { it.partId in kept } == after.input.parts.filter { it.partId in kept })
        require(after.input.parts.all { it.partId in kept || it.partId in fresh.singleOrNull()?.promptPartIds.orEmpty() })
    }

    fun row(source: HashMap<String, Any>, before: ResponseGroup, after: ResponseGroup): HashMap<String, Any> {
        check(ModelBookmarks.group(source) == before)
        validate(before, after, before.foregroundSlotId)
        val copy = HashMap(source)
        copy[RETIRED] = before.foregroundSlotId
        ModelBookmarks.update(copy, before.foregroundSlotId, null)
        copy.remove(ResponseGroupCodec.KEY)
        return ResponseGroupEdits.install(copy, after)
    }
}
