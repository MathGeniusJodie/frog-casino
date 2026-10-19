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
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

class BudgetViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = (application as FrogCasinoApp).storage
    private val budget = BudgetRepository({ FileStorageBackend(storageManager.folder.value) })

    private val _messages = Channel<UiMessage<DeletedLine>>(Channel.BUFFERED)
    val messages: Flow<UiMessage<DeletedLine>> = _messages.receiveAsFlow()

    val folder: StateFlow<File> = storageManager.folder
    val document: StateFlow<Loadable<BudgetDocument>> = budget.document
    val recurring: StateFlow<Loadable<RecurringFile>> = budget.recurring

    init {
        // The folder can be changed from the Toodle tab's settings. The first load comes from the app resuming.
        viewModelScope.launch { storageManager.folder.drop(1).collect { budget.reload() } }
    }

    private fun launchReporting(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: IOException) {
            _messages.trySend(UiMessage(e.describe()))
        }
    }

    fun reload() = launchReporting { budget.reload() }

    fun add(entry: BudgetEntry) = launchReporting { budget.add(entry) }

    fun update(line: BudgetLine.Entry, index: Int, entry: BudgetEntry) = launchReporting { budget.update(line, index, entry) }

    fun delete(line: BudgetLine.Entry, index: Int) = launchReporting {
        _messages.trySend(UiMessage("Deleted", undo = budget.delete(line, index)))
    }

    fun saveRecurring(opened: RecurringFile, text: String) = launchReporting { budget.saveRecurring(opened, text) }

    fun undoDelete(deleted: DeletedLine) = launchReporting { budget.restore(deleted) }
}
