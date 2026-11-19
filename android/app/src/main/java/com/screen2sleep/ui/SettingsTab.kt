package com.screen2sleep.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.BuildConfig
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.health.HealthConnectRow
import com.screen2sleep.live.EveningScheduler
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T
import com.screen2sleep.usage.hasUsageAccess
import com.screen2sleep.usage.usageAccessSettingsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val EVENING_OPTIONS = listOf(30, 45, 60, 90)

@Composable
fun SettingsTab(
    settings: UserSettings,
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
    var pickEvening by remember { mutableStateOf(false) }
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
            EveningScheduler.schedule(app, app.settings.current())
        }

    LargeTitlePage("Ayarlar") {
        SectionHeader("Uyku planı")
        Group {
            Rows(
                { TimeRow("Yatış saati", settings.bedtimeMin, { m -> update { it.copy(bedtimeMin = normalizeBedtime(m)) } }, icon = Icons.MoonFilled) },
                { TimeRow("Kalkış saati", settings.wakeMin, { m -> update { it.copy(wakeMin = ((m % 1440) + 1440) % 1440) } }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
                { ToggleRow("Hafta içi sabit kalkış", settings.fixedWeekdayWake, { on -> update { it.copy(fixedWeekdayWake = on) } }) },
                { ListRow("Akşam modu", value = "${settings.eveningModeMin} dk önce", chevron = true, onClick = { pickEvening = true }) },
            )
        }
        SectionFooter("Akşam modu ${clock(settings.eveningStartMin)}'te başlar, yatış saatinde biter.")

        SectionHeader("İzinler")
        Group {
            Rows(
                {
                    ListRow(
                        "Uygulama kullanımı",
                        value = if (usage) "Açık" else "Kapalı",
                        icon = Icons.Phone,
                        iconTint = Color(0xFF5E5CE6),
                        chevron = true,
                        onClick = { context.startActivity(usageAccessSettingsIntent()) },
                    )
                },
                {
                    ToggleRow(
                        "Bildirimler",
                        settings.notifications && notifPermission,
                        { on ->
                            if (on && !notifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                update { it.copy(notifications = on) }
                            }
                        },
                        icon = Icons.Bell,
                        iconTint = Color(0xFFFF453A),
                    )
                },
                { HealthConnectRow(settings.healthConnect) },
            )
        }
        SectionFooter("Gecede en fazla 2 hatırlatma, yatış saatinden sonra hiç.")

        SectionHeader("Veri")
        Group {
            Rows(
                { ListRow("Sabah günlüğü", icon = Icons.Moon, iconTint = Color(0xFF64D2FF), chevron = true, onClick = onDiary) },
                { ListRow("Pilot verisini dışa aktar", icon = Icons.Export, iconTint = Color(0xFF30D158), chevron = true, onClick = onExport) },
                { ListRow("Tanılama", icon = Icons.Pulse, iconTint = Color(0xFF8E8E93), chevron = true, onClick = onDiagnostics) },
            )
        }
        SectionFooter("Tüm hesaplamalar bu telefonda yapılır; uygulamanın internet izni yoktur.")

        VSpace(20.dp)
        Group { ListRow("Tüm verilerimi sil", titleColor = T.danger, onClick = { confirmDelete = true }) }
        SectionFooter(
            "Uyku sorunların uzun süredir sürüyorsa bir uzmana danışmak iyi gelebilir. YEDAM: 115\n" +
                "Screen2Sleep ${BuildConfig.VERSION_NAME}",
        )
    }

    if (pickEvening) {
        AlertDialog(
            onDismissRequest = { pickEvening = false },
            containerColor = T.cardRaised,
            title = { Text("Akşam modu", style = MaterialTheme.typography.titleMedium, color = T.label) },
            text = {
                Group {
                    Rows(
                        *EVENING_OPTIONS.map { m ->
                            @Composable {
                                ListRow("Yatıştan $m dk önce", onClick = {
                                    pickEvening = false
                                    update { it.copy(eveningModeMin = m) }
                                }) { if (m == settings.eveningModeMin) androidx.compose.material3.Icon(Icons.Check, null, tint = T.accent) }
                            }
                        }.toTypedArray(),
                    )
                }
            },
            confirmButton = { TextButton({ pickEvening = false }) { Text("Kapat", color = T.accent) } },
        )
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = T.cardRaised,
            title = { Text("Tüm veriler silinsin mi?", color = T.label) },
            text = { Text("Kullanım kayıtların, günlüklerin, öğrenilen kişisel ayarlar ve tüm tercihlerin bu telefondan kalıcı olarak silinir.", color = T.secondary) },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    scope.launch { withContext(Dispatchers.IO) { app.sleep.deleteAll() } }
                }) { Text("Sil", color = T.danger) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Vazgeç", color = T.accent) } },
        )
    }
}

/** A bedtime picked on the clock: 12:00–23:59 is this evening, 00:00–11:59 the next morning (+1440). */
fun normalizeBedtime(m: Int): Int {
    val c = ((m % 1440) + 1440) % 1440
    return if (c < 12 * 60) c + 1440 else c
}
