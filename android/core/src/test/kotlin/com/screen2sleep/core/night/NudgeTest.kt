package com.screen2sleep.core.night

import com.screen2sleep.core.session.AppEvent
import com.screen2sleep.core.session.AppEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NudgeTest {
    private val m = 60_000L
    private val evening = 1_000 * m
    private val bed = evening + 60 * m

    private fun ctx(
        now: Long = evening + 40 * m,
        start: Long = now - 12 * m,
        q25: Long = now + 10 * m,
        q50: Long = now + 25 * m,
        q75: Long = now + 40 * m,
        sent: Int = 0,
        last: Long? = null,
        thisSession: Boolean = false,
        silenced: Boolean = false,
        important: Boolean = false,
    ) = NudgeContext(now, evening, bed, start, q25, q50, q75, sent, last, thisSession, silenced, important)

    @Test
    fun notifiesWhenTheSessionWillLikelyRunPastBedtime() = assertEquals(NudgeDecision.NOTIFY, NudgePolicy.decide(ctx()))

    @Test
    fun neverAfterBedtimeOrBeforeTheWindow() {
        assertEquals(NudgeDecision.OUTSIDE_WINDOW, NudgePolicy.decide(ctx(now = bed + m)))
        assertEquals(NudgeDecision.OUTSIDE_WINDOW, NudgePolicy.decide(ctx(now = evening - m)))
    }

    @Test
    fun respectsThePersonsChoices() {
        assertEquals(NudgeDecision.SILENCED_TONIGHT, NudgePolicy.decide(ctx(silenced = true)))
        assertEquals(NudgeDecision.SESSION_MARKED_IMPORTANT, NudgePolicy.decide(ctx(important = true)))
    }

    @Test
    fun capsAndCooldowns() {
        assertEquals(NudgeDecision.NIGHTLY_CAP, NudgePolicy.decide(ctx(sent = 2)))
        assertEquals(NudgeDecision.ALREADY_SENT_THIS_SESSION, NudgePolicy.decide(ctx(sent = 1, thisSession = true)))
        val now = evening + 40 * m
        assertEquals(NudgeDecision.COOLDOWN, NudgePolicy.decide(ctx(now = now, sent = 1, last = now - 5 * m)))
    }

    @Test
    fun staysSilentWithoutRiskOrWithAVagueRange() {
        val now = evening + 20 * m
        assertEquals(NudgeDecision.NO_BEDTIME_RISK, NudgePolicy.decide(ctx(now = now, q50 = now + 10 * m)))
        assertEquals(NudgeDecision.TOO_UNCERTAIN, NudgePolicy.decide(ctx(q25 = evening + 45 * m, q75 = evening + 200 * m)))
        assertEquals(NudgeDecision.TOO_EARLY_IN_SESSION, NudgePolicy.decide(ctx(start = evening + 38 * m)))
    }

    @Test
    fun runningAppIsTheLastOpenWithoutAClose() {
        val e =
            listOf(
                AppEvent(1, "a", AppEventType.OPENED),
                AppEvent(2, "a", AppEventType.CLOSED),
                AppEvent(3, "b", AppEventType.OPENED),
                AppEvent(4, "b", AppEventType.INTERACTION),
            )
        assertEquals(RunningApp("b", 3), Foreground.running(e))
        assertNull(Foreground.running(e + AppEvent(5, "b", AppEventType.CLOSED)))
        assertNull(Foreground.running(e, ignore = setOf("b")))
    }
}
