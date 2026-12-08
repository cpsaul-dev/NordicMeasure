package com.nordic.measure.ar

import android.content.Context
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.DepthPoint
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.nordic.measure.domain.DepthEngineTier
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.domain.ScreenPoint
import com.nordic.measure.domain.Vector3
import java.nio.ByteOrder

/**
 * ARCore measurement engine tuned for accuracy and low latency:
 * - Enforces valid physical range (0.15 m – 4.5 m) so distant surfaces do not produce bogus hits.
 * - Samples 16-bit Raw Depth every 5th frame to keep CPU/Binder overhead minimal.
 * - Uses persistent ARCore Anchors to prevent drift.
 */
class ArDepthEngine {

    var activeDepthTier: DepthEngineTier = DepthEngineTier.ARCORE_PLANE
        private set

    private var frameCounter = 0
    private var cachedRawSample: RawDepthSample? = null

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

    fun evaluateCenterReticle(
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
                statusHint = trackingFailureHint(camera.trackingFailureReason) ?: "Mueve el móvil suavemente"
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

        val bestHit = findBestHit(frame, cx, cy)
        if (bestHit != null) {
            val dist = bestHit.distance
            if (dist > MAX_VALID_DISTANCE_M) {
                return ReticleState(
                    isTracking = true,
                    hasValidHit = false,
                    tier = DepthEngineTier.SEARCHING,
                    statusHint = "Demasiado lejos (> 4.5 m): acércate"
                )
            }
            if (dist < MIN_VALID_DISTANCE_M) {
                return ReticleState(
                    isTracking = true,
                    hasValidHit = false,
                    tier = DepthEngineTier.SEARCHING,
                    statusHint = "Demasiado cerca (< 15 cm)"
                )
            }

            val pose = bestHit.hitPose
            val isOnPlane = bestHit.trackable is Plane
            return ReticleState(
                isTracking = true,
                hasValidHit = true,
                worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                confidence = maxOf(if (isOnPlane) 0.90f else 0.72f, rawConfidence),
                tier = activeDepthTier,
                isOnPlane = isOnPlane,
                rawDepthMeters = cachedRawSample?.distanceMeters,
                statusHint = null,
                // Hit pose Y axis is the surface normal for Plane, oriented Point and DepthPoint hits,
                // so X/Z span the surface itself.
                surfaceTangentX = pose.xAxis.toVector3(),
                surfaceTangentZ = pose.zAxis.toVector3()
            )
        }

        return ReticleState(
            isTracking = true,
            hasValidHit = false,
            tier = DepthEngineTier.SEARCHING,
            statusHint = "Sin superficie: mueve el móvil despacio (< 4.5 m)"
        )
    }

    fun createCenterAnchor(frame: Frame, viewportWidth: Int, viewportHeight: Int): Anchor? {
        if (frame.camera.trackingState != TrackingState.TRACKING || viewportWidth <= 0 || viewportHeight <= 0) {
            return null
        }
        val bestHit = findBestHit(frame, viewportWidth / 2f, viewportHeight / 2f) ?: return null
        if (bestHit.distance !in MIN_VALID_DISTANCE_M..MAX_VALID_DISTANCE_M) return null
        return runCatching { bestHit.createAnchor() }.getOrNull()
    }

    private fun findBestHit(frame: Frame, cx: Float, cy: Float): HitResult? {
        val hits = frame.hitTest(cx, cy)
        for (hit in hits) {
            val trackable = hit.trackable
            if (trackable is Plane && trackable.isPoseInPolygon(hit.hitPose)) {
                return hit
            }
            if (trackable is Point && trackable.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL) {
                return hit
            }
            if (trackable is DepthPoint && trackable.trackingState == TrackingState.TRACKING) {
                return hit
            }
        }
        return null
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

                            if (depthMm in 150..4500 && conf > 0.30f) {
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

    private fun trackingFailureHint(reason: TrackingFailureReason): String? = when (reason) {
        TrackingFailureReason.INSUFFICIENT_LIGHT -> "Poca luz: ilumina la zona"
        TrackingFailureReason.EXCESSIVE_MOTION -> "Mueve el móvil más despacio"
        TrackingFailureReason.INSUFFICIENT_FEATURES -> "Superficie muy lisa: apunta a bordes o textura"
        TrackingFailureReason.CAMERA_UNAVAILABLE -> "Cámara ocupada por otra app"
        TrackingFailureReason.BAD_STATE -> "Reiniciando seguimiento…"
        TrackingFailureReason.NONE -> null
    }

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
        radiusMeters: Float = 0.05f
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
        const val RETICLE_OUTLINE_SEGMENTS = 32

        private fun FloatArray.toVector3() = Vector3(this[0], this[1], this[2])

        const val MIN_VALID_DISTANCE_M = 0.15f
        const val MAX_VALID_DISTANCE_M = 4.50f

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
