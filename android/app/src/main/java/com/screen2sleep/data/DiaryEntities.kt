package com.screen2sleep.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * One morning diary (adapted from the Consensus Sleep Diary). [night] is the epoch day of the evening the
 * night started; [trySleepMin] is
 * "lights off / tried to sleep". Every time is minutes after 00:00 of that evening (01:00 the next morning = 1500).
 */
@Entity(tableName = "diary_entries")
data class DiaryEntry(
    @PrimaryKey val night: Long,
    @ColumnInfo(name = "in_bed_min") val inBedMin: Int,
    @ColumnInfo(name = "try_sleep_min") val trySleepMin: Int,
    @ColumnInfo(name = "latency_min") val latencyMin: Int,
    val awakenings: Int,
    @ColumnInfo(name = "wake_min") val wakeMin: Int,
    val quality: Int,
    @ColumnInfo(name = "saved_at_ms") val savedAtMs: Long,
    /** "What time had you planned to go to bed?" Null when not asked (the one-tap morning diary). */
    @ColumnInfo(name = "planned_min") val plannedMin: Int? = null,
) {
    /** Minutes asleep as the diary allows: from trying to sleep, minus the time to fall asleep, until waking. */
    val asleepMin: Int get() = wakeMin - trySleepMin - latencyMin
}

@Dao
interface DiaryDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(entry: DiaryEntry)

    @Query("SELECT * FROM diary_entries ORDER BY night")
    suspend fun all(): List<DiaryEntry>

    @Query("SELECT * FROM diary_entries WHERE night = :night")
    suspend fun forNight(night: Long): DiaryEntry?

    @Query("DELETE FROM diary_entries")
    suspend fun deleteAll()
}
