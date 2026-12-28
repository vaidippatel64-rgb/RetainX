package com.curveguard.app.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.curveguard.app.MainActivity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.CurveGuardDatabase
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.domain.QuietHoursEngine
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Schedules the single most urgent future alarm using AlarmManager.setAlarmClock() so
 * alarms reliably wake Android 15 and Vivo Funtouch OS devices out of Doze mode,
 * always shifted outside Quiet / Class hours.
 */
class AlarmOrchestrator(
    private val context: Context,
    private val db: CurveGuardDatabase,
    private val settingsRepository: SettingsRepository
) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    suspend fun rescheduleAll() {
        val now = System.currentTimeMillis()
        val settings = settingsRepository.getSettings()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone).toEpochDay()

        val chapters = db.chapterDao().getAll()
        val subjects = db.subjectDao().getAll().associateBy { it.id }
        val pendingTasks = db.plannedTaskDao().getAll().filter { !it.isCompleted && it.epochDay >= today }

        data class Candidate(
            val triggerMillis: Long,
            val chapterId: Long,
            val chapterTitle: String,
            val subjectName: String,
            val subjectColor: Long,
            val isImp: Boolean,
            val retentionPercent: Int,
            val snoozeCount: Int
        )

        val candidates = mutableListOf<Candidate>()

        // 1. Overdue or upcoming forgetting-curve chapters
        for (ch in chapters) {
            if (ch.status == ChapterStatus.NOT_STARTED) continue
            val subj = subjects[ch.subjectId]
            val targetTime = ch.nextReviewMillis ?: continue
            val effectiveTarget = maxOf(targetTime, now + 60_000L)
            val shifted = QuietHoursEngine.nextFreeEpochMillis(
                requestedMillis = effectiveTarget,
                weeklySlots = weekly,
                dailyOverrides = daily,
                muteUntilEpochMillis = settings.muteUntilEpochMillis,
                zoneId = zone
            )
            val retPct = (ForgettingCurveEngine.currentRetention(ch, shifted) * 100).roundToInt()
            val snoozes = pendingTasks.firstOrNull { it.epochDay == today && it.chapterId == ch.id }?.snoozeCount ?: 0
            candidates.add(
                Candidate(
                    triggerMillis = shifted,
                    chapterId = ch.id,
                    chapterTitle = ch.title,
                    subjectName = subj?.name ?: "Study",
                    subjectColor = subj?.colorHex ?: 0xFF22D3EE,
                    isImp = ch.isImpChapter,
                    retentionPercent = retPct,
                    snoozeCount = snoozes
                )
            )
        }

        // 2. Planned roadmap tasks
        for (task in pendingTasks) {
            val ch = chapters.firstOrNull { it.id == task.chapterId } ?: continue
            val subj = subjects[task.subjectId]
            val effectiveTarget = maxOf(task.scheduledAlarmMillis, now + 60_000L)
            val shifted = QuietHoursEngine.nextFreeEpochMillis(
                requestedMillis = effectiveTarget,
                weeklySlots = weekly,
                dailyOverrides = daily,
                muteUntilEpochMillis = settings.muteUntilEpochMillis,
                zoneId = zone
            )
            val retPct = if (ch.status == ChapterStatus.NOT_STARTED) 100 else {
                (ForgettingCurveEngine.currentRetention(ch, shifted) * 100).roundToInt()
            }
            candidates.add(
                Candidate(
                    triggerMillis = shifted,
                    chapterId = ch.id,
                    chapterTitle = ch.title,
                    subjectName = subj?.name ?: "Exam Plan",
                    subjectColor = subj?.colorHex ?: 0xFF22D3EE,
                    isImp = task.isImpTask || ch.isImpChapter,
                    retentionPercent = retPct,
                    snoozeCount = task.snoozeCount
                )
            )
        }

        cancelExistingAlarm()
        val next = candidates.minWithOrNull(
            compareBy<Candidate> { it.triggerMillis }
                .thenByDescending { it.isImp }
        ) ?: return

        armAlarmClock(
            triggerMillis = next.triggerMillis,
            chapterId = next.chapterId,
            chapterTitle = next.chapterTitle,
            subjectName = next.subjectName,
            subjectColor = next.subjectColor,
            isImp = next.isImp,
            retentionPercent = next.retentionPercent,
            snoozeCount = next.snoozeCount,
            isTestAlarm = false
        )
    }

    fun scheduleSnoozeAlarm(
        delayMinutes: Int,
        chapterId: Long,
        chapterTitle: String,
        subjectName: String,
        subjectColor: Long,
        isImp: Boolean,
        retentionPercent: Int,
        snoozeCount: Int
    ) {
        val trigger = System.currentTimeMillis() + delayMinutes * 60_000L
        armAlarmClock(
            triggerMillis = trigger,
            chapterId = chapterId,
            chapterTitle = chapterTitle,
            subjectName = subjectName,
            subjectColor = subjectColor,
            isImp = isImp,
            retentionPercent = retentionPercent,
            snoozeCount = snoozeCount,
            isTestAlarm = false
        )
    }

    fun scheduleTestAlarmInSeconds(seconds: Int = 10) {
        val trigger = System.currentTimeMillis() + seconds * 1000L
        armAlarmClock(
            triggerMillis = trigger,
            chapterId = -1L,
            chapterTitle = "Virtual Memory & Page Replacement (Test)",
            subjectName = "Operating Systems",
            subjectColor = 0xFFF59E0B,
            isImp = true,
            retentionPercent = 78,
            snoozeCount = 0,
            isTestAlarm = true
        )
    }

    private fun armAlarmClock(
        triggerMillis: Long,
        chapterId: Long,
        chapterTitle: String,
        subjectName: String,
        subjectColor: Long,
        isImp: Boolean,
        retentionPercent: Int,
        snoozeCount: Int,
        isTestAlarm: Boolean
    ) {
        val broadcastIntent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(EXTRA_CHAPTER_ID, chapterId)
            putExtra(EXTRA_CHAPTER_TITLE, chapterTitle)
            putExtra(EXTRA_SUBJECT_NAME, subjectName)
            putExtra(EXTRA_SUBJECT_COLOR, subjectColor)
            putExtra(EXTRA_IS_IMP, isImp)
            putExtra(EXTRA_RETENTION_PCT, retentionPercent)
            putExtra(EXTRA_SNOOZE_COUNT, snoozeCount)
            putExtra(EXTRA_IS_TEST_ALARM, isTestAlarm)
        }
        val opIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ALARM,
            broadcastIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val showIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_SHOW,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }

        try {
            if (canExact) {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(triggerMillis, showIntent),
                    opIntent
                )
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, opIntent)
            }
            Log.i("CurveGuard", "Armed alarm for '$chapterTitle' at $triggerMillis (exact=$canExact)")
        } catch (se: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, opIntent)
            Log.w("CurveGuard", "Fell back to inexact alarm due to SecurityException", se)
        }
    }

    private fun cancelExistingAlarm() {
        val opIntent = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_ALARM,
            Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(opIntent)
    }

    companion object {
        const val REQUEST_CODE_ALARM = 1001
        const val REQUEST_CODE_SHOW = 1002
        const val EXTRA_CHAPTER_ID = "extra_chapter_id"
        const val EXTRA_CHAPTER_TITLE = "extra_chapter_title"
        const val EXTRA_SUBJECT_NAME = "extra_subject_name"
        const val EXTRA_SUBJECT_COLOR = "extra_subject_color"
        const val EXTRA_IS_IMP = "extra_is_imp"
        const val EXTRA_RETENTION_PCT = "extra_retention_pct"
        const val EXTRA_SNOOZE_COUNT = "extra_snooze_count"
        const val EXTRA_IS_TEST_ALARM = "extra_is_test_alarm"
    }
}
