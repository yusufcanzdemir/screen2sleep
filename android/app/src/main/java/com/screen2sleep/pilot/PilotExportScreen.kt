package com.screen2sleep.pilot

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
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                status = "Hazırlanıyor…"
                status =
                    runCatching {
                        val json = withContext(Dispatchers.IO) { PilotExport(app).build(code) }
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) }
                        }
                        "Kaydedildi. Dosyayı yalnızca pilot ekibine, onam formundaki yoldan ilet."
                    }.getOrElse { "Olmadı: ${it.message}" }
            }
        }
    val valid = CODE.matches(code) && consented

    SheetPage("Pilot verisi", onCancel = onClose, action = "Kaydet", actionEnabled = valid, onAction = { save.launch("screen2sleep_$code.json") }) {
        Group {
            Rows(
                {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Katılımcı kodu", style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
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
                { ToggleRow("Yazılı onam formunu imzaladım", consented, { consented = it }) },
            )
        }
        SectionFooter(
            "Dosyada ad, hesap, cihaz bilgisi ya da tarih yoktur; günler 0'dan sayılır, uygulamalar yalnızca türüyle " +
                "yazılır. İçerik: gecelik yatış sonrası kullanım, hatırlatmalar ve sonrası, akşam oturumları ve " +
                "tahminler, günlükler, saat uykusu, eksik veri özeti.",
        )
        status?.let {
            VSpace(16.dp)
            Text(it, style = MaterialTheme.typography.bodyMedium, color = T.label, modifier = Modifier.padding(horizontal = 16.dp))
        }
    }
}
