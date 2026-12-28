package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.SubjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommuteRecapBuilderTest {

    @Test
    fun `briefing prioritizes overdue and imp vault chapters and includes notes and imp questions`() {
        val now = 1_760_000_000_000L
        val subj = SubjectEntity(id = 1L, name = "Basic Mechanical Engineering", code = "BME")
        val safeChapter = ChapterEntity(
            id = 10L,
            subjectId = 1L,
            unitName = "Unit 1",
            title = "Introduction to Thermodynamics",
            status = ChapterStatus.STUDIED,
            stabilityDays = 10.0,
            lastReviewedMillis = now - 3_600_000L,
            nextReviewMillis = now + 5 * 86_400_000L,
            isImpChapter = false
        )
        val overdueImp = ChapterEntity(
            id = 11L,
            subjectId = 1L,
            unitName = "Unit 2",
            title = "Steam Boilers",
            status = ChapterStatus.STUDIED,
            stabilityDays = 1.0,
            lastReviewedMillis = now - 3 * 86_400_000L,
            nextReviewMillis = now - 3_600_000L,
            isImpChapter = true,
            quickNotes = "Babcock & Wilcox water tube boiler operates at high pressure."
        )
        val unstarted = ChapterEntity(
            id = 12L,
            subjectId = 1L,
            unitName = "Unit 3",
            title = "IC Engines",
            status = ChapterStatus.NOT_STARTED
        )
        val q = ImpQuestionEntity(
            id = 100L,
            chapterId = 11L,
            subjectId = 1L,
            questionText = "Compare fire tube and water tube boilers"
        )

        val segments = CommuteRecapBuilder.buildBriefingSegments(
            subjects = listOf(subj),
            chapters = listOf(safeChapter, overdueImp, unstarted),
            impQuestions = listOf(q),
            nowMillis = now
        )

        assertEquals(2, segments.size)
        assertEquals(11L, segments[0].chapterId)
        assertTrue(segments[0].spokenText.contains("Urgent revision due now"))
        assertTrue(segments[0].spokenText.contains("Babcock & Wilcox"))
        assertTrue(segments[0].spokenText.contains("Compare fire tube"))
    }
}
