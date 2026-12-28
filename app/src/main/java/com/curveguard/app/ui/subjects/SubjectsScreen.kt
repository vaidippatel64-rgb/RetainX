package com.curveguard.app.ui.subjects

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.ai.ParsedSyllabusSubject
import com.curveguard.app.ai.SyllabusParseResult
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.domain.ExamReadinessCalculator
import com.curveguard.app.domain.SubjectReadiness
import com.curveguard.app.ui.components.ExamReadinessRing
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.max

@Composable
fun SubjectsScreen(
    container: AppContainer,
    onOpenSubject: (Long) -> Unit
) {
    val context = LocalContext.current
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val subjects by repo.subjectsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapters by repo.chaptersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val today = LocalDate.now().toEpochDay()
    val now = System.currentTimeMillis()
    val overallReadiness = remember(subjects, chapters, now) {
        ExamReadinessCalculator.computeOverallReadiness(subjects, chapters, now)
    }
    val readinessBySubject = remember(subjects, chapters, now) {
        subjects.associate { s ->
            s.id to ExamReadinessCalculator.computeSubjectReadiness(s.id, chapters, now)
        }
    }

    var showAddSubject by remember { mutableStateOf(false) }
    var isParsingPdf by remember { mutableStateOf(false) }
    var parseError by remember { mutableStateOf<String?>(null) }
    var pendingParseResult by remember { mutableStateOf<SyllabusParseResult?>(null) }

    val syllabusPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isParsingPdf = true
        parseError = null
        scope.launch {
            val settings = container.settingsRepository.getSettings()
            val apiKey = container.settingsRepository.getDecryptedApiKey()
            val res = container.syllabusPdfParser.parseSyllabusPdf(
                context = context,
                pdfUri = uri,
                apiKey = apiKey,
                preferredModel = settings.geminiModelId
            )
            isParsingPdf = false
            res.onSuccess { parsed ->
                pendingParseResult = parsed
            }.onFailure { err ->
                parseError = err.message ?: "Failed to parse syllabus PDF"
            }
        }
    }

    Scaffold(containerColor = CurveColors.BgDark) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Subjects & Syllabus", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "Upload syllabus PDFs for AI weightage sorting or add subjects manually.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { syllabusPdfPicker.launch(arrayOf("application/pdf")) },
                        modifier = Modifier.weight(1.25f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CurveColors.ObsidianBlack,
                            contentColor = CurveColors.GoldLight
                        )
                    ) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("AI Syllabus PDF", fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { showAddSubject = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Subject")
                    }
                }
            }

            if (isParsingPdf) {
                item {
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), color = CurveColors.CyanAccent)
                            Text("AI is analyzing syllabus PDF & sorting chapters by weightage...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }

            parseError?.let { err ->
                item {
                    Surface(
                        color = CurveColors.RedCritical.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(err, color = CurveColors.RedCritical, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            if (subjects.isEmpty()) {
                item {
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CurveColors.CyanAccent)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("No subjects yet", style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Tap \"AI Syllabus PDF\" to automatically extract all subjects, units, and chapters ranked by weightage — or tap \"New Subject\" to add one manually.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else {
                item {
                    ObsidianGold3DCard {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ExamReadinessRing(
                                scorePercent = overallReadiness.scorePercent,
                                tier = overallReadiness.tier,
                                size = 62.dp,
                                strokeWidth = 6.dp,
                                trackColor = Color(0x33FFFFFF),
                                labelColor = CurveColors.IvoryOnDark
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "Overall Exam Readiness",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CurveColors.IvoryOnDark,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "45% syllabus coverage · 55% live forgetting-curve memory",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CurveColors.GoldLight
                                )
                                overallReadiness.lowestSubjectName?.let { lowestName ->
                                    Text(
                                        "Needs focus: $lowestName (${overallReadiness.lowestSubjectScore}%) · ${overallReadiness.totalOverdueCount} overdue",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CurveColors.IvoryOnDark.copy(alpha = 0.85f)
                                    )
                                }
                            }
                        }
                    }
                }

                items(subjects, key = { it.id }) { subject ->
                    val subjChapters = chapters.filter { it.subjectId == subject.id }
                    val studiedCount = subjChapters.count { it.status != ChapterStatus.NOT_STARTED }
                    val impCount = subjChapters.count { it.isImpChapter }
                    val progress = if (subjChapters.isEmpty()) 0f else studiedCount.toFloat() / subjChapters.size
                    val readiness = readinessBySubject[subject.id]
                        ?: ExamReadinessCalculator.computeSubjectReadiness(subject.id, chapters, now)

                    SubjectOverviewCard(
                        subject = subject,
                        totalChapters = subjChapters.size,
                        studiedChapters = studiedCount,
                        impChapters = impCount,
                        progress = progress,
                        readiness = readiness,
                        todayEpoch = today,
                        onClick = { onOpenSubject(subject.id) }
                    )
                }
            }
        }
    }

    if (showAddSubject) {
        AddSubjectDialog(
            onDismiss = { showAddSubject = false },
            onConfirm = { name, code, colorHex ->
                scope.launch {
                    val newId = repo.addSubject(name, code, colorHex)
                    showAddSubject = false
                    onOpenSubject(newId)
                }
            }
        )
    }

    pendingParseResult?.let { result ->
        SyllabusParseReviewDialog(
            parseResult = result,
            onDismiss = { pendingParseResult = null },
            onConfirmImport = { editedSubjects ->
                scope.launch {
                    repo.importParsedSyllabus(editedSubjects)
                    pendingParseResult = null
                }
            }
        )
    }
}

@Composable
private fun SubjectOverviewCard(
    subject: SubjectEntity,
    totalChapters: Int,
    studiedChapters: Int,
    impChapters: Int,
    progress: Float,
    readiness: SubjectReadiness,
    todayEpoch: Long,
    onClick: () -> Unit
) {
    val accent = Color(subject.colorHex)
    val daysToExam = subject.examDateEpochDay?.let { max(0L, it - todayEpoch) }

    Luxury3DCard(
        isGoldAccent = impChapters > 0,
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.size(10.dp).background(accent, CircleShape))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(subject.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (subject.code.isNotBlank()) {
                            Text(subject.code, style = MaterialTheme.typography.labelSmall)
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Surface(
                            color = if (daysToExam != null) CurveColors.AmberImp.copy(alpha = 0.18f) else CurveColors.SurfaceElevated,
                            shape = RoundedCornerShape(50)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.Event,
                                    contentDescription = null,
                                    tint = if (daysToExam != null) CurveColors.AmberImp else CurveColors.CyanAccent,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = if (daysToExam != null) "Exam in ${daysToExam}d" else "Regular Curve",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (daysToExam != null) CurveColors.AmberImpLight else CurveColors.CyanAccent
                                )
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ExamReadinessRing(
                        scorePercent = readiness.scorePercent,
                        tier = readiness.tier,
                        size = 54.dp,
                        strokeWidth = 5.5.dp
                    )
                    Text("Ready", style = MaterialTheme.typography.labelSmall)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "$studiedChapters / $totalChapters studied · Cov ${readiness.coveragePercent}% · Mem ${readiness.memoryPercent}%",
                    style = MaterialTheme.typography.bodySmall
                )
                if (impChapters > 0) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ImpBadge()
                        Text("$impChapters", style = MaterialTheme.typography.labelSmall, color = CurveColors.AmberImpLight)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accent,
                trackColor = CurveColors.BorderSubtle
            )
        }
    }
}

