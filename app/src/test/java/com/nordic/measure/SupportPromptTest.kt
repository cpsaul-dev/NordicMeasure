package com.nordic.measure

import com.nordic.measure.domain.SupportPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportPromptTest {
    @Test
    fun showsOnlyAfterAMeasurement() {
        assertTrue(SupportPrompt.shouldShow(measured = true, seen = false))
        assertFalse(SupportPrompt.shouldShow(measured = false, seen = false))
    }

    @Test
    fun onceSeenNeverShowsAgain() {
        assertFalse(SupportPrompt.shouldShow(measured = true, seen = true))
    }
}
