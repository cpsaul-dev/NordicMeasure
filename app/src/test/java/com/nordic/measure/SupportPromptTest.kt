package com.nordic.measure

import com.nordic.measure.domain.SupportPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportPromptTest {
    @Test
    fun hiddenOnFirstLaunches() {
        assertFalse(SupportPrompt.shouldShow(1, seen = false))
        assertFalse(SupportPrompt.shouldShow(SupportPrompt.MIN_LAUNCHES - 1, seen = false))
        assertTrue(SupportPrompt.shouldShow(SupportPrompt.MIN_LAUNCHES, seen = false))
    }

    @Test
    fun onceSeenNeverShowsAgain() {
        assertFalse(SupportPrompt.shouldShow(SupportPrompt.MIN_LAUNCHES, seen = true))
        assertFalse(SupportPrompt.shouldShow(1000, seen = true))
    }
}
