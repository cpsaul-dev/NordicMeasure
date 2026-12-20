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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import com.nordic.measure.R
import com.nordic.measure.domain.RalClassic
import com.nordic.measure.data.MattStore
import androidx.compose.material.icons.rounded.Share
import com.nordic.measure.ar.ArCameraView
import com.nordic.measure.domain.ColorSample
import com.nordic.measure.domain.SurfaceColor
import com.nordic.measure.domain.SurfaceColorMath
import com.nordic.measure.ui.theme.BirchAmber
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
    var cameraPermissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        cameraPermissionDenied = !granted
    }

    var liveColor by remember { mutableStateOf<SurfaceColor?>(null) }
    var liveUneven by remember { mutableStateOf(false) }
    var frozenColor by remember { mutableStateOf<SurfaceColor?>(null) }
    val store = remember(context) { MattStore(context) }
    val shareFooter = stringResource(R.string.share_measurement_footer)
    val clipLabel = stringResource(R.string.clip_label_color)
    val colorNames = stringArrayResource(R.array.color_names)
    var savedColors by remember { mutableStateOf(store.savedColors) }
    fun updateSavedColors(colors: List<SurfaceColor>) {
        savedColors = colors
        store.savedColors = colors
    }
    var arError by remember { mutableStateOf<String?>(null) }
    var copiedText by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedText) {
        if (copiedText != null) {
            delay(1800)
            copiedText = null
        }
    }

    if (!hasCameraPermission) {
        CameraPermissionPrompt(
            denied = cameraPermissionDenied,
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
        ArUnavailableFallback(message = arError.orEmpty(), modifier = modifier)
        return
    }

    val shownColor = frozenColor ?: liveColor
    val nearestRal = remember(shownColor) { shownColor?.let { RalClassic.nearest(it) } }
    val showUneven = frozenColor == null && liveColor != null && liveUneven

    /** Copies [text]; copying a live reading also freezes it so the copied value stays on screen. */
    fun copyText(text: String, color: SurfaceColor) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(clipLabel, text))
        if (frozenColor == null) frozenColor = color
        copiedText = text
        haptics.click()
    }

    fun copy(color: SurfaceColor) = copyText(color.hex, color)

    fun toggleFreeze() {
        if (frozenColor == null && liveColor == null) return
        frozenColor = if (frozenColor == null) liveColor else null
        haptics.tick()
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
            onCenterColor = { reading: ColorSample ->
                liveUneven = reading.isUneven
                val sample = reading.color
                val prev = liveColor
                liveColor = if (prev == null) sample else SurfaceColor(
                    r = (prev.r + (sample.r - prev.r) * COLOR_SMOOTHING).roundToInt(),
                    g = (prev.g + (sample.g - prev.g) * COLOR_SMOOTHING).roundToInt(),
                    b = (prev.b + (sample.b - prev.b) * COLOR_SMOOTHING).roundToInt()
                )
            }
        )

        // Sampling reticle: the inner square is exactly the patch that is averaged.
        // Tap anywhere on the camera to freeze / resume the reading.
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures(onTap = { toggleFreeze() }) }
        ) {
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
            color = if (showUneven) BirchAmber.copy(alpha = 0.92f) else FjordSlate.copy(alpha = 0.82f),
            contentColor = if (showUneven) FjordSlate else BirchWhite,
            border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f))
        ) {
            Text(
                text = stringResource(
                    when {
                        frozenColor != null -> R.string.color_hint_frozen
                        showUneven -> R.string.color_hint_uneven
                        else -> R.string.color_hint
                    }
                ),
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
            AnimatedVisibility(visible = copiedText != null, enter = fadeIn(), exit = fadeOut()) {
                Surface(shape = CircleShape, color = BirchWhite, contentColor = FjordSlate) {
                    Text(
                        text = stringResource(R.string.color_copied, copiedText.orEmpty()),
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
                        updateSavedColors(emptyList())
                        haptics.tick()
                    }
                )
            }

            ColorReadoutCard(
                color = shownColor,
                colorName = shownColor?.let { colorNames[SurfaceColorMath.nearestNameIndex(it)] },
                ral = nearestRal?.first,
                frozen = frozenColor != null,
                canFreeze = liveColor != null,
                onCopyColor = { shownColor?.let(::copy) },
                onCopyText = { text -> shownColor?.let { copyText(text, it) } },
                onToggleFreeze = ::toggleFreeze,
                onSave = {
                    val c = shownColor ?: return@ColorReadoutCard
                    updateSavedColors((listOf(c) + savedColors.filterNot { it == c }).take(MAX_SAVED_COLORS))
                    haptics.click()
                },
                onShare = {
                    val c = shownColor ?: return@ColorReadoutCard
                    if (frozenColor == null) frozenColor = c
                    ShareHelper.shareText(
                        context,
                        "${c.hex} · ${c.cssRgb} · ${c.cssHsl}\n≈ ${colorNames[SurfaceColorMath.nearestNameIndex(c)]}" +
                            (nearestRal?.let { (ral, _) -> " · ${ral.label} ${ral.name}" } ?: "") + "\n— " +
                            shareFooter
                    )
                }
            )
        }
    }
}

