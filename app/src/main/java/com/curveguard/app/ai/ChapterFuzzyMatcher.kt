package com.curveguard.app.ai

import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.SubjectEntity

/**
 * Resolves shorthand engineering study references like:
 * - "physics chapter one done" -> 1st chapter of Engineering Physics
 * - "bme ch 1 undo" -> 1st chapter of Basic Mechanical Engineering
 * - "virtual mem done" -> Virtual Memory & Page Replacement
 * - "replace bme ch 1 with phy ch 2" -> (BME Ch 1, Physics Ch 2)
 */
object ChapterFuzzyMatcher {

    private val numberWords = mapOf(
        "one" to 1, "first" to 1, "1st" to 1,
        "two" to 2, "second" to 2, "2nd" to 2,
        "three" to 3, "third" to 3, "3rd" to 3,
        "four" to 4, "fourth" to 4, "4th" to 4,
        "five" to 5, "fifth" to 5, "5th" to 5,
        "six" to 6, "sixth" to 6, "6th" to 6,
        "seven" to 7, "seventh" to 7, "7th" to 7,
        "eight" to 8, "eighth" to 8, "8th" to 8,
        "nine" to 9, "ninth" to 9, "9th" to 9,
        "ten" to 10, "tenth" to 10, "10th" to 10,
        "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15
    )

    private val romanWords = mapOf(
        "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5,
        "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10
    )

    private val genericSubjectWords = setOf(
        "engineering", "basic", "basics", "applied", "fundamentals", "fundamental",
        "introduction", "intro", "principles", "and", "of", "the", "for", "to", "in"
    )

    private val commandNoiseWords = setOf(
        "chapter", "chap", "ch", "unit", "module", "mod", "done", "complete", "completed",
        "studied", "study", "studying", "finish", "finished", "mark", "marked", "tick",
        "ticked", "untick", "undo", "redo", "reset", "unmark", "remove", "cancel",
        "replace", "swap", "change", "instead", "with", "today", "date", "forgetting",
        "curve", "start", "revise", "revised", "revision", "hard", "easy", "good",
        "forgot", "imp", "important", "the", "my", "this", "that", "from", "into", "now"
    )

    fun subjectAcronym(name: String): String {
        val words = name.lowercase()
            .split(Regex("""[^a-z0-9]+"""))
            .filter { it.isNotBlank() && it !in setOf("and", "of", "the", "in", "for", "to") }
        return if (words.size >= 2) words.map { it.first() }.joinToString("") else ""
    }

    fun findBestChapter(
        query: String,
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>
    ): ChapterEntity? {
        if (query.isBlank() || chapters.isEmpty()) return null
        val lower = query.lowercase().trim()
        val rawTokens = lower.split(Regex("""[^a-z0-9]+""")).filter { it.isNotBlank() }
        val requestedNum = extractChapterNumber(lower, rawTokens)
        val cleanTokens = rawTokens.filter {
            it.length >= 3 && !commandNoiseWords.contains(it) && !numberWords.containsKey(it)
        }

        val chaptersBySubj = chapters.groupBy { it.subjectId }.mapValues { (_, list) ->
            list.sortedWith(compareBy<ChapterEntity> { it.unitOrder }.thenBy { it.id })
        }
        val subjectScores = subjects.associate { s ->
            s.id to scoreSubject(rawTokens, lower, s)
        }
        val bestSubjScore = subjectScores.values.maxOrNull() ?: 0

        var bestChapter: ChapterEntity? = null
        var bestScore = 0

        for ((subjId, orderedList) in chaptersBySubj) {
            val sScore = subjectScores[subjId] ?: 0
            // Filter out subject-matched tokens so chapter title matching focuses on topic words
            val subj = subjects.firstOrNull { it.id == subjId }
            val subjWords = subj?.name?.lowercase()?.split(Regex("""[^a-z0-9]+"""))?.toSet().orEmpty()
            val subjAcronym = subj?.let { subjectAcronym(it.name) }.orEmpty()
            val subjCode = subj?.code?.lowercase().orEmpty()

            val topicTokens = cleanTokens.filter { tok ->
                tok != subjAcronym && tok != subjCode && subjWords.none { sw -> sw.startsWith(tok) || tok.startsWith(sw) }
            }

            orderedList.forEachIndexed { idx, ch ->
                var score = sScore
                val chTitleLower = ch.title.lowercase()
                val chTitleWords = chTitleLower.split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }

                // Check chapter ordinal number match when user referenced a chapter number
                if (requestedNum != null) {
                    val ordinal = idx + 1
                    val titleHasNum = Regex("""\b$requestedNum\b""").containsMatchIn(chTitleLower)
                    if (sScore >= 30 || bestSubjScore < 30) {
                        if (ordinal == requestedNum || ch.unitOrder == requestedNum || titleHasNum) {
                            score += if (sScore >= 30) 55 else 25
                        } else if (sScore >= 30) {
                            score -= 10
                        }
                    }
                }

                // Direct chapter title substring or fuzzy token matches
                if (chTitleLower.length >= 4 && lower.contains(chTitleLower)) {
                    score += 60
                }
                for (tok in topicTokens) {
                    if (chTitleWords.any { w -> w == tok || (tok.length >= 3 && w.startsWith(tok)) || (w.length >= 3 && tok.startsWith(w)) }) {
                        score += 26
                    } else if (ch.unitName.lowercase().contains(tok)) {
                        score += 14
                    }
                }

                if (score > bestScore) {
                    bestScore = score
                    bestChapter = ch
                }
            }
        }

