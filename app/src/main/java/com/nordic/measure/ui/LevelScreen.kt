package com.nordic.measure.ui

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
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilledTonalButton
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
import com.nordic.measure.sensor.LevelSensorManager
import com.nordic.measure.ui.theme.FjordSlate
import com.nordic.measure.ui.theme.GlacierBlue
import com.nordic.measure.ui.theme.NordicPine
import java.util.Locale
import kotlin.math.abs

@Composable
fun LevelScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sensorManager = remember { LevelSensorManager(context) }
    val state by sensorManager.state.collectAsStateWithLifecycle()

    DisposableEffect(sensorManager) {
        sensorManager.start()
        onDispose { sensorManager.stop() }
    }

    var wasZeroed by remember { mutableStateOf(false) }
    LaunchedEffect(state.isZeroed) {
        if (state.isZeroed && !wasZeroed) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
        wasZeroed = state.isZeroed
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
                    else if (state.isFlatMode) "Nivel de superficie (2D)"
                    else "Inclinómetro",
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
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FilledTonalButton(
                onClick = {
                    sensorManager.calibrateZero()
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
