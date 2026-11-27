package com.screen2sleep.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.screen2sleep.R
import com.screen2sleep.settings.UserSettings
import java.util.Calendar

/**
 * Hands the planned wake time to the phone's own clock app, which shows the alarm for the person to confirm.
 * Screen2Sleep keeps no alarm of its own. A same-every-day plan repeats daily; a by-day plan sets the next
 * morning only, since its times change from day to day.
 */
object WakeAlarm {
    /** Wake time of the next morning, minutes after 00:00. */
    fun nextWake(
        s: UserSettings,
        now: EveningClock = eveningClock(),
    ): Int = s.wakeFor(now.lookingAhead().night)

    fun intent(
        context: Context,
        s: UserSettings,
    ): Intent {
        val wake = nextWake(s)
        return Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, wake / 60)
            .putExtra(AlarmClock.EXTRA_MINUTES, wake % 60)
            .putExtra(AlarmClock.EXTRA_MESSAGE, context.getString(R.string.alarm_label))
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .apply {
                if (!s.perDay) {
                    val every = arrayListOf(Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY)
                    putExtra(AlarmClock.EXTRA_DAYS, every)
                }
            }
    }

    /** False when the phone has no clock app that takes alarms. */
    fun open(
        context: Context,
        s: UserSettings,
    ): Boolean =
        try {
            context.startActivity(intent(context, s))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
}
