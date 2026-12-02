package com.screen2sleep.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * The person's own choices. Times are minutes after 00:00 of the evening's date, so a midnight bedtime is
 * 1440 and 00:30 is 1470; this matches Model B's bedtime_min. Wake times are minutes after 00:00 of the
 * morning (08:00 = 480).
 *
 * The plan is either the same every night ([bedtimeMin], [wakeMin]) or one per night of the week ([perDay]):
 * index 0 = Monday night, i.e. bedtime on Monday evening and wake on Tuesday morning.
 */
data class UserSettings(
    val onboarded: Boolean = false,
    val bedtimeMin: Int = 24 * 60,
    val wakeMin: Int = 8 * 60,
    val perDay: Boolean = false,
    val bedByDay: List<Int> = List(7) { 24 * 60 },
    val wakeByDay: List<Int> = List(7) { 8 * 60 },
    val notifications: Boolean = true,
    val eveningModeMin: Int = 60,
    val healthConnect: Boolean = false,
    /** Packages left out of reminders and of minutes past bedtime (sleep sounds, alarms, navigation…). */
    val excludedApps: Set<String> = emptySet(),
    /** Raw usage events older than this are deleted; diaries and reminders stay. */
    val retentionDays: Int = 90,
    val weeklySummary: Boolean = true,
    /**
     * Pilot only, set by the research team after consent: each night evening reminders are drawn on or off
     * at random (see NightArms). Off by default; when off, reminders follow [notifications] every night.
     */
    val randomizedReminders: Boolean = false,
) {
    fun bedtimeFor(night: Long): Int = if (perDay) bedByDay[dayIndex(night)] else bedtimeMin

    /** Wake time on the morning after [night]. */
    fun wakeFor(night: Long): Int = if (perDay) wakeByDay[dayIndex(night)] else wakeMin

    fun eveningStartFor(night: Long): Int = bedtimeFor(night) - eveningModeMin

    /**
     * Used by Model B until the person's own mornings tell: true when the mornings before a weekday stay within
     * half an hour of each other (always true for a same-every-day plan).
     */
    val fixedWeekdayWake: Boolean
        get() {
            if (!perDay) return true
            val weekdayMornings = listOf(6, 0, 1, 2, 3).map { wakeByDay[it] } // Sun..Thu nights -> Mon..Fri mornings
            return weekdayMornings.max() - weekdayMornings.min() <= 30
        }

    companion object {
        /** 0 = Monday … 6 = Sunday, for the evening of [night]. */
        fun dayIndex(night: Long): Int = LocalDate.ofEpochDay(night).dayOfWeek.value - 1
    }
}

class SettingsStore(
    private val context: Context,
) {
    private object Keys {
        val onboarded = booleanPreferencesKey("onboarded")
        val bedtime = intPreferencesKey("bedtime_min")
        val wake = intPreferencesKey("wake_min")
        val perDay = booleanPreferencesKey("per_day")
        val bedByDay = stringPreferencesKey("bed_by_day")
        val wakeByDay = stringPreferencesKey("wake_by_day")
        val notifications = booleanPreferencesKey("notifications")
        val evening = intPreferencesKey("evening_mode_min")
        val health = booleanPreferencesKey("health_connect")
        val excluded = stringSetPreferencesKey("excluded_apps")
        val retention = intPreferencesKey("retention_days")
        val weekly = booleanPreferencesKey("weekly_summary")
        val randomized = booleanPreferencesKey("randomized_reminders")
        val nEvents = doublePreferencesKey("model_a_n_events")
        val exposure = doublePreferencesKey("model_a_exposure")
        val appliedUntil = longPreferencesKey("model_a_applied_until_ms")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): UserSettings = settings.first()

    suspend fun update(change: (UserSettings) -> UserSettings) {
        context.dataStore.edit { prefs ->
            val s = change(prefs.toSettings())
            prefs[Keys.onboarded] = s.onboarded
            prefs[Keys.bedtime] = s.bedtimeMin
            prefs[Keys.wake] = s.wakeMin
            prefs[Keys.perDay] = s.perDay
            prefs[Keys.bedByDay] = s.bedByDay.joinToString(",")
            prefs[Keys.wakeByDay] = s.wakeByDay.joinToString(",")
            prefs[Keys.notifications] = s.notifications
            prefs[Keys.evening] = s.eveningModeMin
            prefs[Keys.health] = s.healthConnect
            prefs[Keys.excluded] = s.excludedApps
            prefs[Keys.retention] = s.retentionDays
            prefs[Keys.weekly] = s.weeklySummary
            prefs[Keys.randomized] = s.randomizedReminders
        }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    /** Model A's personal offset state: n_events, exposure, and the end of the last session already added. */
    suspend fun modelAState(): Triple<Double, Double, Long> {
        val p = context.dataStore.data.first()
        return Triple(p[Keys.nEvents] ?: 0.0, p[Keys.exposure] ?: 0.0, p[Keys.appliedUntil] ?: 0L)
    }

    suspend fun saveModelAState(
        nEvents: Double,
        exposure: Double,
        appliedUntilMs: Long,
    ) {
        context.dataStore.edit {
            it[Keys.nEvents] = nEvents
            it[Keys.exposure] = exposure
            it[Keys.appliedUntil] = appliedUntilMs
        }
    }

    private fun Preferences.toSettings(): UserSettings {
        val d = UserSettings()
        val bed = this[Keys.bedtime] ?: d.bedtimeMin
        val wake = this[Keys.wake] ?: d.wakeMin
        fun week(
            s: String?,
            fallback: Int,
        ) = s?.split(",")?.mapNotNull { it.toIntOrNull() }?.takeIf { it.size == 7 } ?: List(7) { fallback }
        return UserSettings(
            onboarded = this[Keys.onboarded] ?: d.onboarded,
            bedtimeMin = bed,
            wakeMin = wake,
            perDay = this[Keys.perDay] ?: d.perDay,
            bedByDay = week(this[Keys.bedByDay], bed),
            wakeByDay = week(this[Keys.wakeByDay], wake),
            notifications = this[Keys.notifications] ?: d.notifications,
            eveningModeMin = this[Keys.evening] ?: d.eveningModeMin,
            healthConnect = this[Keys.health] ?: d.healthConnect,
            excludedApps = this[Keys.excluded] ?: d.excludedApps,
            retentionDays = this[Keys.retention] ?: d.retentionDays,
            weeklySummary = this[Keys.weekly] ?: d.weeklySummary,
            randomizedReminders = this[Keys.randomized] ?: d.randomizedReminders,
        )
    }
}