        return if (bestScore >= 35) bestChapter else null
    }

    /**
     * Resolves (oldOrSourceChapter, newOrReplacementChapter) from natural phrasing like:
     * - "replace bme ch 1 with physics chapter 2" -> (BME 1, Physics 2)
     * - "studying physics ch 2 instead of bme ch 1" -> (BME 1, Physics 2)
     * - "studying physics ch 2 instead" -> (null, Physics 2)
     */
    fun findTwoChaptersForReplace(
        query: String,
        subjects: List<SubjectEntity>,
        chapters: List<ChapterEntity>
    ): Pair<ChapterEntity?, ChapterEntity?> {
        val lower = query.lowercase()
        val insteadMatch = Regex("""(.+?)\s+instead\s+of\s+(.+)""").find(lower)
        if (insteadMatch != null) {
            val replacement = findBestChapter(insteadMatch.groupValues[1], subjects, chapters)
            val source = findBestChapter(insteadMatch.groupValues[2], subjects, chapters)
            return source to replacement
        }

        val withMatch = Regex("""(?:replace|swap|change)\s+(.+?)\s+(?:with|by|to|for)\s+(.+)""").find(lower)
        if (withMatch != null) {
            val source = findBestChapter(withMatch.groupValues[1], subjects, chapters)
            val replacement = findBestChapter(withMatch.groupValues[2], subjects, chapters)
            return source to replacement
        }

        val onlyOne = findBestChapter(query, subjects, chapters)
        return null to onlyOne
    }

    /**
     * Resolves all subjects referenced in a user query (e.g. "PPS" -> Programming for Problem Solving,
     * "Maths" -> Mathematics – 1, "BME" -> Basic Mechanical Engineering).
     */
    fun findMatchingSubjects(
        query: String,
        subjects: List<SubjectEntity>
    ): List<SubjectEntity> {
        if (query.isBlank() || subjects.isEmpty()) return emptyList()
        val lower = query.lowercase().trim()
        val rawTokens = lower.split(Regex("""[^a-z0-9]+""")).filter { it.isNotBlank() }
        return subjects
            .map { s -> s to scoreSubject(rawTokens, lower, s) }
            .filter { (_, score) -> score >= 40 }
            .sortedByDescending { (_, score) -> score }
            .map { (s, _) -> s }
    }

    private fun scoreSubject(
        tokens: List<String>,
        lower: String,
        subject: SubjectEntity
    ): Int {
        val nameLower = subject.name.lowercase()
        val acronym = subjectAcronym(subject.name)
        val codeLower = subject.code.lowercase().trim()
        val subjectWords = nameLower.split(Regex("""[^a-z0-9]+""")).filter { it.length >= 2 }

        var score = 0
        if (acronym.isNotEmpty() && tokens.contains(acronym)) {
            score += 65
        }
        if (codeLower.isNotEmpty() && (tokens.contains(codeLower) || lower.contains(codeLower))) {
            score += 65
        }
        if (lower.contains(nameLower)) {
            score += 60
        }

        for (sw in subjectWords) {
            val matched = tokens.any { rawTok ->
                val variants = if (rawTok.length >= 4 && rawTok.endsWith("s")) {
                    listOf(rawTok, rawTok.dropLast(1))
                } else {
                    listOf(rawTok)
                }
                variants.any { tok ->
                    tok == sw || (tok.length >= 3 && (sw.startsWith(tok) || tok.startsWith(sw)))
                }
            }
            if (matched) {
                score += if (genericSubjectWords.contains(sw)) 10 else 42
            }
        }
        return score
    }

    private fun extractChapterNumber(lower: String, tokens: List<String>): Int? {
        Regex("""(?:chapter|chap|ch|unit|mod|module|u)\s*[-:#.]?\s*(\d{1,2})\b""")
            .find(lower)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }

        for (i in tokens.indices) {
            val tok = tokens[i]
            if (tok in setOf("chapter", "chap", "ch", "unit", "module", "mod") && i + 1 < tokens.size) {
                val next = tokens[i + 1]
                numberWords[next]?.let { return it }
                romanWords[next]?.let { return it }
                next.toIntOrNull()?.let { return it }
            }
        }

        for (tok in tokens) {
            numberWords[tok]?.let { return it }
            val num = tok.toIntOrNull()
            if (num != null && num in 1..25) return num
        }
        return null
    }
}
