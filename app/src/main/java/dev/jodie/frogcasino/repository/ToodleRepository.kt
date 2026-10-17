package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.describe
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
import java.time.LocalDate

data class DeletedItem(val priority: Priority, val items: List<TodoItem>, val position: Int)

data class ClearOutcome(val cleared: Int, val errors: List<String>)

class ItemGoneException : IOException("That item changed on disk. The list has been reloaded.")

/**
 * The files are the source of truth: every edit re-reads the file, applies the change to what is
 * actually there, and writes the result, so edits made by another device or app in the meantime
 * are kept.
 */
class ToodleRepository(
    private val storage: () -> StorageBackend,
    private val doneArchive: DoneArchive,
    private val spins: SpinCredits,
    private val today: () -> LocalDate,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _lists = MutableStateFlow(Priority.entries.associateWith<Priority, Loadable<TodoDocument>> { Loadable.Loading })

    val lists: StateFlow<Map<Priority, Loadable<TodoDocument>>> = _lists.asStateFlow()

    private suspend fun <T> locked(block: suspend Session.() -> T): T =
        withContext(io) { mutex.withLock { Session(storage()).block() } }

    private fun publish(priority: Priority, state: Loadable<TodoDocument>) = _lists.update { it + (priority to state) }

    /** The backend is fixed for the whole operation, so switching storage location part-way can't split an edit across two folders. */
    private inner class Session(val backend: StorageBackend) {
        fun read(priority: Priority): TodoDocument {
            val text = try {
                backend.read(priority.fileName)
            } catch (e: IOException) {
                publish(priority, Loadable.Failed(e.describe()))
                throw e
            }
            val previous = _lists.value.getValue(priority).valueOrNull ?: TodoDocument.EMPTY
            return TodoDocument.parse(text.orEmpty()).adoptIdsFrom(previous).also { publish(priority, Loadable.Loaded(it)) }
        }

        fun write(priority: Priority, document: TodoDocument) {
            backend.write(priority.fileName, document.serialize())
            publish(priority, Loadable.Loaded(document))
        }

        fun edit(priority: Priority, transform: (TodoDocument) -> TodoDocument?) {
            val document = read(priority)
            val updated = transform(document) ?: throw ItemGoneException()
            if (updated != document) write(priority, updated)
        }

        fun transfer(from: Priority, to: Priority, id: ItemId) {
            // Otherwise the item would be found already there and then removed from its only copy.
            if (from == to) return
            val moving = read(from).subtree(id) ?: throw ItemGoneException()
            // Destination first: if the second write fails the item exists twice rather than nowhere.
            // Trying again then finds it already there, and only finishes the job.
            edit(to) { if (it.find(id) != null) it else it.add(moving) }
            edit(from) { it.remove(id) }
        }
    }

    suspend fun reload(): Unit = locked {
        for (priority in Priority.entries) {
            try {
                read(priority)
            } catch (e: IOException) {
                // Published as failed, which is all a reload has to say about it.
            }
        }
    }

    suspend fun addTodo(priority: Priority, text: String): Unit = locked {
        if (text.isNotBlank()) edit(priority) { it.add(listOf(TodoItem.Checkbox.of(text))) }
    }

    suspend fun addNote(priority: Priority, text: String): Unit = locked {
        edit(priority) { it.add(TodoItem.fromUserText(text)) }
    }

    /**
     * The wanted state is given rather than flipped, so a request repeated before the first has
     * shown on screen (a double tap) changes nothing the second time.
     */
    suspend fun setChecked(priority: Priority, id: ItemId, checked: Boolean): Boolean = locked {
        val document = read(priority)
        val checkbox = document.find(id) as? TodoItem.Checkbox ?: throw ItemGoneException()
        if (checkbox.checked == checked) return@locked false
        write(priority, checkNotNull(document.replace(id, listOf(checkbox.withChecked(checked)))))
        // A todo with no text isn't an accomplishment: it is neither recorded nor rewarded.
        if (!checked || checkbox.text.isBlank()) return@locked false
        try {
            doneArchive.append(backend, today(), priority, checkbox.text)
        } catch (e: IOException) {
            throw IOException("Checked, but it couldn't be recorded in ${DoneArchive.DIRECTORY}/: ${e.describe()}", e)
        }
        if (priority.earnsSpin) spins.earn()
        priority.earnsSpin
    }

    suspend fun updateTodo(priority: Priority, id: ItemId, newText: String, newPriority: Priority): Unit = locked {
        require(newText.isNotBlank()) { "A todo can't be empty" }
        edit(priority) { document ->
            val checkbox = document.find(id) as? TodoItem.Checkbox ?: return@edit null
            document.replace(id, listOf(checkbox.withText(newText)))
        }
        transfer(priority, newPriority, id)
    }

    suspend fun updateNote(priority: Priority, id: ItemId, newText: String): Unit = locked {
        edit(priority) { document ->
            if (document.find(id) is TodoItem.Note) document.replace(id, TodoItem.fromUserText(newText)) else null
        }
    }

    suspend fun convert(priority: Priority, id: ItemId): Unit = locked {
        edit(priority) { document ->
            val replacement = when (val item = document.find(id) ?: return@edit null) {
                is TodoItem.Checkbox -> TodoItem.fromUserText(item.text)
                is TodoItem.Note -> item.lines.map { TodoItem.Checkbox.of(it) }
            }
            // A todo with no text has nothing to become a note of.
            if (replacement.isEmpty()) document else document.replace(id, replacement)
        }
    }

    suspend fun changePriority(priority: Priority, id: ItemId, newPriority: Priority): Unit = locked {
        transfer(priority, newPriority, id)
    }

    suspend fun move(priority: Priority, id: ItemId, direction: MoveDirection): Unit = locked {
        edit(priority) { it.move(id, direction) }
    }

    suspend fun delete(priority: Priority, id: ItemId): DeletedItem = locked {
        val document = read(priority)
        val items = document.subtree(id) ?: throw ItemGoneException()
        val position = checkNotNull(document.positionOf(id))
        write(priority, checkNotNull(document.remove(id)))
        DeletedItem(priority, items, position)
    }

    suspend fun restore(deleted: DeletedItem): Unit = locked {
        edit(deleted.priority) { it.insert(deleted.position, deleted.items) }
    }

    /** Nothing is archived here: each todo was already recorded in a done file when it was checked. */
    suspend fun clearCompleted(): ClearOutcome = locked {
        var cleared = 0
        val errors = mutableListOf<String>()
        for (priority in Priority.entries) {
            try {
                val document = read(priority)
                val completed = document.completed
                // A sub-task has already gone with its todo by the time its own turn comes.
                if (completed.isNotEmpty()) write(priority, completed.fold(document) { current, todo -> current.remove(todo.id) ?: current })
                cleared += completed.size
            } catch (e: IOException) {
                errors += e.describe()
            }
        }
        ClearOutcome(cleared, errors)
    }
}
