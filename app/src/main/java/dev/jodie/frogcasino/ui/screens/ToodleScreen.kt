package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.repository.ToodleRepository

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToodleScreen(
    repository: ToodleRepository,
    onSpinTriggered: () -> Unit,
    modifier: Modifier = Modifier,
    onTodosArchived: () -> Unit = {}
) {
    val todosByPriority by repository.todosByPriority.collectAsState()
    val todayDoneCounts by repository.todayDoneCounts.collectAsState()
    val highlightedId by repository.highlightedTodoId.collectAsState()

    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<Pair<Priority, TodoItem.Checkbox>?>(null) }
    var showArchiveDialog by remember { mutableStateOf(false) }
    var archivedSnackbarCount by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    val totalTodayDone = todayDoneCounts.values.sum()
    val totalChecked = todosByPriority.values.flatten().count { it is TodoItem.Checkbox && it.checked }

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
                            label = { Text("⭐ $totalTodayDone done today", fontSize = 12.sp) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            )
                        )
                    }
                },
                actions = {
                    // Dice button - pick random task
                    IconButton(
                        onClick = {
                            val activePriority = when (selectedTabIndex) {
                                1 -> Priority.URGENT
                                2 -> Priority.FROG
                                3 -> Priority.NORMAL
                                4 -> Priority.SNAIL
                                else -> null
                            }
                            repository.rollDice(activePriority)
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Casino,
                            contentDescription = "Pick Random Task",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }

                    // Archive / Sweep button
                    IconButton(
                        onClick = {
                            if (totalChecked > 0) {
                                showArchiveDialog = true
                            }
                        },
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
                    IconButton(onClick = { repository.reloadAll() }) {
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
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Priority Tabs
            PrimaryScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Tab(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    text = {
                        val activeTotal = todosByPriority.values.flatten().count { it is TodoItem.Checkbox && !it.checked }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("All", fontWeight = if (selectedTabIndex == 0) FontWeight.Bold else FontWeight.Normal)
                            Spacer(modifier = Modifier.width(6.dp))
                            Badge(
                                containerColor = if (selectedTabIndex == 0) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = if (selectedTabIndex == 0) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ) {
                                Text("$activeTotal", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                )
                Priority.entries.forEachIndexed { index, priority ->
                    val tabIdx = index + 1
                    val items = todosByPriority[priority] ?: emptyList()
                    val activeCount = items.count { it is TodoItem.Checkbox && !it.checked }
                    Tab(
                        selected = selectedTabIndex == tabIdx,
                        onClick = { selectedTabIndex = tabIdx },
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Text(priority.emoji, fontSize = 16.sp)
                                Spacer(modifier = Modifier.width(6.dp))
                                Badge(
                                    containerColor = if (selectedTabIndex == tabIdx) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = if (selectedTabIndex == tabIdx) {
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
            }

            // Todo List
            val displayedPriorities = when (selectedTabIndex) {
                1 -> listOf(Priority.URGENT)
                2 -> listOf(Priority.FROG)
                3 -> listOf(Priority.NORMAL)
                4 -> listOf(Priority.SNAIL)
                else -> Priority.entries
            }

            val hasAnyItems = displayedPriorities.any { (todosByPriority[it]?.isNotEmpty() == true) }

            LaunchedEffect(highlightedId) {
                if (highlightedId != null) {
                    var targetIndex = 0
                    var found = false
                    for (p in displayedPriorities) {
                        val list = todosByPriority[p] ?: emptyList()
                        if (list.isEmpty()) continue
                        if (selectedTabIndex == 0) {
                            targetIndex++
                        }
                        val itemIdx = list.indexOfFirst { it.id == highlightedId }
                        if (itemIdx != -1) {
                            targetIndex += itemIdx
                            found = true
                            break
                        } else {
                            targetIndex += list.size
                        }
                    }
                    if (found) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        listState.animateScrollToItem(targetIndex)
                    }
                }
            }

            if (!hasAnyItems) {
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
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Tap the button below to add a task",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = { showAddDialog = true }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add First Task")
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (priority in displayedPriorities) {
                        val items = todosByPriority[priority] ?: emptyList()
                        if (items.isEmpty()) continue

                        if (selectedTabIndex == 0) {
                            item(key = "header_${priority.tag}") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp)
                                ) {
                                    Text(
                                        text = priority.emoji,
                                        fontSize = 18.sp
                                    )
                                }
                            }
                        }

                        itemsIndexed(items, key = { _, item -> "${priority.tag}_${item.id}" }) { index, item ->
                            when (item) {
                                is TodoItem.Checkbox -> {
                                    val isHighlighted = item.id == highlightedId
                                    TodoCard(
                                        priority = priority,
                                        item = item,
                                        isHighlighted = isHighlighted,
                                        canMoveUp = index > 0,
                                        canMoveDown = index < items.size - 1,
                                        onToggle = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            val triggerSpin = repository.toggleTodo(priority, item.id)
                                            if (triggerSpin) {
                                                onSpinTriggered()
                                            }
                                        },
                                        onMoveUp = { repository.moveTodoUp(priority, item.id) },
                                        onMoveDown = { repository.moveTodoDown(priority, item.id) },
                                        onMoveToTop = { repository.moveTodoToTop(priority, item.id) },
                                        onMoveToBottom = { repository.moveTodoToBottom(priority, item.id) },
                                        onMovePriority = { targetPriority -> repository.moveTodoPriority(priority, targetPriority, item.id) },
                                        onConvertToPlain = { repository.convertCheckboxToPlain(priority, item.id) },
                                        onEdit = { editingItem = priority to item },
                                        onDelete = { repository.deleteTodo(priority, item.id) }
                                    )
                                }
                                is TodoItem.Plain -> {
                                    PlainTextBoxCard(
                                        priority = priority,
                                        item = item,
                                        canMoveUp = index > 0,
                                        canMoveDown = index < items.size - 1,
                                        onSaveText = { newText -> repository.updatePlainNote(priority, item.id, newText) },
                                        onMoveUp = { repository.moveTodoUp(priority, item.id) },
                                        onMoveDown = { repository.moveTodoDown(priority, item.id) },
                                        onMoveToTop = { repository.moveTodoToTop(priority, item.id) },
                                        onMoveToBottom = { repository.moveTodoToBottom(priority, item.id) },
                                        onMovePriority = { targetPriority -> repository.moveTodoPriority(priority, targetPriority, item.id) },
                                        onConvertToTodo = { repository.convertPlainToCheckbox(priority, item.id) },
                                        onDelete = { repository.deleteTodo(priority, item.id) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Add Task / Note Dialog
    if (showAddDialog) {
        val initialPriority = when (selectedTabIndex) {
            1 -> Priority.URGENT
            2 -> Priority.FROG
            3 -> Priority.NORMAL
            4 -> Priority.SNAIL
            else -> Priority.NORMAL
        }
        AddTodoDialog(
            defaultPriority = initialPriority,
            onDismiss = { showAddDialog = false },
            onAddTodo = { priority, text ->
                repository.addTodo(priority, text)
                showAddDialog = false
            },
            onAddPlain = { priority, text ->
                repository.addPlainNote(priority, text)
                showAddDialog = false
            }
        )
    }

    // Edit Task Dialog
    editingItem?.let { (priority, item) ->
        EditTodoDialog(
            initialText = item.text,
            priority = priority,
            onDismiss = { editingItem = null },
            onSave = { newText, newPriority ->
                repository.updateTodo(priority, item.id, newText, newPriority)
                editingItem = null
            }
        )
    }

    // Archive Confirmation Dialog
    if (showArchiveDialog) {
        AlertDialog(
            onDismissRequest = { showArchiveDialog = false },
            title = { Text("Archive Completed Todos?") },
            text = {
                Text(
                    "This will sweep $totalChecked completed task(s) into today's " +
                            "toodle_done/YYYY-MM-DD_<tag>.md files and remove them from your active lists."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val archived = repository.archiveCompletedTodos()
                        showArchiveDialog = false
                        archivedSnackbarCount = archived
                        onTodosArchived()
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

    // Show snackbar when archiving completes
    LaunchedEffect(archivedSnackbarCount) {
        if (archivedSnackbarCount > 0) {
            snackbarHostState.showSnackbar("Archived $archivedSnackbarCount completed todos to toodle_done/")
            archivedSnackbarCount = 0
        }
    }
}

@Composable
fun TodoCard(
    priority: Priority,
    item: TodoItem.Checkbox,
    isHighlighted: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit,
    onMoveToBottom: () -> Unit,
    onMovePriority: (Priority) -> Unit,
    onConvertToPlain: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val containerColor = if (isHighlighted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    val borderModifier = if (isHighlighted) {
        Modifier.border(2.dp, priority.color, RoundedCornerShape(12.dp))
    } else {
        Modifier
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(borderModifier),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isHighlighted) 3.dp else 1.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (isHighlighted) {
                Surface(
                    color = priority.color,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🎲 FOCUSED TASK",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = item.checked,
                    onCheckedChange = { onToggle() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = priority.color
                    )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = item.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDecoration = if (item.checked) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (item.checked) {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onToggle() },
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )

                // Reorder quick buttons
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Move Up",
                        tint = if (canMoveUp) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Move Down",
                        tint = if (canMoveDown) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                // More options menu: priority change, move to top/bottom, edit, delete
                Box {
                    var menuExpanded by remember { mutableStateOf(false) }

                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Move to Top") },
                            onClick = {
                                menuExpanded = false
                                onMoveToTop()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.VerticalAlignTop, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            enabled = canMoveUp
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Bottom") },
                            onClick = {
                                menuExpanded = false
                                onMoveToBottom()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.VerticalAlignBottom, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            enabled = canMoveDown
                        )
                        HorizontalDivider()
                        Text(
                            text = "MOVE TO PRIORITY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Priority.entries.forEach { targetPriority ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(targetPriority.emoji, fontSize = 16.sp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(targetPriority.displayName)
                                    }
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMovePriority(targetPriority)
                                },
                                enabled = targetPriority != priority
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Convert to Note") },
                            onClick = {
                                menuExpanded = false
                                onConvertToPlain()
                            },
                            leadingIcon = {
                                Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit Task") },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PlainTextBoxCard(
    priority: Priority,
    item: TodoItem.Plain,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onSaveText: (String) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToTop: () -> Unit,
    onMoveToBottom: () -> Unit,
    onMovePriority: (Priority) -> Unit,
    onConvertToTodo: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.StickyNote2,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "NOTE / TEXT",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.weight(1f))

                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "Move Up",
                        tint = if (canMoveUp) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Move Down",
                        tint = if (canMoveDown) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box {
                    var menuExpanded by remember { mutableStateOf(false) }

                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Move to Top") },
                            onClick = {
                                menuExpanded = false
                                onMoveToTop()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.VerticalAlignTop, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            enabled = canMoveUp
                        )
                        DropdownMenuItem(
                            text = { Text("Move to Bottom") },
                            onClick = {
                                menuExpanded = false
                                onMoveToBottom()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.VerticalAlignBottom, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            enabled = canMoveDown
                        )
                        HorizontalDivider()
                        Text(
                            text = "MOVE TO PRIORITY",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                        Priority.entries.forEach { targetPriority ->
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(targetPriority.emoji, fontSize = 16.sp)
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(targetPriority.displayName)
                                    }
                                },
                                onClick = {
                                    menuExpanded = false
                                    onMovePriority(targetPriority)
                                },
                                enabled = targetPriority != priority
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Convert to Task") },
                            onClick = {
                                menuExpanded = false
                                onConvertToTodo()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.CheckBox, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Note", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                            leadingIcon = {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            var textValue by remember(item.id, item.text) { mutableStateOf(item.text) }
            val isModified = textValue != item.text

            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("Note content / markdown...") },
                minLines = 2,
                maxLines = 10,
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                    focusedBorderColor = priority.color
                ),
                textStyle = MaterialTheme.typography.bodyMedium
            )

            if (isModified) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Unsaved changes",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { textValue = item.text }
                    ) {
                        Text("Revert")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onSaveText(textValue) }
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }
    }
}

@Composable
fun AddTodoDialog(
    defaultPriority: Priority,
    onDismiss: () -> Unit,
    onAddTodo: (Priority, String) -> Unit,
    onAddPlain: (Priority, String) -> Unit
) {
    var text by remember { mutableStateOf("") }
    var selectedPriority by remember { mutableStateOf(defaultPriority) }
    var isNote by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isNote) "Add Note / Text" else "Add Todo") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isNote,
                        onClick = { isNote = false },
                        label = { Text("Task") },
                        leadingIcon = {
                            Icon(Icons.Default.CheckBox, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                    FilterChip(
                        selected = isNote,
                        onClick = { isNote = true },
                        label = { Text("Note / Text") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.StickyNote2, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(if (isNote) "Note content" else "Task description") },
                    placeholder = { Text(if (isNote) "e.g. Reference notes or details" else "e.g. eat the frog") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    singleLine = false,
                    maxLines = if (isNote) 6 else 3,
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (isNote) ImeAction.Default else ImeAction.Done,
                        capitalization = KeyboardCapitalization.Sentences
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (text.isNotBlank()) {
                                if (isNote) {
                                    onAddPlain(selectedPriority, text.trim())
                                } else {
                                    onAddTodo(selectedPriority, text.trim())
                                }
                            }
                        }
                    )
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text("Priority:", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Priority.entries.forEach { priority ->
                        FilterChip(
                            selected = selectedPriority == priority,
                            onClick = { selectedPriority = priority },
                            label = { Text("${priority.emoji} ${priority.displayName}", fontSize = 12.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        if (isNote) {
                            onAddPlain(selectedPriority, text.trim())
                        } else {
                            onAddTodo(selectedPriority, text.trim())
                        }
                    }
                },
                enabled = text.isNotBlank()
            ) {
                Text(if (isNote) "Add Note" else "Add Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun EditTodoDialog(
    initialText: String,
    priority: Priority,
    onDismiss: () -> Unit,
    onSave: (String, Priority) -> Unit
) {
    var text by remember { mutableStateOf(initialText) }
    var selectedPriority by remember { mutableStateOf(priority) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Task") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Task description") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    singleLine = false,
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Done,
                        capitalization = KeyboardCapitalization.Sentences
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (text.isNotBlank()) {
                                onSave(text.trim(), selectedPriority)
                            }
                        }
                    )
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text("Priority:", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Priority.entries.forEach { p ->
                        FilterChip(
                            selected = selectedPriority == p,
                            onClick = { selectedPriority = p },
                            label = { Text("${p.emoji} ${p.displayName}", fontSize = 12.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (text.isNotBlank()) {
                        onSave(text.trim(), selectedPriority)
                    }
                },
                enabled = text.isNotBlank()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
