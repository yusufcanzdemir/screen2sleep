package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import com.screen2sleep.live.Notifications
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.runtime.rememberCoroutineScope
import com.screen2sleep.BuildConfig
import com.screen2sleep.health.HealthSleep
import kotlinx.coroutines.launch
import androidx.compose.runtime.LaunchedEffect
import com.screen2sleep.live.LaunchRequests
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

private enum class Overlay { NONE, DIARY, DIAGNOSTICS, EXPORT }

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
    val openDiary by LaunchRequests.openDiary.collectAsState()
    LaunchedEffect(openDiary) {
        if (openDiary) {
            overlay = Overlay.DIARY
            LaunchRequests.openDiary.value = false
        }
    }
    when (overlay) {
        Overlay.DIARY -> DiaryScreen(settings, onClose = { overlay = Overlay.NONE })
        Overlay.EXPORT -> com.screen2sleep.pilot.PilotExportScreen(onClose = { overlay = Overlay.NONE })
        Overlay.DIAGNOSTICS -> {
            BackHandler { overlay = Overlay.NONE }
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                val context = LocalContext.current
                val app = context.applicationContext as Screen2SleepApp
                val scope = rememberCoroutineScope()
                val writeSleep =
                    rememberLauncherForActivityResult(HealthSleep.permissionContract()) { granted ->
                        if (granted.containsAll(app.health.writePermissions)) {
                            scope.launch {
                                runCatching { app.health.writeSampleNight(app.sleep.today() - 1) }
                                app.settings.update { it.copy(healthConnect = granted.containsAll(app.health.readPermissions)) }
                            }
                        }
                    }
                Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("Kapat", { overlay = Overlay.NONE })
                    SecondaryButton("Örnek uyarı", { Notifications.postSample(context) })
                    if (BuildConfig.DEBUG) {
                        SecondaryButton("Örnek saat uykusu", {
                            writeSleep.launch(app.health.readPermissions + app.health.writePermissions)
                        })
                    }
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
                        onExport = { overlay = Overlay.EXPORT },
                    )
            }
    }
}
