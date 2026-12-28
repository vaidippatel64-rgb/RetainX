package com.curveguard.app.domain

import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.DailyQuietOverrideEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.data.local.WeeklyQuietSlotEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.max
import kotlin.math.min

data class SubjectFeasibility(
    val subjectId: Long,
    val subjectName: String,
    val daysRemaining: Long,
    val remainingHours: Float,
    val unstartedCount: Int,
    val unscheduledCount: Int
)

data class RoadmapResult(
    val plannedTasks: List<PlannedTaskEntity>,
    val impDays: Set<Long>,
    val subjectDiagnostics: List<SubjectFeasibility>,
    val unscheduledChaptersCount: Int,
    val totalRequiredHours: Float,
    val totalAvailableHours: Float,
    val recommendedDailyHours: Float
) {
    val isTight: Boolean get() = unscheduledChaptersCount > 0 || totalRequiredHours > totalAvailableHours * 0.95f
}

data class SwapSuggestion(
    val replacementChapter: ChapterEntity,
    val replacementSubject: SubjectEntity,
    val reason: String
)

/**
 * Simultaneous Multi-Subject 0->100 Exam Master Planner.
 *
 * Balances due forgetting-curve revisions, pre-exam 2-day final revision buffers, and
 * Smart Interleaved new-chapter learning across all active exam subjects, giving 80/20 IMP
 * chapters and high-weightage units priority placement and flagging IMP Days.
 */
object ExamMasterPlanner {

