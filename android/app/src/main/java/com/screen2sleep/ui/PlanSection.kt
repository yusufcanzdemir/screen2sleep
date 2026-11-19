package com.screen2sleep.ui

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

private val DAYS = listOf("Pazartesi", "Salı", "Çarşamba", "Perşembe", "Cuma", "Cumartesi", "Pazar")

/**
 * The sleep plan: one bedtime and wake time for every night, or one pair per night of the week for people
 * without a fixed schedule. Used by onboarding and settings.
 */
@Composable
fun PlanSection(
    s: UserSettings,
    onChange: (UserSettings) -> Unit,
) {
    Segmented(listOf("Her gün aynı", "Güne göre"), if (s.perDay) 1 else 0, { i ->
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
                { TimeRow("Yatış", s.bedtimeMin, { onChange(s.copy(bedtimeMin = normalizeBedtime(it))) }, icon = Icons.MoonFilled) },
                { TimeRow("Kalkış", s.wakeMin, { onChange(s.copy(wakeMin = ((it % 1440) + 1440) % 1440)) }, icon = Icons.Clock, iconTint = Color(0xFFFF9F0A)) },
            )
        } else {
            Rows(
                *DAYS.indices.map { i ->
                    @Composable {
                        ListRow(DAYS[i]) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TimePill("${DAYS[i]} yatış", s.bedByDay[i], { m ->
                                    onChange(s.copy(bedByDay = s.bedByDay.toMutableList().also { it[i] = normalizeBedtime(m) }))
                                })
                                Text(
                                    "→",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = T.tertiary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(24.dp),
                                )
                                TimePill("${DAYS[i]} gecesinden sonra kalkış", s.wakeByDay[i], { m ->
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
            "Her satır o gecedir: yatış o akşam, kalkış ertesi sabah."
        } else {
            "Uyku fırsatı ${duration((((s.wakeMin + 1440 - s.bedtimeMin) % 1440) + 1440).rem(1440).toDouble())}. " +
                "Düzensizse \"Güne göre\"yi seç."
        },
    )
}
