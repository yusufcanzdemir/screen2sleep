package com.screen2sleep.core.night

import com.screen2sleep.core.session.AppSession
import org.junit.Assert.assertEquals
import org.junit.Test

class NightsTest {
    private val min = 60_000L
    private val target = 1_000 * min
    private val end = target + 300 * min

    private fun s(
        app: String,
        startMin: Long,
        endMin: Long,
    ) = AppSession(app, target + startMin * min, target + endMin * min, censored = false)

    @Test
    fun splitsMinutesAtClockHours() {
        // target is 16:40 UTC; a session from 16:50 to 17:20 is 10 min in hour 16 and 20 in hour 17.
        val use = Nights.usePastBedtime(1, listOf(s("insta", 10, 40), s("tiktok", -30, 5)), target, end, java.time.ZoneOffset.UTC)
        assertEquals(15.0, use.minutesPerSlot.getValue(16), 1e-9)
        assertEquals(20.0, use.minutesPerSlot.getValue(17), 1e-9)
        assertEquals(use.totalMin, use.minutesPerSlot.values.sum(), 1e-9)
        val quarters = Nights.usePastBedtime(1, listOf(s("insta", 10, 40)), target, end, java.time.ZoneOffset.UTC, slotMin = 15)
        assertEquals(mapOf(67 to 10.0, 68 to 15.0, 69 to 5.0), quarters.minutesPerSlot) // 16:50-17:00, 17:00-17:15, 17:15-17:20
    }

    @Test
    fun countsOnlyThePartAfterBedtime() {
        val use = Nights.usePastBedtime(1, listOf(s("tiktok", -20, 15), s("mail", -30, -5)), target, end)
        assertEquals(mapOf("tiktok" to 15.0), use.minutesPerApp)
    }

    @Test
    fun clipsAtTheEndOfTheNightWindow() {
        val use = Nights.usePastBedtime(1, listOf(s("youtube", 290, 330)), target, end)
        assertEquals(10.0, use.totalMin, 1e-9)
    }

    @Test
    fun addsSessionsOfTheSameApp() {
        val use = Nights.usePastBedtime(1, listOf(s("insta", 0, 10), s("insta", 30, 35)), target, end)
        assertEquals(15.0, use.minutesPerApp.getValue("insta"), 1e-9)
    }

    @Test
    fun coveredNeedsReadsWithoutGaps() {
        assertEquals(true, Nights.covered(listOf(0L to 50L, 40L to 100L), 10, 90))
        assertEquals(false, Nights.covered(listOf(0L to 40L, 60L to 100L), 10, 90))
        assertEquals(false, Nights.covered(listOf(20L to 100L), 10, 90))
        assertEquals(false, Nights.covered(emptyList(), 10, 90))
        assertEquals(true, Nights.covered(listOf(60L to 100L, 0L to 61L), 10, 90))
    }

    @Test
    fun steadinessNeedsEnoughNights() {
        assertEquals(Steadiness.UNKNOWN, Nights.steadiness(listOf(night(1, 0.0), night(2, 0.0))))
    }

    @Test
    fun steadinessFollowsTheMedianNotOneLateNight() {
        val calm = (1L..6L).map { night(it, 0.0) } + night(7, 120.0)
        assertEquals(Steadiness.STEADY, Nights.steadiness(calm))
        assertEquals(Steadiness.MIXED, Nights.steadiness((1L..7L).map { night(it, 12.0) }))
        assertEquals(Steadiness.DRIFTING, Nights.steadiness((1L..7L).map { night(it, 45.0) }))
    }

    @Test
    fun steadinessUsesOnlyTheLatestNights() {
        val old = (1L..7L).map { night(it, 60.0) }
        val recent = (8L..14L).map { night(it, 0.0) }
        assertEquals(Steadiness.STEADY, Nights.steadiness(old + recent))
    }

    private fun night(
        n: Long,
        minutes: Double,
    ) = NightUse(n, if (minutes > 0) mapOf("app" to minutes) else emptyMap())
}
