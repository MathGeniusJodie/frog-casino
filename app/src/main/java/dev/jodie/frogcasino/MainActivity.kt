package dev.jodie.frogcasino

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import dev.jodie.frogcasino.repository.StatsRepository
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.StorageManager
import dev.jodie.frogcasino.ui.screens.MainScreen
import dev.jodie.frogcasino.ui.screens.createSampleFiles
import dev.jodie.frogcasino.ui.theme.FrogCasinoTheme

class MainActivity : ComponentActivity() {

    private lateinit var storageManager: StorageManager
    private lateinit var toodleRepository: ToodleRepository
    private lateinit var twirlRepository: TwirlRepository
    private lateinit var statsRepository: StatsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        storageManager = StorageManager(this)
        val initialBackend = storageManager.currentBackend.value

        // If internal storage is used and empty, initialize sample files
        if (storageManager.getStorageType() == StorageManager.TYPE_INTERNAL) {
            val hasAnyFile = initialBackend.exists("toodle_urgent.md") ||
                    initialBackend.exists("toodle_frog.md") ||
                    initialBackend.exists("toodle_normal.md") ||
                    initialBackend.exists("toodle_snail.md") ||
                    initialBackend.exists("frogpoints.md")
            if (!hasAnyFile) {
                createSampleFiles(initialBackend)
            }
        }

        toodleRepository = ToodleRepository(initialBackend)
        twirlRepository = TwirlRepository(initialBackend)
        statsRepository = StatsRepository(initialBackend)

        setContent {
            FrogCasinoTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen(
                        storageManager = storageManager,
                        toodleRepository = toodleRepository,
                        twirlRepository = twirlRepository,
                        statsRepository = statsRepository
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Refresh when returning to the app in case external sync clients edited files
        if (::toodleRepository.isInitialized) {
            toodleRepository.reloadAll()
            twirlRepository.loadTotal()
            statsRepository.refreshWeekStats()
        }
    }
}
