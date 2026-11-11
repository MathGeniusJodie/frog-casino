package dev.jodie.frogcasino.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.FrogCasinoApp
import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Purchase
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.model.TreatLogCsv
import dev.jodie.frogcasino.model.TreatsCsv
import dev.jodie.frogcasino.repository.CsvRepository
import dev.jodie.frogcasino.repository.TreatShop
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDate

class TreatsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FrogCasinoApp

    val folder: StateFlow<File> = app.storage.folder
    private val logFile = CsvRepository(TreatLogCsv, app.storage::backend)

    val treats = CsvListState(CsvRepository(TreatsCsv, app.storage::backend), viewModelScope, folder, reload = ::reloadFiles)
    val points: StateFlow<Loadable<Long>> = app.twirl.points

    /** Every treat bought, oldest first. */
    val log: StateFlow<Loadable<CsvDocument<Purchase>>> = logFile.document

    private val shop = TreatShop(treats.repository, logFile, app.twirl, LocalDate::now)

    /** Only the treats and their log: the Toodle tab reloads the points, which it shares. */
    private suspend fun reloadFiles() {
        treats.repository.reload()
        logFile.reload()
    }

    fun reload() = treats.launchReporting { reloadFiles() }

    fun buy(line: CsvLine.Entry<Treat>, index: Int, keep: Boolean) = treats.launchReporting { shop.buy(line, index, keep) }
}
