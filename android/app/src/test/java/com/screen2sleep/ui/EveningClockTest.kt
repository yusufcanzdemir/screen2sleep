package com.screen2sleep.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EveningClockTest {
    @Test
    fun eveningAndNightStayOnTheSameEvening() {
        assertEquals(EveningClock(10, 22 * 60), EveningClock(10, 22 * 60).lookingAhead())
        // 01:30 after midnight still belongs to the evening of day 10.
        assertEquals(EveningClock(10, 1440 + 90), EveningClock(10, 1440 + 90).lookingAhead())
    }

    @Test
    fun fromFiveInTheMorningThePageLooksAheadToThisEvening() {
        // 08:41 on day 11 arrives as night 10, minute 1440 + 521.
        assertEquals(EveningClock(11, 521), EveningClock(10, 1440 + 521).lookingAhead())
        assertEquals(EveningClock(11, 5 * 60), EveningClock(10, 29 * 60).lookingAhead())
        assertEquals(EveningClock(10, 29 * 60 - 1), EveningClock(10, 29 * 60 - 1).lookingAhead())
    }

    @Test
    fun bedtimesAfterMidnightMoveToTheNextMorning() {
        assertEquals(1410, normalizeBedtime(1410))
        assertEquals(1440 + 30, normalizeBedtime(30))
        assertEquals(1440 + 30, normalizeBedtime(1440 + 30))
    }
}
