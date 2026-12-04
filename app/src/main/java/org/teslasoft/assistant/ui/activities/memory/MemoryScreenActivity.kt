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

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.view.WindowInsets
import android.widget.HorizontalScrollView
import androidx.activity.OnBackPressedCallback
import android.widget.ImageButton
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import com.google.android.material.chip.ChipGroup
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.ui.util.PromptLibrarySearch
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.chatsearch.SearchOptions
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.adapters.memory.MemoryRow
import org.teslasoft.assistant.ui.adapters.memory.MemoryRowAdapter

/**
 * Shared scaffold for every memory-manager list screen (memories, entities,
 * modes, directives, personas, roleplay characters, worlds, campaigns). It owns
 * the identical theme/insets/back-button/search plumbing so each concrete area
 * is just its data + row actions. All store reads run off the main thread
 * (SQLCipher opens aren't free) and every failure surfaces as a toast, never a
 * crash — the same contract as the rest of the memory UI.
 */
abstract class MemoryScreenActivity : SettingsPageActivity(), MemoryRowAdapter.OnRowListener {

    protected var preferences: Preferences? = null
    protected var chatId: String = ""

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var btnAction: ImageButton? = null
    private var btnActionSecondary: ImageButton? = null
    private var titleView: TextView? = null
    private var searchBar: TextInputLayout? = null
    private var fieldSearch: TextInputEditText? = null
    private var listView: ListView? = null
    private var emptyView: TextView? = null
    private var btnAdd: ExtendedFloatingActionButton? = null
    private var filterBar: HorizontalScrollView? = null
    private var filterChips: ChipGroup? = null
    private var pendingBanner: com.google.android.material.button.MaterialButton? = null
    private var btnFilter: ImageButton? = null
    private var btnSearchToggle: ImageButton? = null
    private var filteredMarker: View? = null
    private var searchBackCallback: OnBackPressedCallback? = null
    private var modeToggleContainer: View? = null
    private var viewSelector: TextView? = null
    private var shownViewKey: String? = null
    private var modePendingCount: TextView? = null

    private var librarySearch: PromptLibrarySearch? = null
    private var loadGeneration = 0
    @Volatile private var promptSearchOptions = SearchOptions()

    protected open fun promptLibrarySearch(): Boolean = false

    protected fun matchesPrompt(query: String, vararg fields: String): Boolean =
        PromptLibrarySearch.matches(query, promptSearchOptions, *fields)

    protected var searchQuery: String = ""

    /* ------------------------------ config hooks ------------------------------ */

    /** The layout to inflate. Default is the shared scaffold
     *  (search/list/FAB plus the button-aware action bar that screens with a
     *  filter/mode-toggle/secondary action need); override to
     *  activity_memory_list_simple only when a screen never uses that
     *  reserved action-button space and should get the plain
     *  Widget.App.ActionBar header instead (My Personas, Roleplay
     *  Characters, Worlds, Party Members, Campaigns, Tags all do). Any
     *  override must keep every id this class reads - ids for pieces the
     *  screen doesn't use can simply be absent; findViewById returning null
     *  for those is safe since every hook that touches them is only
     *  reachable when that screen opts in. */
    protected open fun contentLayoutRes(): Int = R.layout.activity_memory_list

    /** The bar title. */
    protected abstract fun screenTitle(): String

    /** Show the search field. Default true. */
    protected open fun showSearch(): Boolean = true

    /** The search field stays hidden until the search icon on the tools line
     *  opens it (the memory browser). Default false: always shown. */
    protected open fun searchCollapsible(): Boolean = false

    /** FAB label, or null to hide the "add" button (read-only screens). */
    protected open fun addButtonText(): String? = null

    /** Bar action icon (e.g. a filter or teardown), or null to hide it. */
    protected open fun actionIcon(): Int? = null

    /** Accessible label / tooltip for the bar action, or null to keep the default. */
    protected open fun actionLabel(): String? = null

    /** Optional second bar action, left of the primary one (e.g. the browser's
     *  Companions link), or null to hide it. */
    protected open fun secondaryActionIcon(): Int? = null

    /** Accessible label / tooltip for the secondary action, or null. */
    protected open fun secondaryActionLabel(): String? = null

    /** Load the rows for [query] — runs on a worker thread. */
    protected abstract fun loadRows(query: String): List<MemoryRow>

    /** Show the filter/sort chip row (legacy Stage 2.3). Replaced by the
     *  slide-out Memory Filters panel; kept for other list screens that may
     *  still want a chip bar. The browser no longer opts in. */
    protected open fun showFilterBar(): Boolean = false

