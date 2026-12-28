package com.curveguard.app.sync

import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.ReviewLogEntity
import com.curveguard.app.data.local.SubjectEntity
import kotlinx.serialization.Serializable

@Serializable
data class WebChapterDto(
    val id: Long,
    val subjectId: Long,
    val unitName: String,
    val unitOrder: Int,
    val title: String,
    val difficulty: Int,
    val weightageScore: Int,
    val estimatedHours: Float,
    val inExamScope: Boolean,
    val status: String,
    val stabilityDays: Double,
    val fsrsDifficulty: Double,
    val reviewCount: Int,
    val lastReviewedMillis: Long? = null,
    val nextReviewMillis: Long? = null,
    val isImpChapter: Boolean,
    val impScore: Int,
    val impSummary: String,
    val quickNotes: String,
    val retentionPct: Int,
    val targetRetentionPct: Int,
    val isOverdue: Boolean,
    val daysUntilThreshold: Double
)

@Serializable
data class WebVaultTimetableDto(
    val epochDay: Long,
    val chapterId: Long,
    val subjectId: Long,
    val passNumber: Int,
    val dayLabel: String,
    val isDueOrOverdue: Boolean,
    val retentionAtPassPct: Int,
    val isImpChapter: Boolean
)

@Serializable
data class WebHourSlotDto(
    val hour: Int,
    val isQuiet: Boolean,
    val isOverride: Boolean
)

@Serializable
data class WebSettingsSummaryDto(
    val dailyStudyHoursTarget: Float,
    val defaultRevisionTimerMinutes: Int,
    val survivalMode8020: Boolean,
    val geminiModelId: String,
    val hasGeminiKey: Boolean,
    val cloudSyncEnabled: Boolean,
    val cloudSyncUrl: String,
    val cloudSyncCode: String
)

@Serializable
data class WebSyncStateDto(
    val updatedAtMillis: Long,
    val todayEpochDay: Long,
    val windowStatusLabel: String,
    val isQuietNow: Boolean,
    val freeHoursRemaining: Int,
    val canUndo: Boolean,
    val canRedo: Boolean,
    val undoLabel: String,
    val redoLabel: String,
    val proactiveNudge: String,
    val settings: WebSettingsSummaryDto,
    val subjects: List<SubjectEntity>,
    val chapters: List<WebChapterDto>,
    val reviewLogs: List<ReviewLogEntity>,
    val impQuestions: List<ImpQuestionEntity>,
    val plannedTasks: List<PlannedTaskEntity>,
    val vaultTimetable: List<WebVaultTimetableDto>,
    val todaySlots: List<WebHourSlotDto>,
    val impDays: List<Long>,
    val lowEnergyToday: Boolean = false,
    val distractionShieldEnabled: Boolean = false,
    val deadlines: List<AcademicDeadlineEntity> = emptyList(),
    val pausedSubjects: Map<Long, Long> = emptyMap()
)

@Serializable
data class ApiActionResult(
    val ok: Boolean,
    val message: String = "",
    val mutated: Boolean = false,
    val reply: String = ""
)

@Serializable
data class VaultLogRequest(
    val chapterId: Long? = null,
    val subjectName: String = "",
    val chapterTitle: String = "",
    val unitName: String = "Unit 1",
    val difficulty: Int = 2,
    val completedOnEpochDay: Long? = null
)

@Serializable
data class ReviseRequest(
    val chapterId: Long,
    val recallRating: Int = 3,
    val durationMinutes: Int = 10
)

@Serializable
data class ChapterIdRequest(
    val chapterId: Long
)

@Serializable
data class ChapterStatusRequest(
    val chapterId: Long,
    val status: String
)

@Serializable
data class ChapterAddRequest(
    val subjectId: Long,
    val unitName: String = "Unit 1",
    val title: String,
    val difficulty: Int = 2,
    val weightageScore: Int = 60,
    val estimatedHours: Float = 2.0f,
    val studiedToday: Boolean = false
)

@Serializable
data class ChapterEditRequest(
    val chapterId: Long,
    val title: String? = null,
    val unitName: String? = null,
    val unitOrder: Int? = null,
    val weightageScore: Int? = null,
    val estimatedHours: Float? = null,
    val difficulty: Int? = null,
    val inExamScope: Boolean? = null,
    val isImpChapter: Boolean? = null,
    val quickNotes: String? = null
)

@Serializable
data class SubjectAddRequest(
    val name: String,
    val code: String = "",
    val colorHex: Long = 0xFFC59B38
)

@Serializable
data class SubjectEditRequest(
    val subjectId: Long,
    val name: String,
    val code: String = "",
    val colorHex: Long = 0xFFC59B38
)

@Serializable
data class SubjectIdRequest(
    val subjectId: Long
)

@Serializable
data class ExamDateRequest(
    val subjectId: Long,
    val examDateEpochDay: Long? = null,
    val bufferDays: Int = 2
)

@Serializable
data class TaskActionRequest(
    val taskId: Long
)

@Serializable
data class TaskReplaceRequest(
    val taskId: Long,
    val replacementChapterId: Long,
    val markOriginalDone: Boolean = false,
    val markOriginalEasy: Boolean = false,
    val note: String = ""
)

@Serializable
data class QuietToggleRequest(
    val hour: Int,
    val isQuiet: Boolean
)

@Serializable
data class MuteRequest(
    val minutes: Int = 60
)

@Serializable
data class AiChatRequest(
    val message: String,
    val forceAlternative: Boolean = false,
    val undoPreviousMutation: Boolean = false
)

@Serializable
data class LowEnergyRequest(
    val enabled: Boolean
)

@Serializable
data class DeadlineAddRequest(
    val title: String,
    val category: String = "ASSIGNMENT",
    val subjectId: Long? = null,
    val dueEpochDay: Long,
    val estimatedPrepHours: Float = 1.5f,
    val notes: String = ""
)

@Serializable
data class DeadlineIdRequest(
    val deadlineId: Long
)

@Serializable
data class VaultSnoozeRequest(
    val chapterId: Long,
    val minutes: Int = 15
)

@Serializable
data class SubjectResumeRequest(
    val subjectId: Long? = null
)
