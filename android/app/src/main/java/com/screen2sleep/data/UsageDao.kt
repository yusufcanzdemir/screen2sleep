package com.screen2sleep.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

data class ReadWindow(
    val start: Long,
    val end: Long,
)

@Dao
abstract class UsageDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertEvents(events: List<UsageEventEntity>)

    @Insert
    abstract suspend fun insertLogs(logs: List<ReadLogEntity>)

    @Transaction
    open suspend fun saveRead(
        events: List<UsageEventEntity>,
        logs: List<ReadLogEntity>,
    ) {
        insertEvents(events)
        insertLogs(logs)
    }

    @Query("SELECT MAX(window_end_ms) FROM read_log WHERE status = 'OK'")
    abstract suspend fun lastCoveredEndMs(): Long?

    @Query("SELECT MIN(window_start_ms) FROM read_log WHERE status = 'OK'")
    abstract suspend fun firstCoveredStartMs(): Long?

    /** Events in [fromMs, toMs) in the order they were read, which keeps the OS order within a millisecond. */
    @Query(
        "SELECT * FROM usage_events WHERE timestamp_ms >= :fromMs AND timestamp_ms < :toMs ORDER BY timestamp_ms, id",
    )
    abstract suspend fun eventsBetween(
        fromMs: Long,
        toMs: Long,
    ): List<UsageEventEntity>

    /** OK read windows that overlap [fromMs, toMs), to check that a night has no gap in its data. */
    @Query(
        "SELECT window_start_ms AS start, window_end_ms AS `end` FROM read_log " +
            "WHERE status = 'OK' AND window_end_ms > :fromMs AND window_start_ms < :toMs",
    )
    abstract suspend fun okWindows(
        fromMs: Long,
        toMs: Long,
    ): List<ReadWindow>

    @Query("SELECT * FROM read_log ORDER BY id")
    abstract suspend fun allLogs(): List<ReadLogEntity>

    @Query("SELECT * FROM read_log ORDER BY id DESC LIMIT 1")
    abstract fun latestLog(): Flow<ReadLogEntity?>

    @Query("SELECT COUNT(*) FROM usage_events")
    abstract fun eventCount(): Flow<Int>

    /** Apps opened since [sinceMs], most used first, for the "leave out" list. */
    @Query(
        "SELECT package_name FROM usage_events WHERE timestamp_ms >= :sinceMs AND event_type = 1 " +
            "GROUP BY package_name ORDER BY COUNT(*) DESC",
    )
    abstract suspend fun recentPackages(sinceMs: Long): List<String>

    @Query("DELETE FROM usage_events WHERE timestamp_ms < :beforeMs")
    abstract suspend fun deleteEventsBefore(beforeMs: Long)

    @Query("DELETE FROM read_log WHERE window_end_ms < :beforeMs")
    abstract suspend fun deleteLogsBefore(beforeMs: Long)

    /** A window that spans the cutoff now starts there, so the deleted part reads as missing, not as no use. */
    @Query("UPDATE read_log SET window_start_ms = :cutoffMs WHERE window_start_ms < :cutoffMs AND window_end_ms >= :cutoffMs")
    abstract suspend fun trimLogsTo(cutoffMs: Long)

    @Transaction
    open suspend fun purgeBefore(cutoffMs: Long) {
        deleteEventsBefore(cutoffMs)
        deleteLogsBefore(cutoffMs)
        trimLogsTo(cutoffMs)
    }

    @Query("DELETE FROM usage_events")
    abstract suspend fun deleteAllEvents()

    @Query("DELETE FROM read_log")
    abstract suspend fun deleteAllLogs()

    /** For the one-tap "delete all data" in settings. */
    @Transaction
    open suspend fun deleteAll() {
        deleteAllEvents()
        deleteAllLogs()
    }
}
