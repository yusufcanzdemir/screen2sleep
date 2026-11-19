package com.screen2sleep.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.SeaDepth
import com.screen2sleep.live.EveningService
import com.screen2sleep.live.LivePrediction
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.Stats
import com.screen2sleep.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val TR = Locale("tr")

private data class HomeData(
    val depth: SeaDepth,
    val week: Stats,
    val needsDiary: Boolean,
    val live: LivePrediction?,
)

/** The sea stays as the hero card's colour: deep and calm when bedtimes held, lighter when they slipped. */
private fun seaColors(d: SeaDepth): List<Color> =
    when (d) {
        SeaDepth.DEEP -> listOf(Color(0xFF1B2A6B), Color(0xFF0B1436))
        SeaDepth.MID, SeaDepth.UNKNOWN -> listOf(Color(0xFF2B4C9B), Color(0xFF14264F))
        SeaDepth.SURFACE -> listOf(Color(0xFF3F7CC0), Color(0xFF1C3D72))
    }

private fun seaWord(d: SeaDepth): String? =
    when (d) {
        SeaDepth.DEEP -> "Sakin hafta"
        SeaDepth.MID -> "Dalgalı hafta"
        SeaDepth.SURFACE -> "Hareketli hafta"
        SeaDepth.UNKNOWN -> null
    }

/** Minutes after 00:00 of this evening; past midnight (before noon) counts on from 1440. */
private fun eveningNow(): Int {
    val n = LocalDateTime.now()
    val m = n.hour * 60 + n.minute
    return if (n.hour < 12) m + 1440 else m
}

fun dayLabel(night: Long): String =
    LocalDate.ofEpochDay(night).format(DateTimeFormatter.ofPattern("EEE", TR)).replace(".", "").take(3).replaceFirstChar { it.uppercase(TR) }

@Composable
fun HomeTab(
    settings: UserSettings,
    onDiary: () -> Unit,
    onStats: () -> Unit,
) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val eveningOn by EveningService.running.collectAsState()
    val now by produceState(eveningNow()) {
        while (true) {
            value = eveningNow()
            delay(30_000)
        }
    }
    val data by produceState<HomeData?>(null, settings, eveningOn, now / 5) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { app.sleep.refresh() }
                val inWindow = now in settings.eveningStartMin until settings.bedtimeMin
                HomeData(
                    depth = app.sleep.depth(settings),
                    week = app.sleep.stats(settings, 7),
                    needsDiary = app.sleep.needsDiary(),
                    live = if (inWindow) runCatching { app.live.current(settings) }.getOrNull() else null,
                )
            }
    }
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", TR))

    LargeTitlePage("Bu gece", eyebrow = date) {
        Hero(settings, now, data, eveningOn)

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
                    value = last?.asleepMin?.let { "${(it / 60).toInt()}:%02d".format((it % 60).roundToInt()) } ?: "—",
                    unit = last?.asleepMin?.let { "sa" },
                    caption = "Uyku",
                    modifier = Modifier.weight(1f),
                )
                Metric(
                    value = last?.bedMin?.let { clock(it) } ?: "—",
                    unit = null,
                    caption = "Yatış",
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (last != null && last.asleepMin == null) {
            SectionFooter("Uyku süresi sabah günlüğünden ya da saatinden gelir.")
        }

        SectionHeader("Son 7 gece")
        Group(Modifier.clickable(role = Role.Button, onClick = onStats)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Metric(
                        value = week?.let { "${it.onTimeNights}/${it.nightsWithData}" } ?: "—",
                        unit = null,
                        caption = "Zamanında",
                        modifier = Modifier.weight(1f),
                    )
                    Metric(
                        value = week?.avgPastMin?.roundToInt()?.toString() ?: "—",
                        unit = week?.avgPastMin?.let { "dk" },
                        caption = "Ort. gecikme",
                        modifier = Modifier.weight(1f),
                    )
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

@Composable
private fun Hero(
    s: UserSettings,
    now: Int,
    data: HomeData?,
    eveningOn: Boolean,
) {
    val context = LocalContext.current
    val colors = seaColors(data?.depth ?: SeaDepth.UNKNOWN)
    val top by animateColorAsState(colors[0], tween(800), label = "seaTop")
    val bottom by animateColorAsState(colors[1], tween(800), label = "seaBottom")
    val white = Color.White
    val soft = Color.White.copy(alpha = 0.68f)
    val live = data?.live

    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(top, bottom)))
            .padding(20.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (label, _) = heroState(s, now, live)
            Text(label.uppercase(TR), style = MaterialTheme.typography.labelMedium, color = soft, modifier = Modifier.weight(1f))
            data?.depth?.let(::seaWord)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = soft) }
        }
        VSpace(8.dp)
        val (_, value) = heroState(s, now, live)
        Text(value, style = MaterialTheme.typography.displayLarge, color = white)
        if (live != null) {
            VSpace(6.dp)
            val past = maxOf(0.0, (live.endMedianMs - live.bedtimeMs) / 60_000.0)
            Text(
                "${live.label} · ${live.elapsedMin.roundToInt()} dk" + if (past >= 1) " · yatışı ~${past.roundToInt()} dk geçebilir" else "",
                style = MaterialTheme.typography.bodyMedium,
                color = soft,
            )
            if (live.cost.highMin >= 1) {
                Text(
                    "≈ " + com.screen2sleep.live.Notifications.range(live.cost.lowMin, live.cost.highMin) + " daha az uyku",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color(0xFFFFC870),
                )
            }
        }
        VSpace(18.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Hedef ${clock(s.bedtimeMin)}", style = MaterialTheme.typography.bodyMedium, color = white, fontWeight = FontWeight.Medium)
                Text("Akşam modu ${clock(s.eveningStartMin)}", style = MaterialTheme.typography.bodySmall, color = soft)
            }
            val inWindow = now in s.eveningStartMin until s.bedtimeMin
            when {
                eveningOn -> Pill("Akşam modu açık", filled = false, dot = true)
                inWindow -> Pill("Başlat", filled = true) { EveningService.start(context) }
            }
        }
    }
}

/** (label, big value) for the hero card. */
private fun heroState(
    s: UserSettings,
    now: Int,
    live: LivePrediction?,
): Pair<String, String> {
    if (live != null) {
        val (lo, hi) = live.remainingMin(System.currentTimeMillis())
        return "Bu oturum, tahmini" to "+" + com.screen2sleep.live.Notifications.range(lo, hi).replace("dk'ya kadar", "dk")
    }
    return when {
        now < s.bedtimeMin -> "Yatışa kalan" to duration((s.bedtimeMin - now).toDouble())
        now < 29 * 60 -> "Yatış saatinden beri" to duration((now - s.bedtimeMin).toDouble())
        else -> "Günaydın" to clock(now)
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
                .background(if (filled) Color.White else Color.White.copy(alpha = 0.14f))
                .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
                .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        if (dot) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Color(0xFF63E6BE)))
            Spacer(Modifier.width(7.dp))
        }
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) Color(0xFF0B1436) else Color.White,
        )
    }
}
