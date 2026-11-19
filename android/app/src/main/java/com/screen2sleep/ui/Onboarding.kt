package com.screen2sleep.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.health.HealthConnectRow
import com.screen2sleep.live.EveningScheduler
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess
import com.screen2sleep.usage.usageAccessSettingsIntent
import kotlinx.coroutines.launch

@Composable
fun OnboardingFlow() {
    var step by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = step > 0) { step-- }
    AnimatedContent(step, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "onboarding") { s ->
        when (s) {
            0 -> WelcomeStep(onNext = { step = 1 })
            1 -> ConsentStep(onNext = { step = 2 })
            else -> PlanStep()
        }
    }
}

@Composable
private fun Step(
    index: Int,
    bottom: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(T.bg).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)) {
            Spacer(Modifier.heightIn(min = 40.dp))
            content()
        }
        Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            bottom()
            VSpace(16.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { i ->
                    Box(Modifier.size(if (i == index) 18.dp else 6.dp, 6.dp).clip(CircleShape).background(if (i == index) T.label else T.tertiary))
                }
            }
        }
    }
}

@Composable
private fun Feature(
    icon: ImageVector,
    tint: Color,
    title: String,
    body: String,
) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 10.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(16.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = T.label)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = T.secondary)
        }
    }
}

@Composable
private fun WelcomeStep(onNext: () -> Unit) {
    var adult by rememberSaveable { mutableStateOf(false) }
    Step(
        0,
        bottom = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { adult = !adult },
            ) {
                Checkbox(adult, { adult = it }, colors = CheckboxDefaults.colors(checkedColor = T.accent, uncheckedColor = T.secondary))
                Text("18 yaşından büyüğüm", style = MaterialTheme.typography.bodyMedium, color = T.label)
            }
            VSpace(8.dp)
            PrimaryButton("Devam", onNext, enabled = adult)
        },
    ) {
        AppMark(72.dp)
        VSpace(20.dp)
        Text("Screen2Sleep", style = MaterialTheme.typography.headlineLarge, color = T.label)
        Text("Yatış saatine sadık kal.", style = MaterialTheme.typography.titleLarge, color = T.secondary)
        VSpace(28.dp)
        Feature(Icons.Clock, T.accent, "Oturum tahmini", "Açık uygulamanın ne kadar daha süreceğini tahmin eder.")
        Feature(Icons.Bell, Color(0xFFFF9F0A), "Tek bir hatırlatma", "Yatışı geçecek gibiysen haber verir. Karar senin.")
        Feature(Icons.Chart, Color(0xFF30D158), "Gerçek sayılar", "Gecikme, uyku ve hangi uygulamanın seni tuttuğu.")
        Feature(Icons.Lock, Color(0xFF8E8E93), "Telefonda kalır", "Sunucu yok. Ekran içeriği ve mesajlar asla okunmaz.")
    }
}

@Composable
private fun ConsentStep(onNext: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var usage by remember { mutableStateOf(hasUsageAccess(context)) }
    var notifications by remember { mutableStateOf(notificationsAllowed(context)) }
    var showKvkk by remember { mutableStateOf(false) }
    val current by app.settings.settings.collectAsState(initial = UserSettings())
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

    Step(
        1,
        bottom = { PrimaryButton(if (usage) "Devam" else "Kullanım erişimi olmadan devam et", onNext) },
    ) {
        Text("İzinler", style = MaterialTheme.typography.headlineLarge, color = T.label)
        Text("Her biri ayrı; istediğin an geri alabilirsin.", style = MaterialTheme.typography.bodyLarge, color = T.secondary)
        VSpace(20.dp)
        Group {
            Rows(
                {
                    ToggleRow(
                        "Uygulama kullanımı",
                        usage,
                        { context.startActivity(usageAccessSettingsIntent()) },
                        subtitle = "Tahmin için gerekli",
                        icon = Icons.Phone,
                        iconTint = Color(0xFF5E5CE6),
                    )
                },
                {
                    ToggleRow(
                        "Bildirimler",
                        notifications,
                        { on ->
                            if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                notifications = on
                                scope.launch { app.settings.update { it.copy(notifications = on) } }
                            }
                        },
                        subtitle = "Gecede en fazla 2",
                        icon = Icons.Bell,
                        iconTint = Color(0xFFFF453A),
                    )
                },
                { HealthConnectRow(current.healthConnect) },
            )
        }
        SectionFooter("Yalnızca uygulama adı, saat ve süre kaydedilir.")
        PlainButton("KVKK aydınlatma metni", { showKvkk = true }, modifier = Modifier.padding(start = 4.dp))
    }
    if (showKvkk) {
        AlertDialog(
            onDismissRequest = { showKvkk = false },
            containerColor = T.cardRaised,
            title = { Text("Aydınlatma metni", color = T.label) },
            text = {
                Text(
                    "Uyku ve gece telefon kullanımı sağlık verisi sayılır. Screen2Sleep yalnızca uygulama adı, saat ve süre " +
                        "kaydeder; hepsi bu telefonda işlenir ve hiçbir sunucuya gönderilmez. Her izni ayrı ayrı geri " +
                        "alabilir, Ayarlar'dan tüm verini tek dokunuşla silebilirsin. Bu metin pilot öncesi son haline getirilecek.",
                    color = T.secondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton({ showKvkk = false }) { Text("Tamam", color = T.accent) } },
        )
    }
}

@Composable
private fun PlanStep() {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    val defaults = remember { UserSettings() }
    var bed by rememberSaveable { mutableIntStateOf(defaults.bedtimeMin) }
    var wake by rememberSaveable { mutableIntStateOf(defaults.wakeMin) }
    var fixed by rememberSaveable { mutableStateOf(defaults.fixedWeekdayWake) }
    val window = ((wake + 1440 - bed) % 1440 + 1440) % 1440

    Step(
        2,
        bottom = {
            PrimaryButton("Başla", {
                scope.launch {
                    app.settings.update { it.copy(onboarded = true, bedtimeMin = bed, wakeMin = wake, fixedWeekdayWake = fixed) }
                    if (hasUsageAccess(app)) UsageSyncWorker.schedule(app)
                    EveningScheduler.schedule(app, app.settings.current())
                }
            })
        },
    ) {
        Text("Uyku planın", style = MaterialTheme.typography.headlineLarge, color = T.label)
        Text("Sonra Ayarlar'dan değiştirebilirsin.", style = MaterialTheme.typography.bodyLarge, color = T.secondary)
        VSpace(20.dp)
        Group {
            Rows(
                { TimeRow("Yatış saati", bed, { bed = normalizeBedtime(it) }, icon = Icons.MoonFilled) },
                { TimeRow("Kalkış saati", wake, { wake = ((it % 1440) + 1440) % 1440 }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
                { ToggleRow("Hafta içi sabit kalkış", fixed, { fixed = it }) },
            )
        }
        SectionFooter("Uyku fırsatı ${duration(window.toDouble())}. Akşam modu ${clock(bed - defaults.eveningModeMin)}'te başlar.")
    }
}

fun notificationsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
