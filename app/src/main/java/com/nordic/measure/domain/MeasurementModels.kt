package com.nordic.measure.domain

import kotlin.math.abs
import kotlin.math.sqrt

data class Vector3(
    val x: Float,
    val y: Float,
    val z: Float
)

data class ScreenPoint(
    val x: Float,
    val y: Float,
    val isVisible: Boolean
)

data class ScreenSegment(
    val startX: Float,
    val startY: Float,
    val endX: Float,
    val endY: Float
)

enum class MeasurementMode {
    LINE,
    AREA,
    HEIGHT
}

enum class DepthEngineTier(val label: String) {
    RAW_DEPTH("Raw Depth API"),
    DEPTH_API("Depth API"),
    ARCORE_PLANE("ARCore Planos"),
    INSTANT_PLACEMENT("Instant Placement"),
    SEARCHING("Calibrando…")
}

data class MeasureAnchorPoint(
    val id: Long,
    val worldPos: Vector3,
    val screenPos: ScreenPoint = ScreenPoint(0f, 0f, false),
    val confidence: Float = 1f,
    val hasPersistentAnchor: Boolean = false
)

data class MeasureSegment(
    val start: MeasureAnchorPoint,
    val end: MeasureAnchorPoint,
    val distanceMeters: Float
)

data class MeasurementRecord(
    val id: Long,
    val mode: MeasurementMode,
    val formattedValue: String,
    val pointCount: Int,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class ReticleState(
    val isTracking: Boolean = false,
    val hasValidHit: Boolean = false,
    val worldPos: Vector3? = null,
    val confidence: Float = 0f,
    val tier: DepthEngineTier = DepthEngineTier.SEARCHING,
    val isOnPlane: Boolean = false,
    val rawDepthMeters: Float? = null,
    val statusHint: String? = null,
    /** World-space in-plane basis (hit pose X and Z axes), used to lay the reticle flat on the surface. */
    val surfaceTangentX: Vector3? = null,
    val surfaceTangentZ: Vector3? = null,
    /** Screen-space outline of a circle lying on the surface, centred on the hit. Empty = draw flat circle. */
    val surfaceOutline: List<ScreenPoint> = emptyList(),
    /** Valid hit, but the reading is likely off (far, no plane, or depth sensor disagrees). */
    val isUncertain: Boolean = false,
    /** What the reticle position was snapped to, if anything. */
    val snap: SnapKind = SnapKind.NONE
)

enum class SnapKind {
    NONE,
    /** Snapped onto an existing measurement point (e.g. to close an area). */
    POINT,
    /** Snapped onto the edge of a detected plane. */
    EDGE
}

data class LevelState(
    val rawPitchDeg: Float = 0f,
    val rawRollDeg: Float = 0f,
    val tarePitchDeg: Float = 0f,
    val tareRollDeg: Float = 0f,
    val isFlatMode: Boolean = true
) {
    val pitchDeg: Float get() = rawPitchDeg - tarePitchDeg
    val rollDeg: Float get() = rawRollDeg - tareRollDeg

    val isZeroed: Boolean
        get() = if (isFlatMode) {
            abs(pitchDeg) <= 0.5f && abs(rollDeg) <= 0.5f
        } else {
            abs(rollDeg) <= 0.5f || abs(abs(rollDeg) - 90f) <= 0.5f
        }

    val hasTare: Boolean get() = tarePitchDeg != 0f || tareRollDeg != 0f

    companion object {
        /**
         * Hysteresis-aware mode switching to avoid flickering near the 35° threshold.
         */
        fun computeFlatModeWithHysteresis(
            wasFlat: Boolean,
            pitchDeg: Float,
            rollDeg: Float
        ): Boolean {
            val maxTilt = maxOf(abs(pitchDeg), abs(rollDeg))
            return if (wasFlat) {
                maxTilt < 38f
            } else {
                maxTilt < 32f
            }
        }
    }
}

object MeasurementMath {
    /**
     * Outlier-resistant average of 3D samples: start from the per-axis median, drop samples further
     * than twice the median spread (min [minKeepRadius]) from it, and average the rest.
     */
    fun robustAverage(samples: List<Vector3>, minKeepRadius: Float = 0.01f): Vector3? {
        if (samples.isEmpty()) return null
        if (samples.size <= 2) return mean(samples)
        val med = Vector3(
            median(samples.map { it.x }),
            median(samples.map { it.y }),
            median(samples.map { it.z })
        )
        val dists = samples.map { distance3D(it, med) }
        val keepRadius = maxOf(minKeepRadius, 2f * median(dists))
        val kept = samples.filterIndexed { i, _ -> dists[i] <= keepRadius }
        return mean(kept.ifEmpty { samples })
    }

    /**
     * Closest point to (px, pz) on the closed polygon given as interleaved x,z pairs.
     * Returns (x, z, distance) or null if the polygon has fewer than 2 vertices.
     */
    fun closestPointOnPolygonEdge(px: Float, pz: Float, polygonXz: FloatArray): Triple<Float, Float, Float>? {
        val n = polygonXz.size / 2
        if (n < 2) return null
        var bestX = 0f
        var bestZ = 0f
        var bestD2 = Float.MAX_VALUE
        for (i in 0 until n) {
            val ax = polygonXz[2 * i]
            val az = polygonXz[2 * i + 1]
            val bx = polygonXz[2 * ((i + 1) % n)]
            val bz = polygonXz[2 * ((i + 1) % n) + 1]
            val ex = bx - ax
            val ez = bz - az
            val len2 = ex * ex + ez * ez
            val t = if (len2 <= 1e-9f) 0f else (((px - ax) * ex + (pz - az) * ez) / len2).coerceIn(0f, 1f)
            val cx = ax + t * ex
            val cz = az + t * ez
            val d2 = (px - cx) * (px - cx) + (pz - cz) * (pz - cz)
            if (d2 < bestD2) {
                bestD2 = d2
                bestX = cx
                bestZ = cz
            }
        }
        return Triple(bestX, bestZ, sqrt(bestD2))
    }

    private fun mean(v: List<Vector3>): Vector3 = Vector3(
        v.sumOf { it.x.toDouble() }.toFloat() / v.size,
        v.sumOf { it.y.toDouble() }.toFloat() / v.size,
        v.sumOf { it.z.toDouble() }.toFloat() / v.size
    )

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }

    fun distance3D(a: Vector3, b: Vector3): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val dz = b.z - a.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun verticalDistance(a: Vector3, b: Vector3): Float = abs(b.y - a.y)

    /**
     * Computes polygon area in 3D using Newell's method (works on arbitrary tilted planes:
     * floors, walls, tables).
     */
    fun polygonArea3D(points: List<Vector3>): Float {
        if (points.size < 3) return 0f
        var nx = 0f
        var ny = 0f
        var nz = 0f
        for (i in points.indices) {
            val current = points[i]
            val next = points[(i + 1) % points.size]
            nx += (current.y - next.y) * (current.z + next.z)
            ny += (current.z - next.z) * (current.x + next.x)
            nz += (current.x - next.x) * (current.y + next.y)
        }
        return 0.5f * sqrt(nx * nx + ny * ny + nz * nz)
    }
}
