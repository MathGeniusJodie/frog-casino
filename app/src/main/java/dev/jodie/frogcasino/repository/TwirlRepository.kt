package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.storage.StorageBackend
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.random.Random

data class SpinResult(
    val segmentIndex: Int,
    val pointsWon: Long,
    val newTotal: Long
)

class TwirlRepository(private var storage: StorageBackend) {

    companion object {
        val SEGMENT_VALUES = listOf(1L, 2L, 4L, 8L, 16L, 100L)
        private const val FILE_NAME = "frogpoints.md"
        private const val PARENT_FILE_NAME = "../frogpoints.md"
    }

    private val _frogpoints = MutableStateFlow(0L)
    val frogpoints: StateFlow<Long> = _frogpoints.asStateFlow()

    private val _recentSpins = MutableStateFlow<List<SpinResult>>(emptyList())
    val recentSpins: StateFlow<List<SpinResult>> = _recentSpins.asStateFlow()

    init {
        loadTotal()
    }

    fun updateStorage(newStorage: StorageBackend) {
        storage = newStorage
        loadTotal()
    }

    private fun resolvePointsFilePath(): String {
        return if (storage.exists(FILE_NAME)) {
            FILE_NAME
        } else if (storage.exists(PARENT_FILE_NAME)) {
            PARENT_FILE_NAME
        } else {
            FILE_NAME
        }
    }

    fun loadTotal() {
        val path = resolvePointsFilePath()
        val text = storage.readText(path)?.trim() ?: ""
        val total = text.toLongOrNull() ?: 0L
        _frogpoints.value = total
    }

    fun saveTotal(newTotal: Long) {
        val path = resolvePointsFilePath()
        _frogpoints.value = newTotal
        storage.writeText(path, "$newTotal\n")
    }

    /**
     * Executes a spin, awards points, writes to frogpoints.md, and updates state.
     */
    fun executeSpin(segmentIndex: Int? = null): SpinResult {
        val chosenIndex = segmentIndex ?: Random.nextInt(SEGMENT_VALUES.size)
        val won = SEGMENT_VALUES[chosenIndex]
        val newTotal = _frogpoints.value + won
        saveTotal(newTotal)

        val result = SpinResult(
            segmentIndex = chosenIndex,
            pointsWon = won,
            newTotal = newTotal
        )
        _recentSpins.value = (listOf(result) + _recentSpins.value).take(10)
        return result
    }

    fun addPoints(points: Long) {
        saveTotal(_frogpoints.value + points)
    }

    fun setPoints(points: Long) {
        saveTotal(points)
    }
}
