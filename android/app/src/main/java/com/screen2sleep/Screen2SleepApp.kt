package com.screen2sleep

import android.app.Application
import com.screen2sleep.core.usage.UsageSync
import com.screen2sleep.data.AppDatabase
import com.screen2sleep.data.RoomUsageStore
import com.screen2sleep.usage.AndroidUsageSource
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess

/** Holds the app-wide singletons; small enough that no DI framework is needed yet. */
class Screen2SleepApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val usageSync: UsageSync by lazy { UsageSync(AndroidUsageSource(this), RoomUsageStore(database.usageDao())) }

    override fun onCreate() {
        super.onCreate()
        // Background reads start only once the user has granted usage access.
        if (hasUsageAccess(this)) UsageSyncWorker.schedule(this)
    }
}
