package dev.jodie.frogcasino.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.WeekStats
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.WeekState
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
    val loaded = week as? WeekState.Loaded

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
                title = { Text("Done This Week", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { viewModel.reloadAll() }) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Refresh Stats")
                    }
                }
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
                WeekState.Loading -> item {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is WeekState.Failed -> item {
                    ErrorCard(title = "Can't read the completed-todo archive", detail = state.reason)
                }
                is WeekState.Loaded -> {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            MetricCard(
                                label = "WEEK TOTAL",
                                value = state.stats.total,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                labelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                valueColor = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            MetricCard(
                                label = "BUSIEST DAY",
                                value = state.stats.busiestDayTotal,
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                labelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                valueColor = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    item {
                        ChartCard(
                            stats = state.stats,
                            today = state.today,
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
private fun MetricCard(
    label: String,
    value: Int,
    containerColor: Color,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = containerColor.copy(alpha = 0.5f)),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = labelColor
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "$value",
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor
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

private fun DrawScope.drawCentered(measurer: TextMeasurer, text: String, style: TextStyle, centerX: Float, bottom: Float) {
    val layout = measurer.measure(text, style)
    drawText(layout, topLeft = Offset(centerX - layout.size.width / 2f, bottom - layout.size.height))
}

@Composable
private fun WeeklyStackedBarChart(
    stats: WeekStats,
    today: LocalDate,
    selectedDate: LocalDate?,
    onSelectDate: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val days = stats.days
    val maxCount = max(stats.busiestDayTotal, 1)

    val onSurface = MaterialTheme.colorScheme.onSurface
    val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val primary = MaterialTheme.colorScheme.primary
    val textMeasurer = rememberTextMeasurer()
    val locale = LocalLocale.current.platformLocale

    Canvas(
        modifier = modifier.pointerInput(days) {
            detectTapGestures { offset ->
                val slotWidth = size.width / days.size.toFloat()
                onSelectDate(days[(offset.x / slotWidth).toInt().coerceIn(days.indices)].date)
            }
        }
    ) {
        val labelAreaHeight = 32.dp.toPx()
        val countAreaHeight = 24.dp.toPx()
        val chartAreaHeight = size.height - labelAreaHeight - countAreaHeight
        val chartBottom = size.height - labelAreaHeight

        val slotWidth = size.width / days.size
        val barWidth = slotWidth * 0.65f

        days.forEachIndexed { i, day ->
            val slotCenterX = i * slotWidth + slotWidth / 2f
            val barLeft = slotCenterX - barWidth / 2f
            val isToday = day.date == today
            val isSelected = day.date == selectedDate

            if (isSelected) {
                drawRoundRect(
                    color = primary.copy(alpha = 0.18f),
                    topLeft = Offset(i * slotWidth + 2.dp.toPx(), 0f),
                    size = Size(slotWidth - 4.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }

            // Stacked segments from bottom up: Urgent, Frog, Normal, Snail
            var currentY = chartBottom
            for (priority in Priority.entries) {
                val count = day.count(priority)
                if (count == 0) continue
                val segmentHeight = max(
                    count.toFloat() / maxCount * chartAreaHeight,
                    4.dp.toPx() // Minimum sliver
                )
                currentY -= segmentHeight
                drawRect(
                    color = priority.color,
                    topLeft = Offset(barLeft, currentY),
                    size = Size(barWidth, segmentHeight)
                )
            }

            if (day.total > 0) {
                drawCentered(
                    textMeasurer,
                    day.total.toString(),
                    TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = onSurface),
                    centerX = slotCenterX,
                    bottom = currentY - 2.dp.toPx()
                )
            }

            drawCentered(
                textMeasurer,
                day.date.dayOfWeek.getDisplayName(DateTextStyle.NARROW, locale),
                TextStyle(
                    fontSize = 12.sp,
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
                    color = when {
                        isToday -> primary
                        isSelected -> onSurface
                        else -> onSurfaceVariant
                    }
                ),
                centerX = slotCenterX,
                bottom = size.height - 6.dp.toPx()
            )

            if (isToday) {
                drawCircle(
                    color = primary,
                    radius = 3.dp.toPx(),
                    center = Offset(slotCenterX, size.height - 2.dp.toPx())
                )
            }
        }
    }
}