    fun generateRoadmap(
        todayEpochDay: Long,
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>,
        weeklySlots: List<WeeklyQuietSlotEntity>,
        dailyOverrides: List<DailyQuietOverrideEntity>,
        dailyStudyHoursTarget: Float,
        survivalMode8020: Boolean,
        nowMillis: Long,
        zoneId: ZoneId = ZoneId.systemDefault(),
        startEpochDay: Long = todayEpochDay,
        alreadyScheduledChapterIds: Set<Long> = emptySet(),
        lowEnergyOnToday: Boolean = false,
        deadlines: List<AcademicDeadlineEntity> = emptyList(),
        subjectPausedUntilEpochDay: Map<Long, Long> = emptyMap()
    ): RoadmapResult {
        val effectiveStartDay = max(todayEpochDay, startEpochDay)
        val activeSubjects = subjects.filter {
            it.examDateEpochDay != null && it.examDateEpochDay >= effectiveStartDay
        }.sortedBy { it.examDateEpochDay }

        if (activeSubjects.isEmpty()) {
            return RoadmapResult(
                plannedTasks = emptyList(),
                impDays = emptySet(),
                subjectDiagnostics = emptyList(),
                unscheduledChaptersCount = 0,
                totalRequiredHours = 0f,
                totalAvailableHours = 0f,
                recommendedDailyHours = dailyStudyHoursTarget
            )
        }

        val subjectMap = activeSubjects.associateBy { it.id }
        val maxExamDay = activeSubjects.maxOf { it.examDateEpochDay!! }
        val inScopeChapters = chapters.filter {
            it.inExamScope && subjectMap.containsKey(it.subjectId)
        }

        val unstartedBySubject = inScopeChapters
            .filter { it.status == ChapterStatus.NOT_STARTED && !alreadyScheduledChapterIds.contains(it.id) }
            .groupBy { it.subjectId }
            .mapValues { (_, list) ->
                list.sortedWith(
                    compareByDescending<ChapterEntity> { it.isImpChapter }
                        .thenByDescending { it.weightageScore }
                        .thenBy { it.unitOrder }
                        .thenBy { it.id }
                ).toMutableList()
            }
            .toMutableMap()

        // Track known/projected revisions by (chapterId -> scheduledEpochDay)
        val pendingRevisionChapters = inScopeChapters
            .filter { it.status != ChapterStatus.NOT_STARTED }
            .associateBy { it.id }
            .toMutableMap()

        val projectedRevisionDays = mutableMapOf<Long, MutableSet<Long>>()
        for (ch in pendingRevisionChapters.values) {
            val dueDay = ch.nextReviewMillis?.let {
                Instant.ofEpochMilli(it).atZone(zoneId).toLocalDate().toEpochDay()
            } ?: (todayEpochDay + 1L)
            projectedRevisionDays.getOrPut(ch.id) { mutableSetOf() }.add(max(effectiveStartDay, dueDay))
        }

        // Also project spaced revisions for unstarted chapters already pinned on earlier days (e.g. today)
        for (ch in inScopeChapters) {
            if (ch.status == ChapterStatus.NOT_STARTED && alreadyScheduledChapterIds.contains(ch.id)) {
                val subj = subjectMap[ch.subjectId] ?: continue
                scheduleProjectedRevisionsForNewChapter(
                    chapter = ch,
                    studyDay = todayEpochDay,
                    examDay = subj.examDateEpochDay!!,
                    bufferDays = subj.bufferDaysBeforeExam,
                    projectedRevisionDays = projectedRevisionDays
                )
            }
        }

        val resultTasks = mutableListOf<PlannedTaskEntity>()
        val impDays = mutableSetOf<Long>()
        var totalAvailableHours = 0f
        val nowHour = Instant.ofEpochMilli(nowMillis).atZone(zoneId).hour

        for (day in effectiveStartDay..maxExamDay) {
            val freeHoursAll = QuietHoursEngine.freeHoursForDay(day, weeklySlots, dailyOverrides, zoneId)
            val usableHours = if (day == todayEpochDay) {
                freeHoursAll.filter { it >= nowHour }.ifEmpty { freeHoursAll }
            } else {
                freeHoursAll
            }

            val dayFreeCapacity = if (usableHours.isEmpty()) 0f else usableHours.size.toFloat()
            val dayCap = if (dayFreeCapacity <= 0f) {
                0f
            } else {
                min(dailyStudyHoursTarget, max(1.0f, dayFreeCapacity))
            }
            totalAvailableHours += dayCap
            if (dayCap <= 0f) continue

            val isLowEnergyDay = (day == todayEpochDay && lowEnergyOnToday)
            val deadlineReserve = deadlines
                .filter { !it.isCompleted && (it.dueEpochDay == day || it.dueEpochDay == day + 1L) }
                .sumOf { it.estimatedPrepHours.coerceIn(0.5f, 6f).toDouble() }
                .toFloat() * 0.5f
            val baseAfterDeadlines = max(
                min(dayCap, 0.75f),
                dayCap - min(dayCap * 0.5f, deadlineReserve)
            )
            var remainingCap = if (isLowEnergyDay) min(baseAfterDeadlines, 1.5f) else baseAfterDeadlines
            val dayChaptersUsed = mutableSetOf<Long>()
            val dayTasks = mutableListOf<PlannedTaskEntity>()

            fun allocateTask(
                chapter: ChapterEntity,
                subject: SubjectEntity,
                taskType: String,
                hoursCost: Float
            ) {
                val alarmMillis = pickAlarmMillisForDay(
                    day = day,
                    slotIndex = dayTasks.size,
                    usableHours = usableHours,
                    nowMillis = nowMillis,
                    zoneId = zoneId
                )
                dayTasks.add(
                    PlannedTaskEntity(
                        epochDay = day,
                        chapterId = chapter.id,
                        subjectId = subject.id,
                        taskType = taskType,
                        scheduledAlarmMillis = alarmMillis,
                        allocatedHours = hoursCost,
                        isImpTask = chapter.isImpChapter
                    )
                )
                if (chapter.isImpChapter) impDays.add(day)
                dayChaptersUsed.add(chapter.id)
                remainingCap -= hoursCost
            }

            fun isSubjectPausedOn(subjectId: Long, targetDay: Long): Boolean {
                val resumeDay = subjectPausedUntilEpochDay[subjectId] ?: return false
                return targetDay < resumeDay
            }

            // Pass 1: Pre-Exam Final Buffer revisions (1..bufferDays before exam)
            val bufferSubjectsToday = activeSubjects.filter { subj ->
                if (isSubjectPausedOn(subj.id, day)) return@filter false
                val diff = (subj.examDateEpochDay ?: Long.MAX_VALUE) - day
                diff in 1L..subj.bufferDaysBeforeExam.coerceAtLeast(1).toLong()
            }
            for (subj in bufferSubjectsToday) {
                if (remainingCap < 0.25f) break
                val candidates = inScopeChapters
                    .filter { it.subjectId == subj.id && !dayChaptersUsed.contains(it.id) }
                    .sortedWith(
                        compareByDescending<ChapterEntity> { it.isImpChapter }
                            .thenByDescending { it.weightageScore }
                            .thenBy { ForgettingCurveEngine.currentRetention(it, nowMillis) }
                    )
                for (ch in candidates) {
                    if (remainingCap < 0.25f) break
                    val cost = min(0.75f, max(0.35f, ch.estimatedHours * 0.3f))
                    allocateTask(ch, subj, PlannedTaskType.FINAL_BUFFER, cost)
                }
            }

            // Pass 2: Due Forgetting-Curve Revisions across all active subjects
            val dueRevisions = inScopeChapters.filter { ch ->
                if (dayChaptersUsed.contains(ch.id)) return@filter false
                val subj = subjectMap[ch.subjectId] ?: return@filter false
                if (isSubjectPausedOn(subj.id, day)) return@filter false
                if ((subj.examDateEpochDay ?: Long.MAX_VALUE) < day) return@filter false
                val scheduledDays = projectedRevisionDays[ch.id] ?: emptySet()
                scheduledDays.any { it <= day }
            }.sortedWith(
                compareByDescending<ChapterEntity> { it.isImpChapter }
                    .thenBy { subjectMap[it.subjectId]?.examDateEpochDay ?: Long.MAX_VALUE }
                    .thenBy { ForgettingCurveEngine.currentRetention(it, nowMillis) }
            )

            for (ch in dueRevisions) {
                if (remainingCap < 0.25f) break
                val subj = subjectMap[ch.subjectId] ?: continue
                val cost = min(0.75f, max(0.35f, ch.estimatedHours * 0.35f))
                allocateTask(ch, subj, PlannedTaskType.REVISION, cost)
                projectedRevisionDays[ch.id]?.removeAll { it <= day }
            }

            // Pass 3: Simultaneous Multi-Subject Interleaved New Chapters
            // Subjects with upcoming exam outside their final buffer get top priority
            val eligibleSubjects = activeSubjects.filter { subj ->
                if (isSubjectPausedOn(subj.id, day)) return@filter false
                val list = unstartedBySubject[subj.id]
                val examDay = subj.examDateEpochDay ?: return@filter false
                !list.isNullOrEmpty() && day < examDay
            }.sortedByDescending { subj ->
                val examDay = subj.examDateEpochDay!!
                val buffer = subj.bufferDaysBeforeExam.coerceAtLeast(1)
                val targetFinishDay = max(day + 1L, examDay - buffer)
                val daysLeft = max(1L, targetFinishDay - day).toDouble()
                val remainingWeighted = (unstartedBySubject[subj.id] ?: emptyList()).sumOf { ch ->
                    val impBoost = if (ch.isImpChapter) 1.35 else 1.0
                    ch.estimatedHours.toDouble() * impBoost * (0.7 + ch.weightageScore / 200.0)
                }
                val inBufferPenalty = if (examDay - day <= buffer) 0.15 else 1.0
                (remainingWeighted / daysLeft) * inBufferPenalty
            }

            if (survivalMode8020) {
                // Global high-yield 80/20 sweep across urgent subjects first
                val globalHighYield = eligibleSubjects.flatMap { subj ->
                    (unstartedBySubject[subj.id] ?: emptyList())
                        .filter { ch ->
                            val highYield = ch.isImpChapter || ch.weightageScore >= 65
                            highYield && (!isLowEnergyDay || (ch.difficulty == 1 && ch.estimatedHours <= 2.0f))
                        }
                        .map { subj to it }
                }.sortedWith(
                    compareByDescending<Pair<SubjectEntity, ChapterEntity>> { it.second.isImpChapter }
                        .thenBy { it.first.examDateEpochDay ?: Long.MAX_VALUE }
                        .thenByDescending { it.second.weightageScore }
                )

                for ((subj, ch) in globalHighYield) {
                    if (remainingCap < 0.4f) break
                    if (dayChaptersUsed.contains(ch.id)) continue
                    val list = unstartedBySubject[subj.id] ?: continue
                    if (list.remove(ch)) {
                        val cost = min(max(0.75f, ch.estimatedHours), max(0.75f, remainingCap))
                        allocateTask(ch, subj, PlannedTaskType.NEW_STUDY, cost)
                        scheduleProjectedRevisionsForNewChapter(
                            chapter = ch,
                            studyDay = day,
                            examDay = subj.examDateEpochDay!!,
                            bufferDays = subj.bufferDaysBeforeExam,
                            projectedRevisionDays = projectedRevisionDays
                        )
                    }
                }
            }

            // Interleave top 3 urgent subjects round-robin
            val topInterleavedSubjects = eligibleSubjects.take(3)
            var progressMade = true
            while (remainingCap >= 0.5f && progressMade) {
                progressMade = false
                for (subj in topInterleavedSubjects) {
                    if (remainingCap < 0.5f) break
                    val queue = unstartedBySubject[subj.id] ?: continue
                    val nextChapter = if (isLowEnergyDay) {
                        queue.firstOrNull { it.difficulty == 1 && it.estimatedHours <= 2.0f } ?: continue
                    } else {
                        queue.firstOrNull() ?: continue
                    }
                    queue.remove(nextChapter)
                    val cost = min(max(0.75f, nextChapter.estimatedHours), max(0.75f, remainingCap))
                    allocateTask(nextChapter, subj, PlannedTaskType.NEW_STUDY, cost)
                    scheduleProjectedRevisionsForNewChapter(
                        chapter = nextChapter,
                        studyDay = day,
                        examDay = subj.examDateEpochDay!!,
                        bufferDays = subj.bufferDaysBeforeExam,
                        projectedRevisionDays = projectedRevisionDays
                    )
                    progressMade = true
                }
            }

            resultTasks.addAll(dayTasks)
        }

        val diagnostics = activeSubjects.map { subj ->
            val allSubjScope = inScopeChapters.filter { it.subjectId == subj.id }
            val unstartedScope = allSubjScope.filter { it.status == ChapterStatus.NOT_STARTED }
            val remainingUnscheduled = unstartedBySubject[subj.id]?.size ?: 0
            SubjectFeasibility(
                subjectId = subj.id,
                subjectName = subj.name,
                daysRemaining = max(0L, (subj.examDateEpochDay ?: todayEpochDay) - todayEpochDay),
                remainingHours = unstartedScope.sumOf { it.estimatedHours.toDouble() }.toFloat(),
                unstartedCount = unstartedScope.size,
                unscheduledCount = remainingUnscheduled
            )
        }

        val totalUnscheduled = diagnostics.sumOf { it.unscheduledCount }
        val totalReqHours = inScopeChapters
            .filter { it.status == ChapterStatus.NOT_STARTED }
            .sumOf { it.estimatedHours.toDouble() }
            .toFloat() * 1.3f // includes revision overhead
        val spanDays = max(1L, maxExamDay - todayEpochDay + 1L)
        val recDaily = (totalReqHours / spanDays.toFloat()).coerceIn(1.0f, 12.0f)

        return RoadmapResult(
            plannedTasks = resultTasks,
            impDays = impDays,
            subjectDiagnostics = diagnostics,
            unscheduledChaptersCount = totalUnscheduled,
            totalRequiredHours = totalReqHours,
            totalAvailableHours = totalAvailableHours,
            recommendedDailyHours = recDaily
        )
    }

