package dev.jodie.frogcasino.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The spins earned on this device and not yet spent. The count starts at [initial], and every
 * change to it is handed to [save] to keep for the next launch.
 */
class SpinCredits(initial: Int, private val save: (Int) -> Unit) {
    private val _state = MutableStateFlow(initial.coerceAtLeast(0))
    val state: StateFlow<Int> = _state.asStateFlow()

    private fun set(credits: Int) {
        if (credits == _state.value) return
        _state.value = credits
        save(credits)
    }

    @Synchronized
    fun earn() = set(_state.value + 1)

    /** False if there was no spin to spend. */
    @Synchronized
    fun consume(): Boolean {
        val available = _state.value > 0
        if (available) set(_state.value - 1)
        return available
    }
}
