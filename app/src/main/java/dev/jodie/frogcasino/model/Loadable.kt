package dev.jodie.frogcasino.model

/** Something that is read from storage, and may not have been yet or may have failed to be. */
sealed interface Loadable<out T> {
    data object Loading : Loadable<Nothing>
    data class Loaded<T>(val value: T) : Loadable<T>
    data class Failed(val reason: String) : Loadable<Nothing>
}

val <T> Loadable<T>?.valueOrNull: T? get() = (this as? Loadable.Loaded)?.value
