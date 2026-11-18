package com.screen2sleep.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.Weekly
import com.screen2sleep.ui.theme.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Composable
fun WeeklyTab(
    settings: UserSettings,
    onTab: (Tab) -> Unit,
) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val week by produceState<Weekly?>(null, settings) {
        value = withContext(Dispatchers.IO) { app.sleep.weekly(settings) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = ColumnGap,
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(24.dp),
        ) {
            ScreenTitle("Bu hafta", "son 7 gece")
            Mascot(Pose.FLOAT, 190.dp)
            val w = week
            when {
                w == null -> Text(" ")
                w.nightsWithData == 0 ->
                    Text(
                        "Henüz bir gecen kayıtlı değil. Bir hafta sonra burada hangi uygulamanın seni yatış " +
                            "saatinden sonra tuttuğunu göstereceğim.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                else -> WeekContent(w)
            }
            VSpace(8.dp)
            Text(
                "Tahminlerdir, tıbbi değerlendirme değildir.",
                style = MaterialTheme.typography.bodySmall,
                color = Palette.Muted,
            )
        }
        BottomNav(Tab.WEEK, onTab)
    }
}

@Composable
private fun WeekContent(w: Weekly) {
    val cost = w.sleepCost
    Text(
        buildAnnotatedString {
            if (w.nightsPastBedtime == 0) {
                append("${w.nightsWithData} gecenin hiçbirinde yatış saatini geçmedin.")
            } else {
                append("${w.nightsWithData} gecenin ${w.nightsPastBedtime}'inde yatış saatini geçtin, toplam ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(w.totalPastMin.minutesText()) }
                append(".")
                if (cost != null && cost.highMin >= 1) {
                    append(" Bu yaklaşık ")
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Palette.Sleep)) {
                        append("${cost.lowMin.roundToInt()}–${cost.highMin.roundToInt()} dk")
                    }
                    append(" daha az uyku demek.")
                }
            }
        },
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
    )
    if (w.perApp.isNotEmpty()) {
        Card {
            val top = w.perApp.take(4)
            val rest = w.perApp.drop(4).sumOf { it.second }
            val rows = if (rest >= 1) top + ("Diğerleri" to rest) else top
            rows.forEachIndexed { i, (name, minutes) ->
                if (i > 0) RowDivider()
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text("${minutes.minutesText()} geçti", style = MaterialTheme.typography.bodyMedium, color = Palette.Soft)
                }
            }
        }
    }
    w.slope?.let { slope ->
        val perHalfHour = (-slope.mean).roundToInt()
        Text(
            if (w.diaryNights >= 5) {
                "Senden öğrendiğim: 30 dk geç yattığında yaklaşık $perHalfHour dk daha az uyuyorsun (${w.diaryNights} gece)."
            } else {
                "Senin gibi uyananlarda 30 dk geç yatmak yaklaşık $perHalfHour dk daha az uyku demek. " +
                    "Sabah günlüklerin ya da saatinin uyku kaydıyla bunu sana göre ayarlayacağım."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Soft,
            textAlign = TextAlign.Center,
        )
    }
    if (w.nudgesShown > 0) {
        Text(
            if (w.nudgesFollowed == 0) {
                "Bu hafta sana ${w.nudgesShown} kez yazdım."
            } else {
                "Bu hafta sana ${w.nudgesShown} kez yazdım; ${w.nudgesFollowed} kez oturumu 10 dk içinde kapattın."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = Palette.Soft,
            textAlign = TextAlign.Center,
        )
    }
}
