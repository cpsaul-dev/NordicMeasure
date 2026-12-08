package com.nordic.measure.ar

import android.content.Context
import android.opengl.Matrix
import com.google.ar.core.Config
import com.google.ar.core.Frame
import com.google.ar.core.InstantPlacementPoint
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import com.nordic.measure.domain.DepthEngineTier
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.domain.ScreenPoint
import com.nordic.measure.domain.Vector3

/**
 * Multi-tier AR measurement engine using Google's ARCore Depth API, Raw Depth API,
 * Plane detection, and Instant Placement.
 */
class ArDepthEngine {

    var activeDepthTier: DepthEngineTier = DepthEngineTier.ARCORE_PLANE
        private set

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
                tier = DepthEngineTier.SEARCHING
            )
        }

        val cx = viewportWidth / 2f
        val cy = viewportHeight / 2f

        // 1. Check Raw Depth confidence at center if supported
        val rawDepthConfidence = sampleCenterDepthConfidence(frame)

        // 2. HitTest against planes and point cloud
        val hits = frame.hitTest(cx, cy)
        for (hit in hits) {
            val trackable = hit.trackable
            when {
                trackable is Plane && trackable.isPoseInPolygon(hit.hitPose) -> {
                    val pose = hit.hitPose
                    val tier = if (rawDepthConfidence > 0.35f) activeDepthTier else DepthEngineTier.ARCORE_PLANE
                    return ReticleState(
                        isTracking = true,
                        hasValidHit = true,
                        worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                        confidence = maxOf(0.85f, rawDepthConfidence),
                        tier = tier,
                        isOnPlane = true
                    )
                }
                trackable is Point && trackable.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL -> {
                    val pose = hit.hitPose
                    return ReticleState(
                        isTracking = true,
                        hasValidHit = true,
                        worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                        confidence = maxOf(0.70f, rawDepthConfidence),
                        tier = if (rawDepthConfidence > 0.35f) activeDepthTier else DepthEngineTier.ARCORE_PLANE,
                        isOnPlane = false
                    )
                }
            }
        }

        // 3. Fallback to Instant Placement for zero-wait Apple-like responsiveness
        val instantHits = frame.hitTestInstantPlacement(cx, cy, 1.5f)
        val instant = instantHits.firstOrNull()
        if (instant != null) {
            val trackable = instant.trackable
            val isAccurate = trackable is InstantPlacementPoint &&
                trackable.trackingMethod == InstantPlacementPoint.TrackingMethod.FULL_TRACKING
            val pose = instant.hitPose
            return ReticleState(
                isTracking = true,
                hasValidHit = true,
                worldPos = Vector3(pose.tx(), pose.ty(), pose.tz()),
                confidence = if (isAccurate) 0.75f else 0.45f,
                tier = DepthEngineTier.INSTANT_PLACEMENT,
                isOnPlane = isAccurate
            )
        }

        return ReticleState(
            isTracking = true,
            hasValidHit = false,
            tier = DepthEngineTier.SEARCHING
        )
    }

    private fun sampleCenterDepthConfidence(frame: Frame): Float {
        return try {
            frame.acquireRawDepthConfidenceImage().use { confImage ->
                val plane = confImage.planes[0]
                val cx = confImage.width / 2
                val cy = confImage.height / 2
                val offset = cy * plane.rowStride + cx * plane.pixelStride
                val rawByte = plane.buffer.get(offset).toInt() and 0xFF
                rawByte / 255f
            }
        } catch (_: NotYetAvailableException) {
            0f
        } catch (_: Throwable) {
            0f
        }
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