    private fun scheduleProjectedRevisionsForNewChapter(
        chapter: ChapterEntity,
        studyDay: Long,
        examDay: Long,
        bufferDays: Int,
        projectedRevisionDays: MutableMap<Long, MutableSet<Long>>
    ) {
        val set = projectedRevisionDays.getOrPut(chapter.id) { mutableSetOf() }
        val safeLastRevDay = examDay - 1L
        val day1 = studyDay + 1L
        if (day1 <= safeLastRevDay) set.add(day1)
        val day3 = studyDay + 3L
        if (day3 < examDay - bufferDays && day3 <= safeLastRevDay) set.add(day3)
        val day7 = studyDay + 7L
        if (day7 < examDay - bufferDays && day7 <= safeLastRevDay) set.add(day7)
    }

    private fun pickAlarmMillisForDay(
        day: Long,
        slotIndex: Int,
        usableHours: List<Int>,
        nowMillis: Long,
        zoneId: ZoneId
    ): Long {
        val date = LocalDate.ofEpochDay(day)
        val hour = if (usableHours.isNotEmpty()) {
            // Spread reminders smoothly across free hours (prefer morning/evening study blocks)
            usableHours[(slotIndex * 2) % usableHours.size]
        } else {
            (18 + slotIndex) % 24
        }
        val candidate = date.atTime(hour, (slotIndex * 10) % 50)
            .atZone(zoneId)
            .toInstant()
            .toEpochMilli()
        return max(nowMillis + 60_000L, candidate)
    }

