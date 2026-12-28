package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.ReviewLogEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

data class VaultTimetableEntry(
    val epochDay: Long,
    val chapterId: Long,
    val subjectId: Long,
    val passNumber: Int,
    val dayLabel: String,
    val isDueOrOverdue: Boolean,
    val retentionAtPass: Double,
    val isImpChapter: Boolean
)

data class CurvePoint(
    val dayOffsetFromFirst: Double,
    val retention: Double,
    val isReviewMarker: Boolean = false
)

data class ForgettingCurveData(
    val historyPoints: List<CurvePoint>,
    val futurePoints: List<CurvePoint>,
    val currentRetention: Double,
    val targetRetention: Double,
    val daysUntilThreshold: Double,
    val currentDayOffset: Double
)

data class RevisionOutcome(
    val updatedChapter: ChapterEntity,
    val reviewLog: ReviewLogEntity
)

/**
 * Hybrid Ebbinghaus + FSRS-Lite forgetting-curve engine tailored for chapter-level study.
 *
 * Uses retrievability R(t) = (1 + t / (9 * S))^(-1), where S is memory stability in days
 * (at t = S, R = 0.90). Standard chapters trigger revision at 85% retention, while 80/20 IMP
 * chapters tighten the safety threshold to 92%.
 */
object ForgettingCurveEngine {
    const val DAY_MS = 86_400_000.0
    const val REGULAR_TARGET_RETENTION = 0.85
    const val IMP_TARGET_RETENTION = 0.92

    const val RATING_FORGOT = 1
    const val RATING_HARD = 2
    const val RATING_GOOD = 3
    const val RATING_EASY = 4

    fun targetRetentionFor(isImpChapter: Boolean): Double {
        return if (isImpChapter) IMP_TARGET_RETENTION else REGULAR_TARGET_RETENTION
    }

    fun computeRetrievability(stabilityDays: Double, elapsedDays: Double): Double {
        val safeStability = max(0.1, stabilityDays)
        val safeElapsed = max(0.0, elapsedDays)
        return (1.0 + safeElapsed / (9.0 * safeStability)).pow(-1.0).coerceIn(0.0, 1.0)
    }

    fun currentRetention(chapter: ChapterEntity, nowMillis: Long): Double {
        val last = chapter.lastReviewedMillis ?: return 0.0
        val elapsedDays = max(0.0, (nowMillis - last) / DAY_MS)
        return computeRetrievability(chapter.stabilityDays, elapsedDays)
    }

    fun daysUntilTargetThreshold(stabilityDays: Double, targetRetention: Double): Double {
        val safeTarget = targetRetention.coerceIn(0.1, 0.99)
        return max(0.25, 9.0 * max(0.1, stabilityDays) * (1.0 / safeTarget - 1.0))
    }

