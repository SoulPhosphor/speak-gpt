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

import org.teslasoft.assistant.ui.chat.setup.ParallelPickerRouting
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.gson.Gson
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import com.google.android.material.button.MaterialButton
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.radiobutton.MaterialRadioButton
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.imagegen.ToolCapability
import org.teslasoft.assistant.imagegen.ToolCapabilityScope
import org.teslasoft.assistant.imagegen.ToolCapabilityStore
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatModelRouting
import org.teslasoft.assistant.preferences.ModelPickerScope
import org.teslasoft.assistant.preferences.DedicatedModelRouting
import org.teslasoft.assistant.ui.util.CompactActionPopup
import org.teslasoft.assistant.preferences.FavoriteModelsPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.dto.FavoriteModelObject
import org.teslasoft.assistant.providers.ProviderEndpointInfo
import org.teslasoft.assistant.providers.ProviderDiscoveryResolver
import org.teslasoft.assistant.providers.ProviderEndpointsParser
import org.teslasoft.assistant.providers.ProviderFilterState
import org.teslasoft.assistant.providers.RecentOnlyProvidersStore
import androidx.lifecycle.lifecycleScope
import org.teslasoft.assistant.providers.ServiceTier
import org.teslasoft.assistant.providers.ServiceTierProvider
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.fragments.dialogs.AdvancedModelSelectorDialogFragment
import org.teslasoft.assistant.ui.util.ServiceTierSelectorController
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.core.api.network.RequestNetwork

/**
 * Choose Provider screen (OpenRouter). Opened from the Choose Provider row on
 * [ApiEndpointEditorActivity] for an endpoint whose Base URL is an OpenRouter
 * endpoint.
 *
 * Top to bottom: routing type (Automatic / Preferred / Only, default
 * Automatic), model pick (same model the editor's Model box sets), the
 * Preferred-mode extras (fallbacks toggle + ordered provider list), and the
 * provider discovery area — a Filters pull-out and a horizontally scrollable
 * chart of every provider endpoint serving the model, fetched from the
 * endpoint's provider-discovery path when a model is chosen.
 *
 * Chart selection column by mode: Only → radio buttons (exactly one provider);
 * Preferred → checkboxes that append to / remove from the ordered list;
 * Automatic → none. The Ignore column is active in every mode.
 *
 * Saving always makes the chosen model a favorite — the favorite is the box
 * that stores this model's provider-routing memory, and removing the favorite
 * removes it (owner ruling). Two entry points: from the endpoint editor Save
 * returns the choices to the editor, which favorites the model on its own
 * save; from the Favorite AI Models list's routing gear ([EXTRA_PERSIST_DIRECTLY])
 * Save writes the favorite straight to the store. Back / cancel returns nothing.
 */
class ChooseProviderActivity : SettingsPageActivity() {

    companion object {
        const val EXTRA_EDITOR_LABEL = "editorProfileLabel"
        const val EXTRA_DIRECT_PROFILE = "directProfile"
        const val EXTRA_ENDPOINT_ID = "endpointId"
        const val EXTRA_MODEL = "model"
        const val EXTRA_ROUTING_TYPE = "routingType"
        const val EXTRA_HOST = "host"
        const val EXTRA_API_KEY = "apiKey"
        const val EXTRA_AUTH_TYPE = "authType"
        const val EXTRA_DISCOVERY_PATH = "discoveryPath"
        const val EXTRA_SELECTED_PROVIDER = "selectedProvider"
        const val EXTRA_ALLOW_FALLBACKS = "allowFallbacks"
        const val EXTRA_PROVIDER_ORDER = "providerOrder"
        const val EXTRA_IGNORED_PROVIDERS = "ignoredProviders"
        const val EXTRA_CHAT_ROUTE = "applyChatRoute"
        const val EXTRA_ROUTE_TOOL_CAPABILITY = "routeToolCapability"
        const val EXTRA_SERVICE_TIER = "serviceTier"

        /** When true the screen writes the chosen routing straight to the
         *  favorites store on Save (used when opened from the Favorite AI
         *  Models list's routing gear, where there is no endpoint-editor save
         *  to ride on). When absent/false the choices are returned to the
         *  caller, which applies them on its own save. */
        const val EXTRA_PERSIST_DIRECTLY = "persistDirectly"
        const val EXTRA_RETURN_ON_BACK_AFTER_SAVE = "returnOnBackAfterSave"
        /** Cleanup edits a saved favorite transactionally through its caller. */
        const val EXTRA_CLEANUP_EDIT = "cleanupEdit"
        const val EXTRA_CLEANUP_ORIGINAL = "cleanupOriginal"
        const val EXTRA_CLEANUP_UPDATED = "cleanupUpdated"
        const val EXTRA_CLEANUP_AVAILABLE = "cleanupAvailable"
        const val EXTRA_ADD_TO_PROFILE = "addToProfile"
        const val EXTRA_EXCLUSIONS_ONLY = "exclusionsOnly"
        const val EXTRA_LOCK_IDENTITY = "lockIdentity"
        const val EXTRA_ADDED_PROVIDERS = "addedProviders"
        const val EXTRA_USE_DRAFT_STATE = "useDraftState"
        const val EXTRA_DRAFT_SELECTED_PROVIDER = "draftSelectedProvider"
        const val EXTRA_DRAFT_PROVIDER_ORDER = "draftProviderOrder"
        const val EXTRA_DRAFT_IGNORED_PROVIDERS = "draftIgnoredProviders"
        const val EXTRA_DRAFT_ALLOW_FALLBACKS = "draftAllowFallbacks"
        const val EXTRA_DRAFT_FAVORITE_PROVIDERS = "draftFavoriteProviders"
        const val EXTRA_FAVORITE_PROVIDERS = "favoriteProviders"
        private const val STATE_PROVIDER_DRAFT = "cleanupDraft"
        private const val STATE_SAVED_PICKER_MODEL = "savedPickerModel"

        /** When true, changing the model on this screen KEEPS the routing type
         *  the user is currently on instead of adopting the newly-chosen model's
         *  stored routing. Set only for the Summoning Circle mode-setup flow,
         *  where the user deliberately picked a routing method and expects it to
         *  carry to whatever model they land on. The Favorite Models routing
         *  gear leaves this false so switching models there still shows each
         *  model's own saved routing. */
        const val EXTRA_KEEP_ROUTING_ON_MODEL_CHANGE = "keepRoutingOnModelChange"

        /** The chat this screen was opened for, when there is one. A provider
         *  tried on a favorite, or any routing for a model that is not a
         *  favorite, is saved on that chat rather than on a favorite. */
        const val EXTRA_CHAT_ID = "chatId"

        /** Opened for a background job (ModelPickerScope): routing, favorites
         *  and favorite providers are that job's own. */
        const val EXTRA_SCOPE = "scope"

        private val routingTypes = arrayOf(
            FavoriteModelObject.ROUTING_AUTOMATIC,
            FavoriteModelObject.ROUTING_PREFERRED,
            FavoriteModelObject.ROUTING_ONLY
        )

        private const val UNKNOWN = "?"

        /** Chart columns: header label + fixed cell width (dp). One place so
         *  the header and every row stay aligned. */
        private val CHART_COLUMNS = listOf(
            R.string.provider_col_provider to 120,
            R.string.provider_col_quant to 56,
            R.string.provider_col_price to 84,
            R.string.provider_col_cache to 60,
            R.string.provider_col_latency to 64,
            R.string.provider_col_uptime to 60,
            R.string.provider_col_tools to 48,
            R.string.provider_col_zdr to 44,
            R.string.provider_col_caching to 64,
            R.string.provider_col_ignore to 52
        )
        private const val LEAD_CONTROL_WIDTH_DP = 40
    }

    private var preferences: Preferences? = null
    private var favoriteModelsPreferences: FavoriteModelsPreferences? = null
    private var chatPreferences: Preferences? = null
    /** Chat, or the background job (Summarizer / Memory Scanner) whose own
     *  lists and routing this screen edits. */
    private var scope = ModelPickerScope.CHAT

    /** The selected model's favorite providers (on its favorite, or on its
     *  Recent entry when it is not a favorite). */
    private var favoriteProviders: List<String> = emptyList()
    /** Whether each provider line has its ⋮ Make Favorite menu: for a chat's
     *  model, or a favorite opened from the Favorite AI Models list. */
    private var showProviderMenu = false

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var btnSave: ImageButton? = null
    private var fieldRoutingType: TextView? = null
    private var fieldChooseModel: TextView? = null
    private var btnViewAllModels: MaterialButton? = null
    private var activityTitle: TextView? = null
    private var sectionServiceTier: View? = null
    private var serviceTierController: ServiceTierSelectorController? = null
    private val exclusionsOnly get() = intent.getBooleanExtra(EXTRA_EXCLUSIONS_ONLY, false)
    private var allowOtherProviders = false
    private var sectionPreferredOrder: View? = null
    private var textPreferredOrder: TextView? = null
    private var rowsPreferredOrder: LinearLayout? = null
    private var btnProviderFilters: MaterialButton? = null
    private var textProviderWarning: TextView? = null
    private var textProviderStatus: TextView? = null
    private var chartScroll: View? = null
    private var chartHeader: LinearLayout? = null
    private var chartRows: LinearLayout? = null

