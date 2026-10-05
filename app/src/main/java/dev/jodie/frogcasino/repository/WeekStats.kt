package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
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

/**
 * Checked todos still sitting in the active lists, by the day each was completed. Combined with
 * the archive this gives one definition of "done on a day" for both the header tally and the
 * stats chart. A todo this device never saw being checked counts towards [today].
 */
fun pendingCompletions(
    lists: Map<Priority, ListState>,
    ledger: Ledger,
    today: LocalDate,
): Map<LocalDate, CompletedByPriority> {
    val byDate = mutableMapOf<LocalDate, MutableMap<Priority, MutableList<String>>>()
    for ((priority, state) in lists) {
        val document = (state as? ListState.Loaded)?.document ?: continue
        for (item in document.items) {
            if (item !is TodoItem.Checkbox || !item.checked || item.text.isBlank()) continue
            val date = ledger.completionDate(priority, item.text) ?: today
            byDate.getOrPut(date, ::mutableMapOf).getOrPut(priority, ::mutableListOf) += item.text
        }
    }
    return byDate
}

fun completedOn(
    date: LocalDate,
    archived: Map<LocalDate, CompletedByPriority>,
    pending: Map<LocalDate, CompletedByPriority>,
): CompletedByPriority = Priority.entries
    .associateWith { archived[date]?.get(it).orEmpty() + pending[date]?.get(it).orEmpty() }
    .filterValues { it.isNotEmpty() }
