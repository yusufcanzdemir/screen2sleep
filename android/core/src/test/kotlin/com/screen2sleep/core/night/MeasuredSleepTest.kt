package com.screen2sleep.core.night

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class MeasuredSleepTest {
    private val zone: ZoneId = ZoneOffset.UTC

    private fun ms(
        d: Int,
        h: Int,
        m: Int = 0,
    ) = LocalDateTime.of(2026, 11, d, h, m).toInstant(ZoneOffset.UTC).toEpochMilli()

    private val evening17 = java.time.LocalDate.of(2026, 11, 17).toEpochDay()

    @Test
    fun aNightAfterMidnightBelongsToTheEveningBefore() {
        val n = MeasuredSleep.mainNights(listOf(SleepRecord(ms(18, 1, 18), ms(18, 8, 59), 22 * 60_000L)), zone).single()
        assertEquals(evening17, n.night)
        assertEquals(1518, n.bedMin) // like GLOBEM's firstbedtime
        assertEquals(1440 + 539, n.wakeMin)
        assertEquals(461.0 - 22.0, n.asleepMin, 1e-9)
    }

    @Test
    fun aNightStartingBeforeMidnightKeepsItsEvening() {
        val n = MeasuredSleep.mainNights(listOf(SleepRecord(ms(17, 23, 30), ms(18, 7, 0))), zone).single()
        assertEquals(evening17, n.night)
        assertEquals(23 * 60 + 30, n.bedMin)
    }

    @Test
    fun napsAreLeftOut() {
        val nights =
            MeasuredSleep.mainNights(
                listOf(SleepRecord(ms(18, 0, 30), ms(18, 7, 30)), SleepRecord(ms(18, 14, 0), ms(18, 14, 40))),
                zone,
            )
        assertEquals(2, nights.size) // the nap is its own evening (afternoon of the 18th)
        assertEquals(evening17, nights.first().night)
        val withNapSameNight =
            MeasuredSleep.mainNights(
                listOf(SleepRecord(ms(18, 0, 30), ms(18, 7, 30)), SleepRecord(ms(18, 9, 0), ms(18, 9, 30))),
                zone,
            )
        assertEquals(420.0, withNapSameNight.single().asleepMin, 1e-9)
    }
}
