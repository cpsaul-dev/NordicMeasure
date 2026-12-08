@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.nordic.measure.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val NordicLightColorScheme = expressiveLightColorScheme().copy(
    primary = NordicPine,
    onPrimary = Color.White,
    primaryContainer = NordicPineLight,
    onPrimaryContainer = NordicPineOnContainer,
    secondary = GlacierBlue,
    onSecondary = Color.White,
    secondaryContainer = GlacierBlueContainer,
    onSecondaryContainer = GlacierBlueOnContainer,
    tertiary = BirchAmber,
    onTertiary = Color.White,
    tertiaryContainer = BirchAmberContainer,
    background = BirchWhite,
    onBackground = FjordSlate,
    surface = BirchWhite,
    onSurface = FjordSlate,
    surfaceVariant = StoneSurface,
    surfaceContainer = StoneSurface,
    surfaceContainerHigh = StoneSurfaceHigh,
    outline = NordicOutline,
    error = NordicError
)

private val NordicDarkColorScheme = darkColorScheme(
    primary = NordicPineLight,
    onPrimary = NordicPineOnContainer,
    primaryContainer = NordicPine,
    onPrimaryContainer = NordicPineLight,
    secondary = GlacierBlueContainer,
    onSecondary = GlacierBlueOnContainer,
    secondaryContainer = GlacierBlue,
    onSecondaryContainer = Color.White,
    tertiary = BirchAmberContainer,
    background = FjordSlate,
    onBackground = BirchWhite,
    surface = FjordSlate,
    onSurface = BirchWhite,
    surfaceVariant = FjordSlateSurface,
    surfaceContainer = FjordSlateSurface,
    surfaceContainerHigh = FjordSlateHigh,
    outline = NordicOutlineDark,
    error = NordicError
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun NordicMeasureTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> NordicDarkColorScheme
        else -> NordicLightColorScheme
    }

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        typography = NordicTypography,
        motionScheme = MotionScheme.expressive(),
        content = content
    )
}
