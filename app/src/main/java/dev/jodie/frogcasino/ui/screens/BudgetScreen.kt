package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Category
import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.ConfProblem
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.RecurringBudget
import dev.jodie.frogcasino.model.RecurringFile
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.ui.BudgetViewModel
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val DOLLARS: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private fun dollars(amount: BigDecimal): String = DOLLARS.format(amount)

/** What the entry dialog is open for. */
private sealed interface EntryEditor {
    data object New : EntryEditor

    /** [index] is where [line] was in the file when it was tapped. */
    data class Existing(val index: Int, val line: BudgetLine.Entry) : EntryEditor
}

/** An existing entry is saved as its index and line, and parsed again when restored. */
private val EntryEditorSaver = Saver<EntryEditor?, ArrayList<Any>>(
    save = { editor ->
        when (editor) {
            null -> null
            EntryEditor.New -> arrayListOf()
            is EntryEditor.Existing -> arrayListOf(editor.index, editor.line.raw)
        }
    },
    restore = { saved ->
        if (saved.isEmpty()) {
            EntryEditor.New
        } else {
            (BudgetDocument.parseLine(saved[1] as String) as? BudgetLine.Entry)?.let { EntryEditor.Existing(saved[0] as Int, it) }
        }
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(viewModel: BudgetViewModel = viewModel()) {
    val document by viewModel.document.collectAsStateWithLifecycle()
    val recurring by viewModel.recurring.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    var editor by rememberSaveable(stateSaver = EntryEditorSaver) { mutableStateOf<EntryEditor?>(null) }
    var editingRecurring by rememberSaveable { mutableStateOf(false) }
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val lastDeleted by viewModel.lastDeleted.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Budget", fontWeight = FontWeight.Bold) },
                    actions = {
                        UndoButton(enabled = lastDeleted != null, onUndo = viewModel::undoDelete)
                        // Like adding, only once the file has been read, so saving can't overwrite it unseen.
                        IconButton(onClick = { editingRecurring = true }, enabled = recurring is Loadable.Loaded) {
                            Icon(Icons.Default.EventRepeat, contentDescription = "Edit recurring expenses")
                        }
                    },
                )
                ProblemRow(problem, onDismiss = viewModel::dismissProblem)
            }
        },
        bottomBar = { BalanceBar(document.valueOrNull?.balance, recurring.valueOrNull?.budget) },
        floatingActionButton = {
            // Adding is only safe once the file has been read, so it can't be overwritten.
            if (document is Loadable.Loaded) {
                FloatingActionButton(onClick = { editor = EntryEditor.New }, containerColor = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Default.Add, contentDescription = "Add entry")
                }
            }
        },
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (val state = document) {
                Loadable.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                is Loadable.Failed -> Box(modifier = Modifier.padding(16.dp)) {
                    ErrorCard(title = "Can't read ${BudgetDocument.FILE_NAME}", detail = state.reason)
                }
                is Loadable.Loaded -> EntryList(
                    document = state.value,
                    recurring = recurring,
                    emptyText = "No entries yet. They're saved in ${folder.path}/${BudgetDocument.FILE_NAME}.",
                    onEdit = { index, line -> editor = EntryEditor.Existing(index, line) },
                    onDelete = viewModel::delete,
                )
            }
        }
    }

    recurring.valueOrNull?.takeIf { editingRecurring }?.let { file ->
        RecurringDialog(
            file = file,
            onDismiss = { editingRecurring = false },
            onSave = { text ->
                viewModel.saveRecurring(file, text)
                editingRecurring = false
            },
        )
    }

    editor?.let { open ->
        EntryDialog(
            initial = (open as? EntryEditor.Existing)?.line?.entry,
            categories = document.valueOrNull?.categories.orEmpty(),
            onDismiss = { editor = null },
            onSave = { entry ->
                when (open) {
                    EntryEditor.New -> viewModel.add(entry)
                    is EntryEditor.Existing -> viewModel.update(open.line, open.index, entry)
                }
                editor = null
            },
        )
    }
}

@Composable
private fun EntryList(
    document: BudgetDocument,
    recurring: Loadable<RecurringFile>,
    emptyText: String,
    onEdit: (Int, BudgetLine.Entry) -> Unit,
    onDelete: (BudgetLine.Entry, Int) -> Unit,
) {
    // Newest first; entries on the same day keep the file's order, latest added on top.
    val entries = remember(document) {
        document.entries.sortedWith(compareByDescending<IndexedValue<BudgetLine.Entry>> { it.value.entry.date }.thenByDescending { it.index })
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
        when (recurring) {
            is Loadable.Failed -> item(key = "recurring failed") {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ErrorCard(title = "Can't read ${RecurringBudget.FILE_NAME}", detail = recurring.reason)
                }
            }
            is Loadable.Loaded -> items(recurring.value.budget.problems, key = { "conf problem ${it.line}" }) { problem: ConfProblem ->
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    ErrorCard(title = "${RecurringBudget.FILE_NAME} line ${problem.line} is skipped: ${problem.reason}", detail = problem.raw)
                }
            }
            Loadable.Loading -> {}
        }
        items(document.problems, key = { "problem ${it.index}" }) { (index, line) ->
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                ErrorCard(title = "Line ${index + 1} is skipped: ${line.reason}", detail = line.raw)
            }
        }
        if (entries.isEmpty()) {
            item {
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
        items(entries, key = { "entry ${it.index}" }) { (index, line) ->
            EntryRow(line.entry, onEdit = { onEdit(index, line) }, onDelete = { onDelete(line, index) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun EntryRow(entry: BudgetEntry, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = "Edit", onClick = onEdit)
            .padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = entry.description.ifEmpty { "(no description)" },
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = entry.date.format(DATE_FORMAT),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                entry.category?.let { Pill(it.name) }
            }
        }
        Text(
            text = dollars(entry.amount.toBigDecimal()),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (entry.amount.isPositive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 12.dp),
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = "Delete ${entry.description}")
        }
    }
}

