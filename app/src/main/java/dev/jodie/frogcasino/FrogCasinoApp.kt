package dev.jodie.frogcasino

import android.app.Application
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.StorageManager

class FrogCasinoApp : Application() {
    /** Shared by every screen, so a change of folder reaches them all. */
    val storage: StorageManager by lazy { StorageManager(this) }

    /** Shared, so points won on the wheel and spent on treats go through one lock and show up in both. */
    val twirl: TwirlRepository by lazy { TwirlRepository(storage::backend) }
}
