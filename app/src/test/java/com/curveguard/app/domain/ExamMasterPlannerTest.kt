package com.curveguard.app.domain

import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.CurveGuardDatabase
import com.curveguard.app.data.local.DeadlineCategory
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.SubjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ExamMasterPlannerTest {

    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 13).toEpochDay()
    private val nowMillis = LocalDate.of(2026, 12, 13).atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `multi-subject planner interleaves urgent subjects and protects 2-day buffer`() {
        val os = SubjectEntity(id = 1L, name = "Operating Systems", examDateEpochDay = today + 6L, bufferDaysBeforeExam = 2, isExamModeActive = true)
        val dbms = SubjectEntity(id = 2L, name = "DBMS", examDateEpochDay = today + 8L, bufferDaysBeforeExam = 2, isExamModeActive = true)

        val chapters = listOf(
            ChapterEntity(id = 11L, subjectId = 1L, title = "CPU Scheduling", weightageScore = 90, estimatedHours = 1.5f, isImpChapter = true),
            ChapterEntity(id = 12L, subjectId = 1L, title = "Deadlocks", weightageScore = 70, estimatedHours = 1.5f),
            ChapterEntity(id = 13L, subjectId = 1L, title = "Disk I/O", weightageScore = 40, estimatedHours = 1.0f),
            ChapterEntity(id = 21L, subjectId = 2L, title = "Normalization & BCNF", weightageScore = 95, estimatedHours = 1.5f, isImpChapter = true),
            ChapterEntity(id = 22L, subjectId = 2L, title = "Transactions & ACID", weightageScore = 85, estimatedHours = 1.5f, isImpChapter = true)
        )

        val weekly = CurveGuardDatabase.defaultWeeklyQuietSlots()
        val roadmap = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = listOf(os, dbms),
            chapters = chapters,
            weeklySlots = weekly,
            dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f,
            survivalMode8020 = false,
            nowMillis = nowMillis,
            zoneId = zone
        )

        assertTrue("All chapters should be scheduled", roadmap.unscheduledChaptersCount == 0)
        assertTrue("IMP days should be flagged", roadmap.impDays.isNotEmpty())

        val osNewTasks = roadmap.plannedTasks.filter { it.subjectId == 1L && it.taskType == PlannedTaskType.NEW_STUDY }
        assertTrue(osNewTasks.all { it.epochDay < os.examDateEpochDay!! - 1L })

        val osBufferTasks = roadmap.plannedTasks.filter { it.subjectId == 1L && it.taskType == PlannedTaskType.FINAL_BUFFER }
        assertTrue("OS should have final buffer tasks", osBufferTasks.isNotEmpty())

        // Verify no planned alarm lands during a Quiet hour
        for (task in roadmap.plannedTasks) {
            assertFalseOrFree(task.scheduledAlarmMillis, weekly)
        }
    }

    private fun assertFalseOrFree(millis: Long, weekly: List<com.curveguard.app.data.local.WeeklyQuietSlotEntity>) {
        // Ensure planner picks free hours from the day's schedule when available
        val zdt = java.time.Instant.ofEpochMilli(millis).atZone(zone)
        val quiet = QuietHoursEngine.isQuietAt(millis, weekly, emptyList(), 0L, zone)
        assertTrue("Task scheduled at ${zdt.hour}:00 should be Free", !quiet)
    }

    @Test
    fun `swap candidate picks high-yield chapter not already on same day`() {
        val os = SubjectEntity(id = 1L, name = "OS", examDateEpochDay = today + 5L, isExamModeActive = true)
        val ch1 = ChapterEntity(id = 1L, subjectId = 1L, title = "Intro", weightageScore = 30, status = ChapterStatus.NOT_STARTED)
        val ch2 = ChapterEntity(id = 2L, subjectId = 1L, title = "Virtual Memory", weightageScore = 92, isImpChapter = true, status = ChapterStatus.NOT_STARTED)
        val task1 = com.curveguard.app.data.local.PlannedTaskEntity(
            id = 100L, epochDay = today, chapterId = 1L, subjectId = 1L,
            taskType = PlannedTaskType.NEW_STUDY, scheduledAlarmMillis = nowMillis,
            allocatedHours = 1.5f, isImpTask = false
        )

        val suggestion = ExamMasterPlanner.findBestSwapCandidate(
            targetTask = task1,
            subjects = listOf(os),
            chapters = listOf(ch1, ch2),
            sameDayTasks = listOf(task1),
            todayEpochDay = today,
            nowMillis = nowMillis
        )
        assertNotNull(suggestion)
        assertEquals(2L, suggestion!!.replacementChapter.id)
    }

    @Test
    fun `partial future rearrangement puts bumped chapter into tomorrow without duplicating today pinned chapter`() {
        val physics = SubjectEntity(id = 1L, name = "Engineering Physics", examDateEpochDay = today + 6L, bufferDaysBeforeExam = 2, isExamModeActive = true)
        val ch1 = ChapterEntity(id = 10L, subjectId = 1L, title = "Wave Optics", weightageScore = 80, estimatedHours = 1.5f)
        val ch2 = ChapterEntity(id = 20L, subjectId = 1L, title = "Quantum Mechanics", weightageScore = 85, estimatedHours = 1.5f)
        val ch3 = ChapterEntity(id = 30L, subjectId = 1L, title = "Laser & Fiber Optics", weightageScore = 70, estimatedHours = 1.5f)

        val weekly = CurveGuardDatabase.defaultWeeklyQuietSlots()
        // Student replaced today's ch1 with ch3
        val futurePlan = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = listOf(physics),
            chapters = listOf(ch1, ch2, ch3),
            weeklySlots = weekly,
            dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f,
            survivalMode8020 = false,
            nowMillis = nowMillis,
            zoneId = zone,
            startEpochDay = today + 1L,
            alreadyScheduledChapterIds = setOf(30L)
        )

        // All generated tasks start at today + 1 or later
        assertTrue(futurePlan.plannedTasks.all { it.epochDay >= today + 1L })
        // Bumped ch1 (10L) and ch2 (20L) are scheduled as NEW_STUDY in future days
        val futureNewIds = futurePlan.plannedTasks.filter { it.taskType == PlannedTaskType.NEW_STUDY }.map { it.chapterId }
        assertTrue("Bumped ch1 must be re-slotted", futureNewIds.contains(10L))
        assertTrue("Remaining ch2 must be slotted", futureNewIds.contains(20L))
        // Pinned ch3 (30L) must NOT be duplicated as NEW_STUDY in future days
        assertTrue("Today's ch3 must not duplicate as NEW_STUDY", !futureNewIds.contains(30L))
    }

    @Test
    fun `low energy today mode moves hard chapters to tomorrow and keeps easy wins`() {
        val subj = SubjectEntity(id = 1L, name = "BME", examDateEpochDay = today + 6L, bufferDaysBeforeExam = 2, isExamModeActive = true)
        val hardHeavy = ChapterEntity(
            id = 10L, subjectId = 1L, title = "Thermodynamics 2nd Law",
            difficulty = 3, weightageScore = 95, estimatedHours = 3.0f, isImpChapter = true
        )
        val easyWin = ChapterEntity(
            id = 11L, subjectId = 1L, title = "Units & Steam Tables",
            difficulty = 1, weightageScore = 70, estimatedHours = 1.0f
        )

        val roadmap = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = listOf(subj),
            chapters = listOf(hardHeavy, easyWin),
            weeklySlots = CurveGuardDatabase.defaultWeeklyQuietSlots(),
            dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f,
            survivalMode8020 = true,
            nowMillis = nowMillis,
            zoneId = zone,
            lowEnergyOnToday = true
        )

        val todayNewIds = roadmap.plannedTasks
            .filter { it.epochDay == today && it.taskType == PlannedTaskType.NEW_STUDY }
            .map { it.chapterId }
        val tomorrowNewIds = roadmap.plannedTasks
            .filter { it.epochDay > today && it.taskType == PlannedTaskType.NEW_STUDY }
            .map { it.chapterId }

        assertTrue("Easy quick chapter should fit on Low-Energy today", todayNewIds.contains(11L))
        assertFalse("Hard heavy chapter must NOT stay on Low-Energy today", todayNewIds.contains(10L))
        assertTrue("Hard heavy chapter should be deferred to a future day", tomorrowNewIds.contains(10L))
    }

    @Test
    fun `incomplete lab deadline reduces study capacity on due day`() {
        val subj = SubjectEntity(id = 1L, name = "Physics", examDateEpochDay = today + 7L, bufferDaysBeforeExam = 2, isExamModeActive = true)
        val chapters = (1L..4L).map { idx ->
            ChapterEntity(id = idx, subjectId = 1L, unitOrder = idx.toInt(), title = "Unit $idx", estimatedHours = 1.5f)
        }
        val heavyDeadline = AcademicDeadlineEntity(
            id = 1L, subjectId = 1L, title = "Physics Laser Lab File & Viva",
            category = DeadlineCategory.VIVA, dueEpochDay = today, estimatedPrepHours = 5.0f
        )

        val normalRoadmap = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today, subjects = listOf(subj), chapters = chapters,
            weeklySlots = CurveGuardDatabase.defaultWeeklyQuietSlots(), dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f, survivalMode8020 = false, nowMillis = nowMillis, zoneId = zone
        )
        val deadlineRoadmap = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today, subjects = listOf(subj), chapters = chapters,
            weeklySlots = CurveGuardDatabase.defaultWeeklyQuietSlots(), dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f, survivalMode8020 = false, nowMillis = nowMillis, zoneId = zone,
            deadlines = listOf(heavyDeadline)
        )

        val normalTodayHours = normalRoadmap.plannedTasks.filter { it.epochDay == today }.sumOf { it.allocatedHours.toDouble() }
        val deadlineTodayHours = deadlineRoadmap.plannedTasks.filter { it.epochDay == today }.sumOf { it.allocatedHours.toDouble() }
        assertTrue("Deadline reserve must reduce exam study allocation today ($deadlineTodayHours < $normalTodayHours)", deadlineTodayHours < normalTodayHours)
    }

    @Test
    fun `pausing PPS for 4 days hides PPS until day 4 and gives days 0-3 to Maths BME Physics`() {
        val phy = SubjectEntity(id = 1L, name = "Physics", examDateEpochDay = today + 10L, isExamModeActive = true)
        val math = SubjectEntity(id = 2L, name = "Mathematics – 1", examDateEpochDay = today + 10L, isExamModeActive = true)
        val bme = SubjectEntity(id = 3L, name = "Basic Mechanical Engineering", examDateEpochDay = today + 10L, isExamModeActive = true)
        val pps = SubjectEntity(id = 4L, name = "Programming for Problem Solving", examDateEpochDay = today + 10L, isExamModeActive = true)

        val chapters = listOf(
            ChapterEntity(id = 11L, subjectId = 1L, title = "Phy 1", estimatedHours = 2.0f),
            ChapterEntity(id = 21L, subjectId = 2L, title = "Math 1", estimatedHours = 2.0f),
            ChapterEntity(id = 31L, subjectId = 3L, title = "BME 1", estimatedHours = 2.0f),
            ChapterEntity(id = 41L, subjectId = 4L, title = "PPS 1", estimatedHours = 2.0f, isImpChapter = true, weightageScore = 95)
        )

        val roadmap = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = listOf(phy, math, bme, pps),
            chapters = chapters,
            weeklySlots = CurveGuardDatabase.defaultWeeklyQuietSlots(),
            dailyOverrides = emptyList(),
            dailyStudyHoursTarget = 4.5f,
            survivalMode8020 = true,
            nowMillis = nowMillis,
            zoneId = zone,
            subjectPausedUntilEpochDay = mapOf(4L to today + 4L)
        )

        val ppsDays0To3 = roadmap.plannedTasks.filter { it.subjectId == 4L && it.epochDay < today + 4L }
        assertTrue("PPS must have 0 tasks during 4-day pause window", ppsDays0To3.isEmpty())

        val ppsDay4Plus = roadmap.plannedTasks.filter { it.subjectId == 4L && it.epochDay >= today + 4L }
        assertTrue("PPS must automatically resume from day 4 onward", ppsDay4Plus.isNotEmpty())
    }
}
