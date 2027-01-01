package org.teslasoft.assistant.ui.activities.memory

import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.chip.Chip
import com.google.android.material.datepicker.MaterialDatePicker
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.widgets.SegmentedPill

internal class DateFilterEditor(
    private val host: MemoryFilterPanelActivity,
    root: LinearLayout,
    private val pending: Boolean
) {
    private val view = host.layoutInflater.inflate(R.layout.view_filter_dates, root, false)
    private val start = view.findViewById<EditText>(R.id.start_date)
    private val end = view.findViewById<EditText>(R.id.end_date)
    private val error = view.findViewById<TextView>(R.id.date_error)
    private val chips = view.findViewById<LinearLayout>(R.id.date_chips)
    private val pill = view.findViewById<SegmentedPill>(R.id.date_kind)
    private val buttons = mapOf(
        DateKind.CREATED to pill.findViewById<TextView>(R.id.date_created),
        DateKind.PROCESSED to pill.findViewById<TextView>(R.id.date_processed),
        DateKind.IMPORTANT to pill.findViewById<TextView>(R.id.date_important)
    )
    private val filters = MemoryBrowserFilterState.dates
    private var kind = if (pending) DateKind.PROCESSED else DateKind.CREATED
    private val input = DateTimeFormatter.ofPattern("M/d/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT)
    private val short = DateTimeFormatter.ofPattern("M/d/uu", Locale.US)

    init {
        root.addView(view)
        buttons.getValue(DateKind.PROCESSED).isVisible = pending
        buttons.forEach { (key, button) -> button.setOnClickListener { select(key, true) } }
        select(kind, false)
        bindCalendar(start, R.id.start_calendar, "filterStart")
        bindCalendar(end, R.id.end_calendar, "filterEnd")
        view.findViewById<View>(R.id.add_date).setOnClickListener { add() }
        val row = view.findViewById<LinearLayout>(R.id.date_inputs)
        row.addOnLayoutChangeListener { _, l, _, r, _, oldL, _, oldR, _ ->
            if (r - l != oldR - oldL) {
                val compact = r - l < 2 * (start.paint.measureText("00/00/0000") +
                    60 * host.resources.displayMetrics.density) + row.getChildAt(1).measuredWidth
                row.orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
                for (index in listOf(0, 2)) {
                    val group = row.getChildAt(index)
                    group.layoutParams = (group.layoutParams as LinearLayout.LayoutParams).apply {
                        weight = if (compact) 0f else 1f
                        width = if (compact) LinearLayout.LayoutParams.MATCH_PARENT else 0
                    }
                }
            }
        }
        render()
    }

    fun save(out: Bundle) = out.putString("dateKind", kind.name)

    fun restore(state: Bundle?) {
        buttons.keys.firstOrNull { it.name == state?.getString("dateKind") && buttons.getValue(it).isVisible }
            ?.let { select(it, false) }
    }

    private fun select(key: DateKind, animate: Boolean) {
        kind = key
        pill.select(buttons.getValue(key), animate)
        view.findViewById<TextView>(R.id.date_help).text = when (key) {
            DateKind.CREATED -> "When the memory was created."
            DateKind.PROCESSED -> "When the memory was scanned or imported."
            DateKind.IMPORTANT -> "When the event occurs, including monthly and yearly repeats."
        }
        error.isVisible = false
    }

    private fun parse(field: EditText): LocalDate? {
        val raw = field.text.toString()
        val value = if (raw.length == 8 && raw.all { it.isDigit() })
            raw.take(2) + "/" + raw.substring(2, 4) + "/" + raw.takeLast(4) else raw
        return runCatching { LocalDate.parse(value, input) }.getOrNull()?.takeIf { it.year > 0 }
    }

    private fun bindCalendar(field: EditText, id: Int, tag: String) {
        field.doAfterTextChanged { error.isVisible = false }
        val manager = host.supportFragmentManager
        fun bind(picker: MaterialDatePicker<Long>) {
            picker.clearOnPositiveButtonClickListeners()
            picker.addOnPositiveButtonClickListener { millis ->
                val day = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                field.setText(input.format(day))
            }
        }
        @Suppress("UNCHECKED_CAST")
        (manager.findFragmentByTag(tag) as? MaterialDatePicker<Long>)?.let { bind(it) }
        view.findViewById<View>(id).setOnClickListener {
            if (manager.isStateSaved || manager.findFragmentByTag(tag) != null) return@setOnClickListener
            val builder = MaterialDatePicker.Builder.datePicker().setTitleText(field.contentDescription)
            parse(field)?.takeIf { it.year in 1900..2100 }?.let {
                builder.setSelection(it.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
            }
            val picker = builder.build()
            bind(picker)
            picker.show(manager, tag)
        }
    }

    private fun add() {
        val from = parse(start)
        val to = parse(end)
        fun invalid(message: String) {
            error.text = message
            error.isVisible = true
        }
        if ((from == null && start.text.isNotBlank()) || (to == null && end.text.isNotBlank()))
            return invalid("Enter a valid date in MM/DD/YYYY format.")
        if (from == null && to == null) return invalid("Enter at least one date.")
        if (from != null && to != null && from > to) return invalid("The start date must come first.")
        if (!filters.add(MemoryDateFilter(kind, from, to))) return invalid("This date filter is already added.")
        start.text.clear()
        end.text.clear()
        render()
    }

    private fun render() {
        chips.removeAllViews()
        for (filter in filters) {
            if (!pending && filter.kind == DateKind.PROCESSED) continue
            val chip = host.layoutInflater.inflate(R.layout.view_filter_chip, chips, false) as Chip
            val from = filter.start?.format(short)
            val to = filter.end?.format(short)
            val range = when {
                from == null -> "through $to"
                to == null -> "from $from"
                else -> "$from to $to"
            }
            chip.text = "${buttons.getValue(filter.kind).text} $range"
            chip.setOnCloseIconClickListener { filters.remove(filter); render() }
            chips.addView(chip)
        }
    }
}
