package com.nordic.measure.ar

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Surface
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ar.core.Anchor
import com.nordic.measure.R
import com.google.ar.core.ArCoreApk
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.nordic.measure.domain.MeasureAnchorPoint
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.domain.ColorSample
import com.nordic.measure.domain.SurfaceColorMath
import com.nordic.measure.domain.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class ArController internal constructor(
    private val stateHolder: ArGlStateHolder,
    private val glSurfaceView: GLSurfaceView
) {
    /**
     * Adds a point at the screen centre on the next frame; pass [snapTo] to place it exactly there
     * instead (e.g. snapped onto an existing point).
     */
    fun requestAddCenterPoint(pointId: Long, snapTo: Vector3? = null) {
        stateHolder.pendingAnchorRequests.add(AddPointRequest(pointId, snapTo))
    }

    fun removeAnchor(pointId: Long) {
        stateHolder.anchorsToDetach.add(pointId)
    }

    fun clearAnchors() {
        stateHolder.clearAllRequested = true
    }

    /** Turns the camera flash on/off as a torch via ARCore (applied on the next frame). */
    fun setTorch(on: Boolean) {
        stateHolder.torchRequested = on
    }

    fun captureCameraBitmap(onResult: (Bitmap?) -> Unit) {
        val w = glSurfaceView.width
        val h = glSurfaceView.height
        if (w <= 0 || h <= 0) {
            onResult(null)
            return
        }
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        PixelCopy.request(
            glSurfaceView,
            bitmap,
            { copyResult ->
                if (copyResult == PixelCopy.SUCCESS) {
                    onResult(bitmap)
                } else {
                    bitmap.recycle()
                    onResult(null)
                }
            },
            Handler(Looper.getMainLooper())
        )
    }
}

