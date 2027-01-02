package org.teslasoft.assistant.ui.activities.memory

import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentManager
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.materialswitch.MaterialSwitch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.MentionDate
import org.teslasoft.assistant.preferences.memory.RepeatDate
import org.teslasoft.assistant.ui.widgets.AppDropdown

/** Shared Important Date section used by pending cards and full memory editors.
 * State is owned by the editor or staged review record. */
internal class MemoryDateFields(
    private val root: View,
    initial: MemoryDate?,
    private val fragmentManager: FragmentManager,
    private val pickerTag: String,
    private val changed: (MemoryDate?) -> Unit = {}
) {
    var value = initial
        private set
    private val input = root.findViewById<EditText>(R.id.md_input)
    private val calendar = root.findViewById<View>(R.id.md_calendar)
    private val error = root.findViewById<TextView>(R.id.md_error)
    private val details = root.findViewById<View>(R.id.md_details)
    private val frequency = root.findViewById<TextView>(R.id.md_repeat)
    private val permission = root.findViewById<TextView>(R.id.md_permission)
    private val before = root.findViewById<EditText>(R.id.md_before)
    private val after = root.findViewById<EditText>(R.id.md_after)
    private val rule = root.findViewById<EditText>(R.id.md_rule)
    private val enabled = root.findViewById<MaterialSwitch>(R.id.md_enabled)
    private val repeats = root.resources.getStringArray(R.array.md_frequency).toList()
    private val choices = root.resources.getStringArray(R.array.md_permission).toList()
    private val format = DateTimeFormatter.ofPattern("M/d/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    private var binding = false

    val rawInput: String
        get() = input.text.toString()

    val isInputValid: Boolean
        get() {
            val raw = input.text.toString()
            return raw.isBlank() || parse(raw) != null
        }

    fun validate(): Boolean {
        val valid = isInputValid
        if (valid) {
            error.isVisible = false
        } else {
            error.setText(R.string.md_invalid)
            error.isVisible = true
        }
        return valid
    }

    fun restoreRawInput(raw: String?) {
        if (raw == null) return
        binding = true
        input.setText(raw)
        input.setSelection(raw.length)
        binding = false
        validate()
    }

    init {
        root.isSaveFromParentEnabled = false
        bindCalendar()
        input.doAfterTextChanged {
            if (binding) return@doAfterTextChanged
            error.isVisible = false
            val raw = it.toString()
            if (raw.isBlank()) {
                change(null, refresh = true, updateInput = false)
            } else {
                val parsed = parse(raw)
                if (parsed != null) {
                    val next = value?.copy(date = parsed) ?: MemoryDate(parsed)
                    change(next, refresh = true, updateInput = false)
                }
            }
        }
        input.setOnFocusChangeListener { _, hasFocus ->
            if (!hasFocus) validate()
        }
        root.findViewById<View>(R.id.md_clear).setOnClickListener {
            error.isVisible = false
            if (value == null) bind(updateInput = true) else change(null)
        }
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
        bind(updateInput = true)
    }

    fun setValue(next: MemoryDate?) {
        if (value == next && isInputValid) return
        value = next
        error.isVisible = false
        bind(updateInput = true)
    }

    private fun parse(raw: String): LocalDate? {
        val normalized = if (raw.length == 8 && raw.all { it.isDigit() })
            raw.take(2) + "/" + raw.substring(2, 4) + "/" + raw.takeLast(4) else raw
        return runCatching { LocalDate.parse(normalized, format) }.getOrNull()?.takeIf { it.year > 0 }
    }

    private fun bindCalendar() {
        fun attach(picker: MaterialDatePicker<Long>) {
            picker.clearOnPositiveButtonClickListeners()
            picker.addOnPositiveButtonClickListener { millis ->
                val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                error.isVisible = false
                val next = value?.copy(date = day) ?: MemoryDate(day)
                if (next == value) bind(updateInput = true)
                else change(next, refresh = true, updateInput = true)
            }
        }
        @Suppress("UNCHECKED_CAST")
        (fragmentManager.findFragmentByTag(pickerTag) as? MaterialDatePicker<Long>)?.let { attach(it) }
        calendar.setOnClickListener {
            if (fragmentManager.isStateSaved || fragmentManager.findFragmentByTag(pickerTag) != null) return@setOnClickListener
            val builder = MaterialDatePicker.Builder.datePicker()
                .setTitleText(root.context.getString(R.string.md_date))
            val selectedDay = value?.date ?: parse(input.text.toString())
            selectedDay?.takeIf { it.year in 1900..2100 }?.let {
                builder.setSelection(it.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            }
            val picker = builder.build()
            attach(picker)
            picker.show(fragmentManager, pickerTag)
        }
    }

    private fun days(field: EditText): Int =
        field.text.toString().toIntOrNull()?.coerceAtLeast(0) ?: 0

    private fun change(next: MemoryDate?, refresh: Boolean = true, updateInput: Boolean = true) {
        if (value == next) return
        value = next
        if (refresh) bind(updateInput)
        changed(next)
    }

    private fun bind(updateInput: Boolean) {
        val current = value
        binding = true
        if (updateInput) {
            val formatted = current?.date?.format(format).orEmpty()
            if (input.text.toString() != formatted) {
                input.setText(formatted)
                input.setSelection(formatted.length)
            }
        }
        details.isVisible = current != null
        if (current != null) {
            frequency.text = repeats[current.repeat.ordinal]
            permission.text = choices[current.mention.ordinal]
            before.setText(current.before.toString())
            after.setText(current.after.toString())
            enabled.isChecked = current.remind
            before.isEnabled = current.remind
            after.isEnabled = current.remind
            rule.isVisible = current.mention == MentionDate.OTHER
            rule.setText(current.rule)
        }
        binding = false
    }
}
