package dev.jodie.frogcasino.model

/** Prize wheel segments, in drawing order (clockwise from 3 o'clock). */
enum class WheelSegment(val points: Long) {
    ONE(1),
    TWO(2),
    FOUR(4),
    EIGHT(8),
    SIXTEEN(16),
    HUNDRED(100);

    companion object {
        val JACKPOT = entries.maxBy { it.points }
    }
}
