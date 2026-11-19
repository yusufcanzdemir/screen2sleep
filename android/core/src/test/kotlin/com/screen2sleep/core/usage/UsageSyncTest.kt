package com.screen2sleep.core.usage

import com.screen2sleep.core.session.AppEventType
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

class UsageSyncTest {
    private class FakeSource(
        var access: Boolean = true,
        var failure: Exception? = null,
        val events: MutableList<RawUsageEvent> = mutableListOf(),
    ) : UsageSource {
        val windows = mutableListOf<Pair<Long, Long>>()

        override fun hasAccess() = access

        override fun read(
            startMs: Long,
            endMs: Long,
        ): List<RawUsageEvent> {
            failure?.let { throw it }
            windows += startMs to endMs
            return events.filter { it.timestampMs in startMs until endMs }
        }
    }

    /** Mirrors the Room store: unique on (event, dupIndex), last covered end from OK logs. */
    private class FakeStore : UsageStore {
        val events = LinkedHashSet<StoredUsageEvent>()
        val logs = mutableListOf<ReadLog>()

        override suspend fun lastCoveredEndMs() =
            logs.filter { it.status == ReadStatus.OK }.maxOfOrNull { it.windowEndMs }

        override suspend fun firstCoveredStartMs() =
            logs.filter { it.status == ReadStatus.OK }.minOfOrNull { it.windowStartMs }

        override suspend fun saveRead(
            events: List<StoredUsageEvent>,
            logs: List<ReadLog>,
        ) {
            this.events += events
            this.logs += logs
        }
    }

    private val min = 60_000L
    private var now = 1_000 * min
    private val source = FakeSource()
    private val store = FakeStore()
    private val config = UsageSyncConfig(initialLookbackMs = 60 * min, overlapMs = 2 * min, maxBackfillMs = 600 * min)
    private val sync = UsageSync(source, store, { now }, config)

    private fun event(
        atMin: Long,
        type: Int = UsageEventTypes.ACTIVITY_RESUMED,
        pkg: String = "com.example",
    ) = RawUsageEvent(atMin * min, pkg, type)

    @Test
    fun backfillCoversOnlyFromTheFirstEventTheOsKept() =
        runBlocking {
            val noLookback = UsageSync(source, store, { now }, config.copy(initialLookbackMs = 0))
            noLookback.sync() // collection begins at 1000
            source.events += listOf(event(700), event(705, UsageEventTypes.ACTIVITY_PAUSED), event(990))
            val log = noLookback.backfill(lookbackMs = 500 * min)!!
            assertEquals(ReadStatus.OK, log.status)
            assertEquals(700 * min, log.windowStartMs) // not 500: days the OS no longer keeps stay missing
            assertEquals(1_000 * min, log.windowEndMs)
            assertEquals(3, store.events.size)
        }

    @Test
    fun backfillWithNothingKeptStoresNoWindow() =
        runBlocking {
            assertNull(sync.backfill(lookbackMs = 500 * min))
            assertEquals(0, store.logs.size)
        }

    @Test
    fun firstReadUsesInitialLookback() =
        runBlocking {
            sync.sync()
            assertEquals(listOf(940 * min to 1_000 * min), source.windows)
        }

    @Test
    fun overlapNeverReachesBeforeCollectionBegan() =
        runBlocking {
            val noLookback = UsageSync(source, store, { now }, config.copy(initialLookbackMs = 0))
            source.events += event(999)
            noLookback.sync()
            now += min
            noLookback.sync()
            assertEquals(1_000 * min, source.windows[1].first)
            assertEquals(0, store.events.size)
        }

    @Test
    fun laterReadsOverlapAndSkipEventsAlreadyStored() =
        runBlocking {
            source.events += event(999)
            sync.sync()
            now += 15 * min
            source.events += event(1_010)
            sync.sync()
            assertEquals((1_000 - 2) * min, source.windows[1].first)
            assertEquals(2, store.events.size)
        }

    @Test
    fun identicalEventsInOneReadAreBothKept() =
        runBlocking {
            source.events += listOf(event(999), event(999))
            sync.sync()
            now += min
            sync.sync()
            assertEquals(listOf(0, 1), store.events.map { it.dupIndex })
        }

    @Test
    fun onlyStoredTypesAreKept() =
        runBlocking {
            source.events += listOf(event(998, type = 5), event(999))
            assertEquals(1, sync.sync().eventCount)
        }

    @Test
    fun noAccessIsLoggedAsMissingNotZero() =
        runBlocking {
            sync.sync()
            source.access = false
            now += 30 * min
            val log = sync.sync()
            assertEquals(ReadStatus.NO_ACCESS, log.status)
            assertEquals(1_000 * min, store.lastCoveredEndMs())
        }

    @Test
    fun windowMissedWhileRevokedIsReadOnceAccessReturns() =
        runBlocking {
            sync.sync()
            source.access = false
            now += 30 * min
            sync.sync()
            source.access = true
            now += 30 * min
            sync.sync()
            assertEquals((1_000 - 2) * min to 1_060 * min, source.windows.last())
        }

    @Test
    fun failedReadIsLogged() =
        runBlocking {
            source.failure = IOException("boom")
            val log = sync.sync()
            assertEquals(ReadStatus.FAILED, log.status)
            assertNull(store.lastCoveredEndMs())
        }

    @Test
    fun gapOlderThanRetentionIsLoggedNotRetained() =
        runBlocking {
            sync.sync()
            now += 1_000 * min
            sync.sync()
            val skipped = store.logs.single { it.status == ReadStatus.NOT_RETAINED }
            assertEquals(1_000 * min to 1_400 * min, skipped.windowStartMs to skipped.windowEndMs)
            assertEquals(1_400 * min, source.windows.last().first)
        }

    @Test
    fun eventTypesMapToSessionEvents() {
        assertEquals(AppEventType.OPENED, event(1).toAppEvent()?.type)
        assertEquals(AppEventType.CLOSED, event(1, UsageEventTypes.ACTIVITY_PAUSED).toAppEvent()?.type)
        assertEquals(AppEventType.INTERACTION, event(1, UsageEventTypes.USER_INTERACTION).toAppEvent()?.type)
        assertNull(event(1, UsageEventTypes.SCREEN_NON_INTERACTIVE).toAppEvent())
    }
}
