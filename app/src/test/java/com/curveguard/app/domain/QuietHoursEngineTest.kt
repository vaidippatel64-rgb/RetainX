package com.curveguard.app.domain

import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class QuietHoursEngineTest {

    private val zone = ZoneId.of("UTC")
    private val sunday = LocalDate.of(2026, 12, 13) // DayOfWeek = 7 (Sunday)
    private val epochDay = sunday.toEpochDay()

    private fun buildWeeklySlots(quietHoursOnSunday: Set<Int>): List<WeeklyQuietSlotEntity> {
        val list = mutableListOf<WeeklyQuietSlotEntity>()
        for (d in 1..7) {
            for (h in 0..23) {
                val quiet = if (d == 7) h in quietHoursOnSunday else h in 0..6
                list.add(WeeklyQuietSlotEntity(d, h, quiet))
            }
        }
        return list
    }

    @Test
    fun `daily override beats weekly template in both directions`() {
        val weekly = buildWeeklySlots(quietHoursOnSunday = setOf(10, 11, 12))
        val overrides = listOf(
            DailyQuietOverrideEntity(epochDay, hour = 11, isQuiet = false), // Free class gap
            DailyQuietOverrideEntity(epochDay, hour = 16, isQuiet = true)   // Unexpected errand
        )

        val at11 = sunday.atTime(11, 30).atZone(zone).toInstant().toEpochMilli()
        val at16 = sunday.atTime(16, 15).atZone(zone).toInstant().toEpochMilli()
        val at10 = sunday.atTime(10, 10).atZone(zone).toInstant().toEpochMilli()

        assertFalse("Hour 11 overridden to Free", QuietHoursEngine.isQuietAt(at11, weekly, overrides, 0L, zone))
        assertTrue("Hour 16 overridden to Quiet", QuietHoursEngine.isQuietAt(at16, weekly, overrides, 0L, zone))
        assertTrue("Hour 10 remains Quiet per weekly base", QuietHoursEngine.isQuietAt(at10, weekly, overrides, 0L, zone))
    }

    @Test
    fun `nextFreeEpochMillis shifts colliding alarm to next free hour`() {
        val weekly = buildWeeklySlots(quietHoursOnSunday = setOf(14, 15))
        val requested = sunday.atTime(14, 20).atZone(zone).toInstant().toEpochMilli()
        val expected = sunday.atTime(16, 0).atZone(zone).toInstant().toEpochMilli()

        val actual = QuietHoursEngine.nextFreeEpochMillis(requested, weekly, emptyList(), 0L, zone)
        assertEquals(expected, actual)
    }

    @Test
    fun `temporary mute overrides free hours until expiry`() {
        val weekly = buildWeeklySlots(quietHoursOnSunday = emptySet())
        val now = sunday.atTime(15, 0).atZone(zone).toInstant().toEpochMilli()
        val muteUntil = now + 3_600_000L // until 16:00

        assertTrue(QuietHoursEngine.isQuietAt(now + 600_000L, weekly, emptyList(), muteUntil, zone))
        val shifted = QuietHoursEngine.nextFreeEpochMillis(now, weekly, emptyList(), muteUntil, zone)
        assertTrue(shifted >= muteUntil)
    }
}
