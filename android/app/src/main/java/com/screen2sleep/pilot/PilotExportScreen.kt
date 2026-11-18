package com.screen2sleep.pilot

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.ui.Card
import com.screen2sleep.ui.Mascot
import com.screen2sleep.ui.Pose
import com.screen2sleep.ui.PrimaryButton
import com.screen2sleep.ui.SecondaryButton
import com.screen2sleep.ui.theme.Palette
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
                        "Kaydedildi. Dosyayı yalnızca pilot ekibine, onam formunda yazdığı yoldan ver."
                    }.getOrElse { "Olmadı: ${it.message}" }
            }
        }
    val valid = CODE.matches(code) && consented

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Row(Modifier.fillMaxWidth()) { SecondaryButton("Kapat", onClose) }
        Mascot(Pose.THINKING, 150.dp)
        Text("Pilot verisini dışa aktar", style = MaterialTheme.typography.headlineSmall)
        Card {
            Text(
                "Dosyada adın, hesabın, telefonun ya da tarihler olmaz. Günler 0'dan sayılır, uygulamalar yalnızca " +
                    "türüyle yazılır (sosyal, mesaj…). İçinde: gece gece yatış saatinden sonraki kullanım, mesajlarım ve " +
                    "sonrasında ne olduğu, akşam oturumları ve tahminlerim, sabah günlüklerin, saatinin uyku kayıtları, " +
                    "eksik veri günlüğü.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Soft,
                modifier = Modifier.padding(vertical = 14.dp),
            )
        }
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().take(4) },
            label = { Text("Katılımcı kodu (ör. P03)") },
            singleLine = true,
            isError = code.isNotEmpty() && !CODE.matches(code),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Checkbox) { consented = !consented },
        ) {
            Checkbox(consented, { consented = it }, colors = CheckboxDefaults.colors(checkedColor = Palette.Ink))
            Text("Pilot yazılı onam formunu imzaladım.", style = MaterialTheme.typography.bodyMedium)
        }
        PrimaryButton("Dosyayı kaydet", { save.launch("screen2sleep_$code.json") }, enabled = valid)
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Palette.Soft) }
    }
}
