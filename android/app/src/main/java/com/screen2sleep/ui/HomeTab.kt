package com.screen2sleep.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.SeaDepth
import com.screen2sleep.live.EveningService
import com.screen2sleep.live.LivePrediction
import com.screen2sleep.live.Notifications
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.Stats
import com.screen2sleep.ui.theme.T
import com.screen2sleep.widget.YunusWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val TR = Locale("tr")

data class HomeData(
    val depth: SeaDepth,
    val week: Stats,
    val needsDiary: Boolean,
    val live: LivePrediction?,
)

/** The evening "now" belongs to (before noon it is still last night) and the minutes since its 00:00. */
data class EveningClock(
    val night: Long,
    val minutes: Int,
)

fun eveningClock(): EveningClock {
    val n = LocalDateTime.now()
    val today = n.toLocalDate().toEpochDay()
    val m = n.hour * 60 + n.minute
    return if (n.hour < 12) EveningClock(today - 1, m + 1440) else EveningClock(today, m)
}

fun dayLabel(night: Long): String =
    LocalDate.ofEpochDay(night).format(DateTimeFormatter.ofPattern("EEE", TR)).replace(".", "").take(3).replaceFirstChar { it.uppercase(TR) }

@Composable
fun HomeTab(
    settings: UserSettings,
    onDiary: () -> Unit,
    onStats: () -> Unit,
    onSea: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val eveningOn by EveningService.running.collectAsState()
    val now by produceState(eveningClock()) {
        while (true) {
            value = eveningClock()
            delay(30_000)
        }
    }
    val bed = settings.bedtimeFor(now.night)
    val start = settings.eveningStartFor(now.night)
    val data by produceState<HomeData?>(null, settings, eveningOn, now.minutes / 5) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { app.sleep.refresh() }
                HomeData(
                    depth = app.sleep.depth(settings),
                    week = app.sleep.stats(settings, 7),
                    needsDiary = app.sleep.needsDiary(),
                    live = if (now.minutes in start until bed) runCatching { app.live.current(settings) }.getOrNull() else null,
                ).also { YunusWidget.refresh(context) }
            }
    }
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", TR))

    LargeTitlePage("Bu gece", eyebrow = date) {
        Hero(bed, start, now.minutes, data?.live, eveningOn)
        VSpace(12.dp)
        SeaCard(data?.depth ?: SeaDepth.UNKNOWN, data?.week, compact = true, onClick = onSea)

        if (data?.needsDiary == true) {
            VSpace(12.dp)
            Group {
                ListRow("Dün geceyi kaydet", subtitle = "Sabah günlüğü · 30 sn", icon = Icons.Moon, chevron = true, onClick = onDiary)
            }
        }

        val week = data?.week
        val last = week?.nights?.lastOrNull()
        SectionHeader("Dün gece")
        Group {
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(
                    value = last?.pastMin?.roundToInt()?.toString() ?: "—",
                    unit = last?.pastMin?.let { "dk" },
                    caption = "Yatış sonrası",
                    valueColor = if ((last?.pastMin ?: 0.0) > Stats.ON_TIME_MIN) T.warm else T.label,
                    modifier = Modifier.weight(1f),
                )
                Metric(
                    value = last?.asleepMin?.let { hhmm(it) } ?: "—",
                    unit = last?.asleepMin?.let { "sa" },
                    caption = "Uyku",
                    modifier = Modifier.weight(1f),
                )
                Metric(value = last?.bedMin?.let { clock(it) } ?: "—", unit = null, caption = "Yatış", modifier = Modifier.weight(1f))
            }
        }
        if (last != null && last.asleepMin == null) SectionFooter("Uyku süresi sabah günlüğünden ya da saatinden gelir.")

        SectionHeader("Son 7 gece")
        Group(Modifier.clickable(role = Role.Button, onClick = onStats)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Metric(week?.let { "${it.onTimeNights}/${it.nightsWithData}" } ?: "—", null, "Zamanında", Modifier.weight(1f))
                    Metric(week?.avgPastMin?.roundToInt()?.toString() ?: "—", week?.avgPastMin?.let { "dk" }, "Ort. gecikme", Modifier.weight(1f))
                    Icon(Icons.Chevron, null, tint = T.tertiary, modifier = Modifier.size(16.dp).padding(top = 2.dp))
                }
                VSpace(16.dp)
                NightBars(
                    values = week?.nights?.map { it.pastMin } ?: List(7) { null },
                    labels = week?.nights?.map { dayLabel(it.night) } ?: List(7) { "" },
                    height = 72.dp,
                )
            }
        }
    }
}

fun hhmm(min: Double): String = "${(min / 60).toInt()}:%02d".format((min % 60).roundToInt().coerceAtMost(59))

@Composable
private fun Hero(
    bed: Int,
    start: Int,
    now: Int,
    live: LivePrediction?,
    eveningOn: Boolean,
) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(T.card).padding(20.dp)) {
        val (label, value) =
            when {
                live != null -> {
                    val (lo, hi) = live.remainingMin(System.currentTimeMillis())
                    "${live.label} · tahmini kalan" to "+" + Notifications.range(lo, hi).replace("dk'ya kadar", "dk")
                }
                now < bed -> "Yatışa kalan" to duration((bed - now).toDouble())
                now < 29 * 60 -> "Yatış saatinden beri" to duration((now - bed).toDouble())
                else -> "Bu akşam yatış" to clock(bed)
            }
        Text(label.uppercase(TR), style = MaterialTheme.typography.labelMedium, color = T.secondary)
        VSpace(6.dp)
        Text(value, style = MaterialTheme.typography.displayLarge, color = if (live != null) T.warm else T.label)
        if (live != null && live.cost.highMin >= 1) {
            VSpace(4.dp)
            Text("≈ " + Notifications.range(live.cost.lowMin, live.cost.highMin) + " daha az uyku", style = MaterialTheme.typography.bodyMedium, color = T.secondary)
        }
        VSpace(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hedef ${clock(bed)}", style = MaterialTheme.typography.bodyMedium, color = T.label, fontWeight = FontWeight.Medium)
                Text("Akşam modu ${clock(start)}", style = MaterialTheme.typography.bodySmall, color = T.secondary)
            }
            when {
                eveningOn -> Pill("Akşam modu açık", filled = false, dot = true)
                now in start until bed -> Pill("Başlat", filled = true) { EveningService.start(context) }
            }
        }
    }
}

@Composable
private fun Pill(
    text: String,
    filled: Boolean,
    dot: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .heightIn(min = 36.dp)
                .clip(CircleShape)
                .background(if (filled) T.accent else T.fill)
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (dot) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(T.good))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = if (filled) T.onAccent else T.label)
    }
}
