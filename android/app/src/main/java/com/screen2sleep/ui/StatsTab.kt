package com.screen2sleep.ui

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.background
import com.screen2sleep.sleep.PersonalSlope
import com.screen2sleep.live.Accuracy
import androidx.compose.ui.res.pluralStringResource
import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.usage.hasUsageAccess
import kotlinx.coroutines.launch
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.SleepRepository
import com.screen2sleep.sleep.Stats
import com.screen2sleep.ui.theme.T
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

private val PERIODS = listOf(7, 30)

@Composable
fun StatsTab(settings: UserSettings) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    var period by rememberSaveable { mutableIntStateOf(0) }
    var reload by remember { mutableIntStateOf(0) }
    val days = PERIODS[period]
    val loaded by produceState<Pair<Stats, Accuracy?>?>(null, settings, days, reload) {
        value = null
        value =
            withContext(Dispatchers.IO) {
                val st = app.sleep.stats(settings, days, app.live::category)
                val from = app.sleep.at(app.sleep.today() - days, 0)
                st to runCatching { app.live.accuracy(settings, from) }.getOrNull()
            }
    }
    val stats = loaded?.first

    LargeTitlePage(stringResource(R.string.tab_stats)) {
        Segmented(PERIODS.map { pluralStringResource(R.plurals.days, it, it) }, period, { period = it })
        VSpace(16.dp)
        val s = stats
        when {
            s == null -> VSpace(240.dp)
            s.nightsWithData == 0 -> Empty(onImported = { reload++ })
            else -> Content(s, loaded?.second)
        }
    }
}

/**
 * No nights yet. With usage access, offers to read the ~10 days Android already keeps; the person decides, as in
 * onboarding, and nothing leaves the phone.
 */
