package dev.jodie.frogcasino.ui.theme

import androidx.compose.ui.graphics.Color
import dev.jodie.frogcasino.model.Priority
import dev.jodie.frogcasino.model.WheelSegment

val FrogGreen = Color(0xFF2E7D32)
val PointerRed = Color(0xFFD32F2F)

// Priority colors matching cozyui
val Priority.color: Color
    get() = when (this) {
        Priority.URGENT -> Color(0xFFD32F2F) // Crimson
        Priority.FROG -> FrogGreen
        Priority.NORMAL -> Color(0xFFF57C00) // Orange
        Priority.SNAIL -> Color(0xFF1976D2) // Blue
    }

// Twirl wheel segment colors matching cozyui
val WheelSegment.color: Color
    get() = when (this) {
        WheelSegment.ONE -> Color(0xFF00ACC1) // Cyan
        WheelSegment.TWO -> Color(0xFFAB47BC) // Lavender
        WheelSegment.FOUR -> Color(0xFFE91E63) // Rose
        WheelSegment.EIGHT -> Color(0xFFFF9800) // Orange
        WheelSegment.SIXTEEN -> Color(0xFFFFEE58) // Cream
        WheelSegment.HUNDRED -> Color(0xFF7CB342) // Lime
    }
