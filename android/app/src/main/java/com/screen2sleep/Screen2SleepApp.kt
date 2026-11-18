package com.screen2sleep

import android.app.Application
import com.screen2sleep.core.usage.UsageSync
import com.screen2sleep.data.AppDatabase
import com.screen2sleep.data.RoomUsageStore
import com.screen2sleep.settings.SettingsStore
import com.screen2sleep.sleep.SleepRepository
import com.screen2sleep.usage.AndroidUsageSource
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess

/** Holds the app-wide singletons; small enough that no DI framework is needed yet. */
class Screen2SleepApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val usageSync: UsageSync by lazy { UsageSync(AndroidUsageSource(this), RoomUsageStore(database.usageDao())) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val sleep: SleepRepository by lazy {
        SleepRepository(this, database.usageDao(), database.diaryDao(), settings, usageSync)
    }

    override fun onCreate() {
        super.onCreate()
        // Background reads start only once the user has granted usage access.
        if (hasUsageAccess(this)) UsageSyncWorker.schedule(this)
    }
}
