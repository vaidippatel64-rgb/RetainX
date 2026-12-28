package com.curveguard.app.data

import androidx.room.withTransaction
import com.curveguard.app.ai.ParsedSyllabusSubject
import com.curveguard.app.ai.PyqAnalysisResult
import com.curveguard.app.ai.StudyCoachAgent
import com.curveguard.app.ai.StudySnapshot
import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.DeadlineCategory
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.CurveGuardDatabase
import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.DatabaseSnapshot
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.PyqDocumentEntity
import com.curveguard.app.data.local.ReviewLogEntity
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.data.local.UndoRedoManager
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import com.curveguard.app.domain.ExamMasterPlanner
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.domain.QuietHoursEngine
import com.curveguard.app.domain.RoadmapResult
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max

class StudyRepository(
    val db: CurveGuardDatabase,
    val settingsRepository: SettingsRepository,
    val coachAgent: StudyCoachAgent,
    val undoRedoManager: UndoRedoManager,
    private val onScheduleMutated: suspend () -> Unit
) {
    val subjectsFlow: Flow<List<SubjectEntity>> = db.subjectDao().observeAll()
    val chaptersFlow: Flow<List<ChapterEntity>> = db.chapterDao().observeAll()
    val plannedTasksFlow: Flow<List<PlannedTaskEntity>> = db.plannedTaskDao().observeAll()
    val weeklyQuietFlow: Flow<List<WeeklyQuietSlotEntity>> = db.quietHoursDao().observeWeeklySlots()
    val dailyOverridesFlow: Flow<List<DailyQuietOverrideEntity>> = db.quietHoursDao().observeDailyOverrides()
    val deadlinesFlow: Flow<List<AcademicDeadlineEntity>> = db.academicDeadlineDao().observeAll()

    fun observeSubject(subjectId: Long): Flow<SubjectEntity?> = db.subjectDao().observeById(subjectId)
    fun observeChaptersBySubject(subjectId: Long): Flow<List<ChapterEntity>> = db.chapterDao().observeBySubject(subjectId)
    fun observeChapter(chapterId: Long): Flow<ChapterEntity?> = db.chapterDao().observeById(chapterId)
    fun observeReviewLogs(chapterId: Long): Flow<List<ReviewLogEntity>> = db.reviewLogDao().observeByChapter(chapterId)
    fun observeImpQuestionsBySubject(subjectId: Long): Flow<List<ImpQuestionEntity>> = db.impQuestionDao().observeBySubject(subjectId)
    fun observeImpQuestionsByChapter(chapterId: Long): Flow<List<ImpQuestionEntity>> = db.impQuestionDao().observeByChapter(chapterId)
    fun observePyqDocs(subjectId: Long): Flow<List<PyqDocumentEntity>> = db.pyqDocumentDao().observeBySubject(subjectId)

    suspend fun ensureDefaultsSeeded() {
        if (db.quietHoursDao().countWeeklySlots() == 0) {
            db.quietHoursDao().upsertWeeklySlots(CurveGuardDatabase.defaultWeeklyQuietSlots())
        }
        val today = LocalDate.now().toEpochDay()
        db.quietHoursDao().pruneOldOverrides(today - 7L)
    }

    // --- Global Undo / Redo ---

    private suspend fun captureSnapshot(label: String): DatabaseSnapshot {
        return DatabaseSnapshot(
            label = label,
            subjects = db.subjectDao().getAll(),
            chapters = db.chapterDao().getAll(),
            reviewLogs = db.reviewLogDao().getAll(),
            impQuestions = db.impQuestionDao().getAll(),
            pyqDocuments = db.pyqDocumentDao().getAll(),
            plannedTasks = db.plannedTaskDao().getAll(),
            deadlines = db.academicDeadlineDao().getAll(),
            subjectPauseMapCsv = settingsRepository.getSettings().subjectPauseMapCsv
        )
    }

    private suspend fun recordUndoPoint(label: String) {
        undoRedoManager.pushUndoSnapshot(captureSnapshot(label))
    }

    private suspend fun restoreSnapshot(snapshot: DatabaseSnapshot) {
        snapshot.subjectPauseMapCsv?.let {
            settingsRepository.setSubjectPauseMapCsv(it)
        }
        db.withTransaction {
            db.academicDeadlineDao().deleteAll()
            db.plannedTaskDao().deleteAll()
            db.impQuestionDao().deleteAll()
            db.pyqDocumentDao().deleteAll()
            db.reviewLogDao().deleteAll()
            db.chapterDao().deleteAll()
            db.subjectDao().deleteAll()

            db.subjectDao().insertAll(snapshot.subjects)
            db.chapterDao().insertAll(snapshot.chapters)
            db.reviewLogDao().insertAll(snapshot.reviewLogs)
            db.impQuestionDao().insertAll(snapshot.impQuestions)
            db.pyqDocumentDao().insertAll(snapshot.pyqDocuments)
            db.plannedTaskDao().insertAll(snapshot.plannedTasks)
            db.academicDeadlineDao().insertAll(snapshot.deadlines)
        }
        onScheduleMutated()
    }

    suspend fun undo(): String? {
        val current = captureSnapshot("")
        val previous = undoRedoManager.popForUndo(current) ?: return null
        restoreSnapshot(previous)
        return previous.label
    }

    suspend fun redo(): String? {
        val current = captureSnapshot("")
        val next = undoRedoManager.popForRedo(current) ?: return null
        restoreSnapshot(next)
        return next.label
    }

    // --- Subjects ---

    suspend fun addSubject(
        name: String,
        code: String = "",
        colorHex: Long = 0xFF22D3EE,
        examDateEpochDay: Long? = null,
        bufferDays: Int = 2
    ): Long {
        recordUndoPoint("Add subject $name")
        val id = db.subjectDao().insert(
            SubjectEntity(
                name = name.trim(),
                code = code.trim(),
                colorHex = colorHex,
                examDateEpochDay = examDateEpochDay,
                bufferDaysBeforeExam = bufferDays.coerceIn(1, 7),
                isExamModeActive = examDateEpochDay != null
            )
        )
        onScheduleMutated()
        return id
    }

    suspend fun updateSubjectDetails(
        subjectId: Long,
        name: String,
        code: String,
        colorHex: Long
    ) {
        val existing = db.subjectDao().getById(subjectId) ?: return
        recordUndoPoint("Edit ${existing.name}")
        db.subjectDao().update(
            existing.copy(
                name = name.trim().ifBlank { existing.name },
                code = code.trim(),
                colorHex = colorHex
            )
        )
        onScheduleMutated()
    }

    suspend fun updateSubjectExamSettings(
        subjectId: Long,
        examDateEpochDay: Long?,
        bufferDays: Int
    ) {
        val existing = db.subjectDao().getById(subjectId) ?: return
        recordUndoPoint("Update exam date for ${existing.name}")
        db.subjectDao().update(
            existing.copy(
                examDateEpochDay = examDateEpochDay,
                bufferDaysBeforeExam = bufferDays.coerceIn(1, 7),
                isExamModeActive = examDateEpochDay != null
            )
        )
        if (examDateEpochDay != null) {
            recompressChaptersForSubject(subjectId, examDateEpochDay)
            regenerateExamRoadmapInternal(recordUndo = false)
        } else {
            onScheduleMutated()
        }
    }

    suspend fun applyExamDateToAllSubjects(examDateEpochDay: Long?, bufferDays: Int = 2) {
        recordUndoPoint("Apply exam date to all subjects")
        db.subjectDao().applyExamDateToAll(examDateEpochDay, bufferDays.coerceIn(1, 7))
        if (examDateEpochDay != null) {
            for (subj in db.subjectDao().getAll()) {
                recompressChaptersForSubject(subj.id, examDateEpochDay)
            }
            regenerateExamRoadmapInternal(recordUndo = false)
        } else {
            onScheduleMutated()
        }
    }

    private suspend fun recompressChaptersForSubject(subjectId: Long, examDateEpochDay: Long) {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val updated = db.chapterDao().getBySubject(subjectId).mapNotNull { ch ->
            if (ch.status == ChapterStatus.NOT_STARTED || ch.lastReviewedMillis == null) return@mapNotNull null
            val currentNext = ch.nextReviewMillis ?: return@mapNotNull null
            val rawDays = max(1.0, (currentNext - ch.lastReviewedMillis) / ForgettingCurveEngine.DAY_MS)
            val compressed = ForgettingCurveEngine.computeCompressedNextMillis(
                nowMillis = max(now, ch.lastReviewedMillis),
                rawDays = rawDays,
                examDateEpochDay = examDateEpochDay,
                zoneId = zone
            )
            ch.copy(nextReviewMillis = compressed)
        }
        if (updated.isNotEmpty()) {
            db.chapterDao().updateAll(updated)
        }
    }

    suspend fun deleteSubject(subject: SubjectEntity) {
        recordUndoPoint("Delete ${subject.name}")
        db.subjectDao().delete(subject)
        onScheduleMutated()
    }

    // --- Chapters & Logs ---

    suspend fun addChapter(
        subjectId: Long,
        unitName: String,
        unitOrder: Int,
        title: String,
        difficulty: Int = 2,
        weightageScore: Int = 50,
        estimatedHours: Float = 2.0f,
        studiedToday: Boolean = false
    ): Long {
        recordUndoPoint("Add chapter $title")
        val subject = db.subjectDao().getById(subjectId)
        val base = ChapterEntity(
            subjectId = subjectId,
            unitName = unitName.ifBlank { "Unit $unitOrder" },
            unitOrder = unitOrder.coerceAtLeast(1),
            title = title.trim(),
            difficulty = difficulty.coerceIn(1, 3),
            weightageScore = weightageScore.coerceIn(10, 100),
            estimatedHours = estimatedHours.coerceIn(0.5f, 10.0f)
        )
        val finalChapter = if (studiedToday) {
            ForgettingCurveEngine.logInitialStudy(
                chapter = base,
                nowMillis = System.currentTimeMillis(),
                examDateEpochDay = subject?.examDateEpochDay
            )
        } else {
            base
        }
        val id = db.chapterDao().insert(finalChapter)
        onScheduleMutated()
        return id
    }

    suspend fun updateChapter(chapter: ChapterEntity) {
        recordUndoPoint("Edit ${chapter.title}")
        db.chapterDao().update(chapter)
        onScheduleMutated()
    }

    suspend fun deleteChapter(chapter: ChapterEntity) {
        recordUndoPoint("Delete ${chapter.title}")
        db.chapterDao().delete(chapter)
        onScheduleMutated()
    }

    suspend fun logChapterStudiedToday(chapterId: Long) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Log ${chapter.title}")
        logChapterStudiedInternal(chapter)
        onScheduleMutated()
    }

    /**
     * Logs a chapter studied today and automatically refreshes future days of the
     * exam roadmap so it isn't redundantly re-scheduled as NEW_STUDY tomorrow.
     */
    suspend fun logChapterByFuzzyMatch(chapterId: Long) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Log ${chapter.title}")
        logChapterStudiedInternal(chapter)
        val today = LocalDate.now().toEpochDay()
        rearrangeFutureDaysIfExamActive(fromEpochDay = today + 1L, pinnedThroughEpochDay = today)
        onScheduleMutated()
    }

    private suspend fun logChapterStudiedInternal(chapter: ChapterEntity) {
        val subject = db.subjectDao().getById(chapter.subjectId)
        val now = System.currentTimeMillis()
        val updated = ForgettingCurveEngine.logInitialStudy(
            chapter = chapter,
            nowMillis = now,
            examDateEpochDay = subject?.examDateEpochDay
        )
        db.chapterDao().update(updated)
        markTodayPlannedTasksCompletedForChapter(chapter.id)
    }

    suspend fun logChapterCompletedInVault(
        chapterId: Long,
        completedOnEpochDay: Long = LocalDate.now().toEpochDay()
    ) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Vault log ${chapter.title}")
        val subject = db.subjectDao().getById(chapter.subjectId)
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val updated = ForgettingCurveEngine.logInitialStudyOnDate(
            chapter = chapter,
            completedOnEpochDay = completedOnEpochDay,
            nowMillis = now,
            examDateEpochDay = subject?.examDateEpochDay
        )
        db.chapterDao().update(updated)
        if (completedOnEpochDay == today) {
            markTodayPlannedTasksCompletedForChapter(chapterId)
        }
        rearrangeFutureDaysIfExamActive(fromEpochDay = today + 1L, pinnedThroughEpochDay = today)
        onScheduleMutated()
    }

    suspend fun logNewChapterInVault(
        subjectName: String,
        chapterTitle: String,
        unitName: String = "Unit 1",
        difficulty: Int = 2,
        completedOnEpochDay: Long = LocalDate.now().toEpochDay()
    ): Long {
        val cleanSubj = subjectName.trim()
        val cleanTitle = chapterTitle.trim()
        recordUndoPoint("Vault add $cleanTitle")
        val existingSubj = db.subjectDao().getAll().firstOrNull {
            it.name.equals(cleanSubj, ignoreCase = true)
        }
        val subjId = existingSubj?.id ?: db.subjectDao().insert(
            SubjectEntity(name = cleanSubj, colorHex = 0xFFC59B38)
        )
        val existingCount = db.chapterDao().getBySubject(subjId).size
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val base = ChapterEntity(
            subjectId = subjId,
            unitName = unitName.ifBlank { "Unit ${existingCount + 1}" },
            unitOrder = existingCount + 1,
            title = cleanTitle,
            difficulty = difficulty.coerceIn(1, 3)
        )
        val logged = ForgettingCurveEngine.logInitialStudyOnDate(
            chapter = base,
            completedOnEpochDay = completedOnEpochDay,
            nowMillis = now,
            examDateEpochDay = existingSubj?.examDateEpochDay
        )
        val id = db.chapterDao().insert(logged)
        rearrangeFutureDaysIfExamActive(fromEpochDay = today + 1L, pinnedThroughEpochDay = today)
        onScheduleMutated()
        return id
    }

    suspend fun resetChapterToNotStarted(chapterId: Long) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Reset ${chapter.title}")
        db.chapterDao().update(
            chapter.copy(
                status = ChapterStatus.NOT_STARTED,
                reviewCount = 0,
                lastReviewedMillis = null,
                nextReviewMillis = null,
                stabilityDays = 1.0
            )
        )
        db.reviewLogDao().deleteByChapter(chapterId)

        val today = LocalDate.now().toEpochDay()
        val completedToday = db.plannedTaskDao().getAll()
            .filter { it.epochDay >= today && it.chapterId == chapterId && it.isCompleted }
            .map { it.copy(isCompleted = false) }
        if (completedToday.isNotEmpty()) {
            db.plannedTaskDao().updateAll(completedToday)
        }
        rearrangeFutureDaysIfExamActive(fromEpochDay = today + 1L, pinnedThroughEpochDay = today)
        onScheduleMutated()
    }

    suspend fun setChapterStatus(chapterId: Long, newStatus: String) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        when (newStatus) {
            ChapterStatus.NOT_STARTED -> resetChapterToNotStarted(chapterId)
            ChapterStatus.STUDIED -> {
                if (chapter.status == ChapterStatus.NOT_STARTED) {
                    logChapterStudiedToday(chapterId)
                } else {
                    recordUndoPoint("Set ${chapter.title} Studied")
                    db.chapterDao().update(chapter.copy(status = ChapterStatus.STUDIED))
                    onScheduleMutated()
                }
            }
            ChapterStatus.MASTERED -> {
                recordUndoPoint("Master ${chapter.title}")
                val now = System.currentTimeMillis()
                db.chapterDao().update(
                    chapter.copy(
                        status = ChapterStatus.MASTERED,
                        lastReviewedMillis = chapter.lastReviewedMillis ?: now,
                        stabilityDays = maxOf(chapter.stabilityDays, 21.0)
                    )
                )
                markTodayPlannedTasksCompletedForChapter(chapterId)
                onScheduleMutated()
            }
        }
    }

    suspend fun updateChapterNextReviewDate(chapterId: Long, nextReviewEpochDay: Long) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Reschedule ${chapter.title}")
        val zone = ZoneId.systemDefault()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val muteUntil = settingsRepository.getSettings().muteUntilEpochMillis
        val candidateMillis = LocalDate.ofEpochDay(nextReviewEpochDay)
            .atTime(9, 0)
            .atZone(zone)
            .toInstant()
            .toEpochMilli()
        val freeMillis = QuietHoursEngine.nextFreeEpochMillis(
            requestedMillis = candidateMillis,
            weeklySlots = weekly,
            dailyOverrides = daily,
            muteUntilEpochMillis = muteUntil,
            zoneId = zone
        )
        val now = System.currentTimeMillis()
        db.chapterDao().update(
            chapter.copy(
                status = if (chapter.status == ChapterStatus.NOT_STARTED) ChapterStatus.STUDIED else chapter.status,
                lastReviewedMillis = chapter.lastReviewedMillis ?: now,
                nextReviewMillis = freeMillis
            )
        )
        onScheduleMutated()
    }

    suspend fun completeChapterRevision(
        chapterId: Long,
        recallRating: Int,
        durationMinutes: Int
    ) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Revise ${chapter.title}")
        val subject = db.subjectDao().getById(chapter.subjectId)
        val now = System.currentTimeMillis()
        val outcome = ForgettingCurveEngine.recordRevision(
            chapter = chapter,
            recallRating = recallRating,
            durationMinutes = durationMinutes,
            nowMillis = now,
            examDateEpochDay = subject?.examDateEpochDay
        )
        db.chapterDao().update(outcome.updatedChapter)
        db.reviewLogDao().insert(outcome.reviewLog)
        markTodayPlannedTasksCompletedForChapter(chapterId)
        onScheduleMutated()
    }

    suspend fun deleteReviewLog(logId: Long, chapterId: Long) {
        val chapter = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Delete review log")
        db.reviewLogDao().deleteById(logId)
        val remaining = db.reviewLogDao().getByChapter(chapterId)
        if (remaining.isEmpty()) {
            db.chapterDao().update(
                chapter.copy(
                    status = ChapterStatus.NOT_STARTED,
                    reviewCount = 0,
                    lastReviewedMillis = null,
                    nextReviewMillis = null,
                    stabilityDays = 1.0
                )
            )
        } else {
            val latest = remaining.last()
            val subject = db.subjectDao().getById(chapter.subjectId)
            val nextMillis = ForgettingCurveEngine.computeCompressedNextMillis(
                nowMillis = latest.reviewedAtMillis,
                rawDays = max(1.0, ForgettingCurveEngine.daysUntilTargetThreshold(
                    latest.stabilityAfter,
                    ForgettingCurveEngine.targetRetentionFor(chapter.isImpChapter)
                )),
                examDateEpochDay = subject?.examDateEpochDay,
                zoneId = ZoneId.systemDefault()
            )
            db.chapterDao().update(
                chapter.copy(
                    reviewCount = remaining.size,
                    lastReviewedMillis = latest.reviewedAtMillis,
                    stabilityDays = latest.stabilityAfter,
                    nextReviewMillis = nextMillis,
                    status = ChapterStatus.STUDIED
                )
            )
        }
        onScheduleMutated()
    }

    suspend fun markPlannedTaskCompleted(taskId: Long) {
        val task = db.plannedTaskDao().getById(taskId) ?: return
        val ch = db.chapterDao().getById(task.chapterId)
        recordUndoPoint("Complete ${ch?.title ?: "task"}")
        db.plannedTaskDao().update(task.copy(isCompleted = true))
        if (ch != null && ch.status == ChapterStatus.NOT_STARTED) {
            val subject = db.subjectDao().getById(ch.subjectId)
            val updated = ForgettingCurveEngine.logInitialStudy(
                chapter = ch,
                nowMillis = System.currentTimeMillis(),
                examDateEpochDay = subject?.examDateEpochDay
            )
            db.chapterDao().update(updated)
        }
        onScheduleMutated()
    }

    suspend fun unmarkPlannedTaskCompleted(taskId: Long) {
        val task = db.plannedTaskDao().getById(taskId) ?: return
        val ch = db.chapterDao().getById(task.chapterId)
        recordUndoPoint("Undo task ${ch?.title ?: ""}")
        db.plannedTaskDao().update(task.copy(isCompleted = false))
        if (ch != null && task.taskType == PlannedTaskType.NEW_STUDY && ch.reviewCount == 0) {
            db.chapterDao().update(
                ch.copy(
                    status = ChapterStatus.NOT_STARTED,
                    lastReviewedMillis = null,
                    nextReviewMillis = null,
                    stabilityDays = 1.0
                )
            )
        }
        onScheduleMutated()
    }

    private suspend fun markTodayPlannedTasksCompletedForChapter(chapterId: Long) {
        val today = LocalDate.now().toEpochDay()
        val todayTasks = db.plannedTaskDao().getAll()
            .filter { it.epochDay == today && it.chapterId == chapterId && !it.isCompleted }
            .map { it.copy(isCompleted = true) }
        if (todayTasks.isNotEmpty()) {
            db.plannedTaskDao().updateAll(todayTasks)
        }
    }

    // --- Replace / Swap + Auto-Rearrange Entire Remaining Schedule ---

    /**
     * Replaces a scheduled task on its day with [replacementChapterId] (e.g. a different
     * chapter the student is studying right now) and automatically rearranges the entire
     * remaining future schedule from day+1 onward so the bumped chapter is cleanly re-slotted
     * and the replacement chapter is not duplicated later.
     */
    suspend fun replaceTaskWithChapterAndRearrange(
        targetTaskId: Long,
        replacementChapterId: Long,
        markOriginalDone: Boolean = false,
        markOriginalEasy: Boolean = false,
        note: String = ""
    ): Boolean {
        val task = db.plannedTaskDao().getById(targetTaskId) ?: return false
        val replacement = db.chapterDao().getById(replacementChapterId) ?: return false
        val original = db.chapterDao().getById(task.chapterId)
        val now = System.currentTimeMillis()

        recordUndoPoint("Replace with ${replacement.title}")

        if (original != null && (markOriginalDone || markOriginalEasy)) {
            db.chapterDao().update(
                original.copy(
                    status = if (markOriginalDone) ChapterStatus.MASTERED else original.status,
                    difficulty = if (markOriginalEasy) 1 else original.difficulty,
                    lastReviewedMillis = if (markOriginalDone) now else original.lastReviewedMillis,
                    stabilityDays = if (markOriginalDone) maxOf(original.stabilityDays, 21.0) else original.stabilityDays
                )
            )
        }

        val effectiveNote = note.ifBlank {
            if (original != null && !markOriginalDone) {
                "Studying instead of ${original.title} (auto-rearranged)"
            } else {
                "Replaced ${original?.title ?: "task"}"
            }
        }

        db.plannedTaskDao().update(
            task.copy(
                chapterId = replacement.id,
                subjectId = replacement.subjectId,
                allocatedHours = replacement.estimatedHours.coerceIn(0.5f, 3.0f),
                isImpTask = replacement.isImpChapter,
                taskType = if (replacement.status == ChapterStatus.NOT_STARTED) {
                    PlannedTaskType.NEW_STUDY
                } else {
                    PlannedTaskType.REVISION
                },
                swapNote = effectiveNote.take(140)
            )
        )

        rearrangeFutureDaysIfExamActive(
            fromEpochDay = task.epochDay + 1L,
            pinnedThroughEpochDay = task.epochDay
        )
        onScheduleMutated()
        return true
    }

    /**
     * Inserts a replacement chapter onto today's schedule when today had no pending task yet,
     * and rearranges future roadmap days cleanly.
     */
    suspend fun addOrReplaceTodayStudyAndRearrange(
        replacementChapterId: Long,
        targetChapterId: Long? = null,
        markOriginalDone: Boolean = false,
        markOriginalEasy: Boolean = false,
        note: String = ""
    ): Boolean {
        val today = LocalDate.now().toEpochDay()
        val allTasks = db.plannedTaskDao().getAll()
        val targetTask = if (targetChapterId != null) {
            allTasks.firstOrNull { it.epochDay >= today && !it.isCompleted && it.chapterId == targetChapterId }
        } else {
            allTasks.firstOrNull { it.epochDay == today && !it.isCompleted }
        }

        if (targetTask != null) {
            return replaceTaskWithChapterAndRearrange(
                targetTaskId = targetTask.id,
                replacementChapterId = replacementChapterId,
                markOriginalDone = markOriginalDone,
                markOriginalEasy = markOriginalEasy,
                note = note
            )
        }

        val replacement = db.chapterDao().getById(replacementChapterId) ?: return false
        recordUndoPoint("Study ${replacement.title} today")

        val now = System.currentTimeMillis()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val muteUntil = settingsRepository.getSettings().muteUntilEpochMillis
        val alarmMillis = QuietHoursEngine.nextFreeEpochMillis(
            requestedMillis = now + 15 * 60_000L,
            weeklySlots = weekly,
            dailyOverrides = daily,
            muteUntilEpochMillis = muteUntil
        )

        db.plannedTaskDao().insert(
            PlannedTaskEntity(
                epochDay = today,
                chapterId = replacement.id,
                subjectId = replacement.subjectId,
                taskType = if (replacement.status == ChapterStatus.NOT_STARTED) {
                    PlannedTaskType.NEW_STUDY
                } else {
                    PlannedTaskType.REVISION
                },
                scheduledAlarmMillis = alarmMillis,
                allocatedHours = replacement.estimatedHours.coerceIn(0.5f, 3.0f),
                isImpTask = replacement.isImpChapter,
                swapNote = note.ifBlank { "Added for today (auto-rearranged)" }.take(140)
            )
        )

        rearrangeFutureDaysIfExamActive(
            fromEpochDay = today + 1L,
            pinnedThroughEpochDay = today
        )
        onScheduleMutated()
        return true
    }

    suspend fun executeChapterSwap(
        targetTaskId: Long,
        replacementChapterId: Long,
        swapReason: String,
        markOriginalMastered: Boolean = false,
        markOriginalEasy: Boolean = false
    ): Boolean {
        return replaceTaskWithChapterAndRearrange(
            targetTaskId = targetTaskId,
            replacementChapterId = replacementChapterId,
            markOriginalDone = markOriginalMastered,
            markOriginalEasy = markOriginalEasy,
            note = swapReason
        )
    }

    suspend fun executeSwapByChapterId(
        targetChapterId: Long,
        replacementChapterId: Long,
        swapReason: String,
        markOriginalMastered: Boolean = false,
        markOriginalEasy: Boolean = false
    ): Boolean {
        val today = LocalDate.now().toEpochDay()
        val task = db.plannedTaskDao().getAll()
            .firstOrNull { it.epochDay >= today && !it.isCompleted && it.chapterId == targetChapterId }
            ?: return false
        return replaceTaskWithChapterAndRearrange(
            targetTaskId = task.id,
            replacementChapterId = replacementChapterId,
            markOriginalDone = markOriginalMastered,
            markOriginalEasy = markOriginalEasy,
            note = swapReason
        )
    }

    private suspend fun rearrangeFutureDaysIfExamActive(
        fromEpochDay: Long,
        pinnedThroughEpochDay: Long
    ) {
        val today = LocalDate.now().toEpochDay()
        val subjects = db.subjectDao().getAll()
        if (subjects.none { it.examDateEpochDay != null && it.examDateEpochDay >= fromEpochDay }) return

        val settings = settingsRepository.getSettings()
        val chapters = db.chapterDao().getAll()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val pinnedIds = db.plannedTaskDao().getAll()
            .filter { it.epochDay in today..pinnedThroughEpochDay }
            .map { it.chapterId }
            .toSet()

        val futurePlan = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = subjects,
            chapters = chapters,
            weeklySlots = weekly,
            dailyOverrides = daily,
            dailyStudyHoursTarget = settings.dailyStudyHoursTarget,
            survivalMode8020 = settings.survivalMode8020,
            nowMillis = System.currentTimeMillis(),
            startEpochDay = fromEpochDay,
            alreadyScheduledChapterIds = pinnedIds
        )
        db.plannedTaskDao().replaceRoadmapTasksFrom(fromEpochDay, futurePlan.plannedTasks)
    }

    // --- Quiet Hours ---

    suspend fun toggleTodayHourQuiet(epochDay: Long, hour: Int, isQuiet: Boolean) {
        db.quietHoursDao().upsertDailyOverride(
            DailyQuietOverrideEntity(epochDay = epochDay, hour = hour, isQuiet = isQuiet)
        )
        shiftCollidingTasks(epochDay)
        onScheduleMutated()
    }

    suspend fun clearTodayOverrides(epochDay: Long) {
        db.quietHoursDao().clearDayOverrides(epochDay)
        shiftCollidingTasks(epochDay)
        onScheduleMutated()
    }

    suspend fun toggleWeeklySlotQuiet(dayOfWeek: Int, hour: Int, isQuiet: Boolean) {
        db.quietHoursDao().upsertWeeklySlot(WeeklyQuietSlotEntity(dayOfWeek, hour, isQuiet))
        shiftCollidingTasks(LocalDate.now().toEpochDay())
        onScheduleMutated()
    }

    suspend fun applyWeeklyPreset(preset: String) {
        val slots = mutableListOf<WeeklyQuietSlotEntity>()
        for (d in 1..7) {
            for (h in 0..23) {
                val quiet = when (preset) {
                    "COLLEGE_9_TO_4" -> (h == 23 || h in 0..5) || (d in 1..5 && h in 9..15)
                    "NIGHT_OWL" -> h in 2..9
                    "CLEAR_ALL" -> false
                    else -> false
                }
                slots.add(WeeklyQuietSlotEntity(d, h, quiet))
            }
        }
        db.quietHoursDao().upsertWeeklySlots(slots)
        onScheduleMutated()
    }

    suspend fun muteTemporarily(minutes: Int) {
        val until = System.currentTimeMillis() + minutes.coerceAtLeast(1) * 60_000L
        settingsRepository.setMuteUntilEpochMillis(until)
        onScheduleMutated()
    }

    suspend fun clearTemporaryMute() {
        settingsRepository.setMuteUntilEpochMillis(0L)
        onScheduleMutated()
    }

    private suspend fun shiftCollidingTasks(fromEpochDay: Long) {
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val muteUntil = settingsRepository.getSettings().muteUntilEpochMillis
        val zone = ZoneId.systemDefault()
        val tasks = db.plannedTaskDao().getAll()
            .filter { it.epochDay >= fromEpochDay && !it.isCompleted }
            .map { task ->
                val shifted = QuietHoursEngine.nextFreeEpochMillis(
                    requestedMillis = task.scheduledAlarmMillis,
                    weeklySlots = weekly,
                    dailyOverrides = daily,
                    muteUntilEpochMillis = muteUntil,
                    zoneId = zone
                )
                task.copy(scheduledAlarmMillis = shifted)
            }
        if (tasks.isNotEmpty()) {
            db.plannedTaskDao().updateAll(tasks)
        }
    }

    // --- Roadmap Generation ---

    suspend fun regenerateExamRoadmap(): RoadmapResult {
        recordUndoPoint("Rebuild 0→100 roadmap")
        return regenerateExamRoadmapInternal(recordUndo = false)
    }

    private suspend fun regenerateExamRoadmapInternal(recordUndo: Boolean): RoadmapResult {
        if (recordUndo) recordUndoPoint("Rebuild 0→100 roadmap")
        ensureDefaultsSeeded()
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val settings = settingsRepository.getSettings()
        val subjects = db.subjectDao().getAll()
        val chapters = db.chapterDao().getAll()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val deadlines = db.academicDeadlineDao().getAll()
        val lowEnergyToday = (settings.lowEnergyEpochDay == today)
        val pausedSubjects = SettingsRepository.parseSubjectPauses(settings.subjectPauseMapCsv)
            .filterValues { it > today }

        val result = ExamMasterPlanner.generateRoadmap(
            todayEpochDay = today,
            subjects = subjects,
            chapters = chapters,
            weeklySlots = weekly,
            dailyOverrides = daily,
            dailyStudyHoursTarget = settings.dailyStudyHoursTarget,
            survivalMode8020 = settings.survivalMode8020,
            nowMillis = now,
            lowEnergyOnToday = lowEnergyToday,
            deadlines = deadlines,
            subjectPausedUntilEpochDay = pausedSubjects
        )
        db.plannedTaskDao().replaceRoadmapTasksFrom(today, result.plannedTasks)
        onScheduleMutated()
        return result
    }

    // --- Syllabus & PYQ Imports ---

    suspend fun importParsedSyllabus(
        subjectsToSave: List<ParsedSyllabusSubject>,
        targetSubjectId: Long? = null
    ): Int {
        recordUndoPoint("Import syllabus")
        val palette = listOf(0xFF22D3EE, 0xFFF59E0B, 0xFF34D399, 0xFFA78BFA, 0xFFFB7185, 0xFF60A5FA)
        var totalInserted = 0
        val existingCount = db.subjectDao().getAll().size

        subjectsToSave.forEachIndexed { idx, parsedSubj ->
            val subjectId = if (targetSubjectId != null && idx == 0) {
                targetSubjectId
            } else {
                db.subjectDao().insert(
                    SubjectEntity(
                        name = parsedSubj.subjectName.ifBlank { "Engineering Subject ${idx + 1}" },
                        code = parsedSubj.subjectCode,
                        colorHex = palette[(existingCount + idx) % palette.size]
                    )
                )
            }
            val entities = parsedSubj.chapters.map { ch ->
                ChapterEntity(
                    subjectId = subjectId,
                    unitName = ch.unitName,
                    unitOrder = ch.unitOrder,
                    title = ch.title,
                    difficulty = ch.difficulty.coerceIn(1, 3),
                    weightageScore = ch.weightageScore.coerceIn(10, 100),
                    estimatedHours = ch.estimatedHours.coerceIn(0.5f, 6.0f),
                    quickNotes = ch.weightageReason
                )
            }
            db.chapterDao().insertAll(entities)
            totalInserted += entities.size
        }

        val anyExamActive = db.subjectDao().getAll().any { it.examDateEpochDay != null }
        if (anyExamActive) {
            regenerateExamRoadmapInternal(recordUndo = false)
        } else {
            onScheduleMutated()
        }
        return totalInserted
    }

    suspend fun applyPyqAnalysis(
        subjectId: Long,
        analysis: PyqAnalysisResult
    ) {
        recordUndoPoint("Apply PYQ 80/20 analysis")
        val now = System.currentTimeMillis()
        val docs = analysis.fileNames.map { name ->
            PyqDocumentEntity(
                subjectId = subjectId,
                fileName = name,
                yearLabel = Regex("""20\d{2}""").find(name)?.value ?: "",
                analyzedAtMillis = now,
                extractionSource = analysis.extractionSource
            )
        }
        db.pyqDocumentDao().insertAll(docs)

        val existingChapters = db.chapterDao().getBySubject(subjectId)
        val impById = analysis.impChapters.associateBy { it.chapterId }
        val updatedChapters = existingChapters.map { ch ->
            val imp = impById[ch.id]
            if (imp != null) {
                ch.copy(
                    isImpChapter = true,
                    impScore = imp.impScore.coerceIn(50, 100),
                    impSummary = imp.impSummary
                )
            } else {
                ch
            }
        }
        if (updatedChapters.isNotEmpty()) {
            db.chapterDao().updateAll(updatedChapters)
        }

        val questionEntities = analysis.impQuestions.map { q ->
            ImpQuestionEntity(
                chapterId = q.chapterId,
                subjectId = subjectId,
                questionText = q.questionText,
                frequencyCount = q.frequencyCount.coerceAtLeast(1),
                totalPapersAnalyzed = q.totalPapersAnalyzed.coerceAtLeast(1),
                yearsAsked = q.yearsAsked,
                estimatedMarks = q.estimatedMarks.coerceAtLeast(0)
            )
        }
        if (questionEntities.isNotEmpty()) {
            db.impQuestionDao().deleteBySubject(subjectId)
            db.impQuestionDao().insertAll(questionEntities)
        }

        val subject = db.subjectDao().getById(subjectId)
        if (subject?.examDateEpochDay != null) {
            regenerateExamRoadmapInternal(recordUndo = false)
        } else {
            onScheduleMutated()
        }
    }

    suspend fun addManualImpQuestion(
        subjectId: Long,
        chapterId: Long?,
        questionText: String,
        estimatedMarks: Int
    ) {
        if (questionText.isBlank()) return
        recordUndoPoint("Add IMP question")
        db.impQuestionDao().insert(
            ImpQuestionEntity(
                chapterId = chapterId,
                subjectId = subjectId,
                questionText = questionText.trim(),
                frequencyCount = 1,
                totalPapersAnalyzed = 1,
                yearsAsked = "Manual",
                estimatedMarks = estimatedMarks.coerceAtLeast(0)
            )
        )
    }

    suspend fun deleteImpQuestion(questionId: Long) {
        recordUndoPoint("Delete IMP question")
        db.impQuestionDao().deleteById(questionId)
    }

    suspend fun toggleImpQuestionPracticed(question: ImpQuestionEntity) {
        db.impQuestionDao().update(question.copy(isPracticed = !question.isPracticed))
    }

    suspend fun incrementSnoozeForChapter(chapterId: Long) {
        val today = LocalDate.now().toEpochDay()
        val task = db.plannedTaskDao().getAll()
            .firstOrNull { it.epochDay == today && it.chapterId == chapterId && !it.isCompleted }
            ?: return
        db.plannedTaskDao().update(task.copy(snoozeCount = task.snoozeCount + 1))
    }

    // --- Low-Energy Day Mode, Deadlines & Vault Snooze ---

    suspend fun toggleLowEnergyToday(enabled: Boolean): RoadmapResult {
        val today = LocalDate.now().toEpochDay()
        recordUndoPoint(if (enabled) "Enable Low-Energy Day" else "Disable Low-Energy Day")
        settingsRepository.setLowEnergyEpochDay(if (enabled) today else 0L)
        return regenerateExamRoadmapInternal(recordUndo = false)
    }

    suspend fun addAcademicDeadline(
        title: String,
        category: String = DeadlineCategory.ASSIGNMENT,
        subjectId: Long? = null,
        dueEpochDay: Long,
        estimatedPrepHours: Float = 1.5f,
        notes: String = ""
    ): Long {
        if (title.isBlank()) return 0L
        recordUndoPoint("Add deadline ${title.trim()}")
        val id = db.academicDeadlineDao().insert(
            AcademicDeadlineEntity(
                subjectId = subjectId,
                title = title.trim(),
                category = category,
                dueEpochDay = dueEpochDay,
                estimatedPrepHours = estimatedPrepHours.coerceIn(0.5f, 8.0f),
                notes = notes.trim()
            )
        )
        regenerateExamRoadmapInternal(recordUndo = false)
        return id
    }

    suspend fun toggleAcademicDeadlineCompleted(deadlineId: Long) {
        val existing = db.academicDeadlineDao().getById(deadlineId) ?: return
        recordUndoPoint(if (existing.isCompleted) "Reopen ${existing.title}" else "Complete ${existing.title}")
        db.academicDeadlineDao().update(existing.copy(isCompleted = !existing.isCompleted))
        regenerateExamRoadmapInternal(recordUndo = false)
    }

    suspend fun deleteAcademicDeadline(deadlineId: Long) {
        val existing = db.academicDeadlineDao().getById(deadlineId) ?: return
        recordUndoPoint("Delete deadline ${existing.title}")
        db.academicDeadlineDao().delete(existing)
        regenerateExamRoadmapInternal(recordUndo = false)
    }

    suspend fun snoozeChapterVault(chapterId: Long, minutes: Int = 15) {
        val existing = db.chapterDao().getById(chapterId) ?: return
        recordUndoPoint("Snooze ${existing.title} ${minutes}m")
        val now = System.currentTimeMillis()
        val base = max(now, existing.nextReviewMillis ?: now)
        val next = base + minutes.coerceIn(5, 720) * 60_000L
        db.chapterDao().update(existing.copy(nextReviewMillis = next))
        incrementSnoozeForChapter(chapterId)
        onScheduleMutated()
    }

    suspend fun pauseSubjectsForDays(subjectIds: List<Long>, days: Int): RoadmapResult {
        val today = LocalDate.now().toEpochDay()
        val safeDays = days.coerceIn(1, 30)
        val resumeEpochDay = today + safeDays.toLong()
        val allSubjects = db.subjectDao().getAll()
        val names = allSubjects.filter { it.id in subjectIds }.joinToString(", ") { it.name }.ifBlank { "subject" }
        recordUndoPoint("Pause $names for ${safeDays}d")

        val current = SettingsRepository.parseSubjectPauses(settingsRepository.getSettings().subjectPauseMapCsv)
            .filterValues { it > today }
            .toMutableMap()
        for (id in subjectIds) {
            current[id] = resumeEpochDay
        }
        settingsRepository.setSubjectPauseMapCsv(SettingsRepository.serializeSubjectPauses(current))
        return regenerateExamRoadmapInternal(recordUndo = false)
    }

    suspend fun resumeSubjects(subjectIds: List<Long>): RoadmapResult {
        val today = LocalDate.now().toEpochDay()
        recordUndoPoint(if (subjectIds.isEmpty()) "Resume all paused subjects" else "Resume paused subject")
        val current = SettingsRepository.parseSubjectPauses(settingsRepository.getSettings().subjectPauseMapCsv)
            .filterValues { it > today }
            .toMutableMap()
        if (subjectIds.isEmpty()) {
            current.clear()
        } else {
            subjectIds.forEach { current.remove(it) }
        }
        settingsRepository.setSubjectPauseMapCsv(SettingsRepository.serializeSubjectPauses(current))
        return regenerateExamRoadmapInternal(recordUndo = false)
    }

    suspend fun getLiveSnapshot(): StudySnapshot {
        val now = System.currentTimeMillis()
        val today = LocalDate.now().toEpochDay()
        val zone = ZoneId.systemDefault()
        val settings = settingsRepository.getSettings()
        val weekly = db.quietHoursDao().getWeeklySlots()
        val daily = db.quietHoursDao().getDailyOverrides()
        val window = QuietHoursEngine.describeCurrentWindow(
            nowMillis = now,
            weeklySlots = weekly,
            dailyOverrides = daily,
            muteUntilEpochMillis = settings.muteUntilEpochMillis,
            zoneId = zone
        )
        val subjects = db.subjectDao().getAll()
        val chapters = db.chapterDao().getAll()
        val todayTasks = db.plannedTaskDao().getAll().filter { it.epochDay == today }
        val impQuestions = db.impQuestionDao().getAll()

        return StudySnapshot(
            todayEpochDay = today,
            nowMillis = now,
            freeHoursRemainingToday = window.freeHoursRemainingToday,
            isQuietNow = window.isQuietNow,
            subjects = subjects,
            chapters = chapters,
            todayTasks = todayTasks,
            impQuestions = impQuestions
        )
    }
}
