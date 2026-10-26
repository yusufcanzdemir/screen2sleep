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
 * Weibull AFT runtime, identical to the Python export:
 * lambda = exp(intercept + sum(coef * z)), rho = exp(rho_log), r_q = lambda * (-ln(1 - q))^(1 / rho).
 * The model predicts remaining time directly at a landmark, so r_q is not conditioned on elapsed time.
 */
class ModelA(
    val params: ModelAParams,
) {
    private val rho = exp(params.rhoLog)

    val minElapsedMin: Double get() = params.minElapsedMin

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

    fun quantile(
        input: ModelAInput,
        q: Double,
    ): Double {
        require(q > 0.0 && q < 1.0) { "q must be in (0, 1), got $q" }
        return quantileFromScale(scale(input), q)
    }

    fun predict(input: ModelAInput): RemainingTime {
        val lambda = scale(input)
        return RemainingTime(
            q25Min = quantileFromScale(lambda, 0.25),
            medianMin = quantileFromScale(lambda, 0.5),
            q75Min = quantileFromScale(lambda, 0.75),
        )
    }

    private fun quantileFromScale(
        lambda: Double,
        q: Double,
    ): Double = lambda * (-ln(1.0 - q)).pow(1.0 / rho)
}
