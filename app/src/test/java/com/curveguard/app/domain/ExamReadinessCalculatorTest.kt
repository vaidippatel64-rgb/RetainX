package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.SubjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExamReadinessCalculatorTest {

    private val now = 1_798_500_000_000L
    private val dayMs = 86_400_000L

    @Test
    fun emptySubject_returnsZeroAndCritical() {
        val res = ExamReadinessCalculator.computeSubjectReadiness(1L, emptyList(), now)
        assertEquals(0, res.scorePercent)
        assertEquals(0, res.coveragePercent)
        assertEquals(0, res.memoryPercent)
        assertEquals(ReadinessTier.CRITICAL, res.tier)
    }

    @Test
    fun allFreshlyStudied_returnsHundredAndExamReady() {
        val chapters = listOf(
            ChapterEntity(
                id = 1L,
                subjectId = 1L,
                title = "Unit 1",
                status = ChapterStatus.STUDIED,
                weightageScore = 80,
                stabilityDays = 5.0,
                lastReviewedMillis = now
            ),
            ChapterEntity(
                id = 2L,
                subjectId = 1L,
                title = "Unit 2",
                status = ChapterStatus.MASTERED,
                weightageScore = 60,
                stabilityDays = 10.0,
                lastReviewedMillis = now
            )
        )
        val res = ExamReadinessCalculator.computeSubjectReadiness(1L, chapters, now)
        assertEquals(100, res.coveragePercent)
        assertEquals(100, res.memoryPercent)
        assertEquals(100, res.scorePercent)
        assertEquals(ReadinessTier.EXAM_READY, res.tier)
    }

    @Test
    fun decayedRetention_lowersScoreBelowCoverage() {
        val chapters = listOf(
            ChapterEntity(
                id = 1L,
                subjectId = 1L,
                title = "Old Unit",
                status = ChapterStatus.STUDIED,
                weightageScore = 80,
                stabilityDays = 1.0,
                lastReviewedMillis = now - (10L * dayMs)
            )
        )
        val res = ExamReadinessCalculator.computeSubjectReadiness(1L, chapters, now)
        assertEquals(100, res.coveragePercent)
        assertTrue(res.memoryPercent < 60)
        assertTrue(res.scorePercent < res.coveragePercent)
    }

    @Test
    fun impChapters_carryHigherWeightAndOverallIdentifiesLowestSubject() {
        val s1 = SubjectEntity(id = 1L, name = "Physics")
        val s2 = SubjectEntity(id = 2L, name = "Maths")

        val chapters = listOf(
            // Physics: IMP chapter not started, non-IMP studied -> score below 50%
            ChapterEntity(
                id = 1L, subjectId = 1L, title = "IMP Waves",
                weightageScore = 50, isImpChapter = true, status = ChapterStatus.NOT_STARTED
            ),
            ChapterEntity(
                id = 2L, subjectId = 1L, title = "Easy Optics",
                weightageScore = 50, isImpChapter = false, status = ChapterStatus.STUDIED,
                lastReviewedMillis = now
            ),
            // Maths: all freshly studied -> 100%
            ChapterEntity(
                id = 3L, subjectId = 2L, title = "Calculus",
                weightageScore = 80, isImpChapter = true, status = ChapterStatus.STUDIED,
                lastReviewedMillis = now
            )
        )

        val physics = ExamReadinessCalculator.computeSubjectReadiness(1L, chapters, now)
        assertTrue(physics.coveragePercent < 50)

        val overall = ExamReadinessCalculator.computeOverallReadiness(listOf(s1, s2), chapters, now)
        assertEquals(1L, overall.lowestSubjectId)
        assertEquals("Physics", overall.lowestSubjectName)
        assertEquals(physics.scorePercent, overall.lowestSubjectScore)
    }
}
