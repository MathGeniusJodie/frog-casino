package dev.jodie.frogcasino.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jodie.frogcasino.FrogCasinoApp
import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.model.TreatsCsv
import dev.jodie.frogcasino.repository.CsvRepository
import dev.jodie.frogcasino.repository.TreatShop
import kotlinx.coroutines.flow.StateFlow
import java.io.File

class TreatsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FrogCasinoApp

    val folder: StateFlow<File> = app.storage.folder
    val treats = CsvListState(CsvRepository(TreatsCsv, app.storage::backend), viewModelScope, folder)
    val points: StateFlow<Loadable<Long>> = app.twirl.points

    private val shop = TreatShop(treats.repository, app.twirl)

    /** Only the treats: the Toodle tab reloads the points, which it shares. */
    fun reload() = treats.launchReporting { treats.repository.reload() }

    fun buy(line: CsvLine.Entry<Treat>, index: Int, keep: Boolean) = treats.launchReporting { shop.buy(line, index, keep) }
}
