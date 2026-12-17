package com.nordic.measure

import com.nordic.measure.domain.ProximityGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityGuardTest {

    @Test
    fun hitUnderLimit_isTooClose_withHysteresis() {
        val g = ProximityGuard()
        assertFalse(g.update(0, 0.50f))
        assertTrue(g.update(100, 0.25f))
        // Between min (0.30) and exit (0.35): still too close.
        assertTrue(g.update(200, 0.32f))
        assertFalse(g.update(300, 0.40f))
    }

    @Test
    fun losingHitRightAfterBeingNear_isTooClose() {
        val g = ProximityGuard()
        assertFalse(g.update(0, 0.40f))
        assertTrue(g.update(500, null))
        // Depth stays blind while close: the warning sticks.
        assertTrue(g.update(2500, null))
        // Without new evidence it eventually clears.
        assertFalse(g.update(500 + ProximityGuard.STICKY_MS + 1, null))
    }

    @Test
    fun losingHitFarAway_isNotTooClose() {
        val g = ProximityGuard()
        assertFalse(g.update(0, 1.2f))
        assertFalse(g.update(100, null))
    }

    @Test
    fun losingNearHitLongAfter_isNotTooClose() {
        val g = ProximityGuard()
        assertFalse(g.update(0, 0.40f))
        assertFalse(g.update(ProximityGuard.LOST_WINDOW_MS + 1, null))
    }

    @Test
    fun otherHitOrRawDepthUnderLimit_isTooClose() {
        assertTrue(ProximityGuard().update(0, null, otherNearestM = 0.10f))
        assertTrue(ProximityGuard().update(0, null, rawDepthM = 0.20f))
        assertFalse(ProximityGuard().update(0, null, rawDepthM = 0.60f))
    }
}

class OcclusionTest {
    @Test
    fun lineOnTheSurfaceIsNotHidden() {
        // Depth noise of a few cm must never hide a line lying on the measured surface.
        org.junit.Assert.assertFalse(com.nordic.measure.domain.Occlusion.isBehindScene(2.0f, 1.95f))
        org.junit.Assert.assertFalse(com.nordic.measure.domain.Occlusion.isBehindScene(0.5f, 0.42f))
    }

    @Test
    fun objectClearlyInFrontHidesTheLine() {
        org.junit.Assert.assertTrue(com.nordic.measure.domain.Occlusion.isBehindScene(2.0f, 1.2f))
    }

    @Test
    fun missingDepthNeverHides() {
        org.junit.Assert.assertFalse(com.nordic.measure.domain.Occlusion.isBehindScene(2.0f, 0f))
    }
}
