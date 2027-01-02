package org.teslasoft.assistant.ui.activities.memory

import android.content.Intent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ListView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.ChipGroup
import org.json.JSONArray
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.ui.widgets.AppRemovableChip

/** Shared single-line tag input with existing-tag suggestions, free-text entry,
 * removable chips, and a browse-all-tags button opening MemoryTagsActivity. */
internal class MemoryTagEntry(
    private val root: View,
    availableTags: List<String>,
    initialTags: List<String>,
    private val changed: (List<String>) -> Unit
) {
    private val context get() = root.context
    private val query = root.findViewById<EditText>(R.id.tag_query)
    private val add = root.findViewById<View>(R.id.add_tag)
    private val browse = root.findViewById<View>(R.id.browse_tags)
    private val hints = root.findViewById<ListView>(R.id.tag_suggestions)
    private val chips = root.findViewById<ChipGroup>(R.id.tag_chips)
    private val adapter = ArrayAdapter<String>(context, R.layout.view_filter_tag, mutableListOf())
    private var options = normalizeOptions(availableTags)
    private var currentTags = initialTags.toMutableList()
    private var suppressSuggest = false

    init {
        hints.adapter = adapter
        hints.setOnTouchListener { view, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN)
                view.parent.requestDisallowInterceptTouchEvent(true)
            false
        }
        query.doAfterTextChanged {
            if (!suppressSuggest) suggest()
        }
        query.setOnFocusChangeListener { _, _ -> suggest() }
        query.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                commitTyped()
                true
            } else false
        }
        hints.setOnItemClickListener { _, _, position, _ ->
            suppressSuggest = true
            query.setText(adapter.getItem(position))
            query.setSelection(query.length())
            suppressSuggest = false
            add.isEnabled = query.text.toString().trim().isNotEmpty()
            hints.isVisible = false
        }
        add.setOnClickListener { commitTyped() }
        browse.setOnClickListener {
            context.startActivity(
                Intent(context, MemoryTagsActivity::class.java)
                    .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TAGS, options.toTypedArray())
            )
        }
        render()
        suggest()
    }

    fun tags(): List<String> = currentTags.toList()

    fun tagsJson(): String = JSONArray(currentTags).toString()

    fun setTags(values: List<String>) {
        currentTags = values.toMutableList()
        render()
        suggest()
    }

    fun setAvailableTags(values: List<String>) {
        options = normalizeOptions(values)
        suggest()
    }

    fun refreshAddEnabled() {
        add.isEnabled = query.text.toString().trim().isNotEmpty()
    }

    private fun commitTyped() {
        val text = query.text.toString().trim()
        if (text.isEmpty()) return
        if (currentTags.none { it.equals(text, ignoreCase = true) }) {
            currentTags.add(text)
            changed(currentTags.toList())
        }
        query.text.clear()
        render()
        suggest()
    }

    private fun suggest() {
        val input = query.text.toString().trim()
        add.isEnabled = input.isNotEmpty()
        val pickedLower = currentTags.map { it.lowercase() }.toSet()
        val matches = if (input.isEmpty()) emptyList() else options.filter {
            it.lowercase() !in pickedLower && it.contains(input, ignoreCase = true)
        }.sortedByDescending { it.startsWith(input, ignoreCase = true) }
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.addAll(matches)
        adapter.notifyDataSetChanged()
        val show = matches.isNotEmpty() && query.hasFocus()
        hints.isVisible = show
        if (show) {
            val rowHeight = (44 * context.resources.displayMetrics.density).toInt()
            val desired = minOf(matches.size, 5) * rowHeight
            if (hints.layoutParams.height != desired) {
                hints.layoutParams = hints.layoutParams.apply { height = desired }
            }
            hints.setSelection(0)
        }
    }

    private fun render() {
        chips.removeAllViews()
        currentTags.forEach { tag ->
            chips.addView(AppRemovableChip.create(context, chips).apply {
                text = tag
                isCloseIconVisible = true
                setOnCloseIconClickListener {
                    currentTags.remove(tag)
                    changed(currentTags.toList())
                    render()
                    suggest()
                }
            })
        }
    }

    companion object {
        private fun normalizeOptions(values: List<String>) =
            values.map { it.trim() }.filter { it.isNotEmpty() }
                .distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)

        fun parseJson(raw: String): List<String> = try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
        } catch (_: Exception) {
            emptyList()
        }

        fun loadExistingTags(store: MemoryStore): List<String> {
            val found = mutableListOf<String>()
            store.readableDatabase.rawQuery(
                "SELECT DISTINCT tags_json FROM memories WHERE tags_json IS NOT NULL AND tags_json != '' AND tags_json != '[]'",
                emptyArray()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    found.addAll(parseJson(cursor.getString(0)))
                }
            }
            return normalizeOptions(found)
        }
    }
}
