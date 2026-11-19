package com.screen2sleep.live

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/** Sunday evening: one short summary of the week, only if there was data and it is still before the evening mode. */
class WeeklyWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Screen2SleepApp
        val s = app.settings.current()
        if (s.onboarded && s.notifications && s.weeklySummary) {
            val today = app.sleep.today()
            val beforeEvening = System.currentTimeMillis() < app.sleep.at(today, s.eveningStartFor(today))
            val week = runCatching { app.sleep.stats(s, 7) }.getOrNull()
            if (beforeEvening && week != null && week.nightsWithData > 0) Notifications.postWeekly(applicationContext, week)
        }
        if (s.onboarded) WeeklyScheduler.schedule(applicationContext, s)
        return Result.success()
    }
}

object WeeklyScheduler {
    private const val WORK = "weekly-summary"
    private const val AT_MIN = 19 * 60

    fun schedule(
        context: Context,
        s: UserSettings,
    ) {
        val wm = WorkManager.getInstance(context)
        if (!s.weeklySummary) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val app = context.applicationContext as Screen2SleepApp
        val now = System.currentTimeMillis()
        val today = app.sleep.today()
        val next =
            (0L..7L)
                .map { today + it }
                .filter { LocalDate.ofEpochDay(it).dayOfWeek == DayOfWeek.SUNDAY }
                .map { app.sleep.at(it, AT_MIN) }
                .first { it > now + 60_000L }
        wm.enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<WeeklyWorker>().setInitialDelay(next - now, TimeUnit.MILLISECONDS).build(),
        )
    }
}
