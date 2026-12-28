package com.curveguard.app.ui.planner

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.domain.RoadmapResult
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import com.curveguard.app.ui.today.ReplaceOrSwapChapterDialog
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

@Composable
fun PlannerScreen(
    container: AppContainer,
    onOpenChapterDetail: (Long) -> Unit,
    onStartRevisionTimer: (Long) -> Unit,
    onOpenSubjects: () -> Unit
) {
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val subjects by repo.subjectsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapters by repo.chaptersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val allTasks by repo.plannedTasksFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    val todayEpoch = LocalDate.now().toEpochDay()
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val chapterMap = remember(chapters) { chapters.associateBy { it.id } }

    var lastDiagnostics by remember { mutableStateOf<RoadmapResult?>(null) }
    var swapTask by remember { mutableStateOf<PlannedTaskEntity?>(null) }

    val activeExamSubjects = remember(subjects, todayEpoch) {
        subjects.filter { it.examDateEpochDay != null && it.examDateEpochDay >= todayEpoch }
    }
    val inScopeChapters = remember(chapters, activeExamSubjects) {
        val activeIds = activeExamSubjects.map { it.id }.toSet()
        chapters.filter { it.inExamScope && activeIds.contains(it.subjectId) }
    }
    val completedInScope = remember(inScopeChapters) {
        inScopeChapters.count { it.status != ChapterStatus.NOT_STARTED }
    }
    val completionRatio = if (inScopeChapters.isEmpty()) 0f else completedInScope.toFloat() / inScopeChapters.size

    val futureTasksByDay = remember(allTasks, todayEpoch) {
        allTasks
            .filter { it.epochDay >= todayEpoch }
            .groupBy { it.epochDay }
            .toSortedMap()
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
                Text("0→100 Multi-Subject Roadmap", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Simultaneously schedules all exam subjects, 80/20 IMP chapters, and 2-day pre-exam buffers.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            // Master Controls Card
            item {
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
                            Text(
                                text = "Syllabus Coverage: ${(completionRatio * 100).roundToInt()}% ($completedInScope/${inScopeChapters.size})",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "${activeExamSubjects.size} Exam(s)",
                                style = MaterialTheme.typography.labelLarge,
                                color = CurveColors.AmberImp
                            )
                        }
                        LinearProgressIndicator(
                            progress = { completionRatio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = CurveColors.CyanAccent,
                            trackColor = CurveColors.BorderSubtle
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("80/20 Survival Mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Front-load high-yield IMP chapters first", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = settings.survivalMode8020,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        container.settingsRepository.setSurvivalMode8020(enabled)
                                        lastDiagnostics = repo.regenerateExamRoadmap()
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Low-Energy / Tired Today", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Lighten today to quick revisions + Easy chapters only", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = settings.lowEnergyEpochDay == todayEpoch,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        lastDiagnostics = repo.toggleLowEnergyToday(enabled)
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Daily Goal: ${"%.1f".format(settings.dailyStudyHoursTarget)}h",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setDailyStudyHoursTarget(settings.dailyStudyHoursTarget - 0.5f)
                                        lastDiagnostics = repo.regenerateExamRoadmap()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text("-0.5h") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setDailyStudyHoursTarget(settings.dailyStudyHoursTarget + 0.5f)
                                        lastDiagnostics = repo.regenerateExamRoadmap()
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) { Text("+0.5h") }
                        }

                        Button(
                            onClick = {
                                scope.launch { lastDiagnostics = repo.regenerateExamRoadmap() }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CurveColors.ObsidianBlack,
                                contentColor = CurveColors.GoldLight
                            )
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Generate / Rebalance 0→100 Roadmap", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Feasibility Diagnostic Banner if tight
            lastDiagnostics?.let { diag ->
                if (diag.isTight) {
                    item {
                        ObsidianGold3DCard {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Warning, contentDescription = null, tint = CurveColors.GoldLight)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Tight Exam Timeline", style = MaterialTheme.typography.titleMedium, color = CurveColors.GoldLight)
                                    Text(
                                        "${diag.unscheduledChaptersCount} chapter(s) couldn't fit at ${"%.1f".format(settings.dailyStudyHoursTarget)}h/day. Recommended: ${"%.1f".format(diag.recommendedDailyHours)}h/day or enable 80/20 Survival Mode.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CurveColors.IvoryOnDark
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Temporarily Paused Subjects Banner with 1-tap Resume
            val activePaused = SettingsRepository.parseSubjectPauses(settings.subjectPauseMapCsv)
                .filterValues { it > todayEpoch }
            if (activePaused.isNotEmpty()) {
                item {
                    Luxury3DCard(isGoldAccent = true) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Temporarily Paused Subjects", style = MaterialTheme.typography.titleMedium, color = CurveColors.GoldDeep)
                                OutlinedButton(
                                    onClick = { scope.launch { lastDiagnostics = repo.resumeSubjects(emptyList()) } },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                ) { Text("Resume All", style = MaterialTheme.typography.labelSmall) }
                            }
                            activePaused.forEach { (subjId, resumeDay) ->
                                val subjName = subjectMap[subjId]?.name ?: "Subject #$subjId"
                                val resumeLabel = LocalDate.ofEpochDay(resumeDay).format(DateTimeFormatter.ofPattern("EEE dd MMM"))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(subjName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text("Paused until $resumeLabel (${resumeDay - todayEpoch}d left)", style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
                                    }
                                    OutlinedButton(
                                        onClick = { scope.launch { lastDiagnostics = repo.resumeSubjects(listOf(subjId)) } },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Resume", style = MaterialTheme.typography.labelSmall) }
                                }
                            }
                        }
                    }
                }
            }

            if (activeExamSubjects.isEmpty()) {
                item {
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CurveColors.AmberImp)
                            Text("No Fixed Exam Dates Set Yet", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Go to Subjects, open any subject (or import your syllabus PDF), and set your exam date. CurveGuard will instantly build your day-by-day 0→100 roadmap across all subjects!",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = onOpenSubjects, shape = RoundedCornerShape(12.dp)) {
                                Text("Open Subjects")
                            }
                        }
                    }
                }
            } else if (futureTasksByDay.isEmpty()) {
                item {
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Tap \"Generate / Rebalance 0→100 Roadmap\" above to compute your daily schedule!",
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            } else {
                futureTasksByDay.forEach { (epochDay, dayTasks) ->
                    val date = LocalDate.ofEpochDay(epochDay)
                    val dateLabel = when (epochDay) {
                        todayEpoch -> "TODAY · ${date.format(DateTimeFormatter.ofPattern("EEE dd MMM"))}"
                        todayEpoch + 1L -> "TOMORROW · ${date.format(DateTimeFormatter.ofPattern("EEE dd MMM"))}"
                        else -> date.format(DateTimeFormatter.ofPattern("EEE, dd MMM"))
                    }
                    val isImpDay = dayTasks.any { it.isImpTask }
                    val hasBuffer = dayTasks.any { it.taskType == PlannedTaskType.FINAL_BUFFER }
                    val totalHrs = dayTasks.sumOf { it.allocatedHours.toDouble() }

                    item(key = "header_$epochDay") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = dateLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (epochDay == todayEpoch) CurveColors.GoldDeep else CurveColors.TextPrimary
                                )
                                if (isImpDay) {
                                    Surface(
                                        color = Color(0xFFF6E7BE),
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            "★ IMP DAY",
                                            color = CurveColors.GoldDeep,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                if (hasBuffer) {
                                    Surface(
                                        color = CurveColors.ObsidianBlack,
                                        shape = RoundedCornerShape(50)
                                    ) {
                                        Text(
                                            "BUFFER",
                                            color = CurveColors.GoldLight,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                            Text("${"%.1f".format(totalHrs)}h", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    items(dayTasks, key = { it.id }) { task ->
                        val ch = chapterMap[task.chapterId]
                        val subj = subjectMap[task.subjectId]
                        val accent = subj?.let { Color(it.colorHex) } ?: CurveColors.CyanAccent
                        if (ch != null) {
                            Luxury3DCard(
                                isGoldAccent = task.isImpTask && !task.isCompleted,
                                onClick = { onOpenChapterDetail(ch.id) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(modifier = Modifier.size(9.dp).background(accent, CircleShape))
                                        Text(
                                            text = subj?.name ?: "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CurveColors.GoldDeep,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            color = CurveColors.SurfaceElevated,
                                            shape = RoundedCornerShape(50)
                                        ) {
                                            Text(
                                                text = task.taskType.replace('_', ' '),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (task.isImpTask) ImpBadge()
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "${"%.1f".format(task.allocatedHours)}h",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CurveColors.TextMuted,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }

                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = if (task.isCompleted) CurveColors.TextMuted else CurveColors.TextPrimary
                                    )

                                    if (task.swapNote.isNotEmpty()) {
                                        Text(
                                            text = "Swapped: ${task.swapNote}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CurveColors.GoldDeep,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (!task.isCompleted) {
                                            OutlinedButton(
                                                onClick = { swapTask = task },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Rounded.SwapHoriz, contentDescription = "Replace or Swap", modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Replace", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                            }
                                            Spacer(modifier = Modifier.weight(1f))
                                            Button(
                                                onClick = { onStartRevisionTimer(ch.id) },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = CurveColors.ObsidianBlack,
                                                    contentColor = CurveColors.GoldLight
                                                )
                                            ) {
                                                Text("Go", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                            }
                                        } else {
                                            Icon(Icons.Rounded.Check, contentDescription = "Done", tint = CurveColors.EmeraldMastered)
                                            Text("Completed", style = MaterialTheme.typography.labelSmall, color = CurveColors.EmeraldMastered, fontWeight = FontWeight.SemiBold)
                                            Spacer(modifier = Modifier.weight(1f))
                                            OutlinedButton(
                                                onClick = { scope.launch { repo.unmarkPlannedTaskCompleted(task.id) } },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo completed", tint = CurveColors.GoldDeep, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Undo", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    swapTask?.let { target ->
        val dayTasks = futureTasksByDay[target.epochDay].orEmpty()
        ReplaceOrSwapChapterDialog(
            container = container,
            task = target,
            currentChapterTitle = chapterMap[target.chapterId]?.title ?: "Chapter",
            subjects = subjects,
            chapters = chapters,
            sameDayTasks = dayTasks,
            onDismiss = { swapTask = null },
            onConfirmReplace = { replacementId, reason, markDone, markEasy ->
                scope.launch {
                    repo.replaceTaskWithChapterAndRearrange(
                        targetTaskId = target.id,
                        replacementChapterId = replacementId,
                        markOriginalDone = markDone,
                        markOriginalEasy = markEasy,
                        note = reason
                    )
                    swapTask = null
                }
            },
            onCreateNewAndReplace = { subjectId, newTitle, note ->
                scope.launch {
                    val createdId = repo.addChapter(
                        subjectId = subjectId,
                        unitName = "Unit ${chapters.count { it.subjectId == subjectId } + 1}",
                        unitOrder = chapters.count { it.subjectId == subjectId } + 1,
                        title = newTitle,
                        studiedToday = false
                    )
                    repo.replaceTaskWithChapterAndRearrange(
                        targetTaskId = target.id,
                        replacementChapterId = createdId,
                        markOriginalDone = false,
                        markOriginalEasy = false,
                        note = note
                    )
                    swapTask = null
                }
            }
        )
    }
}
