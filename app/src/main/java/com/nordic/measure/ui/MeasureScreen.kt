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
import androidx.compose.foundation.lazy.LazyColumn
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
import kotlin.math.roundToInt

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
    var history by remember { mutableStateOf<List<MeasurementRecord>>(emptyList()) }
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
            delay(2200)
            photoStatusMessage = null
        }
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
            message = arError ?: "ARCore no disponible",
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

    val totalResultText = remember(anchors, mode, unit) {
        when {
            anchors.size < 2 -> null
            mode == MeasurementMode.AREA && anchors.size >= 3 -> {
                val area = MeasurementMath.polygonArea3D(anchors.map { it.worldPos })
                "Área: ${unit.formatArea(area)}"
            }
            mode == MeasurementMode.HEIGHT -> {
                val h = MeasurementMath.verticalDistance(anchors.first().worldPos, anchors.last().worldPos)
                "Altura: ${unit.formatDistance(h)}"
            }
            else -> {
                var total = 0f
                for (i in 0 until anchors.size - 1) {
                    total += MeasurementMath.distance3D(anchors[i].worldPos, anchors[i + 1].worldPos)
                }
                "Total: ${unit.formatDistance(total)}"
            }
        }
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
            onControllerReady = { arController = it },
            onFrameUpdate = { newReticle, projectedAnchors, segments, previewSeg ->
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

            // Draw placed segments (clipped in 3D near-plane so they never vanish when origin goes off-screen)
            projectedSegments.forEach { seg ->
                drawLine(
                    color = BirchWhite,
                    start = Offset(seg.startX, seg.startY),
                    end = Offset(seg.endX, seg.endY),
                    strokeWidth = 6f,
                    cap = StrokeCap.Round
                )
            }

            // Draw dashed preview line from last anchor to reticle (also clipped in 3D)
            livePreviewSegment?.let { seg ->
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

        // 3. Centered Floating Distance Pills (clamped inside screen when an endpoint is off-screen)
        if (viewportSize.width > 0 && viewportSize.height > 0) {
            projectedSegments.forEachIndexed { i, seg ->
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
                        text = unit.formatDistance(dist),
                        centerX = midX,
                        centerY = midY,
                        containerColor = FjordSlate.copy(alpha = 0.88f),
                        contentColor = BirchWhite
                    )
                }
            }

            livePreviewSegment?.let { seg ->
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
                        text = unit.formatDistance(livePreviewDistance),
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
                    border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f))
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MeasurementMode.entries.forEach { m ->
                            val selected = m == mode
                            val label = when (m) {
                                MeasurementMode.LINE -> stringResource(R.string.mode_line)
                                MeasurementMode.AREA -> stringResource(R.string.mode_area)
                                MeasurementMode.HEIGHT -> stringResource(R.string.mode_height)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (selected) BirchWhite else Color.Transparent)
                                    .clickable {
                                        mode = m
                                        arController?.clearAnchors()
                                        anchors = emptyList()
                                        haptics.tick()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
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
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                            Icon(Icons.Rounded.History, contentDescription = "Historial", modifier = Modifier.size(16.dp))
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
                        text = reticle.statusHint.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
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
                            text = if (reticle.torchOn) "Apagar linterna" else "Poca luz: encender linterna",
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
                            cm.setPrimaryClip(ClipData.newPlainText("Medición Mått", text))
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
                            style = MaterialTheme.typography.titleMedium
                        )
                        Icon(
                            imageVector = if (copiedFeedback) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copiar",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(visible = photoStatusMessage != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(
                    shape = CircleShape,
                    color = GlacierBlue.copy(alpha = 0.94f),
                    contentColor = Color.White
                ) {
                    Text(
                        text = photoStatusMessage.orEmpty(),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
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
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer")
            }

            Surface(
                shape = CircleShape,
                color = if (reticle.hasValidHit) BirchWhite else BirchWhite.copy(alpha = 0.40f),
                contentColor = if (reticle.hasValidHit) FjordSlate else FjordSlate.copy(alpha = 0.55f),
                // No shadow on the translucent disabled state: the elevation shadow shows
                // through the 40% alpha fill as a faceted (octagon-like) inner shape.
                shadowElevation = if (reticle.hasValidHit) 6.dp else 0.dp,
                enabled = reticle.hasValidHit,
                onClick = {
                    val hitPos = reticle.worldPos ?: return@Surface
                    if (!reticle.hasValidHit) return@Surface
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
                    if (mode == MeasurementMode.AREA && newAnchors.size >= 3) {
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
                        contentDescription = "Añadir punto",
                        modifier = Modifier.size(34.dp)
                    )
                }
            }

            FilledTonalIconButton(
                onClick = {
                    arController?.captureCameraBitmap { bmp ->
                        if (bmp != null) {
                            val ok = PhotoCaptureHelper.saveAnnotatedMeasurement(
                                context = context,
                                cameraBitmap = bmp,
                                anchors = anchors,
                                mode = mode,
                                unit = unit,
                                totalSummary = totalResultText
                            )
                            bmp.recycle()
                            if (ok) {
                                photoStatusMessage = "Foto guardada en Galería"
                                haptics.doubleClick()
                            } else {
                                photoStatusMessage = "No se pudo guardar la foto"
                            }
                        } else {
                            photoStatusMessage = "No se pudo capturar la cámara"
                        }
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
                Icon(Icons.Rounded.PhotoCamera, contentDescription = "Guardar foto")
            }

            FilledTonalIconButton(
                onClick = {
                    if (totalResultText != null) {
                        history = listOf(
                            MeasurementRecord(
                                id = System.currentTimeMillis(),
                                mode = mode,
                                formattedValue = totalResultText,
                                pointCount = anchors.size
                            )
                        ) + history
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
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Guardar y limpiar")
            }
        }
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
                    Text("Historial de sesión", style = MaterialTheme.typography.headlineMedium)
                    if (history.isNotEmpty()) {
                        OutlinedButton(onClick = { history = emptyList() }) {
                            Text("Vaciar")
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (history.isEmpty()) {
                    Text(
                        text = "Las mediciones que limpies aparecerán aquí para copiarlas rápidamente.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(history, key = { it.id }) { item ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(item.formattedValue, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${item.pointCount} puntos · ${item.mode.name}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Mått", item.formattedValue))
                                    haptics.click()
                                }) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar")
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
            Text("Abrir Ajustes")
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
            text = "ARCore no disponible",
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "$message\n\nPuedes seguir usando la pestaña Nivel con precisión de sensores.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

private const val RETICLE_MIN_RADIUS_PX = 24f
private const val RETICLE_MAX_RADIUS_PX = 96f
