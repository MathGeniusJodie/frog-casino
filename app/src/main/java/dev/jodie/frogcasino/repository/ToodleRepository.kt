package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.storage.ReadResult
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Clock
import java.time.LocalDate

sealed interface ListState {
    data object Loading : ListState
    data class Loaded(val document: TodoDocument) : ListState

    /** The file exists but couldn't be read. Nothing is written to it while in this state. */
    data class Unreadable(val reason: String) : ListState
}

data class ToggleOutcome(val checked: Boolean, val spinEarned: Boolean)

/** What [ToodleRepository.delete] removed, with enough to put it back. */
data class DeletedItem(val priority: Priority, val item: TodoItem, val index: Int)

data class ArchiveOutcome(val archived: Int, val errors: List<String>)

class ItemGoneException : IOException("That item changed on disk. The list has been reloaded.")

/**
 * The four todo files. The files are the source of truth: every edit re-reads the file, applies
 * the change to what is actually there, and writes the result, so edits made by another device
 * or app in the meantime are kept.
 */
class ToodleRepository(
    private val storage: () -> StorageBackend,
    private val doneArchive: DoneArchive,
    private val ledger: RewardLedger,
    private val clock: Clock,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _lists = MutableStateFlow(Priority.entries.associateWith<Priority, ListState> { ListState.Loading })
    val lists: StateFlow<Map<Priority, ListState>> = _lists.asStateFlow()

    private suspend fun <T> locked(block: suspend () -> T): T = withContext(io) { mutex.withLock { block() } }

    private fun publish(priority: Priority, state: ListState) = _lists.update { it + (priority to state) }

    /** Reads the file from disk and publishes what was found. */
    private fun refresh(priority: Priority): Result<TodoDocument> {
        val previous = (_lists.value.getValue(priority) as? ListState.Loaded)?.document
        return when (val result = storage().read(priority.fileName)) {
            ReadResult.Missing -> Result.success(TodoDocument.EMPTY)
            is ReadResult.Content -> Result.success(
                TodoDocument.parse(result.text).let { if (previous != null) it.adoptIdsFrom(previous) else it }
            )
            is ReadResult.Failed ->
                Result.failure<TodoDocument>(IOException("Can't read ${priority.fileName}: ${result.cause.describe()}", result.cause))
        }.onSuccess { publish(priority, ListState.Loaded(it)) }
            .onFailure { publish(priority, ListState.Unreadable(it.describe())) }
    }

    private fun write(priority: Priority, document: TodoDocument): Result<Unit> =
        storage().write(priority.fileName, document.serialize())
            .onSuccess { publish(priority, ListState.Loaded(document)) }
            .recoverCatching { throw IOException("Can't save ${priority.fileName}: ${it.describe()}", it) }

    /** Applies [transform] to the file as it is on disk right now. A null result means the target item is gone. */
    private fun edit(priority: Priority, transform: (TodoDocument) -> TodoDocument?): Result<Unit> {
        val document = refresh(priority).getOrElse { return Result.failure(it) }
        val updated = transform(document) ?: return Result.failure(ItemGoneException())
        return if (updated == document) Result.success(Unit) else write(priority, updated)
    }

    suspend fun reload() = locked {
        ledger.load()
        val documents = Priority.entries.associateWith { refresh(it).getOrNull() }
        // Only prune when every list was read; an unreadable list still owns its entries.
        if (documents.values.all { it != null }) {
            val keys = documents.flatMap { (priority, document) ->
                document!!.items.filterIsInstance<TodoItem.Checkbox>().map { Ledger.key(priority, it.text) }
            }
            // Pruning is housekeeping; failing to persist it must not fail the reload.
            runCatching { ledger.retainOnly(keys.toSet()) }
        }
    }

    suspend fun addTodo(priority: Priority, text: String): Result<Unit> = locked {
        if (text.isBlank()) Result.success(Unit) else edit(priority) { it.add(listOf(TodoItem.Checkbox.fromUserText(text))) }
    }

    suspend fun addNote(priority: Priority, text: String): Result<Unit> = locked {
        edit(priority) { it.add(TodoItem.fromUserText(text)) }
    }

    suspend fun toggle(priority: Priority, id: ItemId): Result<ToggleOutcome> = locked {
        var toggled: TodoItem.Checkbox? = null
        edit(priority) { document ->
            val checkbox = document.find(id) as? TodoItem.Checkbox ?: return@edit null
            document.replace(id, listOf(checkbox.toggled().also { toggled = it }))
        }.mapCatching {
            val item = checkNotNull(toggled)
            if (item.checked) {
                ToggleOutcome(checked = true, spinEarned = ledger.recordChecked(priority, item.text, LocalDate.now(clock)))
            } else {
                ledger.recordUnchecked(priority, item.text)
                ToggleOutcome(checked = false, spinEarned = false)
            }
        }
    }

    /** Rewrites a todo's text, moving it to [newPriority] if that differs. */
    suspend fun updateTodo(priority: Priority, id: ItemId, newText: String, newPriority: Priority): Result<Unit> = locked {
        if (newText.isBlank()) return@locked Result.failure(IllegalArgumentException("A todo can't be empty"))
        val renamed = edit(priority) { document ->
            val checkbox = document.find(id) as? TodoItem.Checkbox ?: return@edit null
            document.replace(id, listOf(checkbox.copy(text = TodoItem.Checkbox.fromUserText(newText).text)))
        }
        if (renamed.isSuccess && newPriority != priority) transfer(priority, newPriority, id) else renamed
    }

    /** Replaces a note with whatever [newText] reads back as; blank text deletes it. */
    suspend fun updateNote(priority: Priority, id: ItemId, newText: String): Result<Unit> = locked {
        edit(priority) { document ->
            if (document.find(id) !is TodoItem.Note) return@edit null
            val replacement = TodoItem.fromUserText(newText)
            document.replace(id, replacement.keepingId(id))
        }
    }

    /** Turns a todo into a note, or each line of a note into a todo. */
    suspend fun convert(priority: Priority, id: ItemId): Result<Unit> = locked {
        edit(priority) { document ->
            val replacement = when (val item = document.find(id) ?: return@edit null) {
                is TodoItem.Checkbox -> TodoItem.fromUserText(item.text)
                is TodoItem.Note -> item.lines().map { TodoItem.Checkbox.fromUserText(it) }
            }
            // A todo with no text has nothing to become a note of.
            if (replacement.isEmpty()) document else document.replace(id, replacement.keepingId(id))
        }
    }

    suspend fun move(priority: Priority, id: ItemId, direction: MoveDirection): Result<Unit> = locked {
        edit(priority) { it.move(id, direction) }
    }

    suspend fun moveToPriority(from: Priority, to: Priority, id: ItemId): Result<Unit> = locked {
        if (from == to) Result.success(Unit) else transfer(from, to, id)
    }

    private fun transfer(from: Priority, to: Priority, id: ItemId): Result<Unit> {
        val source = refresh(from).getOrElse { return Result.failure(it) }
        val item = source.find(id) ?: return Result.failure(ItemGoneException())
        // Destination first: if the second write fails the item exists twice rather than nowhere.
        edit(to) { it.add(listOf(item.withGap(emptyList()))) }.onFailure { return Result.failure(it) }
        return edit(from) { it.remove(id) }
    }

    suspend fun delete(priority: Priority, id: ItemId): Result<DeletedItem> = locked {
        var deleted: DeletedItem? = null
        edit(priority) { document ->
            val index = document.items.indexOfFirst { it.id == id }
            if (index == -1) return@edit null
            deleted = DeletedItem(priority, document.items[index], index)
            document.remove(id)
        }.mapCatching {
            checkNotNull(deleted).also { if (it.item is TodoItem.Checkbox) ledger.forget(priority, listOf(it.item.text)) }
        }
    }

    suspend fun restore(deleted: DeletedItem): Result<Unit> = locked {
        edit(deleted.priority) { it.insert(deleted.index, deleted.item) }
    }

    /**
     * Sweeps checked todos into the done file for the day each was completed (today, for todos
     * checked somewhere this device didn't see) and removes them from the active lists.
     */
    suspend fun archiveCompleted(): ArchiveOutcome = locked {
        ledger.load()
        val today = LocalDate.now(clock)
        var archived = 0
        val errors = mutableListOf<String>()

        for (priority in Priority.entries) {
            var document = refresh(priority).getOrElse {
                errors += it.describe()
                null
            } ?: continue
            val checked = document.items.filterIsInstance<TodoItem.Checkbox>().filter { it.checked }
            val (blank, completed) = checked.partition { it.text.isBlank() }
            val byDate = completed.groupBy { ledger.state.value.completionDate(priority, it.text) ?: today }

            // Checked todos with no text (the null date) are dropped rather than archived as empty lines.
            val groups: List<Pair<LocalDate?, List<TodoItem.Checkbox>>> = byDate.toList() + (null to blank)
            for ((date, todos) in groups) {
                if (todos.isEmpty()) continue
                val texts = todos.map { it.text }
                // Done file first: if stripping the list then fails, the todo is archived twice
                // on the next sweep rather than lost.
                val archivedHere = if (date != null) doneArchive.append(date, priority, texts) else Result.success(Unit)
                val stripped = todos.fold(document) { current, todo -> current.remove(todo.id) ?: current }
                archivedHere.mapCatching { write(priority, stripped).getOrThrow() }
                    .onSuccess {
                        document = stripped
                        if (date != null) archived += todos.size
                        runCatching { ledger.forget(priority, texts) }
                    }
                    .onFailure { errors += it.describe() }
            }
        }
        ArchiveOutcome(archived, errors)
    }

    /** Writes [content] for each priority whose file doesn't exist yet. */
    suspend fun seedMissing(content: Map<Priority, String>): Result<Unit> = locked {
        for ((priority, text) in content) {
            when (val result = storage().read(priority.fileName)) {
                ReadResult.Missing -> write(priority, TodoDocument.parse(text)).onFailure { return@locked Result.failure(it) }
                is ReadResult.Content -> {}
                is ReadResult.Failed -> return@locked Result.failure(result.cause)
            }
        }
        Result.success(Unit)
    }

    /** The replacement for an edited item keeps its id when it is still the same kind of thing, so the UI stays put. */
    private fun List<TodoItem>.keepingId(id: ItemId): List<TodoItem> =
        mapIndexed { index, item -> if (index == 0) item.withId(id) else item }
}
