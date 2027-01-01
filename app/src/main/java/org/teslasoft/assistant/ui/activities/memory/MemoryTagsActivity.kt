package org.teslasoft.assistant.ui.activities.memory

import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.core.view.isVisible
import androidx.core.view.doOnDetach
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.teslasoft.assistant.R
import org.teslasoft.assistant.theme.ThemeManager
import org.teslasoft.assistant.ui.activities.SettingsPageActivity
import org.teslasoft.assistant.ui.util.ScreenChrome

private fun List<String>.alphabetical() = distinctBy { it.lowercase() }.sortedWith(String.CASE_INSENSITIVE_ORDER)

class MemoryTagsActivity : SettingsPageActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager.getThemeManager().applyPalette(this)
        setContentView(R.layout.activity_memory_tags)
        val bar = findViewById<View>(R.id.action_bar)
        val back = findViewById<View>(R.id.btn_back)
        val list = findViewById<ListView>(R.id.tag_index)
        ScreenChrome.apply(this, bar, back)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), bar, list)
        back.setOnClickListener { finish() }
        val tags = intent.getStringArrayExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TAGS)
            .orEmpty().toList().alphabetical()
        val adapter = object : ArrayAdapter<String>(this, R.layout.view_filter_tag, tags.toMutableList()) {
            override fun areAllItemsEnabled() = false
            override fun isEnabled(position: Int) = false
        }
        list.adapter = adapter
        findViewById<EditText>(R.id.tag_query).doAfterTextChanged {
            val query = it.toString().trim()
            adapter.setNotifyOnChange(false)
            adapter.clear()
            adapter.addAll(tags.filter { tag -> tag.contains(query, ignoreCase = true) })
            adapter.notifyDataSetChanged()
            list.setSelection(0)
        }
    }
}

internal fun MemoryFilterPanelActivity.addTagEditor(root: LinearLayout, tags: List<String>) {
    val editor = layoutInflater.inflate(R.layout.view_filter_tags, root, false)
    root.addView(editor)
    val query = editor.findViewById<EditText>(R.id.tag_query)
    val add = editor.findViewById<View>(R.id.add_tag)
    val clear = editor.findViewById<View>(R.id.clear_tags)
    val chips = editor.findViewById<ChipGroup>(R.id.tag_chips)
    val hints = editor.findViewById<ListView>(R.id.tag_suggestions)
    val options = tags.alphabetical()
    val picked = MemoryBrowserFilterState.tags
    val adapter = ArrayAdapter<String>(this, R.layout.view_filter_tag, mutableListOf<String>())
    hints.adapter = adapter
    hints.setOnTouchListener { view, event ->
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN)
            view.parent.requestDisallowInterceptTouchEvent(true)
        false
    }
    val scroll = findViewById<ScrollView>(R.id.scroll)
    fun reveal() {
        if (!hints.isVisible || !query.hasFocus()) return
        hints.post {
            if (!hints.isVisible || !editor.isAttachedToWindow) return@post
            val rowHeight = (44 * resources.displayMetrics.density).toInt()
            val room = (scroll.height - scroll.paddingBottom - query.height).coerceAtLeast(rowHeight)
            val desired = minOf(room, minOf(adapter.count, 5) * rowHeight)
            if (hints.layoutParams.height != desired) {
                hints.layoutParams = hints.layoutParams.apply { height = desired }
            }
            hints.post {
                if (hints.isVisible) hints.requestRectangleOnScreen(Rect(0, -query.height, hints.width, desired))
            }
        }
    }
    val resize = View.OnLayoutChangeListener { _, _, _, _, b, _, _, _, oldB ->
        if (b != oldB && editor.isAttachedToWindow) reveal()
    }
    scroll.addOnLayoutChangeListener(resize)
    editor.doOnDetach { scroll.removeOnLayoutChangeListener(resize) }
    var staged: String? = null
    fun suggest() {
        val input = query.text.toString().trim()
        val matches = if (input.isBlank()) emptyList() else options.filter {
            it !in picked && it.contains(input, ignoreCase = true)
        }.sortedByDescending { it.startsWith(input, ignoreCase = true) }
        staged = matches.firstOrNull { it.equals(input, ignoreCase = true) }
        add.isEnabled = staged != null
        adapter.setNotifyOnChange(false)
        adapter.clear()
        adapter.addAll(matches)
        adapter.notifyDataSetChanged()
        hints.isVisible = matches.isNotEmpty() && query.hasFocus()
        hints.setSelection(0)
        reveal()
    }
    fun render() {
        chips.removeAllViews()
        for (tag in picked) {
            val chip = layoutInflater.inflate(R.layout.view_filter_chip, chips, false) as Chip
            chip.text = tag
            chip.setOnCloseIconClickListener { picked.remove(tag); render(); suggest() }
            chips.addView(chip)
        }
        clear.isVisible = picked.size > 1
    }
    query.doAfterTextChanged { suggest() }
    query.setOnFocusChangeListener { _, _ -> suggest() }
    hints.setOnItemClickListener { _, _, position, _ ->
        query.setText(adapter.getItem(position))
        query.setSelection(query.length())
        hints.isVisible = false
    }
    add.setOnClickListener {
        val tag = staged ?: return@setOnClickListener
        picked.add(tag)
        query.text.clear()
        render()
    }
    clear.setOnClickListener { picked.clear(); render(); suggest() }
    editor.findViewById<View>(R.id.browse_tags).setOnClickListener {
        startActivity(Intent(this, MemoryTagsActivity::class.java)
            .putExtra(MemoryFilterPanelActivity.EXTRA_AVAILABLE_TAGS, options.toTypedArray()))
    }
    render()
}
