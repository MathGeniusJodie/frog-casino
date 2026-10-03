package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.PriorityTodos
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class ToodleRepository(private var storage: StorageBackend) {

    private val _todosByPriority = MutableStateFlow<Map<Priority, List<TodoItem>>>(emptyMap())
    val todosByPriority: StateFlow<Map<Priority, List<TodoItem>>> = _todosByPriority.asStateFlow()

    private val _todayDoneCounts = MutableStateFlow<Map<Priority, Int>>(emptyMap())
    val todayDoneCounts: StateFlow<Map<Priority, Int>> = _todayDoneCounts.asStateFlow()

    private val _highlightedTodoId = MutableStateFlow<String?>(null)
    val highlightedTodoId: StateFlow<String?> = _highlightedTodoId.asStateFlow()

    private val dateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun updateStorage(newStorage: StorageBackend) {
        storage = newStorage
        reloadAll()
    }

    fun reloadAll() {
        val map = mutableMapOf<Priority, List<TodoItem>>()
        for (priority in Priority.entries) {
            val content = storage.readText(priority.fileName) ?: ""
            val items = if (content.isEmpty()) {
                emptyList()
            } else {
                parseMarkdownFile(content)
            }
            map[priority] = items
        }
        _todosByPriority.value = map
        refreshDoneCounts()
    }

    fun parseMarkdownFile(content: String): List<TodoItem> {
        val lines = content.lines()
        val result = mutableListOf<TodoItem>()
        val currentPlainLines = mutableListOf<String>()

        fun flushPlain() {
            if (currentPlainLines.isNotEmpty()) {
                val text = currentPlainLines.joinToString("\n").trim()
                if (text.isNotEmpty()) {
                    result.add(TodoItem.Plain(text = text))
                }
                currentPlainLines.clear()
            }
        }

        for (line in lines) {
            val trimmed = line.trim()
            val isCheckbox = trimmed.startsWith("- [ ]") || trimmed.startsWith("- [x]") || trimmed.startsWith("- [X]")
            if (isCheckbox) {
                flushPlain()
                result.add(TodoItem.parse(line))
            } else {
                currentPlainLines.add(line)
            }
        }
        flushPlain()
        return result
    }

    private fun savePriority(priority: Priority, items: List<TodoItem>) {
        val content = items.joinToString("\n") { it.serialize() } + if (items.isNotEmpty()) "\n" else ""
        storage.writeText(priority.fileName, content)
        val current = _todosByPriority.value.toMutableMap()
        current[priority] = items
        _todosByPriority.value = current
        refreshDoneCounts()
    }

    /**
     * Toggles check state of a todo.
     * Returns true if the todo was checked and belongs to URGENT or FROG,
     * triggering a prize wheel spin recommendation!
     */
    fun toggleTodo(priority: Priority, id: String): Boolean {
        val items = _todosByPriority.value[priority] ?: return false
        var newlyChecked = false
        val updated = items.map { item ->
            if (item.id == id && item is TodoItem.Checkbox) {
                val nextChecked = !item.checked
                if (nextChecked) newlyChecked = true
                item.copy(checked = nextChecked)
            } else {
                item
            }
        }
        savePriority(priority, updated)

        if (newlyChecked && _highlightedTodoId.value == id) {
            _highlightedTodoId.value = null
        }

        return newlyChecked && (priority == Priority.URGENT || priority == Priority.FROG)
    }

    fun addTodo(priority: Priority, text: String) {
        if (text.isBlank()) return
        val current = _todosByPriority.value[priority] ?: emptyList()
        val newItem = TodoItem.Checkbox(text = text.trim(), checked = false)
        savePriority(priority, current + newItem)
    }

    fun addPlainNote(priority: Priority, text: String) {
        if (text.isBlank()) return
        val current = _todosByPriority.value[priority] ?: emptyList()
        val newItem = TodoItem.Plain(text = text.trim())
        savePriority(priority, current + newItem)
    }

    fun updateTodoText(priority: Priority, id: String, newText: String) {
        updateTodo(priority, id, newText, priority)
    }

    fun updatePlainNote(priority: Priority, id: String, newText: String) {
        val items = _todosByPriority.value[priority] ?: return
        if (newText.isBlank()) {
            deleteTodo(priority, id)
            return
        }
        val updated = items.map { item ->
            if (item.id == id && item is TodoItem.Plain) {
                item.copy(text = newText.trim())
            } else {
                item
            }
        }
        savePriority(priority, updated)
    }

    fun convertPlainToCheckbox(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority] ?: return
        val updated = items.map { item ->
            if (item.id == id && item is TodoItem.Plain) {
                TodoItem.Checkbox(text = item.text, checked = false, id = item.id)
            } else {
                item
            }
        }
        savePriority(priority, updated)
    }

    fun convertCheckboxToPlain(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority] ?: return
        val updated = items.map { item ->
            if (item.id == id && item is TodoItem.Checkbox) {
                TodoItem.Plain(text = item.text, id = item.id)
            } else {
                item
            }
        }
        savePriority(priority, updated)
    }

    fun updateTodo(priority: Priority, id: String, newText: String, newPriority: Priority) {
        val items = _todosByPriority.value[priority] ?: return
        val existingItem = items.find { it.id == id } ?: return
        val updatedItem = when (existingItem) {
            is TodoItem.Checkbox -> existingItem.copy(text = newText.trim())
            is TodoItem.Plain -> existingItem.copy(text = newText.trim())
        }

        if (priority == newPriority) {
            val updated = items.map { if (it.id == id) updatedItem else it }
            savePriority(priority, updated)
        } else {
            val remaining = items.filterNot { it.id == id }
            val targetItems = (_todosByPriority.value[newPriority] ?: emptyList()) + updatedItem
            savePriority(priority, remaining)
            savePriority(newPriority, targetItems)
        }
    }

    fun moveTodoPriority(fromPriority: Priority, toPriority: Priority, id: String) {
        if (fromPriority == toPriority) return
        val fromItems = _todosByPriority.value[fromPriority]?.toMutableList() ?: return
        val index = fromItems.indexOfFirst { it.id == id }
        if (index == -1) return
        val item = fromItems.removeAt(index)
        val targetItems = (_todosByPriority.value[toPriority] ?: emptyList()) + item

        savePriority(fromPriority, fromItems)
        savePriority(toPriority, targetItems)
    }

    fun moveTodoUp(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority]?.toMutableList() ?: return
        val index = items.indexOfFirst { it.id == id }
        if (index > 0) {
            val item = items.removeAt(index)
            items.add(index - 1, item)
            savePriority(priority, items)
        }
    }

    fun moveTodoDown(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority]?.toMutableList() ?: return
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0 && index < items.size - 1) {
            val item = items.removeAt(index)
            items.add(index + 1, item)
            savePriority(priority, items)
        }
    }

    fun moveTodoToTop(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority]?.toMutableList() ?: return
        val index = items.indexOfFirst { it.id == id }
        if (index > 0) {
            val item = items.removeAt(index)
            items.add(0, item)
            savePriority(priority, items)
        }
    }

    fun moveTodoToBottom(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority]?.toMutableList() ?: return
        val index = items.indexOfFirst { it.id == id }
        if (index >= 0 && index < items.size - 1) {
            val item = items.removeAt(index)
            items.add(item)
            savePriority(priority, items)
        }
    }

    fun deleteTodo(priority: Priority, id: String) {
        val items = _todosByPriority.value[priority] ?: return
        val updated = items.filterNot { it.id == id }
        savePriority(priority, updated)
        if (_highlightedTodoId.value == id) {
            _highlightedTodoId.value = null
        }
    }

    /**
     * Archives all checked todos to toodle_done/YYYY-MM-DD_<tag>.md,
     * removes them from the active list, and writes back both files.
     * Returns the total number of archived todos across all priorities.
     */
    fun archiveCompletedTodos(): Int {
        val today = LocalDate.now().format(dateFormatter)
        var totalArchived = 0

        for (priority in Priority.entries) {
            val items = _todosByPriority.value[priority] ?: continue
            val (checkedItems, remainingItems) = items.partition { it is TodoItem.Checkbox && it.checked }

            val validChecked = checkedItems.filter { it.text.isNotBlank() }
            if (validChecked.isNotEmpty()) {
                val doneFileName = "toodle_done/${today}_${priority.tag}.md"
                val existingDoneText = storage.readText(doneFileName) ?: ""
                val builder = StringBuilder(existingDoneText)
                if (existingDoneText.isNotEmpty() && !existingDoneText.endsWith("\n")) {
                    builder.append("\n")
                }
                for (item in validChecked) {
                    builder.append("- [x] ").append(item.text).append("\n")
                }
                storage.writeText(doneFileName, builder.toString())
                totalArchived += validChecked.size
            }

            if (checkedItems.isNotEmpty()) {
                savePriority(priority, remainingItems)
            }
        }

        refreshDoneCounts()
        return totalArchived
    }

    /**
     * Re-counts completed todos for today from disk plus checked in memory.
     */
    fun refreshDoneCounts() {
        val today = LocalDate.now().format(dateFormatter)
        val counts = mutableMapOf<Priority, Int>()

        for (priority in Priority.entries) {
            val doneFileName = "toodle_done/${today}_${priority.tag}.md"
            val diskCount = countDoneLines(storage.readText(doneFileName))
            val checkedInMemory = _todosByPriority.value[priority]?.count {
                it is TodoItem.Checkbox && it.checked && it.text.isNotBlank()
            } ?: 0
            counts[priority] = diskCount + checkedInMemory
        }

        _todayDoneCounts.value = counts
    }

    fun countDoneLines(text: String?): Int {
        if (text == null) return 0
        return text.lines().count { line ->
            val trimmed = line.trim()
            trimmed.isNotEmpty() && !trimmed.startsWith("#")
        }
    }

    /**
     * Dice roll: picks a random uncompleted checkbox item.
     * If priority is provided, picks within that priority, otherwise across all.
     */
    fun rollDice(priority: Priority? = null): TodoItem? {
        val candidateItems = if (priority != null) {
            _todosByPriority.value[priority]?.filter { it is TodoItem.Checkbox && !it.checked && it.text.isNotBlank() } ?: emptyList()
        } else {
            _todosByPriority.value.values.flatten().filter { it is TodoItem.Checkbox && !it.checked && it.text.isNotBlank() }
        }

        val chosen = candidateItems.randomOrNull()
        _highlightedTodoId.value = chosen?.id
        return chosen
    }

    fun clearHighlight() {
        _highlightedTodoId.value = null
    }
}
