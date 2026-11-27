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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.modelb.SleepCost
import com.screen2sleep.core.night.Steadiness
import com.screen2sleep.data.NudgeLog
import com.screen2sleep.live.EveningService
import com.screen2sleep.live.LivePrediction
import com.screen2sleep.live.Notifications
import com.screen2sleep.live.QuietMode
import com.screen2sleep.live.SleepModeShortcut
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.Stats
import com.screen2sleep.ui.theme.T
import com.screen2sleep.widget.RingsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

data class HomeData(
    val steadiness: Steadiness,
    val week: Stats,
    val needsDiary: Boolean,
    val live: LivePrediction?,
    val insight: SleepCost?,
    val unrated: NudgeLog?,
)

/** The evening "now" belongs to (before noon it is still last night) and the minutes since its 00:00. */
data class EveningClock(
    val night: Long,
    val minutes: Int,
) {
    /**
     * The evening the page is about: after 05:00 last night is over, so it moves to this evening
     * (minutes then count from today's 00:00). Before that, the clock is returned as it is.
     */
    fun lookingAhead(): EveningClock = if (minutes >= 29 * 60) EveningClock(night + 1, minutes - 1440) else this
}

fun eveningClock(): EveningClock {
    val n = LocalDateTime.now()
    val today = n.toLocalDate().toEpochDay()
    val m = n.hour * 60 + n.minute
    return if (n.hour < 12) EveningClock(today - 1, m + 1440) else EveningClock(today, m)
}

fun dayLabel(night: Long): String {
    val loc = Locale.getDefault()
    return LocalDate.ofEpochDay(night).format(DateTimeFormatter.ofPattern("EEE", loc)).replace(".", "").take(3).replaceFirstChar { it.uppercase(loc) }
}

/** A reminder is asked about once, the day after; older ones are left unrated. */
private const val FEEDBACK_WINDOW_MS = 36 * 3_600_000L

