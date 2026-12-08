package com.nordic.measure

import com.nordic.measure.domain.LevelFeedback
import com.nordic.measure.domain.LevelState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LevelFeedbackTest {

    @Test
    fun beepInterval_speedsUpTowardsLevel() {
        val far = LevelFeedback.beepIntervalMs(20f)
        val mid = LevelFeedback.beepIntervalMs(5f)
        val near = LevelFeedback.beepIntervalMs(1f)
        assertEquals(LevelFeedback.SLOWEST_INTERVAL_MS, far)
        assertTrue(mid < far)
        assertTrue(near < mid)
        assertEquals(LevelFeedback.FASTEST_INTERVAL_MS, LevelFeedback.beepIntervalMs(0.5f))
    }

    @Test
    fun update_firesOnceOnEnteringLevel_withHysteresis() {
        val feedback = LevelFeedback()
        assertFalse(feedback.update(3f))
        assertTrue(feedback.update(0.4f))
        assertFalse(feedback.update(0.3f))
        // Jitter between enter (0.5°) and exit (0.8°) thresholds stays level, no re-trigger.
        assertFalse(feedback.update(0.7f))
        assertTrue(feedback.isLevel)
        assertFalse(feedback.update(0.4f))
        // Clearly leaving level resets the latch.
        assertFalse(feedback.update(1.2f))
        assertFalse(feedback.isLevel)
        assertTrue(feedback.update(0.2f))
    }

    @Test
    fun deviation_matchesModes() {
        val flat = LevelState(rawPitchDeg = 1f, rawRollDeg = -2f, isFlatMode = true)
        assertEquals(2f, LevelFeedback.deviationDeg(flat), 0.0001f)

        val horizontal = LevelState(rawRollDeg = 3f, isFlatMode = false)
        assertEquals(3f, LevelFeedback.deviationDeg(horizontal), 0.0001f)

        val plumb = LevelState(rawRollDeg = -88.5f, isFlatMode = false)
        assertEquals(1.5f, LevelFeedback.deviationDeg(plumb), 0.0001f)
    }
}
