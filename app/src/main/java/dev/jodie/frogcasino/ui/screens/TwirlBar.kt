package dev.jodie.frogcasino.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import dev.jodie.frogcasino.R
import dev.jodie.frogcasino.model.Loadable
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.model.valueOrNull
import dev.jodie.frogcasino.repository.TwirlRepository
import dev.jodie.frogcasino.ui.FrogCasinoViewModel
import dev.jodie.frogcasino.ui.theme.PointerRed
import dev.jodie.frogcasino.ui.theme.color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val SWEEP_DEGREES = 360f / WheelSegment.entries.size

// The pointer sits at the top of the wheel, which is 270° in canvas coordinates.
private const val POINTER_DEGREES = 270f
private const val SPIN_MILLIS = 3500

/** The wheel is pulled back this far before it's thrown. */
private const val WIND_UP_DEGREES = 14f
private const val WIND_UP_MILLIS = 260

private val WHEEL_DIAMETER = 200.dp

/** How long after the wheel stops a reached target is celebrated, so the two don't land as one. */
private const val TARGET_AFTER_SPIN_MILLIS = 900L

// Shows the label of the segment under the pointer but stops short of its neighbours'.
private val VISIBLE_HEIGHT = 56.dp

/** The wheel's outline, for a wheel as wide as the bounds whose top edge is at the top of them. */
private val WheelShape = GenericShape { size, _ ->
    val radius = size.width / 2f
    addOval(Rect(center = Offset(radius, radius), radius = radius))
}

private fun restAngle(segment: WheelSegment): Float =
    (POINTER_DEGREES - (segment.ordinal + 0.5f) * SWEEP_DEGREES).mod(360f)

/** Counts the slice edges that have passed the pointer, so it changes each time one does. */
private fun edgeIndex(rotationDegrees: Float): Int =
    floor((rotationDegrees - POINTER_DEGREES) / SWEEP_DEGREES).toInt()

/**
 * How hard an edge hits the pointer, from slice edges passing per second. Fast ticks blur into a
 * soft buzz, and the last slow ones land crisp.
 */
private fun tickStrength(edgesPerSecond: Float): Float =
    1f - 0.65f * ((edgesPerSecond - 2f) / 20f).coerceIn(0f, 1f)

