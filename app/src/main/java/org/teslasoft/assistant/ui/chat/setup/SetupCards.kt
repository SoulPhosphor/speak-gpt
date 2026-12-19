package org.teslasoft.assistant.ui.chat.setup

import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.SetupModel

/** Blank positions belong to the screen only. Never serialize dummy models into chat settings. */
internal class SetupCards(draft: ExperimentalSetup, saved: List<String>? = null) {
    private val positions = (saved ?: draft.models.map { it.id }).toMutableList()
    init {
        while (positions.size < ExperimentalSetup.MIN_MODELS) positions.add("")
    }
    val size get() = positions.size
    fun ids() = ArrayList(positions)
    fun id(index: Int) = positions[index].ifEmpty { null }
    fun add() {
        if (size < ExperimentalSetup.MAX_MODELS) positions.add("")
    }
    fun select(draft: ExperimentalSetup, index: Int, model: SetupModel): ExperimentalSetup {
        val target = id(index)
        val updated = draft.selectCard(target, model)
        positions[index] = target ?: model.id
        val ordered = updated.withModels(updated.models.sortedBy { positions.indexOf(it.id) })
        return if (index == 0 && target == null && draft.models.size <= 1) ordered.makePrimary(positions.first()) else ordered
    }
    fun remove(draft: ExperimentalSetup, index: Int): ExperimentalSetup {
        val target = id(index)
        if (size > ExperimentalSetup.MIN_MODELS) positions.removeAt(index) else positions[index] = ""
        return if (target == null) draft else draft.withoutModel(target)
    }
}
