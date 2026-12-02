package com.screen2sleep.pilot

import com.screen2sleep.R
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.usage.UsageEventTypes
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

/**
 * "Download my data": everything Screen2Sleep keeps about the person, as plain CSV files in one ZIP, for the
 * person themself (the KVKK right of access). Unlike the pilot export it is not pseudonymised: real dates and
 * app names, because it is their own record. It is written only where they choose; nothing is sent anywhere.
 */
class MyDataExport(
    private val app: Screen2SleepApp,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun write(out: OutputStream) {
        val s = app.settings.current()
        val sleep = app.sleep
        val days = s.retentionDays
        val stats = sleep.stats(s, days)
        val diary = app.database.diaryDao().all()
        val nudges = app.database.nudgeDao().since(0)
        val events = app.database.usageDao().eventsBetween(0, System.currentTimeMillis())

        ZipOutputStream(out).use { zip ->
            fun file(
                name: String,
                text: String,
            ) {
                zip.putNextEntry(ZipEntry(name))
                // BOM so spreadsheet apps read Turkish characters correctly.
                zip.write(("﻿" + text).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            file("README.txt", app.getString(R.string.mydata_readme, days))

            file(
                "nights.csv",
                csv(
                    listOf("date", "use_past_bedtime_min", "target_bedtime", "bedtime", "wake", "asleep_min", "screen_ring", "bedtime_ring", "wake_ring"),
                    stats.nights.zip(stats.rings.marks).map { (n, m) ->
                        listOf(
                            date(n.night),
                            n.pastMin?.roundToInt()?.toString(),
                            clock(s.bedtimeFor(n.night)),
                            n.bedMin?.let(::clock),
                            n.wakeMin?.let(::clock),
                            n.asleepMin?.roundToInt()?.toString(),
                            mark(m.screen),
                            mark(m.bed),
                            mark(m.wake),
                        )
                    },
                ),
            )

            file(
                "diary.csv",
                csv(
                    listOf("date", "planned_bedtime", "in_bed", "lights_off", "minutes_to_fall_asleep", "awakenings", "wake", "quality_1_5", "saved_at"),
                    diary.map { d ->
                        listOf(date(d.night), d.plannedMin?.let(::clock), clock(d.inBedMin), clock(d.trySleepMin), d.latencyMin.toString(), d.awakenings.toString(), clock(d.wakeMin), d.quality.toString(), time(d.savedAtMs))
                    },
                ),
            )

            file(
                "reminders.csv",
                csv(
                    listOf("shown_at", "app", "predicted_minutes_left_q25", "q50", "q75", "your_answer", "useful", "shown"),
                    nudges.map { n ->
                        listOf(
                            time(n.shownMs),
                            sleep.label(n.app),
                            n.q25Min.roundToInt().toString(),
                            n.q50Min.roundToInt().toString(),
                            n.q75Min.roundToInt().toString(),
                            n.action,
                            n.useful?.toString(),
                            n.delivered.toString(),
                        )
                    },
                ),
            )

            file(
                "app_usage_events.csv",
                csv(
                    listOf("time", "app", "package", "event"),
                    events.map { e -> listOf(time(e.timestampMs), sleep.label(e.packageName), e.packageName, eventName(e.eventType)) },
                ),
            )
        }
    }

    private fun date(night: Long) = LocalDate.ofEpochDay(night).toString()

    private fun time(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDateTime().withNano(0).toString().replace('T', ' ')

    /** Minutes after 00:00 of the evening, as a clock time ("01:15" for 1515). */
    private fun clock(min: Int): String {
        val m = ((min % 1440) + 1440) % 1440
        return "%02d:%02d".format(m / 60, m % 60)
    }

    private fun mark(b: Boolean?) =
        when (b) {
            true -> "held"
            false -> "missed"
            null -> ""
        }

    private fun eventName(type: Int) =
        when (type) {
            UsageEventTypes.ACTIVITY_RESUMED -> "opened"
            UsageEventTypes.ACTIVITY_PAUSED -> "closed"
            UsageEventTypes.SCREEN_INTERACTIVE -> "screen_on"
            UsageEventTypes.SCREEN_NON_INTERACTIVE -> "screen_off"
            UsageEventTypes.KEYGUARD_SHOWN -> "locked"
            UsageEventTypes.KEYGUARD_HIDDEN -> "unlocked"
            UsageEventTypes.DEVICE_SHUTDOWN -> "shutdown"
            UsageEventTypes.DEVICE_STARTUP -> "startup"
            else -> "type_$type"
        }

    companion object {
        /** RFC 4180 CSV: fields with a comma, quote or line break are quoted; empty for null. */
        fun csv(
            header: List<String>,
            rows: List<List<String?>>,
        ): String =
            buildString {
                (listOf(header) + rows).forEach { row ->
                    append(row.joinToString(",") { f -> field(f ?: "") })
                    append("\r\n")
                }
            }

        private fun field(f: String) = if (f.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + f.replace("\"", "\"\"") + "\"" else f
    }
}
