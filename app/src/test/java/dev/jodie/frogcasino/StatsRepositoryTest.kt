package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.repository.StatsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class StatsRepositoryTest {

    @Test
    fun testWeekStatsCalculation() {
        val storage = MockStorageBackend()
        val today = LocalDate.now()
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")
        val todayStr = today.format(formatter)

        storage.writeText(
            "toodle_done/${todayStr}_urgent.md",
            "# Heading\n- [x] Done urgent 1\n- [x] Done urgent 2\n\n- [x] Done urgent 3\n"
        )
        storage.writeText(
            "toodle_done/${todayStr}_frog.md",
            "- [x] Frog task completed\n"
        )

        val repo = StatsRepository(storage)
        val stats = repo.weekStats.value
        assertNotNull(stats)

        assertEquals(4, stats!!.totalCompleted)
        assertEquals(4, stats.maxDayCount)

        val todayStat = stats.days.find { it.isToday }
        assertNotNull(todayStat)
        assertEquals(3, todayStat!!.countsByPriority[Priority.URGENT])
        assertEquals(1, todayStat.countsByPriority[Priority.FROG])
        assertEquals(0, todayStat.countsByPriority[Priority.NORMAL])
        assertEquals(0, todayStat.countsByPriority[Priority.SNAIL])
        assertEquals(4, todayStat.totalCount)

        val urgentItems = todayStat.completedItemsByPriority[Priority.URGENT]
        assertEquals(3, urgentItems?.size)
        assertTrue(urgentItems!!.contains("Done urgent 1"))
    }
}
