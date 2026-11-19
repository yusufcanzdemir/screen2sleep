package com.screen2sleep.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.data.DiaryEntry
import com.screen2sleep.settings.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Time to fall asleep as the diary asks it; stored as the middle of the chosen range (minutes). */
private val LATENCY = listOf("< 15" to 8, "15–30" to 22, "30–60" to 45, "60+" to 75)

/** Wake time picked on the clock: always the morning after the evening (+1440). */
private fun normalizeWake(m: Int) = ((m % 1440) + 1440) % 1440 + 1440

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
    var quality by remember { mutableIntStateOf(2) }
    var source by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val d = withContext(Dispatchers.IO) { app.sleep.diaryDraft(settings) }
        night = d.night
        inBed = d.inBedMin
        trySleep = d.trySleepMin
        wake = d.wakeMin
        source =
            when {
                d.existing != null -> null
                d.fromWatch -> "Saatler saatinden alındı."
                d.wakeFromPhone || d.bedFromPhone -> "Saatler telefon kullanımından tahmin edildi."
                else -> null
            }
        d.existing?.let { e ->
            latency = LATENCY.indexOfFirst { it.second == e.latencyMin }.coerceAtLeast(0)
            awakenings = e.awakenings
            quality = e.quality - 1
        }
    }
    val valid = night != null && trySleep >= inBed && wake > trySleep
    val asleep = wake - trySleep - LATENCY[latency].second

    SheetPage(
        "Dün gece",
        onCancel = onClose,
        action = "Kaydet",
        actionEnabled = valid,
        onAction = {
            val n = night ?: return@SheetPage
            scope.launch {
                withContext(Dispatchers.IO) {
                    app.sleep.saveDiary(
                        DiaryEntry(n, inBed, trySleep, LATENCY[latency].second, awakenings, wake, quality + 1, System.currentTimeMillis()),
                    )
                }
                onClose()
            }
        },
    ) {
        Group {
            Rows(
                { TimeRow("Yatağa girdin", inBed, { inBed = normalizeBedtime(it) }, icon = Icons.MoonFilled) },
                { TimeRow("Uyumaya çalıştın", trySleep, { trySleep = normalizeBedtime(it) }, icon = Icons.Moon, iconTint = Color(0xFF5E5CE6)) },
                { TimeRow("Kalktın", wake, { wake = normalizeWake(it) }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
                { StepperRow("Gece uyanma", awakenings, { awakenings = it }) },
            )
        }
        SectionFooter(
            when {
                !valid && night != null -> "Saatler sırayla olmalı: yatağa giriş, uyumaya çalışma, kalkış."
                source != null -> source!! + " Uyku ≈ ${duration(asleep.toDouble())}."
                else -> "Uyku ≈ ${duration(asleep.toDouble())}."
            },
        )

        SectionHeader("Uykuya dalma (dk)")
        Segmented(LATENCY.map { it.first }, latency, { latency = it })

        SectionHeader("Uyku kalitesi")
        Segmented(listOf("1", "2", "3", "4", "5"), quality, { quality = it })
        SectionFooter("1 çok kötü, 5 çok iyi.")
    }
}
