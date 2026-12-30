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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.FavoriteModelParameters
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.RecentModelsPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.preferences.models.ModelIdentity
import org.teslasoft.assistant.providers.ModelBrowserCatalog
import org.teslasoft.assistant.providers.ModelBrowserCatalogClient
import org.teslasoft.assistant.providers.OnlyProviderAvailabilityClient
import org.teslasoft.assistant.providers.PreferredStickyProvider
import org.teslasoft.assistant.providers.ProviderAvailabilityStore
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import org.teslasoft.assistant.providers.ServiceTier
import org.teslasoft.assistant.providers.ServiceTierProvider
import org.teslasoft.assistant.reasoning.EndpointReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningCapability
import org.teslasoft.assistant.reasoning.ReasoningCapabilityStore
import org.teslasoft.assistant.reasoning.ReasoningEffort
import org.teslasoft.assistant.reasoning.ReasoningProviderPath
import org.teslasoft.assistant.reasoning.ReasoningSupport
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.chat.setup.ModelConfigurationResult
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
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
 * Chat AI Model Profile screen.
 *
 * Strictly scoped to Chat models (dedicated jobs like Memory Scanner and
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

    private var rowApiEndpoint: View? = null
    private var dropdownApiEndpoint: TextView? = null
    private var btnChooseModel: MaterialButton? = null
    private var sectionModelDetails: View? = null

    private var sectionThinking: View? = null
    private var rowThinkingLevel: View? = null
    private var dropdownThinkingLevel: TextView? = null

    private var sectionServiceTier: View? = null
    private var rowServiceTier: View? = null
    private var dropdownServiceTier: TextView? = null

    private var sectionProviders: View? = null
    private var rowRoutingType: View? = null
    private var textRoutingType: TextView? = null
    private var rowAutoSwitch: View? = null
    private var textAutoSwitchHint: TextView? = null
    private var switchAutoSwitch: MaterialSwitch? = null
    private var rowRetryPreferred: View? = null
    private var switchRetryPreferred: MaterialSwitch? = null
    private var rowOnlyProvider: View? = null
    private var iconOnlyProviderUnavailable: ImageView? = null
    private var onlyProviderContent: View? = null
    private var textOnlyApiProfileName: TextView? = null
    private var textOnlyProviderName: TextView? = null
    private var btnRemoveOnlyProvider: ImageButton? = null
    private var textProviderListTitle: TextView? = null
    private var textProviderListHint: TextView? = null
    private var listProviders: RecyclerView? = null
    private var btnAddProvider: MaterialButton? = null
    private var btnClearUnavailable: MaterialButton? = null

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
    private var retryPreferredEachTurn: Boolean = false
    private var availableSlugs: Set<String>? = null

    private var streaming: Boolean = true
    private var initialNonParameterSnapshot: String = ""
    private var initialParameterSnapshot: String = ""
    private var bindingControls: Boolean = false
    private var initialEndpointId: String = ""
    private var initialModelId: String = ""
    private var lastSelectedModelId: String = ""
    private var pendingChooseProviderAddMode: Boolean = false
    private var endpointSwitchGeneration: Int = 0
    private var endpointModelCheckJob: Job? = null
    private var providerAvailabilityJob: Job? = null
    private var reasoningRefreshJob: Job? = null
    private var userChangedThinkingLevel: Boolean = false

    private var providerAdapter: ProfileProviderAdapter? = null
    private var itemTouchHelper: ItemTouchHelper? = null
    private var activeUndoSnackbar: Snackbar? = null
    private val configurationResult by lazy { ModelConfigurationResult(this) }

    private val chooseProviderLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode != RESULT_OK) {
            pendingChooseProviderAddMode = false
            return@registerForActivityResult
        }
        val data = result.data ?: run {
            pendingChooseProviderAddMode = false
            return@registerForActivityResult
        }
        applyChooseProviderResult(data)
    }

    internal fun applyChooseProviderResult(data: Intent): Boolean {
        val returnedModel = data.getStringExtra(ChooseProviderActivity.EXTRA_MODEL).orEmpty()
        val returnedEndpoint = data.getStringExtra(ChooseProviderActivity.EXTRA_ENDPOINT_ID).orEmpty()
        if (returnedModel != modelId || returnedEndpoint != endpointId) {
            pendingChooseProviderAddMode = false
            return false
        }
        val isAddMode = if (data.hasExtra(ChooseProviderActivity.EXTRA_ADD_TO_PROFILE)) {
            data.getBooleanExtra(ChooseProviderActivity.EXTRA_ADD_TO_PROFILE, false)
        } else {
            pendingChooseProviderAddMode
        }
        pendingChooseProviderAddMode = false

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

        val addingBackupToExistingOnly = isAddMode &&
            previousRouting == FavoriteModelObject.ROUTING_ONLY &&
            returnedRouting == FavoriteModelObject.ROUTING_ONLY &&
            previousSelected.isNotBlank()

        if (returnedRouting != null) {
            routingType = returnedRouting
            allowFallbacks = data.getBooleanExtra(ChooseProviderActivity.EXTRA_ALLOW_FALLBACKS, allowFallbacks)
            if (returnedIgnored != null) ignoredProviders = returnedIgnored
            if (returnedRouting == FavoriteModelObject.ROUTING_AUTOMATIC) {
                selectedProvider = ""
            } else if (addingBackupToExistingOnly) {
                selectedProvider = previousSelected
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
                val uncheckedFromPreferred = previousPreferredOrder.filter { prev ->
                    nextPreferredOrder.none { it.equals(prev, ignoreCase = true) }
                }
                // Keep starred-only providers in providers without silently adding them to preferredOrder,
                // while dropping providers the user explicitly unchecked from preferredOrder.
                val baseFavorites = returnedFavoriteProviders ?: previousProviders
                baseFavorites.forEach { slug ->
                    val wasUnchecked = uncheckedFromPreferred.any { it.equals(slug, ignoreCase = true) }
                    if (!wasUnchecked && (
                            returnedFavoriteProviders != null ||
                                nextPreferredOrder.any { it.equals(slug, ignoreCase = true) }
                            )
                    ) {
                        appendUnique(nextProviders, slug)
                    }
                }
                if (nextPreferredOrder.isEmpty()) {
                    routingType = FavoriteModelObject.ROUTING_AUTOMATIC
                    selectedProvider = ""
                }
            }
            FavoriteModelObject.ROUTING_ONLY -> {
                val baseFavorites = returnedFavoriteProviders ?: previousProviders
                if (selectedProvider.isNotBlank()) appendUnique(nextProviders, selectedProvider)
                if (!addingBackupToExistingOnly && returnedSelected.isNotBlank()) {
                    appendUnique(nextProviders, returnedSelected)
                }
                baseFavorites.forEach { appendUnique(nextProviders, it) }
                if (addingBackupToExistingOnly && returnedSelected.isNotBlank()) {
                    appendUnique(nextProviders, returnedSelected)
                }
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
        outState.putString("state_endpoint_id", endpointId)
        outState.putString("state_model_id", modelId)
        outState.putString("state_initial_endpoint_id", initialEndpointId)
        outState.putString("state_initial_model_id", initialModelId)
        outState.putString("state_last_selected_model_id", lastSelectedModelId)
        outState.putBoolean("state_pending_add_mode", pendingChooseProviderAddMode)
        outState.putString("state_effort", selectedEffort.serialized)
        outState.putBoolean("state_user_changed_thinking", userChangedThinkingLevel)
        outState.putString("state_routing_type", routingType)
        outState.putString("state_selected_provider", selectedProvider)
        outState.putBoolean("state_allow_fallbacks", allowFallbacks)
        outState.putStringArrayList("state_ignored_providers", ArrayList(ignoredProviders))
        outState.putStringArrayList("state_preferred_order", ArrayList(preferredOrder))
        outState.putStringArrayList("state_providers", ArrayList(providers))
        outState.putBoolean("state_auto_switch", autoSwitchProvider)
        outState.putBoolean("state_retry_preferred", retryPreferredEachTurn)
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
        if (modelId.isNotBlank()) {
            restoreSamplingValues(savedInstanceState)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configurationResult.restore(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_favorite_model_profile)

        val intentModelId = intent.getStringExtra(EXTRA_MODEL_ID).orEmpty()
        val intentEndpointId = intent.getStringExtra(EXTRA_ENDPOINT_ID).orEmpty()
        modelId = savedInstanceState?.getString("state_model_id") ?: intentModelId
        endpointId = savedInstanceState?.getString("state_endpoint_id") ?: intentEndpointId
        initialEndpointId = savedInstanceState?.getString("state_initial_endpoint_id") ?: intentEndpointId
        initialModelId = savedInstanceState?.getString("state_initial_model_id") ?: intentModelId
        lastSelectedModelId = savedInstanceState?.getString("state_last_selected_model_id")
            ?.takeIf { it.isNotBlank() }
            ?: modelId.ifBlank { intentModelId }
        pendingChooseProviderAddMode = savedInstanceState?.getBoolean("state_pending_add_mode", false) == true
        chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()

        bindViews()
        ScreenChrome.apply(this, actionBar, btnBack, btnRestoreDefaults, btnSave)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), actionBar, findViewById(R.id.scroll))

        endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, endpointId)
        supportsMultipleProviders = endpoint.isOpenRouterRouting()
        supportsServiceTier = ServiceTierProvider.supportsServiceTier(endpoint)

        setupEndpointDropdown()
        setupChooseModelFlow()
        setupProviderRecycler()

        if (modelId.isBlank()) {
            showNoModelSelectedState()
        } else {
            loadModelForCurrentEndpoint(modelId, resetSnapshots = savedInstanceState == null)
            if (savedInstanceState != null) {
                restoreDraftState(savedInstanceState)
            }
        }

        btnBack?.setOnClickListener { attemptExit() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { attemptExit() }
        })
        btnSave?.setOnClickListener { save() }
        btnRestoreDefaults?.setOnClickListener { confirmRestoreDefaults() }
    }

    override fun onDestroy() {
        endpointModelCheckJob?.cancel()
        providerAvailabilityJob?.cancel()
        reasoningRefreshJob?.cancel()
        super.onDestroy()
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
        userChangedThinkingLevel = state.getBoolean("state_user_changed_thinking", false)
        state.getString("state_effort")?.let { serialized ->
            ReasoningEffort.fromSerialized(serialized)?.let { effort ->
                selectedEffort = effort
                renderThinkingLevel()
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
            retryPreferredEachTurn = state.getBoolean("state_retry_preferred", retryPreferredEachTurn)
            bindingControls = true
            switchAutoSwitch?.isChecked = autoSwitchProvider
            switchRetryPreferred?.isChecked = retryPreferredEachTurn
            bindingControls = false
            renderProviders()
        }
        if (supportsServiceTier) {
            selectedServiceTier = ServiceTier.fromSerialized(state.getString("state_service_tier"))
            renderServiceTier()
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

        rowApiEndpoint = findViewById(R.id.row_api_endpoint_profile)
        dropdownApiEndpoint = findViewById(R.id.dropdown_api_endpoint_profile)
        btnChooseModel = findViewById(R.id.btn_choose_model)
        sectionModelDetails = findViewById(R.id.section_model_details)

        sectionThinking = findViewById(R.id.section_thinking)
        rowThinkingLevel = findViewById(R.id.row_thinking_level)
        dropdownThinkingLevel = findViewById(R.id.dropdown_thinking_level)

        sectionServiceTier = findViewById(R.id.section_service_tier)
        rowServiceTier = findViewById(R.id.row_service_tier)
        dropdownServiceTier = findViewById(R.id.dropdown_service_tier)

        sectionProviders = findViewById(R.id.section_providers)
        rowRoutingType = findViewById(R.id.row_routing_type)
        textRoutingType = findViewById(R.id.text_routing_type)
        rowAutoSwitch = findViewById(R.id.row_auto_switch_provider)
        textAutoSwitchHint = findViewById(R.id.text_auto_switch_hint)
        switchAutoSwitch = findViewById(R.id.switch_auto_switch_provider)
        rowRetryPreferred = findViewById(R.id.row_retry_preferred)
        switchRetryPreferred = findViewById(R.id.switch_retry_preferred)
        rowOnlyProvider = findViewById(R.id.row_only_provider)
        iconOnlyProviderUnavailable = findViewById(R.id.icon_only_provider_unavailable)
        onlyProviderContent = findViewById(R.id.only_provider_content)
        textOnlyApiProfileName = findViewById(R.id.text_only_api_profile_name)
        textOnlyProviderName = findViewById(R.id.text_only_provider_name)
        btnRemoveOnlyProvider = findViewById(R.id.btn_remove_only_provider)
        textProviderListTitle = findViewById(R.id.text_provider_list_title)
        textProviderListHint = findViewById(R.id.text_provider_list_hint)
        listProviders = findViewById(R.id.list_profile_providers)
        btnAddProvider = findViewById(R.id.btn_add_provider)
        btnClearUnavailable = findViewById(R.id.btn_clear_unavailable_providers)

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

    /* ------------------------------ API Endpoint Profile & Model Selection ------------------------------ */

    private fun setupEndpointDropdown() {
        refreshEndpointDropdownLabel()
        val openDropdown = View.OnClickListener {
            val anchor = dropdownApiEndpoint ?: return@OnClickListener
            val endpoints = ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpointsList(this)
            if (endpoints.isEmpty()) return@OnClickListener
            val labels = endpoints.map { it.label.ifBlank { it.host } }
            val current = endpoints.indexOfFirst { it.id == endpointId }.coerceAtLeast(0)
            AppDropdown.show(anchor, labels, current) { index ->
                val chosen = endpoints[index]
                if (chosen.id == endpointId) return@show
                if (modelId.isNotBlank() && hasUnsavedChanges()) {
                    DiscardChangesDialog.show(this) { switchEndpoint(chosen) }
                } else {
                    switchEndpoint(chosen)
                }
            }
        }
        rowApiEndpoint?.setOnClickListener(openDropdown)
        dropdownApiEndpoint?.setOnClickListener(openDropdown)
    }

    private fun refreshEndpointDropdownLabel() {
        dropdownApiEndpoint?.text = endpoint.label.ifBlank { endpoint.host }
            .ifBlank { getString(R.string.dropdown_select) }
    }

    private fun hasSwitchedFromInitialTarget(): Boolean =
        endpointId != initialEndpointId || modelId != initialModelId

    private fun setupChooseModelFlow() {
        supportFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.PROVIDER_SCREEN_SELECTION_RESULT, this
        ) { _, result ->
            val picked = result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty()
            if (picked.isNotBlank()) {
                endpointModelCheckJob?.cancel()
                ++endpointSwitchGeneration
                loadModelForCurrentEndpoint(picked, resetSnapshots = true)
            }
        }
        btnChooseModel?.setOnClickListener {
            if (endpointId.isBlank()) return@setOnClickListener
            AdvancedModelSelectorDialogFragment.newProviderScreenModelPicker(
                modelId, endpointId, ModelPickerScope.CHAT
            ).show(supportFragmentManager, "ModelProfileModelSelector")
        }
    }

    private fun dismissPendingUndoSnackbar() {
        activeUndoSnackbar?.dismiss()
        activeUndoSnackbar = null
    }

    internal fun switchEndpoint(targetEndpoint: ApiEndpointObject) {
        dismissPendingUndoSnackbar()
        endpointModelCheckJob?.cancel()
        providerAvailabilityJob?.cancel()
        reasoningRefreshJob?.cancel()
        val generation = ++endpointSwitchGeneration
        val candidateModel = modelId.ifBlank { lastSelectedModelId }

        endpointId = targetEndpoint.id
        endpoint = targetEndpoint
        supportsMultipleProviders = endpoint.isOpenRouterRouting()
        supportsServiceTier = ServiceTierProvider.supportsServiceTier(endpoint)
        refreshEndpointDropdownLabel()

        val matchedLocal = if (candidateModel.isNotBlank()) {
            resolveLocallyKnownModelOnEndpoint(candidateModel, targetEndpoint)
        } else {
            null
        }
        if (matchedLocal != null) {
            loadModelForCurrentEndpoint(matchedLocal, resetSnapshots = true)
            return
        }

        // Hide everything beneath API Endpoint Profile until availability is confirmed
        // or the user picks a model for this endpoint.
        showNoModelSelectedState()

        if (candidateModel.isBlank() || targetEndpoint.host.isBlank()) return

        endpointModelCheckJob = lifecycleScope.launch {
            val matchedRemote = withContext(Dispatchers.IO) {
                checkModelAvailableOnEndpoint(targetEndpoint, candidateModel)
            }
            if (isFinishing || isDestroyed || generation != endpointSwitchGeneration) return@launch
            if (matchedRemote != null) {
                // Re-read endpoint in case catalog check refreshed cached reasoning capability.
                endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this@FavoriteModelProfileActivity)
                    .getApiEndpoint(this@FavoriteModelProfileActivity, endpointId)
                loadModelForCurrentEndpoint(matchedRemote, resetSnapshots = true)
            }
        }
    }

    internal fun candidateModelIdsForEndpoint(
        sourceModelId: String,
        target: ApiEndpointObject
    ): List<String> {
        val trimmed = sourceModelId.trim()
        if (trimmed.isBlank()) return emptyList()
        val candidates = ArrayList<String>(4)
        fun addUnique(id: String) {
            if (id.isNotBlank() && id !in candidates) candidates.add(id)
        }

        val targetPath = ReasoningProviderPath.forEndpoint(target.host, target.isOpenRouterRouting())
        when {
            targetPath == ReasoningProviderPath.GEMINI_OPENAI_COMPATIBLE -> {
                when {
                    trimmed.startsWith("google/", ignoreCase = true) -> {
                        val bare = trimmed.substringAfter('/')
                        addUnique(bare)
                        addUnique("models/$bare")
                        addUnique(trimmed)
                    }
                    trimmed.startsWith("models/", ignoreCase = true) -> {
                        val bare = trimmed.substringAfter('/')
                        addUnique(trimmed)
                        addUnique(bare)
                    }
                    !trimmed.contains('/') -> {
                        addUnique(trimmed)
                        addUnique("models/$trimmed")
                    }
                    else -> addUnique(trimmed)
                }
            }
            target.isOpenRouterRouting() -> {
                when {
                    trimmed.startsWith("models/", ignoreCase = true) -> {
                        val bare = trimmed.substringAfter('/')
                        addUnique("google/$bare")
                        addUnique(trimmed)
                        addUnique(bare)
                    }
                    !trimmed.contains('/') -> {
                        val lower = trimmed.lowercase()
                        when {
                            lower.startsWith("gemini-") || lower.startsWith("gemma-") || lower.startsWith("learnlm-") -> {
                                addUnique("google/$trimmed")
                                addUnique(trimmed)
                            }
                            lower.startsWith("gpt-") || lower.startsWith("chatgpt-") ||
                                lower.matches(Regex("^o\\d.*")) -> {
                                addUnique("openai/$trimmed")
                                addUnique(trimmed)
                            }
                            else -> addUnique(trimmed)
                        }
                    }
                    else -> addUnique(trimmed)
                }
            }
            targetPath == ReasoningProviderPath.OPENAI -> {
                if (trimmed.startsWith("openai/", ignoreCase = true)) {
                    addUnique(trimmed.substringAfter('/'))
                }
                addUnique(trimmed)
            }
            else -> addUnique(trimmed)
        }
        return candidates
    }

    private fun resolveLocallyKnownModelOnEndpoint(
        sourceModelId: String,
        target: ApiEndpointObject
    ): String? {
        if (sourceModelId.isBlank() || target.id.isBlank()) return null
        val candidates = candidateModelIdsForEndpoint(sourceModelId, target)
        val favPrefs = FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT)
        val recentPrefs = RecentModelsPreferences(this, ModelPickerScope.CHAT)
        for (candidate in candidates) {
            if (favPrefs.isFavorite(candidate, target.id)) return candidate
        }
        for (candidate in candidates) {
            if (recentPrefs.entry(ModelIdentity(target.id, candidate)) != null) return candidate
        }
        for (candidate in candidates) {
            if (target.model.equals(candidate, ignoreCase = false)) return candidate
        }
        for (candidate in candidates) {
            if (ReasoningCapabilityStore.get(target.reasoningCapabilityByModel, candidate).support !=
                ReasoningSupport.UNKNOWN
            ) {
                return candidate
            }
        }
        return null
    }

    private suspend fun checkModelAvailableOnEndpoint(
        target: ApiEndpointObject,
        sourceModelId: String
    ): String? {
        val candidates = candidateModelIdsForEndpoint(sourceModelId, target)
        if (candidates.isEmpty()) return null
        val searchQuery = sourceModelId.substringAfterLast('/').ifBlank { sourceModelId }
        return try {
            val client = ModelBrowserCatalogClient(target)
            val body = client.models(1, searchQuery, newestFirst = false)
            val page = ModelBrowserCatalog.parse(body, 1, includeAllModels = true)
            val availableIds = page.entries.mapTo(HashSet()) { it.id }
            val matched = candidates.firstOrNull { it in availableIds }
            if (matched != null) {
                if (target.hasOpenRouterCatalogAuthority()) {
                    ApiEndpointPreferences.getApiEndpointPreferences(this)
                        .updateReasoningCapabilityByModel(target.id) { previous ->
                            EndpointReasoningCapability.learnFromCatalogJson(previous, body)
                        }
                } else if (org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.supportsServerDiscovery(target)) {
                    org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.refreshSingleModel(
                        applicationContext,
                        target,
                        matched
                    )
                }
            }
            matched
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
    }

    private fun showNoModelSelectedState() {
        dismissPendingUndoSnackbar()
        reasoningRefreshJob?.cancel()
        userChangedThinkingLevel = false
        modelId = ""
        favorite = FavoriteModelObject("", endpointId)
        capability = ReasoningCapability.UNKNOWN
        activityTitle?.text = getString(R.string.model_profile_title_default)
        btnChooseModel?.isVisible = true
        sectionModelDetails?.isVisible = false
        btnSave?.isVisible = false
        btnRestoreDefaults?.isVisible = false
        initialNonParameterSnapshot = nonParameterSnapshot()
        initialParameterSnapshot = parameterSnapshot()
        btnSave?.let { SaveIconFlash.reset(it) }
    }

    private fun loadModelForCurrentEndpoint(newModelId: String, resetSnapshots: Boolean) {
        dismissPendingUndoSnackbar()
        reasoningRefreshJob?.cancel()
        userChangedThinkingLevel = false
        modelId = newModelId
        lastSelectedModelId = newModelId
        activityTitle?.text = modelId
        btnChooseModel?.isVisible = false
        sectionModelDetails?.isVisible = true
        btnSave?.isVisible = true
        btnRestoreDefaults?.isVisible = true

        val favPrefs = FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT)
        val storedFavorite = favPrefs.getFavorite(modelId, endpointId)
        val activeChatPrefs = currentChatPreferencesIfActiveModel()
        favorite = storedFavorite ?: run {
            val base = ChatModelRouting.forEditing(this, activeChatPrefs, endpointId, modelId)?.copy()
                ?: FavoriteModelObject(modelId, endpointId)
            if (base.favoriteProviders.isEmpty()) {
                base.favoriteProviders = ChatModelRouting.favoriteProviders(this, endpointId, modelId)
            }
            val chatEffort = activeChatPrefs?.getReasoningEffortOverride().orEmpty()
            if (chatEffort.isNotBlank()) base.reasoningEffort = chatEffort
            base
        }

        capability = EndpointReasoningCapability.resolveWithLearnedRejections(
            endpoint.reasoningCapabilityByModel,
            endpoint.reasoningRejectedLevelsByModel,
            modelId,
            providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, endpoint.isOpenRouterRouting())
        )

        seedThinkingState()
        seedServiceTierState()
        seedProviderState()
        seedParameterControls(FavoriteModelParameters.startingParameters(this, modelId, endpointId, ModelPickerScope.CHAT))

        if (resetSnapshots) {
            initialNonParameterSnapshot = nonParameterSnapshot()
            initialParameterSnapshot = parameterSnapshot()
            btnSave?.let { SaveIconFlash.reset(it) }
        }

        if (supportsMultipleProviders && modelId.isNotBlank()) {
            refreshProviderAvailability()
        }
        if (modelId.isNotBlank() &&
            org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.needsServerRefresh(endpoint, modelId)
        ) {
            refreshFirstPartyReasoningCapability()
        }
    }

    private fun refreshFirstPartyReasoningCapability() {
        val requestedEndpoint = endpoint
        val requestedEndpointId = endpointId
        val requestedModelId = modelId
        if (requestedEndpointId.isBlank() || requestedModelId.isBlank()) return
        val appContext = applicationContext
        reasoningRefreshJob?.cancel()
        reasoningRefreshJob = lifecycleScope.launch {
            val updated = try {
                org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.refreshSingleModel(
                    appContext,
                    requestedEndpoint,
                    requestedModelId
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (!updated || isFinishing || isDestroyed) return@launch
            if (endpointId != requestedEndpointId || modelId != requestedModelId) return@launch
            val latest = ApiEndpointPreferences.getApiEndpointPreferences(this@FavoriteModelProfileActivity)
                .getApiEndpoint(this@FavoriteModelProfileActivity, requestedEndpointId)
            if (latest.id != requestedEndpointId ||
                latest.host != requestedEndpoint.host ||
                latest.authType != requestedEndpoint.authType ||
                latest.identity != requestedEndpoint.identity
            ) {
                return@launch
            }
            endpoint = latest
            val refreshed = EndpointReasoningCapability.resolveWithLearnedRejections(
                endpoint.reasoningCapabilityByModel,
                endpoint.reasoningRejectedLevelsByModel,
                modelId,
                providerPath = ReasoningProviderPath.forEndpoint(endpoint.host, endpoint.isOpenRouterRouting())
            )
            if (refreshed == capability) return@launch
            val wasNonParameterClean = nonParameterSnapshot() == initialNonParameterSnapshot
            capability = refreshed
            if (userChangedThinkingLevel) {
                val choices = capability.thinkingChoices()
                if (choices.isNotEmpty() && capability.supports(selectedEffort) && selectedEffort in choices) {
                    val preserved = selectedEffort
                    seedThinkingState()
                    selectedEffort = preserved
                    renderThinkingLevel()
                } else {
                    seedThinkingState()
                }
            } else {
                seedThinkingState()
            }
            if (wasNonParameterClean) {
                initialNonParameterSnapshot = nonParameterSnapshot()
            }
        }
    }

    /* ------------------------------ Thinking Level ------------------------------ */

    private fun seedThinkingState() {
        val choices = capability.thinkingChoices()
        showReasoning = favorite.showReasoning
        sectionThinking?.isVisible = true
        rowThinkingLevel?.isVisible = true

        if (choices.isEmpty()) {
            selectedEffort = ReasoningEffort.fromSerialized(favorite.reasoningEffort) ?: capability.defaultEffort
            rowThinkingLevel?.isEnabled = false
            rowThinkingLevel?.alpha = 0.5f
            rowThinkingLevel?.setOnClickListener(null)
            dropdownThinkingLevel?.isEnabled = false
            dropdownThinkingLevel?.setOnClickListener(null)
            dropdownThinkingLevel?.text = getString(
                when {
                    !capability.isReasoningCapable -> R.string.reasoning_effort_unavailable
                    capability.reasoningMandatory -> R.string.reasoning_effort_fixed
                    else -> R.string.reasoning_effort_auto
                }
            )
            return
        }

        selectedEffort = ReasoningEffort.fromSerialized(favorite.reasoningEffort)
            ?.takeIf { capability.supports(it) && it in choices }
            ?: capability.defaultEffort

        rowThinkingLevel?.isEnabled = true
        rowThinkingLevel?.alpha = 1f
        dropdownThinkingLevel?.isEnabled = true

        val openDropdown = View.OnClickListener {
            val anchor = dropdownThinkingLevel ?: return@OnClickListener
            val labels = choices.map { ReasoningEffortLabels.label(this, it) }
            val current = choices.indexOf(selectedEffort).coerceAtLeast(0)
            AppDropdown.show(anchor, labels, current) { index ->
                userChangedThinkingLevel = true
                selectedEffort = choices[index]
                renderThinkingLevel()
                onEdited()
            }
        }
        rowThinkingLevel?.setOnClickListener(openDropdown)
        dropdownThinkingLevel?.setOnClickListener(openDropdown)

        renderThinkingLevel()
    }

    private fun renderThinkingLevel() {
        if (capability.thinkingChoices().isEmpty()) return
        dropdownThinkingLevel?.text = ReasoningEffortLabels.label(this, selectedEffort)
    }

    /* ------------------------------ Service Tiers ------------------------------ */

    private fun seedServiceTierState() {
        sectionServiceTier?.isVisible = supportsServiceTier
        if (!supportsServiceTier) return
        selectedServiceTier = ServiceTier.fromSerialized(favorite.serviceTier)
        val openDropdown = View.OnClickListener {
            val anchor = dropdownServiceTier ?: return@OnClickListener
            val tiers = ServiceTier.ALL
            val labels = tiers.map { ServiceTierSelectorController.label(this, it) }
            val current = tiers.indexOf(selectedServiceTier).coerceAtLeast(0)
            AppDropdown.show(anchor, labels, current) { index ->
                val chosen = tiers[index]
                if (chosen != selectedServiceTier) {
                    selectedServiceTier = chosen
                    renderServiceTier()
                    onEdited()
                }
            }
        }
        rowServiceTier?.setOnClickListener(openDropdown)
        dropdownServiceTier?.setOnClickListener(openDropdown)
        renderServiceTier()
    }

    private fun renderServiceTier() {
        dropdownServiceTier?.text = ServiceTierSelectorController.label(this, selectedServiceTier)
    }

    /* ------------------------------ Providers ------------------------------ */

    private fun isProviderDragEnabled(): Boolean = when (routingType) {
        FavoriteModelObject.ROUTING_PREFERRED -> true
        FavoriteModelObject.ROUTING_ONLY -> autoSwitchProvider
        else -> false
    }

    private fun displayedProviders(): List<String> = if (routingType == FavoriteModelObject.ROUTING_ONLY) {
        providers.filterNot { selectedProvider.isNotBlank() && it.equals(selectedProvider, ignoreCase = true) }
    } else {
        providers.toList()
    }

    private fun setupProviderRecycler() {
        val touchCallback = object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun isLongPressDragEnabled(): Boolean = isProviderDragEnabled()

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
        val helper = ItemTouchHelper(touchCallback)
        itemTouchHelper = helper

        val adapter = ProfileProviderAdapter(
            apiProfileLabel = { endpoint.label.ifBlank { endpoint.host } },
            providerDisplayName = { slug -> RecentOnlyProvidersStore.get(this).displayName(slug) },
            isUnavailable = ::isProviderUnavailable,
            isDragEnabled = ::isProviderDragEnabled,
            onStartDrag = { holder -> if (isProviderDragEnabled()) helper.startDrag(holder) },
            onRowClick = { openChooseProvider(addMode = false) },
            onRemoveClick = ::removeProviderAt
        )
        providerAdapter = adapter

        listProviders?.apply {
            layoutManager = LinearLayoutManager(this@FavoriteModelProfileActivity)
            this.adapter = adapter
            helper.attachToRecyclerView(this)
        }

        rowRoutingType?.setOnClickListener { openChooseProvider(addMode = false) }
        onlyProviderContent?.setOnClickListener { openChooseProvider(addMode = false) }
        btnRemoveOnlyProvider?.setOnClickListener { removeOnlyProvider() }
        btnAddProvider?.setOnClickListener { openChooseProvider(addMode = true) }
        btnClearUnavailable?.setOnClickListener { confirmClearUnavailableProviders() }

        switchAutoSwitch?.setOnCheckedChangeListener { _, checked ->
            if (bindingControls) return@setOnCheckedChangeListener
            autoSwitchProvider = checked
            providerAdapter?.notifyDataSetChanged()
            onEdited()
        }
        switchRetryPreferred?.setOnCheckedChangeListener { _, checked ->
            if (bindingControls) return@setOnCheckedChangeListener
            retryPreferredEachTurn = checked
            onEdited()
        }
    }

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
            } else if (favorite.routingType == FavoriteModelObject.ROUTING_ONLY) {
                if (favorite.selectedProvider.isNotBlank()) {
                    add(favorite.selectedProvider)
                }
                addAll(favorite.favoriteProviders)
            } else {
                addAll(favorite.favoriteProviders)
            }
        }
        for (slug in initial) {
            if (slug.isNotBlank() && providers.none { it.equals(slug, ignoreCase = true) }) {
                providers.add(slug)
            }
        }

        val globalAutoDefault = Preferences.getPreferences(this, "").getAutoSwitchProviderDefault()
        autoSwitchProvider = favorite.autoSwitchProvider ?: globalAutoDefault
        retryPreferredEachTurn = favorite.retryPreferredEachTurn == true

        val discoveryPath = endpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
        availableSlugs = ProviderAvailabilityStore.get(this)
            .known(endpoint.id, modelId, endpoint.host, discoveryPath)

        bindingControls = true
        switchAutoSwitch?.isChecked = autoSwitchProvider
        switchRetryPreferred?.isChecked = retryPreferredEachTurn
        bindingControls = false

        renderProviders()
    }

    internal fun moveProvider(from: Int, to: Int): Boolean {
        if (!isProviderDragEnabled()) return false
        if (routingType == FavoriteModelObject.ROUTING_ONLY) {
            val backups = displayedProviders().toMutableList()
            if (from !in backups.indices || to !in backups.indices || from == to) return false
            Collections.swap(backups, from, to)
            providers.clear()
            if (selectedProvider.isNotBlank()) providers.add(selectedProvider)
            providers.addAll(backups)
            providerAdapter?.move(from, to)
            onEdited()
            return true
        }
        if (from !in providers.indices || to !in providers.indices || from == to) return false
        val movedFrom = providers[from]
        val movedTo = providers[to]
        Collections.swap(providers, from, to)
        if (routingType == FavoriteModelObject.ROUTING_PREFERRED) {
            val preferredSet = preferredOrder.mapTo(HashSet()) { it.lowercase() }.apply {
                add(movedFrom.lowercase())
                add(movedTo.lowercase())
            }
            val reordered = providers.filter { it.lowercase() in preferredSet }
            preferredOrder.clear()
            preferredOrder.addAll(reordered)
        }
        providerAdapter?.move(from, to)
        onEdited()
        return true
    }

    private fun refreshProviderAvailability() {
        providerAvailabilityJob?.cancel()
        val targetEndpoint = endpoint
        val targetModel = modelId
        val discoveryPath = targetEndpoint.providerDiscoveryPath
            .ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
        providerAvailabilityJob = lifecycleScope.launch {
            val checkStarted = System.nanoTime()
            val slugs = withContext(Dispatchers.IO) {
                runCatching { OnlyProviderAvailabilityClient.availableSlugs(targetEndpoint, targetModel) }.getOrNull()
            } ?: return@launch
            if (isFinishing || isDestroyed || targetEndpoint.id != endpointId || targetModel != modelId) return@launch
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

    private fun routingTypeLabel(type: String): String = when (type) {
        FavoriteModelObject.ROUTING_PREFERRED -> getString(R.string.choose_provider_routing_preferred)
        FavoriteModelObject.ROUTING_ONLY -> getString(R.string.choose_provider_routing_only)
        else -> getString(R.string.choose_provider_routing_automatic)
    }

    private fun renderProviders() {
        val isOnly = routingType == FavoriteModelObject.ROUTING_ONLY
        val isPreferred = routingType == FavoriteModelObject.ROUTING_PREFERRED

        textRoutingType?.text = routingTypeLabel(routingType)

        // Automatically Switch to Next Provider applies only to Only or Preferred routing.
        rowAutoSwitch?.isVisible = isOnly || isPreferred
        textAutoSwitchHint?.setText(
            when {
                isPreferred && allowFallbacks -> R.string.model_picker_auto_switch_preferred_hint
                isPreferred -> R.string.model_picker_auto_switch_preferred_strict_hint
                else -> R.string.model_picker_auto_switch_profile_hint
            }
        )

        // Retry Preferred Each Turn appears only in Preferred mode.
        rowRetryPreferred?.isVisible = isPreferred

        // Active Only provider card is separated above backup providers and never draggable.
        val hasOnlyCard = isOnly && selectedProvider.isNotBlank()
        rowOnlyProvider?.isVisible = hasOnlyCard
        if (hasOnlyCard) {
            val onlyName = RecentOnlyProvidersStore.get(this).displayName(selectedProvider)
            textOnlyApiProfileName?.text = endpoint.label.ifBlank { endpoint.host }
            textOnlyProviderName?.text = onlyName
            iconOnlyProviderUnavailable?.isVisible = isProviderUnavailable(selectedProvider)
            btnRemoveOnlyProvider?.contentDescription =
                getString(R.string.model_profile_remove_provider_desc, onlyName)
        }

        // Section heading and subtext adapt for Only backup list vs Provider List.
        textProviderListTitle?.setText(
            if (isOnly) R.string.model_profile_backup_providers_title
            else R.string.model_profile_provider_list_title
        )
        textProviderListHint?.isVisible = isOnly

        val visibleList = displayedProviders()
        listProviders?.isVisible = visibleList.isNotEmpty()
        providerAdapter?.submit(visibleList)

        val anyUnavailable = providers.any(::isProviderUnavailable) ||
            (hasOnlyCard && isProviderUnavailable(selectedProvider))
        btnClearUnavailable?.isVisible = anyUnavailable
    }

    private fun removeOnlyProvider() {
        if (routingType != FavoriteModelObject.ROUTING_ONLY || selectedProvider.isBlank()) return
        val removed = selectedProvider
        val undoEndpointId = endpointId
        val undoModelId = modelId
        val undoGeneration = endpointSwitchGeneration
        val previousProviders = providers.toList()
        val previousPreferredOrder = preferredOrder.toList()
        val previousSelected = selectedProvider
        val previousRouting = routingType

        providers.removeAll { it.equals(removed, ignoreCase = true) }
        preferredOrder.removeAll { it.equals(removed, ignoreCase = true) }
        if (providers.isEmpty()) {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
        } else {
            selectedProvider = providers.first()
        }
        renderProviders()
        onEdited()

        val rootView = findViewById<View>(R.id.root) ?: return
        dismissPendingUndoSnackbar()
        activeUndoSnackbar = Snackbar.make(rootView, R.string.model_profile_provider_removed, Snackbar.LENGTH_LONG)
            .setAction(R.string.model_profile_provider_undo) {
                if (endpointId != undoEndpointId || modelId != undoModelId || endpointSwitchGeneration != undoGeneration) {
                    return@setAction
                }
                providers.clear()
                providers.addAll(previousProviders)
                preferredOrder.clear()
                preferredOrder.addAll(previousPreferredOrder)
                selectedProvider = previousSelected
                routingType = previousRouting
                renderProviders()
                onEdited()
            }
            .also { it.show() }
    }

    private fun removeProviderAt(position: Int) {
        val visible = displayedProviders()
        if (position !in visible.indices) return
        val removed = visible[position]
        val undoEndpointId = endpointId
        val undoModelId = modelId
        val undoGeneration = endpointSwitchGeneration
        val previousProviders = providers.toList()
        val previousPreferredOrder = preferredOrder.toList()
        val previousSelected = selectedProvider
        val previousRouting = routingType

        providers.removeAll { it.equals(removed, ignoreCase = true) }
        preferredOrder.removeAll { it.equals(removed, ignoreCase = true) }
        if (routingType == FavoriteModelObject.ROUTING_PREFERRED && preferredOrder.isEmpty()) {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
        } else if (routingType == FavoriteModelObject.ROUTING_ONLY && selectedProvider.equals(removed, ignoreCase = true)) {
            if (providers.isEmpty()) {
                routingType = FavoriteModelObject.ROUTING_AUTOMATIC
                selectedProvider = ""
            } else {
                selectedProvider = providers.first()
            }
        }
        renderProviders()
        onEdited()

        val rootView = findViewById<View>(R.id.root) ?: return
        dismissPendingUndoSnackbar()
        activeUndoSnackbar = Snackbar.make(rootView, R.string.model_profile_provider_removed, Snackbar.LENGTH_LONG)
            .setAction(R.string.model_profile_provider_undo) {
                if (endpointId != undoEndpointId || modelId != undoModelId || endpointSwitchGeneration != undoGeneration) {
                    return@setAction
                }
                providers.clear()
                providers.addAll(previousProviders)
                preferredOrder.clear()
                preferredOrder.addAll(previousPreferredOrder)
                selectedProvider = previousSelected
                routingType = previousRouting
                renderProviders()
                onEdited()
            }
            .also { it.show() }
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
        val removedFromList = providers.removeAll(::isProviderUnavailable)
        val onlyUnavailable = routingType == FavoriteModelObject.ROUTING_ONLY &&
            selectedProvider.isNotBlank() && isProviderUnavailable(selectedProvider)
        if (!removedFromList && !onlyUnavailable) return
        preferredOrder.removeAll(::isProviderUnavailable)
        if (providers.isEmpty() || (routingType == FavoriteModelObject.ROUTING_PREFERRED && preferredOrder.isEmpty())) {
            routingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
        } else if (onlyUnavailable || (selectedProvider.isNotBlank() && providers.none { it.equals(selectedProvider, ignoreCase = true) })) {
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
        pendingChooseProviderAddMode = addMode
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
        "$endpointId|$modelId|${selectedEffort.serialized}|$routingType|$selectedProvider|$allowFallbacks|" +
            "${preferredOrder.joinToString(",")}|${providers.joinToString(",")}|${ignoredProviders.joinToString(",")}|" +
            "$autoSwitchProvider|$retryPreferredEachTurn|${selectedServiceTier.serialized}"

    private fun parameterSnapshot(): String =
        "$streaming|${temperatureControl?.value}|${topPControl?.value}|" +
            "${frequencyPenaltyControl?.value}|${presencePenaltyControl?.value}|" +
            fieldMaxTokens?.text?.toString()?.trim().orEmpty()

    internal fun hasUnsavedChanges(): Boolean =
        modelId.isNotBlank() && (
            nonParameterSnapshot() != initialNonParameterSnapshot ||
                parameterSnapshot() != initialParameterSnapshot
            )

    private fun save() {
        if (modelId.isBlank() || endpointId.isBlank()) return

        val finalRoutingType = if (
            !supportsMultipleProviders ||
            (providers.isEmpty() && selectedProvider.isBlank()) ||
            (routingType == FavoriteModelObject.ROUTING_PREFERRED && preferredOrder.isEmpty())
        ) {
            FavoriteModelObject.ROUTING_AUTOMATIC
        } else {
            routingType
        }

        val finalSelectedProvider = if (finalRoutingType == FavoriteModelObject.ROUTING_ONLY) {
            selectedProvider.takeIf { it.isNotBlank() }
                ?: providers.firstOrNull().orEmpty()
        } else {
            ""
        }

        val finalProviderOrder = if (finalRoutingType == FavoriteModelObject.ROUTING_PREFERRED) {
            preferredOrder.toList()
        } else {
            emptyList()
        }

        val finalFavoriteProviders = if (!supportsMultipleProviders) {
            emptyList()
        } else if (finalRoutingType == FavoriteModelObject.ROUTING_ONLY && finalSelectedProvider.isNotBlank()) {
            buildList {
                add(finalSelectedProvider)
                providers.forEach { slug ->
                    if (slug.isNotBlank() && none { it.equals(slug, ignoreCase = true) }) add(slug)
                }
            }
        } else {
            providers.toList()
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
            favoriteProviders = finalFavoriteProviders,
            autoSwitchProvider = if (supportsMultipleProviders) autoSwitchProvider else favorite.autoSwitchProvider,
            maxTokens = fieldMaxTokens?.text?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 },
            serviceTier = if (supportsServiceTier) selectedServiceTier.serialized else favorite.serviceTier,
            retryPreferredEachTurn = if (supportsMultipleProviders) retryPreferredEachTurn else favorite.retryPreferredEachTurn
        )

        val previousReasoningEffort = favorite.reasoningEffort
        val previousServiceTier = favorite.serviceTier

        val favPrefs = FavoriteModelsPreferences.getPreferences(this, ModelPickerScope.CHAT)
        var savedToFavorite = favPrefs.saveChatProfile(updated)
        if (!savedToFavorite && (hasSwitchedFromInitialTarget() || chatId.isBlank())) {
            favPrefs.addFavoriteModel(updated, carryRecentRouting = false)
            savedToFavorite = favPrefs.saveChatProfile(updated)
        }
        if (!savedToFavorite) {
            val savedParams = FavoriteModelParameters.save(
                this,
                modelId,
                endpointId,
                updated,
                ModelPickerScope.CHAT,
                preserveExistingMaxTokensWhenNull = false
            )
            val savedProviders = if (supportsMultipleProviders && finalFavoriteProviders.isNotEmpty()) {
                ChatModelRouting.setFavoriteProviders(this, endpointId, modelId, finalFavoriteProviders)
            } else {
                true
            }
            if (!savedParams || !savedProviders) {
                Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                return
            }
            if ((supportsMultipleProviders || supportsServiceTier) && currentChatPreferencesIfActiveModel() == null) {
                ChatModelRouting.recordRecent(this, updated)
            }
        }
        favorite = updated
        routingType = finalRoutingType
        selectedProvider = finalSelectedProvider

        currentChatPreferencesIfActiveModel()?.let { chatPrefs ->
            PreferredStickyProvider.clear(chatPrefs)
            if (savedToFavorite) {
                FavoriteModelParameters.applyToChat(this, chatPrefs, modelId, endpointId)
                if (!updated.reasoningEffort.equals(previousReasoningEffort, ignoreCase = true)) {
                    chatPrefs.setReasoningEffortOverride("")
                }
                if (supportsServiceTier && !updated.serviceTier.equals(previousServiceTier, ignoreCase = true)) {
                    ChatModelRouting.overrideFor(chatPrefs, endpointId, modelId)?.let { override ->
                        override.serviceTier = updated.serviceTier
                        ChatModelRouting.use(chatPrefs, override)
                    }
                }
            } else {
                chatPrefs.setStreaming(updated.streaming ?: true)
                updated.temperature?.let { chatPrefs.setTemperature(it) }
                updated.topP?.let { chatPrefs.setTopP(it) }
                updated.frequencyPenalty?.let { chatPrefs.setFrequencyPenalty(it) }
                updated.presencePenalty?.let { chatPrefs.setPresencePenalty(it) }
                if (capability.thinkingChoices().isNotEmpty()) {
                    chatPrefs.setReasoningEffortOverride(updated.reasoningEffort)
                }
                if (supportsMultipleProviders || supportsServiceTier) {
                    ChatModelRouting.save(this, chatPrefs, updated)
                    if (supportsMultipleProviders) {
                        ChatModelRouting.setFavoriteProviders(this, endpointId, modelId, finalFavoriteProviders)
                    }
                }
            }
        }

        configurationResult.markSaved()
        initialNonParameterSnapshot = nonParameterSnapshot()
        initialParameterSnapshot = parameterSnapshot()
        btnSave?.let { SaveIconFlash.markSaved(it) }
        Toast.makeText(this, R.string.model_parameters_saved_toast, Toast.LENGTH_SHORT).show()
    }

    private fun confirmRestoreDefaults() {
        if (modelId.isBlank()) return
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
        if (modelId.isBlank()) return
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
        private val apiProfileLabel: () -> String,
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

            holder.profileName.text = apiProfileLabel()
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
            holder.content.setOnLongClickListener {
                if (isDragEnabled()) {
                    onStartDrag(holder)
                    true
                } else {
                    false
                }
            }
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
