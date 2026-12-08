package com.nordic.measure

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.nordic.measure.ui.MainScreen
import com.nordic.measure.ui.theme.NordicMeasureTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NordicMeasureTheme {
                MainScreen()
            }
        }
    }
}