    private var endpointId: String = ""
    private var returnOnBackAfterSave = false
    private val editorLabel get() = intent.getStringExtra(EXTRA_EDITOR_LABEL)
    private val originalEndpoint get() = intent.getStringExtra(EXTRA_ENDPOINT_ID).orEmpty()
    private val savingOtherProfile get() = editorLabel != null && endpointId != originalEndpoint
    private var supportsRouting = true
    private var supportsServiceTier = false
    private var savedPickerEndpoint: String? = null
    private var sourceFavoriteEndpoint: String? = null
    private var savedPickerModel: String? = null

    private var persistDirectly: Boolean = false
    private var cleanupEdit = false
    private var addToProfile = false
    private var lockIdentity = false
    private var keepRoutingOnModelChange: Boolean = false
    private var host: String = ""
    private var apiKey: String = ""
    private var authType: String = ApiEndpointObject.AUTH_BEARER
    /** Provider-discovery path from the endpoint profile's Advanced Options
     *  field; {model} is replaced with the model id at fetch time. */
    private var discoveryPath: String = ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH
    private var selectedModel: String = ""
    private var selectedRoutingType: String = FavoriteModelObject.ROUTING_AUTOMATIC
    private var selectedServiceTier: ServiceTier = ServiceTier.STANDARD

    /** Only mode: the single chosen provider slug ("" = none yet). */
    private var selectedProvider: String = ""

    /** Preferred mode: provider slugs in click order (first = most preferred). */
    private val orderList: MutableList<String> = mutableListOf()

    /** Slugs marked Ignore. Active in every mode. */
    private val ignored: MutableSet<String> = mutableSetOf()

    /** This endpoint's favorite model ids, for the Choose Model quick-pick. */
    private var favorites: List<String> = emptyList()

    /** The fetched provider endpoints for [selectedModel]; null = not loaded. */
    private var providerEndpoints: List<ProviderEndpointInfo>? = null

    /** Lowercase slugs of the providers in a SUCCESSFULLY fetched list. Null
     *  while unloaded or after a failed fetch — a network or parsing failure
     *  means availability is unknown, and nothing may be marked Unavailable. */
    private var availableSlugs: Set<String>? = null

    /** Lowercase provider identifiers of the ZDR endpoints serving the model,
     *  from the separate /endpoints/zdr fetch. Null = list not available →
     *  the ZDR column stays "?"; a loaded list is authoritative (absent = no). */
    private var zdrMatches: Set<String>? = null

    /** slug → display name, from the loaded list (order box shows names). */
    private val displayNames: MutableMap<String, String> = mutableMapOf()

