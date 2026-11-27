package com.screen2sleep.live

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent

/**
 * Opens the phone's own sleep mode where the person turns it on: Samsung's Modes and Routines, else Digital
 * Wellbeing (Bedtime mode), else Android's Modes / Do Not Disturb settings. Screen2Sleep changes nothing itself.
 */
object SleepModeShortcut {
    private val APPS = listOf("com.samsung.android.app.routines", "com.google.android.apps.wellbeing")

    fun open(context: Context): Boolean {
        val pm = context.packageManager
        // "android.settings.ZEN_MODE_SETTINGS" has no public constant; it opens Modes on Android 15+.
        val candidates = APPS.mapNotNull { pm.getLaunchIntentForPackage(it) } + Intent("android.settings.ZEN_MODE_SETTINGS")
        for (i in candidates) {
            try {
                context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            } catch (_: ActivityNotFoundException) {
            } catch (_: SecurityException) {
            }
        }
        return false
    }
}
