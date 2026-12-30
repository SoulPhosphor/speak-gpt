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

package org.teslasoft.assistant.ui.activities

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.OnlyProviderAvailabilityClient
import org.teslasoft.assistant.providers.ProviderAvailabilityStore
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.providers.ServiceTier
import org.teslasoft.assistant.providers.ServiceTierProvider
import org.teslasoft.assistant.reasoning.EndpointReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningEffort
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.chat.setup.ModelConfigurationResult
import org.teslasoft.assistant.ui.fragments.dialogs.FavoriteRoutingActions
import org.teslasoft.assistant.ui.reasoning.ReasoningEffortLabels
import org.teslasoft.assistant.ui.util.DiscardChangesDialog
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.util.ServiceTierSelectorController
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.widgets.SamplingParameterControl
import org.teslasoft.assistant.ui.widgets.SamplingParameterSpec
import java.util.Collections

/**
 * Chat Favorite Model Profile screen.
 *
 * Strictly scoped to Chat favorites (dedicated jobs like Memory Scanner and
 * Summarizer keep their own isolated ModelParametersActivity and never read
 * from chat favorite profiles).
 */
class FavoriteModelProfileActivity : FragmentActivity() {

    companion object {
        const val EXTRA_MODEL_ID = "modelId"
        const val EXTRA_ENDPOINT_ID = "endpointId"
        const val EXTRA_CHAT_ID = "chatId"

        fun createIntent(context: Context, modelId: String, endpointId: String, chatId: String): Intent =
            Intent(context, FavoriteModelProfileActivity::class.java)
                .putExtra(EXTRA_MODEL_ID, modelId)
                .putExtra(EXTRA_ENDPOINT_ID, endpointId)
                .putExtra(EXTRA_CHAT_ID, chatId)
    }

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var btnRestoreDefaults: ImageButton? = null
    private var btnSave: ImageButton? = null
    private var activityTitle: TextView? = null

    private var sectionThinking: View? = null
    private var rowAutomaticThinking: View? = null
    private var switchAutomaticThinking: MaterialSwitch? = null
    private var rowThinkingLevel: View? = null
    private var dropdownThinkingLevel: TextView? = null

    private var sectionProviders: View? = null
    private var rowRoutingAutomatic: View? = null
    private var btnRoutingAutomaticCog: ImageButton? = null
    private var listProviders: RecyclerView? = null
    private var btnAddProvider: MaterialButton? = null
    private var btnClearUnavailable: MaterialButton? = null
    private var rowAutoSwitch: View? = null
    private var switchAutoSwitch: MaterialSwitch? = null

    private var sectionServiceTier: View? = null
    private var serviceTierController: ServiceTierSelectorController? = null

    private var rowStreaming: View? = null
    private var checkStreaming: MaterialCheckBox? = null
    private var temperatureControl: SamplingParameterControl? = null
    private var topPControl: SamplingParameterControl? = null
    private var frequencyPenaltyControl: SamplingParameterControl? = null
    private var presencePenaltyControl: SamplingParameterControl? = null
    private var fieldMaxTokens: TextInputEditText? = null

    private var modelId: String = ""
    private var endpointId: String = ""
    private var chatId: String = ""
    private var endpoint: ApiEndpointObject = ApiEndpointObject("", "", "")
    private var supportsMultipleProviders: Boolean = false
    private var supportsServiceTier: Boolean = false
    private var selectedServiceTier: ServiceTier = ServiceTier.STANDARD
    private var capability: ReasoningCapability = ReasoningCapability.UNKNOWN

    private var favorite: FavoriteModelObject = FavoriteModelObject("", "")
    private var selectedEffort: ReasoningEffort = ReasoningEffort.AUTO
    private var showReasoning: Boolean = true

    private var routingType: String = FavoriteModelObject.ROUTING_AUTOMATIC
    private var selectedProvider: String = ""
    private var allowFallbacks: Boolean = true
    private var ignoredProviders: List<String> = emptyList()
    private val preferredOrder: MutableList<String> = mutableListOf()
    private val providers: MutableList<String> = mutableListOf()
    private var autoSwitchProvider: Boolean = false
    private var availableSlugs: Set<String>? = null

    private var streaming: Boolean = true
    private var initialNonParameterSnapshot: String = ""
    private var initialParameterSnapshot: String = ""
    private var bindingControls: Boolean = false

    private lateinit var providerAdapter: ProfileProviderAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper
    private val configurationResult by lazy { ModelConfigurationResult(this) }

