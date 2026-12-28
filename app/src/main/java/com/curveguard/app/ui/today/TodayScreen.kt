package com.curveguard.app.ui.today

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AssignmentLate
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.BuildConfig
import com.curveguard.app.ai.ChapterFuzzyMatcher
import com.curveguard.app.ai.StudySnapshot
import com.curveguard.app.data.local.AcademicDeadlineEntity
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.DeadlineCategory
import com.curveguard.app.data.local.PlannedTaskEntity
import com.curveguard.app.data.local.PlannedTaskType
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.domain.ExamReadinessCalculator
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.domain.HourSlotStatus
import com.curveguard.app.domain.QuietHoursEngine
import com.curveguard.app.overlay.AiQuickSheetActivity
import com.curveguard.app.sync.AppUpdateInfo
import com.curveguard.app.ui.components.ExamReadinessRing
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.components.PermissionHelper
import com.curveguard.app.ui.theme.CurveColors
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
fun TodayScreen(
    container: AppContainer,
    onOpenChapterDetail: (Long) -> Unit,
    onStartRevisionTimer: (Long) -> Unit,
    onOpenReliabilitySetup: () -> Unit,
    onOpenRoadmap: () -> Unit,
    onOpenSubjects: () -> Unit = {},
    onOpenVault: () -> Unit = {}
) {
    val context = LocalContext.current
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val subjects by repo.subjectsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapters by repo.chaptersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val allTasks by repo.plannedTasksFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val weeklySlots by repo.weeklyQuietFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val dailyOverrides by repo.dailyOverridesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val deadlines by repo.deadlinesFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    val now = System.currentTimeMillis()
    val todayEpoch = LocalDate.now().toEpochDay()
    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }

    val daySlots = remember(todayEpoch, weeklySlots, dailyOverrides) {
        QuietHoursEngine.getEffectiveDaySlots(todayEpoch, weeklySlots, dailyOverrides)
    }
    val windowStatus = remember(now, weeklySlots, dailyOverrides, settings.muteUntilEpochMillis) {
        QuietHoursEngine.describeCurrentWindow(
            nowMillis = now,
            weeklySlots = weeklySlots,
            dailyOverrides = dailyOverrides,
            muteUntilEpochMillis = settings.muteUntilEpochMillis
        )
    }

    val overdueChapters = remember(chapters, now) {
        chapters.filter { ForgettingCurveEngine.isOverdue(it, now) }
            .sortedWith(
                compareByDescending<ChapterEntity> { it.isImpChapter }
                    .thenBy { ForgettingCurveEngine.currentRetention(it, now) }
            )
    }

    val todayTasks = remember(allTasks, todayEpoch) {
        allTasks.filter { it.epochDay == todayEpoch }
    }
    val pendingTodayTasks = remember(todayTasks) {
        todayTasks.filter { !it.isCompleted }
    }

    val isImpDay = remember(overdueChapters, pendingTodayTasks) {
        overdueChapters.any { it.isImpChapter } || pendingTodayTasks.any { it.isImpTask }
    }

    val permState = remember(now) { PermissionHelper.inspect(context) }

    val coachNudge = remember(subjects, chapters, todayTasks, windowStatus) {
        container.coachAgent.buildLocalProactiveNudge(
            StudySnapshot(
                todayEpochDay = todayEpoch,
                nowMillis = now,
                freeHoursRemainingToday = windowStatus.freeHoursRemainingToday,
                isQuietNow = windowStatus.isQuietNow,
                subjects = subjects,
                chapters = chapters,
                todayTasks = todayTasks,
                impQuestions = emptyList()
            )
        )
    }

    var hoursExpanded by remember { mutableStateOf(false) }
    var showQuickLogDialog by remember { mutableStateOf(false) }
    var showAddDeadlineDialog by remember { mutableStateOf(false) }
    var swapDialogTask by remember { mutableStateOf<PlannedTaskEntity?>(null) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateDismissed by remember { mutableStateOf(false) }
    val lowEnergyToday = settings.lowEnergyEpochDay == todayEpoch

    val overallReadiness = remember(subjects, chapters, now) {
        ExamReadinessCalculator.computeOverallReadiness(subjects, chapters, now)
    }

    LaunchedEffect(Unit) {
        container.appUpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
            .onSuccess { upd -> availableUpdate = upd }
    }

    Scaffold(
        containerColor = CurveColors.CreamCanvas,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showQuickLogDialog = true },
                containerColor = CurveColors.ObsidianBlack,
                contentColor = CurveColors.GoldLight,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Log Studied", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. GitHub Releases In-App Update Banner
            val upd = availableUpdate
            if (upd != null && !updateDismissed) {
                item {
                    Luxury3DCard(isGoldAccent = true) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CurveColors.GoldDeep)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "RetainX v${upd.latestVersion} available",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    "Tap Download to grab the latest APK from GitHub Releases.",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            TextButton(onClick = { updateDismissed = true }) {
                                Text("Later")
                            }
                            Button(
                                onClick = {
                                    runCatching {
                                        val url = upd.apkDownloadUrl ?: upd.releaseUrl
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CurveColors.ObsidianBlack,
                                    contentColor = CurveColors.GoldLight
                                )
                            ) {
                                Text("Download")
                            }
                        }
                    }
                }
            }

            // 1. Pinned Interactive Today's Hours & Live Quiet Bar
            item {
                TodayHoursBar(
                    statusLabel = windowStatus.summaryLabel,
                    isQuietNow = windowStatus.isQuietNow,
                    isMuted = windowStatus.isMutedTemporarily,
                    freeHoursRemaining = windowStatus.freeHoursRemainingToday,
                    expanded = hoursExpanded,
                    daySlots = daySlots,
                    onToggleExpand = { hoursExpanded = !hoursExpanded },
                    onMuteMinutes = { mins -> scope.launch { repo.muteTemporarily(mins) } },
                    onClearMute = { scope.launch { repo.clearTemporaryMute() } },
                    onToggleHour = { hour, makeQuiet ->
                        scope.launch { repo.toggleTodayHourQuiet(todayEpoch, hour, makeQuiet) }
                    },
                    onResetTodayOverrides = {
                        scope.launch { repo.clearTodayOverrides(todayEpoch) }
                    }
                )
            }

            // 1b. Compact Exam Readiness Summary Card
            if (subjects.isNotEmpty()) {
                item {
                    Luxury3DCard(
                        isGoldAccent = true,
                        onClick = onOpenSubjects
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ExamReadinessRing(
                                scorePercent = overallReadiness.scorePercent,
                                tier = overallReadiness.tier,
                                size = 48.dp,
                                strokeWidth = 5.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Exam Readiness: ${overallReadiness.scorePercent}%",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                val detail = overallReadiness.lowestSubjectName?.let { lowest ->
                                    "Needs focus: $lowest (${overallReadiness.lowestSubjectScore}%) · ${overallReadiness.totalOverdueCount} due"
                                } ?: "${overallReadiness.totalOverdueCount} overdue across subjects"
                                Text(
                                    detail,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text("View →", color = CurveColors.GoldDeep, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 2. Vivo / Android 15 Reliability Banner
            if (!permState.allCriticalGranted) {
                item {
                    Luxury3DCard(
                        isGoldAccent = true,
                        onClick = onOpenReliabilitySetup
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Rounded.Warning, contentDescription = null, tint = CurveColors.GoldDeep)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Finish Level 3 Alarm & Overlay Setup",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CurveColors.TextPrimary
                                )
                                Text(
                                    "Grant lock-screen alarm & floating overlay permissions for Vivo Android 15.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text("Fix →", color = CurveColors.GoldDeep, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // 3. ★ IMP DAY + Mini AI Monitor Insight Card (3D Obsidian & Champagne Gold)
            item {
                ObsidianGold3DCard(
                    onClick = {
                        context.startActivity(Intent(context, AiQuickSheetActivity::class.java))
                    }
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(
                                    Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = CurveColors.GoldLight,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = if (isImpDay) "★ IMP DAY · RetainX AI" else "RetainX AI Monitor",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = CurveColors.GoldLight
                                )
                            }
                            Text(
                                text = "Ask AI →",
                                style = MaterialTheme.typography.labelSmall,
                                color = CurveColors.GoldLight
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = coachNudge,
                            style = MaterialTheme.typography.bodyMedium,
                            color = CurveColors.IvoryOnDark
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        AssistChip(
                            onClick = { scope.launch { repo.toggleLowEnergyToday(!lowEnergyToday) } },
                            label = {
                                Text(
                                    if (lowEnergyToday) "😴 Tired Day Mode ON (Tap to Restore)"
                                    else "😴 Tired / Low-Energy Today? Lighten Plan",
                                    color = if (lowEnergyToday) CurveColors.ObsidianBlack else CurveColors.GoldLight,
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    tint = if (lowEnergyToday) CurveColors.ObsidianBlack else CurveColors.GoldLight
                                )
                            },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (lowEnergyToday) CurveColors.GoldLight else Color(0x26E7CC80)
                            )
                        )
                    }
                }
            }

            if (subjects.isEmpty() && chapters.isEmpty()) {
                item {
                    Luxury3DCard(isGoldAccent = true) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Welcome to RetainX — Fresh Setup", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Start your personal forgetting-curve countdown by adding your Syllabus / PYQ PDFs or logging any chapter you finished today in Vault.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = onOpenSubjects,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CurveColors.ObsidianBlack,
                                        contentColor = CurveColors.GoldLight
                                    )
                                ) { Text("Add Subjects / PDF") }
                                OutlinedButton(
                                    onClick = onOpenVault,
                                    modifier = Modifier.weight(1f)
                                ) { Text("Open Vault Log") }
                            }
                        }
                    }
                }
            }

            // 3b. Labs, Vivas & Assignment Deadlines Card
            item {
                Luxury3DCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.AssignmentLate, contentDescription = null, tint = CurveColors.GoldDeep)
                                Text("Labs, Vivas & Assignments (${deadlines.count { !it.isCompleted }})", style = MaterialTheme.typography.titleMedium)
                            }
                            TextButton(onClick = { showAddDeadlineDialog = true }) {
                                Text("+ Add", color = CurveColors.GoldDeep, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (deadlines.isEmpty()) {
                            Text(
                                "Add upcoming practicals, vivas, or assignments so the roadmap reserves prep time automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = CurveColors.TextMuted
                            )
                        } else {
                            deadlines.take(4).forEach { dl ->
                                val diffDays = dl.dueEpochDay - todayEpoch
                                val dueBadge = when {
                                    dl.isCompleted -> "Done"
                                    diffDays < 0 -> "${-diffDays}d overdue"
                                    diffDays == 0L -> "Due Today"
                                    diffDays == 1L -> "Tomorrow"
                                    else -> "In ${diffDays}d"
                                }
                                Surface(
                                    color = CurveColors.SurfaceElevated,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = dl.isCompleted,
                                            onCheckedChange = { scope.launch { repo.toggleAcademicDeadlineCompleted(dl.id) } }
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(dl.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                            Text("${dl.category} · $dueBadge · ${dl.estimatedPrepHours}h prep", style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
                                        }
                                        IconButton(onClick = { scope.launch { repo.deleteAcademicDeadline(dl.id) } }) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Delete deadline", tint = CurveColors.TextMuted)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Overdue Forgetting-Curve Revisions
            if (overdueChapters.isNotEmpty()) {
                item {
                    Text(
                        text = "DUE FORGETTING-CURVE REVISIONS (${overdueChapters.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = CurveColors.RedCritical
                    )
                }
                items(overdueChapters, key = { "overdue_${it.id}" }) { ch ->
                    val subj = subjectMap[ch.subjectId]
                    val pct = (ForgettingCurveEngine.currentRetention(ch, now) * 100).roundToInt()
                    ChapterDueCard(
                        chapter = ch,
                        subject = subj,
                        retentionPct = pct,
                        isOverdue = true,
                        onStartRevision = { onStartRevisionTimer(ch.id) },
                        onOpenDetail = { onOpenChapterDetail(ch.id) }
                    )
                }
            }

            // 5. Today's 0->100 Exam Roadmap Tasks
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "TODAY'S 0→100 ROADMAP (${pendingTodayTasks.size})",
                        style = MaterialTheme.typography.labelLarge,
                        color = CurveColors.CyanAccent
                    )
                    if (subjects.any { it.examDateEpochDay != null }) {
                        Text(
                            text = "Full Roadmap →",
                            style = MaterialTheme.typography.labelSmall,
                            color = CurveColors.CyanAccent,
                            modifier = Modifier.clickable(onClick = onOpenRoadmap)
                        )
                    }
                }
            }

            if (todayTasks.isEmpty()) {
                item {
                    Surface(
                        color = CurveColors.SurfaceCard,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                "No roadmap chapters scheduled for today yet.",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                "Tap \"Log Studied\" below to record a chapter right away, or set an Exam Date on a Subject to build your 0→100 roadmap.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else {
                items(todayTasks, key = { "task_${it.id}" }) { task ->
                    val ch = chapters.firstOrNull { it.id == task.chapterId }
                    val subj = subjectMap[task.subjectId]
                    if (ch != null) {
                        PlannedTaskTodayCard(
                            task = task,
                            chapter = ch,
                            subject = subj,
                            onStartRevision = { onStartRevisionTimer(ch.id) },
                            onMarkDone = { scope.launch { repo.markPlannedTaskCompleted(task.id) } },
                            onUndoDone = { scope.launch { repo.unmarkPlannedTaskCompleted(task.id) } },
                            onRequestSwap = { swapDialogTask = task },
                            onOpenDetail = { onOpenChapterDetail(ch.id) }
                        )
                    }
                }
            }
        }
    }

    if (showQuickLogDialog) {
        QuickLogStudiedDialog(
            subjects = subjects,
            chapters = chapters,
            onDismiss = { showQuickLogDialog = false },
            onLogExisting = { chapterId ->
                scope.launch {
                    repo.logChapterStudiedToday(chapterId)
                    showQuickLogDialog = false
                }
            },
            onCreateAndLog = { subjName, chTitle, diff ->
                scope.launch {
                    val subjId = subjects.firstOrNull { it.name.equals(subjName, ignoreCase = true) }?.id
                        ?: repo.addSubject(name = subjName)
                    repo.addChapter(
                        subjectId = subjId,
                        unitName = "Unit 1",
                        unitOrder = 1,
                        title = chTitle,
                        difficulty = diff,
                        studiedToday = true
                    )
                    showQuickLogDialog = false
                }
            }
        )
    }

    if (showAddDeadlineDialog) {
        AddAcademicDeadlineDialog(
            subjects = subjects,
            todayEpoch = todayEpoch,
            onDismiss = { showAddDeadlineDialog = false },
            onSave = { title, cat, subjId, dueEpoch, hrs ->
                scope.launch {
                    repo.addAcademicDeadline(title, cat, subjId, dueEpoch, hrs)
                    showAddDeadlineDialog = false
                }
            }
        )
    }

    swapDialogTask?.let { task ->
        val ch = chapters.firstOrNull { it.id == task.chapterId }
        ReplaceOrSwapChapterDialog(
            container = container,
            task = task,
            currentChapterTitle = ch?.title ?: "Chapter",
            subjects = subjects,
            chapters = chapters,
            sameDayTasks = todayTasks,
            onDismiss = { swapDialogTask = null },
            onConfirmReplace = { replacementId, reason, markDone, markEasy ->
                scope.launch {
                    repo.replaceTaskWithChapterAndRearrange(
                        targetTaskId = task.id,
                        replacementChapterId = replacementId,
                        markOriginalDone = markDone,
                        markOriginalEasy = markEasy,
                        note = reason
                    )
                    swapDialogTask = null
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
                        targetTaskId = task.id,
                        replacementChapterId = createdId,
                        markOriginalDone = false,
                        markOriginalEasy = false,
                        note = note
                    )
                    swapDialogTask = null
                }
            }
        )
    }
}

@Composable
private fun AddAcademicDeadlineDialog(
    subjects: List<SubjectEntity>,
    todayEpoch: Long,
    onDismiss: () -> Unit,
    onSave: (String, String, Long?, Long, Float) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(DeadlineCategory.ASSIGNMENT) }
    var selectedSubjId by remember { mutableStateOf<Long?>(subjects.firstOrNull()?.id) }
    var daysFromToday by remember { mutableIntStateOf(2) }
    var hoursText by remember { mutableStateOf("1.5") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Lab / Viva / Assignment") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title (e.g. BME Steam Lab File)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(DeadlineCategory.LAB, DeadlineCategory.VIVA, DeadlineCategory.ASSIGNMENT, DeadlineCategory.QUIZ).forEach { cat ->
                        AssistChip(
                            onClick = { category = cat },
                            label = { Text(cat) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = if (category == cat) CurveColors.ObsidianBlack else CurveColors.SurfaceElevated,
                                labelColor = if (category == cat) CurveColors.GoldLight else CurveColors.TextPrimary
                            )
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Due in $daysFromToday day(s)", modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { daysFromToday = (daysFromToday - 1).coerceAtLeast(0) }) { Text("-1d") }
                    OutlinedButton(onClick = { daysFromToday += 1 }) { Text("+1d") }
                }
                OutlinedTextField(
                    value = hoursText,
                    onValueChange = { hoursText = it },
                    label = { Text("Prep hours needed (e.g. 1.5)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val hrs = hoursText.toFloatOrNull() ?: 1.5f
                    onSave(title.trim(), category, selectedSubjId, todayEpoch + daysFromToday, hrs)
                },
                enabled = title.isNotBlank()
            ) { Text("Save Deadline") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun TodayHoursBar(
    statusLabel: String,
    isQuietNow: Boolean,
    isMuted: Boolean,
    freeHoursRemaining: Int,
    expanded: Boolean,
    daySlots: List<HourSlotStatus>,
    onToggleExpand: () -> Unit,
    onMuteMinutes: (Int) -> Unit,
    onClearMute: () -> Unit,
    onToggleHour: (Int, Boolean) -> Unit,
    onResetTodayOverrides: () -> Unit
) {
    ObsidianGold3DCard(onClick = onToggleExpand) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        imageVector = if (isQuietNow) Icons.Rounded.NotificationsOff else Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = CurveColors.GoldLight,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = CurveColors.IvoryOnDark
                        )
                        Text(
                            text = "$freeHoursRemaining free study hr(s) left today · Tap to adjust hourly",
                            style = MaterialTheme.typography.bodySmall,
                            color = CurveColors.IvoryOnDark.copy(alpha = 0.75f)
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Expand hours",
                    tint = CurveColors.GoldLight
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            val obsidianChipColors = AssistChipDefaults.assistChipColors(
                containerColor = Color(0xFF282832),
                labelColor = CurveColors.IvoryOnDark
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                if (isMuted) {
                    AssistChip(onClick = onClearMute, colors = obsidianChipColors, label = { Text("Resume Alarms Now") })
                }
                AssistChip(onClick = { onMuteMinutes(60) }, colors = obsidianChipColors, label = { Text("Out / Class 1h") })
                AssistChip(onClick = { onMuteMinutes(120) }, colors = obsidianChipColors, label = { Text("Out / Class 2h") })
                AssistChip(onClick = onToggleExpand, colors = obsidianChipColors, label = { Text(if (expanded) "Hide 24h Grid" else "Edit Today Hours") })
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(top = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Tap any hour to toggle Free ↔ Class/Quiet:",
                            style = MaterialTheme.typography.labelSmall,
                            color = CurveColors.IvoryOnDark.copy(alpha = 0.78f)
                        )
                        Text(
                            "Reset Today",
                            style = MaterialTheme.typography.labelSmall,
                            color = CurveColors.GoldLight,
                            modifier = Modifier.clickable(onClick = onResetTodayOverrides)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        for (slot in daySlots) {
                            val bg = if (slot.isQuiet) Color(0xFF282430) else Color(0xFF2A2416)
                            val border = when {
                                slot.isOverride -> CurveColors.GoldLight
                                slot.isQuiet -> Color(0xFF4A4358)
                                else -> CurveColors.GoldChampagne
                            }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .width(44.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bg)
                                    .border(1.dp, border, RoundedCornerShape(10.dp))
                                    .clickable { onToggleHour(slot.hour, !slot.isQuiet) }
                                    .padding(vertical = 8.dp)
                            ) {
                                Text(
                                    text = QuietHoursEngine.formatHour(slot.hour).replace(" ", ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = CurveColors.IvoryOnDark
                                )
                                Text(
                                    text = if (slot.isQuiet) "Quiet" else "Free",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (slot.isQuiet) Color(0xFFB4A8C8) else CurveColors.GoldLight
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterDueCard(
    chapter: ChapterEntity,
    subject: SubjectEntity?,
    retentionPct: Int,
    isOverdue: Boolean,
    onStartRevision: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val accent = subject?.let { Color(it.colorHex) } ?: CurveColors.CyanAccent
    val memColor = when {
        retentionPct < 80 -> CurveColors.RedCritical
        chapter.isImpChapter -> CurveColors.AmberImp
        else -> CurveColors.CyanAccent
    }
    Luxury3DCard(
        isGoldAccent = chapter.isImpChapter,
        onClick = onOpenDetail
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).background(accent, CircleShape))
                    Text(
                        text = subject?.name ?: "Study",
                        style = MaterialTheme.typography.labelSmall,
                        color = CurveColors.GoldDeep,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (chapter.isImpChapter) {
                        ImpBadge()
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "$retentionPct% memory",
                    style = MaterialTheme.typography.labelLarge,
                    color = memColor,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (retentionPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = memColor,
                trackColor = CurveColors.BorderSubtle
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Button(
                    onClick = onStartRevision,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isOverdue) CurveColors.RedCritical else CurveColors.ObsidianBlack,
                        contentColor = if (isOverdue) Color.White else CurveColors.GoldLight
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Revise Now", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun PlannedTaskTodayCard(
    task: PlannedTaskEntity,
    chapter: ChapterEntity,
    subject: SubjectEntity?,
    onStartRevision: () -> Unit,
    onMarkDone: () -> Unit,
    onUndoDone: () -> Unit,
    onRequestSwap: () -> Unit,
    onOpenDetail: () -> Unit
) {
    val accent = subject?.let { Color(it.colorHex) } ?: CurveColors.CyanAccent
    val typeLabel = when (task.taskType) {
        PlannedTaskType.FINAL_BUFFER -> "FINAL BUFFER"
        PlannedTaskType.REVISION -> "CURVE REVISION"
        else -> "NEW CHAPTER"
    }

    Luxury3DCard(
        isGoldAccent = task.isImpTask && !task.isCompleted,
        onClick = onOpenDetail
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(modifier = Modifier.size(8.dp).background(accent, CircleShape))
                    Text(
                        text = subject?.name ?: "Exam",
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
                            text = typeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    if (task.isImpTask) ImpBadge()
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "${"%.1f".format(task.allocatedHours)}h",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleMedium,
                color = if (task.isCompleted) CurveColors.TextMuted else CurveColors.TextPrimary
            )
            if (task.swapNote.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text("Swapped: ${task.swapNote}", style = MaterialTheme.typography.labelSmall, color = CurveColors.GoldDeep)
            }

            if (!task.isCompleted) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onRequestSwap,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Replace / Swap", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = onMarkDone,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Done", style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(modifier = Modifier.weight(1f))
                    Button(
                        onClick = onStartRevision,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CurveColors.ObsidianBlack,
                            contentColor = CurveColors.GoldLight
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Start", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("✓ Completed today", style = MaterialTheme.typography.labelSmall, color = CurveColors.EmeraldMastered)
                    TextButton(
                        onClick = onUndoDone,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo", modifier = Modifier.size(15.dp), tint = CurveColors.GoldDeep)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Undo", style = MaterialTheme.typography.labelSmall, color = CurveColors.GoldDeep)
                    }
                }
            }
        }
    }
}

@Composable
fun ImpBadge() {
    Surface(
        color = Color(0xFFF6E7BE),
        shape = RoundedCornerShape(50)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(
                Icons.Rounded.LocalFireDepartment,
                contentDescription = null,
                tint = CurveColors.GoldDeep,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = "80/20 IMP",
                style = MaterialTheme.typography.labelSmall,
                color = CurveColors.GoldDeep,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun QuickLogStudiedDialog(
    subjects: List<SubjectEntity>,
    chapters: List<ChapterEntity>,
    onDismiss: () -> Unit,
    onLogExisting: (Long) -> Unit,
    onCreateAndLog: (String, String, Int) -> Unit
) {
    val unstarted = chapters.filter { it.status == ChapterStatus.NOT_STARTED }
    var subjectName by remember { mutableStateOf(subjects.firstOrNull()?.name ?: "") }
    var chapterTitle by remember { mutableStateOf("") }
    var difficulty by remember { mutableStateOf(2) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Chapter Studied Today") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (unstarted.isNotEmpty()) {
                    Text("Quick-pick from your syllabus:", style = MaterialTheme.typography.labelSmall)
                    unstarted.take(4).forEach { ch ->
                        val subj = subjects.firstOrNull { it.id == ch.subjectId }
                        Surface(
                            color = CurveColors.SurfaceElevated,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onLogExisting(ch.id) }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ch.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                    Text(subj?.name ?: "", style = MaterialTheme.typography.labelSmall)
                                }
                                Text("Log →", color = CurveColors.CyanAccent, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Text("Or log a new chapter directly:", style = MaterialTheme.typography.labelSmall)
                OutlinedTextField(
                    value = subjectName,
                    onValueChange = { subjectName = it },
                    label = { Text("Subject (e.g. Signals & Systems)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = chapterTitle,
                    onValueChange = { chapterTitle = it },
                    label = { Text("Chapter Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "Easy", 2 to "Med", 3 to "Hard").forEach { (d, lbl) ->
                        AssistChip(
                            onClick = { difficulty = d },
                            label = { Text(if (difficulty == d) "✓ $lbl" else lbl) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (subjectName.isNotBlank() && chapterTitle.isNotBlank()) {
                        onCreateAndLog(subjectName, chapterTitle, difficulty)
                    }
                },
                enabled = subjectName.isNotBlank() && chapterTitle.isNotBlank()
            ) {
                Text("Log & Start Curve")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ReplaceOrSwapChapterDialog(
    container: AppContainer,
    task: PlannedTaskEntity,
    currentChapterTitle: String,
    subjects: List<SubjectEntity>,
    chapters: List<ChapterEntity>,
    sameDayTasks: List<PlannedTaskEntity>,
    onDismiss: () -> Unit,
    onConfirmReplace: (Long, String, Boolean, Boolean) -> Unit,
    onCreateNewAndReplace: (Long, String, String) -> Unit
) {
    val today = LocalDate.now().toEpochDay()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = Pick Studying Else, 1 = AI Suggest Swap

    // Tab 0 state (Pick Any Chapter + Quick Add)
    var searchQuery by remember { mutableStateOf("") }
    var selectedChapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var keepOldInRoadmap by remember { mutableStateOf(true) }
    var showQuickAdd by remember { mutableStateOf(false) }
    var quickSubjectId by remember { mutableStateOf(subjects.firstOrNull()?.id ?: task.subjectId) }
    var quickChapterTitle by remember { mutableStateOf("") }

    // Tab 1 state (AI Suggest Swap)
    var reasonInput by remember { mutableStateOf("Already complete or too easy") }
    var markOriginalDoneOrEasy by remember { mutableStateOf(true) }
    var isLoading by remember { mutableStateOf(true) }
    var suggestedChapter by remember { mutableStateOf<ChapterEntity?>(null) }
    var aiExplanation by remember { mutableStateOf("") }
    var refreshTrigger by remember { mutableStateOf(0) }

    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val availableCandidates = remember(chapters, task, sameDayTasks, searchQuery) {
        val excluded = sameDayTasks.map { it.chapterId }.toSet() + task.chapterId
        val pool = chapters.filter { !excluded.contains(it.id) }
        if (searchQuery.isBlank()) {
            pool
        } else {
            val fuzzyHit = ChapterFuzzyMatcher.findBestChapter(searchQuery, subjects, pool)
            val filtered = pool.filter { ch ->
                val subj = subjectMap[ch.subjectId]
                ch.title.contains(searchQuery, ignoreCase = true) ||
                    ch.unitName.contains(searchQuery, ignoreCase = true) ||
                    (subj?.name?.contains(searchQuery, ignoreCase = true) == true) ||
                    (subj?.let { ChapterFuzzyMatcher.subjectAcronym(it.name).contains(searchQuery, ignoreCase = true) } == true)
            }
            if (fuzzyHit != null && filtered.none { it.id == fuzzyHit.id }) {
                listOf(fuzzyHit) + filtered
            } else {
                filtered
            }
        }
    }

    LaunchedEffect(task.id, refreshTrigger) {
        isLoading = true
        val apiKey = container.settingsRepository.getDecryptedApiKey()
        val model = container.settingsRepository.getSettings().geminiModelId
        val result = container.coachAgent.suggestAiChapterSwap(
            targetTask = task,
            userReason = reasonInput,
            subjects = subjects,
            chapters = chapters,
            sameDayTasks = sameDayTasks,
            todayEpochDay = today,
            nowMillis = System.currentTimeMillis(),
            apiKey = apiKey,
            preferredModel = model
        )
        suggestedChapter = result?.first
        aiExplanation = result?.second ?: "No alternative unscheduled chapters left."
        isLoading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Replace / Swap Chapter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Replacing: $currentChapterTitle (auto-rearranges future days)",
                    style = MaterialTheme.typography.bodySmall
                )
                TabRow(selectedTabIndex = activeTab, containerColor = CurveColors.SurfaceCard) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = { Text("Studying Else") }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = { Text("AI Suggest") }
                    )
                }

                if (activeTab == 0) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search e.g. 'Physics ch 2' or topic...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { keepOldInRoadmap = !keepOldInRoadmap }
                    ) {
                        Checkbox(
                            checked = keepOldInRoadmap,
                            onCheckedChange = { keepOldInRoadmap = it }
                        )
                        Text(
                            text = "Keep replaced chapter & move it to tomorrow",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        availableCandidates.take(25).forEach { ch ->
                            val subj = subjectMap[ch.subjectId]
                            val isSelected = selectedChapter?.id == ch.id
                            Surface(
                                color = if (isSelected) CurveColors.CyanAccent.copy(alpha = 0.22f) else CurveColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        1.dp,
                                        if (isSelected) CurveColors.CyanAccent else Color.Transparent,
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable {
                                        selectedChapter = ch
                                        showQuickAdd = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(ch.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        Text("${subj?.name ?: ""} · ${ch.unitName} · Wt ${ch.weightageScore}%", style = MaterialTheme.typography.labelSmall)
                                    }
                                    if (ch.isImpChapter) ImpBadge()
                                }
                            }
                        }
                        if (availableCandidates.isEmpty()) {
                            Text("No matching chapters found. Add a new one below!", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    TextButton(
                        onClick = { showQuickAdd = !showQuickAdd },
                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (showQuickAdd) "Hide Quick Add" else "Or add a new chapter to study now")
                    }

                    if (showQuickAdd && subjects.isNotEmpty()) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subjects.forEach { s ->
                                AssistChip(
                                    onClick = { quickSubjectId = s.id },
                                    label = { Text(if (quickSubjectId == s.id) "✓ ${s.name}" else s.name) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = quickChapterTitle,
                            onValueChange = { quickChapterTitle = it },
                            label = { Text("New Chapter Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        AssistChip(
                            onClick = {
                                reasonInput = "Already complete"
                                markOriginalDoneOrEasy = true
                                refreshTrigger++
                            },
                            label = { Text("Already done") }
                        )
                        AssistChip(
                            onClick = {
                                reasonInput = "Too easy, give me higher weightage"
                                markOriginalDoneOrEasy = true
                                refreshTrigger++
                            },
                            label = { Text("Too easy") }
                        )
                    }
                    OutlinedTextField(
                        value = reasonInput,
                        onValueChange = { reasonInput = it },
                        label = { Text("Why swap?") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { markOriginalDoneOrEasy = !markOriginalDoneOrEasy }
                    ) {
                        Checkbox(
                            checked = markOriginalDoneOrEasy,
                            onCheckedChange = { markOriginalDoneOrEasy = it }
                        )
                        Text(
                            text = "Mark original chapter as Complete / Easy",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    if (isLoading) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Finding best replacement...", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Surface(
                            color = CurveColors.SurfaceElevated,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = suggestedChapter?.title ?: "None available",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = CurveColors.CyanAccent
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(aiExplanation, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (activeTab == 0) {
                Button(
                    onClick = {
                        if (showQuickAdd && quickChapterTitle.isNotBlank()) {
                            onCreateNewAndReplace(
                                quickSubjectId,
                                quickChapterTitle.trim(),
                                "Studying new chapter instead of $currentChapterTitle"
                            )
                        } else {
                            selectedChapter?.let { ch ->
                                onConfirmReplace(
                                    ch.id,
                                    "Studying ${ch.title} instead of $currentChapterTitle",
                                    !keepOldInRoadmap,
                                    false
                                )
                            }
                        }
                    },
                    enabled = (showQuickAdd && quickChapterTitle.isNotBlank()) || selectedChapter != null
                ) {
                    Text("Replace & Rearrange")
                }
            } else {
                Button(
                    onClick = {
                        val markEasy = reasonInput.contains("easy", ignoreCase = true)
                        suggestedChapter?.let {
                            onConfirmReplace(it.id, aiExplanation, markOriginalDoneOrEasy, markEasy)
                        }
                    },
                    enabled = !isLoading && suggestedChapter != null
                ) {
                    Text("Apply Swap")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
