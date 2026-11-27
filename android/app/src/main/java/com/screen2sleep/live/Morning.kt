package com.screen2sleep.live

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.settings.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.TimeUnit

/** Half an hour after the usual wake time: one gentle reminder, only if last night's diary is still empty. */
class MorningWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Screen2SleepApp
        val s = app.settings.current()
        if (s.onboarded) {
            if (s.notifications && app.sleep.needsDiary()) {
                Notifications.postMorning(applicationContext, runCatching { app.sleep.diaryDraft(s) }.getOrNull())
            }
            MorningScheduler.schedule(applicationContext, s)
        }
        return Result.success()
    }
}

object MorningScheduler {
    private const val WORK = "morning-diary"
    private const val AFTER_WAKE_MIN = 30

    fun schedule(
        context: Context,
        s: UserSettings,
    ) {
        val app = context.applicationContext as Screen2SleepApp
        val now = System.currentTimeMillis()
        val today = app.sleep.today()
        val next =
            listOf(today, today + 1)
                .map { app.sleep.at(it, s.wakeFor(it - 1) + AFTER_WAKE_MIN) }
                .first { it > now + 60_000L }
        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<MorningWorker>().setInitialDelay(next - now, TimeUnit.MILLISECONDS).build(),
        )
    }
}

/** Set when a notification asks the app to open the morning diary. */
object LaunchRequests {
    const val EXTRA_OPEN = "open"
    const val OPEN_DIARY = "diary"
    const val OPEN_RINGS = "rings"
    const val OPEN_STATS = "stats"
    val openDiary = MutableStateFlow(false)
    val openRings = MutableStateFlow(false)
    val openStats = MutableStateFlow(false)
}
