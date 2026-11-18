package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.screen2sleep.live.Notifications
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.home.HomeScreen
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.Palette

private enum class Overlay { NONE, DIARY, DIAGNOSTICS }

@Composable
fun AppRoot() {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val settings by app.settings.settings.collectAsState(initial = null)
    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
        val s = settings ?: return@Box
        if (!s.onboarded) OnboardingFlow() else Main(s)
    }
}

@Composable
private fun Main(settings: UserSettings) {
    var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.NONE) }
    BackHandler(enabled = overlay == Overlay.NONE && tab != Tab.HOME) { tab = Tab.HOME }
    when (overlay) {
        Overlay.DIARY -> DiaryScreen(settings, onClose = { overlay = Overlay.NONE })
        Overlay.DIAGNOSTICS -> {
            BackHandler { overlay = Overlay.NONE }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                val context = LocalContext.current
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Kapat", { overlay = Overlay.NONE })
                    SecondaryButton("Örnek uyarı göster", { Notifications.postSample(context) })
                }
                HomeScreen()
            }
        }
        Overlay.NONE ->
            when (tab) {
                Tab.HOME -> HomeTab(settings, { tab = it }, onDiary = { overlay = Overlay.DIARY })
                Tab.WEEK -> WeeklyTab(settings, { tab = it })
                Tab.SETTINGS ->
                    SettingsTab(
                        settings,
                        { tab = it },
                        onDiary = { overlay = Overlay.DIARY },
                        onDiagnostics = { overlay = Overlay.DIAGNOSTICS },
                    )
            }
    }
}
