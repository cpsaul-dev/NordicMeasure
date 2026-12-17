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
    fun rightAngle() {
        val deg = MeasureResults.angleDeg(Vector3(1f, 0f, 0f), Vector3(0f, 0f, 0f), Vector3(0f, 0f, 1f))
        assertNotNull(deg)
        assertEquals(90f, deg!!, 0.01f)
    }

    @Test
    fun historyRoundTrip() {
        val records = listOf(
            MeasurementRecord(1L, MeasureResult(ResultKind.AREA, listOf(0.12f)), 4, 1000L),
            MeasurementRecord(2L, MeasureResult(ResultKind.TOTAL, listOf(1.234f)), 2, 2000L)
        )
        val decoded = RecordCodec.decodeHistory(RecordCodec.encodeHistory(records))
        assertEquals(records.size, decoded.size)
        assertEquals(records[0].result.kind, decoded[0].result.kind)
        assertEquals(0.12f, decoded[0].result.values[0], 1e-5f)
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
    fun historyFromRemovedRectAndBoxModesIsSkipped() {
        // v1.8.0 - v1.10.0 could store these kinds; they are dropped silently, the rest is kept.
        val text = "1\tRECT\t3\t5\t2.0,1.0,2.0,6.0\n2\tBOX\t4\t5\t0.6,0.4,0.5,0.12\n3\tTOTAL\t2\t5\t1.5"
        val decoded = RecordCodec.decodeHistory(text)
        assertEquals(1, decoded.size)
        assertEquals(ResultKind.TOTAL, decoded[0].result.kind)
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
    fun scalesLengthsAndAreas() {
        assertEquals(1.1f, MeasureResult(ResultKind.TOTAL, listOf(1f)).scaled(1.1f).values[0], 1e-4f)
        assertEquals(2.42f, MeasureResult(ResultKind.AREA, listOf(2f)).scaled(1.1f).values[0], 1e-4f)
    }

    @Test
    fun unitInputToMeters() {
        assertEquals(1f, MeasurementUnit.CM.toMeters(100f), 1e-5f)
        assertEquals(0.3048f, MeasurementUnit.FT.toMeters(1f), 1e-4f)
    }
}
