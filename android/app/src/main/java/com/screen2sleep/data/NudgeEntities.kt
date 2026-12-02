package com.screen2sleep.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

/** One nudge the app showed and what the person did with it; kept on the phone for the pilot metrics. */
@Entity(tableName = "nudges")
data class NudgeLog(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val night: Long,
    @ColumnInfo(name = "shown_ms") val shownMs: Long,
    val app: String,
    @ColumnInfo(name = "session_start_ms") val sessionStartMs: Long,
    @ColumnInfo(name = "q25_min") val q25Min: Double,
    @ColumnInfo(name = "q50_min") val q50Min: Double,
    @ColumnInfo(name = "q75_min") val q75Min: Double,
    @ColumnInfo(name = "cost_low_min") val costLowMin: Double,
    @ColumnInfo(name = "cost_high_min") val costHighMin: Double,
    /** null until the person taps: OK, IMPORTANT or SILENCE. */
    val action: String? = null,
    @ColumnInfo(name = "action_ms") val actionMs: Long? = null,
    /** The person's answer to "Was this reminder useful?": null until asked and answered. */
    val useful: Boolean? = null,
    /**
     * False on a randomized night with reminders off: the rule said NOTIFY but nothing was shown. Kept so the
     * two arms can be compared on the same eligible moments; never counted as a reminder the person saw.
     */
    @ColumnInfo(defaultValue = "1") val delivered: Boolean = true,
)

@Dao
interface NudgeDao {
    @Insert
    suspend fun insert(n: NudgeLog): Long

    @Query("UPDATE nudges SET action = :action, action_ms = :atMs WHERE id = :id")
    suspend fun setAction(
        id: Long,
        action: String,
        atMs: Long,
    )

    @Query("SELECT * FROM nudges WHERE night = :night ORDER BY shown_ms")
    suspend fun forNight(night: Long): List<NudgeLog>

    /** Shown and withheld (randomized-off night) alike; for the pilot export. */
    @Query("SELECT * FROM nudges WHERE night >= :fromNight ORDER BY shown_ms")
    suspend fun since(fromNight: Long): List<NudgeLog>

    /** Only the reminders the person actually saw. */
    @Query("SELECT * FROM nudges WHERE delivered = 1 AND night >= :fromNight ORDER BY shown_ms")
    suspend fun shownSince(fromNight: Long): List<NudgeLog>

    @Query("UPDATE nudges SET useful = :useful WHERE id = :id")
    suspend fun setUseful(
        id: Long,
        useful: Boolean,
    )

    /** The latest reminder since [sinceMs] that has not been rated yet. */
    @Query("SELECT * FROM nudges WHERE delivered = 1 AND useful IS NULL AND shown_ms >= :sinceMs ORDER BY shown_ms DESC LIMIT 1")
    suspend fun latestUnrated(sinceMs: Long): NudgeLog?

    @Query("DELETE FROM nudges")
    suspend fun deleteAll()
}

object NudgeAction {
    const val OK = "OK"
    const val IMPORTANT = "IMPORTANT"
    const val SILENCE = "SILENCE"
}
