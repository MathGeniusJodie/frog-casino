package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Category
import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.Loadable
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
import java.time.LocalDate

class BudgetTest {

    private val storage = FakeStorageBackend()
    private val repository = BudgetRepository({ storage }, Dispatchers.Unconfined)
    private val file get() = storage.files[BudgetDocument.FILE_NAME]

    private fun entry(description: String, amount: String, category: String? = null, date: String = "2026-10-19") =
        BudgetEntry.of(LocalDate.parse(date), description, Cents.parse(amount)!!, Category.of(category))

    private val loaded get() = (repository.document.value as Loadable.Loaded).value

    @Test
    fun parsesEntriesCommentsAndCategories() {
        val document = BudgetDocument.parse(
            """
            # my budget
            title,amount,date,category
            Paycheck,1500.00,2026-10-01,Income
            "Coffee, large",-4.5,2026-10-02,Food

            Bus,-2.75,2026-10-03
            """.trimIndent() + "\n"
        )

        assertEquals(3, document.entries.size)
        assertEquals("Coffee, large", document.entries[1].value.entry.description)
        assertNull(document.entries[2].value.entry.category)
        assertEquals(listOf("Food", "Income"), document.categories.map { it.name })
        assertEquals(BigDecimal("1492.75"), document.balance)
        assertTrue(document.problems.isEmpty())
    }

    @Test
    fun badLinesAreReportedAndKept() {
        val text = "Nope,5,2026-13-01\nNope,five,2026-10-01\nFine,5,2026-10-01\n\"unclosed,1,2\n"
        val document = BudgetDocument.parse(text)

        assertEquals(listOf(0, 1, 3), document.problems.map { it.index })
        assertEquals(BigDecimal("5.00"), document.balance)
        assertEquals(text, document.serialize())
    }

    @Test
    fun onlyTheFirstRowCanBeAHeader() {
        val document = BudgetDocument.parse("# notes\nDescription,Amount,Date\nA,-1,2026-10-01\nB,-2,date\n")

        assertEquals(1, document.entries.size)
        assertEquals(listOf(3), document.problems.map { it.index })
    }

    @Test
    fun aDescriptionStartingWithAHashIsntAComment() {
        val written = entry("#1 fan", "-3")
        assertEquals(BudgetLine.Entry(written, written.toCsv()), BudgetDocument.parseLine(written.toCsv()))
    }

    @Test
    fun amountsAreWholeCents() {
        assertEquals(Cents(-1250), Cents.parse("-$12.50"))
        assertEquals(Cents(300), Cents.parse("3"))
        assertNull(Cents.parse("1.005"))
        assertNull(Cents.parse("abc"))
    }

    @Test
    fun anEntryCantBreakItsLine() {
        val written = entry("two\nlines", "-1", category = "  ")
        assertEquals("two lines", written.description)
        assertNull(written.category)
        assertEquals(BudgetLine.Entry(written, written.toCsv()), BudgetDocument.parseLine(written.toCsv()))
    }

    @Test
    fun addingKeepsEverythingElseAsWritten(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = "# hand written\r\n Rent ,-900 , 2026-01-01\r\n"

        repository.add(entry("Lunch, with \"Sam\"", "-12", category = "Food"))

        assertEquals(
            "# hand written\r\n Rent ,-900 , 2026-01-01\r\n\"Lunch, with \"\"Sam\"\"\",-12.00,2026-10-19,Food\r\n",
            file,
        )
        assertEquals(BigDecimal("-912.00"), loaded.balance)
    }

    @Test
    fun aNewFileGetsAHeaderComment(): Unit = runBlocking {
        repository.add(entry("Gift", "20"))

        assertEquals("${BudgetDocument.HEADER_COMMENT}\nGift,20.00,2026-10-19\n", file)
    }

    @Test
    fun deleteFindsTheEntryEvenIfLinesMovedAndUndoPutsItBack(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = "A,-1,2026-10-01\nB,-2,2026-10-02\n"
        repository.reload()
        val shown = loaded.lines[1] as BudgetLine.Entry

        storage.files[BudgetDocument.FILE_NAME] = "# added elsewhere\nA,-1,2026-10-01\nB,-2,2026-10-02\n"
        val deleted = repository.delete(shown, 1)

        assertEquals("# added elsewhere\nA,-1,2026-10-01\n", file)
        repository.restore(deleted)
        assertEquals("# added elsewhere\nA,-1,2026-10-01\nB,-2,2026-10-02\n", file)
    }

    @Test
    fun editingRewritesOnlyThatLine(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = "# keep\n A , -1 , 2026-10-01\nB,-2,2026-10-02\n"
        repository.reload()
        val (index, shown) = loaded.entries.first()

        repository.update(shown, index, entry("A, again", "-1.5", category = "Food", date = "2026-10-03"))

        assertEquals("# keep\n\"A, again\",-1.50,2026-10-03,Food\nB,-2,2026-10-02\n", file)
    }

    @Test
    fun savingAnUnchangedEntryKeepsItsLineAsWritten(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = " A , -1 , 2026-10-01\n"
        repository.reload()
        val (index, shown) = loaded.entries.single()

        repository.update(shown, index, shown.entry)

        assertEquals(" A , -1 , 2026-10-01\n", file)
    }

    @Test
    fun deletingAnEntryThatIsGoneChangesNothing(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = "A,-1,2026-10-01\n"
        repository.reload()
        val shown = loaded.entries.single().value

        storage.files[BudgetDocument.FILE_NAME] = "A,-5,2026-10-01\n"
        assertThrows(ItemGoneException::class.java) { runBlocking { repository.delete(shown, 0) } }
        assertEquals("A,-5,2026-10-01\n", file)
    }

    @Test
    fun anUnreadableFileIsNeverOverwritten(): Unit = runBlocking {
        storage.files[BudgetDocument.FILE_NAME] = "A,-1,2026-10-01\n"
        storage.failingReads += BudgetDocument.FILE_NAME

        assertThrows(java.io.IOException::class.java) { runBlocking { repository.add(entry("B", "1")) } }
        assertEquals("A,-1,2026-10-01\n", file)
        assertTrue(repository.document.value is Loadable.Failed)
    }
}
