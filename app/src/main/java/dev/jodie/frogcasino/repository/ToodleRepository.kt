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

/** What [ToodleRepository.delete] removed, with enough to put it back. */
data class DeletedItem(val priority: Priority, val item: TodoItem, val position: Int)

data class ClearOutcome(val cleared: Int, val errors: List<String>)

class ItemGoneException : IOException("That item changed on disk. The list has been reloaded.")

/**
 * The four todo files. The files are the source of truth: every edit re-reads the file, applies
 * the change to what is actually there, and writes the result, so edits made by another device
 * or app in the meantime are kept.
 *
 * An edit that can't be made fails with an [IOException]: an [ItemGoneException] if the item it
 * is about is no longer in the file.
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

    /** A list that is [Loadable.Failed] has a file that couldn't be read. Nothing is written to it while in that state. */
    val lists: StateFlow<Map<Priority, Loadable<TodoDocument>>> = _lists.asStateFlow()

    private suspend fun <T> locked(block: suspend Session.() -> T): T =
        withContext(io) { mutex.withLock { Session(storage()).block() } }

    private fun publish(priority: Priority, state: Loadable<TodoDocument>) = _lists.update { it + (priority to state) }

    /**
     * The files as one locked operation sees them. The backend is fixed for the whole operation,
     * so switching storage location part-way can't split an edit across two folders.
     */
    private inner class Session(val backend: StorageBackend) {
        /** Reads the file from disk and publishes what was found. A file that isn't there reads as an empty one. */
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

        /** Applies [transform] to the file as it is on disk right now. A null result means the target item is gone. */
        fun edit(priority: Priority, transform: (TodoDocument) -> TodoDocument?) {
            val document = read(priority)
            val updated = transform(document) ?: throw ItemGoneException()
            if (updated != document) write(priority, updated)
        }

        fun transfer(from: Priority, to: Priority, id: ItemId) {
            val item = read(from).find(id) ?: throw ItemGoneException()
            // Destination first: if the second write fails the item exists twice rather than nowhere.
            edit(to) { it.add(listOf(item)) }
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
     * Checks or unchecks a todo, and returns whether that earned a spin. Checking records it in
     * today's done file and, for a priority that earns one, awards a spin. Unchecking takes
     * neither back.
     *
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

    /** Rewrites a todo's text, which must not be blank, moving it to [newPriority] if that differs. */
    suspend fun updateTodo(priority: Priority, id: ItemId, newText: String, newPriority: Priority): Unit = locked {
        require(newText.isNotBlank()) { "A todo can't be empty" }
        edit(priority) { document ->
            val checkbox = document.find(id) as? TodoItem.Checkbox ?: return@edit null
            document.replace(id, listOf(checkbox.withText(newText)))
        }
        if (newPriority != priority) transfer(priority, newPriority, id)
    }

    /** Replaces a note with whatever [newText] reads back as; blank text deletes it. */
    suspend fun updateNote(priority: Priority, id: ItemId, newText: String): Unit = locked {
        edit(priority) { document ->
            if (document.find(id) is TodoItem.Note) document.replace(id, TodoItem.fromUserText(newText)) else null
        }
    }

    /** Turns a todo into a note, or each line of a note into a todo. */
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

    suspend fun move(priority: Priority, id: ItemId, direction: MoveDirection): Unit = locked {
        edit(priority) { it.move(id, direction) }
    }

    suspend fun delete(priority: Priority, id: ItemId): DeletedItem = locked {
        val document = read(priority)
        val item = document.find(id) ?: throw ItemGoneException()
        val position = checkNotNull(document.positionOf(id))
        write(priority, checkNotNull(document.remove(id)))
        DeletedItem(priority, item, position)
    }

    suspend fun restore(deleted: DeletedItem): Unit = locked {
        edit(deleted.priority) { it.insert(deleted.position, deleted.item) }
    }

    /** Removes checked todos from the lists. Each was already recorded in a done file when it was checked. */
    suspend fun clearCompleted(): ClearOutcome = locked {
        var cleared = 0
        val errors = mutableListOf<String>()
        for (priority in Priority.entries) {
            try {
                val document = read(priority)
                val checked = document.items.filter { it is TodoItem.Checkbox && it.checked }
                if (checked.isNotEmpty()) write(priority, checked.fold(document) { current, todo -> current.remove(todo.id) ?: current })
                cleared += checked.size
            } catch (e: IOException) {
                errors += e.describe()
            }
        }
        ClearOutcome(cleared, errors)
    }
}
