package com.curveguard.app.domain

import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

data class HourSlotStatus(
    val hour: Int,
    val isQuiet: Boolean,
    val isOverride: Boolean
)

data class QuietWindowStatus(
    val isQuietNow: Boolean,
    val isMutedTemporarily: Boolean,
    val summaryLabel: String,
    val freeHoursRemainingToday: Int
)

/**
 * Evaluates effective Quiet / Class hours from weekly base slots, per-day hourly overrides,
 * and instant temporary mutes (e.g. "Unexpected Class / Outing Mute 1h").
 */
object QuietHoursEngine {

    fun isQuietAt(
        epochMillis: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        muteUntilEpochMillis: Long = 0L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Boolean {
        if (muteUntilEpochMillis > epochMillis) {
            return true
        }
        val zdt = Instant.ofEpochMilli(epochMillis).atZone(zoneId)
        val epochDay = zdt.toLocalDate().toEpochDay()
        val hour = zdt.hour
        val dayOfWeek = zdt.dayOfWeek.value // 1=Mon..7=Sun

        val override = dailyOverrides.firstOrNull { it.epochDay == epochDay && it.hour == hour }
        if (override != null) return override.isQuiet

        return weeklySlots.firstOrNull { it.dayOfWeek == dayOfWeek && it.hour == hour }?.isQuiet ?: false
    }

    fun getEffectiveDaySlots(
        epochDay: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<HourSlotStatus> {
        val date = LocalDate.ofEpochDay(epochDay)
        val dayOfWeek = date.dayOfWeek.value
        val dayWeeklyMap = weeklySlots
            .filter { it.dayOfWeek == dayOfWeek }
            .associateBy { it.hour }
        val dayOverrideMap = dailyOverrides
            .filter { it.epochDay == epochDay }
            .associateBy { it.hour }

        return (0..23).map { hour ->
            val override = dayOverrideMap[hour]
            if (override != null) {
                HourSlotStatus(hour = hour, isQuiet = override.isQuiet, isOverride = true)
            } else {
                HourSlotStatus(
                    hour = hour,
                    isQuiet = dayWeeklyMap[hour]?.isQuiet ?: false,
                    isOverride = false
                )
            }
        }
    }

    fun freeHoursForDay(
        epochDay: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<Int> {
        return getEffectiveDaySlots(epochDay, weeklySlots, dailyOverrides, zoneId)
            .filter { !it.isQuiet }
            .map { it.hour }
    }

    fun countFreeStudyHours(
        epochDay: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Int {
        return freeHoursForDay(epochDay, weeklySlots, dailyOverrides, zoneId).size
    }

    /**
     * Returns [requestedMillis] if it lands inside a Free Study hour, or advances cleanly
     * to the earliest Free Study minute/hour boundary (respecting temporary mutes and overrides).
     */
    fun nextFreeEpochMillis(
        requestedMillis: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        muteUntilEpochMillis: Long = 0L,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val startCandidate = maxOf(requestedMillis, muteUntilEpochMillis)
        if (!isQuietAt(startCandidate, weeklySlots, dailyOverrides, muteUntilEpochMillis, zoneId)) {
            return startCandidate
        }

        // Advance hour-by-hour from the next hour boundary for up to 14 days
        var zdt = Instant.ofEpochMilli(startCandidate).atZone(zoneId)
            .withMinute(0)
            .withSecond(0)
            .withNano(0)
            .plusHours(1)

        val maxChecks = 14 * 24
        repeat(maxChecks) {
            val candidateMillis = zdt.toInstant().toEpochMilli()
            if (!isQuietAt(candidateMillis, weeklySlots, dailyOverrides, muteUntilEpochMillis, zoneId)) {
                return candidateMillis
            }
            zdt = zdt.plusHours(1)
        }
        return startCandidate
    }

    fun describeCurrentWindow(
        nowMillis: Long,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        muteUntilEpochMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): QuietWindowStatus {
        val nowZdt = Instant.ofEpochMilli(nowMillis).atZone(zoneId)
        val todayEpoch = nowZdt.toLocalDate().toEpochDay()
        val slots = getEffectiveDaySlots(todayEpoch, weeklySlots, dailyOverrides, zoneId)
        val remainingFree = slots.count { !it.isQuiet && it.hour >= nowZdt.hour }

        if (muteUntilEpochMillis > nowMillis) {
            val mins = ((muteUntilEpochMillis - nowMillis) / 60_000L).coerceAtLeast(1L)
            return QuietWindowStatus(
                isQuietNow = true,
                isMutedTemporarily = true,
                summaryLabel = "Muted for ${mins}m · Alarms paused",
                freeHoursRemainingToday = remainingFree
            )
        }

        val currentlyQuiet = isQuietAt(nowMillis, weeklySlots, dailyOverrides, 0L, zoneId)
        var cursor: ZonedDateTime = nowZdt.withMinute(0).withSecond(0).withNano(0).plusHours(1)
        var foundLabel = ""
        for (i in 1..24) {
            val millis = cursor.toInstant().toEpochMilli()
            val q = isQuietAt(millis, weeklySlots, dailyOverrides, 0L, zoneId)
            if (q != currentlyQuiet) {
                foundLabel = formatHour(cursor.hour)
                break
            }
            cursor = cursor.plusHours(1)
        }

        val label = if (currentlyQuiet) {
            if (foundLabel.isNotEmpty()) "Quiet/Class until $foundLabel" else "Quiet/Class active"
        } else {
            if (foundLabel.isNotEmpty()) "Free Study until $foundLabel" else "Free Study all day"
        }

        return QuietWindowStatus(
            isQuietNow = currentlyQuiet,
            isMutedTemporarily = false,
            summaryLabel = label,
            freeHoursRemainingToday = remainingFree
        )
    }

    fun formatHour(hour24: Int): String {
        val h = ((hour24 % 24) + 24) % 24
        return when {
            h == 0 -> "12 AM"
            h < 12 -> "$h AM"
            h == 12 -> "12 PM"
            else -> "${h - 12} PM"
        }
    }
}
