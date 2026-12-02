package com.screen2sleep

import android.app.Application
import com.screen2sleep.core.usage.UsageSync
import com.screen2sleep.data.AppDatabase
import com.screen2sleep.data.RoomUsageStore
import com.screen2sleep.health.HealthSleep
import com.screen2sleep.live.AppCategories
import com.screen2sleep.live.EveningScheduler
import com.screen2sleep.live.LivePredictor
import com.screen2sleep.live.NightArms
import com.screen2sleep.live.Notifications
import com.screen2sleep.pilot.CrashLog
import com.screen2sleep.settings.SettingsStore
import com.screen2sleep.sleep.SleepRepository
import com.screen2sleep.usage.AndroidUsageSource
import com.screen2sleep.usage.UsageSyncWorker
import com.screen2sleep.usage.hasUsageAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Holds the app-wide singletons; small enough that no DI framework is needed yet. */
class Screen2SleepApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val database: AppDatabase by lazy { AppDatabase.create(this) }
    val usageSync: UsageSync by lazy { UsageSync(AndroidUsageSource(this), RoomUsageStore(database.usageDao())) }
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val health: HealthSleep by lazy { HealthSleep(this) }
    val sleep: SleepRepository by lazy {
        SleepRepository(this, database.usageDao(), database.diaryDao(), database.nudgeDao(), database.nightArmDao(), settings, usageSync, health)
    }
    val live: LivePredictor by lazy {
        LivePredictor(this, database.usageDao(), database.nudgeDao(), NightArms(database.nightArmDao()), settings, sleep, AppCategories(this))
    }

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        Notifications.createChannels(this)
        // Background reads start only once the user has granted usage access.
        if (hasUsageAccess(this)) UsageSyncWorker.schedule(this)
        scope.launch {
            val s = settings.current()
            if (s.onboarded) EveningScheduler.schedule(this@Screen2SleepApp, s)
        }
    }
}
