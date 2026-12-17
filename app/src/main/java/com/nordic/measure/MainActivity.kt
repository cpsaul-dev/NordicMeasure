package com.nordic.measure

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import com.nordic.measure.ui.AppTab
import com.nordic.measure.ui.MainScreen
import com.nordic.measure.ui.theme.NordicMeasureTheme

class MainActivity : ComponentActivity() {

    /** Tab asked for by a launcher shortcut; consumed by [MainScreen]. */
    private val requestedTab = mutableStateOf<AppTab?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) requestedTab.value = tabFrom(intent)
        setContent {
            NordicMeasureTheme {
                MainScreen(
                    requestedTab = requestedTab.value,
                    onRequestedTabHandled = { requestedTab.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        tabFrom(intent)?.let { requestedTab.value = it }
    }

    private fun tabFrom(intent: Intent?): AppTab? = when (intent?.getStringExtra(EXTRA_TAB)) {
        "level" -> AppTab.LEVEL
        "color" -> AppTab.COLOR
        "measure" -> AppTab.MEASURE
        else -> null
    }

    private companion object {
        const val EXTRA_TAB = "tab"
    }
}
