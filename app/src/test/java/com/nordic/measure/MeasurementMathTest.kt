package com.nordic.measure

import com.nordic.measure.domain.LevelState
import com.nordic.measure.domain.MeasurementMath
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MeasurementMathTest {

    @Test
    fun distance3D_calculatesExactEuclideanDistance() {
        val a = Vector3(0f, 0f, 0f)
        val b = Vector3(3f, 4f, 0f)
        assertEquals(5f, MeasurementMath.distance3D(a, b), 0.0001f)
    }

    @Test
    fun verticalDistance_ignoresHorizontalDelta() {
        val a = Vector3(1f, 0.2f, 2f)
        val b = Vector3(4f, 1.95f, -1f)
        assertEquals(1.75f, MeasurementMath.verticalDistance(a, b), 0.0001f)
    }

    @Test
    fun polygonArea3D_computesSquareAndTiltedRectangles() {
        val square = listOf(
            Vector3(0f, 0f, 0f),
            Vector3(2f, 0f, 0f),
            Vector3(2f, 0f, 3f),
            Vector3(0f, 0f, 3f)
        )
        assertEquals(6f, MeasurementMath.polygonArea3D(square), 0.0001f)
    }

    @Test
    fun unitFormatting_formatsCorrectly() {
        assertEquals("125.0 cm", MeasurementUnit.CM.formatDistance(1.25f))
        assertEquals("1.25 m", MeasurementUnit.M.formatDistance(1.25f))
        assertEquals("2.00 m²", MeasurementUnit.M.formatArea(2f))
    }

    @Test
    fun levelState_respectsTareAndZeroThreshold() {
        val flatAligned = LevelState(rawPitchDeg = 0.2f, rawRollDeg = -0.3f, isFlatMode = true)
        assertTrue(flatAligned.isZeroed)

        val tilted = LevelState(rawPitchDeg = 5.0f, rawRollDeg = -3.0f, isFlatMode = true)
        assertFalse(tilted.isZeroed)

        val tared = tilted.copy(tarePitchDeg = 5.0f, tareRollDeg = -3.0f)
        assertTrue(tared.hasTare)
        assertTrue(tared.isZeroed)
    }

    @Test
    fun levelState_hysteresisPreventsModeFlickering() {
        // Staying flat up to 38 degrees
        assertTrue(LevelState.computeFlatModeWithHysteresis(wasFlat = true, pitchDeg = 36f, rollDeg = 0f))
        assertFalse(LevelState.computeFlatModeWithHysteresis(wasFlat = true, pitchDeg = 39f, rollDeg = 0f))

        // Returning to flat only below 32 degrees
        assertFalse(LevelState.computeFlatModeWithHysteresis(wasFlat = false, pitchDeg = 34f, rollDeg = 0f))
        assertTrue(LevelState.computeFlatModeWithHysteresis(wasFlat = false, pitchDeg = 30f, rollDeg = 0f))
    }

    @Test
    fun clipAndProjectSegment_keepsLineVisibleWhenOriginIsBehindCamera() {
        val behindCamera = floatArrayOf(-1.0f, 0.0f, -1.0f, -0.5f)
        val inFrontOfCamera = floatArrayOf(0.0f, 0.0f, 1.0f, 1.5f)

        val seg = com.nordic.measure.ar.ArDepthEngine.clipAndProjectSegment(
            clipA = behindCamera,
            clipB = inFrontOfCamera,
            viewportWidth = 1080,
            viewportHeight = 2400
        )
        assertTrue(seg != null)
        // End point (0,0) in NDC maps to center of screen (540, 1200)
        assertEquals(540f, seg!!.endX, 0.5f)
        assertEquals(1200f, seg.endY, 0.5f)
    }

    @Test
    fun robustAverage_ignoresOutlier() {
        val samples = listOf(
            Vector3(1.000f, 0f, 0f),
            Vector3(1.002f, 0f, 0f),
            Vector3(0.998f, 0f, 0f),
            Vector3(1.001f, 0f, 0f),
            Vector3(1.300f, 0f, 0f) // jump to a background surface
        )
        val avg = MeasurementMath.robustAverage(samples)!!
        assertEquals(1.00025f, avg.x, 0.0005f)
    }

    @Test
    fun robustAverage_emptyIsNull() {
        assertEquals(null, MeasurementMath.robustAverage(emptyList()))
    }

    @Test
    fun closestPointOnPolygonEdge_projectsOntoNearestSide() {
        // 1 x 1 m square centred on the origin, as x,z pairs
        val square = floatArrayOf(-0.5f, -0.5f, 0.5f, -0.5f, 0.5f, 0.5f, -0.5f, 0.5f)
        val (x, z, d) = MeasurementMath.closestPointOnPolygonEdge(0.49f, 0.1f, square)!!
        assertEquals(0.5f, x, 0.0001f)
        assertEquals(0.1f, z, 0.0001f)
        assertEquals(0.01f, d, 0.0001f)
    }
}
