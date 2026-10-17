package dev.jodie.frogcasino.model

sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Loaded<T>(val value: T) : Loadable<T>
    data class Failed(val reason: String) : Loadable<Nothing>
}

val <T> Loadable<T>?.valueOrNull: T? get() = (this as? Loadable.Loaded)?.value
