package dev.jodie.frogcasino.ui

import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.repository.CsvRepository
import dev.jodie.frogcasino.repository.DeletedLine
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/**
 * What a tab built on a CSV file shows besides the file: the latest problem, and Undo for the
 * latest delete. Owned by the tab's ViewModel, whose [scope] it runs in.
 *
 * [reload] runs when the folder changes, and should re-read everything the tab shows.
 */
class CsvListState<T>(
    val repository: CsvRepository<T>,
    private val scope: CoroutineScope,
    folder: Flow<File>,
    reload: suspend () -> Unit = repository::reload,
) {
    private val _problem = MutableStateFlow<String?>(null)
    /** Something that went wrong, shown until dismissed or replaced by the next one. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val _lastDeleted = MutableStateFlow<DeletedLine<T>?>(null)
    /** What Undo puts back: the latest deletion, until it is undone or the folder changes. */
    val lastDeleted: StateFlow<DeletedLine<T>?> = _lastDeleted.asStateFlow()

    val document: StateFlow<Loadable<CsvDocument<T>>> = repository.document

    init {
        // The folder can be changed from the Toodle tab's settings. The first load comes from the app resuming.
        scope.launch {
            folder.drop(1).collect {
                // What was deleted belongs to the old folder.
                _lastDeleted.value = null
                reload()
            }
        }
    }

    fun launchReporting(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: IOException) {
            _problem.value = e.describe()
        }
    }

    fun dismissProblem() {
        _problem.value = null
    }

    fun add(item: T) = launchReporting { repository.add(item) }

    fun update(line: CsvLine.Entry<T>, index: Int, item: T) = launchReporting { repository.update(line, index, item) }

    fun delete(line: CsvLine.Entry<T>, index: Int) = launchReporting {
        _lastDeleted.value = repository.delete(line, index)
    }

    fun undoDelete() {
        val deleted = _lastDeleted.value ?: return
        // Cleared first, so a second tap can't restore it twice.
        _lastDeleted.value = null
        launchReporting {
            try {
                repository.restore(deleted)
            } catch (e: IOException) {
                // Still undoable, unless something else was deleted meanwhile.
                _lastDeleted.compareAndSet(null, deleted)
                throw e
            }
        }
    }
}
