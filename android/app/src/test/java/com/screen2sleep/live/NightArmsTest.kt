package com.screen2sleep.live

import com.screen2sleep.data.NightArm
import com.screen2sleep.data.NightArmDao
import com.screen2sleep.settings.UserSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NightArmsTest {
    private class FakeDao : NightArmDao {
        val rows = sortedMapOf<Long, NightArm>()

        override suspend fun insertIfAbsent(arm: NightArm): Long {
            if (arm.night in rows) return -1
            rows[arm.night] = arm
            return arm.night
        }

        override suspend fun forNight(night: Long) = rows[night]

        override suspend fun all() = rows.values.toList()

        override suspend fun deleteAll() = rows.clear()
    }

    private val on = UserSettings(randomizedReminders = true, bedtimeMin = 23 * 60 + 30)

    @Test
    fun noArmOutsideThePilot() =
        runBlocking {
            val dao = FakeDao()
            assertNull(NightArms(dao) { true }.armFor(100, UserSettings(), 0))
            assertTrue(dao.rows.isEmpty())
        }

    @Test
    fun drawnOnceAndKeptForTheNight() =
        runBlocking {
            val dao = FakeDao()
            var flips = 0
            val arms = NightArms(dao) { flips++ % 2 == 0 }
            val first = arms.armFor(100, on, 1_000)!!
            // Later ticks the same night, even after the plan changes, keep the first draw and its plan.
            repeat(5) { arms.armFor(100, on.copy(bedtimeMin = 0), 2_000) }
            assertEquals(1, flips)
            assertEquals(first, dao.forNight(100))
            assertEquals(23 * 60 + 30, first.plannedBedMin)
            assertTrue(first.remindersOn)
            assertEquals(false, arms.armFor(101, on, 3_000)!!.remindersOn)
        }

    @Test
    fun secureCoinIsRoughlyBalanced() =
        runBlocking {
            val dao = FakeDao()
            val arms = NightArms(dao)
            for (night in 0L until 2_000L) arms.armFor(night, on, 0)
            val share = dao.rows.values.count { it.remindersOn } / 2_000.0
            assertTrue("share on = $share", share in 0.45..0.55)
        }
}
