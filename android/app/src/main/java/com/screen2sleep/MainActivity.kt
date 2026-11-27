package com.screen2sleep

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.screen2sleep.live.LaunchRequests
import com.screen2sleep.ui.AppRoot
import com.screen2sleep.ui.theme.Screen2SleepTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch screen stays until the first real screen is composed, so the person never sees a blank one.
        var ready = false
        installSplashScreen().setKeepOnScreenCondition { !ready }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent {
            Screen2SleepTheme {
                AppRoot(onReady = { ready = true })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(intent: Intent?) {
        when (intent?.getStringExtra(LaunchRequests.EXTRA_OPEN)) {
            LaunchRequests.OPEN_DIARY -> LaunchRequests.openDiary.value = true
            LaunchRequests.OPEN_RINGS -> LaunchRequests.openRings.value = true
            LaunchRequests.OPEN_STATS -> LaunchRequests.openStats.value = true
        }
    }
}
