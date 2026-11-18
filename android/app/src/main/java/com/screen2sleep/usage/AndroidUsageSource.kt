package com.screen2sleep.usage

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.screen2sleep.core.usage.RawUsageEvent
import com.screen2sleep.core.usage.UsageSource

/** Reads foreground events with UsageStatsManager.queryEvents(); needs usage access granted in system settings. */
class AndroidUsageSource(
    private val context: Context,
) : UsageSource {
    override fun hasAccess(): Boolean = hasUsageAccess(context)

    override fun read(
        startMs: Long,
        endMs: Long,
    ): List<RawUsageEvent> {
        val manager = context.getSystemService(UsageStatsManager::class.java)
        // Null when the user is locked (before first unlock after boot) or the service is unavailable.
        val events =
            manager.queryEvents(startMs, endMs)
                ?: throw IllegalStateException("queryEvents returned null")
        val out = mutableListOf<RawUsageEvent>()
        val e = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(e)
            out += RawUsageEvent(e.timeStamp, e.packageName, e.eventType)
        }
        return out
    }
}

fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(AppOpsManager::class.java)
    val mode =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
    return if (mode == AppOpsManager.MODE_DEFAULT) {
        context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
    } else {
        mode == AppOpsManager.MODE_ALLOWED
    }
}

/** Opens the system screen where the user grants usage access; it cannot be requested with a dialog. */
fun usageAccessSettingsIntent(): Intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
