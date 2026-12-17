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

    /** CSS-style strings, the formats people usually paste into design tools. */
    val cssRgb: String get() = "rgb($r, $g, $b)"

    val cssHsl: String
        get() {
            val (h, s, l) = toHsl()
            return "hsl($h, $s%, $l%)"
        }

    val hslText: String
        get() {
            val (h, s, l) = toHsl()
            return "HSL $h°, $s%, $l%"
        }
}

/** One reading of the center patch: its color plus how uneven the patch was (luma std-dev, 0..255). */
data class ColorSample(val color: SurfaceColor, val spread: Float) {
    /** Textured or edge-straddling patches give a less trustworthy average. */
    val isUneven: Boolean get() = spread > UNEVEN_SPREAD

    companion object {
        const val UNEVEN_SPREAD = 18f
    }
}

object SurfaceColorMath {

    /** Fraction of the darkest and brightest pixels dropped before averaging (specular glints, shadows). */
    private const val TRIM_FRACTION = 0.2f

    /** sRGB byte -> linear light, precomputed. */
    private val SRGB_TO_LINEAR = FloatArray(256) { i ->
        val c = i / 255f
        if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    }

    fun srgbToLinear(channel: Int): Float = SRGB_TO_LINEAR[channel.coerceIn(0, 255)]

    fun linearToSrgb(linear: Float): Int {
        val l = linear.coerceIn(0f, 1f)
        val c = if (l <= 0.0031308f) l * 12.92f else 1.055f * Math.pow(l.toDouble(), 1.0 / 2.4).toFloat() - 0.055f
        return (c * 255f).roundToInt().coerceIn(0, 255)
    }

    /**
     * Side length in pixels of the square patch sampled around the screen center.
     * ~4% of the short side: big enough to average out sensor noise and texture,
     * small enough to stay on one surface.
     */
    fun patchSizePx(viewportWidth: Int, viewportHeight: Int): Int {
        val shortSide = min(viewportWidth, viewportHeight)
        return (shortSide * 0.04f).roundToInt().coerceIn(8, 64)
    }

    /** Convenience wrapper returning only the color. */
    fun trimmedAverage(rgba: ByteArray, pixelCount: Int): SurfaceColor? = sample(rgba, pixelCount)?.color

    /**
     * Averages an RGBA8888 pixel buffer (as returned by `glReadPixels`), discarding the
     * darkest and brightest [TRIM_FRACTION] of pixels by luma. The average is taken in linear
     * light (what a mix of the pixels physically looks like), not on gamma-encoded values.
     * Returns null for an empty buffer.
     */
    fun sample(rgba: ByteArray, pixelCount: Int): ColorSample? {
        val n = min(pixelCount, rgba.size / 4)
        if (n <= 0) return null

        val packed = IntArray(n)
        val lumas = FloatArray(n)
        var lumaSum = 0.0
        for (i in 0 until n) {
            val r = rgba[i * 4].toInt() and 0xFF
            val g = rgba[i * 4 + 1].toInt() and 0xFF
            val b = rgba[i * 4 + 2].toInt() and 0xFF
            packed[i] = (r shl 16) or (g shl 8) or b
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            lumas[i] = luma
            lumaSum += luma
        }
        val lumaMean = lumaSum / n
        var variance = 0.0
        for (l in lumas) variance += (l - lumaMean) * (l - lumaMean)
        val spread = kotlin.math.sqrt(variance / n).toFloat()

        val order = (0 until n).sortedBy { lumas[it] }
        val drop = (n * TRIM_FRACTION).toInt()
        val kept = if (n - 2 * drop > 0) order.subList(drop, n - drop) else order

        var sr = 0.0
        var sg = 0.0
        var sb = 0.0
        for (idx in kept) {
            val p = packed[idx]
            sr += SRGB_TO_LINEAR[(p shr 16) and 0xFF]
            sg += SRGB_TO_LINEAR[(p shr 8) and 0xFF]
            sb += SRGB_TO_LINEAR[p and 0xFF]
        }
        val count = kept.size
        val color = SurfaceColor(
            r = linearToSrgb((sr / count).toFloat()),
            g = linearToSrgb((sg / count).toFloat()),
            b = linearToSrgb((sb / count).toFloat())
        )
        return ColorSample(color, spread)
    }

