package dev.jodie.frogcasino.repository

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

/** `budget.conf`, which is only ever rewritten whole, from the editor. */
class RecurringRepository(
    private val storage: () -> StorageBackend,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _recurring = MutableStateFlow<Loadable<RecurringFile>>(Loadable.Loading)

    val recurring: StateFlow<Loadable<RecurringFile>> = _recurring.asStateFlow()

    /** The backend is fixed for the whole operation, so switching storage location part-way can't split it across two folders. */
    private suspend fun <T> locked(block: (StorageBackend) -> T): T =
        withContext(io) { mutex.withLock { block(storage()) } }

    /** A file that can't be read is published as failed, which is all a reload has to say about it. */
    suspend fun reload(): Unit = locked { backend ->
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
}
