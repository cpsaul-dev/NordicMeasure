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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nordic.measure.R
import com.nordic.measure.ar.ArCameraView
import com.nordic.measure.domain.SurfaceColor
import com.nordic.measure.domain.SurfaceColorMath
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private const val MAX_SAVED_COLORS = 12

/** Weight of each new sample in the running average; lower = steadier but slower to react. */
private const val COLOR_SMOOTHING = 0.35f

@Composable
fun ColorScreen(modifier: Modifier = Modifier) {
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
    ) { granted -> hasCameraPermission = granted }

    var liveColor by remember { mutableStateOf<SurfaceColor?>(null) }
    var frozenColor by remember { mutableStateOf<SurfaceColor?>(null) }
    var savedColors by remember { mutableStateOf<List<SurfaceColor>>(emptyList()) }
    var arError by remember { mutableStateOf<String?>(null) }
    var copiedHex by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedHex) {
        if (copiedHex != null) {
            delay(1800)
            copiedHex = null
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
        ArUnavailableFallback(message = arError ?: "ARCore no disponible", modifier = modifier)
        return
    }

    val shownColor = frozenColor ?: liveColor

    fun copy(color: SurfaceColor) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("Color Mått", color.hex))
        copiedHex = color.hex
        haptics.click()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(FjordSlate)
    ) {
        ArCameraView(
            modifier = Modifier.fillMaxSize(),
            anchors = emptyList(),
            onFrameUpdate = { _, _, _, _ -> },
            onArUnavailable = { msg -> arError = msg },
            onCenterColor = { sample ->
                val prev = liveColor
                liveColor = if (prev == null) sample else SurfaceColor(
                    r = (prev.r + (sample.r - prev.r) * COLOR_SMOOTHING).roundToInt(),
                    g = (prev.g + (sample.g - prev.g) * COLOR_SMOOTHING).roundToInt(),
                    b = (prev.b + (sample.b - prev.b) * COLOR_SMOOTHING).roundToInt()
                )
            }
        )

        // Sampling reticle: the inner square is exactly the patch that is averaged.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val patch = SurfaceColorMath.patchSizePx(size.width.toInt(), size.height.toInt()).toFloat()
            val ringRadius = patch * 0.5f + 22f
            shownColor?.let {
                drawCircle(
                    color = Color(it.argb),
                    radius = ringRadius,
                    center = center,
                    style = Stroke(width = 14f)
                )
            }
            drawCircle(
                color = BirchWhite,
                radius = ringRadius + 8f,
                center = center,
                style = Stroke(width = 3f)
            )
            drawRect(
                color = BirchWhite,
                topLeft = Offset(center.x - patch / 2f, center.y - patch / 2f),
                size = Size(patch, patch),
                style = Stroke(width = 2f)
            )
        }

        // Top hint
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 16.dp, start = 24.dp, end = 24.dp),
            shape = CircleShape,
            color = FjordSlate.copy(alpha = 0.82f),
            contentColor = BirchWhite,
            border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f))
        ) {
            Text(
                text = stringResource(R.string.color_hint),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        // Bottom color card (above the floating tab bar)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 84.dp, start = 16.dp, end = 16.dp)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AnimatedVisibility(visible = copiedHex != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(shape = CircleShape, color = BirchWhite, contentColor = FjordSlate) {
                    Text(
                        text = stringResource(R.string.color_copied, copiedHex.orEmpty()),
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            if (savedColors.isNotEmpty()) {
                SavedColorsRow(
                    colors = savedColors,
                    onCopy = ::copy,
                    onClear = {
                        savedColors = emptyList()
                        haptics.tick()
                    }
                )
            }

            Surface(
                shape = RoundedCornerShape(28.dp),
                color = FjordSlate.copy(alpha = 0.90f),
                contentColor = BirchWhite,
                border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(shownColor?.let { Color(it.argb) } ?: FjordSlate)
                            .border(1.dp, BirchWhite.copy(alpha = 0.3f), RoundedCornerShape(18.dp))
                            .clickable(enabled = shownColor != null) { shownColor?.let(::copy) }
                    )
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = shownColor?.hex ?: "—",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace)
                        )
                        Text(
                            text = shownColor?.rgbText ?: stringResource(R.string.color_waiting),
                            style = MaterialTheme.typography.bodySmall,
                            color = BirchWhite.copy(alpha = 0.75f)
                        )
                        shownColor?.let {
                            Text(
                                text = it.hslText,
                                style = MaterialTheme.typography.bodySmall,
                                color = BirchWhite.copy(alpha = 0.75f)
                            )
                        }
                    }

                    val iconColors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = BirchWhite.copy(alpha = 0.12f),
                        contentColor = BirchWhite,
                        disabledContainerColor = BirchWhite.copy(alpha = 0.06f),
                        disabledContentColor = BirchWhite.copy(alpha = 0.35f)
                    )
                    FilledTonalIconButton(
                        onClick = {
                            frozenColor = if (frozenColor == null) liveColor else null
                            haptics.tick()
                        },
                        enabled = liveColor != null,
                        colors = iconColors
                    ) {
                        Icon(
                            imageVector = if (frozenColor != null) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = stringResource(
                                if (frozenColor != null) R.string.color_unfreeze else R.string.color_freeze
                            )
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { shownColor?.let(::copy) },
                        enabled = shownColor != null,
                        colors = iconColors
                    ) {
                        Icon(
                            imageVector = if (copiedHex != null && copiedHex == shownColor?.hex) {
                                Icons.Rounded.Check
                            } else {
                                Icons.Rounded.ContentCopy
                            },
                            contentDescription = stringResource(R.string.color_copy)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = {
                            val c = shownColor ?: return@FilledTonalIconButton
                            savedColors = (listOf(c) + savedColors.filterNot { it == c }).take(MAX_SAVED_COLORS)
                            haptics.click()
                        },
                        enabled = shownColor != null,
                        colors = iconColors
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.color_save))
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedColorsRow(
    colors: List<SurfaceColor>,
    onCopy: (SurfaceColor) -> Unit,
    onClear: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = FjordSlate.copy(alpha = 0.82f),
        contentColor = BirchWhite,
        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f))
    ) {
        Row(
            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                modifier = Modifier.weight(1f, fill = false),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(colors, key = { it.argb }) { c ->
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(c.argb))
                            .border(1.dp, BirchWhite.copy(alpha = 0.4f), CircleShape)
                            .clickable { onCopy(c) }
                    )
                }
            }
            FilledTonalIconButton(
                onClick = onClear,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = BirchWhite.copy(alpha = 0.8f)
                ),
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = stringResource(R.string.color_clear_saved),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
