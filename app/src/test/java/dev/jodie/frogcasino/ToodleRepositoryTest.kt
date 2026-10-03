package dev.jodie.frogcasino

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.repository.ToodleRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ToodleRepositoryTest {

    @Test
    fun testLoadAndToggle() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_urgent.md", "- [ ] Task 1\n- [x] Task 2\n")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val urgentTodos = repo.todosByPriority.value[Priority.URGENT]
        assertNotNull(urgentTodos)
        assertEquals(2, urgentTodos!!.size)

        val first = urgentTodos[0] as TodoItem.Checkbox
        assertFalse(first.checked)

        // Toggling urgent unchecked todo should check it and return true (trigger twirl!)
        val triggerTwirl = repo.toggleTodo(Priority.URGENT, first.id)
        assertTrue(triggerTwirl)

        val updatedUrgent = repo.todosByPriority.value[Priority.URGENT]!!
        val updatedFirst = updatedUrgent[0] as TodoItem.Checkbox
        assertTrue(updatedFirst.checked)
    }

    @Test
    fun testArchiveCompletedTodos() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_urgent.md", "- [x] Finish app\n- [ ] Keep this\n")
        storage.writeText("toodle_frog.md", "- [x] Eat frog\n")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val archivedCount = repo.archiveCompletedTodos()
        assertEquals(2, archivedCount)

        // Active urgent file should now only have the unchecked item
        val urgentContent = storage.readText("toodle_urgent.md") ?: ""
        assertEquals("- [ ] Keep this\n", urgentContent)

        // Active frog file should be empty
        val frogContent = storage.readText("toodle_frog.md") ?: ""
        assertEquals("", frogContent)

        // Done files should have been created with the archived items
        val today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
        val urgentDone = storage.readText("toodle_done/${today}_urgent.md")
        assertNotNull(urgentDone)
        assertTrue(urgentDone!!.contains("- [x] Finish app"))

        val frogDone = storage.readText("toodle_done/${today}_frog.md")
        assertNotNull(frogDone)
        assertTrue(frogDone!!.contains("- [x] Eat frog"))
    }

    @Test
    fun testReorderTodos() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_urgent.md", "- [ ] A\n- [ ] B\n- [ ] C\n")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val list = repo.todosByPriority.value[Priority.URGENT]!!
        val idA = list[0].id
        val idB = list[1].id
        val idC = list[2].id

        // Move B up -> should be B, A, C
        repo.moveTodoUp(Priority.URGENT, idB)
        var updated = repo.todosByPriority.value[Priority.URGENT]!!
        assertEquals("B", updated[0].text)
        assertEquals("A", updated[1].text)
        assertEquals("C", updated[2].text)

        // Move B down -> should be A, B, C
        repo.moveTodoDown(Priority.URGENT, idB)
        updated = repo.todosByPriority.value[Priority.URGENT]!!
        assertEquals("A", updated[0].text)
        assertEquals("B", updated[1].text)
        assertEquals("C", updated[2].text)

        // Move C to top -> should be C, A, B
        repo.moveTodoToTop(Priority.URGENT, idC)
        updated = repo.todosByPriority.value[Priority.URGENT]!!
        assertEquals("C", updated[0].text)
        assertEquals("A", updated[1].text)
        assertEquals("B", updated[2].text)

        // Move C to bottom -> should be A, B, C
        repo.moveTodoToBottom(Priority.URGENT, idC)
        updated = repo.todosByPriority.value[Priority.URGENT]!!
        assertEquals("A", updated[0].text)
        assertEquals("B", updated[1].text)
        assertEquals("C", updated[2].text)

        // Verify disk content
        val diskContent = storage.readText("toodle_urgent.md")
        assertEquals("- [ ] A\n- [ ] B\n- [ ] C\n", diskContent)
    }

    @Test
    fun testMoveTodoPriority() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_normal.md", "- [ ] Task to elevate\n")
        storage.writeText("toodle_frog.md", "- [ ] Existing frog\n")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val normalTask = repo.todosByPriority.value[Priority.NORMAL]!![0]

        // Move normal task to Frog priority
        repo.moveTodoPriority(Priority.NORMAL, Priority.FROG, normalTask.id)

        // Normal list should be empty
        assertEquals(0, repo.todosByPriority.value[Priority.NORMAL]!!.size)
        // Frog list should have both tasks
        val frogList = repo.todosByPriority.value[Priority.FROG]!!
        assertEquals(2, frogList.size)
        assertEquals("Existing frog", frogList[0].text)
        assertEquals("Task to elevate", frogList[1].text)

        // Verify both files on disk
        assertEquals("", storage.readText("toodle_normal.md"))
        assertEquals("- [ ] Existing frog\n- [ ] Task to elevate\n", storage.readText("toodle_frog.md"))
    }

    @Test
    fun testParseMarkdownWithNotesAndCheckboxes() {
        val markdown = """
            # Urgent Notes
            Remember to test on phone!
            - [ ] Task 1
            - [x] Task 2
            Closing note here.
        """.trimIndent()

        val storage = MockStorageBackend()
        storage.writeText("toodle_urgent.md", markdown)

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val items = repo.todosByPriority.value[Priority.URGENT]!!
        assertEquals(4, items.size)

        // Item 0: Plain text block containing header and note
        assertTrue(items[0] is TodoItem.Plain)
        assertEquals("# Urgent Notes\nRemember to test on phone!", (items[0] as TodoItem.Plain).text)

        // Item 1: Unchecked task
        assertTrue(items[1] is TodoItem.Checkbox)
        assertEquals("Task 1", (items[1] as TodoItem.Checkbox).text)
        assertFalse((items[1] as TodoItem.Checkbox).checked)

        // Item 2: Checked task
        assertTrue(items[2] is TodoItem.Checkbox)
        assertEquals("Task 2", (items[2] as TodoItem.Checkbox).text)
        assertTrue((items[2] as TodoItem.Checkbox).checked)

        // Item 3: Plain closing note
        assertTrue(items[3] is TodoItem.Plain)
        assertEquals("Closing note here.", (items[3] as TodoItem.Plain).text)

        // Count checks: only checkboxes are counted in done/active counts!
        val doneCount = repo.todayDoneCounts.value[Priority.URGENT] ?: 0
        assertEquals(1, doneCount) // only Task 2 is checked
    }

    @Test
    fun testUpdatePlainNote() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_normal.md", "Original Note\n- [ ] Task")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val items = repo.todosByPriority.value[Priority.NORMAL]!!
        val plainItem = items[0] as TodoItem.Plain

        repo.updatePlainNote(Priority.NORMAL, plainItem.id, "Updated Note Content")

        val updatedItems = repo.todosByPriority.value[Priority.NORMAL]!!
        assertEquals("Updated Note Content", updatedItems[0].text)

        val diskContent = storage.readText("toodle_normal.md")
        assertEquals("Updated Note Content\n- [ ] Task\n", diskContent)
    }

    @Test
    fun testConvertBetweenPlainAndCheckbox() {
        val storage = MockStorageBackend()
        storage.writeText("toodle_frog.md", "Notes to turn into task")

        val repo = ToodleRepository(storage)
        repo.reloadAll()

        val items = repo.todosByPriority.value[Priority.FROG]!!
        val plainId = items[0].id

        // Convert plain note to checkbox
        repo.convertPlainToCheckbox(Priority.FROG, plainId)

        var currentItems = repo.todosByPriority.value[Priority.FROG]!!
        assertTrue(currentItems[0] is TodoItem.Checkbox)
        assertEquals("Notes to turn into task", currentItems[0].text)
        assertFalse((currentItems[0] as TodoItem.Checkbox).checked)
        assertEquals("- [ ] Notes to turn into task\n", storage.readText("toodle_frog.md"))

        // Convert back to plain note
        repo.convertCheckboxToPlain(Priority.FROG, plainId)

        currentItems = repo.todosByPriority.value[Priority.FROG]!!
        assertTrue(currentItems[0] is TodoItem.Plain)
        assertEquals("Notes to turn into task", currentItems[0].text)
        assertEquals("Notes to turn into task\n", storage.readText("toodle_frog.md"))
    }
}

