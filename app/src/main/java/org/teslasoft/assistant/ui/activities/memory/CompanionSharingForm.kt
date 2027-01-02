package org.teslasoft.assistant.ui.activities.memory

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import com.google.android.material.chip.ChipGroup
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.CompanionSharing
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.ui.widgets.AppRemovableChip

internal object CompanionSharingForm {
    fun bind(root: View, value: CompanionSharing, names: Map<String, String>,
             owners: Collection<String>, defaults: Boolean = false, changed: (CompanionSharing) -> Unit) {
        val c = root.context
        fun text(id: Int) = root.findViewById<TextView>(id)
        fun applyChoice(newValue: CompanionSharing) {
            val next = newValue.normalized()
            changed(next)
            bind(root, next, names, owners, defaults, changed)
        }
        root.isVisible = true
        root.findViewById<View>(R.id.sharing_kind_section).isVisible = !defaults
        val kinds = listOf("history", "profile")
        val labels = listOf(R.string.sharing_history, R.string.sharing_profile).map { c.getString(it) }
        val kind = text(R.id.sharing_kind)
        val index = kinds.indexOf(value.category).coerceAtLeast(0)
        kind.text = labels[index]
        kind.setOnClickListener {
            AppDropdown.show(kind, labels, index) { applyChoice(value.copy(category = kinds[it])) }
        }
        text(R.id.sharing_description).setText(when {
            index == 1 -> R.string.sharing_profile_hint
            else -> R.string.sharing_history_hint
        })
        text(R.id.sharing_heading).setText(if (defaults) R.string.sharing_default else R.string.sharing_available)
        val modes = listOf("private", "selected", "all")
        val choices = listOf(R.string.sharing_private, R.string.sharing_selected, R.string.sharing_all).map { c.getString(it) }
        val mode = text(R.id.sharing_mode)
        val selected = modes.indexOf(value.audience).coerceAtLeast(0)
        mode.text = choices[selected]
        mode.setOnClickListener {
            AppDropdown.show(mode, choices, selected) { applyChoice(value.copy(audience = modes[it])) }
        }
        val audienceHint = listOf(R.string.sharing_private_hint,
            R.string.sharing_selected_hint, R.string.sharing_all_hint)[selected]
        text(R.id.sharing_available_subtitle).setText(if (defaults) R.string.sharing_default_hint else audienceHint)
        text(R.id.sharing_explanation).apply {
            isVisible = defaults
            if (defaults) setText(audienceHint)
        }
        root.findViewById<View>(R.id.sharing_selected_section).isVisible = selected == 1
        if (selected != 1) return

        val group = root.findViewById<ChipGroup>(R.id.sharing_chips)
        group.removeAllViews()
        val readers = value.readers - owners.toSet()
        readers.forEach { id ->
            group.addView(AppRemovableChip.create(c, group).apply {
                text = names[id] ?: c.getString(R.string.pending_review_missing_target)
                isCloseIconVisible = true
                setOnCloseIconClickListener { applyChoice(value.copy(readers = readers - id)) }
            })
        }
        val options = names.filterKeys { it !in readers && it !in owners }.entries.toList()
        val picker = text(R.id.sharing_picker)
        val add = root.findViewById<View>(R.id.sharing_add_button)
        add.isEnabled = false
        picker.isEnabled = options.isNotEmpty()
        picker.setText(if (options.isEmpty()) R.string.sharing_empty else R.string.sharing_choose)
        var choice = -1
        picker.setOnClickListener {
            AppDropdown.show(picker, options.map { it.value }, choice) { i ->
                choice = i
                picker.text = options[i].value
                add.isEnabled = true
            }
        }
        add.setOnClickListener {
            options.getOrNull(choice)?.let { applyChoice(value.copy(readers = readers + it.key)) }
        }
    }
}
