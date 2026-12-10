package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlin.math.ceil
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

    /** How many todos a day reaches [target]. */
    val goal: Int get() = goalFor(target)

    /** Whether [day]'s bar reaches the target line. */
    fun reachedTarget(day: DayStats): Boolean = day.total >= goal
    val daysOnTarget: Int get() = days.count(::reachedTarget)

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

        /**
         * The fewest todos that reach [target]: the next whole number up, since a part of a todo
         * can't be done, and at least one, so a day with nothing done never counts.
         */
        fun goalFor(target: Double): Int = maxOf(ceil(target).toInt(), 1)

        /** The week's dates and the days its target is worked out from. */
        fun datesNeeded(today: LocalDate, offset: Long): List<LocalDate> =
            (lookback(today, offset) + datesOf(today, offset)).distinct()

        /** [archive] must hold every date of [datesNeeded]. */
        fun of(today: LocalDate, offset: Long, archive: Map<LocalDate, CompletedByPriority>): WeekStats =
            WeekStats(
                days = datesOf(today, offset).map { DayStats(it, archive.getValue(it)) },
                target = target(lookback(today, offset).map { DayStats(it, archive.getValue(it)).total })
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

/** How [done] todos today stand against today's [target]. */
data class TodayProgress(val done: Int, val target: Double) {
    val goal: Int get() = WeekStats.goalFor(target)
    val reachedTarget: Boolean get() = done >= goal
    /** How many more todos reach the target; 0 once it's reached. */
    val toGo: Int get() = (goal - done).coerceAtLeast(0)

    companion object {
        /** [archive] must hold every date of [WeekStats.datesNeeded] for [today]'s week. */
        fun of(today: LocalDate, archive: Map<LocalDate, CompletedByPriority>): TodayProgress =
            WeekStats.of(today, 0, archive).let { week -> TodayProgress(week.days.single { it.date == today }.total, week.target) }
    }
}
