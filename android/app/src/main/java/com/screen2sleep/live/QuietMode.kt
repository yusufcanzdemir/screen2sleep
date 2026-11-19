package com.screen2sleep.live

import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * Do Not Disturb, switched only when the person taps. With "Do Not Disturb access" granted it is one tap;
 * without it the system's DND page opens. Screen2Sleep never turns it on by itself.
 */
object QuietMode {
    private fun nm(context: Context) = context.getSystemService(NotificationManager::class.java)

    fun hasAccess(context: Context): Boolean = nm(context).isNotificationPolicyAccessGranted

    fun isOn(context: Context): Boolean =
        nm(context).currentInterruptionFilter.let {
            it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
        }

    /** Turns DND on or off; returns false (and opens the settings page) when the app may not switch it. */
    fun set(
        context: Context,
        on: Boolean,
    ): Boolean {
        if (!hasAccess(context)) {
            openSettings(context)
            return false
        }
        nm(context).setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL,
        )
        return true
    }

    fun openAccessSettings(context: Context) = start(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))

    private fun openSettings(context: Context) {
        if (!start(context, Intent("android.settings.ZEN_MODE_SETTINGS"))) start(context, Intent(Settings.ACTION_SOUND_SETTINGS))
    }

    private fun start(
        context: Context,
        intent: Intent,
    ): Boolean =
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
}
