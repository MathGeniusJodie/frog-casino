package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.outlined.AddReaction
import androidx.compose.material.icons.outlined.Icecream
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.emoji2.emojipicker.EmojiPickerView
import dev.jodie.frogcasino.model.Emoji
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.jodie.frogcasino.model.Cents
import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.CsvLine
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Price
import dev.jodie.frogcasino.model.Treat
import dev.jodie.frogcasino.model.TreatsCsv
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.ui.TreatsViewModel
import java.text.NumberFormat
import java.util.Locale

internal val COUNT: NumberFormat = NumberFormat.getIntegerInstance(Locale.US)

internal fun frogpoints(points: Long): String = if (points == 1L) "1 frogpoint" else "${COUNT.format(points)} frogpoints"

/** Such as `1 h 30 min`. */
private fun duration(minutes: Long): String = when {
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0L -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

/** What a treat is, such as `$12.50` or `1 h 30 min`. */
internal fun Price.amountLabel(): String = when (this) {
    is Price.Money -> dollars(amount.toBigDecimal())
    is Price.Time -> duration(minutes)
}

/** What a treat costs, such as `$12.50 · 125 frogpoints`. */
private fun Price.label(): String = "${amountLabel()} · ${frogpoints(frogpoints)}"

/** What a dialog is open for. [index] is where [line] was in the file when it was tapped. */
private sealed interface TreatDialog {
    data object New : TreatDialog

    data class Edit(val index: Int, val line: CsvLine.Entry<Treat>) : TreatDialog

    data class Buy(val index: Int, val line: CsvLine.Entry<Treat>) : TreatDialog
}

/** A treat is saved as its index and line, and parsed again when restored. */
private val TreatDialogSaver = Saver<TreatDialog?, ArrayList<Any>>(
    save = { dialog ->
        when (dialog) {
            null -> null
            TreatDialog.New -> arrayListOf()
            is TreatDialog.Edit -> arrayListOf(false, dialog.index, dialog.line.raw)
            is TreatDialog.Buy -> arrayListOf(true, dialog.index, dialog.line.raw)
        }
    },
    restore = { saved ->
        if (saved.isEmpty()) {
            TreatDialog.New
        } else {
            val index = saved[1] as Int
            TreatsCsv.parseEntry(saved[2] as String)?.let {
                if (saved[0] as Boolean) TreatDialog.Buy(index, it) else TreatDialog.Edit(index, it)
            }
        }
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreatsScreen(viewModel: TreatsViewModel = viewModel()) {
    val document by viewModel.treats.document.collectAsStateWithLifecycle()
    val points by viewModel.points.collectAsStateWithLifecycle()
    val folder by viewModel.folder.collectAsStateWithLifecycle()
    val problem by viewModel.treats.problem.collectAsStateWithLifecycle()
    val lastDeleted by viewModel.treats.lastDeleted.collectAsStateWithLifecycle()
    var dialog by rememberSaveable(stateSaver = TreatDialogSaver) { mutableStateOf<TreatDialog?>(null) }
    var showingLog by rememberSaveable { mutableStateOf(false) }

    if (showingLog) {
        val log by viewModel.log.collectAsStateWithLifecycle()
        TreatLogScreen(log, folder, onBack = { showingLog = false })
        return
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Treats", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { showingLog = true }) {
                            Icon(Icons.Outlined.History, contentDescription = "Bought treats")
                        }
                        UndoButton(enabled = lastDeleted != null, onUndo = viewModel.treats::undoDelete)
                    },
                )
                ProblemRow(problem, onDismiss = viewModel.treats::dismissProblem)
            }
        },
        bottomBar = { PointsBar(points) },
        floatingActionButton = {
            // Adding is only safe once the file has been read, so it can't be overwritten.
            if (document is Loadable.Loaded) {
                FloatingActionButton(onClick = { dialog = TreatDialog.New }, containerColor = MaterialTheme.colorScheme.primary) {
                    Icon(Icons.Default.Add, contentDescription = "Add treat")
                }
            }
        },
    ) { innerPadding ->
        CsvDocumentContent(document, TreatsCsv, Modifier.padding(innerPadding)) { loaded ->
            TreatList(
                document = loaded,
                points = points.valueOrNull,
                emptyText = "No treats yet. Add something you'd like to buy, or time to spend on something fun. " +
                    "They're saved in ${folder.path}/${TreatsCsv.fileName}.",
                onBuy = { index, line -> dialog = TreatDialog.Buy(index, line) },
                onEdit = { index, line -> dialog = TreatDialog.Edit(index, line) },
                onDelete = viewModel.treats::delete,
            )
        }
    }

    when (val open = dialog) {
        null -> {}
        is TreatDialog.Buy -> BuyDialog(
            treat = open.line.item,
            points = points.valueOrNull,
            onDismiss = { dialog = null },
            onBuy = { keep ->
                viewModel.buy(open.line, open.index, keep)
                dialog = null
            },
        )
        TreatDialog.New, is TreatDialog.Edit -> TreatEditor(
            initial = (open as? TreatDialog.Edit)?.line?.item,
            onDismiss = { dialog = null },
            onSave = { treat ->
                when (open) {
                    is TreatDialog.Edit -> viewModel.treats.update(open.line, open.index, treat)
                    else -> viewModel.treats.add(treat)
                }
                dialog = null
            },
        )
    }
}

