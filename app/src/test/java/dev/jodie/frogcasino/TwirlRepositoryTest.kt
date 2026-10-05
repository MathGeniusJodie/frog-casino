package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.repository.Ledger
import dev.jodie.frogcasino.repository.NoSpinsException
import dev.jodie.frogcasino.repository.PointsLocation
import dev.jodie.frogcasino.repository.PointsState
import dev.jodie.frogcasino.repository.RewardLedger
import dev.jodie.frogcasino.repository.StorageLedgerStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TwirlRepositoryTest {

    private val parent = FakeStorageBackend()
    private val app = TestApp(FakeStorageBackend(parent))
    private val files get() = app.storage.files

    private fun earnSpins(count: Int) = repeat(count) {
        app.ledger.recordChecked(Priority.URGENT, "todo $it", LocalDate.of(2026, 9, 9))
    }

    @Test
    fun aSpinAddsItsPointsAndSpendsOneCredit(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        earnSpins(2)

        val result = app.twirl.spin(WheelSegment.HUNDRED).getOrThrow()

        assertEquals(142L, result.newTotal)
        assertEquals("142\n", files["frogpoints.md"])
        assertEquals(PointsState.Loaded(142, PointsLocation.LOCAL), app.twirl.points.value)
        assertEquals(1, app.ledger.state.value.spinCredits)
    }

    @Test
    fun spinningWithoutACreditChangesNothing(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"

        assertTrue(app.twirl.spin(WheelSegment.ONE).exceptionOrNull() is NoSpinsException)
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aSpinBuildsOnTheTotalThatIsOnDiskNow(): Unit = runBlocking {
        files["frogpoints.md"] = "10\n"
        app.twirl.reload()
        earnSpins(1)

        files["frogpoints.md"] = "500\n" // synced in from another device
        app.twirl.spin(WheelSegment.TWO).getOrThrow()

        assertEquals("502\n", files["frogpoints.md"])
    }

    @Test
    fun aTotalThatCannotBeUnderstoodIsNeverOverwritten(): Unit = runBlocking {
        earnSpins(1)
        for (content in listOf("1,234\n", "", "forty-two")) {
            files["frogpoints.md"] = content

            assertTrue(app.twirl.spin(WheelSegment.ONE).isFailure)
            assertEquals(content, files["frogpoints.md"])
            assertTrue(app.twirl.points.value is PointsState.Unreadable)
        }
        assertEquals(1, app.ledger.state.value.spinCredits)
    }

    @Test
    fun aTotalThatCannotBeReadIsNeverOverwritten(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingReads += "frogpoints.md"
        earnSpins(1)

        assertTrue(app.twirl.spin(WheelSegment.ONE).isFailure)
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aFailedWriteKeepsTheCredit(): Unit = runBlocking {
        files["frogpoints.md"] = "42\n"
        app.storage.failingWrites += "frogpoints.md"
        earnSpins(1)

        assertTrue(app.twirl.spin(WheelSegment.ONE).isFailure)
        assertEquals(1, app.ledger.state.value.spinCredits)
        assertEquals(PointsState.Loaded(42, PointsLocation.LOCAL), app.twirl.points.value)
    }

    @Test
    fun pointsInTheParentFolderAreUsedAndUpdatedThere(): Unit = runBlocking {
        parent.files["frogpoints.md"] = "7\n"
        earnSpins(1)

        app.twirl.reload()
        assertEquals(PointsState.Loaded(7, PointsLocation.PARENT), app.twirl.points.value)

        app.twirl.spin(WheelSegment.EIGHT).getOrThrow()
        assertEquals("15\n", parent.files["frogpoints.md"])
        assertNull(files["frogpoints.md"])
    }

    @Test
    fun samplePointsNeverShadowAnExistingTotal(): Unit = runBlocking {
        parent.files["frogpoints.md"] = "7\n"
        app.twirl.seedIfMissing(42).getOrThrow()
        assertNull(files["frogpoints.md"])

        parent.files.clear()
        app.twirl.seedIfMissing(42).getOrThrow()
        assertEquals("42\n", files["frogpoints.md"])
    }

    @Test
    fun aMissingPointsFileStartsAtZero(): Unit = runBlocking {
        app.twirl.reload()
        assertEquals(PointsState.Loaded(0, PointsLocation.LOCAL), app.twirl.points.value)

        app.twirl.setTotal(12).getOrThrow()
        assertEquals("12\n", files["frogpoints.md"])
    }

    @Test
    fun theLedgerSurvivesARestartAndACorruptFileStartsAfresh() {
        val storage = FakeStorageBackend()
        val first = RewardLedger(StorageLedgerStore(storage))
        assertTrue(first.recordChecked(Priority.FROG, "eat: the frog", LocalDate.of(2026, 9, 9)))
        first.recordUnchecked(Priority.FROG, "eat: the frog")

        val second = RewardLedger(StorageLedgerStore(storage))
        assertFalse(second.recordChecked(Priority.FROG, "eat: the frog", LocalDate.of(2026, 9, 10)))
        assertEquals(1, second.state.value.spinCredits)
        assertEquals(LocalDate.of(2026, 9, 10), second.state.value.completionDate(Priority.FROG, "eat: the frog"))

        storage.files["ledger.json"] = "{ not json"
        val third = RewardLedger(StorageLedgerStore(storage)).apply { load() }
        assertEquals(Ledger(), third.state.value)
    }
}
