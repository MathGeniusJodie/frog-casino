package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.TodayProgress
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.repository.WeekStats
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

        val days = app.doneArchive.read(WeekStats.datesOf(wednesday, 0))

        assertEquals(7, days.size)
        assertEquals(mapOf(Priority.URGENT to listOf("a", "b"), Priority.FROG to listOf("c")), days[wednesday])
        assertTrue(days.getValue(wednesday.minusDays(1)).isEmpty())
    }

    @Test
    fun anArchiveThatCannotBeReadIsAnErrorNotAnEmptyWeek(): Unit = runBlocking {
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] a\n"
        app.storage.failingReads += "toodle_done/2026-09-09_urgent.md"
        assertTrue(runCatching { app.doneArchive.read(listOf(wednesday)) }.isFailure)
    }

    @Test
    fun aTodoCountsOnTheDayItWasCheckedWhetherOrNotItHasBeenCleared(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] yesterday's\n- [ ] today's\n- [x] checked elsewhere\n- [ ] open\n"
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] earlier today\n"
        app.toodle.reload()
        fun id(text: String) = app.toodle.id(Priority.URGENT, text)

        app.today = wednesday.minusDays(1)
        app.toodle.setChecked(Priority.URGENT, id("yesterday's"), true)
        app.today = wednesday
        app.toodle.setChecked(Priority.URGENT, id("today's"), true)
        app.toodle.clearCompleted()

        val archived = app.doneArchive.read(WeekStats.datesNeeded(wednesday, 0))
        val week = WeekStats.of(wednesday, 0, archived)

        assertEquals(listOf("yesterday's"), week.days[2].completed[Priority.URGENT])
        assertEquals(listOf("earlier today", "today's"), week.days[3].completed[Priority.URGENT])
        assertEquals(3, week.total)
        assertEquals(2, week.busiestDayTotal)
        assertEquals(2, week.days[3].count(Priority.URGENT))
        assertEquals(0, week.days[3].count(Priority.FROG))
    }

    @Test
    fun theTargetIsAnExponentialAverageWeightingRecentDaysMost() {
        assertEquals(4.0, WeekStats.target(List(21) { 4 }), 1e-9)
        // Yesterday's 7 weighs 1, the day before's 0 weighs 0.75.
        assertEquals(4.0, WeekStats.target(listOf(7, 0)), 1e-9)
        assertTrue(WeekStats.target(listOf(10, 0, 0)) > WeekStats.target(listOf(0, 0, 10)))
    }

    @Test
    fun theWeeksTargetLooksBackFromTodayOrFromAPastWeeksSaturday(): Unit = runBlocking {
        assertEquals(wednesday, WeekStats.targetDate(wednesday, 0))
        assertEquals(LocalDate.of(2026, 9, 5), WeekStats.targetDate(wednesday, -1))

        val dates = WeekStats.datesNeeded(wednesday, 0)
        assertEquals(LocalDate.of(2026, 8, 19), dates.minOrNull())
        assertEquals(LocalDate.of(2026, 9, 12), dates.maxOrNull())
        // Three todos every day before this week, and one on Monday.
        for (date in dates.filter { it.isBefore(LocalDate.of(2026, 9, 6)) }) {
            files["toodle_done/${date}_frog.md"] = "- [x] a\n- [x] b\n- [x] c\n"
        }
        files["toodle_done/2026-09-07_frog.md"] = "- [x] d\n"

        val week = WeekStats.of(wednesday, 0, app.doneArchive.read(dates))

        // Tuesday 0 (weight 1), Monday 1 (0.75), Sunday 0, then 3 a day: (0.75 + 3 × Σ 0.75^3..20) / Σ 0.75^0..20.
        assertEquals(1.4494, week.target, 1e-4)
    }

    @Test
    fun aTargetIsReachedByTheNextWholeTodoUpAndNeverByNone() {
        assertEquals(2, WeekStats.goalFor(1.4494))
        assertEquals(4, WeekStats.goalFor(4.0))
        assertEquals(1, WeekStats.goalFor(0.0))

        assertFalse(TodayProgress(done = 1, target = 1.4494).reachedTarget)
        assertEquals(1, TodayProgress(done = 1, target = 1.4494).toGo)
        assertTrue(TodayProgress(done = 2, target = 1.4494).reachedTarget)
        assertEquals(0, TodayProgress(done = 5, target = 1.4494).toGo)
        assertTrue(TodayProgress(done = 4, target = 4.0).reachedTarget)
        assertFalse(TodayProgress(done = 0, target = 0.0).reachedTarget)
    }

    @Test
    fun todaysProgressAndTheWeekUseTheSameLine(): Unit = runBlocking {
        val dates = WeekStats.datesNeeded(wednesday, 0)
        for (date in dates.filter { it.isBefore(LocalDate.of(2026, 9, 6)) }) {
            files["toodle_done/${date}_frog.md"] = "- [x] a\n- [x] b\n"
        }
        files["toodle_done/2026-09-07_frog.md"] = "- [x] c\n- [x] d\n"
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] e\n"
        val archive = app.doneArchive.read(dates)

        val week = WeekStats.of(wednesday, 0, archive)
        val today = TodayProgress.of(wednesday, archive)
        assertEquals(week.target, today.target, 1e-9)
        assertEquals(week.goal, today.goal)
        assertEquals(1, today.done)
        // Monday's 2 reaches the line; Wednesday's 1 doesn't yet.
        assertEquals(2, today.goal)
        assertFalse(today.reachedTarget)
        assertEquals(1, week.days.count(week::reachedTarget))
    }

    @Test
    fun removingADoneTodoTakesOutOneCopyAndLeavesTheRest(): Unit = runBlocking {
        val path = "toodle_done/2026-09-09_frog.md"
        files[path] = "- [x] a\n- [ ] b\n- [x] b\n- [x] a\n"

        app.doneArchive.remove(wednesday, Priority.FROG, "b")
        app.doneArchive.remove(wednesday, Priority.FROG, "a")

        assertEquals("- [ ] b\n- [x] a\n", files[path])
        assertTrue(runCatching { app.doneArchive.remove(wednesday, Priority.FROG, "b") }.isFailure)
    }

    @Test
    fun aSpinIsWorthItsSegmentsAverage() {
        assertEquals(22L, WheelSegment.EXPECTED_POINTS)
        assertEquals(22L, Priority.FROG.revokedPoints)
        assertEquals(0L, Priority.NORMAL.revokedPoints)
    }

    @Test
    fun revokingPointsMayGoBelowZero(): Unit = runBlocking {
        files[TwirlRepository.FILE_NAME] = "5\n"
        app.twirl.revoke(WheelSegment.EXPECTED_POINTS)
        assertEquals("-17\n", files[TwirlRepository.FILE_NAME])
    }
}