@Composable
private fun AddSubjectDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, Long) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val palette = listOf(0xFF22D3EE, 0xFFF59E0B, 0xFF34D399, 0xFFA78BFA, 0xFFFB7185, 0xFF60A5FA)
    var selectedColor by remember { mutableStateOf(palette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Engineering Subject") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject Name (e.g. Signals & Systems)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text("Course Code (optional, e.g. EC402)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Accent Color:", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    palette.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .border(
                                    width = if (selectedColor == hex) 3.dp else 0.dp,
                                    color = Color.White,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (name.isNotBlank()) onConfirm(name, code, selectedColor) },
                enabled = name.isNotBlank()
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SyllabusParseReviewDialog(
    parseResult: SyllabusParseResult,
    onDismiss: () -> Unit,
    onConfirmImport: (List<ParsedSyllabusSubject>) -> Unit
) {
    val editableSubjects = remember(parseResult) {
        mutableStateListOf<ParsedSyllabusSubject>().apply {
            addAll(parseResult.subjects)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Review AI Weightage-Sorted Syllabus") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = CurveColors.SurfaceElevated,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "${parseResult.note} (${parseResult.subjects.sumOf { it.chapters.size }} chapters)",
                        style = MaterialTheme.typography.bodySmall,
                        color = CurveColors.CyanAccent,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                editableSubjects.forEachIndexed { subjIdx, subj ->
                    Text(
                        text = subj.subjectName,
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                    subj.chapters.forEachIndexed { chIdx, ch ->
                        Surface(
                            color = CurveColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${ch.unitName} · Weight ${ch.weightageScore}% · ${ch.estimatedHours}h · ${ch.weightageReason}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        val updatedChapters = subj.chapters.toMutableList().apply { removeAt(chIdx) }
                                        editableSubjects[subjIdx] = subj.copy(chapters = updatedChapters)
                                    }
                                ) {
                                    Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = CurveColors.RedCritical)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nonEmpty = editableSubjects.filter { it.chapters.isNotEmpty() }
                    if (nonEmpty.isNotEmpty()) onConfirmImport(nonEmpty)
                }
            ) {
                Text("Save Chapters")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
