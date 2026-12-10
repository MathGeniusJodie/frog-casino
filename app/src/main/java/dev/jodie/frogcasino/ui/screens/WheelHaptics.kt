package dev.jodie.frogcasino.ui.screens

import android.content.Context
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_CLICK
import android.os.VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.getSystemService
import dev.jodie.frogcasino.model.WheelSegment

/**
 * The wheel's haptics. Uses the Vibrator rather than view haptics, because only it can set how
 * strong each tick is.
 */
class WheelHaptics(context: Context) {
    private val vibrator = context.getSystemService<Vibrator>()?.takeIf { it.hasVibrator() }
    private val hasPrimitives =
        vibrator?.areAllPrimitivesSupported(PRIMITIVE_TICK, PRIMITIVE_CLICK, PRIMITIVE_QUICK_RISE) == true

    /** A slice edge passing the pointer. [strength] is from 0 to 1. */
    fun tick(strength: Float) = vibrate(
        if (hasPrimitives) {
            VibrationEffect.startComposition().addPrimitive(PRIMITIVE_TICK, strength.coerceIn(0f, 1f)).compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
    )

    /** The wheel stopping on [segment]: a click for each step up the wheel, so bigger wins feel bigger. */
    fun win(segment: WheelSegment) = vibrate(
        if (hasPrimitives) {
            VibrationEffect.startComposition().apply {
                val clicks = segment.ordinal + 1
                if (segment == WheelSegment.JACKPOT) addPrimitive(PRIMITIVE_QUICK_RISE, 1f)
                repeat(clicks) { i ->
                    addPrimitive(PRIMITIVE_CLICK, 0.4f + 0.6f * (i + 1) / clicks, if (i == 0) 0 else 70)
                }
            }.compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
    )

    /** Today reaching its target: a rise and a quick fanfare of clicks, unlike any wheel win. */
    fun targetReached() = vibrate(
        if (hasPrimitives) {
            VibrationEffect.startComposition().apply {
                addPrimitive(PRIMITIVE_QUICK_RISE, 0.8f)
                repeat(3) { addPrimitive(PRIMITIVE_CLICK, 1f, 50) }
            }.compose()
        } else {
            VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
    )

    private fun vibrate(effect: VibrationEffect) {
        val vibrator = vibrator ?: return
        // Touch usage follows the user's touch feedback setting, where it can be given.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect)
        }
    }
}

@Composable
fun rememberWheelHaptics(): WheelHaptics {
    val context = LocalContext.current
    return remember(context) { WheelHaptics(context) }
}
