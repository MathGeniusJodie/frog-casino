package dev.jodie.frogcasino.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoDocument
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.ItemAction
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// The add button's 56dp plus its 16dp margin above and below, so the last row can scroll clear of it.
private val FAB_CLEARANCE = 88.dp

private val EditingSaver = Saver<ItemId?, String>(save = { it?.value }, restore = ::ItemId)

@Composable
fun ToodleScreen(viewModel: FrogCasinoViewModel, priority: Priority, onAdd: () -> Unit) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val state = lists.getValue(priority)

    var editing by rememberSaveable(stateSaver = EditingSaver) { mutableStateOf(null) }
    var editingNote by rememberSaveable(stateSaver = EditingSaver) { mutableStateOf(null) }

    when (state) {
        Loadable.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        is Loadable.Failed -> Box(Modifier.padding(16.dp)) {
            ErrorCard(
                title = "Can't read ${priority.fileName}",
                detail = "${state.reason}\nNothing will be written to this file until it can be read again."
            )
        }
        is Loadable.Loaded -> {
            val document = state.value
            if (document.items.isEmpty()) {
                EmptyTodos(onAdd)
            } else {
                TodoList(
                    viewModel = viewModel,
                    priority = priority,
                    document = document,
                    onEdit = { editing = it },
                    onEditNote = { editingNote = it }
                )
            }
        }
    }

    // The dialog follows the item by id, so it closes by itself if the todo disappears.
    editing?.let { id ->
        val item = state.valueOrNull?.find(id)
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
    editingNote?.let { id ->
        EditNoteDialog(
            initialText = state.valueOrNull?.find(id)?.text.orEmpty(),
            onDismiss = { editingNote = null },
            onSave = { newText ->
                viewModel.saveNote(priority, id, newText)
                editingNote = null
            }
        )
    }
}

/** [place] is where among its siblings [id] goes when dropped. */
private data class Drag(val id: ItemId, val place: Int)

@Composable
private fun TodoList(
    viewModel: FrogCasinoViewModel,
    priority: Priority,
    document: TodoDocument,
    onEdit: (ItemId) -> Unit,
    onEditNote: (ItemId) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    var drag by remember { mutableStateOf<Drag?>(null) }

    // The list as it would be after the drop, which it already is once the drop has been written.
    val shown = drag?.let { document.move(it.id, it.place) } ?: document
    // A dragged todo's sub-tasks are folded into it, so it passes other todos as one row.
    val folded = drag?.let { shown.subtree(it.id) }.orEmpty().drop(1).map { it.id }.toSet()
    // The place each row stands for. A todo can only be dropped among its siblings, so a sub-task
    // stands for the todo it is under, and rows on other levels don't make room.
    val places = drag?.let { shown.siblings(it.id) }?.withIndex()?.flatMap { (place, sibling) ->
        shown.subtree(sibling).orEmpty().map { it.id to place }
    }?.toMap()

    val listState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(listState) { _, to ->
        val place = places?.get(ItemId(to.key as String)) ?: return@rememberReorderableLazyListState
        drag = drag?.copy(place = place)
        haptic.performHapticFeedback(HapticFeedbackType.SegmentFrequentTick)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 8.dp, bottom = FAB_CLEARANCE)
    ) {
        items(shown.items.filter { it.id !in folded }, key = { item -> item.id.value }) { item ->
            ReorderableItem(reorderState, key = item.id.value, enabled = places == null || item.id in places) { isDragging ->
                val siblings = shown.siblings(item.id).orEmpty()
                val place = siblings.indexOf(item.id)
                // The handle's gesture detector keeps the callbacks it started with, so it reads
                // the place through this; otherwise a second drag starts from where the first began.
                val currentPlace by rememberUpdatedState(place)
                fun moveAction(label: String, to: Int) = CustomAccessibilityAction(label) {
                    viewModel.onItemAction(priority, item.id, ItemAction.Move(to))
                    true
                }
                val dragHandle = if (siblings.size < 2) null else Modifier
                    .draggableHandle(
                        onDragStarted = {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            drag = Drag(item.id, currentPlace)
                        },
                        onDragStopped = {
                            haptic.performHapticFeedback(HapticFeedbackType.GestureEnd)
                            val dropped = drag ?: return@draggableHandle
                            // Kept until the move is written, so the item doesn't jump back for a moment.
                            viewModel.onItemAction(priority, dropped.id, ItemAction.Move(dropped.place))
                                .invokeOnCompletion { if (drag === dropped) drag = null }
                        }
                    )
                    // Dragging can't be done through a screen reader, so it gets the moves as actions.
                    .semantics {
                        customActions = listOfNotNull(
                            moveAction("Move Up", place - 1).takeIf { place > 0 },
                            moveAction("Move Down", place + 1).takeIf { place < siblings.lastIndex },
                        )
                    }

                TodoRow(
                    viewModel = viewModel,
                    priority = priority,
                    item = item,
                    isDragging = isDragging,
                    dragHandle = dragHandle,
                    onEdit = { onEdit(item.id) },
                    onEditNote = { onEditNote(item.id) }
                )
            }
        }
    }
}

@Composable
private fun TodoRow(
    viewModel: FrogCasinoViewModel,
    priority: Priority,
    item: TodoItem,
    isDragging: Boolean,
    dragHandle: Modifier?,
    onEdit: () -> Unit,
    onEditNote: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val elevation by animateDpAsState(if (isDragging) 6.dp else 0.dp)
    Surface(
        color = if (isDragging) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background,
        shadowElevation = elevation
    ) {
        Column {
            when (item) {
                is TodoItem.Checkbox -> TodoCard(
                    priority = priority,
                    item = item,
                    dragHandle = dragHandle,
                    onCheckedChange = { checked ->
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.setChecked(priority, item.id, checked)
                    },
                    onEdit = onEdit,
                    onAction = { viewModel.onItemAction(priority, item.id, it) }
                )
                is TodoItem.Note -> NoteCard(
                    priority = priority,
                    item = item,
                    dragHandle = dragHandle,
                    onEdit = onEditNote,
                    onAction = { viewModel.onItemAction(priority, item.id, it) }
                )
            }
            HorizontalDivider()
        }
    }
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
