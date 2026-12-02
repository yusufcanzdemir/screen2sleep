package com.screen2sleep.live

import com.screen2sleep.data.NightArm
import com.screen2sleep.data.NightArmDao
import com.screen2sleep.settings.UserSettings
import java.security.SecureRandom

/**
 * Within-person randomized pilot: each night evening reminders are on or off with probability 1/2,
 * independently of earlier nights, so a person's reminder and no-reminder nights can be compared.
 * The draw happens once, when evening mode first needs it, and is stored with the plan in force.
 */
class NightArms(
    private val dao: NightArmDao,
    private val coin: () -> Boolean = { random.nextBoolean() },
) {
    /** Tonight's arm, drawing it if needed; null when the person is not in the randomized pilot. */
    suspend fun armFor(
        night: Long,
        s: UserSettings,
        nowMs: Long = System.currentTimeMillis(),
    ): NightArm? {
        if (!s.randomizedReminders) return null
        dao.forNight(night)?.let { return it }
        dao.insertIfAbsent(NightArm(night, coin(), nowMs, s.bedtimeFor(night)))
        return dao.forNight(night)
    }

    private companion object {
        val random = SecureRandom()
    }
}