    private val chooseProviderLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        applyChooseProviderResult(data)
    }

    internal fun applyChooseProviderResult(data: Intent): Boolean {
        val returnedModel = data.getStringExtra(ChooseProviderActivity.EXTRA_MODEL).orEmpty()
        val returnedEndpoint = data.getStringExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID).orEmpty()
        if (returnedModel != modelId || returnedEndpoint != endpointId) {
            return false
        }
        val returnedRouting = data.getStringExtra(ChooseProviderActivity.EXTRA_ROUTING_TYPE)
        val returnedSelected = data.getStringExtra(ChooseProviderActivity.EXTRA_SELECTED_PROVIDER).orEmpty()
        val returnedOrder = data.getStringArrayListExtra(ChooseProviderActivity.EXTRA_PROVIDER_ORDER).orEmpty()
        val returnedIgnored = data.getStringArrayListExtra(ChooseProviderActivity.EXTRA_IGNORED_PROVIDERS)
        val returnedAdded = data.getStringArrayListExtra(ChooseProviderActivity.EXTRA_ADDED_PROVIDERS).orEmpty()
        val returnedFavoriteProviders = data.getStringArrayListExtra(ChooseProviderActivity.EXTRA_FAVORITE_PROVIDERS)

        val previousProviders = providers.toList()
        val previousPreferredOrder = preferredOrder.toList()
        val previousRouting = routingType
        val previousSelected = selectedProvider
        val previousAllowFallbacks = allowFallbacks
        val previousIgnored = ignoredProviders
        val hadProviders = previousProviders.isNotEmpty()

        if (returnedRouting != null) {
            routingType = returnedRouting
            allowFallbacks = data.getBooleanExtra(ChooseProviderActivity.EXTRA_ALLOW_FALLBACKS, allowFallbacks)
            if (returnedIgnored != null) ignoredProviders = returnedIgnored
            if (returnedRouting == FavoriteModelObject.ROUTING_AUTOMATIC) {
                selectedProvider = ""
            } else if (returnedSelected.isNotBlank()) {
                selectedProvider = returnedSelected
            }
        }

        val nextPreferredOrder = ArrayList<String>()
        val nextProviders = ArrayList<String>()
        fun appendUnique(target: MutableList<String>, slug: String) {
            if (slug.isNotBlank() && target.none { it.equals(slug, ignoreCase = true) }) {
                target.add(slug)
            }
        }
        when (routingType) {
            FavoriteModelObject.ROUTING_PREFERRED -> {
                returnedOrder.forEach { appendUnique(nextPreferredOrder, it) }
                nextPreferredOrder.forEach { appendUnique(nextProviders, it) }
                returnedAdded.forEach { appendUnique(nextProviders, it) }
                // Keep starred-only providers in providers without silently adding them to preferredOrder.
                val baseFavorites = returnedFavoriteProviders ?: previousProviders
                baseFavorites.forEach { slug ->
                    if (returnedFavoriteProviders != null ||
                        nextPreferredOrder.any { it.equals(slug, ignoreCase = true) }
                    ) {
                        appendUnique(nextProviders, slug)
                    }
                }
            }
            FavoriteModelObject.ROUTING_ONLY -> {
                val baseFavorites = returnedFavoriteProviders ?: previousProviders
                baseFavorites.forEach { appendUnique(nextProviders, it) }
                if (returnedSelected.isNotBlank()) appendUnique(nextProviders, returnedSelected)
                returnedAdded.forEach { appendUnique(nextProviders, it) }
            }
            else -> {
                val baseFavorites = returnedFavoriteProviders ?: previousProviders
                baseFavorites.forEach { appendUnique(nextProviders, it) }
                returnedAdded.forEach { appendUnique(nextProviders, it) }
            }
        }

        preferredOrder.clear()
        preferredOrder.addAll(nextPreferredOrder)
        providers.clear()
        providers.addAll(nextProviders)
        if (routingType == FavoriteModelObject.ROUTING_ONLY && selectedProvider.isBlank() && providers.isNotEmpty()) {
            selectedProvider = providers.first()
        }
        if (!hadProviders && providers.isNotEmpty() && favorite.autoSwitchProvider == null) {
            autoSwitchProvider = Preferences.getPreferences(this, "").getAutoSwitchProviderDefault()
            bindingControls = true
            switchAutoSwitch?.isChecked = autoSwitchProvider
            bindingControls = false
        }
        val changed = providers != previousProviders ||
            preferredOrder != previousPreferredOrder ||
            routingType != previousRouting ||
            selectedProvider != previousSelected ||
            allowFallbacks != previousAllowFallbacks ||
            ignoredProviders != previousIgnored
        if (changed) {
            renderProviders()
            onEdited()
        }
        return changed
    }

    override fun onSaveInstanceState(outState: Bundle) {
        configurationResult.saveState(outState)
        outState.putString("state_effort", selectedEffort.serialized)
        outState.putString("state_routing_type", routingType)
        outState.putString("state_selected_provider", selectedProvider)
        outState.putBoolean("state_allow_fallbacks", allowFallbacks)
        outState.putStringArrayList("state_ignored_providers", ArrayList(ignoredProviders))
        outState.putStringArrayList("state_preferred_order", ArrayList(preferredOrder))
        outState.putStringArrayList("state_providers", ArrayList(providers))
        outState.putBoolean("state_auto_switch", autoSwitchProvider)
        outState.putString("state_service_tier", selectedServiceTier.serialized)
        outState.putBoolean("state_streaming", streaming)
        temperatureControl?.value?.let { outState.putFloat("state_temperature", it) }
        topPControl?.value?.let { outState.putFloat("state_top_p", it) }
        frequencyPenaltyControl?.value?.let { outState.putFloat("state_frequency_penalty", it) }
        presencePenaltyControl?.value?.let { outState.putFloat("state_presence_penalty", it) }
        fieldMaxTokens?.text?.toString()?.let { outState.putString("state_max_tokens", it) }
        outState.putString("state_initial_non_param_snapshot", initialNonParameterSnapshot)
        outState.putString("state_initial_param_snapshot", initialParameterSnapshot)
        super.onSaveInstanceState(outState)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        // Re-apply explicitly saved sampling values after Android's view-state
        // restoration so colliding child view IDs inside SamplingParameterControl
        // cannot overwrite one parameter with another.
        restoreSamplingValues(savedInstanceState)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configurationResult.restore(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_favorite_model_profile)

        modelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
        endpointId = intent.getStringExtra(EXTRA_ENDPOINT_ID).orEmpty()
        chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()

        bindViews()
        ScreenChrome.apply(this, actionBar, btnBack, btnRestoreDefaults, btnSave)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), actionBar, findViewById(R.id.scroll))

        activityTitle?.text = modelId

        endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, endpointId)
        supportsMultipleProviders = endpoint.isOpenRouterRouting()
        supportsServiceTier = ServiceTierProvider.supportsServiceTier(endpoint)

        val favPrefs = FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT)
        favorite = favPrefs.getFavorite(modelId, endpointId) ?: FavoriteModelObject(modelId, endpointId)

        capability = EndpointReasoningCapability.resolveWithLearnedRejections(
            endpoint.reasoningCapabilityByModel,
            endpoint.reasoningRejectedLevelsByModel,
            modelId,
            providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, endpoint.isOpenRouterRouting())
        )

        seedThinkingState()
        seedProviderState()
        seedServiceTierState()
        seedParameterControls(FavoriteModelParameters.startingParameters(this, modelId, endpointId, ModelPickerScope.CHAT))

        if (savedInstanceState != null) {
            restoreDraftState(savedInstanceState)
        } else {
            initialNonParameterSnapshot = nonParameterSnapshot()
            initialParameterSnapshot = parameterSnapshot()
        }

        btnBack?.setOnClickListener { attemptExit() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { attemptExit() }
        })
        btnSave?.setOnClickListener { save() }
        btnRestoreDefaults?.setOnClickListener { confirmRestoreDefaults() }

        if (supportsMultipleProviders && modelId.isNotBlank()) {
            refreshProviderAvailability()
        }
    }

    private fun restoreSamplingValues(state: Bundle) {
        if (state.containsKey("state_temperature")) {
            temperatureControl?.configure(SamplingParameterSpec.TEMPERATURE, state.getFloat("state_temperature")) { onEdited() }
        }
        if (state.containsKey("state_top_p")) {
            topPControl?.configure(SamplingParameterSpec.TOP_P, state.getFloat("state_top_p")) { onEdited() }
        }
        if (state.containsKey("state_frequency_penalty")) {
            frequencyPenaltyControl?.configure(
                SamplingParameterSpec.FREQUENCY_PENALTY,
                state.getFloat("state_frequency_penalty")
            ) { onEdited() }
        }
        if (state.containsKey("state_presence_penalty")) {
            presencePenaltyControl?.configure(
                SamplingParameterSpec.PRESENCE_PENALTY,
                state.getFloat("state_presence_penalty")
            ) { onEdited() }
        }
        if (state.containsKey("state_max_tokens")) {
            bindingControls = true
            fieldMaxTokens?.setText(state.getString("state_max_tokens").orEmpty())
            bindingControls = false
        }
    }

    private fun restoreDraftState(state: Bundle) {
        state.getString("state_effort")?.let { serialized ->
            ReasoningEffort.fromSerialized(serialized)?.let { effort ->
                selectedEffort = effort
                val choices = capability.thinkingChoices()
                val hasAuto = ReasoningEffort.AUTO in choices
                val manualChoices = choices.filterNot { it == ReasoningEffort.AUTO }
                bindingControls = true
                switchAutomaticThinking?.isChecked = selectedEffort == ReasoningEffort.AUTO
                bindingControls = false
                renderThinkingLevel(hasAuto, manualChoices)
            }
        }
        if (supportsMultipleProviders) {
            state.getString("state_routing_type")?.let { routingType = it }
            state.getString("state_selected_provider")?.let { selectedProvider = it }
            allowFallbacks = state.getBoolean("state_allow_fallbacks", allowFallbacks)
            state.getStringArrayList("state_ignored_providers")?.let { ignoredProviders = it.toList() }
            state.getStringArrayList("state_preferred_order")?.let { restored ->
                preferredOrder.clear()
                preferredOrder.addAll(restored)
            }
            state.getStringArrayList("state_providers")?.let { restored ->
                providers.clear()
                providers.addAll(restored)
            }
            autoSwitchProvider = state.getBoolean("state_auto_switch", autoSwitchProvider)
            bindingControls = true
            switchAutoSwitch?.isChecked = autoSwitchProvider
            bindingControls = false
            renderProviders()
        }
        if (supportsServiceTier) {
            selectedServiceTier = ServiceTier.fromSerialized(state.getString("state_service_tier"))
            serviceTierController?.select(selectedServiceTier)
        }
        streaming = state.getBoolean("state_streaming", streaming)
        checkStreaming?.isChecked = streaming
        restoreSamplingValues(state)
        initialNonParameterSnapshot = state.getString("state_initial_non_param_snapshot") ?: nonParameterSnapshot()
        initialParameterSnapshot = state.getString("state_initial_param_snapshot") ?: parameterSnapshot()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        btnRestoreDefaults = findViewById(R.id.btn_restore_defaults)
        btnSave = findViewById(R.id.btn_save)
        activityTitle = findViewById(R.id.activity_title)

        sectionThinking = findViewById(R.id.section_thinking)
        rowAutomaticThinking = findViewById(R.id.row_automatic_thinking)
        switchAutomaticThinking = findViewById(R.id.switch_automatic_thinking)
        rowThinkingLevel = findViewById(R.id.row_thinking_level)
        dropdownThinkingLevel = findViewById(R.id.dropdown_thinking_level)

        sectionProviders = findViewById(R.id.section_providers)
        rowRoutingAutomatic = findViewById(R.id.row_routing_automatic)
        btnRoutingAutomaticCog = findViewById(R.id.btn_routing_automatic_cog)
        listProviders = findViewById(R.id.list_profile_providers)
        btnAddProvider = findViewById(R.id.btn_add_provider)
        btnClearUnavailable = findViewById(R.id.btn_clear_unavailable_providers)
        rowAutoSwitch = findViewById(R.id.row_auto_switch_provider)
        switchAutoSwitch = findViewById(R.id.switch_auto_switch_provider)

        sectionServiceTier = findViewById(R.id.section_service_tier)
        serviceTierController = sectionServiceTier?.let { section ->
            ServiceTierSelectorController(section) { tier ->
                if (tier != selectedServiceTier) {
                    selectedServiceTier = tier
                    onEdited()
                }
            }
        }

        rowStreaming = findViewById(R.id.row_streaming)
        checkStreaming = findViewById(R.id.check_streaming)
        temperatureControl = findViewById(R.id.temperature_slider)
        topPControl = findViewById(R.id.top_p_slider)
        frequencyPenaltyControl = findViewById(R.id.frequency_penalty_slider)
        presencePenaltyControl = findViewById(R.id.presence_penalty_slider)
        fieldMaxTokens = findViewById(R.id.field_max_tokens)
        fieldMaxTokens?.doAfterTextChanged {
            if (!bindingControls) onEdited()
        }
    }

    private fun seedServiceTierState() {
        sectionServiceTier?.isVisible = supportsServiceTier
        if (!supportsServiceTier) return
        selectedServiceTier = ServiceTier.fromSerialized(favorite.serviceTier)
        serviceTierController?.select(selectedServiceTier)
        serviceTierController?.loadPricing(lifecycleScope, endpoint, modelId)
    }

    /* ------------------------------ Thinking Level ------------------------------ */

    private fun seedThinkingState() {
        val choices = capability.thinkingChoices()
        showReasoning = favorite.showReasoning
        if (choices.isEmpty()) {
            sectionThinking?.isVisible = false
            selectedEffort = ReasoningEffort.fromSerialized(favorite.reasoningEffort) ?: capability.defaultEffort
            return
        }

        sectionThinking?.isVisible = true
        selectedEffort = ReasoningEffort.fromSerialized(favorite.reasoningEffort)
            ?.takeIf { capability.supports(it) && it in choices }
            ?: capability.defaultEffort

        val hasAuto = ReasoningEffort.AUTO in choices
        val manualChoices = choices.filterNot { it == ReasoningEffort.AUTO }

        bindingControls = true
        rowAutomaticThinking?.isVisible = hasAuto
        switchAutomaticThinking?.isChecked = selectedEffort == ReasoningEffort.AUTO
        bindingControls = false

        switchAutomaticThinking?.setOnCheckedChangeListener { _, checked ->
            if (bindingControls) return@setOnCheckedChangeListener
            selectedEffort = if (checked) {
                ReasoningEffort.AUTO
            } else {
                manualChoices.firstOrNull { it != ReasoningEffort.OFF }
                    ?: manualChoices.firstOrNull()
                    ?: capability.defaultEffort
            }
            renderThinkingLevel(hasAuto, manualChoices)
            onEdited()
        }

        dropdownThinkingLevel?.let { dropdown ->
            dropdown.setOnClickListener {
                val options = if (hasAuto) manualChoices else choices
                if (options.isEmpty()) return@setOnClickListener
                val labels = options.map { ReasoningEffortLabels.label(this, it) }
                val current = options.indexOf(selectedEffort).coerceAtLeast(0)
                AppDropdown.show(dropdown, labels, current) { index ->
                    selectedEffort = options[index]
                    renderThinkingLevel(hasAuto, manualChoices)
                    onEdited()
                }
            }
        }

        renderThinkingLevel(hasAuto, manualChoices)
    }

    private fun renderThinkingLevel(hasAuto: Boolean, manualChoices: List<ReasoningEffort>) {
        val showManual = !hasAuto || selectedEffort != ReasoningEffort.AUTO
        rowThinkingLevel?.isVisible = showManual && (if (hasAuto) manualChoices.isNotEmpty() else true)
        dropdownThinkingLevel?.text = ReasoningEffortLabels.label(this, selectedEffort)
    }

    /* ------------------------------ Providers ------------------------------ */

    private fun seedProviderState() {
        sectionProviders?.isVisible = supportsMultipleProviders
        if (!supportsMultipleProviders) return

        routingType = favorite.routingType
        selectedProvider = favorite.selectedProvider
        allowFallbacks = favorite.allowFallbacks
        ignoredProviders = favorite.ignoredProviders.toList()

        preferredOrder.clear()
        if (favorite.routingType == FavoriteModelObject.ROUTING_PREFERRED) {
            for (slug in favorite.providerOrder) {
                if (slug.isNotBlank() && preferredOrder.none { it.equals(slug, ignoreCase = true) }) {
                    preferredOrder.add(slug)
                }
            }
        }

        providers.clear()
        val initial = buildList {
            if (favorite.routingType == FavoriteModelObject.ROUTING_PREFERRED) {
                addAll(preferredOrder)
                addAll(favorite.favoriteProviders)
            } else {
                addAll(favorite.favoriteProviders)
                if (favorite.routingType == FavoriteModelObject.ROUTING_ONLY && favorite.selectedProvider.isNotBlank()) {
                    add(favorite.selectedProvider)
                }
            }
        }
        for (slug in initial) {
            if (slug.isNotBlank() && providers.none { it.equals(slug, ignoreCase = true) }) {
                providers.add(slug)
            }
        }

        val globalAutoDefault = Preferences.getPreferences(this, "").getAutoSwitchProviderDefault()
        autoSwitchProvider = favorite.autoSwitchProvider ?: globalAutoDefault

        val discoveryPath = endpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
        availableSlugs = ProviderAvailabilityStore.get(this)
            .known(endpoint.id, modelId, endpoint.host, discoveryPath)

        val touchCallback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun isLongPressDragEnabled(): Boolean = autoSwitchProvider

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                return moveProvider(from, to)
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit
        }
        itemTouchHelper = ItemTouchHelper(touchCallback)

        providerAdapter = ProfileProviderAdapter(
            apiProfileLabel = endpoint.label.ifBlank { endpoint.host },
            providerDisplayName = { slug -> RecentOnlyProvidersStore.get(this).displayName(slug) },
            isUnavailable = ::isProviderUnavailable,
            isDragEnabled = { autoSwitchProvider },
            onStartDrag = { holder -> if (autoSwitchProvider) itemTouchHelper.startDrag(holder) },
            onRowClick = { openChooseProvider(addMode = false) },
            onRemoveClick = ::removeProviderAt
        )

        listProviders?.apply {
            layoutManager = LinearLayoutManager(this@FavoriteModelProfileActivity)
            adapter = providerAdapter
            itemTouchHelper.attachToRecyclerView(this)
        }

        rowRoutingAutomatic?.setOnClickListener { openChooseProvider(addMode = false) }
        btnRoutingAutomaticCog?.setOnClickListener { openChooseProvider(addMode = false) }
        btnAddProvider?.setOnClickListener { openChooseProvider(addMode = true) }
        btnClearUnavailable?.setOnClickListener { confirmClearUnavailableProviders() }

        bindingControls = true
        switchAutoSwitch?.isChecked = autoSwitchProvider
        bindingControls = false
        switchAutoSwitch?.setOnCheckedChangeListener { _, checked ->
            if (bindingControls) return@setOnCheckedChangeListener
            autoSwitchProvider = checked
            providerAdapter.notifyDataSetChanged()
            onEdited()
        }

        renderProviders()
    }

    internal fun moveProvider(from: Int, to: Int): Boolean {
        if (!autoSwitchProvider) return false
        if (from !in providers.indices || to !in providers.indices || from == to) return false
        Collections.swap(providers, from, to)
        if (routingType == FavoriteModelObject.ROUTING_PREFERRED && preferredOrder.isNotEmpty()) {
            val preferredSet = preferredOrder.mapTo(HashSet()) { it.lowercase() }
            val reordered = providers.filter { it.lowercase() in preferredSet }
            preferredOrder.clear()
            preferredOrder.addAll(reordered)
        }
        providerAdapter.move(from, to)
        onEdited()
        return true
    }

    private fun refreshProviderAvailability() {
        val targetEndpoint = endpoint
        val targetModel = modelId
        val discoveryPath = targetEndpoint.providerDiscoveryPath
            .ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
        lifecycleScope.launch {
            val checkStarted = System.nanoTime()
            val slugs = withContext(Dispatchers.IO) {
                runCatching { OnlyProviderAvailabilityClient.availableSlugs(targetEndpoint, targetModel) }.getOrNull()
            } ?: return@launch
            if (isFinishing || isDestroyed) return@launch
            ProviderAvailabilityStore.get(this@FavoriteModelProfileActivity)
                .remember(targetEndpoint.id, targetModel, targetEndpoint.host, discoveryPath, slugs, checkStarted)
            availableSlugs = slugs
            renderProviders()
        }
    }

    private fun isProviderUnavailable(slug: String): Boolean {
        val available = availableSlugs ?: return false
        return available.none { it.equals(slug, ignoreCase = true) }
    }

    private fun renderProviders() {
        val hasProviders = providers.isNotEmpty()
        rowRoutingAutomatic?.isVisible = !hasProviders
        listProviders?.isVisible = hasProviders
        rowAutoSwitch?.isVisible = hasProviders
        btnClearUnavailable?.isVisible = hasProviders && providers.any(::isProviderUnavailable)
        providerAdapter.submit(providers)
    }

    private fun removeProviderAt(position: Int) {
        if (position !in providers.indices) return
        val removed = providers.removeAt(position)
        val previousPreferredOrder = preferredOrder.toList()
        preferredOrder.removeAll { it.equals(removed, ignoreCase = true) }
        val previousSelected = selectedProvider
        val previousRouting = routingType
        if (providers.isEmpty()) {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
        } else if (selectedProvider.equals(removed, ignoreCase = true)) {
            selectedProvider = providers.first()
        }
        renderProviders()
        onEdited()

        val rootView = findViewById<View>(R.id.root) ?: return
        Snackbar.make(rootView, R.string.model_profile_provider_removed, Snackbar.LENGTH_LONG)
            .setAction(R.string.model_profile_provider_undo) {
                val restoreIndex = position.coerceIn(0, providers.size)
                if (providers.none { it.equals(removed, ignoreCase = true) }) {
                    providers.add(restoreIndex, removed)
                }
                preferredOrder.clear()
                preferredOrder.addAll(previousPreferredOrder)
                selectedProvider = previousSelected
                routingType = previousRouting
                renderProviders()
                onEdited()
            }
            .show()
    }

    private fun confirmClearUnavailableProviders() {
        val actionsView = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_profile_clear_unavailable_title)
            .setMessage(R.string.model_profile_clear_unavailable_message)
            .setView(actionsView)
            .create()
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.okay)
            setOnClickListener {
                dialog.dismiss()
                clearUnavailableProviders()
            }
        }
        dialog.show()
    }

    private fun clearUnavailableProviders() {
        val removed = providers.removeAll(::isProviderUnavailable)
        if (!removed) return
        preferredOrder.removeAll(::isProviderUnavailable)
        if (providers.isEmpty()) {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
        } else if (selectedProvider.isNotBlank() && providers.none { it.equals(selectedProvider, ignoreCase = true) }) {
            selectedProvider = providers.first()
        }
        renderProviders()
        onEdited()
        Toast.makeText(this, R.string.model_profile_clear_unavailable_done, Toast.LENGTH_SHORT).show()
    }

    internal fun buildChooseProviderIntent(addMode: Boolean): Intent? {
        val endpointPrefs = ApiEndpointPreferences.getApiEndpointPreferences(this)
        val favPrefs = FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT)
        val initialMode = if (routingType == FavoriteModelObject.ROUTING_AUTOMATIC) {
            Preferences.getPreferences(this, "").getDefaultProviderRouting()
        } else {
            routingType
        }
        val intent = FavoriteRoutingActions.buildRoutingIntent(
            this,
            endpointPrefs,
            favPrefs,
            modelId,
            endpointId,
            routingTypeOverride = initialMode,
            chatId = chatId,
            scope = ModelPickerScope.CHAT
        ) ?: return null
        intent.putExtra(ChooseProviderActivity.EXTRA_PERSIST_DIRECTLY, false)
        intent.putExtra(ChooseProviderActivity.EXTRA_ADD_TO_PROFILE, addMode)
        intent.putExtra(ChooseProviderActivity.EXTRA_LOCK_IDENTITY, true)
        intent.putExtra(ChooseProviderActivity.EXTRA_USE_DRAFT_STATE, true)
        intent.putExtra(
            ChooseProviderActivity.EXTRA_DRAFT_SELECTED_PROVIDER,
            if (routingType == FavoriteModelObject.ROUTING_ONLY) selectedProvider else ""
        )
        intent.putStringArrayListExtra(
            ChooseProviderActivity.EXTRA_DRAFT_PROVIDER_ORDER,
            ArrayList(if (routingType == FavoriteModelObject.ROUTING_PREFERRED) preferredOrder else emptyList())
        )
        intent.putStringArrayListExtra(
            ChooseProviderActivity.EXTRA_DRAFT_IGNORED_PROVIDERS,
            ArrayList(ignoredProviders)
        )
        intent.putExtra(ChooseProviderActivity.EXTRA_DRAFT_ALLOW_FALLBACKS, allowFallbacks)
        intent.putStringArrayListExtra(
            ChooseProviderActivity.EXTRA_DRAFT_FAVORITE_PROVIDERS,
            ArrayList(providers)
        )
        return intent
    }

    private fun openChooseProvider(addMode: Boolean) {
        val intent = buildChooseProviderIntent(addMode) ?: return
        chooseProviderLauncher.launch(intent)
    }

    /* ------------------------------ Parameters ------------------------------ */

    private fun seedParameterControls(values: FavoriteModelObject) {
        val defaults = FavoriteModelParameters.defaults(this, modelId, endpointId, ModelPickerScope.CHAT)

        streaming = values.streaming ?: defaults.streaming ?: true
        checkStreaming?.isChecked = streaming
        rowStreaming?.setOnClickListener {
            streaming = checkStreaming?.isChecked != true
            checkStreaming?.isChecked = streaming
            onEdited()
        }

        temperatureControl?.configure(
            SamplingParameterSpec.TEMPERATURE,
            values.temperature ?: defaults.temperature ?: ApiEndpointObject.DEFAULT_TEMPERATURE
        ) { onEdited() }
        topPControl?.configure(
            SamplingParameterSpec.TOP_P,
            values.topP ?: defaults.topP ?: ApiEndpointObject.DEFAULT_TOP_P
        ) { onEdited() }
        frequencyPenaltyControl?.configure(
            SamplingParameterSpec.FREQUENCY_PENALTY,
            values.frequencyPenalty ?: defaults.frequencyPenalty ?: ApiEndpointObject.DEFAULT_FREQUENCY_PENALTY
        ) { onEdited() }
        presencePenaltyControl?.configure(
            SamplingParameterSpec.PRESENCE_PENALTY,
            values.presencePenalty ?: defaults.presencePenalty ?: ApiEndpointObject.DEFAULT_PRESENCE_PENALTY
        ) { onEdited() }
        bindingControls = true
        fieldMaxTokens?.setText(
            (values.maxTokens ?: defaults.maxTokens ?: ApiEndpointObject.DEFAULT_MAX_TOKENS).toString()
        )
        bindingControls = false
    }

    private fun currentChatPreferencesIfActiveModel(): Preferences? {
        if (chatId.isEmpty()) return null
        val prefs = Preferences.getPreferences(this, chatId)
        return if (prefs.getModel() == modelId && prefs.getApiEndpointId() == endpointId) prefs else null
    }

    private fun onEdited() {
        btnSave?.let { SaveIconFlash.reset(it) }
    }

    private fun nonParameterSnapshot(): String =
        "${selectedEffort.serialized}|$routingType|$selectedProvider|$allowFallbacks|" +
            "${preferredOrder.joinToString(",")}|${providers.joinToString(",")}|${ignoredProviders.joinToString(",")}|$autoSwitchProvider|${selectedServiceTier.serialized}"

    private fun parameterSnapshot(): String =
        "$streaming|${temperatureControl?.value}|${topPControl?.value}|" +
            "${frequencyPenaltyControl?.value}|${presencePenaltyControl?.value}|" +
            fieldMaxTokens?.text?.toString()?.trim().orEmpty()

    internal fun hasUnsavedChanges(): Boolean =
        nonParameterSnapshot() != initialNonParameterSnapshot ||
            parameterSnapshot() != initialParameterSnapshot

    private fun save() {
        val finalRoutingType = if (!supportsMultipleProviders || providers.isEmpty()) {
            FavoriteModelObject.ROUTING_AUTOMATIC
        } else {
            routingType
        }

        val finalSelectedProvider = if (finalRoutingType == FavoriteModelObject.ROUTING_ONLY) {
            selectedProvider.takeIf { sel -> providers.any { it.equals(sel, ignoreCase = true) } }
                ?: providers.firstOrNull().orEmpty()
        } else {
            ""
        }

        val finalProviderOrder = if (finalRoutingType == FavoriteModelObject.ROUTING_PREFERRED) {
            preferredOrder.toList()
        } else {
            emptyList()
        }

        val updated = FavoriteModelObject(
            modelId = modelId,
            endpointId = endpointId,
            routingType = finalRoutingType,
            selectedProvider = finalSelectedProvider,
            allowFallbacks = allowFallbacks,
            providerOrder = finalProviderOrder,
            ignoredProviders = ignoredProviders,
            reasoningEffort = selectedEffort.serialized,
            showReasoning = showReasoning,
            streaming = streaming,
            temperature = temperatureControl?.value,
            topP = topPControl?.value,
            frequencyPenalty = frequencyPenaltyControl?.value,
            presencePenalty = presencePenaltyControl?.value,
            favoriteProviders = if (supportsMultipleProviders) providers.toList() else emptyList(),
            autoSwitchProvider = if (supportsMultipleProviders) autoSwitchProvider else favorite.autoSwitchProvider,
            maxTokens = fieldMaxTokens?.text?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 },
            serviceTier = if (supportsServiceTier) selectedServiceTier.serialized else favorite.serviceTier
        )

        FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT).saveChatProfile(updated)
        favorite = updated
        routingType = finalRoutingType
        selectedProvider = finalSelectedProvider

        currentChatPreferencesIfActiveModel()?.let { chatPrefs ->
            FavoriteModelParameters.applyToChat(this, chatPrefs, modelId, endpointId)
        }

        configurationResult.markSaved()
        initialNonParameterSnapshot = nonParameterSnapshot()
        initialParameterSnapshot = parameterSnapshot()
        btnSave?.let { SaveIconFlash.markSaved(it) }
        Toast.makeText(this, R.string.model_parameters_saved_toast, Toast.LENGTH_SHORT).show()
    }

    private fun confirmRestoreDefaults() {
        val actionsView = layoutInflater.inflate(R.layout.dialog_two_actions_cancel_first, null)
        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.model_parameters_restore_title)
            .setMessage(R.string.model_parameters_restore_message)
            .setView(actionsView)
            .create()
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { dialog.dismiss() }
        }
        actionsView.findViewById<MaterialButton>(R.id.btn_dialog_primary_action).apply {
            setText(R.string.okay)
            setOnClickListener {
                dialog.dismiss()
                restoreDefaults()
            }
        }
        dialog.show()
    }

    internal fun restoreDefaults() {
        FavoriteModelParameters.restoreDefaults(this, modelId, endpointId, ModelPickerScope.CHAT)
        currentChatPreferencesIfActiveModel()?.let {
            FavoriteModelParameters.applyToChat(this, it, modelId, endpointId)
        }
        seedParameterControls(FavoriteModelParameters.defaults(this, modelId, endpointId, ModelPickerScope.CHAT))
        configurationResult.markSaved()
        // Only sampling parameters were persisted/reset; preserve dirty state for
        // any unsaved thinking, provider, or auto-switch edits.
        initialParameterSnapshot = parameterSnapshot()
        btnSave?.let { SaveIconFlash.reset(it) }
        btnRestoreDefaults?.let { SaveIconFlash.flash(it) }
        Toast.makeText(this, R.string.model_parameters_restore_done, Toast.LENGTH_SHORT).show()
    }

    private fun attemptExit() {
        if (hasUnsavedChanges()) {
            DiscardChangesDialog.show(this) { finish() }
        } else {
            finish()
        }
    }

    private class ProfileProviderAdapter(
        private val apiProfileLabel: String,
        private val providerDisplayName: (String) -> String,
        private val isUnavailable: (String) -> Boolean,
        private val isDragEnabled: () -> Boolean,
        private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
        private val onRowClick: () -> Unit,
        private val onRemoveClick: (Int) -> Unit
    ) : RecyclerView.Adapter<ProfileProviderAdapter.Holder>() {

        private val items: MutableList<String> = mutableListOf()

        fun submit(list: List<String>) {
            items.clear()
            items.addAll(list)
            notifyDataSetChanged()
        }

        fun move(from: Int, to: Int) {
            if (from !in items.indices || to !in items.indices || from == to) return
            Collections.swap(items, from, to)
            notifyItemMoved(from, to)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.view_profile_provider_row, parent, false)
            return Holder(view)
        }

        override fun getItemCount(): Int = items.size

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: Holder, position: Int) {
            val slug = items[position]
            val name = providerDisplayName(slug)
            val context = holder.itemView.context

            holder.profileName.text = apiProfileLabel
            holder.providerName.text = name
            holder.unavailableIcon.isVisible = isUnavailable(slug)

            val dragOn = isDragEnabled()
            holder.dragHandle.isVisible = dragOn
            holder.dragHandle.contentDescription = context.getString(R.string.model_profile_drag_provider_desc, name)
            holder.dragHandle.setOnTouchListener { _, event ->
                if (dragOn && event.actionMasked == MotionEvent.ACTION_DOWN) {
                    onStartDrag(holder)
                    true
                } else {
                    false
                }
            }

            holder.content.setOnClickListener { onRowClick() }
            holder.removeButton.contentDescription = context.getString(R.string.model_profile_remove_provider_desc, name)
            holder.removeButton.setOnClickListener {
                val currentPos = holder.bindingAdapterPosition
                if (currentPos != RecyclerView.NO_POSITION) onRemoveClick(currentPos)
            }
        }

        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val dragHandle: ImageView = view.findViewById(R.id.btn_drag_provider)
            val unavailableIcon: ImageView = view.findViewById(R.id.icon_provider_unavailable)
            val content: View = view.findViewById(R.id.profile_provider_content)
            val profileName: TextView = view.findViewById(R.id.text_api_profile_name)
            val providerName: TextView = view.findViewById(R.id.text_provider_name)
            val removeButton: ImageButton = view.findViewById(R.id.btn_remove_provider)
        }
    }
}
