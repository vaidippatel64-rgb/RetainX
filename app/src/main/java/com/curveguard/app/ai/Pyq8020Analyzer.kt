package com.curveguard.app.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.SubjectEntity
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.ceil
import kotlin.math.max

@Serializable
data class PyqImpChapterResult(
    val chapterId: Long = 0L,
    val chapterTitle: String = "",
    val impScore: Int = 0,
    val impSummary: String = ""
)

@Serializable
data class PyqImpQuestionResult(
    val chapterId: Long? = null,
    val chapterTitleHint: String = "",
    val questionText: String,
    val frequencyCount: Int = 1,
    val totalPapersAnalyzed: Int = 1,
    val yearsAsked: String = "",
    val estimatedMarks: Int = 0
)

@Serializable
data class GeminiPyqEnvelope(
    val impChapters: List<PyqImpChapterResult> = emptyList(),
    val impQuestions: List<PyqImpQuestionResult> = emptyList(),
    val paretoInsight: String = ""
)

data class PyqAnalysisResult(
    val fileNames: List<String>,
    val impChapters: List<PyqImpChapterResult>,
    val impQuestions: List<PyqImpQuestionResult>,
    val extractionSource: String,
    val modelUsed: String,
    val summaryNote: String
)

/**
 * Analyzes multiple Past Year Question (PYQ) PDFs using the Pareto 80/20 rule to
 * pinpoint the highest-yield ~20% IMP chapters and recurring main exam questions.
 */