    /**
     * Marks a chapter as newly studied on [completedOnEpochDay] (today or back-dated) and
     * starts its individual forgetting-curve countdown from that day.
     */
    fun logInitialStudyOnDate(
        chapter: ChapterEntity,
        completedOnEpochDay: Long,
        nowMillis: Long,
        examDateEpochDay: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ChapterEntity {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().toEpochDay()
        val loggedAtMillis = if (completedOnEpochDay >= today) {
            nowMillis
        } else {
            val chosen = LocalDate.ofEpochDay(completedOnEpochDay).atTime(20, 0).atZone(zoneId).toInstant().toEpochMilli()
            min(nowMillis, chosen)
        }
        val initialStability = when (chapter.difficulty) {
            1 -> 1.6
            3 -> 1.0
            else -> 1.3
        }
        val initialDifficulty = when (chapter.difficulty) {
            1 -> 3.5
            3 -> 7.0
            else -> 5.0
        }
        val nextMillis = computeCompressedNextMillis(
            nowMillis = loggedAtMillis,
            rawDays = 1.0,
            examDateEpochDay = examDateEpochDay,
            zoneId = zoneId
        )
        return chapter.copy(
            status = ChapterStatus.STUDIED,
            reviewCount = 0,
            stabilityDays = initialStability,
            fsrsDifficulty = initialDifficulty,
            lastReviewedMillis = loggedAtMillis,
            nextReviewMillis = nextMillis
        )
    }

    /**
     * Marks a chapter as newly studied today and schedules its first Ebbinghaus revision pass.
     */
    fun logInitialStudy(
        chapter: ChapterEntity,
        nowMillis: Long,
        examDateEpochDay: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ChapterEntity {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().toEpochDay()
        return logInitialStudyOnDate(chapter, today, nowMillis, examDateEpochDay, zoneId)
    }

    /**
     * Records a completed revision with a 4-level recall rating (1=Forgot..4=Easy),
     * updates FSRS stability/difficulty, and computes the next reminder timestamp.
     */
    fun recordRevision(
        chapter: ChapterEntity,
        recallRating: Int,
        durationMinutes: Int,
        nowMillis: Long,
        examDateEpochDay: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): RevisionOutcome {
        val retentionBefore = if (chapter.lastReviewedMillis != null) {
            currentRetention(chapter, nowMillis)
        } else {
            1.0
        }
        val (newStability, newDifficulty, rawDays) = computeNextParameters(
            chapter = chapter,
            recallRating = recallRating
        )
        val nextReviewMillis = computeCompressedNextMillis(
            nowMillis = nowMillis,
            rawDays = rawDays,
            examDateEpochDay = examDateEpochDay,
            zoneId = zoneId
        )
        val newReviewCount = chapter.reviewCount + 1
        val newStatus = if (newReviewCount >= 3 && newStability >= 15.0 && recallRating >= RATING_GOOD) {
            ChapterStatus.MASTERED
        } else {
            ChapterStatus.STUDIED
        }

        val updated = chapter.copy(
            status = newStatus,
            stabilityDays = newStability,
            fsrsDifficulty = newDifficulty,
            reviewCount = newReviewCount,
            lastReviewedMillis = nowMillis,
            nextReviewMillis = nextReviewMillis
        )
        val log = ReviewLogEntity(
            chapterId = chapter.id,
            reviewedAtMillis = nowMillis,
            durationMinutes = durationMinutes.coerceAtLeast(1),
            recallRating = recallRating,
            retentionBefore = retentionBefore,
            stabilityAfter = newStability
        )
        return RevisionOutcome(updatedChapter = updated, reviewLog = log)
    }

    /**
     * Predicts the exact scheduled interval in days for each recall button so the UI can show
     * labels like "Good · 4d" before the student taps.
     */
    fun previewNextIntervalDays(
        chapter: ChapterEntity,
        recallRating: Int,
        nowMillis: Long,
        examDateEpochDay: Long? = null,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Double {
        val (_, _, rawDays) = computeNextParameters(chapter, recallRating)
        val nextMillis = computeCompressedNextMillis(nowMillis, rawDays, examDateEpochDay, zoneId)
        return max(0.25, (nextMillis - nowMillis) / DAY_MS)
    }

    private fun computeNextParameters(
        chapter: ChapterEntity,
        recallRating: Int
    ): Triple<Double, Double, Double> {
        val s = max(0.8, chapter.stabilityDays)
        val d = chapter.fsrsDifficulty.coerceIn(1.0, 10.0)
        val (newStability, newDifficulty) = when (recallRating) {
            RATING_FORGOT -> 1.0 to min(10.0, d + 1.5)
            RATING_HARD -> max(1.2, s * 1.35) to min(10.0, d + 0.6)
            RATING_EASY -> max(2.0, s * (3.1 - 0.1 * d)) to max(1.0, d - 0.7)
            else -> max(1.5, s * (2.4 - 0.1 * d)) to d
        }
        val target = targetRetentionFor(chapter.isImpChapter)
        val rawDays = if (recallRating == RATING_FORGOT) {
            1.0
        } else {
            max(1.0, daysUntilTargetThreshold(newStability, target))
        }
        return Triple(newStability, newDifficulty, rawDays)
    }

    internal fun computeCompressedNextMillis(
        nowMillis: Long,
        rawDays: Double,
        examDateEpochDay: Long?,
        zoneId: ZoneId
    ): Long {
        if (examDateEpochDay == null) {
            return nowMillis + (rawDays * DAY_MS).toLong()
        }
        val today = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().toEpochDay()
        val daysToExam = (examDateEpochDay - today).toDouble()
        val effectiveDays = when {
            daysToExam < 0.0 -> rawDays
            daysToExam < 1.5 -> 0.35 // Exam is today or tomorrow: quick same-day / next-morning pass
            daysToExam <= 3.0 -> min(rawDays, max(1.0, daysToExam - 1.0))
            else -> {
                val maxBeforeExam = daysToExam - 1.0
                if (rawDays > daysToExam / 2.0) {
                    max(1.0, min(maxBeforeExam, (daysToExam - 1.0) / 2.0))
                } else {
                    min(rawDays, maxBeforeExam)
                }
            }
        }
        return nowMillis + (effectiveDays * DAY_MS).toLong()
    }

    /**
     * Builds historical decay + revision spike points and a 30-day predicted forgetting curve
     * for Canvas plotting on ChapterDetailScreen.
     */
    fun buildCurveSeries(
        chapter: ChapterEntity,
        logs: List<ReviewLogEntity>,
        nowMillis: Long,
        daysAhead: Int = 21
    ): ForgettingCurveData {
        val target = targetRetentionFor(chapter.isImpChapter)
        val sortedLogs = logs.sortedBy { it.reviewedAtMillis }
        val firstReviewMillis = sortedLogs.firstOrNull()?.reviewedAtMillis
            ?: chapter.lastReviewedMillis
            ?: nowMillis

        val historyPoints = mutableListOf<CurvePoint>()
        if (chapter.lastReviewedMillis == null && sortedLogs.isEmpty()) {
            // Preview baseline curve for a chapter not started yet
            for (step in 0..14) {
                val t = step * 1.0
                historyPoints.add(CurvePoint(t, computeRetrievability(1.3, t), isReviewMarker = step == 0))
            }
            return ForgettingCurveData(
                historyPoints = emptyList(),
                futurePoints = historyPoints,
                currentRetention = 0.0,
                targetRetention = target,
                daysUntilThreshold = daysUntilTargetThreshold(1.3, target),
                currentDayOffset = 0.0
            )
        }

        val currentOffset = max(0.0, (nowMillis - firstReviewMillis) / DAY_MS)
        if (sortedLogs.isNotEmpty()) {
            var prevTime = firstReviewMillis
            var prevStability = 1.3
            historyPoints.add(CurvePoint(0.0, 1.0, isReviewMarker = true))
            for (log in sortedLogs) {
                val segmentDays = max(0.0, (log.reviewedAtMillis - prevTime) / DAY_MS)
                val segStartOffset = max(0.0, (prevTime - firstReviewMillis) / DAY_MS)
                if (segmentDays > 0.05) {
                    val steps = 8
                    for (i in 1..steps) {
                        val dt = segmentDays * i / steps
                        historyPoints.add(
                            CurvePoint(
                                dayOffsetFromFirst = segStartOffset + dt,
                                retention = computeRetrievability(prevStability, dt),
                                isReviewMarker = false
                            )
                        )
                    }
                }
                val reviewOffset = max(0.0, (log.reviewedAtMillis - firstReviewMillis) / DAY_MS)
                historyPoints.add(CurvePoint(reviewOffset, 1.0, isReviewMarker = true))
                prevTime = log.reviewedAtMillis
                prevStability = log.stabilityAfter
            }
            val tailDays = max(0.0, (nowMillis - prevTime) / DAY_MS)
            val tailStart = max(0.0, (prevTime - firstReviewMillis) / DAY_MS)
            val tailSteps = 8
            for (i in 1..tailSteps) {
                val dt = tailDays * i / tailSteps
                historyPoints.add(
                    CurvePoint(
                        dayOffsetFromFirst = tailStart + dt,
                        retention = computeRetrievability(chapter.stabilityDays, dt),
                        isReviewMarker = false
                    )
                )
            }
        } else {
            val last = chapter.lastReviewedMillis ?: nowMillis
            historyPoints.add(CurvePoint(0.0, 1.0, isReviewMarker = true))
            val elapsed = max(0.0, (nowMillis - last) / DAY_MS)
            for (i in 1..10) {
                val dt = elapsed * i / 10.0
                historyPoints.add(CurvePoint(dt, computeRetrievability(chapter.stabilityDays, dt)))
            }
        }

        val futurePoints = mutableListOf<CurvePoint>()
        val lastReviewed = chapter.lastReviewedMillis ?: nowMillis
        val elapsedAlready = max(0.0, (nowMillis - lastReviewed) / DAY_MS)
        val steps = daysAhead * 2
        for (i in 0..steps) {
            val forwardDays = i * 0.5
            futurePoints.add(
                CurvePoint(
                    dayOffsetFromFirst = currentOffset + forwardDays,
                    retention = computeRetrievability(chapter.stabilityDays, elapsedAlready + forwardDays),
                    isReviewMarker = false
                )
            )
        }

        val currRet = currentRetention(chapter, nowMillis)
        val totalDaysToThreshold = daysUntilTargetThreshold(chapter.stabilityDays, target)
        val remainingDays = totalDaysToThreshold - elapsedAlready

        return ForgettingCurveData(
            historyPoints = historyPoints,
            futurePoints = futurePoints,
            currentRetention = currRet,
            targetRetention = target,
            daysUntilThreshold = remainingDays,
            currentDayOffset = currentOffset
        )
    }

    fun isOverdue(chapter: ChapterEntity, nowMillis: Long): Boolean {
        if (chapter.status == ChapterStatus.NOT_STARTED) return false
        val next = chapter.nextReviewMillis ?: return false
        if (next <= nowMillis) return true
        return currentRetention(chapter, nowMillis) < targetRetentionFor(chapter.isImpChapter)
    }

    /**
     * Generates a pure Forgetting-Curve Revision Timetable strictly from chapters the student
     * has completed/logged, projecting individual passes (Pass #1, #2, #3...) over [daysAhead].
     */
    fun buildVaultRevisionTimetable(
        chapters: List<ChapterEntity>,
        nowMillis: Long,
        daysAhead: Int = 30,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<VaultTimetableEntry> {
        val todayEpoch = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().toEpochDay()
        val horizonEpoch = todayEpoch + daysAhead.coerceAtLeast(1)
        val formatter = DateTimeFormatter.ofPattern("EEE, dd MMM")
        val entries = mutableListOf<VaultTimetableEntry>()

        for (ch in chapters) {
            if (ch.status == ChapterStatus.NOT_STARTED || ch.lastReviewedMillis == null) continue
            val target = targetRetentionFor(ch.isImpChapter)

            // Pass N+1 (live scheduled next review)
            val nextMillis = ch.nextReviewMillis ?: (ch.lastReviewedMillis + DAY_MS.toLong())
            val firstPassDay = Instant.ofEpochMilli(nextMillis).atZone(zoneId).toLocalDate().toEpochDay()
            val overdueNow = isOverdue(ch, nowMillis) || firstPassDay < todayEpoch
            val effectiveFirstDay = if (overdueNow) min(firstPassDay, todayEpoch) else firstPassDay

            if (effectiveFirstDay <= horizonEpoch) {
                entries.add(
                    VaultTimetableEntry(
                        epochDay = effectiveFirstDay,
                        chapterId = ch.id,
                        subjectId = ch.subjectId,
                        passNumber = ch.reviewCount + 1,
                        dayLabel = formatTimetableDay(effectiveFirstDay, todayEpoch, overdueNow, formatter),
                        isDueOrOverdue = overdueNow || effectiveFirstDay == todayEpoch,
                        retentionAtPass = currentRetention(ch, nowMillis),
                        isImpChapter = ch.isImpChapter
                    )
                )
            }

            // Project successive Ebbinghaus passes assuming "Good" recall on each prior pass
            var simStability = ch.stabilityDays
            var simDay = max(todayEpoch, effectiveFirstDay)
            val diff = ch.fsrsDifficulty.coerceIn(1.0, 10.0)
            for (step in 2..4) {
                simStability = max(1.5, simStability * (2.4 - 0.1 * diff))
                val intervalDays = max(2L, daysUntilTargetThreshold(simStability, target).toLong())
                simDay += intervalDays
                if (simDay > horizonEpoch) break
                entries.add(
                    VaultTimetableEntry(
                        epochDay = simDay,
                        chapterId = ch.id,
                        subjectId = ch.subjectId,
                        passNumber = ch.reviewCount + step,
                        dayLabel = formatTimetableDay(simDay, todayEpoch, false, formatter),
                        isDueOrOverdue = false,
                        retentionAtPass = target,
                        isImpChapter = ch.isImpChapter
                    )
                )
            }
        }

        return entries.sortedWith(
            compareBy<VaultTimetableEntry> { it.epochDay }
                .thenByDescending { it.isDueOrOverdue }
                .thenByDescending { it.isImpChapter }
                .thenBy { it.passNumber }
        )
    }

    private fun formatTimetableDay(
        epochDay: Long,
        todayEpoch: Long,
        isOverdue: Boolean,
        formatter: DateTimeFormatter
    ): String {
        return when {
            isOverdue && epochDay < todayEpoch -> "OVERDUE · ${LocalDate.ofEpochDay(epochDay).format(formatter)}"
            epochDay == todayEpoch -> "TODAY · ${LocalDate.ofEpochDay(epochDay).format(formatter)}"
            epochDay == todayEpoch + 1L -> "TOMORROW · ${LocalDate.ofEpochDay(epochDay).format(formatter)}"
            else -> LocalDate.ofEpochDay(epochDay).format(formatter)
        }
    }
}
