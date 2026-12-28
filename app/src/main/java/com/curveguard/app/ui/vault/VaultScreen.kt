package com.curveguard.app.ui.vault

import android.app.DatePickerDialog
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
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableLongStateOf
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
import com.curveguard.app.ai.ChapterFuzzyMatcher
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.data.local.ChapterEntity
import com.curveguard.app.data.local.ChapterStatus
import com.curveguard.app.data.local.SubjectEntity
import com.curveguard.app.domain.CommuteRecapBuilder
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * CurveGuard Vault (Connected Sub-App / Admin Completed Log):
 * Displays ONLY chapters the user has logged as completed, tracks an individual live
 * 1-second forgetting-curve countdown for each chapter, and generates a pure chronological
 * Forgetting-Curve Revision Timetable independent of what-to-study-next plans.
 */
@Composable
fun VaultScreen(
    container: AppContainer,
    onOpenChapterDetail: (Long) -> Unit,
    onStartRevisionTimer: (Long) -> Unit
) {
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val subjects by repo.subjectsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val chapters by repo.chaptersFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val audioState by container.commuteAudioPlayer.state.collectAsStateWithLifecycle()

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    var activeTab by remember { mutableIntStateOf(0) } // 0 = Active Countdowns, 1 = Revision Timetable
    var showLogCompletedDialog by remember { mutableStateOf(false) }

    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val chapterMap = remember(chapters) { chapters.associateBy { it.id } }

    val completedChapters = remember(chapters, nowMillis) {
        chapters
            .filter { it.status != ChapterStatus.NOT_STARTED && it.lastReviewedMillis != null }
            .sortedWith(
                compareByDescending<ChapterEntity> { ForgettingCurveEngine.isOverdue(it, nowMillis) }
                    .thenBy { ForgettingCurveEngine.currentRetention(it, nowMillis) }
                    .thenByDescending { it.isImpChapter }
            )
    }

    val dueNowCount = remember(completedChapters, nowMillis) {
        completedChapters.count { ForgettingCurveEngine.isOverdue(it, nowMillis) }
    }
    val avgRetention = remember(completedChapters, nowMillis) {
        if (completedChapters.isEmpty()) 100
        else (completedChapters.map { ForgettingCurveEngine.currentRetention(it, nowMillis) }.average() * 100).roundToInt()
    }

    val timetableEntries = remember(completedChapters, nowMillis) {
        ForgettingCurveEngine.buildVaultRevisionTimetable(
            chapters = completedChapters,
            nowMillis = nowMillis,
            daysAhead = 30
        )
    }
    val groupedTimetable = remember(timetableEntries) {
        timetableEntries.groupBy { it.dayLabel }
    }

    Scaffold(
        containerColor = CurveColors.CreamCanvas,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showLogCompletedDialog = true },
                containerColor = CurveColors.ObsidianBlack,
                contentColor = CurveColors.GoldLight,
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text("Log Completed Chapter", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 3D Obsidian + Champagne Gold Vault Hero Header
            item {
                ObsidianGold3DCard {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "CURVEGUARD VAULT",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = CurveColors.GoldLight,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Completed Chapters & Forgetting Timers",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = CurveColors.IvoryOnDark
                                )
                            }
                            Icon(
                                Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = CurveColors.GoldLight,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        Text(
                            text = "Log any chapter you completed today or earlier — each chapter starts its own live forgetting-curve countdown and revision timetable.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CurveColors.IvoryOnDark.copy(alpha = 0.78f)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            VaultStatChip(
                                label = "Logged",
                                value = "${completedChapters.size}",
                                valueColor = CurveColors.IvoryOnDark,
                                modifier = Modifier.weight(1f)
                            )
                            VaultStatChip(
                                label = "Due Now",
                                value = "$dueNowCount",
                                valueColor = if (dueNowCount > 0) Color(0xFFFCA5A5) else CurveColors.GoldLight,
                                modifier = Modifier.weight(1f)
                            )
                            VaultStatChip(
                                label = "Avg Memory",
                                value = "$avgRetention%",
                                valueColor = CurveColors.GoldLight,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { showLogCompletedDialog = true },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CurveColors.GoldChampagne,
                                    contentColor = CurveColors.ObsidianBlack
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Log Chapter", fontWeight = FontWeight.Bold)
                            }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val allQs = repo.db.impQuestionDao().getAll()
                                        val segments = CommuteRecapBuilder.buildBriefingSegments(
                                            subjects = subjects,
                                            chapters = completedChapters,
                                            impQuestions = allQs,
                                            nowMillis = nowMillis
                                        )
                                        container.commuteAudioPlayer.startBriefing(segments)
                                    }
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, tint = CurveColors.GoldLight)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Audio Recap", color = CurveColors.GoldLight)
                            }
                        }

                        if (audioState.isActive) {
                            Surface(
                                color = Color(0x22E7CC80),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "🎧 Commute Recap (${audioState.currentIndex + 1}/${audioState.totalCount})",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = CurveColors.GoldLight
                                            )
                                            Text(
                                                audioState.currentTitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = CurveColors.IvoryOnDark,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        TextButton(onClick = { container.commuteAudioPlayer.cycleSpeed() }) {
                                            Text("${audioState.speechRate}x", color = CurveColors.GoldLight, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        OutlinedButton(onClick = { container.commuteAudioPlayer.previous() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = CurveColors.IvoryOnDark)
                                        }
                                        Button(
                                            onClick = { container.commuteAudioPlayer.togglePlayPause() },
                                            modifier = Modifier.weight(1f),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = CurveColors.GoldLight,
                                                contentColor = CurveColors.ObsidianBlack
                                            )
                                        ) {
                                            Icon(
                                                if (audioState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                contentDescription = null
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(if (audioState.isPlaying) "Pause" else "Resume", fontWeight = FontWeight.Bold)
                                        }
                                        OutlinedButton(onClick = { container.commuteAudioPlayer.next() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = CurveColors.IvoryOnDark)
                                        }
                                        OutlinedButton(onClick = { container.commuteAudioPlayer.stop() }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                                            Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = Color(0xFFFCA5A5))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Tab Switcher: Live Countdowns vs Forgetting-Curve Timetable
            item {
                Luxury3DCard(cornerRadius = 16.dp) {
                    TabRow(
                        selectedTabIndex = activeTab,
                        containerColor = Color.Transparent,
                        contentColor = CurveColors.ObsidianBlack
                    ) {
                        Tab(
                            selected = activeTab == 0,
                            onClick = { activeTab = 0 },
                            text = { Text("Active Countdowns (${completedChapters.size})", fontWeight = FontWeight.SemiBold) }
                        )
                        Tab(
                            selected = activeTab == 1,
                            onClick = { activeTab = 1 },
                            text = { Text("Revision Timetable (${timetableEntries.size})", fontWeight = FontWeight.SemiBold) }
                        )
                    }
                }
            }

            if (completedChapters.isEmpty()) {
                item {
                    Luxury3DCard {
                        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("No completed chapters logged in Vault yet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Whenever you finish a chapter (for example, BME Unit 2 today), tap \"Log Completed Chapter\" above. Its personal forgetting-curve countdown and revision timetable start immediately.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            } else if (activeTab == 0) {
                items(completedChapters, key = { "vault_ch_${it.id}" }) { ch ->
                    val subj = subjectMap[ch.subjectId]
                    VaultCountdownCard(
                        chapter = ch,
                        subject = subj,
                        nowMillis = nowMillis,
                        onOpenCurve = { onOpenChapterDetail(ch.id) },
                        onStartRevision = { onStartRevisionTimer(ch.id) },
                        onUndoLog = { scope.launch { repo.resetChapterToNotStarted(ch.id) } }
                    )
                }
            } else {
                groupedTimetable.forEach { (dayLabel, entries) ->
                    item(key = "tt_hdr_$dayLabel") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = dayLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (entries.any { it.isDueOrOverdue }) CurveColors.RedCritical else CurveColors.GoldDeep
                            )
                            Text("${entries.size} revision(s)", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    items(entries, key = { "tt_${it.chapterId}_${it.passNumber}" }) { entry ->
                        val ch = chapterMap[entry.chapterId]
                        val subj = subjectMap[entry.subjectId]
                        if (ch != null) {
                            Luxury3DCard(
                                isGoldAccent = ch.isImpChapter,
                                onClick = { onOpenChapterDetail(ch.id) }
                            ) {
                                val retPct = (entry.retentionAtPass * 100).roundToInt()
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .background(subj?.let { Color(it.colorHex) } ?: CurveColors.GoldChampagne, CircleShape)
                                        )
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
                                                text = "Pass #${entry.passNumber}",
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        if (ch.isImpChapter) ImpBadge()
                                        Spacer(modifier = Modifier.weight(1f))
                                        Text(
                                            text = "~$retPct% target",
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
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    if (entry.isDueOrOverdue) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = {
                                                    scope.launch {
                                                        repo.completeChapterRevision(
                                                            chapterId = ch.id,
                                                            recallRating = ForgettingCurveEngine.RATING_GOOD,
                                                            durationMinutes = settings.defaultRevisionTimerMinutes
                                                        )
                                                    }
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Good", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                                            }
                                            Spacer(modifier = Modifier.weight(1f))
                                            Button(
                                                onClick = { onStartRevisionTimer(ch.id) },
                                                shape = RoundedCornerShape(10.dp),
                                                colors = ButtonDefaults.buttonColors(
                                                    containerColor = CurveColors.ObsidianBlack,
                                                    contentColor = CurveColors.GoldLight
                                                ),
                                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                                            ) { Text("Revise", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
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

    if (showLogCompletedDialog) {
        LogVaultChapterDialog(
            subjects = subjects,
            chapters = chapters,
            onDismiss = { showLogCompletedDialog = false },
            onLogExisting = { chapterId, epochDay ->
                scope.launch {
                    repo.logChapterCompletedInVault(chapterId, epochDay)
                    showLogCompletedDialog = false
                }
            },
            onCreateAndLog = { subjName, chTitle, unitName, diff, epochDay ->
                scope.launch {
                    repo.logNewChapterInVault(subjName, chTitle, unitName, diff, epochDay)
                    showLogCompletedDialog = false
                }
            }
        )
    }
}

@Composable
private fun VaultStatChip(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = Color(0xFF282832),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8B0A2))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = valueColor)
        }
    }
}

@Composable
private fun VaultCountdownCard(
    chapter: ChapterEntity,
    subject: SubjectEntity?,
    nowMillis: Long,
    onOpenCurve: () -> Unit,
    onStartRevision: () -> Unit,
    onUndoLog: () -> Unit
) {
    val retentionPct = (ForgettingCurveEngine.currentRetention(chapter, nowMillis) * 100).roundToInt()
    val nextMillis = chapter.nextReviewMillis ?: (nowMillis + 86_400_000L)
    val remainingMs = nextMillis - nowMillis
    val isDue = remainingMs <= 0L || ForgettingCurveEngine.isOverdue(chapter, nowMillis)

    val countdownText = if (isDue) {
        "DUE NOW ($retentionPct%)"
    } else {
        val totalSecs = remainingMs / 1000L
        val days = totalSecs / 86400L
        val hrs = (totalSecs % 86400L) / 3600L
        val mins = (totalSecs % 3600L) / 60L
        val secs = totalSecs % 60L
        if (days > 0L) "Next in ${days}d ${hrs}h ${mins}m" else "Next in %02dh %02dm %02ds".format(hrs, mins, secs)
    }

    val loggedDateText = chapter.lastReviewedMillis?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .toLocalDate().format(DateTimeFormatter.ofPattern("dd MMM"))
    } ?: "Today"

    val statusColor = when {
        isDue -> CurveColors.RedCritical
        chapter.isImpChapter -> CurveColors.GoldDeep
        else -> CurveColors.EmeraldMastered
    }

    Luxury3DCard(isGoldAccent = chapter.isImpChapter, onClick = onOpenCurve) {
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
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(subject?.let { Color(it.colorHex) } ?: CurveColors.GoldChampagne, CircleShape)
                    )
                    Text(
                        text = "${subject?.name ?: "Study"} · ${chapter.unitName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = CurveColors.GoldDeep,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (chapter.isImpChapter) ImpBadge()
                }
                Spacer(modifier = Modifier.width(8.dp))
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = countdownText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = statusColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = chapter.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Completed: $loggedDateText · Memory: $retentionPct% · ${chapter.reviewCount} rev(s)",
                style = MaterialTheme.typography.labelSmall
            )
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { (retentionPct / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = statusColor,
                trackColor = CurveColors.BorderSubtle
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onUndoLog,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Undo", style = MaterialTheme.typography.labelSmall)
                }
                OutlinedButton(
                    onClick = onOpenCurve,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ShowChart, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Curve", style = MaterialTheme.typography.labelSmall)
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
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Revise", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LogVaultChapterDialog(
    subjects: List<SubjectEntity>,
    chapters: List<ChapterEntity>,
    onDismiss: () -> Unit,
    onLogExisting: (Long, Long) -> Unit,
    onCreateAndLog: (String, String, String, Int, Long) -> Unit
) {
    val context = LocalContext.current
    val todayEpoch = LocalDate.now().toEpochDay()
    var completedEpochDay by remember { mutableLongStateOf(todayEpoch) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedChapter by remember { mutableStateOf<ChapterEntity?>(null) }

    var createNewMode by remember { mutableStateOf(chapters.none { it.status == ChapterStatus.NOT_STARTED }) }
    var newSubjectName by remember { mutableStateOf(subjects.firstOrNull()?.name ?: "") }
    var newUnitName by remember { mutableStateOf("Unit 1") }
    var newChapterTitle by remember { mutableStateOf("") }
    var newDifficulty by remember { mutableIntStateOf(2) }

    val subjectMap = remember(subjects) { subjects.associateBy { it.id } }
    val unstarted = remember(chapters, searchQuery) {
        val base = chapters.filter { it.status == ChapterStatus.NOT_STARTED }
        if (searchQuery.isBlank()) base
        else {
            val fuzzy = ChapterFuzzyMatcher.findBestChapter(searchQuery, subjects, base)
            val matched = base.filter { ch ->
                ch.title.contains(searchQuery, ignoreCase = true) ||
                    ch.unitName.contains(searchQuery, ignoreCase = true) ||
                    (subjectMap[ch.subjectId]?.name?.contains(searchQuery, ignoreCase = true) == true)
            }
            if (fuzzy != null && matched.none { it.id == fuzzy.id }) listOf(fuzzy) + matched else matched
        }
    }

    val chosenDateText = when (completedEpochDay) {
        todayEpoch -> "Today"
        todayEpoch - 1L -> "Yesterday"
        else -> LocalDate.ofEpochDay(completedEpochDay).format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Completed Chapter to Vault") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Completion Date Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Completed Date: $chosenDateText", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AssistChip(onClick = { completedEpochDay = todayEpoch }, label = { Text("Today") })
                        AssistChip(
                            onClick = {
                                val initial = LocalDate.ofEpochDay(completedEpochDay)
                                DatePickerDialog(
                                    context,
                                    { _, y, m, d ->
                                        completedEpochDay = minOf(todayEpoch, LocalDate.of(y, m + 1, d).toEpochDay())
                                    },
                                    initial.year,
                                    initial.monthValue - 1,
                                    initial.dayOfMonth
                                ).show()
                            },
                            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Pick") }
                        )
                    }
                }

                TabRow(selectedTabIndex = if (createNewMode) 1 else 0) {
                    Tab(selected = !createNewMode, onClick = { createNewMode = false }, text = { Text("From Syllabus") })
                    Tab(selected = createNewMode, onClick = { createNewMode = true }, text = { Text("New Chapter") })
                }

                if (!createNewMode) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search e.g. 'BME Unit 2' or 'Physics'...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(175.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        unstarted.take(25).forEach { ch ->
                            val subj = subjectMap[ch.subjectId]
                            val isSel = selectedChapter?.id == ch.id
                            Surface(
                                color = if (isSel) CurveColors.ObsidianBlack else CurveColors.SurfaceElevated,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedChapter = ch }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            ch.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isSel) CurveColors.IvoryOnDark else CurveColors.TextPrimary
                                        )
                                        Text(
                                            "${subj?.name ?: ""} · ${ch.unitName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isSel) CurveColors.GoldLight else CurveColors.TextMuted
                                        )
                                    }
                                    if (ch.isImpChapter) ImpBadge()
                                }
                            }
                        }
                        if (unstarted.isEmpty()) {
                            Text("All syllabus chapters are logged! Switch to 'New Chapter' to log another.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = newSubjectName,
                        onValueChange = { newSubjectName = it },
                        label = { Text("Subject Name (e.g. BME)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newUnitName,
                        onValueChange = { newUnitName = it },
                        label = { Text("Unit (e.g. Unit 2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newChapterTitle,
                        onValueChange = { newChapterTitle = it },
                        label = { Text("Completed Chapter Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(1 to "Easy", 2 to "Med", 3 to "Hard").forEach { (d, lbl) ->
                            AssistChip(onClick = { newDifficulty = d }, label = { Text(if (newDifficulty == d) "✓ $lbl" else lbl) })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!createNewMode) {
                        selectedChapter?.let { onLogExisting(it.id, completedEpochDay) }
                    } else if (newSubjectName.isNotBlank() && newChapterTitle.isNotBlank()) {
                        onCreateAndLog(newSubjectName.trim(), newChapterTitle.trim(), newUnitName.trim(), newDifficulty, completedEpochDay)
                    }
                },
                enabled = (!createNewMode && selectedChapter != null) || (createNewMode && newSubjectName.isNotBlank() && newChapterTitle.isNotBlank()),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CurveColors.ObsidianBlack,
                    contentColor = CurveColors.GoldLight
                )
            ) {
                Text("Start Countdown")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
