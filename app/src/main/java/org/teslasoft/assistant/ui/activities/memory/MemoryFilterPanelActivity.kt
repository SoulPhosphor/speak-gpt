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

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.R
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.util.ScreenChrome

/** Shared filter panel. Memory filters apply on selection or explicit Add.
 * Model rules keep a private working set until Apply. */
class MemoryFilterPanelActivity : SettingsPageActivity() {

    private val stagedChoices = Bundle()
    private var dateEditor: DateFilterEditor? = null

    private var actionBar: ConstraintLayout? = null
    private var btnBack: ImageButton? = null
    private var sectionsContainer: LinearLayout? = null
    private var rootView: View? = null
    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private var swipeTracking = false
    private var swipeDragging = false
    private var closingBySwipe = false
    private var velocityTracker: android.view.VelocityTracker? = null
    private val touchSlop by lazy { android.view.ViewConfiguration.get(this).scaledTouchSlop }
    private val minFlingVelocity by lazy { android.view.ViewConfiguration.get(this).scaledMinimumFlingVelocity }

    /** Tags / scopes / types that exist in the browser's current base set —
     *  supplied by the browser via intent extras so the pickers match what the
     *  user can actually see. Scope and Type options that are NOT present here
     *  render as unavailable (greyed, not selectable). */
    private var availableTags: List<String> = emptyList()
    private var availableScopes: Set<String> = emptySet()
    private var availableTypes: Set<String> = emptySet()
    private var typeOptions: List<Pair<String, String>> = emptyList()

