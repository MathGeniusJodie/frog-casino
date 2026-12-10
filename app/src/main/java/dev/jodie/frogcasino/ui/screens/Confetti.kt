package dev.jodie.frogcasino.ui.screens

import android.animation.ValueAnimator
import androidx.compose.animation.core.EaseOutBack
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jodie.frogcasino.model.WheelSegment
import dev.jodie.frogcasino.ui.theme.StarGold
import dev.jodie.frogcasino.ui.theme.color
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val CONFETTI_PER_POINT = 8

/** Big wins pour out over a while rather than all at once. */
private const val SECONDS_PER_CONFETTI = 0.0015f
private const val MAX_EMIT_SECONDS = 1.2f

private const val LABEL_SECONDS = 1.6f
private const val FADE_SECONDS = 0.5f

/** With each piece's drag, sets how slowly confetti flutters down. */
private const val GRAVITY_DP = 900f
private const val SPREAD_DEGREES = 35f

private val JACKPOT_LN = ln(WheelSegment.JACKPOT.points.toFloat())

/** Like a 16 on the wheel: a real win, but not the jackpot's. */
private const val TARGET_CONFETTI = 160
private const val TARGET_POWER = 0.75f

/** Fires confetti for wheel wins and reached targets. Drawn by a [ConfettiOverlay] that covers the screen. */
@Stable
class ConfettiState {
    internal val bursts = mutableStateListOf<Burst>()

    /** Bursts confetti in [segment]'s color from [origin], in root coordinates. */
    fun celebrate(segment: WheelSegment, origin: Offset) {
        bursts += Burst(
            label = "+${segment.points}",
            color = segment.color,
            count = (segment.points * CONFETTI_PER_POINT).toInt(),
            power = ln(segment.points.toFloat()) / JACKPOT_LN,
            origin = origin,
        )
    }

    /** Bursts gold confetti from [origin], in root coordinates, for today reaching its target. */
    fun celebrateTarget(origin: Offset) {
        bursts += Burst(label = "Target!", color = StarGold, count = TARGET_CONFETTI, power = TARGET_POWER, origin = origin)
    }
}

/** [power] is from 0 for the smallest wheel prize to 1 for the jackpot: how hard the confetti flies, and how big [label] is. */
internal class Burst(val label: String, val color: Color, val count: Int, val power: Float, val origin: Offset) {
    val emitSeconds = min(count * SECONDS_PER_CONFETTI, MAX_EMIT_SECONDS)

    val labelStyle = TextStyle(fontSize = (22 + 18 * power).sp, fontWeight = FontWeight.Black)

    var emitted = 0
    var age = 0f

    val isDone get() = emitted == count && age > LABEL_SECONDS
}

private class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val width: Float,
    val height: Float,
    val front: Color,
    /** The paper's other side, shown as it flips over. */
    val back: Color,
    val drag: Float,
    var rotation: Float,
    val rotationSpeed: Float,
    var flip: Float,
    val flipSpeed: Float,
    val swayPhase: Float,
    val swayFrequency: Float,
    val swayAmplitude: Float,
    val life: Float,
) {
    var age = 0f
}

