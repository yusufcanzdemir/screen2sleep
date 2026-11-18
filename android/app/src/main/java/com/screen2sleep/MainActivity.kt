package com.screen2sleep

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.screen2sleep.ui.AppRoot
import com.screen2sleep.ui.theme.Screen2SleepTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Screen2SleepTheme {
                AppRoot()
            }
        }
    }
}
