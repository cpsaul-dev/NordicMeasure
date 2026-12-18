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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import kotlin.math.abs
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.data.CrashReporting
import com.nordic.measure.data.MattStore
import com.nordic.measure.domain.SupportPrompt
import androidx.compose.ui.platform.LocalContext
import com.nordic.measure.domain.MeasurementUnit
import com.nordic.measure.ui.theme.BirchWhite
import com.nordic.measure.ui.theme.FjordSlate

enum class AppTab {
    MEASURE,
    LEVEL,
    COLOR
}

private const val SUPPORT_CARD_DELAY_MS = 6_000L

@Composable
fun MainScreen(
    requestedTab: AppTab? = null,
    onRequestedTabHandled: () -> Unit = {}
) {
    var activeTab by remember { mutableStateOf(requestedTab ?: AppTab.MEASURE) }
    LaunchedEffect(requestedTab) {
        if (requestedTab != null) {
            activeTab = requestedTab
            onRequestedTabHandled()
        }
    }
    val context = LocalContext.current
    val store = remember(context) { MattStore(context) }
    var unit by remember { mutableStateOf(store.unit) }
    var showSupport by rememberSaveable {
        // Decided once per real launch (rememberSaveable survives Activity recreation). Showing is
        // delayed a few seconds below so the card never pops up the moment the app opens.
        mutableStateOf(SupportPrompt.shouldShow(store.measurementDone, store.supportSeen))
    }
    var supportVisible by remember { mutableStateOf(false) }
    LaunchedEffect(showSupport) {
        if (showSupport) {
            delay(SUPPORT_CARD_DELAY_MS)
            supportVisible = true
        }
    }

    // Crash reports are opt-in: ask once (only in builds that carry a Sentry DSN).
    var crashEnabled by remember { mutableStateOf(store.crashReportsEnabled) }
    var showCrashConsent by remember {
        mutableStateOf(!store.crashConsentAnswered && CrashReporting.isAvailable(context))
    }
    LaunchedEffect(crashEnabled) { CrashReporting.apply(context, crashEnabled) }
    if (showCrashConsent) {
        CrashConsentDialog { allowed ->
            store.crashConsentAnswered = true
            store.crashReportsEnabled = allowed
            crashEnabled = allowed
            showCrashConsent = false
        }
    }

    val haptics = LocalHapticFeedback.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .swipeToSwitchTab { direction ->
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
                onUnitChange = {
                    unit = it
                    store.unit = it
                },
                crashReportsEnabled = crashEnabled.takeIf { CrashReporting.isAvailable(context) },
                onCrashReportsChange = {
                    crashEnabled = it
                    store.crashReportsEnabled = it
                    store.crashConsentAnswered = true
                }
            )
            AppTab.LEVEL -> LevelScreen()
            AppTab.COLOR -> ColorScreen()
        }

        if (showSupport && supportVisible) {
            SupportCard(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 88.dp),
                onSupport = {
                    store.supportSeen = true
                    showSupport = false
                    openSupportLink(context)
                },
                onDismiss = {
                    store.supportSeen = true
                    showSupport = false
                }
            )
        }

        // Harmonious Nordic Floating Pill Switcher
        // Privacy "i" button sits to its right. On narrow screens only the selected tab keeps its
        // label so both fit side by side.
        var showPrivacy by remember { mutableStateOf(false) }
        val wide = LocalConfiguration.current.screenWidthDp >= 400
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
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
                        showLabel = wide || activeTab == AppTab.MEASURE,
                        icon = Icons.Rounded.Straighten,
                        label = stringResource(R.string.tab_measure),
                        onClick = { activeTab = AppTab.MEASURE }
                    )
                    ToolbarTabItem(
                        selected = activeTab == AppTab.LEVEL,
                        showLabel = wide || activeTab == AppTab.LEVEL,
                        icon = Icons.Rounded.Balance,
                        label = stringResource(R.string.tab_level),
                        onClick = { activeTab = AppTab.LEVEL }
                    )
                    ToolbarTabItem(
                        selected = activeTab == AppTab.COLOR,
                        showLabel = wide || activeTab == AppTab.COLOR,
                        icon = Icons.Rounded.Colorize,
                        label = stringResource(R.string.tab_color),
                        onClick = { activeTab = AppTab.COLOR }
                    )
                }
            }
            PrivacyInfoButton(onClick = { showPrivacy = true })
        }

        if (showPrivacy) {
            PrivacyInfoDialog(
                onDismiss = { showPrivacy = false },
                onOpenPolicy = {
                    showPrivacy = false
                    openPrivacyPolicy(context)
                }
            )
        }
    }
}

@Composable
private fun ToolbarTabItem(
    selected: Boolean,
    showLabel: Boolean,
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
        if (showLabel) {
            Spacer(Modifier.width(7.dp))
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

/**
 * Switches tabs with a horizontal swipe anywhere on screen: finger moving left goes to the next tab,
 * moving right goes to the previous one.
 *
 * Fires after [SWIPE_TRIGGER_DP] of mostly-horizontal travel, or earlier on a quick flick
 * ([FLING_MIN_DP] of travel at [FLING_VELOCITY_DP_S] or more). The old version only accepted swipes
 * starting within 48 dp of an edge, and Android's back gesture eats the outer ~20-30 dp of that, so
 * the usable strip was tiny. Swipes that start on the very edge still go to the system back gesture.
 *
 * Watched on the Main pass, after the screen's own controls: if a child consumed the movement (e.g.
 * the saved-colours row scrolling), the swipe is ignored so the two don't fight.
 */
private fun Modifier.swipeToSwitchTab(onSwitch: (direction: Int) -> Unit): Modifier =
    pointerInput(Unit) {
        val triggerPx = SWIPE_TRIGGER_DP.dp.toPx()
        val flingMinPx = FLING_MIN_DP.dp.toPx()
        val flingVelocityPx = FLING_VELOCITY_DP_S.dp.toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val tracker = VelocityTracker()
            tracker.addPosition(down.uptimeMillis, down.position)

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                // A child (scrolling row, etc.) already used this movement: not ours.
                if (change.isConsumed) break
                tracker.addPosition(change.uptimeMillis, change.position)
                val dx = change.position.x - down.position.x
                val dy = change.position.y - down.position.y
                // Mostly-vertical movement is not a tab swipe.
                if (abs(dy) > triggerPx && abs(dy) > abs(dx)) break
                val horizontal = abs(dx) > abs(dy) * 1.2f
                val vx = tracker.calculateVelocity().x
                val farEnough = abs(dx) >= triggerPx
                val flicked = abs(dx) >= flingMinPx && abs(vx) >= flingVelocityPx && vx * dx > 0
                if (horizontal && (farEnough || flicked)) {
                    event.changes.forEach { it.consume() }
                    onSwitch(if (dx < 0) 1 else -1)
                    // Swallow the rest of this gesture so it doesn't also act on the new screen.
                    while (true) {
                        val rest = awaitPointerEvent()
                        rest.changes.forEach { it.consume() }
                        if (rest.changes.none { it.pressed }) break
                    }
                    break
                }
            }
        }
    }

private const val SWIPE_TRIGGER_DP = 40
private const val FLING_MIN_DP = 16
private const val FLING_VELOCITY_DP_S = 400
