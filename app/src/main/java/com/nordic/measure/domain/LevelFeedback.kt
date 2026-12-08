package com.nordic.measure.domain

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * "Hot / cold" audio-haptic guidance for the level: beeps get faster as the
 * device approaches level, and a distinct chime plays once it is level.
 *
 * Pure logic (no Android types) so it can be unit tested on the JVM.
 */
class LevelFeedback {

    /** Latched level state with hysteresis so feedback doesn't chatter at the threshold. */
    var isLevel: Boolean = false
        private set

    /**
     * Feeds a new deviation (degrees from level) and returns true only on the
     * transition into level.
     */
    fun update(deviationDeg: Float): Boolean {
        val wasLevel = isLevel
        isLevel = if (wasLevel) deviationDeg <= EXIT_LEVEL_DEG else deviationDeg <= ENTER_LEVEL_DEG
        return isLevel && !wasLevel
    }

    companion object {
        /** Same threshold as [LevelState.isZeroed], so the chime matches the green screen. */
        const val ENTER_LEVEL_DEG = 0.5f
        const val EXIT_LEVEL_DEG = 0.8f

        /** Beyond this deviation beeps stay at the slowest rate. */
        const val FAR_DEG = 15f
        const val FASTEST_INTERVAL_MS = 90L
        const val SLOWEST_INTERVAL_MS = 1000L

        /** Degrees away from level, using the same reading the screen shows as primary. */
        fun deviationDeg(state: LevelState): Float = if (state.isFlatMode) {
            maxOf(abs(state.pitchDeg), abs(state.rollDeg))
        } else {
            // Clinometer: level at 0° (horizontal edge) or plumb at 90° (vertical edge).
            min(abs(state.rollDeg), abs(abs(state.rollDeg) - 90f))
        }

        /**
         * Time between beeps for a given deviation. sqrt easing gives more
         * resolution close to level, where it matters.
         */
        fun beepIntervalMs(deviationDeg: Float): Long {
            val t = ((deviationDeg - ENTER_LEVEL_DEG) / (FAR_DEG - ENTER_LEVEL_DEG)).coerceIn(0f, 1f)
            return FASTEST_INTERVAL_MS + ((SLOWEST_INTERVAL_MS - FASTEST_INTERVAL_MS) * sqrt(t)).toLong()
        }
    }
}
