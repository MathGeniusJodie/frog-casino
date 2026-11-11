package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.CsvSchema
import dev.jodie.frogcasino.model.Loadable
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

data class DeletedLine<T>(val line: CsvLine<T>, val index: Int)

/** One CSV file. Like the todo lists, it is re-read before every change, so edits made elsewhere are kept. */
class CsvRepository<T>(
    private val schema: CsvSchema<T>,
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _document = MutableStateFlow<Loadable<CsvDocument<T>>>(Loadable.Loading)

    val document: StateFlow<Loadable<CsvDocument<T>>> = _document.asStateFlow()

    /** The backend is fixed for the whole operation, so switching storage location part-way can't split it across two folders. */
    private suspend fun <R> locked(block: (StorageBackend) -> R): R =
        withContext(io) { mutex.withLock { block(storage()) } }

    private fun read(backend: StorageBackend): CsvDocument<T> {
        val text = try {
            backend.read(schema.fileName)
        } catch (e: IOException) {
            _document.value = Loadable.Failed(e.describe())
            throw e
        }
        return schema.parseDocument(text.orEmpty()).also { _document.value = Loadable.Loaded(it) }
    }

    private fun write(backend: StorageBackend, document: CsvDocument<T>) {
        backend.write(schema.fileName, document.serialize())
        _document.value = Loadable.Loaded(document)
    }

    private fun edit(backend: StorageBackend, transform: (CsvDocument<T>) -> CsvDocument<T>) =
        write(backend, transform(read(backend)))

    /** A file that can't be read is published as failed, which is all a reload has to say about it. */
    suspend fun reload(): Unit = locked { backend ->
        try {
            read(backend)
        } catch (e: IOException) {
        }
    }

    suspend fun add(value: T): Unit = locked { backend -> edit(backend) { it.add(value) } }

    /** Only the edited line is rewritten, and not even that if nothing about the entry changed. */
    suspend fun update(line: CsvLine.Entry<T>, index: Int, value: T): Unit = locked { backend ->
        val document = read(backend)
        val at = document.indexOf(line, index) ?: throw ItemGoneException()
        if (value != line.item) write(backend, document.replaceAt(at, schema.line(value)))
    }

    /** [index] is where the line was when it was shown; it is looked for elsewhere if the file has changed since. */
    suspend fun delete(line: CsvLine.Entry<T>, index: Int): DeletedLine<T> = locked { backend ->
        val document = read(backend)
        val at = document.indexOf(line, index) ?: throw ItemGoneException()
        write(backend, document.removeAt(at))
        DeletedLine(line, at)
    }

    suspend fun restore(deleted: DeletedLine<T>): Unit = locked { backend ->
        edit(backend) { it.insert(deleted.index, deleted.line) }
    }
}
