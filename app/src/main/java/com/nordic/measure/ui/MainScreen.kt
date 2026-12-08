package com.nordic.measure.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.nordic.measure.R
import com.nordic.measure.domain.MeasurementUnit

enum class AppTab {
    MEASURE,
    LEVEL
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        }

        // Material 3 Expressive HorizontalFloatingToolbar
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 16.dp),
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
        ) {
            ToolbarTabItem(
                selected = activeTab == AppTab.MEASURE,
                icon = Icons.Rounded.Straighten,
                label = stringResource(R.string.tab_measure),
                onClick = { activeTab = AppTab.MEASURE }
            )
            Spacer(Modifier.width(4.dp))
            ToolbarTabItem(
                selected = activeTab == AppTab.LEVEL,
                icon = Icons.Rounded.Balance,
                label = stringResource(R.string.tab_level),
                onClick = { activeTab = AppTab.LEVEL }
            )
        }
    }
}

@Composable
private fun ToolbarTabItem(
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimaryContainer,
        onClick = onClick
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}
