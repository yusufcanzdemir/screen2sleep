package com.screen2sleep.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.Palette
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess
import com.screen2sleep.usage.usageAccessSettingsIntent
import kotlinx.coroutines.launch

@Composable
fun OnboardingFlow() {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    when (step) {
        0 -> WelcomeStep(onNext = { step = 1 })
        1 -> ConsentStep(onNext = { step = 2 })
        else -> BedtimeStep()
    }
}

@Composable
private fun StepColumn(content: @Composable () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
    ) { content() }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    var adult by rememberSaveable { mutableStateOf(false) }
    StepColumn {
        VSpace(16.dp)
        Mascot(Pose.WAVE, 240.dp)
        Text("Merhaba, ben Yunus", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(
            "Akşamları telefonda vakit geçirirken yatış saatini kaçıracak gibiysen sana haber veririm. " +
                "Kararı her zaman sen verirsin.",
            style = MaterialTheme.typography.bodyLarge,
            color = Palette.Soft,
            textAlign = TextAlign.Center,
        )
        Text(
            "Her şey telefonunda kalır. Ekranındakileri, mesajlarını ve konumunu asla görmem.",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Muted,
            textAlign = TextAlign.Center,
        )
        VSpace(8.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable(role = Role.Checkbox) { adult = !adult },
        ) {
            Checkbox(
                checked = adult,
                onCheckedChange = { adult = it },
                colors = CheckboxDefaults.colors(checkedColor = Palette.Ink),
            )
            Text("18 yaşından büyüğüm", style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton("Başlayalım", onNext, enabled = adult)
    }
}

@Composable
private fun ConsentStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf(hasUsageAccess(context)) }
    var notifications by remember { mutableStateOf(notificationsAllowed(context)) }
    var showKvkk by rememberSaveable { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        usage = hasUsageAccess(context)
        notifications = notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val askNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            notifications = granted
            scope.launch { app.settings.update { it.copy(notifications = granted) } }
        }

    StepColumn {
        Mascot(Pose.THINKING, 170.dp)
        Text("Neye bakmama izin verirsin?", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text("Her birini sonradan geri alabilirsin.", style = MaterialTheme.typography.bodyMedium, color = Palette.Muted)
        Card {
            ToggleRow(
                "Uygulama kullanımı",
                "Hangi uygulama, ne kadar süre. Tahmin için gerekli; sistem ayarlarında açılır.",
                usage,
                { context.startActivity(usageAccessSettingsIntent()) },
            )
            RowDivider()
            ToggleRow(
                "Bildirimler",
                "Gecede en fazla 2, yatış saatinden sonra hiç.",
                notifications,
                { on ->
                    if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        notifications = on
                        scope.launch { app.settings.update { it.copy(notifications = on) } }
                    }
                },
            )
            RowDivider()
            val current by app.settings.settings.collectAsState(initial = UserSettings())
            com.screen2sleep.health.HealthConnectRow(current.healthConnect)
        }
        Text(
            if (showKvkk) "Gizle" else "KVKK aydınlatma metni",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Soft,
            modifier = Modifier.clickable { showKvkk = !showKvkk }.padding(8.dp),
        )
        if (showKvkk) {
            Text(
                "Uyku ve gece telefon kullanımı sağlık verisi sayılır. Screen2Sleep yalnızca uygulama adı, saat ve süre " +
                    "kaydeder; hepsi bu telefonda işlenir ve hiçbir sunucuya gönderilmez. Her izni ayrı ayrı geri " +
                    "alabilir, Ayarlar'dan tüm verini tek dokunuşla silebilirsin. Bu metin pilot öncesi ekip " +
                    "tarafından son haline getirilecek.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Soft,
            )
        }
        VSpace(8.dp)
        PrimaryButton(if (usage) "Devam" else "Sadece sabah günlüğüyle devam et", onNext)
    }
}

@Composable
private fun BedtimeStep() {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    val defaults = remember { UserSettings() }
    var bed by rememberSaveable { mutableIntStateOf(defaults.bedtimeMin) }
    var wake by rememberSaveable { mutableIntStateOf(defaults.wakeMin) }
    var fixed by rememberSaveable { mutableStateOf(defaults.fixedWeekdayWake) }
    StepColumn {
        Mascot(Pose.CLOCK, 170.dp)
        Text("Ne zaman yatıp kalkıyorsun?", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Card {
            TimeStepper("Yatış", bed, { bed = it.coerceIn(BED_MIN, BED_MAX) })
            RowDivider()
            TimeStepper("Kalkış", wake, { wake = ((it % 1440) + 1440) % 1440 })
            RowDivider()
            ToggleRow("Hafta içi hep aynı saatte kalkarım", null, fixed, { fixed = it })
        }
        Text(
            "${clock(bed - defaults.eveningModeMin)}'te akşam moduna geçerim.",
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Muted,
        )
        VSpace(8.dp)
        PrimaryButton("Kaydet", {
            scope.launch {
                app.settings.update {
                    it.copy(onboarded = true, bedtimeMin = bed, wakeMin = wake, fixedWeekdayWake = fixed)
                }
                if (hasUsageAccess(app)) UsageSyncWorker.schedule(app)
                com.screen2sleep.live.EveningScheduler.schedule(app, app.settings.current())
            }
        })
    }
}

/** Bedtime range: 20:00 in the evening to 03:00 the next morning (minutes after the evening's 00:00). */
const val BED_MIN = 20 * 60
const val BED_MAX = 27 * 60

fun notificationsAllowed(context: android.content.Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
