package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ForgettingCurveEngineTest {

    private val zone = ZoneId.of("UTC")
    private val baseMillis = LocalDate.of(2026, 12, 13).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `retrievability equals 90 percent when elapsed equals stability`() {
        val r = ForgettingCurveEngine.computeRetrievability(stabilityDays = 7.0, elapsedDays = 7.0)
        assertEquals(0.90, r, 0.0001)
    }

    @Test
    fun `imp chapter uses tighter 92 percent target vs 85 percent standard`() {
        assertEquals(0.92, ForgettingCurveEngine.targetRetentionFor(true), 0.0001)
        assertEquals(0.85, ForgettingCurveEngine.targetRetentionFor(false), 0.0001)

        val stdDays = ForgettingCurveEngine.daysUntilTargetThreshold(5.0, 0.85)
        val impDays = ForgettingCurveEngine.daysUntilTargetThreshold(5.0, 0.92)
        assertTrue("IMP threshold should trigger earlier ($impDays vs $stdDays)", impDays < stdDays)
    }

    @Test
    fun `forgot resets stability to 1 day while good and easy grow stability`() {
        val chapter = ChapterEntity(
            id = 1L,
            subjectId = 1L,
            title = "Laplace Transform",
            status = ChapterStatus.STUDIED,
            stabilityDays = 4.0,
            fsrsDifficulty = 5.0,
            reviewCount = 2,
            lastReviewedMillis = baseMillis - (3 * 86_400_000L)
        )

        val forgot = ForgettingCurveEngine.recordRevision(chapter, ForgettingCurveEngine.RATING_FORGOT, 15, baseMillis, null, zone)
        assertEquals(1.0, forgot.updatedChapter.stabilityDays, 0.01)
        assertTrue(forgot.updatedChapter.fsrsDifficulty > chapter.fsrsDifficulty)

        val good = ForgettingCurveEngine.recordRevision(chapter, ForgettingCurveEngine.RATING_GOOD, 10, baseMillis, null, zone)
        val easy = ForgettingCurveEngine.recordRevision(chapter, ForgettingCurveEngine.RATING_EASY, 10, baseMillis, null, zone)
        assertTrue(good.updatedChapter.stabilityDays > chapter.stabilityDays)
        assertTrue(easy.updatedChapter.stabilityDays > good.updatedChapter.stabilityDays)
    }

    @Test
    fun `exam date compresses next review before exam day`() {
        val today = LocalDate.of(2026, 12, 13).toEpochDay()
        val examDay = today + 5L
        val chapter = ChapterEntity(
            id = 2L,
            subjectId = 1L,
            title = "Paging & Virtual Memory",
            status = ChapterStatus.STUDIED,
            stabilityDays = 10.0,
            fsrsDifficulty = 4.0,
            reviewCount = 3,
            lastReviewedMillis = baseMillis - (4 * 86_400_000L)
        )

        val outcome = ForgettingCurveEngine.recordRevision(
            chapter = chapter,
            recallRating = ForgettingCurveEngine.RATING_GOOD,
            durationMinutes = 12,
            nowMillis = baseMillis,
            examDateEpochDay = examDay,
            zoneId = zone
        )
        val nextMillis = outcome.updatedChapter.nextReviewMillis!!
        val nextDay = java.time.Instant.ofEpochMilli(nextMillis).atZone(zone).toLocalDate().toEpochDay()
        assertTrue("Compressed revision day $nextDay must precede examDay $examDay", nextDay < examDay)
        assertFalse(ForgettingCurveEngine.isOverdue(outcome.updatedChapter, baseMillis))
    }

    @Test
    fun `buildCurveSeries includes history spikes and future prediction`() {
        val chapter = ChapterEntity(
            id = 3L,
            subjectId = 1L,
            title = "Thermodynamics 2nd Law",
            isImpChapter = true,
            status = ChapterStatus.STUDIED,
            stabilityDays = 3.5,
            lastReviewedMillis = baseMillis - 86_400_000L
        )
        val series = ForgettingCurveEngine.buildCurveSeries(chapter, emptyList(), baseMillis)
        assertTrue(series.historyPoints.isNotEmpty())
        assertTrue(series.futurePoints.isNotEmpty())
        assertEquals(0.92, series.targetRetention, 0.0001)
    }

    @Test
    fun `vault timetable builds staggered forgetting curve passes only for logged chapters`() {
        val today = LocalDate.of(2026, 12, 13).toEpochDay()
        val unstarted = ChapterEntity(id = 10L, subjectId = 1L, title = "Not Done Yet")
        val loggedToday = ForgettingCurveEngine.logInitialStudyOnDate(
            chapter = ChapterEntity(id = 11L, subjectId = 1L, title = "BME Unit 2 Steam"),
            completedOnEpochDay = today,
            nowMillis = baseMillis,
            zoneId = zone
        )
        val loggedTwoDaysAgo = ForgettingCurveEngine.logInitialStudyOnDate(
            chapter = ChapterEntity(id = 12L, subjectId = 2L, title = "Physics Unit 1"),
            completedOnEpochDay = today - 2L,
            nowMillis = baseMillis,
            zoneId = zone
        )

        val timetable = ForgettingCurveEngine.buildVaultRevisionTimetable(
            chapters = listOf(unstarted, loggedToday, loggedTwoDaysAgo),
            nowMillis = baseMillis,
            daysAhead = 25,
            zoneId = zone
        )

        assertTrue("Unstarted chapter must not appear in Vault timetable", timetable.none { it.chapterId == 10L })
        assertTrue("Logged today chapter must have Pass #1..#4", timetable.count { it.chapterId == 11L } >= 3)
        assertTrue("Back-dated chapter should already be flagged due/overdue", timetable.first { it.chapterId == 12L }.isDueOrOverdue)
    }
}
