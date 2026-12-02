package com.screen2sleep.pilot

import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.ui.Group
import com.screen2sleep.ui.Rows
import com.screen2sleep.ui.SectionFooter
import com.screen2sleep.ui.SheetPage
import com.screen2sleep.ui.ToggleRow
import com.screen2sleep.ui.VSpace
import com.screen2sleep.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CODE = Regex("P\\d{1,3}")

/** The person chooses where the file goes (Android's own save dialog); the app itself has no internet. */
@Composable
fun PilotExportScreen(onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var consented by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val settings by app.settings.settings.collectAsState(initial = null)
    val randomized = settings?.randomizedReminders == true
    var armCounts by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(randomized) {
        armCounts =
            withContext(Dispatchers.IO) {
                app.database.nightArmDao().all().let { a -> a.count { it.remindersOn } to a.count { !it.remindersOn } }
            }
    }
    val preparing = stringResource(R.string.export_preparing)
    val saved = stringResource(R.string.export_saved)
    val failed = stringResource(R.string.export_failed)
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                status = preparing
                status =
                    runCatching {
                        val json = withContext(Dispatchers.IO) { PilotExport(app).build(code) }
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                        }
                        saved
                    }.getOrElse { "$failed ${it.message}" }
            }
        }
    val valid = CODE.matches(code) && consented

    SheetPage(stringResource(R.string.export_title), onCancel = onClose, action = stringResource(R.string.save), actionEnabled = valid, onAction = { save.launch("screen2sleep_$code.json") }) {
        Group {
            Rows(
                {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.export_code), style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
                        TextField(
                            value = code,
                            onValueChange = { code = it.uppercase().take(4) },
                            placeholder = { Text("P03", color = T.tertiary) },
                            singleLine = true,
                            isError = code.isNotEmpty() && !CODE.matches(code),
                            modifier = Modifier.width(110.dp),
                            colors =
                                TextFieldDefaults.colors(
                                    focusedContainerColor = Color.Transparent,
                                    unfocusedContainerColor = Color.Transparent,
                                    errorContainerColor = Color.Transparent,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    errorIndicatorColor = Color.Transparent,
                                    focusedTextColor = T.label,
                                    unfocusedTextColor = T.label,
                                    errorTextColor = T.danger,
                                    cursorColor = T.accent,
                                ),
                        )
                    }
                },
                { ToggleRow(stringResource(R.string.export_consent), consented, { consented = it }) },
            )
        }
        SectionFooter(
            stringResource(R.string.export_footer),
        )
        VSpace(20.dp)
        Group {
            ToggleRow(stringResource(R.string.randomized_title), randomized, { on ->
                scope.launch { app.settings.update { it.copy(randomizedReminders = on) } }
            })
        }
        SectionFooter(stringResource(R.string.randomized_footer, armCounts.first, armCounts.second))
        status?.let {
            VSpace(16.dp)
            Text(it, style = MaterialTheme.typography.bodyMedium, color = T.label, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}
