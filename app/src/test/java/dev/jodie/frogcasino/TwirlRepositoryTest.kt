package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.WheelSegment
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TwirlRepositoryTest {

    private val app = TestApp()
    private val files get() = app.storage.files

    @Test
    fun aWinAddsItsPoints(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"

        app.twirl.win(WheelSegment.HUNDRED)

        assertEquals("142\n", files["frogpoints.md"])
        assertEquals(Loadable.Loaded(142L), app.twirl.points.value)
    }

    @Test
    fun aWinBuildsOnTheTotalThatIsOnDiskNow(): Unit = runBlocking {
        files["frogpoints.md"] = "10\n"
        app.twirl.reload()

        files["frogpoints.md"] = "500\n"
        app.twirl.win(WheelSegment.TWO)

        assertEquals("502\n", files["frogpoints.md"])
    }

    @Test
    fun aTotalThatCannotBeUnderstoodIsNeverOverwritten(): Unit = runBlocking {
        for (content in listOf("1,234\n", "forty-two")) {
            files["frogpoints.md"] = content

            assertTrue(runCatching { app.twirl.win(WheelSegment.ONE) }.isFailure)
            assertEquals(content, files["frogpoints.md"])
            assertTrue(app.twirl.points.value is Loadable.Failed)
        }
    }

    @Test
    fun aTotalThatCannotBeReadIsNeverOverwritten(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingReads += "frogpoints.md"

        assertTrue(runCatching { app.twirl.win(WheelSegment.ONE) }.isFailure)
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aFailedWriteLeavesTheTotalAsItWas(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingWrites += "frogpoints.md"

        assertTrue(runCatching { app.twirl.win(WheelSegment.ONE) }.isFailure)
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
}
