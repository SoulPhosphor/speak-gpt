package org.teslasoft.assistant.ui.chat.setup

import com.google.gson.Gson
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.conversation.setup.ExperimentalSetup
import org.teslasoft.assistant.conversation.setup.ExperimentalSetupCodec
import org.teslasoft.assistant.conversation.setup.SetupModel
import org.teslasoft.assistant.preferences.models.ModelIdentity

/** Ordered picker draft. Cancel never writes chat settings. */
internal class ParallelModelSelection(raw: String) {
    var models: List<SetupModel> = ExperimentalSetupCodec.decode(raw).models
        private set

    fun contains(identity: ModelIdentity) = models.any { it.identity == identity }

    fun toggle(model: SetupModel): Boolean {
        if (contains(model.identity)) models = models.filterNot { it.identity == model.identity }
        else {
            if (models.size == ExperimentalSetup.MAX_MODELS) return false
            models = models + model
        }
        return true
    }

    fun replaceProfile(previous: ModelIdentity, model: SetupModel): Boolean {
        if (!contains(previous) || previous == model.identity) return update(model)
        if (contains(model.identity)) {
            // Keep the destination card's identity and sampling settings.
            // Only one card should send after both point to the same model.
            editSettings(model.identity) { model.settings().copyRoutingTo(it) }
            models = models.filterNot { it.identity == previous }
            return true
        }
        // The resolver seeds a new card from profile defaults. This card
        // already has its own settings, so copy only the new route and connection.
        models = models.map { card ->
            if (card.identity != previous) card else {
                val settings = card.settings()
                settings.endpointId = model.endpointId
                settings.modelId = model.modelId
                model.settings().copyRoutingTo(settings)
                model.copy(id = card.id, settingsJson = Gson().toJson(settings)).also { it.validate() }
            }
        }
        return true
    }

    fun update(model: SetupModel): Boolean {
        val existing = models.firstOrNull { it.identity == model.identity } ?: return toggle(model)
        models = models.map { if (it.id == existing.id) model.copy(id = existing.id) else it }
        return true
    }

    fun editSettings(identity: ModelIdentity, edit: (FavoriteModelObject) -> Unit) {
        models = models.map { model ->
            if (model.identity != identity) model else {
                val settings = model.settings().also(edit)
                model.copy(settingsJson = Gson().toJson(settings)).also { it.validate() }
            }
        }
    }

    fun raw(): String = ExperimentalSetupCodec.encode(ExperimentalSetup(models = models))
}
