package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import dev.jodie.frogcasino.repository.StatsRepository
import dev.jodie.frogcasino.repository.ToodleRepository
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.storage.StorageManager

enum class Screen(
    val title: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    TODOS("Todos", Icons.Filled.Checklist, Icons.Outlined.Checklist),
    TWIRL("Twirl", Icons.Filled.Casino, Icons.Outlined.Casino),
    STATS("Stats", Icons.Filled.BarChart, Icons.Outlined.BarChart),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

@Composable
fun MainScreen(
    storageManager: StorageManager,
    toodleRepository: ToodleRepository,
    twirlRepository: TwirlRepository,
    statsRepository: StatsRepository
) {
    var currentScreen by rememberSaveable { mutableStateOf(Screen.TODOS) }
    var autoSpinToken by rememberSaveable { mutableIntStateOf(0) }
    // Keeps each screen's saveable state (scroll position, selected tab) while it is off screen
    val screenStateHolder = rememberSaveableStateHolder()

    fun refreshAllRepositories() {
        val backend = storageManager.currentBackend.value
        toodleRepository.updateStorage(backend)
        twirlRepository.updateStorage(backend)
        statsRepository.updateStorage(backend)
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                Screen.entries.forEach { screen ->
                    val selected = currentScreen == screen
                    NavigationBarItem(
                        selected = selected,
                        onClick = { currentScreen = screen },
                        icon = {
                            Icon(
                                imageVector = if (selected) screen.selectedIcon else screen.unselectedIcon,
                                contentDescription = screen.title
                            )
                        },
                        label = { Text(screen.title) }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            screenStateHolder.SaveableStateProvider(currentScreen) {
                when (currentScreen) {
                    Screen.TODOS -> {
                        ToodleScreen(
                            repository = toodleRepository,
                            onSpinTriggered = {
                                autoSpinToken++
                                currentScreen = Screen.TWIRL
                            },
                            onTodosArchived = {
                                statsRepository.refreshWeekStats()
                            }
                        )
                    }
                    Screen.TWIRL -> {
                        TwirlScreen(
                            repository = twirlRepository,
                            autoSpinToken = autoSpinToken,
                            onNavigateToTodos = { currentScreen = Screen.TODOS }
                        )
                    }
                    Screen.STATS -> {
                        StatsScreen(repository = statsRepository)
                    }
                    Screen.SETTINGS -> {
                        SettingsScreen(
                            storageManager = storageManager,
                            onStorageChanged = { refreshAllRepositories() }
                        )
                    }
                }
            }
        }
    }
}
