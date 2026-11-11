package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.Emoji
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Price
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.model.TreatLogCsv
import dev.jodie.frogcasino.model.TreatsCsv
import dev.jodie.frogcasino.repository.CsvRepository
import dev.jodie.frogcasino.repository.NotEnoughFrogpointsException
import dev.jodie.frogcasino.repository.TreatShop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class TreatsTest {

    private val app = TestApp()
    private val files get() = app.storage.files
    private val treats = CsvRepository(TreatsCsv, { app.storage }, Dispatchers.Unconfined)
    private val log = CsvRepository(TreatLogCsv, { app.storage }, Dispatchers.Unconfined)
    private val shop = TreatShop(treats, log, app.twirl) { app.today }

    private fun shown(text: String) = (treats.document.value as Loadable.Loaded).value.entries.single { it.value.item.name == text }

    @Test
    fun moneyCostsTenFrogpointsPerDollarRoundedUp() {
        assertEquals(500L, Price.parse("$50")!!.frogpoints)
        assertEquals(126L, Price.parse("$12.55")!!.frogpoints)
    }

    @Test
    fun timeCostsAFrogpointPerMinute() {
        assertEquals(30L, Price.parse("30min")!!.frogpoints)
        assertEquals(120L, Price.parse("2h")!!.frogpoints)
        assertEquals(90L, Price.parse("1h 30min")!!.frogpoints)
        assertEquals("90min", Price.parse("1h30MIN").toString())
    }

    @Test
    fun aPriceMustSayWhatItIsAndBeMoreThanNothing() {
        for (text in listOf("50", "", "h", "$0", "-$5", "0min", "five min", "99999999999999999999min")) {
            assertNull(text, Price.parse(text))
        }
    }

    @Test
    fun parsesTreatsAndKeepsBadLines() {
        val text = "treat,price\nHeadphones,$49.99\n\"Games, guilt free\",1h\nCake,12\n"
        val document = TreatsCsv.parseDocument(text)

        assertEquals(listOf("Headphones", "Games, guilt free"), document.entries.map { it.value.item.name })
        assertEquals(listOf(3), document.problems.map { it.index })
        assertEquals(text, document.serialize())
    }

    @Test
    fun aWrittenTreatReadsBackTheSame() {
        val treat = Treat.of("#1 nap,\nlong", Price.Money.of(Cents(1250))!!)!!
        val line = TreatsCsv.line(treat)

        assertEquals(line, TreatsCsv.parseLine(line.raw))
        assertEquals("\"#1 nap, long\",$12.50", line.raw)
    }

    @Test
    fun aNewFileGetsAHeaderComment(): Unit = runBlocking {
        treats.add(Treat.of("Nap", Price.Time.of(20)!!)!!)

        assertEquals("${TreatsCsv.headerComment}\nNap,20min\n", files[TreatsCsv.fileName])
    }

    @Test
    fun spendingTakesThePointsOff(): Unit = runBlocking {
        files["frogpoints.md"] = "500\n"

        app.twirl.spend(499)

        assertEquals("1\n", files["frogpoints.md"])
        assertEquals(Loadable.Loaded(1L), app.twirl.points.value)
    }

    @Test
    fun spendingMoreThanTheTotalChangesNothing(): Unit = runBlocking {
        files["frogpoints.md"] = "40\n"

        val e = assertThrows(NotEnoughFrogpointsException::class.java) { runBlocking { app.twirl.spend(50) } }

        assertEquals(10L, e.missing)
        assertEquals("40\n", files["frogpoints.md"])
    }

    @Test
    fun deletingATreatCanBeUndone(): Unit = runBlocking {
        files[TreatsCsv.fileName] = "Cake,30min\nBook,$15\n"
        treats.reload()
        val (index, line) = (treats.document.value as Loadable.Loaded).value.entries.first()

        val deleted = treats.delete(line, index)
        assertEquals("Book,$15\n", files[TreatsCsv.fileName])

        treats.restore(deleted)
        assertEquals("Cake,30min\nBook,$15\n", files[TreatsCsv.fileName])
    }

    @Test
    fun buyingSpendsThePointsAndTakesTheTreatOff(): Unit = runBlocking {
        files["frogpoints.md"] = "600\n"
        files[TreatsCsv.fileName] = "Cake,30min\nBook,$15\n"
        treats.reload()
        val (index, line) = shown("Book")

        shop.buy(line, index, keep = false)

        assertEquals("450\n", files["frogpoints.md"])
        assertEquals("Cake,30min\n", files[TreatsCsv.fileName])
        assertEquals("${TreatLogCsv.headerComment}\n2026-09-09,Book,\$15.00,150\n", files[TreatLogCsv.fileName])
    }

    @Test
    fun aKeptTreatStaysOnTheList(): Unit = runBlocking {
        files["frogpoints.md"] = "40\n"
        files[TreatsCsv.fileName] = "Cake,30min\n"
        treats.reload()
        val (index, line) = shown("Cake")

        shop.buy(line, index, keep = true)

        assertEquals("10\n", files["frogpoints.md"])
        assertEquals("Cake,30min\n", files[TreatsCsv.fileName])
    }

    @Test
    fun notEnoughPointsBuysNothing(): Unit = runBlocking {
        files["frogpoints.md"] = "20\n"
        files[TreatsCsv.fileName] = "Cake,30min\n"
        treats.reload()
        val (index, line) = shown("Cake")

        assertThrows(NotEnoughFrogpointsException::class.java) { runBlocking { shop.buy(line, index, keep = false) } }

        assertEquals("20\n", files["frogpoints.md"])
        assertEquals("Cake,30min\n", files[TreatsCsv.fileName])
        assertNull(files[TreatLogCsv.fileName])
    }

    @Test
    fun aTreatThatCantBeRemovedGivesThePointsBack(): Unit = runBlocking {
        files["frogpoints.md"] = "40\n"
        files[TreatsCsv.fileName] = "Cake,30min\n"
        treats.reload()
        val (index, line) = shown("Cake")
        app.storage.failingWrites += TreatsCsv.fileName

        assertThrows(java.io.IOException::class.java) { runBlocking { shop.buy(line, index, keep = false) } }

        assertEquals("40\n", files["frogpoints.md"])
        assertEquals("Cake,30min\n", files[TreatsCsv.fileName])
        assertNull(files[TreatLogCsv.fileName])
    }

    @Test
    fun anEmojiIsOneCharacterHoweverManyCodePoints() {
        assertEquals("👩‍🍳", Emoji.of(" 👩‍🍳 ")?.text)
        assertEquals("👍🏽", Emoji.of("👍🏽")?.text)
        for (text in listOf("", " ", "🍰🍰", "cake")) {
            assertNull(text, Emoji.of(text))
        }
    }

    @Test
    fun theEmojiIsAnOptionalThirdField() {
        val text = "Cake,30min,🍰\nBook,\$15\nNap,20min,\nBad,1h,🍰🍰\n"
        val document = TreatsCsv.parseDocument(text)

        assertEquals(listOf("🍰", null, null), document.entries.map { it.value.item.emoji?.text })
        assertEquals(listOf(3), document.problems.map { it.index })
        assertEquals(text, document.serialize())
        assertEquals("Cake,30min,🍰", TreatsCsv.line(Treat.of("Cake", Price.Time.of(30)!!, Emoji.of("🍰"))!!).raw)
        assertEquals("Book,\$15.00", TreatsCsv.line(Treat.of("Book", Price.Money.of(Cents(1500))!!)!!).raw)
    }

    @Test
    fun aPurchaseIsLoggedEvenIfTheTreatIsKept(): Unit = runBlocking {
        files["frogpoints.md"] = "100\n"
        files[TreatsCsv.fileName] = "Cake,30min,🍰\n"
        files[TreatLogCsv.fileName] = "2026-09-01,Nap,20min,20\n"
        treats.reload()
        val (index, line) = shown("Cake")

        shop.buy(line, index, keep = true)

        assertEquals("2026-09-01,Nap,20min,20\n2026-09-09,Cake,30min,30,🍰\n", files[TreatLogCsv.fileName])
    }

    @Test
    fun aLoggedPurchaseReadsBackTheSame() {
        val text = "date,treat,price,frogpoints,emoji\n2026-09-09,\"Games, guilt free\",1h,60,🎮\n2026-09-10,Book,\$15,999\n2026-09-10,Book,\$15,0\n"
        val document = TreatLogCsv.parseDocument(text)

        assertEquals(listOf(60L, 999L), document.entries.map { it.value.item.frogpoints })
        assertEquals(listOf(3), document.problems.map { it.index })
        assertEquals(text, document.serialize())
    }

    @Test
    fun aPurchaseThatCantBeLoggedIsStillBought(): Unit = runBlocking {
        files["frogpoints.md"] = "40\n"
        files[TreatsCsv.fileName] = "Cake,30min\n"
        treats.reload()
        val (index, line) = shown("Cake")
        app.storage.failingWrites += TreatLogCsv.fileName

        assertThrows(java.io.IOException::class.java) { runBlocking { shop.buy(line, index, keep = false) } }

        assertEquals("10\n", files["frogpoints.md"])
        assertEquals("", files[TreatsCsv.fileName].orEmpty())
    }
}
