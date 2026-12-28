package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.SubjectEntity
import kotlin.math.roundToInt

enum class ReadinessTier {
    CRITICAL,
    AT_RISK,
    ON_TRACK,
    EXAM_READY
}

data class SubjectReadiness(
    val subjectId: Long,
    val scorePercent: Int,
    val coveragePercent: Int,
    val memoryPercent: Int,
    val impReadinessPercent: Int,
    val studiedCount: Int,
    val totalInScopeCount: Int,
    val overdueCount: Int,
    val tier: ReadinessTier
)

data class OverallReadiness(
    val scorePercent: Int,
    val lowestSubjectId: Long?,
    val lowestSubjectName: String?,
    val lowestSubjectScore: Int,
    val totalOverdueCount: Int,
    val tier: ReadinessTier
)

/**
 * Computes a weighted 0–100% Exam Readiness Score combining syllabus coverage (45%)
 * and live forgetting-curve memory retention (55%), giving 80/20 IMP chapters higher weight.
 */
object ExamReadinessCalculator {

    private const val COVERAGE_WEIGHT = 0.45
    private const val MEMORY_WEIGHT = 0.55
    private const val IMP_MULTIPLIER = 1.35

    fun tierFor(scorePercent: Int): ReadinessTier = when {
        scorePercent >= 80 -> ReadinessTier.EXAM_READY
        scorePercent >= 60 -> ReadinessTier.ON_TRACK
        scorePercent >= 35 -> ReadinessTier.AT_RISK
        else -> ReadinessTier.CRITICAL
    }

    fun computeSubjectReadiness(
        subjectId: Long,
        chapters: List<ChapterEntity>,
        nowMillis: Long
    ): SubjectReadiness {
        val subjChapters = chapters.filter { it.subjectId == subjectId }
        val inScope = subjChapters.filter { it.inExamScope }.ifEmpty { subjChapters }

        if (inScope.isEmpty()) {
            return SubjectReadiness(
                subjectId = subjectId,
                scorePercent = 0,
                coveragePercent = 0,
                memoryPercent = 0,
                impReadinessPercent = 0,
                studiedCount = 0,
                totalInScopeCount = 0,
                overdueCount = 0,
                tier = ReadinessTier.CRITICAL
            )
        }

        val (coverageRatio, memoryRatio) = computeWeightedRatios(inScope, nowMillis)
        val coveragePct = (coverageRatio * 100.0).roundToInt().coerceIn(0, 100)
        val memoryPct = (memoryRatio * 100.0).roundToInt().coerceIn(0, 100)
        val scorePct = ((COVERAGE_WEIGHT * coverageRatio + MEMORY_WEIGHT * memoryRatio) * 100.0)
            .roundToInt()
            .coerceIn(0, 100)

        val impChapters = inScope.filter { it.isImpChapter }
        val impScorePct = if (impChapters.isEmpty()) {
            scorePct
        } else {
            val (impCov, impMem) = computeWeightedRatios(impChapters, nowMillis)
            ((COVERAGE_WEIGHT * impCov + MEMORY_WEIGHT * impMem) * 100.0)
                .roundToInt()
                .coerceIn(0, 100)
        }

        val studiedCount = inScope.count { it.status != ChapterStatus.NOT_STARTED }
        val overdueCount = inScope.count { ForgettingCurveEngine.isOverdue(it, nowMillis) }

        return SubjectReadiness(
            subjectId = subjectId,
            scorePercent = scorePct,
            coveragePercent = coveragePct,
            memoryPercent = memoryPct,
            impReadinessPercent = impScorePct,
            studiedCount = studiedCount,
            totalInScopeCount = inScope.size,
            overdueCount = overdueCount,
            tier = tierFor(scorePct)
        )
    }

    fun computeOverallReadiness(
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>,
        nowMillis: Long
    ): OverallReadiness {
        if (subjects.isEmpty()) {
            return OverallReadiness(
                scorePercent = 0,
                lowestSubjectId = null,
                lowestSubjectName = null,
                lowestSubjectScore = 0,
                totalOverdueCount = 0,
                tier = ReadinessTier.CRITICAL
            )
        }

        val subjectScores = subjects.map { subj ->
            subj to computeSubjectReadiness(subj.id, chapters, nowMillis)
        }
        val avgScore = subjectScores.map { it.second.scorePercent }.average()
            .roundToInt()
            .coerceIn(0, 100)
        val lowest = subjectScores.minByOrNull { it.second.scorePercent }
        val totalOverdue = subjectScores.sumOf { it.second.overdueCount }

        return OverallReadiness(
            scorePercent = avgScore,
            lowestSubjectId = lowest?.first?.id,
            lowestSubjectName = lowest?.first?.name,
            lowestSubjectScore = lowest?.second?.scorePercent ?: 0,
            totalOverdueCount = totalOverdue,
            tier = tierFor(avgScore)
        )
    }

    private fun computeWeightedRatios(
        list: List<ChapterEntity>,
        nowMillis: Long
    ): Pair<Double, Double> {
        var totalWeight = 0.0
        var weightedCoverage = 0.0
        var weightedMemory = 0.0

        for (ch in list) {
            val w = ch.weightageScore.coerceAtLeast(10).toDouble() *
                (if (ch.isImpChapter) IMP_MULTIPLIER else 1.0)
            val covered = if (ch.status != ChapterStatus.NOT_STARTED) 1.0 else 0.0
            val retention = when {
                ch.status == ChapterStatus.NOT_STARTED -> 0.0
                ch.lastReviewedMillis == null -> 1.0
                else -> ForgettingCurveEngine.currentRetention(ch, nowMillis)
            }
            totalWeight += w
            weightedCoverage += w * covered
            weightedMemory += w * retention
        }

        if (totalWeight <= 0.0) return 0.0 to 0.0
        return (weightedCoverage / totalWeight).coerceIn(0.0, 1.0) to
            (weightedMemory / totalWeight).coerceIn(0.0, 1.0)
    }
}
