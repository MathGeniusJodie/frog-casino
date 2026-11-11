package dev.jodie.frogcasino.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.FrogCasinoApp
import dev.jodie.frogcasino.model.BudgetCsv
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringFile
import dev.jodie.frogcasino.repository.CsvRepository
import dev.jodie.frogcasino.repository.RecurringRepository
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class BudgetViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = (application as FrogCasinoApp).storage
    private val recurringFile = RecurringRepository(storageManager::backend)

    val folder: StateFlow<File> = storageManager.folder
    val entries = CsvListState(CsvRepository(BudgetCsv, storageManager::backend), viewModelScope, folder, reload = ::reloadFiles)
    val recurring: StateFlow<Loadable<RecurringFile>> = recurringFile.recurring

    private suspend fun reloadFiles() {
        entries.repository.reload()
        recurringFile.reload()
    }

    fun reload() = entries.launchReporting { reloadFiles() }

    fun saveRecurring(opened: RecurringFile, text: String) = entries.launchReporting { recurringFile.saveRecurring(opened, text) }
}
