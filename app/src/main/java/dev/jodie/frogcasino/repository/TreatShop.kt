package dev.jodie.frogcasino.repository

import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.storage.describe
import java.io.IOException

/** Buys treats from [treats] with the frogpoints in [twirl]. */
class TreatShop(private val treats: CsvRepository<Treat>, private val twirl: TwirlRepository) {

    /**
     * Spends the treat's frogpoints and, unless [keep], takes it off the list. The points are spent
     * first, since not having enough is the likelier failure; if the treat then can't be removed,
     * they are given back.
     */
    suspend fun buy(line: CsvLine.Entry<Treat>, index: Int, keep: Boolean) {
        val cost = line.item.price.frogpoints
        twirl.spend(cost)
        if (keep) return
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
