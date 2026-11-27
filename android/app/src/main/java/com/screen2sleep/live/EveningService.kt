package com.screen2sleep.live

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.data.NudgeAction
import com.screen2sleep.settings.UserSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

/**
 * Evening mode: from (bedtime - evening window) until the bedtime, read usage every minute and let the app
 * decide whether to speak. Stops itself at the bedtime; nothing is sent after it. The polling interval is
 * OPEN (pilot); one minute keeps the landmark predictions on time without a noticeable battery cost.
 */
class EveningService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val app = application as Screen2SleepApp
        val bedtimeMin =
            runCatching {
                kotlinx.coroutines.runBlocking {
                    app.settings.current().bedtimeFor(app.sleep.eveningNight(System.currentTimeMillis()))
                }
            }.getOrDefault(24 * 60)
        ServiceCompat.startForeground(
            this,
            Notifications.EVENING_ID,
            Notifications.eveningOngoing(this, bedtimeMin),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        _running.value = true
        if (loop == null) {
            loop =
                scope.launch {
                    while (true) {
                        val s = app.settings.current()
                        val now = System.currentTimeMillis()
                        val night = app.sleep.eveningNight(now)
                        val bedtime = app.sleep.at(night, s.bedtimeFor(night))
                        if (now >= bedtime) break
                        runCatching {
                            app.sleep.refresh()
                            val decision = app.live.check(now)
                            Log.d(TAG, "tick: ${decision ?: "no session past the first landmark"}")
                        }.onFailure { Log.w(TAG, "evening tick failed", it) }
                        delay(TICK_MS)
                    }
                    stopSelf()
                }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        _running.value = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.screen2sleep.STOP_EVENING"
        private const val TAG = "EveningService"
        private const val TICK_MS = 60_000L
        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        /** Call from the app in the foreground (always allowed). */
        fun start(context: Context) = ContextCompat.startForegroundService(context, Intent(context, EveningService::class.java))
    }
}

/** Fires at the start of the evening window; starts evening mode or, if Android refuses, asks with one tap. */
class EveningStartWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Screen2SleepApp
        val s = app.settings.current()
        if (s.onboarded) {
            try {
                EveningService.start(applicationContext)
            } catch (e: Exception) {
                // ForegroundServiceStartNotAllowedException on Android 12+ when started from the background.
                Notifications.promptEvening(applicationContext)
            }
            EveningScheduler.schedule(applicationContext, s)
        }
        return Result.success()
    }
}

object EveningScheduler {
    private const val WORK = "evening-start"

    fun schedule(
        context: Context,
        s: UserSettings,
    ) {
        val app = context.applicationContext as Screen2SleepApp
        val now = System.currentTimeMillis()
        val today = app.sleep.today()
        val next =
            listOf(today, today + 1)
                .map { app.sleep.at(it, s.eveningStartFor(it)) }
                .first { it > now + 60_000L }
        val request =
            OneTimeWorkRequestBuilder<EveningStartWorker>()
                .setInitialDelay(next - now, TimeUnit.MILLISECONDS)
                .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        // The morning reminder follows the same settings, so every place that reschedules the evening does both.
        MorningScheduler.schedule(context, s)
        WeeklyScheduler.schedule(context, s)
    }

    fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(WORK)
}

/** "Tamam", "Bu önemli", "Bu gece sus": saved for the pilot metrics, and the last two also quiet the reminders for the night. */
class NudgeActionReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getLongExtra(EXTRA_ID, -1)
        val action = intent.action ?: return
        Notifications.cancel(context, Notifications.nudgeIdToNotification(id))
        if (id <= 0 || action !in setOf(NudgeAction.OK, NudgeAction.IMPORTANT, NudgeAction.SILENCE)) return
        val pending = goAsync()
        val app = context.applicationContext as Screen2SleepApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.database.nudgeDao().setAction(id, action, System.currentTimeMillis())
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ID = "nudge_id"
    }
}
