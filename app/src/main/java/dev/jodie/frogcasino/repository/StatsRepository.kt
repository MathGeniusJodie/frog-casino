package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters

data class DayStats(
    val date: LocalDate,
    val dayInitial: String,
    val countsByPriority: Map<Priority, Int>,
    val completedItemsByPriority: Map<Priority, List<String>>,
    val isToday: Boolean
) {
    val totalCount: Int
        get() = countsByPriority.values.sum()
}

data class WeekStats(
    val weekStartDate: LocalDate,
    val weekEndDate: LocalDate,
    val days: List<DayStats>,
    val totalCompleted: Int,
    val maxDayCount: Int
)

class StatsRepository(private var storage: StorageBackend) {

    private val _weekStats = MutableStateFlow<WeekStats?>(null)
    val weekStats: StateFlow<WeekStats?> = _weekStats.asStateFlow()

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private var currentWeekOffset: Long = 0

    private val weekdayInitials = listOf("S", "M", "T", "W", "T", "F", "S")

    init {
        refreshWeekStats()
    }

    fun updateStorage(newStorage: StorageBackend) {
        storage = newStorage
        refreshWeekStats()
    }

    fun setWeekOffset(offset: Long) {
        currentWeekOffset = offset
        refreshWeekStats()
    }

    fun previousWeek() {
        currentWeekOffset -= 1
        refreshWeekStats()
    }

    fun nextWeek() {
        currentWeekOffset += 1
        refreshWeekStats()
    }

    fun currentWeek() {
        currentWeekOffset = 0
        refreshWeekStats()
    }

    fun refreshWeekStats() {
        val today = LocalDate.now()
        // Align to Sunday as day 0
        val targetDate = today.plusWeeks(currentWeekOffset)
        val dayOfWeek = targetDate.dayOfWeek
        val daysFromSunday = if (dayOfWeek == DayOfWeek.SUNDAY) 0L else dayOfWeek.value.toLong()
        val sunday = targetDate.minusDays(daysFromSunday)

        val dayStatsList = mutableListOf<DayStats>()
        var weekTotal = 0
        var maxDay = 0

        for (i in 0 until 7) {
            val date = sunday.plusDays(i.toLong())
            val dateStr = date.format(dateFormatter)
            val counts = mutableMapOf<Priority, Int>()
            val items = mutableMapOf<Priority, List<String>>()

            for (priority in Priority.entries) {
                val doneFilePath = "toodle_done/${dateStr}_${priority.tag}.md"
                val content = storage.readText(doneFilePath)
                val lines = if (content != null) {
                    content.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
                } else {
                    emptyList()
                }
                counts[priority] = lines.size
                items[priority] = lines.map {
                    it.removePrefix("- [x] ").removePrefix("- [X] ")
                }
            }

            val dayTotal = counts.values.sum()
            weekTotal += dayTotal
            if (dayTotal > maxDay) maxDay = dayTotal

            dayStatsList.add(
                DayStats(
                    date = date,
                    dayInitial = weekdayInitials[i],
                    countsByPriority = counts,
                    completedItemsByPriority = items,
                    isToday = date == today
                )
            )
        }

        _weekStats.value = WeekStats(
            weekStartDate = sunday,
            weekEndDate = sunday.plusDays(6),
            days = dayStatsList,
            totalCompleted = weekTotal,
            maxDayCount = maxDay
        )
    }
}
