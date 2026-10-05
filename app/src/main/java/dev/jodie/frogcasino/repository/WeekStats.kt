package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

data class DayStats(val date: LocalDate, val completed: CompletedByPriority) {
    fun count(priority: Priority): Int = completed[priority].orEmpty().size
    val total: Int get() = completed.values.sumOf { it.size }
}

/** Seven consecutive days starting on a Sunday. */
data class WeekStats(val days: List<DayStats>) {
    init {
        require(days.size == 7 && days.first().date.dayOfWeek == DayOfWeek.SUNDAY)
    }

    val start: LocalDate get() = days.first().date
    val end: LocalDate get() = days.last().date
    val total: Int get() = days.sumOf { it.total }
    val busiestDayTotal: Int get() = days.maxOf { it.total }

    companion object {
        /** The dates of the week [offset] weeks away from the one containing [today]. */
        fun datesOf(today: LocalDate, offset: Long): List<LocalDate> {
            val sunday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).plusWeeks(offset)
            return (0L..6L).map(sunday::plusDays)
        }
    }
}
