package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarToday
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jodie.frogcasino.model.BudgetDocument
import dev.jodie.frogcasino.model.BudgetEntry
import dev.jodie.frogcasino.model.BudgetLine
import dev.jodie.frogcasino.model.Category
import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.ui.BudgetViewModel
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private val DOLLARS: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

private fun dollars(amount: BigDecimal): String = DOLLARS.format(amount)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetScreen(viewModel: BudgetViewModel = viewModel()) {
    val document by viewModel.document.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    var adding by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    // The file may have been changed by a sync client while the app was away.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.reload() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            val result = snackbarHostState.showSnackbar(
                message = message.text,
                actionLabel = message.undo?.let { "Undo" },
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) message.undo?.let(viewModel::undoDelete)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Budget", fontWeight = FontWeight.Bold) }) },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = { BalanceBar((document as? Loadable.Loaded)?.value?.balance) },
        floatingActionButton = {
            // Adding is only safe once the file has been read, so it can't be overwritten.
            if (document is Loadable.Loaded) {
                FloatingActionButton(onClick = { adding = true }, containerColor = MaterialTheme.colorScheme.primary) {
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
                    emptyText = "No entries yet. They're saved in ${folder.path}/${BudgetDocument.FILE_NAME}.",
                    onDelete = viewModel::delete,
                )
            }
        }
    }

    if (adding) {
        val categories = (document as? Loadable.Loaded)?.value?.categories.orEmpty()
        AddEntryDialog(
            categories = categories,
            onDismiss = { adding = false },
            onAdd = {
                viewModel.add(it)
                adding = false
            },
        )
    }
}

@Composable
private fun EntryList(document: BudgetDocument, emptyText: String, onDelete: (BudgetLine.Entry, Int) -> Unit) {
    // Newest first; entries on the same day keep the file's order, latest added on top.
    val entries = document.lines.withIndex()
        .mapNotNull { (index, line) -> (line as? BudgetLine.Entry)?.let { index to it } }
        .sortedWith(compareByDescending<Pair<Int, BudgetLine.Entry>> { it.second.entry.date }.thenByDescending { it.first })
    val problems = document.problems

    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
        items(problems, key = { "problem ${it.first}" }) { (lineNumber, line) ->
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                ErrorCard(title = "Line $lineNumber is skipped: ${line.reason}", detail = line.raw)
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
        items(entries, key = { "entry ${it.first}" }) { (index, line) ->
            EntryRow(line.entry, onDelete = { onDelete(line, index) })
            HorizontalDivider()
        }
    }
}

@Composable
private fun EntryRow(entry: BudgetEntry, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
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

@Composable
private fun BalanceBar(balance: BigDecimal?) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.navigationBarsPadding().padding(vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Balance", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = balance?.let(::dollars) ?: "–",
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = if (balance != null && balance.signum() < 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

private enum class Direction(val label: String) { SPENT("Spent"), RECEIVED("Received") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddEntryDialog(categories: List<Category>, onDismiss: () -> Unit, onAdd: (BudgetEntry) -> Unit) {
    var description by rememberSaveable { mutableStateOf("") }
    var amountText by rememberSaveable { mutableStateOf("") }
    var direction by rememberSaveable { mutableStateOf(Direction.SPENT) }
    var epochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var categoryText by rememberSaveable { mutableStateOf("") }
    var pickingDate by rememberSaveable { mutableStateOf(false) }

    val date = LocalDate.ofEpochDay(epochDay)
    // Typed as a size; whether it was spent or received is chosen separately.
    val amount = Cents.parse(amountText)?.takeIf { it.isPositive }

    ConfirmDialog(
        title = "New entry",
        confirmLabel = "Add",
        confirmEnabled = amount != null && description.isNotBlank(),
        onDismiss = onDismiss,
        onConfirm = {
            if (amount != null) {
                val signed = if (direction == Direction.SPENT) -amount else amount
                onAdd(BudgetEntry.of(date, description, signed, Category.of(categoryText)))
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
                        epochDay = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()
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
    val suggestions = categories.filter { it.name.contains(value.trim(), ignoreCase = true) && it.name != value.trim() }

    ExposedDropdownMenuBox(expanded = expanded && suggestions.isNotEmpty(), onExpandedChange = { expanded = it }) {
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
        ExposedDropdownMenu(expanded = expanded && suggestions.isNotEmpty(), onDismissRequest = { expanded = false }) {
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
