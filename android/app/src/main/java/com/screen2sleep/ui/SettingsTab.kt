package com.screen2sleep.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.Palette
import com.screen2sleep.usage.hasUsageAccess
import com.screen2sleep.usage.usageAccessSettingsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingsTab(
    settings: UserSettings,
    onTab: (Tab) -> Unit,
    onDiary: () -> Unit,
    onDiagnostics: () -> Unit,
    onExport: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf(hasUsageAccess(context)) }
    var notifPermission by remember { mutableStateOf(notificationsAllowed(context)) }
    var confirmDelete by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        usage = hasUsageAccess(context)
        notifPermission = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val askNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notifPermission = granted
            scope.launch { app.settings.update { it.copy(notifications = granted) } }
        }
    fun update(change: (UserSettings) -> UserSettings) =
        scope.launch {
            app.settings.update(change)
            com.screen2sleep.live.EveningScheduler.schedule(app, app.settings.current())
        }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            ScreenTitle("Ayarlar")
            Card {
                TimeStepper("Yatış", settings.bedtimeMin, { m -> update { it.copy(bedtimeMin = m.coerceIn(BED_MIN, BED_MAX)) } })
                RowDivider()
                TimeStepper("Kalkış", settings.wakeMin, { m -> update { it.copy(wakeMin = ((m % 1440) + 1440) % 1440) } })
                RowDivider()
                ToggleRow("Hafta içi hep aynı saatte kalkarım", null, settings.fixedWeekdayWake, { on -> update { it.copy(fixedWeekdayWake = on) } })
            }
            Card {
                ToggleRow(
                    "Uygulama kullanımı",
                    if (usage) "Açık; sistem ayarlarından kapatabilirsin." else "Kapalı; tahmin için gerekli.",
                    usage,
                    { context.startActivity(usageAccessSettingsIntent()) },
                )
                RowDivider()
                ToggleRow(
                    "Yunus'un mesajları",
                    "Gecede en fazla 2, yatış saatinden sonra hiç.",
                    settings.notifications && notifPermission,
                    { on ->
                        if (on && !notifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            update { it.copy(notifications = on) }
                        }
                    },
                )
                RowDivider()
                com.screen2sleep.health.HealthConnectRow(settings.healthConnect)
            }
            Card {
                LinkRow("Sabah günlüğü", onDiary)
                RowDivider()
                LinkRow("Pilot verisini dışa aktar", onExport)
                RowDivider()
                LinkRow("Pilot tanılama", onDiagnostics)
                RowDivider()
                if (!confirmDelete) {
                    LinkRow("Tüm verilerimi sil", { confirmDelete = true }, color = Palette.Danger)
                } else {
                    Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Senden öğrendiğim her şey ve tüm ayarların bu telefondan silinir. Emin misin?",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Palette.Soft,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SecondaryButton("Vazgeç", { confirmDelete = false }, Modifier.weight(1f))
                            SecondaryButton(
                                "Sil",
                                { scope.launch { withContext(Dispatchers.IO) { app.sleep.deleteAll() } } },
                                Modifier.weight(1f),
                                color = Palette.Danger,
                            )
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mascot(Pose.HAPPY, 64.dp)
                Text(
                    "Uyku sorunların uzun süredir sürüyorsa bir uzmana danışmak iyi gelebilir. YEDAM: 115",
                    style = MaterialTheme.typography.bodySmall,
                    color = Palette.Soft,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text("Tüm hesaplamalar bu telefonda yapılır.", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
        }
        BottomNav(Tab.SETTINGS, onTab)
    }
}

@Composable
private fun LinkRow(
    text: String,
    onClick: () -> Unit,
    color: androidx.compose.ui.graphics.Color = Palette.Ink,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = Modifier.weight(1f))
        Text("›", style = MaterialTheme.typography.titleLarge, color = Palette.Muted)
    }
}
