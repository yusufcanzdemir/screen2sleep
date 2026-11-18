package com.screen2sleep.core.modelb

import kotlinx.serialization.json.Json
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
import kotlin.math.max

/** Runs parity/model_b_cases.json (written by Python) through the Kotlin runtime. */
class ModelBParityTest {
    private val repoRoot = File(System.getProperty("repoRoot") ?: "../..")
    private val paramsText = repoRoot.resolve("params/model_b.json").readText()
    private val model = ModelB(ModelBParams.parse(paramsText))

    @Test
    fun matchesPythonParityCases() {
        val parity = Json.parseToJsonElement(repoRoot.resolve("parity/model_b_cases.json").readText()).jsonObject
        val relTol = parity.getValue("rel_tol").jsonPrimitive.double
        val cases = parity.getValue("cases").jsonArray
        assertTrue("no parity cases", cases.isNotEmpty())

        cases.forEachIndexed { i, c ->
            val case = c.jsonObject
            val group = model.params.group(case.getValue("group").jsonPrimitive.content)
            var sums = NightSums.EMPTY
            for (night in case.getValue("nights").jsonArray) {
                val (bed, asleep) = night.jsonArray.map { it.jsonPrimitive.double }
                sums = model.addNight(sums, bed, asleep)
            }
            val slope = model.slope(sums, group)
            val cost =
                model.sleepCost(
                    case.getValue("delay_low_min").jsonPrimitive.double,
                    case.getValue("delay_high_min").jsonPrimitive.double,
                    slope,
                )
            val exp = case.getValue("expected").jsonObject
            fun check(
                key: String,
                got: Double,
            ) {
                val want = exp.getValue(key).jsonPrimitive.double
                assertTrue("case $i $key: expected $want, got $got", abs(got - want) <= relTol * max(abs(want), 1e-9))
            }
            check("slope_mean", slope.mean)
            check("slope_sd", slope.sd)
            check("cost_low_min", cost.lowMin)
            check("cost_high_min", cost.highMin)
        }
    }

    @Test
    fun noNightsGivesTheGroupPrior() {
        val g = model.params.groups.first()
        val s = model.slope(NightSums.EMPTY, g)
        assertEquals(g.beta, s.mean, 1e-9)
        assertEquals(g.tau, s.sd, 1e-9)
    }

    @Test
    fun groupFollowsWakeRegularityOnceThereAreEnoughMornings() {
        val first = model.params.groups.first()
        val last = model.params.groups.last()
        assertEquals(first, model.groupFor(weekdayWakeSdMin = 10.0, weekdayMornings = 10, saysFixedWeekdayWake = false))
        assertEquals(last, model.groupFor(weekdayWakeSdMin = 500.0, weekdayMornings = 10, saysFixedWeekdayWake = true))
        val fb = model.params.groupRule.fallback
        assertEquals(fb.fixedWeekdayWake, model.groupFor(500.0, weekdayMornings = 1, saysFixedWeekdayWake = true).name)
        assertEquals(fb.otherwise, model.groupFor(null, weekdayMornings = 0, saysFixedWeekdayWake = false).name)
    }

    @Test
    fun costIsZeroWithoutDelayAndNeverNegative() {
        val slope = model.slope(NightSums.EMPTY, model.params.groups.first())
        assertEquals(SleepCost(0.0, 0.0), model.sleepCost(0.0, 0.0, slope))
        assertEquals(SleepCost(0.0, 0.0), model.sleepCost(10.0, 40.0, Slope(mean = 5.0, sd = 1.0)))
        val c = model.sleepCost(10.0, 40.0, slope)
        assertTrue(c.lowMin > 0.0 && c.lowMin < c.highMin)
    }

    @Test
    fun napsAreNotValidNights() {
        assertTrue(!model.isValidNight(45.0))
        assertTrue(model.isValidNight(420.0))
    }

    @Test
    fun rejectsUnknownModel() {
        val changed = paramsText.replaceFirst("\"bedtime_sleep_cost\"", "\"something_else\"")
        assertThrows(IllegalArgumentException::class.java) { ModelBParams.parse(changed) }
    }
}
