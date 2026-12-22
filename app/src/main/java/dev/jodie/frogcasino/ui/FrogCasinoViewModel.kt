package dev.jodie.frogcasino.ui

import android.app.Application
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
import dev.jodie.frogcasino.repository.DeletedItem
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.ItemGoneException
import dev.jodie.frogcasino.repository.TodayProgress
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.WeekStats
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
    private val backend: () -> StorageBackend = storageManager::backend
    private val doneArchive = DoneArchive(backend)
    private val toodle = ToodleRepository(backend, doneArchive, LocalDate::now)
    private val twirl = (application as FrogCasinoApp).twirl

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

    private val _spin = MutableStateFlow<Spin?>(null)
    /** The spin the wheel is turning for, until it stops. */
    val spin: StateFlow<Spin?> = _spin.asStateFlow()

    /** Where the wheel last stopped, so a recreated wheel starts there rather than jumping. */
    var lastSegment: WheelSegment? = null
        private set

    private val today = MutableStateFlow(LocalDate.now())
    private val weekOffset = MutableStateFlow(0L)
    private val archive = MutableStateFlow<Loadable<Map<LocalDate, CompletedByPriority>>>(Loadable.Loading)

    /** Null until the days it's worked out from are read. */
    val todayProgress: StateFlow<TodayProgress?> = combine(archive, today, ::progress).eagerly(null)

    private val _targetReached = MutableStateFlow<TargetReached?>(null)
    /** Checking a todo has just taken today up to its target, and the wheel bar hasn't celebrated it yet. */
    val targetReached: StateFlow<TargetReached?> = _targetReached.asStateFlow()

    val week: StateFlow<Loadable<Week>> = combine(archive, today, weekOffset) { archive, today, offset ->
        when (archive) {
            Loadable.Loading -> Loadable.Loading
            is Loadable.Failed -> archive
            is Loadable.Loaded ->
                // The archive in hand may still be for the week being navigated away from.
                if (!archive.value.keys.containsAll(WeekStats.datesNeeded(today, offset))) {
                    Loadable.Loading
                } else {
                    Loadable.Loaded(Week(WeekStats.of(today, offset, archive.value), today, isCurrentWeek = offset == 0L))
                }
        }
    }.eagerly(Loadable.Loading)

    /**
     * [points] without the win of the spin still turning. The win is saved as soon as the spin
     * starts, so it can't be lost by closing the app, but only shown once the wheel stops on it.
     */
    val shownPoints: StateFlow<Loadable<Long>> = combine(points, spin) { points, spin ->
        if (points is Loadable.Loaded && spin != null) Loadable.Loaded(points.value - spin.segment.points) else points
    }.eagerly(Loadable.Loading)

    private var reloadJob: Job? = null
    private var archiveJob: Job? = null

    private fun progress(archive: Loadable<Map<LocalDate, CompletedByPriority>>, today: LocalDate): TodayProgress? =
        archive.valueOrNull
            ?.takeIf { it.keys.containsAll(WeekStats.datesNeeded(today, 0)) }
            ?.let { TodayProgress.of(today, it) }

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

    private fun loadArchive(): Job {
        // The day may have changed since the last load.
        today.value = LocalDate.now()
        archiveJob?.cancel()
        return viewModelScope.launch {
            // Today's own week too, which the wheel bar's progress is worked out from whatever week is shown.
            val dates = WeekStats.datesNeeded(today.value, weekOffset.value) + WeekStats.datesNeeded(today.value, 0)
            archive.value = try {
                Loadable.Loaded(doneArchive.read(dates.distinct()))
            } catch (e: IOException) {
                Loadable.Failed(e.describe())
            }
        }.also { archiveJob = it }
    }

    fun addTodo(priority: Priority, text: String) = launchReporting { toodle.addTodo(priority, text) }

    fun addNote(priority: Priority, text: String) = launchReporting { toodle.addNote(priority, text) }

    fun setChecked(priority: Priority, id: ItemId, checked: Boolean) = launchReporting {
        val day = today.value
        val before = progress(archive.value, day)
        var reload: Job? = null
        val earnedSpin = try {
            toodle.setChecked(priority, id, checked)
        } finally {
            // Checking writes to today's done file, which the tally and the chart read.
            if (checked) reload = loadArchive()
        }
        // Before the target is looked at, so the wheel bar knows to wait for the spin.
        if (earnedSpin) startSpin()
        reload?.join()
        // Only a crossing seen here counts, so opening the app on a day already past its target doesn't celebrate again.
        val after = progress(archive.value, today.value)
        if (today.value == day && before?.reachedTarget == false && after?.reachedTarget == true) {
            _targetReached.value = TargetReached()
        }
    }

    /** Called by the wheel bar once it has celebrated [reached]. */
    fun targetCelebrated(reached: TargetReached) {
        _targetReached.compareAndSet(reached, null)
    }

    /** Replacing a spin still turning shows its win straight away, since that was saved when it started. */
    private suspend fun startSpin() {
        val segment = WheelSegment.spin()
        twirl.win(segment)
        _spin.value = Spin(segment)
    }

    /** Called by the wheel when it stops on [spin]. A spin that was replaced in the meantime is ignored. */
    fun spinStopped(spin: Spin) {
        if (_spin.compareAndSet(spin, null)) lastSegment = spin.segment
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

    /** Takes [text] out of [date]'s done file for [priority], as if it had never been checked, and its [Priority.revokedPoints] with it. */
    fun deleteDone(date: LocalDate, priority: Priority, text: String) = launchReporting {
        try {
            doneArchive.remove(date, priority, text)
        } finally {
            loadArchive()
        }
        if (priority.revokedPoints > 0) twirl.revoke(priority.revokedPoints)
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
}

/** Not a data class: each spin is its own, even when two land on the same segment. */
class Spin(val segment: WheelSegment)

/** Not a data class, so reaching the target again on another day is a new event. */
class TargetReached
