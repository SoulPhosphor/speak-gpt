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

package org.teslasoft.assistant.ui.activities.memory

import org.teslasoft.assistant.preferences.memory.MemoryTransfer
import android.content.Intent
import android.view.View
import android.widget.PopupMenu
import android.widget.Toast
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.CardSections
import org.teslasoft.assistant.preferences.memory.CardType
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryScopeGrouping
import org.teslasoft.assistant.preferences.memory.MemoryDeleteAction
import org.teslasoft.assistant.preferences.memory.MemoryDeleteRules
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.PendingMatchLoader
import org.teslasoft.assistant.preferences.memory.PendingMatchPresentation
import org.teslasoft.assistant.ui.adapters.memory.PendingMatchText
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.ui.adapters.memory.MemoryRow
import org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter

/**
 * The memory browser/editor: search (semantic when a model is installed, plus
 * a text scan), add, edit, protect/unprotect, archive/restore, delete
 * (user-only, Material confirm), and a per-memory change-log view. Every store
 * read/write runs off the main thread; failures degrade to a toast. This is
 * the single GLOBAL browser over all scopes and types; it can also be opened
 * pre-filtered to a companion / world / campaign / roleplay character (each
 * of those pages passes its id so the list and its "new memory" are confined
 * to that scope).
 *
 * The header filter opens the Memory Filters slide-out ([MemoryFilterPanelActivity]). All filter state lives in
 * [MemoryBrowserFilterState] so the panel edits it directly; the browser
 * reloads on resume and reflects the changes. Sort and Source are single-
 * value, everything else is multi-select. Status defaults to just "active".
 */
class MemoryBrowserActivity : MemoryScreenActivity() {

    /** Distinct tags across the loaded set, for the filter panel's Tags picker. */
    @Volatile private var availableTags: List<String> = emptyList()

    /** Distinct scopes / types present in the loaded set, so the filter panel
     *  can mark options that don't exist here as unavailable (owner ruling,
     *  Aug 3 2026 — an absent scope/type shows greyed and can't be picked). */
    @Volatile private var availableScopes: Set<String> = emptySet()
    @Volatile private var availableTypes: Set<String> = emptySet()
    @Volatile private var typeOptions: List<Pair<String, String>> = emptyList()

    /** Scope total before search and filters. */
    private class BrowserRows(
        rows: List<MemoryRow>,
        val total: Int,
        val imported: Int,
        val deferred: Set<String>,
        val deferredOnly: Boolean
    ) : List<MemoryRow> by rows

    private var results = BrowserRows(emptyList(), 0, 0, emptySet(), false)
    private val hasImports get() = results.imported > 0

    private val transfer = TransferDialogs(this) { reload() }
    private val bulk = PendingBulk(this) {
        clearMatchCache()
        editablePending.values.forEach { it.dispose() }
        editablePending.clear()
        reload()
    }
    private var displayed = emptyList<MemoryRow>()
    @Volatile private var mode: String = MemoryBrowserViews.MEMORIES

    private var presetCompanionId: String? = null
    private var presetWorldId: String? = null
    private var presetCampaignId: String? = null
    private var presetRoleplayCharacterId: String? = null
    private lateinit var memorySelection: MemorySelectionController
    private val pickingMemories: Boolean
        get() = intent.getBooleanExtra(MemorySelectionContract.EXTRA_SELECT, false)

    private var titleOverride: String? = null

    /** Per-draft Possible Match state for the pending cards (Step 1.5), keyed by
     *  draft id. Computed lazily on first bind and kept for the current Memory
     *  Browser session so scrolling never recomputes; cleared when the library
     *  changes (a save/discard/edit or a return from Review) so it can never go
     *  stale. Keyed by draft id — never by view — so a recycled card is always
     *  re-bound from current data and a late result can't touch the wrong card. */
    private val matchState = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /** Stage 6C: the closest related memory for each conflicting pending card,
     *  cached and cleared with [matchState]. */
    private val relatedPreviews = java.util.concurrent.ConcurrentHashMap<String, PendingMatchText.CardPreview>()

    /** Bumped whenever the match cache is cleared, so a check that started
     *  before a library change can never write its stale result back. */
    @Volatile private var matchGeneration = 0

