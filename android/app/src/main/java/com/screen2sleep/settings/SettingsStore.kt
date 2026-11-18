package com.screen2sleep.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * The person's own choices. Times are minutes after 00:00 of the evening's date, so a midnight bedtime is
 * 1440 and 00:30 is 1470; this matches Model B's bedtime_min.
 */
data class UserSettings(
    val onboarded: Boolean = false,
    val bedtimeMin: Int = 24 * 60,
    val wakeMin: Int = 8 * 60,
    val fixedWeekdayWake: Boolean = true,
    val notifications: Boolean = true,
    val eveningModeMin: Int = 60,
) {
    val eveningStartMin: Int get() = bedtimeMin - eveningModeMin
}

class SettingsStore(
    private val context: Context,
) {
    private object Keys {
        val onboarded = booleanPreferencesKey("onboarded")
        val bedtime = intPreferencesKey("bedtime_min")
        val wake = intPreferencesKey("wake_min")
        val fixedWake = booleanPreferencesKey("fixed_weekday_wake")
        val notifications = booleanPreferencesKey("notifications")
        val evening = intPreferencesKey("evening_mode_min")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { it.toSettings() }

    suspend fun current(): UserSettings = settings.first()

    suspend fun update(change: (UserSettings) -> UserSettings) {
        context.dataStore.edit { prefs ->
            val s = change(prefs.toSettings())
            prefs[Keys.onboarded] = s.onboarded
            prefs[Keys.bedtime] = s.bedtimeMin
            prefs[Keys.wake] = s.wakeMin
            prefs[Keys.fixedWake] = s.fixedWeekdayWake
            prefs[Keys.notifications] = s.notifications
            prefs[Keys.evening] = s.eveningModeMin
        }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    private fun Preferences.toSettings(): UserSettings {
        val d = UserSettings()
        return UserSettings(
            onboarded = this[Keys.onboarded] ?: d.onboarded,
            bedtimeMin = this[Keys.bedtime] ?: d.bedtimeMin,
            wakeMin = this[Keys.wake] ?: d.wakeMin,
            fixedWeekdayWake = this[Keys.fixedWake] ?: d.fixedWeekdayWake,
            notifications = this[Keys.notifications] ?: d.notifications,
            eveningModeMin = this[Keys.evening] ?: d.eveningModeMin,
        )
    }
}
