package dev.jodie.frogcasino.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Edit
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
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.SpinResult
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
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
    modifier: Modifier = Modifier
) {
    val points by viewModel.points.collectAsStateWithLifecycle()
    val spinCredits by viewModel.spinCredits.collectAsStateWithLifecycle()
    val lastSpin by viewModel.lastSpin.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    var showEditPointsDialog by rememberSaveable { mutableStateOf(false) }

    // The segment the wheel is turning towards. The win is only saved once it stops, so a spin
    // that is abandoned by leaving the screen costs nothing.
    var spinningTo by remember { mutableStateOf<WheelSegment?>(null) }
    val isSpinning = spinningTo != null
    val rotation = remember { Animatable(lastSpin?.let { restAngle(it.segment) } ?: 0f) }

    LaunchedEffect(spinningTo) {
        val segment = spinningTo ?: return@LaunchedEffect
        val current = rotation.value
        val fullTurns = (5..8).random() * 360f
        val remainder = (restAngle(segment) - current).mod(360f)
        rotation.animateTo(
            targetValue = current + fullTurns + remainder,
            animationSpec = tween(durationMillis = SPIN_MILLIS, easing = FastOutSlowInEasing)
        )
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        // Waited for, so the spin it spends is gone before another can be started.
        viewModel.spin(segment).join()
        spinningTo = null
    }

    val total = points.valueOrNull
    val canSpin = total != null && spinCredits > 0 && !isSpinning
    val startSpin = { spinningTo = WheelSegment.entries.random() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text("Twirl", fontWeight = FontWeight.Bold) }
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
                PointsCard(points, onEdit = { showEditPointsDialog = true })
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
                            .clickable(enabled = canSpin, onClick = startSpin)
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
                    SpinResultCard(spin)
                }
            }

            item {
                Button(
                    onClick = startSpin,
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
        }
    }

    if (showEditPointsDialog) {
        EditPointsDialog(
            initial = total,
            onDismiss = { showEditPointsDialog = false },
            onSave = {
                viewModel.setPoints(it)
                showEditPointsDialog = false
            }
        )
    }
}

@Composable
private fun PointsCard(points: Loadable<Long>, onEdit: () -> Unit) {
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
                    text = points.valueOrNull?.toString() ?: "–",
                    fontSize = 44.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = onEdit,
                    enabled = points != Loadable.Loading,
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
            if (points is Loadable.Failed) {
                ErrorCard(
                    title = "Can't read ${TwirlRepository.FILE_NAME}",
                    detail = "${points.reason}\nSpins are disabled so the file isn't overwritten. " +
                            "Fix the file, or set a total with the edit button.",
                    modifier = Modifier.padding(top = 12.dp)
                )
            }
        }
    }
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
private fun SpinResultCard(spin: SpinResult) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = "🎉", fontSize = 28.sp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Won +${spin.segment.points} frogpoints!",
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "New total: ${spin.newTotal} points",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
        }
    }
}

@Composable
private fun EditPointsDialog(initial: Long?, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var input by rememberSaveable { mutableStateOf(initial?.toString().orEmpty()) }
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
