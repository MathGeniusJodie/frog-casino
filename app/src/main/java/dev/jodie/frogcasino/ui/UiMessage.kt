package dev.jodie.frogcasino.ui

/** [undo] is offered as the snackbar's action. */
data class UiMessage<out U : Any>(val text: String, val undo: U? = null)
