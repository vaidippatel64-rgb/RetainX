package com.curveguard.app.overlay

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.MainActivity
import com.curveguard.app.ai.CoachActionType
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.theme.CurveGuardTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate

private data class CoachMessage(
    val isUser: Boolean,
    val text: String,
    val badge: String = "",
    val promptUsed: String = "",
    val mutatedApp: Boolean = false
)

/**
 * Translucent bottom-sheet Activity launched when tapping the Mini AI Hovering Orb
 * or the "Ask AI" insight card. Executes direct app mutations (shorthand chapter logging,
 * schedule replace & rearrange, chapter undo/reset, edits, mutes) and provides Undo / Redo
 * plus Reply Again regeneration on every response.
 */
class AiQuickSheetActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialPrompt = intent.getStringExtra(EXTRA_INITIAL_PROMPT).orEmpty()
        val app = application as CurveGuardApp

        setContent {
            CurveGuardTheme {
                AiQuickSheetContent(
                    app = app,
                    initialPrompt = initialPrompt,
                    onLaunchChapterTimer = { chapterId ->
                        val launch = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            putExtra(MainActivity.EXTRA_NAV_CHAPTER_TIMER_ID, chapterId)
                        }
                        startActivity(launch)
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_INITIAL_PROMPT = "extra_initial_prompt"
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AiQuickSheetContent(
    app: CurveGuardApp,
    initialPrompt: String,
    onLaunchChapterTimer: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val repo = app.container.studyRepository
    val coach = app.container.coachAgent
    val settingsRepo = app.container.settingsRepository
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val undoState by repo.undoRedoManager.state.collectAsStateWithLifecycle()

    var input by remember { mutableStateOf(initialPrompt) }
    var isThinking by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var modelLabel by remember { mutableStateOf("CurveGuard AI") }
    val messages = remember { mutableStateListOf<CoachMessage>() }

    LaunchedEffect(Unit) {
        val snap = repo.getLiveSnapshot()
        val settings = settingsRepo.getSettings()
        modelLabel = if (settings.hasApiKey) settings.geminiModelId else "Local Monitor"
        messages.add(
            CoachMessage(
                isUser = false,
                text = coach.buildLocalProactiveNudge(snap),
                badge = modelLabel
            )
        )
    }

    LaunchedEffect(messages.size, isThinking) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }

    fun sendQuery(
        promptText: String,
        forceAlternative: Boolean = false,
        undoPreviousMutation: Boolean = false
    ) {
        val clean = promptText.trim()
        if (clean.isEmpty() || isThinking) return
        if (!forceAlternative) {
            messages.add(CoachMessage(isUser = true, text = clean))
            input = ""
        }
        isThinking = true

        activeJob = scope.launch {
            try {
                if (undoPreviousMutation) {
                    repo.undo()
                }
                val snap = repo.getLiveSnapshot()
                val settings = settingsRepo.getSettings()
                val apiKey = settingsRepo.getDecryptedApiKey()
                val history = messages.map { it.isUser to it.text }
                val response = coach.askCoach(
                    userMessage = clean,
                    snapshot = snap,
                    apiKey = apiKey,
                    preferredModel = settings.geminiModelId,
                    recentHistory = history,
                    forceAlternative = forceAlternative
                )

                var actionSuffix = ""
                var mutated = false

                when (response.actionType) {
                CoachActionType.LOG_CHAPTER_DONE -> {
                    val chId = response.targetChapterId
                    if (chId != null && chId > 0L) {
                        repo.logChapterByFuzzyMatch(chId)
                        mutated = true
                        actionSuffix = " [Logged Today & Started Curve]"
                    }
                }
                CoachActionType.RECORD_REVISION -> {
                    val chId = response.targetChapterId
                    if (chId != null && chId > 0L) {
                        repo.completeChapterRevision(
                            chapterId = chId,
                            recallRating = (response.recallRating ?: 3).coerceIn(1, 4),
                            durationMinutes = settings.defaultRevisionTimerMinutes
                        )
                        mutated = true
                        actionSuffix = " [Revision Recorded]"
                    }
                }
                CoachActionType.UNDO_CHAPTER_DONE -> {
                    val chId = response.targetChapterId
                    if (chId != null && chId > 0L) {
                        repo.resetChapterToNotStarted(chId)
                        mutated = true
                        actionSuffix = " [Reset to Not Started]"
                    }
                }
                CoachActionType.REPLACE_TODAY_CHAPTER -> {
                    val replId = response.replacementChapterId
                    if (replId != null && replId > 0L) {
                        val doneFlag = !response.keepOldInRoadmap
                        val ok = repo.addOrReplaceTodayStudyAndRearrange(
                            replacementChapterId = replId,
                            targetChapterId = response.targetChapterId,
                            markOriginalDone = doneFlag,
                            markOriginalEasy = clean.contains("easy", ignoreCase = true),
                            note = response.reply
                        )
                        if (ok) {
                            mutated = true
                            actionSuffix = " [Replaced & Rearranged Schedule]"
                        }
                    }
                }
                CoachActionType.SWAP_CHAPTER -> {
                    val targetId = response.targetChapterId
                    val replId = response.replacementChapterId
                    if (targetId != null && replId != null) {
                        val markDone = clean.contains("done", ignoreCase = true) || clean.contains("complete", ignoreCase = true)
                        val markEasy = clean.contains("easy", ignoreCase = true)
                        val swapped = repo.executeSwapByChapterId(
                            targetChapterId = targetId,
                            replacementChapterId = replId,
                            swapReason = response.reply,
                            markOriginalMastered = markDone || markEasy,
                            markOriginalEasy = markEasy
                        )
                        if (swapped) {
                            mutated = true
                            actionSuffix = " [Swapped & Rearranged]"
                        }
                    }
                }
                CoachActionType.EDIT_CHAPTER -> {
                    val chId = response.targetChapterId
                    val ch = chId?.let { repo.db.chapterDao().getById(it) }
                    if (ch != null) {
                        repo.updateChapter(
                            ch.copy(
                                title = response.newTitle?.takeIf { it.isNotBlank() } ?: ch.title,
                                weightageScore = response.newWeightage?.coerceIn(10, 100) ?: ch.weightageScore,
                                difficulty = response.newDifficulty?.coerceIn(1, 3) ?: ch.difficulty,
                                isImpChapter = response.markImp ?: ch.isImpChapter
                            )
                        )
                        mutated = true
                        actionSuffix = " [Updated Chapter]"
                    }
                }
                CoachActionType.PAUSE_SUBJECT_DAYS -> {
                    val ids = response.targetSubjectIds
                    val days = (response.pauseDays ?: 3).coerceIn(1, 30)
                    if (ids.isNotEmpty()) {
                        repo.pauseSubjectsForDays(ids, days)
                        mutated = true
                        actionSuffix = " [Paused for ${days}d & Rebalanced]"
                    }
                }
                CoachActionType.RESUME_SUBJECT -> {
                    repo.resumeSubjects(response.targetSubjectIds)
                    mutated = true
                    actionSuffix = " [Resumed & Rebalanced]"
                }
                CoachActionType.UNDO_LAST -> {
                    val label = repo.undo()
                    actionSuffix = if (label != null) " [Undid: $label]" else " [Nothing to undo]"
                }
                CoachActionType.REDO_LAST -> {
                    val label = repo.redo()
                    actionSuffix = if (label != null) " [Redid: $label]" else " [Nothing to redo]"
                }
                CoachActionType.MUTE_HOURS -> {
                    val mins = response.muteMinutes ?: 60
                    repo.muteTemporarily(mins)
                    actionSuffix = " [Applied: Muted ${mins}m]"
                }
                CoachActionType.SET_HOUR_QUIET -> {
                    val hr = response.toggleHour
                    val q = response.setQuiet
                    if (hr != null && q != null) {
                        repo.toggleTodayHourQuiet(LocalDate.now().toEpochDay(), hr.coerceIn(0, 23), q)
                        actionSuffix = " [Applied: Hour $hr -> ${if (q) "Quiet" else "Free"}]"
                    }
                }
                CoachActionType.REBALANCE_ROADMAP -> {
                    repo.regenerateExamRoadmap()
                    mutated = true
                    actionSuffix = " [Applied: Rebalanced 0→100 Roadmap]"
                }
                CoachActionType.START_REVISION -> {
                    val chId = response.targetChapterId
                    if (chId != null && chId > 0L) {
                        isThinking = false
                        onLaunchChapterTimer(chId)
                        return@launch
                    }
                }
                else -> {}
            }

            messages.add(
                CoachMessage(
                    isUser = false,
                    text = response.reply + actionSuffix,
                    badge = response.modelUsed,
                    promptUsed = clean,
                    mutatedApp = mutated
                )
            )
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Exception) {
                messages.add(
                    CoachMessage(
                        isUser = false,
                        text = "Could not complete AI request (${e.message ?: "unexpected error"}). Try phrasing as e.g. 'Remove PPS for 4 days'.",
                        badge = "Error",
                        promptUsed = clean
                    )
                )
            } finally {
                isThinking = false
                activeJob = null
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .imePadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = CurveColors.CreamCanvas,
            tonalElevation = 10.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = CurveColors.GoldDeep)
                        Column {
                            Text("CurveGuard AI Agent", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = CurveColors.TextPrimary)
                            Text("Model: $modelLabel", style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { scope.launch { repo.undo() } },
                            enabled = undoState.canUndo
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Undo,
                                contentDescription = "Undo",
                                tint = if (undoState.canUndo) CurveColors.ObsidianBlack else CurveColors.BorderSubtle
                            )
                        }
                        IconButton(
                            onClick = { scope.launch { repo.redo() } },
                            enabled = undoState.canRedo
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Redo,
                                contentDescription = "Redo",
                                tint = if (undoState.canRedo) CurveColors.ObsidianBlack else CurveColors.BorderSubtle
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = CurveColors.TextMuted)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(onClick = { sendQuery("Physics ch 1 done") }, label = { Text("Physics ch 1 done") })
                    AssistChip(onClick = { sendQuery("Undo last") }, label = { Text("Undo last") })
                    AssistChip(onClick = { sendQuery("Pause PPS for 4 days") }, label = { Text("Pause subject 4d") })
                    AssistChip(onClick = { sendQuery("Mute 1 hour for class") }, label = { Text("Mute 1h") })
                    AssistChip(onClick = { sendQuery("Quiz me on an 80/20 IMP question") }, label = { Text("IMP Quiz") })
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(265.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (m in messages) {
                        Surface(
                            color = if (m.isUser) CurveColors.ObsidianBlack else CurveColors.SurfaceCard,
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = if (m.isUser) 0.dp else 2.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                if (!m.isUser && m.badge.isNotEmpty()) {
                                    Text(m.badge, style = MaterialTheme.typography.labelSmall, color = CurveColors.GoldDeep)
                                    Spacer(modifier = Modifier.height(2.dp))
                                }
                                Text(
                                    text = m.text,
                                    color = if (m.isUser) CurveColors.IvoryOnDark else CurveColors.TextPrimary,
                                    style = MaterialTheme.typography.bodyMedium
                                )

                                if (!m.isUser && m.promptUsed.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(
                                            onClick = {
                                                sendQuery(
                                                    promptText = m.promptUsed,
                                                    forceAlternative = true,
                                                    undoPreviousMutation = m.mutatedApp
                                                )
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp), tint = CurveColors.ObsidianBlack)
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Reply Again", style = MaterialTheme.typography.labelSmall, color = CurveColors.ObsidianBlack)
                                        }
                                        if (m.mutatedApp) {
                                            TextButton(
                                                onClick = {
                                                    scope.launch {
                                                        val undone = repo.undo()
                                                        if (undone != null) {
                                                            messages.add(
                                                                CoachMessage(
                                                                    isUser = false,
                                                                    text = "Undid: $undone",
                                                                    badge = "Undo"
                                                                )
                                                            )
                                                        }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(14.dp), tint = CurveColors.GoldDeep)
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text("Undo Change", style = MaterialTheme.typography.labelSmall, color = CurveColors.GoldDeep)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (isThinking) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = CurveColors.GoldDeep)
                            Text("Thinking...", color = CurveColors.TextMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = {
                                    activeJob?.cancel()
                                    activeJob = null
                                    isThinking = false
                                    messages.add(CoachMessage(isUser = false, text = "Cancelled previous query.", badge = "Stopped"))
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Cancel", color = CurveColors.RedCritical, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        placeholder = { Text("e.g. Remove PPS 4d / Physics ch 1 done / Undo...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { sendQuery(input) }, enabled = !isThinking && input.isNotBlank()) {
                        Icon(
                            Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send",
                            tint = if (!isThinking && input.isNotBlank()) CurveColors.ObsidianBlack else CurveColors.BorderSubtle
                        )
                    }
                }
            }
        }
    }
}