@Composable
fun HomeTab(
    settings: UserSettings,
    onDiary: () -> Unit,
    onStats: () -> Unit,
    onRings: () -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    val eveningOn by EveningService.running.collectAsState()
    var rated by remember { mutableIntStateOf(0) }
    val now by produceState(eveningClock()) {
        while (true) {
            value = eveningClock()
            delay(30_000)
        }
    }
    // After 05:00 the page looks ahead to this evening, with this evening's own plan on a by-day plan.
    val tonight = now.lookingAhead()
    val nowMin = tonight.minutes
    val bed = settings.bedtimeFor(tonight.night)
    val start = settings.eveningStartFor(tonight.night)
    val data by produceState<HomeData?>(null, settings, eveningOn, now.minutes / 5, rated) {
        value =
            withContext(Dispatchers.IO) {
                runCatching { app.sleep.refresh() }
                val week = app.sleep.stats(settings, 7)
                val inEvening = nowMin in start until 29 * 60
                HomeData(
                    steadiness = app.sleep.steadiness(settings),
                    week = week,
                    needsDiary = app.sleep.needsDiary(),
                    live = if (nowMin in start until bed) runCatching { app.live.current(settings) }.getOrNull() else null,
                    insight = app.sleep.insight(week),
                    unrated = if (inEvening) null else app.database.nudgeDao().latestUnrated(System.currentTimeMillis() - FEEDBACK_WINDOW_MS),
                ).also { RingsWidget.refresh(context) }
            }
    }
    val date = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))

    LargeTitlePage(stringResource(R.string.tab_tonight), eyebrow = date) {
        Hero(bed, start, nowMin, data?.live, eveningOn)
        VSpace(12.dp)
        RingsCard(data?.steadiness ?: Steadiness.UNKNOWN, data?.week, compact = true, onClick = onRings)

        data?.unrated?.let { n ->
            VSpace(12.dp)
            Feedback(n) { useful ->
                scope.launch {
                    withContext(Dispatchers.IO) { app.database.nudgeDao().setUseful(n.id, useful) }
                    rated++
                }
            }
        }

        if (data?.needsDiary == true) {
            VSpace(12.dp)
            Group {
                ListRow(
                    stringResource(R.string.diary_row),
                    subtitle = stringResource(R.string.morning_body),
                    icon = Icons.Moon,
                    chevron = true,
                    onClick = onDiary,
                )
            }
        }

        data?.insight?.let { cost ->
            SectionHeader(stringResource(R.string.insight_header))
            Group {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    AppMark(40.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(
                            R.string.insight_body,
                            data?.week?.avgPastMin?.roundToInt() ?: 0,
                            Notifications.range(context, cost.lowMin, cost.highMin),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = T.label,
                    )
                }
            }
        }

        val week = data?.week
        val last = week?.nights?.lastOrNull()
        val min = stringResource(R.string.unit_min)
        SectionHeader(stringResource(R.string.last_night))
        Group {
            if (week != null && last?.pastMin == null && last?.asleepMin == null && last?.bedMin == null) {
                Text(
                    stringResource(R.string.last_night_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = T.secondary,
                    modifier = Modifier.padding(16.dp),
                )
                return@Group
            }
            Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(
                    value = last?.pastMin?.roundToInt()?.toString() ?: "—",
                    unit = last?.pastMin?.let { min },
                    caption = stringResource(R.string.past_bed),
                    valueColor = if ((last?.pastMin ?: 0.0) > Stats.ON_TIME_MIN) T.warm else T.label,
                    modifier = Modifier.weight(1f),
                )
                Metric(
                    value = last?.asleepMin?.let { hhmm(it) } ?: "—",
                    unit = if (last?.asleepMin != null) stringResource(R.string.unit_h) else null,
                    caption = stringResource(R.string.sleep),
                    modifier = Modifier.weight(1f),
                )
                Metric(value = last?.bedMin?.let { clock(it) } ?: "—", unit = null, caption = stringResource(R.string.bed), modifier = Modifier.weight(1f))
            }
        }

        SectionHeader(stringResource(R.string.last_7))
        Group(Modifier.clickable(role = Role.Button, onClick = onStats)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Metric(week?.avgPastMin?.roundToInt()?.toString() ?: "—", week?.avgPastMin?.let { min }, stringResource(R.string.avg_delay), Modifier.weight(1f))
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

/** "+10–25 dk" for the hero: the same hedged range as the reminder, without the words. */
private fun heroRange(
    low: Double,
    high: Double,
): String {
    val lo = low.roundToInt()
    val hi = maxOf(high.roundToInt(), 1)
    return if (lo < 1 || lo >= hi) "+$hi ${minUnit()}" else "+$lo–$hi ${minUnit()}"
}

@Composable
private fun Hero(
    bed: Int,
    start: Int,
    now: Int,
    live: LivePrediction?,
    eveningOn: Boolean,
) {
    val context = LocalContext.current
    var dnd by remember { mutableStateOf(QuietMode.isOn(context)) }
    LifecycleResumeEffect(Unit) {
        dnd = QuietMode.isOn(context)
        onPauseOrDispose { }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(T.card).padding(20.dp)) {
        val (label, value) =
            when {
                live != null -> {
                    val (lo, hi) = live.remainingMin(System.currentTimeMillis())
                    stringResource(R.string.live_remaining, live.label) to heroRange(lo, hi)
                }
                now < start -> stringResource(R.string.to_evening) to duration((start - now).toDouble())
                now < bed -> stringResource(R.string.to_bed) to duration((bed - now).toDouble())
                else -> stringResource(R.string.since_bed) to duration((now - bed).toDouble())
            }
        Text(label.uppercase(Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = T.secondary)
        VSpace(6.dp)
        Text(value, style = MaterialTheme.typography.displayLarge, color = if (live != null) T.warm else T.label)
        if (live != null && live.cost.highMin >= 1) {
            VSpace(4.dp)
            Text(
                stringResource(R.string.less_sleep, Notifications.range(context, live.cost.lowMin, live.cost.highMin)),
                style = MaterialTheme.typography.bodyMedium,
                color = T.secondary,
            )
        }
        live?.let { Notifications.reasons(context, it.reasons) }?.let { why ->
            VSpace(4.dp)
            Text(stringResource(R.string.why_line, why), style = MaterialTheme.typography.bodySmall, color = T.tertiary)
        }
        VSpace(16.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.target, clock(bed)), style = MaterialTheme.typography.bodyMedium, color = T.label, fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.evening_at, clock(start)), style = MaterialTheme.typography.bodySmall, color = T.secondary)
            }
            when {
                eveningOn -> Pill(stringResource(R.string.evening_on), filled = false, dot = true)
                now in start until bed -> Pill(stringResource(R.string.start), filled = true) { EveningService.start(context) }
            }
        }
        if (now in start until 29 * 60) {
            VSpace(12.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(stringResource(if (dnd) R.string.dnd_on else R.string.dnd), filled = false, dot = dnd) {
                    QuietMode.set(context, !dnd)
                    dnd = QuietMode.isOn(context)
                }
                Pill(stringResource(R.string.sleep_mode), filled = false) { SleepModeShortcut.open(context) }
            }
        }
    }
}

/** "Was last night's reminder useful?": one tap, asked once, kept on the phone for the pilot. */
@Composable
private fun Feedback(
    n: NudgeLog,
    onAnswer: (Boolean) -> Unit,
) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val shown = Instant.ofEpochMilli(n.shownMs).atZone(ZoneId.systemDefault()).toLocalTime()
    Group {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.feedback_title), style = MaterialTheme.typography.bodyLarge, color = T.label, fontWeight = FontWeight.Medium)
            Text(
                stringResource(R.string.feedback_sub, app.sleep.label(n.app), clock(shown.hour * 60 + shown.minute)),
                style = MaterialTheme.typography.bodySmall,
                color = T.secondary,
            )
            VSpace(12.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill(stringResource(R.string.feedback_yes), filled = false) { onAnswer(true) }
                Pill(stringResource(R.string.feedback_no), filled = false) { onAnswer(false) }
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
