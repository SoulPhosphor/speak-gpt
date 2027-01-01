package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.view.WindowCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.loadingindicator.LoadingIndicator
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.tts.SavedTtsSource
import org.teslasoft.assistant.preferences.tts.SavedTtsSourcesPreferences
import org.teslasoft.assistant.preferences.tts.TtsRoutingMode
import org.teslasoft.assistant.preferences.tts.TtsRoutingSettings
import org.teslasoft.assistant.tts.api.*
import org.teslasoft.assistant.ui.fragments.dialogs.FavoriteRoutingActions
import org.teslasoft.assistant.ui.util.CompactActionPopup
import org.teslasoft.assistant.ui.util.ScreenChrome
import org.teslasoft.assistant.ui.widgets.AppDropdown

/** An API endpoint as a dropdown choice: its ID and the name shown for it. */
data class TtsEndpointChoice(val id: String, val label: String)

/** Opens the voice model picker; returns the saved source the Select Voice screen should browse. */
class VoiceModelPickerContract : ActivityResultContract<String?, String?>() {
    override fun createIntent(context: Context, input: String?) =
        Intent(context, VoiceModelPickerActivity::class.java)
            .putExtra(VoiceModelPickerActivity.EXTRA_BROWSED_SOURCE, input)
    override fun parseResult(resultCode: Int, intent: Intent?): String? =
        if (resultCode == android.app.Activity.RESULT_OK) intent?.getStringExtra(VoiceModelPickerActivity.EXTRA_SOURCE) else null
}

/**
 * Select AI Model for the voices on the Select Voice screen, laid out like the chat model
 * picker: Favorites (the saved speech sources, which are also the Select Voice provider
 * dropdown's API choices) and View All (an endpoint's speech models, chosen with the API
 * Provider dropdown). It never reads or writes chat favorites or a chat's model.
 */
class VoiceModelPickerActivity : TtsPickerActivity() {
    companion object {
        const val EXTRA_BROWSED_SOURCE = "voice.model.picker.browsed"
        const val EXTRA_SOURCE = "voice.model.picker.source"
        private const val STATE_VIEW_ALL = "viewAll"
        private const val STATE_ENDPOINT = "endpoint"
    }

    private lateinit var state: TtsManagerState
    private lateinit var list: ListView
    private lateinit var progress: LoadingIndicator
    private lateinit var favoritesTab: MaterialButton
    private lateinit var viewAllTab: MaterialButton
    private lateinit var favoritesSearch: View
    private lateinit var catalogHeader: View
    private lateinit var profileRow: View
    private lateinit var profileValue: TextView
    private lateinit var empty: TextView

    private var viewAll = false
    private var headerAttached = false
    private var endpoints: List<TtsEndpointChoice> = emptyList()
    private var endpointId = ""
    private var sources: List<SavedTtsSource> = emptyList()
    private var catalog = TtsModelCatalog(emptyList(), false)
    private var catalogLoaded = false
    private var catalogFailure: String? = null
    private var loadingCatalog = false
    private var favoritesQuery = ""
    private var catalogQuery = ""
    /** True while a favorite is being saved, removed or edited; other actions wait. */
    private var writing = false
    private var rows: List<TtsVoiceModelRow> = emptyList()
    private val browsedSourceId get() = intent.getStringExtra(EXTRA_BROWSED_SOURCE)

    private val providerPicker = registerForActivityResult(TtsProviderPickerContract()) { result ->
        if (result?.sourceId != null) write({ state.edit(result, ::validateEndpoint) }) { }
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val view = convertView ?: LayoutInflater.from(this@VoiceModelPickerActivity)
                .inflate(R.layout.view_saved_model, parent, false)
            bindRow(view, rows[position])
            return view
        }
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
        setContentView(R.layout.fragment_chat_model_picker)
        state = TtsManagerState(SavedTtsSourcesPreferences.getPreferences(this))
        viewAll = savedInstanceState?.getBoolean(STATE_VIEW_ALL) ?: false
        endpointId = savedInstanceState?.getString(STATE_ENDPOINT).orEmpty()