    /** Stage 6C: the list position saved when Review was opened, restored
     *  once when the list is shown again (first visible row, its top offset). */
    private var returnPosition: Pair<Int, Int>? = null
    private var currentAdapter: MemoryRowAdapter? = null
    private val editablePending = LinkedHashMap<String, PendingReviewCard>()
    private val pendingRawDates = android.os.Bundle()
    internal fun consumePendingRawDate(id: String): String? {
        if (!pendingRawDates.containsKey(id)) return null
        val raw = pendingRawDates.getString(id)
        pendingRawDates.remove(id)
        return raw
    }
    internal fun clearPendingRawDate(id: String) { pendingRawDates.remove(id) }
    private var expandedBodySource: android.widget.EditText? = null
    private var syncingExpandedBody = false
    private val expandedBackCallback = object : androidx.activity.OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = closeExpandedPendingBody()
    }
    override fun editablePendingCard(row: MemoryRow, parent: android.view.ViewGroup?): View =
        editablePending.getOrPut(row.id) { PendingReviewCard(this,row.id,chatId,parent) { reload() } }.view.apply {
            findViewById<android.widget.TextView>(R.id.pending_heading).text = row.processingLabel
        }

    internal fun openExpandedPendingBody(source: android.widget.EditText) {
        val panel = findViewById<View>(R.id.panel_pending_expanded) ?: return
        val expanded = findViewById<android.widget.EditText>(R.id.field_pending_expanded) ?: return
        val start = source.selectionStart
        val end = source.selectionEnd
        expandedBodySource = source
        syncingExpandedBody = true
        expanded.setText(source.text)
        val length = expanded.text?.length ?: 0
        if (start in 0..length && end in 0..length) expanded.setSelection(start, end)
        syncingExpandedBody = false
        panel.visibility = View.VISIBLE
        memoryListView()?.visibility = View.INVISIBLE
        expandedBackCallback.isEnabled = true
        expanded.requestFocus()
        getSystemService(android.view.inputmethod.InputMethodManager::class.java)
            ?.showSoftInput(expanded, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
    }

    internal fun closeExpandedPendingBody() {
        val panel = findViewById<View>(R.id.panel_pending_expanded) ?: return
        val expanded = findViewById<android.widget.EditText>(R.id.field_pending_expanded) ?: return
        val source = expandedBodySource
        if (source != null) {
            val start = expanded.selectionStart
            val end = expanded.selectionEnd
            val length = source.text?.length ?: 0
            if (start in 0..length && end in 0..length) source.setSelection(start, end)
            if (source.isAttachedToWindow) source.requestFocus()
        }
        expandedBodySource = null
        expandedBackCallback.isEnabled = false
        panel.visibility = View.GONE
        memoryListView()?.visibility = View.VISIBLE
    }

    override fun onDestroy() {
        expandedBodySource = null
        editablePending.values.forEach { it.dispose() }
        super.onDestroy()
    }

    /** Set when launching a screen that may change the library (the editor, the
     *  Review screen), so the match cache is refreshed on return. */
    private var invalidateMatchesOnResume = false

    override fun screenTitle(): String = titleOverride ?: getString(R.string.title_memories)
    override fun showSearch(): Boolean = true
    override fun contentLayoutRes(): Int = R.layout.activity_memory_browser
    override fun searchCollapsible(): Boolean = true
    override fun actionIcon(): Int = R.drawable.ic_add
    override fun actionLabel(): String = getString(R.string.btn_new_memory)
    override fun onActionClick() {
        if (mode != MemoryBrowserViews.PENDING) return onAddClick()
        val eligible = if (results.deferredOnly) displayed else displayed.filterNot { it.id in results.deferred }
        bulk.menu(findViewById(R.id.btn_action), eligible, hasImports) { transfer.choose() }
    }

    override fun showFilterBar(): Boolean = false
    override fun showFilterButton(): Boolean = true

    override fun onFilterButtonClick() {
        val intent = Intent(this, MemoryFilterPanelActivity::class.java)
            .putExtra("chatId", chatId)
            .putExtra("pendingFilter",mode == MemoryBrowserViews.PENDING)
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TAGS, availableTags.toTypedArray())
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_SCOPES, availableScopes.toTypedArray())
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TYPES, availableTypes.toTypedArray())
            .putExtra(MemoryFilterPanelActivity.EXTRA_TYPE_OPTION_IDS, typeOptions.map { it.first }.toTypedArray())
            .putExtra(MemoryFilterPanelActivity.EXTRA_TYPE_OPTION_NAMES, typeOptions.map { it.second }.toTypedArray())
        startActivity(intent)
        // Pair with the panel's slide-out on close so the transition matches.
        @Suppress("DEPRECATION")
        if (!usesSettingsPageMotion) overridePendingTransition(R.anim.slide_in_right, R.anim.anim_hold)
    }

    override fun showModeToggle(): Boolean = true

    // Choosing memories to attach lists only memories in use: nothing
    // pending or archived can be sent to the AI.
    override fun viewOptions(): List<ScreenView> =
        if (pickingMemories) {
            listOf(ScreenView(MemoryBrowserViews.MEMORIES, getString(R.string.mem_mode_memories)))
        } else listOf(
            ScreenView(MemoryBrowserViews.MEMORIES, getString(R.string.mem_mode_memories)),
            ScreenView(MemoryBrowserViews.PENDING, getString(R.string.memory_browser_pending)),
            ScreenView(MemoryBrowserViews.ARCHIVED, getString(R.string.memory_browser_archived))
        )

    override fun onModeSelected(mode: String) {
        if (pickingMemories || this.mode == mode) return
        if (expandedBodySource != null) closeExpandedPendingBody()
        this.mode = mode
        returnPosition = null
        displayed = emptyList()
        updateBrowserTools()
        // Keep the shared filter state coherent for the entry points that
        // read it (the Memory Assistant's View Pending Memories link writes
        // status={draft} to open this view pre-switched).
        MemoryBrowserFilterState.status.clear()
        MemoryBrowserFilterState.status.add(MemoryBrowserViews.statusFor(mode))
        updateModeToggle(mode, null)
        reload()
    }

    override fun onRowsRendered() {
        memoryListView()?.let { list ->
            list.divider = android.graphics.drawable.ColorDrawable(android.graphics.Color.TRANSPARENT)
            list.dividerHeight = if (mode == MemoryBrowserViews.PENDING)
                resources.getDimensionPixelSize(R.dimen.pending_memory_separation) else 0
        }
        updateModeToggle(mode, null)
        updateBrowserTools()
        returnPosition?.let { (index, top) ->
            returnPosition = null
            memoryListView()?.let { list ->
                val count = list.adapter?.count ?: 0
                if (count > 0) list.setSelectionFromTop(index.coerceIn(0, count - 1), top)
            }
        }
    }

    private fun pendingCountLine(): String = when {
        hasImports -> getString(R.string.pending_breakdown, results.total, results.total - results.imported, results.imported)
        results.total == 1 -> getString(R.string.mem_pending_count_one)
        else -> getString(R.string.mem_pending_count_many, results.total)
    }

    private fun updateBrowserTools() {
        val pending = mode == MemoryBrowserViews.PENDING
        findViewById<View>(R.id.btn_icon_legend).visibility = if (pending) View.GONE else View.VISIBLE
        findViewById<android.widget.ImageButton>(R.id.btn_action).apply {
            setImageResource(if (pending) R.drawable.ic_more_vert else R.drawable.ic_add)
            contentDescription = if (pending) getString(R.string.chat_selection_more) else actionLabel()
            tooltipText = contentDescription
        }
        findViewById<View>(R.id.btn_pending_info).visibility = if (pending) View.VISIBLE else View.GONE
        val hint = findViewById<android.widget.TextView>(R.id.pending_hint)
        if (!pending) hint.visibility = View.GONE
        if (hint.visibility == View.VISIBLE) hint.text = pendingCountLine()

        // Archived keeps its existing tools below the header. Move the same
        // controls so the search listener and filter badge stay in sync.
        val tools = findViewById<View>(R.id.browser_tools)
        val slot = findViewById<android.widget.FrameLayout>(
            if (mode == MemoryBrowserViews.ARCHIVED) R.id.archive_tools else R.id.header_tools
        )
        if (tools.parent !== slot) {
            (tools.parent as android.view.ViewGroup).removeView(tools)
            slot.addView(tools)
        }
        val f = MemoryBrowserFilterState
        val count = listOf(!isScoped() && f.scope.isNotEmpty(),
            !isScoped() && f.roleplayTarget != org.teslasoft.assistant.preferences.memory.MemoryTargetRules.FILTER_ALL,
            f.type.isNotEmpty(),
            f.importance.isNotEmpty(), f.tags.isNotEmpty(),
            if (pending) f.pendingSource != "all" else f.source != "all",
            mode == MemoryBrowserViews.MEMORIES && f.superseded != "hide").count { it } +
            f.dates.count { pending || it.kind != DateKind.PROCESSED }
        findViewById<android.widget.TextView>(R.id.count_memory_filters).apply {
            text = count.toString()
            visibility = if (count == 0) View.GONE else View.VISIBLE
        }
        findViewById<android.widget.ImageButton>(R.id.btn_filter).apply {
            setImageResource(R.drawable.ic_memory_list_filter)
            contentDescription = getString(R.string.mem_filter_open) + if (count == 0) "" else " ($count)"
        }
    }

    // Keep the companion navigation available for a future entry point.
    override fun secondaryActionIcon(): Int? = null
    override fun secondaryActionLabel(): String? = getString(R.string.mem_comp_title)
    override fun onSecondaryActionClick() {
        startActivity(Intent(this, MemoryCompanionsActivity::class.java).putExtra("chatId", chatId))
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
            val hint = findViewById<View>(R.id.pending_hint)
            if (hint.visibility == View.VISIBLE) {
                if (!isTouchInside(findViewById(R.id.btn_pending_info), event)) hint.visibility = View.GONE
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun isScoped(): Boolean =
        presetCompanionId != null || presetWorldId != null ||
            presetCampaignId != null || presetRoleplayCharacterId != null

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        savedInstanceState?.getBundle("pendingRawDates")?.let { pendingRawDates.putAll(it) }
        memorySelection = MemorySelectionController(this, savedInstanceState) {
            currentAdapter?.setSelectedMemoryIds(memorySelection.ids())
        }
        presetCompanionId = intent.getStringExtra("companionId")
        presetWorldId = intent.getStringExtra("worldId")
        presetCampaignId = intent.getStringExtra("campaignId")
        presetRoleplayCharacterId = intent.getStringExtra("roleplayCharacterId")
        titleOverride = intent.getStringExtra("screenTitle")
        // An entry point that wrote status={draft} (the Memory Assistant's
        // View Pending Memories link) opens straight into Pending view.
        mode = if (pickingMemories) MemoryBrowserViews.MEMORIES
            else MemoryBrowserViews.viewFor(MemoryBrowserFilterState.status)
        super.onCreate(savedInstanceState)
        org.teslasoft.assistant.ui.util.ScreenChrome.apply(this, findViewById(R.id.action_bar), null)
        // The shared scaffold tints solid button backgrounds. Keep only the
        // borderless pressed feedback for this header.
        findViewById<View>(R.id.btn_back).backgroundTintList = null
        findViewById<View>(R.id.btn_action).backgroundTintList = null
        memorySelection.bind()
        findViewById<View>(R.id.activity_title).visibility = if (pickingMemories) View.VISIBLE else View.GONE
        findViewById<View>(R.id.btn_pending_info).setOnClickListener {
            findViewById<android.widget.TextView>(R.id.pending_hint).apply {
                text = pendingCountLine()
                visibility = if (visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        updateModeToggle(mode, null)
        findViewById<android.widget.ImageButton>(R.id.btn_icon_legend).apply {
            visibility = View.VISIBLE
            setOnClickListener { showIconLegend() }
        }
        onBackPressedDispatcher.addCallback(this, expandedBackCallback)
        findViewById<android.widget.EditText>(R.id.field_pending_expanded)?.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: android.text.Editable?) {
                val source = expandedBodySource ?: return
                if (syncingExpandedBody) return
                syncingExpandedBody = true
                if (source.text.toString() != s.toString()) source.setText(s)
                syncingExpandedBody = false
            }
        })
        findViewById<View>(R.id.btn_collapse_pending_expanded)?.setOnClickListener {
            closeExpandedPendingBody()
        }
        updateBrowserTools()
    }

    private fun showIconLegend() {
        val builder = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
        val content = layoutInflater.cloneInContext(builder.context)
            .inflate(R.layout.dialog_memory_icon_legend, null)
        val dialog = builder.setTitle(R.string.memory_browser_icon_legend)
            .setView(content).create()
        content.findViewById<View>(R.id.btn_legend_okay).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    private fun showEmbeddingWarning() {
        val builder = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
        val actions = layoutInflater.cloneInContext(builder.context)
            .inflate(R.layout.dialog_memory_embedding_warning, null)
        val dialog = builder.setMessage(R.string.lore_no_model_reminder).setView(actions).create()
        actions.findViewById<View>(R.id.btn_embedding_add).setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, org.teslasoft.assistant.ui.activities.EmbeddingModelActivity::class.java))
        }
        actions.findViewById<View>(R.id.btn_embedding_okay).setOnClickListener { dialog.dismiss() }
        dialog.show()
    }

    override fun onResume() {
        // Refresh the match cache after a screen that may have changed the
        // library, so a returning pending card re-checks against current state.
        if (invalidateMatchesOnResume) {
            clearMatchCache()
            invalidateMatchesOnResume = false
        }
        super.onResume()
        editablePending.values.forEach { it.refresh() }
        findViewById<android.widget.ImageButton>(R.id.btn_embedding_warning).apply {
            visibility = if (EmbeddingModelStorage.activeModel(this@MemoryBrowserActivity) == null) View.VISIBLE else View.GONE
            setOnClickListener { showEmbeddingWarning() }
        }
    }

    /* ------------------------------ data ------------------------------ */

    override fun loadRows(query: String): List<MemoryRow> {
        if (!MemoryStore.isProvisioned(this)) return emptyList()
        val store = MemoryStore.getInstance(this)

        // Fetch the base set (all statuses), then apply the filters/sort in
        // memory — the browser is global over all scopes and types, and a
        // scoped door pre-narrows to one target while the filters still apply.
        val viewMode = mode
        val base: List<MemoryRecord> = when {
            presetCompanionId != null -> store.memoriesForCompanion(presetCompanionId!!, true)
            presetWorldId != null -> store.memoriesForWorld(presetWorldId!!, true)
            presetCampaignId != null -> store.memoriesForCampaign(presetCampaignId!!, true)
            presetRoleplayCharacterId != null ->
                store.memoriesForRoleplayCharacter(presetRoleplayCharacterId!!, true)
            viewMode == MemoryBrowserViews.PENDING -> store.draftMemories()
            else -> store.browseMemories(null, true, 1000)
        }
        availableTags = base.flatMap { parseTags(it.tagsJson) }.distinct().sortedBy { it.lowercase() }
        availableScopes = base.map { it.scope }.toSet()
        // The filter is keyed on the user-owned Type id (§5); No Type is not a
        // filter option. The full current Type list rides along so the panel
        // can label ids with their live names.
        availableTypes = base.mapNotNull { it.typeId }.toSet()
        typeOptions = store.getMemoryTypes().map { it.typeId to it.name }


        val f = MemoryBrowserFilterState
        val q = query.trim().lowercase()
        var list = base
        // Optional titles are browser labels; text search can find them too.
        if (q.isNotEmpty()) list = list.filter { (it.content.lowercase().contains(q) || it.title.lowercase().contains(q)) }
        if (!isScoped() && f.scope.isNotEmpty()) list = list.filter { it.scope in f.scope }
        if (!isScoped() && f.roleplayTarget != org.teslasoft.assistant.preferences.memory.MemoryTargetRules.FILTER_ALL) {
            list = list.filter { org.teslasoft.assistant.preferences.memory.MemoryTargetRules.matchesTargetLinkFilter(it, f.roleplayTarget) }
        }
        if (f.type.isNotEmpty()) list = list.filter { it.typeId in f.type }
        // Memory Importance filter: match the memory's stored importance,
        // clamped to the signed scale, against the chosen values. Independent
        // of the master toggle so the user can audit ratings even while
        // importance is not affecting ranking.
        if (f.importance.isNotEmpty()) {
            list = list.filter { it.importance.coerceIn(-2, 3).toString() in f.importance }
        }
        // The view dropdown decides which statuses are listed (memory plan
        // Phase 2); within Memories the Superseded Memories filter (owner
        // ruling, Aug 3 2026) decides whether old versions show.
        val superseded = MemoryBrowserFilterState.superseded
        list = list.filter { MemoryBrowserViews.lists(viewMode, it.status, superseded) }
        val pendingView = viewMode == MemoryBrowserViews.PENDING
        val stamps = if (pendingView) MemoryTransfer.stamps(store) else emptyMap()
        val deferred = if (pendingView) PendingDeferrals.read(store) else emptySet()
        val pendingSource = f.pendingSource
        val drafts = if (pendingView) base.filter { it.status == "draft" } else emptyList()
        val imported = drafts.count { stamps[it.memoryId]?.imported == true }
        val ranges = f.dates.groupBy { it.kind }
        ranges[DateKind.CREATED]?.let { filters ->
            val zone = java.time.ZoneId.systemDefault()
            list = list.filter { memory ->
                val day = runCatching { java.time.Instant.parse(memory.createdAt).atZone(zone).toLocalDate() }.getOrNull()
                filters.any { it.contains(day) }
            }
        }
        ranges[DateKind.IMPORTANT]?.let { filters ->
            val reviews = org.teslasoft.assistant.preferences.memory.PendingReviewStorage(store)
            list = list.filter { memory ->
                val current = if (memory.status == "draft") reviews.read(memory.memoryId)?.edited ?: memory else memory
                filters.any { it.includes(current.importantDate) }
            }
        }
        if (pendingView) {
            list = list.filter { memory ->
                when (pendingSource) {
                    "deferred" -> memory.memoryId in deferred
                    "regular" -> stamps[memory.memoryId]?.imported != true
                    "import" -> stamps[memory.memoryId]?.imported == true
                    else -> true
                }
            }
            ranges[DateKind.PROCESSED]?.let { filters ->
                list = list.filter { memory -> filters.any { it.contains(stamps[memory.memoryId]?.day) } }
            }
        } else if (f.source != "all") {
            val kinds = when (f.source) {
                "import" -> "'import'"
                "learned" -> "'conversation','chat_message'"
                else -> "'user_entry'"
            }
            val ids = store.readableDatabase.rawQuery("SELECT DISTINCT memory_id FROM memory_sources WHERE kind IN ($kinds)",
                emptyArray<String>()).use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }
            list = list.filter { it.memoryId in ids }
        }
        if (f.tags.isNotEmpty()) {
            val lowered = f.tags.map { it.lowercase() }.toSet()
            list = list.filter { parseTags(it.tagsJson).any { t -> t.lowercase() in lowered } }
        }
        list = if (pendingView) {
            val byDate = compareBy<MemoryRecord> { stamps[it.memoryId]?.instant }
            val order = if (f.sort == "oldest") compareBy<MemoryRecord> { stamps[it.memoryId]?.instant == null }
                .then(byDate) else byDate.reversed()
            list.sortedWith(compareBy<MemoryRecord> { it.memoryId in deferred }.then(order))
        } else if (f.sort == "oldest") list.sortedBy { it.createdAt } else list.sortedByDescending { it.createdAt }

        val supersededDates = list.asSequence()
            .filter { it.status == "superseded" }
            .associate { it.memoryId to store.supersededAt(it.memoryId) }
        val format = java.time.format.DateTimeFormatter.ofPattern("MMM d, yyyy")
        val rows = list.map {
            val row = rowFor(it, supersededDates[it.memoryId])
            if (!pendingView) row else {
                val stamp = stamps[it.memoryId]
                val label = if (stamp?.imported == true) "Imported" else "Scanned"
                val date = stamp?.day?.format(format)
                val heading = (if (it.memoryId in deferred) "Deferred · " else "") + label + (date?.let { day -> " $day" } ?: "")
                row.copy(pendingImported = stamp?.imported == true, processingLabel = heading,
                    badge = if (row.pendingCard) row.badge else heading)
            }
        }
        return BrowserRows(rows, drafts.size, imported, deferred, pendingSource == "deferred")
    }

    // Row layout: optional title / tags / full content, with the scope image
    // above the trailing chevron. Browser settings control image/text visibility. Badge is intentionally suppressed for "active" — the Active
    // pill added visual noise on the row that meant nothing (the browser
    // filters to Active by default).
    private fun rowFor(m: MemoryRecord, supersededAt: String?): MemoryRow {
        val tags = parseTags(m.tagsJson)
        val tagsLine = if (tags.isEmpty()) null else formatTagsLine(tags)
        val pending = mode == MemoryBrowserViews.PENDING
        // In Pending and Archived every row has the view's own status, so a
        // badge would only repeat the view's name — suppressed, the same
        // reasoning as the Active badge.
        val badge = if (m.status == "active" || mode != MemoryBrowserViews.MEMORIES) null else {
            val status = statusLabel(m.status)
            MemorySupersessionPresentation.badge(
                m.status, status, supersededAt
            ) {
                MemoryDateFormatter.format(it)
            }
        }
        // Emergence scope (owner ruling, July 9 2026): a roleplay draft with
        // no world/campaign/character target carries a persistent "Needs
        // roleplay target." note and CANNOT be added to a card until the
        // user assigns a target in the editor. Nothing proposes or creates
        // worlds/campaigns automatically.
        val roleplay = MemoryScopeGrouping.isRoleplayGroup(m.scope)
        val needsTarget = roleplay &&
            m.worldIds.isEmpty() && m.campaignIds.isEmpty() && m.roleplayCharacterIds.isEmpty()
        // Step 1.5: the new Associative Memory Pending card (full memory, caution/
        // info/save/discard/Review + lazy Possible Match detection) is used for
        // the ordinary associative scopes. Roleplay-scoped drafts keep their
        // existing pending row (Accept/Delete/Edit/Add to Card + needs-target) so
        // that unrelated roleplay behavior is unchanged.
        val usePendingCard = pending && !roleplay
        // The vibe is part of the memory's text, so it follows the same
        // show-memory-text setting as the content line.
        val showText = preferences?.getShowMemoryText() != false
        val vibe = m.vibe.trim()
        return MemoryRow(
            id = m.memoryId,
            title = m.title.trim(),
            subtitle = if (showText) m.content.trim().ifEmpty { null } else null,
            vibeLine = if (showText && vibe.isNotEmpty()) getString(R.string.mem_row_vibe_fmt, vibe) else null,
            tokenInput = org.teslasoft.assistant.preferences.memory.librarian.MemoryTokenBudget.Input.from(m),
            browserCard = true,
            selectable = pickingMemories,
            tagsLine = tagsLine,
            badge = badge,
            hasAction = !pending || roleplay,
            iconRes = if (preferences?.getUseMemoryTypeImageHints() != false) iconForScope(m.scope, isOnCard(m)) else null,
            pendingActions = pending && roleplay,
            pendingCard = usePendingCard,
            importance = m.importance.coerceIn(-2, 3),
            showImportance = usePendingCard && (preferences?.getUseImportanceRatings() ?: true),
            // Owner design: roleplay memories additionally get Add to Card —
            // but only once they have a target.
            showAddToCard = pending && roleplay && !needsTarget,
            // §7 outline: an unactioned Memory Assistant placement suggestion
            // is waiting on this draft.
            outlined = pending && m.suggestedCardId != null,
            noteLine = if (needsTarget) getString(R.string.mem_unlinked_roleplay_note) else null
        )
    }

    /**
     * Whether this memory has been placed on a roleplay card.
     *
     * RESERVED / always false today: "on a card" is Phase-6 territory — the
     * card-placement flow and the memory↔card link that would back it do not
     * exist yet (card_entries has no source-memory column, memories has no
     * on-card flag). When Phase 6 adds that link, this is the ONE place to
     * teach it, and the book_5 icon lights up automatically.
     */
    private fun isOnCard(@Suppress("UNUSED_PARAMETER") m: MemoryRecord): Boolean = false

    /**
     * Pick the leading identity icon (owner icon set, July 8 2026):
     *   on a card (any roleplay scope) → book_5   [Phase-6, see isOnCard]
     *   real_life                      → person
     *   global                         → borg (its OWN icon — global is a
     *                                    distinct scope from real life: it
     *                                    crosses into roleplay, §3)
     *   companion                      → partner (two people + a heart)
     *   project                        → draft (folded-corner page)
     *   rp_character (user's RP char)   → theater comedy mask
     *   world / campaign               → public globe (roleplay, not on a card)
     *   unknown / fallback              → public globe
     *
     * The user-roleplay-character slot will get its OWN icon later; it shares
     * the comedy mask for now, so keep the branch separate from world/campaign
     * (which are the globe) — the split is already here for that day.
     */
    private fun iconForScope(scope: String?, onCard: Boolean): Int = when {
        onCard -> R.drawable.ic_mem_book
        scope == "real_life" -> R.drawable.ic_mem_person
        scope == "global" -> R.drawable.ic_mem_global
        scope == "companion" -> R.drawable.ic_mem_companion
        scope == "project" -> R.drawable.ic_mem_draft
        scope == "rp_character" -> R.drawable.ic_mem_theater
        else -> R.drawable.ic_mem_public   // world, campaign, unknown
    }

    /**
     * Format the tag list as "Communication · Technical Help · Tone" (owner
     * ruling, July 8 2026): first letter of each tag capitalised, joined by
     * a middle dot with a space each side. No hashtags.
     */
    private fun formatTagsLine(tags: List<String>): String =
        tags.joinToString("  ·  ") { capitalise(it) }

    private fun capitalise(s: String): String {
        val trimmed = s.trim()
        if (trimmed.isEmpty()) return trimmed
        return trimmed.split(" ").joinToString(" ") { w ->
            if (w.isEmpty()) w
            else w[0].uppercaseChar() + w.substring(1)
        }
    }


    private fun parseTags(tagsJson: String?): List<String> = try {
        if (tagsJson.isNullOrBlank()) emptyList() else {
            val arr = JSONArray(tagsJson)
            (0 until arr.length()).map { arr.getString(it) }
        }
    } catch (_: Exception) { emptyList() }

    private fun statusLabel(key: String) = getString(
        when (key) {
            "draft" -> R.string.mem_filter_pending
            "archived" -> R.string.mem_status_archived
            "superseded" -> R.string.mem_status_superseded
            else -> R.string.mem_status_active
        }
    )

    override fun onAddClick() {
        if (!MemoryStore.isProvisioned(this)) {
            Toast.makeText(this, R.string.memory_not_provisioned_toast, Toast.LENGTH_SHORT).show()
            return
        }
        openEditor(null)
    }

    /* ------------------------------ rows ------------------------------ */

    override fun onClick(row: MemoryRow) {
        if (pickingMemories) { memorySelection.toggle(row.id); return }
        if (row.pendingCard) return
        openEditor(row.id)
    }

    override fun onSelectionToggle(row: MemoryRow) { memorySelection.toggle(row.id) }

    override fun onSaveInstanceState(outState: android.os.Bundle) {
        memorySelection.save(outState)
        val rawDates = android.os.Bundle().apply { putAll(pendingRawDates) }
        editablePending.values.forEach { it.saveRawDateInto(rawDates) }
        if (!rawDates.isEmpty) outState.putBundle("pendingRawDates", rawDates)
        super.onSaveInstanceState(outState)
    }

    internal fun pendingMenu(
        anchor: View,
        id: String,
        approve: View,
        reject: View,
        canReset: Boolean = false,
        onReset: (() -> Unit)? = null,
        beforeMove: (() -> Unit) -> Unit
    ) {
        val deferred = id in results.deferred
        PopupMenu(this, anchor).apply {
            fun item(label: Int, button: View) {
                menu.add(label).apply {
                    isEnabled = button.isEnabled
                    setOnMenuItemClickListener {
                        if (button.isEnabled && button.isAttachedToWindow) button.performClick()
                        true
                    }
                }
            }
            item(R.string.lore_suggestion_approve, approve)
            item(R.string.pending_reject, reject)
            menu.add(if (deferred) R.string.pending_undefer else R.string.pending_defer)
                .setOnMenuItemClickListener {
                    if (anchor.isAttachedToWindow) beforeMove {
                        runOffThread {
                            PendingDeferrals.set(MemoryStore.getInstance(this@MemoryBrowserActivity), id, !deferred)
                            runOnUiThread {
                                if (!isDestroyed && !isFinishing && mode == MemoryBrowserViews.PENDING) {
                                    memoryListView()?.let { list ->
                                        // Keep the next card in place when a draft moves to the end.
                                        val first = list.firstVisiblePosition
                                        val offset = if (displayed.getOrNull(first)?.id == id) 0
                                            else (list.getChildAt(0)?.top ?: list.paddingTop) - list.paddingTop
                                        returnPosition = first to offset
                                    }
                                    reload()
                                }
                            }
                        }
                    }
                    true
                }
            if (onReset != null) {
                menu.add(R.string.btn_reset).apply {
                    isEnabled = canReset
                    setOnMenuItemClickListener {
                        if (canReset && anchor.isAttachedToWindow) onReset()
                        true
                    }
                }
            }
            show()
        }
    }

    override fun onAction(row: MemoryRow, anchor: View) {
        if (row.pendingActions) {
            val card = anchor.parent as View
            pendingMenu(anchor, row.id, card.findViewById(R.id.action_accept), card.findViewById(R.id.action_delete)) { it() }
            return
        }
        runOffThread {
            val store = MemoryStore.getInstance(this)
            val m = store.getMemory(row.id) ?: return@runOffThread
            runOnUiThread { showRowMenu(anchor, m) }
        }
    }

    // Protect/Unprotect is retired (owner ruling, July 8 2026): "protection"
    // was a handling concern, not a memory concept. Rule-like protections are
    // now ordinary Global memories; a sensitive fact keeps its care-note in
    // its own text (memories inject whole, so the note can't be sheared off).
    // The DB protection column stays dormant for backup/import compatibility.
    private fun showRowMenu(anchor: View, m: MemoryRecord) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, 1, 0, getString(R.string.action_edit))
        if (m.status == "active") {
            menu.menu.add(0, 4, 0, getString(R.string.action_archive))
        } else {
            menu.menu.add(0, 5, 0, getString(R.string.action_restore))
        }
        menu.menu.add(0, 6, 0, getString(R.string.action_history))
        // In Archived, removal is always permanent, so it says so (memory
        // plan Phase 2); elsewhere Delete follows Memory Handling Preferences.
        menu.menu.add(
            0, 7, 0,
            getString(if (m.status == "archived") R.string.memory_delete_permanently else R.string.action_delete)
        )
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> openEditor(m.memoryId)
                4 -> setStatus(m.memoryId, "archived")
                5 -> setStatus(m.memoryId, "active")
                6 -> showHistory(m.memoryId)
                7 -> deleteMemory(m)
            }
            true
        }
        menu.show()
    }

    /* ------------------------------ editor ------------------------------ */

    // The editor is a full-screen activity. A scoped browser pre-selects its
    // scope + target for a NEW memory; an existing memory carries its own
    // scope/targets, so no preset is sent. The browser reloads on resume, so
    // returning refreshes the list.
    internal fun openEditor(memoryId: String?) {
        // Editing any memory can change the library; refresh matches on return.
        invalidateMatchesOnResume = true
        val intent = Intent(this, MemoryEditorActivity::class.java)
            .putExtra("chatId", chatId)
        if (memoryId != null) {
            intent.putExtra("memoryId", memoryId)
        } else when {
            presetCompanionId != null ->
                intent.putExtra("presetScope", "companion").putExtra("presetTargetId", presetCompanionId)
            presetWorldId != null ->
                intent.putExtra("presetScope", "world").putExtra("presetTargetId", presetWorldId)
            presetCampaignId != null ->
                intent.putExtra("presetScope", "campaign").putExtra("presetTargetId", presetCampaignId)
            presetRoleplayCharacterId != null ->
                intent.putExtra("presetScope", "rp_character").putExtra("presetTargetId", presetRoleplayCharacterId)
        }
        startActivity(intent)
    }

    /* ------------------------------ actions ------------------------------ */

    /** Delete from the row menu (memory plan Phase 2, D44): an in-use memory
     *  moves to Archived without a pop-up while Delete Moves to Archived is
     *  on; otherwise the permanent-delete confirmation is shown. */
    private fun deleteMemory(m: MemoryRecord) {
        runOffThread {
            val preferences = MemoryStore.getInstance(this).getMemoryHandlingPreferences()
            when (MemoryDeleteRules.forDelete(m.status, preferences)) {
                MemoryDeleteAction.MOVE_TO_ARCHIVED -> setStatus(m.memoryId, "archived") {
                    Toast.makeText(this, R.string.memory_moved_to_archived, Toast.LENGTH_SHORT).show()
                }
                MemoryDeleteAction.CONFIRM_PERMANENT_DELETE -> runOnUiThread { confirmDelete(m) }
            }
        }
    }

    private fun setStatus(memoryId: String, status: String, onDone: (() -> Unit)? = null) {
        // The library is changing, so any cached Possible Match results may now
        // be stale — drop them; the pending cards re-check on the next bind.
        clearMatchCache()
        runOffThread {
            val store = MemoryStore.getInstance(this)
            if (status == "active") {
                val record = store.getMemory(memoryId) ?: return@runOffThread
                if (org.teslasoft.assistant.preferences.memory.MemoryTargetRules.isMissingRequiredOwner(record)) {
                    runOnUiThread { Toast.makeText(this, R.string.sharing_required, Toast.LENGTH_LONG).show() }
                    return@runOffThread
                }
                val input = org.teslasoft.assistant.ui.widgets.MemoryTokenMeter.input(record)
                if (org.teslasoft.assistant.preferences.memory.librarian.EmbeddingTokenCounter
                        .reader(this)?.measure(input)?.fits == false) {
                    runOnUiThread { MemoryLengthDialog.show(this) }
                    return@runOffThread
                }
            }
            store.setMemoryStatus(memoryId, status, getString(R.string.memory_change_status))
            if (status == "active") Librarian.getInstance(this).reindexMemory(memoryId)
            runOnUiThread {
                onDone?.invoke()
                reload()
            }
        }
    }

    /** The permanent-delete confirmation. Discarding a Pending suggestion
     *  uses [PendingDiscardDialog] with its session suppression toggle. */
    private fun confirmDelete(m: MemoryRecord, discard: Boolean = false) {
        // Titles are retired (§3.1): identify the memory by a content preview.
        val preview = m.content.substringBefore('\n').trim().take(80)
        val message = getString(R.string.memory_delete_confirm_msg, preview)
        val performDelete = {
            clearMatchCache()
            runOffThread {
                MemoryStore.getInstance(this).deleteMemory(m.memoryId)
                runOnUiThread {
                    Toast.makeText(this, R.string.memory_deleted, Toast.LENGTH_SHORT).show()
                    reload()
                }
            }
        }
        if (discard) {
            PendingDiscardDialog.show(this, message, performDelete)
            return
        }
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.memory_delete_confirm_title)
            .setMessage(message)
            .setPositiveButton(R.string.btn_delete) { _, _ -> performDelete() }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun showHistory(memoryId: String) {
        runOffThread {
            val store = MemoryStore.getInstance(this)
            val log = store.getMemoryChangeLog(memoryId)
            val recordedSupersessionAt = store.supersededAt(memoryId)
            val text = if (log.isEmpty()) getString(R.string.memory_history_empty)
            else log.joinToString("\n\n") { e ->
                val when0 = MemoryDateFormatter.format(
                    MemorySupersessionPresentation.timestamp(
                        e.action, e.at, recordedSupersessionAt
                    )
                )
                val note = if (!e.note.isNullOrBlank()) " — ${e.note}" else ""
                "• ${e.action} (${e.actor}) $when0$note"
            }
            runOnUiThread {
                MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
                    .setTitle(R.string.memory_history_title)
                    .setMessage(text)
                    .setPositiveButton(R.string.btn_ok) { _, _ -> }
                    .show()
            }
        }
    }

    /* -------------------- Step 1.5 pending cards + Possible Match -------------------- */

    // Capture the live adapter so a late match result can refresh the visible
    // cards (notifyDataSetChanged re-binds from [matchState], keyed by draft id).
    override fun buildListAdapter(rows: List<MemoryRow>): android.widget.ListAdapter {
        displayed = rows
        results = rows as? BrowserRows ?: BrowserRows(rows, 0, 0, emptySet(), false)
        memoryListView()?.itemsCanFocus = rows.any { it.pendingCard }
        val liveIds = rows.filter { it.pendingCard }.map { it.id }.toSet()
        val removed = editablePending.keys - liveIds
        removed.forEach { editablePending.remove(it)?.dispose() }
        val adapter = MemoryRowAdapter(rows, this)
        if (pickingMemories) adapter.setSelectedMemoryIds(memorySelection.ids())
        adapter.setOnRowListener(this)
        currentAdapter = adapter
        return adapter
    }

    // Lazy per-suggestion detection: a pending card asks for its state at bind;
    // the first ask starts the check (once per draft) and shows the spinner.
    override fun pendingMatchState(row: MemoryRow): Int {
        matchState[row.id]?.let { return it }
        if (matchState.putIfAbsent(row.id, MemoryRowAdapter.MATCH_LOADING) == null) {
            detectMatches(row.id)
        }
        return MemoryRowAdapter.MATCH_LOADING
    }

    private fun clearMatchCache() {
        matchGeneration++
        matchState.clear()
        relatedPreviews.clear()
    }

    private fun detectMatches(draftId: String) {
        val generation = matchGeneration
        Thread {
            var preview: PendingMatchText.CardPreview? = null
            val state = try {
                // A failure must never read as "no possible match": only an empty
                // result from a successful check is MATCH_NONE.
                val loaded = PendingMatchLoader.load(this, draftId)
                val summary = PendingMatchPresentation.summary(loaded.ordered)
                if (summary != null) {
                    preview = PendingMatchText.CardPreview(
                        summary, loaded.records.getValue(summary.closest.memoryId).content
                    )
                    MemoryRowAdapter.MATCH_CONFLICT
                } else {
                    MemoryRowAdapter.MATCH_NONE
                }
            } catch (e: Exception) {
                MemoryRowAdapter.MATCH_FAILED
            }
            if (generation != matchGeneration) return@Thread
            preview?.let { relatedPreviews[draftId] = it } ?: relatedPreviews.remove(draftId)
            matchState[draftId] = state
            runOnUiThread { currentAdapter?.notifyDataSetChanged() }
        }.start()
    }

    override fun pendingRelatedPreview(row: MemoryRow): PendingMatchText.CardPreview? = relatedPreviews[row.id]

    override fun onRelatedMatch(row: MemoryRow, memoryId: String) {
        openReview(row.id, memoryId, toAdditional = false)
    }

    override fun onAdditionalMatches(row: MemoryRow, relatedId: String) {
        openReview(row.id, relatedId, toAdditional = true)
    }

    override fun onInfo(row: MemoryRow) {
        runOffThread {
            val m = MemoryStore.getInstance(this).getMemory(row.id) ?: return@runOffThread
            runOnUiThread { MemoryInfoDialog.show(this, m) }
        }
    }

    // Approve a conflict-free suggestion through the existing safe operation
    // (activate + reindex). setStatus clears the match cache and reloads.
    override fun onSave(row: MemoryRow) {
        setStatus(row.id, "active")
    }

    // Discard removes the suggestion permanently after the Discard pop-up.
    override fun onDiscard(row: MemoryRow) {
        runOffThread {
            val m = MemoryStore.getInstance(this).getMemory(row.id) ?: return@runOffThread
            runOnUiThread { confirmDelete(m, discard = true) }
        }
    }

    override fun onReview(row: MemoryRow) {
        openReview(row.id, relatedId = null, toAdditional = false)
    }

    /** Opens Possible Match Review for [draftId] (with the exact related memory
     *  the user tapped, if any) and remembers the list position for the return. */
    private fun openReview(draftId: String, relatedId: String?, toAdditional: Boolean) {
        invalidateMatchesOnResume = true
        memoryListView()?.let { list ->
            returnPosition = list.firstVisiblePosition to (list.getChildAt(0)?.top ?: 0)
        }
        startActivity(
            Intent(this, MemoryPossibleMatchReviewActivity::class.java)
                .putExtra("chatId", chatId)
                .putExtra("draftId", draftId)
                .putExtra(MemoryPossibleMatchReviewActivity.EXTRA_RELATED_ID, relatedId)
                .putExtra(MemoryPossibleMatchReviewActivity.EXTRA_TO_ADDITIONAL, toAdditional)
        )
    }

    override fun onRetry(row: MemoryRow) {
        matchState[row.id] = MemoryRowAdapter.MATCH_LOADING
        currentAdapter?.notifyDataSetChanged()
        detectMatches(row.id)
    }

    override fun onImportance(row: MemoryRow) {
        val values = listOf(-2, -1, 0, 1, 2, 3)
        val labels = values.map { importanceLabel(it) }.toTypedArray()
        val selected = values.indexOf(row.importance.coerceIn(-2, 3)).coerceAtLeast(0)
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.mem_edit_label_importance)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                val picked = values[which]
                dialog.dismiss()
                runOffThread {
                    val store = MemoryStore.getInstance(this)
                    val memory = store.getMemory(row.id) ?: return@runOffThread
                    store.updateMemory(
                        memory.copy(importance = picked),
                        getString(R.string.memory_change_edited)
                    )
                    runOnUiThread { reload() }
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun importanceLabel(value: Int): String = getString(
        when (value.coerceIn(-2, 3)) {
            -2 -> R.string.mem_importance_minus_2
            -1 -> R.string.mem_importance_minus_1
            0 -> R.string.mem_importance_0
            1 -> R.string.mem_importance_1
            2 -> R.string.mem_importance_2
            else -> R.string.mem_importance_3
        }
    )

    /* -------------------- pending actions (owner design) -------------------- */

    // Accept → the draft becomes a regular active memory and leaves Pending.
    // Delete → the existing can't-be-undone confirm. Edit → the editor (which
    // shows Approve All As Shown for drafts). Add to Card → the link pop-up.
    override fun onPendingAction(row: MemoryRow, action: String) {
        when (action) {
            org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter.ACTION_ACCEPT ->
                setStatus(row.id, "active")
            org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter.ACTION_EDIT ->
                openEditor(row.id)
            org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter.ACTION_DELETE ->
                runOffThread {
                    val m = MemoryStore.getInstance(this).getMemory(row.id) ?: return@runOffThread
                    runOnUiThread { confirmDelete(m) }
                }
            org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter.ACTION_ADD_TO_CARD ->
                prepareAddToCard(row.id)
        }
    }

    /** One selectable lore card in the Add-to-Card dropdown. */
    private data class LoreCard(val cardType: String, val id: String, val name: String)

    private fun prepareAddToCard(memoryId: String) {
        runOffThread {
            val store = MemoryStore.getInstance(this)
            val memory = store.getMemory(memoryId) ?: return@runOffThread
            // Every live roleplay card is a valid destination; archived cards
            // aren't offered (their content is shelved).
            val cards = ArrayList<LoreCard>()
            store.getAllWorlds().filter { it.status == "active" }
                .forEach { cards.add(LoreCard(CardType.WORLD, it.worldId, it.name)) }
            store.getActiveCampaigns()
                .forEach { cards.add(LoreCard(CardType.CAMPAIGN, it.campaignId, it.name)) }
            store.getAllRoleplayCharacters().filter { it.status == "active" }
                .forEach { cards.add(LoreCard(CardType.RP_CHARACTER, it.roleplayCharacterId, it.name)) }
            store.getPartyMembers(includeArchived = false)
                .forEach { cards.add(LoreCard(CardType.PARTY_MEMBER, it.partyMemberId, it.name)) }
            runOnUiThread { showAddToCardDialog(memory, cards) }
        }
    }

    /** "Accept Memory and Link to Lore Card?" (owner wording) — the card and
     *  section dropdowns are boxed controls (5dp corners, box around the
     *  dropdown only). A Memory Assistant placement suggestion pre-selects
     *  both dropdowns; the user can change either to anything (owner: "it
     *  already shows what's suggested but they can change it"). */
    private fun showAddToCardDialog(memory: MemoryRecord, cards: List<LoreCard>) {
        val view = layoutInflater.inflate(R.layout.dialog_add_to_card, null)
        val dropCard = view.findViewById<android.widget.TextView>(R.id.dropdown_card)
        val dropSection = view.findViewById<android.widget.TextView>(R.id.dropdown_section)
        var pickedCard: LoreCard? = cards.firstOrNull {
            it.cardType == memory.suggestedCardType && it.id == memory.suggestedCardId
        }
        var pickedSection: String? = memory.suggestedSection?.takeIf { s ->
            pickedCard != null && s in CardSections.sectionsFor(pickedCard!!.cardType)
        }
        if (pickedCard != null) dropCard.text = pickedCard!!.name
        if (pickedSection != null) {
            dropSection.text = getString(CardEntryEditorActivity.sectionLabelRes(pickedSection!!))
        }

        dropCard.setOnClickListener { anchor ->
            val menu = PopupMenu(this, anchor)
            cards.forEachIndexed { i, c -> menu.menu.add(0, i, i, c.name) }
            menu.setOnMenuItemClickListener { item ->
                pickedCard = cards[item.itemId]
                dropCard.text = pickedCard!!.name
                // Sections belong to the picked card's type; reset the choice.
                pickedSection = null
                dropSection.text = getString(R.string.mem_dropdown_select)
                true
            }
            menu.show()
        }
        dropSection.setOnClickListener { anchor ->
            val card = pickedCard ?: return@setOnClickListener
            val sections = CardSections.sectionsFor(card.cardType)
            val menu = PopupMenu(this, anchor)
            sections.forEachIndexed { i, s ->
                menu.menu.add(0, i, i, getString(CardEntryEditorActivity.sectionLabelRes(s)))
            }
            menu.setOnMenuItemClickListener { item ->
                pickedSection = sections[item.itemId]
                dropSection.text = getString(CardEntryEditorActivity.sectionLabelRes(pickedSection!!))
                true
            }
            menu.show()
        }

        val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.mem_add_card_title)
            .setView(view)
            .setPositiveButton(R.string.mem_pending_accept, null)
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
        // Manual click handling so an incomplete pick doesn't dismiss.
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE)?.setOnClickListener {
            val card = pickedCard ?: return@setOnClickListener
            val section = pickedSection ?: return@setOnClickListener
            dialog.dismiss()
            runOffThread {
                MemoryStore.getInstance(this)
                    .convertMemoryToCardEntry(memory.memoryId, card.cardType, card.id, section)
                runOnUiThread { reload() }
            }
        }
    }

}
