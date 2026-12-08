package com.nordic.measure.domain

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** An sRGB color sampled from the camera feed, channels in 0..255. */
data class SurfaceColor(val r: Int, val g: Int, val b: Int) {

    /** Packed opaque ARGB, ready for `androidx.compose.ui.graphics.Color(argb)`. */
    val argb: Int get() = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    val hex: String get() = String.format(Locale.US, "#%02X%02X%02X", r, g, b)

    val rgbText: String get() = "RGB $r, $g, $b"

    /** Relative luminance-ish weight (Rec. 601), 0..255. Used for contrast and outlier trimming. */
    val luma: Float get() = 0.299f * r + 0.587f * g + 0.114f * b

    /** HSL as (hue 0..360, saturation 0..100, lightness 0..100). */
    fun toHsl(): Triple<Int, Int, Int> {
        val rf = r / 255f
        val gf = g / 255f
        val bf = b / 255f
        val mx = max(rf, max(gf, bf))
        val mn = min(rf, min(gf, bf))
        val l = (mx + mn) / 2f
        val d = mx - mn
        if (d == 0f) return Triple(0, 0, (l * 100f).roundToInt())
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            rf -> ((gf - bf) / d + (if (gf < bf) 6f else 0f))
            gf -> ((bf - rf) / d + 2f)
            else -> ((rf - gf) / d + 4f)
        } * 60f
        return Triple(h.roundToInt() % 360, (s * 100f).roundToInt(), (l * 100f).roundToInt())
    }

    val hslText: String
        get() {
            val (h, s, l) = toHsl()
            return "HSL $h°, $s%, $l%"
        }
}

object SurfaceColorMath {

    /** Fraction of the darkest and brightest pixels dropped before averaging (specular glints, shadows). */
    private const val TRIM_FRACTION = 0.2f

    /**
     * Side length in pixels of the square patch sampled around the screen center.
     * ~4% of the short side: big enough to average out sensor noise and texture,
     * small enough to stay on one surface.
     */
    fun patchSizePx(viewportWidth: Int, viewportHeight: Int): Int {
        val shortSide = min(viewportWidth, viewportHeight)
        return (shortSide * 0.04f).roundToInt().coerceIn(8, 64)
    }

    /**
     * Averages an RGBA8888 pixel buffer (as returned by `glReadPixels`), discarding the
     * darkest and brightest [TRIM_FRACTION] of pixels by luma. Returns null for an empty buffer.
     */
    fun trimmedAverage(rgba: ByteArray, pixelCount: Int): SurfaceColor? {
        val n = min(pixelCount, rgba.size / 4)
        if (n <= 0) return null

        val packed = IntArray(n)
        val lumas = FloatArray(n)
        for (i in 0 until n) {
            val r = rgba[i * 4].toInt() and 0xFF
            val g = rgba[i * 4 + 1].toInt() and 0xFF
            val b = rgba[i * 4 + 2].toInt() and 0xFF
            packed[i] = (r shl 16) or (g shl 8) or b
            lumas[i] = 0.299f * r + 0.587f * g + 0.114f * b
        }

        val order = (0 until n).sortedBy { lumas[it] }
        val drop = (n * TRIM_FRACTION).toInt()
        val kept = if (n - 2 * drop > 0) order.subList(drop, n - drop) else order

        var sr = 0L
        var sg = 0L
        var sb = 0L
        for (idx in kept) {
            val p = packed[idx]
            sr += (p shr 16) and 0xFF
            sg += (p shr 8) and 0xFF
            sb += p and 0xFF
        }
        val count = kept.size
        return SurfaceColor(
            r = (sr.toFloat() / count).roundToInt(),
            g = (sg.toFloat() / count).roundToInt(),
            b = (sb.toFloat() / count).roundToInt()
        )
    }
}
