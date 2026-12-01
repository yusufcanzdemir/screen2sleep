package com.screen2sleep.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.screen2sleep.core.usage.RawUsageEvent
import com.screen2sleep.core.usage.ReadLog
import com.screen2sleep.core.usage.ReadStatus
import com.screen2sleep.core.usage.StoredUsageEvent

/** One stored foreground event: timestamp, package and type only (no class names or content). */
@Entity(
    tableName = "usage_events",
    indices = [
        Index(value = ["timestamp_ms", "package_name", "event_type", "dup_index"], unique = true),
        Index(value = ["timestamp_ms"]),
    ],
)
data class UsageEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "timestamp_ms") val timestampMs: Long,
    @ColumnInfo(name = "package_name") val packageName: String,
    @ColumnInfo(name = "event_type") val eventType: Int,
    @ColumnInfo(name = "dup_index") val dupIndex: Int,
) {
    fun toRaw() = RawUsageEvent(timestampMs, packageName, eventType)

    companion object {
        fun from(e: StoredUsageEvent) =
            UsageEventEntity(
                timestampMs = e.event.timestampMs,
                packageName = e.event.packageName,
                eventType = e.event.eventType,
                dupIndex = e.dupIndex,
            )
    }
}

/** One read attempt; OK windows are covered, every other window is missing data. */
@Entity(tableName = "read_log", indices = [Index(value = ["status", "window_end_ms"])])
data class ReadLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "read_at_ms") val readAtMs: Long,
    @ColumnInfo(name = "window_start_ms") val windowStartMs: Long,
    @ColumnInfo(name = "window_end_ms") val windowEndMs: Long,
    val status: String,
    @ColumnInfo(name = "event_count") val eventCount: Int,
    val message: String?,
) {
    fun toLog() = ReadLog(readAtMs, windowStartMs, windowEndMs, ReadStatus.valueOf(status), eventCount, message)

    companion object {
        fun from(l: ReadLog) =
            ReadLogEntity(
                readAtMs = l.readAtMs,
                windowStartMs = l.windowStartMs,
                windowEndMs = l.windowEndMs,
                status = l.status.name,
                eventCount = l.eventCount,
                message = l.message,
            )
    }
}
