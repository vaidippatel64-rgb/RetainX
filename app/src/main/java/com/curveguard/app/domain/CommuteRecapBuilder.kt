package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.ImpQuestionEntity
import com.curveguard.app.data.local.SubjectEntity
import kotlin.math.roundToInt

data class RecapSegment(
    val chapterId: Long,
    val title: String,
    val subjectName: String,
    val retentionPct: Int,
    val spokenText: String
)

/**
 * Pure Kotlin builder that turns active Vault chapters, formula quick notes, and recurring
 * 80/20 IMP questions into concise 3-5 minute spoken commute audio segments.
 */
object CommuteRecapBuilder {

    fun buildBriefingSegments(
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>,
        impQuestions: List<ImpQuestionEntity>,
        nowMillis: Long,
        maxChapters: Int = 8
    ): List<RecapSegment> {
        val subjectMap = subjects.associateBy { it.id }
        val activeVault = chapters
            .filter { it.status != ChapterStatus.NOT_STARTED }
            .sortedWith(
                compareByDescending<ChapterEntity> { ForgettingCurveEngine.isOverdue(it, nowMillis) }
                    .thenByDescending { it.isImpChapter }
                    .thenBy { ForgettingCurveEngine.currentRetention(it, nowMillis) }
            )
            .take(maxChapters)

        if (activeVault.isEmpty()) return emptyList()

        val questionsByChapter = impQuestions.groupBy { it.chapterId }

        return activeVault.mapIndexed { idx, ch ->
            val subjName = subjectMap[ch.subjectId]?.name ?: "Engineering"
            val pct = (ForgettingCurveEngine.currentRetention(ch, nowMillis) * 100.0).roundToInt()
            val overdue = ForgettingCurveEngine.isOverdue(ch, nowMillis)
            val sb = StringBuilder()
            sb.append("Chapter ${idx + 1} of ${activeVault.size}. ")
            sb.append("$subjName, ${ch.unitName}: ${ch.title}. ")
            if (overdue) {
                sb.append("Urgent revision due now at $pct percent memory retention. ")
            } else {
                sb.append("Current memory retention is $pct percent. ")
            }
            val notes = ch.quickNotes.trim().replace(Regex("""\s+"""), " ")
            if (notes.isNotEmpty()) {
                val clipped = if (notes.length > 260) notes.take(260) + "." else "$notes."
                sb.append("Key notes and formulas: $clipped ")
            }
            val topQs = (questionsByChapter[ch.id] ?: emptyList()).take(2)
            if (topQs.isNotEmpty()) {
                sb.append("Important exam questions: ")
                topQs.forEachIndexed { qIdx, q ->
                    sb.append("Question ${qIdx + 1}: ${q.questionText.trim()}. ")
                }
            }
            RecapSegment(
                chapterId = ch.id,
                title = "${ch.unitName}: ${ch.title}",
                subjectName = subjName,
                retentionPct = pct,
                spokenText = sb.toString().trim()
            )
        }
    }
}