/** A small pill showing one format of the color; tapping it copies exactly that text. */
@Composable
private fun CopyFormatChip(
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = BirchWhite.copy(alpha = 0.10f),
        contentColor = BirchWhite,
        onClick = onClick,
        enabled = enabled,
        modifier = modifier
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp)
        )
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

/**
 * The color readout. Layout, top to bottom, so nothing wraps or gets cut even on a 320 dp screen:
 * swatch + HEX + name + the three actions; the RAL reference on its own full-width line; and the
 * RGB / HSL chips. Every text is a single line.
 */
@Composable
internal fun ColorReadoutCard(
    color: SurfaceColor?,
    colorName: String?,
    ral: RalClassic.Ral?,
    frozen: Boolean,
    canFreeze: Boolean,
    onCopyColor: () -> Unit,
    onCopyText: (String) -> Unit,
    onToggleFreeze: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = FjordSlate.copy(alpha = 0.90f),
        contentColor = BirchWhite,
        border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
        shadowElevation = 6.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        val iconColors = IconButtonDefaults.filledTonalIconButtonColors(
            containerColor = BirchWhite.copy(alpha = 0.12f),
            contentColor = BirchWhite,
            disabledContainerColor = BirchWhite.copy(alpha = 0.06f),
            disabledContentColor = BirchWhite.copy(alpha = 0.35f)
        )
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // A single tap on the swatch or the text copies the HEX.
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = color != null, onClick = onCopyColor),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(color?.let { Color(it.argb) } ?: FjordSlate)
                            .border(1.dp, BirchWhite.copy(alpha = 0.3f), RoundedCornerShape(14.dp))
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = color?.hex ?: "—",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 18.sp
                            ),
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = colorName?.let { "≈ $it" } ?: stringResource(R.string.color_waiting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = BirchWhite.copy(alpha = 0.8f),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    FilledTonalIconButton(
                        onClick = onToggleFreeze,
                        enabled = canFreeze,
                        colors = iconColors,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = if (frozen) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = stringResource(if (frozen) R.string.color_unfreeze else R.string.color_freeze)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onSave,
                        enabled = color != null,
                        colors = iconColors,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = stringResource(R.string.color_save))
                    }
                    FilledTonalIconButton(
                        onClick = onShare,
                        enabled = color != null,
                        colors = iconColors,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = stringResource(R.string.share))
                    }
                }
            }

            ral?.let {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = "≈ ${it.label} · ${it.name}",
                    style = MaterialTheme.typography.labelLarge,
                    color = BirchWhite.copy(alpha = 0.8f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            color?.let { c ->
                Spacer(Modifier.size(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CopyFormatChip(c.cssRgb.replace(" ", ""), Modifier.weight(1f)) { onCopyText(c.cssRgb) }
                    CopyFormatChip(c.cssHsl.replace(" ", ""), Modifier.weight(1f)) { onCopyText(c.cssHsl) }
                }
            }
        }
    }
}

