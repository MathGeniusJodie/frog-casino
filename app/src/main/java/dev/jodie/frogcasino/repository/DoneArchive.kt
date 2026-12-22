package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate

typealias CompletedByPriority = Map<Priority, List<String>>

class DoneArchive(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** So a todo being checked and one being removed don't both rewrite the same day's file from the same read. */
    private val writing = Mutex()

    private suspend fun <T> locked(block: () -> T): T = withContext(io) { writing.withLock { block() } }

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
    suspend fun append(backend: StorageBackend, date: LocalDate, priority: Priority, text: String) = locked {
        val existing = content(backend, date, priority)
        val separator = if (existing.isEmpty() || existing.endsWith("\n")) "" else "\n"
        val record = TodoItem.Checkbox.of(text).withChecked(true)
        backend.write(path(date, priority), "$existing$separator${record.line}\n")
    }

    /**
     * Removes one completed todo with [text] from [date]'s file for [priority]. Duplicates are
     * interchangeable, so it is the first. Throws if there is none, such as when another device
     * removed it already.
     */
    suspend fun remove(date: LocalDate, priority: Priority, text: String) = locked {
        val backend = storage()
        val document = TodoDocument.parse(content(backend, date, priority))
        val record = completedRecords(document).firstOrNull { it.text == text }
            ?: throw ItemGoneException("\"$text\" is no longer in ${path(date, priority)}")
        // Only its own line: each todo nested under it was counted, and is removed, on its own.
        backend.write(path(date, priority), checkNotNull(document.replace(record.id, emptyList())).serialize())
    }

    companion object {
        const val DIRECTORY = "toodle_done"

        fun completedTexts(content: String): List<String> = completedRecords(TodoDocument.parse(content)).map { it.text }

        private fun completedRecords(document: TodoDocument): List<TodoItem.Checkbox> =
            document.items
                .filterIsInstance<TodoItem.Checkbox>()
                .filter { it.checked && it.text.isNotBlank() }
    }
}