/** The time now, updated every second while shown. */
@Composable
private fun currentTime(): Instant {
    val now by produceState(Instant.now()) {
        while (true) {
            delay(1_000)
            value = Instant.now()
        }
    }
    return now
}

/** [logged] is the total of `budget.csv`; the recurring expenses spent so far are taken off it. Unknown until both are read. */
@Composable
private fun BalanceBar(logged: BigDecimal?, recurring: RecurringBudget?) {
    val now = currentTime()
    val zone = ZoneId.systemDefault()
    val balance = if (logged != null && recurring != null) logged - recurring.spentBy(now, zone) else null
    val monthly = recurring?.current(now.atZone(zone).toLocalDate())?.monthly
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Balance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = balance?.let(::dollars) ?: "–",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = if (balance != null && balance.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            if (monthly != null && monthly.signum() != 0) {
                Text(
                    text = "Recurring ${dollars(monthly)}/month",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Edits `budget.conf` as plain text. [file] is kept as it was when opened, so the save can tell if it changed since. */
@Composable
private fun RecurringDialog(file: RecurringFile, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by rememberSaveable { mutableStateOf(file.editableText) }
    val problems = remember(text) { RecurringBudget.parse(text).problems }

    ConfirmDialog(title = "Recurring expenses", confirmLabel = "Save", onDismiss = onDismiss, onConfirm = { onSave(text) }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp, max = 420.dp),
            )
            problems.firstOrNull()?.let {
                Text(
                    text = "Line ${it.line} will be skipped: ${it.reason}" + if (problems.size > 1) " (and ${problems.size - 1} more)" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private enum class Direction(val label: String) { SPENT("Spent"), RECEIVED("Received") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
/** Adds a new entry, or edits [initial] if there is one. */
private fun EntryDialog(initial: BudgetEntry?, categories: List<Category>, onDismiss: () -> Unit, onSave: (BudgetEntry) -> Unit) {
    var description by rememberSaveable { mutableStateOf(initial?.description.orEmpty()) }
    var amountText by rememberSaveable { mutableStateOf(initial?.amount?.absolute?.toString().orEmpty()) }
    var direction by rememberSaveable {
        mutableStateOf(if (initial != null && initial.amount.isPositive) Direction.RECEIVED else Direction.SPENT)
    }
    var date by rememberSaveable { mutableStateOf(initial?.date ?: LocalDate.now()) }
    var categoryText by rememberSaveable { mutableStateOf(initial?.category?.name.orEmpty()) }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    // Typed as a size; whether it was spent or received is chosen separately.
    val amount = Cents.parse(amountText)?.takeIf { it.isPositive }

    ConfirmDialog(
        title = if (initial == null) "New entry" else "Edit entry",
        confirmLabel = if (initial == null) "Add" else "Save",
        confirmEnabled = amount != null && description.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            if (amount != null) {
                val signed = if (direction == Direction.SPENT) -amount else amount
                onSave(BudgetEntry.of(date, description, signed, Category.of(categoryText)))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                Direction.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = direction == option,
                        onClick = { direction = option },
                        shape = SegmentedButtonDefaults.itemShape(index, Direction.entries.size),
                    ) { Text(option.label) }
                }
            }
            OutlinedTextField(
                value = description,
                onValueChange = { description = it },
                label = { Text("Description") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text("Amount") },
                prefix = { Text("$") },
                singleLine = true,
                isError = amountText.isNotBlank() && amount == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            CategoryField(value = categoryText, onValueChange = { categoryText = it }, categories = categories)
            OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CalendarToday, contentDescription = null)
                Text(date.format(DATE_FORMAT), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }

    if (pickingDate) {
        // The picker works in UTC milliseconds.
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
                    }
                    pickingDate = false
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { pickingDate = false }) { Text("Cancel") } },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** Free text, suggesting the categories already in the file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryField(value: String, onValueChange: (String) -> Unit, categories: List<Category>) {
    var expanded by remember { mutableStateOf(false) }
    val typed = value.trim()
    val suggestions = categories.filter { it.name.contains(typed, ignoreCase = true) && it.name != typed }
    val showMenu = expanded && suggestions.isNotEmpty()

    ExposedDropdownMenuBox(expanded = showMenu, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                onValueChange(it)
                expanded = true
            },
            label = { Text("Category (optional)") },
            singleLine = true,
            trailingIcon = { if (categories.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = showMenu, onDismissRequest = { expanded = false }) {
            suggestions.forEach { category ->
                DropdownMenuItem(
                    text = { Text(category.name) },
                    onClick = {
                        onValueChange(category.name)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}
