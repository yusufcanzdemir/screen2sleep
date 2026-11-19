package com.screen2sleep.health

import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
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
            HealthSleep.Status.NOT_INSTALLED -> stringResource(R.string.hc_needed)
            HealthSleep.Status.UPDATE_REQUIRED -> stringResource(R.string.hc_update)
            HealthSleep.Status.AVAILABLE -> if (settingOn && granted) "Galaxy Watch, Fitbit, Pixel Watch" else stringResource(R.string.optional)
        }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            ToggleRow(
                stringResource(R.string.hc_row),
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
            Icon(Icons.Info, stringResource(R.string.hc_help_a11y), tint = T.accent)
        }
    }
    if (showHelp) {
        AlertDialog(
            onDismissRequest = { showHelp = false },
            containerColor = T.cardRaised,
            title = { Text(stringResource(R.string.hc_help_title), color = T.label) },
            text = {
                Text(
                    stringResource(R.string.hc_help_body),
                    color = T.secondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = { TextButton({ showHelp = false }) { Text(stringResource(R.string.ok), color = T.accent) } },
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
                    Text(stringResource(R.string.hc_why_title), style = MaterialTheme.typography.headlineSmall, color = T.label)
                    Text(
                        stringResource(R.string.hc_why_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.label,
                    )
                    Text(
                        stringResource(R.string.hc_why_privacy),
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.secondary,
                    )
                    PrimaryButton(stringResource(R.string.ok), { finish() })
                }
            }
        }
    }
}