    private var requestNetwork: RequestNetwork? = null
    private var modelDetailsRequestNetwork: RequestNetwork? = null
    private var zdrRequestNetwork: RequestNetwork? = null
    /** Monotonic guard: a response for an older model/refresh is ignored. */
    private var providerFetchGeneration: Int = 0
    private var providerCheckStartedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_choose_provider)

        preferences = Preferences.getPreferences(this, "")
        scope = ModelPickerScope.from(intent.getStringExtra(EXTRA_SCOPE))
        favoriteModelsPreferences = FavoriteModelsPreferences.getPreferences(this, scope)

        endpointId = intent.getStringExtra(EXTRA_ENDPOINT_ID) ?: ""
        chatPreferences = intent.getStringExtra(EXTRA_CHAT_ID)?.takeIf { it.isNotBlank() }
            ?.let { Preferences.getPreferences(this, it) }
        persistDirectly = intent.getBooleanExtra(EXTRA_PERSIST_DIRECTLY, false)
        cleanupEdit = intent.getBooleanExtra(EXTRA_CLEANUP_EDIT, false)
        addToProfile = intent.getBooleanExtra(EXTRA_ADD_TO_PROFILE, false)
        lockIdentity = addToProfile || intent.getBooleanExtra(EXTRA_LOCK_IDENTITY, false)
        returnOnBackAfterSave = intent.getBooleanExtra(EXTRA_RETURN_ON_BACK_AFTER_SAVE, false)
        savedPickerModel = savedInstanceState?.getString(STATE_SAVED_PICKER_MODEL)
        keepRoutingOnModelChange = intent.getBooleanExtra(EXTRA_KEEP_ROUTING_ON_MODEL_CHANGE, false)
        readIntentConnection()
        savedPickerEndpoint = savedInstanceState?.getString("savedPickerEndpoint")
        val draft = savedInstanceState?.getString(STATE_PROVIDER_DRAFT)?.let { raw ->
            runCatching { Gson().fromJson(raw, FavoriteModelObject::class.java) }.getOrNull()
        }
        selectedModel = draft?.modelId ?: savedPickerModel ?: intent.getStringExtra(EXTRA_MODEL).orEmpty()
        val startProfile = draft?.endpointId ?: endpointId
        if (editorLabel == null || startProfile != originalEndpoint) {
            useProfile(ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, startProfile))
        } else {
            val savedOriginal = originalEndpoint.takeIf { it.isNotBlank() }
                ?.let { ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, it) }
            val sameHostAsSaved = savedOriginal != null &&
                savedOriginal.host.trimEnd('/') == host.trimEnd('/')
            supportsRouting = ApiEndpointObject.isRecognizedOpenRouterUrl(host) ||
                (sameHostAsSaved && savedOriginal.isOpenRouterRouting())
            supportsServiceTier = !supportsRouting && ServiceTierProvider.forUrl(host) != null
        }
        sourceFavoriteEndpoint = if (draft != null) savedInstanceState?.getString("sourceFavoriteEndpoint")
            else endpointId.takeIf { (persistDirectly || editorLabel != null) &&
                favoriteModelsPreferences?.isFavorite(selectedModel, it) == true }
        // After recreation, show the routing this chat actually uses (it may be
        // the chat's own trial), not only the favorite's.
        val restoredRouting = savedPickerModel?.let { model ->
            routingForEditing(model)?.routingType
                ?: favoriteModelsPreferences?.getRoutingType(model, endpointId)
        }
        val initialRouting = (restoredRouting ?: intent.getStringExtra(EXTRA_ROUTING_TYPE))
            ?.takeIf { it in routingTypes } ?: FavoriteModelObject.ROUTING_AUTOMATIC
        selectedRoutingType = if (
            scope == ModelPickerScope.CHAT &&
            supportsRouting &&
            !intent.getBooleanExtra(EXTRA_USE_DRAFT_STATE, false) && initialRouting == FavoriteModelObject.ROUTING_AUTOMATIC
        ) {
            preferences?.getDefaultProviderRouting() ?: FavoriteModelObject.ROUTING_ONLY
        } else {
            initialRouting
        }
        selectedServiceTier = ServiceTier.fromSerialized(intent.getStringExtra(EXTRA_SERVICE_TIER))

        // Filters always start from the default view for a fresh screen.
        ProviderFilterState.reset()

        bindViews()
        applyTheme()
        loadValues()
        initLogic()

        // The caller may be opening this screen specifically to set up a mode
        // just picked in the Summoning Circle. Load the saved provider details,
        // but preserve that explicit initial mode. Whether a later model change
        // keeps that mode or adopts the new model's own is decided per entry
        // point by keepRoutingOnModelChange (see onModelChanged).
        seedProviderStateFromFavorite(adoptFavoriteRoutingType = false)
        if (draft != null && draft.endpointId == endpointId) {
            selectedRoutingType = draft.routingType
            selectedProvider = draft.selectedProvider
            selectedServiceTier = ServiceTier.fromSerialized(draft.serviceTier)
            orderList.clear()
            orderList.addAll(draft.providerOrder)
            ignored.clear()
            ignored.addAll(draft.ignoredProviders)
            favoriteProviders = draft.favoriteProviders
            allowOtherProviders = draft.autoSwitchProvider ?: draft.allowFallbacks
            fieldRoutingType?.text = routingLabel(selectedRoutingType)
            serviceTierController?.select(selectedServiceTier)
            updateModeViews()
            updateOrderBox()
        }
        if (cleanupEdit || lockIdentity) {
            fieldChooseModel?.isEnabled = false
            btnViewAllModels?.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_SAVED_PICKER_MODEL, savedPickerModel)
        outState.putString("savedPickerEndpoint", savedPickerEndpoint)
        outState.putString("sourceFavoriteEndpoint", sourceFavoriteEndpoint)
        outState.putString(STATE_PROVIDER_DRAFT, Gson().toJson(providerDraft()))
    }

    override fun onResume() {
        super.onResume()
        // OpenRouter's inventory and per-provider capabilities can change at
        // any time. Refresh on the first visit and every return to this page.
        if (selectedModel.isNotBlank() && supportsRouting) startProviderFetch()
        if (supportsServiceTier) refreshServiceTierPricing()
    }

    private fun bindViews() {
        actionBar = findViewById(R.id.action_bar)
        activityTitle = findViewById(R.id.activity_title)
        btnBack = findViewById(R.id.btn_back)
        btnSave = findViewById(R.id.btn_save)
        fieldRoutingType = findViewById(R.id.field_routing_type)
        fieldChooseModel = findViewById(R.id.field_choose_model)
        btnViewAllModels = findViewById(R.id.btn_view_all_models)
        sectionServiceTier = findViewById(R.id.section_service_tier)
        serviceTierController = sectionServiceTier?.let { section ->
            ServiceTierSelectorController(section) { tier ->
                selectedServiceTier = tier
            }
        }
        sectionPreferredOrder = findViewById(R.id.section_preferred_order)
        textPreferredOrder = findViewById(R.id.text_preferred_order)
        rowsPreferredOrder = findViewById(R.id.rows_preferred_order)
        btnProviderFilters = findViewById(R.id.btn_provider_filters)
        textProviderWarning = findViewById(R.id.text_provider_warning)
        textProviderStatus = findViewById(R.id.text_provider_status)
        chartScroll = findViewById(R.id.chart_scroll)
        chartHeader = findViewById(R.id.chart_header)
        chartRows = findViewById(R.id.chart_rows)
    }

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true)

        if (isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            val amoledTint = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = amoledTint

        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            val barTint = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = barTint
        }
    }

    private fun loadValues() {
        favorites = endpointFavoriteModels()

        fieldRoutingType?.text = routingLabel(selectedRoutingType)
        updateModelBox()
        updateModeViews()
    }

    private fun initLogic() {
        btnBack?.setOnClickListener { finishFromBack() }
        btnSave?.setOnClickListener { saveAndFinish() }

        setupDropdowns()
        setupEndpointMenu()
        btnViewAllModels?.setOnClickListener { openFullModelPicker() }
        supportFragmentManager.setFragmentResultListener(
            AdvancedModelSelectorDialogFragment.PROVIDER_SCREEN_SELECTION_RESULT, this
        ) { _, result ->
            onModelChanged(result.getString(AdvancedModelSelectorDialogFragment.SELECTED_MODEL).orEmpty())
        }
        btnProviderFilters?.setOnClickListener { openFilterPanel() }

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { finishFromBack() }
        })
    }

    /* ------------------------------ routing + model ------------------------------ */

    private fun routingLabel(type: String): String = when (type) {
        FavoriteModelObject.ROUTING_PREFERRED -> getString(R.string.choose_provider_routing_preferred)
        FavoriteModelObject.ROUTING_ONLY -> getString(R.string.choose_provider_routing_only)
        else -> getString(R.string.choose_provider_routing_automatic)
    }

    /**
     * Both selectors use the canonical full-width dropdown. Routing type lists
     * Automatic / Preferred / Only. Choose Model rebuilds its options from this
     * endpoint's favorites whenever it opens; the full catalog remains under
     * View All Models.
     */
    private fun readIntentConnection() {
        host = intent.getStringExtra(EXTRA_HOST) ?: ""
        apiKey = intent.getStringExtra(EXTRA_API_KEY) ?: ""
        authType = intent.getStringExtra(EXTRA_AUTH_TYPE) ?: ApiEndpointObject.AUTH_BEARER
        discoveryPath = (intent.getStringExtra(EXTRA_DISCOVERY_PATH) ?: "")
            .ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
    }

    private fun useProfile(profile: ApiEndpointObject) {
        supportsRouting = profile.isOpenRouterRouting()
        supportsServiceTier = ServiceTierProvider.supportsServiceTier(profile)
        endpointId = profile.id
        host = profile.host
        apiKey = profile.apiKey
        authType = profile.authType
        discoveryPath = profile.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH }
    }

    private fun currentEndpointForPricing(): ApiEndpointObject =
        ApiEndpointObject(
            label = editorLabel.orEmpty(),
            host = host,
            apiKey = apiKey,
            authType = authType,
            id = endpointId,
            identity = if (supportsRouting) ApiEndpointObject.IDENTITY_OPENROUTER else ApiEndpointObject.IDENTITY_GENERIC
        )

    private fun refreshServiceTierPricing() {
        if (!supportsServiceTier) {
            serviceTierController?.cancelPricing()
            return
        }
        serviceTierController?.select(selectedServiceTier)
        serviceTierController?.loadPricing(lifecycleScope, currentEndpointForPricing(), selectedModel)
    }

    private fun setupEndpointMenu() {
        val profiles = ApiEndpointPreferences.getApiEndpointPreferences(this)
        val field = findViewById<TextView>(R.id.field_provider_endpoint)
        val row = findViewById<View>(R.id.row_provider_endpoint)
        fun options(): List<Pair<String, String>> {
            val saved = profiles.routingProfiles()
            val label = editorLabel ?: return saved
            return listOf(originalEndpoint to label) + saved.filterNot { it.first == originalEndpoint }
        }
        val initialOptions = options()
        if (initialOptions.size <= 1) {
            row.visibility = View.GONE
            return
        }
        row.visibility = View.VISIBLE
        field.text = initialOptions.firstOrNull { it.first == endpointId }?.second
            ?: getString(R.string.dropdown_select)
        if (lockIdentity) {
            field.isEnabled = false
            row.isEnabled = false
            row.setOnClickListener(null)
            field.setOnClickListener(null)
            return
        }
        row.setOnClickListener { field.performClick() }
        field.setOnClickListener {
            val choices = options()
            if (choices.isEmpty()) return@setOnClickListener
            AppDropdown.show(field, choices.map { it.second }, choices.indexOfFirst { it.first == endpointId }) { index ->
                val id = choices[index].first
                if (id == endpointId) return@show
                if (editorLabel != null && id == originalEndpoint) {
                    endpointId = id
                    readIntentConnection()
                    val savedOriginal = originalEndpoint.takeIf { it.isNotBlank() }
                        ?.let { profiles.getApiEndpoint(this, it) }
                    val sameHostAsSaved = savedOriginal != null &&
                        savedOriginal.host.trimEnd('/') == host.trimEnd('/')
                    supportsRouting = ApiEndpointObject.isRecognizedOpenRouterUrl(host) ||
                        (sameHostAsSaved && savedOriginal.isOpenRouterRouting())
                    supportsServiceTier = !supportsRouting && ServiceTierProvider.forUrl(host) != null
                } else {
                    val profile = profiles.getApiEndpoint(this, id)
                    if (profile.host.isBlank()) return@show
                    useProfile(profile)
                }
                field.text = choices[index].second
                ++providerFetchGeneration
                providerEndpoints = null
                availableSlugs = null
                zdrMatches = null
                displayNames.clear()
                ProviderFilterState.reset()
                favorites = endpointFavoriteModels()
                // Keep the provider draft paired with the model during a move.
                // A new selection without a favorite uses its own saved route.
                if (sourceFavoriteEndpoint == null && !cleanupEdit && persistDirectly) seedProviderStateFromFavorite(true)
                updateOrderBox()
                updateModeViews()
                if (supportsRouting) startProviderFetch()
                if (supportsServiceTier) refreshServiceTierPricing()
            }
        }
    }

    private fun setupDropdowns() {
        val routingLabels = routingTypes.map { routingLabel(it) }
        fieldRoutingType?.setOnClickListener {
            val dropdown = fieldRoutingType ?: return@setOnClickListener
            val current = routingTypes.indexOf(selectedRoutingType).coerceAtLeast(0)
            AppDropdown.show(dropdown, routingLabels, current) { position ->
                selectedRoutingType = routingTypes[position]
                dropdown.text = routingLabel(selectedRoutingType)
                updateModeViews()
                renderChart()
            }
        }

        fieldChooseModel?.setOnClickListener {
            if (lockIdentity) return@setOnClickListener
            val dropdown = fieldChooseModel ?: return@setOnClickListener
            favorites = endpointFavoriteModels()
            AppDropdown.show(dropdown, favorites, favorites.indexOf(selectedModel)) { position ->
                onModelChanged(favorites[position])
            }
        }
    }

    /** The routing [model] uses where this screen was opened from: the
     *  Summarizer's own, or the chat's (null without a chat). */
    private fun routingForEditing(model: String): FavoriteModelObject? =
        ParallelPickerRouting.initial(intent, endpointId, model) ?: if (scope.isDedicated) DedicatedModelRouting.of(scope).forEditing(this, endpointId, model)
        else chatPreferences?.let { ChatModelRouting.forEditing(this, it, endpointId, model) }

    private fun favoriteProvidersFor(model: String): List<String> =
        if (scope.isDedicated) DedicatedModelRouting.of(scope).favoriteProviders(this, endpointId, model)
        else ChatModelRouting.favoriteProviders(this, endpointId, model)

    /** Every valid, distinct favorite belonging to this exact API endpoint. */
    private fun endpointFavoriteModels(): List<String> =
        favoriteModelsPreferences?.getFavoriteModels(endpointId)
            ?.mapNotNull { it["modelId"]?.takeIf { modelId -> modelId.isNotBlank() } }
            ?.distinct()
            ?: emptyList()

    private fun openFullModelPicker() {
        if (lockIdentity) return
        AdvancedModelSelectorDialogFragment.newProviderScreenModelPicker(selectedModel, endpointId, scope)
            .show(supportFragmentManager, "ChooseProviderModelSelector")
    }

    /** New model chosen (quick-pick or full picker): reload that model's saved
     *  provider memory and refetch its provider list. */
    private fun onModelChanged(model: String) {
        if (cleanupEdit || lockIdentity) return
        if (model == selectedModel) return
        selectedModel = model
        sourceFavoriteEndpoint = endpointId.takeIf { (persistDirectly || editorLabel != null) &&
            favoriteModelsPreferences?.isFavorite(model, it) == true }
        updateModelBox()
        providerEndpoints = null
        availableSlugs = null
        zdrMatches = null
        // Keep the routing the user is on when they came here to set up a mode
        // (Summoning Circle); otherwise adopt the newly-chosen model's own saved
        // routing (the Favorite Models routing gear).
        seedProviderStateFromFavorite(adoptFavoriteRoutingType = !keepRoutingOnModelChange)
        updateModeViews()
        if (selectedModel.isBlank()) {
            btnProviderFilters?.visibility = View.GONE
            textProviderWarning?.visibility = View.GONE
            textProviderStatus?.visibility = View.GONE
            chartScroll?.visibility = View.GONE
        } else if (supportsRouting) {
            startProviderFetch()
        }
        if (supportsServiceTier) refreshServiceTierPricing()
    }

    private fun updateModelBox() {
        fieldChooseModel?.text = selectedModel.ifBlank { getString(R.string.dropdown_select) }
    }

    /** Load the model's saved provider memory (rides on its favorite). A model
     *  with no favorite starts from the defaults. */
    private fun seedProviderStateFromFavorite(adoptFavoriteRoutingType: Boolean) {
        if (intent.getBooleanExtra(EXTRA_USE_DRAFT_STATE, false)) {
            showProviderMenu = !exclusionsOnly && selectedModel.isNotBlank()
            favoriteProviders = intent.getStringArrayListExtra(EXTRA_DRAFT_FAVORITE_PROVIDERS)?.toList().orEmpty()
            selectedProvider = intent.getStringExtra(EXTRA_DRAFT_SELECTED_PROVIDER).orEmpty()
            selectedServiceTier = ServiceTier.fromSerialized(intent.getStringExtra(EXTRA_SERVICE_TIER))
            serviceTierController?.select(selectedServiceTier)
            orderList.clear()
            orderList.addAll(intent.getStringArrayListExtra(EXTRA_DRAFT_PROVIDER_ORDER).orEmpty())
            ignored.clear()
            ignored.addAll(intent.getStringArrayListExtra(EXTRA_DRAFT_IGNORED_PROVIDERS).orEmpty())
            allowOtherProviders = intent.getBooleanExtra(EXTRA_DRAFT_ALLOW_FALLBACKS, true)
            updateOrderBox()
            return
        }
        val stored = if (selectedModel.isBlank()) null
        else favoriteModelsPreferences?.getFavorite(selectedModel, endpointId)
        showProviderMenu = selectedModel.isNotBlank() &&
            (stored != null || chatPreferences != null || scope.isDedicated)
        favoriteProviders = if (selectedModel.isBlank()) emptyList()
            else ParallelPickerRouting.initial(intent, endpointId, selectedModel)?.favoriteProviders
                ?: favoriteProvidersFor(selectedModel)
        // A chat (or the Summarizer) shows the routing it actually uses, which
        // may be its own.
        val favorite = ParallelPickerRouting.initial(intent, endpointId, selectedModel)
            ?: if (cleanupEdit || selectedModel.isBlank() || (chatPreferences == null && !scope.isDedicated)) stored
            else routingForEditing(selectedModel)

        selectedProvider = favorite?.selectedProvider ?: ""
        selectedServiceTier = ServiceTier.fromSerialized(
            favorite?.serviceTier ?: intent.getStringExtra(EXTRA_SERVICE_TIER)
        )
        serviceTierController?.select(selectedServiceTier)
        orderList.clear()
        orderList.addAll(favorite?.providerOrder ?: emptyList())
        ignored.clear()
        ignored.addAll(favorite?.ignoredProviders ?: emptyList())
        allowOtherProviders = if (scope == ModelPickerScope.CHAT)
            favorite?.autoSwitchProvider ?: (preferences?.getAutoSwitchProviderDefault() == true)
        else favorite?.allowFallbacks ?: true
        if (adoptFavoriteRoutingType) {
            val savedMode = favorite?.routingType
                ?.takeIf { it in routingTypes }
                ?: FavoriteModelObject.ROUTING_AUTOMATIC
            selectedRoutingType = if (
                scope == ModelPickerScope.CHAT &&
                supportsRouting &&
                savedMode == FavoriteModelObject.ROUTING_AUTOMATIC
            ) {
                preferences?.getDefaultProviderRouting() ?: FavoriteModelObject.ROUTING_ONLY
            } else {
                savedMode
            }
            fieldRoutingType?.text = routingLabel(selectedRoutingType)
        }
        updateOrderBox()
    }

    /* ------------------------------ mode views ------------------------------ */

    private fun updateModeViews() {
        activityTitle?.setText(
            if (supportsServiceTier) R.string.service_tier_title
            else R.string.endpoint_choose_provider_title
        )
        val introView = findViewById<TextView>(R.id.provider_route_intro)
        when {
            supportsServiceTier -> {
                introView.setText(R.string.service_tier_intro)
                introView.visibility = View.VISIBLE
            }
            supportsRouting -> {
                introView.setText(R.string.choose_provider_intro)
                introView.visibility = View.VISIBLE
            }
            else -> introView.visibility = View.GONE
        }
        val routingVisibility = if (supportsRouting && !addToProfile) View.VISIBLE else View.GONE
        for (id in intArrayOf(R.id.provider_route_title, R.id.provider_route_hint,
                R.id.field_routing_type)) findViewById<View>(id).visibility = routingVisibility
        if (!supportsRouting) {
            btnProviderFilters?.visibility = View.GONE
            textProviderStatus?.visibility = View.GONE
            textProviderWarning?.visibility = View.GONE
            chartScroll?.visibility = View.GONE
        }
        sectionServiceTier?.visibility = if (supportsServiceTier) View.VISIBLE else View.GONE
        if (supportsServiceTier) {
            serviceTierController?.select(selectedServiceTier)
        } else {
            serviceTierController?.cancelPricing()
        }
        val preferred = supportsRouting && selectedRoutingType == FavoriteModelObject.ROUTING_PREFERRED
        if (exclusionsOnly) {
            introView.visibility = View.GONE
            findViewById<TextView>(R.id.provider_route_title).setText(R.string.model_profile_excluded_title)
            findViewById<TextView>(R.id.provider_route_hint).setText(R.string.model_profile_excluded_hint)
            fieldRoutingType?.visibility = View.GONE
            sectionPreferredOrder?.visibility = View.GONE
            return
        }
        sectionPreferredOrder?.visibility = if (preferred) View.VISIBLE else View.GONE
        if (preferred) updateOrderBox()
    }

    /**
     * Rebuild the Preferred Provider Order box: the placeholder while empty,
     * otherwise one line per provider ("1. Name") with up/down arrows so the
     * priority can be rearranged directly — no unchecking required.
     */
    private fun updateOrderBox() {
        val rows = rowsPreferredOrder ?: return
        rows.removeAllViews()
        val visibleOrder = orderList.withIndex().filterNot { isUnavailable(it.value) }
        textPreferredOrder?.visibility = if (visibleOrder.isEmpty()) View.VISIBLE else View.GONE

        for ((number, item) in visibleOrder.withIndex()) {
            val index = item.index
            val slug = item.value
            val name = displayNames[slug] ?: slug
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = dp(6) }
            }
            val label = TextView(this).apply {
                text = "${number + 1}. $name"
                androidx.core.widget.TextViewCompat.setTextAppearance(this, R.style.TextAppearance_App_BodySmall)
                setTextColor(
                    resolveAttrColor(R.attr.appTextColor)
                )
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            row.addView(label)
            row.addView(orderArrow(name, up = true, enabled = number > 0) {
                visibleOrder.getOrNull(number - 1)?.let { moveInOrder(index, it.index) }
            })
            row.addView(orderArrow(name, up = false, enabled = number < visibleOrder.lastIndex) {
                visibleOrder.getOrNull(number + 1)?.let { moveInOrder(index, it.index) }
            })
            row.addView(orderRemove(name, index))
            rows.addView(row)
        }
    }

    /** Direct remove X on every order line — no hunting for the chart row.
     *  Removal also updates the chart (checkbox state / Unavailable rows). */
    private fun orderRemove(name: String, index: Int): View {
        return ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(4) }
            setPadding(dp(7), dp(7), dp(7), dp(7))
            setImageDrawable(ContextCompat.getDrawable(this@ChooseProviderActivity, R.drawable.ic_close))
            contentDescription = getString(R.string.provider_remove_desc, name)
            val outValue = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
            setBackgroundResource(outValue.resourceId)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (index in orderList.indices) {
                    orderList.removeAt(index)
                    updateOrderBox()
                    renderChart()
                }
            }
        }
    }

    /** Up/down arrow for an order row: the shared chevron glyph, rotated for
     *  up; dimmed and inert at the list's ends. */
    private fun orderArrow(name: String, up: Boolean, enabled: Boolean, onClick: () -> Unit): View {
        return ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(32)).apply { marginStart = dp(4) }
            setPadding(dp(4), dp(4), dp(4), dp(4))
            setImageDrawable(ContextCompat.getDrawable(this@ChooseProviderActivity, R.drawable.ic_chevron_down))
            rotation = if (up) 180f else 0f
            contentDescription = getString(
                if (up) R.string.provider_move_up_desc else R.string.provider_move_down_desc, name
            )
            val outValue = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, outValue, true)
            setBackgroundResource(outValue.resourceId)
            if (enabled) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            } else {
                alpha = 0.3f
            }
        }
    }

    private fun moveInOrder(from: Int, to: Int) {
        if (from !in orderList.indices || to !in orderList.indices) return
        val slug = orderList.removeAt(from)
        orderList.add(to, slug)
        updateOrderBox()
    }

    /* ------------------------------ provider fetch ------------------------------ */

    private fun startProviderFetch() {
        if (!supportsRouting || host.isBlank() || selectedModel.isBlank()) return

        val generation = ++providerFetchGeneration
        providerCheckStartedAt = System.nanoTime()
        val modelAtStart = selectedModel
        providerEndpoints = null
        availableSlugs = null
        zdrMatches = null

        btnProviderFilters?.visibility = View.GONE
        textProviderWarning?.visibility = View.GONE
        chartScroll?.visibility = View.GONE
        textProviderStatus?.text = getString(R.string.provider_status_loading)
        textProviderStatus?.visibility = View.VISIBLE

        val base = host.trimEnd('/')
        val fallbackUrl = base + discoveryPath.replace("{model}", modelAtStart)

        // Respect explicitly customized discovery paths. With the standard
        // OpenRouter path, first resolve the model's current canonical details
        // link so aliases/new revisions do not produce a stale 404.
        if (discoveryPath != ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH) {
            startEndpointFetch(fallbackUrl, generation, modelAtStart)
            return
        }

        modelDetailsRequestNetwork = RequestNetwork(this)
        modelDetailsRequestNetwork?.setHeaders(authHeaders())
        modelDetailsRequestNetwork?.startRequestNetwork(
            "GET",
            ProviderDiscoveryResolver.modelLookupUrl(base, modelAtStart),
            "model-$generation",
            object : RequestNetwork.RequestListener {
                override fun onResponse(tag: String, message: String) {
                    if (!isCurrentFetch(generation, modelAtStart)) return
                    val resolvedUrl = ProviderDiscoveryResolver.detailsUrl(base, message)
                    startEndpointFetch(
                        resolvedUrl ?: fallbackUrl,
                        generation,
                        modelAtStart,
                        retryUrl = fallbackUrl.takeIf { resolvedUrl != null && resolvedUrl != fallbackUrl }
                    )
                }

                override fun onErrorResponse(tag: String, message: String) {
                    if (!isCurrentFetch(generation, modelAtStart)) return
                    // The lookup is alias hardening, not a new point of
                    // failure. Canonical ids still use the existing path.
                    startEndpointFetch(fallbackUrl, generation, modelAtStart)
                }
            }
        )
    }

    private fun startEndpointFetch(
        url: String,
        generation: Int,
        modelAtStart: String,
        retryUrl: String? = null
    ) {
        requestNetwork = RequestNetwork(this)
        requestNetwork?.setHeaders(authHeaders())
        requestNetwork?.startRequestNetwork(
            "GET", url, "endpoints-$generation",
            object : RequestNetwork.RequestListener {
                override fun onResponse(tag: String, message: String) {
                    if (!isCurrentFetch(generation, modelAtStart)) return
                    val parsed = ProviderEndpointsParser.parse(message)
                    if (parsed == null) {
                        if (retryUrl != null) {
                            startEndpointFetch(retryUrl, generation, modelAtStart)
                        } else {
                            showProviderError(message)
                        }
                        return
                    }
                    providerEndpoints = parsed.endpoints
                    // Only a complete response is authoritative enough to
                    // invalidate a saved provider.
                    availableSlugs = if (parsed.authoritative) {
                        parsed.endpoints.map { it.slug.lowercase() }.toSet()
                    } else {
                        null
                    }
                    org.teslasoft.assistant.providers.ProviderAvailabilityStore.get(this@ChooseProviderActivity)
                        .remember(endpointId, modelAtStart, host, discoveryPath, availableSlugs, providerCheckStartedAt)
                    parsed.endpoints.forEach {
                        displayNames[it.slug] = it.providerName
                        if (cleanupEdit) RecentOnlyProvidersStore.get(this@ChooseProviderActivity).rememberName(it.slug, it.providerName)
                    }
                    renderChart()
                    updateOrderBox()
                    startZdrFetch(generation, modelAtStart)
                }

                override fun onErrorResponse(tag: String, message: String) {
                    if (!isCurrentFetch(generation, modelAtStart)) return
                    if (retryUrl != null) {
                        startEndpointFetch(retryUrl, generation, modelAtStart)
                    } else {
                        showProviderError(message)
                    }
                }
            }
        )
    }

    /** Fetch the Zero Data Retention endpoint list; its records are matched
     *  against the model's providers to fill the ZDR column (owner correction,
     *  Aug 2 2026 — ZDR is not part of the model-endpoints response). */
    private fun startZdrFetch(generation: Int, modelAtStart: String) {
        if (host.isBlank() || zdrMatches != null || !isCurrentFetch(generation, modelAtStart)) return
        zdrRequestNetwork = RequestNetwork(this)
        zdrRequestNetwork?.setHeaders(authHeaders())
        zdrRequestNetwork?.startRequestNetwork(
            "GET", host.trimEnd('/') + "/endpoints/zdr", "zdr-$generation",
            object : RequestNetwork.RequestListener {
                override fun onResponse(tag: String, message: String) {
                    if (!isCurrentFetch(generation, modelAtStart)) return
                    zdrMatches = ProviderEndpointsParser.parseZdrMatches(message, modelAtStart)
                    if (providerEndpoints != null) renderChart()
                }

                override fun onErrorResponse(tag: String, message: String) { /* stays unknown */ }
            }
        )
    }

    private fun isCurrentFetch(generation: Int, modelAtStart: String): Boolean =
        generation == providerFetchGeneration && modelAtStart == selectedModel && !isFinishing

    private fun authHeaders(): HashMap<String, Any> {
        val authHeaders = HashMap<String, Any>()
        when (authType) {
            ApiEndpointObject.AUTH_X_API_KEY -> authHeaders["x-api-key"] = apiKey
            ApiEndpointObject.AUTH_API_KEY -> authHeaders["api-key"] = apiKey
            else -> authHeaders["Authorization"] = "Bearer $apiKey"
        }
        return authHeaders
    }

    /**
     * Discovery failed (404, unreadable body, network error). Availability is
     * UNKNOWN in this state: [availableSlugs] stays null so no saved provider
     * is marked Unavailable by a failed fetch. The user-facing line stays
     * plain; the actual server response goes to the log for diagnosis.
     */
    private fun showProviderError(responseBody: String?) {
        android.util.Log.w("ProviderDiscovery", "Provider discovery failed for '$selectedModel': " +
            (responseBody ?: "(empty response)").take(2000))
        if (isFinishing) return
        providerEndpoints = null
        availableSlugs = null
        btnProviderFilters?.visibility = View.GONE
        textProviderWarning?.visibility = View.GONE
        chartScroll?.visibility = View.GONE
        textProviderStatus?.text = getString(R.string.provider_status_unavailable)
        textProviderStatus?.visibility = View.VISIBLE
    }

    /* ------------------------------ chart ------------------------------ */

    private fun renderChart() {
        val all = providerEndpoints ?: return

        // Confirmed missing references can explain the warning, but are never
        // offered as rows alongside the providers currently serving the model.
        val unavailableRefs = referencedSlugs().filter { isUnavailable(it) }
            .sortedBy { (displayNames[it] ?: it).lowercase() }

        if (all.isEmpty()) {
            btnProviderFilters?.visibility = View.GONE
            textProviderWarning?.visibility = View.GONE
            chartScroll?.visibility = View.GONE
            textProviderStatus?.text = getString(R.string.provider_status_empty)
            textProviderStatus?.visibility = View.VISIBLE
            return
        }

        // Overlay the authoritative ZDR list (when loaded) so the column and
        // the ZDR filter both see the real values; the filter state then
        // applies its filters and sorts (alphabetical base order included).
        val displayed = all.map { it.copy(zdr = effectiveZdr(it)) }
        val sorted = ProviderFilterState.apply(displayed)

        textProviderStatus?.visibility = View.GONE
        textProviderWarning?.visibility = if (unavailableRefs.isEmpty()) View.GONE else View.VISIBLE
        btnProviderFilters?.visibility = View.VISIBLE
        chartScroll?.visibility = View.VISIBLE

        buildChartHeader()

        val rows = chartRows ?: return
        rows.removeAllViews()
        for (endpoint in sorted) {
            rows.addView(buildChartRow(endpoint))
        }
    }

    /** Every provider slug referenced by the model's saved routing settings. */
    private fun referencedSlugs(): List<String> {
        return buildList {
            if (cleanupEdit) addAll(favoriteProviders)
            if (selectedProvider.isNotBlank()) add(selectedProvider)
            addAll(orderList)
            addAll(ignored)
        }.distinct()
    }

    /** True only when a SUCCESSFUL fetch is loaded and [slug] is not in it.
     *  Matching uses the stable slug/tag, never the display name. */
    private fun isUnavailable(slug: String): Boolean {
        val available = availableSlugs ?: return false
        return slug.lowercase() !in available
    }

    private fun buildChartHeader() {
        val header = chartHeader ?: return
        header.removeAllViews()
        if (hasLeadColumn()) header.addView(spacerCell())
        if (showProviderMenu) header.addView(menuSpacerCell())
        for ((labelRes, widthDp) in (if (exclusionsOnly) CHART_COLUMNS.dropLast(1) else CHART_COLUMNS)) {
            val cell = TextView(this, null, 0, R.style.Widget_App_Chart_HeaderCell)
            cell.text = getString(labelRes)
            cell.layoutParams = LinearLayout.LayoutParams(dp(widthDp), LinearLayout.LayoutParams.WRAP_CONTENT)
            header.addView(cell)
        }
    }

    private fun buildChartRow(endpoint: ProviderEndpointInfo): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) } // the owner's empty line between providers
        }

        if (hasLeadColumn()) row.addView(buildLeadControl(endpoint.slug))
        if (showProviderMenu) row.addView(buildProviderMenu(endpoint.slug, endpoint.providerName))
        val cellStyle = cellStyle(endpoint.slug)

        val values = listOf(
            endpoint.providerName,
            endpoint.quantization ?: UNKNOWN,
            "${formatPricePerM(endpoint.promptPrice)}/${formatPricePerM(endpoint.completionPrice)}",
            formatPricePerM(endpoint.cacheReadPrice),
            endpoint.latency?.let { String.format("%.2fs", it) } ?: UNKNOWN,
            endpoint.uptime?.let { String.format("%.1f", it) } ?: UNKNOWN,
            mark(endpoint.supportsTools),
            mark(endpoint.zdr),
            mark(endpoint.supportsCaching)
        )
        for ((index, value) in values.withIndex()) {
            val cell = TextView(this, null, 0, cellStyle)
            cell.text = value
            cell.layoutParams = LinearLayout.LayoutParams(
                dp(CHART_COLUMNS[index].second), LinearLayout.LayoutParams.WRAP_CONTENT
            )
            row.addView(cell)
        }

        if (!exclusionsOnly) row.addView(buildIgnoreControl(endpoint.slug, endpoint.providerName))
        return row
    }

    /**
     * Row for a saved provider that a successfully fetched list no longer
     * contains: name, an "Unavailable" label spanning the data columns, and
     * live selection/ignore controls so the reference can still be changed or
     * removed. Never rendered while availability is unknown.
     */
    private fun buildUnavailableRow(slug: String): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(16) }
        }
        if (hasLeadColumn()) row.addView(buildLeadControl(slug, available = false))
        val name = displayNames[slug] ?: slug
        if (showProviderMenu) row.addView(buildProviderMenu(slug, name))

        val nameCell = TextView(this, null, 0, cellStyle(slug))
        nameCell.text = name
        nameCell.layoutParams = LinearLayout.LayoutParams(
            dp(CHART_COLUMNS.first().second), LinearLayout.LayoutParams.WRAP_CONTENT
        )
        row.addView(nameCell)

        // One label across the data columns instead of a row of "?" cells.
        val wideCell = TextView(this, null, 0, cellStyle(slug))
        wideCell.text = getString(R.string.provider_unavailable)
        wideCell.layoutParams = LinearLayout.LayoutParams(
            dp(CHART_COLUMNS.subList(1, CHART_COLUMNS.size - 1).sumOf { it.second }),
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        row.addView(wideCell)

        if (!exclusionsOnly) row.addView(buildIgnoreControl(slug, name))
        return row
    }

    /** ZDR for display: the fetched ZDR list is authoritative once loaded
     *  (listed → yes, absent → no); until then whatever the endpoint record
     *  itself carried (usually unknown → "?"). */
    private fun effectiveZdr(endpoint: ProviderEndpointInfo): Boolean? {
        val matches = zdrMatches ?: return endpoint.zdr
        return endpoint.slug.lowercase() in matches ||
            endpoint.providerName.lowercase() in matches
    }

    private fun hasLeadColumn(): Boolean =
        exclusionsOnly || selectedRoutingType != FavoriteModelObject.ROUTING_AUTOMATIC

    /** A favorite provider's whole line uses the favorite cell style. */
    private fun cellStyle(slug: String): Int =
        if (isFavoriteProvider(slug)) R.style.Widget_App_Chart_Cell_Favorite else R.style.Widget_App_Chart_Cell

    private fun isFavoriteProvider(slug: String): Boolean =
        favoriteProviders.any { it.equals(slug, ignoreCase = true) }

    private fun menuSpacerCell(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.provider_chart_menu_width), 1
        )
    }

    /** The provider's ⋮ menu, just left of its name: Make Favorite, or
     *  Unfavorite once it is one. Applies immediately, on the model's favorite
     *  or, when it is not one, on its Recent entry. */
    private fun buildProviderMenu(slug: String, providerName: String): View {
        val button = ImageButton(this, null, 0, R.style.Widget_App_Chart_RowMenu)
        button.layoutParams = LinearLayout.LayoutParams(
            resources.getDimensionPixelSize(R.dimen.provider_chart_menu_width),
            resources.getDimensionPixelSize(R.dimen.provider_chart_menu_height)
        )
        button.contentDescription = getString(R.string.provider_actions_desc, providerName)
        button.setOnClickListener { anchor ->
            val favorite = isFavoriteProvider(slug)
            CompactActionPopup(this, anchor)
                .add(
                    1, 0,
                    getString(if (favorite) R.string.provider_unfavorite else R.string.provider_make_favorite)
                )
                .onAction {
                    val updated = if (favorite) favoriteProviders.filterNot { it.equals(slug, ignoreCase = true) }
                        else favoriteProviders + slug
                    // Dropdowns show the provider by name, also when offline.
                    RecentOnlyProvidersStore.get(this).rememberName(slug, providerName)
                    val editingMove = sourceFavoriteEndpoint?.let { it != endpointId } == true
                    val deferPersistence = cleanupEdit || editingMove || !persistDirectly
                    val changed = if (deferPersistence) {
                        favoriteProviders = updated
                        true
                    } else if (scope.isDedicated) {
                        DedicatedModelRouting.of(scope).setFavoriteProviders(this, endpointId, selectedModel, updated)
                    } else {
                        ChatModelRouting.setFavoriteProviders(this, endpointId, selectedModel, updated)
                    }
                    if (changed) {
                        if (!deferPersistence) favoriteProviders = favoriteProvidersFor(selectedModel)
                        renderChart()
                    }
                    true
                }
                .show()
        }
        return button
    }

    private fun spacerCell(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(LEAD_CONTROL_WIDTH_DP), 1)
    }

    /** Only mode: radio (single choice). Preferred mode: checkbox that appends
     *  to / removes from the ordered list. */
    private fun buildLeadControl(slug: String, available: Boolean = true): View {
        val params = LinearLayout.LayoutParams(dp(LEAD_CONTROL_WIDTH_DP), LinearLayout.LayoutParams.WRAP_CONTENT)
        if (exclusionsOnly) return MaterialCheckBox(this).apply {
            layoutParams = params
            contentDescription = getString(R.string.provider_ignore_desc, slug)
            isChecked = slug in ignored
            setOnClickListener {
                if (isChecked) ignored.add(slug) else ignored.remove(slug)
                renderChart()
            }
        }
        return if (selectedRoutingType == FavoriteModelObject.ROUTING_ONLY) {
            MaterialRadioButton(this).apply {
                layoutParams = params
                isChecked = slug == selectedProvider
                isEnabled = available
                setOnClickListener {
                    selectedProvider = slug
                    renderChart()
                }
            }
        } else {
            MaterialCheckBox(this).apply {
                layoutParams = params
                isChecked = slug in orderList
                // An unavailable saved item may still be removed, but cannot
                // be newly selected from a stale row.
                isEnabled = available || isChecked
                setOnClickListener {
                    if (slug in orderList) orderList.remove(slug) else orderList.add(slug)
                    updateOrderBox()
                    renderChart()
                }
            }
        }
    }

    /** The Ignore square: gray outline + gray X unmarked; error-red fill +
     *  onError (white) X when the provider is ignored. Toggles on tap. On an
     *  Unavailable row, un-ignoring drops the row once nothing references it. */
    private fun buildIgnoreControl(slug: String, providerName: String): View {
        val container = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                dp(CHART_COLUMNS.last().second), LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val square = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.START or Gravity.CENTER_VERTICAL)
            contentDescription = getString(R.string.provider_ignore_desc, providerName)
        }
        val x = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(dp(16), dp(16), Gravity.CENTER)
            setImageDrawable(ContextCompat.getDrawable(this@ChooseProviderActivity, R.drawable.ic_ignore_x))
        }
        square.addView(x)
        container.addView(square)

        fun style() {
            val isIgnored = slug in ignored
            square.background = ContextCompat.getDrawable(
                this,
                if (isIgnored) R.drawable.bg_ignore_square_on else R.drawable.bg_ignore_square_off
            )
            x.imageTintList = ColorStateList.valueOf(
                resolveAttrColor(
                    if (isIgnored) com.google.android.material.R.attr.colorOnError
                    else R.attr.appSubtleTextColor
                )
            )
        }
        style()

        square.setOnClickListener {
            val wasUnavailableRef = isUnavailable(slug)
            if (slug in ignored) ignored.remove(slug) else ignored.add(slug)
            style()
            // Ignore changes alter which Unavailable rows/warning exist.
            if (wasUnavailableRef || isUnavailable(slug)) renderChart()
        }
        return container
    }

    private fun mark(state: Boolean?): String = when (state) {
        true -> "X"
        false -> ""
        null -> UNKNOWN
    }

    /** Per-token API price → per-million display, trimmed; null → "?". */
    private fun formatPricePerM(perToken: Double?): String {
        perToken ?: return UNKNOWN
        val perM = perToken * 1_000_000
        return when {
            perM >= 100 -> String.format("%.0f", perM)
            perM >= 10 -> String.format("%.1f", perM).trimEnd('0').trimEnd('.')
            else -> String.format("%.2f", perM).trimEnd('0').trimEnd('.')
        }
    }

    /* ------------------------------ filters ------------------------------ */

    @Suppress("DEPRECATION")
    private fun openFilterPanel() {
        val quants = providerEndpoints
            ?.mapNotNull { it.quantization }
            ?.distinct()
            ?.sorted()
            ?: emptyList()
        val intent = Intent(this, ProviderFilterPanelActivity::class.java)
            .putExtra(ProviderFilterPanelActivity.EXTRA_QUANTIZATIONS, quants.toTypedArray())
        startActivity(intent)
        // Pair with the panel's slide-out on close so the transition matches.
        if (!usesSettingsPageMotion) overridePendingTransition(R.anim.slide_in_right, R.anim.anim_hold)
    }

    /* ------------------------------ save / cancel ------------------------------ */

    /**
     * Save validation (owner plan, Aug 2 2026):
     * - Only mode requires one currently AVAILABLE provider — no selection or
     *   an unavailable selection blocks Save. Only is never silently treated
     *   as Automatic. Save-time validation is NOT sufficient on its own:
     *   request wiring must independently route every outgoing request's
     *   provider preferences through ProviderRoutingEnforcer.decide with the
     *   freshest authoritative discovery data, so stale saved data cannot
     *   bypass these rules.
     * - Preferred mode with every listed provider unavailable blocks Save when
     *   Allow Other Providers if Preferred Fail is off (no permitted provider);
     *   with fallbacks on, saving proceeds and automatic fallback applies.
     * A confirmed missing favorite default is replaced on Save, rather than
     * making the newly selected provider a chat-specific trial. Other routing
     * choices continue through their existing save rules.
     */
    private fun saveAndFinish() {
        if (exclusionsOnly) {
            val active = when (selectedRoutingType) {
                FavoriteModelObject.ROUTING_ONLY -> favoriteProviders + selectedProvider
                FavoriteModelObject.ROUTING_PREFERRED -> orderList
                else -> emptyList()
            }
            if (active.any { candidate -> org.teslasoft.assistant.providers.ProviderRoutingEnforcer.excluded(candidate, ignored.toList()) }) {
                showNoticeDialog(getString(R.string.model_profile_exclusion_conflict))
                return
            }
            setResult(RESULT_OK, Intent().putExtra(EXTRA_EXCLUSIONS_ONLY, true)
                .putExtra(EXTRA_MODEL, selectedModel).putExtra(EXTRA_ENDPOINT_ID, endpointId)
                .putStringArrayListExtra(EXTRA_IGNORED_PROVIDERS, ArrayList(ignored)))
            finish()
            return
        }
        if (cleanupEdit) {
            finishCleanupEdit()
            return
        }
        if (supportsRouting && selectedRoutingType == FavoriteModelObject.ROUTING_ONLY &&
            (selectedProvider.isBlank() || availableSlugs == null || isUnavailable(selectedProvider))
        ) {
            btnSave?.let { SaveIconFlash.flashError(it) }
            showNoticeDialog(getString(R.string.provider_only_mode_error))
            return
        }

        val activeProviders = when (selectedRoutingType) {
            FavoriteModelObject.ROUTING_ONLY -> listOf(selectedProvider) + favoriteProviders
            FavoriteModelObject.ROUTING_PREFERRED -> orderList
            else -> emptyList()
        }
        if (supportsRouting && activeProviders.any { candidate -> org.teslasoft.assistant.providers.ProviderRoutingEnforcer.excluded(candidate, ignored.toList()) }) {
            showNoticeDialog(getString(R.string.model_profile_exclusion_conflict))
            return
        }

        // Preferred with fallbacks off and no permitted provider: an empty
        // order (nothing selected at all) OR a list whose every provider is
        // confirmed unavailable. Both leave nothing to route and no fallback,
        // so Save is blocked — never silently downgraded to Automatic.
        if (supportsRouting && selectedRoutingType == FavoriteModelObject.ROUTING_PREFERRED &&
            (orderList.isEmpty() || !allowOtherProviders) &&
            (orderList.isEmpty() ||
                (availableSlugs != null && orderList.all { isUnavailable(it) }))
        ) {
            // Distinct from the Only-mode message: names the exact problem and
            // includes enabling fallbacks as a valid fix (owner wording).
            btnSave?.let { SaveIconFlash.flashError(it) }
            MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                .setTitle(R.string.provider_no_preferred_title)
                .setMessage(R.string.provider_no_preferred_message)
                .setPositiveButton(R.string.okay) { _, _ -> }
                .show()
            return
        }

        // Keep chosen provider display names for dropdowns and profile rows offline.
        if (supportsRouting) {
            val store = RecentOnlyProvidersStore.get(this)
            if (selectedRoutingType == FavoriteModelObject.ROUTING_ONLY && selectedProvider.isNotBlank()) {
                store.rememberName(selectedProvider, displayNames[selectedProvider])
            }
            orderList.forEach { slug -> store.rememberName(slug, displayNames[slug]) }
        }

        // Saving never makes a model a favorite. A missing default is repaired
        // first. Otherwise a provider outside its favorite providers is a
        // trial; that, and any choice for a model that is not a favorite, stays
        // with the chat and the model's Recent entry. When not opened from the
        // routing gear the choices are handed back to the caller instead.
        if ((persistDirectly || savingOtherProfile) && !addToProfile) {
            if (selectedModel.isNotBlank()) {
                val routing = if (supportsRouting) {
                    providerDraft()
                } else {
                    FavoriteModelObject(selectedModel, endpointId).apply {
                        if (supportsServiceTier) serviceTier = selectedServiceTier.serialized
                    }
                }
                if (scope == ModelPickerScope.CHAT && supportsRouting &&
                    selectedRoutingType != FavoriteModelObject.ROUTING_AUTOMATIC
                ) {
                    val existingFav = favoriteModelsPreferences?.getFavorite(selectedModel, endpointId)
                    routing.autoSwitchProvider = existingFav?.autoSwitchProvider ?: allowOtherProviders
                    routing.allowFallbacks = routing.autoSwitchProvider == true
                }
                val currentEndpoint = ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, endpointId)
                val discoveryStillCurrent = currentEndpoint.host.trimEnd('/') == host.trimEnd('/') &&
                    currentEndpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH } == discoveryPath
                val moveFrom = sourceFavoriteEndpoint?.takeIf { it != endpointId }
                if (!discoveryStillCurrent || currentEndpoint.host.isBlank() ||
                    currentEndpoint.isOpenRouterRouting() != supportsRouting) {
                    Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                    return
                }
                val recovery = org.teslasoft.assistant.preferences.FavoriteProviderRecovery.save(
                    this, scope, chatPreferences, routing, availableSlugs.takeIf { discoveryStillCurrent }, moveFrom
                )
                if (recovery == org.teslasoft.assistant.preferences.FavoriteProviderRecovery.Result.FAILED) {
                    Toast.makeText(this, R.string.label_sorry_action_failed, Toast.LENGTH_LONG).show()
                    return
                }
                if (recovery == org.teslasoft.assistant.preferences.FavoriteProviderRecovery.Result.NOT_NEEDED) {
                    if (scope.isDedicated) DedicatedModelRouting.of(scope).save(this, routing)
                    else ChatModelRouting.save(this, chatPreferences, routing)
                }
                if (moveFrom != null) sourceFavoriteEndpoint = endpointId
                persistSelectedRouteToolCapability(selectedRouteToolCapability())
            }
            btnSave?.let { SaveIconFlash.flash(it) }
            if (returnOnBackAfterSave) {
                savedPickerEndpoint = endpointId
                savedPickerModel = selectedModel.takeIf { it.isNotBlank() }
                return
            }
            setResult(
                RESULT_OK,
                Intent()
                    .putExtra(EXTRA_MODEL, selectedModel)
                    .putExtra(EXTRA_ENDPOINT_ID, endpointId)
                    .putExtra(EXTRA_SERVICE_TIER, selectedServiceTier.serialized)
            )
            finish()
            return
        }

        val data = Intent()
        if (!supportsRouting) {
            selectedRoutingType = FavoriteModelObject.ROUTING_AUTOMATIC
            selectedProvider = ""
            allowOtherProviders = true
            orderList.clear()
            ignored.clear()
        }
        val addedProviders = ArrayList<String>().apply {
            when (selectedRoutingType) {
                FavoriteModelObject.ROUTING_ONLY -> if (selectedProvider.isNotBlank()) add(selectedProvider)
                FavoriteModelObject.ROUTING_PREFERRED -> addAll(orderList.filter { it.isNotBlank() })
            }
        }
        data.putExtra(EXTRA_ENDPOINT_ID, endpointId)
        data.putExtra(EXTRA_MODEL, selectedModel)
        data.putExtra(EXTRA_ADD_TO_PROFILE, addToProfile)
        data.putExtra(EXTRA_ROUTING_TYPE, selectedRoutingType)
        data.putExtra(EXTRA_SELECTED_PROVIDER, selectedProvider)
        data.putExtra(EXTRA_ALLOW_FALLBACKS, allowOtherProviders)
        data.putStringArrayListExtra(EXTRA_PROVIDER_ORDER, ArrayList(orderList))
        data.putStringArrayListExtra(EXTRA_IGNORED_PROVIDERS, ArrayList(ignored))
        data.putStringArrayListExtra(EXTRA_ADDED_PROVIDERS, addedProviders)
        data.putStringArrayListExtra(EXTRA_FAVORITE_PROVIDERS, ArrayList(favoriteProviders))
        val capability = selectedRouteToolCapability()
        if (intent.getBooleanExtra(EXTRA_CHAT_ROUTE, false)) {
            // Only remember discovery for this route. The chat owns the routing choice.
            persistSelectedRouteToolCapability(capability)
        }
        data.putExtra(EXTRA_ROUTE_TOOL_CAPABILITY, capability.key)
        data.putExtra(EXTRA_SERVICE_TIER, if (supportsServiceTier) selectedServiceTier.serialized else FavoriteModelObject.SERVICE_TIER_STANDARD)
        setResult(RESULT_OK, data)
        btnSave?.let { SaveIconFlash.flash(it) }
        finish()
    }

    private fun providerDraft() = FavoriteModelObject(selectedModel, endpointId).apply {
        routingType = selectedRoutingType
        selectedProvider = this@ChooseProviderActivity.selectedProvider
        allowFallbacks = allowOtherProviders
        providerOrder = ArrayList(orderList)
        ignoredProviders = ArrayList(ignored)
        favoriteProviders = this@ChooseProviderActivity.favoriteProviders.toList()
        serviceTier = selectedServiceTier.serialized
    }

    private fun finishCleanupEdit() {
        val endpoint = ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpoint(this, endpointId)
        if ((supportsRouting && availableSlugs == null) || endpoint.host.isBlank() ||
            endpoint.isOpenRouterRouting() != supportsRouting || endpoint.host.trimEnd('/') != host.trimEnd('/') ||
            endpoint.providerDiscoveryPath.ifBlank { ApiEndpointObject.DEFAULT_PROVIDER_DISCOVERY_PATH } != discoveryPath) {
            Toast.makeText(this, R.string.model_cleanup_check_failed, Toast.LENGTH_LONG).show()
            return
        }
        setResult(RESULT_OK, Intent()
            .putExtra(EXTRA_SCOPE, scope.name)
            .putExtra(EXTRA_HOST, host)
            .putExtra(EXTRA_DISCOVERY_PATH, discoveryPath)
            .putExtra(EXTRA_CLEANUP_ORIGINAL, intent.getStringExtra(EXTRA_CLEANUP_ORIGINAL))
            .putExtra(EXTRA_DIRECT_PROFILE, !supportsRouting)
            .putExtra(EXTRA_CLEANUP_UPDATED, Gson().toJson(
                if (supportsRouting) providerDraft() else FavoriteModelObject(selectedModel, endpointId)))
            .putStringArrayListExtra(EXTRA_CLEANUP_AVAILABLE, ArrayList(availableSlugs.orEmpty())))
        finish()
    }

    /**
     * The chart's Tools column is endpoint-specific. For an exact Only route,
     * carry that fresh fact into chat capability storage immediately so an
     * ordinary message is not rejected merely because create_image was added.
     * Automatic/Preferred remain runtime-learned because more than one
     * endpoint can serve the request.
     */
    private fun selectedRouteToolCapability(): ToolCapability {
        if (selectedRoutingType != FavoriteModelObject.ROUTING_ONLY) {
            return ToolCapability.UNKNOWN
        }
        return when (providerEndpoints
            ?.firstOrNull { it.slug.equals(selectedProvider, ignoreCase = true) }
            ?.supportsTools
        ) {
            true -> ToolCapability.SUPPORTED
            false -> ToolCapability.UNSUPPORTED
            null -> ToolCapability.UNKNOWN
        }
    }

    private fun persistSelectedRouteToolCapability(capability: ToolCapability) {
        if (capability == ToolCapability.UNKNOWN || endpointId.isBlank() || selectedModel.isBlank()) return
        try {
            val endpointPreferences = ApiEndpointPreferences.getApiEndpointPreferences(this)
            val endpoint = endpointPreferences.getApiEndpoint(this, endpointId)
            val scopeKey = ToolCapabilityScope.key(
                selectedModel,
                openRouterRouting = true,
                routingType = selectedRoutingType,
                selectedProvider = selectedProvider,
                allowFallbacks = allowOtherProviders,
                providerOrder = orderList,
                ignoredProviders = ignored.toList()
            )
            endpoint.toolCapabilityByModel = ToolCapabilityStore.set(
                endpoint.toolCapabilityByModel, scopeKey, capability
            )
            endpointPreferences.setApiEndpoint(this, endpoint)
        } catch (_: Exception) { /* capability seeding must never block Save */ }
    }

    private fun finishFromBack() {
        val saved = savedPickerModel
        if (saved == null) setResult(RESULT_CANCELED)
        else setResult(RESULT_OK, Intent().putExtra(EXTRA_MODEL, saved).putExtra(EXTRA_ENDPOINT_ID, savedPickerEndpoint))
        finish()
    }

    private fun showNoticeDialog(message: String) {
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(message)
            .setPositiveButton(R.string.okay) { _, _ -> }
            .show()
    }

    /* ------------------------------ helpers ------------------------------ */

    private fun resolveAttrColor(attr: Int): Int {
        val value = TypedValue()
        theme.resolveAttribute(attr, value, true)
        return if (value.resourceId != 0) {
            ResourcesCompat.getColor(resources, value.resourceId, theme)
        } else {
            value.data
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                0,
                0
            )
            val scroll = findViewById<ScrollView>(R.id.scroll)
            scroll?.setPadding(
                0,
                0,
                0,
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + pxToDp(24)
            )
        } catch (_: Exception) { /* unused */ }
    }

    private fun pxToDp(px: Int): Int {
        val density = resources.displayMetrics.density
        return (px * density).toInt()
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            else -> false
        }
    }
}
