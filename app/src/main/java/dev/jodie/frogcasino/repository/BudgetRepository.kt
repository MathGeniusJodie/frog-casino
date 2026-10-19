package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringBudget
import dev.jodie.frogcasino.model.RecurringFile
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

data class DeletedLine(val line: BudgetLine, val index: Int)

/** Like the todo lists, the file is re-read before every change, so edits made elsewhere are kept. */
class BudgetRepository(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _document = MutableStateFlow<Loadable<BudgetDocument>>(Loadable.Loading)

    val document: StateFlow<Loadable<BudgetDocument>> = _document.asStateFlow()

    private val _recurring = MutableStateFlow<Loadable<RecurringFile>>(Loadable.Loading)

    /** `budget.conf`, which is only ever rewritten whole, from the editor. */
    val recurring: StateFlow<Loadable<RecurringFile>> = _recurring.asStateFlow()

    /** The backend is fixed for the whole operation, so switching storage location part-way can't split it across two folders. */
    private suspend fun <T> locked(block: (StorageBackend) -> T): T =
        withContext(io) { mutex.withLock { block(storage()) } }

    private fun read(backend: StorageBackend): BudgetDocument {
        val text = try {
            backend.read(BudgetDocument.FILE_NAME)
        } catch (e: IOException) {
            _document.value = Loadable.Failed(e.describe())
            throw e
        }
        return BudgetDocument.parse(text.orEmpty()).also { _document.value = Loadable.Loaded(it) }
    }

    private fun write(backend: StorageBackend, document: BudgetDocument) {
        backend.write(BudgetDocument.FILE_NAME, document.serialize())
        _document.value = Loadable.Loaded(document)
    }

    private fun edit(backend: StorageBackend, transform: (BudgetDocument) -> BudgetDocument) =
        write(backend, transform(read(backend)))

    suspend fun reload(): Unit = locked { backend ->
        // Each is published as failed, which is all a reload has to say about it.
        try {
            read(backend)
        } catch (e: IOException) {
        }
        try {
            readRecurring(backend)
        } catch (e: IOException) {
        }
    }

    private fun readRecurring(backend: StorageBackend): RecurringFile = try {
        RecurringFile(backend.read(RecurringBudget.FILE_NAME)).also { _recurring.value = Loadable.Loaded(it) }
    } catch (e: IOException) {
        _recurring.value = Loadable.Failed(e.describe())
        throw e
    }

    /** Refuses if the file isn't [opened] any more, so an edit made elsewhere since isn't overwritten. */
    suspend fun saveRecurring(opened: RecurringFile, text: String): Unit = locked { backend ->
        if (readRecurring(backend) != opened) throw ItemGoneException("${RecurringBudget.FILE_NAME} changed on disk. It has been reloaded.")
        backend.write(RecurringBudget.FILE_NAME, text)
        _recurring.value = Loadable.Loaded(RecurringFile(text))
    }

    suspend fun add(entry: BudgetEntry): Unit = locked { backend -> edit(backend) { it.add(entry) } }

    /** Only the edited line is rewritten, and not even that if nothing about the entry changed. */
    suspend fun update(line: BudgetLine.Entry, index: Int, entry: BudgetEntry): Unit = locked { backend ->
        val document = read(backend)
        val at = document.indexOf(line, index) ?: throw ItemGoneException()
        if (entry != line.entry) write(backend, document.replaceAt(at, BudgetLine.Entry(entry, entry.toCsv())))
    }

    /** [index] is where the line was when it was shown; it is looked for elsewhere if the file has changed since. */
    suspend fun delete(line: BudgetLine.Entry, index: Int): DeletedLine = locked { backend ->
        val document = read(backend)
        val at = document.indexOf(line, index) ?: throw ItemGoneException()
        write(backend, document.removeAt(at))
        DeletedLine(line, at)
    }

    suspend fun restore(deleted: DeletedLine): Unit = locked { backend ->
        edit(backend) { it.insert(deleted.index, deleted.line) }
    }
}
