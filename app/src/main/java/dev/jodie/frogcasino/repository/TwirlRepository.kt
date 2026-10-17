package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.WheelSegment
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

data class SpinResult(val segment: WheelSegment, val newTotal: Long)

class TwirlRepository(
    private val storage: () -> StorageBackend,
    private val spins: SpinCredits,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _points = MutableStateFlow<Loadable<Long>>(Loadable.Loading)

    val points: StateFlow<Loadable<Long>> = _points.asStateFlow()

    /** The backend is fixed for the whole operation, so switching storage location part-way can't split it across two folders. */
    private suspend fun <T> locked(block: (StorageBackend) -> T): T =
        withContext(io) { mutex.withLock { block(storage()) } }

    /** A missing or empty file counts as a total of zero, as it does in cozyui. */
    private fun read(backend: StorageBackend): Loadable<Long> {
        val state = try {
            val text = backend.read(FILE_NAME).orEmpty().trim()
            if (text.isEmpty()) {
                Loadable.Loaded(0L)
            } else {
                text.toLongOrNull()?.let { Loadable.Loaded(it) }
                    ?: Loadable.Failed("$FILE_NAME doesn't contain a whole number")
            }
        } catch (e: IOException) {
            Loadable.Failed(e.describe())
        }
        return state.also { _points.value = it }
    }

    private fun write(backend: StorageBackend, total: Long) {
        backend.write(FILE_NAME, "$total\n")
        _points.value = Loadable.Loaded(total)
    }

    suspend fun reload(): Unit = locked { read(it) }

    /** The total is re-read first so points earned on another device aren't overwritten. */
    suspend fun spin(segment: WheelSegment): SpinResult? = locked { backend ->
        val state = read(backend)
        if (state !is Loadable.Loaded) throw IOException("Can't read the frogpoints total, so nothing was added")
        if (!spins.consume()) return@locked null
        val newTotal = state.value + segment.points
        try {
            write(backend, newTotal)
        } catch (e: IOException) {
            // The spin won nothing, so it is given back.
            spins.earn()
            throw e
        }
        SpinResult(segment, newTotal)
    }

    suspend fun setTotal(total: Long): Unit = locked { write(it, total) }

    companion object {
        const val FILE_NAME = "frogpoints.md"
    }
}
