package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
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

/** Folds line breaks into spaces, keeping the cursor where it was. */
private fun TextFieldBuffer.foldLineBreaks() {
    // From the end, so the ranges still to be replaced keep their positions.
    LINE_BREAK.findAll(asCharSequence()).toList().asReversed().forEach { replace(it.range.first, it.range.last + 1, " ") }
}

private val FoldLineBreaks = InputTransformation { foldLineBreaks() }

// These use TextFieldState rather than a String: a String text field focuses before it moves the
// cursor to the tap, so the first tap into scrolled text jumped back up to the cursor.

@Composable
private fun rememberFocusOnOpen(): FocusRequester {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    return focusRequester
}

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
                leadingIcon = { EmojiIcon(priority.icon, size = 16.sp) },
                label = { Text(priority.displayName, fontSize = 12.sp) }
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
    val state = rememberTextFieldState()
    val text = state.text.toString()
    var selectedPriority by rememberSaveable { mutableStateOf(defaultPriority) }
    var isNote by rememberSaveable { mutableStateOf(false) }
    val focusRequester = rememberFocusOnOpen()

    fun submit() {
        if (text.isBlank()) return
        if (isNote) onAddNote(selectedPriority, text) else onAddTodo(selectedPriority, text)
    }

    ConfirmDialog(
        title = if (isNote) "Add Note / Text" else "Add Todo",
        confirmLabel = if (isNote) "Add Note" else "Add Task",
        confirmEnabled = text.isNotBlank(),
        onConfirm = ::submit,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !isNote,
                    onClick = {
                        isNote = false
                        state.edit { foldLineBreaks() }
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
                state = state,
                inputTransformation = if (isNote) null else FoldLineBreaks,
                label = { Text(if (isNote) "Note content" else "Task description") },
                placeholder = { Text(if (isNote) "e.g. Reference notes or details" else "e.g. eat the frog") },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = if (isNote) 6 else 3),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (isNote) ImeAction.Default else ImeAction.Done,
                    capitalization = KeyboardCapitalization.Sentences
                ),
                onKeyboardAction = { if (!isNote) submit() }
            )
            Spacer(modifier = Modifier.height(16.dp))
            PriorityChips(selectedPriority, onSelect = { selectedPriority = it })
        }
    }
}

@Composable
fun EditTodoDialog(
    initialText: String,
    priority: Priority,
    onDismiss: () -> Unit,
    onSave: (String, Priority) -> Unit
) {
    val state = rememberTextFieldState(initialText)
    val text = state.text.toString()
    var selectedPriority by rememberSaveable { mutableStateOf(priority) }
    val focusRequester = rememberFocusOnOpen()

    fun submit() {
        if (text.isNotBlank()) onSave(text, selectedPriority)
    }

    ConfirmDialog(
        title = "Edit Task",
        confirmLabel = "Save",
        confirmEnabled = text.isNotBlank(),
        onConfirm = ::submit,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                state = state,
                inputTransformation = FoldLineBreaks,
                label = { Text("Task description") },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4),
                keyboardOptions = KeyboardOptions(
                    imeAction = ImeAction.Done,
                    capitalization = KeyboardCapitalization.Sentences
                ),
                onKeyboardAction = { submit() }
            )
            Spacer(modifier = Modifier.height(16.dp))
            PriorityChips(selectedPriority, onSelect = { selectedPriority = it })
        }
    }
}

@Composable
fun EditNoteDialog(
    initialText: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    val state = rememberTextFieldState(initialText)
    val focusRequester = rememberFocusOnOpen()

    ConfirmDialog(
        title = "Edit Note",
        confirmLabel = "Save",
        onConfirm = { onSave(state.text.toString()) },
        onDismiss = onDismiss,
        // A note can be long, so a stray tap outside the dialog doesn't throw the edit away.
        properties = DialogProperties(dismissOnClickOutside = false),
    ) {
        OutlinedTextField(
            state = state,
            label = { Text("Note content") },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 10),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
        )
    }
}
