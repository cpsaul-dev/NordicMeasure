package com.nordic.measure.ar

import android.content.Context
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.LightEstimate
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.nordic.measure.domain.DepthEngineTier
import com.nordic.measure.domain.ArHint
import com.nordic.measure.domain.SurfaceKind
import com.nordic.measure.domain.MeasurementMath
import com.nordic.measure.domain.ProximityGuard
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.domain.SnapKind
import com.nordic.measure.domain.ScreenPoint
import com.nordic.measure.domain.Vector3
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * ARCore measurement engine tuned for accuracy and low latency:
 * - Enforces valid physical range (0.30 m – 4.5 m) so distant surfaces do not produce bogus hits.
 * - Samples 16-bit Raw Depth every 5th frame to keep CPU/Binder overhead minimal.
 * - Uses persistent ARCore Anchors to prevent drift.
 */
class ArDepthEngine {

    var activeDepthTier: DepthEngineTier = DepthEngineTier.ARCORE_PLANE
        private set

    private var frameCounter = 0
    private var cachedRawSample: RawDepthSample? = null
    private val proximity = ProximityGuard()

    data class RawDepthSample(
        val distanceMeters: Float,
        val confidence: Float
    )

    fun createConfiguredSession(context: Context): Session {
        val session = Session(context)
        val config = Config(session).apply {
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            instantPlacementMode = Config.InstantPlacementMode.DISABLED
            focusMode = Config.FocusMode.AUTO
            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
            // Needed for Frame.lightEstimate.pixelIntensity (low-light warning / torch suggestion).
            lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY

            // AUTOMATIC is required for Frame.hitTest() to return DepthPoint hits; RAW_DEPTH_ONLY
            // only exposes the raw image, so on textureless/dark/reflective surfaces with no plane
            // or oriented feature point the reticle never found a hit. Raw depth is still
            // available under AUTOMATIC, so we keep sampling it when the device supports it.
            depthMode = when {
                session.isDepthModeSupported(Config.DepthMode.AUTOMATIC) -> {
                    activeDepthTier =
                        if (session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY)) DepthEngineTier.RAW_DEPTH
                        else DepthEngineTier.DEPTH_API
                    Config.DepthMode.AUTOMATIC
                }
                else -> {
                    activeDepthTier = DepthEngineTier.ARCORE_PLANE
                    Config.DepthMode.DISABLED
                }
            }
        }
        session.configure(config)
        return session
    }

    private var lowLight = false

    /**
     * Updates the low-light flag from ARCore's ambient intensity estimate (0 = black, 1 = white;
     * 0.466 is middle grey), with hysteresis so it doesn't flicker around the threshold.
     */
    private fun updateLowLight(frame: Frame) {
        val estimate = runCatching { frame.lightEstimate }.getOrNull()
        if (frame.camera.trackingFailureReason == TrackingFailureReason.INSUFFICIENT_LIGHT) {
            lowLight = true
            return
        }
        if (estimate == null || estimate.state != LightEstimate.State.VALID) return
        val intensity = estimate.pixelIntensity
        lowLight = if (lowLight) intensity < LOW_LIGHT_EXIT else intensity < LOW_LIGHT_ENTER
    }

    fun evaluateCenterReticle(
        frame: Frame,
        viewportWidth: Int,
        viewportHeight: Int
    ): ReticleState {
        updateLowLight(frame)
        return evaluateCenterReticleInner(frame, viewportWidth, viewportHeight).copy(isLowLight = lowLight)
    }

    private fun evaluateCenterReticleInner(
        frame: Frame,
        viewportWidth: Int,
        viewportHeight: Int
    ): ReticleState {
        val camera = frame.camera
        if (camera.trackingState != TrackingState.TRACKING || viewportWidth <= 0 || viewportHeight <= 0) {
            return ReticleState(
                isTracking = false,
                hasValidHit = false,
                tier = DepthEngineTier.SEARCHING,
                statusHint = trackingFailureHint(camera.trackingFailureReason) ?: ArHint.MOVE_GENTLY
            )
        }

        val cx = viewportWidth / 2f
        val cy = viewportHeight / 2f

        // Throttle Raw Depth image acquisition to every 5th frame to eliminate lag
        frameCounter++
        if (frameCounter % 5 == 0 && activeDepthTier == DepthEngineTier.RAW_DEPTH) {
            cachedRawSample = sampleCenterRawDepthWindow(frame)
        }
        val rawConfidence = cachedRawSample?.confidence ?: 0f

        val hits = frame.hitTest(cx, cy)
        val bestHit = findBestHit(hits)
        // ARCore usually loses the hit before reaching the minimum distance, so the guard also uses
        // other hits on the ray, confident raw depth and "hit lost right after being near".
        val confidentRaw = cachedRawSample?.takeIf { it.confidence >= RAW_TRUST_CONFIDENCE }
        val tooClose = proximity.update(
            nowMs = android.os.SystemClock.uptimeMillis(),
            hitDistance = bestHit?.distance,
            otherNearestM = if (bestHit == null) hits.firstOrNull()?.distance else null,
            rawDepthM = confidentRaw?.distanceMeters
        )
        if (tooClose) {
            return ReticleState(
                isTracking = true,
                hasValidHit = false,
                tier = DepthEngineTier.SEARCHING,
                statusHint = ArHint.TOO_CLOSE
            )
        }
        if (bestHit != null) {
            val dist = bestHit.distance
            if (dist > MAX_VALID_DISTANCE_M) {
                return ReticleState(
                    isTracking = true,
                    hasValidHit = false,
                    tier = DepthEngineTier.SEARCHING,
                    statusHint = ArHint.TOO_FAR
                )
            }

            val resolved = resolveHit(bestHit)
            val pose = bestHit.hitPose
            val isOnPlane = resolved.isOnPlane

            // Cross-check the hit against the raw depth sensor at the screen centre. Raw depth is
            // z-depth, which equals the ray length at the optical centre.
            val raw = cachedRawSample
            val rawDisagrees = raw != null && raw.confidence >= RAW_TRUST_CONFIDENCE &&
                abs(raw.distanceMeters - dist) > maxOf(RAW_MISMATCH_MIN_M, RAW_MISMATCH_FRACTION * dist)
            val uncertain = rawDisagrees || (!isOnPlane && dist > UNCERTAIN_NO_PLANE_DISTANCE_M)

            val baseConfidence = if (isOnPlane) 0.90f else 0.72f
            return ReticleState(
                isTracking = true,
                hasValidHit = true,
                worldPos = resolved.position,
                confidence = if (uncertain) minOf(baseConfidence, 0.45f) else maxOf(baseConfidence, rawConfidence),
                tier = activeDepthTier,
                isOnPlane = isOnPlane,
                rawDepthMeters = raw?.distanceMeters,
                statusHint = if (uncertain) ArHint.UNCERTAIN else null,
                surfaceKind = resolved.surfaceKind,
                // Hit pose Y axis is the surface normal for Plane, oriented Point and DepthPoint hits,
                // so X/Z span the surface itself.
                surfaceTangentX = pose.xAxis.toVector3(),
                surfaceTangentZ = pose.zAxis.toVector3(),
                isUncertain = uncertain,
                snap = if (resolved.snappedToEdge) SnapKind.EDGE else SnapKind.NONE
            )
        }

        return ReticleState(
            isTracking = true,
            hasValidHit = false,
            tier = DepthEngineTier.SEARCHING,
            statusHint = ArHint.NO_SURFACE
        )
    }

    /** A centre hit after plane priority and edge snapping. */
    data class ResolvedHit(
        val position: Vector3,
        val isOnPlane: Boolean,
        val snappedToEdge: Boolean,
        val surfaceKind: SurfaceKind? = null
    )

    /**
     * Anchors a new point at the centre hit. Uses the hit's own anchor (attached to its plane or
     * point, so it follows their refinement) unless it was snapped to a plane edge, in which case
     * the snapped position is anchored in world space.
     */
    fun createCenterAnchor(session: Session, frame: Frame, viewportWidth: Int, viewportHeight: Int): Anchor? {
        if (frame.camera.trackingState != TrackingState.TRACKING || viewportWidth <= 0 || viewportHeight <= 0) {
            return null
        }
        if (proximity.isTooClose) return null
        val bestHit = findBestHit(frame.hitTest(viewportWidth / 2f, viewportHeight / 2f)) ?: return null
        if (bestHit.distance !in MIN_VALID_DISTANCE_M..MAX_VALID_DISTANCE_M) return null
        val resolved = resolveHit(bestHit)
        return runCatching {
            if (resolved.snappedToEdge) {
                val p = resolved.position
                session.createAnchor(com.google.ar.core.Pose.makeTranslation(p.x, p.y, p.z))
            } else {
                bestHit.createAnchor()
            }
        }.getOrNull()
    }

    /** Snaps a plane hit onto the plane's edge when it is within [EDGE_SNAP_M] of it. */
    private fun resolveHit(hit: HitResult): ResolvedHit {
        val pose = hit.hitPose
        val world = Vector3(pose.tx(), pose.ty(), pose.tz())
        val plane = hit.trackable as? Plane ?: return ResolvedHit(world, isOnPlane = false, snappedToEdge = false)

        val snapped = runCatching {
            val center = plane.centerPose
            val local = center.inverse().transformPoint(floatArrayOf(world.x, world.y, world.z))
            val polygonBuf = plane.polygon
            val polygon = FloatArray(polygonBuf.remaining()).also { polygonBuf.duplicate().get(it) }
            val (ex, ez, d) = MeasurementMath.closestPointOnPolygonEdge(local[0], local[2], polygon)
                ?: return@runCatching null
            if (d > EDGE_SNAP_M) return@runCatching null
            val w = center.transformPoint(floatArrayOf(ex, 0f, ez))
            Vector3(w[0], w[1], w[2])
        }.getOrNull()

        val kind = when (plane.type) {
            Plane.Type.HORIZONTAL_UPWARD_FACING -> SurfaceKind.FLOOR
            Plane.Type.HORIZONTAL_DOWNWARD_FACING -> SurfaceKind.CEILING
            Plane.Type.VERTICAL -> SurfaceKind.WALL
            else -> null
        }
        return ResolvedHit(snapped ?: world, isOnPlane = true, snappedToEdge = snapped != null, surfaceKind = kind)
    }

    /**
     * Picks the hit to measure from. ARCore returns hits sorted by distance; we take the nearest
     * usable one, but prefer a detected plane (more stable than a single depth/feature point) when
     * it is essentially at the same depth, so a plane behind an object is never chosen.
     */
    private fun findBestHit(hits: List<HitResult>): HitResult? {
        var nearest: HitResult? = null
        for (hit in hits) {
            val trackable = hit.trackable
            val isPlane = trackable is Plane && trackable.isPoseInPolygon(hit.hitPose)
            val usable = isPlane ||
                (trackable is Point && trackable.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL) ||
                (trackable is DepthPoint && trackable.trackingState == TrackingState.TRACKING)
            if (!usable) continue
            val first = nearest
            if (first == null) {
                if (isPlane) return hit
                nearest = hit
                continue
            }
            if (hit.distance - first.distance > maxOf(PLANE_PREFER_MIN_M, PLANE_PREFER_FRACTION * first.distance)) {
                break
            }
            if (isPlane) return hit
        }
        return nearest
    }

    private fun sampleCenterRawDepthWindow(frame: Frame): RawDepthSample? {
        return try {
            frame.acquireRawDepthImage16Bits().use { depthImg ->
                frame.acquireRawDepthConfidenceImage().use { confImg ->
                    val depthPlane = depthImg.planes[0]
                    val confPlane = confImg.planes[0]
                    val depthBuf = depthPlane.buffer.order(ByteOrder.LITTLE_ENDIAN)
                    val confBuf = confPlane.buffer

                    val cx = depthImg.width / 2
                    val cy = depthImg.height / 2

                    var weightedDepthSum = 0f
                    var weightSum = 0f
                    var maxConf = 0f

                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val px = (cx + dx).coerceIn(0, depthImg.width - 1)
                            val py = (cy + dy).coerceIn(0, depthImg.height - 1)

                            val confOffset = py * confPlane.rowStride + px * confPlane.pixelStride
                            val conf = (confBuf.get(confOffset).toInt() and 0xFF) / 255f

                            val depthOffset = py * depthPlane.rowStride + px * depthPlane.pixelStride
                            val depthMm = depthBuf.getShort(depthOffset).toInt() and 0xFFFF

                            // Near readings are kept so the proximity guard can see them.
                            if (depthMm in 1..4500 && conf > 0.30f) {
                                weightedDepthSum += (depthMm / 1000f) * conf
                                weightSum += conf
                                if (conf > maxConf) maxConf = conf
                            }
                        }
                    }

                    if (weightSum > 0f) {
                        RawDepthSample(
                            distanceMeters = weightedDepthSum / weightSum,
                            confidence = maxConf
                        )
                    } else null
                }
            }
        } catch (_: NotYetAvailableException) {
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun trackingFailureHint(reason: TrackingFailureReason): ArHint? = when (reason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> ArHint.LOW_LIGHT
        TrackingFailureReason.EXCESSIVE_MOTION -> ArHint.EXCESSIVE_MOTION
        TrackingFailureReason.INSUFFICIENT_FEATURES -> ArHint.FEW_FEATURES
        TrackingFailureReason.CAMERA_UNAVAILABLE -> ArHint.CAMERA_UNAVAILABLE
        TrackingFailureReason.BAD_STATE -> ArHint.RESTARTING
        TrackingFailureReason.NONE -> null
    }

    /** A CPU copy of the smoothed depth map (millimetres), so several lookups need one acquire. */
    class DepthSnapshot(val width: Int, val height: Int, val mm: ShortArray) {
        fun depthMetersAt(u: Float, v: Float): Float {
            if (u < 0f || v < 0f || u > 1f || v > 1f) return 0f
            val x = (u * width).toInt().coerceIn(0, width - 1)
            val y = (v * height).toInt().coerceIn(0, height - 1)
            return (mm[y * width + x].toInt() and 0xFFFF) / 1000f
        }
    }

    /** Copies the current smoothed depth map, or null if depth is off or not ready yet. */
    fun captureDepth(frame: Frame): DepthSnapshot? {
        if (activeDepthTier != DepthEngineTier.RAW_DEPTH && activeDepthTier != DepthEngineTier.DEPTH_API) return null
        return try {
            frame.acquireDepthImage16Bits().use { img ->
                val plane = img.planes[0]
                val buf = plane.buffer.order(ByteOrder.nativeOrder())
                val w = img.width
                val h = img.height
                val out = ShortArray(w * h)
                for (y in 0 until h) {
                    for (x in 0 until w) {
                        out[y * w + x] = buf.getShort(y * plane.rowStride + x * plane.pixelStride)
                    }
                }
                DepthSnapshot(w, h, out)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Splits a world segment into [pieces] parts and marks each as occluded when the real scene
     * (depth map) is clearly in front of the part's midpoint. Returns null if nothing is hidden,
     * so callers keep drawing the plain segment.
     */
    fun occlusionPieces(
        frame: Frame,
        depth: DepthSnapshot,
        a: Vector3,
        b: Vector3,
        viewMatrix: FloatArray,
        vpMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int,
        pieces: Int = OCCLUSION_PIECES
    ): List<com.nordic.measure.domain.SegmentPiece>? {
        val parts = ArrayList<com.nordic.measure.domain.SegmentPiece>(pieces)
        val viewPts = FloatArray(pieces * 2)
        val camDepth = FloatArray(pieces)
        val segs = arrayOfNulls<com.nordic.measure.domain.ScreenSegment>(pieces)
        val cam = FloatArray(4)
        for (i in 0 until pieces) {
            val t0 = i / pieces.toFloat()
            val t1 = (i + 1) / pieces.toFloat()
            val p0 = lerp(a, b, t0)
            val p1 = lerp(a, b, t1)
            segs[i] = projectSegmentToScreen(p0, p1, vpMatrix, viewportWidth, viewportHeight)
            val mid = lerp(a, b, (t0 + t1) / 2f)
            Matrix.multiplyMV(cam, 0, viewMatrix, 0, floatArrayOf(mid.x, mid.y, mid.z, 1f), 0)
            camDepth[i] = -cam[2]
            val sp = projectToScreenWithVp(mid, vpMatrix, viewportWidth, viewportHeight)
            viewPts[2 * i] = sp.x
            viewPts[2 * i + 1] = sp.y
        }
        val tex = FloatArray(pieces * 2)
        runCatching {
            frame.transformCoordinates2d(
                com.google.ar.core.Coordinates2d.VIEW, viewPts,
                com.google.ar.core.Coordinates2d.TEXTURE_NORMALIZED, tex
            )
        }.onFailure { return null }
        var anyHidden = false
        for (i in 0 until pieces) {
            val seg = segs[i] ?: continue
            val scene = depth.depthMetersAt(tex[2 * i], tex[2 * i + 1])
            val hidden = com.nordic.measure.domain.Occlusion.isBehindScene(camDepth[i], scene)
            if (hidden) anyHidden = true
            parts += com.nordic.measure.domain.SegmentPiece(seg, hidden)
        }
        return parts.takeIf { anyHidden }
    }

    private fun lerp(a: Vector3, b: Vector3, t: Float) =
        Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

    fun projectToScreen(
        worldPos: Vector3,
        viewMatrix: FloatArray,
        projectionMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int
    ): ScreenPoint {
        val vpMatrix = FloatArray(16)
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        return projectToScreenWithVp(worldPos, vpMatrix, viewportWidth, viewportHeight)
    }

    fun projectToScreenWithVp(
        worldPos: Vector3,
        vpMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int
    ): ScreenPoint {
        val worldVec = floatArrayOf(worldPos.x, worldPos.y, worldPos.z, 1f)
        val clipVec = FloatArray(4)
        Matrix.multiplyMV(clipVec, 0, vpMatrix, 0, worldVec, 0)

        val w = clipVec[3]
        if (w <= 0.05f) {
            return ScreenPoint(0f, 0f, isVisible = false)
        }

        val ndcX = clipVec[0] / w
        val ndcY = clipVec[1] / w
        val screenX = (ndcX + 1f) * 0.5f * viewportWidth
        val screenY = (1f - ndcY) * 0.5f * viewportHeight

        val visible = ndcX in -1.5f..1.5f && ndcY in -1.5f..1.5f
        return ScreenPoint(screenX, screenY, visible)
    }

    /**
     * Projects a 3D segment to 2D screen space with homogeneous near-plane clipping (w >= 0.05).
     * Ensures lines remain accurately drawn even when one endpoint is off-screen or behind the camera.
     */
    fun projectSegmentToScreen(
        worldA: Vector3,
        worldB: Vector3,
        vpMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int
    ): com.nordic.measure.domain.ScreenSegment? {
        val clipA = FloatArray(4)
        val clipB = FloatArray(4)
        Matrix.multiplyMV(clipA, 0, vpMatrix, 0, floatArrayOf(worldA.x, worldA.y, worldA.z, 1f), 0)
        Matrix.multiplyMV(clipB, 0, vpMatrix, 0, floatArrayOf(worldB.x, worldB.y, worldB.z, 1f), 0)

        return clipAndProjectSegment(clipA, clipB, viewportWidth, viewportHeight)
    }

    /**
     * Projects a small circle lying on the hit surface (in the plane spanned by the hit pose X/Z axes)
     * so the reticle can be drawn with the surface's perspective, like it is "stuck" to it.
     * Returns an empty list if any point falls behind the near plane.
     */
    fun projectSurfaceOutline(
        reticle: ReticleState,
        vpMatrix: FloatArray,
        viewportWidth: Int,
        viewportHeight: Int,
        segments: Int = RETICLE_OUTLINE_SEGMENTS,
        radiusMeters: Float = 0.08f
    ): List<ScreenPoint> {
        val c = reticle.worldPos ?: return emptyList()
        val tx = reticle.surfaceTangentX ?: return emptyList()
        val tz = reticle.surfaceTangentZ ?: return emptyList()
        val out = ArrayList<ScreenPoint>(segments)
        for (i in 0 until segments) {
            val a = (2.0 * Math.PI * i / segments)
            val ca = kotlin.math.cos(a).toFloat() * radiusMeters
            val sa = kotlin.math.sin(a).toFloat() * radiusMeters
            val p = Vector3(
                c.x + tx.x * ca + tz.x * sa,
                c.y + tx.y * ca + tz.y * sa,
                c.z + tx.z * ca + tz.z * sa
            )
            val sp = projectToScreenWithVp(p, vpMatrix, viewportWidth, viewportHeight)
            if (!sp.isVisible) return emptyList()
            out.add(sp)
        }
        return out
    }

    companion object {
        const val OCCLUSION_PIECES = 8
        const val RETICLE_OUTLINE_SEGMENTS = 32

        private fun FloatArray.toVector3() = Vector3(this[0], this[1], this[2])

        const val MIN_VALID_DISTANCE_M = ProximityGuard.MIN_DISTANCE_M
        const val MAX_VALID_DISTANCE_M = 4.50f

        /** A plane hit up to this much further than the nearest hit still wins over it. */
        private const val PLANE_PREFER_MIN_M = 0.03f
        private const val PLANE_PREFER_FRACTION = 0.03f
        /** Plane hits this close to the plane's edge snap onto it. */
        private const val EDGE_SNAP_M = 0.02f
        /** Raw depth disagreeing with the hit by more than this flags the reading as doubtful. */
        private const val RAW_MISMATCH_MIN_M = 0.10f
        private const val RAW_MISMATCH_FRACTION = 0.08f
        private const val RAW_TRUST_CONFIDENCE = 0.5f
        /** Beyond this, a hit that isn't on a detected plane is flagged as doubtful. */
        private const val UNCERTAIN_NO_PLANE_DISTANCE_M = 3.0f
        /** Ambient pixel intensity below which the scene counts as dark (and above which it stops). */
        private const val LOW_LIGHT_ENTER = 0.15f
        private const val LOW_LIGHT_EXIT = 0.22f

        internal fun clipAndProjectSegment(
            clipA: FloatArray,
            clipB: FloatArray,
            viewportWidth: Int,
            viewportHeight: Int,
            nearW: Float = 0.05f
        ): com.nordic.measure.domain.ScreenSegment? {
            val aw = clipA[3]
            val bw = clipB[3]
            if (aw < nearW && bw < nearW) return null

            val a = clipA.copyOf()
            val b = clipB.copyOf()

            if (aw < nearW) {
                val t = (nearW - aw) / (bw - aw)
                for (i in 0..3) a[i] = aw.let { clipA[i] + t * (clipB[i] - clipA[i]) }
            } else if (bw < nearW) {
                val t = (nearW - bw) / (aw - bw)
                for (i in 0..3) b[i] = clipB[i] + t * (clipA[i] - clipB[i])
            }

            val sxA = ((a[0] / a[3]) + 1f) * 0.5f * viewportWidth
            val syA = (1f - (a[1] / a[3])) * 0.5f * viewportHeight
            val sxB = ((b[0] / b[3]) + 1f) * 0.5f * viewportWidth
            val syB = (1f - (b[1] / b[3])) * 0.5f * viewportHeight

            return com.nordic.measure.domain.ScreenSegment(sxA, syA, sxB, syB)
        }
    }
}
