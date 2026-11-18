package com.screen2sleep.core.night

import java.time.Instant
import java.time.ZoneId

/** One sleep session from a watch or band (via Health Connect); [awakeMs] = time marked awake or out of bed. */
data class SleepRecord(
    val startMs: Long,
    val endMs: Long,
    val awakeMs: Long = 0,
)

/**
 * A night measured by a wearable, in the units Model B uses: [night] is the epoch day of the evening, the times
 * are minutes after 00:00 of that evening (01:00 the next morning = 1500), [asleepMin] excludes awake time.
 */
data class MeasuredNight(
    val night: Long,
    val bedMin: Int,
    val wakeMin: Int,
    val asleepMin: Double,
)

object MeasuredSleep {
    /**
     * The main sleep of each night: sessions are given to the evening they started in (a start before noon
     * belongs to the evening before), and only the longest one per night counts, so naps are left out,
     * as GLOBEM's "main" sleep features do.
     */
    fun mainNights(
        records: List<SleepRecord>,
        zone: ZoneId,
    ): List<MeasuredNight> =
        records
            .filter { it.endMs > it.startMs }
            .groupBy { nightOf(it.startMs, zone) }
            .map { (night, rs) ->
                val main = rs.maxBy { it.endMs - it.startMs }
                val midnight =
                    java.time.LocalDate
                        .ofEpochDay(night)
                        .atStartOfDay(zone)
                        .toInstant()
                        .toEpochMilli()
                MeasuredNight(
                    night = night,
                    bedMin = ((main.startMs - midnight) / 60_000L).toInt(),
                    wakeMin = ((main.endMs - midnight) / 60_000L).toInt(),
                    asleepMin = (main.endMs - main.startMs - main.awakeMs) / 60_000.0,
                )
            }.sortedBy { it.night }

    fun nightOf(
        ms: Long,
        zone: ZoneId,
    ): Long {
        val t = Instant.ofEpochMilli(ms).atZone(zone)
        val day = t.toLocalDate().toEpochDay()
        return if (t.hour < 12) day - 1 else day
    }
}
