package com.nordic.measure

import com.nordic.measure.domain.SupportPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportPromptTest {
    private val now = 1_000_000_000L

    @Test
    fun hiddenOnFirstLaunches() {
        assertFalse(SupportPrompt.shouldShow(1, 0L, now))
        assertFalse(SupportPrompt.shouldShow(SupportPrompt.MIN_LAUNCHES - 1, 0L, now))
        assertTrue(SupportPrompt.shouldShow(SupportPrompt.MIN_LAUNCHES, 0L, now))
    }

    @Test
    fun snoozeHidesThenReturns() {
        val until = SupportPrompt.snoozeUntil(now)
        assertFalse(SupportPrompt.shouldShow(10, until, now + 1))
        assertTrue(SupportPrompt.shouldShow(10, until, until))
    }

    @Test
    fun neverAgainStaysHidden() {
        assertFalse(SupportPrompt.shouldShow(100, SupportPrompt.NEVER_AGAIN, Long.MAX_VALUE - 1))
    }
}
