package dev.jodie.frogcasino.ui

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.CompletedByPriority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.DeletedItem
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.ItemGoneException
import dev.jodie.frogcasino.repository.SpinCredits
import dev.jodie.frogcasino.repository.SpinResult
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.StorageManager
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

sealed interface ItemAction {
    data class Move(val direction: MoveDirection) : ItemAction

    /** Todo to note, or note to todos. */
    data object Convert : ItemAction
    data object Delete : ItemAction
}

/** A one-off notice for the snackbar, optionally with something the user can do about it. */
data class UiMessage(val text: String, val action: Action? = null) {
    sealed interface Action {
        val label: String

        data class UndoDelete(val deleted: DeletedItem) : Action {
            override val label get() = "Undo"
        }

        data object OpenTwirl : Action {
            override val label get() = "Spin"
        }
    }
}

/** The dice pick. [roll] changes on every roll so landing on the same todo twice still registers. */
data class Highlight(val id: ItemId, val roll: Int)

/** The week the chart is showing. */
data class Week(val stats: WeekStats, val today: LocalDate, val isCurrentWeek: Boolean)

class FrogCasinoViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = StorageManager(application)
    private val backend: () -> StorageBackend = { FileStorageBackend(storageManager.folder.value) }
    private val spinPrefs = application.getSharedPreferences("spin_credits", Context.MODE_PRIVATE)
    private val spins = SpinCredits(spinPrefs.getInt(KEY_SPINS, 0)) { spinPrefs.edit { putInt(KEY_SPINS, it) } }
    private val doneArchive = DoneArchive(backend)
    private val toodle = ToodleRepository(backend, doneArchive, spins, LocalDate::now)
    private val twirl = TwirlRepository(backend, spins)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = _messages.receiveAsFlow()

    val folder: StateFlow<File> = storageManager.folder
    val lists: StateFlow<Map<Priority, Loadable<TodoDocument>>> = toodle.lists
    val points: StateFlow<Loadable<Long>> = twirl.points

    val spinCredits: StateFlow<Int> = spins.state

    private val _highlight = MutableStateFlow<Highlight?>(null)
    val highlight: StateFlow<Highlight?> = _highlight.asStateFlow()

    private val _lastSpin = MutableStateFlow<SpinResult?>(null)
    val lastSpin: StateFlow<SpinResult?> = _lastSpin.asStateFlow()

    private val today = MutableStateFlow(LocalDate.now())
    private val weekOffset = MutableStateFlow(0L)
    private val archive = MutableStateFlow<Loadable<Map<LocalDate, CompletedByPriority>>>(Loadable.Loading)

    val doneToday: StateFlow<Int> = combine(archive, today) { archive, today ->
        archive.valueOrNull?.get(today).orEmpty().values.sumOf { it.size }
    }.eagerly(0)

    val week: StateFlow<Loadable<Week>> = combine(archive, today, weekOffset) { archive, today, offset ->
        val dates = WeekStats.datesOf(today, offset)
        when (archive) {
            Loadable.Loading -> Loadable.Loading
            is Loadable.Failed -> archive
            is Loadable.Loaded ->
                // The archive in hand may still be for the week being navigated away from.
                if (!archive.value.keys.containsAll(dates)) {
                    Loadable.Loading
                } else {
                    val days = dates.map { DayStats(it, archive.value.getValue(it)) }
                    Loadable.Loaded(Week(WeekStats(days), today, isCurrentWeek = offset == 0L))
                }
        }
    }.eagerly(Loadable.Loading)

    private var reloadJob: Job? = null
    private var archiveJob: Job? = null
    private var diceRolls = 0

    private fun <T> Flow<T>.eagerly(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    private fun report(error: Throwable) {
        _messages.trySend(UiMessage(error.describe()))
    }

    fun notify(text: String) {
        _messages.trySend(UiMessage(text))
    }

    /** Storage and the repositories fail with an [IOException], which is shown to the user here. */
    private fun launchReporting(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: IOException) {
            report(e)
        }
    }

    // ---- Loading ----

    /** Files may have been changed by a sync client while the app was away, so every resume re-reads them. */
    fun onResume() {
        reloadAll()
    }

    fun reloadAll() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            toodle.reload()
            twirl.reload()
        }
        loadArchive()
    }

    /** Reads the done files of the week being shown, and of today. */
    private fun loadArchive() {
        // The day may have changed since the last load.
        today.value = LocalDate.now()
        archiveJob?.cancel()
        archiveJob = viewModelScope.launch {
            val dates = WeekStats.datesOf(today.value, weekOffset.value) + today.value
            archive.value = try {
                Loadable.Loaded(doneArchive.read(dates.distinct()))
            } catch (e: IOException) {
                Loadable.Failed(e.describe())
            }
        }
    }

    // ---- Todos ----

    fun addTodo(priority: Priority, text: String) = launchReporting { toodle.addTodo(priority, text) }

    fun addNote(priority: Priority, text: String) = launchReporting { toodle.addNote(priority, text) }

    fun setChecked(priority: Priority, id: ItemId, checked: Boolean) = viewModelScope.launch {
        try {
            val spinEarned = toodle.setChecked(priority, id, checked)
            if (checked && _highlight.value?.id == id) _highlight.value = null
            if (spinEarned) _messages.trySend(UiMessage("You earned a spin!", UiMessage.Action.OpenTwirl))
        } catch (e: IOException) {
            report(e)
        }
        // Checking writes to today's done file, which the tally and the chart read.
        if (checked) loadArchive()
    }

    fun updateTodo(priority: Priority, id: ItemId, text: String, newPriority: Priority) =
        launchReporting { toodle.updateTodo(priority, id, text, newPriority) }

    fun saveNote(priority: Priority, id: ItemId, text: String) {
        // Saving a note as nothing removes it; going through delete makes that undoable.
        if (text.isBlank()) {
            onItemAction(priority, id, ItemAction.Delete)
            return
        }
        launchReporting {
            try {
                toodle.updateNote(priority, id, text)
            } catch (e: ItemGoneException) {
                // The note was changed elsewhere while it was being edited. The edit has nothing
                // left to be saved onto, so it is kept as a note of its own rather than dropped.
                toodle.addNote(priority, text)
                notify("That note changed on disk, so your edit was added as a new note")
            }
        }
    }

    // ---- Item actions ----

    fun onItemAction(priority: Priority, id: ItemId, action: ItemAction) = launchReporting {
        when (action) {
            is ItemAction.Move -> toodle.move(priority, id, action.direction)
            ItemAction.Convert -> toodle.convert(priority, id)
            ItemAction.Delete -> {
                val deleted = toodle.delete(priority, id)
                if (_highlight.value?.id == id) _highlight.value = null
                _messages.trySend(UiMessage("Deleted", UiMessage.Action.UndoDelete(deleted)))
            }
        }
    }

    fun undoDelete(deleted: DeletedItem) = launchReporting { toodle.restore(deleted) }

    /** Highlights a random unfinished todo, from [within] or from every list. */
    fun rollDice(within: Priority?) {
        val candidates = lists.value
            .filterKeys { within == null || it == within }
            .values
            .flatMap { it.valueOrNull?.items.orEmpty() }
            .filter { it is TodoItem.Checkbox && !it.checked && it.text.isNotBlank() }
        val chosen = candidates.randomOrNull()
        _highlight.value = chosen?.let { Highlight(it.id, ++diceRolls) }
        if (chosen == null) notify("Nothing left to pick from")
    }

    fun clearCompleted() = viewModelScope.launch {
        val outcome = toodle.clearCompleted()
        if (outcome.cleared > 0) notify("Cleared ${outcome.cleared} completed todos")
        outcome.errors.forEach(::notify)
    }

    // ---- Twirl ----

    /** Saves the win once the wheel has stopped on [segment]. */
    fun spin(segment: WheelSegment) = launchReporting {
        val result = twirl.spin(segment)
        if (result == null) {
            notify("No spins available. Complete an Urgent or Frog todo to earn one.")
        } else {
            _lastSpin.value = result
        }
    }

    fun setPoints(total: Long) = launchReporting { twirl.setTotal(total) }

    // ---- Stats ----

    fun previousWeek() {
        weekOffset.update { it - 1 }
        loadArchive()
    }

    fun nextWeek() {
        if (weekOffset.value >= 0) return
        weekOffset.update { it + 1 }
        loadArchive()
    }

    // ---- Storage ----

    fun hasAllFilesAccess(): Boolean = storageManager.hasAllFilesAccess()

    private fun select(folder: File) {
        storageManager.select(folder)
        notify("Using $folder")
        reloadAll()
    }

    fun useDefaultFolder() = select(storageManager.defaultFolder)

    /** Requires all-files access to already be granted; see [hasAllFilesAccess]. */
    fun useFolder(path: String) = viewModelScope.launch {
        val folder = File(path)
        val isDirectory = withContext(Dispatchers.IO) { folder.isDirectory }
        if (isDirectory) select(folder) else notify("$path is not an existing folder")
    }

    private companion object {
        const val KEY_SPINS = "spin_credits"
    }
}