    /** Show the three-dots (vertical) filter button on the right of the search
     *  bar. Only the memory browser opts in today; when pressed it delegates
     *  to [onFilterButtonClick]. */
    protected open fun showFilterButton(): Boolean = false

    /** Called when the three-dots filter button is tapped. Default no-op so
     *  screens without a filter panel don't need to override anything. */
    protected open fun onFilterButtonClick() {}

    /** Populate the filter chip row — called once the bar is shown, and again
     *  by the screen after a filter changes. */
    protected open fun renderFilterBar() {}

    /** The filter chip row, for screens that populate it. */
    protected fun filterChipGroup(): ChipGroup? = filterChips

    /** Called on the UI thread after each list load, so a screen can refresh
     *  chrome that depends on the data (e.g. the browser's Pending banner). */
    protected open fun onRowsRendered() {}

    /** The memory list, for a screen that restores its scroll position. */
    protected fun memoryListView(): ListView? = listView

    /** One view offered by the view dropdown on the tools line. */
    protected data class ScreenView(val key: String, val label: String)

    /** Opt into the tools line's view dropdown (memory plan Phase 2: one
     *  dropdown for Memories, Pending and Archived). Only the memory browser
     *  uses it. */
    protected open fun showModeToggle(): Boolean = false

    /** The views the dropdown offers, in order. With fewer than two there is
     *  nothing to choose, so the dropdown is hidden. */
    protected open fun viewOptions(): List<ScreenView> = emptyList()

    /** Called when the user picks a view from the dropdown, by its key. */
    protected open fun onModeSelected(mode: String) {}

    /** Show [mode]'s view in the dropdown and refresh the count line beneath
     *  it (null hides the count — it never shows when nothing is pending). */
    protected fun updateModeToggle(mode: String, pendingCountLine: String?) {
        val selector = viewSelector
        val views = viewOptions()
        if (selector != null) {
            if (views.size < 2) {
                selector.visibility = View.GONE
            } else {
                selector.visibility = View.VISIBLE
                val current = views.firstOrNull { it.key == mode } ?: views.first()
                if (shownViewKey != current.key) {
                    shownViewKey = current.key
                    selector.text = current.label
                    AppDropdown.sizeToOptions(selector, views.map { it.label }) {
                        (selector.parent as? View)?.width ?: 0
                    }
                }
            }
        }
        if (pendingCountLine == null) {
            modePendingCount?.visibility = View.GONE
        } else {
            modePendingCount?.visibility = View.VISIBLE
            modePendingCount?.text = pendingCountLine
        }
    }

    private fun openViewSelector(anchor: TextView) {
        val views = viewOptions()
        if (views.size < 2) return
        val selected = views.indexOfFirst { it.key == shownViewKey }
        AppDropdown.show(anchor, views.map { it.label }, selected) { index ->
            onModeSelected(views[index].key)
        }
    }

    /** Show or hide the pinned Pending-memories banner (Stage 2.4). */
    protected fun setPendingBanner(text: String?, onClick: (() -> Unit)?) {
        if (text == null) {
            pendingBanner?.visibility = View.GONE
        } else {
            pendingBanner?.visibility = View.VISIBLE
            pendingBanner?.text = text
            pendingBanner?.setOnClickListener { onClick?.invoke() }
        }
    }

    /** Show the filtered icon after the view dropdown while filters narrow
     *  the current view. */
    protected fun setFilteredMarker(shown: Boolean) {
        filteredMarker?.visibility = if (shown) View.VISIBLE else View.GONE
    }

    /* ------------------------------ collapsible search ------------------------------ */

    /** Open the search field (focused, keyboard up) or close it. Closing
     *  clears the search, so the list is never narrowed by a hidden query. */
    private fun setSearchOpen(open: Boolean) {
        val bar = searchBar ?: return
        val field = fieldSearch ?: return
        val imm = getSystemService(InputMethodManager::class.java)
        if (open) {
            bar.visibility = View.VISIBLE
            field.requestFocus()
            imm?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        } else {
            if (!field.text.isNullOrEmpty()) field.setText("")
            field.clearFocus()
            imm?.hideSoftInputFromWindow(field.windowToken, 0)
            bar.visibility = View.GONE
        }
        searchBackCallback?.isEnabled = open
    }

