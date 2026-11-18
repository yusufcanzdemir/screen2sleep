package com.screen2sleep.core.usage

/** Reads foreground events from the device. Throws if the read fails. */
interface UsageSource {
    fun hasAccess(): Boolean

    /** Events with startMs <= timestamp < endMs, in the order the OS returns them. */
    fun read(
        startMs: Long,
        endMs: Long,
    ): List<RawUsageEvent>
}

/**
 * An event plus its position among identical events (same timestamp, package and type) in one read.
 * Overlapping reads return identical events in the same order, so (event, dupIndex) is a stable key:
 * re-read events are skipped while genuine repeats are kept.
 */
data class StoredUsageEvent(
    val event: RawUsageEvent,
    val dupIndex: Int,
)

enum class ReadStatus {
    /** Window was read; events in it are complete. */
    OK,

    /** Usage access was not granted; nothing is known about the window. */
    NO_ACCESS,

    /** The read threw; nothing is known about the window. */
    FAILED,

    /** The window is older than the OS keeps events; it was skipped. */
    NOT_RETAINED,
}

/** One attempt to read a window. Only OK windows count as covered; the rest is missing data, never zero use. */
data class ReadLog(
    val readAtMs: Long,
    val windowStartMs: Long,
    val windowEndMs: Long,
    val status: ReadStatus,
    val eventCount: Int = 0,
    val message: String? = null,
)

interface UsageStore {
    /** End of the latest OK window, or null before the first successful read. */
    suspend fun lastCoveredEndMs(): Long?

    /** Start of the earliest OK window: collection began here, so no read may go earlier. */
    suspend fun firstCoveredStartMs(): Long?

    /** Saves events (skipping ones already stored) and logs in one transaction. */
    suspend fun saveRead(
        events: List<StoredUsageEvent>,
        logs: List<ReadLog>,
    )
}

data class UsageSyncConfig(
    /** How far back the first read goes. OPEN: reading before consent needs a decision; default is none. */
    val initialLookbackMs: Long = 0,
    /** Re-read this much before the last covered end, to catch events the OS logged late. */
    val overlapMs: Long = 2 * 60_000L,
    /** Oldest data a read may ask for; older gaps are logged as NOT_RETAINED. */
    val maxBackfillMs: Long = 3 * 24 * 3_600_000L,
)

class UsageSync(
    private val source: UsageSource,
    private val store: UsageStore,
    private val clock: () -> Long = System::currentTimeMillis,
    private val config: UsageSyncConfig = UsageSyncConfig(),
) {
    suspend fun sync(): ReadLog {
        val now = clock()
        val lastEnd = store.lastCoveredEndMs()
        val firstStart = store.firstCoveredStartMs()
        val logs = mutableListOf<ReadLog>()

        val earliest = now - config.maxBackfillMs
        val start =
            when {
                lastEnd == null -> now - config.initialLookbackMs
                lastEnd < earliest -> {
                    logs += ReadLog(now, lastEnd, earliest, ReadStatus.NOT_RETAINED)
                    earliest
                }
                // The overlap must not reach back before collection began (e.g. before consent).
                else -> maxOf(lastEnd - config.overlapMs, earliest, firstStart ?: Long.MIN_VALUE)
            }.coerceAtMost(now)

        if (!source.hasAccess()) {
            val log = ReadLog(now, start, now, ReadStatus.NO_ACCESS)
            store.saveRead(emptyList(), logs + log)
            return log
        }

        val read =
            try {
                source.read(start, now)
            } catch (e: Exception) {
                val log = ReadLog(now, start, now, ReadStatus.FAILED, message = e.toString())
                store.saveRead(emptyList(), logs + log)
                return log
            }

        val events = withDupIndex(read.filter { it.eventType in UsageEventTypes.STORED })
        val log = ReadLog(now, start, now, ReadStatus.OK, eventCount = events.size)
        store.saveRead(events, logs + log)
        return log
    }

    companion object {
        fun withDupIndex(events: List<RawUsageEvent>): List<StoredUsageEvent> {
            val seen = HashMap<RawUsageEvent, Int>()
            return events.map { e ->
                val i = seen[e] ?: 0
                seen[e] = i + 1
                StoredUsageEvent(e, i)
            }
        }
    }
}
