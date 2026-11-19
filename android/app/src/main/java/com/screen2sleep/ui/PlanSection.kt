package com.screen2sleep.ui

import com.screen2sleep.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.ui.theme.T

/** Monday … Sunday in the app language. */
private fun dayName(i: Int): String =
    java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
        .replaceFirstChar { it.uppercase(java.util.Locale.getDefault()) }

/**
 * The sleep plan: one bedtime and wake time for every night, or one pair per night of the week for people
 * without a fixed schedule. Used by onboarding and settings.
 */
@Composable
fun PlanSection(
    s: UserSettings,
    onChange: (UserSettings) -> Unit,
) {
    Segmented(listOf(stringResource(R.string.plan_same), stringResource(R.string.plan_per_day)), if (s.perDay) 1 else 0, { i ->
        val perDay = i == 1
        if (perDay == s.perDay) return@Segmented
        val customised = s.bedByDay.distinct().size > 1 || s.wakeByDay.distinct().size > 1
        onChange(
            if (perDay && !customised) {
                s.copy(perDay = true, bedByDay = List(7) { s.bedtimeMin }, wakeByDay = List(7) { s.wakeMin })
            } else {
                s.copy(perDay = perDay)
            },
        )
    })
    VSpace(10.dp)
    Group {
        if (!s.perDay) {
            Rows(
                { TimeRow(stringResource(R.string.bed), s.bedtimeMin, { onChange(s.copy(bedtimeMin = normalizeBedtime(it))) }, icon = Icons.MoonFilled) },
                { TimeRow(stringResource(R.string.wake), s.wakeMin, { onChange(s.copy(wakeMin = ((it % 1440) + 1440) % 1440)) }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
            )
        } else {
            Rows(
                *(0 until 7).map { i ->
                    @Composable {
                        ListRow(dayName(i)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TimePill(stringResource(R.string.plan_day_bed, dayName(i)), s.bedByDay[i], { m ->
                                    onChange(s.copy(bedByDay = s.bedByDay.toMutableList().also { it[i] = normalizeBedtime(m) }))
                                })
                                Text(
                                    "→",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = T.tertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(24.dp),
                                )
                                TimePill(stringResource(R.string.plan_day_wake, dayName(i)), s.wakeByDay[i], { m ->
                                    onChange(s.copy(wakeByDay = s.wakeByDay.toMutableList().also { it[i] = ((m % 1440) + 1440) % 1440 }))
                                })
                            }
                        }
                    }
                }.toTypedArray(),
            )
        }
    }
    SectionFooter(
        if (s.perDay) {
            stringResource(R.string.plan_per_day_footer)
        } else {
            stringResource(R.string.plan_same_footer, duration((((s.wakeMin + 1440 - s.bedtimeMin) % 1440) + 1440).rem(1440).toDouble()))
        },
    )
}
