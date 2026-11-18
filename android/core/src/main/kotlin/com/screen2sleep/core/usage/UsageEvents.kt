package com.screen2sleep.core.usage

import com.screen2sleep.core.session.AppEvent
import com.screen2sleep.core.session.AppEventType

/**
 * Event type codes from android.app.usage.UsageEvents.Event, copied here so :core stays free of
 * Android imports. Only these types are stored (data minimisation); everything else is dropped.
 */
object UsageEventTypes {
    const val ACTIVITY_RESUMED = 1 // MOVE_TO_FOREGROUND before API 29
    const val ACTIVITY_PAUSED = 2 // MOVE_TO_BACKGROUND before API 29
    const val USER_INTERACTION = 7
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18
    const val DEVICE_SHUTDOWN = 26
    const val DEVICE_STARTUP = 27

    val STORED =
        setOf(
            ACTIVITY_RESUMED,
            ACTIVITY_PAUSED,
            USER_INTERACTION,
            SCREEN_INTERACTIVE,
            SCREEN_NON_INTERACTIVE,
            KEYGUARD_SHOWN,
            KEYGUARD_HIDDEN,
            DEVICE_SHUTDOWN,
            DEVICE_STARTUP,
        )
}

/** One foreground event as read from the device: timestamp, app identity and type. Nothing else. */
data class RawUsageEvent(
    val timestampMs: Long,
    val packageName: String,
    val eventType: Int,
)

/**
 * Maps a stored event onto the session builder's types. Screen and device events return null:
 * how screen-off ends a session is OPEN and will be settled on pilot data.
 */
fun RawUsageEvent.toAppEvent(): AppEvent? {
    val type =
        when (eventType) {
            UsageEventTypes.ACTIVITY_RESUMED -> AppEventType.OPENED
            UsageEventTypes.ACTIVITY_PAUSED -> AppEventType.CLOSED
            UsageEventTypes.USER_INTERACTION -> AppEventType.INTERACTION
            else -> return null
        }
    return AppEvent(timestampMs, packageName, type)
}
