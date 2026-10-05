package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.storage.ReadResult
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate

/** Completed todo texts for one day, by priority. Priorities with nothing completed are absent. */
typealias CompletedByPriority = Map<Priority, List<String>>

internal fun Throwable.describe(): String = message ?: javaClass.simpleName

/** The `toodle_done/YYYY-MM-DD_<tag>.md` files that completed todos are swept into. */
class DoneArchive(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /** Reads the archive for each of [dates]. Fails rather than report a day it couldn't read as empty. */
    suspend fun read(dates: Collection<LocalDate>): Result<Map<LocalDate, CompletedByPriority>> = withContext(io) {
        val backend = storage()
        // One listing up front, so days with nothing archived cost no further reads.
        val present = backend.list(DIRECTORY).getOrElse { return@withContext Result.failure(it) }.toSet()
        val days = dates.associateWith { date ->
            buildMap {
                for (priority in Priority.entries) {
                    val name = fileName(date, priority)
                    if (name !in present) continue
                    when (val result = backend.read("$DIRECTORY/$name")) {
                        is ReadResult.Content -> completedTexts(result.text).takeIf { it.isNotEmpty() }?.let { put(priority, it) }
                        ReadResult.Missing -> {}
                        is ReadResult.Failed ->
                            return@withContext Result.failure(IOException("Can't read $name: ${result.cause.describe()}", result.cause))
                    }
                }
            }
        }
        Result.success(days)
    }

    suspend fun append(date: LocalDate, priority: Priority, texts: List<String>): Result<Unit> = withContext(io) {
        val backend = storage()
        val path = "$DIRECTORY/${fileName(date, priority)}"
        val existing = when (val result = backend.read(path)) {
            is ReadResult.Content -> result.text
            ReadResult.Missing -> ""
            is ReadResult.Failed ->
                return@withContext Result.failure(IOException("Can't read $path: ${result.cause.describe()}", result.cause))
        }
        val separator = if (existing.isEmpty() || existing.endsWith("\n")) "" else "\n"
        val added = texts.joinToString("") { TodoItem.Checkbox(it, TodoItem.Checkbox.Mark.CHECKED).lines().single() + "\n" }
        backend.write(path, existing + separator + added)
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
