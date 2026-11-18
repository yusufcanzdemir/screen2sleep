package com.screen2sleep.core.night

import com.screen2sleep.core.session.AppEvent
import com.screen2sleep.core.session.AppEventType

/** The app in the foreground right now, if its last event was an open with no close after it. */
data class RunningApp(
    val app: String,
    val sinceMs: Long,
)

object Foreground {
    fun running(
        events: List<AppEvent>,
        ignore: Set<String> = emptySet(),
    ): RunningApp? {
        val last = events.lastOrNull { it.type == AppEventType.OPENED || it.type == AppEventType.CLOSED } ?: return null
        if (last.type != AppEventType.OPENED || last.app in ignore) return null
        return RunningApp(last.app, last.timestampMs)
    }
}

enum class NudgeDecision {
    NOTIFY,
    OUTSIDE_WINDOW,
    SILENCED_TONIGHT,
    SESSION_MARKED_IMPORTANT,
    TOO_EARLY_IN_SESSION,
    NIGHTLY_CAP,
    ALREADY_SENT_THIS_SESSION,
    COOLDOWN,
    NO_BEDTIME_RISK,
    TOO_UNCERTAIN,
}

/** Thresholds are OPEN (pilot); the principles are the project's DECIDED decision rule. */
data class NudgeRules(
    val minElapsedMin: Double = 5.0,
    val maxPerNight: Int = 2,
    val cooldownMin: Double = 20.0,
    val maxRangeMin: Double = 60.0,
)

/** Everything the rule needs, in epoch ms. Predicted ends are absolute times for q25, q50 and q75. */
data class NudgeContext(
    val nowMs: Long,
    val eveningStartMs: Long,
    val bedtimeMs: Long,
    val sessionStartMs: Long,
    val endQ25Ms: Long,
    val endMedianMs: Long,
    val endQ75Ms: Long,
    val sentTonight: Int,
    val lastSentMs: Long?,
    val sentThisSession: Boolean,
    val silencedTonight: Boolean,
    val sessionImportant: Boolean,
)

object NudgePolicy {
    /**
     * Show a nudge only if every condition holds: inside the evening window and before bedtime, the session
     * has lasted long enough, the nightly cap and this session are not used up, the person has not silenced
     * tonight or marked the session important, the session will likely run past bedtime, and the range is
     * narrow enough to be worth saying. Otherwise stay silent.
     */
    fun decide(
        c: NudgeContext,
        rules: NudgeRules = NudgeRules(),
    ): NudgeDecision =
        when {
            c.nowMs < c.eveningStartMs || c.nowMs >= c.bedtimeMs -> NudgeDecision.OUTSIDE_WINDOW
            c.silencedTonight -> NudgeDecision.SILENCED_TONIGHT
            c.sessionImportant -> NudgeDecision.SESSION_MARKED_IMPORTANT
            (c.nowMs - c.sessionStartMs) / 60_000.0 < rules.minElapsedMin -> NudgeDecision.TOO_EARLY_IN_SESSION
            c.sentTonight >= rules.maxPerNight -> NudgeDecision.NIGHTLY_CAP
            c.sentThisSession -> NudgeDecision.ALREADY_SENT_THIS_SESSION
            c.lastSentMs != null && (c.nowMs - c.lastSentMs) / 60_000.0 < rules.cooldownMin -> NudgeDecision.COOLDOWN
            c.endMedianMs <= c.bedtimeMs -> NudgeDecision.NO_BEDTIME_RISK
            (c.endQ75Ms - c.endQ25Ms) / 60_000.0 > rules.maxRangeMin -> NudgeDecision.TOO_UNCERTAIN
            else -> NudgeDecision.NOTIFY
        }
}
