package com.nordic.measure.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nordic.measure.R
import com.nordic.measure.ar.ArCameraView
import com.nordic.measure.domain.DepthEngineTier
import com.nordic.measure.domain.MeasureAnchorPoint
import com.nordic.measure.domain.MeasurementMath
import com.nordic.measure.domain.MeasurementMode
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.domain.ReticleState
import com.nordic.measure.ui.theme.BirchAmber
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate
import com.nordic.measure.ui.theme.GlacierBlue
import com.nordic.measure.ui.theme.NordicPine
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MeasureScreen(
    unit: MeasurementUnit,
    onUnitChange: (MeasurementUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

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
    var reticle by remember { mutableStateOf(ReticleState()) }
    var arError by remember { mutableStateOf<String?>(null) }
    var nextId by remember { mutableLongStateOf(1L) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var copiedFeedback by remember { mutableStateOf(false) }

    if (!hasCameraPermission) {
        CameraPermissionPrompt(
            onRequestPermission = { permissionLauncher.launch(Manifest.permission.CAMERA) },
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
        if (last != null && hit != null) {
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
            onFrameUpdate = { newReticle, projectedAnchors ->
                reticle = newReticle
                if (projectedAnchors.size == anchors.size) {
                    anchors = projectedAnchors
                }
            },
            onArUnavailable = { msg -> arError = msg }
        )

        // 2. Vector AR Overlay (Reticle + Lines + Polygon)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)

            // Draw polygon fill in AREA mode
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

            // Draw placed segments
            for (i in 0 until anchors.size - 1) {
                val a = anchors[i].screenPos
                val b = anchors[i + 1].screenPos
                if (a.isVisible && b.isVisible) {
                    drawLine(
                        color = BirchWhite,
                        start = Offset(a.x, a.y),
                        end = Offset(b.x, b.y),
                        strokeWidth = 6f,
                        cap = StrokeCap.Round
                    )
                }
            }

            // Draw dashed preview line from last anchor to center reticle
            val lastAnchor = anchors.lastOrNull()
            if (lastAnchor != null && lastAnchor.screenPos.isVisible && reticle.hasValidHit) {
                drawLine(
                    color = GlacierBlue,
                    start = Offset(lastAnchor.screenPos.x, lastAnchor.screenPos.y),
                    end = center,
                    strokeWidth = 5f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 12f), 0f)
                )
            }

            // Draw anchor dots
            anchors.forEach { pt ->
                if (pt.screenPos.isVisible) {
                    val p = Offset(pt.screenPos.x, pt.screenPos.y)
                    drawCircle(color = BirchWhite, radius = 14f, center = p)
                    drawCircle(color = NordicPine, radius = 8f, center = p)
                }
            }

            // Draw Nordic Precision Reticle
            val reticleColor = when {
                !reticle.isTracking -> BirchAmber
                reticle.isOnPlane -> NordicPine
                reticle.hasValidHit -> GlacierBlue
                else -> BirchWhite.copy(alpha = 0.6f)
            }
            drawCircle(
                color = reticleColor,
                radius = 32f,
                center = center,
                style = Stroke(width = 4f)
            )
            drawCircle(
                color = BirchWhite,
                radius = 6f,
                center = center
            )
        }

        // 3. Floating Segment Distance Labels
        for (i in 0 until anchors.size - 1) {
            val a = anchors[i]
            val b = anchors[i + 1]
            if (a.screenPos.isVisible && b.screenPos.isVisible) {
                val midX = ((a.screenPos.x + b.screenPos.x) / 2f).roundToInt()
                val midY = ((a.screenPos.y + b.screenPos.y) / 2f).roundToInt()
                val dist = if (mode == MeasurementMode.HEIGHT) {
                    MeasurementMath.verticalDistance(a.worldPos, b.worldPos)
                } else {
                    MeasurementMath.distance3D(a.worldPos, b.worldPos)
                }
                DistancePill(
                    text = unit.formatDistance(dist),
                    offset = IntOffset(midX - 70, midY - 28),
                    containerColor = FjordSlate.copy(alpha = 0.85f),
                    contentColor = BirchWhite
                )
            }
        }

        // Live preview label near reticle
        val lastAnchor = anchors.lastOrNull()
        if (lastAnchor != null && lastAnchor.screenPos.isVisible && livePreviewDistance != null && viewportSize.width > 0) {
            val midX = ((lastAnchor.screenPos.x + viewportSize.width / 2f) / 2f).roundToInt()
            val midY = ((lastAnchor.screenPos.y + viewportSize.height / 2f) / 2f).roundToInt()
            DistancePill(
                text = unit.formatDistance(livePreviewDistance),
                offset = IntOffset(midX - 70, midY - 28),
                containerColor = GlacierBlue.copy(alpha = 0.92f),
                contentColor = Color.White
            )
        }

        // 4. Top Nordic HUD: Depth Engine Status + Mode & Unit Pills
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
                // Engine Tier Badge
                Surface(
                    shape = RoundedCornerShape(50),
                    color = FjordSlate.copy(alpha = 0.72f),
                    contentColor = BirchWhite
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (reticle.tier == DepthEngineTier.SEARCHING) {
                            LoadingIndicator(
                                modifier = Modifier.size(16.dp),
                                color = BirchAmber
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (reticle.isOnPlane) NordicPine else GlacierBlue)
                            )
                        }
                        Text(
                            text = reticle.tier.label,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                // Unit Pill Switcher
                Surface(
                    shape = RoundedCornerShape(50),
                    color = FjordSlate.copy(alpha = 0.72f),
                    contentColor = BirchWhite,
                    onClick = {
                        val all = MeasurementUnit.entries
                        onUnitChange(all[(unit.ordinal + 1) % all.size])
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                ) {
                    Text(
                        text = unit.symbol.uppercase(),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Mode Selector Pills (Línea / Área / Altura)
            Surface(
                shape = RoundedCornerShape(50),
                color = FjordSlate.copy(alpha = 0.72f)
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MeasurementMode.entries.forEach { m ->
                        val selected = m == mode
                        val label = when (m) {
                            MeasurementMode.LINE -> stringResource(R.string.mode_line)
                            MeasurementMode.AREA -> stringResource(R.string.mode_area)
                            MeasurementMode.HEIGHT -> stringResource(R.string.mode_height)
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) BirchWhite else Color.Transparent,
                            contentColor = if (selected) FjordSlate else BirchWhite,
                            onClick = {
                                mode = m
                                anchors = emptyList()
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                            )
                        }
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
                    shape = RoundedCornerShape(20.dp),
                    color = NordicPine.copy(alpha = 0.92f),
                    contentColor = Color.White,
                    onClick = {
                        totalResultText?.let { text ->
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Medición Mått", text))
                            copiedFeedback = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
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
        }

        // 5. Bottom Action Controls (Undo, Big '+', Clear) above the FloatingToolbar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 104.dp, start = 24.dp, end = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconButton(
                onClick = {
                    if (anchors.isNotEmpty()) {
                        anchors = anchors.dropLast(1)
                        copiedFeedback = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
                enabled = anchors.isNotEmpty(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FjordSlate.copy(alpha = 0.78f),
                    contentColor = BirchWhite
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Deshacer")
            }

            // Apple-style tactile '+' Add Point Button
            Surface(
                shape = CircleShape,
                color = if (reticle.hasValidHit) BirchWhite else BirchWhite.copy(alpha = 0.45f),
                contentColor = FjordSlate,
                shadowElevation = 6.dp,
                onClick = {
                    val hitPos = reticle.worldPos ?: return@Surface
                    anchors = anchors + MeasureAnchorPoint(
                        id = nextId++,
                        worldPos = hitPos,
                        screenPos = com.nordic.measure.domain.ScreenPoint(
                            viewportSize.width / 2f,
                            viewportSize.height / 2f,
                            true
                        ),
                        confidence = reticle.confidence
                    )
                    copiedFeedback = false
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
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
                    anchors = emptyList()
                    copiedFeedback = false
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                },
                enabled = anchors.isNotEmpty(),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = FjordSlate.copy(alpha = 0.78f),
                    contentColor = BirchWhite
                ),
                modifier = Modifier.size(48.dp)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Limpiar")
            }
        }
    }
}

@Composable
private fun DistancePill(
    text: String,
    offset: IntOffset,
    containerColor: Color,
    contentColor: Color
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        Surface(
            modifier = Modifier
                .padding(start = 0.dp)
                .then(
                    Modifier.androidxOffset(offset)
                ),
            shape = RoundedCornerShape(50),
            color = containerColor,
            contentColor = contentColor,
            shadowElevation = 2.dp
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}

private fun Modifier.androidxOffset(offset: IntOffset): Modifier =
    this.offset { offset }

@Composable
private fun CameraPermissionPrompt(
    onRequestPermission: () -> Unit,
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
    }
}

@Composable
private fun ArUnavailableFallback(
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
