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
import androidx.compose.material.icons.filled.Icecream
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Icecream
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jodie.frogcasino.ui.BudgetViewModel
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.TreatsViewModel

private enum class App(val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    TOODLE("Toodle", Icons.AutoMirrored.Filled.FactCheck, Icons.AutoMirrored.Outlined.FactCheck),
    BUDGET("Budget", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    TREATS("Treats", Icons.Filled.Icecream, Icons.Outlined.Icecream),
}

@Composable
fun AppRoot(
    toodle: FrogCasinoViewModel = viewModel(),
    budget: BudgetViewModel = viewModel(),
    treats: TreatsViewModel = viewModel(),
) {
    // Files may have been changed by a sync client while the app was away, so every resume
    // re-reads them. This is here rather than in each tab so that switching tabs doesn't count.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        toodle.reloadAll()
        budget.reload()
        treats.reload()
    }

    var current by rememberSaveable { mutableStateOf(App.TOODLE) }
    // Each app keeps its own scroll position and open tab while another is shown.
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
                    App.TOODLE -> MainScreen(toodle)
                    App.BUDGET -> BudgetScreen(budget)
                    App.TREATS -> TreatsScreen(treats)
                }
            }
        }
    }
}
