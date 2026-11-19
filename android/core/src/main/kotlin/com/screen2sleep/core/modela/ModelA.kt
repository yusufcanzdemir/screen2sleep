package com.screen2sleep.core.modela

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow

/**
 * Raw (unstandardised) Model A inputs at the prediction moment, keyed by feature_spec name.
 * [values] holds numeric and binary features; a numeric value may be null when history is missing.
 * [categories] holds the level of each one-hot feature, e.g. "category" -> "social".
 */
data class ModelAInput(
    val values: Map<String, Double?>,
    val categories: Map<String, String>,
)

/** Remaining session time in minutes: median and the displayed 25-75% range. */
data class RemainingTime(
    val q25Min: Double,
    val medianMin: Double,
    val q75Min: Double,
)

/**
 * The two numbers the phone keeps per user for the personal offset. Both start at 0, so a new
 * user has theta = 1 and gets the population prediction.
 */
data class PersonalState(
    val nEvents: Double = 0.0,
    val exposure: Double = 0.0,
) {
    init {
        require(nEvents >= 0.0 && exposure >= 0.0) { "Personal state must be non-negative: $this" }
    }

    companion object {
        val NEW = PersonalState()
    }
}

/**
 * Weibull AFT runtime with a gamma-frailty personal offset, identical to the Python export:
 * lambda = exp(intercept + sum(coef * z)), rho = exp(rho_log),
 * theta = (a + n_events) / (a + exposure), r_q = lambda * (-ln(1 - q) / theta)^(1 / rho).
 * The model predicts remaining time directly at a landmark, so r_q is not conditioned on elapsed time.
 */
class ModelA(
    val params: ModelAParams,
) {
    private val rho = exp(params.rhoLog)

    val minElapsedMin: Double get() = params.minElapsedMin

    /** Elapsed minute at which a session's outcome updates the personal state. */
    val updateLandmarkMin: Double get() = params.personal.updateLandmarkMin

    fun scale(input: ModelAInput): Double {
        var linear = params.lambdaCoef.getValue("intercept")
        for (spec in params.featureSpec) {
            linear +=
                when (spec) {
                    is FeatureSpec.Numeric -> {
                        val x =
                            input.values[spec.name] ?: spec.fill
                                ?: throw IllegalArgumentException("Missing required feature ${spec.name}")
                        params.lambdaCoef.getValue(spec.name) * (x - spec.mean) / spec.std
                    }

                    is FeatureSpec.Binary -> {
                        val x =
                            input.values[spec.name]
                                ?: throw IllegalArgumentException("Missing required feature ${spec.name}")
                        require(x == 0.0 || x == 1.0) { "Binary feature ${spec.name} is $x" }
                        params.lambdaCoef.getValue(spec.name) * x
                    }

                    is FeatureSpec.OneHot -> {
                        val level =
                            input.categories[spec.name]
                                ?: throw IllegalArgumentException("Missing required feature ${spec.name}")
                        when (level) {
                            spec.reference -> 0.0
                            in spec.levels -> params.lambdaCoef.getValue(spec.prefix + level)
                            else -> throw IllegalArgumentException("Unknown ${spec.name} level '$level'")
                        }
                    }
                }
        }
        return exp(linear)
    }

    /**
     * Why the prediction is what it is: each input's share of ln(λ) beyond the intercept, keyed by
     * feature_spec name (a one-hot feature under its own name). Positive = the session is expected to last
     * longer. The shares add up to ln(scale(input)) − intercept.
     */
    fun explain(input: ModelAInput): Map<String, Double> {
        val out = LinkedHashMap<String, Double>()
        for (spec in params.featureSpec) {
            out[spec.name] =
                when (spec) {
                    is FeatureSpec.Numeric -> {
                        val x = input.values[spec.name] ?: spec.fill ?: throw IllegalArgumentException("Missing required feature ${spec.name}")
                        params.lambdaCoef.getValue(spec.name) * (x - spec.mean) / spec.std
                    }
                    is FeatureSpec.Binary -> params.lambdaCoef.getValue(spec.name) * (input.values[spec.name] ?: 0.0)
                    is FeatureSpec.OneHot -> {
                        val level = input.categories[spec.name]
                        if (level == null || level == spec.reference) 0.0 else params.lambdaCoef[spec.prefix + level] ?: 0.0
                    }
                }
        }
        return out
    }

    /** theta < 1: this user's sessions run longer than the population model expects. */
    fun theta(state: PersonalState): Double {
        val a = params.personal.priorShape
        return (a + state.nEvents) / (a + state.exposure)
    }

    /**
     * Adds one finished session to the personal state. [scaleAtLandmark] is [scale] computed at the
     * update landmark, [remainingMin] the minutes the session lasted after it. A session the phone
     * did not see end ([ended] = false) is censored and adds exposure only.
     */
    fun updatePersonal(
        state: PersonalState,
        scaleAtLandmark: Double,
        remainingMin: Double,
        ended: Boolean,
    ): PersonalState {
        require(scaleAtLandmark > 0.0) { "scale must be > 0, got $scaleAtLandmark" }
        require(remainingMin >= 0.0) { "remainingMin must be >= 0, got $remainingMin" }
        return PersonalState(
            nEvents = state.nEvents + if (ended) 1.0 else 0.0,
            exposure = state.exposure + (remainingMin / scaleAtLandmark).pow(rho),
        )
    }

    fun quantile(
        input: ModelAInput,
        q: Double,
        state: PersonalState = PersonalState.NEW,
    ): Double {
        require(q > 0.0 && q < 1.0) { "q must be in (0, 1), got $q" }
        return quantileFromScale(scale(input), q, theta(state))
    }

    fun predict(
        input: ModelAInput,
        state: PersonalState = PersonalState.NEW,
    ): RemainingTime {
        val lambda = scale(input)
        val th = theta(state)
        return RemainingTime(
            q25Min = quantileFromScale(lambda, 0.25, th),
            medianMin = quantileFromScale(lambda, 0.5, th),
            q75Min = quantileFromScale(lambda, 0.75, th),
        )
    }

    private fun quantileFromScale(
        lambda: Double,
        q: Double,
        theta: Double,
    ): Double = lambda * (-ln(1.0 - q) / theta).pow(1.0 / rho)
}
