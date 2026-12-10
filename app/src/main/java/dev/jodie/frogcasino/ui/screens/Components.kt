package dev.jodie.frogcasino.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import dev.jodie.frogcasino.R
import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.CsvSchema
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Priority

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenScaffold(title: String, content: @Composable (PaddingValues) -> Unit) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold) }) },
        content = content,
    )
}

/** A chip-shaped label. Unlike a chip it isn't a button, so it isn't announced as one. */
@Composable
fun Pill(text: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontSize = 12.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
fun ErrorCard(title: String, detail: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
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

@Composable
fun ConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmEnabled: Boolean = true,
    properties: DialogProperties = DialogProperties(),
    content: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = properties,
        title = { Text(title) },
        text = content,
        confirmButton = {
            Button(onClick = onConfirm, enabled = confirmEnabled) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * [problem] as a row that takes its own space, so it pushes the content down instead of covering
 * anything that could be tapped.
 */
@Composable
fun ProblemRow(problem: String?, onDismiss: () -> Unit) {
    problem ?: return
    Surface(color = MaterialTheme.colorScheme.errorContainer, contentColor = MaterialTheme.colorScheme.onErrorContainer) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(imageVector = Icons.Default.ErrorOutline, contentDescription = null)
            Spacer(modifier = Modifier.width(12.dp))
            Text(text = problem, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onDismiss) {
                Icon(imageVector = Icons.Default.Close, contentDescription = "Dismiss")
            }
        }
    }
}

/** Always shown, and disabled when there is nothing to undo, so nothing moves when it becomes available. */
@Composable
fun UndoButton(enabled: Boolean, onUndo: () -> Unit) {
    IconButton(onClick = onUndo, enabled = enabled) {
        Icon(imageVector = Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo delete")
    }
}

/** Each line of [document] that couldn't be read, as an error card. */
fun LazyListScope.csvProblems(document: CsvDocument<*>) {
    items(document.problems, key = { "problem ${it.index}" }) { (index, line) ->
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
            ErrorCard(title = "Line ${index + 1} is skipped: ${line.reason}", detail = line.raw)
        }
    }
}

/** What a list shows while it has nothing in it. */
@Composable
fun EmptyListText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(24.dp),
    )
}

/** A spinner while [state] loads, an error if [schema]'s file can't be read, and [content] once it is. */
@Composable
fun <T> CsvDocumentContent(
    state: Loadable<CsvDocument<T>>,
    schema: CsvSchema<T>,
    modifier: Modifier = Modifier,
    content: @Composable (CsvDocument<T>) -> Unit,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            Loadable.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            is Loadable.Failed -> Box(modifier = Modifier.padding(16.dp)) {
                ErrorCard(title = "Can't read ${schema.fileName}", detail = state.reason)
            }
            is Loadable.Loaded -> content(state.value)
        }
    }
}

/** One of [options], as a row of segmented buttons. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <E> ChoiceRow(options: List<E>, selected: E, label: (E) -> String, onSelect: (E) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, option ->
            SegmentedButton(
                selected = selected == option,
                onClick = { onSelect(option) },
                shape = SegmentedButtonDefaults.itemShape(index, options.size),
            ) { Text(label(option)) }
        }
    }
}

/**
 * One of the app's emoji, drawn from its own vector copy rather than the system emoji font, so
 * it keeps its look whatever Android ships. Sized in sp, like the emoji text it replaces, so it
 * grows with the font size setting. Decorative: whatever it sits on carries the description.
 */
@Composable
fun EmojiIcon(@DrawableRes id: Int, size: TextUnit, modifier: Modifier = Modifier) {
    Image(
        painter = painterResource(id),
        contentDescription = null,
        modifier = modifier.size(with(LocalDensity.current) { size.toDp() })
    )
}

@get:DrawableRes
val Priority.icon: Int
    get() = when (this) {
        Priority.URGENT -> R.drawable.emoji_police_car_light
        Priority.FROG -> R.drawable.emoji_frog
        Priority.NORMAL -> R.drawable.emoji_check_box_with_check
        Priority.SNAIL -> R.drawable.emoji_snail
    }
