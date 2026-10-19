package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringBudget
import dev.jodie.frogcasino.repository.BudgetRepository
import dev.jodie.frogcasino.repository.ItemGoneException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit

class RecurringBudgetTest {

    private val zone = ZoneOffset.UTC
    private val month = ChronoUnit.MONTHS.duration

    private fun start(date: String) = LocalDate.parse(date).atStartOfDay(zone).toInstant()

    private fun RecurringBudget.spentAt(instant: java.time.Instant): BigDecimal = spentBy(instant, zone).setScale(2, RoundingMode.HALF_EVEN)

    private val twoSections = RecurringBudget.parse(
        """
        # rent goes up in the new year
        [2026-06-25]
        Rent = 700
        Phone = $50

        [2027-01-01]
        Rent = 800
        Phone = 50
        """.trimIndent()
    )

    @Test
    fun parsesSectionsInDateOrder() {
        val budget = RecurringBudget.parse("[2027-01-01]\nRent = 800\n[2026-06-25]\nRent=700\n")

        assertEquals(listOf(LocalDate.parse("2026-06-25"), LocalDate.parse("2027-01-01")), budget.periods.keys.toList())
        assertEquals(mapOf("Rent" to Cents(70000)), budget.periods.getValue(LocalDate.parse("2026-06-25")).expenses)
        assertTrue(budget.problems.isEmpty())
    }

    @Test
    fun nothingIsSpentBeforeTheFirstHeader() {
        assertEquals(BigDecimal("0.00"), twoSections.spentAt(start("2026-06-01")))
        assertNull(twoSections.current(LocalDate.parse("2026-06-24")))
    }

    @Test
    fun spendingRunsContinuouslyAtTheMonthlyRate() {
        val from = start("2026-06-25")

        assertEquals(BigDecimal("750.00"), twoSections.spentAt(from + month))
        assertEquals(BigDecimal("375.00"), twoSections.spentAt(from + month.dividedBy(2)))
    }

    @Test
    fun aLaterSectionTakesOverFromItsDate() {
        val switch = start("2027-01-01")
        val beforeSwitch = twoSections.spentAt(switch)

        assertEquals(beforeSwitch + BigDecimal("850.00"), twoSections.spentAt(switch + month))
        assertEquals(BigDecimal("850.00"), twoSections.current(LocalDate.parse("2027-01-01"))!!.monthly.setScale(2))
        assertEquals(BigDecimal("750.00"), twoSections.current(LocalDate.parse("2026-12-31"))!!.monthly.setScale(2))
    }

    @Test
    fun anEmptySectionStopsTheSpending() {
        val budget = RecurringBudget.parse("[2026-01-01]\nRent = 100\n[2026-02-01]\n")
        val stopped = budget.spentAt(start("2026-02-01"))

        assertEquals(stopped, budget.spentAt(start("2027-02-01")))
    }

    @Test
    fun badLinesAreReportedAndSkipped() {
        val budget = RecurringBudget.parse(
            """
            Stray = 5
            [2026-01-01]
            Rent = 700
            Rent = 800
            Gym
            = 20
            Food = lots
            [not a date]
            Ignored = 1
            [2026-01-01]
            Also ignored = 1
            ; a comment
            """.trimIndent()
        )

        assertEquals(listOf(1, 4, 5, 6, 7, 8, 10), budget.problems.map { it.line })
        assertEquals(mapOf("Rent" to Cents(70000)), budget.periods.values.single().expenses)
    }

    @Test
    fun theRepositoryReadsTheConfOnReload(): Unit = runBlocking {
        val storage = FakeStorageBackend()
        val repository = BudgetRepository({ storage }, Dispatchers.Unconfined)

        repository.reload()
        assertTrue((repository.recurring.value as Loadable.Loaded).value.budget.periods.isEmpty())

        storage.files[RecurringBudget.FILE_NAME] = "[2026-01-01]\nRent = 700\n"
        repository.reload()
        assertEquals(1, (repository.recurring.value as Loadable.Loaded).value.budget.periods.size)

        storage.failingReads += RecurringBudget.FILE_NAME
        repository.reload()
        assertTrue(repository.recurring.value is Loadable.Failed)
        assertTrue(repository.document.value is Loadable.Loaded<BudgetDocument>)
    }

    @Test
    fun theTemplateStartsNoCountdown() {
        val template = RecurringBudget.parse(RecurringBudget.TEMPLATE)

        assertTrue(template.periods.isEmpty())
        assertTrue(template.problems.isEmpty())
    }

    @Test
    fun savingCreatesTheFileButNeverOverwritesAnEditMadeElsewhere(): Unit = runBlocking {
        val storage = FakeStorageBackend()
        val repository = BudgetRepository({ storage }, Dispatchers.Unconfined)
        repository.reload()
        val opened = (repository.recurring.value as Loadable.Loaded).value
        assertEquals(RecurringBudget.TEMPLATE, opened.editableText)

        repository.saveRecurring(opened, "[2026-01-01]\nRent = 700\n")
        assertEquals("[2026-01-01]\nRent = 700\n", storage.files[RecurringBudget.FILE_NAME])

        storage.files[RecurringBudget.FILE_NAME] = "[2026-01-01]\nRent = 900\n"
        assertThrows(ItemGoneException::class.java) { runBlocking { repository.saveRecurring(opened, "lost") } }
        assertEquals("[2026-01-01]\nRent = 900\n", storage.files[RecurringBudget.FILE_NAME])
        assertEquals("[2026-01-01]\nRent = 900\n", (repository.recurring.value as Loadable.Loaded).value.text)
    }
}
