package dev.jodie.frogcasino.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.theme.PointerRed
import dev.jodie.frogcasino.ui.theme.color
import kotlin.math.cos
import kotlin.math.sin

private val SWEEP_DEGREES = 360f / WheelSegment.entries.size

// The pointer sits at the top of the wheel, which is 270° in canvas coordinates.
private const val POINTER_DEGREES = 270f
private const val SPIN_MILLIS = 3500

private val WHEEL_DIAMETER = 200.dp

// Shows the label of the segment under the pointer but stops short of its neighbours'.
private val VISIBLE_HEIGHT = 56.dp

/** The wheel's outline, for a wheel as wide as the bounds whose top edge is at the top of them. */
private val WheelShape = GenericShape { size, _ ->
    val radius = size.width / 2f
    addOval(Rect(center = Offset(radius, radius), radius = radius))
}

private fun restAngle(segment: WheelSegment): Float =
    (POINTER_DEGREES - (segment.ordinal + 0.5f) * SWEEP_DEGREES).mod(360f)

@Composable
fun TwirlBar(viewModel: FrogCasinoViewModel) {
    val points by viewModel.points.collectAsStateWithLifecycle()
    val shownPoints by viewModel.shownPoints.collectAsStateWithLifecycle()
    val spin by viewModel.spin.collectAsStateWithLifecycle()
    val doneToday by viewModel.doneToday.collectAsStateWithLifecycle()

    val haptic = LocalHapticFeedback.current
    var showEditPointsDialog by rememberSaveable { mutableStateOf(false) }

    val rotation = remember { Animatable(viewModel.lastSegment?.let(::restAngle) ?: 0f) }

    // A new spin cancels this and starts again from wherever the wheel is.
    LaunchedEffect(spin) {
        val current = spin ?: return@LaunchedEffect
        val from = rotation.value
        val fullTurns = (5..8).random() * 360f
        val remainder = (restAngle(current.segment) - from).mod(360f)
        rotation.animateTo(
            targetValue = from + fullTurns + remainder,
            animationSpec = tween(durationMillis = SPIN_MILLIS, easing = FastOutSlowInEasing)
        )
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        viewModel.spinStopped(current)
    }

    val pointsUnreadable = points is Loadable.Failed

    Surface(tonalElevation = 3.dp) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, top = 8.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Counter(
                value = "🐸 ${shownPoints.valueOrNull ?: "–"}",
                label = if (pointsUnreadable) "can't read" else "frogpoints",
                isError = pointsUnreadable,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(enabled = points != Loadable.Loading, onClickLabel = "Edit frogpoints") {
                        showEditPointsDialog = true
                    }
            )

            Box(modifier = Modifier.size(WHEEL_DIAMETER, VISIBLE_HEIGHT)) {
                Wheel(
                    rotationDegrees = { rotation.value },
                    modifier = Modifier
                        .fillMaxSize()
                        // Both: the wheel is drawn whole, and the shape alone doesn't cut off its bottom.
                        .clipToBounds()
                        .clip(WheelShape)
                        .semantics { contentDescription = "Prize wheel" }
                )

                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .size(22.dp, 20.dp)
                ) {
                    val path = Path().apply {
                        moveTo(size.width / 2f, size.height)
                        lineTo(0f, 0f)
                        lineTo(size.width, 0f)
                        close()
                    }
                    drawPath(path, color = PointerRed)
                    drawPath(path, color = Color.White, style = Stroke(width = 2.dp.toPx()))
                }
            }

            Counter(
                value = "⭐ $doneToday",
                label = "done today",
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showEditPointsDialog) {
        EditPointsDialog(
            points = points,
            onDismiss = { showEditPointsDialog = false },
            onSave = {
                viewModel.setPoints(it)
                showEditPointsDialog = false
            }
        )
    }
}

@Composable
private fun Counter(value: String, label: String, modifier: Modifier = Modifier, isError: Boolean = false) {
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val style = MaterialTheme.typography.titleLarge
        // Shrinks rather than wrapping, since a wrapped value would lose its number to maxLines.
        Text(
            text = value,
            style = style,
            fontWeight = FontWeight.ExtraBold,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

/**
 * Draws a wheel as wide as the canvas, with its top edge at the top of it.
 *
 * [rotationDegrees] is read during drawing, so a spin redraws the wheel without recomposing it.
 */
@Composable
private fun Wheel(rotationDegrees: () -> Float, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
    val labels = remember(textMeasurer) {
        WheelSegment.entries.map { textMeasurer.measure(it.points.toString(), labelStyle) }
    }

    Canvas(modifier = modifier) {
        val diameter = size.width
        val radius = diameter / 2f
        val center = Offset(radius, radius)

        rotate(rotationDegrees(), pivot = center) {
            WheelSegment.entries.forEachIndexed { index, segment ->
                drawArc(
                    color = segment.color,
                    startAngle = index * SWEEP_DEGREES,
                    sweepAngle = SWEEP_DEGREES,
                    useCenter = true,
                    size = Size(diameter, diameter),
                    topLeft = Offset.Zero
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
    }
}

@Composable
private fun EditPointsDialog(points: Loadable<Long>, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var input by rememberSaveable { mutableStateOf(points.valueOrNull?.toString().orEmpty()) }
    val parsed = input.toLongOrNull()

    ConfirmDialog(
        title = "Edit Frogpoints Total",
        confirmLabel = "Save",
        confirmEnabled = parsed != null,
        onConfirm = { parsed?.let(onSave) },
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (points is Loadable.Failed) {
                ErrorCard(
                    title = "Can't read ${TwirlRepository.FILE_NAME}",
                    detail = "${points.reason}\nWins aren't added until then, so the file isn't overwritten. " +
                            "Fix the file, or set a total here."
                )
            }
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter { ch -> ch.isDigit() } },
                label = { Text("Frogpoints") },
                singleLine = true,
                isError = parsed == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