@Composable
private fun TreatList(
    document: CsvDocument<Treat>,
    points: Long?,
    emptyText: String,
    onBuy: (Int, CsvLine.Entry<Treat>) -> Unit,
    onEdit: (Int, CsvLine.Entry<Treat>) -> Unit,
    onDelete: (CsvLine.Entry<Treat>, Int) -> Unit,
) {
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 88.dp)) {
        csvProblems(document)
        if (document.entries.isEmpty()) {
            item { EmptyListText(emptyText) }
        }
        // In the file's order, so the list reads like the wishlist it was written as.
        items(document.entries, key = { "treat ${it.index}" }) { (index, line) ->
            TreatRow(
                treat = line.item,
                points = points,
                onBuy = { onBuy(index, line) },
                onEdit = { onEdit(index, line) },
                onDelete = { onDelete(line, index) },
            )
            HorizontalDivider()
        }
    }
}

@Composable
private fun TreatRow(treat: Treat, points: Long?, onBuy: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val cost = treat.price.frogpoints
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClickLabel = "Buy", onClick = onBuy, onLongClickLabel = "Edit", onLongClick = onEdit)
            .padding(start = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A faint placeholder keeps the names lined up whether or not a treat has an emoji.
        EmojiThumbnail(treat.emoji, size = 40.dp, modifier = Modifier.padding(end = 16.dp)) {
            Icon(Icons.Outlined.Icecream, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = treat.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = treat.price.label(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            // How close the points are to paying for it, until they do.
            if (points != null && points < cost) {
                LinearProgressIndicator(
                    progress = { points.coerceAtLeast(0).toFloat() / cost },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Outlined.Delete, contentDescription = "Delete ${treat.name}")
        }
    }
}

@Composable
private fun PointsBar(points: Loadable<Long>) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Frogpoints to spend", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = when (points) {
                    Loadable.Loading -> "–"
                    is Loadable.Failed -> "can't read"
                    is Loadable.Loaded -> COUNT.format(points.value)
                },
                style = MaterialTheme.typography.displayMedium,
                fontWeight = FontWeight.Bold,
                color = if (points is Loadable.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "\$1 is ${frogpoints(Price.FROGPOINTS_PER_DOLLAR)}, 1 minute is ${frogpoints(Price.FROGPOINTS_PER_MINUTE)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** [points] is null while the total can't be read, which leaves nothing to buy with. */
@Composable
private fun BuyDialog(treat: Treat, points: Long?, onDismiss: () -> Unit, onBuy: (keep: Boolean) -> Unit) {
    // Time is usually a treat to have again; a purchase usually isn't.
    var keep by rememberSaveable { mutableStateOf(treat.price is Price.Time) }
    val cost = treat.price.frogpoints

    ConfirmDialog(
        title = "Buy ${treat.name}?",
        confirmLabel = "Buy",
        confirmEnabled = points != null && points >= cost,
        onDismiss = onDismiss,
        onConfirm = { onBuy(keep) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = when (treat.price) {
                    is Price.Money -> "This spends ${frogpoints(cost)} on ${treat.price.amountLabel()}. You then buy it yourself."
                    is Price.Time -> "This spends ${frogpoints(cost)} on ${treat.price.amountLabel()} of it. Enjoy!"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = when {
                    points == null -> "The frogpoints total can't be read."
                    points >= cost -> "You'll have ${frogpoints(points - cost)} left."
                    else -> "You need ${frogpoints(cost - points)} more."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (points != null && points >= cost) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(value = keep, onValueChange = { keep = it }, role = Role.Checkbox),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = keep, onCheckedChange = null)
                Text("Keep it on the list to buy again", modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

private enum class Currency(val label: String) { MONEY("Dollars"), TIME("Minutes") }

/** Adds a new treat, or edits [initial] if there is one. */
@Composable
private fun TreatEditor(initial: Treat?, onDismiss: () -> Unit, onSave: (Treat) -> Unit) {
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var emoji by rememberSaveable(stateSaver = EmojiSaver) { mutableStateOf(initial?.emoji) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var currency by rememberSaveable { mutableStateOf(if (initial?.price is Price.Time) Currency.TIME else Currency.MONEY) }
    var amountText by rememberSaveable {
        mutableStateOf(
            when (val price = initial?.price) {
                null -> ""
                is Price.Money -> price.amount.toString()
                is Price.Time -> price.minutes.toString()
            }
        )
    }

    val price = when (currency) {
        Currency.MONEY -> Cents.parse(amountText)?.let(Price.Money::of)
        Currency.TIME -> amountText.trim().toLongOrNull()?.let(Price.Time::of)
    }
    val treat = price?.let { Treat.of(name, it, emoji) }

    ConfirmDialog(
        title = if (initial == null) "New treat" else "Edit treat",
        confirmLabel = if (initial == null) "Add" else "Save",
        confirmEnabled = treat != null,
        onDismiss = onDismiss,
        onConfirm = { treat?.let(onSave) },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    onClick = { picking = true },
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .size(56.dp)
                        .semantics { contentDescription = if (emoji == null) "Pick an emoji" else "Emoji $emoji, tap to change" },
                ) {
                    EmojiThumbnail(emoji, size = 56.dp) { Icon(Icons.Outlined.AddReaction, contentDescription = null) }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Treat") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                )
            }
            ChoiceRow(Currency.entries, currency, label = Currency::label, onSelect = { currency = it })
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text(if (currency == Currency.MONEY) "Price" else "Minutes") },
                prefix = if (currency == Currency.MONEY) ({ Text("$") }) else null,
                supportingText = price?.let { { Text("Costs ${frogpoints(it.frogpoints)}") } },
                singleLine = true,
                isError = amountText.isNotBlank() && price == null,
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (currency == Currency.MONEY) KeyboardType.Decimal else KeyboardType.Number,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (picking) {
        EmojiPickerDialog(
            canRemove = emoji != null,
            onDismiss = { picking = false },
            onPick = {
                emoji = it
                picking = false
            },
        )
    }
}

private val EmojiSaver = Saver<Emoji?, String>(save = { it?.text }, restore = Emoji::of)

/** [emoji] drawn to fill a [size] square, or [placeholder] when there isn't one. */
@Composable
internal fun EmojiThumbnail(emoji: Emoji?, size: Dp, modifier: Modifier = Modifier, placeholder: @Composable () -> Unit) {
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        if (emoji == null) {
            placeholder()
        } else {
            // Sized to the square rather than the font scale, so it never spills out.
            Text(emoji.text, fontSize = with(LocalDensity.current) { (size * 0.7f).toSp() })
        }
    }
}

/** AndroidX's emoji picker, which brings categories, recent picks and skin tones. [onPick] gets null for no emoji. */
@Composable
private fun EmojiPickerDialog(canRemove: Boolean, onDismiss: () -> Unit, onPick: (Emoji?) -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = MaterialTheme.shapes.extraLarge, tonalElevation = 6.dp) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    "Pick an emoji",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                )
                AndroidView(
                    factory = { context ->
                        EmojiPickerView(context).apply {
                            setOnEmojiPickedListener { item -> Emoji.of(item.emoji)?.let { onPick(it) } }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    if (canRemove) TextButton(onClick = { onPick(null) }) { Text("No emoji") }
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                }
            }
        }
    }
}
