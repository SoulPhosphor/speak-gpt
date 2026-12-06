package org.teslasoft.assistant.ui.activities

import android.graphics.Color
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.Space
import android.widget.TextView
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.tts.*
import org.teslasoft.assistant.tts.api.*
import org.teslasoft.assistant.tts.voices.SavedApiVoiceProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.loadingindicator.LoadingIndicator
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.tts.voices.GoogleSpeechVoiceProvider
import org.teslasoft.assistant.tts.voices.VoiceBrowserController
import org.teslasoft.assistant.tts.voices.VoiceFacet
import org.teslasoft.assistant.tts.voices.VoiceFilterDefinition
import org.teslasoft.assistant.tts.voices.VoiceLoadState
import org.teslasoft.assistant.tts.voices.VoiceLocation
import org.teslasoft.assistant.tts.voices.BrowserVoice
import org.teslasoft.assistant.tts.voices.LastKnownGoodVoiceRegistry
import org.teslasoft.assistant.tts.voices.LastKnownGoodVoiceSelection
import org.teslasoft.assistant.tts.voices.ManualVoiceDialogs
import org.teslasoft.assistant.tts.voices.ManualVoiceStorageErrors
import org.teslasoft.assistant.tts.voices.VoiceIdentityRegistry
import org.teslasoft.assistant.tts.voices.VoiceFilterStatePersistence
import org.teslasoft.assistant.tts.voices.VoicePreviewText
import org.teslasoft.assistant.tts.voices.VoiceSelectionExitPolicy
import org.teslasoft.assistant.ui.adapters.VoiceListAdapter
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.util.WindowInsetsUtil
import java.util.EnumSet

class VoiceBrowserActivity : SettingsPageActivity() {
    companion object {
        const val EXTRA_CHAT_ID = "chatId"
        const val EXTRA_SUPPRESS_INITIAL_PERMANENT_NOTICE = "suppressInitialPermanentTtsNotice"
    }

