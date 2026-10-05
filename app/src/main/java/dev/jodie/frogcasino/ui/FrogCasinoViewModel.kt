package dev.jodie.frogcasino.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.repository.CompletedByPriority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.DeletedItem
import dev.jodie.frogcasino.repository.DoneArchive
import dev.jodie.frogcasino.repository.ListState
import dev.jodie.frogcasino.repository.PointsState
import dev.jodie.frogcasino.repository.RewardLedger
import dev.jodie.frogcasino.repository.SpinResult
import dev.jodie.frogcasino.repository.StorageLedgerStore
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.repository.completedOn
import dev.jodie.frogcasino.repository.pendingCompletions
import dev.jodie.frogcasino.storage.ActiveStorage
import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.StorageBackend
import dev.jodie.frogcasino.storage.StorageConfig
import dev.jodie.frogcasino.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Clock
import java.time.LocalDate
import kotlin.random.Random

sealed interface ItemAction {
    data class Move(val direction: MoveDirection) : ItemAction
    data class MoveTo(val priority: Priority) : ItemAction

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

/** [id] is unique per spin, including across process restarts, so the screen can tell which spins it has shown. */
data class SpinEvent(val id: Long, val result: SpinResult)

sealed interface WeekState {
    data object Loading : WeekState
    data class Loaded(val stats: WeekStats, val today: LocalDate, val isCurrentWeek: Boolean) : WeekState
    data class Failed(val reason: String) : WeekState
}

class FrogCasinoViewModel(application: Application) : AndroidViewModel(application) {

    private sealed interface ArchiveState {
        data object Loading : ArchiveState
        data class Loaded(val days: Map<LocalDate, CompletedByPriority>) : ArchiveState
        data class Failed(val reason: String) : ArchiveState
    }

    private val storageManager = StorageManager(application)
    private val clock: Clock = Clock.systemDefaultZone()
    private val backend: () -> StorageBackend = { storageManager.active.value.backend }
    private val ledger = RewardLedger(StorageLedgerStore(FileStorageBackend(application.filesDir)))
    private val doneArchive = DoneArchive(backend)
    private val toodle = ToodleRepository(backend, doneArchive, ledger, clock)
    private val twirl = TwirlRepository(backend, ledger)

    private val _messages = Channel<UiMessage>(Channel.BUFFERED)
    val messages: Flow<UiMessage> = _messages.receiveAsFlow()

    val storage: StateFlow<ActiveStorage> = storageManager.active
    val lists: StateFlow<Map<Priority, ListState>> = toodle.lists
    val points: StateFlow<PointsState> = twirl.points

    val spinCredits: StateFlow<Int> = ledger.state.map { it.spinCredits }.eagerly(0)

    private val _highlight = MutableStateFlow<Highlight?>(null)
    val highlight: StateFlow<Highlight?> = _highlight.asStateFlow()

    /** Unsaved note edits, held here so they outlive scrolling, tab switches and reloads. */
    private val _noteDrafts = MutableStateFlow<Map<ItemId, String>>(emptyMap())
    val noteDrafts: StateFlow<Map<ItemId, String>> = _noteDrafts.asStateFlow()

    private val _lastSpin = MutableStateFlow<SpinEvent?>(null)
    val lastSpin: StateFlow<SpinEvent?> = _lastSpin.asStateFlow()

    private val _recentSpins = MutableStateFlow<List<SpinEvent>>(emptyList())
    val recentSpins: StateFlow<List<SpinEvent>> = _recentSpins.asStateFlow()

    /** Names present in the storage root, or null while unknown or unreadable. */
    private val _rootFiles = MutableStateFlow<Set<String>?>(null)
    val rootFiles: StateFlow<Set<String>?> = _rootFiles.asStateFlow()

    private val today = MutableStateFlow(LocalDate.now(clock))
    private val weekOffset = MutableStateFlow(0L)
    private val archive = MutableStateFlow<ArchiveState>(ArchiveState.Loading)
    private val pending = combine(lists, ledger.state, today, ::pendingCompletions)

    val doneToday: StateFlow<Int> = combine(archive, pending, today) { archive, pending, today ->
        completedOn(today, (archive as? ArchiveState.Loaded)?.days.orEmpty(), pending).values.sumOf { it.size }
    }.eagerly(0)

