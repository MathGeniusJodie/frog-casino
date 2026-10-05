package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.theme.color
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as DateTextStyle
import kotlin.math.max

private val MONTH_DAY = DateTimeFormatter.ofPattern("MMM d")
private val FULL_DATE = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    viewModel: FrogCasinoViewModel,
    modifier: Modifier = Modifier
) {
    val week by viewModel.week.collectAsStateWithLifecycle()
    val loaded = week.valueOrNull

    // A day picked by tapping; it only applies to the week it belongs to.
    var pickedDate by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val selectedDay: DayStats? = loaded?.stats?.let { stats ->
        val fallback = if (loaded.isCurrentWeek) loaded.today else stats.start
        stats.days.find { it.date == pickedDate } ?: stats.days.find { it.date == fallback }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Done This Week", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                WeekNavigation(
                    stats = loaded?.stats,
                    canGoForward = loaded?.isCurrentWeek == false,
                    onPrevious = viewModel::previousWeek,
                    onNext = viewModel::nextWeek
                )
            }

            when (val state = week) {
                Loadable.Loading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is Loadable.Failed -> item {
                    ErrorCard(title = "Can't read the completed-todo archive", detail = state.reason)
                }
                is Loadable.Loaded -> {
                    item {
                        WeekTotalCard(state.value.stats.total)
                    }

                    item {
                        ChartCard(
                            stats = state.value.stats,
                            today = state.value.today,
                            selectedDate = selectedDay?.date,
                            onSelectDate = { pickedDate = it }
                        )
                    }

                    if (selectedDay != null) {
                        dayDetails(selectedDay)
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.dayDetails(day: DayStats) {
    item {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = day.date.format(FULL_DATE),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            AssistChip(
                onClick = { },
                label = { Text("${day.total} completed") }
            )
        }
    }

    if (day.total == 0) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
                )
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No completed tasks recorded for this day.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    for (priority in Priority.entries) {
        items(day.completed[priority].orEmpty()) { taskText ->
            CompletedTaskRow(priority, taskText)
        }
    }
}

@Composable
private fun WeekNavigation(stats: WeekStats?, canGoForward: Boolean, onPrevious: () -> Unit, onNext: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = onPrevious) {
                Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Week")
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stats?.let { "${it.start.format(MONTH_DAY)} – ${it.end.format(MONTH_DAY)}" }.orEmpty(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Weekly Completion Chart",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(onClick = onNext, enabled = canGoForward) {
                Icon(Icons.Default.ChevronRight, contentDescription = "Next Week")
            }
        }
    }
}

@Composable
private fun WeekTotalCard(total: Int) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "WEEK TOTAL",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$total",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ChartCard(stats: WeekStats, today: LocalDate, selectedDate: LocalDate?, onSelectDate: (LocalDate) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Text(
                text = "COMPLETED TODOS BY PRIORITY",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            WeeklyStackedBarChart(
                stats = stats,
                today = today,
                selectedDate = selectedDate,
                onSelectDate = onSelectDate,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Priority Legend matching cozyui order (Urgent, Frog, Normal, Snail)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                Priority.entries.forEach { priority ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(priority.color)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = priority.displayName,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompletedTaskRow(priority: Priority, taskText: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.CheckCircle,
                contentDescription = null,
                tint = priority.color,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = taskText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                color = priority.color.copy(alpha = 0.15f),
                shape = RoundedCornerShape(4.dp)
            ) {
                Text(
                    text = priority.displayName,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = priority.color,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun WeeklyStackedBarChart(
    stats: WeekStats,
    today: LocalDate,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val maxCount = max(stats.busiestDayTotal, 1)
    val primary = MaterialTheme.colorScheme.primary
    val locale = LocalLocale.current.platformLocale

    Row(modifier = modifier) {
        for (day in stats.days) {
            val isToday = day.date == today
            val isSelected = day.date == selectedDate

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(horizontal = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isSelected) primary.copy(alpha = 0.18f) else Color.Transparent)
                    .clickable { onSelectDate(day.date) },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // The bar's share of the height is its share of the busiest day's total.
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(0.65f),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val headroom = maxCount - day.total
                    if (headroom > 0) Spacer(modifier = Modifier.weight(headroom.toFloat()))
                    if (day.total > 0) {
                        Text(text = day.total.toString(), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    // Stacked from the bottom up: Urgent, Frog, Normal, Snail
                    for (priority in Priority.entries.reversed()) {
                        val count = day.count(priority)
                        if (count == 0) continue
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(count.toFloat())
                                .background(priority.color)
                        )
                    }
                }

                Text(
                    text = day.date.dayOfWeek.getDisplayName(DateTextStyle.NARROW, locale),
                    fontSize = 12.sp,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isToday -> primary
                        isSelected -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Box(
                    modifier = Modifier
                        .padding(bottom = 2.dp)
                        .size(6.dp)
                        .background(if (isToday) primary else Color.Transparent, CircleShape)
                )
            }
        }
    }
}
