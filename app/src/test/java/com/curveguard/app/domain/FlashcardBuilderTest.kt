package com.curveguard.app.domain

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ImpQuestionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlashcardBuilderTest {

    @Test
    fun buildCards_prioritizesImpByFrequencyAndParsesNotes() {
        val chapter = ChapterEntity(
            id = 1L,
            subjectId = 1L,
            unitName = "Unit 2",
            title = "Thermodynamics",
            impSummary = "Focus on Carnot efficiency & entropy.",
            quickNotes = """
                - Carnot efficiency: 1 - T2/T1
                * First law = dQ = dU + dW
                - Short
                Remember sign convention for work done by the system
            """.trimIndent()
        )
        val imp = listOf(
            ImpQuestionEntity(id = 1L, chapterId = 1L, subjectId = 1L, questionText = "Explain entropy", frequencyCount = 2, totalPapersAnalyzed = 5, estimatedMarks = 4),
            ImpQuestionEntity(id = 2L, chapterId = 1L, subjectId = 1L, questionText = "Derive Carnot cycle efficiency", frequencyCount = 5, totalPapersAnalyzed = 5, estimatedMarks = 7)
        )

        val cards = FlashcardBuilder.buildCards(chapter, imp, maxCards = 6)
        assertEquals("Derive Carnot cycle efficiency", cards[0].prompt)
        assertTrue(cards[0].badge.contains("5/5 papers"))
        assertTrue(cards[0].badge.contains("7M"))
        assertEquals("Explain entropy", cards[1].prompt)
        assertTrue(cards.any { it.prompt == "Recall: Carnot efficiency" && it.answer == "1 - T2/T1" })
        assertTrue(cards.any { it.prompt == "Recall: First law" && it.answer == "dQ = dU + dW" })
        assertTrue(cards.any { it.answer.contains("sign convention") })
        assertTrue(cards.size <= 6)
    }

    @Test
    fun buildCards_returnsFallbackWhenNotesAndPyqsEmpty() {
        val chapter = ChapterEntity(
            id = 2L,
            subjectId = 1L,
            unitName = "Unit 1",
            title = "Electrostatics"
        )
        val cards = FlashcardBuilder.buildCards(chapter, emptyList())
        assertEquals(1, cards.size)
        assertEquals("2-Min Active Recall", cards[0].badge)
        assertTrue(cards[0].prompt.contains("Electrostatics"))
    }

    @Test
    fun buildCards_respectsMaxCardsCap() {
        val chapter = ChapterEntity(
            id = 3L,
            subjectId = 1L,
            unitName = "Unit 3",
            title = "Circuits",
            quickNotes = (1..12).joinToString("\n") { "Formula $it: value_$it" }
        )
        val cards = FlashcardBuilder.buildCards(chapter, emptyList(), maxCards = 5)
        assertEquals(5, cards.size)
    }
}
