package dev.jodie.frogcasino.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.repository.PointsLocation
import dev.jodie.frogcasino.repository.PointsState
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.SpinEvent
import dev.jodie.frogcasino.ui.theme.FrogGreen
import dev.jodie.frogcasino.ui.theme.PointerRed
import dev.jodie.frogcasino.ui.theme.color
import kotlin.math.cos
import kotlin.math.sin

private val SWEEP_DEGREES = 360f / WheelSegment.entries.size

// The pointer sits at the top of the wheel, which is 270° in canvas coordinates.
private const val POINTER_DEGREES = 270f
private const val SPIN_MILLIS = 3500

/** Rotation, in [0, 360), that puts the middle of [segment] under the pointer. */
private fun restAngle(segment: WheelSegment): Float =
    (POINTER_DEGREES - (segment.ordinal + 0.5f) * SWEEP_DEGREES).mod(360f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TwirlScreen(
    viewModel: FrogCasinoViewModel,
    modifier: Modifier = Modifier,
    onNavigateToTodos: () -> Unit = {}
) {
    val points by viewModel.points.collectAsStateWithLifecycle()
    val spinCredits by viewModel.spinCredits.collectAsStateWithLifecycle()
    val lastSpin by viewModel.lastSpin.collectAsStateWithLifecycle()
    val recentSpins by viewModel.recentSpins.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    var showEditPointsDialog by remember { mutableStateOf(false) }

    // The spin is committed to disk before the wheel moves; the animation only reveals it. A
    // spin that hasn't finished animating (the screen was left mid-spin) is simply replayed.
    var revealedSpinId by rememberSaveable { mutableStateOf<Long?>(null) }
    val unrevealed: SpinEvent? = lastSpin?.takeIf { it.id != revealedSpinId }
    val isSpinning = unrevealed != null
    val rotation = remember {
        Animatable(lastSpin?.takeIf { it.id == revealedSpinId }?.let { restAngle(it.result.segment) } ?: 0f)
    }

    LaunchedEffect(unrevealed?.id) {
        val spin = unrevealed ?: return@LaunchedEffect
        val current = rotation.value
        val fullTurns = (5..8).random() * 360f
        val remainder = (restAngle(spin.result.segment) - current).mod(360f)
        rotation.animateTo(
            targetValue = current + fullTurns + remainder,
            animationSpec = tween(durationMillis = SPIN_MILLIS, easing = FastOutSlowInEasing)
        )
        revealedSpinId = spin.id
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    val loaded = points as? PointsState.Loaded
    val canSpin = loaded != null && spinCredits > 0 && !isSpinning
    // Don't give the result away while the wheel is still turning.
    val shownTotal = loaded?.let { it.total - (unrevealed?.result?.segment?.points ?: 0) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Twirl", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { viewModel.reloadPoints() }) {
                        Icon(imageVector = Icons.Default.Refresh, contentDescription = "Reload Total")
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
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                PointsCard(points, shownTotal, onEdit = { showEditPointsDialog = true })
            }

            item {
                Box(
                    modifier = Modifier
                        .size(280.dp)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Wheel(
                        rotationDegrees = { rotation.value },
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .clickable(enabled = canSpin) { viewModel.spin() }
                    )

                    // Pointer at the top
                    Canvas(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .size(32.dp, 28.dp)
                    ) {
                        val path = Path().apply {
                            moveTo(size.width / 2f, size.height) // tip pointing down
                            lineTo(0f, 0f)
                            lineTo(size.width, 0f)
                            close()
                        }
                        drawPath(path, color = PointerRed)
                        drawPath(path, color = Color.White, style = Stroke(width = 2.dp.toPx()))
                    }
                }
            }

            lastSpin?.takeIf { !isSpinning }?.let { spin ->
                item {
                    SpinResultCard(spin, onNavigateToTodos)
                }
            }

            item {
                Button(
                    onClick = { viewModel.spin() },
                    enabled = canSpin,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(imageVector = Icons.Default.Casino, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = when {
                            isSpinning -> "SPINNING..."
                            spinCredits > 0 -> "SPIN WHEEL ($spinCredits)"
                            else -> "NO SPINS"
                        },
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (spinCredits == 0 && !isSpinning) {
                    Text(
                        text = "Complete an Urgent or Frog todo to earn a spin.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }

            // The spin still turning is left out so the history doesn't spoil it either.
            val shownSpins = recentSpins.filter { it.id != unrevealed?.id }
            if (shownSpins.isNotEmpty()) {
                item {
                    Text(
                        text = "Recent Spins",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                    )
                }

                items(shownSpins, key = { it.id }) { spin ->
                    RecentSpinRow(spin)
                }
            }
        }
    }

    if (showEditPointsDialog) {
        EditPointsDialog(
            initial = loaded?.total,
            onDismiss = { showEditPointsDialog = false },
            onSave = {
                viewModel.setPoints(it)
                showEditPointsDialog = false
            }
        )
    }
}

@Composable
private fun PointsCard(points: PointsState, shownTotal: Long?, onEdit: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "🐸",
                    fontSize = 32.sp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = shownTotal?.toString() ?: "–",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onEdit,
                    enabled = points != PointsState.Loading,
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Edit points",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = "TOTAL FROGPOINTS",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                letterSpacing = 1.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            when (points) {
                PointsState.Loading -> {}
                is PointsState.Loaded -> Text(
                    text = "Backing file: ${points.location.describe()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                is PointsState.Unreadable -> ErrorCard(
                    title = "Can't read ${points.location.describe()}",
                    detail = "${points.reason}\nSpins are disabled so the file isn't overwritten. " +
                            "Fix the file, or set a total with the edit button.",
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

private fun PointsLocation.describe(): String = when (this) {
    PointsLocation.LOCAL -> TwirlRepository.FILE_NAME
    PointsLocation.PARENT -> "../${TwirlRepository.FILE_NAME}"
}

/** [rotationDegrees] is read during drawing, so a spin redraws the wheel without recomposing it. */
@Composable
private fun Wheel(rotationDegrees: () -> Float, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
    val labels = remember(textMeasurer) {
        WheelSegment.entries.map { textMeasurer.measure(it.points.toString(), labelStyle) }
    }

    Canvas(modifier = modifier) {
        val diameter = size.minDimension
        val radius = diameter / 2f
        val topLeft = Offset(center.x - radius, center.y - radius)

        rotate(rotationDegrees(), pivot = center) {
            WheelSegment.entries.forEachIndexed { index, segment ->
                drawArc(
                    color = segment.color,
                    startAngle = index * SWEEP_DEGREES,
                    sweepAngle = SWEEP_DEGREES,
                    useCenter = true,
                    size = Size(diameter, diameter),
                    topLeft = topLeft
                )
            }

            labels.forEachIndexed { index, label ->
                val midAngle = Math.toRadians(((index + 0.5f) * SWEEP_DEGREES).toDouble())
                val labelRadius = radius * 0.65f
                drawText(
                    textLayoutResult = label,
                    topLeft = Offset(
                        x = center.x + labelRadius * cos(midAngle).toFloat() - label.size.width / 2f,
                        y = center.y + labelRadius * sin(midAngle).toFloat() - label.size.height / 2f
                    )
                )
            }

            drawCircle(
                color = Color.Black.copy(alpha = 0.2f),
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Center hub
        drawCircle(color = FrogGreen, radius = 10.dp.toPx(), center = center)
        drawCircle(color = Color.White, radius = 3.dp.toPx(), center = center)
    }
}

@Composable
private fun SpinResultCard(spin: SpinEvent, onNavigateToTodos: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "🎉", fontSize = 28.sp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Won +${spin.result.segment.points} frogpoints!",
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "New total: ${spin.result.newTotal} points",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            FilledTonalButton(
                onClick = onNavigateToTodos,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Back to Todos")
            }
        }
    }
}

@Composable
private fun RecentSpinRow(spin: SpinEvent) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        ),
        shape = RoundedCornerShape(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(spin.result.segment.color)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "+${spin.result.segment.points} frogpoints",
                    fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                text = "Total: ${spin.result.newTotal}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditPointsDialog(initial: Long?, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var input by remember { mutableStateOf(initial?.toString().orEmpty()) }
    // Save stays disabled until the field holds a number, so it can never fall back to zero.
    val parsed = input.toLongOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Frogpoints Total") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                label = { Text("Frogpoints") },
                singleLine = true,
                isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { parsed?.let(onSave) },
                enabled = parsed != null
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
