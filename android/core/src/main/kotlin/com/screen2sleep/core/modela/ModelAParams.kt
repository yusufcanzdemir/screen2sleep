package com.screen2sleep.core.modela

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonClassDiscriminator

/** Contents of params/model_a.json, written by ml/export/model_a.py. */
@Serializable
data class ModelAParams(
    @SerialName("schema_version") val schemaVersion: Int,
    val model: String,
    @SerialName("trained_on") val trainedOn: String,
    val created: String,
    @SerialName("min_elapsed_min") val minElapsedMin: Double,
    @SerialName("feature_spec") val featureSpec: List<FeatureSpec>,
    @SerialName("lambda_coef") val lambdaCoef: Map<String, Double>,
    @SerialName("rho_log") val rhoLog: Double,
    val personal: PersonalSpec,
) {
    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1
        const val SUPPORTED_MODEL = "weibull_aft"

        private val json = Json { ignoreUnknownKeys = true }

        /** Parses and validates the file; throws [IllegalArgumentException] for a file this build does not understand. */
        fun parse(text: String): ModelAParams = json.decodeFromString(serializer(), text).also { it.validate() }
    }

    private fun validate() {
        require(schemaVersion == SUPPORTED_SCHEMA_VERSION) { "Unsupported schema_version $schemaVersion" }
        require(model == SUPPORTED_MODEL) { "Unsupported model '$model'" }
        require("intercept" in lambdaCoef) { "lambda_coef has no intercept" }
        val needed =
            featureSpec.flatMap { spec ->
                when (spec) {
                    is FeatureSpec.Numeric -> listOf(spec.name)
                    is FeatureSpec.Binary -> listOf(spec.name)
                    is FeatureSpec.OneHot -> spec.levels.map { spec.prefix + it }
                }
            }
        val missing = needed.filterNot { it in lambdaCoef }
        require(missing.isEmpty()) { "lambda_coef is missing $missing" }
        featureSpec.filterIsInstance<FeatureSpec.Numeric>().forEach {
            require(it.std > 0.0) { "Feature ${it.name} has std ${it.std}" }
        }
        require(personal.type == PersonalSpec.GAMMA_FRAILTY) { "Unsupported personal type '${personal.type}'" }
        require(personal.priorShape > 0.0) { "personal.prior_shape must be > 0, got ${personal.priorShape}" }
    }
}

/**
 * Per-user gamma frailty (ml/model_a/personal.py): theta ~ Gamma(a, a) multiplies the Weibull hazard.
 * The update rule is applied once per session, at [updateLandmarkMin].
 */
@Serializable
data class PersonalSpec(
    val type: String,
    @SerialName("prior_shape") val priorShape: Double,
    @SerialName("update_landmark_min") val updateLandmarkMin: Double,
) {
    companion object {
        const val GAMMA_FRAILTY = "gamma_frailty"
    }
}

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("type")
sealed interface FeatureSpec {
    val name: String

    /** Standardised as (x - mean) / std; a missing value takes [fill], or is an error if [fill] is null. */
    @Serializable
    @SerialName("numeric")
    data class Numeric(
        override val name: String,
        val mean: Double,
        val std: Double,
        val fill: Double? = null,
    ) : FeatureSpec

    /** Used as given: 0 or 1. */
    @Serializable
    @SerialName("binary")
    data class Binary(
        override val name: String,
    ) : FeatureSpec

    /** One coefficient per level, named prefix + level; [reference] has no coefficient. */
    @Serializable
    @SerialName("one_hot")
    data class OneHot(
        override val name: String,
        val prefix: String,
        val levels: List<String>,
        val reference: String,
    ) : FeatureSpec
}
