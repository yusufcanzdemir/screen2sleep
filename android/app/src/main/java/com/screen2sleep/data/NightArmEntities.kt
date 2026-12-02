package com.screen2sleep.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Within-person randomized pilot: whether evening reminders were on for [night] (epoch day of the evening).
 * Drawn once per night, the first time evening mode needs it, and never changed afterwards.
 */
@Entity(tableName = "night_arms")
data class NightArm(
    @PrimaryKey val night: Long,
    @ColumnInfo(name = "reminders_on") val remindersOn: Boolean,
    @ColumnInfo(name = "assigned_ms") val assignedMs: Long,
    /** The planned bedtime for that night when it was drawn, minutes after 00:00 of the evening. */
    @ColumnInfo(name = "planned_bed_min") val plannedBedMin: Int,
)

@Dao
interface NightArmDao {
    /** Keeps an existing draw: a second call for the same night changes nothing. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(arm: NightArm): Long

    @Query("SELECT * FROM night_arms WHERE night = :night")
    suspend fun forNight(night: Long): NightArm?

    @Query("SELECT * FROM night_arms ORDER BY night")
    suspend fun all(): List<NightArm>

    @Query("DELETE FROM night_arms")
    suspend fun deleteAll()
}
