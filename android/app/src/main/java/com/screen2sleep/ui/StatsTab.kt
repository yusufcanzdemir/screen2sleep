package com.screen2sleep.ui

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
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
    val days = PERIODS[period]
    val stats by produceState<Stats?>(null, settings, days) {
        value = null
        value = withContext(Dispatchers.IO) { app.sleep.stats(settings, days) }
    }

    LargeTitlePage(stringResource(R.string.tab_stats)) {
        Segmented(PERIODS.map { pluralStringResource(R.plurals.days, it, it) }, period, { period = it })
        VSpace(16.dp)
        val s = stats
        when {
            s == null -> VSpace(240.dp)
            s.nightsWithData == 0 -> Empty()
            else -> Content(s)
        }
    }
}

@Composable
private fun Empty() {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Mascot(Pose.FLOAT, 120.dp)
        VSpace(12.dp)
        Text(stringResource(R.string.stats_empty_title), style = MaterialTheme.typography.titleMedium, color = T.label)
        Text(
            stringResource(R.string.stats_empty_body),
            style = MaterialTheme.typography.bodyMedium,
            color = T.secondary,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Content(s: Stats) {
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
    SectionFooter(stringResource(R.string.bars_footer))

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
        }
    }
    SectionFooter(stringResource(R.string.not_medical))
}
