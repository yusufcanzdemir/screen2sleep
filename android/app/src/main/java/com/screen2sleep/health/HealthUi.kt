package com.screen2sleep.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.ui.Mascot
import com.screen2sleep.ui.Pose
import com.screen2sleep.ui.PrimaryButton
import com.screen2sleep.ui.ToggleRow
import com.screen2sleep.ui.theme.Palette
import com.screen2sleep.ui.theme.Screen2SleepTheme
import kotlinx.coroutines.launch

/**
 * "Uyku kaydı" switch: asks Health Connect for READ_SLEEP only. On is shown only when both our setting and
 * Health Connect's grant are true; turning it off stops reading (the grant itself is revoked in Health Connect).
 */
@Composable
fun HealthConnectRow(settingOn: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        tick++
        onPauseOrDispose { }
    }
    val status = remember(tick) { app.health.status() }
    val granted by produceState(false, tick, settingOn) { value = runCatching { app.health.granted() }.getOrDefault(false) }
    var showHelp by remember { mutableStateOf(false) }
    val ask =
        rememberLauncherForActivityResult(HealthSleep.permissionContract()) { result ->
            val ok = result.containsAll(app.health.readPermissions)
            scope.launch { app.settings.update { it.copy(healthConnect = ok) } }
            tick++
        }
    val subtitle =
        when (status) {
            HealthSleep.Status.NOT_INSTALLED -> "Health Connect gerekli; dokununca kurulum açılır."
            HealthSleep.Status.UPDATE_REQUIRED -> "Health Connect güncellenmeli; dokununca açılır."
            HealthSleep.Status.AVAILABLE ->
                if (settingOn && granted) "Galaxy Watch ve diğer saatlerin uykusunu okuyorum." else "İsteğe bağlı; saatin varsa sabah günlüğünü o doldurur."
        }
    ToggleRow("Uyku kaydı (saat / Health Connect)", subtitle, settingOn && granted, { on ->
        when {
            !on -> scope.launch { app.settings.update { it.copy(healthConnect = false) } }
            status != HealthSleep.Status.AVAILABLE -> runCatching { context.startActivity(app.health.installIntent()) }
            else -> ask.launch(app.health.readPermissions)
        }
    })
    Text(
        if (showHelp) "Gizle" else "Galaxy Watch nasıl bağlanır?",
        style = MaterialTheme.typography.bodySmall,
        color = Palette.Soft,
        modifier = Modifier.clickable { showHelp = !showHelp }.padding(vertical = 10.dp),
    )
    if (showHelp) {
        Text(
            "1. Saatin Samsung Health'e uykunu kaydediyor olsun.\n" +
                "2. Samsung Health → Ayarlar → Health Connect'e gir ve Samsung Health'in Uyku verisini yazmasına izin ver.\n" +
                "3. Burada \"Uyku kaydı\"nı aç ve Health Connect'te Screen2Sleep'e yalnızca Uyku okuma izni ver.\n" +
                "Fitbit, Pixel Watch ve diğer saatler de Health Connect'e yazıyorsa aynı şekilde çalışır.",
            style = MaterialTheme.typography.bodySmall,
            color = Palette.Soft,
            modifier = Modifier.padding(bottom = 12.dp),
        )
    }
}

/** Shown by Health Connect when the person asks why Screen2Sleep wants sleep data. */
class PermissionsRationaleActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            Screen2SleepTheme {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                ) {
                    Mascot(Pose.SLEEPY, 160.dp)
                    Text("Uyku verini neden istiyorum?", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Saatinin kaydettiği yatış, kalkış ve uyku süresini yalnızca iki şey için okurum: sabah günlüğünü " +
                            "senin yerine doldurmak ve geç yattığın gecelerde ne kadar az uyuduğunu öğrenmek. Uyku " +
                            "evreleri, nabız ya da başka bir sağlık verisi okumam.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        "Her şey bu telefonda işlenir, hiçbir sunucuya gönderilmez. İzni Health Connect'ten istediğin an " +
                            "geri alabilir, Ayarlar'dan tüm verini silebilirsin. Uyku verisi KVKK'ya göre sağlık verisidir.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Palette.Soft,
                    )
                    PrimaryButton("Tamam", { finish() })
                }
            }
        }
    }
}
