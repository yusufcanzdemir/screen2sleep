package com.screen2sleep.pilot

import com.screen2sleep.BuildConfig
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.usage.RawUsageEvent
import com.screen2sleep.core.usage.ReadLog
import com.screen2sleep.core.usage.ReadStatus
import com.screen2sleep.core.usage.StoredUsageEvent
import com.screen2sleep.core.usage.UsageEventTypes
import com.screen2sleep.data.DiaryEntry
import com.screen2sleep.data.NudgeAction
import com.screen2sleep.data.NudgeLog
import com.screen2sleep.data.ReadLogEntity
import com.screen2sleep.data.UsageEventEntity
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.random.Random

/**
 * Debug builds only: fills the last 30 nights with invented but plausible data so every screen can be seen
 * without weeks of real use. Never compiled into a release path (guarded by BuildConfig.DEBUG) and removed by
 * "Tüm verilerimi sil". It must never be used for pilot results.
 */
object DemoData {
    private val APPS =
        listOf(
            "com.instagram.android" to 0.34,
            "com.zhiliaoapp.musically" to 0.30,
            "com.google.android.youtube" to 0.18,
            "com.whatsapp" to 0.12,
            "com.twitter.android" to 0.06,
        )

    suspend fun fill(
        app: Screen2SleepApp,
        nights: Int = 30,
    ) {
        if (!BuildConfig.DEBUG) return
        val s = app.settings.current()
        val sleep = app.sleep
        val rnd = Random(19)
        val today = sleep.today()
        val events = mutableListOf<StoredUsageEvent>()
        val diaries = mutableListOf<DiaryEntry>()
        val nudges = mutableListOf<NudgeLog>()

        for (night in today - nights until today) {
            val weekend = LocalDate.ofEpochDay(night + 1).dayOfWeek in setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            val recent = night >= today - 7
            val bed = s.bedtimeFor(night)
            // Minutes past bedtime this night: later on weekends, better in the last week.
            val base = if (weekend) 28.0 else 14.0
            val past = (base * (if (recent) 0.55 else 1.0) + rnd.nextDouble(-10.0, 12.0)).coerceAtLeast(0.0).let { if (rnd.nextDouble() < 0.25) 0.0 else it }
            // Evening sessions from 2 h before bedtime until bedtime + past.
            var t = sleep.at(night, bed - 120)
            val end = sleep.at(night, bed) + (past * 60_000).toLong()
            var lastNudgeSession: Pair<String, Long>? = null
            while (t < end) {
                val pkg = pick(rnd)
                val len = (rnd.nextDouble(1.5, 14.0) * 60_000).toLong()
                val stop = minOf(t + len, end)
                events += ev(t, pkg, UsageEventTypes.ACTIVITY_RESUMED)
                events += ev(stop, pkg, UsageEventTypes.ACTIVITY_PAUSED)
                if (stop - t > 6 * 60_000 && stop > sleep.at(night, bed)) lastNudgeSession = pkg to t
                t = stop + (rnd.nextDouble(0.5, 4.0) * 60_000).toLong()
            }
            // A morning unlock that roughly follows the wake time.
            val wake = s.wakeFor(night) + 1440 + rnd.nextInt(-20, 35)
            val morning = sleep.at(night, wake)
            events += ev(morning, "com.whatsapp", UsageEventTypes.ACTIVITY_RESUMED)
            events += ev(morning + 90_000, "com.whatsapp", UsageEventTypes.ACTIVITY_PAUSED)

            if (rnd.nextDouble() < 0.8) {
                val inBed = bed + past.toInt() + rnd.nextInt(2, 12)
                val latency = listOf(8, 8, 22, 45).random(rnd)
                diaries +=
                    DiaryEntry(
                        night = night,
                        inBedMin = inBed,
                        trySleepMin = inBed + rnd.nextInt(0, 6),
                        latencyMin = latency,
                        awakenings = rnd.nextInt(0, 3),
                        wakeMin = wake,
                        quality = if (past > 20) rnd.nextInt(2, 4) else rnd.nextInt(3, 6),
                        savedAtMs = morning + 30 * 60_000,
                        plannedMin = bed,
                    )
            }
            lastNudgeSession?.takeIf { past > 12 }?.let { (pkg, start) ->
                val shown = sleep.at(night, bed - 6)
                nudges +=
                    NudgeLog(
                        night = night,
                        shownMs = shown,
                        app = pkg,
                        sessionStartMs = start,
                        q25Min = 6.0,
                        q50Min = 14.0,
                        q75Min = 27.0,
                        costLowMin = 2.0,
                        costHighMin = 11.0,
                        action = listOf(NudgeAction.OK, NudgeAction.OK, NudgeAction.SILENCE, null).random(rnd),
                        actionMs = shown + 40_000,
                    )
            }
        }
        val from = sleep.at(today - nights - 1, 12 * 60)
        val now = System.currentTimeMillis()
        val db = app.database
        db.usageDao().saveRead(
            events.filter { it.event.timestampMs < now }.map(UsageEventEntity::from),
            listOf(ReadLogEntity.from(ReadLog(now, from, now, ReadStatus.OK, events.size, "demo data"))),
        )
        diaries.forEach { db.diaryDao().save(it) }
        nudges.forEach { db.nudgeDao().insert(it) }
    }

    private fun pick(rnd: Random): String {
        var r = rnd.nextDouble()
        for ((pkg, w) in APPS) {
            r -= w
            if (r <= 0) return pkg
        }
        return APPS.first().first
    }

    private fun ev(
        ms: Long,
        pkg: String,
        type: Int,
    ) = StoredUsageEvent(RawUsageEvent(ms, pkg, type), 0)
}
