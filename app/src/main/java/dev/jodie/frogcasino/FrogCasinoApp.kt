package dev.jodie.frogcasino

import android.app.Application
import dev.jodie.frogcasino.storage.StorageManager

class FrogCasinoApp : Application() {
    /** Shared by every screen, so a change of folder reaches them all. */
    val storage: StorageManager by lazy { StorageManager(this) }
}
