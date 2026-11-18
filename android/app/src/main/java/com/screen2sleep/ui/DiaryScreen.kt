package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.data.DiaryEntry
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Time to fall asleep, as the diary asks it; stored as the middle of the chosen range. */
private val LATENCY = listOf("15 dk'dan az" to 8, "15–30 dk" to 22, "30–60 dk" to 45, "1 saatten fazla" to 75)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryScreen(
    settings: UserSettings,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var night by remember { mutableStateOf<Long?>(null) }
    var inBed by remember { mutableIntStateOf(settings.bedtimeMin) }
    var trySleep by remember { mutableIntStateOf(settings.bedtimeMin) }
    var wake by remember { mutableIntStateOf(settings.wakeMin + 1440) }
    var latency by remember { mutableIntStateOf(0) }
    var awakenings by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(3) }
    var guessed by remember { mutableStateOf(false) }
    var fromWatch by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val d = withContext(Dispatchers.IO) { app.sleep.diaryDraft(settings) }
        night = d.night
        inBed = d.inBedMin
        trySleep = d.trySleepMin
        wake = d.wakeMin
        guessed = d.wakeFromPhone || d.bedFromPhone
        fromWatch = d.fromWatch
        d.existing?.let { e ->
            latency = LATENCY.indexOfFirst { it.second == e.latencyMin }.coerceAtLeast(0)
            awakenings = e.awakenings
            quality = e.quality
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
    ) {
        Row(Modifier.fillMaxWidth()) {
            SecondaryButton("Kapat", onClose)
        }
        Mascot(Pose.SLEEPY, 170.dp)
        Text("Günaydın! Nasıl uyudun?", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(
            when {
                fromWatch -> "Yatış ve kalkışı saatinden aldım, yanlışsa düzelt."
                guessed -> "Saatleri telefonundan tahmin ettim, yanlışsa düzelt."
                else -> "Saatleri düzeltip kaydetmen yeterli."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Muted,
        )
        Card {
            TimeStepper("Yatağa girdin", inBed, { inBed = it }, step = 5)
            RowDivider()
            TimeStepper("Uyumaya çalıştın", trySleep, { trySleep = it }, step = 5)
            RowDivider()
            CountStepper("Gece uyandın", awakenings, { awakenings = it })
            RowDivider()
            TimeStepper("Kalktın", wake, { wake = it }, step = 5)
        }
        Text("Uykuya dalman ne kadar sürdü?", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LATENCY.forEachIndexed { i, (label, _) -> Choice(label, latency == i, { latency = i }) }
        }
        Text("Uykun nasıldı? (1 çok kötü, 5 çok iyi)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            (1..5).forEach { q -> Choice("$q", quality == q, { quality = q }, Modifier.weight(1f)) }
        }
        val valid = trySleep >= inBed && wake > trySleep
        if (!valid) {
            Text("Saatler sırayla olmalı: yatağa giriş, uyumaya çalışma, kalkış.", color = Palette.Danger, style = MaterialTheme.typography.bodySmall)
        }
        PrimaryButton("Kaydet", {
            val n = night ?: return@PrimaryButton
            scope.launch {
                withContext(Dispatchers.IO) {
                    app.sleep.saveDiary(
                        DiaryEntry(n, inBed, trySleep, LATENCY[latency].second, awakenings, wake, quality, System.currentTimeMillis()),
                    )
                }
                onClose()
            }
        }, enabled = valid && night != null)
    }
}
