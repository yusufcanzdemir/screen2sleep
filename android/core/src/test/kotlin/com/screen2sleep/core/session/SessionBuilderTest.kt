package com.screen2sleep.core.session

import com.screen2sleep.core.session.AppEventType.BROKEN
import com.screen2sleep.core.session.AppEventType.CLOSED
import com.screen2sleep.core.session.AppEventType.INTERACTION
import com.screen2sleep.core.session.AppEventType.OPENED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** Same cases as ml/tests/test_sessions.py, so both sides apply identical rules. */
class SessionBuilderTest {
    private fun ms(time: String): Long =
        LocalDateTime.parse("2018-01-01T$time").toInstant(ZoneOffset.UTC).toEpochMilli()

    private fun ev(
        time: String,
        app: String,
        type: AppEventType,
    ) = AppEvent(ms(time), app, type)

    @Test
    fun onlyConsecutiveDuplicatesAreRemoved() {
        val events =
            listOf(
                ev("10:00:00", "A", OPENED),
                ev("10:00:00", "A", OPENED),
                ev("10:00:05", "A", CLOSED),
                ev("10:00:00", "A", OPENED),
            )
        assertEquals(3, SessionBuilder.dropConsecutiveDuplicates(events).size)
    }

    @Test
    fun pairingIgnoresRepeatedOpenedAndOrphanClosed() {
        val s =
            SessionBuilder.pairEvents(
                listOf(
                    ev("10:00:00", "A", CLOSED),
                    ev("10:00:10", "A", OPENED),
                    ev("10:00:20", "A", OPENED),
                    ev("10:01:10", "A", CLOSED),
                ),
            )
        assertEquals(1, s.size)
        assertEquals(ms("10:00:10"), s[0].startMs)
        assertEquals(ms("10:01:10"), s[0].endMs)
        assertFalse(s[0].censored)
    }

    @Test
    fun unmatchedSessionIsCensoredAtLastKnownEvent() {
        val s =
            SessionBuilder.pairEvents(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:02:00", "A", INTERACTION),
                    ev("10:03:00", "A", BROKEN),
                ),
            )
        assertTrue(s[0].censored)
        assertEquals(ms("10:03:00"), s[0].endMs)
    }

    @Test
    fun brokenDoesNotEndOrCensorAClosedSession() {
        val s =
            SessionBuilder.pairEvents(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:01:00", "A", BROKEN),
                    ev("10:04:00", "A", CLOSED),
                ),
            )
        assertFalse(s[0].censored)
        assertEquals(240_000L, s[0].durationMs)
    }

    @Test
    fun reentryWithin30sMerges() {
        val s =
            SessionBuilder.build(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:01:00", "A", CLOSED),
                    ev("10:01:30", "A", OPENED),
                    ev("10:03:00", "A", CLOSED),
                    ev("10:03:31", "A", OPENED),
                    ev("10:04:00", "A", CLOSED),
                ),
            )
        assertEquals(listOf(2, 1), s.map { it.nParts })
        assertEquals(180_000L, s[0].durationMs)
    }

    @Test
    fun mergeKeepsAppsApart() {
        val s =
            SessionBuilder.build(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:01:00", "A", CLOSED),
                    ev("10:01:05", "B", OPENED),
                    ev("10:02:00", "B", CLOSED),
                    ev("10:02:10", "A", OPENED),
                    ev("10:03:00", "A", CLOSED),
                ),
            )
        assertEquals(listOf("A", "B", "A"), s.map { it.app })
    }

    @Test
    fun interleavedAppsArePairedSeparately() {
        // An Opened of B does not close A; each app is paired on its own, as in LSApp.
        val s =
            SessionBuilder.build(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:00:30", "B", OPENED),
                    ev("10:01:00", "A", CLOSED),
                    ev("10:02:00", "B", CLOSED),
                ),
            )
        assertEquals(listOf("A" to 60_000L, "B" to 90_000L), s.map { it.app to it.durationMs })
    }

    @Test
    fun mergedSessionTakesCensoringOfItsLastPart() {
        val s =
            SessionBuilder.build(
                listOf(
                    ev("10:00:00", "A", OPENED),
                    ev("10:01:00", "A", CLOSED),
                    ev("10:01:20", "A", OPENED),
                    ev("10:05:00", "A", INTERACTION),
                ),
            )
        assertEquals(1, s.size)
        assertTrue(s[0].censored)
        assertEquals(ms("10:05:00"), s[0].endMs)
    }

    @Test
    fun customMergeGapIsApplied() {
        val events =
            listOf(
                ev("10:00:00", "A", OPENED),
                ev("10:01:00", "A", CLOSED),
                ev("10:01:20", "A", OPENED),
                ev("10:02:00", "A", CLOSED),
            )
        assertEquals(2, SessionBuilder.build(events, SessionRules(mergeGapS = 10)).size)
    }
}
