package com.screen2sleep.core.modela

import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** One app session the phone has seen; [ended] = false when it was never seen to close (censored). */
data class SessionRecord(
    val app: String,
    val startMs: Long,
    val endMs: Long,
    val ended: Boolean,
) {
    val durationMin: Double get() = (endMs - startMs) / 60_000.0
}

/**
 * Model A features for a session of [app] that started at startMs, at landmark t minutes, exactly as
 * ml/model_a/features.py computes them (checked by parity/model_a_feature_cases.json). [history] may hold
 * any sessions; each feature uses only what was known at the session start or at the prediction moment.
 * A history feature with nothing to go on is null, and the model fills it from feature_spec.
 */
class FeatureBuilder(
    private val zone: ZoneId,
    private val category: (String) -> String,
) {
    fun build(
        history: List<SessionRecord>,
        app: String,
        startMs: Long,
        t: Int,
    ): ModelAInput {
        val momentMs = startMs + t * 60_000L
        val earlier = history.filter { it.startMs < startMs }

        val prevEnd = earlier.maxOfOrNull { it.endMs }
        val gapMin = prevEnd?.let { max(0.0, (startMs - it) / 60_000.0) }

        val sameApp = earlier.filter { it.app == app && it.ended }
        val appMeanLogD = if (sameApp.isEmpty()) null else sameApp.map { ln1p((it.endMs - it.startMs) / 1000.0) }.average()

        val day = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDate()
        val useTodayMin =
            earlier
                .filter { Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() == day }
                .sumOf { (min(it.endMs, startMs) - it.startMs) / 60_000.0 }

        val landmark =
            history.filter { it.ended && it.durationMin > t && it.endMs < momentMs }
        val lmLogR = if (landmark.isEmpty()) null else landmark.map { ln(it.durationMin - t) }.average()

        val moment = Instant.ofEpochMilli(momentMs).atZone(zone)
        val hour = moment.hour + moment.minute / 60.0
        val weekend = moment.dayOfWeek == DayOfWeek.SATURDAY || moment.dayOfWeek == DayOfWeek.SUNDAY

        return ModelAInput(
            values =
                mapOf(
                    "log_elapsed_min" to ln(t.toDouble()),
                    "hour_sin" to sin(2 * PI * hour / 24),
                    "hour_cos" to cos(2 * PI * hour / 24),
                    "log_use_today_min" to ln1p(useTodayMin),
                    "log_gap_prev_min" to gapMin?.let { ln1p(it) },
                    "hist_log_n" to ln1p(earlier.size.toDouble()),
                    "hist_app_mean_logD" to appMeanLogD,
                    "hist_lm_logR" to lmLogR,
                    "is_weekend" to if (weekend) 1.0 else 0.0,
                ),
            categories = mapOf("category" to category(app)),
        )
    }

    companion object {
        val LANDMARKS_MIN = listOf(5, 10, 15, 20, 30)

        /** The latest landmark the session has passed, or null before the first one. */
        fun landmarkFor(elapsedMin: Double): Int? = LANDMARKS_MIN.lastOrNull { it <= elapsedMin }
    }
}