@Composable
fun TwirlBar(viewModel: FrogCasinoViewModel, confetti: ConfettiState) {
    val points by viewModel.points.collectAsStateWithLifecycle()
    val shownPoints by viewModel.shownPoints.collectAsStateWithLifecycle()
    val spin by viewModel.spin.collectAsStateWithLifecycle()
    val todayProgress by viewModel.todayProgress.collectAsStateWithLifecycle()
    val targetReached by viewModel.targetReached.collectAsStateWithLifecycle()

    val haptics = rememberWheelHaptics()
    val scope = rememberCoroutineScope()
    var showEditPointsDialog by rememberSaveable { mutableStateOf(false) }

    val rotation = remember { Animatable(viewModel.lastSegment?.let(::restAngle) ?: 0f) }
    /** The pointer bends like a flapper as edges pass it, and springs back. */
    val pointerTilt = remember { Animatable(0f) }
    val winnerGlow = remember { Animatable(0f) }
    /** The part of the last win the frogpoints counter hasn't counted up to yet. */
    val countUp = remember { Animatable(0f) }
    // Only recomposes when the shown number changes, not every frame of the count.
    val countedUp by remember { derivedStateOf { countUp.value.roundToLong() } }
    val counterScale = remember { Animatable(1f) }
    var pointerTip by remember { mutableStateOf(Offset.Zero) }
    var starCenter by remember { mutableStateOf(Offset.Zero) }
    val starScale = remember { Animatable(1f) }
    val starTurn = remember { Animatable(0f) }

    LaunchedEffect(targetReached) {
        val reached = targetReached ?: return@LaunchedEffect
        // The todo that reached the target may have spun the wheel too; its win goes first.
        if (viewModel.spin.value != null) {
            viewModel.spin.first { it == null }
            delay(TARGET_AFTER_SPIN_MILLIS)
        }
        haptics.targetReached()
        confetti.celebrateTarget(starCenter)
        launch {
            starScale.animateTo(1.8f, tween(durationMillis = 160))
            starScale.animateTo(1f, spring(dampingRatio = 0.3f, stiffness = Spring.StiffnessLow))
        }
        starTurn.snapTo(0f)
        starTurn.animateTo(360f, tween(durationMillis = 700, easing = FastOutSlowInEasing))
        viewModel.targetCelebrated(reached)
    }

    // A new spin cancels this and starts again from wherever the wheel is.
    LaunchedEffect(spin) {
        val current = spin ?: return@LaunchedEffect
        // A spin replaced mid-celebration shows its win straight away, like the counter does.
        countUp.snapTo(0f)
        winnerGlow.snapTo(0f)

        var lastEdge = edgeIndex(rotation.value)
        val tickOnEdges: Animatable<Float, AnimationVector1D>.() -> Unit = {
            val edge = edgeIndex(value)
            if (edge != lastEdge) {
                lastEdge = edge
                val edgesPerSecond = abs(velocity) / SWEEP_DEGREES
                haptics.tick(tickStrength(edgesPerSecond))
                // An edge moving clockwise pushes the tip right, which is a negative rotation.
                val tilt = -sign(velocity) * (10f + (edgesPerSecond * 1.5f).coerceAtMost(18f))
                scope.launch {
                    pointerTilt.snapTo(tilt)
                    pointerTilt.animateTo(0f, spring(dampingRatio = 0.3f, stiffness = Spring.StiffnessMedium))
                }
            }
        }

        rotation.animateTo(
            targetValue = rotation.value - WIND_UP_DEGREES,
            animationSpec = tween(durationMillis = WIND_UP_MILLIS, easing = FastOutSlowInEasing),
            block = tickOnEdges
        )
        val from = rotation.value
        val fullTurns = (5..8).random() * 360f
        val remainder = (restAngle(current.segment) - from).mod(360f)
        rotation.animateTo(
            targetValue = from + fullTurns + remainder,
            animationSpec = tween(durationMillis = SPIN_MILLIS, easing = FastOutSlowInEasing),
            block = tickOnEdges
        )

        val won = current.segment
        haptics.win(won)
        confetti.celebrate(won, pointerTip)
        // Set before the win is shown, so the counter never flashes the new total.
        countUp.snapTo(won.points.toFloat())
        // Outlives this effect, which restarts once the spin is cleared.
        scope.launch {
            winnerGlow.animateTo(0f, keyframes {
                durationMillis = 1000
                0.75f at 80
                0f at 300
                0.75f at 420
                0f at 1000
            })
        }
        scope.launch {
            counterScale.animateTo(1.3f, tween(durationMillis = 110))
            counterScale.animateTo(1f, spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessLow))
        }
        scope.launch {
            countUp.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = (400 + won.points * 8).toInt(), easing = LinearOutSlowInEasing)
            )
        }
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
                icon = R.drawable.emoji_frog,
                value = "${shownPoints.valueOrNull?.let { it - countedUp } ?: "–"}",
                valueScale = { counterScale.value },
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
                    winnerGlow = { winnerGlow.value },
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
                        .onGloballyPositioned {
                            pointerTip = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height.toFloat())
                        }
                        .graphicsLayer {
                            rotationZ = pointerTilt.value
                            transformOrigin = TransformOrigin(0.5f, 0f)
                        }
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

            val reachedTarget = todayProgress?.reachedTarget == true
            Counter(
                // Lights up once today reaches its target.
                icon = if (reachedTarget) R.drawable.emoji_glowing_star else R.drawable.emoji_star,
                value = "${todayProgress?.done ?: 0}",
                label = if (reachedTarget) "target hit!" else "done today",
                iconModifier = Modifier
                    .onGloballyPositioned {
                        starCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }
                    .graphicsLayer {
                        scaleX = starScale.value
                        scaleY = starScale.value
                        rotationZ = starTurn.value
                    },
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
private fun Counter(
    @DrawableRes icon: Int,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    iconModifier: Modifier = Modifier,
    isError: Boolean = false,
    valueScale: () -> Float = { 1f },
) {
    Column(
        modifier = modifier.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val style = MaterialTheme.typography.titleLarge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.graphicsLayer {
                val scale = valueScale()
                scaleX = scale
                scaleY = scale
            }
        ) {
            EmojiIcon(icon, size = style.fontSize, modifier = iconModifier)
            Spacer(modifier = Modifier.width(6.dp))
            // Shrinks rather than wrapping, since a wrapped value would lose its number to maxLines.
            Text(
                text = value,
                style = style,
                fontWeight = FontWeight.ExtraBold,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                autoSize = TextAutoSize.StepBased(maxFontSize = style.fontSize),
                modifier = Modifier.weight(1f, fill = false)
            )
        }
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
 * [rotationDegrees] and [winnerGlow] are read during drawing, so animating them redraws the wheel
 * without recomposing it. [winnerGlow] lights up the slice under the pointer, from 0 to 1.
 */
@Composable
private fun Wheel(
    rotationDegrees: () -> Float,
    winnerGlow: () -> Float,
    modifier: Modifier = Modifier,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
    val labels = remember(textMeasurer) {
        WheelSegment.entries.map { textMeasurer.measure(it.points.toString(), labelStyle) }
    }

    Canvas(modifier = modifier) {
        val diameter = size.width
        val radius = diameter / 2f
        val center = Offset(radius, radius)

        val rotation = rotationDegrees()
        rotate(rotation, pivot = center) {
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

            val glow = winnerGlow()
            if (glow > 0f) {
                val underPointer = floor((POINTER_DEGREES - rotation).mod(360f) / SWEEP_DEGREES)
                drawArc(
                    color = Color.White,
                    alpha = glow,
                    startAngle = underPointer * SWEEP_DEGREES,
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
