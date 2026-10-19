package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringBudget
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

    private val _recurring = MutableStateFlow<Loadable<RecurringBudget>>(Loadable.Loading)

    /** `budget.conf`, which the app only reads. A missing file means no recurring expenses. */
    val recurring: StateFlow<Loadable<RecurringBudget>> = _recurring.asStateFlow()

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
        _recurring.value = try {
            Loadable.Loaded(RecurringBudget.parse(backend.read(RecurringBudget.FILE_NAME).orEmpty()))
        } catch (e: IOException) {
            Loadable.Failed(e.describe())
        }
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
