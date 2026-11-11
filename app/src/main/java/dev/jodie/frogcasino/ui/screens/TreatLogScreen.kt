package dev.jodie.frogcasino.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Icecream
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.jodie.frogcasino.model.CsvDocument
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Purchase
import dev.jodie.frogcasino.model.TreatLogCsv
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)

/** Every treat bought, newest first, with how many frogpoints they came to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TreatLogScreen(log: Loadable<CsvDocument<Purchase>>, folder: File, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bought treats", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to treats")
                    }
                },
            )
        },
    ) { innerPadding ->
        CsvDocumentContent(log, TreatLogCsv, Modifier.padding(innerPadding)) { document ->
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                csvProblems(document)
                if (document.entries.isEmpty()) {
                    item {
                        EmptyListText(
                            "Nothing bought yet. Treats you buy are listed here, " +
                                "and saved in ${folder.path}/${TreatLogCsv.fileName}.",
                        )
                    }
                } else {
                    item {
                        LogSummary(document.entries.map { it.value.item })
                        HorizontalDivider()
                    }
                }
                // The file is oldest first, as it's appended to; the latest is the most interesting.
                items(document.entries.asReversed(), key = { "purchase ${it.index}" }) { (_, line) ->
                    PurchaseRow(line.item)
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun LogSummary(purchases: List<Purchase>) {
    // Summed as a BigInteger, so a hand-edited file with huge numbers can't overflow it.
    val total = purchases.sumOf { it.frogpoints.toBigInteger() }
    val count = if (purchases.size == 1) "1 treat" else "${purchases.size} treats"
    Text(
        text = "$count · ${COUNT.format(total)} frogpoints spent",
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(16.dp),
    )
}

@Composable
private fun PurchaseRow(purchase: Purchase) {
    val treat = purchase.treat
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EmojiThumbnail(treat.emoji, size = 40.dp, modifier = Modifier.padding(end = 16.dp)) {
            Icon(Icons.Outlined.Icecream, contentDescription = null, tint = MaterialTheme.colorScheme.outlineVariant)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text = treat.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // The frogpoints are what was paid then, which may differ from the price at today's rates.
            Text(
                text = "${purchase.date.format(DATE_FORMAT)} · ${treat.price.amountLabel()} · ${frogpoints(purchase.frogpoints)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
