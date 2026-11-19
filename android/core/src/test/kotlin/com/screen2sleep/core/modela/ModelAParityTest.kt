package com.screen2sleep.core.modela

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

/** Runs parity/model_a_cases.json (written by Python) through the Kotlin runtime. */
class ModelAParityTest {
    private val repoRoot = File(System.getProperty("repoRoot") ?: "../..")
    private val paramsText = repoRoot.resolve("params/model_a.json").readText()
    private val model = ModelA(ModelAParams.parse(paramsText))

    @Test
    fun matchesPythonParityCases() {
        val parity = Json.parseToJsonElement(repoRoot.resolve("parity/model_a_cases.json").readText()).jsonObject
        val relTol = parity.getValue("rel_tol").jsonPrimitive.double
        val quantiles = parity.getValue("quantiles").jsonArray.map { it.jsonPrimitive.double }
        val keys = listOf("q25", "q50", "q75")
        val cases = parity.getValue("cases").jsonArray
        assertTrue("no parity cases", cases.isNotEmpty())

        cases.forEachIndexed { i, case ->
            val input = toInput(case.jsonObject.getValue("input").jsonObject)
            val state =
                case.jsonObject["personal"]?.jsonObject?.let {
                    PersonalState(
                        nEvents = it.getValue("n_events").jsonPrimitive.double,
                        exposure = it.getValue("exposure").jsonPrimitive.double,
                    )
                } ?: PersonalState.NEW
            val expected = case.jsonObject.getValue("expected").jsonObject
            quantiles.zip(keys).forEach { (q, key) ->
                val want = expected.getValue(key).jsonPrimitive.double
                val got = model.quantile(input, q, state)
                assertTrue("case $i $key: expected $want, got $got", abs(got - want) <= relTol * abs(want))
            }
        }
    }

    @Test
    fun predictReturnsOrderedRange() {
        val input = averageInput(category = "social")
        val r = model.predict(input)
        assertTrue(r.q25Min < r.medianMin && r.medianMin < r.q75Min)
        assertEquals(model.quantile(input, 0.5), r.medianMin, 0.0)
    }

    @Test
    fun newUserGetsPopulationPrediction() {
        val input = averageInput(category = "social")
        assertEquals(1.0, model.theta(PersonalState.NEW), 0.0)
        assertEquals(model.predict(input), model.predict(input, PersonalState.NEW))
    }

    @Test
    fun longerSessionsThanExpectedLowerThetaAndLengthenPrediction() {
        val input = averageInput(category = "social")
        val lambda = model.scale(input)
        var state = PersonalState.NEW
        repeat(20) { state = model.updatePersonal(state, lambda, remainingMin = 4 * lambda, ended = true) }
        assertTrue(model.theta(state) < 1.0)
        assertTrue(model.predict(input, state).medianMin > model.predict(input).medianMin)
    }

    @Test
    fun censoredSessionsOnlyAddExposure() {
        val state = model.updatePersonal(PersonalState.NEW, scaleAtLandmark = 2.0, remainingMin = 3.0, ended = false)
        assertEquals(0.0, state.nEvents, 0.0)
        assertTrue(state.exposure > 0.0)
    }

    @Test
    fun explanationAddsUpToTheLinearPredictor() {
        val input = averageInput(category = "games").let { it.copy(values = it.values + ("hist_app_mean_logD" to 6.0)) }
        val parts = model.explain(input)
        val intercept = model.params.lambdaCoef.getValue("intercept")
        assertEquals(kotlin.math.ln(model.scale(input)) - intercept, parts.values.sum(), 1e-9)
        assertTrue(parts.getValue("hist_app_mean_logD") > 0.0)
        assertTrue(parts.getValue("category") > 0.0) // games run long in LSApp
    }

    @Test
    fun rejectsUnknownPersonalType() {
        val changed = paramsText.replaceFirst("\"gamma_frailty\"", "\"lognormal\"")
        assertThrows(IllegalArgumentException::class.java) { ModelAParams.parse(changed) }
    }

    @Test
    fun rejectsUnsupportedSchemaVersion() {
        val bumped = paramsText.replaceFirst("\"schema_version\": 1", "\"schema_version\": 99")
        assertThrows(IllegalArgumentException::class.java) { ModelAParams.parse(bumped) }
    }

    @Test
    fun rejectsUnknownCategory() {
        assertThrows(IllegalArgumentException::class.java) { model.predict(averageInput(category = "tiktok")) }
    }

    @Test
    fun missingHistoryUsesFill() {
        val withFill = averageInput(category = "social")
        val withNull = withFill.copy(values = withFill.values + ("hist_lm_logR" to null))
        val fill = model.params.featureSpec.first { it.name == "hist_lm_logR" } as FeatureSpec.Numeric
        val withFillValue = withFill.copy(values = withFill.values + ("hist_lm_logR" to fill.fill))
        assertEquals(model.predict(withFillValue), model.predict(withNull))
    }

    @Test
    fun missingRequiredFeatureIsAnError() {
        val input = averageInput(category = "social")
        val broken = input.copy(values = input.values - "log_elapsed_min")
        assertThrows(IllegalArgumentException::class.java) { model.predict(broken) }
    }

    private fun averageInput(category: String): ModelAInput {
        val numeric = model.params.featureSpec.filterIsInstance<FeatureSpec.Numeric>()
        return ModelAInput(
            values = numeric.associate { it.name to it.mean } + ("is_weekend" to 0.0),
            categories = mapOf("category" to category),
        )
    }

    private fun toInput(json: JsonObject): ModelAInput {
        val values = mutableMapOf<String, Double?>()
        val categories = mutableMapOf<String, String>()
        for ((name, v) in json) {
            when {
                v is JsonNull -> values[name] = null
                v is JsonPrimitive && v.isString -> categories[name] = v.content
                else -> values[name] = v.jsonPrimitive.double
            }
        }
        return ModelAInput(values, categories)
    }
}