        val actionBar = findViewById<View>(R.id.action_bar)
        val back = findViewById<ImageButton>(R.id.btn_back)
        list = findViewById(R.id.voices_list)
        progress = findViewById(R.id.progressBar)
        favoritesTab = findViewById(R.id.model_picker_favorites)
        viewAllTab = findViewById(R.id.btn_view_all)
        favoritesSearch = findViewById(R.id.field_search)
        // Speech models have no recent list; only Favorites and View All apply here.
        findViewById<View>(R.id.model_picker_recent).visibility = View.GONE
        ScreenChrome.apply(this, actionBar, back)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), actionBar, list)

        catalogHeader = layoutInflater.inflate(R.layout.view_model_browser_controls, list, false)
        // Voice keeps its selector in the scrolling list. Only the AI picker
        // uses the trailing action-bar field.
        val controls = catalogHeader as android.view.ViewGroup
        profileRow = layoutInflater.inflate(R.layout.view_voice_browser_profile, controls, false)
        controls.addView(profileRow, 0)
        profileValue = catalogHeader.findViewById(R.id.model_browser_profile)
        // Speech catalogs carry no provider directory, dates or prices to filter or sort by.
        listOf(R.id.model_browser_search_scope, R.id.model_browser_search_divider, R.id.model_browser_filters,
            R.id.model_browser_sort_row).forEach { catalogHeader.findViewById<View>(it).visibility = View.GONE }
        catalogHeader.findViewById<TextInputEditText>(R.id.model_browser_search).doAfterTextChanged {
            catalogQuery = it?.toString().orEmpty().trim()
            render()
        }
        profileValue.setOnClickListener {
            AppDropdown.show(profileValue, endpoints.map { it.label }, endpoints.indexOfFirst { it.id == endpointId }) { index ->
                if (endpoints[index].id != endpointId) { endpointId = endpoints[index].id; loadCatalog() }
            }
        }
        empty = TextView(this, null, 0, R.style.Widget_App_ModelPicker_EmptyText)
        list.addFooterView(empty, null, false)
        list.adapter = adapter

        findViewById<TextInputEditText>(R.id.field_search_text).doAfterTextChanged {
            favoritesQuery = it?.toString().orEmpty().trim()
            render()
        }
        favoritesTab.setOnClickListener { showTab(false) }
        viewAllTab.setOnClickListener { showTab(true) }
        back.setOnClickListener { handleBack() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = handleBack()
        })
        render()
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean(STATE_VIEW_ALL, viewAll)
        outState.putString(STATE_ENDPOINT, endpointId)
        super.onSaveInstanceState(outState)
    }

    /** Back returns to Favorites from View All, and closes from Favorites. */
    private fun handleBack() { if (viewAll) showTab(false) else finish() }

    private fun showTab(all: Boolean) {
        if (all == viewAll) { render(); return }
        viewAll = all
        if (all) loadCatalog() else { gate.cancel(); loadingCatalog = false }
        render()
        list.setSelection(0)
    }

    /** Rereads the saved sources and the endpoint list; the catalog is loaded again only when shown. */
    private fun reload() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val app = this@VoiceModelPickerActivity
                    val saved = SavedTtsSourcesPreferences.getPreferences(app).load().getOrElse {
                        throw TtsException(TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", TtsFailureKind.STORAGE))
                    }
                    val choices = try {
                        ApiEndpointPreferences.getApiEndpointPreferences(app).getApiEndpointsList(app)
                            .map { TtsEndpointChoice(it.id, it.label.ifBlank { it.host }) }
                    } catch (_: Exception) {
                        throw TtsException(TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", TtsFailureKind.ENDPOINT_LIST_FAILED))
                    }
                    saved to choices
                }
            }
            if (isFinishing || isDestroyed) return@launch
            loaded.onSuccess { (saved, choices) ->
                sources = saved
                endpoints = choices
                if (endpoints.none { it.id == endpointId }) {
                    val browsed = TtsVoiceModelPickerRows.browsed(sources, browsedSourceId)?.endpointId
                    endpointId = endpoints.firstOrNull { it.id == browsed }?.id ?: endpoints.firstOrNull()?.id.orEmpty()
                }
                if (viewAll && !catalogLoaded && !loadingCatalog) loadCatalog() else render()
            }.onFailure { error ->
                val failure = (error as? TtsException)?.failure
                    ?: TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", TtsFailureKind.STORAGE)
                showFailure(failure, ::reload)
            }
        }
    }

    private fun loadCatalog() {
        catalog = TtsModelCatalog(emptyList(), false)
        catalogLoaded = false
        catalogFailure = null
        if (endpointId.isBlank()) { loadingCatalog = false; render(); return }
        loadingCatalog = true
        render()
        discover(TtsTarget(endpointId), TtsOperation.MODELS, { source, token ->
            TtsDiscoveryClient().models(source, token).also {
                if (it.models.isEmpty()) throw TtsException(TtsFailure(TtsOperation.MODELS,
                    source.target, source.endpoint.label, TtsFailureKind.EMPTY, responseReceived = true))
            }
        }, {
            catalog = it; catalogLoaded = true; loadingCatalog = false
            render()
        }, {
            loadingCatalog = false
            catalogFailure = TtsFailures.message(it).explanation
            render()
            showFailure(it, ::loadCatalog)
        })
    }

    private fun render() {
        favoritesTab.isChecked = !viewAll
        viewAllTab.isChecked = viewAll
        favoritesSearch.isVisible = !viewAll
        if (headerAttached != viewAll) {
            headerAttached = viewAll
            if (viewAll) list.addHeaderView(catalogHeader, null, false) else list.removeHeaderView(catalogHeader)
        }
        profileRow.isVisible = endpoints.size > 1
        profileValue.text = endpoints.firstOrNull { it.id == endpointId }?.label
        progress.isVisible = writing || (viewAll && loadingCatalog)
        val browsed = TtsVoiceModelPickerRows.browsed(sources, browsedSourceId)
        rows = if (viewAll) {
            TtsVoiceModelPickerRows.catalog(catalog, endpointId, profileValue.text?.toString().orEmpty(),
                sources, browsed, catalogQuery)
        } else {
            TtsVoiceModelPickerRows.favorites(sources, endpoints.associate { it.id to it.label },
                browsedSourceId, favoritesQuery, ::routeLabel)
        }
        val text = TtsVoiceModelPickerRows.emptyText(rows, if (viewAll) catalogQuery else favoritesQuery,
            if (viewAll) catalogLoaded else true, if (viewAll) catalogFailure else null,
            getString(R.string.tts_no_matching_models))
        empty.text = text
        empty.isVisible = text != null
        adapter.notifyDataSetChanged()
    }

    private fun routeLabel(routing: TtsRoutingSettings): String =
        TtsManagerProviderDisplay.label(routing, getString(R.string.provider_filter_quant_any))

    private fun bindRow(view: View, row: TtsVoiceModelRow) {
        val card = view.findViewById<View>(R.id.model_picker_card)
        card.isActivated = row.selected
        card.setOnClickListener { pick(row) }
        view.findViewById<TextView>(R.id.model_picker_model_name).text = row.modelId
        val favorite = row.sourceId != null
        view.findViewById<View>(R.id.model_picker_model_subtitle).isVisible = favorite
        view.findViewById<TextView>(R.id.model_picker_profile).text =
            if (favorite) getString(R.string.model_picker_profile_prefix, row.endpointLabel) else null
        view.findViewById<TextView>(R.id.model_picker_route).apply {
            isVisible = favorite
            text = routeLabel(row.routing)
        }
        view.findViewById<ImageButton>(R.id.model_picker_pin).apply {
            // A pinned favorite shows its pin; tapping the pin takes it away.
            isVisible = favorite && row.pinned
            setOnClickListener { setPinned(row, false) }
        }
        listOf(R.id.model_picker_provider_dropdown, R.id.model_picker_unavailable,
            R.id.model_picker_reasoning_indicator, R.id.btn_reasoning_settings)
            .forEach { view.findViewById<View>(it).visibility = View.GONE }
        view.findViewById<ImageButton>(R.id.btn_routing_settings).apply {
            // Provider routing belongs to a saved source, so only a favorite has the gear.
            isVisible = favorite
            contentDescription = getString(R.string.favorite_routing_settings_desc, row.modelId)
            setImageResource(if (row.routing.mode != TtsRoutingMode.AUTOMATIC) R.drawable.ic_settings
                else R.drawable.ic_settings_outline)
            setOnClickListener { openRouting(row) }
        }
        view.findViewById<ImageButton>(R.id.model_picker_menu).setOnClickListener { anchor ->
            val popup = CompactActionPopup(this, anchor)
            if (favorite) {
                popup.add(MENU_PIN, 0, getString(if (row.pinned) R.string.model_picker_unfavorite
                    else R.string.model_picker_favorite))
                popup.add(MENU_DELETE, 1, getString(R.string.btn_delete))
            } else {
                popup.add(MENU_PIN, 0, getString(R.string.chat_menu_pin), enabled = !row.pinned)
                popup.add(MENU_FAVORITE, 1, getString(R.string.model_picker_favorite), enabled = !row.saved)
            }
            popup.onAction { action ->
                when (action) {
                    MENU_PIN -> if (favorite) setPinned(row, !row.pinned)
                        else write({ state.pin(row.endpointId, row.modelId, ::validateEndpoint) }) { }
                    MENU_DELETE -> FavoriteRoutingActions.confirmRemove(this) { remove(row) }
                    MENU_FAVORITE -> write({ state.favorite(row.endpointId, row.modelId, ::validateEndpoint) }) { }
                }
                true
            }.show()
        }
    }

    /** Either card opens its model on Select Voice; a View All model is not made a favorite. */
    private fun pick(row: TtsVoiceModelRow) {
        if (writing) return
        returnSource(row.sourceId ?: TtsVoiceModelPickerRows.picked(sources, row.endpointId, row.modelId).sourceId)
    }

    private fun returnSource(sourceId: String) {
        setResult(RESULT_OK, Intent().putExtra(EXTRA_SOURCE, sourceId))
        finish()
    }

    private fun openRouting(row: TtsVoiceModelRow) {
        if (writing) return
        val source = sources.firstOrNull { it.sourceId == row.sourceId } ?: return
        providerPicker.launch(TtsPickerRequest(source.target()))
    }

    private fun setPinned(row: TtsVoiceModelRow, pinned: Boolean) {
        val source = sources.firstOrNull { it.sourceId == row.sourceId } ?: return
        write({ state.setPinned(source, pinned) }) { }
    }

    private fun remove(row: TtsVoiceModelRow) {
        val source = sources.firstOrNull { it.sourceId == row.sourceId } ?: return
        write({ state.remove(source) }) { }
    }

    /** Runs one storage change off the main thread, then shows the saved sources as stored. */
    private fun <T> write(work: () -> T, done: (T) -> Unit) {
        if (writing) return
        writing = true
        render()
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching(work) }
            writing = false
            if (isFinishing || isDestroyed) return@launch
            // A failed change may not have reread the store, so read it again instead.
            if (result.isSuccess) sources = state.rows
            render()
            result.onSuccess(done).onFailure { error ->
                reload()
                val failure = (error as? TtsException)?.failure
                    ?: TtsFailure(TtsOperation.MODELS, TtsTarget(""), "", TtsFailureKind.SAVE_FAILED)
                // Each change is safe to repeat: a favorite already saved is found, not added again.
                showFailure(failure) { write(work, done) }
            }
        }
    }

    private fun validateEndpoint(target: TtsTarget) {
        val known = try {
            ApiEndpointPreferences.getApiEndpointPreferences(this).getApiEndpointsList(this).any { it.id == target.endpointId }
        } catch (_: Exception) {
            throw TtsException(TtsFailure(TtsOperation.MODELS, target, "", TtsFailureKind.ENDPOINT_LIST_FAILED))
        }
        if (!known) throw TtsException(TtsFailure(TtsOperation.MODELS, target, "", TtsFailureKind.PROFILE_MISSING))
    }
}

private const val MENU_DELETE = 1
private const val MENU_FAVORITE = 2
private const val MENU_PIN = 3
