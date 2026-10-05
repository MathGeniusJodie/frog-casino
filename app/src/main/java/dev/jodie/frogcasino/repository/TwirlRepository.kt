package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.storage.ReadResult
import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/** Where `frogpoints.md` lives: beside the todo files, or one folder up (the cozyui vault layout). */
enum class PointsLocation { LOCAL, PARENT }

sealed interface PointsState {
    data object Loading : PointsState
    data class Loaded(val total: Long, val location: PointsLocation) : PointsState

    /** The file exists but holds no usable total. It is only overwritten if the user sets a total by hand. */
    data class Unreadable(val reason: String, val location: PointsLocation) : PointsState
}

data class SpinResult(val segment: WheelSegment, val newTotal: Long)

class NoSpinsException : IllegalStateException("No spins available. Complete an Urgent or Frog todo to earn one.")

class TwirlRepository(
    private val storage: () -> StorageBackend,
    private val ledger: RewardLedger,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val mutex = Mutex()

    private val _points = MutableStateFlow<PointsState>(PointsState.Loading)
    val points: StateFlow<PointsState> = _points.asStateFlow()

    private suspend fun <T> locked(block: () -> T): T = withContext(io) { mutex.withLock { block() } }

    private fun backend(location: PointsLocation): StorageBackend? = when (location) {
        PointsLocation.LOCAL -> storage()
        PointsLocation.PARENT -> storage().parent
    }

    /** Reads the total from disk. The second value says whether a points file exists at all. */
    private fun read(): Pair<PointsState, Boolean> {
        for (location in PointsLocation.entries) {
            val state = when (val result = backend(location)?.read(FILE_NAME) ?: ReadResult.Missing) {
                ReadResult.Missing -> null
                is ReadResult.Failed -> PointsState.Unreadable(result.cause.describe(), location)
                is ReadResult.Content -> result.text.trim().toLongOrNull()
                    ?.let { PointsState.Loaded(it, location) }
                    ?: PointsState.Unreadable("$FILE_NAME doesn't contain a whole number", location)
            }
            if (state != null) return state to true
        }
        return PointsState.Loaded(0, PointsLocation.LOCAL) to false
    }

    private fun write(total: Long, location: PointsLocation): Result<Unit> {
        val backend = backend(location) ?: return Result.failure(IOException("The folder holding $FILE_NAME is out of reach"))
        return backend.write(FILE_NAME, "$total\n")
            .onSuccess { _points.value = PointsState.Loaded(total, location) }
            .recoverCatching { throw IOException("Can't save $FILE_NAME: ${it.describe()}", it) }
    }

    suspend fun reload() = locked {
        _points.value = read().first
    }

    /**
     * Spends one spin credit and adds the segment's points to the total on disk. The total is
     * re-read first so points earned on another device aren't overwritten.
     */
    suspend fun spin(segment: WheelSegment): Result<SpinResult> = locked {
        ledger.load()
        val state = read().first.also { _points.value = it }
        when {
            state !is PointsState.Loaded ->
                Result.failure(IOException("Can't read the frogpoints total, so nothing was added"))
            ledger.state.value.spinCredits <= 0 -> Result.failure(NoSpinsException())
            else -> {
                val newTotal = state.total + segment.points
                write(newTotal, state.location).mapCatching {
                    ledger.consumeSpinCredit()
                    SpinResult(segment, newTotal)
                }
            }
        }
    }

    /** Overwrites the total with a value the user typed, wherever the points file currently lives. */
    suspend fun setTotal(total: Long): Result<Unit> = locked {
        val location = when (val state = read().first) {
            is PointsState.Loaded -> state.location
            is PointsState.Unreadable -> state.location
            PointsState.Loading -> PointsLocation.LOCAL
        }
        write(total, location)
    }

    /** Creates the points file with [total] unless one already exists here or in the parent folder. */
    suspend fun seedIfMissing(total: Long): Result<Unit> = locked {
        if (read().second) Result.success(Unit) else write(total, PointsLocation.LOCAL)
    }

    companion object {
        const val FILE_NAME = "frogpoints.md"
    }
}