    /** CIE L*a*b* (D65) of an sRGB color. */
    fun toLab(c: SurfaceColor): FloatArray {
        val r = srgbToLinear(c.r)
        val g = srgbToLinear(c.g)
        val b = srgbToLinear(c.b)
        val x = (0.4124f * r + 0.3576f * g + 0.1805f * b) / 0.95047f
        val y = 0.2126f * r + 0.7152f * g + 0.0722f * b
        val z = (0.0193f * r + 0.1192f * g + 0.9505f * b) / 1.08883f
        fun f(t: Float): Float = if (t > 0.008856f) Math.cbrt(t.toDouble()).toFloat() else 7.787f * t + 16f / 116f
        val fx = f(x)
        val fy = f(y)
        val fz = f(z)
        return floatArrayOf(116f * fy - 16f, 500f * (fx - fy), 200f * (fy - fz))
    }

    /** CIE76 colour difference. ~2.3 is a just-noticeable difference. */
    fun deltaE(a: SurfaceColor, b: SurfaceColor): Float {
        val la = toLab(a)
        val lb = toLab(b)
        val dl = la[0] - lb[0]
        val da = la[1] - lb[1]
        val db = la[2] - lb[2]
        return kotlin.math.sqrt(dl * dl + da * da + db * db)
    }

    private val NAMED_COLORS = listOf(
        "Blanco" to SurfaceColor(245, 245, 242),
        "Crema" to SurfaceColor(240, 230, 200),
        "Beige" to SurfaceColor(215, 195, 160),
        "Gris claro" to SurfaceColor(195, 195, 195),
        "Gris" to SurfaceColor(128, 128, 128),
        "Gris oscuro" to SurfaceColor(70, 70, 70),
        "Negro" to SurfaceColor(20, 20, 20),
        "Rojo" to SurfaceColor(200, 30, 30),
        "Granate" to SurfaceColor(120, 20, 35),
        "Rosa" to SurfaceColor(240, 160, 180),
        "Terracota" to SurfaceColor(190, 95, 60),
        "Naranja" to SurfaceColor(240, 130, 30),
        "Marrón" to SurfaceColor(110, 70, 40),
        "Madera clara" to SurfaceColor(190, 145, 95),
        "Amarillo" to SurfaceColor(240, 210, 40),
        "Mostaza" to SurfaceColor(200, 160, 40),
        "Oliva" to SurfaceColor(120, 120, 40),
        "Verde claro" to SurfaceColor(150, 210, 120),
        "Verde" to SurfaceColor(40, 150, 60),
        "Verde oscuro" to SurfaceColor(25, 80, 40),
        "Turquesa" to SurfaceColor(50, 190, 180),
        "Azul claro" to SurfaceColor(140, 190, 230),
        "Azul" to SurfaceColor(40, 90, 200),
        "Azul marino" to SurfaceColor(20, 35, 90),
        "Lila" to SurfaceColor(190, 160, 220),
        "Morado" to SurfaceColor(110, 40, 140)
    )

    /** Index of the closest named color; matches the `color_names` string array (translated). */
    fun nearestNameIndex(c: SurfaceColor): Int =
        NAMED_COLORS.indices.minByOrNull { deltaE(c, NAMED_COLORS[it].second) }!!

    /** Closest everyday Spanish color name (nearest in L*a*b*). */
    fun nearestName(c: SurfaceColor): String =
        NAMED_COLORS.minByOrNull { deltaE(c, it.second) }!!.first
}
