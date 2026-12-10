package dev.jodie.frogcasino.ui.theme

import androidx.compose.ui.graphics.Color
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.WheelSegment

val PointerRed = Color(0xFFD32F2F)

/** The glowing star's yellow, for a day that reached its target. */
val StarGold = Color(0xFFFDD835)

val Priority.color: Color
    get() = when (this) {
        Priority.URGENT -> Color(0xFFD32F2F)
        Priority.FROG -> Color(0xFF2E7D32)
        Priority.NORMAL -> Color(0xFFF57C00)
        Priority.SNAIL -> Color(0xFF1976D2)
    }

val WheelSegment.color: Color
    get() = when (this) {
        WheelSegment.ONE -> Color(0xFF00ACC1)
        WheelSegment.TWO -> Color(0xFFAB47BC)
        WheelSegment.FOUR -> Color(0xFFE91E63)
        WheelSegment.EIGHT -> Color(0xFFFF9800)
        WheelSegment.SIXTEEN -> Color(0xFFFFEE58)
        WheelSegment.HUNDRED -> Color(0xFF7CB342)
    }
