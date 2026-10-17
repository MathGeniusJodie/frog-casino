package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

typealias CompletedByPriority = Map<Priority, List<String>>

class DoneArchive(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun read(dates: Collection<LocalDate>): Map<LocalDate, CompletedByPriority> = withContext(io) {
        val backend = storage()
        dates.associateWith { date ->
            Priority.entries
                .associateWith { completedTexts(content(backend, date, it)) }
                .filterValues { it.isNotEmpty() }
        }
    }

    // LocalDate.toString() is ISO-8601 (yyyy-MM-dd).
    private fun path(date: LocalDate, priority: Priority): String = "$DIRECTORY/${date}_${priority.tag}.md"

    private fun content(backend: StorageBackend, date: LocalDate, priority: Priority): String =
        backend.read(path(date, priority)).orEmpty()

    /** [backend] comes from the caller so the list and its record are written in the same place. */
    suspend fun append(backend: StorageBackend, date: LocalDate, priority: Priority, text: String) = withContext(io) {
        val existing = content(backend, date, priority)
        val separator = if (existing.isEmpty() || existing.endsWith("\n")) "" else "\n"
        val record = TodoItem.Checkbox.of(text).withChecked(true)
        backend.write(path(date, priority), "$existing$separator${record.line}\n")
    }

    companion object {
        const val DIRECTORY = "toodle_done"

        fun completedTexts(content: String): List<String> =
            TodoDocument.parse(content).items
                .filterIsInstance<TodoItem.Checkbox>()
                .filter { it.checked && it.text.isNotBlank() }
                .map { it.text }
    }
}
