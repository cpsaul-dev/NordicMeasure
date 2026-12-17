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
