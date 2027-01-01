package org.teslasoft.assistant.ui.activities.memory

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.RepeatDate

class MemoryDateFilterTest {
    private fun day(s: String) = LocalDate.parse(s)
    private fun only(d: String) = MemoryDateFilter(DateKind.IMPORTANT, day(d), day(d))

    @Test fun inclusiveBoundsAndOpenEnds() {
        val from = day("2025-01-01")
        val to = day("2025-01-31")
        val range = MemoryDateFilter(DateKind.CREATED, from, to)
        assertTrue(range.contains(from))
        assertTrue(range.contains(to))
        assertFalse(range.contains(null))
        assertFalse(range.contains(to.plusDays(1)))
        assertTrue(range.copy(start = null).contains(from.minusDays(1)))
        assertTrue(range.copy(end = null).contains(to.plusDays(1)))
    }

    @Test fun recurrenceUsesCalendarDayAndNeverStartsEarly() {
        val birthday = MemoryDate(day("1980-02-29"), RepeatDate.YEARLY)
        assertTrue(only("2027-02-28").includes(birthday))
        assertFalse(only("2028-02-28").includes(birthday))
        assertTrue(only("2028-02-29").includes(birthday))
        assertFalse(only("1976-02-29").includes(birthday))
        val monthly = MemoryDate(day("2026-01-31"), RepeatDate.MONTHLY)
        assertTrue(only("2026-02-28").includes(monthly))
        assertFalse(only("2026-03-28").includes(monthly))
        assertTrue(only("2026-03-31").includes(monthly))
        assertFalse(only("2026-03-31").includes(monthly.copy(repeat = RepeatDate.ONCE)))
        assertFalse(only("2026-03-31").includes(null))
    }

    @Test fun rangesCoverNextOccurrenceAndRejectDuplicates() {
        val range = MemoryDateFilter(DateKind.IMPORTANT, day("2026-12-15"), day("2027-02-01"))
        assertTrue(range.includes(MemoryDate(day("2000-02-01"), RepeatDate.YEARLY)))
        assertFalse(range.includes(MemoryDate(day("2000-02-02"), RepeatDate.YEARLY)))
        assertEquals(1, setOf(range, range.copy()).size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun reversedRangeIsInvalid() {
        MemoryDateFilter(DateKind.PROCESSED, day("2026-12-15"), day("2026-02-01"))
    }
}
