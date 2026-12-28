package com.curveguard.app.ai

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.SubjectEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StudyCoachAgentTest {

    private val subjects = listOf(
        SubjectEntity(id = 1L, name = "Physics", examDateEpochDay = 20_500L, isExamModeActive = true),
        SubjectEntity(id = 2L, name = "Mathematics – 1", examDateEpochDay = 20_502L, isExamModeActive = true),
        SubjectEntity(id = 3L, name = "Basic Mechanical Engineering", examDateEpochDay = 20_504L, isExamModeActive = true),
        SubjectEntity(id = 4L, name = "Programming for Problem Solving", examDateEpochDay = 20_506L, isExamModeActive = true)
    )

    private val chapters = listOf(
        ChapterEntity(id = 10L, subjectId = 1L, title = "Optics"),
        ChapterEntity(id = 20L, subjectId = 2L, title = "Calculus"),
        ChapterEntity(id = 30L, subjectId = 3L, title = "Thermodynamics"),
        ChapterEntity(id = 40L, subjectId = 4L, title = "Pointers and Strings")
    )

    private val snapshot = StudySnapshot(
        todayEpochDay = LocalDate.of(2026, 12, 15).toEpochDay(),
        nowMillis = 1_765_800_000_000L,
        freeHoursRemainingToday = 4,
        isQuietNow = false,
        subjects = subjects,
        chapters = chapters,
        todayTasks = emptyList(),
        impQuestions = emptyList()
    )

    @Test
    fun `remove PPS schedule for 3-4 days focusing on Maths BME Physics pauses only PPS for 4 days`() = runTest {
        val coach = StudyCoachAgent(GeminiApiClient())
        val resp = coach.askCoach(
            userMessage = "remove the PPS schedule for 3-4 days because till 3-4 days I'm going to only focus on Maths, BME, and Physics",
            snapshot = snapshot,
            apiKey = "",
            preferredModel = "gemini-2.5-flash"
        )

        assertEquals(CoachActionType.PAUSE_SUBJECT_DAYS, resp.actionType)
        assertEquals(listOf(4L), resp.targetSubjectIds)
        assertEquals(4, resp.pauseDays)
        assertTrue(resp.reply.contains("Programming for Problem Solving"))
    }

    @Test
    fun `resume PPS command restores PPS cleanly`() = runTest {
        val coach = StudyCoachAgent(GeminiApiClient())
        val resp = coach.askCoach(
            userMessage = "resume PPS schedule",
            snapshot = snapshot,
            apiKey = "",
            preferredModel = "gemini-2.5-flash"
        )

        assertEquals(CoachActionType.RESUME_SUBJECT, resp.actionType)
        assertEquals(listOf(4L), resp.targetSubjectIds)
    }
}
