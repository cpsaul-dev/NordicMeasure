package com.nordic.measure.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nordic.measure.R
import com.nordic.measure.ar.ArCameraView
import com.nordic.measure.ar.ArController
import com.nordic.measure.domain.MeasureAnchorPoint
import com.nordic.measure.domain.MeasurementMath
import com.nordic.measure.domain.MeasurementMode
import com.nordic.measure.domain.MeasurementRecord
import com.nordic.measure.domain.MeasureResults
import com.nordic.measure.domain.scaled
import com.nordic.measure.domain.ScreenSegment
import com.nordic.measure.data.MattStore
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.domain.ScreenPoint
import com.nordic.measure.domain.SnapKind
import com.nordic.measure.ui.theme.BirchAmber
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate
import com.nordic.measure.ui.theme.GlacierBlue
import com.nordic.measure.ui.theme.NordicPine
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.rememberCoroutineScope
import kotlin.math.roundToInt
import android.os.Build
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasureScreen(
    unit: MeasurementUnit,
    onUnitChange: (MeasurementUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = remember(context) { NordicHaptics(context) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    var mode by remember { mutableStateOf(MeasurementMode.LINE) }
    var anchors by remember { mutableStateOf<List<MeasureAnchorPoint>>(emptyList()) }
    var projectedSegments by remember { mutableStateOf<List<com.nordic.measure.domain.ScreenSegment>>(emptyList()) }
    var livePreviewSegment by remember { mutableStateOf<com.nordic.measure.domain.ScreenSegment?>(null) }
    val store = remember(context) { MattStore(context) }
    val photoSavedText = stringResource(R.string.photo_saved)
    val photoCaptureFailedText = stringResource(R.string.photo_capture_failed)
    val photoSaveFailedText = stringResource(R.string.photo_save_failed)
    val clipLabel = stringResource(R.string.clip_label_measure)
    val scope = rememberCoroutineScope()
    var history by remember { mutableStateOf(store.history) }
    fun updateHistory(newHistory: List<MeasurementRecord>) {
        history = newHistory.take(MattStore.MAX_HISTORY)
        store.history = history
    }
    var overlaySegments by remember { mutableStateOf<List<ScreenSegment?>>(emptyList()) }
    var lastPhotoUri by remember { mutableStateOf<Uri?>(null) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var reticle by remember { mutableStateOf(ReticleState()) }
    var arError by remember { mutableStateOf<String?>(null) }
    var nextId by remember { mutableLongStateOf(1L) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var copiedFeedback by remember { mutableStateOf(false) }
    var photoStatusMessage by remember { mutableStateOf<String?>(null) }
    var arController by remember { mutableStateOf<ArController?>(null) }

    var wasOnPlane by remember { mutableStateOf(false) }
    LaunchedEffect(reticle.isOnPlane) {
        if (reticle.isOnPlane && !wasOnPlane) {
            haptics.tick()
        }
        wasOnPlane = reticle.isOnPlane
    }

    // Tick when the reticle snaps onto a point or a plane edge.
    LaunchedEffect(reticle.snap) {
        if (reticle.snap != SnapKind.NONE) haptics.tick()
    }

    LaunchedEffect(photoStatusMessage) {
        if (photoStatusMessage != null) {
            delay(if (lastPhotoUri != null) 5000 else 2200)
            photoStatusMessage = null
            lastPhotoUri = null
        }
    }

    // Android 8–9 need the storage permission to add a photo to the gallery.
    var pendingPhotoCapture by remember { mutableStateOf<(() -> Unit)?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) pendingPhotoCapture?.invoke()
        pendingPhotoCapture = null
    }

    if (!hasCameraPermission) {
        CameraPermissionPrompt(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
            onOpenSettings = {
                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
                context.startActivity(intent)
            },
            modifier = modifier
        )
        return
    }

    if (arError != null) {
        ArUnavailableFallback(
            message = arError ?: stringResource(R.string.ar_unavailable_title),
            modifier = modifier
        )
        return
    }

    val livePreviewDistance = remember(anchors, reticle, mode) {
        val last = anchors.lastOrNull()
        val hit = reticle.worldPos
        if (last != null && hit != null && reticle.hasValidHit) {
            when (mode) {
                MeasurementMode.HEIGHT -> MeasurementMath.verticalDistance(last.worldPos, hit)
                else -> MeasurementMath.distance3D(last.worldPos, hit)
            }
        } else null
    }

    var calibration by remember { mutableFloatStateOf(store.lengthCalibration) }
    var showCalibrationDialog by remember { mutableStateOf(false) }
    val result = remember(anchors, mode, calibration) {
        MeasureResults.compute(mode, anchors.map { it.worldPos })?.scaled(calibration)
    }
    // A two-point line can be used as the reference for calibration.
    val calibrationReferenceM = if (mode == MeasurementMode.LINE && anchors.size == 2) {
        MeasurementMath.distance3D(anchors[0].worldPos, anchors[1].worldPos)
    } else null
    val totalResultText = remember(result, unit) { result?.let { ResultText.format(context, it, unit) } }

    // Rectangle / box: the outline from the placed points, previewing the next point at the reticle.
    val isShapeMode = mode == MeasurementMode.RECT || mode == MeasurementMode.BOX
    val maxPoints = MeasureResults.maxPoints(mode)
    val canAddPoint = maxPoints == null || anchors.size < maxPoints
    val shape = remember(anchors, reticle.worldPos, reticle.hasValidHit, mode) {
        if (!isShapeMode) return@remember null
        val placed = anchors.map { it.worldPos }
        val hit = reticle.worldPos
        val pts = if (canAddPoint && hit != null && reticle.hasValidHit) placed + hit else placed
        when (mode) {
            MeasurementMode.BOX -> MeasureResults.box3D(pts.take(4)) ?: MeasureResults.rectangle(pts.take(3))
            else -> MeasureResults.rectangle(pts.take(3))
        }
    }
    val overlayEdges = shape?.edges ?: emptyList()
    val shapeHint = when {
        !canAddPoint -> null
        mode == MeasurementMode.RECT -> stringResource(R.string.hint_rect)
        mode == MeasurementMode.BOX -> stringResource(if (anchors.size < 3) R.string.hint_rect else R.string.hint_box)
        else -> null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FjordSlate)
            .onSizeChanged { viewportSize = it }
    ) {
        // 1. ARCore Camera Feed
        ArCameraView(
            modifier = Modifier.fillMaxSize(),
            anchors = anchors,
            overlayEdges = overlayEdges,
            onControllerReady = { arController = it },
            onFrameUpdate = { newReticle, projectedAnchors, segments, previewSeg, overlaySegs ->
                overlaySegments = overlaySegs
                reticle = newReticle
                if (projectedAnchors.size == anchors.size) {
                    anchors = projectedAnchors
                }
                projectedSegments = segments
                livePreviewSegment = previewSeg
            },
            onArUnavailable = { msg -> arError = msg }
        )

        // 2. Vector AR Overlay
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)

            if (mode == MeasurementMode.AREA && anchors.size >= 3) {
                val visiblePoints = anchors.filter { it.screenPos.isVisible }
                if (visiblePoints.size >= 3) {
                    val path = Path().apply {
                        moveTo(visiblePoints.first().screenPos.x, visiblePoints.first().screenPos.y)
                        visiblePoints.drop(1).forEach {
                            lineTo(it.screenPos.x, it.screenPos.y)
                        }
                        close()
                    }
                    drawPath(path, color = NordicPine.copy(alpha = 0.25f))
                }
            }

            // Rectangle / box outline (fill the base when all four sides are in front of the camera)
            if (isShapeMode && overlaySegments.size == overlayEdges.size && overlaySegments.isNotEmpty()) {
                val base = overlaySegments.take(4)
                if (base.size == 4 && base.all { it != null }) {
                    val path = Path().apply {
                        moveTo(base[0]!!.startX, base[0]!!.startY)
                        base.drop(1).forEach { lineTo(it!!.startX, it.startY) }
                        close()
                    }
                    drawPath(path, color = NordicPine.copy(alpha = 0.22f))
                }
                val complete = !canAddPoint
                overlaySegments.forEach { seg ->
                    if (seg != null) {
                        drawMeasureSegment(seg, if (complete) BirchWhite else GlacierBlue, 5f, dashed = !complete)
                    }
                }
            }

            // Draw placed segments (clipped in 3D near-plane so they never vanish when origin goes off-screen)
            if (!isShapeMode || anchors.size < 3) projectedSegments.forEach { seg ->
                drawMeasureSegment(seg, BirchWhite, 6f, dashed = false)
            }

            // Draw dashed preview line from last anchor to reticle (also clipped in 3D)
            livePreviewSegment?.takeIf { canAddPoint && (!isShapeMode || anchors.size < 2) }?.let { seg ->
                drawLine(
                    color = GlacierBlue,
                    start = Offset(seg.startX, seg.startY),
                    end = Offset(seg.endX, seg.endY),
                    strokeWidth = 5f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
                )
            }

            anchors.forEach { pt ->
                if (pt.screenPos.isVisible) {
                    val p = Offset(pt.screenPos.x, pt.screenPos.y)
                    drawCircle(color = BirchWhite, radius = 14f, center = p)
                    drawCircle(color = NordicPine, radius = 8f, center = p)
                }
            }

            val reticleColor = when {
                !reticle.isTracking -> BirchAmber
                reticle.hasValidHit && reticle.isUncertain -> BirchAmber
                reticle.isOnPlane -> NordicPine
                reticle.hasValidHit -> GlacierBlue
                else -> BirchWhite.copy(alpha = 0.55f)
            }
            val radius = if (reticle.isOnPlane) 64f else 52f
            val tickLen = 18f
            val outline = reticle.surfaceOutline
            if (reticle.hasValidHit && outline.size >= 8) {
                // Lay the reticle on the surface: draw the projected disc with the surface's
                // perspective. It shrinks with distance like a real object, clamped so it stays
                // visible far away and doesn't swallow the view up close.
                val oc = Offset(
                    outline.sumOf { it.x.toDouble() }.toFloat() / outline.size,
                    outline.sumOf { it.y.toDouble() }.toFloat() / outline.size
                )
                val maxR = outline.maxOf { (Offset(it.x, it.y) - oc).getDistance() }.coerceAtLeast(1f)
                val scale = maxR.coerceIn(RETICLE_MIN_RADIUS_PX, RETICLE_MAX_RADIUS_PX) / maxR
                val pts = outline.map { center + (Offset(it.x, it.y) - oc) * scale }
                val path = Path().apply {
                    moveTo(pts[0].x, pts[0].y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    close()
                }
                drawPath(path, color = reticleColor, style = Stroke(width = 4f))
                for (q in 0 until 4) {
                    val edge = pts[q * pts.size / 4]
                    val dir = edge - center
                    val len = dir.getDistance()
                    if (len > 1f) {
                        val u = dir / len
                        drawLine(reticleColor, edge - u * 8f, edge + u * tickLen, 3f)
                    }
                }
            } else {
                drawCircle(
                    color = reticleColor,
                    radius = radius,
                    center = center,
                    style = Stroke(width = 4f)
                )
                drawLine(reticleColor, Offset(center.x - radius - tickLen, center.y), Offset(center.x - radius + 8f, center.y), 3f)
                drawLine(reticleColor, Offset(center.x + radius - 8f, center.y), Offset(center.x + radius + tickLen, center.y), 3f)
                drawLine(reticleColor, Offset(center.x, center.y - radius - tickLen), Offset(center.x, center.y - radius + 8f), 3f)
                drawLine(reticleColor, Offset(center.x, center.y + radius - 8f), Offset(center.x, center.y + radius + tickLen), 3f)
            }
            // Bigger centre dot while snapped, so it's clear the point will land exactly there.
            drawCircle(color = BirchWhite, radius = if (reticle.snap != SnapKind.NONE) 10f else 5f, center = center)
        }

        // Wall / floor / ceiling label under the reticle when it sits on a detected plane
        val surfaceKind = reticle.surfaceKind
        if (reticle.hasValidHit && surfaceKind != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .offset(y = 96.dp),
                shape = CircleShape,
                color = FjordSlate.copy(alpha = 0.72f),
                contentColor = BirchWhite
            ) {
                Text(
                    text = stringResource(surfaceKind.textRes()),
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        // 3. Centered Floating Distance Pills (clamped inside screen when an endpoint is off-screen)
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            fun pillCenter(seg: ScreenSegment): Pair<Int, Int> {
                val midX = ((seg.startX.coerceIn(0f, viewportSize.width.toFloat()) +
                    seg.endX.coerceIn(0f, viewportSize.width.toFloat())) / 2f)
                    .roundToInt()
                    .coerceIn(72, (viewportSize.width - 72).coerceAtLeast(72))
                val midY = ((seg.startY.coerceIn(0f, viewportSize.height.toFloat()) +
                    seg.endY.coerceIn(0f, viewportSize.height.toFloat())) / 2f)
                    .roundToInt()
                    .coerceIn(140, (viewportSize.height - 160).coerceAtLeast(140))
                return midX to midY
            }

            // Shape modes: label width, depth and (box) height once those edges exist.
            if (isShapeMode && overlaySegments.size == overlayEdges.size) {
                val labelled = if (overlayEdges.size > 4) listOf(0, 1, 8) else listOf(0, 1)
                labelled.forEach { i ->
                    val seg = overlaySegments.getOrNull(i) ?: return@forEach
                    val (a, b) = overlayEdges[i]
                    val (cx, cy) = pillCenter(seg)
                    CenteredDistancePill(
                        text = unit.formatDistance(MeasurementMath.distance3D(a, b) * calibration),
                        centerX = cx,
                        centerY = cy,
                        containerColor = if (canAddPoint) GlacierBlue.copy(alpha = 0.92f) else FjordSlate.copy(alpha = 0.88f),
                        contentColor = BirchWhite
                    )
                }
            }

            // Line mode: the angle at each corner of the polyline.
            if (mode == MeasurementMode.LINE && anchors.size >= 3) {
                for (i in 1 until anchors.size - 1) {
                    val v = anchors[i]
                    if (!v.screenPos.isVisible) continue
                    val deg = MeasureResults.angleDeg(anchors[i - 1].worldPos, v.worldPos, anchors[i + 1].worldPos) ?: continue
                    CenteredDistancePill(
                        text = MeasurementUnit.formatAngle(deg),
                        centerX = v.screenPos.x.roundToInt(),
                        centerY = (v.screenPos.y - 56f).roundToInt(),
                        containerColor = BirchAmber.copy(alpha = 0.92f),
                        contentColor = FjordSlate
                    )
                }
            }

            if (!isShapeMode || anchors.size < 3) projectedSegments.forEachIndexed { i, seg ->
                if (i + 1 < anchors.size) {
                    val a = anchors[i]
                    val b = anchors[i + 1]
                    val dist = if (mode == MeasurementMode.HEIGHT) {
                        MeasurementMath.verticalDistance(a.worldPos, b.worldPos)
                    } else {
                        MeasurementMath.distance3D(a.worldPos, b.worldPos)
                    }
                    val midX = ((seg.startX.coerceIn(0f, viewportSize.width.toFloat()) +
                        seg.endX.coerceIn(0f, viewportSize.width.toFloat())) / 2f)
                        .roundToInt()
                        .coerceIn(72, (viewportSize.width - 72).coerceAtLeast(72))
                    val midY = ((seg.startY.coerceIn(0f, viewportSize.height.toFloat()) +
                        seg.endY.coerceIn(0f, viewportSize.height.toFloat())) / 2f)
                        .roundToInt()
                        .coerceIn(140, (viewportSize.height - 160).coerceAtLeast(140))

                    CenteredDistancePill(
                        text = unit.formatDistance(dist * calibration),
                        centerX = midX,
                        centerY = midY,
                        containerColor = FjordSlate.copy(alpha = 0.88f),
                        contentColor = BirchWhite
                    )
                }
            }

            livePreviewSegment?.takeIf { canAddPoint && (!isShapeMode || anchors.size < 2) }?.let { seg ->
                if (livePreviewDistance != null) {
                    val midX = ((seg.startX.coerceIn(0f, viewportSize.width.toFloat()) +
                        seg.endX.coerceIn(0f, viewportSize.width.toFloat())) / 2f)
                        .roundToInt()
                        .coerceIn(72, (viewportSize.width - 72).coerceAtLeast(72))
                    val midY = ((seg.startY.coerceIn(0f, viewportSize.height.toFloat()) +
                        seg.endY.coerceIn(0f, viewportSize.height.toFloat())) / 2f)
                        .roundToInt()
                        .coerceIn(140, (viewportSize.height - 160).coerceAtLeast(140))

                    CenteredDistancePill(
                        text = unit.formatDistance(livePreviewDistance * calibration),
                        centerX = midX,
                        centerY = midY,
                        containerColor = GlacierBlue.copy(alpha = 0.92f),
                        contentColor = Color.White
                    )
                }
            }
        }

        // 4. Clean Top Nordic HUD (No technical engine badge)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mode Selector Pill (Línea / Área / Altura)
                Surface(
                    shape = CircleShape,
                    color = FjordSlate.copy(alpha = 0.82f),
                    border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MeasurementMode.entries.forEach { m ->
                            val selected = m == mode
                            val label = when (m) {
                                MeasurementMode.LINE -> stringResource(R.string.mode_line)
                                MeasurementMode.AREA -> stringResource(R.string.mode_area)
                                MeasurementMode.HEIGHT -> stringResource(R.string.mode_height)
                                MeasurementMode.RECT -> stringResource(R.string.mode_rect)
                                MeasurementMode.BOX -> stringResource(R.string.mode_box)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) BirchWhite else Color.Transparent)
                                    .clickable {
                                        mode = m
                                        arController?.clearAnchors()
                                        anchors = emptyList()
                                        overlaySegments = emptyList()
                                        haptics.tick()
                                    }
                                    .padding(horizontal = 11.dp, vertical = 7.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) FjordSlate else BirchWhite.copy(alpha = 0.88f),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }

                // Right Controls: History + Unit Pill
                Spacer(Modifier.width(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (calibration != 1f) {
                        Surface(
                            shape = CircleShape,
                            color = BirchAmber.copy(alpha = 0.9f),
                            contentColor = FjordSlate,
                            onClick = { showCalibrationDialog = true }
                        ) {
                            Text(
                                text = String.format(java.util.Locale.US, "%+.1f%%", (calibration - 1f) * 100f),
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = FjordSlate.copy(alpha = 0.82f),
                        contentColor = BirchWhite,
                        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
                        onClick = { showHistorySheet = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = stringResource(R.string.history_title), modifier = Modifier.size(16.dp))
                            if (history.isNotEmpty()) {
                                Text("${history.size}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = FjordSlate.copy(alpha = 0.82f),
                        contentColor = BirchWhite,
                        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
                        onClick = {
                            val all = MeasurementUnit.entries
                            onUnitChange(all[(unit.ordinal + 1) % all.size])
                            haptics.tick()
                        }
                    ) {
                        Text(
                            text = unit.symbol.uppercase(),
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            // Calm Hint Pill only when surface is not ready / too far
            AnimatedVisibility(
                visible = reticle.statusHint != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = BirchAmber.copy(alpha = 0.92f),
                    contentColor = FjordSlate
                ) {
                    Text(
                        text = reticle.statusHint?.let { stringResource(it.textRes()) }.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Rectangle / box: what to tap next
            AnimatedVisibility(
                visible = reticle.statusHint == null && shapeHint != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = FjordSlate.copy(alpha = 0.88f),
                    contentColor = BirchWhite
                ) {
                    Text(
                        text = shapeHint.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Low light: offer the torch (kept visible while on, so it can be turned off again)
            AnimatedVisibility(
                visible = reticle.torchAvailable && (reticle.isLowLight || reticle.torchOn),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (reticle.torchOn) BirchWhite else FjordSlate.copy(alpha = 0.88f),
                    contentColor = if (reticle.torchOn) FjordSlate else BirchWhite,
                    border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.25f)),
                    onClick = {
                        arController?.setTorch(!reticle.torchOn)
                        haptics.tick()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (reticle.torchOn) Icons.Rounded.FlashOff else Icons.Rounded.FlashOn,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = stringResource(if (reticle.torchOn) R.string.torch_off else R.string.torch_on_low_light),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            // Total Result Banner
            AnimatedVisibility(
                visible = totalResultText != null,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Surface(
                    shape = CircleShape,
                    color = NordicPine.copy(alpha = 0.94f),
                    contentColor = Color.White,
                    border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.25f)),
                    onClick = {
                        totalResultText?.let { text ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(clipLabel, text))
                            copiedFeedback = true
                            haptics.click()
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = totalResultText.orEmpty(),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = stringResource(R.string.copy),
                            modifier = Modifier.size(16.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.share),
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable {
                                    result?.let { ShareHelper.shareText(context, ResultText.shareText(context, it, unit)) }
                                }
                                .padding(5.dp)
                        )
                        if (calibrationReferenceM != null) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = stringResource(R.string.calibrate_length),
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { showCalibrationDialog = true }
                                    .padding(5.dp)
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = photoStatusMessage != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = CircleShape,
                    color = GlacierBlue.copy(alpha = 0.94f),
                    contentColor = Color.White,
                    enabled = lastPhotoUri != null,
                    onClick = {
                        lastPhotoUri?.let { ShareHelper.shareImage(context, it, totalResultText) }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (lastPhotoUri != null) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = photoStatusMessage.orEmpty(),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // 5. Bottom Action Controls (Undo, '+', Photo Capture, Clear)
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 104.dp, start = 20.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = {
                    val removed = anchors.lastOrNull() ?: return@FilledTonalIconButton
                    arController?.removeAnchor(removed.id)
                    anchors = anchors.dropLast(1)
                    copiedFeedback = false
                    haptics.tick()
                },
                enabled = anchors.isNotEmpty(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FjordSlate.copy(alpha = 0.84f),
                    contentColor = BirchWhite,
                    disabledContainerColor = FjordSlate.copy(alpha = 0.42f),
                    disabledContentColor = BirchWhite.copy(alpha = 0.35f)
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.undo))
            }

            Surface(
                shape = CircleShape,
                color = if (reticle.hasValidHit && canAddPoint) BirchWhite else BirchWhite.copy(alpha = 0.40f),
                contentColor = if (reticle.hasValidHit && canAddPoint) FjordSlate else FjordSlate.copy(alpha = 0.55f),
                // No shadow on the translucent disabled state: the elevation shadow shows
                // through the 40% alpha fill as a faceted (octagon-like) inner shape.
                shadowElevation = if (reticle.hasValidHit && canAddPoint) 6.dp else 0.dp,
                enabled = reticle.hasValidHit && canAddPoint,
                onClick = {
                    val hitPos = reticle.worldPos ?: return@Surface
                    if (!reticle.hasValidHit || !canAddPoint) return@Surface
                    val pointId = nextId++
                    arController?.requestAddCenterPoint(
                        pointId,
                        snapTo = if (reticle.snap == SnapKind.POINT) hitPos else null
                    )
                    val newAnchors = anchors + MeasureAnchorPoint(
                        id = pointId,
                        worldPos = hitPos,
                        screenPos = ScreenPoint(
                            viewportSize.width / 2f,
                            viewportSize.height / 2f,
                            true
                        ),
                        confidence = reticle.confidence,
                        hasPersistentAnchor = true
                    )
                    anchors = newAnchors
                    copiedFeedback = false
                    if ((mode == MeasurementMode.AREA && newAnchors.size >= 3) || newAnchors.size == maxPoints) {
                        haptics.doubleClick()
                    } else {
                        haptics.click()
                    }
                },
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.add_point),
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            FilledTonalIconButton(
                onClick = {
                    val capture = {
                        val shotAnchors = anchors
                        val shotMode = mode
                        val shotSummary = totalResultText
                        val shotSegments = if (isShapeMode) overlaySegments.filterNotNull() else emptyList()
                        arController?.captureCameraBitmap { bmp ->
                            if (bmp == null) {
                                photoStatusMessage = photoCaptureFailedText
                                return@captureCameraBitmap
                            }
                            // Encoding and writing the JPEG is slow: keep it off the main thread.
                            scope.launch {
                                val uri = withContext(Dispatchers.IO) {
                                    PhotoCaptureHelper.saveAnnotatedMeasurement(
                                        context = context,
                                        cameraBitmap = bmp,
                                        anchors = shotAnchors,
                                        mode = shotMode,
                                        unit = unit,
                                        totalSummary = shotSummary,
                                        shapeSegments = shotSegments,
                                        lengthScale = calibration
                                    ).also { bmp.recycle() }
                                }
                                if (uri != null) {
                                    lastPhotoUri = uri
                                    photoStatusMessage = photoSavedText
                                    haptics.doubleClick()
                                } else {
                                    photoStatusMessage = photoSaveFailedText
                                }
                            }
                        }
                        Unit
                    }
                    val needsStoragePermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                        PackageManager.PERMISSION_GRANTED
                    if (needsStoragePermission) {
                        pendingPhotoCapture = capture
                        storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    } else {
                        capture()
                    }
                },
                enabled = anchors.isNotEmpty(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FjordSlate.copy(alpha = 0.84f),
                    contentColor = BirchWhite,
                    disabledContainerColor = FjordSlate.copy(alpha = 0.42f),
                    disabledContentColor = BirchWhite.copy(alpha = 0.35f)
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = stringResource(R.string.save_photo))
            }

            FilledTonalIconButton(
                onClick = {
                    if (result != null) {
                        updateHistory(
                            listOf(
                                MeasurementRecord(
                                    id = System.currentTimeMillis(),
                                    result = result,
                                    pointCount = anchors.size
                                )
                            ) + history
                        )
                    }
                    arController?.clearAnchors()
                    anchors = emptyList()
                    copiedFeedback = false
                    haptics.tick()
                },
                enabled = anchors.isNotEmpty(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FjordSlate.copy(alpha = 0.84f),
                    contentColor = BirchWhite,
                    disabledContainerColor = FjordSlate.copy(alpha = 0.42f),
                    disabledContentColor = BirchWhite.copy(alpha = 0.35f)
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.save_and_clear))
            }
        }
    }

    if (showCalibrationDialog) {
        CalibrationDialog(
            measuredMeters = calibrationReferenceM,
            unit = unit,
            current = calibration,
            onApply = { f ->
                calibration = f
                store.lengthCalibration = f
                showCalibrationDialog = false
                haptics.doubleClick()
            },
            onReset = {
                calibration = 1f
                store.lengthCalibration = 1f
                showCalibrationDialog = false
            },
            onDismiss = { showCalibrationDialog = false }
        )
    }

    if (showHistorySheet) {
        ModalBottomSheet(onDismissRequest = { showHistorySheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(stringResource(R.string.history_title), style = MaterialTheme.typography.headlineMedium)
                    if (history.isNotEmpty()) {
                        OutlinedButton(onClick = { updateHistory(emptyList()) }) {
                            Text(stringResource(R.string.clear_history))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (history.isEmpty()) {
                    Text(
                        text = stringResource(R.string.history_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(history, key = { it.id }) { item ->
                            val itemText = ResultText.format(context, item.result, unit)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(itemText, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        stringResource(
                                            R.string.history_item_meta,
                                            item.pointCount,
                                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                                                .format(Date(item.timestampMillis))
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(clipLabel, itemText))
                                    haptics.click()
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = stringResource(R.string.copy))
                                }
                                IconButton(onClick = {
                                    ShareHelper.shareText(context, ResultText.shareText(context, item.result, unit))
                                }) {
                                    Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share))
                                }
                            }
                            HorizontalDivider()
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * Draws a measurement line. Pieces hidden behind real objects (depth map) are drawn faint and
 * dotted, so the line reads as passing behind them instead of floating in front.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMeasureSegment(
    seg: ScreenSegment,
    color: Color,
    width: Float,
    dashed: Boolean
) {
    val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
    val dots = PathEffect.dashPathEffect(floatArrayOf(4f, 10f), 0f)
    if (seg.pieces.isEmpty()) {
        drawLine(color, Offset(seg.startX, seg.startY), Offset(seg.endX, seg.endY), width, StrokeCap.Round, if (dashed) dash else null)
        return
    }
    seg.pieces.forEach { piece ->
        val p = piece.segment
        drawLine(
            color = if (piece.occluded) color.copy(alpha = 0.35f) else color,
            start = Offset(p.startX, p.startY),
            end = Offset(p.endX, p.endY),
            strokeWidth = if (piece.occluded) width * 0.7f else width,
            cap = StrokeCap.Round,
            pathEffect = if (piece.occluded) dots else if (dashed) dash else null
        )
    }
}

@Composable
private fun CenteredDistancePill(
    text: String,
    centerX: Int,
    centerY: Int,
    containerColor: Color,
    contentColor: Color
) {
    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            modifier = Modifier
                .onSizeChanged { pillSize = it }
                .offset {
                    IntOffset(
                        x = centerX - pillSize.width / 2,
                        y = centerY - pillSize.height / 2
                    )
                },
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.18f)),
            shadowElevation = 2.dp
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
internal fun CameraPermissionPrompt(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(72.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(32.dp)
                )
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.camera_permission_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.camera_permission_desc),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onRequestPermission,
            colors = ButtonDefaults.buttonColors(containerColor = NordicPine)
        ) {
            Text(stringResource(R.string.grant_permission))
        }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onOpenSettings) {
            Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.open_settings))
        }
    }
}

@Composable
internal fun ArUnavailableFallback(
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.ar_unavailable_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message + "\n\n" + stringResource(R.string.ar_unavailable_level_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private const val RETICLE_MIN_RADIUS_PX = 24f
private const val RETICLE_MAX_RADIUS_PX = 96f
