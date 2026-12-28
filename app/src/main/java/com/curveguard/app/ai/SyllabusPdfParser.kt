package com.curveguard.app.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.roundToInt

@Serializable
data class ParsedSyllabusChapter(
    val unitName: String = "Unit 1",
    val unitOrder: Int = 1,
    val title: String,
    val weightageScore: Int = 50,
    val estimatedHours: Float = 2.0f,
    val difficulty: Int = 2,
    val weightageReason: String = ""
)

@Serializable
data class ParsedSyllabusSubject(
    val subjectName: String,
    val subjectCode: String = "",
    val chapters: List<ParsedSyllabusChapter>
)

@Serializable
data class GeminiSyllabusEnvelope(
    val subjects: List<ParsedSyllabusSubject> = emptyList()
)

data class SyllabusParseResult(
    val subjects: List<ParsedSyllabusSubject>,
    val extractionSource: String,
    val modelUsed: String,
    val note: String
)

/**
 * Parses engineering syllabus PDFs into subjects, units, and chapters ranked by weightage.
 * Uses Gemini multimodal PDF understanding first and falls back to offline PdfBox heuristics.
 */
class SyllabusPdfParser(
    private val geminiApiClient: GeminiApiClient
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    suspend fun parseSyllabusPdf(
        context: Context,
        pdfUri: Uri,
        apiKey: String,
        preferredModel: String,
        fallbackSubjectName: String = "Engineering Subject"
    ): Result<SyllabusParseResult> = withContext(Dispatchers.IO) {
        val fileName = queryFileName(context, pdfUri) ?: fallbackSubjectName
        val pdfBytes = context.contentResolver.openInputStream(pdfUri)?.use { it.readBytes() }
            ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected PDF"))

        if (apiKey.isNotBlank()) {
            val prompt = """
                You are an expert engineering academic syllabus parser.
                Analyze the attached university engineering syllabus PDF carefully.
                Extract all subjects and their units/chapters. For each chapter:
                - Estimate or read exact `weightageScore` (integer 10 to 100) based on lecture hours, credits, exam marks weight, and core exam importance.
                - Estimate `estimatedHours` (float 0.5 to 6.0) to study the chapter from scratch.
                - Estimate `difficulty` (1=Easy, 2=Medium, 3=Hard).
                - Provide `weightageReason` (short phrase e.g. "10 hrs / ~20% marks").
                - Sort `chapters` inside each subject in DESCENDING order of `weightageScore`!
                Return STRICT JSON matching this exact schema:
                {
                  "subjects": [
                    {
                      "subjectName": "Operating Systems",
                      "subjectCode": "CS401",
                      "chapters": [
                        {
                          "unitName": "Unit 3: Memory Management",
                          "unitOrder": 3,
                          "title": "Virtual Memory & Page Replacement",
                          "weightageScore": 92,
                          "estimatedHours": 2.5,
                          "difficulty": 3,
                          "weightageReason": "12 lecture hrs, core numericals"
                        }
                      ]
                    }
                  ]
                }
            """.trimIndent()

            val aiAttempt = geminiApiClient.generateJson(
                apiKey = apiKey,
                preferredModel = preferredModel,
                prompt = prompt,
                pdfs = listOf(PdfBlob(fileName, pdfBytes))
            )

            aiAttempt.onSuccess { res ->
                runCatching {
                    val envelope = json.decodeFromString<GeminiSyllabusEnvelope>(res.text)
                    val sortedSubjects = envelope.subjects.map { subj ->
                        subj.copy(
                            chapters = subj.chapters
                                .filter { it.title.isNotBlank() }
                                .sortedByDescending { it.weightageScore }
                        )
                    }.filter { it.chapters.isNotEmpty() }

                    if (sortedSubjects.isNotEmpty()) {
                        return@withContext Result.success(
                            SyllabusParseResult(
                                subjects = sortedSubjects,
                                extractionSource = "GEMINI",
                                modelUsed = res.modelUsed,
                                note = "Sorted by weightage via ${res.modelUsed}"
                            )
                        )
                    }
                }
            }
        }

        // Offline PdfBox fallback
        val extractedText = runCatching {
            PDDocument.load(pdfBytes).use { doc ->
                PDFTextStripper().getText(doc)
            }
        }.getOrElse { "" }

        val offlineSubjects = parseOfflineText(
            rawText = extractedText,
            defaultSubjectName = fileName.removeSuffix(".pdf").ifBlank { fallbackSubjectName }
        )

        val note = if (apiKey.isBlank()) {
            "Parsed offline with on-device heuristics (add Gemini key in Settings for AI weightage intelligence)."
        } else {
            "Gemini unavailable/offline — parsed locally using PdfBox heuristics."
        }

        Result.success(
            SyllabusParseResult(
                subjects = offlineSubjects,
                extractionSource = "OFFLINE_HEURISTIC",
                modelUsed = "PdfBox-Heuristic",
                note = note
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
        private val unitRegex = Regex(
            """^(?:UNIT|MODULE|CHAPTER|SECTION|PART)\s*[-:]?\s*(\d+|[IVX]+)\b[:.\-\s]*(.*)$""",
            RegexOption.IGNORE_CASE
        )
        private val hoursRegex = Regex("""(\d+(?:\.\d+)?)\s*(?:hrs?|hours?|lectures?)""", RegexOption.IGNORE_CASE)
        private val marksRegex = Regex("""(\d+)\s*(?:marks?|%|weightage)""", RegexOption.IGNORE_CASE)

        /**
         * Pure-Kotlin offline heuristic parser used when no API key or internet is available.
         */
        fun parseOfflineText(rawText: String, defaultSubjectName: String): List<ParsedSyllabusSubject> {
            val lines = rawText.lines()
                .map { it.trim().replace(Regex("""\s+"""), " ") }
                .filter { it.length >= 4 }

            val parsedChapters = mutableListOf<ParsedSyllabusChapter>()
            var currentUnit = "Unit 1"
            var currentUnitOrder = 1

            for (line in lines) {
                val unitMatch = unitRegex.find(line)
                if (unitMatch != null) {
                    val numToken = unitMatch.groupValues[1]
                    currentUnitOrder = parseUnitNumber(numToken, currentUnitOrder + 1)
                    val trailingTitle = unitMatch.groupValues[2].trim()
                    currentUnit = if (trailingTitle.isNotEmpty()) {
                        "Unit $currentUnitOrder: ${trailingTitle.take(48)}"
                    } else {
                        "Unit $currentUnitOrder"
                    }

                    // If the unit line itself has meaningful topic detail or hours/marks, create a chapter entry
                    if (trailingTitle.length >= 6) {
                        val (score, hrs, reason) = extractWeightAndHours(line)
                        parsedChapters.add(
                            ParsedSyllabusChapter(
                                unitName = currentUnit,
                                unitOrder = currentUnitOrder,
                                title = cleanTopicTitle(trailingTitle),
                                weightageScore = score,
                                estimatedHours = hrs,
                                difficulty = if (score >= 75) 3 else if (score <= 40) 1 else 2,
                                weightageReason = reason
                            )
                        )
                    }
                    continue
                }

                // Topic bullet or numbered item or comma-heavy syllabus line
                val looksLikeTopic = line.startsWith("-") ||
                    line.startsWith("•") ||
                    Regex("""^\d+[.)]\s+""").containsMatchIn(line) ||
                    hoursRegex.containsMatchIn(line) ||
                    marksRegex.containsMatchIn(line)

                if (looksLikeTopic && !line.startsWith("Course ", ignoreCase = true) && !line.startsWith("Reference", ignoreCase = true)) {
                    val (score, hrs, reason) = extractWeightAndHours(line)
                    val cleaned = cleanTopicTitle(line)
                    if (cleaned.length >= 4 && parsedChapters.none { it.title.equals(cleaned, ignoreCase = true) }) {
                        parsedChapters.add(
                            ParsedSyllabusChapter(
                                unitName = currentUnit,
                                unitOrder = currentUnitOrder,
                                title = cleaned,
                                weightageScore = score,
                                estimatedHours = hrs,
                                difficulty = if (score >= 75) 3 else if (score <= 40) 1 else 2,
                                weightageReason = reason
                            )
                        )
                    }
                }
            }

            if (parsedChapters.isEmpty() && lines.isNotEmpty()) {
                // Fallback: chunk non-trivial lines into baseline chapters
                lines.take(8).forEachIndexed { idx, line ->
                    parsedChapters.add(
                        ParsedSyllabusChapter(
                            unitName = "Unit ${idx + 1}",
                            unitOrder = idx + 1,
                            title = cleanTopicTitle(line),
                            weightageScore = (80 - idx * 6).coerceIn(30, 90),
                            estimatedHours = 2.0f,
                            difficulty = 2,
                            weightageReason = "Order-based estimate"
                        )
                    )
                }
            }

            val sorted = parsedChapters.sortedByDescending { it.weightageScore }
            return listOf(
                ParsedSyllabusSubject(
                    subjectName = defaultSubjectName.take(50),
                    subjectCode = "",
                    chapters = sorted
                )
            )
        }

        private fun parseUnitNumber(token: String, fallback: Int): Int {
            token.toIntOrNull()?.let { return it }
            return when (token.uppercase()) {
                "I" -> 1
                "II" -> 2
                "III" -> 3
                "IV" -> 4
                "V" -> 5
                "VI" -> 6
                "VII" -> 7
                "VIII" -> 8
                else -> fallback
            }
        }

        private fun extractWeightAndHours(line: String): Triple<Int, Float, String> {
            val hrs = hoursRegex.find(line)?.groupValues?.get(1)?.toFloatOrNull()
            val marks = marksRegex.find(line)?.groupValues?.get(1)?.toIntOrNull()

            val score = when {
                marks != null -> (marks * 2.5).roundToInt().coerceIn(25, 98)
                hrs != null -> (hrs * 7.5f).roundToInt().coerceIn(25, 95)
                else -> 55
            }
            val estStudyHrs = when {
                hrs != null -> (hrs * 0.35f).coerceIn(1.0f, 5.0f)
                score >= 75 -> 2.5f
                else -> 1.5f
            }
            val reason = buildList {
                if (hrs != null) add("${hrs.toInt()} lecture hrs")
                if (marks != null) add("$marks marks")
                if (isEmpty()) add("Standard unit weight")
            }.joinToString(" • ")

            return Triple(score, estStudyHrs, reason)
        }

        private fun cleanTopicTitle(raw: String): String {
            return raw
                .replace(Regex("""^[-•*\d.)]+\s*"""), "")
                .replace(hoursRegex, "")
                .replace(marksRegex, "")
                .replace(Regex("""\(\s*\)|\[\s*]"""), "")
                .trim(' ', '-', ':', ',', ';', '.')
                .take(80)
        }
    }
}