    private val ruleMode by lazy { intent.getBooleanExtra("rules", false) }
    private val models = linkedSetOf<String>()
    private val tags = linkedSetOf<String>()
    private var status = "all"
    private var sort = "newest"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_memory_filter_panel)

        availableTags = intent.getStringArrayExtra(EXTRA_AVAILABLE_TAGS)?.toList() ?: emptyList()
        availableScopes = intent.getStringArrayExtra(EXTRA_AVAILABLE_SCOPES)?.toSet() ?: emptySet()
        availableTypes = intent.getStringArrayExtra(EXTRA_AVAILABLE_TYPES)?.toSet() ?: emptySet()
        typeOptions = (intent.getStringArrayExtra(EXTRA_TYPE_OPTION_IDS) ?: emptyArray())
            .zip(intent.getStringArrayExtra(EXTRA_TYPE_OPTION_NAMES) ?: emptyArray())

        rootView = findViewById(R.id.root)
        actionBar = findViewById(R.id.action_bar)
        btnBack = findViewById(R.id.btn_back)
        sectionsContainer = findViewById(R.id.sections)

        savedInstanceState?.getBundle("stagedChoices")?.let { stagedChoices.putAll(it) }
        if (ruleMode) {
            findViewById<TextView>(R.id.activity_title).setText(R.string.rule_filters)
            val state = savedInstanceState ?: intent.extras
            models.addAll(state?.getStringArrayList("models").orEmpty())
            tags.addAll(state?.getStringArrayList("tags").orEmpty())
            status = state?.getString("status") ?: "all"
            sort = state?.getString("sort") ?: "newest"
        }
        ScreenChrome.apply(this, actionBar, btnBack)
        ScreenChrome.fitSystemBarsAndKeyboard(rootView, actionBar, findViewById(R.id.scroll))
        btnBack?.setOnClickListener { finish() }

        findViewById<TextView>(R.id.btn_reset_filters).setOnClickListener {
            if (ruleMode) {
                models.clear()
                tags.clear()
                status = "all"
                sort = "newest"
            } else MemoryBrowserFilterState.reset()
            stagedChoices.clear()
            currentFocus?.clearFocus()
            buildSections()
            findViewById<View>(R.id.scroll).scrollTo(0, 0)
        }

        buildSections()
        dateEditor?.restore(savedInstanceState)
        if (ruleMode) findViewById<MaterialButton>(R.id.rule_apply).apply {
            visibility = View.VISIBLE
            setOnClickListener {
                setResult(RESULT_OK, android.content.Intent().putExtras(ruleState()))
                finish()
            }
        }
    }

    private fun ruleState() = Bundle().apply {
        putStringArrayList("models", ArrayList(models))
        putStringArrayList("tags", ArrayList(tags))
        putString("status", status)
        putString("sort", sort)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBundle("stagedChoices", Bundle(stagedChoices))
        dateEditor?.save(outState)
        if (ruleMode) outState.putAll(ruleState())
        super.onSaveInstanceState(outState)
    }

    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        val root = rootView ?: return super.dispatchTouchEvent(event)
        if (closingBySwipe) return true
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                resetSwipeTracker()
                swipeDownX = event.rawX
                swipeDownY = event.rawY
                swipeTracking = !isTouchInsideEditText(root, event.rawX, event.rawY)
                if (swipeTracking) {
                    velocityTracker = android.view.VelocityTracker.obtain().apply { addMovement(event) }
                }
            }
            android.view.MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(event)
                if (swipeTracking) {
                    val dx = event.rawX - swipeDownX
                    val dy = kotlin.math.abs(event.rawY - swipeDownY)
                    if (!swipeDragging) {
                        if (dy > touchSlop && dy >= kotlin.math.abs(dx)) {
                            swipeTracking = false
                        } else if (dx > touchSlop && dx > dy * 1.5f) {
                            swipeDragging = true
                            val cancel = android.view.MotionEvent.obtain(event).apply {
                                action = android.view.MotionEvent.ACTION_CANCEL
                            }
                            super.dispatchTouchEvent(cancel)
                            cancel.recycle()
                        }
                    }
                    if (swipeDragging) {
                        root.translationX = dx.coerceAtLeast(0f)
                        return true
                    }
                }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                if (swipeDragging) {
                    velocityTracker?.addMovement(event)
                    velocityTracker?.computeCurrentVelocity(1000)
                    val vx = velocityTracker?.xVelocity ?: 0f
                    val dx = event.rawX - swipeDownX
                    val width = root.width.coerceAtLeast(1)
                    val shouldClose = event.actionMasked == android.view.MotionEvent.ACTION_UP &&
                        (dx >= width * 0.28f || (dx > touchSlop && vx >= minFlingVelocity * 4f))
                    val duration = resources.getInteger(R.integer.drawer_slide_duration).toLong()
                    resetSwipeTracker()
                    if (shouldClose) {
                        closingBySwipe = true
                        val remaining = ((width - root.translationX) / width).coerceIn(0.15f, 1f)
                        root.animate()
                            .translationX(width.toFloat())
                            .setDuration((duration * remaining).toLong())
                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                            .withEndAction {
                                finish()
                                @Suppress("DEPRECATION")
                                overridePendingTransition(0, 0)
                            }
                            .start()
                    } else {
                        val moved = (root.translationX / width).coerceIn(0.15f, 1f)
                        root.animate()
                            .translationX(0f)
                            .setDuration((duration * moved).toLong())
                            .setInterpolator(android.view.animation.DecelerateInterpolator())
                            .start()
                    }
                    return true
                }
                resetSwipeTracker()
            }
            android.view.MotionEvent.ACTION_POINTER_DOWN -> {
                if (swipeDragging && root.translationX != 0f) {
                    val duration = resources.getInteger(R.integer.drawer_slide_duration).toLong()
                    val moved = (root.translationX / root.width.coerceAtLeast(1)).coerceIn(0.15f, 1f)
                    root.animate().translationX(0f).setDuration((duration * moved).toLong())
                        .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                }
                resetSwipeTracker()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private fun resetSwipeTracker() {
        swipeTracking = false
        swipeDragging = false
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun isTouchInsideEditText(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view is android.widget.EditText) {
            val location = IntArray(2)
            view.getLocationOnScreen(location)
            return rawX >= location[0] && rawX <= location[0] + view.width &&
                rawY >= location[1] && rawY <= location[1] + view.height
        }
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                if (isTouchInsideEditText(view.getChildAt(i), rawX, rawY)) return true
            }
        }
        return false
    }

    override fun onDestroy() {
        rootView?.animate()?.cancel()
        resetSwipeTracker()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    override fun finish() {
        super.finish()
        // Pair with the entry animation from the browser — slide out to the right.
        if (!closingBySwipe && !usesSettingsPageMotion) overridePendingTransition(R.anim.anim_hold, R.anim.slide_out_right)
    }

    private fun buildSections() {
        val root = sectionsContainer ?: return
        root.removeAllViews()
        if (ruleMode) {
            addDropdownSection(root, getString(R.string.mem_filter_sort), listOf(
                "newest" to getString(R.string.mem_filter_sort_newest),
                "oldest" to getString(R.string.mem_filter_sort_oldest)
            ), { sort }) { sort = it }
            fun multi(key: String, label: Int, chosen: MutableSet<String>) {
                val options = intent.getStringArrayListExtra(key + "Keys").orEmpty()
                    .zip(intent.getStringArrayListExtra(key + "Labels").orEmpty())
                addMultiDropdownSection(root, getString(label), options, options.map { it.first }.toSet(), chosen)
            }
            multi("models", R.string.model_rule_edit_label_models, models)
            multi("tags", R.string.model_rule_edit_label_tags, tags)
            addDropdownSection(root, getString(R.string.mem_filter_status), listOf(
                "all" to getString(R.string.mem_filter_all),
                "active" to getString(R.string.mem_status_active),
                "empty" to getString(R.string.rule_empty)
            ), { status }) { status = it }
            return
        }

        // Sort and Source use the canonical shared dropdown style,
        // with Source directly under Sort (owner ruling, Aug 3 2026).
        addDropdownSection(
            root, getString(R.string.mem_filter_sort),
            options = listOf(
                "newest" to getString(R.string.mem_filter_sort_newest),
                "oldest" to getString(R.string.mem_filter_sort_oldest)
            ),
            currentKey = { MemoryBrowserFilterState.sort },
            apply = { MemoryBrowserFilterState.sort = it }
        )

        if (intent.getBooleanExtra("pendingFilter",false)) {
            addPendingFilters(root)
        } else addDropdownSection(
            root, getString(R.string.mem_filter_source),
            options = listOf(
                "all" to getString(R.string.mem_filter_option_all),
                "hand" to "User Entered",
                "learned" to "Scanned",
                "import" to "Imported"
            ),
            currentKey = { MemoryBrowserFilterState.source },
            apply = { MemoryBrowserFilterState.source = it }
        )

        dateEditor = DateFilterEditor(this, root, intent.getBooleanExtra("pendingFilter", false))

        addMultiDropdownSection(
            root, getString(R.string.mem_edit_label_scope),
            options = SCOPE_KEYS.map { it to scopeLabel(it) },
            available = availableScopes,
            selection = MemoryBrowserFilterState.scope,
            stageKey = "scope"
        )

        addDropdownSection(
            root, getString(R.string.mem_filter_roleplay_target),
            options = listOf(
                org.teslasoft.assistant.preferences.memory.MemoryTargetRules.FILTER_ALL to getString(R.string.mem_filter_roleplay_target_all),
                org.teslasoft.assistant.preferences.memory.MemoryTargetRules.FILTER_UNLINKED to getString(R.string.mem_filter_roleplay_target_unlinked),
                org.teslasoft.assistant.preferences.memory.MemoryTargetRules.FILTER_LINKED to getString(R.string.mem_filter_roleplay_target_linked)
            ),
            currentKey = { MemoryBrowserFilterState.roleplayTarget },
            apply = { MemoryBrowserFilterState.roleplayTarget = it }
        )

        addMultiDropdownSection(
            root, getString(R.string.mem_edit_label_type),
            // User-owned Types (§5): options are the current Type list (id →
            // live name) passed in by the browser; nothing is hard-coded.
            options = typeOptions,
            available = availableTypes,
            selection = MemoryBrowserFilterState.type,
            stageKey = "type"
        )

        // Superseded Memories: single-value dropdown directly beneath Type
        // (owner ruling, Aug 3 2026). Hide is the default.
        addDropdownSection(
            root, getString(R.string.mem_filter_superseded),
            options = listOf(
                "hide" to getString(R.string.mem_filter_superseded_hide),
                "include" to getString(R.string.mem_filter_superseded_include),
                "only" to getString(R.string.mem_filter_superseded_only)
            ),
            currentKey = { MemoryBrowserFilterState.superseded },
            apply = { MemoryBrowserFilterState.superseded = it }
        )

        // Memory Importance: multi-select over the signed scale (owner ruling,
        // Aug 15 2026). Same canonical multi-dropdown as Scope and Type. Every
        // value is always available; the section is shown regardless of the
        // master toggle so the user can browse or audit ratings directly.
        addMultiDropdownSection(
            root, getString(R.string.mem_filter_importance),
            options = IMPORTANCE_KEYS.map { it to importanceLabel(it) },
            available = IMPORTANCE_KEYS.toSet(),
            selection = MemoryBrowserFilterState.importance,
            stageKey = "importance"
        )

        // The Status section is REMOVED (owner ruling, July 8 2026 evening):
        // the browser's Memories | Pending toggle owns the status split, so a
        // Status filter here was a duplicate. FilterState.status remains as
        // the entry-point plumbing the toggle reads.

        addTagEditor(root, availableTags)
    }

    private fun addPendingFilters(root: LinearLayout) {
        val f = MemoryBrowserFilterState
        addDropdownSection(root, "Memory Source", listOf(
            "all" to "All Memories", "regular" to "Regular Memories",
            "import" to "Imported Memories", "deferred" to "Deferred Memories"
        ), { f.pendingSource }) { f.pendingSource = it }
    }

    private fun addDropdownSection(
        root: LinearLayout,
        label: String,
        options: List<Pair<String, String>>,
        currentKey: () -> String,
        apply: (String) -> Unit
    ) {
        val row = layoutInflater.inflate(R.layout.view_memory_filter_dropdown, root, false)
        val labelView = row.findViewById<TextView>(R.id.label)
        val valueView = row.findViewById<TextView>(R.id.value)

        labelView.text = label
        valueView.text = options.firstOrNull { it.first == currentKey() }?.second ?: currentKey()

        valueView.setOnClickListener {
            val labels = options.map { it.second }
            val selectedIndex = options.indexOfFirst { it.first == currentKey() }
            AppDropdown.show(valueView, labels, selectedIndex) { index ->
                apply(options[index].first)
                valueView.text = options[index].second
            }
        }

        root.addView(row)
    }

    private fun addMultiDropdownSection(
        root: LinearLayout,
        label: String,
        options: List<Pair<String, String>>,
        available: Set<String>,
        selection: MutableSet<String>,
        stageKey: String? = null
    ) {
        val section = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val row = layoutInflater.inflate(R.layout.view_memory_filter_dropdown, section, false)
        row.findViewById<TextView>(R.id.label).text = label
        val valueView = row.findViewById<TextView>(R.id.value)
        valueView.setText(R.string.mem_dropdown_select)
        val add = row.findViewById<MaterialButton>(R.id.add_filter_choice)
        // Save stable keys only. A restored option may have been removed or
        // committed elsewhere while this activity was being recreated.
        var staged: Pair<String, String>? = null
        fun stage(choice: Pair<String, String>?) {
            val key = stageKey ?: return
            staged = choice
            if (choice == null) stagedChoices.remove(key)
            else stagedChoices.putString(key, choice.first)
            valueView.text = choice?.second ?: getString(R.string.mem_dropdown_select)
            add.isEnabled = choice != null
        }
        if (stageKey != null) {
            add.visibility = View.VISIBLE
            val saved = stagedChoices.getString(stageKey)
            stage(options.firstOrNull { it.first == saved && it.first in available && it.first !in selection })
        }

        val pills = ChipGroup(this).apply {
            chipSpacingHorizontal = dp(6)
            chipSpacingVertical = dp(4)
            isSingleLine = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(4); leftMargin = dp(8) }
        }

        fun rebuildPills() {
            pills.removeAllViews()
            for (key in selection) {
                val chipLabel = options.firstOrNull { it.first == key }?.second ?: key
                val chip = (layoutInflater.inflate(R.layout.view_filter_chip, pills, false) as Chip).apply {
                    text = chipLabel
                    setOnCloseIconClickListener {
                        // Removing a chip returns its option to the dropdown list.
                        selection.remove(key)
                        rebuildPills()
                    }
                }
                pills.addView(chip)
            }
            pills.visibility = if (selection.isEmpty()) View.GONE else View.VISIBLE
        }

        add.setOnClickListener {
            val choice = staged ?: return@setOnClickListener
            selection.add(choice.first)
            stage(null)
            rebuildPills()
        }

        valueView.setOnClickListener {
            // Only offer what is not already chosen; picking removes it from the
            // list until the chip is closed.
            val remaining = options.filter { it.first !in selection }
            if (remaining.isEmpty()) return@setOnClickListener
            AppDropdown.show(
                anchor = valueView,
                labels = remaining.map { it.second },
                selectedIndex = remaining.indexOfFirst { it.first == staged?.first },
                isOptionEnabled = { index -> remaining[index].first in available }
            ) { index ->
                if (ruleMode) {
                    selection.add(remaining[index].first)
                    rebuildPills()
                } else {
                    stage(remaining[index])
                }
            }
        }

        rebuildPills()
        section.addView(row)
        section.addView(pills)
        root.addView(section)
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /* ------------------------------ label maps ------------------------------ */

    private fun scopeLabel(key: String): String = getString(when (key) {
        "global" -> R.string.mem_scope_global
        "real_life" -> R.string.mem_scope_real_life
        "companion" -> R.string.mem_scope_companion
        "project" -> R.string.mem_scope_project
        "world" -> R.string.mem_scope_world
        "campaign" -> R.string.mem_scope_campaign
        else -> R.string.mem_scope_rp_character
    })

    // The filter keys on the clamped importance number rendered as text, so it
    // matches MemoryRecord.importance.coerceIn(-2, 3).toString() in the browser.
    private fun importanceLabel(key: String): String = getString(when (key) {
        "-2" -> R.string.mem_importance_minus_2
        "-1" -> R.string.mem_importance_minus_1
        "0" -> R.string.mem_importance_0
        "1" -> R.string.mem_importance_1
        "2" -> R.string.mem_importance_2
        else -> R.string.mem_importance_3
    })

    companion object {
        const val EXTRA_AVAILABLE_TAGS = "availableTags"
        const val EXTRA_AVAILABLE_SCOPES = "availableScopes"
        const val EXTRA_AVAILABLE_TYPES = "availableTypes"
        const val EXTRA_TYPE_OPTION_IDS = "typeOptionIds"
        const val EXTRA_TYPE_OPTION_NAMES = "typeOptionNames"

        private val SCOPE_KEYS = listOf(
            "global", "real_life", "companion", "project", "world", "campaign", "rp_character"
        )

        private val IMPORTANCE_KEYS = listOf("-2", "-1", "0", "1", "2", "3")
    }
}