    val week: StateFlow<WeekState> = combine(archive, pending, today, weekOffset) { archive, pending, today, offset ->
        val dates = WeekStats.datesOf(today, offset)
        when (archive) {
            ArchiveState.Loading -> WeekState.Loading
            is ArchiveState.Failed -> WeekState.Failed(archive.reason)
            is ArchiveState.Loaded ->
                // The archive in hand may still be for the week being navigated away from.
                if (!archive.days.keys.containsAll(dates)) {
                    WeekState.Loading
                } else {
                    val days = dates.map { DayStats(it, completedOn(it, archive.days, pending)) }
                    WeekState.Loaded(WeekStats(days), today, isCurrentWeek = offset == 0L)
                }
        }
    }.eagerly(WeekState.Loading)

    private var reloadJob: Job? = null
    private var archiveJob: Job? = null
    private var seedChecked = false
    private var spinInFlight = false
    private var diceRolls = 0

    private fun <T> Flow<T>.eagerly(initial: T): StateFlow<T> = stateIn(viewModelScope, SharingStarted.Eagerly, initial)

    private fun report(error: Throwable) {
        _messages.trySend(UiMessage(error.message ?: error.javaClass.simpleName))
    }

    fun notify(text: String) {
        _messages.trySend(UiMessage(text))
    }

    private fun launchReporting(block: suspend () -> Result<*>) = viewModelScope.launch {
        block().onFailure(::report)
    }

    // ---- Loading ----

    /** Files may have been changed by a sync client while the app was away, so every resume re-reads them. */
    fun onResume() {
        today.value = LocalDate.now(clock)
        storageManager.refresh()
        reloadAll()
    }

    fun reloadAll() {
        reloadJob?.cancel()
        reloadJob = viewModelScope.launch {
            seedInternalStorageOnFirstRun()
            toodle.reload()
            twirl.reload()
            _rootFiles.value = withContext(Dispatchers.IO) { backend().list("").getOrNull()?.toSet() }
        }
        loadArchive()
    }

    private fun loadArchive() {
        archiveJob?.cancel()
        archiveJob = viewModelScope.launch {
            val dates = WeekStats.datesOf(today.value, weekOffset.value) + today.value
            archive.value = doneArchive.read(dates.distinct()).fold(
                onSuccess = { ArchiveState.Loaded(it) },
                onFailure = { ArchiveState.Failed(it.message ?: it.javaClass.simpleName) },
            )
        }
    }

    private suspend fun seedInternalStorageOnFirstRun() {
        if (seedChecked || storage.value.config != StorageConfig.Internal) return
        seedChecked = true
        val isEmpty = withContext(Dispatchers.IO) { backend().list("").getOrNull()?.isEmpty() == true }
        if (isEmpty) seedSamples().onFailure(::report)
    }

    private suspend fun seedSamples(): Result<Unit> {
        toodle.seedMissing(SAMPLE_TODOS).onFailure { return Result.failure(it) }
        return twirl.seedIfMissing(SAMPLE_POINTS)
    }

    // ---- Todos ----

    fun addTodo(priority: Priority, text: String) = launchReporting { toodle.addTodo(priority, text) }

    fun addNote(priority: Priority, text: String) = launchReporting { toodle.addNote(priority, text) }

    fun toggle(priority: Priority, id: ItemId) = viewModelScope.launch {
        toodle.toggle(priority, id)
            .onSuccess { outcome ->
                if (outcome.checked && _highlight.value?.id == id) _highlight.value = null
                if (outcome.spinEarned) _messages.trySend(UiMessage("You earned a spin!", UiMessage.Action.OpenTwirl))
            }
            .onFailure(::report)
    }

    fun updateTodo(priority: Priority, id: ItemId, text: String, newPriority: Priority) =
        launchReporting { toodle.updateTodo(priority, id, text, newPriority) }

    fun setNoteDraft(id: ItemId, text: String?) = _noteDrafts.update { drafts ->
        if (text == null) drafts - id else drafts + (id to text)
    }

