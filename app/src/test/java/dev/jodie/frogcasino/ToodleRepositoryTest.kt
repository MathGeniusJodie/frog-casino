package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.ItemGoneException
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
        app.toodle.lists.value.getValue(priority).valueOrNull!!.items

    private fun id(priority: Priority, text: String): ItemId = app.toodle.id(priority, text)

    @Test
    fun togglingWritesTheFile(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task 1\n- [x] Task 2\n"
        app.toodle.reload()

        app.toodle.setChecked(Priority.NORMAL, id(Priority.NORMAL, "Task 1"), true)

        assertEquals("- [x] Task 1\n- [x] Task 2\n", files["toodle_normal.md"])
        assertTrue((items(Priority.NORMAL)[0] as TodoItem.Checkbox).checked)
    }

    @Test
    fun askingTwiceForTheSameStateChangesNothingTheSecondTime(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] frog\n- [X] done by hand\n"
        app.toodle.reload()
        val frog = id(Priority.FROG, "frog")

        assertTrue(app.toodle.setChecked(Priority.FROG, frog, true))
        assertFalse(app.toodle.setChecked(Priority.FROG, frog, true))
        app.toodle.setChecked(Priority.FROG, id(Priority.FROG, "done by hand"), true)

        assertEquals("- [x] frog\n- [X] done by hand\n", files["toodle_frog.md"])
        assertEquals("- [x] frog\n", files["toodle_done/2026-09-09_frog.md"])
        assertEquals(1, app.spins.state.value)
    }

    @Test
    fun aFileThatCannotBeReadIsNeverOverwritten(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] precious\n"
        app.storage.failingReads += "toodle_urgent.md"
        app.toodle.reload()

        assertTrue(app.toodle.lists.value.getValue(Priority.URGENT) is Loadable.Failed)
        assertTrue(runCatching { app.toodle.addTodo(Priority.URGENT, "new") }.isFailure)
        assertEquals("- [ ] precious\n", files["toodle_urgent.md"])
    }

    @Test
    fun aFailedWriteLeavesTheListAsItWas(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] a\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_urgent.md"

        assertTrue(runCatching { app.toodle.addTodo(Priority.URGENT, "b") }.isFailure)
        assertTrue(runCatching { app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, "a"), true) }.isFailure)

        assertEquals(listOf("a"), items(Priority.URGENT).map { it.text })
        assertFalse((items(Priority.URGENT).single() as TodoItem.Checkbox).checked)
        assertEquals(0, app.spins.state.value)
        assertNull(files["toodle_done/2026-09-09_urgent.md"]?.takeIf { it.isNotEmpty() })
    }

    @Test
    fun editsMadeElsewhereSurviveALocalEdit(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] mine\n"
        app.toodle.reload()
        val mine = id(Priority.FROG, "mine")

        files["toodle_frog.md"] = "# Synced heading\n\n- [ ] theirs\n- [ ] mine\n"
        app.toodle.setChecked(Priority.FROG, mine, true)

        assertEquals("# Synced heading\n\n- [ ] theirs\n- [x] mine\n", files["toodle_frog.md"])
    }

    @Test
    fun editingAnItemThatVanishedFailsAndShowsWhatIsOnDisk(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] mine\n"
        app.toodle.reload()
        val mine = id(Priority.FROG, "mine")

        files["toodle_frog.md"] = "- [ ] theirs\n"
        val result = runCatching { app.toodle.setChecked(Priority.FROG, mine, true) }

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

        app.toodle.move(Priority.URGENT, id(Priority.URGENT, "C"), MoveDirection.UP)
        app.toodle.move(Priority.URGENT, id(Priority.URGENT, "A"), MoveDirection.DOWN)

        assertEquals("- [ ] C\n- [ ] A\n- [ ] B\n", files["toodle_urgent.md"])
    }

    @Test
    fun movingToAnotherPriorityUpdatesBothFiles(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task to elevate\n"
        files["toodle_frog.md"] = "- [ ] Existing frog\n"
        app.toodle.reload()

        app.toodle.updateTodo(Priority.NORMAL, id(Priority.NORMAL, "Task to elevate"), "Task to elevate", Priority.FROG)

        assertEquals("", files["toodle_normal.md"])
        assertEquals("- [ ] Existing frog\n- [ ] Task to elevate\n", files["toodle_frog.md"])
    }

    @Test
    fun changingPriorityTakesNotesAndSubTasksAlong(): Unit = runBlocking {
        files["toodle_normal.md"] = "A note\n- [ ] Parent\n  - [ ] Child\n- [ ] Stays\n"
        app.toodle.reload()

        app.toodle.changePriority(Priority.NORMAL, id(Priority.NORMAL, "A note"), Priority.SNAIL)
        app.toodle.changePriority(Priority.NORMAL, id(Priority.NORMAL, "Parent"), Priority.SNAIL)

        assertEquals("- [ ] Stays\n", files["toodle_normal.md"])
        assertEquals("A note\n- [ ] Parent\n  - [ ] Child\n", files["toodle_snail.md"])
    }

    @Test
    fun changingToTheSamePriorityKeepsTheItem(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] Task\n"
        app.toodle.reload()

        app.toodle.changePriority(Priority.FROG, id(Priority.FROG, "Task"), Priority.FROG)

        assertEquals("- [ ] Task\n", files["toodle_frog.md"])
    }

    @Test
    fun aMoveThatCannotRemoveTheOriginalNeverLosesTheItem(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_normal.md"

        val result = runCatching { app.toodle.updateTodo(Priority.NORMAL, id(Priority.NORMAL, "Task"), "Task", Priority.FROG) }

        assertTrue(result.isFailure)
        assertEquals("- [ ] Task\n", files["toodle_normal.md"])
    }

    @Test
    fun editingATodoCanRenameAndMoveIt(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [x] old name\n"
        app.toodle.reload()

        app.toodle.updateTodo(Priority.NORMAL, id(Priority.NORMAL, "old name"), "new\nname", Priority.SNAIL)

        assertEquals("", files["toodle_normal.md"])
        assertEquals("- [x] new name\n", files["toodle_snail.md"])
    }

    @Test
    fun aSavedNoteIsStoredAsTheItemsItReadsBackAs(): Unit = runBlocking {
        files["toodle_normal.md"] = "Original Note\n- [ ] Task"
        app.toodle.reload()
        val note = id(Priority.NORMAL, "Original Note")

        app.toodle.updateNote(Priority.NORMAL, note, "Updated\n\nSecond paragraph\n- [ ] now a todo")

        assertEquals("Updated\n\nSecond paragraph\n- [ ] now a todo\n- [ ] Task", files["toodle_normal.md"])
        assertEquals(4, items(Priority.NORMAL).size)
        assertEquals(note, items(Priority.NORMAL).first().id)

        app.toodle.updateNote(Priority.NORMAL, note, "   ")
        assertEquals("\nSecond paragraph\n- [ ] now a todo\n- [ ] Task", files["toodle_normal.md"])
    }

    @Test
    fun convertingTurnsEachNoteLineIntoATodoAndBack(): Unit = runBlocking {
        files["toodle_frog.md"] = "first\nsecond\n"
        app.toodle.reload()

        app.toodle.convert(Priority.FROG, items(Priority.FROG).single().id)
        assertEquals("- [ ] first\n- [ ] second\n", files["toodle_frog.md"])

        app.toodle.convert(Priority.FROG, id(Priority.FROG, "first"))
        assertEquals("first\n- [ ] second\n", files["toodle_frog.md"])
    }

    @Test
    fun aDeletedItemCanBePutBackWhereItWas(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] A\n- [ ] B\n- [ ] C\n"
        app.toodle.reload()

        val deleted = app.toodle.delete(Priority.URGENT, id(Priority.URGENT, "B"))
        assertEquals("- [ ] A\n- [ ] C\n", files["toodle_urgent.md"])

        app.toodle.restore(deleted)
        assertEquals("- [ ] A\n- [ ] B\n- [ ] C\n", files["toodle_urgent.md"])
    }

    @Test
    fun checkingAnUrgentOrFrogTodoEarnsASpin(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] big one\n"
        files["toodle_normal.md"] = "- [ ] small one\n"
        app.toodle.reload()
        val big = id(Priority.URGENT, "big one")

        assertTrue(app.toodle.setChecked(Priority.URGENT, big, true))
        assertFalse(app.toodle.setChecked(Priority.NORMAL, id(Priority.NORMAL, "small one"), true))
        assertEquals(1, app.spins.state.value)
        assertEquals(1, app.savedSpins)
    }

    @Test
    fun aTodoIsRecordedInTheDoneFileOfTheDayItIsChecked(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] done monday\n- [ ] done tuesday\n- [x] done elsewhere\n- [ ] \n"
        files["toodle_done/2026-09-07_urgent.md"] = "- [x] earlier"
        app.toodle.reload()

        app.today = LocalDate.of(2026, 9, 7)
        app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, "done monday"), true)
        app.today = LocalDate.of(2026, 9, 8)
        app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, "done tuesday"), true)
        assertFalse(app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, ""), true))

        assertEquals("- [x] done monday\n- [x] done tuesday\n- [x] done elsewhere\n- [x] \n", files["toodle_urgent.md"])
        assertEquals("- [x] earlier\n- [x] done monday\n", files["toodle_done/2026-09-07_urgent.md"])
        assertEquals("- [x] done tuesday\n", files["toodle_done/2026-09-08_urgent.md"])
        assertNull(files["toodle_done/2026-09-08_frog.md"])
    }

    @Test
    fun uncheckingLeavesTheRecordAndTheSpinAlone(): Unit = runBlocking {
        files["toodle_frog.md"] = "- [ ] frog\n"
        app.toodle.reload()
        app.toodle.setChecked(Priority.FROG, id(Priority.FROG, "frog"), true)

        assertFalse(app.toodle.setChecked(Priority.FROG, id(Priority.FROG, "frog"), false))

        assertEquals("- [ ] frog\n", files["toodle_frog.md"])
        assertEquals("- [x] frog\n", files["toodle_done/2026-09-09_frog.md"])
        assertEquals(1, app.spins.state.value)
    }

    @Test
    fun aCheckThatCannotBeRecordedEarnsNoSpin(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] Finish app\n"
        app.storage.failingWrites += "toodle_done/2026-09-09_urgent.md"
        app.toodle.reload()

        assertTrue(runCatching { app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, "Finish app"), true) }.isFailure)

        assertEquals("- [x] Finish app\n", files["toodle_urgent.md"])
        assertEquals(0, app.spins.state.value)
    }

    @Test
    fun aCheckThatCannotBeSavedLeavesNoRecordBehind(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] Finish app\n"
        files["toodle_done/2026-09-09_urgent.md"] = "- [x] earlier\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_urgent.md"

        assertTrue(runCatching { app.toodle.setChecked(Priority.URGENT, id(Priority.URGENT, "Finish app"), true) }.isFailure)

        assertEquals("- [x] earlier\n", files["toodle_done/2026-09-09_urgent.md"])
    }

    @Test
    fun clearingRemovesCheckedTodosWithoutTouchingTheDoneFiles(): Unit = runBlocking {
        files["toodle_urgent.md"] = "# Keep me\n- [x] done\n- [x] done elsewhere\n- [ ] not done\n"
        files["toodle_frog.md"] = "- [x] Eat frog\n"
        files["toodle_normal.md"] = "- [x] stuck\n"
        app.toodle.reload()
        app.storage.failingWrites += "toodle_normal.md"

        val outcome = app.toodle.clearCompleted()

        assertEquals(3, outcome.cleared)
        assertEquals(1, outcome.errors.size)
        assertEquals("# Keep me\n- [ ] not done\n", files["toodle_urgent.md"])
        assertEquals("", files["toodle_frog.md"])
        assertEquals("- [x] stuck\n", files["toodle_normal.md"])
        assertTrue(files.keys.none { it.startsWith("toodle_done/") })
    }

    @Test
    fun aDeletedItemGoesBackBetweenTheSameBlankLines(): Unit = runBlocking {
        files["toodle_urgent.md"] = "# Work\n- [ ] A\n\n# Home\n\n- [ ] B\n"
        app.toodle.reload()

        val deleted = app.toodle.delete(Priority.URGENT, id(Priority.URGENT, "# Home"))
        assertEquals("# Work\n- [ ] A\n\n\n- [ ] B\n", files["toodle_urgent.md"])

        app.toodle.restore(deleted)
        assertEquals("# Work\n- [ ] A\n\n# Home\n\n- [ ] B\n", files["toodle_urgent.md"])
    }

    @Test
    fun aMoveThatFailedHalfWayIsFinishedByTryingAgain(): Unit = runBlocking {
        files["toodle_normal.md"] = "- [ ] Task\n  - [ ] sub\n- [ ] other\n"
        app.toodle.reload()
        val task = id(Priority.NORMAL, "Task")
        app.storage.failingWrites += "toodle_normal.md"
        assertTrue(runCatching { app.toodle.updateTodo(Priority.NORMAL, task, "Task", Priority.FROG) }.isFailure)
        assertEquals("- [ ] Task\n  - [ ] sub\n", files["toodle_frog.md"])

        app.storage.failingWrites.clear()
        app.toodle.updateTodo(Priority.NORMAL, task, "Task", Priority.FROG)

        assertEquals("- [ ] Task\n  - [ ] sub\n", files["toodle_frog.md"])
        assertEquals("- [ ] other\n", files["toodle_normal.md"])
        assertEquals(2, items(Priority.FROG).map { it.id }.distinct().size)
    }

    @Test
    fun deletingATodoTakesItsSubTasksAndUndoBringsThemBack(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [ ] A\n- [ ] B\n  - [ ] b1\n  - [x] b2\n- [ ] C\n"
        app.toodle.reload()

        val deleted = app.toodle.delete(Priority.URGENT, id(Priority.URGENT, "B"))
        assertEquals("- [ ] A\n- [ ] C\n", files["toodle_urgent.md"])

        app.toodle.restore(deleted)
        assertEquals("- [ ] A\n- [ ] B\n  - [ ] b1\n  - [x] b2\n- [ ] C\n", files["toodle_urgent.md"])
    }

    @Test
    fun clearingKeepsACheckedTodoThatStillHasAnUncheckedSubTask(): Unit = runBlocking {
        files["toodle_urgent.md"] = "- [x] open parent\n  - [x] done sub\n  - [ ] open sub\n- [x] done parent\n  - [x] sub\n"
        app.toodle.reload()

        val outcome = app.toodle.clearCompleted()

        assertEquals(3, outcome.cleared)
        assertEquals("- [x] open parent\n  - [ ] open sub\n", files["toodle_urgent.md"])
    }
}
