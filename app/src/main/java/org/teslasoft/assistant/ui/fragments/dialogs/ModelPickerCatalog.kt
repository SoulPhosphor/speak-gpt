package org.teslasoft.assistant.ui.fragments.dialogs

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.providers.ModelSupportedParametersStore
import org.teslasoft.assistant.providers.ModelBrowserCatalog
import org.teslasoft.assistant.providers.ModelBrowserCatalogClient
import org.teslasoft.assistant.providers.ModelBrowserEntry
import org.teslasoft.assistant.providers.ModelBrowserProvider
import org.teslasoft.assistant.providers.newModelCutoff
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.widgets.SegmentedPill
import java.time.Instant

/** Owns the scrollable controls and requests for the chat picker's View All tab. */
internal class ModelPickerCatalog(
    val header: View,
    private val profiles: List<ApiEndpointObject>,
    initialProfileId: String,
    private val scope: CoroutineScope,
    private val onChanged: () -> Unit,
    private val onFailure: (ApiEndpointObject, Exception) -> Unit,
    private val preferences: ApiEndpointPreferences,
    private val onCatalogReceived: (ApiEndpointObject, ApiEndpointPreferences.CatalogResult) -> Unit,
    private val rawCatalog: Boolean = false,
    private val imageModels: Boolean = false,
    private val persistCatalogCapabilities: Boolean = true,
    private val onManualModelSubmitted: ((ApiEndpointObject, String) -> Unit)? = null
) {
    private enum class Filter { ALL, NEW, FREE }

    private enum class Sort(val label: Int) {
        CATALOG(R.string.model_browser_catalog_order),
        ALPHABETICAL(R.string.provider_filter_a_to_z),
        REVERSE(R.string.provider_filter_z_to_a),
        OLDEST(R.string.mem_filter_sort_oldest),
        NEWEST(R.string.mem_filter_sort_newest)
    }

    val hasProfileChoice get() = profiles.size > 1
    private val searchScope = header.findViewById<TextView>(R.id.model_browser_search_scope)
    private val scopeChevron = searchScope.compoundDrawablesRelative[2]
    private val searchRow = header.findViewById<LinearLayout>(R.id.model_browser_search_row)
    private val searchField = header.findViewById<TextInputEditText>(R.id.model_browser_search)
    private val manualToggle = header.findViewById<View>(R.id.model_browser_manual_toggle)
    private val manualRow = header.findViewById<View>(R.id.model_browser_manual_row)
    private val manualField = header.findViewById<TextInputEditText>(R.id.model_browser_manual_field)
    private val manualEnter = header.findViewById<View>(R.id.model_browser_manual_enter)
    private val filterRow = header.findViewById<SegmentedPill>(R.id.model_browser_filters)
    private val filterButtons = Filter.entries.zip(
        listOf(R.id.model_browser_all, R.id.model_browser_new, R.id.model_browser_free).map {
            header.findViewById<TextView>(it)
        }
    )
    private val sortRow = header.findViewById<LinearLayout>(R.id.model_browser_sort_row)
    private val pendingSortNotice = header.findViewById<View>(R.id.model_browser_sort_pending)
    private val sortValue = header.findViewById<View>(R.id.model_browser_sort)
    private var client: ModelBrowserCatalogClient? = null
    private var pageJob: Job? = null
    private var directoryJob: Job? = null
    private var providerSearchJob: Job? = null
    private var entries = linkedMapOf<String, ModelBrowserEntry>()
    private var providerDirectory = emptyList<ModelBrowserProvider>()
    private var providerMatches = emptySet<String>()
    private var nextPage: Int? = null
    private var filter = Filter.ALL
    private var sort = Sort.CATALOG
    private var searchProviders = false
    private var query = ""
    private val waitingForSort get() = sort != Sort.CATALOG && (loading || nextPage != null)
    private var paginated = false
    private var hasModels = false
    private var hasDates = false
    private var hasNew = false
    private var hasFree = false
    private var hasInlineProviders = false
    private var pageLoading = false
    private var providerLoading = false

    var profile = profiles.firstOrNull { it.id == initialProfileId } ?: profiles.firstOrNull()
        private set
    val loading get() = pageLoading || providerLoading

    private var profileField: TextView? = null

    fun bindProfileField(profileValue: TextView) {
        if (!hasProfileChoice) return
        profileField = profileValue
        profileValue.text = profile?.let(::profileLabel)
        val bar = profileValue.parent as View
        val labels = profiles.map(::profileLabel)
        fun fit() = AppDropdown.sizeToOptions(profileValue, labels) {
            // Leave room for the back button and the auto-sizing, two-line title.
            (bar.width - 184 * bar.resources.displayMetrics.density).toInt()
                .coerceAtLeast(bar.width / 3)
        }
        bar.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
            if (r - l != oldR - oldL) fit()
        }
        fit()
        profileValue.setOnClickListener {
            AppDropdown.show(profileValue, profiles.map(::profileLabel), profiles.indexOfFirst { it.id == profile?.id }) { index ->
                profile = profiles[index]
                restart()
            }
        }
    }

    init {
        searchScope.setOnClickListener {
            AppDropdown.show(
                searchScope,
                listOf(text(R.string.model_browser_ai_models), text(R.string.provider_col_provider)),
                if (searchProviders) 1 else 0,
                // The search pill's outline is this label's border; it has no box to swap.
                outlineAnchor = false
            ) { index ->
                searchProviders = index == 1
                searchChanged()
            }
        }
        searchField.doAfterTextChanged {
            query = it.toString().trim()
            searchChanged()
        }
        val submitManual = {
            val typed = manualField.text?.toString()?.trim().orEmpty()
            val selected = profile
            if (typed.isNotBlank() && selected != null) {
                onManualModelSubmitted?.invoke(selected, typed)
            }
        }
        manualToggle.isVisible = onManualModelSubmitted != null
        manualToggle.setOnClickListener {
            val opening = !manualRow.isVisible
            setManualEntryVisible(opening)
            val imm = header.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            if (opening) {
                manualField.requestFocus()
                manualField.setSelection(manualField.text?.length ?: 0)
                manualField.post {
                    if (manualField.isShown && manualField.hasFocus()) {
                        imm?.showSoftInput(manualField, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                    }
                }
            } else {
                manualField.clearFocus()
                imm?.hideSoftInputFromWindow(manualField.windowToken, 0)
            }
        }
        manualField.doAfterTextChanged {
            manualEnter.isEnabled = !it.isNullOrBlank()
        }
        manualField.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                submitManual()
                true
            } else false
        }
        manualEnter.setOnClickListener { submitManual() }
        filterButtons.forEach { (choice, button) ->
            button.setOnClickListener {
                filter = choice
                if (client?.supportsServerSearch == true) {
                    reloadPage()
                } else update()
            }
        }
        sortValue.setOnClickListener {
            val options = sortOptions()
            val popup = org.teslasoft.assistant.ui.util.CompactActionPopup(header.context, sortValue)
            options.forEachIndexed { index, option ->
                popup.add(index + 1, index, text(option.label))
            }
            popup.onAction { id ->
                val chosen = options[id - 1]
                if (chosen != sort) {
                    sort = chosen
                    if (waitingForSort && !pageLoading && nextPage != null) loadMore() else update()
                }
                true
            }.show()
        }
        renderControls()
    }

    private fun setManualEntryVisible(visible: Boolean) {
        manualRow.isVisible = visible
        val label = text(if (visible) R.string.model_browser_hide_manual else R.string.model_browser_manual_toggle_desc)
        manualToggle.contentDescription = label
        androidx.appcompat.widget.TooltipCompat.setTooltipText(manualToggle, label)
    }

    fun restart() {
        stop()
        sort = Sort.CATALOG
        val selected = profile ?: return
        manualField.text?.clear()
        setManualEntryVisible(false)
        entries.clear()
        providerDirectory = emptyList()
        providerMatches = emptySet()
        hasModels = false
        hasDates = false
        hasNew = false
        hasFree = false
        hasInlineProviders = false
        paginated = false
        filter = Filter.ALL
        searchProviders = false
        query = ""
        if (searchField.text?.isNotEmpty() == true) searchField.setText("")
        if (imageModels) {
            pageLoading = true
            pageJob = scope.launch {
                try {
                    val models = withContext(Dispatchers.IO) {
                        org.teslasoft.assistant.imagegen.ImageCatalogClient.models(selected)
                    }
                    val page = org.teslasoft.assistant.imagegen.ImageModelPickerCatalog.entries(models)
                    page.forEach { entries[it.id] = it }
                    updateCapabilities(page)
                    pageLoading = false
                    update()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    pageLoading = false
                    update()
                    onFailure(selected, failure)
                }
            }
            update()
            return
        }
        val transport = try {
            ModelBrowserCatalogClient(selected)
        } catch (failure: IllegalArgumentException) {
            update()
            onFailure(selected, failure)
            return
        }
        client = transport
        // Featherless is paged, so request its newest page before deciding
        // whether the catalog has any entries recent enough for the New chip.
        reloadPage()
        if (transport.supportsProviderDirectory) {
            directoryJob = scope.launch {
                try {
                    providerDirectory = transport.providers()
                    update()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Directory data is optional. Inline catalog providers, if
                    // present, remain usable without a second endpoint.
                }
            }
        }
    }

    fun stop() {
        pageJob?.cancel()
        directoryJob?.cancel()
        providerSearchJob?.cancel()
        client = null
        nextPage = null
        pageLoading = false
        providerLoading = false
    }

    fun loadMore() {
        val page = nextPage ?: return
        if (!pageLoading) requestPage(page)
    }

    fun visibleEntries(): List<ModelBrowserEntry> {
        val now = Instant.now()
        val visible = entries.values.filter { entry ->
            val matchesSearch = when {
                query.isBlank() -> true
                searchProviders -> entry.id in providerMatches || entry.providers.any { it.matches(query) }
                client?.supportsServerSearch == true -> true
                else -> entry.matchesModel(query)
            }
            matchesSearch && when (filter) {
                Filter.ALL -> true
                Filter.NEW -> entry.isNew(now)
                Filter.FREE -> entry.isFree
            }
        }
        if (waitingForSort) return visible
        return when (sort) {
            Sort.CATALOG -> visible
            Sort.ALPHABETICAL -> visible.sortedBy { it.id.lowercase() }
            Sort.REVERSE -> visible.sortedByDescending { it.id.lowercase() }
            Sort.OLDEST -> visible.sortedWith(compareBy<ModelBrowserEntry> { it.created == null }.thenBy { it.created }.thenBy { it.id.lowercase() })
            Sort.NEWEST -> visible.sortedWith(compareByDescending<ModelBrowserEntry> { it.created }.thenBy { it.id.lowercase() })
        }
    }

    private fun searchChanged() {
        providerSearchJob?.cancel()
        providerLoading = false
        providerMatches = emptySet()
        if (client?.supportsServerSearch == true && !searchProviders) {
            reloadPage(debounce = true)
        } else {
            if (searchProviders && query.isNotBlank()) searchDirectory()
            update()
        }
    }

    private fun searchDirectory() {
        val transport = client ?: return
        val selected = profile ?: return
        val providers = providerDirectory.filter { it.matches(query) }
        if (providers.isEmpty()) return
        providerLoading = true
        providerSearchJob = scope.launch {
            try {
                delay(SEARCH_DELAY_MS)
                val body = transport.models(1, "", newestFirst = false, providers = providers)
                providerMatches = withContext(Dispatchers.Default) {
                    ModelBrowserCatalog.parse(body, includeAllModels = rawCatalog).entries.mapTo(HashSet()) { it.id }
                }
                providerLoading = false
                update()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                providerLoading = false
                update()
                onFailure(selected, failure)
            }
        }
    }

    private fun reloadPage(debounce: Boolean = false) {
        pageJob?.cancel()
        entries.clear()
        nextPage = null
        requestPage(1, debounce)
    }

    private fun requestPage(page: Int, debounce: Boolean = false) {
        val transport = client ?: return
        val selected = profile ?: return
        val search = if (searchProviders) "" else query
        // Keep the same transport order across pages, including Featherless's
        // initial newest-first discovery. Apply the requested order locally.
        val newestFirst = transport.supportsServerSearch
        pageLoading = true
        pageJob = scope.launch {
            val supportsFirstPartyDiscovery = !transport.supportsProviderDirectory &&
                org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.supportsServerDiscovery(selected)
            val request = if (page == 1 &&
                (transport.supportsProviderDirectory || supportsFirstPartyDiscovery) &&
                persistCatalogCapabilities && selected.id.isNotBlank()
            ) {
                preferences.beginCatalog(selected)
            } else {
                null
            }
            try {
                if (debounce) delay(SEARCH_DELAY_MS)
                val (body, preloaded) = coroutineScope {
                    val modelsDeferred = async {
                        transport.models(page, search, newestFirst)
                    }
                    val preloadDeferred: kotlinx.coroutines.Deferred<org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.Preload>? =
                        if (request != null && supportsFirstPartyDiscovery) {
                            async {
                                org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient.preload(
                                    selected,
                                    forceNativeRefresh = true
                                )
                            }
                        } else {
                            null
                        }
                    modelsDeferred.await() to preloadDeferred?.await()
                }
                val response = withContext(Dispatchers.Default) { ModelBrowserCatalog.parse(body, page, includeAllModels = rawCatalog) }
                if (request != null && transport.supportsProviderDirectory) {
                    val app = header.context.applicationContext
                    val parameters = withContext(Dispatchers.IO) { ModelSupportedParametersStore.get(app) }
                    val result = request.refresh(body, parameters)
                    if (client !== transport || profile !== selected) return@launch
                    if (result == null || !request.accepts(result)) {
                        pageLoading = false
                        update()
                        return@launch
                    }
                    onCatalogReceived(selected, result)
                } else if (request != null && supportsFirstPartyDiscovery && preloaded != null) {
                    val liveIds = response.entries.mapTo(LinkedHashSet()) { it.id }
                    val updates = org.teslasoft.assistant.reasoning.FirstPartyReasoningCatalogClient
                        .resolveWithPreload(selected, liveIds, preloaded)
                    val pruneIds = if (response.nextPage == null && search.isBlank() && updates.isNotEmpty()) {
                        liveIds
                    } else {
                        null
                    }
                    val result = request.refreshFirstPartyReasoning(updates, pruneIds)
                    if (client !== transport || profile !== selected) return@launch
                    if (result != null && request.accepts(result)) {
                        onCatalogReceived(selected, result)
                    }
                }
                response.entries.forEach { entries[it.id] = it }
                paginated = paginated || response.nextPage != null
                nextPage = response.nextPage
                if (filter == Filter.NEW && transport.supportsServerSearch) {
                    val cutoff = newModelCutoff(Instant.now())
                    if (response.entries.any { it.created?.isBefore(cutoff) == true }) nextPage = null
                }
                updateCapabilities(response.entries)
                pageLoading = false
                // Catalog browsing remains lazy. A requested sort needs the full result.
                if (sort != Sort.CATALOG && nextPage != null) loadMore() else update()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                ensureActive()
                nextPage = null
                sort = Sort.CATALOG
                pageLoading = false
                update()
                onFailure(selected, failure)
            } finally {
                request?.finish()
            }
        }
        update()
    }

    private fun updateCapabilities(page: List<ModelBrowserEntry>) {
        val now = Instant.now()
        hasModels = hasModels || page.isNotEmpty()
        hasDates = hasDates || page.any { it.created != null }
        hasNew = hasNew || page.any { it.isNew(now) }
        hasFree = hasFree || page.any { it.isFree }
        hasInlineProviders = hasInlineProviders || entries.values.asSequence()
            .flatMap { it.providers.asSequence() }.map { it.id.lowercase() }.distinct().take(2).count() > 1
    }

    private fun sortOptions(): List<Sort> = buildList {
        add(Sort.CATALOG)
        add(Sort.ALPHABETICAL)
        add(Sort.REVERSE)
        if (hasDates || client?.supportsServerSearch == true) {
            add(Sort.NEWEST)
            add(Sort.OLDEST)
        }
    }

    private fun renderControls() {
        profileField?.text = profile?.let(::profileLabel)
        // Keep the label and divider even when AI Models is the only scope.
        val canSwitchScope = hasInlineProviders || providerDirectory.size > 1
        if (searchScope.isClickable != canSwitchScope) {
            searchScope.isClickable = canSwitchScope
            searchScope.isFocusable = canSwitchScope
            searchScope.setCompoundDrawablesRelativeWithIntrinsicBounds(
                null, null, if (canSwitchScope) scopeChevron else null, null
            )
        }
        searchScope.setText(if (searchProviders) R.string.provider_col_provider else R.string.model_browser_ai_models)
        searchField.setHint(if (searchProviders) R.string.model_browser_search_providers else R.string.label_search_models)
        val showNew = hasNew && (!paginated || client?.supportsServerSearch == true)
        val showFree = hasFree && !paginated
        filterRow.isVisible = showNew || showFree
        filterButtons.forEach { (choice, button) ->
            button.isVisible = when (choice) {
                Filter.ALL -> true
                Filter.NEW -> showNew
                Filter.FREE -> showFree
            }
        }
        filterButtons.firstOrNull { it.first == filter }?.second?.let { filterRow.select(it, animate = true) }
        // Keep a single sort button and popup anchor as catalog capabilities load.
        val destination = if (filterRow.isVisible) sortRow else searchRow
        if (sortValue.parent !== destination) {
            (sortValue.parent as LinearLayout).removeView(sortValue)
            if (destination === searchRow) searchRow.addView(sortValue, searchRow.indexOfChild(manualToggle))
            else sortRow.addView(sortValue)
        }
        sortValue.isVisible = hasModels || pageLoading
        sortRow.isVisible = filterRow.isVisible && sortValue.isVisible
        pendingSortNotice.isVisible = waitingForSort
        sortValue.contentDescription = text(R.string.mem_filter_sort) + ", " + text(sort.label)
    }

    private fun update() {
        renderControls()
        onChanged()
    }

    private fun profileLabel(endpoint: ApiEndpointObject): String = endpoint.label.ifBlank { endpoint.host }

    private fun text(id: Int): String = header.context.getString(id)

    private companion object {
        const val SEARCH_DELAY_MS = 300L
    }
}
