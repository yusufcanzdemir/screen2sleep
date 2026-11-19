package com.screen2sleep.health

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.ui.AppMark
import com.screen2sleep.ui.Icons
import com.screen2sleep.ui.PrimaryButton
import com.screen2sleep.ui.ToggleRow
import com.screen2sleep.ui.theme.Screen2SleepTheme
import com.screen2sleep.ui.theme.T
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
            HealthSleep.Status.NOT_INSTALLED -> "Health Connect gerekli"
            HealthSleep.Status.UPDATE_REQUIRED -> "Health Connect güncellenmeli"
            HealthSleep.Status.AVAILABLE -> if (settingOn && granted) "Galaxy Watch, Fitbit, Pixel Watch" else "İsteğe bağlı"
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            ToggleRow(
                "Saatten uyku",
                settingOn && granted,
                { on ->
                    when {
                        !on -> scope.launch { app.settings.update { it.copy(healthConnect = false) } }
                        status != HealthSleep.Status.AVAILABLE -> runCatching { context.startActivity(app.health.installIntent()) }
                        else -> ask.launch(app.health.readPermissions)
                    }
                },
                subtitle = subtitle,
                icon = Icons.Watch,
                iconTint = Color(0xFF30B0C7),
            )
        }
        IconButton({ showHelp = true }, Modifier.padding(end = 4.dp)) {
            Icon(Icons.Info, "Galaxy Watch nasıl bağlanır?", tint = T.accent)
        }
    }
    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            containerColor = T.cardRaised,
            title = { Text("Galaxy Watch'u bağla", color = T.label) },
            text = {
                Text(
                    "1. Saat uykunu Samsung Health'e kaydetsin.\n" +
                        "2. Samsung Health › Ayarlar › Health Connect'te Uyku verisini yazmaya izin ver.\n" +
                        "3. Burada \"Saatten uyku\"yu aç ve yalnızca Uyku okuma iznini ver.\n\n" +
                        "Health Connect'e yazan diğer saatler de aynı şekilde çalışır.",
                    color = T.secondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton({ showHelp = false }) { Text("Tamam", color = T.accent) } },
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
                    modifier = Modifier.fillMaxSize().background(T.bg).statusBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
                ) {
                    AppMark(64.dp)
                    Text("Uyku verisi neden gerekli?", style = MaterialTheme.typography.headlineSmall, color = T.label)
                    Text(
                        "Saatinin kaydettiği yatış, kalkış ve uyku süresi iki şey için okunur: sabah günlüğünü önceden doldurmak " +
                            "ve geç yattığın gecelerde ne kadar az uyuduğunu hesaplamak. Uyku evreleri, nabız ya da başka bir " +
                            "sağlık verisi okunmaz.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.label,
                    )
                    Text(
                        "Veriler yalnızca bu telefonda işlenir ve hiçbir sunucuya gönderilmez. İzni Health Connect'ten geri " +
                            "alabilir, Ayarlar'dan tüm verini silebilirsin. Uyku verisi KVKK kapsamında sağlık verisidir.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.secondary,
                    )
                    PrimaryButton("Tamam", { finish() })
                }
            }
        }
    }
}
