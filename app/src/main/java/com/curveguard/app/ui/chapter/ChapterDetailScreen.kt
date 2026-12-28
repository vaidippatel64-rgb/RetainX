package com.curveguard.app.ui.chapter

import android.app.DatePickerDialog
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.ui.components.EditChapterDialog
import com.curveguard.app.ui.components.ForgettingCurveChart
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChapterDetailScreen(
    chapterId: Long,
    container: AppContainer,
    onBack: () -> Unit,
    onStartRevisionTimer: (Long) -> Unit
) {
    val context = LocalContext.current
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val chapter by repo.observeChapter(chapterId).collectAsStateWithLifecycle(initialValue = null)
    val logs by repo.observeReviewLogs(chapterId).collectAsStateWithLifecycle(initialValue = emptyList())
    val impQuestions by repo.observeImpQuestionsByChapter(chapterId).collectAsStateWithLifecycle(initialValue = emptyList())

    val ch = chapter
    val subject by repo.observeSubject(ch?.subjectId ?: -1L).collectAsStateWithLifecycle(initialValue = null)

    var notesDraft by remember(ch?.id) { mutableStateOf(ch?.quickNotes.orEmpty()) }
    LaunchedEffect(ch?.quickNotes) {
        if (ch != null && notesDraft.isEmpty() && ch.quickNotes.isNotEmpty()) {
            notesDraft = ch.quickNotes
        }
    }

    var previewPhotoPath by remember { mutableStateOf<String?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showEditChapter by remember { mutableStateOf(false) }
    var showAddImpQuestion by remember { mutableStateOf(false) }

    val attachmentPaths = remember(ch?.attachmentUrisJson) {
        runCatching { Json.decodeFromString<List<String>>(ch?.attachmentUrisJson ?: "[]") }.getOrDefault(emptyList())
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val current = chapter ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val savedPath = copyAttachmentToAppDir(context, uri)
            if (savedPath != null) {
                val updated = (attachmentPaths + savedPath).distinct()
                repo.updateChapter(current.copy(attachmentUrisJson = Json.encodeToString(updated)))
            }
        }
    }

    Scaffold(
        containerColor = CurveColors.BgDark,
        topBar = {
            TopAppBar(
                title = { Text(subject?.name ?: "Chapter") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CurveColors.BgDark),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showEditChapter = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Edit Chapter", tint = CurveColors.CyanAccent)
                    }
                    IconButton(onClick = { showDeleteConfirm = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CurveColors.RedCritical)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (ch == null) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = CurveColors.CyanAccent)
            }
            return@Scaffold
        }

        val now = System.currentTimeMillis()
        val curveData = remember(ch, logs, now) {
            ForgettingCurveEngine.buildCurveSeries(ch, logs, now)
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Chapter Header
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(ch.unitName, style = MaterialTheme.typography.labelLarge, color = CurveColors.CyanAccent)
                        Text("· Weight ${ch.weightageScore}%", style = MaterialTheme.typography.labelSmall)
                        if (ch.isImpChapter) ImpBadge()
                    }
                    Text(ch.title, style = MaterialTheme.typography.headlineSmall)
                    if (ch.impSummary.isNotBlank()) {
                        Text(ch.impSummary, style = MaterialTheme.typography.bodySmall, color = CurveColors.AmberImpLight)
                    }
                }
            }

            // Primary Action Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { onStartRevisionTimer(ch.id) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CurveColors.ObsidianBlack,
                            contentColor = CurveColors.GoldLight
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Start Revision Timer", fontWeight = FontWeight.Bold)
                    }

                    if (ch.status == ChapterStatus.NOT_STARTED) {
                        OutlinedButton(
                            onClick = { scope.launch { repo.logChapterStudiedToday(ch.id) } },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Studied Today")
                        }
                    }
                }
            }

            // Interactive Forgetting Curve Graph
            item {
                ForgettingCurveChart(
                    curveData = curveData,
                    isImpChapter = ch.isImpChapter,
                    isNotStarted = ch.status == ChapterStatus.NOT_STARTED
                )
            }

            // Controls Card (Status + Next Review Date + IMP flag + Exam Scope + Difficulty)
            item {
                val nextDateText = ch.nextReviewMillis?.let {
                    Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
                        .toLocalDate().format(DateTimeFormatter.ofPattern("EEE, dd MMM"))
                } ?: "Not scheduled"

                Luxury3DCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Study Status (Tap to fix accidental ticks):", style = MaterialTheme.typography.labelSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                ChapterStatus.NOT_STARTED to "Not Started",
                                ChapterStatus.STUDIED to "Studied",
                                ChapterStatus.MASTERED to "Mastered"
                            ).forEach { (statusVal, label) ->
                                AssistChip(
                                    onClick = { scope.launch { repo.setChapterStatus(ch.id, statusVal) } },
                                    label = { Text(if (ch.status == statusVal) "✓ $label" else label) }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Next Revision Date", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(nextDateText, style = MaterialTheme.typography.labelSmall, color = CurveColors.CyanAccent)
                            }
                            OutlinedButton(
                                onClick = {
                                    val base = ch.nextReviewMillis?.let {
                                        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                                    } ?: LocalDate.now().plusDays(1)
                                    DatePickerDialog(
                                        context,
                                        { _, y, m, d ->
                                            val chosen = LocalDate.of(y, m + 1, d).toEpochDay()
                                            scope.launch { repo.updateChapterNextReviewDate(ch.id, chosen) }
                                        },
                                        base.year,
                                        base.monthValue - 1,
                                        base.dayOfMonth
                                    ).show()
                                }
                            ) {
                                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Change Date")
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("80/20 High-Yield IMP Chapter", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Tightens forgetting threshold to 92%", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = ch.isImpChapter,
                                onCheckedChange = { imp ->
                                    scope.launch { repo.updateChapter(ch.copy(isImpChapter = imp)) }
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Include in Upcoming Exam Scope", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = ch.inExamScope,
                                onCheckedChange = { scopeVal ->
                                    scope.launch { repo.updateChapter(ch.copy(inExamScope = scopeVal)) }
                                }
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Difficulty:", style = MaterialTheme.typography.bodySmall)
                            listOf(1 to "Easy", 2 to "Med", 3 to "Hard").forEach { (d, lbl) ->
                                AssistChip(
                                    onClick = { scope.launch { repo.updateChapter(ch.copy(difficulty = d)) } },
                                    label = { Text(if (ch.difficulty == d) "✓ $lbl" else lbl) }
                                )
                            }
                        }
                    }
                }
            }

            // PYQ 80/20 IMP Questions for this Chapter (editable)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = CurveColors.AmberImp, modifier = Modifier.size(18.dp))
                        Text("80/20 IMP Questions (${impQuestions.size})", style = MaterialTheme.typography.titleMedium, color = CurveColors.AmberImpLight)
                    }
                    TextButton(onClick = { showAddImpQuestion = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add Question")
                    }
                }
            }
            if (impQuestions.isNotEmpty()) {
                items(impQuestions, key = { "q_${it.id}" }) { q ->
                    Luxury3DCard(isGoldAccent = true) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = q.isPracticed,
                                onCheckedChange = { scope.launch { repo.toggleImpQuestionPracticed(q) } }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(q.questionText, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    "Asked ${q.frequencyCount}/${q.totalPapersAnalyzed} papers (${q.yearsAsked}) · ${q.estimatedMarks}M",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CurveColors.GoldDeep
                                )
                            }
                            IconButton(onClick = { scope.launch { repo.deleteImpQuestion(q.id) } }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete question", tint = CurveColors.RedCritical, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // Quick Notes & Formula Sheet Photos
            item {
                Surface(
                    color = CurveColors.SurfaceCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Key Formulas & Revision Notes", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = notesDraft,
                            onValueChange = { notesDraft = it },
                            placeholder = { Text("Write key formulas, theorems, or shortcuts to review during your 10-min timer...") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            ) {
                                Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Attach Formula Photo")
                            }
                            Button(
                                onClick = { scope.launch { repo.updateChapter(ch.copy(quickNotes = notesDraft)) } }
                            ) {
                                Text("Save Notes")
                            }
                        }

                        if (attachmentPaths.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                attachmentPaths.forEach { path ->
                                    val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                                    if (bmp != null) {
                                        Box(modifier = Modifier.size(88.dp)) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = "Formula sheet",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .clickable { previewPhotoPath = path }
                                            )
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        val next = attachmentPaths.filterNot { it == path }
                                                        repo.updateChapter(ch.copy(attachmentUrisJson = Json.encodeToString(next)))
                                                    }
                                                },
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .size(24.dp)
                                                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                                            ) {
                                                Icon(Icons.Rounded.Close, contentDescription = "Remove", tint = Color.White, modifier = Modifier.size(14.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Revision History
            if (logs.isNotEmpty()) {
                item {
                    Text("Revision History (${logs.size})", style = MaterialTheme.typography.titleMedium)
                }
                items(logs.reversed(), key = { "log_${it.id}" }) { log ->
                    val dateStr = Instant.ofEpochMilli(log.reviewedAtMillis)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("dd MMM, hh:mm a"))
                    val ratingLabel = when (log.recallRating) {
                        1 -> "Forgot"
                        2 -> "Hard"
                        4 -> "Easy"
                        else -> "Good"
                    }
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("$ratingLabel · ${log.durationMinutes}m", style = MaterialTheme.typography.bodyMedium)
                                Text("$dateStr · S=${"%.1f".format(log.stabilityAfter)}d", style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { scope.launch { repo.deleteReviewLog(log.id, ch.id) } }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete log", tint = CurveColors.RedCritical, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }
    }

    previewPhotoPath?.let { path ->
        val bmp = remember(path) { BitmapFactory.decodeFile(path) }
        if (bmp != null) {
            Dialog(onDismissRequest = { previewPhotoPath = null }) {
                Surface(color = Color.Black, shape = RoundedCornerShape(16.dp)) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Formula Photo",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { previewPhotoPath = null }
                            .padding(8.dp)
                    )
                }
            }
        }
    }

    if (showEditChapter && ch != null) {
        EditChapterDialog(
            chapter = ch,
            onDismiss = { showEditChapter = false },
            onSave = { updated ->
                scope.launch {
                    repo.updateChapter(updated)
                    showEditChapter = false
                }
            }
        )
    }

    if (showAddImpQuestion && ch != null) {
        var qText by remember { mutableStateOf("") }
        var qMarks by remember { mutableStateOf("10") }
        AlertDialog(
            onDismissRequest = { showAddImpQuestion = false },
            title = { Text("Add IMP Question") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = qText,
                        onValueChange = { qText = it },
                        label = { Text("Question text") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = qMarks,
                        onValueChange = { qMarks = it.filter(Char::isDigit) },
                        label = { Text("Marks") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repo.addManualImpQuestion(
                                subjectId = ch.subjectId,
                                chapterId = ch.id,
                                questionText = qText,
                                estimatedMarks = qMarks.toIntOrNull() ?: 10
                            )
                            showAddImpQuestion = false
                        }
                    },
                    enabled = qText.isNotBlank()
                ) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { showAddImpQuestion = false }) { Text("Cancel") }
            }
        )
    }

    if (showDeleteConfirm && ch != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Chapter?") },
            text = { Text("Delete ${ch.title} permanently?") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            repo.deleteChapter(ch)
                            showDeleteConfirm = false
                            onBack()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CurveColors.RedCritical)
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } }
        )
    }
}

private suspend fun copyAttachmentToAppDir(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.filesDir, "attachments").apply { mkdirs() }
        val file = File(dir, "formula_${System.currentTimeMillis()}.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        } ?: return@withContext null
        file.absolutePath
    }.getOrNull()
}
