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

/** Completed todo texts for one day, by priority. Priorities with nothing completed are absent. */
typealias CompletedByPriority = Map<Priority, List<String>>

/**
 * The `toodle_done/YYYY-MM-DD_<tag>.md` files, where each todo is recorded on the day it is
 * checked. Everything here fails with an [IOException].
 */
class DoneArchive(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Reads the archive for each of [dates]. Fails rather than report a day it couldn't read as empty. */
    suspend fun read(dates: Collection<LocalDate>): Map<LocalDate, CompletedByPriority> = withContext(io) {
        val backend = storage()
        dates.associateWith { date ->
            buildMap {
                for (priority in Priority.entries) {
                    val texts = completedTexts(content(backend, date, priority))
                    if (texts.isNotEmpty()) put(priority, texts)
                }
            }
        }
    }

    private fun path(date: LocalDate, priority: Priority): String = "$DIRECTORY/${fileName(date, priority)}"

    /** A day with no file yet reads as an empty one. */
    private fun content(backend: StorageBackend, date: LocalDate, priority: Priority): String =
        backend.read(path(date, priority)).orEmpty()

    /** Records [text] as completed on [date]. [backend] comes from the caller so the list and its record are written in the same place. */
    suspend fun append(backend: StorageBackend, date: LocalDate, priority: Priority, text: String) = withContext(io) {
        val existing = content(backend, date, priority)
        val separator = if (existing.isEmpty() || existing.endsWith("\n")) "" else "\n"
        val record = TodoItem.Checkbox.of(text).withChecked(true)
        backend.write(path(date, priority), "$existing$separator${record.line}\n")
    }

    companion object {
        const val DIRECTORY = "toodle_done"

        // LocalDate.toString() is ISO-8601 (yyyy-MM-dd).
        fun fileName(date: LocalDate, priority: Priority): String = "${date}_${priority.tag}.md"

        /** Only checked todos count: headings, notes and unchecked lines in a done file are ignored. */
        fun completedTexts(content: String): List<String> =
            TodoDocument.parse(content).items
                .filterIsInstance<TodoItem.Checkbox>()
                .filter { it.checked && it.text.isNotBlank() }
                .map { it.text }
    }
}
