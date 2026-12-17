package com.nordic.measure.screenshots

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.nordic.measure.domain.RalClassic
import com.nordic.measure.domain.SurfaceColor
import com.nordic.measure.ui.ArUnavailableFallback
import com.nordic.measure.ui.ColorReadoutCard
import com.nordic.measure.ui.CameraPermissionPrompt
import com.nordic.measure.ui.theme.NordicMeasureTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Screenshot tests for screens that don't need the camera. Record new references with
 * `./gradlew recordRoborazziDebug`; CI checks them with `verifyRoborazziDebug`.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "es-w411dp-h891dp-xxhdpi")
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    private fun snap(name: String, content: @Composable () -> Unit) {
        // Manual clock: a focused text field's blinking cursor would otherwise never let Compose idle.
        compose.mainClock.autoAdvance = false
        compose.setContent { NordicMeasureTheme { Box(Modifier.fillMaxSize()) { content() } } }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onRoot().captureRoboImage("src/test/screenshots/$name.png")
    }

    @Test
    fun cameraPermission() = snap("camera_permission") {
        CameraPermissionPrompt(onRequestPermission = {}, onOpenSettings = {})
    }

    @Test
    @Config(qualifiers = "en-w411dp-h891dp-xxhdpi")
    fun cameraPermissionEnglish() = snap("camera_permission_en") {
        CameraPermissionPrompt(onRequestPermission = {}, onOpenSettings = {})
    }

    @Test
    fun arUnavailable() = snap("ar_unavailable") {
        ArUnavailableFallback(message = "ARCore no está instalado")
    }

    private fun colorCard(name: String) = snap(name) {
        val color = SurfaceColor(120, 106, 94)
        androidx.compose.foundation.layout.Box(
            Modifier.fillMaxSize().padding(16.dp),
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter
        ) {
            ColorReadoutCard(
                color = color,
                colorName = "Gris",
                ral = RalClassic.nearest(color).first,
                frozen = false,
                canFreeze = true,
                onCopyColor = {}, onCopyText = {}, onToggleFreeze = {}, onSave = {}, onShare = {}
            )
        }
    }

    @Test
    fun colorCardWide() = colorCard("color_card_411dp")

    @Test
    @Config(qualifiers = "es-w320dp-h640dp-xhdpi")
    fun colorCardNarrow() = colorCard("color_card_320dp")

    @Test
    @Config(qualifiers = "en-w360dp-h800dp-xxhdpi")
    fun colorCardEnglish() = colorCard("color_card_360dp_en")
}
