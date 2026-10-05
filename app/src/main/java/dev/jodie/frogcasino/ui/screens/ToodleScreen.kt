package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.repository.ListState
import dev.jodie.frogcasino.ui.FrogCasinoViewModel

private val ListState?.items: List<TodoItem>
    get() = (this as? ListState.Loaded)?.document?.items.orEmpty()

private fun List<TodoItem>.count(checked: Boolean): Int =
    count { it is TodoItem.Checkbox && it.checked == checked }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToodleScreen(
    viewModel: FrogCasinoViewModel,
    modifier: Modifier = Modifier,
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val doneToday by viewModel.doneToday.collectAsStateWithLifecycle()
    val highlight by viewModel.highlight.collectAsStateWithLifecycle()
    val noteDrafts by viewModel.noteDrafts.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    /** The priority tab being shown, or null for the "All" tab. */
    var filter by rememberSaveable { mutableStateOf<Priority?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Pair<Priority, ItemId>?>(null) }
    var showArchiveDialog by remember { mutableStateOf(false) }

    val totalChecked = lists.values.sumOf { it.items.count(checked = true) }
    val displayedPriorities = filter?.let(::listOf) ?: Priority.entries

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Toodle",
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        AssistChip(
                            onClick = { },
                            label = { Text("⭐ $doneToday done today", fontSize = 12.sp) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            )
                        )
                    }
                },
                actions = {
                    // Dice button - pick random task
                    IconButton(onClick = { viewModel.rollDice(filter) }) {
                        Icon(
                            imageVector = Icons.Default.Casino,
                            contentDescription = "Pick Random Task",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Archive / Sweep button
                    IconButton(
                        onClick = { showArchiveDialog = true },
                        enabled = totalChecked > 0
                    ) {
                        BadgedBox(
                            badge = {
                                if (totalChecked > 0) {
                                    Badge { Text("$totalChecked") }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.CleaningServices,
                                contentDescription = "Archive Completed Todos"
                            )
                        }
                    }

                    // Refresh
                    IconButton(onClick = { viewModel.reloadAll() }) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reload Files")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add Todo")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            PrimaryScrollableTabRow(
                selectedTabIndex = filter?.let { it.ordinal + 1 } ?: 0,
                edgePadding = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                FilterTab(
                    label = "All",
                    activeCount = lists.values.sumOf { it.items.count(checked = false) },
                    selected = filter == null,
                    onClick = { filter = null }
                )
                Priority.entries.forEach { priority ->
                    FilterTab(
                        label = priority.emoji,
                        activeCount = lists[priority].items.count(checked = false),
                        selected = filter == priority,
                        onClick = { filter = priority }
                    )
                }
            }

            // Scroll the dice pick into view. Each list contributes a header row on the "All"
            // tab, and an error row when its file can't be read.
            LaunchedEffect(highlight) {
                val target = highlight ?: return@LaunchedEffect
                var index = 0
                for (priority in displayedPriorities) {
                    val state = lists[priority]
                    if (state is ListState.Unreadable) index++
                    val items = state.items
                    if (items.isEmpty()) continue
                    if (filter == null) index++
                    val position = items.indexOfFirst { it.id == target.id }
                    if (position != -1) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        listState.animateScrollToItem(index + position)
                        break
                    }
                    index += items.size
                }
            }

            val isLoading = displayedPriorities.all { lists[it] is ListState.Loading }
            val isEmpty = displayedPriorities.all { (lists[it] as? ListState.Loaded)?.document?.items?.isEmpty() == true }

            when {
                isLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                isEmpty -> EmptyTodos(onAdd = { showAddDialog = true })
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (priority in displayedPriorities) {
                        val state = lists[priority]
                        if (state is ListState.Unreadable) {
                            item(key = "error_${priority.tag}") {
                                UnreadableCard(priority, state.reason)
                            }
                        }
                        val items = state.items
                        if (items.isEmpty()) continue

                        if (filter == null) {
                            item(key = "header_${priority.tag}") {
                                Text(
                                    text = priority.emoji,
                                    fontSize = 18.sp,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                )
                            }
                        }

                        // The priority is part of the key because an item being moved between
                        // lists is briefly present in both.
                        itemsIndexed(items, key = { _, item -> "${priority.tag}/${item.id.value}" }) { index, item ->
                            val canMoveUp = index > 0
                            val canMoveDown = index < items.lastIndex
                            when (item) {
                                is TodoItem.Checkbox -> TodoCard(
                                    priority = priority,
                                    item = item,
                                    isHighlighted = item.id == highlight?.id,
                                    canMoveUp = canMoveUp,
                                    canMoveDown = canMoveDown,
                                    onToggle = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.toggle(priority, item.id)
                                    },
                                    onEdit = { editing = priority to item.id },
                                    onAction = { viewModel.onItemAction(priority, item.id, it) }
                                )
                                is TodoItem.Note -> NoteCard(
                                    priority = priority,
                                    item = item,
                                    draft = noteDrafts[item.id],
                                    canMoveUp = canMoveUp,
                                    canMoveDown = canMoveDown,
                                    onDraftChange = { viewModel.setNoteDraft(item.id, it) },
                                    onSave = { viewModel.saveNote(priority, item.id) },
                                    onAction = { viewModel.onItemAction(priority, item.id, it) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AddTodoDialog(
            defaultPriority = filter ?: Priority.NORMAL,
            onDismiss = { showAddDialog = false },
            onAddTodo = { priority, text ->
                viewModel.addTodo(priority, text)
                showAddDialog = false
            },
            onAddNote = { priority, text ->
                viewModel.addNote(priority, text)
                showAddDialog = false
            }
        )
    }

    // The dialog follows the item by id, so it closes by itself if the todo disappears.
    editing?.let { (priority, id) ->
        val item = lists[priority].items.find { it.id == id }
        if (item == null) {
            LaunchedEffect(Unit) { editing = null }
        } else {
            // Not keyed on item.text: a reload mid-edit must not reset what has been typed.
            EditTodoDialog(
                initialText = item.text,
                priority = priority,
                onDismiss = { editing = null },
                onSave = { newText, newPriority ->
                    viewModel.updateTodo(priority, id, newText, newPriority)
                    editing = null
                }
            )
        }
    }

    if (showArchiveDialog) {
        AlertDialog(
            onDismissRequest = { showArchiveDialog = false },
            title = { Text("Archive Completed Todos?") },
            text = {
                Text(
                    "This will sweep $totalChecked completed task(s) into the " +
                            "toodle_done/YYYY-MM-DD_<tag>.md file for the day each was completed, " +
                            "and remove them from your active lists."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.archiveCompleted()
                        showArchiveDialog = false
                    }
                ) {
                    Text("Archive Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showArchiveDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun FilterTab(label: String, activeCount: Int, selected: Boolean, onClick: () -> Unit) {
    Tab(
        selected = selected,
        onClick = onClick,
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(label, fontSize = 16.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                Spacer(modifier = Modifier.width(6.dp))
                Badge(
                    containerColor = if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant
                    },
                    contentColor = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                ) {
                    Text("$activeCount", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    )
}

@Composable
private fun EmptyTodos(onAdd: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.CheckCircleOutline,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "No todos here",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onAdd) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Add First Task")
            }
        }
    }
}

@Composable
private fun UnreadableCard(priority: Priority, reason: String) {
    ErrorCard(
        title = "Can't read ${priority.fileName}",
        detail = "$reason\nNothing will be written to this file until it can be read again."
    )
}

@Composable
fun ErrorCard(title: String, detail: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}
