package com.screen2sleep.live

import android.content.Context
import com.screen2sleep.core.modela.FeatureBuilder
import com.screen2sleep.core.modela.ModelA
import com.screen2sleep.core.modela.ModelAParams
import com.screen2sleep.core.modela.PersonalState
import com.screen2sleep.core.modela.SessionRecord
import com.screen2sleep.core.modelb.SleepCost
import com.screen2sleep.core.night.Foreground
import com.screen2sleep.core.night.NudgeContext
import com.screen2sleep.core.night.NudgeDecision
import com.screen2sleep.core.night.NudgePolicy
import com.screen2sleep.core.session.AppEvent
import com.screen2sleep.core.session.AppSession
import com.screen2sleep.core.session.SessionBuilder
import com.screen2sleep.core.usage.toAppEvent
import com.screen2sleep.data.NudgeAction
import com.screen2sleep.data.NudgeDao
import com.screen2sleep.data.NudgeLog
import com.screen2sleep.data.UsageDao
import com.screen2sleep.settings.SettingsStore
import com.screen2sleep.settings.UserSettings
import com.screen2sleep.sleep.SleepRepository
import com.screen2sleep.ui.notificationsAllowed
import java.time.ZoneId

/** Model A's view of the session in the foreground, joined with Model B's sleep cost. Times in epoch ms. */
data class LivePrediction(
    val app: String,
    val label: String,
    val sessionStartMs: Long,
    val elapsedMin: Double,
    val endQ25Ms: Long,
    val endMedianMs: Long,
    val endQ75Ms: Long,
    val bedtimeMs: Long,
    val cost: SleepCost,
    /** Why Model A expects this session to go on, strongest first (at most two plus the personal one). */
    val reasons: List<Reason> = emptyList(),
) {
    fun remainingMin(nowMs: Long): Pair<Double, Double> =
        maxOf(0.0, (endQ25Ms - nowMs) / 60_000.0) to maxOf(0.0, (endQ75Ms - nowMs) / 60_000.0)
}

/** [inRange] of [checked] evening sessions ended inside the shown range; [medianErrorMin] from the median. */
data class Accuracy(
    val inRange: Int,
    val checked: Int,
    val medianErrorMin: Double,
)

/** The inputs that pushed this prediction longer, in words the person can check against their own night. */
enum class Reason {
    APP_HISTORY, // hist_app_mean_logD: your sessions in this app are usually long
    PAST_THIS_POINT, // hist_lm_logR: sessions that reach this point usually go on
    ALREADY_LONG, // log_elapsed_min
    APP_KIND, // category
    LATE_HOUR, // hour_sin + hour_cos
    BUSY_DAY, // log_use_today_min
    WEEKEND, // is_weekend
    PERSONAL, // theta < 1: your sessions run longer than the average person's
    ;

    companion object {
        private const val MIN_SHARE = 0.03

        fun from(
            shares: Map<String, Double>,
            theta: Double,
        ): List<Reason> {
            val byReason =
                mapOf(
                    APP_HISTORY to (shares["hist_app_mean_logD"] ?: 0.0),
                    PAST_THIS_POINT to (shares["hist_lm_logR"] ?: 0.0),
                    ALREADY_LONG to (shares["log_elapsed_min"] ?: 0.0),
                    APP_KIND to (shares["category"] ?: 0.0),
                    LATE_HOUR to (shares["hour_sin"] ?: 0.0) + (shares["hour_cos"] ?: 0.0),
                    BUSY_DAY to (shares["log_use_today_min"] ?: 0.0),
                    WEEKEND to (shares["is_weekend"] ?: 0.0),
                )
            val top = byReason.entries.filter { it.value >= MIN_SHARE }.sortedByDescending { it.value }.take(2).map { it.key }
            return if (theta < 0.95) top + PERSONAL else top
        }
    }
}

/**
 * Runs the two models on the phone: predicts the running session at its latest landmark, updates Model A's
 * personal offset from sessions that are over, and decides whether a reminder goes out. Nothing leaves the phone.
 */
