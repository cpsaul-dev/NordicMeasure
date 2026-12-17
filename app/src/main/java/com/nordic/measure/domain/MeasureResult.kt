package com.nordic.measure.domain

import kotlin.math.acos
import kotlin.math.abs
import kotlin.math.sqrt

/** What a set of points measures. Values are in meters, m² or m³. */
enum class ResultKind {
    /** [total length] */
    TOTAL,
    /** [area] */
    AREA,
    /** [height] */
    HEIGHT,
    /** [width, depth, area, perimeter] */
    RECT,
    /** [length, width, height, volume] */
    BOX
}

data class MeasureResult(val kind: ResultKind, val values: List<Float>)

/** Rectangle or box built from tapped points; [corners] are in drawing order (base, then top). */
data class MeasuredShape(val corners: List<Vector3>, val edges: List<Pair<Vector3, Vector3>>)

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
            MeasurementMode.RECT -> rect(points.take(3))?.let { (w, d) ->
                MeasureResult(ResultKind.RECT, listOf(w, d, w * d, 2f * (w + d)))
            } ?: total(points.take(2))
            MeasurementMode.BOX -> box(points.take(4))?.let { (l, w, h) ->
                MeasureResult(ResultKind.BOX, listOf(l, w, h, l * w * h))
            } ?: rect(points.take(3))?.let { (w, d) ->
                MeasureResult(ResultKind.RECT, listOf(w, d, w * d, 2f * (w + d)))
            } ?: total(points.take(2))
            MeasurementMode.LINE -> total(points)
        }
    }

    /** How many points [mode] uses; further taps are ignored. null = unlimited. */
    fun maxPoints(mode: MeasurementMode): Int? = when (mode) {
        MeasurementMode.HEIGHT -> 2
        MeasurementMode.RECT -> 3
        MeasurementMode.BOX -> 4
        else -> null
    }

    private fun total(points: List<Vector3>): MeasureResult {
        var sum = 0f
        for (i in 0 until points.size - 1) sum += MeasurementMath.distance3D(points[i], points[i + 1])
        return MeasureResult(ResultKind.TOTAL, listOf(sum))
    }

    private fun rect(p: List<Vector3>): Pair<Float, Float>? {
        val shape = rectangle(p) ?: return null
        val c = shape.corners
        return MeasurementMath.distance3D(c[0], c[1]) to MeasurementMath.distance3D(c[1], c[2])
    }

    private fun box(p: List<Vector3>): Triple<Float, Float, Float>? {
        val shape = box3D(p) ?: return null
        val c = shape.corners
        return Triple(
            MeasurementMath.distance3D(c[0], c[1]),
            MeasurementMath.distance3D(c[1], c[2]),
            MeasurementMath.distance3D(c[0], c[4])
        )
    }

    /**
     * Rectangle from A, B (one side) and C (any point on the opposite side): the depth is C's
     * distance to line AB. Returns corners A, B, B', A' or null if the points are degenerate.
     */
    fun rectangle(p: List<Vector3>): MeasuredShape? {
        if (p.size < 3) return null
        val a = p[0]
        val u = p[1] - a
        val w = u.length()
        if (w < MIN_EDGE_M) return null
        val uHat = u / w
        val v = p[2] - a
        val vPerp = v - uHat * v.dot(uHat)
        if (vPerp.length() < MIN_EDGE_M) return null
        val corners = listOf(a, p[1], p[1] + vPerp, a + vPerp)
        return MeasuredShape(corners, loop(corners))
    }

    /** Box: rectangle base from the first 3 points, height = 4th point's distance to the base plane. */
    fun box3D(p: List<Vector3>): MeasuredShape? {
        if (p.size < 4) return null
        val base = rectangle(p) ?: return null
        val c = base.corners
        val n = (c[1] - c[0]).cross(c[3] - c[0]).normalized() ?: return null
        val h = (p[3] - c[0]).dot(n)
        if (abs(h) < MIN_EDGE_M) return null
        val up = n * h
        val top = c.map { it + up }
        val edges = loop(c) + loop(top) + c.indices.map { c[it] to top[it] }
        return MeasuredShape(c + top, edges)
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

    private fun loop(c: List<Vector3>) = c.indices.map { c[it] to c[(it + 1) % c.size] }

    private const val MIN_EDGE_M = 0.005f
}

operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)
operator fun Vector3.minus(o: Vector3) = Vector3(x - o.x, y - o.y, z - o.z)
operator fun Vector3.times(s: Float) = Vector3(x * s, y * s, z * s)
operator fun Vector3.div(s: Float) = Vector3(x / s, y / s, z / s)
fun Vector3.dot(o: Vector3) = x * o.x + y * o.y + z * o.z
fun Vector3.cross(o: Vector3) = Vector3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
fun Vector3.length() = sqrt(dot(this))
fun Vector3.normalized(): Vector3? = length().takeIf { it > 1e-6f }?.let { this / it }

/** Applies a length calibration factor: lengths × f, areas × f², volumes × f³. */
fun MeasureResult.scaled(f: Float): MeasureResult {
    if (f == 1f) return this
    val f2 = f * f
    val v = values
    val scaled = when (kind) {
        ResultKind.TOTAL, ResultKind.HEIGHT -> v.map { it * f }
        ResultKind.AREA -> v.map { it * f2 }
        ResultKind.RECT -> listOf(v[0] * f, v[1] * f, v[2] * f2, v[3] * f)
        ResultKind.BOX -> listOf(v[0] * f, v[1] * f, v[2] * f, v[3] * f2 * f)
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
