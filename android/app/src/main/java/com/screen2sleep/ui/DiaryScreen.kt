package com.screen2sleep.ui

import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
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
    var planned by remember { mutableIntStateOf(settings.bedtimeMin) }
    var wake by remember { mutableIntStateOf(settings.wakeMin + 1440) }
    var latency by remember { mutableIntStateOf(0) }
    var awakenings by remember { mutableIntStateOf(0) }
    var quality by remember { mutableIntStateOf(2) }
    var source by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        val d = withContext(Dispatchers.IO) { app.sleep.diaryDraft(settings) }
        night = d.night
        inBed = d.inBedMin
        trySleep = d.trySleepMin
        planned = d.plannedMin
        wake = d.wakeMin
        source =
            when {
                d.existing != null -> null
                d.fromWatch -> R.string.diary_from_watch
                d.wakeFromPhone || d.bedFromPhone -> R.string.diary_from_phone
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
        stringResource(R.string.last_night),
        onCancel = onClose,
        action = stringResource(R.string.save),
        actionEnabled = valid,
        onAction = {
            val n = night ?: return@SheetPage
            scope.launch {
                withContext(Dispatchers.IO) {
                    app.sleep.saveDiary(
                        DiaryEntry(n, inBed, trySleep, LATENCY[latency].second, awakenings, wake, quality + 1, System.currentTimeMillis(), planned),
                    )
                }
                onClose()
            }
        },
    ) {
        Group {
            Rows(
                { TimeRow(stringResource(R.string.diary_planned), planned, { planned = normalizeBedtime(it) }, icon = Icons.Clock, iconTint = Color(0xFF8E8E93)) },
                { TimeRow(stringResource(R.string.diary_in_bed), inBed, { inBed = normalizeBedtime(it) }, icon = Icons.MoonFilled) },
                { TimeRow(stringResource(R.string.diary_try_sleep), trySleep, { trySleep = normalizeBedtime(it) }, icon = Icons.Moon, iconTint = Color(0xFF5E5CE6)) },
                { TimeRow(stringResource(R.string.diary_woke), wake, { wake = normalizeWake(it) }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
                { StepperRow(stringResource(R.string.diary_awakenings), awakenings, { awakenings = it }) },
            )
        }
        SectionFooter(
            when {
                !valid && night != null -> stringResource(R.string.diary_order)
                else -> stringResource(R.string.diary_sleep_est, duration(asleep.toDouble()))
            },
        )

        SectionHeader(stringResource(R.string.diary_latency))
        Segmented(LATENCY.map { it.first }, latency, { latency = it })

        SectionHeader(stringResource(R.string.diary_quality))
        Segmented(listOf("1", "2", "3", "4", "5"), quality, { quality = it })
    }
}
