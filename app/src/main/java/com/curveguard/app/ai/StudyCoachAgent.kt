package com.curveguard.app.ai

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.domain.ExamMasterPlanner
import com.curveguard.app.domain.ForgettingCurveEngine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.roundToInt

enum class CoachActionType {
    LOG_CHAPTER_DONE,
    RECORD_REVISION,
    UNDO_CHAPTER_DONE,
    REPLACE_TODAY_CHAPTER,
    SWAP_CHAPTER,
    EDIT_CHAPTER,
    PAUSE_SUBJECT_DAYS,
    RESUME_SUBJECT,
    UNDO_LAST,
    REDO_LAST,
    MUTE_HOURS,
    SET_HOUR_QUIET,
    REBALANCE_ROADMAP,
    START_REVISION,
    QUICK_QUIZ,
    ADVICE_ONLY
}

@Serializable
data class GeminiCoachJson(
    val reply: String = "",
    val actionType: String = "ADVICE_ONLY",
    val targetChapterId: Long? = null,
    val replacementChapterId: Long? = null,
    val muteMinutes: Int? = null,
    val toggleHour: Int? = null,
    val setQuiet: Boolean? = null,
    val recallRating: Int? = null,
    val newTitle: String? = null,
    val newWeightage: Int? = null,
    val newDifficulty: Int? = null,
    val markImp: Boolean? = null,
    val keepOldInRoadmap: Boolean? = true,
    val targetSubjectIds: List<Long> = emptyList(),
    val pauseDays: Int? = null
)

@Serializable
data class GeminiSwapJson(
    val replacementChapterId: Long? = null,
    val reason: String = ""
)

data class CoachResponse(
    val reply: String,
    val actionType: CoachActionType,
    val targetChapterId: Long? = null,
    val replacementChapterId: Long? = null,
    val muteMinutes: Int? = null,
    val toggleHour: Int? = null,
    val setQuiet: Boolean? = null,
    val recallRating: Int? = null,
    val newTitle: String? = null,
    val newWeightage: Int? = null,
    val newDifficulty: Int? = null,
    val markImp: Boolean? = null,
    val keepOldInRoadmap: Boolean = true,
    val targetSubjectIds: List<Long> = emptyList(),
    val pauseDays: Int? = null,
    val modelUsed: String = "Local Monitor"
)

data class StudySnapshot(
    val todayEpochDay: Long,
    val nowMillis: Long,
    val freeHoursRemainingToday: Int,
    val isQuietNow: Boolean,
    val subjects: List<SubjectEntity>,
    val chapters: List<ChapterEntity>,
    val todayTasks: List<PlannedTaskEntity>,
    val impQuestions: List<ImpQuestionEntity>
)

/**
 * Built-in Mini AI Study Coach powering both the zero-cost proactive monitor
 * and interactive Gemini 4 Hydrogen / 3.8 Flash actions (including shorthand fuzzy chapter
 * logging, undo/reset, schedule replacement with auto-rearrangement, and live edits).
 */
