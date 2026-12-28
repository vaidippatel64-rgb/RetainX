package com.curveguard.app.ai

import com.curveguard.app.data.local.ChapterEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineParsersTest {

    @Test
    fun `offline syllabus parser extracts units, hours, marks, and sorts descending by weightage`() {
        val sampleSyllabus = """
            UNIT 1: Process Management - 6 hrs
            - CPU Scheduling Algorithms (10 Marks)
            - Interprocess Communication [4 hrs]

            UNIT 2: Memory Management - 10 hrs
            - Virtual Memory and Page Replacement (20 Marks)
            - Segmentation Basics (4 Marks)
        """.trimIndent()

        val result = SyllabusPdfParser.parseOfflineText(sampleSyllabus, "Operating Systems")
        assertEquals(1, result.size)
        val chapters = result.first().chapters
        assertTrue(chapters.size >= 4)
        assertTrue(
            "Highest weightage topic must be sorted first",
            chapters.first().weightageScore >= chapters.last().weightageScore
        )
        assertTrue(chapters.any { it.title.contains("Virtual Memory", ignoreCase = true) })
    }

    @Test
    fun `offline 80-20 pyq analyzer tags highest frequency chapter as IMP and counts repeats`() {
        val chapters = listOf(
            ChapterEntity(id = 1L, subjectId = 1L, title = "Virtual Memory and Paging"),
            ChapterEntity(id = 2L, subjectId = 1L, title = "Deadlock Avoidance Banker Algorithm"),
            ChapterEntity(id = 3L, subjectId = 1L, title = "Disk Scheduling Algorithms"),
            ChapterEntity(id = 4L, subjectId = 1L, title = "File Allocation Methods")
        )

        val paper2023 = """
            Q.1 Explain Virtual Memory and Paging page replacement with LRU numerical [10 Marks]
            Q.2 Write short notes on Thrashing in Virtual Memory [8 Marks]
        """.trimIndent()

        val paper2024 = """
            Q.1 Explain Virtual Memory and Paging page replacement with LRU numerical [10 Marks]
            Q.2 Explain Deadlock Avoidance Banker Algorithm with safe sequence [8 Marks]
        """.trimIndent()

        val res = Pyq8020Analyzer.analyzeOfflineTexts(
            paperTexts = listOf("OS_2023.pdf" to paper2023, "OS_2024.pdf" to paper2024),
            chapters = chapters
        )

        assertTrue("Top IMP chapter should be detected", res.impChapters.isNotEmpty())
        assertEquals(1L, res.impChapters.first().chapterId)
        assertTrue("Repeated question across 2 papers should have frequencyCount=2", res.impQuestions.any { it.frequencyCount == 2 })
    }
}
