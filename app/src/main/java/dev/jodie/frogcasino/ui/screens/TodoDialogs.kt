package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import dev.jodie.frogcasino.model.Priority

// A todo is one line in its file, so line breaks from a paste are folded into spaces as typed.
private val LINE_BREAK = Regex("""\R""")

@Composable
private fun PriorityChips(selected: Priority, onSelect: (Priority) -> Unit) {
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
                selected = selected == priority,
                onClick = { onSelect(priority) },
                label = { Text("${priority.emoji} ${priority.displayName}", fontSize = 12.sp) }
            )
        }
    }
}

@Composable
fun AddTodoDialog(
    defaultPriority: Priority,
    onDismiss: () -> Unit,
    onAddTodo: (Priority, String) -> Unit,
    onAddNote: (Priority, String) -> Unit
) {
    // Saveable, so rotating the screen doesn't throw away what has been typed.
    var text by rememberSaveable { mutableStateOf("") }
    var selectedPriority by rememberSaveable { mutableStateOf(defaultPriority) }
    var isNote by rememberSaveable { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    fun submit() {
        if (text.isBlank()) return
        if (isNote) onAddNote(selectedPriority, text) else onAddTodo(selectedPriority, text)
    }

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
                        onClick = {
                            isNote = false
                            text = text.replace(LINE_BREAK, " ")
                        },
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
                    onValueChange = { text = if (isNote) it else it.replace(LINE_BREAK, " ") },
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
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                Spacer(modifier = Modifier.height(16.dp))
                PriorityChips(selectedPriority, onSelect = { selectedPriority = it })
            }
        },
        confirmButton = {
            Button(
                onClick = ::submit,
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
    var text by rememberSaveable { mutableStateOf(initialText) }
    var selectedPriority by rememberSaveable { mutableStateOf(priority) }
    val focusRequester = remember { FocusRequester() }

    fun submit() {
        if (text.isNotBlank()) onSave(text, selectedPriority)
    }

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
                    onValueChange = { text = it.replace(LINE_BREAK, " ") },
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
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                Spacer(modifier = Modifier.height(16.dp))
                PriorityChips(selectedPriority, onSelect = { selectedPriority = it })
            }
        },
        confirmButton = {
            Button(
                onClick = ::submit,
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

@Composable
fun EditNoteDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var text by rememberSaveable { mutableStateOf(initialText) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        // A note can be long, so a stray tap outside the dialog doesn't throw the edit away.
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text("Edit Note") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text("Note content") },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                minLines = 2,
                maxLines = 10,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )
        },
        confirmButton = {
            Button(onClick = { onSave(text) }) {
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
