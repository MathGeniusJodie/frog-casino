package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.ui.FrogCasinoViewModel

private sealed interface Destination {
    data class Todos(val priority: Priority) : Destination

    sealed class Page(val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) : Destination

    data object Stats : Page("Stats", Icons.Filled.BarChart, Icons.Outlined.BarChart)
    data object Settings : Page("Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

/** In the order of the tabs. */
private val DESTINATIONS: List<Destination> =
    Priority.entries.map(Destination::Todos) + Destination.Stats + Destination.Settings

@Composable
fun MainScreen(viewModel: FrogCasinoViewModel = viewModel()) {
    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    val current = DESTINATIONS[currentIndex]
    var addingTo by rememberSaveable { mutableStateOf<Priority?>(null) }
    val screenStateHolder = rememberSaveableStateHolder()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val lastDeleted by viewModel.lastDeleted.collectAsStateWithLifecycle()
    val confetti = remember { ConfettiState() }

    Box {
        Scaffold(
            topBar = {
                Surface {
                    Column(modifier = Modifier.statusBarsPadding()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PrimaryTabRow(selectedTabIndex = currentIndex, modifier = Modifier.weight(1f)) {
                                DESTINATIONS.forEachIndexed { index, destination ->
                                    val selected = index == currentIndex
                                    when (destination) {
                                        is Destination.Todos -> Tab(
                                            selected = selected,
                                            onClick = { currentIndex = index },
                                            modifier = Modifier.semantics { contentDescription = destination.priority.displayName },
                                            icon = { EmojiIcon(destination.priority.icon, size = 24.sp) }
                                        )
                                        is Destination.Page -> Tab(
                                            selected = selected,
                                            onClick = { currentIndex = index },
                                            icon = {
                                                Icon(
                                                    imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                                    contentDescription = destination.title
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                            UndoButton(enabled = lastDeleted != null, onUndo = viewModel::undoDelete)
                        }
                        ProblemRow(problem, onDismiss = viewModel::dismissProblem)
                    }
                }
            },
            bottomBar = { TwirlBar(viewModel, confetti) },
            floatingActionButton = {
                if (current is Destination.Todos) {
                    FloatingActionButton(
                        onClick = { addingTo = current.priority },
                        containerColor = MaterialTheme.colorScheme.primary
                    ) {
                        Icon(imageVector = Icons.Default.Add, contentDescription = "Add Todo")
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding)
            ) {
                screenStateHolder.SaveableStateProvider(currentIndex) {
                    when (current) {
                        is Destination.Todos -> ToodleScreen(viewModel, current.priority, onAdd = { addingTo = current.priority })
                        Destination.Stats -> StatsScreen(viewModel)
                        Destination.Settings -> SettingsScreen(viewModel)
                    }
                }
            }
        }

        ConfettiOverlay(confetti, Modifier.fillMaxSize())
    }

    addingTo?.let { priority ->
        AddTodoDialog(
            defaultPriority = priority,
            onDismiss = { addingTo = null },
            onAddTodo = { chosen, text ->
                viewModel.addTodo(chosen, text)
                addingTo = null
            },
            onAddNote = { chosen, text ->
                viewModel.addNote(chosen, text)
                addingTo = null
            }
        )
    }
}
