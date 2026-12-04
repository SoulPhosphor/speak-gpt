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

import org.teslasoft.assistant.ui.style.UiAppearance

import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.marginBottom
import androidx.core.view.marginRight
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.elevation.SurfaceColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.dto.LoreBook
import org.teslasoft.assistant.preferences.dto.LoreBookEntry
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.memory.LorebookSuggestionRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.adapters.LoreBookAdapter
import org.teslasoft.assistant.ui.adapters.LoreSuggestionAdapter

/**
 * Lists all lorebooks, searchable by keyword and filterable by type tag.
 * Tapping a lorebook opens its memories; the cog (or a long press) edits the
 * lorebook itself. Reached from the Lorebook tile in Characters.
 *
 * Pick mode (launched for result with "pickMode"): rows show checkboxes instead,
 * for linking books to a persona. Both the back arrow and the "Save and close"
 * button return the checked ids, so picks are never lost. Quick Settings adds
 * selection-only mode, which also hides book creation, editing, and excluded
 * Companion-linked books so the screen has one unambiguous purpose.
 */
class LoreBooksListActivity : SettingsPageActivity() {

    companion object {
        const val EXTRA_PICK_MODE = "pickMode"
        const val EXTRA_SELECTED_IDS = "selectedLoreBookIds"
        const val EXTRA_SELECTION_ONLY = "selectionOnly"
        const val EXTRA_EXCLUDED_IDS = "excludedLoreBookIds"
        /** Open straight into the Pending review of Lorebook Memory suggestions
         *  (Step 1.7) — used by the Memory Assistant's lorebook result View
         *  link. Ignored in pick mode. */
        const val EXTRA_OPEN_PENDING = "openPending"
    }

    private var btnAdd: ExtendedFloatingActionButton? = null
    private var btnBack: ImageButton? = null
    private var btnDebug: ImageButton? = null
    private var activityTitle: TextView? = null
    private var listView: ListView? = null
    private var actionBar: ConstraintLayout? = null
    private var fieldSearch: TextInputEditText? = null
    private var btnFilterTag: MaterialButton? = null
    private var filterBar: View? = null
    private var modeToggleContainer: LinearLayout? = null
    private var btnModeLorebooks: TextView? = null
    private var btnModePending: TextView? = null

    private var allBooks: ArrayList<LoreBook> = arrayListOf()
    private var list: ArrayList<LoreBook> = arrayListOf()
    private var counts: HashMap<String, Int> = hashMapOf()
    private var adapter: LoreBookAdapter? = null

    private var searchQuery: String = ""
    private var tagFilter: String = ""

    private var pickMode: Boolean = false
    private var selectionOnly: Boolean = false
    private var selectedIds: HashSet<String> = hashSetOf()
    private var excludedIds: HashSet<String> = hashSetOf()

    private var store: LoreBookStore? = null

    /** "lorebooks" (the normal book list) or "pending" (Step 1.7 lorebook
     *  suggestion review). Pending only exists while suggestions are pending. */
    private var mode: String = "lorebooks"
    private var suggestions: List<LorebookSuggestionRecord> = emptyList()
    private var suggestionAdapter: LoreSuggestionAdapter? = null

    private fun openEntries(position: Int) {
        val book = list[position]
        val intent = Intent(this, LoreBookEntriesActivity::class.java)
        intent.putExtra("lorebookId", book.id)
        intent.putExtra("lorebookName", book.name)
        startActivity(intent)
    }

    private fun openEditDialog(position: Int) {
        val book = if (position == -1) LoreBook() else list[position]
        editBookLauncher.launch(EditLoreBookActivity.createIntent(this, book, position))
    }

    private var onSelectListener: LoreBookAdapter.OnSelectListener = object : LoreBookAdapter.OnSelectListener {
        override fun onClick(position: Int) {
            openEntries(position)
        }

        override fun onSettingsClick(position: Int) {
            openEditDialog(position)
        }
    }

