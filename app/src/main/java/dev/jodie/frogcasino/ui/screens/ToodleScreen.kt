package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.ItemId
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.MoveDirection
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.TodoItem
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.ui.FrogCasinoViewModel

// The add button's 56dp plus its 16dp margin above and below, so the last row can scroll clear of it.
private val FAB_CLEARANCE = 88.dp

private val EditingSaver = Saver<ItemId?, String>(save = { it?.value }, restore = ::ItemId)

@Composable
fun ToodleScreen(viewModel: FrogCasinoViewModel, priority: Priority, onAdd: () -> Unit) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val state = lists.getValue(priority)

    val haptic = LocalHapticFeedback.current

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
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = FAB_CLEARANCE)
                ) {
                    itemsIndexed(document.items, key = { _, item -> item.id.value }) { index, item ->
                        if (index > 0) HorizontalDivider()
                        val canMoveUp = document.canMove(item.id, MoveDirection.UP)
                        val canMoveDown = document.canMove(item.id, MoveDirection.DOWN)
                        when (item) {
                            is TodoItem.Checkbox -> TodoCard(
                                priority = priority,
                                item = item,
                                canMoveUp = canMoveUp,
                                canMoveDown = canMoveDown,
                                onCheckedChange = { checked ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    viewModel.setChecked(priority, item.id, checked)
                                },
                                onEdit = { editing = item.id },
                                onAction = { viewModel.onItemAction(priority, item.id, it) }
                            )
                            is TodoItem.Note -> NoteCard(
                                priority = priority,
                                item = item,
                                canMoveUp = canMoveUp,
                                canMoveDown = canMoveDown,
                                onEdit = { editingNote = item.id },
                                onAction = { viewModel.onItemAction(priority, item.id, it) }
                            )
                        }
                    }
                }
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
