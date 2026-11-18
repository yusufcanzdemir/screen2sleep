package com.screen2sleep.core.modelb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Contents of params/model_b.json, written by ml/export/model_b.py. */
@Serializable
data class ModelBParams(
    @SerialName("schema_version") val schemaVersion: Int,
    val model: String,
    @SerialName("trained_on") val trainedOn: String,
    val created: String,
    @SerialName("feature_spec") val featureSpec: List<BedtimeSpec>,
    val groups: List<RegularityGroup>,
    @SerialName("group_rule") val groupRule: GroupRule,
    @SerialName("night_filter") val nightFilter: NightFilter,
    val z50: Double,
) {
    val scale: Double get() = featureSpec.single { it.name == "bedtime_min" }.scale

    fun group(name: String): RegularityGroup =
        groups.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown group '$name'")

    companion object {
        const val SUPPORTED_SCHEMA_VERSION = 1
        const val SUPPORTED_MODEL = "bedtime_sleep_cost"

        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): ModelBParams = json.decodeFromString(serializer(), text).also { it.validate() }
    }

    private fun validate() {
        require(schemaVersion == SUPPORTED_SCHEMA_VERSION) { "Unsupported schema_version $schemaVersion" }
        require(model == SUPPORTED_MODEL) { "Unsupported model '$model'" }
        require(featureSpec.count { it.name == "bedtime_min" } == 1) { "feature_spec needs one bedtime_min" }
        require(scale > 0.0) { "bedtime_min scale must be > 0" }
        require(groups.isNotEmpty()) { "No groups" }
        groups.forEach { require(it.tau > 0.0 && it.sigma > 0.0) { "Group ${it.name}: tau and sigma must be > 0" } }
        require(groups.last().maxWakeSdMin == null) { "The last group must have no upper bound" }
        group(groupRule.fallback.fixedWeekdayWake)
        group(groupRule.fallback.otherwise)
    }
}

@Serializable
data class BedtimeSpec(
    val name: String,
    val type: String,
    val scale: Double,
)

/** Personal-slope prior for people whose weekday wake-time SD is at most [maxWakeSdMin] (null: no bound). */
@Serializable
data class RegularityGroup(
    val name: String,
    @SerialName("max_wake_sd_min") val maxWakeSdMin: Double?,
    val beta: Double,
    val tau: Double,
    val sigma: Double,
)

@Serializable
data class GroupRule(
    @SerialName("min_weekday_mornings") val minWeekdayMornings: Int,
    val fallback: Fallback,
)

@Serializable
data class Fallback(
    @SerialName("fixed_weekday_wake") val fixedWeekdayWake: String,
    val otherwise: String,
)

@Serializable
data class NightFilter(
    @SerialName("min_asleep_min") val minAsleepMin: Double,
    @SerialName("max_asleep_min") val maxAsleepMin: Double,
)

/** Running sums of the person's own nights; x = bedtime / scale, y = minutes asleep. */
data class NightSums(
    val n: Double = 0.0,
    val sumX: Double = 0.0,
    val sumY: Double = 0.0,
    val sumXX: Double = 0.0,
    val sumXY: Double = 0.0,
) {
    companion object {
        val EMPTY = NightSums()
    }
}

/** Personal slope: minutes of sleep per [ModelBParams.scale] minutes later bedtime (negative = less sleep). */
data class Slope(
    val mean: Double,
    val sd: Double,
)

/** Minutes of sleep a bedtime delay may cost, as a range. Never negative. */
data class SleepCost(
    val lowMin: Double,
    val highMin: Double,
)

/**
 * Model B runtime, identical to ml/model_b/personal.py: the sleep cost of a later bedtime, with a personal
 * slope learned from the person's own nights by a closed-form normal-normal update.
 */
class ModelB(
    val params: ModelBParams,
) {
    /**
     * Wake-regularity group: from the SD of weekday wake times once there are enough mornings, else from what
     * the person told us at setup.
     */
    fun groupFor(
        weekdayWakeSdMin: Double?,
        weekdayMornings: Int,
        saysFixedWeekdayWake: Boolean,
    ): RegularityGroup {
        if (weekdayWakeSdMin == null || weekdayMornings < params.groupRule.minWeekdayMornings) {
            val fb = params.groupRule.fallback
            return params.group(if (saysFixedWeekdayWake) fb.fixedWeekdayWake else fb.otherwise)
        }
        return params.groups.first { it.maxWakeSdMin == null || weekdayWakeSdMin <= it.maxWakeSdMin }
    }

    /** True if a diary or Health Connect night can update the slope (naps and broken records are skipped). */
    fun isValidNight(asleepMin: Double): Boolean =
        asleepMin >= params.nightFilter.minAsleepMin && asleepMin <= params.nightFilter.maxAsleepMin

    /** [bedtimeMin] in minutes after 00:00 of the evening's date (01:00 the next morning = 1500). */
    fun addNight(
        sums: NightSums,
        bedtimeMin: Double,
        asleepMin: Double,
    ): NightSums {
        val x = bedtimeMin / params.scale
        return NightSums(
            n = sums.n + 1,
            sumX = sums.sumX + x,
            sumY = sums.sumY + asleepMin,
            sumXX = sums.sumXX + x * x,
            sumXY = sums.sumXY + x * asleepMin,
        )
    }

    fun slope(
        sums: NightSums,
        group: RegularityGroup,
    ): Slope {
        val (sxx, sxy) =
            if (sums.n < 2) {
                0.0 to 0.0
            } else {
                max(sums.sumXX - sums.sumX * sums.sumX / sums.n, 0.0) to (sums.sumXY - sums.sumX * sums.sumY / sums.n)
            }
        val tau2 = group.tau * group.tau
        val sigma2 = group.sigma * group.sigma
        val precision = 1.0 / tau2 + sxx / sigma2
        return Slope(mean = (group.beta / tau2 + sxy / sigma2) / precision, sd = 1.0 / sqrt(precision))
    }

    /** Sleep a bedtime delay of [delayLowMin]..[delayHighMin] minutes may cost, for this person's slope. */
    fun sleepCost(
        delayLowMin: Double,
        delayHighMin: Double,
        slope: Slope,
    ): SleepCost {
        val flat = min(slope.mean + params.z50 * slope.sd, 0.0)
        val steep = min(slope.mean - params.z50 * slope.sd, 0.0)
        // "+ 0.0" turns -0.0 into 0.0, so a zero cost never shows as "-0".
        return SleepCost(
            lowMin = -flat * max(delayLowMin, 0.0) / params.scale + 0.0,
            highMin = -steep * max(delayHighMin, 0.0) / params.scale + 0.0,
        )
    }
}
