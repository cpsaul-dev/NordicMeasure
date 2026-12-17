package com.nordic.measure.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nordic.measure.R
import com.nordic.measure.data.MattStore
import com.nordic.measure.domain.LevelFeedback
import com.nordic.measure.sensor.LevelSensorManager
import com.nordic.measure.ui.theme.FjordSlate
import com.nordic.measure.ui.theme.GlacierBlue
import com.nordic.measure.ui.theme.NordicPine
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.abs

private const val PREFS_NAME = "level_prefs"
private const val KEY_SOUND_FEEDBACK = "sound_feedback"
private const val FEEDBACK_POLL_MS = 40L

@Composable
fun LevelScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptics = remember(context) { NordicHaptics(context) }
    val store = remember(context) { MattStore(context) }
    val sensorManager = remember {
        LevelSensorManager(context).apply {
            val (pitch, roll) = store.levelTare
            setTare(pitch, roll)
        }
    }
    val state by sensorManager.state.collectAsStateWithLifecycle()

    DisposableEffect(sensorManager) {
        sensorManager.start()
        onDispose { sensorManager.stop() }
    }

    val prefs = remember(context) { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    var soundFeedback by remember { mutableStateOf(prefs.getBoolean(KEY_SOUND_FEEDBACK, false)) }
    var ringerMuted by remember { mutableStateOf(false) }
    val soundPlayer = remember(context) { LevelSoundPlayer(context) }
    DisposableEffect(soundPlayer) {
        onDispose { soundPlayer.release() }
    }

    var wasZeroed by remember { mutableStateOf(false) }
    LaunchedEffect(state.isZeroed) {
        // With guidance on, the feedback loop below owns the "level reached" haptic.
        if (state.isZeroed && !wasZeroed && !soundFeedback) {
            haptics.doubleClick()
        }
        wasZeroed = state.isZeroed
    }

    // "Hot / cold" guidance: beeps + ticks speed up as the device nears level,
    // then a chime + double vibration once it is level. Silence means level.
    val latestState by rememberUpdatedState(state)
    LaunchedEffect(soundFeedback) {
        if (!soundFeedback) return@LaunchedEffect
        val feedback = LevelFeedback()
        var nextBeepAt = 0L
        while (isActive) {
            ringerMuted = soundPlayer.isMuted
            val deviation = LevelFeedback.deviationDeg(latestState)
            if (feedback.update(deviation)) {
                soundPlayer.levelChime()
                haptics.doubleClick()
            }
            val now = SystemClock.uptimeMillis()
            if (!feedback.isLevel && now >= nextBeepAt) {
                soundPlayer.beep()
                haptics.tick()
                nextBeepAt = now + LevelFeedback.beepIntervalMs(deviation)
            } else if (feedback.isLevel) {
                nextBeepAt = 0L
            }
            delay(FEEDBACK_POLL_MS)
        }
    }

    val backgroundColor by animateColorAsState(
        targetValue = if (state.isZeroed) NordicPine else MaterialTheme.colorScheme.background,
        label = "levelBg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (state.isZeroed) Color.White else MaterialTheme.colorScheme.onBackground,
        label = "levelFg"
    )

    val animPitch by animateFloatAsState(
        targetValue = state.pitchDeg.coerceIn(-45f, 45f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pitch"
    )
    val animRoll by animateFloatAsState(
        targetValue = state.rollDeg,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "roll"
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Header & Angle Readout
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                shape = RoundedCornerShape(50),
                color = contentColor.copy(alpha = 0.1f),
                contentColor = contentColor
            ) {
                Text(
                    text = if (state.isZeroed) stringResource(R.string.level_aligned)
                    else if (state.isFlatMode) stringResource(R.string.level_mode_flat)
                    else stringResource(R.string.level_mode_clino),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(Modifier.height(20.dp))

            val primaryAngle = if (state.isFlatMode) {
                maxOf(abs(state.pitchDeg), abs(state.rollDeg))
            } else {
                abs(state.rollDeg)
            }

            Text(
                text = String.format(Locale.US, "%.1f°", primaryAngle),
                style = MaterialTheme.typography.displayLarge,
                color = contentColor
            )

            if (state.isFlatMode) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = String.format(
                        Locale.US,
                        "X %.1f°   ·   Y %.1f°",
                        state.rollDeg,
                        state.pitchDeg
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = contentColor.copy(alpha = 0.7f)
                )
            }
        }

        // Center Nordic Instrument Canvas
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            if (state.isFlatMode) {
                FlatBubbleLevelCanvas(
                    pitchDeg = animPitch,
                    rollDeg = animRoll.coerceIn(-45f, 45f),
                    isZeroed = state.isZeroed,
                    contentColor = contentColor
                )
            } else {
                ClinometerCanvas(
                    rollDeg = animRoll,
                    isZeroed = state.isZeroed,
                    contentColor = contentColor
                )
            }
        }

        // Bottom Calibration Controls (above FloatingToolbar)
        Row(
            modifier = Modifier.padding(bottom = 96.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalIconToggleButton(
                checked = soundFeedback,
                onCheckedChange = { enabled ->
                    soundFeedback = enabled
                    prefs.edit().putBoolean(KEY_SOUND_FEEDBACK, enabled).apply()
                    haptics.click()
                }
            ) {
                Icon(
                    imageVector = when {
                        !soundFeedback -> Icons.AutoMirrored.Rounded.VolumeOff
                        ringerMuted -> Icons.Rounded.Vibration
                        else -> Icons.AutoMirrored.Rounded.VolumeUp
                    },
                    contentDescription = stringResource(
                        if (soundFeedback) R.string.level_sound_off else R.string.level_sound_on
                    )
                )
            }

            FilledTonalButton(
                onClick = {
                    sensorManager.calibrateZero()
                    sensorManager.state.value.let { store.levelTare = it.tarePitchDeg to it.tareRollDeg }
                    haptics.click()
                }
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(8.dp))
                Text(stringResource(R.string.level_calibrate))
            }

            if (state.hasTare) {
                OutlinedButton(
                    onClick = {
                        sensorManager.resetCalibration()
                        store.levelTare = 0f to 0f
                        haptics.click()
                    }
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text(stringResource(R.string.level_reset))
                }
            }
        }
    }
}

