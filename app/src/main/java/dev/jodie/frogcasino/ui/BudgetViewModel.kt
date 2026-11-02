package dev.jodie.frogcasino.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.FrogCasinoApp
import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringFile
import dev.jodie.frogcasino.repository.BudgetRepository
import dev.jodie.frogcasino.repository.DeletedLine
import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

class BudgetViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = (application as FrogCasinoApp).storage
    private val budget = BudgetRepository({ FileStorageBackend(storageManager.folder.value) })

    private val _problem = MutableStateFlow<String?>(null)
    /** Something that went wrong, shown until dismissed or replaced by the next one. */
    val problem: StateFlow<String?> = _problem.asStateFlow()

    private val _lastDeleted = MutableStateFlow<DeletedLine?>(null)
    /** What Undo puts back: the latest deletion, until it is undone or the folder changes. */
    val lastDeleted: StateFlow<DeletedLine?> = _lastDeleted.asStateFlow()

    val folder: StateFlow<File> = storageManager.folder
    val document: StateFlow<Loadable<BudgetDocument>> = budget.document
    val recurring: StateFlow<Loadable<RecurringFile>> = budget.recurring

    init {
        // The folder can be changed from the Toodle tab's settings. The first load comes from the app resuming.
        viewModelScope.launch {
            storageManager.folder.drop(1).collect {
                // What was deleted belongs to the old folder.
                _lastDeleted.value = null
                budget.reload()
            }
        }
    }

    private fun launchReporting(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: IOException) {
            _problem.value = e.describe()
        }
    }

    fun reload() = launchReporting { budget.reload() }

    fun add(entry: BudgetEntry) = launchReporting { budget.add(entry) }

    fun update(line: BudgetLine.Entry, index: Int, entry: BudgetEntry) = launchReporting { budget.update(line, index, entry) }

    fun delete(line: BudgetLine.Entry, index: Int) = launchReporting {
        _lastDeleted.value = budget.delete(line, index)
    }

    fun saveRecurring(opened: RecurringFile, text: String) = launchReporting { budget.saveRecurring(opened, text) }

    fun dismissProblem() {
        _problem.value = null
    }

    fun undoDelete() {
        val deleted = _lastDeleted.value ?: return
        // Cleared first, so a second tap can't restore it twice.
        _lastDeleted.value = null
        launchReporting {
            try {
                budget.restore(deleted)
            } catch (e: IOException) {
                // Still undoable, unless something else was deleted meanwhile.
                _lastDeleted.compareAndSet(null, deleted)
                throw e
            }
        }
    }
}