    private lateinit var preferences: Preferences
    private lateinit var controller: VoiceBrowserController
    private lateinit var adapter: VoiceListAdapter
    private lateinit var providerDropdown: TextView
    private lateinit var locationSegments: MaterialButtonToggleGroup
    private lateinit var filterGrid: LinearLayout
    private lateinit var voicesList: RecyclerView
    private lateinit var voiceCount: TextView
    private lateinit var stateView: LinearLayout
    private lateinit var loading: LoadingIndicator
    private lateinit var stateMessage: TextView
    private lateinit var resetFilters: MaterialButton
    private lateinit var previewText: TextInputEditText
    private lateinit var manualEntry: LinearLayout
    private lateinit var manualVoiceId: TextInputEditText
    private lateinit var manualVoices: ManualTtsVoicesPreferences
    private lateinit var identityRegistry: VoiceIdentityRegistry
    private lateinit var lastKnownGoodVoiceRegistry: LastKnownGoodVoiceRegistry
    private lateinit var selections: TtsSelectionService
    private val refreshGate = TtsRequestGate()
    private val recoveryGate = TtsRequestGate()
    private var notice: androidx.appcompat.app.AlertDialog? = null
    private var shownLoadFailure: Throwable? = null
    private var shownSavedVoicesFailure: Throwable? = null
    private var activating = false
    private var suppressInitialPermanentNotice = false
    /** A model chosen in the voice model picker, browsed once the saved sources are reread. */
    private var pendingBrowse: String? = null
    private val voiceModelPicker = registerForActivityResult(VoiceModelPickerContract()) { sourceId ->
        if (sourceId != null) pendingBrowse = sourceId
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        if (Build.VERSION.SDK_INT >= 30) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
            )
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_voice_browser)
        suppressInitialPermanentNotice =
            intent.getBooleanExtra(EXTRA_SUPPRESS_INITIAL_PERMANENT_NOTICE, false)

        val chatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()
        preferences = Preferences.getPreferences(this, chatId)
        selections = TtsSelectionService(this, preferences)
        identityRegistry = VoiceIdentityRegistry(this)
        lastKnownGoodVoiceRegistry = LastKnownGoodVoiceRegistry(this)
        providerDropdown = findViewById(R.id.provider_dropdown)
        locationSegments = findViewById(R.id.location_segments)
        filterGrid = findViewById(R.id.filter_grid)
        voicesList = findViewById(R.id.voices_list)
        voiceCount = findViewById(R.id.voice_count)
        stateView = findViewById(R.id.voice_state)
        loading = findViewById(R.id.voice_loading)
        stateMessage = findViewById(R.id.voice_state_message)
        resetFilters = findViewById(R.id.reset_filters)
        previewText = findViewById(R.id.voice_preview_text)
        manualEntry = findViewById(R.id.manual_voice_entry)
        manualVoiceId = findViewById(R.id.manual_voice_id)
        manualVoices = ManualTtsVoicesPreferences.getPreferences(this)
        findViewById<MaterialButton>(R.id.manual_voice_add).setOnClickListener { addManualVoice() }
        // The preview text is a scratch field, not a saved setting: start each
        // visit from the default sample and never persist edits, so leaving the
        // screen discards whatever was typed.
        previewText.setText(VoicePreviewText.DEFAULT)
        findViewById<ImageButton>(R.id.btn_back).setOnClickListener { attemptChevronExit() }

        controller = VoiceBrowserController(
            providers = listOf(
                GoogleSpeechVoiceProvider(this, preferences)
            ),
            activeProviderId = preferences.getSelectedTtsVoice()?.sourceId ?: "google",
            decorateVoice = identityRegistry::apply,
            initialFilterState = { providerId ->
                VoiceFilterStatePersistence.decode(preferences.getVoiceBrowserFilters(providerId))
            }
        )
        adapter = VoiceListAdapter(
            onSelect = ::activateVoice,
            onLongPress = ::showVoiceIdentityDialog,
            onPreview = ::previewVoice,
            onStopPreview = {
                adapter.setPreviewing(null, null)
                controller.stopPreview()
            },
            onDownload = { voice -> controller.download(voice, ::showActionError, ::renderOnMainThread) },
            onRemove = ::confirmRemoveManualVoice
        )
        voicesList.layoutManager = LinearLayoutManager(this)
        voicesList.adapter = adapter

        providerDropdown.setOnClickListener { showProviderDropdown() }
        findViewById<ImageButton>(R.id.btn_voice_models).setOnClickListener {
            voiceModelPicker.launch(controller.browsedProviderId.takeIf { it != "google" })
        }
        locationSegments.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            controller.filterState.location = when (checkedId) {
                R.id.location_device -> VoiceLocation.ON_DEVICE
                R.id.location_network -> VoiceLocation.NETWORK
                else -> VoiceLocation.ALL
            }
            persistFilters()
            renderListAndState()
        }
        resetFilters.setOnClickListener {
            controller.filterState.location = VoiceLocation.ALL
            controller.filterState.selectedFacetValues.clear()
            persistFilters()
            render()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        WindowInsetsUtil.adjustPaddings(
            this, R.id.action_bar,
            EnumSet.of(WindowInsetsUtil.Companion.Flags.STATUS_BAR, WindowInsetsUtil.Companion.Flags.IGNORE_PADDINGS)
        )
        WindowInsetsUtil.adjustPaddings(
            this, R.id.voice_browser_content,
            EnumSet.of(WindowInsetsUtil.Companion.Flags.NAVIGATION_BAR)
        )
    }

    override fun onResume() {
        super.onResume()
        // A preview left mid-load when the screen went away must not stay stuck
        // green (and blocking new taps) on return.
        adapter.setLoading(null, null)
        refreshSources()
    }

    // While a preview is loading, its row shows a green Preview and further taps
    // are dropped so a rapid double-tap can't fire a second synthesis request.
    // The loading mark clears when playback starts, on any failure, or on resume.
    private fun previewVoice(voice: BrowserVoice) {
        if (adapter.isLoading()) return
        adapter.setPreviewing(null, null)
        adapter.setLoading(voice.providerId, voice.providerVoiceId)
        controller.preview(
            voice,
            previewText.text?.toString()?.takeIf(String::isNotBlank) ?: VoicePreviewText.DEFAULT,
            onFailure = { message ->
                adapter.setLoading(null, null)
                adapter.setPreviewing(null, null)
                showActionError(message)
            },
            onChanged = ::renderOnMainThread,
            onPlaybackChanged = { playingVoiceId ->
                if (!isFinishing && !isDestroyed) {
                    adapter.setLoading(null, null)
                    adapter.setPreviewing(voice.providerId, playingVoiceId)
                }
            }
        )
    }

    override fun onPause() {
        refreshGate.cancel()
        recoveryGate.cancel()
        controller.suspendLoads()
        notice?.dismiss()
        super.onPause()
    }

    override fun onDestroy() {
        controller.shutdown()
        super.onDestroy()
    }

    private fun refreshSources() {
        val token = refreshGate.begin()
        lifecycleScope.launch {
            try {
                val (rows, endpoints) = withContext(Dispatchers.IO) {
                    val rows = SavedTtsSourcesPreferences.getPreferences(this@VoiceBrowserActivity).load()
                        .getOrElse { throw TtsException(TtsFailure(TtsOperation.VOICES, TtsTarget(""), "", TtsFailureKind.STORAGE)) }
                    rows to ApiEndpointPreferences.getApiEndpointPreferences(this@VoiceBrowserActivity)
                        .getApiEndpointsList(this@VoiceBrowserActivity)
                }
                token.deliver {
                    val google = controller.availableProviders.first { it.id == "google" }
                    // A model chosen in the voice model picker without being made a favorite
                    // is listed while it is chosen, browsed or holds the selected voice.
                    val chosen = TtsVoiceModelPickerRows.chosenSources(rows, listOf(pendingBrowse,
                        controller.browsedProviderId, preferences.getSelectedTtsVoice()?.sourceId))
                    val apis = (rows + chosen).map { row -> SavedApiVoiceProvider(this@VoiceBrowserActivity, row,
                        endpoints.firstOrNull { it.id == row.endpointId }?.label ?: row.endpointId,
                        preferences, usageChatId = intent.getStringExtra(EXTRA_CHAT_ID).orEmpty()) { failure, retry ->
                            if (controller.browsedProviderId == row.sourceId) showTtsFailure(failure, retry)
                        } }
                    shownLoadFailure = null
                    controller.replaceProviders(listOf(google) + apis, ::renderOnMainThread)
                    val current = preferences.getSelectedTtsVoice()?.sourceId
                    if (firstSourceRefresh && current != null && apis.any { it.id == current }) {
                        firstSourceRefresh = false
                        controller.browse(current, ::renderOnMainThread)
                    }
                    firstSourceRefresh = false
                    pendingBrowse?.let { chosen ->
                        pendingBrowse = null
                        if (apis.any { it.id == chosen } && controller.browsedProviderId != chosen) {
                            notice?.dismiss()
                            shownLoadFailure = null
                            adapter.setPreviewing(null, null)
                            controller.browse(chosen, ::renderOnMainThread)
                        }
                    }
                    apis.forEach { it.loadLabel(::renderOnMainThread) }
                }
                val recovery = selections.reconcile(token)
                token.deliver {
                    val failure = recovery.exceptionOrNull()?.let { (it as? TtsException)?.failure }
                    val suppress = suppressInitialPermanentNotice &&
                        failure?.kind == TtsFailureKind.PERMANENT_UNAVAILABLE
                    suppressInitialPermanentNotice = false
                    if (!suppress) failure?.let(::showTtsFailure)
                    render()
                }
            } catch (_: java.util.concurrent.CancellationException) {
            } catch (error: Exception) {
                token.deliver { showTtsFailure((error as? TtsException)?.failure
                    ?: TtsFailure(TtsOperation.VOICES, TtsTarget(""), "", TtsFailureKind.ENDPOINT_LIST_FAILED), ::refreshSources) }
            }
        }
    }
    private var firstSourceRefresh = true

    private fun activateVoice(voice: BrowserVoice) {
        if (activating) return
        activating = true
        controller.stopPreview()
        notice?.dismiss()
        val next = TtsVoiceSelection(if (voice.providerId == "google") TtsVoiceKind.DEVICE else TtsVoiceKind.API,
            voice.providerId, voice.providerVoiceId, voice.providerModelId)
        lifecycleScope.launch {
            try {
                selections.activate(next).fold(onSuccess = {
                    if (voice.providerId == "google" && !VoiceSelectionExitPolicy.requiresUnavailableVoiceWarning(voice) && voice.canPreview)
                        rememberLastKnownGood(voice)
                    render()
                }, onFailure = { error ->
                    showTtsFailure((error as? TtsException)?.failure ?: TtsFailure(TtsOperation.SPEECH,
                        TtsTarget("", sourceId = next.sourceId, voiceId = next.voiceId), "", TtsFailureKind.SAVE_FAILED)) {
                        if (controller.browsedProviderId == voice.providerId) activateVoice(voice)
                    }
                })
            } finally { activating = false }
        }
    }

    private fun showTtsFailure(failure: TtsFailure, retry: () -> Unit = {}) {
        // An API preview failure surfaces here rather than through the preview
        // callback, so clear any loading mark it left behind.
        adapter.setLoading(null, null)
        if (isFinishing || isDestroyed || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (failure.kind in setOf(TtsFailureKind.VOICE_DELETED, TtsFailureKind.SOURCE_MISSING, TtsFailureKind.PROFILE_MISSING) &&
            preferences.getSelectedTtsVoice()?.let { it.sourceId == failure.target.sourceId && it.voiceId == failure.target.voiceId } == true) {
            controller.stopPreview()
            val token = recoveryGate.begin()
            lifecycleScope.launch {
                val result = selections.reconcile(token, failure)
                token.deliver {
                    result.exceptionOrNull()?.let { showTtsFailure((it as TtsException).failure) }
                    render()
                }
            }
            return
        }
        val browsed = controller.browsedProviderId
        notice?.dismiss()
        notice = TtsVoiceDialogs.show(this, preferences.ttsPreferenceScope(),
            if (failure.kind == TtsFailureKind.VOICE_DELETED) failure.copy(kind = TtsFailureKind.VOICE_UNSUPPORTED) else failure) {
            if (browsed == controller.browsedProviderId) retry()
        }
    }

    private fun showProviderDropdown() {
        val providers = controller.availableProviders
        AppDropdown.show(
            providerDropdown,
            providers.map { it.displayName },
            providers.indexOfFirst { it.id == controller.browsedProviderId }
        ) { index ->
            notice?.dismiss()
            shownLoadFailure = null
            adapter.setPreviewing(null, null)
            controller.browse(providers[index].id, ::renderOnMainThread)
        }
    }

    private fun renderOnMainThread() {
        if (isFinishing || isDestroyed) return
        runOnUiThread { if (!isFinishing && !isDestroyed) render() }
    }

    private fun render() {
        providerDropdown.text = controller.provider.displayName
        // With only one provider there is nothing to pick, so drop the dropdown
        // chevron — it otherwise implies a choice that isn't there.
        providerDropdown.setCompoundDrawablesRelativeWithIntrinsicBounds(
            0, 0, if (controller.availableProviders.size > 1) R.drawable.ic_chevron_down else 0, 0
        )
        // API sources carry the "api-tts:" id prefix; the on-device provider is "google".
        findViewById<TextView>(R.id.provider_api_charges_notice).visibility =
            if (controller.browsedProviderId.startsWith("api-tts:")) View.VISIBLE else View.GONE
        locationSegments.visibility = if (controller.provider.exposesLocationFilter) View.VISIBLE else View.GONE
        if (controller.provider.exposesLocationFilter) {
            val checked = when (controller.filterState.location) {
                VoiceLocation.ALL -> R.id.location_all
                VoiceLocation.ON_DEVICE -> R.id.location_device
                VoiceLocation.NETWORK -> R.id.location_network
            }
            if (locationSegments.checkedButtonId != checked) locationSegments.check(checked)
        }
        renderFilters(controller.filterDefinitions())
        renderListAndState()
    }

    private fun renderFilters(definitions: List<VoiceFilterDefinition>) {
        filterGrid.removeAllViews()
        // Each filter cell already carries an 8dp top margin; the first row also
        // sits 8dp below the location selector via filter_grid's own top margin,
        // so that gap reads as 16dp. Give every row after the first a matching
        // extra 8dp so the second row's labels aren't cramped under the first.
        val extraRowGap = (8 * resources.displayMetrics.density).toInt()
        definitions.chunked(2).forEachIndexed { index, pair ->
            val row = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { if (index > 0) topMargin = extraRowGap }
                orientation = LinearLayout.HORIZONTAL
                weightSum = 2f
            }
            pair.forEach { definition -> row.addView(createFilterView(definition, row)) }
            if (pair.size == 1) row.addView(Space(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, 0, 1f)
            })
            filterGrid.addView(row)
        }
    }

    private fun createFilterView(definition: VoiceFilterDefinition, parent: LinearLayout): View {
        val view = LayoutInflater.from(this).inflate(R.layout.view_voice_filter, parent, false)
        val label = view.findViewById<TextView>(R.id.filter_label)
        val value = view.findViewById<TextView>(R.id.filter_value)
        label.text = definition.facet.label
        val emptyLabel = if (definition.facet == VoiceFacet.GENDER || definition.facet == VoiceFacet.QUALITY) {
            getString(R.string.voice_browser_all)
        } else getString(R.string.voice_browser_any)
        val selectedId = controller.filterState.selectedFacetValues[definition.facet]
        value.text = definition.options.firstOrNull { it.id == selectedId }?.label ?: emptyLabel
        val labels = listOf(emptyLabel) + definition.options.map { it.label }
        value.setOnClickListener {
            val selectedIndex = definition.options.indexOfFirst { it.id == selectedId } + 1
            AppDropdown.show(value, labels, selectedIndex.coerceAtLeast(0)) { index ->
                if (index == 0) controller.filterState.selectedFacetValues.remove(definition.facet)
                else controller.filterState.selectedFacetValues[definition.facet] = definition.options[index - 1].id
                persistFilters()
                render()
            }
        }
        return view
    }

    private fun renderListAndState() {
        val visible = controller.visibleVoices()
        val activeProviderId = preferences.getSelectedTtsVoice()?.sourceId.orEmpty()
        val activeVoiceId = controller.availableProviders.firstOrNull { it.id == activeProviderId }?.activeVoiceId()
        controller.loadedVoice(activeProviderId, activeVoiceId)?.let { activeVoice ->
            if (activeVoice.providerId == "google" && !VoiceSelectionExitPolicy.requiresUnavailableVoiceWarning(activeVoice) && activeVoice.canPreview) {
                rememberLastKnownGood(activeVoice)
            }
        }
        adapter.submit(visible, activeProviderId, activeVoiceId, controller.filterState)
        voiceCount.text = getString(R.string.voice_browser_count, visible.size)

        val loadState = controller.loadState
        manualEntry.visibility = if (loadState is VoiceLoadState.Ready && loadState.manualEntryAvailable &&
            controller.browsedProviderId.startsWith("api-tts:")) View.VISIBLE else View.GONE
        (loadState as? VoiceLoadState.Ready)?.savedVoicesFailure?.let { cause ->
            if (shownSavedVoicesFailure !== cause) {
                shownSavedVoicesFailure = cause
                if (!isFinishing && !isDestroyed) ManualVoiceDialogs.showStorageFailure(
                    this, ManualVoiceStorageErrors.Operation.READ, cause)
            }
        }
        when (val state = loadState) {
            VoiceLoadState.Loading -> showState(message = null, showLoading = true, allowReset = false)
            is VoiceLoadState.Failed -> {
                val failure = (state.cause as? TtsException)?.failure
                showState(message = if (controller.browsedProviderId.startsWith("api-tts:"))
                    getString(R.string.tts_voices_currently_unavailable)
                    else getString(R.string.voice_browser_load_failed, state.message),
                    showLoading = false, allowReset = false)
                if (failure != null && shownLoadFailure !== state.cause) {
                    shownLoadFailure = state.cause
                    val sourceId = controller.browsedProviderId
                    showTtsFailure(failure) {
                        if (controller.browsedProviderId == sourceId) controller.load(::renderOnMainThread)
                    }
                }
            }
            is VoiceLoadState.Ready -> when {
                // Saved Voice IDs can keep the list usable, but why discovery fell short is still shown.
                state.discoveryFailure != null && state.voices.isEmpty() -> {
                    showState(getString(R.string.tts_voices_currently_unavailable), showLoading = false, allowReset = false)
                    showDiscoveryFailure(state.discoveryFailure)
                }
                state.discoveryFailure != null && visible.isEmpty() -> {
                    showState(getString(R.string.voice_browser_no_matches), showLoading = false, allowReset = true)
                    showDiscoveryFailure(state.discoveryFailure)
                }
                state.discoveryFailure != null -> { hideState(); showDiscoveryFailure(state.discoveryFailure) }
                state.voices.isEmpty() -> showState(
                    getString(R.string.voice_browser_provider_empty), showLoading = false, allowReset = false
                )
                visible.isEmpty() -> showState(
                    getString(R.string.voice_browser_no_matches), showLoading = false, allowReset = true
                )
                else -> hideState()
            }
        }
    }

    /** Shown once per discovery answer; re-listing saved Voice IDs reuses the same answer. */
    private fun showDiscoveryFailure(cause: Throwable) {
        val failure = (cause as? TtsException)?.failure ?: return
        if (shownLoadFailure === cause) return
        shownLoadFailure = cause
        val sourceId = controller.browsedProviderId
        showTtsFailure(failure) {
            if (controller.browsedProviderId == sourceId) controller.load(::renderOnMainThread)
        }
    }

    private fun savedSourceFor(providerId: String): SavedTtsSource? =
        (controller.availableProviders.firstOrNull { it.id == providerId } as? SavedApiVoiceProvider)?.source

    private fun addManualVoice() {
        val source = savedSourceFor(controller.browsedProviderId) ?: return
        val entered = manualVoiceId.text?.toString().orEmpty()
        // Nothing is saved for an empty or spaces-only field.
        if (entered.isBlank()) {
            manualVoiceId.error = getString(R.string.voice_browser_voice_id_required)
            return
        }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { manualVoices.add(source.id, entered) }
            if (isFinishing || isDestroyed) return@launch
            result.onSuccess {
                manualVoiceId.text = null
                if (controller.browsedProviderId == source.sourceId) controller.refreshSavedVoices(::renderOnMainThread)
            }.onFailure { error ->
                // The typed ID stays in the field in both cases.
                if ((error as? TtsStorageException)?.reason == TtsStorageFailure.DUPLICATE)
                    ManualVoiceDialogs.showAlreadySaved(this@VoiceBrowserActivity)
                else ManualVoiceDialogs.showStorageFailure(this@VoiceBrowserActivity,
                    ManualVoiceStorageErrors.Operation.SAVE, error)
            }
        }
    }

    private fun isActiveVoice(voice: BrowserVoice): Boolean {
        val active = preferences.getSelectedTtsVoice() ?: return false
        return active.sourceId == voice.providerId && active.voiceId == voice.providerVoiceId
    }

    private fun confirmRemoveManualVoice(voice: BrowserVoice) {
        if (isFinishing || isDestroyed) return
        // The selected voice must never disappear from its saved collection.
        ManualVoiceDialogs.showRemoval(this, selected = isActiveVoice(voice)) { removeManualVoice(voice) }
    }

    private fun removeManualVoice(voice: BrowserVoice) {
        val source = savedSourceFor(voice.providerId) ?: return
        // Selection may have changed while the confirmation was open.
        if (isActiveVoice(voice)) { confirmRemoveManualVoice(voice); return }
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { manualVoices.remove(source.id, voice.providerVoiceId) }
            if (isFinishing || isDestroyed) return@launch
            val refresh = {
                if (controller.browsedProviderId == voice.providerId) controller.refreshSavedVoices(::renderOnMainThread)
            }
            val error = result.exceptionOrNull()
            // A record that is already gone is reported, then the list is re-read; it is never recreated.
            if (error == null) refresh()
            else if (ManualVoiceStorageErrors.classify(ManualVoiceStorageErrors.Operation.REMOVE, error) ==
                ManualVoiceStorageErrors.Kind.NOT_FOUND) ManualVoiceDialogs.showStorageFailure(
                    this@VoiceBrowserActivity, ManualVoiceStorageErrors.Operation.REMOVE, error, onDismiss = refresh)
            else ManualVoiceDialogs.showStorageFailure(this@VoiceBrowserActivity,
                ManualVoiceStorageErrors.Operation.REMOVE, error)
        }
    }

    private fun showState(message: String?, showLoading: Boolean, allowReset: Boolean) {
        stateView.visibility = View.VISIBLE
        voicesList.visibility = View.INVISIBLE
        loading.visibility = if (showLoading) View.VISIBLE else View.GONE
        stateMessage.visibility = if (message == null) View.GONE else View.VISIBLE
        stateMessage.text = message.orEmpty()
        resetFilters.visibility = if (allowReset) View.VISIBLE else View.GONE
    }

    private fun hideState() {
        stateView.visibility = View.GONE
        voicesList.visibility = View.VISIBLE
    }

    private fun showActionError(message: String) {
        if (isFinishing || isDestroyed) return
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.voice_browser_action_failed)
            .setMessage(message)
            .setPositiveButton(R.string.btn_ok, null)
            .show()
    }

    private fun attemptChevronExit() {
        val activeProviderId = preferences.getSelectedTtsVoice()?.sourceId.orEmpty()
        val activeVoiceId = controller.availableProviders.firstOrNull { it.id == activeProviderId }?.activeVoiceId()
        val activeVoice = controller.loadedVoice(activeProviderId, activeVoiceId)
        if (!VoiceSelectionExitPolicy.requiresUnavailableVoiceWarning(activeVoice)) {
            finish()
            return
        }

        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setMessage(R.string.voice_browser_selected_not_downloaded)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.btn_ok) { _, _ ->
                val fallback = lastKnownGoodVoiceRegistry.load()
                    ?: controller.firstUsableLoadedVoice()?.let(::selectionFor)
                if (fallback != null) {
                    lastKnownGoodVoiceRegistry.save(fallback)
                    restoreSelection(fallback)
                }
                finish()
            }
            .show()
    }

    private fun persistFilters() {
        preferences.setVoiceBrowserFilters(
            controller.browsedProviderId,
            VoiceFilterStatePersistence.encode(controller.filterState)
        )
    }

    private fun rememberLastKnownGood(voice: BrowserVoice) {
        lastKnownGoodVoiceRegistry.save(selectionFor(voice))
    }

    private fun restoreSelection(selection: LastKnownGoodVoiceSelection) {
        when (selection.providerId) {
            "google" -> preferences.setVoice(selection.providerVoiceId)
            "openai" -> {
                preferences.setOpenAIVoice(selection.providerVoiceId)
                selection.providerModelId?.let(preferences::setOpenAITtsModel)
            }
            else -> return
        }
        preferences.setTtsEngine(selection.providerId)
    }

    private fun selectionFor(voice: BrowserVoice) = LastKnownGoodVoiceSelection(
        providerId = voice.providerId,
        providerVoiceId = voice.providerVoiceId,
        providerModelId = voice.providerModelId
    )

    private fun showVoiceIdentityDialog(voice: BrowserVoice) {
        val content = layoutInflater.inflate(R.layout.dialog_voice_identity, null)
        val name = content.findViewById<TextInputEditText>(R.id.voice_identity_name)
        val genderGroup = content.findViewById<RadioGroup>(R.id.voice_identity_gender_group)
        name.setText(voice.displayName)
        content.findViewById<TextView>(R.id.voice_identity_identifiers).text =
            listOf(voice.originalDisplayName, voice.providerVoiceId)
                .filter(String::isNotBlank)
                .joinToString("  ·  ")

        val currentGenderId = voice.gender?.id
        genderGroup.check(when (currentGenderId) {
            "female" -> R.id.voice_identity_female
            "male" -> R.id.voice_identity_male
            "neutral" -> R.id.voice_identity_neutral
            else -> View.NO_ID
        })

        content.findViewById<MaterialButton>(R.id.voice_identity_preview).setOnClickListener {
            controller.preview(
                voice,
                previewText.text?.toString()?.takeIf(String::isNotBlank) ?: VoicePreviewText.DEFAULT,
                ::showActionError,
                ::renderOnMainThread
            )
        }

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_VoiceIdentityDialog)
            .setView(content)
            .setNegativeButton(R.string.voice_identity_cancel, null)
            .setPositiveButton(R.string.voice_identity_save, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val selectedGender = when (genderGroup.checkedRadioButtonId) {
                    R.id.voice_identity_female -> "female"
                    R.id.voice_identity_male -> "male"
                    R.id.voice_identity_neutral -> "neutral"
                    else -> null
                }
                val updated = identityRegistry.save(
                    voice = voice,
                    displayName = name.text?.toString().orEmpty(),
                    genderId = selectedGender
                )
                controller.updateVoice(updated)
                render()
                dialog.dismiss()
            }
        }
        dialog.show()
    }
}