@Composable
fun ArCameraView(
    modifier: Modifier = Modifier,
    anchors: List<MeasureAnchorPoint>,
    onControllerReady: (ArController) -> Unit = {},
    onFrameUpdate: (
        reticle: ReticleState,
        projectedAnchors: List<MeasureAnchorPoint>,
        projectedSegments: List<com.nordic.measure.domain.ScreenSegment>,
        livePreviewSegment: com.nordic.measure.domain.ScreenSegment?
    ) -> Unit,
    onArUnavailable: (String) -> Unit,
    /** When set, the color of a small patch at the screen center is sampled (~8 Hz) and delivered on the main thread. */
    onCenterColor: ((ColorSample) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val engine = remember { ArDepthEngine() }
    val backgroundRenderer = remember { BackgroundRenderer() }

    val stateHolder = remember {
        ArGlStateHolder(
            context = context,
            engine = engine,
            backgroundRenderer = backgroundRenderer,
            onFrameUpdate = onFrameUpdate,
            onArUnavailable = onArUnavailable
        )
    }

    stateHolder.currentAnchors = anchors
    stateHolder.onCenterColor = onCenterColor

    val glSurfaceView = remember {
        GLSurfaceView(context).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(stateHolder)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    val controller = remember(stateHolder, glSurfaceView) {
        ArController(stateHolder, glSurfaceView).also(onControllerReady)
    }

    DisposableEffect(lifecycleOwner) {
        onControllerReady(controller)
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    stateHolder.resumeSession()
                    glSurfaceView.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    glSurfaceView.onPause()
                    stateHolder.pauseSession()
                }
                Lifecycle.Event.ON_DESTROY -> {
                    stateHolder.closeSession()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            glSurfaceView.onPause()
            stateHolder.closeSession()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { glSurfaceView }
    )
}

data class AddPointRequest(val pointId: Long, val snapTo: Vector3?)

internal class ArGlStateHolder(
    private val context: Context,
    private val engine: ArDepthEngine,
    private val backgroundRenderer: BackgroundRenderer,
    private val onFrameUpdate: (
        ReticleState,
        List<MeasureAnchorPoint>,
        List<com.nordic.measure.domain.ScreenSegment>,
        com.nordic.measure.domain.ScreenSegment?
    ) -> Unit,
    private val onArUnavailable: (String) -> Unit
) : GLSurfaceView.Renderer {

    private var session: Session? = null
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var installRequested = false

    @Volatile
    var currentAnchors: List<MeasureAnchorPoint> = emptyList()

    private var depthSnapshot: ArDepthEngine.DepthSnapshot? = null
    private var depthRefreshCounter = 0

    private val activeArAnchors = ConcurrentHashMap<Long, Anchor>()
    val pendingAnchorRequests = java.util.concurrent.ConcurrentLinkedQueue<AddPointRequest>()
    val anchorsToDetach = java.util.concurrent.ConcurrentLinkedQueue<Long>()

    @Volatile
    var clearAllRequested = false

    @Volatile
    var torchRequested = false
    private var torchApplied = false
    private var torchAvailable: Boolean? = null

    /** Per ARCore's flash guide: check FLASH_INFO_AVAILABLE for the session's camera. */
    private fun isTorchAvailable(session: Session): Boolean = torchAvailable ?: runCatching {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as android.hardware.camera2.CameraManager
        manager.getCameraCharacteristics(session.cameraConfig.cameraId)
            .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
    }.getOrDefault(false).also { torchAvailable = it }

    private fun applyTorch(session: Session) {
        val want = torchRequested && isTorchAvailable(session)
        if (want == torchApplied) return
        runCatching {
            session.configure(session.config.apply {
                flashMode = if (want) Config.FlashMode.TORCH else Config.FlashMode.OFF
            })
        }.onSuccess { torchApplied = want }
    }

    @Volatile
    var onCenterColor: ((ColorSample) -> Unit)? = null
    private var lastColorSampleMs = 0L
    private var colorPatchBuffer: ByteBuffer? = null

    fun resumeSession() {
        if (session == null) {
            try {
                val activity = context as? Activity
                if (activity != null) {
                    when (ArCoreApk.getInstance().requestInstall(activity, !installRequested)) {
                        ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                            installRequested = true
                            return
                        }
                        ArCoreApk.InstallStatus.INSTALLED -> Unit
                    }
                }
                session = engine.createConfiguredSession(context)
            } catch (t: Throwable) {
                android.util.Log.w("ArCameraView", "AR session creation failed", t)
                onArUnavailable(context.getString(arErrorMessageRes(t, fallback = R.string.ar_unavailable_device)))
                return
            }
        }
        try {
            session?.resume()
        } catch (t: Throwable) {
            android.util.Log.w("ArCameraView", "AR session resume failed", t)
            onArUnavailable(context.getString(arErrorMessageRes(t, fallback = R.string.ar_session_error)))
        }
    }

    fun pauseSession() {
        session?.pause()
    }

    fun closeSession() {
        activeArAnchors.values.forEach { runCatching { it.detach() } }
        activeArAnchors.clear()
        session?.close()
        session = null
        torchApplied = false
        torchAvailable = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.08f, 0.1f, 0.09f, 1.0f)
        backgroundRenderer.createOnGlThread()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width
        viewportHeight = height
        GLES20.glViewport(0, 0, width, height)
        val rotation = getDisplayRotation()
        session?.setDisplayGeometry(rotation, width, height)
    }

    @Suppress("DEPRECATION")
    private fun getDisplayRotation(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.display?.rotation ?: Surface.ROTATION_0
        } else {
            (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
                .defaultDisplay?.rotation ?: Surface.ROTATION_0
        }
    }

    /**
     * Reads back a small square of the just-drawn camera background around the screen center.
     * Must run on the GL thread right after [BackgroundRenderer.draw], before any overlay is drawn.
     */
    private fun sampleCenterColor(frame: com.google.ar.core.Frame) {
        val callback = onCenterColor ?: return
        if (frame.timestamp == 0L || viewportWidth <= 0 || viewportHeight <= 0) return
        val nowMs = android.os.SystemClock.uptimeMillis()
        if (nowMs - lastColorSampleMs < COLOR_SAMPLE_INTERVAL_MS) return
        lastColorSampleMs = nowMs

        val size = SurfaceColorMath.patchSizePx(viewportWidth, viewportHeight)
        val bytes = size * size * 4
        val buffer = colorPatchBuffer?.takeIf { it.capacity() == bytes }
            ?: ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()).also { colorPatchBuffer = it }
        buffer.position(0)
        GLES20.glReadPixels(
            (viewportWidth - size) / 2,
            (viewportHeight - size) / 2,
            size,
            size,
            GLES20.GL_RGBA,
            GLES20.GL_UNSIGNED_BYTE,
            buffer
        )
        val rgba = ByteArray(bytes)
        buffer.position(0)
        buffer.get(rgba)
        val sample = SurfaceColorMath.sample(rgba, size * size) ?: return
        mainHandler.post { callback(sample) }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastUiDispatchMs = 0L

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val activeSession = session ?: return
        try {
            if (clearAllRequested) {
                clearAllRequested = false
                activeArAnchors.values.forEach { runCatching { it.detach() } }
                activeArAnchors.clear()
                pendingAnchorRequests.clear()
            }
            while (true) {
                val removeId = anchorsToDetach.poll() ?: break
                activeArAnchors.remove(removeId)?.let { runCatching { it.detach() } }
            }

            applyTorch(activeSession)
            activeSession.setCameraTextureName(backgroundRenderer.textureId)
            val frame = activeSession.update()
            backgroundRenderer.draw(frame)
            sampleCenterColor(frame)

            val nowMs = android.os.SystemClock.uptimeMillis()
            processPointRequests(activeSession, frame)

            val minIntervalMs = if (currentAnchors.isNotEmpty()) 33L else 66L
            if (nowMs - lastUiDispatchMs < minIntervalMs) {
                return
            }
            lastUiDispatchMs = nowMs

            val rawReticle = engine.evaluateCenterReticle(frame, viewportWidth, viewportHeight)

            val viewMatrix = FloatArray(16)
            val projMatrix = FloatArray(16)
            val vpMatrix = FloatArray(16)
            frame.camera.getViewMatrix(viewMatrix, 0)
            frame.camera.getProjectionMatrix(projMatrix, 0, 0.05f, 100f)
            android.opengl.Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

            val litReticle = rawReticle.copy(
                torchAvailable = isTorchAvailable(activeSession),
                torchOn = torchApplied
            )
            val reticleOnSurface = if (litReticle.hasValidHit) {
                litReticle.copy(
                    surfaceOutline = engine.projectSurfaceOutline(litReticle, vpMatrix, viewportWidth, viewportHeight)
                )
            } else litReticle

            var reticle = reticleOnSurface
            val projectedAnchors = if (currentAnchors.isEmpty()) {
                emptyList()
            } else {
                currentAnchors.map { point ->
                    val arAnchor = activeArAnchors[point.id]
                    val refinedWorldPos = if (arAnchor != null && arAnchor.trackingState == TrackingState.TRACKING) {
                        val p = arAnchor.pose
                        Vector3(p.tx(), p.ty(), p.tz())
                    } else {
                        point.worldPos
                    }
                    val screenPos = engine.projectToScreenWithVp(
                        refinedWorldPos,
                        vpMatrix,
                        viewportWidth,
                        viewportHeight
                    )
                    point.copy(
                        worldPos = refinedWorldPos,
                        screenPos = screenPos,
                        hasPersistentAnchor = arAnchor != null
                    )
                }
            }

            // Refresh the depth map copy every few UI updates; used to fade lines hidden behind objects.
            if (projectedAnchors.size >= 2) {
                if (++depthRefreshCounter % DEPTH_REFRESH_EVERY == 0 || depthSnapshot == null) {
                    depthSnapshot = engine.captureDepth(frame)
                }
            } else {
                depthSnapshot = null
            }
            val depth = depthSnapshot
            fun withOcclusion(seg: com.nordic.measure.domain.ScreenSegment?, a: Vector3, b: Vector3) =
                if (seg == null || depth == null) seg
                else engine.occlusionPieces(frame, depth, a, b, viewMatrix, vpMatrix, viewportWidth, viewportHeight)
                    ?.let { seg.copy(pieces = it) } ?: seg

            val projectedSegments = if (projectedAnchors.size < 2) {
                emptyList()
            } else {
                (0 until projectedAnchors.size - 1).mapNotNull { i ->
                    val a = projectedAnchors[i].worldPos
                    val b = projectedAnchors[i + 1].worldPos
                    withOcclusion(engine.projectSegmentToScreen(a, b, vpMatrix, viewportWidth, viewportHeight), a, b)
                }
            }

            reticle = snapToExistingPoint(reticle, projectedAnchors)

            val lastAnchor = projectedAnchors.lastOrNull()
            val reticleWorld = reticle.worldPos
            val livePreviewSegment = if (lastAnchor != null && reticle.hasValidHit && reticleWorld != null) {
                engine.projectSegmentToScreen(
                    lastAnchor.worldPos,
                    reticleWorld,
                    vpMatrix,
                    viewportWidth,
                    viewportHeight
                )
            } else null

            mainHandler.post {
                onFrameUpdate(reticle, projectedAnchors, projectedSegments, livePreviewSegment)
            }
        } catch (_: Throwable) {
            // Frame skipped during lifecycle transition
        }
    }

    /**
     * Turns add-point requests into anchors: at the snapped position if there is one, otherwise at
     * this frame's centre hit (after plane priority and edge snapping).
     */
    private fun processPointRequests(session: Session, frame: com.google.ar.core.Frame) {
        while (true) {
            val request = pendingAnchorRequests.poll() ?: break
            val snapTo = request.snapTo
            if (snapTo != null) {
                createWorldAnchor(session, request.pointId, snapTo)
            } else {
                // No valid hit: the point keeps the position captured at tap time, as before.
                engine.createCenterAnchor(session, frame, viewportWidth, viewportHeight)
                    ?.let { activeArAnchors[request.pointId] = it }
            }
        }
    }

    private fun createWorldAnchor(session: Session, pointId: Long, pos: Vector3) {
        runCatching {
            session.createAnchor(com.google.ar.core.Pose.makeTranslation(pos.x, pos.y, pos.z))
        }.getOrNull()?.let { activeArAnchors[pointId] = it }
    }

    /**
     * Snaps the reticle onto an existing point (except the last one) when its projection is within
     * [POINT_SNAP_FRACTION] of the screen width from the centre, e.g. to close an area exactly.
     */
    private fun snapToExistingPoint(reticle: ReticleState, points: List<MeasureAnchorPoint>): ReticleState {
        if (!reticle.hasValidHit || points.size < 2 || viewportWidth <= 0) return reticle
        val cx = viewportWidth / 2f
        val cy = viewportHeight / 2f
        val maxPx = viewportWidth * POINT_SNAP_FRACTION
        val target = points.dropLast(1)
            .filter { it.screenPos.isVisible }
            .minByOrNull { (it.screenPos.x - cx) * (it.screenPos.x - cx) + (it.screenPos.y - cy) * (it.screenPos.y - cy) }
            ?: return reticle
        val dx = target.screenPos.x - cx
        val dy = target.screenPos.y - cy
        if (dx * dx + dy * dy > maxPx * maxPx) return reticle
        return reticle.copy(worldPos = target.worldPos, snap = com.nordic.measure.domain.SnapKind.POINT)
    }

    private companion object {
        const val COLOR_SAMPLE_INTERVAL_MS = 120L
        const val POINT_SNAP_FRACTION = 0.06f
        const val DEPTH_REFRESH_EVERY = 3
    }
}

/** Maps an ARCore failure to a localized, actionable message; never shows the raw exception text. */
internal fun arErrorMessageRes(t: Throwable, fallback: Int): Int = when (t) {
    is UnavailableDeviceNotCompatibleException -> R.string.ar_unavailable_device
    is UnavailableArcoreNotInstalledException,
    is UnavailableApkTooOldException,
    is UnavailableSdkTooOldException,
    is UnavailableUserDeclinedInstallationException -> R.string.ar_unavailable_not_installed
    is CameraNotAvailableException -> R.string.ar_camera_in_use
    else -> fallback
}
