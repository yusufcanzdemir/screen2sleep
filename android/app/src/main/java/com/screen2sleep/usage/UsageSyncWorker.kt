package com.screen2sleep.usage

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screen2sleep.Screen2SleepApp
import java.util.concurrent.TimeUnit

/**
 * Passive daytime batch read. WorkManager runs it about every 15 minutes, not exactly, so it is
 * never used for live tracking; the evening mode will poll separately.
 */
class UsageSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        // Failures are written to read_log by UsageSync, so the work itself always succeeds.
        val app = applicationContext as Screen2SleepApp
        app.usageSync.sync()
        runCatching { app.sleep.purgeOld(app.settings.current()) }
        com.screen2sleep.widget.YunusWidget.refresh(applicationContext)
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "usage-sync"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<UsageSyncWorker>(15, TimeUnit.MINUTES).build()
            WorkManager
                .getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
