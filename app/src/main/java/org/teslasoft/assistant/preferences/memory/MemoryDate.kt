package org.teslasoft.assistant.preferences.memory

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import org.json.JSONObject

enum class RepeatDate(val before: Int, val after: Int) {
    ONCE(3, 2), MONTHLY(2, 1), YEARLY(7, 0)
}

enum class MentionDate { NATURAL, USER_FIRST, OTHER }

/** A wall-calendar date. Always derive recurrences from the original day. */
data class MemoryDate(
    val date: LocalDate,
    val repeat: RepeatDate = RepeatDate.ONCE,
    val before: Int = repeat.before,
    val after: Int = repeat.after,
    val remind: Boolean = true,
    val mention: MentionDate = MentionDate.NATURAL,
    val rule: String = ""
) {
    init { require(before >= 0 && after >= 0) }

    fun repeating(next: RepeatDate): MemoryDate = if (before == repeat.before && after == repeat.after)
        copy(repeat = next, before = next.before, after = next.after)
    else copy(repeat = next)

    fun timing(today: LocalDate): Timing {
        fun offset(day: LocalDate) = ChronoUnit.DAYS.between(today, day)
        fun inMonth(month: YearMonth) = month.atDay(minOf(date.dayOfMonth, month.lengthOfMonth()))
        val days = if (repeat == RepeatDate.ONCE) offset(date) else {
            val yearly = repeat == RepeatDate.YEARLY
            val month = if (yearly) YearMonth.of(today.year, date.month) else YearMonth.from(today)
            val step = if (yearly) 12L else 1L
            // Prefer an occurrence inside the window, then the closest occurrence.
            listOf(month, month.plusMonths(step), month.minusMonths(step))
                .map { offset(inMonth(it)) }
                .minWithOrNull(compareBy<Long> { !inside(it) }.thenBy { kotlin.math.abs(it) })!!
        }
        val label = when (days) {
            0L -> "Today"
            1L -> "Tomorrow"
            -1L -> "Yesterday"
            else -> if (days > 0) "In $days days" else "${-days} days ago"
        }
        val restriction = when (mention) {
            MentionDate.NATURAL -> ""
            MentionDate.USER_FIRST -> " | Only if user brings it up"
            MentionDate.OTHER -> rule.lineSequence().joinToString(" ").trim().let {
                if (it.isEmpty()) " | Only if user brings it up" else " | Rule: $it"
            }
        }
        return Timing(remind && inside(days), "[$label$restriction]")
    }

    private fun inside(days: Long) = days in -after.toLong()..before.toLong()
    data class Timing(val due: Boolean, val tag: String)

    fun encode(): String = JSONObject().put("date", date.toString()).put("repeat", repeat.name)
        .put("before", before).put("after", after).put("remind", remind)
        .put("mention", mention.name).put("rule", rule).toString()

    companion object {
        private val format = DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.US)
        fun header(today: LocalDate) = "Date: " + today.format(format)

        fun decode(raw: String?): MemoryDate? = raw?.let {
            val obj = JSONObject(it)
            MemoryDate(LocalDate.parse(obj.getString("date")), RepeatDate.valueOf(obj.getString("repeat")),
                obj.getInt("before"), obj.getInt("after"), obj.getBoolean("remind"),
                MentionDate.valueOf(obj.getString("mention")), obj.getString("rule"))
        }
    }
}