    /** When the screen is recreated, Android restores the search text after
     *  onCreate hid the field; reopen it (without raising the keyboard) so
     *  the list is never narrowed by a search the user cannot see. */
    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (showSearch() && searchCollapsible() && !fieldSearch?.text.isNullOrEmpty()) {
            searchBar?.visibility = View.VISIBLE
            searchBackCallback?.isEnabled = true
        }
    }

    /** A tap anywhere outside an open, empty search field closes it. A field
     *  with text stays open so the user can see why the list is narrowed. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && searchCollapsible()) {
            val bar = searchBar
            if (bar != null && bar.visibility == View.VISIBLE && fieldSearch?.text.isNullOrEmpty() &&
                !isTouchInside(bar, ev) && btnSearchToggle?.let { isTouchInside(it, ev) } != true
            ) {
                setSearchOpen(false)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun isTouchInside(view: View, ev: MotionEvent): Boolean {
        val location = IntArray(2)
        view.getLocationOnScreen(location)
        val x = ev.rawX
        val y = ev.rawY
        return x >= location[0] && x < location[0] + view.width &&
            y >= location[1] && y < location[1] + view.height
    }

    /* ------------------------------ event hooks ------------------------------ */

    protected open fun onAddClick() {}
    protected open fun onActionClick() {}
    protected open fun onSecondaryActionClick() {}

    /* ------------------------------ lifecycle ------------------------------ */

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(contentLayoutRes())

        chatId = intent.extras?.getString("chatId", "") ?: ""
        preferences = Preferences.getPreferences(this, chatId)

        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        btnAction = findViewById(R.id.btn_action)
        btnActionSecondary = findViewById(R.id.btn_action_secondary)
        titleView = findViewById(R.id.activity_title)
        searchBar = findViewById(R.id.search_bar)
        if (!promptLibrarySearch()) fieldSearch = findViewById(R.id.field_search)
        listView = findViewById(R.id.list_view)
        emptyView = findViewById(R.id.empty_view)
        btnAdd = findViewById(R.id.btn_add)
        filterBar = findViewById(R.id.filter_bar)
        filterChips = findViewById(R.id.chips_filter)
        pendingBanner = findViewById(R.id.pending_banner)
        btnFilter = findViewById(R.id.btn_filter)
        btnSearchToggle = findViewById(R.id.btn_search_toggle)
        filteredMarker = findViewById(R.id.filtered_marker)
        modeToggleContainer = findViewById(R.id.mode_toggle_container)
        viewSelector = findViewById(R.id.view_selector)
        modePendingCount = findViewById(R.id.mode_pending_count)

        if (showModeToggle()) {
            modeToggleContainer?.visibility = View.VISIBLE
            viewSelector?.setOnClickListener { openViewSelector(it as TextView) }
        }

        titleView?.text = screenTitle()

        applyTheme()

        btnBack?.setOnClickListener { finish() }

        if (promptLibrarySearch()) {
            librarySearch = PromptLibrarySearch(this, savedInstanceState) {
                searchQuery = librarySearch?.query.orEmpty()
                reload()
            }
            searchQuery = librarySearch?.query.orEmpty()
        } else if (showSearch()) {
            fieldSearch?.doAfterTextChanged {
                searchQuery = it?.toString() ?: ""
                reload()
            }
            if (searchCollapsible()) {
                searchBar?.visibility = View.GONE
                btnSearchToggle?.setOnClickListener { setSearchOpen(searchBar?.visibility != View.VISIBLE) }
                val callback = object : OnBackPressedCallback(false) {
                    override fun handleOnBackPressed() = setSearchOpen(false)
                }
                onBackPressedDispatcher.addCallback(this, callback)
                searchBackCallback = callback
            }
        } else {
            searchBar?.visibility = View.GONE
        }

        val addText = addButtonText()
        if (addText != null) {
            btnAdd?.visibility = View.VISIBLE
            btnAdd?.text = addText
            btnAdd?.setOnClickListener { onAddClick() }
        }

        val icon = actionIcon()
        if (icon != null) {
            btnAction?.visibility = View.VISIBLE
            btnAction?.setImageResource(icon)
            actionLabel()?.let {
                btnAction?.contentDescription = it
                btnAction?.tooltipText = it
            }
            btnAction?.setOnClickListener { onActionClick() }
        }

        val secondaryIcon = secondaryActionIcon()
        if (secondaryIcon != null) {
            btnActionSecondary?.visibility = View.VISIBLE
            btnActionSecondary?.setImageResource(secondaryIcon)
            secondaryActionLabel()?.let {
                btnActionSecondary?.contentDescription = it
                btnActionSecondary?.tooltipText = it
            }
            btnActionSecondary?.setOnClickListener { onSecondaryActionClick() }
        }

        if (showFilterBar()) {
            filterBar?.visibility = View.VISIBLE
            renderFilterBar()
        } else {
            filterBar?.visibility = View.GONE
        }

        if (showFilterButton()) {
            btnFilter?.visibility = View.VISIBLE
            btnFilter?.setOnClickListener { onFilterButtonClick() }
        } else {
            btnFilter?.visibility = View.GONE
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        librarySearch?.saveState(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    /** Reload the list off-thread, then swap the adapter on the UI thread. */
    protected fun reload() {
        val query = searchQuery
        promptSearchOptions = librarySearch?.options ?: SearchOptions()
        val generation = ++loadGeneration
        Thread {
            val rows: List<MemoryRow> = try {
                loadRows(query)
            } catch (e: org.teslasoft.assistant.preferences.backup.DatabaseDegradedException) {
                // Build Phase 3 degraded gate: the store refused to open
                // because damage is confirmed. This screen cannot function —
                // show the blocking notice with the Repair route and close.
                runOnUiThread {
                    if (!isFinishing) {
                        org.teslasoft.assistant.ui.DatabaseRecoveryFlows.showBlockedScreenDialog(this, e.type)
                    }
                }
                return@Thread
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.memory_operation_failed, e.message ?: e.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
                }
                emptyList()
            }
            runOnUiThread {
                if (generation != loadGeneration || isFinishing || isDestroyed) return@runOnUiThread
                if (promptLibrarySearch()) {
                    emptyView?.setText(if (query.isBlank()) R.string.memory_list_empty else R.string.search_no_results)
                }
                listView?.adapter = buildListAdapter(rows)
                emptyView?.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
                onRowsRendered()
            }
        }.start()
    }

    /** Builds the ListView adapter for [rows]. Defaults to [MemoryRowAdapter]
     *  (the shared card-style memory row). Screens that render the shared
     *  house row style with a leading profile picture (My Personas, Roleplay
     *  Characters) override this to return a [ProfileImageRowAdapter]; both
     *  share the same [MemoryRowAdapter.OnRowListener] contract, so the row
     *  callbacks below stay unchanged. */
    protected open fun buildListAdapter(rows: List<MemoryRow>): android.widget.ListAdapter {
        val adapter = MemoryRowAdapter(rows, this)
        adapter.setOnRowListener(this)
        return adapter
    }

    /** Off-thread store work with a uniform toast-on-failure wrapper. */
    protected fun runOffThread(work: () -> Unit) {
        Thread {
            try {
                work()
            } catch (e: org.teslasoft.assistant.preferences.backup.DatabaseDegradedException) {
                // Degraded store (Build Phase 3): a persistent dialog with the
                // repair route, never a vanishing toast.
                runOnUiThread {
                    if (!isFinishing) {
                        org.teslasoft.assistant.ui.DatabaseRecoveryFlows.showBlockedScreenDialog(this, e.type)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        getString(R.string.memory_operation_failed, e.message ?: e.javaClass.simpleName),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    /* Default row callbacks: subclasses override what they need. */
    override fun onClick(row: MemoryRow) {}
    override fun onAction(row: MemoryRow, anchor: View) {}

    /* ------------------------------ theme + insets ------------------------------ */

    @Suppress("DEPRECATION")
    private fun applyTheme() {
        val amoled = isDarkThemeEnabled() && preferences?.getAmoledPitchBlack() == true
        ThemeManager.getThemeManager().applyTheme(this, amoled)

        if (amoled) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }
            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            val tint = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = tint
            btnAction?.backgroundTintList = tint
            btnActionSecondary?.backgroundTintList = tint
        } else {
            window.setBackgroundDrawable(SurfaceColors.SURFACE_0.getColor(this).toDrawable())
            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }
            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            val tint = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = tint
            btnAction?.backgroundTintList = tint
            btnActionSecondary?.backgroundTintList = tint
        }
    }

    private fun isDarkThemeEnabled(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            actionBar?.setPadding(
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_appearance_1),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_appearance_2),
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_appearance_3)
            )
            listView?.setPadding(
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_appearance_4),
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_spacing_1),
                UiAppearance.pixels(this@MemoryScreenActivity.resources, R.dimen.preserved_runtime_memory_screen_activity_appearance_5),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
            )
        } catch (_: Exception) { /* unused */ }
    }

    private fun pxToDp(px: Int): Int = (px * resources.displayMetrics.density).toInt()
}
