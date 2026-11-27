package com.screen2sleep.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.screen2sleep.Screen2SleepApp
import com.screen2sleep.data.DiaryEntry
import com.screen2sleep.widget.RingsWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * "İyi / Orta / Kötü" on the morning notification: saves last night's diary with the times the notification
 * showed (measured by the phone or a watch, never the plan) and the chosen quality. The full diary can still
 * change it later.
 */
class DiaryQuickReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION) return
        val night = intent.getLongExtra(EXTRA_NIGHT, -1)
        val inBed = intent.getIntExtra(EXTRA_IN_BED, -1)
        val wake = intent.getIntExtra(EXTRA_WAKE, -1)
        val quality = intent.getIntExtra(EXTRA_QUALITY, -1)
        if (night < 0 || inBed < 0 || wake <= inBed || quality !in 1..5) return
        val app = context.applicationContext as Screen2SleepApp
        val pending = goAsync()
        app.scope.launch(Dispatchers.IO) {
            try {
                // Never overwrite a diary the person filled in by hand.
                if (app.database.diaryDao().forNight(night) == null) {
                    app.database.diaryDao().save(
                        DiaryEntry(night, inBed, inBed, QUICK_LATENCY_MIN, 0, wake, quality, System.currentTimeMillis()),
                    )
                }
                NotificationManagerCompat.from(context).cancel(Notifications.MORNING_ID)
                RingsWidget.refresh(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "com.screen2sleep.DIARY_QUICK"
        const val EXTRA_NIGHT = "night"
        const val EXTRA_IN_BED = "inBed"
        const val EXTRA_WAKE = "wake"
        const val EXTRA_QUALITY = "quality"

        /** The diary's "< 15 min" answer, the most common one; the full diary asks for it. */
        const val QUICK_LATENCY_MIN = 8
    }
}
