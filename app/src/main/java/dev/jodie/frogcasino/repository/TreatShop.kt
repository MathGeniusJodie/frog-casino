package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Purchase
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.model.TreatLogCsv
import dev.jodie.frogcasino.storage.describe
import java.io.IOException
import java.time.LocalDate

/** Buys treats from [treats] with the frogpoints in [twirl], and writes each one down in [log]. */
class TreatShop(
    private val treats: CsvRepository<Treat>,
    private val log: CsvRepository<Purchase>,
    private val twirl: TwirlRepository,
    private val today: () -> LocalDate,
) {

    /**
     * Spends the treat's frogpoints and, unless [keep], takes it off the list. The points are spent
     * first, since not having enough is the likelier failure; if the treat then can't be removed,
     * they are given back. The log is written last: by then the treat is bought, so a log that
     * can't be written is reported without undoing it.
     */
    suspend fun buy(line: CsvLine.Entry<Treat>, index: Int, keep: Boolean) {
        val purchase = Purchase.of(today(), line.item)
        val cost = purchase.frogpoints
        twirl.spend(cost)
        if (!keep) remove(line, index, cost)
        try {
            log.add(purchase)
        } catch (e: IOException) {
            throw IOException("${line.item.name} was bought, but couldn't be added to ${TreatLogCsv.fileName}: ${e.describe()}", e)
        }
    }

    private suspend fun remove(line: CsvLine.Entry<Treat>, index: Int, cost: Long) {
        try {
            treats.delete(line, index)
        } catch (e: IOException) {
            try {
                twirl.add(cost)
            } catch (refund: IOException) {
                e.addSuppressed(refund)
                throw IOException("${line.item.name} wasn't bought, but its $cost frogpoints couldn't be given back: ${refund.describe()}", e)
            }
            throw e
        }
    }
}
