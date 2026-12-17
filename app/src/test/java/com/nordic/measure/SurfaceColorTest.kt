package com.nordic.measure

import com.nordic.measure.domain.SurfaceColor
import com.nordic.measure.domain.SurfaceColorMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SurfaceColorTest {

    private fun rgba(vararg pixels: Triple<Int, Int, Int>): ByteArray {
        val out = ByteArray(pixels.size * 4)
        pixels.forEachIndexed { i, (r, g, b) ->
            out[i * 4] = r.toByte()
            out[i * 4 + 1] = g.toByte()
            out[i * 4 + 2] = b.toByte()
            out[i * 4 + 3] = 0xFF.toByte()
        }
        return out
    }

    @Test
    fun hex_isUppercaseAndZeroPadded() {
        assertEquals("#0A7FFF", SurfaceColor(10, 127, 255).hex)
        assertEquals(0xFF0A7FFF.toInt(), SurfaceColor(10, 127, 255).argb)
    }

    @Test
    fun hsl_matchesKnownColors() {
        assertEquals(Triple(0, 100, 50), SurfaceColor(255, 0, 0).toHsl())
        assertEquals(Triple(120, 100, 25), SurfaceColor(0, 128, 0).toHsl())
        assertEquals(Triple(0, 0, 50), SurfaceColor(128, 128, 128).toHsl())
    }

    @Test
    fun trimmedAverage_ignoresGlintsAndShadows() {
        val base = Triple(100, 150, 200)
        val pixels = Array(8) { base } + Triple(255, 255, 255) + Triple(0, 0, 0)
        val color = SurfaceColorMath.trimmedAverage(rgba(*pixels), pixels.size)
        assertEquals(SurfaceColor(100, 150, 200), color)
    }

    @Test
    fun trimmedAverage_handlesUnsignedBytesAndEmptyInput() {
        val color = SurfaceColorMath.trimmedAverage(rgba(Triple(250, 200, 180)), 1)
        assertEquals(SurfaceColor(250, 200, 180), color)
        assertNull(SurfaceColorMath.trimmedAverage(ByteArray(0), 0))
    }

    @Test
    fun patchSize_scalesWithScreenAndIsClamped() {
        assertEquals(43, SurfaceColorMath.patchSizePx(1080, 2400))
        assertEquals(8, SurfaceColorMath.patchSizePx(100, 100))
        assertEquals(64, SurfaceColorMath.patchSizePx(4000, 4000))
    }

    @Test
    fun sample_averagesInLinearLight() {
        // Half black, half white mixes to linear 0.5 = sRGB 188, not the naive 128.
        val s = SurfaceColorMath.sample(rgba(Triple(0, 0, 0), Triple(255, 255, 255)), 2)!!
        assertEquals(SurfaceColor(188, 188, 188), s.color)
        assertTrue(s.isUneven)
    }

    @Test
    fun sample_flatPatchIsEven() {
        val pixels = Array(16) { Triple(90, 60, 30) }
        val s = SurfaceColorMath.sample(rgba(*pixels), pixels.size)!!
        assertEquals(0f, s.spread, 0.001f)
        assertFalse(s.isUneven)
    }

    @Test
    fun nearestName_picksObviousNames() {
        assertEquals("Rojo", SurfaceColorMath.nearestName(SurfaceColor(210, 25, 25)))
        assertEquals("Blanco", SurfaceColorMath.nearestName(SurfaceColor(255, 255, 255)))
        assertEquals("Azul marino", SurfaceColorMath.nearestName(SurfaceColor(15, 30, 80)))
        assertEquals(0f, SurfaceColorMath.deltaE(SurfaceColor(1, 2, 3), SurfaceColor(1, 2, 3)), 0.0001f)
    }
}

class RalClassicTest {
    @Test
    fun exactRalColorMatchesItself() {
        val pureWhite = com.nordic.measure.domain.RalClassic.ALL.first { it.code == "9010" }
        val (nearest, dE) = com.nordic.measure.domain.RalClassic.nearest(pureWhite.color)
        org.junit.Assert.assertEquals("9010", nearest.code)
        org.junit.Assert.assertEquals(0f, dE, 1e-3f)
    }

    @Test
    fun tableHasUniqueCodes() {
        val codes = com.nordic.measure.domain.RalClassic.ALL.map { it.code }
        org.junit.Assert.assertEquals(codes.size, codes.toSet().size)
        org.junit.Assert.assertTrue(codes.size > 200)
    }
}
