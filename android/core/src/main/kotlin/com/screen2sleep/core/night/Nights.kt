package com.screen2sleep.core.night

import com.screen2sleep.core.session.AppSession

/** App use after the target bedtime on one night: minutes per app inside [targetMs, windowEndMs). */
data class NightUse(
    val night: Long,
    val minutesPerApp: Map<String, Double>,
) {
    val totalMin: Double get() = minutesPerApp.values.sum()
}

/** How close the person stayed to their own bedtime lately; drawn as how deep Yunus swims. Not a score. */
enum class SeaDepth { DEEP, MID, SURFACE, UNKNOWN }

/** Thresholds are OPEN (pilot): median minutes of app use past the target bedtime over recent nights. */
data class DepthRules(
    val nights: Int = 7,
    val minNights: Int = 3,
    val deepMaxMin: Double = 5.0,
    val midMaxMin: Double = 20.0,
)

object Nights {
    /**
     * True if successful reads cover every moment of [fromMs, toMs). A night with a gap is missing data and
     * must be left out, never counted as zero use. [windows] are (start, end) of OK reads, in any order.
     */
    fun covered(
        windows: List<Pair<Long, Long>>,
        fromMs: Long,
        toMs: Long,
    ): Boolean {
        var reached = fromMs
        for ((start, end) in windows.sortedBy { it.first }) {
            if (start > reached) break
            reached = maxOf(reached, end)
            if (reached >= toMs) return true
        }
        return reached >= toMs
    }

    /**
     * Minutes each app was in the foreground between the target bedtime and the end of the night window.
     * Sessions that started before the bedtime count only for their part after it.
     */
    fun usePastBedtime(
        night: Long,
        sessions: List<AppSession>,
        targetMs: Long,
        windowEndMs: Long,
    ): NightUse {
        require(windowEndMs > targetMs) { "window must end after the target bedtime" }
        val perApp = HashMap<String, Double>()
        for (s in sessions) {
            val from = maxOf(s.startMs, targetMs)
            val to = minOf(s.endMs, windowEndMs)
            if (to > from) perApp.merge(s.app, (to - from) / 60_000.0, Double::plus)
        }
        return NightUse(night, perApp)
    }

    /**
     * Depth from the median of the latest nights that have data. Nights without usage data must be left out
     * by the caller, never passed in as zero use. Moves slowly on purpose: one late night does not change it.
     */
    fun depth(
        nights: List<NightUse>,
        rules: DepthRules = DepthRules(),
    ): SeaDepth {
        val recent = nights.sortedByDescending { it.night }.take(rules.nights)
        if (recent.size < rules.minNights) return SeaDepth.UNKNOWN
        val sorted = recent.map { it.totalMin }.sorted()
        val median =
            if (sorted.size % 2 == 1) {
                sorted[sorted.size / 2]
            } else {
                (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
            }
        return when {
            median <= rules.deepMaxMin -> SeaDepth.DEEP
            median <= rules.midMaxMin -> SeaDepth.MID
            else -> SeaDepth.SURFACE
        }
    }
}
