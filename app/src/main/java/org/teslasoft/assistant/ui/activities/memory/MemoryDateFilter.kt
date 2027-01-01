package org.teslasoft.assistant.ui.activities.memory

import java.time.LocalDate
import java.time.YearMonth
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.RepeatDate

internal enum class DateKind { CREATED, PROCESSED, IMPORTANT }

internal data class MemoryDateFilter(val kind: DateKind, val start: LocalDate?, val end: LocalDate?) {
    init {
        require(start != null || end != null)
        require(start == null || end == null || start <= end)
    }

    fun contains(day: LocalDate?) = day != null &&
        (start == null || day >= start) && (end == null || day <= end)

    // Like MemoryDate.timing, clamp to month end without drifting the next occurrence.
    fun includes(event: MemoryDate?): Boolean {
        if (event == null) return false
        if (event.repeat == RepeatDate.ONCE) return contains(event.date)
        val first = maxOf(start ?: event.date, event.date)
        val yearly = event.repeat == RepeatDate.YEARLY
        val month = if (yearly) YearMonth.of(first.year, event.date.month) else YearMonth.from(first)
        fun occurrence(m: YearMonth) = m.atDay(minOf(event.date.dayOfMonth, m.lengthOfMonth()))
        val candidate = occurrence(month)
        return contains(if (candidate >= first) candidate else occurrence(month.plusMonths(if (yearly) 12L else 1L)))
    }
}
