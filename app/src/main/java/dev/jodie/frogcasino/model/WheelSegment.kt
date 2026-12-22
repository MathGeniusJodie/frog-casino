package dev.jodie.frogcasino.model

import kotlin.math.roundToLong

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

        /**
         * What a spin wins on average, to the nearest whole point since the total is whole.
         * A plain mean, because every segment is equally likely.
         */
        val EXPECTED_POINTS: Long = entries.map { it.points }.average().roundToLong()

        fun spin(): WheelSegment = entries.random()
    }
}
