package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.repository.ItemGoneException
import dev.jodie.frogcasino.repository.ListState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ToodleRepositoryTest {

    private val app = TestApp()
    private val files get() = app.storage.files

    private fun items(priority: Priority): List<TodoItem> =
        (app.toodle.lists.value.getValue(priority) as ListState.Loaded).document.items

    private fun id(priority: Priority, text: String): ItemId = items(priority).single { it.text == text }.id

    @Test
    fun togglingWritesTheFileAndReportsTheNewState(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task 1\n- [x] Task 2\n"
        app.toodle.reload()

        val outcome = app.toodle.toggle(Priority.NORMAL, id(Priority.NORMAL, "Task 1")).getOrThrow()

        assertTrue(outcome.checked)
        assertEquals("- [x] Task 1\n- [x] Task 2\n", files["toodle_normal.md"])
        assertTrue((items(Priority.NORMAL)[0] as TodoItem.Checkbox).checked)
    }

    @Test
    fun aFileThatCannotBeReadIsNeverOverwritten(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] precious\n"
        app.storage.failingReads += "toodle_urgent.md"
        app.toodle.reload()

        assertTrue(app.toodle.lists.value.getValue(Priority.URGENT) is ListState.Unreadable)
        assertTrue(app.toodle.addTodo(Priority.URGENT, "new").isFailure)
        assertEquals("- [ ] precious\n", files["toodle_urgent.md"])
    }

    @Test
    fun aFailedWriteLeavesTheListAsItWas(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] a\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_urgent.md"

        assertTrue(app.toodle.addTodo(Priority.URGENT, "b").isFailure)
        assertTrue(app.toodle.toggle(Priority.URGENT, id(Priority.URGENT, "a")).isFailure)

        assertEquals(listOf("a"), items(Priority.URGENT).map { it.text })
        assertFalse((items(Priority.URGENT).single() as TodoItem.Checkbox).checked)
        assertEquals(0, app.ledger.state.value.spinCredits)
    }

    @Test
    fun editsMadeElsewhereSurviveALocalEdit(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] mine\n"
        app.toodle.reload()
        val mine = id(Priority.FROG, "mine")

        // Another device syncs in a change while this one still shows the old list.
        files["toodle_frog.md"] = "# Synced heading\n\n- [ ] theirs\n- [ ] mine\n"
        app.toodle.toggle(Priority.FROG, mine).getOrThrow()

        assertEquals("# Synced heading\n\n- [ ] theirs\n- [x] mine\n", files["toodle_frog.md"])
    }

    @Test
    fun editingAnItemThatVanishedFailsAndShowsWhatIsOnDisk(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] mine\n"
        app.toodle.reload()
        val mine = id(Priority.FROG, "mine")

        files["toodle_frog.md"] = "- [ ] theirs\n"
        val result = app.toodle.toggle(Priority.FROG, mine)

        assertTrue(result.exceptionOrNull() is ItemGoneException)
        assertEquals("- [ ] theirs\n", files["toodle_frog.md"])
        assertEquals(listOf("theirs"), items(Priority.FROG).map { it.text })
    }

    @Test
    fun itemsKeepTheirIdsAcrossAReload(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] a\nnote\n"
        app.toodle.reload()
        val before = items(Priority.URGENT).map { it.id }

        files["toodle_urgent.md"] = "- [ ] new\n- [x] a\nnote\n"
        app.toodle.reload()

        assertEquals(before, items(Priority.URGENT).drop(1).map { it.id })
    }

    @Test
    fun reorderingIsWrittenToDisk(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] A\n- [ ] B\n- [ ] C\n"
        app.toodle.reload()

        app.toodle.move(Priority.URGENT, id(Priority.URGENT, "C"), MoveDirection.TOP).getOrThrow()
        app.toodle.move(Priority.URGENT, id(Priority.URGENT, "A"), MoveDirection.DOWN).getOrThrow()

        assertEquals("- [ ] C\n- [ ] B\n- [ ] A\n", files["toodle_urgent.md"])
    }

    @Test
    fun movingToAnotherPriorityUpdatesBothFiles(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task to elevate\n"
        files["toodle_frog.md"] = "- [ ] Existing frog\n"
        app.toodle.reload()

        app.toodle.moveToPriority(Priority.NORMAL, Priority.FROG, id(Priority.NORMAL, "Task to elevate")).getOrThrow()

        assertEquals("", files["toodle_normal.md"])
        assertEquals("- [ ] Existing frog\n- [ ] Task to elevate\n", files["toodle_frog.md"])
    }

    @Test
    fun aMoveThatCannotRemoveTheOriginalNeverLosesTheItem(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_normal.md"

        val result = app.toodle.moveToPriority(Priority.NORMAL, Priority.FROG, id(Priority.NORMAL, "Task"))

        assertTrue(result.isFailure)
        assertEquals("- [ ] Task\n", files["toodle_normal.md"])
    }

    @Test
    fun editingATodoCanRenameAndMoveIt(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [x] old name\n"
        app.toodle.reload()

        app.toodle.updateTodo(Priority.NORMAL, id(Priority.NORMAL, "old name"), "new\nname", Priority.SNAIL).getOrThrow()

        assertEquals("", files["toodle_normal.md"])
        assertEquals("- [x] new name\n", files["toodle_snail.md"])
    }

    @Test
    fun aSavedNoteIsStoredAsTheItemsItReadsBackAs(): Unit = runBlocking {
        files["toodle_normal.md"] = "Original Note\n- [ ] Task"
        app.toodle.reload()
        val note = id(Priority.NORMAL, "Original Note")

        app.toodle.updateNote(Priority.NORMAL, note, "Updated\n\nSecond paragraph\n- [ ] now a todo").getOrThrow()

        assertEquals("Updated\n\nSecond paragraph\n- [ ] now a todo\n- [ ] Task", files["toodle_normal.md"])
        assertEquals(4, items(Priority.NORMAL).size)
        assertEquals(note, items(Priority.NORMAL).first().id)

        app.toodle.updateNote(Priority.NORMAL, note, "   ").getOrThrow()
        assertEquals("\nSecond paragraph\n- [ ] now a todo\n- [ ] Task", files["toodle_normal.md"])
    }

    @Test
    fun convertingTurnsEachNoteLineIntoATodoAndBack(): Unit = runBlocking {
        files["toodle_frog.md"] = "first\nsecond\n"
        app.toodle.reload()

        app.toodle.convert(Priority.FROG, items(Priority.FROG).single().id).getOrThrow()
        assertEquals("- [ ] first\n- [ ] second\n", files["toodle_frog.md"])

        app.toodle.convert(Priority.FROG, id(Priority.FROG, "first")).getOrThrow()
        assertEquals("first\n- [ ] second\n", files["toodle_frog.md"])
    }

    @Test
    fun aDeletedItemCanBePutBackWhereItWas(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] A\n- [ ] B\n- [ ] C\n"
        app.toodle.reload()

        val deleted = app.toodle.delete(Priority.URGENT, id(Priority.URGENT, "B")).getOrThrow()
        assertEquals("- [ ] A\n- [ ] C\n", files["toodle_urgent.md"])

        app.toodle.restore(deleted).getOrThrow()
        assertEquals("- [ ] A\n- [ ] B\n- [ ] C\n", files["toodle_urgent.md"])
    }

    @Test
    fun aTodoEarnsItsSpinOnlyOnce(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] big one\n"
        files["toodle_normal.md"] = "- [ ] small one\n"
        app.toodle.reload()
        val big = id(Priority.URGENT, "big one")

        assertTrue(app.toodle.toggle(Priority.URGENT, big).getOrThrow().spinEarned)
        assertFalse(app.toodle.toggle(Priority.URGENT, big).getOrThrow().spinEarned)
        assertFalse(app.toodle.toggle(Priority.URGENT, big).getOrThrow().spinEarned)
        assertFalse(app.toodle.toggle(Priority.NORMAL, id(Priority.NORMAL, "small one")).getOrThrow().spinEarned)

        assertEquals(1, app.ledger.state.value.spinCredits)
        assertEquals(1, app.ledgerStore.saved.spinCredits)
    }

    @Test
    fun archivingFilesEachTodoUnderTheDayItWasCompleted(): Unit = runBlocking {
        files["toodle_urgent.md"] = "# Keep me\n- [ ] done monday\n- [ ] done tuesday\n- [x] done elsewhere\n- [ ] not done\n- [x] \n"
        files["toodle_done/2026-09-07_urgent.md"] = "- [x] earlier"
        app.toodle.reload()

        app.clock.date = LocalDate.of(2026, 9, 7)
        app.toodle.toggle(Priority.URGENT, id(Priority.URGENT, "done monday")).getOrThrow()
        app.clock.date = LocalDate.of(2026, 9, 8)
        app.toodle.toggle(Priority.URGENT, id(Priority.URGENT, "done tuesday")).getOrThrow()
        app.clock.date = LocalDate.of(2026, 9, 9)

        val outcome = app.toodle.archiveCompleted()

        assertEquals(3, outcome.archived)
        assertEquals(emptyList<String>(), outcome.errors)
        assertEquals("# Keep me\n- [ ] not done\n", files["toodle_urgent.md"])
        assertEquals("- [x] earlier\n- [x] done monday\n", files["toodle_done/2026-09-07_urgent.md"])
        assertEquals("- [x] done tuesday\n", files["toodle_done/2026-09-08_urgent.md"])
        assertEquals("- [x] done elsewhere\n", files["toodle_done/2026-09-09_urgent.md"])
        assertNull(files["toodle_done/2026-09-09_frog.md"])
    }

    @Test
    fun aTodoThatCouldNotBeArchivedStaysInTheList(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [x] Finish app\n- [ ] Keep this\n"
        files["toodle_frog.md"] = "- [x] Eat frog\n"
        app.storage.failingWrites += "toodle_done/2026-09-09_urgent.md"
        app.toodle.reload()

        val outcome = app.toodle.archiveCompleted()

        assertEquals(1, outcome.archived)
        assertEquals(1, outcome.errors.size)
        assertEquals("- [x] Finish app\n- [ ] Keep this\n", files["toodle_urgent.md"])
        assertEquals("", files["toodle_frog.md"])
        assertEquals("- [x] Eat frog\n", files["toodle_done/2026-09-09_frog.md"])
    }

    @Test
    fun sampleFilesNeverReplaceExistingOnes(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] real\n"

        app.toodle.seedMissing(mapOf(Priority.URGENT to "- [ ] sample\n", Priority.FROG to "- [ ] sample\n")).getOrThrow()

        assertEquals("- [ ] real\n", files["toodle_urgent.md"])
        assertEquals("- [ ] sample\n", files["toodle_frog.md"])
    }
}
