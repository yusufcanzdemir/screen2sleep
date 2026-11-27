package com.screen2sleep.ui

import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.screen2sleep.BuildConfig
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.health.HealthSleep
import com.screen2sleep.home.HomeScreen
import com.screen2sleep.live.LaunchRequests
import com.screen2sleep.live.Notifications
import com.screen2sleep.pilot.PilotExportScreen
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import com.screen2sleep.pilot.DemoData
import com.screen2sleep.widget.RingsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Overlay { NONE, DIARY, DIAGNOSTICS, EXPORT, RINGS, APPS }

/** [onReady] runs once the settings are in and the first real screen is composed; the launch screen waits for it. */
@Composable
fun AppRoot(onReady: () -> Unit = {}) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val settings by app.settings.settings.collectAsState(initial = null)
    Box(Modifier.fillMaxSize().background(T.bg)) {
        val s = settings ?: return@Box
        LaunchedEffect(Unit) { onReady() }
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
    val openRings by LaunchRequests.openRings.collectAsState()
    LaunchedEffect(openRings) {
        if (openRings) {
            overlay = Overlay.RINGS
            LaunchRequests.openRings.value = false
        }
    }
    val openStats by LaunchRequests.openStats.collectAsState()
    LaunchedEffect(openStats) {
        if (openStats) {
            overlay = Overlay.NONE
            tab = Tab.STATS
            LaunchRequests.openStats.value = false
        }
    }
    val close = { overlay = Overlay.NONE }

    AnimatedContent(
        overlay,
        transitionSpec = {
            if (targetState != Overlay.NONE) {
                slideInVertically { it / 3 } + fadeIn() togetherWith fadeOut()
            } else {
                fadeIn() togetherWith slideOutVertically { it / 3 } + fadeOut()
            }
        },
        label = "overlay",
    ) { o ->
        when (o) {
            Overlay.DIARY -> DiaryScreen(settings, onClose = close)
            Overlay.EXPORT -> PilotExportScreen(onClose = close)
            Overlay.RINGS -> RingsScreen(settings, onClose = close)
            Overlay.APPS -> AppsScreen(settings, onClose = close)
            Overlay.DIAGNOSTICS -> Diagnostics(close)
            Overlay.NONE ->
                Column(Modifier.fillMaxSize().background(T.bg)) {
                    Box(Modifier.weight(1f)) {
                        AnimatedContent(tab, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "tab") { t ->
                            when (t) {
                                Tab.HOME -> HomeTab(settings, onDiary = { overlay = Overlay.DIARY }, onStats = { tab = Tab.STATS }, onRings = { overlay = Overlay.RINGS })
                                Tab.STATS -> StatsTab(settings)
                                Tab.SETTINGS ->
                                    SettingsTab(
                                        settings,
                                        onDiary = { overlay = Overlay.DIARY },
                                        onDiagnostics = { overlay = Overlay.DIAGNOSTICS },
                                        onExport = { overlay = Overlay.EXPORT },
                                        onApps = { overlay = Overlay.APPS },
                                    )
                            }
                        }
                    }
                    TabBar(tab) { tab = it }
                }
        }
    }
}

@Composable
private fun Diagnostics(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var demoStatus by remember { mutableStateOf<String?>(null) }
    val writeSleep =
        rememberLauncherForActivityResult(HealthSleep.permissionContract()) { granted ->
            if (granted.containsAll(app.health.writePermissions)) {
                scope.launch {
                    runCatching { app.health.writeSampleNights(app.sleep.today() - 1) }
                    app.settings.update { it.copy(healthConnect = granted.containsAll(app.health.readPermissions)) }
                }
            }
        }
    // HomeScreen is a LazyColumn, so this page does not scroll itself.
    Column(Modifier.fillMaxSize().background(T.bg).statusBarsPadding()) {
        PlainButton(stringResource(R.string.close), onClose, modifier = Modifier.padding(start = 4.dp))
        Group(Modifier.padding(horizontal = 16.dp)) {
            Rows(
                { ListRow(stringResource(R.string.diag_sample_nudge), titleColor = T.accent, onClick = { Notifications.postSample(context) }) },
                {
                    if (BuildConfig.DEBUG) {
                        ListRow(stringResource(R.string.diag_sample_watch), titleColor = T.accent, onClick = {
                            writeSleep.launch(app.health.readPermissions + app.health.writePermissions)
                        })
                    }
                },
                {
                    if (BuildConfig.DEBUG) {
                        val filling = stringResource(R.string.diag_demo_running)
                        val ready = stringResource(R.string.diag_demo_done)
                        ListRow(stringResource(R.string.diag_demo), subtitle = demoStatus, titleColor = T.accent, onClick = {
                            demoStatus = filling
                            scope.launch {
                                withContext(Dispatchers.IO) { DemoData.fill(app) }
                                RingsWidget.refresh(context)
                                demoStatus = ready
                            }
                        })
                    }
                },
            )
        }
        VSpace(12.dp)
        Box(Modifier.weight(1f)) { HomeScreen() }
    }
}
