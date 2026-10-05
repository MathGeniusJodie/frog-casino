package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.repository.completedOn
import dev.jodie.frogcasino.repository.pendingCompletions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate

class StatsTest {

    private val app = TestApp()
    private val files get() = app.storage.files
    private val wednesday = LocalDate.of(2026, 9, 9)

    @Test
    fun aWeekRunsFromSundayToSaturdayWhateverTheDay() {
        val sunday = LocalDate.of(2026, 9, 6)
        val saturday = LocalDate.of(2026, 9, 12)

        for (day in listOf(sunday, wednesday, saturday)) {
            val dates = WeekStats.datesOf(day, offset = 0)
            assertEquals(sunday, dates.first())
            assertEquals(saturday, dates.last())
            assertEquals(7, dates.size)
        }
        assertEquals(LocalDate.of(2026, 8, 30), WeekStats.datesOf(wednesday, offset = -1).first())
        assertEquals(DayOfWeek.SUNDAY, WeekStats.datesOf(saturday, offset = 3).first().dayOfWeek)
    }

    @Test
    fun onlyCheckedTodosInADoneFileCount() {
        val content = "# Heading\n- [x] one\n- [X] two\n\n- [ ] not done\nstray note\n- [x] \n  - [x] three\n"

        assertEquals(listOf("one", "two", "three"), DoneArchive.completedTexts(content))
    }

    @Test
    fun readsEachRequestedDayAndLeavesEmptyDaysEmpty(): Unit = runBlocking {
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] a\n- [x] b\n"
        files["toodle_done/2026-09-09_frog.md"] = "- [x] c\n"
        files["toodle_done/2026-09-08_snail.md"] = "# nothing checked\n"

        val days = app.doneArchive.read(WeekStats.datesOf(wednesday, 0)).getOrThrow()

        assertEquals(7, days.size)
        assertEquals(mapOf(Priority.URGENT to listOf("a", "b"), Priority.FROG to listOf("c")), days[wednesday])
        assertTrue(days.getValue(wednesday.minusDays(1)).isEmpty())
    }

    @Test
    fun anArchiveThatCannotBeReadIsAnErrorNotAnEmptyWeek(): Unit = runBlocking {
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] a\n"
        app.storage.failingReads += "toodle_done/2026-09-09_urgent.md"
        assertTrue(app.doneArchive.read(listOf(wednesday)).isFailure)

        app.storage.failingReads.clear()
        app.storage.failListing = true
        assertTrue(app.doneArchive.read(listOf(wednesday)).isFailure)
    }

    @Test
    fun checkedButUnsweptTodosCountOnTheDayTheyWereCompleted(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] yesterday's\n- [x] checked elsewhere\n- [ ] open\n"
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] archived\n"
        app.toodle.reload()
        val yesterdays = app.toodle.lists.value.getValue(Priority.URGENT)
            .let { (it as dev.jodie.frogcasino.repository.ListState.Loaded).document.items.first().id }

        app.clock.date = wednesday.minusDays(1)
        app.toodle.toggle(Priority.URGENT, yesterdays).getOrThrow()
        app.clock.date = wednesday

        val pending = pendingCompletions(app.toodle.lists.value, app.ledger.state.value, wednesday)
        val archived = app.doneArchive.read(WeekStats.datesOf(wednesday, 0)).getOrThrow()
        val week = WeekStats(WeekStats.datesOf(wednesday, 0).map { DayStats(it, completedOn(it, archived, pending)) })

        assertEquals(listOf("yesterday's"), week.days[2].completed[Priority.URGENT])
        assertEquals(listOf("archived", "checked elsewhere"), week.days[3].completed[Priority.URGENT])
        assertEquals(3, week.total)
        assertEquals(2, week.busiestDayTotal)
        assertEquals(2, week.days[3].count(Priority.URGENT))
        assertEquals(0, week.days[3].count(Priority.FROG))
    }
}