    /**
     * Finds the best replacement chapter when the student indicates a scheduled chapter
     * is already complete or too easy and requests an AI/Smart Swap.
     */
    fun findBestSwapCandidate(
        targetTask: PlannedTaskEntity,
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>,
        sameDayTasks: List<PlannedTaskEntity>,
        todayEpochDay: Long,
        nowMillis: Long
    ): SwapSuggestion? {
        val subjectMap = subjects.associateBy { it.id }
        val excludedChapterIds = sameDayTasks.map { it.chapterId }.toSet() + targetTask.chapterId

        val candidate = chapters
            .filter { ch ->
                !excludedChapterIds.contains(ch.id) &&
                    ch.inExamScope &&
                    ch.status != ChapterStatus.MASTERED
            }
            .sortedWith(
                compareByDescending<ChapterEntity> { it.isImpChapter }
                    .thenBy { subjectMap[it.subjectId]?.examDateEpochDay ?: Long.MAX_VALUE }
                    .thenByDescending { it.weightageScore }
                    .thenBy {
                        if (it.status == ChapterStatus.NOT_STARTED) 0.5 else ForgettingCurveEngine.currentRetention(it, nowMillis)
                    }
            )
            .firstOrNull() ?: return null

        val subj = subjectMap[candidate.subjectId] ?: return null
        val examText = subj.examDateEpochDay?.let {
            val days = max(0L, it - todayEpochDay)
            "exam in ${days}d"
        } ?: "regular study"
        val impTag = if (candidate.isImpChapter) "80/20 IMP high-yield chapter, " else ""
        val reason = "Picked ${candidate.title} (${subj.name}): ${impTag}weightage ${candidate.weightageScore}%, $examText."
        return SwapSuggestion(
            replacementChapter = candidate,
            replacementSubject = subj,
            reason = reason
        )
    }
}
