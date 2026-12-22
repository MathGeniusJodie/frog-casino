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

class NotEnoughFrogpointsException(val missing: Long) : IOException("That needs $missing more frogpoints")

/** `frogpoints.md`. There is one, owned by FrogCasinoApp, so the wheel and the treats see the same total. */
class TwirlRepository(
    private val storage: () -> StorageBackend,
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
    private suspend fun change(describe: String, by: (Long) -> Long): Unit = locked { backend ->
        val state = read(backend)
        if (state !is Loadable.Loaded) throw IOException("Can't read the frogpoints total, so $describe")
        write(backend, by(state.value))
    }

    /** Adds [segment]'s points. */
    suspend fun win(segment: WheelSegment) = change("the spin's ${segment.points} points weren't added") { it + segment.points }

    suspend fun add(points: Long) = change("$points points weren't added back") { it + points }

    /** Takes back [points] that shouldn't have been won. Unlike [spend] this may leave the total below zero, so they can't be kept by spending them first. */
    suspend fun revoke(points: Long) = change("$points points weren't taken back") { it - points }

    /** Takes [points] off the total, unless that would leave it below zero. */
    suspend fun spend(points: Long) = change("nothing was spent") { total ->
        if (total < points) throw NotEnoughFrogpointsException(points - total)
        total - points
    }

    suspend fun setTotal(total: Long): Unit = locked { write(it, total) }

    companion object {
        const val FILE_NAME = "frogpoints.md"
    }
}
