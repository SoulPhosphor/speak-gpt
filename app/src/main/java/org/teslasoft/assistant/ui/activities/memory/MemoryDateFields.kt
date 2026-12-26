package org.teslasoft.assistant.ui.activities.memory

import android.app.DatePickerDialog
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.materialswitch.MaterialSwitch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.MentionDate
import org.teslasoft.assistant.preferences.memory.RepeatDate
import org.teslasoft.assistant.ui.widgets.AppDropdown

/** Shared only by full editors. State is owned by the editor or staged record. */
internal class MemoryDateFields(
    private val root: View,
    initial: MemoryDate?,
    private val changed: (MemoryDate?) -> Unit = {}
) {
    var value = initial
        private set
    private val pick = root.findViewById<TextView>(R.id.md_pick)
    private val details = root.findViewById<View>(R.id.md_details)
    private val frequency = root.findViewById<TextView>(R.id.md_repeat)
    private val permission = root.findViewById<TextView>(R.id.md_permission)
    private val before = root.findViewById<EditText>(R.id.md_before)
    private val after = root.findViewById<EditText>(R.id.md_after)
    private val rule = root.findViewById<EditText>(R.id.md_rule)
    private val enabled = root.findViewById<MaterialSwitch>(R.id.md_enabled)
    private val repeats = root.resources.getStringArray(R.array.md_frequency).toList()
    private val choices = root.resources.getStringArray(R.array.md_permission).toList()
    private var binding = false

    init {
        root.isSaveFromParentEnabled = false
        pick.setOnClickListener {
            val day = value?.date ?: LocalDate.now()
            DatePickerDialog(root.context, { _, year, month, number ->
                val selected = LocalDate.of(year, month + 1, number)
                change(value?.copy(date = selected) ?: MemoryDate(selected))
            }, day.year, day.monthValue - 1, day.dayOfMonth).show()
        }
        root.findViewById<View>(R.id.md_clear).setOnClickListener { change(null) }
        frequency.setOnClickListener {
            AppDropdown.show(frequency, repeats, value?.repeat?.ordinal ?: 0) {
                change(value?.repeating(RepeatDate.values()[it]))
            }
        }
        permission.setOnClickListener {
            AppDropdown.show(permission, choices, value?.mention?.ordinal ?: 0) {
                change(value?.copy(mention = MentionDate.values()[it]))
            }
        }
        enabled.setOnCheckedChangeListener { _, on -> if (!binding) change(value?.copy(remind = on)) }
        before.doAfterTextChanged { if (!binding) change(value?.copy(before = days(before)), false) }
        after.doAfterTextChanged { if (!binding) change(value?.copy(after = days(after)), false) }
        rule.doAfterTextChanged { if (!binding) change(value?.copy(rule = it.toString()), false) }
        bind()
    }

    private fun days(field: EditText): Int =
        field.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

    private fun change(next: MemoryDate?, refresh: Boolean = true) {
        if (value == next) return
        value = next
        if (refresh) bind()
        changed(next)
    }

    private fun bind() {
        val current = value
        details.isVisible = current != null
        if (current == null) {
            pick.setText(R.string.md_add)
            return
        }
        binding = true
        pick.text = current.date.format(DateTimeFormatter.ofPattern("MMM d, uuuu", Locale.US))
        frequency.text = repeats[current.repeat.ordinal]
        permission.text = choices[current.mention.ordinal]
        before.setText(current.before.toString())
        after.setText(current.after.toString())
        enabled.isChecked = current.remind
        before.isEnabled = current.remind
        after.isEnabled = current.remind
        rule.isVisible = current.mention == MentionDate.OTHER
        rule.setText(current.rule)
        binding = false
    }
}