/** Draws [state]'s confetti over whatever is under it, without taking any touches. */
@Composable
fun ConfettiOverlay(state: ConfettiState, modifier: Modifier = Modifier) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val particles = remember { ArrayList<Particle>() }
    var frameNanos by remember { mutableLongStateOf(0L) }
    var rootOffset by remember { mutableStateOf(Offset.Zero) }
    var height by remember { mutableStateOf(0f) }

    LaunchedEffect(state, density) {
        while (true) {
            snapshotFlow { state.bursts.isNotEmpty() }.first { it }
            // Respects "Remove animations", which Compose only applies to its own animations.
            if (!ValueAnimator.areAnimatorsEnabled()) {
                state.bursts.clear()
                continue
            }
            var last = withFrameNanos { it }
            while (state.bursts.isNotEmpty() || particles.isNotEmpty()) {
                withFrameNanos { now ->
                    // Capped so a stalled frame doesn't throw everything off screen.
                    val dt = ((now - last) / 1e9f).coerceAtMost(0.05f)
                    last = now
                    for (burst in state.bursts) {
                        burst.age += dt
                        val due = (burst.count * (burst.age / burst.emitSeconds).coerceAtMost(1f)).toInt()
                        while (burst.emitted < due) {
                            particles += density.spawn(burst, burst.origin - rootOffset)
                            burst.emitted++
                        }
                    }
                    state.bursts.removeAll { it.isDone }
                    val gravity = with(density) { GRAVITY_DP.dp.toPx() }
                    val floor = height + with(density) { 40.dp.toPx() }
                    particles.forEach { it.step(dt, gravity) }
                    particles.removeAll { it.age > it.life || it.y > floor }
                    frameNanos = now
                }
            }
        }
    }

    Canvas(
        modifier = modifier
            .onGloballyPositioned {
                rootOffset = it.positionInRoot()
                height = it.size.height.toFloat()
            }
            // Its own layer, so redrawing every frame doesn't redraw the screen under it.
            .graphicsLayer()
    ) {
        // Read so that every frame of the simulation redraws.
        if (frameNanos == 0L) return@Canvas

        for (p in particles) {
            val flip = cos(p.flip)
            withTransform({
                translate(p.x, p.y)
                rotate(p.rotation, pivot = Offset.Zero)
                scale(1f, flip, pivot = Offset.Zero)
            }) {
                drawRect(
                    color = if (flip >= 0f) p.front else p.back,
                    topLeft = Offset(-p.width / 2f, -p.height / 2f),
                    size = Size(p.width, p.height),
                    alpha = fadeOut(p.life - p.age)
                )
            }
        }

        for (burst in state.bursts) {
            val t = burst.age / LABEL_SECONDS
            if (t >= 1f) continue
            val label = textMeasurer.measure(burst.label, burst.labelStyle)
            val rise = LinearOutSlowInEasing.transform(t) * 72.dp.toPx()
            val center = burst.origin - rootOffset - Offset(0f, 36.dp.toPx() + rise)
            val topLeft = center - Offset(label.size.width / 2f, label.size.height / 2f)
            // Pops in past its size, then settles.
            val scale = EaseOutBack.transform((burst.age / 0.35f).coerceAtMost(1f))
            val alpha = fadeOut(LABEL_SECONDS - burst.age)
            withTransform({ scale(scale, scale, pivot = center) }) {
                val outline = 4.dp.toPx()
                val bounds = Rect(topLeft, Size(label.size.width.toFloat(), label.size.height.toFloat())).inflate(outline)
                // Faded as one layer, so the outline doesn't show through the fill while it fades.
                drawIntoCanvas { it.saveLayer(bounds, Paint().apply { this.alpha = alpha }) }
                // An outline keeps light colors readable on a light background.
                drawText(label, color = Color.Black, topLeft = topLeft, drawStyle = Stroke(width = outline, join = StrokeJoin.Round))
                // Fill has to be named: the layout's paint keeps the last style it was drawn with.
                drawText(label, color = burst.color, topLeft = topLeft, drawStyle = Fill)
                drawIntoCanvas { it.restore() }
            }
        }
    }
}

private fun Density.spawn(burst: Burst, origin: Offset): Particle {
    val angle = Math.toRadians((-90f + Random.nextFloat() * 2f * SPREAD_DEGREES - SPREAD_DEGREES).toDouble()).toFloat()
    val speed = (1400f + Random.nextFloat() * 2000f).dp.toPx() * (0.55f + 0.45f * burst.power)
    val base = burst.color
    // Shades of the slice's color, so the confetti has depth without leaving its color.
    val front = if (Random.nextBoolean()) {
        lerp(base, Color.White, Random.nextFloat() * 0.35f)
    } else {
        lerp(base, Color.Black, Random.nextFloat() * 0.2f)
    }
    val width = (6f + Random.nextFloat() * 5f).dp.toPx()
    return Particle(
        x = origin.x,
        y = origin.y,
        vx = cos(angle) * speed,
        vy = sin(angle) * speed,
        width = width,
        height = width * (0.4f + Random.nextFloat() * 0.3f),
        front = front,
        back = lerp(front, Color.Black, 0.3f),
        drag = 3.5f + Random.nextFloat() * 1.5f,
        rotation = Random.nextFloat() * 360f,
        rotationSpeed = (Random.nextFloat() * 2f - 1f) * 400f,
        flip = Random.nextFloat() * 2f * PI.toFloat(),
        flipSpeed = 4f + Random.nextFloat() * 9f,
        swayPhase = Random.nextFloat() * 2f * PI.toFloat(),
        swayFrequency = 2f + Random.nextFloat() * 3f,
        swayAmplitude = (20f + Random.nextFloat() * 50f).dp.toPx(),
        life = 3.5f + Random.nextFloat() * 1.5f,
    )
}

/** 1 until [remainingSeconds] drops below [FADE_SECONDS], then fades to 0. */
private fun fadeOut(remainingSeconds: Float): Float = (remainingSeconds / FADE_SECONDS).coerceIn(0f, 1f)

private fun Particle.step(dt: Float, gravity: Float) {
    age += dt
    val damping = exp(-drag * dt)
    vx *= damping
    vy = vy * damping + gravity * dt
    x += (vx + sin(age * swayFrequency + swayPhase) * swayAmplitude) * dt
    y += vy * dt
    rotation += rotationSpeed * dt
    flip += flipSpeed * dt
}