class Pyq8020Analyzer(
    private val geminiApiClient: GeminiApiClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun analyzePastYearPapers(
        context: Context,
        pdfUris: List<Uri>,
        subject: SubjectEntity,
        chapters: List<ChapterEntity>,
        apiKey: String,
        preferredModel: String
    ): Result<PyqAnalysisResult> = withContext(Dispatchers.IO) {
        if (pdfUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Select at least one Past Year PDF"))
        }

        val blobs = pdfUris.take(6).mapNotNull { uri ->
            val name = queryFileName(context, uri) ?: "PYQ_${System.currentTimeMillis()}.pdf"
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            bytes?.let { PdfBlob(name, it) }
        }
        if (blobs.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Could not read selected PDF files"))
        }

        val fileNames = blobs.map { it.fileName }
        val chapterCatalog = chapters.joinToString("\n") {
            "- id=${it.id}, unit=\"${it.unitName}\", title=\"${it.title}\""
        }

        if (apiKey.isNotBlank()) {
            val prompt = """
                You are an expert engineering exam strategist applying the Pareto 80/20 Rule to Past Year Question Papers (PYQs).
                Subject: ${subject.name} (${subject.code})
                Total papers attached: ${blobs.size} (${fileNames.joinToString(", ")})

                Existing chapters in this subject:
                $chapterCatalog

                Task:
                1. Analyze every question across the attached ${blobs.size} past year papers.
                2. Identify the TOP ~20% to 30% highest-yield chapters (by total repeated marks & frequency across papers) as `impChapters` (`impScore` 60..100, concise `impSummary` explaining why it carries ~80% of marks). Match `chapterId` exactly to the catalog IDs above.
                3. Extract the top 8 to 15 recurring Main & IMP questions (`impQuestions`), merging equivalent rephrased questions across years, reporting `frequencyCount`, `totalPapersAnalyzed`, `yearsAsked` (e.g. "2022, 2023, 2024"), `estimatedMarks`, and matched `chapterId`.
                Return STRICT JSON matching this schema:
                {
                  "paretoInsight": "Top 3 chapters accounted for ~78% of long-answer marks.",
                  "impChapters": [
                    {
                      "chapterId": 12,
                      "chapterTitle": "Virtual Memory",
                      "impScore": 95,
                      "impSummary": "Page replacement numericals + thrashing asked in 4/4 papers"
                    }
                  ],
                  "impQuestions": [
                    {
                      "chapterId": 12,
                      "chapterTitleHint": "Virtual Memory",
                      "questionText": "Explain Belady's anomaly and compare FIFO, LRU, and Optimal page replacement with a numerical reference string.",
                      "frequencyCount": 4,
                      "totalPapersAnalyzed": ${blobs.size},
                      "yearsAsked": "2021, 2022, 2023, 2025",
                      "estimatedMarks": 10
                    }
                  ]
                }
            """.trimIndent()

            val aiAttempt = geminiApiClient.generateJson(
                apiKey = apiKey,
                preferredModel = preferredModel,
                prompt = prompt,
                pdfs = blobs
            )

            aiAttempt.onSuccess { res ->
                runCatching {
                    val parsed = json.decodeFromString<GeminiPyqEnvelope>(res.text)
                    val resolvedChapters = parsed.impChapters.mapNotNull { item ->
                        val matched = chapters.firstOrNull { it.id == item.chapterId }
                            ?: chapters.firstOrNull { it.title.contains(item.chapterTitle, ignoreCase = true) }
                        matched?.let { item.copy(chapterId = it.id, chapterTitle = it.title) }
                    }.sortedByDescending { it.impScore }

                    val resolvedQuestions = parsed.impQuestions.map { q ->
                        val matched = q.chapterId?.let { id -> chapters.firstOrNull { it.id == id } }
                            ?: chapters.firstOrNull {
                                q.chapterTitleHint.isNotBlank() &&
                                    it.title.contains(q.chapterTitleHint, ignoreCase = true)
                            }
                        q.copy(chapterId = matched?.id ?: q.chapterId)
                    }.sortedByDescending { it.frequencyCount * 10 + it.estimatedMarks }

                    if (resolvedChapters.isNotEmpty() || resolvedQuestions.isNotEmpty()) {
                        return@withContext Result.success(
                            PyqAnalysisResult(
                                fileNames = fileNames,
                                impChapters = resolvedChapters,
                                impQuestions = resolvedQuestions,
                                extractionSource = "GEMINI",
                                modelUsed = res.modelUsed,
                                summaryNote = parsed.paretoInsight.ifBlank {
                                    "80/20 Pareto analysis via ${res.modelUsed} across ${blobs.size} papers"
                                }
                            )
                        )
                    }
                }
            }
        }

        // Offline PdfBox cross-paper frequency fallback
        val paperTexts = blobs.map { blob ->
            val txt = runCatching {
                PDDocument.load(blob.bytes).use { doc -> PDFTextStripper().getText(doc) }
            }.getOrDefault("")
            blob.fileName to txt
        }

        val offline = analyzeOfflineTexts(paperTexts, chapters)
        Result.success(
            offline.copy(
                summaryNote = if (apiKey.isBlank()) {
                    "Offline 80/20 frequency scan across ${blobs.size} papers (add Gemini key for semantic IMP analysis)."
                } else {
                    "Gemini unavailable — completed offline 80/20 keyword scan across ${blobs.size} papers."
                }
            )
        )
    }

    private fun queryFileName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    companion object {
        private val stopWords = setOf(
            "and", "the", "for", "with", "from", "into", "that", "this", "unit", "chapter",
            "part", "what", "explain", "define", "write", "note", "short", "notes", "marks"
        )
        private val questionLineRegex = Regex("""^(?:Q\.?\s*\d+|\d+[.)]|\([a-d]\))\s+(.+)""", RegexOption.IGNORE_CASE)
        private val marksExtractRegex = Regex("""\[?\(?(\d{1,2})\s*(?:M|Marks?)\]?\)?""", RegexOption.IGNORE_CASE)
        private val yearExtractRegex = Regex("""(20\d{2})""")

        /**
         * Pure-Kotlin offline 80/20 frequency analyzer across extracted PYQ texts.
         */
        fun analyzeOfflineTexts(
            paperTexts: List<Pair<String, String>>,
            chapters: List<ChapterEntity>
        ): PyqAnalysisResult {
            val totalPapers = max(1, paperTexts.size)
            val chapterScores = mutableMapOf<Long, Int>()
            val chapterHits = mutableMapOf<Long, MutableSet<String>>()
            val extractedQuestions = mutableListOf<PyqImpQuestionResult>()

            val chapterKeywords = chapters.associate { ch ->
                val tokens = ch.title.lowercase()
                    .split(Regex("""[^a-z0-9]+"""))
                    .filter { it.length >= 4 && !stopWords.contains(it) }
                    .distinct()
                ch.id to tokens
            }

            for ((fileName, text) in paperTexts) {
                val lowerText = text.lowercase()
                val yearLabel = yearExtractRegex.find(fileName)?.groupValues?.get(1)
                    ?: yearExtractRegex.find(text.take(400))?.groupValues?.get(1)
                    ?: fileName.removeSuffix(".pdf").take(12)

                for (ch in chapters) {
                    val keywords = chapterKeywords[ch.id].orEmpty()
                    val matchHits = keywords.sumOf { kw ->
                        Regex("\\b${Regex.escape(kw)}\\b").findAll(lowerText).count()
                    }
                    if (matchHits > 0) {
                        chapterScores[ch.id] = (chapterScores[ch.id] ?: 0) + matchHits
                        chapterHits.getOrPut(ch.id) { mutableSetOf() }.add(yearLabel)
                    }
                }

                for (line in text.lines()) {
                    val trimmed = line.trim()
                    val qMatch = questionLineRegex.find(trimmed) ?: continue
                    val qBody = qMatch.groupValues[1].trim()
                    if (qBody.length < 18) continue

                    val marks = marksExtractRegex.find(trimmed)?.groupValues?.get(1)?.toIntOrNull() ?: 8
                    val matchedChapter = chapters.maxByOrNull { ch ->
                        val kws = chapterKeywords[ch.id].orEmpty()
                        kws.count { kw -> qBody.lowercase().contains(kw) }
                    }?.takeIf { ch ->
                        chapterKeywords[ch.id].orEmpty().any { qBody.lowercase().contains(it) }
                    }

                    val normalizedKey = qBody.lowercase().take(42)
                    val existingIdx = extractedQuestions.indexOfFirst {
                        it.questionText.lowercase().take(42) == normalizedKey
                    }
                    if (existingIdx >= 0) {
                        val old = extractedQuestions[existingIdx]
                        val mergedYears = (old.yearsAsked.split(", ").filter { it.isNotBlank() } + yearLabel)
                            .distinct().joinToString(", ")
                        extractedQuestions[existingIdx] = old.copy(
                            frequencyCount = old.frequencyCount + 1,
                            yearsAsked = mergedYears,
                            estimatedMarks = max(old.estimatedMarks, marks)
                        )
                    } else {
                        extractedQuestions.add(
                            PyqImpQuestionResult(
                                chapterId = matchedChapter?.id,
                                chapterTitleHint = matchedChapter?.title.orEmpty(),
                                questionText = qBody.take(180),
                                frequencyCount = 1,
                                totalPapersAnalyzed = totalPapers,
                                yearsAsked = yearLabel,
                                estimatedMarks = marks
                            )
                        )
                    }
                }
            }

            // Flag top ~20-30% of chapters by score (minimum 1 if chapters exist and any hit found)
            val rankedChapters = chapters
                .map { ch -> ch to (chapterScores[ch.id] ?: 0) }
                .filter { it.second > 0 }
                .sortedByDescending { it.second }

            val topCount = if (rankedChapters.isEmpty()) 0 else max(1, ceil(chapters.size * 0.25).toInt())
            val maxScore = rankedChapters.firstOrNull()?.second?.coerceAtLeast(1) ?: 1

            val impChapters = rankedChapters.take(topCount).map { (ch, rawScore) ->
                val scaled = ((rawScore.toDouble() / maxScore) * 35.0 + 65.0).toInt().coerceIn(60, 99)
                val yrs = chapterHits[ch.id]?.joinToString(", ").orEmpty()
                PyqImpChapterResult(
                    chapterId = ch.id,
                    chapterTitle = ch.title,
                    impScore = scaled,
                    impSummary = "Appeared across $yrs (offline 80/20 frequency match)"
                )
            }

            val topQuestions = extractedQuestions
                .sortedWith(
                    compareByDescending<PyqImpQuestionResult> { it.frequencyCount }
                        .thenByDescending { it.estimatedMarks }
                )
                .take(15)

            return PyqAnalysisResult(
                fileNames = paperTexts.map { it.first },
                impChapters = impChapters,
                impQuestions = topQuestions,
                extractionSource = "OFFLINE_HEURISTIC",
                modelUsed = "PdfBox-Heuristic",
                summaryNote = "Scanned ${paperTexts.size} papers locally."
            )
        }
    }
}
