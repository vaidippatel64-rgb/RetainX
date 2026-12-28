package com.curveguard.app.ui.subjects

import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.curveguard.app.ai.SyllabusParseResult
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.ui.components.EditChapterDialog
import com.curveguard.app.ui.components.EditSubjectDialog
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private enum class ChapterFilter(val label: String) {
    ALL("All"),
    IMP_ONLY("🔥 IMP"),
    EXAM_SCOPE("Exam Scope"),
    NOT_STARTED("Not Started"),
    STUDIED("Studied")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubjectDetailScreen(
    subjectId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onOpenChapter: (Long) -> Unit
) {
    val context = LocalContext.current
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val subject by repo.observeSubject(subjectId).collectAsStateWithLifecycle(initialValue = null)
    val chapters by repo.observeChaptersBySubject(subjectId).collectAsStateWithLifecycle(initialValue = emptyList())
    val impQuestions by repo.observeImpQuestionsBySubject(subjectId).collectAsStateWithLifecycle(initialValue = emptyList())
    val pyqDocs by repo.observePyqDocs(subjectId).collectAsStateWithLifecycle(initialValue = emptyList())

    var selectedFilter by remember { mutableStateOf(ChapterFilter.ALL) }
    var showAddChapter by remember { mutableStateOf(false) }
    var showEditSubject by remember { mutableStateOf(false) }
    var editingChapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var isAiBusy by remember { mutableStateOf(false) }
    var aiBanner by remember { mutableStateOf<String?>(null) }
    var pendingSyllabusParse by remember { mutableStateOf<SyllabusParseResult?>(null) }

    val syllabusPdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val subj = subject ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        isAiBusy = true
        aiBanner = "Parsing syllabus PDF for ${subj.name}..."
        scope.launch {
            val settings = container.settingsRepository.getSettings()
            val apiKey = container.settingsRepository.getDecryptedApiKey()
            val res = container.syllabusPdfParser.parseSyllabusPdf(
                context = context,
                pdfUri = uri,
                apiKey = apiKey,
                preferredModel = settings.geminiModelId,
                fallbackSubjectName = subj.name
            )
            isAiBusy = false
            res.onSuccess {
                pendingSyllabusParse = it
                aiBanner = null
            }.onFailure { err ->
                aiBanner = "Syllabus parse failed: ${err.message}"
            }
        }
    }

    val pyqPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        val subj = subject ?: return@rememberLauncherForActivityResult
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        isAiBusy = true
        aiBanner = "Running 80/20 Pareto analysis across ${uris.size} Past Year PDF(s)..."
        scope.launch {
            val settings = container.settingsRepository.getSettings()
            val apiKey = container.settingsRepository.getDecryptedApiKey()
            val res = container.pyq8020Analyzer.analyzePastYearPapers(
                context = context,
                pdfUris = uris,
                subject = subj,
                chapters = chapters,
                apiKey = apiKey,
                preferredModel = settings.geminiModelId
            )
            res.onSuccess { analysis ->
                repo.applyPyqAnalysis(subjectId, analysis)
                aiBanner = "${analysis.summaryNote} Tagged ${analysis.impChapters.size} IMP chapters & ${analysis.impQuestions.size} IMP questions."
            }.onFailure { err ->
                aiBanner = "PYQ analysis failed: ${err.message}"
            }
            isAiBusy = false
        }
    }

    val filteredChapters = remember(chapters, selectedFilter) {
        when (selectedFilter) {
            ChapterFilter.ALL -> chapters
            ChapterFilter.IMP_ONLY -> chapters.filter { it.isImpChapter }
            ChapterFilter.EXAM_SCOPE -> chapters.filter { it.inExamScope }
            ChapterFilter.NOT_STARTED -> chapters.filter { it.status == ChapterStatus.NOT_STARTED }
            ChapterFilter.STUDIED -> chapters.filter { it.status != ChapterStatus.NOT_STARTED }
        }
    }

    val now = System.currentTimeMillis()
    val todayDate = LocalDate.now()

    Scaffold(
        containerColor = CurveColors.BgDark,
        topBar = {
            TopAppBar(
                title = { Text(subject?.name ?: "Subject") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CurveColors.BgDark),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showEditSubject = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Subject", tint = CurveColors.CyanAccent)
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete Subject", tint = CurveColors.RedCritical)
                    }
                }
            )
        }
    ) { innerPadding ->
        val subj = subject
        if (subj == null) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CurveColors.CyanAccent)
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Exam Date & Buffer Card
            item {
                val examDate = subj.examDateEpochDay?.let { LocalDate.ofEpochDay(it) }
                Surface(
                    color = CurveColors.SurfaceCard,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CurveColors.BorderSubtle, RoundedCornerShape(18.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (examDate != null) {
                                        "Exam Mode: ${examDate.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))}"
                                    } else {
                                        "Regular Semester Mode (No Exam Date)"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (examDate != null) CurveColors.AmberImpLight else CurveColors.CyanAccent
                                )
                                Text(
                                    text = if (examDate != null) {
                                        "Compresses curves + protects ${subj.bufferDaysBeforeExam}d final buffer"
                                    } else {
                                        "Set a fixed exam date to auto-build your 0→100 roadmap"
                                    },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            IconButton(
                                onClick = {
                                    val initial = examDate ?: todayDate.plusDays(14)
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d ->
                                            val chosen = LocalDate.of(y, m + 1, d).toEpochDay()
                                            scope.launch {
                                                repo.updateSubjectExamSettings(subj.id, chosen, subj.bufferDaysBeforeExam)
                                            }
                                        },
                                        initial.year,
                                        initial.monthValue - 1,
                                        initial.dayOfMonth
                                    ).show()
                                }
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = "Pick Exam Date", tint = CurveColors.AmberImp)
                            }
                        }

                        if (examDate != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = {
                                        val nextBuf = if (subj.bufferDaysBeforeExam >= 5) 1 else subj.bufferDaysBeforeExam + 1
                                        scope.launch { repo.updateSubjectExamSettings(subj.id, subj.examDateEpochDay, nextBuf) }
                                    },
                                    label = { Text("Buffer: ${subj.bufferDaysBeforeExam}d") }
                                )
                                AssistChip(
                                    onClick = {
                                        scope.launch {
                                            repo.applyExamDateToAllSubjects(subj.examDateEpochDay, subj.bufferDaysBeforeExam)
                                            aiBanner = "Applied exam date to all subjects and rebuilt roadmap."
                                        }
                                    },
                                    label = { Text("Apply Date to All") }
                                )
                                AssistChip(
                                    onClick = {
                                        scope.launch { repo.updateSubjectExamSettings(subj.id, null, subj.bufferDaysBeforeExam) }
                                    },
                                    label = { Text("Clear Date") }
                                )
                            }
                        }
                    }
                }
            }

            // AI Importers Row (Syllabus PDF + Past Year 80/20 PDFs)
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { syllabusPdfPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CurveColors.ObsidianBlack,
                                contentColor = CurveColors.GoldLight
                            )
                        ) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Syllabus PDF", fontWeight = FontWeight.Bold)
                        }

                        Button(
                            onClick = { pyqPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CurveColors.GoldChampagne,
                                contentColor = CurveColors.ObsidianBlack
                            )
                        ) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("PYQ 80/20 PDFs", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = { showAddChapter = true },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Chapter Manually")
                    }
                }
            }

            if (isAiBusy || aiBanner != null) {
                item {
                    Surface(
                        color = CurveColors.SurfaceElevated,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (isAiBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(aiBanner.orEmpty(), style = MaterialTheme.typography.bodySmall, color = CurveColors.CyanAccent)
                        }
                    }
                }
            }

            // PYQ 80/20 IMP Questions Highlight Card (Obsidian & Champagne Gold)
            if (impQuestions.isNotEmpty() || pyqDocs.isNotEmpty()) {
                item {
                    ObsidianGold3DCard {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = CurveColors.GoldLight, modifier = Modifier.size(18.dp))
                                Text(
                                    "80/20 Past Year IMP Questions (${impQuestions.size} from ${pyqDocs.size} paper(s))",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CurveColors.GoldLight
                                )
                            }
                            impQuestions.take(3).forEach { q ->
                                Text(
                                    text = "• [${q.frequencyCount}/${q.totalPapersAnalyzed} papers · ${q.estimatedMarks}M] ${q.questionText}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CurveColors.IvoryOnDark
                                )
                            }
                            if (impQuestions.size > 3) {
                                Text(
                                    text = "Open any IMP chapter below to see all ${impQuestions.size} questions & practice checklist.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CurveColors.GoldLight
                                )
                            }
                        }
                    }
                }
            }

            // Filter Chips
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ChapterFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter },
                            label = { Text(filter.label) }
                        )
                    }
                }
            }

            items(filteredChapters, key = { it.id }) { chapter ->
                ChapterListRow(
                    chapter = chapter,
                    nowMillis = now,
                    onClick = { onOpenChapter(chapter.id) },
                    onEdit = { editingChapter = chapter },
                    onToggleScope = { inScope ->
                        scope.launch { repo.updateChapter(chapter.copy(inExamScope = inScope)) }
                    },
                    onLogStudiedToday = {
                        scope.launch { repo.logChapterStudiedToday(chapter.id) }
                    },
                    onResetStudied = {
                        scope.launch { repo.resetChapterToNotStarted(chapter.id) }
                    }
                )
            }
        }
    }

    if (showAddChapter) {
        AddChapterDialog(
            nextUnitOrder = (chapters.maxOfOrNull { it.unitOrder } ?: 0) + 1,
            onDismiss = { showAddChapter = false },
            onConfirm = { unitName, title, diff, weight, hours, studiedToday ->
                scope.launch {
                    repo.addChapter(
                        subjectId = subjectId,
                        unitName = unitName,
                        unitOrder = chapters.size + 1,
                        title = title,
                        difficulty = diff,
                        weightageScore = weight,
                        estimatedHours = hours,
                        studiedToday = studiedToday
                    )
                    showAddChapter = false
                }
            }
        )
    }

    pendingSyllabusParse?.let { result ->
        SyllabusParseReviewDialog(
            parseResult = result,
            onDismiss = { pendingSyllabusParse = null },
            onConfirmImport = { editedSubjects ->
                scope.launch {
                    repo.importParsedSyllabus(editedSubjects, targetSubjectId = subjectId)
                    pendingSyllabusParse = null
                }
            }
        )
    }

    if (showEditSubject) {
        subject?.let { subj ->
            EditSubjectDialog(
                subject = subj,
                onDismiss = { showEditSubject = false },
                onSave = { name, code, colorHex ->
                    scope.launch {
                        repo.updateSubjectDetails(subj.id, name, code, colorHex)
                        showEditSubject = false
                    }
                }
            )
        }
    }

    editingChapter?.let { chToEdit ->
        EditChapterDialog(
            chapter = chToEdit,
            onDismiss = { editingChapter = null },
            onSave = { updated ->
                scope.launch {
                    repo.updateChapter(updated)
                    editingChapter = null
                }
            }
        )
    }

    if (showDeleteConfirm) {
        val subj = subject
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Subject?") },
            text = { Text("This deletes ${subj?.name} and all its chapters and review history.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            subj?.let { repo.deleteSubject(it) }
                            showDeleteConfirm = false
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CurveColors.RedCritical)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ChapterListRow(
    chapter: ChapterEntity,
    nowMillis: Long,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onToggleScope: (Boolean) -> Unit,
    onLogStudiedToday: () -> Unit,
    onResetStudied: () -> Unit
) {
    val isStudied = chapter.status != ChapterStatus.NOT_STARTED
    val retentionPct = if (isStudied) (ForgettingCurveEngine.currentRetention(chapter, nowMillis) * 100).roundToInt() else 0

    Luxury3DCard(
        isGoldAccent = chapter.isImpChapter,
        onClick = onClick
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(chapter.unitName, style = MaterialTheme.typography.labelSmall, color = CurveColors.CyanAccent)
                    Text("· Wt ${chapter.weightageScore}%", style = MaterialTheme.typography.labelSmall)
                    if (chapter.isImpChapter) ImpBadge()
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Scope", style = MaterialTheme.typography.labelSmall)
                    Spacer(modifier = Modifier.width(4.dp))
                    Switch(
                        checked = chapter.inExamScope,
                        onCheckedChange = onToggleScope
                    )
                }
            }

            Text(chapter.title, style = MaterialTheme.typography.titleMedium)

            if (chapter.impSummary.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(chapter.impSummary, style = MaterialTheme.typography.labelSmall, color = CurveColors.AmberImpLight)
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isStudied) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Memory: $retentionPct% · ${chapter.reviewCount} rev(s)",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (retentionPct < 85) CurveColors.RedCritical else CurveColors.EmeraldMastered
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { (retentionPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (retentionPct < 85) CurveColors.RedCritical else CurveColors.EmeraldMastered,
                            trackColor = CurveColors.BorderSubtle
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AssistChip(
                        onClick = onResetStudied,
                        leadingIcon = { Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(15.dp), tint = CurveColors.AmberImp) },
                        label = { Text("Undo", color = CurveColors.AmberImp) }
                    )
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit chapter", tint = CurveColors.CyanAccent, modifier = Modifier.size(18.dp))
                    }
                } else {
                    Text("Not studied yet · ${chapter.estimatedHours}h", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    AssistChip(
                        onClick = onLogStudiedToday,
                        leadingIcon = { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Studied Today") }
                    )
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit chapter", tint = CurveColors.CyanAccent, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AddChapterDialog(
    nextUnitOrder: Int,
    onDismiss: () -> Unit,
    onConfirm: (String, String, Int, Int, Float, Boolean) -> Unit
) {
    var unitName by remember { mutableStateOf("Unit $nextUnitOrder") }
    var title by remember { mutableStateOf("") }
    var weightageText by remember { mutableStateOf("75") }
    var hoursText by remember { mutableStateOf("2.0") }
    var difficulty by remember { mutableStateOf(2) }
    var studiedToday by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Chapter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = unitName,
                    onValueChange = { unitName = it },
                    label = { Text("Unit Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chapter Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = weightageText,
                        onValueChange = { weightageText = it.filter(Char::isDigit) },
                        label = { Text("Weight %") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = hoursText,
                        onValueChange = { hoursText = it },
                        label = { Text("Est Hrs") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(1 to "Easy", 2 to "Med", 3 to "Hard").forEach { (d, lbl) ->
                        AssistChip(onClick = { difficulty = d }, label = { Text(if (difficulty == d) "✓ $lbl" else lbl) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Studied today (start curve)?", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = studiedToday, onCheckedChange = { studiedToday = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val wt = weightageText.toIntOrNull() ?: 60
                    val hrs = hoursText.toFloatOrNull() ?: 2.0f
                    if (title.isNotBlank()) onConfirm(unitName, title, difficulty, wt, hrs, studiedToday)
                },
                enabled = title.isNotBlank()
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
