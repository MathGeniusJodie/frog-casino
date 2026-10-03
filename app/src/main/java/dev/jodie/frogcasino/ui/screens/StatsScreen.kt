package dev.jodie.frogcasino.ui.screens

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.repository.DayStats
import dev.jodie.frogcasino.repository.StatsRepository
import dev.jodie.frogcasino.ui.theme.*
import java.time.format.DateTimeFormatter
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
    repository: StatsRepository,
    modifier: Modifier = Modifier
) {
    val weekStats by repository.weekStats.collectAsState()
    var selectedDayIndex by remember { mutableIntStateOf(-1) }

    val monthDayFormatter = DateTimeFormatter.ofPattern("MMM d")
    val fullDateFormatter = DateTimeFormatter.ofPattern("EEEE, MMM d, yyyy")

    // Auto-refresh stats when entering screen
    LaunchedEffect(Unit) {
        repository.refreshWeekStats()
    }

    // Default selection to today if within the week
    LaunchedEffect(weekStats) {
        val todayIdx = weekStats?.days?.indexOfFirst { it.isToday } ?: -1
        if (todayIdx != -1) {
            selectedDayIndex = todayIdx
        } else if (selectedDayIndex == -1 && (weekStats?.days?.isNotEmpty() == true)) {
            selectedDayIndex = 0
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Done This Week", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { repository.refreshWeekStats() }) {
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
            // Week Navigation Header
            item {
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
                        IconButton(onClick = { repository.previousWeek() }) {
                            Icon(Icons.Default.ChevronLeft, contentDescription = "Previous Week")
                        }

                        val dateRangeText = weekStats?.let {
                            val start = it.weekStartDate.format(monthDayFormatter)
                            val end = it.weekEndDate.format(monthDayFormatter)
                            "$start – $end"
                        } ?: ""

                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = dateRangeText,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Weekly Completion Chart",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        IconButton(onClick = { repository.nextWeek() }) {
                            Icon(Icons.Default.ChevronRight, contentDescription = "Next Week")
                        }
                    }
                }
            }

            // Summary Metric Cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        ),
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
                                text = "${weekStats?.totalCompleted ?: 0}",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    Card(
                        modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f)
                        ),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "BUSIEST DAY",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${weekStats?.maxDayCount ?: 0}",
                                fontSize = 28.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
            }

            // The Stacked Bar Graph
            item {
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

                        // Custom Bar Graph Canvas
                        weekStats?.let { stats ->
                            WeeklyStackedBarChart(
                                weekStats = stats,
                                selectedDayIndex = selectedDayIndex,
                                onSelectDay = { selectedDayIndex = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(200.dp)
                            )
                        }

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

            // Selected Day Details Header
            val selectedDay = weekStats?.days?.getOrNull(selectedDayIndex)
            if (selectedDay != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = selectedDay.date.format(fullDateFormatter),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        AssistChip(
                            onClick = { },
                            label = { Text("${selectedDay.totalCount} completed") }
                        )
                    }
                }

                // Completed tasks list for selected day
                if (selectedDay.totalCount == 0) {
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
                } else {
                    for (priority in Priority.entries) {
                        val items = selectedDay.completedItemsByPriority[priority] ?: emptyList()
                        if (items.isEmpty()) continue

                        items(items) { taskText ->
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
                    }
                }
            }
        }
    }
}

@Composable
fun WeeklyStackedBarChart(
    weekStats: dev.jodie.frogcasino.repository.WeekStats,
    selectedDayIndex: Int,
    onSelectDay: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val days = weekStats.days
    val maxCount = max(weekStats.maxDayCount, 1)

    val onSurfaceArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val onSurfaceVariantArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val primaryColor = MaterialTheme.colorScheme.primary
    val primaryArgb = primaryColor.toArgb()

    Canvas(
        modifier = modifier.pointerInput(days) {
            detectTapGestures { offset ->
                val slotWidth = size.width / 7f
                val tappedIndex = (offset.x / slotWidth).toInt().coerceIn(0, 6)
                onSelectDay(tappedIndex)
            }
        }
    ) {
        val width = size.width
        val height = size.height

        val labelAreaHeight = 32.dp.toPx()
        val countAreaHeight = 24.dp.toPx()
        val chartAreaHeight = height - labelAreaHeight - countAreaHeight
        val chartBottom = height - labelAreaHeight

        val slotWidth = width / 7f
        val barWidth = slotWidth * 0.65f

        val textPaint = Paint().apply {
            color = onSurfaceVariantArgb
            textSize = 32f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }

        val countPaint = Paint().apply {
            color = onSurfaceArgb
            textSize = 28f
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            isAntiAlias = true
        }

        for (i in days.indices) {
            val day = days[i]
            val slotCenterX = i * slotWidth + slotWidth / 2f
            val barLeft = slotCenterX - barWidth / 2f

            // Highlight selected day column background
            if (i == selectedDayIndex) {
                drawRoundRect(
                    color = primaryColor.copy(alpha = 0.18f),
                    topLeft = Offset(i * slotWidth + 2.dp.toPx(), 0f),
                    size = Size(slotWidth - 4.dp.toPx(), height),
                    cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                )
            }

            // Draw stacked segments from bottom up: Urgent, Frog, Normal, Snail
            var currentY = chartBottom
            val counts = day.countsByPriority

            for (priority in Priority.entries) {
                val count = counts[priority] ?: 0
                if (count > 0) {
                    val segHeight = max(
                        (count.toFloat() / maxCount.toFloat()) * chartAreaHeight,
                        4.dp.toPx() // Minimum sliver
                    )
                    val segTop = currentY - segHeight

                    drawRect(
                        color = priority.color,
                        topLeft = Offset(barLeft, segTop),
                        size = Size(barWidth, segHeight)
                    )
                    currentY = segTop
                }
            }

            // Draw total count above bar if > 0
            if (day.totalCount > 0) {
                drawContext.canvas.nativeCanvas.drawText(
                    day.totalCount.toString(),
                    slotCenterX,
                    currentY - 6.dp.toPx(),
                    countPaint
                )
            }

            // Draw weekday label (S, M, T, W, T, F, S)
            textPaint.isFakeBoldText = day.isToday || i == selectedDayIndex
            textPaint.color = if (day.isToday) {
                primaryArgb
            } else if (i == selectedDayIndex) {
                onSurfaceArgb
            } else {
                onSurfaceVariantArgb
            }

            drawContext.canvas.nativeCanvas.drawText(
                day.dayInitial,
                slotCenterX,
                height - 8.dp.toPx(),
                textPaint
            )

            // Today dot indicator
            if (day.isToday) {
                drawCircle(
                    color = primaryColor,
                    radius = 3.dp.toPx(),
                    center = Offset(slotCenterX, height - 2.dp.toPx())
                )
            }
        }
    }
}
