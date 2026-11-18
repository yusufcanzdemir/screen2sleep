package com.screen2sleep.core.modela

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max

/** Runs parity/model_a_feature_cases.json: Kotlin features must equal ml/model_a/features.py on the same sessions. */
class FeatureParityTest {
    private val repoRoot = File(System.getProperty("repoRoot") ?: "../..")
    private val file = Json.parseToJsonElement(repoRoot.resolve("parity/model_a_feature_cases.json").readText()).jsonObject
    private val sessions =
        file.getValue("sessions").jsonArray.map {
            val o = it.jsonObject
            SessionRecord(
                o.getValue("app").jsonPrimitive.content,
                o.getValue("start_ms").jsonPrimitive.long,
                o.getValue("end_ms").jsonPrimitive.long,
                o.getValue("ended").jsonPrimitive.boolean,
            )
        }

    @Test
    fun matchesPythonFeatures() {
        val relTol = file.getValue("rel_tol").jsonPrimitive.double
        val cases = file.getValue("cases").jsonArray
        assertTrue(cases.isNotEmpty())
        val categories = HashMap<String, String>()
        cases.forEach { c ->
            val o = c.jsonObject
            val s = sessions[o.getValue("session").jsonPrimitive.int]
            categories[s.app] = o.getValue("category").jsonPrimitive.content
        }
        val builder = FeatureBuilder(ZoneId.of(file.getValue("zone").jsonPrimitive.content)) { categories.getValue(it) }

        cases.forEachIndexed { i, c ->
            val o = c.jsonObject
            val s = sessions[o.getValue("session").jsonPrimitive.int]
            val input = builder.build(sessions, s.app, s.startMs, o.getValue("t").jsonPrimitive.int)
            assertEquals("case $i category", o.getValue("category").jsonPrimitive.content, input.categories["category"])
            for ((name, want) in o.getValue("expected").jsonObject) {
                val got = input.values[name]
                if (want is JsonNull) {
                    assertNull("case $i $name: expected missing, got $got", got)
                } else {
                    val w = want.jsonPrimitive.double
                    assertTrue(
                        "case $i $name: expected $w, got $got",
                        got != null && abs(got - w) <= relTol * max(abs(w), 1.0),
                    )
                }
            }
        }
    }

    @Test
    fun landmarkIsTheLatestOnePassed() {
        assertNull(FeatureBuilder.landmarkFor(4.9))
        assertEquals(5, FeatureBuilder.landmarkFor(5.0))
        assertEquals(15, FeatureBuilder.landmarkFor(19.9))
        assertEquals(30, FeatureBuilder.landmarkFor(95.0))
    }
}
