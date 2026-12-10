package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.pow

data class DayStats(val date: LocalDate, val completed: CompletedByPriority) {
    fun count(priority: Priority): Int = completed[priority].orEmpty().size
    val total: Int get() = completed.values.sumOf { it.size }
}

/** [target] is how many todos a day to aim for, from how many were done on the days before [targetDate]. */
data class WeekStats(val days: List<DayStats>, val target: Double) {
    init {
        require(days.size == 7 && days.first().date.dayOfWeek == DayOfWeek.SUNDAY)
    }

    val start: LocalDate get() = days.first().date
    val end: LocalDate get() = days.last().date
    val total: Int get() = days.sumOf { it.total }
    val busiestDayTotal: Int get() = days.maxOf { it.total }

    companion object {
        /** How many earlier days a target looks back over. 0.75^21 ≈ 0.2%, so older days barely matter. */
        const val LOOKBACK_DAYS = 21L

        /** Each day weighs this much less than the day after it, as in a 7-day exponential moving average. */
        const val DECAY = 0.75

        fun datesOf(today: LocalDate, offset: Long): List<LocalDate> {
            val sunday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY)).plusWeeks(offset)
            return (0L..6L).map(sunday::plusDays)
        }

        /** The day the week's target is for: today in the current week, or a past week's Saturday. */
        fun targetDate(today: LocalDate, offset: Long): LocalDate = minOf(today, datesOf(today, offset).last())

        /** The days the target looks back over, most recent first. */
        private fun lookback(today: LocalDate, offset: Long): List<LocalDate> =
            (1L..LOOKBACK_DAYS).map(targetDate(today, offset)::minusDays)

        /** The week's dates and the days its target is worked out from. */
        fun datesNeeded(today: LocalDate, offset: Long): List<LocalDate> =
            (lookback(today, offset) + datesOf(today, offset)).distinct()

        /** [archive] must hold every date of [datesNeeded]. */
        fun of(today: LocalDate, offset: Long, archive: Map<LocalDate, CompletedByPriority>): WeekStats =
            WeekStats(
                days = datesOf(today, offset).map { DayStats(it, archive.getValue(it)) },
                target = target(lookback(today, offset).map { date -> archive.getValue(date).values.sumOf { it.size } })
            )

        /**
         * The exponential moving average of [previousTotals], most recent day first. It is the
         * weighted mean over the lookback rather than the recursive form, so it needs no seed value.
         */
        fun target(previousTotals: List<Int>): Double {
            val weights = previousTotals.indices.map { DECAY.pow(it) }
            return previousTotals.zip(weights).sumOf { (total, weight) -> total * weight } / weights.sum()
        }
    }
}
