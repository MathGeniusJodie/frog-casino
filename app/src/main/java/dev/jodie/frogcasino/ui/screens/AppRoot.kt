package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FactCheck
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

private enum class App(val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    TOODLE("Toodle", Icons.AutoMirrored.Filled.FactCheck, Icons.AutoMirrored.Outlined.FactCheck),
    BUDGET("Budget", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
}

@Composable
fun AppRoot() {
    var current by rememberSaveable { mutableStateOf(App.TOODLE) }
    // Each app keeps its own scroll position and open tab while the other is shown.
    val stateHolder = rememberSaveableStateHolder()

    Scaffold(
        // Each app handles the status bar itself; this only makes room for the navigation bar.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            NavigationBar {
                App.entries.forEach { app ->
                    val selected = app == current
                    NavigationBarItem(
                        selected = selected,
                        onClick = { current = app },
                        icon = { Icon(if (selected) app.selectedIcon else app.unselectedIcon, contentDescription = null) },
                        label = { Text(app.title) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            stateHolder.SaveableStateProvider(current.name) {
                when (current) {
                    App.TOODLE -> MainScreen()
                    App.BUDGET -> BudgetScreen()
                }
            }
        }
    }
}