@Composable
private fun FlatBubbleLevelCanvas(
    pitchDeg: Float,
    rollDeg: Float,
    isZeroed: Boolean,
    contentColor: Color
) {
    Canvas(modifier = Modifier.size(280.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outerRadius = size.minDimension / 2f - 12f
        val innerRadius = outerRadius * 0.24f

        // Outer ring
        drawCircle(
            color = contentColor.copy(alpha = 0.22f),
            radius = outerRadius,
            center = center,
            style = Stroke(width = 3f)
        )

        // Mid reference ring
        drawCircle(
            color = contentColor.copy(alpha = 0.12f),
            radius = outerRadius * 0.58f,
            center = center,
            style = Stroke(width = 2f)
        )

        // Hairline crosshairs
        drawLine(
            color = contentColor.copy(alpha = 0.18f),
            start = Offset(center.x - outerRadius, center.y),
            end = Offset(center.x + outerRadius, center.y),
            strokeWidth = 2f
        )
        drawLine(
            color = contentColor.copy(alpha = 0.18f),
            start = Offset(center.x, center.y - outerRadius),
            end = Offset(center.x, center.y + outerRadius),
            strokeWidth = 2f
        )

        // Bubble position mapped from tilt (-25°..25° fills radius)
        val maxTilt = 25f
        val offsetX = (rollDeg / maxTilt).coerceIn(-1f, 1f) * (outerRadius - innerRadius)
        val offsetY = (pitchDeg / maxTilt).coerceIn(-1f, 1f) * (outerRadius - innerRadius)
        val bubbleCenter = Offset(center.x + offsetX, center.y - offsetY)

        // Moving bubble disc
        drawCircle(
            color = if (isZeroed) Color.White else GlacierBlue.copy(alpha = 0.88f),
            radius = innerRadius,
            center = bubbleCenter
        )

        // Target center ring
        drawCircle(
            color = if (isZeroed) Color.White else FjordSlate.copy(alpha = 0.35f),
            radius = innerRadius + 6f,
            center = center,
            style = Stroke(width = 3f)
        )
    }
}

@Composable
private fun ClinometerCanvas(
    rollDeg: Float,
    isZeroed: Boolean,
    contentColor: Color
) {
    Canvas(modifier = Modifier.size(280.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension / 2f - 16f

        // Outer dial
        drawCircle(
            color = contentColor.copy(alpha = 0.22f),
            radius = radius,
            center = center,
            style = Stroke(width = 3f)
        )

        // Fixed 0° reference ticks
        drawLine(
            color = contentColor.copy(alpha = 0.4f),
            start = Offset(center.x - radius - 10f, center.y),
            end = Offset(center.x - radius + 12f, center.y),
            strokeWidth = 4f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = contentColor.copy(alpha = 0.4f),
            start = Offset(center.x + radius - 12f, center.y),
            end = Offset(center.x + radius + 10f, center.y),
            strokeWidth = 4f,
            cap = StrokeCap.Round
        )

        // Rotating horizon bar
        rotate(degrees = -rollDeg, pivot = center) {
            drawLine(
                color = if (isZeroed) Color.White else GlacierBlue,
                start = Offset(center.x - radius * 0.82f, center.y),
                end = Offset(center.x + radius * 0.82f, center.y),
                strokeWidth = 8f,
                cap = StrokeCap.Round
            )
        }
    }
}
