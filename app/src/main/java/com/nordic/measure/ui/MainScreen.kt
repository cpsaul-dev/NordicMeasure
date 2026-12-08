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

    Box(modifier = Modifier.fillMaxSize()) {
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
