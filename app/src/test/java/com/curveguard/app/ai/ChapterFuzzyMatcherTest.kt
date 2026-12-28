package com.curveguard.app.ai

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.SubjectEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class ChapterFuzzyMatcherTest {

    private val subjects = listOf(
        SubjectEntity(id = 1L, name = "Engineering Physics", code = "PH101"),
        SubjectEntity(id = 2L, name = "Basic Mechanical Engineering", code = "ME102"),
        SubjectEntity(id = 3L, name = "Operating Systems", code = "CS401")
    )

    private val chapters = listOf(
        ChapterEntity(id = 101L, subjectId = 1L, unitOrder = 1, title = "Wave Optics & Interference"),
        ChapterEntity(id = 102L, subjectId = 1L, unitOrder = 2, title = "Quantum Mechanics"),
        ChapterEntity(id = 201L, subjectId = 2L, unitOrder = 1, title = "Laws of Thermodynamics"),
        ChapterEntity(id = 202L, subjectId = 2L, unitOrder = 2, title = "IC Engines & Boilers"),
        ChapterEntity(id = 301L, subjectId = 3L, unitOrder = 1, title = "Virtual Memory & Page Replacement")
    )

    @Test
    fun `matches shorthand physics chapter one done`() {
        val matched = ChapterFuzzyMatcher.findBestChapter("physics chapter one done", subjects, chapters)
        assertNotNull(matched)
        assertEquals(101L, matched!!.id)
    }

    @Test
    fun `matches subject acronym bme ch 1 undo`() {
        val matched = ChapterFuzzyMatcher.findBestChapter("bme ch 1 undo", subjects, chapters)
        assertNotNull(matched)
        assertEquals(201L, matched!!.id)
    }

    @Test
    fun `matches partial title without subject name`() {
        val matched = ChapterFuzzyMatcher.findBestChapter("virtual mem done", subjects, chapters)
        assertNotNull(matched)
        assertEquals(301L, matched!!.id)
    }

    @Test
    fun `resolves two chapters for replace command in both phrasings`() {
        val (src1, rep1) = ChapterFuzzyMatcher.findTwoChaptersForReplace(
            "replace bme ch 1 with physics chapter 2",
            subjects,
            chapters
        )
        assertEquals(201L, src1?.id)
        assertEquals(102L, rep1?.id)

        val (src2, rep2) = ChapterFuzzyMatcher.findTwoChaptersForReplace(
            "studying physics ch 2 instead of bme ch 1",
            subjects,
            chapters
        )
        assertEquals(201L, src2?.id)
        assertEquals(102L, rep2?.id)
    }

    @Test
    fun `matches subject acronyms PPS and plural Maths accurately`() {
        val uniSubjects = listOf(
            SubjectEntity(id = 1L, name = "Physics"),
            SubjectEntity(id = 2L, name = "Mathematics – 1"),
            SubjectEntity(id = 3L, name = "Basic Mechanical Engineering"),
            SubjectEntity(id = 4L, name = "Programming for Problem Solving")
        )
        val ppsMatched = ChapterFuzzyMatcher.findMatchingSubjects("remove the PPS schedule", uniSubjects)
        assertEquals(listOf(4L), ppsMatched.map { it.id })

        val focusMatched = ChapterFuzzyMatcher.findMatchingSubjects("focus only on Maths, BME, and Physics", uniSubjects)
        val ids = focusMatched.map { it.id }.toSet()
        assertEquals(setOf(1L, 2L, 3L), ids)
    }
}