class StudyCoachAgent(
    private val geminiApiClient: GeminiApiClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun buildLocalProactiveNudge(snapshot: StudySnapshot): String {
        val overdue = snapshot.chapters.filter { ForgettingCurveEngine.isOverdue(it, snapshot.nowMillis) }
        val impToday = snapshot.todayTasks.filter { !it.isCompleted && it.isImpTask }
        val urgentChapter = overdue.maxByOrNull {
            (if (it.isImpChapter) 100 else 0) + (100 - (ForgettingCurveEngine.currentRetention(it, snapshot.nowMillis) * 100).roundToInt())
        }

        if (urgentChapter != null) {
            val pct = (ForgettingCurveEngine.currentRetention(urgentChapter, snapshot.nowMillis) * 100).roundToInt()
            val impPrefix = if (urgentChapter.isImpChapter) "🔥 80/20 IMP Alert: " else "⚠ Memory Alert: "
            return "$impPrefix${urgentChapter.title} dropped to $pct%. ${overdue.size} due · ${snapshot.freeHoursRemainingToday}h free today."
        }

        if (impToday.isNotEmpty()) {
            val ch = snapshot.chapters.firstOrNull { it.id == impToday.first().chapterId }
            return "★ IMP Day: ${impToday.size} high-yield 80/20 task(s) lined up — start with ${ch?.title ?: "top IMP chapter"}."
        }

        val nearestExam = snapshot.subjects.mapNotNull { s ->
            s.examDateEpochDay?.let { s to max(0L, it - snapshot.todayEpochDay) }
        }.minByOrNull { it.second }

        if (nearestExam != null) {
            val pendingToday = snapshot.todayTasks.count { !it.isCompleted }
            return "${nearestExam.first.name} exam in ${nearestExam.second}d · $pendingToday task(s) left today · ${snapshot.freeHoursRemainingToday}h free."
        }

        val studiedCount = snapshot.chapters.count { it.status != ChapterStatus.NOT_STARTED }
        return if (studiedCount == 0) {
            "Ready to start! Say e.g. 'Physics ch 1 done' or tap Log Studied to start your curve."
        } else {
            "All $studiedCount active chapters are above their forgetting threshold. Keep going!"
        }
    }

    suspend fun suggestAiChapterSwap(
        targetTask: PlannedTaskEntity,
        userReason: String,
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>,
        sameDayTasks: List<PlannedTaskEntity>,
        todayEpochDay: Long,
        nowMillis: Long,
        apiKey: String,
        preferredModel: String
    ): Pair<ChapterEntity, String>? {
        val excluded = sameDayTasks.map { it.chapterId }.toSet() + targetTask.chapterId
        val candidates = chapters.filter {
            !excluded.contains(it.id) && it.inExamScope && it.status != ChapterStatus.MASTERED
        }
        if (candidates.isEmpty()) return null

        val targetChapter = chapters.firstOrNull { it.id == targetTask.chapterId }
        val subjectMap = subjects.associateBy { it.id }

        if (apiKey.isNotBlank()) {
            val candidateSummary = candidates.take(30).joinToString("\n") { ch ->
                val subj = subjectMap[ch.subjectId]
                val daysToExam = subj?.examDateEpochDay?.let { "${max(0L, it - todayEpochDay)}d" } ?: "none"
                val ret = if (ch.status == ChapterStatus.NOT_STARTED) "unstarted" else "${(ForgettingCurveEngine.currentRetention(ch, nowMillis) * 100).roundToInt()}% mem"
                "- id=${ch.id} | subj=${subj?.name} (exam=$daysToExam) | title=\"${ch.title}\" | weight=${ch.weightageScore} | imp=${ch.isImpChapter} | $ret"
            }

            val prompt = """
                The engineering student wants to SWAP OUT today's scheduled chapter:
                "${targetChapter?.title ?: "Chapter"}" (Reason from student: "$userReason").

                Pick the SINGLE BEST replacement chapter from these candidates prioritizing:
                1. 80/20 IMP chapters (imp=true) and high weightage
                2. Nearest exam date
                3. Low retention or unstarted exam syllabus chapters
                Candidates:
                $candidateSummary

                Return STRICT JSON:
                {"replacementChapterId": 123, "reason": "One concise sentence explaining why this swap maximizes exam score today."}
            """.trimIndent()

            val aiRes = geminiApiClient.generateJson(apiKey, preferredModel, prompt)
            aiRes.onSuccess { res ->
                runCatching {
                    val parsed = json.decodeFromString<GeminiSwapJson>(res.text)
                    val matched = candidates.firstOrNull { it.id == parsed.replacementChapterId }
                    if (matched != null) {
                        return matched to "${parsed.reason} (via ${res.modelUsed})"
                    }
                }
            }
        }

        val fallback = ExamMasterPlanner.findBestSwapCandidate(
            targetTask = targetTask,
            subjects = subjects,
            chapters = chapters,
            sameDayTasks = sameDayTasks,
            todayEpochDay = todayEpochDay,
            nowMillis = nowMillis
        ) ?: return null
        return fallback.replacementChapter to fallback.reason
    }

    /**
     * Interactive Mini AI Hovering Agent supporting shorthand chapter matching,
     * undo/reset, schedule replacement with full auto-rearrange, and reply-again regeneration.
     */
    suspend fun askCoach(
        userMessage: String,
        snapshot: StudySnapshot,
        apiKey: String,
        preferredModel: String,
        recentHistory: List<Pair<Boolean, String>> = emptyList(),
        forceAlternative: Boolean = false
    ): CoachResponse {
        val subjectMap = snapshot.subjects.associateBy { it.id }

        if (apiKey.isNotBlank()) {
            val todayLines = snapshot.todayTasks.joinToString("\n") { t ->
                val ch = snapshot.chapters.firstOrNull { it.id == t.chapterId }
                val subj = subjectMap[t.subjectId]
                "- taskId=${t.id}, chapterId=${t.chapterId}, title=\"${ch?.title}\", subj=\"${subj?.name}\", type=${t.taskType}, imp=${t.isImpTask}, done=${t.isCompleted}"
            }

            // Include full numbered chapter catalog per subject with auto acronyms so Gemini resolves "physics ch 1" or "bme ch 1" accurately
            val groupedCatalog = snapshot.subjects.joinToString("\n") { subj ->
                val acro = ChapterFuzzyMatcher.subjectAcronym(subj.name)
                val acroLabel = if (acro.isNotEmpty()) " [$acro]" else ""
                val codeLabel = if (subj.code.isNotBlank()) " (${subj.code})" else ""
                val examDays = subj.examDateEpochDay?.let { " | exam=${max(0L, it - snapshot.todayEpochDay)}d" } ?: ""
                val subjChaps = snapshot.chapters
                    .filter { it.subjectId == subj.id }
                    .sortedWith(compareBy<ChapterEntity> { it.unitOrder }.thenBy { it.id })
                val chLines = subjChaps.mapIndexed { idx, ch ->
                    val ret = if (ch.status == ChapterStatus.NOT_STARTED) "unstarted" else "${(ForgettingCurveEngine.currentRetention(ch, snapshot.nowMillis) * 100).roundToInt()}%"
                    "  Ch#${idx + 1} chapterId=${ch.id}: \"${ch.title}\" (${ch.unitName}, status=${ch.status}, weight=${ch.weightageScore}, imp=${ch.isImpChapter}, mem=$ret)"
                }.joinToString("\n")
                "Subject subjectId=${subj.id} \"${subj.name}\"$acroLabel$codeLabel$examDays:\n$chLines"
            }

            val impQPreview = snapshot.impQuestions.take(6).joinToString("\n") {
                "- [chId=${it.chapterId}] ${it.questionText} (${it.frequencyCount}/${it.totalPapersAnalyzed} papers)"
            }

            val historyText = recentHistory.takeLast(6).joinToString("\n") { (isUser, txt) ->
                (if (isUser) "Student: " else "AI: ") + txt
            }

            val regenNote = if (forceAlternative) {
                "\nIMPORTANT: The student tapped 'Reply Again' wanting a clearer, smarter, or better alternative response/action than before."
            } else ""

            val prompt = """
                You are CurveGuard AI, an engineering study assistant that can DIRECTLY MUTATE the student's app database and schedule.
                Note: The student uses shorthand like "physics chapter one done", "bme ch 1 undo", "replace bme ch 1 with phy ch 2", or "studying OS ch 2 instead".
                Match any shorthand subject/number/title directly to the exact `chapterId` in the catalog below!

                Current state:
                - Quiet Hour Now: ${snapshot.isQuietNow} | Free hours left today: ${snapshot.freeHoursRemainingToday}
                - Today's tasks:
                $todayLines

                Full Subject & Chapter Catalog:
                $groupedCatalog

                Top PYQ IMP Questions:
                $impQPreview

                Recent chat:
                $historyText
                $regenNote

                Student message: "$userMessage"

                Choose the best actionType:
                - "LOG_CHAPTER_DONE": student studied/completed a chapter today (e.g. "physics ch 1 done") -> set targetChapterId. Starts forgetting curve today & updates roadmap.
                - "RECORD_REVISION": student revised a chapter -> set targetChapterId & recallRating (1=Forgot, 2=Hard, 3=Good, 4=Easy).
                - "UNDO_CHAPTER_DONE": student accidentally ticked/logged a chapter or wants to reset it to NOT_STARTED (e.g. "undo bme ch 1") -> set targetChapterId.
                - "REPLACE_TODAY_CHAPTER": student is studying another chapter instead of today's task (or wants to replace task A with B and auto-rearrange remaining schedule) -> set replacementChapterId (new chapter), optional targetChapterId (old chapter, or null for today's active task), and keepOldInRoadmap (true if bumped chapter should move to future days, false if already done).
                - "SWAP_CHAPTER": replace & mark original easy/complete -> set targetChapterId and replacementChapterId.
                - "EDIT_CHAPTER": update chapter properties (newTitle, newWeightage, newDifficulty, markImp) on targetChapterId.
                - "PAUSE_SUBJECT_DAYS": student wants to temporarily remove/pause one or more subjects for N days or focus ONLY on certain subjects for N days -> set targetSubjectIds (list of subjectId(s) to hide/pause) and pauseDays (e.g. 4 for "3-4 days"). Remaining subjects stay active and automatically rebalance.
                - "RESUME_SUBJECT": bring paused subject(s) back into the roadmap -> set targetSubjectIds (or empty [] for all).
                - "UNDO_LAST": student simply asks to undo the previous action.
                - "REDO_LAST": student asks to redo the undone action.
                - "MUTE_HOURS": unexpected class/outing -> set muteMinutes (e.g. 60 or 120).
                - "SET_HOUR_QUIET": toggle clock hour 0..23 -> set toggleHour & setQuiet.
                - "REBALANCE_ROADMAP": rebuild full 0->100 roadmap.
                - "START_REVISION": launch timer for targetChapterId.
                - "QUICK_QUIZ": ask a PYQ IMP recall question.
                - "ADVICE_ONLY": answer a question with no DB mutation.

                Return STRICT JSON matching:
                {
                  "reply": "Clear, helpful confirmation citing the FULL matched chapter or subject name (max 3 sentences).",
                  "actionType": "ADVICE_ONLY",
                  "targetChapterId": null,
                  "replacementChapterId": null,
                  "muteMinutes": null,
                  "toggleHour": null,
                  "setQuiet": null,
                  "recallRating": null,
                  "newTitle": null,
                  "newWeightage": null,
                  "newDifficulty": null,
                  "markImp": null,
                  "keepOldInRoadmap": true,
                  "targetSubjectIds": [],
                  "pauseDays": null
                }
            """.trimIndent()

            val aiRes = withTimeoutOrNull(26_000L) {
                geminiApiClient.generateJson(
                    apiKey = apiKey,
                    preferredModel = preferredModel,
                    prompt = prompt,
                    temperature = if (forceAlternative) 0.45 else 0.2
                )
            }
            var fallbackReason = ""
            if (aiRes == null) {
                fallbackReason = "Local AI (Gemini timeout)"
            } else {
                aiRes.onSuccess { res ->
                    runCatching {
                        val parsed = json.decodeFromString<GeminiCoachJson>(res.text)
                        val type = runCatching { CoachActionType.valueOf(parsed.actionType) }
                            .getOrDefault(CoachActionType.ADVICE_ONLY)
                        return CoachResponse(
                            reply = parsed.reply.ifBlank { "Done — updated your CurveGuard schedule." },
                            actionType = type,
                            targetChapterId = parsed.targetChapterId,
                            replacementChapterId = parsed.replacementChapterId,
                            muteMinutes = parsed.muteMinutes,
                            toggleHour = parsed.toggleHour,
                            setQuiet = parsed.setQuiet,
                            recallRating = parsed.recallRating,
                            newTitle = parsed.newTitle,
                            newWeightage = parsed.newWeightage,
                            newDifficulty = parsed.newDifficulty,
                            markImp = parsed.markImp,
                            keepOldInRoadmap = parsed.keepOldInRoadmap ?: true,
                            targetSubjectIds = parsed.targetSubjectIds,
                            pauseDays = parsed.pauseDays,
                            modelUsed = res.modelUsed
                        )
                    }.onFailure {
                        fallbackReason = "Local AI (parsed fallback)"
                    }
                }.onFailure { err ->
                    fallbackReason = "Local AI (${err.message?.take(40) ?: "offline fallback"})"
                }
            }
            val localResp = handleOfflineIntent(userMessage, snapshot)
            return if (fallbackReason.isNotBlank()) localResp.copy(modelUsed = fallbackReason) else localResp
        }

        return handleOfflineIntent(userMessage, snapshot)
    }

    private fun extractPauseDays(lower: String): Int {
        Regex("""(\d{1,2})\s*(?:-|to)\s*(\d{1,2})\s*day""").find(lower)?.let { m ->
            val high = m.groupValues[2].toIntOrNull()
            if (high != null && high in 1..30) return high
        }
        Regex("""(\d{1,2})\s*day""").find(lower)?.let { m ->
            val d = m.groupValues[1].toIntOrNull()
            if (d != null && d in 1..30) return d
        }
        if (lower.contains("week")) return 7
        if (lower.contains("tomorrow")) return 2
        return 3
    }

    private fun handleOfflineIntent(msg: String, snapshot: StudySnapshot): CoachResponse {
        val lower = msg.lowercase().trim()
        val subjMap = snapshot.subjects.associateBy { it.id }

        // 0. Pause / Remove / Focus-Only Subject schedule for N days, or Resume Subject
        val wantsResumeSubj = lower.contains("resume") || lower.contains("unpause") ||
            lower.contains("bring back") || lower.contains("add back")
        if (wantsResumeSubj && snapshot.subjects.isNotEmpty()) {
            val matchedSubjs = ChapterFuzzyMatcher.findMatchingSubjects(msg, snapshot.subjects)
            val ids = if (lower.contains("all") || matchedSubjs.isEmpty()) emptyList() else matchedSubjs.map { it.id }
            val label = if (ids.isEmpty()) "all paused subjects" else matchedSubjs.joinToString(", ") { it.name }
            return CoachResponse(
                reply = "Resumed $label in your 0→100 roadmap and rebalanced your daily schedule.",
                actionType = CoachActionType.RESUME_SUBJECT,
                targetSubjectIds = ids
            )
        }

        val wantsPause = lower.contains("remove") || lower.contains("pause") || lower.contains("skip") ||
            lower.contains("drop") || lower.contains("hide") || lower.contains("postpone") ||
            lower.contains("only focus") || lower.contains("focus only")
        if (wantsPause && snapshot.subjects.isNotEmpty()) {
            val days = extractPauseDays(lower)
            val removalSegment = Regex("""^(.+?)\b(?:because|since|as|so|for now|till|until)\b""")
                .find(lower)?.groupValues?.get(1) ?: lower
            val explicitlyPaused = if (
                removalSegment.contains("remove") || removalSegment.contains("pause") ||
                removalSegment.contains("skip") || removalSegment.contains("drop") ||
                removalSegment.contains("hide") || removalSegment.contains("postpone")
            ) {
                ChapterFuzzyMatcher.findMatchingSubjects(removalSegment, snapshot.subjects)
            } else {
                emptyList()
            }

            val focusClause = Regex("""\b(?:only\s+focus(?:\s+on)?|focus\s+only(?:\s+on)?|focus\s+on)\s+(.+)""")
                .find(lower)?.groupValues?.get(1)
            val focusSubjs = focusClause?.let { ChapterFuzzyMatcher.findMatchingSubjects(it, snapshot.subjects) }.orEmpty()

            val toPause = when {
                explicitlyPaused.isNotEmpty() -> explicitlyPaused
                focusSubjs.isNotEmpty() -> snapshot.subjects.filter { s -> focusSubjs.none { it.id == s.id } }
                else -> emptyList()
            }

            if (toPause.isNotEmpty()) {
                val pausedNames = toPause.joinToString(", ") { it.name }
                val activeNames = snapshot.subjects.filter { s -> toPause.none { it.id == s.id } }
                    .joinToString(", ") { it.name }
                return CoachResponse(
                    reply = "Paused $pausedNames for $days day(s) and rebalanced your schedule" +
                        if (activeNames.isNotBlank()) " to focus on $activeNames." else ".",
                    actionType = CoachActionType.PAUSE_SUBJECT_DAYS,
                    targetSubjectIds = toPause.map { it.id },
                    pauseDays = days
                )
            }
        }

        // 1. Global Undo / Redo (when no specific chapter is named)
        if (lower == "undo" || lower == "undo last" || lower == "undo change") {
            return CoachResponse(
                reply = "Undoing your last action.",
                actionType = CoachActionType.UNDO_LAST
            )
        }
        if (lower == "redo" || lower == "redo last") {
            return CoachResponse(
                reply = "Redoing the previously undone action.",
                actionType = CoachActionType.REDO_LAST
            )
        }

        // 2. Replace / "studying X instead" -> auto-rearrange schedule
        if (lower.contains("replace") || lower.contains("instead") || lower.contains("studying another")) {
            val (srcCh, replCh) = ChapterFuzzyMatcher.findTwoChaptersForReplace(msg, snapshot.subjects, snapshot.chapters)
            val resolvedRepl = replCh ?: ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
            if (resolvedRepl != null) {
                val replSubj = subjMap[resolvedRepl.subjectId]?.name ?: ""
                val srcTargetId = srcCh?.id ?: snapshot.todayTasks.firstOrNull { !it.isCompleted }?.chapterId
                return CoachResponse(
                    reply = "Replaced today's slot with ${resolvedRepl.title} ($replSubj) and automatically rearranged your upcoming schedule.",
                    actionType = CoachActionType.REPLACE_TODAY_CHAPTER,
                    targetChapterId = srcTargetId,
                    replacementChapterId = resolvedRepl.id,
                    keepOldInRoadmap = !lower.contains("complete") && !lower.contains("already done")
                )
            }
        }

        // 3. Undo / Reset specific chapter (e.g. "bme ch 1 undo" or "reset physics ch 1")
        if (lower.contains("undo") || lower.contains("reset") || lower.contains("unmark") || lower.contains("untick")) {
            val matched = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
            if (matched != null) {
                val subj = subjMap[matched.subjectId]?.name ?: ""
                return CoachResponse(
                    reply = "Reset ${matched.title} ($subj) back to Not Started and cleared its accidental log.",
                    actionType = CoachActionType.UNDO_CHAPTER_DONE,
                    targetChapterId = matched.id
                )
            }
            return CoachResponse(
                reply = "Undoing your most recent change.",
                actionType = CoachActionType.UNDO_LAST
            )
        }

        // 4. Mark IMP
        if (lower.contains("mark") && lower.contains("imp")) {
            val matched = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
            if (matched != null) {
                return CoachResponse(
                    reply = "Marked ${matched.title} as an 80/20 IMP chapter (92% retention threshold).",
                    actionType = CoachActionType.EDIT_CHAPTER,
                    targetChapterId = matched.id,
                    markImp = true
                )
            }
        }

        // 5. Revised chapter with rating
        if (lower.contains("revised") || lower.contains("revision")) {
            val matched = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
            if (matched != null) {
                val rating = when {
                    lower.contains("forgot") -> ForgettingCurveEngine.RATING_FORGOT
                    lower.contains("hard") -> ForgettingCurveEngine.RATING_HARD
                    lower.contains("easy") -> ForgettingCurveEngine.RATING_EASY
                    else -> ForgettingCurveEngine.RATING_GOOD
                }
                return CoachResponse(
                    reply = "Logged revision for ${matched.title} and updated its forgetting curve.",
                    actionType = CoachActionType.RECORD_REVISION,
                    targetChapterId = matched.id,
                    recallRating = rating
                )
            }
        }

        // 6. Fuzzy chapter done / studied today (e.g., "physics chapter one done")
        if (lower.contains("done") || lower.contains("complete") || lower.contains("studied") || lower.contains("finish")) {
            val matched = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
            if (matched != null) {
                val subj = subjMap[matched.subjectId]?.name ?: ""
                return CoachResponse(
                    reply = "Logged \"${matched.title}\" ($subj) as studied today! Started its forgetting curve (1st revision tomorrow).",
                    actionType = CoachActionType.LOG_CHAPTER_DONE,
                    targetChapterId = matched.id
                )
            }
        }

        // 7. Existing intents (mute, swap, rebalance, start, quiz)
        return when {
            lower.contains("mute") || lower.contains("out") || lower.contains("class") || lower.contains("busy") -> {
                val mins = if (lower.contains("2")) 120 else 60
                CoachResponse(
                    reply = "Muting alarms and floating nags for ${mins / 60} hour(s) and shifting due chapters to your next Free hour.",
                    actionType = CoachActionType.MUTE_HOURS,
                    muteMinutes = mins
                )
            }
            lower.contains("swap") || lower.contains("easy") -> {
                val target = snapshot.todayTasks.firstOrNull { !it.isCompleted }
                val suggestion = target?.let {
                    ExamMasterPlanner.findBestSwapCandidate(
                        targetTask = it,
                        subjects = snapshot.subjects,
                        chapters = snapshot.chapters,
                        sameDayTasks = snapshot.todayTasks,
                        todayEpochDay = snapshot.todayEpochDay,
                        nowMillis = snapshot.nowMillis
                    )
                }
                if (target != null && suggestion != null) {
                    CoachResponse(
                        reply = "Swapped with ${suggestion.replacementChapter.title} (${suggestion.replacementSubject.name}) and rearranged future days. ${suggestion.reason}",
                        actionType = CoachActionType.SWAP_CHAPTER,
                        targetChapterId = target.chapterId,
                        replacementChapterId = suggestion.replacementChapter.id,
                        keepOldInRoadmap = false
                    )
                } else {
                    CoachResponse(
                        reply = "No alternative unscheduled chapters available to swap right now.",
                        actionType = CoachActionType.ADVICE_ONLY
                    )
                }
            }
            lower.contains("rebalance") || lower.contains("roadmap") || lower.contains("plan") -> {
                CoachResponse(
                    reply = "Rebalancing your multi-subject 0→100 roadmap around your remaining free hours and exam dates.",
                    actionType = CoachActionType.REBALANCE_ROADMAP
                )
            }
            lower.contains("start") || lower.contains("next") -> {
                val matched = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
                val ch = matched ?: snapshot.chapters.firstOrNull {
                    it.id == snapshot.todayTasks.firstOrNull { t -> !t.isCompleted }?.chapterId
                } ?: snapshot.chapters.firstOrNull { it.status != ChapterStatus.NOT_STARTED }
                CoachResponse(
                    reply = if (ch != null) "Launching Revision Focus Timer for ${ch.title}." else "Add a chapter first to start revising.",
                    actionType = if (ch != null) CoachActionType.START_REVISION else CoachActionType.ADVICE_ONLY,
                    targetChapterId = ch?.id
                )
            }
            lower.contains("quiz") || lower.contains("imp") -> {
                val q = snapshot.impQuestions.firstOrNull()
                val text = if (q != null) {
                    "80/20 IMP Question (${q.frequencyCount}/${q.totalPapersAnalyzed} papers, ${q.estimatedMarks}M): ${q.questionText}"
                } else {
                    buildLocalProactiveNudge(snapshot)
                }
                CoachResponse(reply = text, actionType = CoachActionType.QUICK_QUIZ)
            }
            else -> {
                // One last fuzzy check if the user just typed a chapter shorthand like "phy ch 1"
                val fuzzy = ChapterFuzzyMatcher.findBestChapter(msg, snapshot.subjects, snapshot.chapters)
                if (fuzzy != null) {
                    val subj = subjMap[fuzzy.subjectId]?.name ?: ""
                    val retPct = if (fuzzy.status == ChapterStatus.NOT_STARTED) "Not started yet"
                    else "${(ForgettingCurveEngine.currentRetention(fuzzy, snapshot.nowMillis) * 100).roundToInt()}% retention"
                    CoachResponse(
                        reply = "Found ${fuzzy.title} ($subj) · Status: $retPct. Say '${fuzzy.title} done', 'undo', or 'replace today with ${fuzzy.title}'!",
                        actionType = CoachActionType.ADVICE_ONLY
                    )
                } else {
                    CoachResponse(
                        reply = buildLocalProactiveNudge(snapshot) + " Try: 'Physics ch 1 done', 'Undo BME ch 1', or 'Replace today with OS ch 2'.",
                        actionType = CoachActionType.ADVICE_ONLY
                    )
                }
            }
        }
    }
}
