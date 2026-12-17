package com.nordic.measure.domain

import kotlin.math.acos
import kotlin.math.sqrt

/** What a set of points measures. Values are in meters or m². */
enum class ResultKind {
    /** [total length] */
    TOTAL,
    /** [area] */
    AREA,
    /** [height] */
    HEIGHT
}

data class MeasureResult(val kind: ResultKind, val values: List<Float>)

object MeasureResults {

    /** The result for the points placed so far in [mode], or null if there aren't enough yet. */
    fun compute(mode: MeasurementMode, points: List<Vector3>): MeasureResult? {
        if (points.size < 2) return null
        return when (mode) {
            MeasurementMode.AREA ->
                if (points.size >= 3) MeasureResult(ResultKind.AREA, listOf(MeasurementMath.polygonArea3D(points)))
                else total(points)
            MeasurementMode.HEIGHT -> MeasureResult(
                ResultKind.HEIGHT,
                listOf(MeasurementMath.verticalDistance(points.first(), points.last()))
            )
            MeasurementMode.LINE -> total(points)
        }
    }

    private fun total(points: List<Vector3>): MeasureResult {
        var sum = 0f
        for (i in 0 until points.size - 1) sum += MeasurementMath.distance3D(points[i], points[i + 1])
        return MeasureResult(ResultKind.TOTAL, listOf(sum))
    }

    /** Interior angle in degrees at [vertex] between the segments to [prev] and [next]. */
    fun angleDeg(prev: Vector3, vertex: Vector3, next: Vector3): Float? {
        val a = prev - vertex
        val b = next - vertex
        val la = a.length()
        val lb = b.length()
        if (la < MIN_EDGE_M || lb < MIN_EDGE_M) return null
        val cos = (a.dot(b) / (la * lb)).coerceIn(-1f, 1f)
        return Math.toDegrees(acos(cos).toDouble()).toFloat()
    }

    private const val MIN_EDGE_M = 0.005f
}

operator fun Vector3.minus(o: Vector3) = Vector3(x - o.x, y - o.y, z - o.z)
fun Vector3.dot(o: Vector3) = x * o.x + y * o.y + z * o.z
fun Vector3.length() = sqrt(dot(this))

/** Applies a length calibration factor: lengths × f, areas × f². */
fun MeasureResult.scaled(f: Float): MeasureResult {
    if (f == 1f) return this
    val f2 = f * f
    val v = values
    val scaled = when (kind) {
        ResultKind.TOTAL, ResultKind.HEIGHT -> v.map { it * f }
        ResultKind.AREA -> v.map { it * f2 }
    }
    return copy(values = scaled)
}

/**
 * Calibration against a known length: the user measures something whose real size they know and
 * types it in. Corrections larger than [MAX_CORRECTION] are refused, since they point to a bad
 * measurement rather than a scale error. Prefer a long reference (≥ 50 cm): on a short one
 * a few millimetres of placement error become a large percentage.
 */
object Calibration {
    const val MAX_CORRECTION = 0.10f
    const val MIN_REFERENCE_M = 0.20f

    /** Factor to apply to raw lengths, or null if the reference is too short or too far off. */
    fun factorFor(measuredMeters: Float, realMeters: Float): Float? {
        if (measuredMeters < MIN_REFERENCE_M || realMeters <= 0f) return null
        val f = realMeters / measuredMeters
        return f.takeIf { kotlin.math.abs(it - 1f) <= MAX_CORRECTION }
    }
}
