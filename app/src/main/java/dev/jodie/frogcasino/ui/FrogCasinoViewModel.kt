package dev.jodie.frogcasino.ui

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.FrogCasinoApp
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.CompletedByPriority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.DeletedItem
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.ItemGoneException
import dev.jodie.frogcasino.repository.SpinCredits
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

sealed interface ItemAction {
    /** To [place] among the item's siblings. */
    data class Move(val place: Int) : ItemAction
    data class ChangePriority(val priority: Priority) : ItemAction

    data object Convert : ItemAction
    data object Delete : ItemAction
}

data class Week(val stats: WeekStats, val today: LocalDate, val isCurrentWeek: Boolean)

class FrogCasinoViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = (application as FrogCasinoApp).storage
    private val backend: () -> StorageBackend = { FileStorageBackend(storageManager.folder.value) }
    private val spinPrefs = application.getSharedPreferences("spin_credits", Context.MODE_PRIVATE)
    private val spins = SpinCredits(spinPrefs.getInt(KEY_SPINS, 0)) { spinPrefs.edit { putInt(KEY_SPINS, it) } }
    private val doneArchive = DoneArchive(backend)
    private val toodle = ToodleRepository(backend, doneArchive, spins, LocalDate::now)
    private val twirl = TwirlRepository(backend, spins)

    private val _problem = MutableStateFlow<String?>(null)
    /** Something that went wrong, shown until dismissed or replaced by the next one. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val _lastDeleted = MutableStateFlow<DeletedItem?>(null)
    /** What Undo puts back: the latest deletion, until it is undone or the folder changes. */
    val lastDeleted: StateFlow<DeletedItem?> = _lastDeleted.asStateFlow()

    val folder: StateFlow<File> = storageManager.folder
    val defaultFolder: File = storageManager.defaultFolder
    val lists: StateFlow<Map<Priority, Loadable<TodoDocument>>> = toodle.lists
    val points: StateFlow<Loadable<Long>> = twirl.points

    val spinCredits: StateFlow<Int> = spins.state

    /** Where the wheel last stopped, so a recreated wheel starts there rather than jumping. */
    var lastSegment: WheelSegment? = null
        private set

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

    private fun <T> Flow<T>.eagerly(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    fun report(problem: String) {
        _problem.value = problem
    }

    fun dismissProblem() {
        _problem.value = null
    }

    private fun launchReporting(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: IOException) {
            report(e.describe())
        }
    }

    fun reloadAll() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            toodle.reload()
            twirl.reload()
        }
        loadArchive()
    }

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

    fun addTodo(priority: Priority, text: String) = launchReporting { toodle.addTodo(priority, text) }

    fun addNote(priority: Priority, text: String) = launchReporting { toodle.addNote(priority, text) }

    fun setChecked(priority: Priority, id: ItemId, checked: Boolean) = launchReporting {
        try {
            toodle.setChecked(priority, id, checked)
        } finally {
            // Checking writes to today's done file, which the tally and the chart read.
            if (checked) loadArchive()
        }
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
                report("That note changed on disk, so your edit was added as a new note")
            }
        }
    }

    fun onItemAction(priority: Priority, id: ItemId, action: ItemAction) = launchReporting {
        when (action) {
            is ItemAction.Move -> toodle.move(priority, id, action.place)
            is ItemAction.ChangePriority -> toodle.changePriority(priority, id, action.priority)
            ItemAction.Convert -> toodle.convert(priority, id)
            ItemAction.Delete -> _lastDeleted.value = toodle.delete(priority, id)
        }
    }

    fun undoDelete() {
        val deleted = _lastDeleted.value ?: return
        // Cleared first, so a second tap can't restore it twice.
        _lastDeleted.value = null
        launchReporting {
            try {
                toodle.restore(deleted)
            } catch (e: IOException) {
                // Still undoable, unless something else was deleted meanwhile.
                _lastDeleted.compareAndSet(null, deleted)
                throw e
            }
        }
    }

    /**
     * The segment to spin the wheel to, or null if it can't be spun now. Nothing is spent until
     * the wheel stops and [spin] is called.
     */
    fun startSpin(): WheelSegment? = when {
        points.value is Loadable.Loading -> null
        points.value is Loadable.Failed -> {
            report("Spins are disabled until ${TwirlRepository.FILE_NAME} can be read")
            null
        }
        spinCredits.value == 0 -> {
            report(NO_SPINS)
            null
        }
        else -> WheelSegment.entries.random()
    }

    fun spin(segment: WheelSegment) = launchReporting {
        if (twirl.spin(segment) == null) report(NO_SPINS) else lastSegment = segment
    }

    fun setPoints(total: Long) = launchReporting { twirl.setTotal(total) }

    fun previousWeek() {
        weekOffset.update { it - 1 }
        loadArchive()
    }

    fun nextWeek() {
        if (weekOffset.value >= 0) return
        weekOffset.update { it + 1 }
        loadArchive()
    }

    private fun select(folder: File) {
        storageManager.select(folder)
        // What was deleted belongs to the old folder.
        _lastDeleted.value = null
        reloadAll()
    }

    fun useDefaultFolder() = select(storageManager.defaultFolder)

    fun useFolder(path: String) = viewModelScope.launch {
        val folder = File(path)
        val isDirectory = withContext(Dispatchers.IO) { folder.isDirectory }
        if (isDirectory) select(folder) else report("$path is not an existing folder")
    }

    private companion object {
        const val KEY_SPINS = "spin_credits"

        val NO_SPINS = "No spins left. Complete " +
                Priority.entries.filter { it.earnsSpin }.joinToString(" or ") { it.displayName } +
                " todos to earn more."
    }
}