    /** Result from the full-screen book editor for the normal edit/create flow
     *  (the settings cog and the New-Lorebook actions). Applies the save or
     *  delete exactly as the old dialog listener did. */
    private val editBookLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        val data = result.data ?: return@registerForActivityResult
        when (EditLoreBookActivity.readResultAction(data)) {
            EditLoreBookActivity.ACTION_SAVE -> {
                val saved = store!!.saveBook(EditLoreBookActivity.readResultBook(data))
                // In pick mode a book created on the spot (position -1) is what
                // the user came to link, so it starts checked.
                if (EditLoreBookActivity.readResultPosition(data) == -1 && pickMode) {
                    selectedIds.add(saved.id)
                }
                reloadList()
            }
            EditLoreBookActivity.ACTION_DELETE -> {
                val id = EditLoreBookActivity.readResultId(data)
                if (id.isNotEmpty()) {
                    store!!.deleteBook(id)
                    // No persona may keep referencing a book that no longer exists.
                    PersonaPreferences.getPersonaPreferences(this@LoreBooksListActivity).removeLoreBookFromAllPersonas(id)
                    selectedIds.remove(id)
                }
                reloadList()
            }
        }
    }

    /* ------------------- lorebook suggestion review (Step 1.7) ------------- */

    private fun memStore(): MemoryStore = MemoryStore.getInstance(this)

    private val suggestionListener = object : LoreSuggestionAdapter.Listener {
        override fun onAssign(position: Int) = showAssignChooser(position)
        override fun onEdit(position: Int) = showEditSuggestionDialog(position)
        override fun onApprove(position: Int) = approveSuggestion(position)
        override fun onDelete(position: Int) = deleteSuggestion(position)
    }

    /** Choose the destination book for a suggestion, or create a new one
     *  through the normal full-page flow. Nothing is written to a book here —
     *  only the chosen destination is recorded. */
    private fun showAssignChooser(position: Int) {
        val s = suggestions.getOrNull(position) ?: return
        val labels = ArrayList<String>()
        for (b in allBooks) labels.add(b.name)
        labels.add(getString(R.string.lore_suggestion_create_new))
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.lore_suggestion_assign)
            .setItems(labels.toTypedArray()) { dialog, which ->
                dialog.dismiss()
                if (which == allBooks.size) {
                    openCreateBookForSuggestion(s.suggestionId)
                } else {
                    memStore().assignLorebookSuggestion(s.suggestionId, allBooks[which].id)
                    reloadList()
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    /** The suggestion whose "Create new Lorebook…" flow is in flight, so its
     *  result callback knows which suggestion to assign the new book to. */
    private var pendingSuggestionId: String = ""

    /** Create a new lore book through the normal full-page flow, then assign
     *  the just-created book as this suggestion's destination. */
    private fun openCreateBookForSuggestion(suggestionId: String) {
        pendingSuggestionId = suggestionId
        createForSuggestionLauncher.launch(EditLoreBookActivity.createIntent(this, LoreBook(), -1))
    }

    /** Result from the create-for-suggestion flow: a save writes the new book
     *  and assigns it as the suggestion's destination (a new book can't be
     *  deleted, so only the save path matters). */
    private val createForSuggestionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            val data = result.data
            if (data != null && EditLoreBookActivity.readResultAction(data) == EditLoreBookActivity.ACTION_SAVE) {
                val saved = store!!.saveBook(EditLoreBookActivity.readResultBook(data))
                if (pendingSuggestionId.isNotEmpty()) {
                    memStore().assignLorebookSuggestion(pendingSuggestionId, saved.id)
                }
            }
        }
        pendingSuggestionId = ""
        reloadList()
    }

    /** Edit a suggestion's proposed text and trigger keywords before approval.
     *  Nothing is written to a real book — only the pending suggestion. */
    private fun showEditSuggestionDialog(position: Int) {
        val s = suggestions.getOrNull(position) ?: return
        val pad = (UiAppearance.dimension(resources, R.dimen.preserved_runtime_lore_books_list_activity_dimension_2)).toInt()
        val container = LinearLayout(this).apply {
            orientation = UiAppearance.integer(this@LoreBooksListActivity, R.attr.appLoreBooksListActivityPreservedAppearance9)
            setPadding(pad, pad / 2, pad, UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_1))
        }
        val contentField = EditText(this).apply {
            setText(s.content)
            hint = getString(R.string.lore_suggestion_edit_content_hint)
            setSingleLine(false)
        }
        val triggersField = EditText(this).apply {
            setText(s.triggers.joinToString(", "))
            hint = getString(R.string.lore_suggestion_edit_triggers_hint)
            setSingleLine(true)
        }
        container.addView(contentField)
        container.addView(triggersField)
        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.lore_suggestion_edit_title)
            .setView(container)
            .setPositiveButton(R.string.btn_save) { _, _ ->
                val content = contentField.text.toString().trim()
                val triggers = triggersField.text.toString()
                    .split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (content.isNotEmpty() && triggers.isNotEmpty()) {
                    memStore().updateLorebookSuggestion(s.suggestionId, content, triggers)
                    reloadList()
                }
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    /** Approve a suggestion: write it as a new entry into the assigned book,
     *  then consume the suggestion. Requires a destination — approval never
     *  guesses a book. This flow only ever adds a new entry; it never edits or
     *  deletes existing books or entries. */
    private fun approveSuggestion(position: Int) {
        val s = suggestions.getOrNull(position) ?: return
        val bookId = s.assignedLorebookId
        if (bookId.isNullOrBlank() || store!!.getBook(bookId) == null) {
            Toast.makeText(this, R.string.lore_suggestion_needs_book, Toast.LENGTH_SHORT).show()
            showAssignChooser(position)
            return
        }
        // A lore book entry needs a short label for its management list; the
        // suggestion has no title, so derive one from its first trigger keyword
        // (falling back to a content snippet). The user can rename it later in
        // the normal entry editor.
        val label = s.triggers.firstOrNull()?.takeIf { it.isNotBlank() }
            ?: s.content.take(40).trim()
        store!!.saveEntry(
            LoreBookEntry(
                id = "",
                lorebookId = bookId,
                label = label,
                content = s.content,
                sourceText = "",
                triggers = ArrayList(s.triggers),
                enabled = true
            )
        )
        memStore().consumeLorebookSuggestion(s.suggestionId)
        reloadList()
    }

    /** Delete (reject) a suggestion so a rerun of the same conversation does
     *  not refile it. */
    private fun deleteSuggestion(position: Int) {
        val s = suggestions.getOrNull(position) ?: return
        memStore().rejectLorebookSuggestion(s.suggestionId)
        reloadList()
    }

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)

        setContentView(R.layout.activity_lorebooks_list)

        btnAdd = findViewById(R.id.btn_add)
        btnBack = findViewById(R.id.btn_back)
        btnDebug = findViewById(R.id.btn_debug)
        activityTitle = findViewById(R.id.activity_title)
        listView = findViewById(R.id.list_view)
        actionBar = findViewById(R.id.action_bar)
        fieldSearch = findViewById(R.id.field_search)
        btnFilterTag = findViewById(R.id.btn_filter_tag)
        filterBar = findViewById(R.id.filter_bar)
        modeToggleContainer = findViewById(R.id.mode_toggle_container)
        btnModeLorebooks = findViewById(R.id.btn_mode_lorebooks)
        btnModePending = findViewById(R.id.btn_mode_pending)

        pickMode = intent.getBooleanExtra(EXTRA_PICK_MODE, false)
        selectionOnly = intent.getBooleanExtra(EXTRA_SELECTION_ONLY, false)
        if (pickMode) {
            selectedIds = HashSet(intent.getStringArrayListExtra(EXTRA_SELECTED_IDS) ?: arrayListOf())
            excludedIds = HashSet(intent.getStringArrayListExtra(EXTRA_EXCLUDED_IDS) ?: arrayListOf())
            // The system back gesture also saves: leaving the picker by any
            // route returns the current selection.
            onBackPressedDispatcher.addCallback(this) { finishWithSelection() }
            activityTitle?.text = getString(R.string.title_add_lorebooks)
            btnAdd?.text = getString(R.string.btn_save_and_close)
            btnAdd?.setIconResource(R.drawable.ic_done)
            if (selectionOnly) {
                // Quick Settings is a pure chooser. Creation and editing stay
                // in Lorebook management so tapping a row has one meaning here.
                btnDebug?.visibility = View.GONE
            } else {
                // The debug button doubles as "new book" in ordinary persona
                // pick mode so books can still be created mid-pick.
                btnDebug?.setImageResource(R.drawable.ic_add)
                btnDebug?.contentDescription = getString(R.string.btn_new_lorebook)
                btnDebug?.tooltipText = getString(R.string.btn_new_lorebook)
            }
        }

        val preferences = Preferences.getPreferences(this, "")

        ThemeManager.getThemeManager().applyTheme(this, isDarkThemeEnabled() && preferences.getAmoledPitchBlack())

        if (isDarkThemeEnabled() && preferences.getAmoledPitchBlack()) {
            window.setBackgroundDrawableResource(R.color.amoled_window_background)

            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = ResourcesCompat.getColor(resources, R.color.amoled_window_background, theme)
                window.statusBarColor = ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme)
            }

            actionBar?.setBackgroundColor(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnBack?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
            btnDebug?.backgroundTintList = ColorStateList.valueOf(ResourcesCompat.getColor(resources, R.color.amoled_accent_50, theme))
        } else {
            val colorDrawable = SurfaceColors.SURFACE_0.getColor(this).toDrawable()
            window.setBackgroundDrawable(colorDrawable)

            if (Build.VERSION.SDK_INT <= 34) {
                window.navigationBarColor = SurfaceColors.SURFACE_0.getColor(this)
                window.statusBarColor = SurfaceColors.SURFACE_4.getColor(this)
            }

            actionBar?.setBackgroundColor(SurfaceColors.SURFACE_4.getColor(this))
            btnBack?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
            btnDebug?.backgroundTintList = ColorStateList.valueOf(SurfaceColors.SURFACE_4.getColor(this))
        }

        listView?.divider = null

        // Build Phase 3 degraded gate: a lorebook store with confirmed damage
        // refuses to open; this screen cannot function without it, so show
        // the blocking notice (Repair routes to the recovery flow) instead of
        // crashing on the refusal.
        if (org.teslasoft.assistant.preferences.backup.DatabaseHealthState.isDegraded(
                this, org.teslasoft.assistant.preferences.backup.BackupType.LOREBOOK)) {
            org.teslasoft.assistant.ui.DatabaseRecoveryFlows.showBlockedScreenDialog(
                this, org.teslasoft.assistant.preferences.backup.BackupType.LOREBOOK)
            return
        }

        store = LoreBookStore.getInstance(this)
        initialize()
    }

    private fun finishWithSelection() {
        val resultIntent = Intent()
        resultIntent.putStringArrayListExtra(EXTRA_SELECTED_IDS, ArrayList(selectedIds))
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun matchesFilters(book: LoreBook): Boolean {
        if (tagFilter.isNotEmpty() && !book.tag.equals(tagFilter, ignoreCase = true)) return false
        if (searchQuery.isBlank()) return true
        val q = searchQuery.trim().lowercase()
        return book.name.lowercase().contains(q) ||
                book.description.lowercase().contains(q) ||
                book.tag.lowercase().contains(q)
    }

    private fun reloadList() {
        allBooks = store!!.getAllBooks()
        counts.clear()
        for (book in allBooks) {
            counts[book.id] = store!!.getEntryCount(book.id)
        }
        // Step 1.7: pending Lorebook Memory suggestions live in the memory
        // store. The Pending mode and its split control exist only while at
        // least one is pending; never in pick mode (that is a book picker).
        suggestions = if (!pickMode && MemoryStore.isProvisioned(this))
            MemoryStore.getInstance(this).getLorebookSuggestions() else emptyList()
        if (suggestions.isEmpty() && mode == "pending") mode = "lorebooks"
        refreshModeChrome()
        if (mode == "pending") renderSuggestions() else applyFilters()
    }

    /** Show or hide the split control and the book-only chrome (search, tag
     *  filter, the New-Lorebook FAB) for the current mode. */
    private fun refreshModeChrome() {
        val showToggle = !pickMode && suggestions.isNotEmpty()
        modeToggleContainer?.visibility = if (showToggle) View.VISIBLE else View.GONE
        val pending = mode == "pending"
        filterBar?.visibility = if (pending) View.GONE else View.VISIBLE
        btnAdd?.visibility = if (pending) View.GONE else View.VISIBLE
        val selected = MaterialColors.getColor(
            btnModeLorebooks ?: return, androidx.appcompat.R.attr.colorPrimary
        )
        val unselected = UiAppearance.color(resources, theme, R.attr.appSubtleTextColor)
        btnModeLorebooks?.setTextColor(if (pending) unselected else selected)
        btnModePending?.setTextColor(if (pending) selected else unselected)
    }

    private fun setMode(newMode: String) {
        if (mode == newMode) return
        mode = newMode
        reloadList()
    }

    /** Render the pending suggestions into the shared list. */
    private fun renderSuggestions() {
        val bookNames = HashMap<String, String>()
        for (b in allBooks) bookNames[b.id] = b.name
        val a = LoreSuggestionAdapter(suggestions, bookNames, this)
        a.setListener(suggestionListener)
        suggestionAdapter = a
        listView!!.adapter = a
        a.notifyDataSetChanged()
    }

    private fun applyFilters() {
        list = ArrayList(allBooks.filter { it.id !in excludedIds && matchesFilters(it) })

        runOnUiThread {
            adapter = LoreBookAdapter(list, counts, this, pickMode, selectedIds, selectionOnly)
            adapter!!.setOnSelectListener(onSelectListener)
            listView!!.adapter = adapter
            adapter!!.notifyDataSetChanged()
        }
    }

    private fun showTagFilterChooser() {
        val tags = store!!.getAllTags()
        val labels = arrayListOf(getString(R.string.lorebook_filter_all_types))
        labels.addAll(tags)
        val current = (tags.indexOfFirst { it.equals(tagFilter, ignoreCase = true) } + 1)

        MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
            .setTitle(R.string.lorebook_filter_by_type)
            .setSingleChoiceItems(labels.toTypedArray(), current) { dialog, which ->
                tagFilter = if (which == 0) "" else tags[which - 1]
                btnFilterTag?.text = if (tagFilter.isEmpty()) getString(R.string.lorebook_filter_all_types) else tagFilter
                applyFilters()
                dialog.dismiss()
            }
            .setNegativeButton(R.string.btn_cancel) { _, _ -> }
            .show()
    }

    private fun isDarkThemeEnabled(): Boolean {
        return when (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }

    private fun initialize() {
        // Step 1.7: the Memory Assistant's lorebook result View link opens
        // straight into Pending. reloadList falls back to the book list if no
        // suggestions are actually pending, so this is safe when the queue is
        // empty.
        if (!pickMode && intent.getBooleanExtra(EXTRA_OPEN_PENDING, false)) mode = "pending"

        btnModeLorebooks?.setOnClickListener { setMode("lorebooks") }
        btnModePending?.setOnClickListener { setMode("pending") }

        reloadList()

        btnBack!!.setOnClickListener {
            if (pickMode) {
                // "Save and go back": leaving the picker never discards picks.
                finishWithSelection()
            } else {
                finish()
            }
        }

        btnDebug!!.setOnClickListener {
            if (pickMode) {
                if (!selectionOnly) openEditDialog(-1)
            } else {
                startActivity(Intent(this, LoreBookDebugActivity::class.java))
            }
        }

        btnAdd!!.setOnClickListener {
            if (pickMode) {
                finishWithSelection()
            } else {
                openEditDialog(-1)
            }
        }

        fieldSearch?.doAfterTextChanged { text ->
            searchQuery = text?.toString() ?: ""
            applyFilters()
        }

        btnFilterTag?.setOnClickListener {
            showTagFilterChooser()
        }
    }

    override fun onResume() {
        super.onResume()
        // Counts can change after editing memories in a book, so refresh on return.
        reloadList()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        adjustPaddings()
    }

    private fun adjustPaddings() {
        if (Build.VERSION.SDK_INT < 35) return
        try {
            val actionBar = findViewById<ConstraintLayout>(R.id.action_bar)
            actionBar?.setPadding(
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_2),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.statusBars()).top,
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_3),
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_4)
            )

            val list = findViewById<ListView>(R.id.list_view)
            list?.setPadding(
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_5),
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_spacing_1),
                UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_6),
                window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom
            )

            val extendedFab = findViewById<ExtendedFloatingActionButton>(R.id.btn_add)
            val params: ConstraintLayout.LayoutParams = ConstraintLayout.LayoutParams(
                ConstraintLayout.LayoutParams.WRAP_CONTENT,
                ConstraintLayout.LayoutParams.WRAP_CONTENT
            )
            params.setMargins(UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_7), UiAppearance.pixels(this@LoreBooksListActivity.resources, R.dimen.preserved_runtime_lore_books_list_activity_appearance_8), extendedFab!!.marginRight, window.decorView.rootWindowInsets.getInsets(WindowInsets.Type.navigationBars()).bottom + extendedFab!!.marginBottom)
            params.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
            params.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            extendedFab.layoutParams = params
        } catch (_: Exception) { /* unused */ }
    }

    private fun pxToDp(px: Int): Int {
        val density = resources.displayMetrics.density
        return (px * density).toInt()
    }
}
