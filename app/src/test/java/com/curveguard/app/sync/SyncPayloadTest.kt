package com.curveguard.app.sync

import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.DeadlineCategory
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.PyqDocumentEntity
import com.curveguard.app.data.local.ReviewLogEntity
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPayloadTest {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun `web sync state dto roundtrip preserves planner and vault fields`() {
        val state = WebSyncStateDto(
            updatedAtMillis = 1_760_000_000_000L,
            todayEpochDay = 20_400L,
            windowStatusLabel = "Study Window Open • 3h free",
            isQuietNow = false,
            freeHoursRemaining = 3,
            canUndo = true,
            canRedo = false,
            undoLabel = "Undo log BME Unit 2",
            redoLabel = "",
            proactiveNudge = "BME Unit 2 due soon",
            settings = WebSettingsSummaryDto(
                dailyStudyHoursTarget = 4.5f,
                defaultRevisionTimerMinutes = 10,
                survivalMode8020 = true,
                geminiModelId = "gemini-2.5-flash",
                hasGeminiKey = true,
                cloudSyncEnabled = true,
                cloudSyncUrl = "https://demo-default-rtdb.firebaseio.com",
                cloudSyncCode = "vault-room-1"
            ),
            subjects = listOf(
                SubjectEntity(
                    id = 1L,
                    name = "Basic Mechanical Engineering",
                    code = "BME101",
                    colorHex = 0xFFC59B38,
                    examDateEpochDay = 20_420L,
                    bufferDaysBeforeExam = 2,
                    isExamModeActive = true
                )
            ),
            chapters = listOf(
                WebChapterDto(
                    id = 11L,
                    subjectId = 1L,
                    unitName = "Unit 2",
                    unitOrder = 2,
                    title = "Thermodynamics Laws",
                    difficulty = 2,
                    weightageScore = 85,
                    estimatedHours = 2.0f,
                    inExamScope = true,
                    status = ChapterStatus.STUDIED,
                    stabilityDays = 3.2,
                    fsrsDifficulty = 4.5,
                    reviewCount = 1,
                    lastReviewedMillis = 1_759_913_600_000L,
                    nextReviewMillis = 1_760_086_400_000L,
                    isImpChapter = true,
                    impScore = 90,
                    impSummary = "Frequently asked",
                    quickNotes = "Focus on 1st law",
                    retentionPct = 88,
                    targetRetentionPct = 92,
                    isOverdue = true,
                    daysUntilThreshold = -0.3
                )
            ),
            reviewLogs = listOf(
                ReviewLogEntity(
                    id = 101L,
                    chapterId = 11L,
                    reviewedAtMillis = 1_759_913_600_000L,
                    durationMinutes = 10,
                    recallRating = 3,
                    retentionBefore = 0.84,
                    stabilityAfter = 3.2
                )
            ),
            impQuestions = listOf(
                ImpQuestionEntity(
                    id = 5L,
                    chapterId = 11L,
                    subjectId = 1L,
                    questionText = "State steady flow energy equation.",
                    frequencyCount = 4,
                    totalPapersAnalyzed = 5,
                    yearsAsked = "2022,2023,2024",
                    estimatedMarks = 7,
                    isPracticed = false
                )
            ),
            plannedTasks = listOf(
                PlannedTaskEntity(
                    id = 201L,
                    epochDay = 20_400L,
                    chapterId = 11L,
                    subjectId = 1L,
                    taskType = PlannedTaskType.REVISION,
                    scheduledAlarmMillis = 1_760_004_000_000L,
                    allocatedHours = 1.0f,
                    isImpTask = true,
                    isCompleted = false,
                    snoozeCount = 0,
                    swapNote = ""
                )
            ),
            vaultTimetable = listOf(
                WebVaultTimetableDto(
                    epochDay = 20_400L,
                    chapterId = 11L,
                    subjectId = 1L,
                    passNumber = 2,
                    dayLabel = "DUE / TODAY",
                    isDueOrOverdue = true,
                    retentionAtPassPct = 92,
                    isImpChapter = true
                ),
                WebVaultTimetableDto(
                    epochDay = 20_404L,
                    chapterId = 11L,
                    subjectId = 1L,
                    passNumber = 3,
                    dayLabel = "In 4 days",
                    isDueOrOverdue = false,
                    retentionAtPassPct = 92,
                    isImpChapter = true
                )
            ),
            todaySlots = listOf(WebHourSlotDto(hour = 19, isQuiet = false, isOverride = true)),
            impDays = listOf(20_400L),
            lowEnergyToday = true,
            distractionShieldEnabled = true,
            deadlines = listOf(
                AcademicDeadlineEntity(
                    id = 9L,
                    subjectId = 1L,
                    title = "BME Steam Lab File",
                    category = DeadlineCategory.LAB,
                    dueEpochDay = 20_402L,
                    estimatedPrepHours = 2.0f
                )
            )
        )

        val raw = json.encodeToString(state)
        val decoded = json.decodeFromString<WebSyncStateDto>(raw)

        assertEquals(state, decoded)
        assertEquals(2, decoded.vaultTimetable.size)
        assertTrue(decoded.vaultTimetable[0].epochDay <= decoded.vaultTimetable[1].epochDay)
        assertEquals("DUE / TODAY", decoded.vaultTimetable[0].dayLabel)
        assertTrue(decoded.lowEnergyToday)
        assertTrue(decoded.distractionShieldEnabled)
        assertEquals("BME Steam Lab File", decoded.deadlines.single().title)
        assertTrue(decoded.canUndo)
        assertFalse(decoded.canRedo)
    }

    @Test
    fun `request and response dtos roundtrip cleanly with defaults`() {
        val vaultReq = json.decodeFromString<VaultLogRequest>(
            """{"subjectName":"Physics","chapterTitle":"Wave Optics","completedOnEpochDay":20400}"""
        )
        assertEquals("Physics", vaultReq.subjectName)
        assertEquals("Unit 1", vaultReq.unitName)
        assertEquals(2, vaultReq.difficulty)
        assertEquals(20_400L, vaultReq.completedOnEpochDay)

        val reviseReq = ReviseRequest(chapterId = 11L, recallRating = 4, durationMinutes = 15)
        assertEquals(reviseReq, json.decodeFromString<ReviseRequest>(json.encodeToString(reviseReq)))

        val replaceReq = TaskReplaceRequest(
            taskId = 201L,
            replacementChapterId = 12L,
            markOriginalDone = true,
            markOriginalEasy = true,
            note = "Already studied BME Unit 2"
        )
        assertEquals(replaceReq, json.decodeFromString<TaskReplaceRequest>(json.encodeToString(replaceReq)))

        val chatReq = AiChatRequest(
            message = "physics chapter one done",
            forceAlternative = true,
            undoPreviousMutation = true
        )
        assertEquals(chatReq, json.decodeFromString<AiChatRequest>(json.encodeToString(chatReq)))

        val actionRes = ApiActionResult(ok = true, message = "gemini-2.5-flash", mutated = true, reply = "Logged.")
        assertEquals(actionRes, json.decodeFromString<ApiActionResult>(json.encodeToString(actionRes)))

        val energyReq = LowEnergyRequest(enabled = true)
        assertEquals(energyReq, json.decodeFromString<LowEnergyRequest>(json.encodeToString(energyReq)))

        val dlReq = DeadlineAddRequest(title = "Physics Viva", category = "VIVA", dueEpochDay = 20_405L, estimatedPrepHours = 2.0f)
        assertEquals(dlReq, json.decodeFromString<DeadlineAddRequest>(json.encodeToString(dlReq)))

        val snoozeReq = VaultSnoozeRequest(chapterId = 11L, minutes = 20)
        assertEquals(snoozeReq, json.decodeFromString<VaultSnoozeRequest>(json.encodeToString(snoozeReq)))
    }

    @Test
    fun `cloud sync envelope roundtrip preserves full offline mirror`() {
        val envelope = CloudSyncEnvelope(
            updatedAtMillis = 1_760_000_123_000L,
            sourceDeviceId = "android_ab12cd34",
            dailyStudyHoursTarget = 5.0f,
            defaultRevisionTimerMinutes = 12,
            survivalMode8020 = true,
            subjects = listOf(SubjectEntity(id = 1L, name = "BME", code = "ME101")),
            chapters = listOf(ChapterEntity(id = 2L, subjectId = 1L, title = "Boilers", status = ChapterStatus.STUDIED)),
            reviewLogs = listOf(ReviewLogEntity(id = 3L, chapterId = 2L, reviewedAtMillis = 1_760_000_000_000L, durationMinutes = 10, recallRating = 3, retentionBefore = 0.86, stabilityAfter = 2.4)),
            impQuestions = emptyList(),
            pyqDocuments = listOf(PyqDocumentEntity(id = 4L, subjectId = 1L, fileName = "2024_BME.pdf", analyzedAtMillis = 1_759_000_000_000L)),
            plannedTasks = emptyList(),
            weeklyQuietSlots = listOf(WeeklyQuietSlotEntity(dayOfWeek = 1, hour = 9, isQuiet = true)),
            dailyQuietOverrides = listOf(DailyQuietOverrideEntity(epochDay = 20_400L, hour = 10, isQuiet = false))
        )

        val decoded = json.decodeFromString<CloudSyncEnvelope>(json.encodeToString(envelope))
        assertEquals(envelope, decoded)
        assertEquals("2024_BME.pdf", decoded.pyqDocuments.single().fileName)
        assertTrue(decoded.weeklyQuietSlots.single().isQuiet)
    }
}
