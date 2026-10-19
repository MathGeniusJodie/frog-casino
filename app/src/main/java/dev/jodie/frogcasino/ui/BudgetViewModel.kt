package dev.jodie.frogcasino.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.repository.BudgetRepository
import dev.jodie.frogcasino.repository.DeletedLine
import dev.jodie.frogcasino.storage.FileStorageBackend
import dev.jodie.frogcasino.storage.StorageManager
import dev.jodie.frogcasino.storage.describe
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException

/** [undo] is offered as the snackbar's action. */
data class BudgetMessage(val text: String, val undo: DeletedLine? = null)

class BudgetViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = StorageManager.get(application)
    private val budget = BudgetRepository({ FileStorageBackend(storageManager.folder.value) })

    private val _messages = Channel<BudgetMessage>(Channel.BUFFERED)
    val messages: Flow<BudgetMessage> = _messages.receiveAsFlow()

    val folder: StateFlow<File> = storageManager.folder
    val document: StateFlow<Loadable<BudgetDocument>> = budget.document

    init {
        // The folder can be changed from the Toodle tab's settings.
        viewModelScope.launch { storageManager.folder.collect { budget.reload() } }
    }

    private fun launchReporting(block: suspend () -> Unit) = viewModelScope.launch {
        try {
            block()
        } catch (e: IOException) {
            _messages.trySend(BudgetMessage(e.describe()))
        }
    }

    fun reload() = launchReporting { budget.reload() }

    fun add(entry: BudgetEntry) = launchReporting { budget.add(entry) }

    fun delete(line: BudgetLine.Entry, index: Int) = launchReporting {
        _messages.trySend(BudgetMessage("Deleted", undo = budget.delete(line, index)))
    }

    fun undoDelete(deleted: DeletedLine) = launchReporting { budget.restore(deleted) }
}
