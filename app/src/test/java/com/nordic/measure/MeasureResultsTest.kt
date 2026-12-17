package com.nordic.measure

import com.nordic.measure.domain.Calibration
import com.nordic.measure.domain.MeasureResult
import com.nordic.measure.domain.scaled
import com.nordic.measure.domain.MeasureResults
import com.nordic.measure.domain.MeasurementMode
import com.nordic.measure.domain.MeasurementRecord
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.RecordCodec
import com.nordic.measure.domain.ResultKind
import com.nordic.measure.domain.SurfaceColor
import com.nordic.measure.domain.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class MeasureResultsTest {

    private val eps = 1e-3f

    @Test
    fun rectangleUsesPerpendicularDistanceOfThirdPoint() {
        // Floor rectangle 2 m (x) by 1 m (z); third point slid along the far side.
        val pts = listOf(Vector3(0f, 0f, 0f), Vector3(2f, 0f, 0f), Vector3(0.7f, 0f, 1f))
        val r = MeasureResults.compute(MeasurementMode.RECT, pts)!!
        assertEquals(ResultKind.RECT, r.kind)
        assertEquals(2f, r.values[0], eps)
        assertEquals(1f, r.values[1], eps)
        assertEquals(2f, r.values[2], eps)
        assertEquals(6f, r.values[3], eps)
    }

    @Test
    fun rectangleOnTiltedWall() {
        // Wall in the x/y plane: 1.5 m wide, 2 m tall.
        val pts = listOf(Vector3(1f, 0f, -2f), Vector3(2.5f, 0f, -2f), Vector3(1.2f, 2f, -2f))
        val shape = MeasureResults.rectangle(pts)!!
        assertEquals(4, shape.corners.size)
        assertEquals(4, shape.edges.size)
        val r = MeasureResults.compute(MeasurementMode.RECT, pts)!!
        assertEquals(3f, r.values[2], eps)
    }

    @Test
    fun rectWithTwoPointsIsALine() {
        val r = MeasureResults.compute(MeasurementMode.RECT, listOf(Vector3(0f, 0f, 0f), Vector3(0f, 0f, 3f)))!!
        assertEquals(ResultKind.TOTAL, r.kind)
        assertEquals(3f, r.values[0], eps)
    }

    @Test
    fun collinearPointsGiveNoRectangle() {
        val pts = listOf(Vector3(0f, 0f, 0f), Vector3(1f, 0f, 0f), Vector3(2f, 0f, 0f))
        assertNull(MeasureResults.rectangle(pts))
    }

    @Test
    fun boxVolume() {
        val pts = listOf(
            Vector3(0f, 0f, 0f), Vector3(0.6f, 0f, 0f), Vector3(0.1f, 0f, 0.4f),
            Vector3(0.3f, 0.5f, 0.2f) // top: only its height above the base counts
        )
        val r = MeasureResults.compute(MeasurementMode.BOX, pts)!!
        assertEquals(ResultKind.BOX, r.kind)
        assertEquals(0.6f, r.values[0], eps)
        assertEquals(0.4f, r.values[1], eps)
        assertEquals(0.5f, r.values[2], eps)
        assertEquals(0.12f, r.values[3], eps)
        assertEquals(12, MeasureResults.box3D(pts)!!.edges.size)
    }

    @Test
    fun boxWithThreePointsIsARectangle() {
        val pts = listOf(Vector3(0f, 0f, 0f), Vector3(1f, 0f, 0f), Vector3(0f, 0f, 1f))
        assertEquals(ResultKind.RECT, MeasureResults.compute(MeasurementMode.BOX, pts)!!.kind)
    }

    @Test
    fun rightAngle() {
        val deg = MeasureResults.angleDeg(Vector3(1f, 0f, 0f), Vector3(0f, 0f, 0f), Vector3(0f, 0f, 1f))
        assertNotNull(deg)
        assertEquals(90f, deg!!, 0.01f)
    }

    @Test
    fun volumeFormatting() {
        assertEquals("120.0 L", MeasurementUnit.CM.formatVolume(0.12f))
        assertEquals("0.120 m³", MeasurementUnit.M.formatVolume(0.12f))
        assertEquals("4.24 ft³", MeasurementUnit.FT.formatVolume(0.12f))
    }

    @Test
    fun historyRoundTrip() {
        val records = listOf(
            MeasurementRecord(1L, MeasureResult(ResultKind.BOX, listOf(0.6f, 0.4f, 0.5f, 0.12f)), 4, 1000L),
            MeasurementRecord(2L, MeasureResult(ResultKind.TOTAL, listOf(1.234f)), 2, 2000L)
        )
        val decoded = RecordCodec.decodeHistory(RecordCodec.encodeHistory(records))
        assertEquals(records.size, decoded.size)
        assertEquals(records[0].result.kind, decoded[0].result.kind)
        assertEquals(0.12f, decoded[0].result.values[3], 1e-5f)
        assertEquals(2000L, decoded[1].timestampMillis)
    }

    @Test
    fun brokenHistoryLinesAreSkipped() {
        val text = "garbage\n3\tAREA\t3\t5\t2.5\n4\tNOPE\t2\t5\t1.0"
        val decoded = RecordCodec.decodeHistory(text)
        assertEquals(1, decoded.size)
        assertEquals(2.5f, decoded[0].result.values[0], eps)
        assertEquals(emptyList<MeasurementRecord>(), RecordCodec.decodeHistory(null))
    }

    @Test
    fun colorsRoundTrip() {
        val colors = listOf(SurfaceColor(255, 0, 16), SurfaceColor(1, 2, 3))
        assertEquals(colors, RecordCodec.decodeColors(RecordCodec.encodeColors(colors)))
        assertEquals(emptyList<SurfaceColor>(), RecordCodec.decodeColors(""))
    }
}

class CalibrationTest {
    @Test
    fun factorWithinTenPercent() {
        val f = Calibration.factorFor(measuredMeters = 0.97f, realMeters = 1.0f)
        assertNotNull(f)
        assertEquals(1.0309f, f!!, 1e-3f)
    }

    @Test
    fun refusesLargeCorrectionsAndShortReferences() {
        assertNull(Calibration.factorFor(0.80f, 1.0f))
        assertNull(Calibration.factorFor(0.0856f, 0.0856f))
    }

    @Test
    fun scalesAreasAndVolumes() {
        val box = MeasureResult(ResultKind.BOX, listOf(1f, 1f, 1f, 1f)).scaled(1.1f)
        assertEquals(1.1f, box.values[0], 1e-4f)
        assertEquals(1.331f, box.values[3], 1e-4f)
        assertEquals(2.42f, MeasureResult(ResultKind.AREA, listOf(2f)).scaled(1.1f).values[0], 1e-4f)
    }

    @Test
    fun unitInputToMeters() {
        assertEquals(1f, MeasurementUnit.CM.toMeters(100f), 1e-5f)
        assertEquals(0.3048f, MeasurementUnit.FT.toMeters(1f), 1e-4f)
    }
}
