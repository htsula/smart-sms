package org.fossify.messages.helpers.spam

import kotlin.math.ceil
import kotlin.math.max

object SpamThreshold {
    const val DEFAULT_MIN_THRESHOLD = 2.0
    const val DEFAULT_THRESHOLD = 5.0
    const val MIN_HELD_OUT_HAM = 50
    const val PERCENTILE = 0.995

    /**
     * Picks a threshold so that roughly 0.5% of held-out legitimate messages would be flagged,
     * never going below [DEFAULT_MIN_THRESHOLD]. Falls back to [DEFAULT_THRESHOLD] with too little data.
     */
    fun calibrate(heldOutHamScores: List<Double>): Double {
        if (heldOutHamScores.size < MIN_HELD_OUT_HAM) return DEFAULT_THRESHOLD
        val sorted = heldOutHamScores.sorted()
        val rank = ceil(PERCENTILE * sorted.size).toInt().coerceIn(1, sorted.size)
        return max(DEFAULT_MIN_THRESHOLD, sorted[rank - 1])
    }
}
