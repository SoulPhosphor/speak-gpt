package org.teslasoft.assistant.ui.chat.parallel

import org.teslasoft.assistant.conversation.responsegroups.*
import org.teslasoft.assistant.preferences.MessageCompletionState

/** Browsing is durable and harmless. Only Send commits the displayed causal branch. */
internal object ParallelResponseSelection {
    data class Pending(val position: Int, val group: ResponseGroup)

    // Older tabs are previews. A normal send must never branch from them and erase later turns.
    fun pending(messages: List<Map<String, Any>>): Pending? {
        val row = messages.lastOrNull() ?: return null
        val group = (ResponseGroupCodec.read(row) as? ResponseGroupRead.Valid)?.group ?: return null
        val slot = group.slots.single { it.slotId == group.foregroundSlotId }
        return if (group.primarySlotId != slot.slotId || slot.canonicalVersionId != slot.foregroundVersionId)
            Pending(messages.lastIndex, group) else null
    }

    fun adopt(group: ResponseGroup): ResponseGroup {
        val slot = group.slots.single { it.slotId == group.foregroundSlotId }
        return ResponseGroupEdits.promote(group, slot.slotId, slot.foregroundVersionId)
    }

    fun running(group: ResponseGroup): Boolean = group.slots.any(::running)
    fun running(slot: ResponseSlot): Boolean = slot.versions.any { version ->
        version.attempts.any { it.state == MessageCompletionState.STREAMING }
    }

    fun display(row: Map<String, Any>, read: ResponseGroupRead? = null): HashMap<String, Any> = HashMap(row).also { display ->
        val group = ((read ?: ResponseGroupCodec.read(row)) as? ResponseGroupRead.Valid)?.group ?: return@also
        org.teslasoft.assistant.ui.adapters.chat.ChatAdapter.applyVariant(display, ResponseGroupEdits.foregroundFields(group))
        val slot = group.slots.single { it.slotId == group.foregroundSlotId }
        val version = slot.versions.single { it.versionId == slot.foregroundVersionId }
        val records = version.attempts.flatMap { org.teslasoft.assistant.usage.TokenUsageAccounting.decodeRecords(it.usageRecord) }
        if (records.isNotEmpty()) display[org.teslasoft.assistant.usage.TokenUsageAccounting.KEY_USAGE_RECORDS] =
            org.teslasoft.assistant.usage.TokenUsageAccounting.encodeRecords(records)
        image(version)?.let { display[org.teslasoft.assistant.imagegen.GeneratedImageMetadata.KEY] = it }
    }

    fun canonicalImage(row: Map<String, Any>): String? {
        // Ordinary text groups do not need to decode their complete original input just for image projection.
        if ((row[ResponseGroupCodec.KEY] as? String)?.contains("\"imageResult\"") != true) return null
        val group = (ResponseGroupCodec.read(row) as? ResponseGroupRead.Valid)?.group ?: return null
        val slot = group.slots.single { it.slotId == group.primarySlotId }
        return image(slot.versions.single { it.versionId == slot.canonicalVersionId })
    }
    private fun image(version: ResponseVersion): String? = ResponseGroupImages.image(version)

    fun displayIndex(row: Map<String, Any>, read: ResponseGroupRead? = null): Int? {
        val group = ((read ?: ResponseGroupCodec.read(row)) as? ResponseGroupRead.Valid)?.group ?: return null
        return group.slots.flatMap { slot -> slot.versions.map { slot.slotId to it.versionId } }
            .indexOf(group.foregroundSlotId to group.slots.single { it.slotId == group.foregroundSlotId }.foregroundVersionId)
    }

    fun storeEstimate(row: HashMap<String, Any>, display: HashMap<String, Any>, index: Int, text: String, count: Int): Boolean? {
        val read = ResponseGroupCodec.read(row)
        val group = (read as? ResponseGroupRead.Valid)?.group ?: return if (read == ResponseGroupRead.Absent) null else false
        if (displayIndex(row) != index || ResponseGroupEdits.foregroundFields(group)["message"] != text) return false
        val slot = group.slots.single { it.slotId == group.foregroundSlotId }
        val after = group.copy(slots = group.slots.map { selected ->
            if (selected.slotId != slot.slotId) selected else selected.copy(versions = selected.versions.map { version ->
                if (version.versionId != slot.foregroundVersionId) version else version.copy(fields = version.fields + ("visibleTextTokenEstimate" to count.toString()))
            })
        })
        val replacement = ResponseGroupEdits.install(row, after)
        row.clear(); row.putAll(replacement)
        display["visibleTextTokenEstimate"] = count.toString()
        return true
    }
}
