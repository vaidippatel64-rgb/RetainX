package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ImpQuestionEntity

data class RecallFlashcard(
    val id: String,
    val badge: String,
    val prompt: String,
    val answer: String,
    val isImp: Boolean = false
)

/**
 * Generates concise 2-minute active recall flashcards from a chapter's 80/20 PYQ IMP
 * questions, quick formula notes, and IMP summary.
 */
object FlashcardBuilder {

    private val leadingBulletRegex = Regex("""^\s*(?:[-*•]+|\d+[.)])\s+""")

    fun buildCards(
        chapter: ChapterEntity,
        impQuestions: List<ImpQuestionEntity>,
        maxCards: Int = 8
    ): List<RecallFlashcard> {
        val result = mutableListOf<RecallFlashcard>()
        val seenPrompts = mutableSetOf<String>()

        fun addCard(card: RecallFlashcard) {
            val norm = card.prompt.lowercase().replace(Regex("\\s+"), " ").trim()
            if (norm.isNotEmpty() && seenPrompts.add(norm)) {
                result.add(card)
            }
        }

        // 1. Prioritize 80/20 PYQ IMP questions by frequency, then marks
        val sortedImp = impQuestions.sortedWith(
            compareByDescending<ImpQuestionEntity> { it.frequencyCount }
                .thenByDescending { it.estimatedMarks }
        )
        sortedImp.forEachIndexed { idx, q ->
            val qText = q.questionText.trim()
            if (qText.isNotEmpty()) {
                val marksSuffix = if (q.estimatedMarks > 0) " · ${q.estimatedMarks}M" else ""
                val badge = "PYQ IMP · ${q.frequencyCount}/${q.totalPapersAnalyzed} papers$marksSuffix"
                val answerBuilder = buildString {
                    append("Check key definition, formula/derivation steps, units & diagram.")
                    if (chapter.impSummary.isNotBlank()) {
                        append("\n\nIMP Hint: ")
                        append(chapter.impSummary.trim())
                    }
                    if (q.yearsAsked.isNotBlank()) {
                        append("\nYears: ${q.yearsAsked.trim()}")
                    }
                }
                addCard(
                    RecallFlashcard(
                        id = "imp_${q.id}_$idx",
                        badge = badge,
                        prompt = qText,
                        answer = answerBuilder,
                        isImp = true
                    )
                )
            }
        }

        // 2. Parse formula/definition pairs from quickNotes
        val noteLines = chapter.quickNotes
            .lineSequence()
            .map { it.replace(leadingBulletRegex, "").trim() }
            .filter { it.isNotBlank() }
            .toList()

        noteLines.forEachIndexed { idx, line ->
            val splitPair = splitKeyValue(line)
            if (splitPair != null) {
                val (left, right) = splitPair
                addCard(
                    RecallFlashcard(
                        id = "note_${chapter.id}_$idx",
                        badge = "Formula / Note",
                        prompt = "Recall: $left",
                        answer = right,
                        isImp = false
                    )
                )
            } else if (line.length >= 12) {
                addCard(
                    RecallFlashcard(
                        id = "note_${chapter.id}_$idx",
                        badge = "Quick Note",
                        prompt = "Recall key point (${chapter.unitName}) #${idx + 1}",
                        answer = line,
                        isImp = false
                    )
                )
            }
        }

        // 3. Add IMP focus summary card if deck is still short
        if (result.size < 2 && chapter.impSummary.isNotBlank()) {
            addCard(
                RecallFlashcard(
                    id = "summary_${chapter.id}",
                    badge = "IMP Focus",
                    prompt = "What are the highest-yield topics in ${chapter.title}?",
                    answer = chapter.impSummary.trim(),
                    isImp = chapter.isImpChapter
                )
            )
        }

        // 4. Fallback default active-recall card when chapter has no notes or PYQs yet
        if (result.isEmpty()) {
            addCard(
                RecallFlashcard(
                    id = "default_${chapter.id}",
                    badge = "2-Min Active Recall",
                    prompt = "Summarize core formulas, laws & diagrams for \"${chapter.title}\" (${chapter.unitName}).",
                    answer = "Explain the main concept aloud in 60 seconds, list 2–3 key formulas with units, and add quick notes after this session to generate custom cards.",
                    isImp = chapter.isImpChapter
                )
            )
        }

        return result.take(maxCards.coerceAtLeast(1))
    }

    private fun splitKeyValue(line: String): Pair<String, String>? {
        val separators = listOf("->", "—", ":", "=")
        for (sep in separators) {
            val idx = line.indexOf(sep)
            if (idx > 0 && idx < line.length - sep.length) {
                val left = line.substring(0, idx).trim()
                val right = line.substring(idx + sep.length).trim()
                if (left.length >= 2 && right.length >= 2) {
                    return left to right
                }
            }
        }
        return null
    }
}
