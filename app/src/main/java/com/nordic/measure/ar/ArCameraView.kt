package com.nordic.measure.ar

import android.app.Activity
import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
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
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Session
import com.nordic.measure.domain.MeasureAnchorPoint
import com.nordic.measure.domain.ReticleState
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

@Composable
fun ArCameraView(
    modifier: Modifier = Modifier,
    anchors: List<MeasureAnchorPoint>,
    onFrameUpdate: (ReticleState, List<MeasureAnchorPoint>) -> Unit,
    onArUnavailable: (String) -> Unit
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

    val glSurfaceView = remember {
        GLSurfaceView(context).apply {
            preserveEGLContextOnPause = true
            setEGLContextClientVersion(2)
            setEGLConfigChooser(8, 8, 8, 8, 16, 0)
            setRenderer(stateHolder)
            renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        }
    }

    DisposableEffect(lifecycleOwner) {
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

private class ArGlStateHolder(
    private val context: Context,
    private val engine: ArDepthEngine,
    private val backgroundRenderer: BackgroundRenderer,
    private val onFrameUpdate: (ReticleState, List<MeasureAnchorPoint>) -> Unit,
    private val onArUnavailable: (String) -> Unit
) : GLSurfaceView.Renderer {

    private var session: Session? = null
    private var viewportWidth = 0
    private var viewportHeight = 0
    private var installRequested = false
    @Volatile
    var currentAnchors: List<MeasureAnchorPoint> = emptyList()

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
                onArUnavailable(t.localizedMessage ?: "ARCore no disponible en este dispositivo")
                return
            }
        }
        try {
            session?.resume()
        } catch (t: Throwable) {
            onArUnavailable(t.localizedMessage ?: "Error al iniciar la sesión AR")
        }
    }

    fun pauseSession() {
        session?.pause()
    }

    fun closeSession() {
        session?.close()
        session = null
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.08f, 0.1f, 0.09f, 1.0f)
        backgroundRenderer.createOnGlThread()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewportWidth = width
        viewportHeight = height
        GLES20.glViewport(0, 0, width, height)
        val rotation = (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
            .defaultDisplay?.rotation ?: Surface.ROTATION_0
        session?.setDisplayGeometry(rotation, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val activeSession = session ?: return
        try {
            activeSession.setCameraTextureName(backgroundRenderer.textureId)
            val frame = activeSession.update()
            backgroundRenderer.draw(frame)

            val reticle = engine.evaluateCenterReticle(frame, viewportWidth, viewportHeight)

            val viewMatrix = FloatArray(16)
            val projMatrix = FloatArray(16)
            frame.camera.getViewMatrix(viewMatrix, 0)
            frame.camera.getProjectionMatrix(projMatrix, 0, 0.05f, 100f)

            val projectedAnchors = currentAnchors.map { anchor ->
                val screenPos = engine.projectToScreen(
                    anchor.worldPos,
                    viewMatrix,
                    projMatrix,
                    viewportWidth,
                    viewportHeight
                )
                anchor.copy(screenPos = screenPos)
            }

            onFrameUpdate(reticle, projectedAnchors)
        } catch (_: Throwable) {
            // Frame skipped during lifecycle transition
        }
    }
}
