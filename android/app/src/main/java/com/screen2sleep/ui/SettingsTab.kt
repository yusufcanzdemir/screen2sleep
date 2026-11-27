package com.screen2sleep.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.BuildConfig
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.health.HealthConnectRow
import com.screen2sleep.live.EveningScheduler
import com.screen2sleep.live.QuietMode
import com.screen2sleep.live.SleepModeShortcut
import com.screen2sleep.pilot.MyDataExport
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T
import com.screen2sleep.usage.hasUsageAccess
import com.screen2sleep.usage.usageAccessSettingsIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val EVENING_OPTIONS = listOf(30, 45, 60, 90)
private val RETENTION_OPTIONS = listOf(30, 90, 365)

@Composable
fun SettingsTab(
    settings: UserSettings,
    onDiary: () -> Unit,
    onDiagnostics: () -> Unit,
    onExport: () -> Unit,
    onApps: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf(hasUsageAccess(context)) }
    var notifPermission by remember { mutableStateOf(notificationsAllowed(context)) }
    var dndAccess by remember { mutableStateOf(QuietMode.hasAccess(context)) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pickEvening by remember { mutableStateOf(false) }
    var pickRetention by remember { mutableStateOf(false) }
    var pickLanguage by remember { mutableStateOf(false) }
    var alarmMissing by remember { mutableStateOf(false) }
    var myDataStatus by remember { mutableStateOf<String?>(null) }
    val savingMyData = stringResource(R.string.mydata_saving)
    val savedMyData = stringResource(R.string.mydata_saved)
    val failedMyData = stringResource(R.string.mydata_failed)
    val saveMyData =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            myDataStatus = savingMyData
            scope.launch {
                val ok =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openOutputStream(uri)!!.use { MyDataExport(app).write(it) }
                        }.isSuccess
                    }
                myDataStatus = if (ok) savedMyData else failedMyData
            }
        }
    val language = remember { AppLanguage.current(context) }
    var importStatus by remember { mutableStateOf<String?>(null) }
    LifecycleResumeEffect(Unit) {
        usage = hasUsageAccess(context)
        notifPermission = notificationsAllowed(context)
        dndAccess = QuietMode.hasAccess(context)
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

    val on = stringResource(R.string.on)
    val off = stringResource(R.string.off)
    val importing = stringResource(R.string.import_running)
    val imported = stringResource(R.string.import_done)

    LargeTitlePage(stringResource(R.string.tab_settings)) {
        SectionHeader(stringResource(R.string.plan_header))
        PlanSection(settings) { changed -> update { changed } }
        VSpace(12.dp)
        Group {
            ListRow(
                stringResource(R.string.alarm_set),
                subtitle =
                    if (settings.perDay) {
                        stringResource(R.string.alarm_set_next, clock(WakeAlarm.nextWake(settings)))
                    } else {
                        stringResource(R.string.alarm_set_daily, clock(settings.wakeMin))
                    },
                icon = Icons.Clock,
                iconTint = Color(0xFFFF9F0A),
                chevron = true,
                onClick = { if (!WakeAlarm.open(context, settings)) alarmMissing = true },
            )
        }
        if (alarmMissing) SectionFooter(stringResource(R.string.alarm_no_app))

        SectionHeader(stringResource(R.string.evening_header))
        Group {
            ListRow(
                stringResource(R.string.evening_start),
                value = stringResource(R.string.before_bed, settings.eveningModeMin),
                chevron = true,
                onClick = { pickEvening = true },
            )
        }

        SectionHeader(stringResource(R.string.reminders_header))
        Group {
            Rows(
                {
                    ToggleRow(
                        stringResource(R.string.notifications),
                        settings.notifications && notifPermission,
                        { turnOn ->
                            if (turnOn && !notifPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                update { it.copy(notifications = turnOn) }
                            }
                        },
                        icon = Icons.Bell,
                        iconTint = Color(0xFFFF453A),
                    )
                },
                {
                    ToggleRow(
                        stringResource(R.string.weekly_toggle),
                        settings.weeklySummary,
                        { v -> update { it.copy(weeklySummary = v) } },
                        subtitle = stringResource(R.string.weekly_toggle_sub),
                        icon = Icons.Calendar,
                        iconTint = Color(0xFFFF9F0A),
                        enabled = settings.notifications && notifPermission,
                    )
                },
                {
                    ListRow(
                        stringResource(R.string.excluded_apps),
                        value = if (settings.excludedApps.isEmpty()) null else settings.excludedApps.size.toString(),
                        icon = Icons.EyeOff,
                        iconTint = Color(0xFF8E8E93),
                        chevron = true,
                        onClick = onApps,
                    )
                },
            )
        }

        SectionHeader(stringResource(R.string.general_header))
        Group {
            val sleepMode: @Composable () -> Unit = {
                ListRow(
                    stringResource(R.string.sleep_mode_row),
                    subtitle = stringResource(R.string.sleep_mode_sub),
                    icon = Icons.Moon,
                    iconTint = Color(0xFF5E5CE6),
                    chevron = true,
                    onClick = { SleepModeShortcut.open(context) },
                )
            }
            val languageRow: @Composable () -> Unit = {
                ListRow(
                    stringResource(R.string.language),
                    value = stringResource(language.label),
                    icon = Icons.Globe,
                    iconTint = Color(0xFF0A84FF),
                    chevron = true,
                    onClick = { pickLanguage = true },
                )
            }
            // The language row needs Android 13+; older phones follow the phone's language.
            if (AppLanguage.supported) Rows(sleepMode, languageRow) else sleepMode()
        }

        SectionHeader(stringResource(R.string.permissions_header))
        Group {
            Rows(
                {
                    ListRow(
                        stringResource(R.string.usage_access),
                        value = if (usage) on else off,
                        icon = Icons.Phone,
                        iconTint = Color(0xFF5E5CE6),
                        chevron = true,
                        onClick = { context.startActivity(usageAccessSettingsIntent()) },
                    )
                },
                {
                    ListRow(
                        stringResource(R.string.dnd_access),
                        value = if (dndAccess) on else off,
                        icon = Icons.Dnd,
                        iconTint = Color(0xFF5E5CE6),
                        chevron = true,
                        onClick = { QuietMode.openAccessSettings(context) },
                    )
                },
                { HealthConnectRow(settings.healthConnect) },
            )
        }
        SectionFooter(stringResource(R.string.dnd_access_footer))

        SectionHeader(stringResource(R.string.data_header))
        Group {
            Rows(
                { ListRow(stringResource(R.string.morning_diary), icon = Icons.Moon, iconTint = Color(0xFF64D2FF), chevron = true, onClick = onDiary) },
                {
                    ListRow(
                        stringResource(R.string.import_history),
                        subtitle = importStatus ?: stringResource(R.string.import_history_sub),
                        icon = Icons.History,
                        iconTint = Color(0xFF5E5CE6),
                        onClick = {
                            importStatus = importing
                            scope.launch {
                                withContext(Dispatchers.IO) { runCatching { app.sleep.importHistory() } }
                                importStatus = imported
                            }
                        },
                    )
                },
                {
                    ListRow(
                        stringResource(R.string.mydata),
                        subtitle = myDataStatus ?: stringResource(R.string.mydata_sub),
                        icon = Icons.Export,
                        iconTint = Color(0xFF30D158),
                        chevron = true,
                        onClick = { saveMyData.launch("screen2sleep-${java.time.LocalDate.now()}.zip") },
                    )
                },
                {
                    ListRow(
                        stringResource(R.string.retention),
                        value = pluralStringResource(R.plurals.days, settings.retentionDays, settings.retentionDays),
                        icon = Icons.Trash,
                        iconTint = Color(0xFF8E8E93),
                        chevron = true,
                        onClick = { pickRetention = true },
                    )
                },
            )
        }

        // Tools for the pilot study team, kept apart from everyday settings.
        SectionHeader(stringResource(R.string.pilot_header))
        Group {
            Rows(
                { ListRow(stringResource(R.string.export_pilot), icon = Icons.Export, iconTint = Color(0xFF8E8E93), chevron = true, onClick = onExport) },
                { ListRow(stringResource(R.string.diagnostics), icon = Icons.Pulse, iconTint = Color(0xFF8E8E93), chevron = true, onClick = onDiagnostics) },
            )
        }
        SectionFooter(stringResource(R.string.pilot_footer))

        VSpace(20.dp)
        Group { ListRow(stringResource(R.string.delete_all), titleColor = T.danger, onClick = { confirmDelete = true }) }
        SectionFooter(stringResource(R.string.help_footer) + "\nScreen2Sleep ${BuildConfig.VERSION_NAME}")
    }

    if (pickEvening) {
        Picker(
            title = stringResource(R.string.evening_header),
            options = EVENING_OPTIONS,
            selected = settings.eveningModeMin,
            label = { stringResource(R.string.before_bed, it) },
            onDismiss = { pickEvening = false },
        ) { m -> update { it.copy(eveningModeMin = m) } }
    }
    if (pickRetention) {
        Picker(
            title = stringResource(R.string.retention),
            options = RETENTION_OPTIONS,
            selected = settings.retentionDays,
            label = { pluralStringResource(R.plurals.days, it, it) },
            footer = stringResource(R.string.retention_footer),
            onDismiss = { pickRetention = false },
        ) { d -> update { it.copy(retentionDays = d) } }
    }
    if (pickLanguage) {
        Picker(
            title = stringResource(R.string.language),
            options = AppLanguage.entries.map { it.ordinal },
            selected = language.ordinal,
            label = { stringResource(AppLanguage.entries[it].label) },
            onDismiss = { pickLanguage = false },
        ) { i -> AppLanguage.set(context, AppLanguage.entries[i]) }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = T.cardRaised,
            title = { Text(stringResource(R.string.delete_title), color = T.label) },
            text = { Text(stringResource(R.string.delete_body), color = T.secondary) },
            confirmButton = {
                TextButton({
                    confirmDelete = false
                    scope.launch { withContext(Dispatchers.IO) { app.sleep.deleteAll() } }
                }) { Text(stringResource(R.string.delete), color = T.danger) }
            },
            dismissButton = { TextButton({ confirmDelete = false }) { Text(stringResource(R.string.cancel), color = T.accent) } },
        )
    }
}

/** A short list of choices in a dialog, the current one checked. */
@Composable
private fun Picker(
    title: String,
    options: List<Int>,
    selected: Int,
    label: @Composable (Int) -> String,
    footer: String? = null,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = T.cardRaised,
        title = { Text(title, style = MaterialTheme.typography.titleMedium, color = T.label) },
        text = {
            androidx.compose.foundation.layout.Column {
                Group {
                    Rows(
                        *options.map { v ->
                            @Composable {
                                ListRow(label(v), onClick = {
                                    onDismiss()
                                    onPick(v)
                                }) { if (v == selected) Icon(Icons.Check, null, tint = T.accent) }
                            }
                        }.toTypedArray(),
                    )
                }
                footer?.let { SectionFooter(it) }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text(stringResource(R.string.close), color = T.accent) } },
    )
}

/** A bedtime picked on the clock: 12:00–23:59 is this evening, 00:00–11:59 the next morning (+1440). */
fun normalizeBedtime(m: Int): Int {
    val c = ((m % 1440) + 1440) % 1440
    return if (c < 12 * 60) c + 1440 else c
}
