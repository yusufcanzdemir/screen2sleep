package com.screen2sleep.sleep

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NightRingsTest {
    private val bed = 1410 // 23:30
    private val wake = 7 * 60 + 1440 // 07:00 next morning

    private fun night(
        n: Long,
        bedMin: Int? = null,
        wakeMin: Int? = null,
    ) = NightStat(n, pastMin = null, asleepMin = null, bedMin = bedMin, wakeMin = wakeMin)

    private fun rings(nights: List<NightStat>) = NightRings.of(nights, onTime = 3, withUse = 5, bedPlan = { bed }, wakePlan = { wake })

    @Test
    fun screenRingIsOnTimeOutOfNightsWithUsage() {
        val r = rings(emptyList())
        assertEquals(RingCount(3, 5), r.screen)
        assertEquals(0.6f, r.screen.share!!, 1e-6f)
        assertEquals("3/5", r.screen.text)
    }

    @Test
    fun withinThirtyMinutesEitherWayCounts() {
        val r =
            rings(
                listOf(
                    night(1, bedMin = bed + 30, wakeMin = wake - 30), // on the edge: counts
                    night(2, bedMin = bed - 31, wakeMin = wake + 31), // just outside
                    night(3, bedMin = bed, wakeMin = wake),
                ),
            )
        assertEquals(RingCount(2, 3), r.bed)
        assertEquals(RingCount(2, 3), r.wake)
    }

    @Test
    fun nightsWithoutATimeAreLeftOutNotFailed() {
        val r = rings(listOf(night(1, bedMin = bed), night(2), night(3, wakeMin = wake + 90)))
        assertEquals(RingCount(1, 1), r.bed)
        assertEquals(RingCount(0, 1), r.wake)
    }

    @Test
    fun noDataMeansNoShareAndADash() {
        val r = rings(listOf(night(1), night(2)))
        assertEquals(RingCount(0, 0), r.bed)
        assertNull(r.bed.share)
        assertEquals("—", r.bed.text)
    }

    @Test
    fun marksGiveEachNightItsOwnAnswer() {
        val nights =
            listOf(
                NightStat(1, pastMin = 2.0, asleepMin = null, bedMin = bed + 10, wakeMin = null),
                NightStat(2, pastMin = 20.0, asleepMin = null, bedMin = bed + 60, wakeMin = wake),
                NightStat(3, pastMin = null, asleepMin = null, bedMin = null, wakeMin = null),
            )
        val m = rings(nights).marks
        assertEquals(listOf(NightMark(1, true, true, null), NightMark(2, false, false, true), NightMark(3, null, null, null)), m)
    }

    @Test
    fun eachNightIsComparedWithItsOwnPlan() {
        // A by-day plan: night 2 has a later bedtime, so 00:30 is on time there but not on night 1.
        val plan = mapOf(1L to 1410, 2L to 1470)
        val r = NightRings.of(listOf(night(1, bedMin = 1470), night(2, bedMin = 1470)), 0, 0, bedPlan = { plan.getValue(it) }, wakePlan = { wake })
        assertEquals(RingCount(1, 2), r.bed)
    }
}
