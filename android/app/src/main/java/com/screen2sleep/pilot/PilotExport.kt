package com.screen2sleep.pilot

import com.screen2sleep.BuildConfig
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.core.night.MeasuredSleep
import com.screen2sleep.core.session.AppSession
import com.screen2sleep.data.NudgeLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.ZoneId
import kotlin.math.round

/**
 * The pilot export: started by the person, under the written consent, pseudonymised.
 * - No name, account, device id or dates: a participant code from the team, day numbers from 0, and
 *   minutes after midnight.
 * - Apps only as their Model A category, never the package name.
 * - Only what the pilot metrics need: nightly use past bedtime, the evening nudges and what followed them,
 *   evening sessions with Model A's prediction at 5 min (interval coverage), diaries, watch nights and the
 *   missing-data log. No screen content exists to export.
 */
class PilotExport(
    private val app: Screen2SleepApp,
    private val zone: ZoneId = ZoneId.systemDefault(),
) {
    suspend fun build(participantCode: String): String {
        val now = System.currentTimeMillis()
        val s = app.settings.current()
        val live = app.live
        val sleep = app.sleep
        val (_, sessions) = live.load(now, historyMs = 120L * 86_400_000)
        val history = sessions.map(live::record)
        val nights = sleep.recentNights(s, count = 120)
        val nudges = app.database.nudgeDao().since(0)
        val diary = app.database.diaryDao().all()
        val arms = app.database.nightArmDao().all()
        val watch = sleep.watchNights(s, days = 120)
        val logs = app.database.usageDao().allLogs()

        val firstNight =
            listOfNotNull(
                sessions.minOfOrNull { MeasuredSleep.nightOf(it.startMs, zone) },
                diary.minOfOrNull { it.night },
                nudges.minOfOrNull { it.night },
                arms.minOfOrNull { it.night },
            ).minOrNull() ?: sleep.today()
        fun day(night: Long) = night - firstNight
        fun minOfDay(ms: Long): Int {
            val t = Instant.ofEpochMilli(ms).atZone(zone)
            return t.hour * 60 + t.minute
        }

        val out =
            buildJsonObject {
                putJsonObject("meta") {
                    put("participant", participantCode)
                    put("app_version", BuildConfig.VERSION_NAME)
                    put("model_a", live.modelA.params.created)
                    put("model_b", sleep.modelB.params.created)
                    put("export_day", day(sleep.today()))
                    put("utc_offset_min", zone.rules.getOffset(Instant.ofEpochMilli(now)).totalSeconds / 60)
                    put("bedtime_min", s.bedtimeMin)
                    put("wake_min", s.wakeMin)
                    put("fixed_weekday_wake", s.fixedWeekdayWake)
                    put("plan_per_day", s.perDay)
                    put("evening_mode_min", s.eveningModeMin)
                    put("watch_sleep", s.healthConnect)
                    put("excluded_app_count", s.excludedApps.size)
                    put("retention_days", s.retentionDays)
                    put("randomized_reminders", s.randomizedReminders)
                }
                // Randomized pilot: one row per night evening mode ran while it was on. Outcome per night =
                // diary lights_off_min (or watch bed_min) minus planned_bed_min, compared within person by arm.
                putJsonArray("night_arms") {
                    arms.forEach {
                        addJsonObject {
                            put("day", day(it.night))
                            put("reminders_on", it.remindersOn)
                            put("planned_bed_min", it.plannedBedMin)
                            put("drawn_min", minOfDay(it.assignedMs).let { m -> if (m < 12 * 60) m + 1440 else m })
                        }
                    }
                }
                putJsonArray("nights") {
                    nights.forEach { n ->
                        addJsonObject {
                            put("day", day(n.night))
                            put("min_past_bedtime", r1(n.totalMin))
                            putJsonObject("by_category") {
                                n.minutesPerApp.entries
                                    .groupBy({ live.category(it.key) }, { it.value })
                                    .forEach { (cat, m) -> put(cat, r1(m.sum())) }
                            }
                        }
                    }
                }
                put("nudges", nudgesJson(nudges, sessions, ::day, s::bedtimeFor))
                putJsonArray("evening_sessions") {
                    for (sess in sessions) {
                        if (sess.durationMin <= 5.0 || live.isIgnored(sess.app) || sess.app in s.excludedApps) continue
                        val night = MeasuredSleep.nightOf(sess.startMs, zone)
                        val start = minOfDay(sess.startMs).let { if (it < 12 * 60) it + 1440 else it }
                        if (start < s.eveningStartFor(night) - 60 || start > s.bedtimeFor(night) + 120) continue
                        val p = live.predictAt(history, sess, 5)
                        addJsonObject {
                            put("day", day(night))
                            put("start_min", start)
                            put("category", live.category(sess.app))
                            put("duration_min", r1(sess.durationMin))
                            put("seen_to_end", !sess.censored)
                            put("pred5_q25", r1(p.q25Min))
                            put("pred5_q50", r1(p.medianMin))
                            put("pred5_q75", r1(p.q75Min))
                        }
                    }
                }
                putJsonArray("diary") {
                    diary.forEach {
                        addJsonObject {
                            put("day", day(it.night))
                            put("in_bed_min", it.inBedMin)
                            put("try_sleep_min", it.trySleepMin)
                            put("lights_off_min", it.trySleepMin)
                            it.plannedMin?.let { m -> put("planned_min", m) }
                            put("latency_min", it.latencyMin)
                            put("awakenings", it.awakenings)
                            put("wake_min", it.wakeMin)
                            put("quality", it.quality)
                        }
                    }
                }
                putJsonArray("watch_nights") {
                    watch.forEach {
                        addJsonObject {
                            put("day", day(it.night))
                            put("bed_min", it.bedMin)
                            put("wake_min", it.wakeMin)
                            put("asleep_min", r1(it.asleepMin))
                        }
                    }
                }
                // Crashes on this phone: exception types and code lines only, no messages or dates.
                putJsonArray("crashes") { CrashLog.read(app).forEach { add(it) } }
                putJsonObject("reads") {
                    logs.groupBy { it.status }.forEach { (status, ls) ->
                        putJsonObject(status.lowercase()) {
                            put("count", ls.size)
                            put("minutes", r1(ls.sumOf { (it.windowEndMs - it.windowStartMs) / 60_000.0 }))
                        }
                    }
                }
            }
        return Json { prettyPrint = true }.encodeToString(JsonObject.serializer(), out)
    }

    /** Each nudge, what the person tapped, and whether the session ended soon after (pilot metrics). */
    private fun nudgesJson(
        nudges: List<NudgeLog>,
        sessions: List<AppSession>,
        day: (Long) -> Long,
        bedtimeFor: (Long) -> Int,
    ): JsonArray =
        buildJsonArray {
            nudges.forEach { n ->
                val session = sessions.firstOrNull { it.app == n.app && it.startMs == n.sessionStartMs }
                val endedAfter = session?.takeIf { !it.censored }?.let { (it.endMs - n.shownMs) / 60_000.0 }
                val reopened =
                    session != null &&
                        sessions.any { it.app == n.app && it.startMs > session.endMs && it.startMs - session.endMs <= 10 * 60_000L }
                addJsonObject {
                    put("day", day(n.night))
                    put("shown_min_before_bedtime", r1(bedtimeFor(n.night) - minutesAfterEvening(n.night, n.shownMs)))
                    put("category", app.live.category(n.app))
                    put("q25_min", r1(n.q25Min))
                    put("q50_min", r1(n.q50Min))
                    put("q75_min", r1(n.q75Min))
                    put("cost_low_min", r1(n.costLowMin))
                    put("cost_high_min", r1(n.costHighMin))
                    put("delivered", n.delivered)
                    put("action", n.action ?: "NONE")
                    n.useful?.let { put("useful", it) }
                    n.actionMs?.let { put("action_after_min", r1((it - n.shownMs) / 60_000.0)) }
                    endedAfter?.let { put("session_ended_after_min", r1(it)) }
                    put("reopened_within_10min", reopened)
                }
            }
        }

    private fun minutesAfterEvening(
        night: Long,
        ms: Long,
    ): Double = (ms - app.sleep.at(night, 0)) / 60_000.0

    private fun r1(x: Double) = round(x * 10) / 10
}
