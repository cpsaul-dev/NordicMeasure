package com.nordic.measure.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Colorize
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlin.math.abs
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate

enum class AppTab {
    MEASURE,
    LEVEL,
    COLOR
}

@Composable
fun MainScreen() {
    var activeTab by remember { mutableStateOf(AppTab.MEASURE) }
    var unit by remember { mutableStateOf(MeasurementUnit.CM) }

    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .edgeSwipeToSwitchTab { direction ->
                val tabs = AppTab.entries
                val next = activeTab.ordinal + direction
                if (next in tabs.indices) {
                    activeTab = tabs[next]
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
    ) {
        when (activeTab) {
            AppTab.MEASURE -> MeasureScreen(
                unit = unit,
                onUnitChange = { unit = it }
            )
            AppTab.LEVEL -> LevelScreen()
            AppTab.COLOR -> ColorScreen()
        }

        // Harmonious Nordic Floating Pill Switcher
        Surface(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            shape = CircleShape,
            color = FjordSlate.copy(alpha = 0.88f),
            border = BorderStroke(1.dp, BirchWhite.copy(alpha = 0.14f)),
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToolbarTabItem(
                    selected = activeTab == AppTab.MEASURE,
                    icon = Icons.Rounded.Straighten,
                    label = stringResource(R.string.tab_measure),
                    onClick = { activeTab = AppTab.MEASURE }
                )
                ToolbarTabItem(
                    selected = activeTab == AppTab.LEVEL,
                    icon = Icons.Rounded.Balance,
                    label = stringResource(R.string.tab_level),
                    onClick = { activeTab = AppTab.LEVEL }
                )
                ToolbarTabItem(
                    selected = activeTab == AppTab.COLOR,
                    icon = Icons.Rounded.Colorize,
                    label = stringResource(R.string.tab_color),
                    onClick = { activeTab = AppTab.COLOR }
                )
            }
        }
    }
}

@Composable
private fun ToolbarTabItem(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) BirchWhite else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val fg = if (selected) FjordSlate else BirchWhite.copy(alpha = 0.88f)
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(7.dp))
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

/**
 * Switches tabs with a horizontal swipe that starts near a screen edge: from the left edge to the
 * right goes to the previous tab, from the right edge to the left goes to the next one.
 *
 * The very edge belongs to Android's back gesture (gesture navigation consumes those touches before
 * the app sees them), so we don't exclude it: any swipe the app receives that starts within
 * [EDGE_ZONE_DP] of a side counts. Watched on the Initial pass so the screens below keep their own
 * taps; only a recognised swipe is consumed.
 */
private fun Modifier.edgeSwipeToSwitchTab(onSwitch: (direction: Int) -> Unit): Modifier =
    pointerInput(Unit) {
        val edgePx = EDGE_ZONE_DP.dp.toPx()
        val triggerPx = SWIPE_TRIGGER_DP.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val fromLeft = down.position.x <= edgePx
            val fromRight = down.position.x >= size.width - edgePx
            if (!fromLeft && !fromRight) return@awaitEachGesture

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y
                // Mostly-vertical movement is not a tab swipe.
                if (abs(dy) > triggerPx && abs(dy) > abs(dx)) break
                val inward = if (fromLeft) dx else -dx
                if (inward >= triggerPx && abs(dx) > abs(dy) * 1.5f) {
                    event.changes.forEach { it.consume() }
                    onSwitch(if (fromLeft) -1 else 1)
                    // Swallow the rest of this gesture so it doesn't also act on the new screen.
                    while (true) {
                        val rest = awaitPointerEvent(PointerEventPass.Initial)
                        rest.changes.forEach { it.consume() }
                        if (rest.changes.none { it.pressed }) break
                    }
                    break
                }
            }
        }
    }

private const val EDGE_ZONE_DP = 48
private const val SWIPE_TRIGGER_DP = 56
