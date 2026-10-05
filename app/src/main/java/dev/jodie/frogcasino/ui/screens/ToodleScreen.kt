package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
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
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.ui.FrogCasinoViewModel

private val Loadable<TodoDocument>?.items: List<TodoItem>
    get() = valueOrNull?.items.orEmpty()

private fun List<TodoItem>.count(checked: Boolean): Int =
    count { it is TodoItem.Checkbox && it.checked == checked }

/** One row of the todo list. The list is drawn from these and the dice pick is found in them, so the two can't disagree. */
private sealed interface ListRow {
    val key: String

    data class Unreadable(val priority: Priority, val reason: String) : ListRow {
        override val key get() = "error_${priority.tag}"
    }

    data class Header(val priority: Priority) : ListRow {
        override val key get() = "header_${priority.tag}"
    }

    data class Item(val priority: Priority, val item: TodoItem, val canMoveUp: Boolean, val canMoveDown: Boolean) : ListRow {
        // The priority is part of the key because an item being moved between lists is briefly
        // present in both.
        override val key get() = "${priority.tag}/${item.id.value}"
    }
}

private fun listRows(lists: Map<Priority, Loadable<TodoDocument>>, priorities: List<Priority>, withHeaders: Boolean): List<ListRow> = buildList {
    for (priority in priorities) {
        val state = lists[priority]
        if (state is Loadable.Failed) add(ListRow.Unreadable(priority, state.reason))
        val items = state.items
        if (items.isEmpty()) continue
        if (withHeaders) add(ListRow.Header(priority))
        items.forEachIndexed { index, item ->
            add(ListRow.Item(priority, item, canMoveUp = index > 0, canMoveDown = index < items.lastIndex))
        }
    }
}

private val EditingSaver = listSaver<Pair<Priority, ItemId>?, String>(
    save = { editing -> editing?.let { (priority, id) -> listOf(priority.name, id.value) }.orEmpty() },
    restore = { saved -> saved.takeIf { it.isNotEmpty() }?.let { (priority, id) -> Priority.valueOf(priority) to ItemId(id) } },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToodleScreen(
    viewModel: FrogCasinoViewModel,
    modifier: Modifier = Modifier,
) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val doneToday by viewModel.doneToday.collectAsStateWithLifecycle()
    val highlight by viewModel.highlight.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    /** The priority tab being shown, or null for the "All" tab. */
    var filter by rememberSaveable { mutableStateOf<Priority?>(null) }
    var showAddDialog by rememberSaveable { mutableStateOf(false) }
    var editing by rememberSaveable(stateSaver = EditingSaver) { mutableStateOf(null) }
    var editingNote by rememberSaveable(stateSaver = EditingSaver) { mutableStateOf(null) }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }

    val totalChecked = lists.values.sumOf { it.items.count(checked = true) }
    val displayedPriorities = filter?.let(::listOf) ?: Priority.entries
    // Each list gets a header row on the "All" tab.
    val rows = remember(lists, filter) { listRows(lists, displayedPriorities, withHeaders = filter == null) }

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

                    // Clear completed button
                    IconButton(
                        onClick = { showClearDialog = true },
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
                                contentDescription = "Clear Completed Todos"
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

            // Scroll the dice pick into view.
            LaunchedEffect(highlight) {
                val target = highlight ?: return@LaunchedEffect
                val index = rows.indexOfFirst { it is ListRow.Item && it.item.id == target.id }
                if (index != -1) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    listState.animateScrollToItem(index)
                }
            }

            val isLoading = displayedPriorities.all { lists[it] is Loadable.Loading }
            val isEmpty = displayedPriorities.all { lists[it].valueOrNull?.items?.isEmpty() == true }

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
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is ListRow.Unreadable -> UnreadableCard(row.priority, row.reason)
                            is ListRow.Header -> Text(
                                text = row.priority.emoji,
                                fontSize = 18.sp,
                                modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                            )
                            is ListRow.Item -> when (val item = row.item) {
                                is TodoItem.Checkbox -> TodoCard(
                                    priority = row.priority,
                                    item = item,
                                    isHighlighted = item.id == highlight?.id,
                                    canMoveUp = row.canMoveUp,
                                    canMoveDown = row.canMoveDown,
                                    onCheckedChange = { checked ->
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        viewModel.setChecked(row.priority, item.id, checked)
                                    },
                                    onEdit = { editing = row.priority to item.id },
                                    onAction = { viewModel.onItemAction(row.priority, item.id, it) }
                                )
                                is TodoItem.Note -> NoteCard(
                                    item = item,
                                    canMoveUp = row.canMoveUp,
                                    canMoveDown = row.canMoveDown,
                                    onEdit = { editingNote = row.priority to item.id },
                                    onAction = { viewModel.onItemAction(row.priority, item.id, it) }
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

    // Unlike a todo's, this dialog stays open if its note disappears: saving then adds what was
    // typed as a new note, so a reload mid-edit doesn't lose it.
    editingNote?.let { (priority, id) ->
        EditNoteDialog(
            initialText = lists[priority].items.find { it.id == id }?.text.orEmpty(),
            onDismiss = { editingNote = null },
            onSave = { newText ->
                viewModel.saveNote(priority, id, newText)
                editingNote = null
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear Completed Todos?") },
            text = {
                Text(
                    "This will remove $totalChecked completed task(s) from your active lists. " +
                            "Each was recorded in toodle_done/ when it was checked."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.clearCompleted()
                        showClearDialog = false
                    }
                ) {
                    Text("Clear")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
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
