package com.nordic.measure.ar

import android.content.Context
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.HitResult
import com.google.ar.core.InstantPlacementPoint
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
 * Multi-tier AR measurement engine using Google's ARCore Depth API, Raw Depth API (16-bit),
 * Plane detection, Instant Placement, and persistent Anchors.
 */
class ArDepthEngine {

    var activeDepthTier: DepthEngineTier = DepthEngineTier.ARCORE_PLANE
        private set

    data class RawDepthSample(
        val distanceMeters: Float,
        val confidence: Float
    )

    fun createConfiguredSession(context: Context): Session {
        val session = Session(context)
        val config = Config(session).apply {
            planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            instantPlacementMode = Config.InstantPlacementMode.LOCAL_Y_UP
            focusMode = Config.FocusMode.AUTO
            updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE

            depthMode = when {
                session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY) -> {
                    activeDepthTier = DepthEngineTier.RAW_DEPTH
                    Config.DepthMode.RAW_DEPTH_ONLY
                }
                session.isDepthModeSupported(Config.DepthMode.AUTOMATIC) -> {
                    activeDepthTier = DepthEngineTier.DEPTH_API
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
                statusHint = trackingFailureHint(camera.trackingFailureReason)
            )
        }

        val cx = viewportWidth / 2f
        val cy = viewportHeight / 2f

        // 1. Sample 3x3 Raw Depth 16-bit window + confidence map at center
        val rawSample = sampleCenterRawDepthWindow(frame)
        val rawConfidence = rawSample?.confidence ?: 0f

        // 2. HitTest against planes and point cloud
        val bestHit = findBestHit(frame, cx, cy)
        if (bestHit != null) {
            val trackable = bestHit.trackable
            val pose = bestHit.hitPose
            val isOnPlane = trackable is Plane
            val tier = if (rawConfidence > 0.35f) activeDepthTier else DepthEngineTier.ARCORE_PLANE
            return ReticleState(
                isTracking = true,
                hasValidHit = true,
                worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                confidence = maxOf(if (isOnPlane) 0.88f else 0.72f, rawConfidence),
                tier = tier,
                isOnPlane = isOnPlane,
                rawDepthMeters = rawSample?.distanceMeters
            )
        }

        // 3. Fallback to Instant Placement for zero-wait Apple-like responsiveness
        val instant = frame.hitTestInstantPlacement(cx, cy, rawSample?.distanceMeters ?: 1.5f).firstOrNull()
        if (instant != null) {
            val trackable = instant.trackable
            val isAccurate = trackable is InstantPlacementPoint &&
                trackable.trackingMethod == InstantPlacementPoint.TrackingMethod.FULL_TRACKING
            val pose = instant.hitPose
            return ReticleState(
                isTracking = true,
                hasValidHit = true,
                worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                confidence = if (isAccurate) 0.78f else maxOf(0.45f, rawConfidence),
                tier = if (rawSample != null && rawConfidence > 0.5f) activeDepthTier else DepthEngineTier.INSTANT_PLACEMENT,
                isOnPlane = isAccurate,
                rawDepthMeters = rawSample?.distanceMeters
            )
        }

        return ReticleState(
            isTracking = true,
            hasValidHit = false,
            tier = DepthEngineTier.SEARCHING,
            rawDepthMeters = rawSample?.distanceMeters,
            statusHint = "Apunta a una superficie con textura"
        )
    }

    /**
     * Creates a persistent ARCore Anchor at the center reticle so measurements remain locked
     * to the physical world even as ARCore refines the spatial map (drift correction).
     */
    fun createCenterAnchor(frame: Frame, viewportWidth: Int, viewportHeight: Int): Anchor? {
        if (frame.camera.trackingState != TrackingState.TRACKING || viewportWidth <= 0 || viewportHeight <= 0) {
            return null
        }
        val cx = viewportWidth / 2f
        val cy = viewportHeight / 2f

        val bestHit = findBestHit(frame, cx, cy)
        if (bestHit != null) {
            return runCatching { bestHit.createAnchor() }.getOrNull()
        }

        val rawDist = sampleCenterRawDepthWindow(frame)?.distanceMeters ?: 1.5f
        val instant = frame.hitTestInstantPlacement(cx, cy, rawDist).firstOrNull()
        return instant?.let { runCatching { it.createAnchor() }.getOrNull() }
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
        }
        return null
    }

    /**
     * Samples a 3x3 pixel window around the center of the 16-bit Raw Depth image
     * weighted by the Raw Depth confidence map, closing native Images immediately.
     */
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

                            if (depthMm in 150..8000 && conf > 0.25f) {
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
        TrackingFailureReason.BAD_STATE -> "Reiniciando seguimiento espacial…"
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

        val worldVec = floatArrayOf(worldPos.x, worldPos.y, worldPos.z, 1f)
        val clipVec = FloatArray(4)
        Matrix.multiplyMV(clipVec, 0, vpMatrix, 0, worldVec, 0)

        val w = clipVec[3]
        if (w <= 0.001f) {
            return ScreenPoint(0f, 0f, isVisible = false)
        }

        val ndcX = clipVec[0] / w
        val ndcY = clipVec[1] / w
        val screenX = (ndcX + 1f) * 0.5f * viewportWidth
        val screenY = (1f - ndcY) * 0.5f * viewportHeight

        val visible = ndcX in -1.3f..1.3f && ndcY in -1.3f..1.3f
        return ScreenPoint(screenX, screenY, visible)
    }
}