@Composable
private fun Empty(onImported: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as Screen2SleepApp
    val scope = rememberCoroutineScope()
    var importing by remember { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AppMark(88.dp)
        VSpace(12.dp)
        Text(stringResource(R.string.stats_empty_title), style = MaterialTheme.typography.titleMedium, color = T.label)
        Text(
            stringResource(R.string.stats_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = T.secondary,
            textAlign = TextAlign.Center,
        )
        if (!tried && hasUsageAccess(context)) {
            VSpace(24.dp)
            Text(
                stringResource(R.string.stats_empty_import),
                style = MaterialTheme.typography.bodySmall,
                color = T.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            VSpace(12.dp)
            PrimaryButton(
                stringResource(if (importing) R.string.import_running else R.string.import_history),
                {
                    importing = true
                    scope.launch {
                        withContext(Dispatchers.IO) { runCatching { app.sleep.importHistory() } }
                        importing = false
                        tried = true
                        onImported()
                    }
                },
                enabled = !importing,
            )
        }
    }
}

@Composable
private fun Content(
    s: Stats,
    accuracy: Accuracy?,
) {
    SectionHeader(stringResource(R.string.ring_history))
    RingHistory(s.rings.marks)
    VSpace(8.dp)

    // Headline: average minutes past bedtime, and the change against the period before.
    Group {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.avg_delay_long).uppercase(java.util.Locale.getDefault()), style = MaterialTheme.typography.labelMedium, color = T.secondary)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("${s.avgPastMin?.roundToInt() ?: 0}", style = MaterialTheme.typography.displayMedium, color = T.label)
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.min_per_night), style = MaterialTheme.typography.bodyMedium, color = T.secondary, modifier = Modifier.padding(bottom = 4.dp))
            }
            val delta = s.avgPastMin?.let { a -> s.prevAvgPastMin?.let { a - it } }
            if (delta != null && abs(delta) >= 1) {
                Text(
                    (if (delta < 0) "↓ " else "↑ ") + stringResource(R.string.delta_vs_prev, abs(delta).roundToInt(), s.days),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (delta < 0) T.good else T.warm,
                )
            }
            VSpace(18.dp)
            NightBars(
                values = s.nights.map { it.pastMin },
                labels =
                    if (s.days <= 7) {
                        s.nights.map { dayLabel(it.night) }
                    } else {
                        s.nights.mapIndexed { i, n -> if (i % 5 == 0) java.time.LocalDate.ofEpochDay(n.night).dayOfMonth.toString() else "" }
                    },
                height = 150.dp,
            )
        }
    }

    SectionHeader(stringResource(R.string.summary))
    MetricGrid(
        listOf(
            { m -> Metric("${s.onTimeNights}/${s.nightsWithData}", null, stringResource(R.string.on_time_bed), m) },
            { m ->
                val c = s.sleepCost
                Metric(
                    value = if (c == null || c.highMin < 1) "0" else "≈ ${c.highMin.roundToInt()}",
                    unit = stringResource(R.string.unit_min),
                    caption = stringResource(R.string.est_sleep_loss),
                    modifier = m,
                    valueColor = if ((c?.highMin ?: 0.0) >= 1) T.warm else T.label,
                    note = c?.takeIf { it.highMin >= 1 }?.let { stringResource(R.string.range_note, it.lowMin.roundToInt(), it.highMin.roundToInt()) },
                )
            },
            { m ->
                Metric(
                    value = s.avgAsleepMin?.let { "${(it / 60).toInt()}:%02d".format((it % 60).roundToInt()) } ?: "—",
                    unit = if (s.avgAsleepMin != null) stringResource(R.string.unit_h) else null,
                    caption = stringResource(R.string.avg_sleep),
                    modifier = m,
                    note = if (s.avgAsleepMin == null) stringResource(R.string.needs_diary_or_watch) else s.avgBedMin?.let { stringResource(R.string.avg_bed_note, clock(it)) },
                )
            },
            { m ->
                Metric(
                    value = "${s.nudgesShown}",
                    unit = null,
                    caption = stringResource(R.string.reminders),
                    modifier = m,
                    note = if (s.nudgesFollowed > 0) pluralStringResource(R.plurals.followed, s.nudgesFollowed, s.nudgesFollowed) else null,
                )
            },
        ),
    )

    if (s.perApp.isNotEmpty()) {
        SectionHeader(stringResource(R.string.apps_past_bed))
        Group {
            val max = s.perApp.first().second
            val rows = s.perApp.take(5)
            Rows(
                *rows.map { (name, minutes) ->
                    @Composable {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row {
                                Text(name, style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
                                Text(duration(minutes), style = MaterialTheme.typography.bodyLarge, color = T.secondary)
                            }
                            VSpace(8.dp)
                            ShareBar((minutes / max).toFloat())
                        }
                    }
                }.toTypedArray(),
            )
        }
    }

    if (s.perCategory.isNotEmpty()) {
        SectionHeader(stringResource(R.string.by_kind))
        Group {
            val total = s.perCategory.sumOf { it.second }
            Rows(
                *s.perCategory.take(5).map { (cat, minutes) ->
                    @Composable {
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            Row {
                                Text(categoryName(cat), style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
                                Text(stringResource(R.string.percent, (100 * minutes / total).roundToInt()), style = MaterialTheme.typography.bodyLarge, color = T.secondary)
                            }
                            VSpace(8.dp)
                            ShareBar((minutes / total).toFloat())
                        }
                    }
                }.toTypedArray(),
            )
        }
    }

    if (s.perSlot.size >= 2) {
        SectionHeader(stringResource(R.string.by_hour))
        Group {
            Column(Modifier.padding(16.dp)) {
                NightBars(
                    values = s.perSlot.map { it.second },
                    // A clock label on every hour (or every other slot when there are only a few), not on each bar.
                    labels =
                        s.perSlot.mapIndexed { i, (k, _) ->
                            val m = k * SleepRepository.SLOT_MIN
                            if (m % 60 == 0 || (s.perSlot.size <= 6 && i % 2 == 0)) clock(m) else ""
                        },
                    goodMax = -1.0,
                    height = 100.dp,
                )
            }
        }
    }

    if (accuracy != null) {
        SectionHeader(stringResource(R.string.accuracy_header))
        Group {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Metric(
                    value = "${accuracy.inRange}/${accuracy.checked}",
                    unit = null,
                    caption = stringResource(R.string.accuracy_caption),
                    note = stringResource(R.string.accuracy_note, accuracy.medianErrorMin.roundToInt()),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    SectionHeader(stringResource(R.string.your_sleep_math))
    Group {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(stringResource(R.string.later_30), style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
                Text("≈ ${(-s.slope.mean).roundToInt()} ${stringResource(R.string.unit_min)}", style = MaterialTheme.typography.titleLarge, color = T.warm)
            }
            Text(stringResource(R.string.less_sleep_short), style = MaterialTheme.typography.bodySmall, color = T.secondary, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.End)
            VSpace(10.dp)
            Text(
                if (s.learnedNights >= 5) {
                    pluralStringResource(R.plurals.learned, s.learnedNights, s.learnedNights)
                } else {
                    stringResource(R.string.slope_prior)
                },
                style = MaterialTheme.typography.bodySmall,
                color = T.secondary,
            )
            s.personal?.let { p ->
                VSpace(16.dp)
                WakeRegularity(p)
            }
        }
    }
}

/** Weekday wake spread and the three Model B groups: the cost of 30 min later bedtime in each, the person's lit. */
@Composable
private fun WakeRegularity(p: PersonalSlope) {
    val app = LocalContext.current.applicationContext as Screen2SleepApp
    val groups = app.sleep.modelB.params.groups
    Row(verticalAlignment = Alignment.Bottom) {
        Text(stringResource(R.string.wake_regularity), style = MaterialTheme.typography.bodyLarge, color = T.label, modifier = Modifier.weight(1f))
        Text(
            if (p.wakeSdMin != null && p.weekdayMornings >= MIN_MORNINGS) {
                "±${p.wakeSdMin.roundToInt()} ${stringResource(R.string.unit_min)}"
            } else {
                stringResource(R.string.wake_mornings, p.weekdayMornings.coerceAtMost(MIN_MORNINGS), MIN_MORNINGS)
            },
            style = MaterialTheme.typography.titleLarge,
            color = T.label,
        )
    }
    VSpace(10.dp)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(T.fill).padding(3.dp)) {
        groups.forEach { g ->
            val on = g.name == p.group.name
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier =
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (on) T.card else androidx.compose.ui.graphics.Color.Transparent)
                        .padding(vertical = 8.dp),
            ) {
                Text(groupName(g.name), style = MaterialTheme.typography.labelMedium, color = if (on) T.label else T.secondary)
                Text(
                    "≈ ${(-g.beta).roundToInt()} ${stringResource(R.string.unit_min)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (on) T.warm else T.secondary,
                )
            }
        }
    }
    VSpace(6.dp)
    Text(stringResource(R.string.groups_caption), style = MaterialTheme.typography.bodySmall, color = T.secondary)
}

private const val MIN_MORNINGS = 5

@Composable
private fun groupName(name: String): String =
    stringResource(
        when (name) {
            "regular" -> R.string.group_regular
            "irregular" -> R.string.group_irregular
            else -> R.string.group_middle
        },
    )

@Composable
private fun categoryName(cat: String): String =
    stringResource(
        when (cat) {
            "social" -> R.string.cat_social
            "messaging" -> R.string.cat_messaging
            "calls" -> R.string.cat_calls
            "browser_search" -> R.string.cat_browser
            "email" -> R.string.cat_email
            "media" -> R.string.cat_media
            "rewards" -> R.string.cat_rewards
            "games" -> R.string.cat_games
            "shopping_finance" -> R.string.cat_shopping
            else -> R.string.cat_other
        },
    )
