package com.nordic.measure

import com.nordic.measure.domain.SupportPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportPromptTest {
    private val first = 1_000_000L
    private val later = first + SupportPrompt.MIN_DELAY_MILLIS

    @Test
    fun needsBothTimeAndAMeasurement() {
        assertTrue(SupportPrompt.shouldShow(later, first, measured = true, seen = false))
        assertFalse(SupportPrompt.shouldShow(later, first, measured = false, seen = false))
        assertFalse(SupportPrompt.shouldShow(later - 1, first, measured = true, seen = false))
    }

    @Test
    fun hiddenOnFirstLaunchWhereNothingIsRecordedYet() {
        assertFalse(SupportPrompt.shouldShow(later, 0L, measured = true, seen = false))
    }

    @Test
    fun onceSeenNeverShowsAgain() {
        assertFalse(SupportPrompt.shouldShow(later * 100, first, measured = true, seen = true))
    }
}
