package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.repository.SpinCredits
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TwirlRepositoryTest {

    private val app = TestApp()
    private val files get() = app.storage.files

    private fun earnSpins(count: Int) = repeat(count) { app.spins.earn() }

    @Test
    fun aSpinAddsItsPointsAndSpendsOneCredit(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        earnSpins(2)

        val result = app.twirl.spin(WheelSegment.HUNDRED)

        assertEquals(142L, result?.newTotal)
        assertEquals("142\n", files["frogpoints.md"])
        assertEquals(Loadable.Loaded(142L), app.twirl.points.value)
        assertEquals(1, app.spins.state.value)
    }

    @Test
    fun spinningWithoutACreditChangesNothing(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"

        assertNull(app.twirl.spin(WheelSegment.ONE))
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aSpinBuildsOnTheTotalThatIsOnDiskNow(): Unit = runBlocking {
        files["frogpoints.md"] = "10\n"
        app.twirl.reload()
        earnSpins(1)

        files["frogpoints.md"] = "500\n"
        app.twirl.spin(WheelSegment.TWO)

        assertEquals("502\n", files["frogpoints.md"])
    }

    @Test
    fun aTotalThatCannotBeUnderstoodIsNeverOverwritten(): Unit = runBlocking {
        earnSpins(1)
        for (content in listOf("1,234\n", "forty-two")) {
            files["frogpoints.md"] = content

            assertTrue(runCatching { app.twirl.spin(WheelSegment.ONE) }.isFailure)
            assertEquals(content, files["frogpoints.md"])
            assertTrue(app.twirl.points.value is Loadable.Failed)
        }
        assertEquals(1, app.spins.state.value)
    }

    @Test
    fun aTotalThatCannotBeReadIsNeverOverwritten(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingReads += "frogpoints.md"
        earnSpins(1)

        assertTrue(runCatching { app.twirl.spin(WheelSegment.ONE) }.isFailure)
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aFailedWriteKeepsTheCredit(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingWrites += "frogpoints.md"
        earnSpins(1)

        assertTrue(runCatching { app.twirl.spin(WheelSegment.ONE) }.isFailure)
        assertEquals(1, app.spins.state.value)
        assertEquals(Loadable.Loaded(42L), app.twirl.points.value)
    }

    @Test
    fun aMissingOrEmptyPointsFileStartsAtZero(): Unit = runBlocking {
        app.twirl.reload()
        assertEquals(Loadable.Loaded(0L), app.twirl.points.value)
        files["frogpoints.md"] = "\n"
        app.twirl.reload()
        assertEquals(Loadable.Loaded(0L), app.twirl.points.value)

        app.twirl.setTotal(12)
        assertEquals("12\n", files["frogpoints.md"])
    }

    @Test
    fun spinsAreSavedAsTheyChangeAndNeverGoBelowZero() {
        var saved = 5
        val spins = SpinCredits(initial = 1) { saved = it }

        spins.earn()
        assertEquals(2, saved)
        assertTrue(spins.consume())
        assertTrue(spins.consume())
        assertEquals(0, saved)
        assertFalse(spins.consume())
        assertEquals(0, spins.state.value)
        assertEquals(0, SpinCredits(initial = -3) {}.state.value)
    }
}
