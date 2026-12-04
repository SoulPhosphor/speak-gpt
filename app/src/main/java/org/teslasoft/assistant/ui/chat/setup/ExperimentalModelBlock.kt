package org.teslasoft.assistant.ui.chat.setup

import org.teslasoft.assistant.ui.style.UiAppearance

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.materialswitch.MaterialSwitch
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.setup.SetupModel
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.RecentOnlyProviders
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.reasoning.*
import org.teslasoft.assistant.ui.reasoning.ReasoningEffortLabels
import org.teslasoft.assistant.ui.widgets.AppDropdown

/** The same model/provider/thinking rows as Quick Settings, editing only this setup draft. */
internal object ExperimentalModelBlock {
    fun bind(root: View, model: SetupModel, primary: Boolean,
             chooseModels: () -> Unit, makePrimary: () -> Unit, remove: () -> Unit,
             update: (FavoriteModelObject) -> Unit, editRouting: (String?) -> Unit) {
        val context = root.context
        val settings = model.settings()
        val endpoint = ApiEndpointPreferences.getApiEndpointPreferences(context).getApiEndpoint(context, model.endpointId)
        root.findViewById<TextView>(R.id.text_model).apply {
            text = model.modelId
            contentDescription = "${model.modelId}, ${model.endpointLabel}"
        }
        root.findViewById<View>(R.id.btn_select_model).setOnClickListener { chooseModels() }
        root.findViewById<MaterialSwitch>(R.id.experimental_model_primary).apply {
            isChecked = primary
            setOnCheckedChangeListener { _, on ->
                if (on) makePrimary() else if (primary) isChecked = true
            }
        }
        root.findViewById<View>(R.id.experimental_model_remove).apply {
            contentDescription = context.getString(R.string.provider_remove_desc, model.modelId)
            setOnClickListener { remove() }
        }
        val openRouter = endpoint.id == model.endpointId && endpoint.isOpenRouterRouting()
        root.findViewById<View>(R.id.provider_mode_tile).isVisible = openRouter
        val only = openRouter && settings.routingType == FavoriteModelObject.ROUTING_ONLY
        root.findViewById<View>(R.id.provider_tile).isVisible = only
        val modes = listOf(FavoriteModelObject.ROUTING_AUTOMATIC, FavoriteModelObject.ROUTING_PREFERRED, FavoriteModelObject.ROUTING_ONLY)
        val labels = listOf(R.string.choose_provider_routing_automatic, R.string.choose_provider_routing_preferred,
            R.string.choose_provider_routing_only).map(context::getString)
        root.findViewById<TextView>(R.id.dropdown_provider_mode).apply {
            text = labels[modes.indexOf(settings.routingType).coerceAtLeast(0)]
            setOnClickListener {
                AppDropdown.show(this, labels, modes.indexOf(settings.routingType)) { index ->
                    val mode = modes[index]
                    if ((mode == FavoriteModelObject.ROUTING_ONLY && settings.selectedProvider.isBlank()) ||
                        (mode == FavoriteModelObject.ROUTING_PREFERRED && settings.providerOrder.isEmpty())) editRouting(mode)
                    else update(settings.copy().apply { routingType = mode })
                }
            }
        }
        root.findViewById<View>(R.id.btn_edit_provider_routing).apply {
            isVisible = !only
            setOnClickListener { editRouting(null) }
        }
        root.findViewById<View>(R.id.btn_edit_provider_routing_only).setOnClickListener { editRouting(null) }
        val recents = RecentOnlyProvidersStore.get(context)
        root.findViewById<TextView>(R.id.dropdown_provider).apply {
            text = recents.displayName(settings.selectedProvider)
            setOnClickListener {
                val options = RecentOnlyProviders.quickSettingsOptions(settings.selectedProvider,
                    settings.favoriteProviders, recents.recents(model.endpointId, model.modelId))
                val names = options.map { slug ->
                    val name = recents.displayName(slug)
                    if (settings.isFavoriteProvider(slug)) context.getString(R.string.provider_favorite_option, name) else name
                }
                AppDropdown.show(this, names, options.indexOf(settings.selectedProvider)) { index ->
                    update(settings.copy().apply { selectedProvider = options[index] })
                }
            }
        }
        val capability = EndpointReasoningCapability.resolveWithLearnedRejections(endpoint.reasoningCapabilityByModel,
            endpoint.reasoningRejectedLevelsByModel, model.modelId,
            providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, openRouter))
        bindThinking(root, settings, capability, update)
    }

    internal fun bindThinking(root: View, settings: FavoriteModelObject, capability: ReasoningCapability,
                              update: (FavoriteModelObject) -> Unit) {
        val context = root.context
        val choices = capability.thinkingChoices()
        val effective = ReasoningSettingsResolver.resolve(null, ReasoningEffort.fromSerialized(settings.reasoningEffort),
            settings.showReasoning, capability).effort
        val thinking = root.findViewById<TextView>(R.id.text_reasoning_effort)
        thinking.text = when {
            choices.isNotEmpty() -> ReasoningEffortLabels.label(context, effective)
            !capability.isReasoningCapable -> context.getString(R.string.reasoning_effort_unavailable)
            capability.reasoningMandatory -> context.getString(R.string.reasoning_effort_fixed)
            else -> context.getString(R.string.reasoning_effort_auto)
        }
        val showThinking = View.OnClickListener {
            AppDropdown.show(thinking, choices.map { ReasoningEffortLabels.label(context, it) }, choices.indexOf(effective)) { index ->
                update(settings.copy().apply { reasoningEffort = choices[index].serialized })
            }
        }
        root.findViewById<View>(R.id.row_reasoning).apply {
            isVisible = true
            isEnabled = choices.isNotEmpty()
            alpha = if (isEnabled) UiAppearance.opacity(context, R.attr.appPreservedExperimentalModelBlockAlphaOpacity1) else UiAppearance.opacity(context, R.attr.appPreservedExperimentalModelBlockAlphaOpacity0p5)
            setOnClickListener(showThinking)
        }
        thinking.isEnabled = choices.isNotEmpty()
        thinking.setOnClickListener(showThinking)
    }
}