    fun saveNote(priority: Priority, id: ItemId) = viewModelScope.launch {
        val draft = _noteDrafts.value[id] ?: return@launch
        toodle.updateNote(priority, id, draft)
            .onSuccess { setNoteDraft(id, null) }
            .onFailure(::report)
    }

    fun onItemAction(priority: Priority, id: ItemId, action: ItemAction) = viewModelScope.launch {
        when (action) {
            is ItemAction.Move -> toodle.move(priority, id, action.direction).onFailure(::report)
            is ItemAction.MoveTo -> toodle.moveToPriority(priority, action.priority, id).onFailure(::report)
            ItemAction.Convert -> toodle.convert(priority, id).onFailure(::report)
            ItemAction.Delete -> toodle.delete(priority, id)
                .onSuccess { deleted ->
                    if (_highlight.value?.id == id) _highlight.value = null
                    setNoteDraft(id, null)
                    _messages.trySend(UiMessage("Deleted", UiMessage.Action.UndoDelete(deleted)))
                }
                .onFailure(::report)
        }
    }

    fun undoDelete(deleted: DeletedItem) = launchReporting { toodle.restore(deleted) }

    /** Highlights a random unfinished todo, from [within] or from every list. */
    fun rollDice(within: Priority?) {
        val candidates = lists.value
            .filterKeys { within == null || it == within }
            .values
            .flatMap { (it as? ListState.Loaded)?.document?.items.orEmpty() }
            .filter { it is TodoItem.Checkbox && !it.checked && it.text.isNotBlank() }
        val chosen = candidates.randomOrNull()
        _highlight.value = chosen?.let { Highlight(it.id, ++diceRolls) }
        if (chosen == null) notify("Nothing left to pick from")
    }

    fun archiveCompleted() = viewModelScope.launch {
        val outcome = toodle.archiveCompleted()
        if (outcome.archived > 0) notify("Archived ${outcome.archived} completed todos to ${DoneArchive.DIRECTORY}/")
        outcome.errors.forEach(::notify)
        loadArchive()
    }

    // ---- Twirl ----

    fun spin() {
        if (spinInFlight) return
        spinInFlight = true
        viewModelScope.launch {
            twirl.spin(WheelSegment.entries.random())
                .onSuccess { result ->
                    val event = SpinEvent(Random.nextLong(), result)
                    _lastSpin.value = event
                    _recentSpins.update { (listOf(event) + it).take(RECENT_SPINS) }
                }
                .onFailure(::report)
            spinInFlight = false
        }
    }

    fun setPoints(total: Long) = launchReporting { twirl.setTotal(total) }

    fun reloadPoints() = viewModelScope.launch { twirl.reload() }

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

    private fun select(config: StorageConfig, confirmation: String) {
        storageManager.select(config)
            .onSuccess {
                notify(confirmation)
                reloadAll()
            }
            .onFailure(::report)
    }

    fun useInternalStorage() = select(StorageConfig.Internal, "Using internal app storage")

    fun useSafFolder(treeUri: Uri) = select(StorageConfig.Saf(treeUri), "Folder selected")

    /** Requires all-files access to already be granted; see [hasAllFilesAccess]. */
    fun useCustomPath(path: String) = viewModelScope.launch {
        val isDirectory = withContext(Dispatchers.IO) { File(path).isDirectory }
        if (isDirectory) select(StorageConfig.CustomPath(path), "Using $path") else notify("$path is not an existing folder")
    }

    fun createSampleFiles() = viewModelScope.launch {
        seedSamples()
            .onSuccess { notify("Sample files created where none existed") }
            .onFailure(::report)
        reloadAll()
    }

    private companion object {
        const val RECENT_SPINS = 10
        const val SAMPLE_POINTS = 42L
        val SAMPLE_TODOS = mapOf(
            Priority.URGENT to "- [ ] test frog casino on android\n- [ ] stretch\n- [ ] backup work computer\n",
            Priority.FROG to "- [ ] deep work session\n- [ ] write song lyrics\n",
            Priority.NORMAL to "- [ ] water plants\n- [ ] grocery shopping\n- [ ] clean desk\n",
            Priority.SNAIL to "- [ ] reorganize bookshelf\n- [ ] sort old bookmarks\n",
        )
    }
}