class LivePredictor(
    private val context: Context,
    private val usageDao: UsageDao,
    private val nudgeDao: NudgeDao,
    private val arms: NightArms,
    private val settings: SettingsStore,
    private val sleep: SleepRepository,
    categories: AppCategories,
) {
    val modelA: ModelA by lazy {
        ModelA(ModelAParams.parse(context.assets.open("params/model_a.json").bufferedReader().readText()))
    }
    private val features = FeatureBuilder(ZoneId.systemDefault(), categories::of)
    private val ignored: Set<String> by lazy { sleep.systemApps }

    suspend fun load(
        nowMs: Long,
        historyMs: Long = HISTORY_MS,
    ): Pair<List<AppEvent>, List<AppSession>> {
        val events = usageDao.eventsBetween(nowMs - historyMs, nowMs + 1).mapNotNull { it.toRaw().toAppEvent() }
        return events to SessionBuilder.build(events)
    }

    fun record(s: AppSession) = SessionRecord(s.app, s.startMs, s.endMs, ended = !s.censored)

    /** Model A for [session] at landmark [t] from [history], with the current personal offset. */
    suspend fun predictAt(
        history: List<SessionRecord>,
        session: AppSession,
        t: Int,
    ): com.screen2sleep.core.modela.RemainingTime {
        val (n, e, _) = settings.modelAState()
        val others = history.filterNot { it.startMs == session.startMs && it.app == session.app }
        return modelA.predict(features.build(others, session.app, session.startMs, t), PersonalState(n, e))
    }

    fun category(app: String): String = categoryOf(app)

    /** Screen2Sleep itself, the launcher and the system UI: never predicted, never in the pilot sessions. */
    fun isIgnored(app: String): Boolean = app in ignored

    private val categoryOf = categories::of

    suspend fun current(
        s: UserSettings,
        nowMs: Long = System.currentTimeMillis(),
    ): LivePrediction? {
        val (events, sessions) = load(nowMs)
        val running = Foreground.running(events, ignored + s.excludedApps) ?: return null
        val session =
            sessions
                .filter { it.app == running.app && it.startMs <= running.sinceMs }
                .maxByOrNull { it.startMs } ?: return null
        val elapsed = (nowMs - session.startMs) / 60_000.0
        val t = FeatureBuilder.landmarkFor(elapsed) ?: return null
        val history = sessions.filter { it !== session }.map(::record)
        val input = features.build(history, session.app, session.startMs, t)
        val (n, e, _) = settings.modelAState()
        val state = PersonalState(n, e)
        val r = modelA.predict(input, state)
        val reasons = Reason.from(modelA.explain(input), modelA.theta(state))
        val base = session.startMs + t * 60_000L
        val q25 = base + (r.q25Min * 60_000).toLong()
        val q50 = base + (r.medianMin * 60_000).toLong()
        val q75 = base + (r.q75Min * 60_000).toLong()
        val tonight = sleep.eveningNight(nowMs)
        val bedtime = sleep.at(tonight, s.bedtimeFor(tonight))
        val slope = sleep.personalSlope(s).slope
        val cost =
            sleep.modelB.sleepCost(
                maxOf(0.0, (q25 - bedtime) / 60_000.0),
                maxOf(0.0, (q75 - bedtime) / 60_000.0),
                slope,
            )
        return LivePrediction(session.app, sleep.label(session.app), session.startMs, elapsed, q25, q50, q75, bedtime, cost, reasons)
    }

    /**
     * How often Model A's displayed range held, on evening sessions since [fromMs] that the phone saw end:
     * the prediction at the 5-minute landmark against the minutes the session really went on. The 25-75 % range
     * is meant to hold about half the time. Uses today's personal offset, so it is a check, not a strict test.
     */
    suspend fun accuracy(
        s: UserSettings,
        fromMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Accuracy? {
        val (_, sessions) = load(nowMs, historyMs = nowMs - fromMs + HISTORY_MS)
        val history = sessions.map(::record)
        val errors = ArrayList<Double>()
        var inRange = 0
        for (sess in sessions) {
            if (sess.startMs < fromMs || sess.censored || sess.durationMin <= LANDMARK) continue
            if (isIgnored(sess.app) || sess.app in s.excludedApps) continue
            val night = sleep.eveningNight(sess.startMs)
            val start = ((sess.startMs - sleep.at(night, 0)) / 60_000L).toInt()
            if (start < s.eveningStartFor(night) - 60 || start > s.bedtimeFor(night) + 120) continue
            val p = predictAt(history, sess, LANDMARK.toInt())
            val actual = sess.durationMin - LANDMARK
            if (actual in p.q25Min..p.q75Min) inRange++
            errors += kotlin.math.abs(actual - p.medianMin)
        }
        if (errors.size < MIN_CHECKED) return null
        errors.sort()
        return Accuracy(inRange, errors.size, errors[errors.size / 2])
    }

    /** Adds every session that is over and reached the update landmark to Model A's personal offset. */
    suspend fun updatePersonal(nowMs: Long = System.currentTimeMillis()) {
        val (_, sessions) = load(nowMs)
        val (n0, e0, applied) = settings.modelAState()
        val landmark = modelA.updateLandmarkMin
        val settled = nowMs - SETTLE_MS
        val due =
            sessions
                .filter { it.endMs in (applied + 1)..settled && it.durationMin > landmark }
                .sortedBy { it.endMs }
        if (due.isEmpty()) return
        var state = PersonalState(n0, e0)
        val history = sessions.map(::record)
        for (s in due) {
            val input = features.build(history, s.app, s.startMs, landmark.toInt())
            state = modelA.updatePersonal(state, modelA.scale(input), s.durationMin - landmark, ended = !s.censored)
        }
        settings.saveModelAState(state.nEvents, state.exposure, due.last().endMs)
    }

    /** One evening-mode tick: learn from finished sessions, predict the running one, maybe send one nudge. */
    suspend fun check(nowMs: Long = System.currentTimeMillis()): NudgeDecision? {
        val s = settings.current()
        // Randomized pilot: draw tonight's arm at the first evening tick, before anything about tonight's use
        // is known, so every night evening mode ran has an arm, with or without a reminder moment.
        val night = sleep.eveningNight(nowMs)
        val arm = arms.armFor(night, s, nowMs)
        updatePersonal(nowMs)
        val p = current(s, nowMs) ?: return null
        val tonight = nudgeDao.forNight(night)
        val decision =
            NudgePolicy.decide(
                NudgeContext(
                    nowMs = nowMs,
                    eveningStartMs = sleep.at(night, s.eveningStartFor(night)),
                    bedtimeMs = p.bedtimeMs,
                    sessionStartMs = p.sessionStartMs,
                    endQ25Ms = p.endQ25Ms,
                    endMedianMs = p.endMedianMs,
                    endQ75Ms = p.endQ75Ms,
                    sentTonight = tonight.size,
                    lastSentMs = tonight.lastOrNull()?.shownMs,
                    sentThisSession = tonight.any { it.sessionStartMs == p.sessionStartMs },
                    silencedTonight = tonight.any { it.action == NudgeAction.SILENCE },
                    sessionImportant =
                        tonight.any { it.sessionStartMs == p.sessionStartMs && it.action == NudgeAction.IMPORTANT },
                ),
            )
        if (decision == NudgeDecision.NOTIFY && s.notifications && notificationsAllowed(context)) {
            // Randomized pilot: on a reminders-off night the moment is logged exactly as on an on night (so the
            // nightly cap and cooldown run the same way) but nothing is shown.
            val delivered = arm?.remindersOn ?: true
            val (low, high) = p.remainingMin(nowMs)
            val id =
                nudgeDao.insert(
                    NudgeLog(
                        night = night,
                        shownMs = nowMs,
                        app = p.app,
                        sessionStartMs = p.sessionStartMs,
                        q25Min = low,
                        q50Min = maxOf(0.0, (p.endMedianMs - nowMs) / 60_000.0),
                        q75Min = high,
                        costLowMin = p.cost.lowMin,
                        costHighMin = p.cost.highMin,
                        delivered = delivered,
                    ),
                )
            if (delivered) Notifications.postNudge(context, id, p, nowMs)
        }
        return decision
    }

    companion object {
        private const val LANDMARK = 5.0
        private const val MIN_CHECKED = 3
        private const val HISTORY_MS = 14L * 24 * 3_600_000
        /** A session counts as over once nothing has extended it for this long (re-entry merge is 30 s). */
        private const val SETTLE_MS = 2 * 60_000L
    }
}
