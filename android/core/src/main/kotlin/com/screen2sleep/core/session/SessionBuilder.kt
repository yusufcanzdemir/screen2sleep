package com.screen2sleep.core.session

/** Platform-neutral foreground event; the Android layer maps UsageEvents onto these types. */
enum class AppEventType { OPENED, CLOSED, INTERACTION, BROKEN }

data class AppEvent(
    val timestampMs: Long,
    val app: String,
    val type: AppEventType,
)

/**
 * One app session after the merge rule. A censored session had no Closed event; its [endMs] is
 * the last time the app was known to be in the foreground.
 */
data class AppSession(
    val app: String,
    val startMs: Long,
    val endMs: Long,
    val censored: Boolean,
    val nParts: Int = 1,
) {
    val durationMs: Long get() = endMs - startMs
    val durationMin: Double get() = durationMs / 60_000.0
}

/** Rule values that may be tuned on pilot data (OPEN: screen-off and brief-switch handling). */
data class SessionRules(
    val mergeGapS: Int = 30,
)

/**
 * The LSApp session rules from ml/model_a/sessions.py, applied to one device's events.
 * Python pairs per (session_id, app); a device has no phone-session id, so pairing is per app.
 */
object SessionBuilder {
    fun build(
        events: List<AppEvent>,
        rules: SessionRules = SessionRules(),
    ): List<AppSession> =
        mergeReentries(pairEvents(dropConsecutiveDuplicates(events)), rules.mergeGapS)
            .sortedBy { it.startMs }

    /** Rule 1: drop an event only if it is identical to the event directly before it. */
    fun dropConsecutiveDuplicates(events: List<AppEvent>): List<AppEvent> =
        events.filterIndexed { i, e -> i == 0 || e != events[i - 1] }

    /**
     * Rules 2-3: an Opened with no open session starts one, an Opened while open is ignored and
     * the next Closed ends it. A session left open is censored at its last known event.
     */
    fun pairEvents(events: List<AppEvent>): List<AppSession> {
        val out = mutableListOf<AppSession>()
        val byApp = events.sortedWith(compareBy<AppEvent> { it.app }.thenBy { it.timestampMs })
        var app: String? = null
        var openStart: Long? = null
        var lastTs = 0L

        fun closeCensored() {
            openStart?.let { out += AppSession(app!!, it, lastTs, censored = true) }
            openStart = null
        }

        for (e in byApp) {
            if (e.app != app) {
                closeCensored()
                app = e.app
            }
            when (e.type) {
                AppEventType.OPENED -> {
                    if (openStart == null) openStart = e.timestampMs
                    lastTs = e.timestampMs
                }

                AppEventType.CLOSED -> {
                    openStart?.let { out += AppSession(e.app, it, e.timestampMs, censored = false) }
                    openStart = null
                }

                AppEventType.INTERACTION, AppEventType.BROKEN -> {
                    if (openStart != null) lastTs = e.timestampMs
                }
            }
        }
        closeCensored()
        return out
    }

    /** Rule 4: join sessions of the same app that restart within [gapS] seconds of the latest end so far. */
    fun mergeReentries(
        sessions: List<AppSession>,
        gapS: Int,
    ): List<AppSession> {
        val out = mutableListOf<AppSession>()
        val sorted = sessions.sortedWith(compareBy<AppSession> { it.app }.thenBy { it.startMs }.thenBy { it.endMs })
        for (s in sorted) {
            val last = out.lastOrNull()
            if (last != null && last.app == s.app && s.startMs - last.endMs <= gapS * 1000L) {
                // The merged session keeps the censoring of the part that ends last (first one on ties).
                val takesNew = s.endMs > last.endMs
                out[out.lastIndex] =
                    last.copy(
                        endMs = maxOf(last.endMs, s.endMs),
                        censored = if (takesNew) s.censored else last.censored,
                        nParts = last.nParts + 1,
                    )
            } else {
                out += s
            }
        }
        return out
    }
}
