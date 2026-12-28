package com.curveguard.app.ui.chapter

import android.graphics.BitmapFactory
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.domain.FlashcardBuilder
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.overlay.ActiveFocusSessionStore
import com.curveguard.app.overlay.HoverAgentOverlayService
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.theme.CurveColors
import com.curveguard.app.ui.today.ImpBadge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Built-in Revision Focus Timer defaulting to 10 minutes (customizable & increasable anytime
 * via +5m / +10m / -5m controls), showing the chapter's 80/20 IMP questions & formula notes
 * side-by-side and concluding with the 4-level Recall Rating Gate.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RevisionTimerScreen(
    chapterId: Long,
    container: AppContainer,
    onDone: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repo = container.studyRepository
    val scope = rememberCoroutineScope()

    val chapter by repo.observeChapter(chapterId).collectAsStateWithLifecycle(initialValue = null)
    val impQuestions by repo.observeImpQuestionsByChapter(chapterId).collectAsStateWithLifecycle(initialValue = emptyList())
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())

    val ch = chapter
    val subject by repo.observeSubject(ch?.subjectId ?: -1L).collectAsStateWithLifecycle(initialValue = null)

    var totalSecondsConfigured by remember { mutableIntStateOf(600) }
    var remainingSeconds by remember { mutableIntStateOf(600) }
    var initializedFromSettings by remember { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(true) }
    var showRecallGate by remember { mutableStateOf(false) }
    var activeTab by remember { mutableIntStateOf(0) }
    var cardIndex by remember { mutableIntStateOf(0) }
    var isFlipped by remember { mutableStateOf(false) }
    var gotItCount by remember { mutableIntStateOf(0) }
    var reviewedCount by remember { mutableIntStateOf(0) }

    val flashcards = remember(ch, impQuestions) {
        if (ch != null) FlashcardBuilder.buildCards(ch, impQuestions) else emptyList()
    }

    LaunchedEffect(settings.defaultRevisionTimerMinutes) {
        if (!initializedFromSettings) {
            val secs = settings.defaultRevisionTimerMinutes.coerceAtLeast(1) * 60
            totalSecondsConfigured = secs
            remainingSeconds = secs
            initializedFromSettings = true
        }
    }

    LaunchedEffect(isRunning, showRecallGate) {
        while (isRunning && !showRecallGate && remainingSeconds > 0) {
            delay(1000L)
            remainingSeconds--
        }
        if (remainingSeconds <= 0 && !showRecallGate) {
            isRunning = false
            showRecallGate = true
        }
    }

    LaunchedEffect(ch?.id, ch?.title, subject?.name, remainingSeconds, isRunning, showRecallGate, settings.distractionShieldEnabled) {
        if (ch != null && !showRecallGate) {
            ActiveFocusSessionStore.startOrUpdate(
                chapterId = ch.id,
                chapterTitle = ch.title,
                subjectName = subject?.name ?: "RetainX Study",
                remainingSeconds = remainingSeconds,
                isRunning = isRunning
            )
            if (isRunning && settings.distractionShieldEnabled) {
                HoverAgentOverlayService.startForFocusShield(context)
            }
        } else {
            ActiveFocusSessionStore.stopSession()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            ActiveFocusSessionStore.stopSession()
        }
    }

    Scaffold(
        containerColor = CurveColors.BgDark,
        topBar = {
            TopAppBar(
                title = { Text("Revision Focus Timer") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CurveColors.BgDark),
                navigationIcon = {
                    IconButton(onClick = onDone) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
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

        val mins = remainingSeconds / 60
        val secs = remainingSeconds % 60
        val timeDisplay = "%02d:%02d".format(mins, secs)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subject?.name ?: "", style = MaterialTheme.typography.labelLarge, color = CurveColors.CyanAccent)
                if (ch.isImpChapter) ImpBadge()
            }
            Text(ch.title, style = MaterialTheme.typography.titleLarge)

            if (settings.distractionShieldEnabled && !showRecallGate) {
                Surface(
                    color = CurveColors.EmeraldMastered.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = CurveColors.EmeraldMastered,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            "Level 4 Shield Active · WhatsApp Allowed",
                            style = MaterialTheme.typography.labelSmall,
                            color = CurveColors.EmeraldMastered,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (!showRecallGate) {
                // Circular Obsidian & Brushed Gold Timer Chronograph Ring
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(196.dp)
                        .clip(CircleShape)
                        .background(CurveColors.ObsidianBlack)
                        .border(
                            6.dp,
                            if (ch.isImpChapter) CurveColors.GoldChampagne else CurveColors.GoldLight,
                            CircleShape
                        )
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = timeDisplay,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Black,
                            color = CurveColors.IvoryOnDark
                        )
                        Text(
                            text = if (isRunning) "FOCUS ACTIVE" else "PAUSED",
                            style = MaterialTheme.typography.labelSmall,
                            color = CurveColors.GoldLight
                        )
                    }
                }

                // Quick Timer Duration Adjusters (default 10m, increasable anytime!)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            remainingSeconds = max(60, remainingSeconds - 300)
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("-5 min", maxLines = 1) }

                    OutlinedButton(
                        onClick = {
                            remainingSeconds += 300
                            totalSecondsConfigured += 300
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("+5 min", maxLines = 1) }

                    OutlinedButton(
                        onClick = {
                            remainingSeconds += 600
                            totalSecondsConfigured += 600
                        },
                        shape = RoundedCornerShape(12.dp)
                    ) { Text("+10 min", maxLines = 1) }

                    Button(
                        onClick = {
                            totalSecondsConfigured = 120
                            remainingSeconds = 120
                            isRunning = true
                            activeTab = 0
                            cardIndex = 0
                            isFlipped = false
                            gotItCount = 0
                            reviewedCount = 0
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CurveColors.GoldChampagne.copy(alpha = 0.22f),
                            contentColor = CurveColors.ObsidianBlack
                        )
                    ) {
                        Text("⚡ 2m Flashcards", maxLines = 1, fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { isRunning = !isRunning },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(if (isRunning) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isRunning) "Pause" else "Resume")
                    }
                    Button(
                        onClick = {
                            isRunning = false
                            showRecallGate = true
                        },
                        modifier = Modifier.weight(1.2f),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CurveColors.ObsidianBlack,
                            contentColor = CurveColors.GoldLight
                        )
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Finish & Rate Recall", fontWeight = FontWeight.Bold)
                    }
                }

                // Study Aid Drawer: Active Recall Flashcards, IMP Questions & Formula Notes
                Surface(
                    color = CurveColors.SurfaceCard,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        TabRow(selectedTabIndex = activeTab, containerColor = CurveColors.SurfaceCard) {
                            Tab(
                                selected = activeTab == 0,
                                onClick = { activeTab = 0 },
                                text = { Text("⚡ Cards (${flashcards.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                            Tab(
                                selected = activeTab == 1,
                                onClick = { activeTab = 1 },
                                text = { Text("🔥 IMP (${impQuestions.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                            Tab(
                                selected = activeTab == 2,
                                onClick = { activeTab = 2 },
                                text = { Text("Notes", maxLines = 1) }
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        if (activeTab == 0) {
                            if (reviewedCount > 0) {
                                Surface(
                                    color = CurveColors.GoldChampagne.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        "Recall Quiz: $gotItCount / $reviewedCount recalled",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CurveColors.GoldDeep,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            if (cardIndex >= flashcards.size) {
                                Luxury3DCard(isGoldAccent = true) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            "Deck Complete!",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            "You recalled $gotItCount of $reviewedCount card(s). Tap Finish & Rate Recall when ready.",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                cardIndex = 0
                                                isFlipped = false
                                                gotItCount = 0
                                                reviewedCount = 0
                                            },
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Restart Deck")
                                        }
                                    }
                                }
                            } else {
                                val card = flashcards[cardIndex]
                                Luxury3DCard(
                                    isGoldAccent = card.isImp,
                                    onClick = { isFlipped = !isFlipped }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                card.badge,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (card.isImp) CurveColors.AmberImp else CurveColors.GoldDeep,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                "Card ${cardIndex + 1}/${flashcards.size}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                        }
                                        Text(
                                            card.prompt,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (isFlipped) {
                                            Surface(
                                                color = CurveColors.SurfaceElevated,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    card.answer,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    modifier = Modifier.padding(10.dp)
                                                )
                                            }
                                        } else {
                                            Text(
                                                "Tap to reveal answer",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CurveColors.GoldDeep
                                            )
                                        }
                                    }
                                }
                                if (isFlipped) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                reviewedCount++
                                                cardIndex++
                                                isFlipped = false
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp)
                                        ) {
                                            Text("Needs Review", color = CurveColors.RedCritical)
                                        }
                                        Button(
                                            onClick = {
                                                gotItCount++
                                                reviewedCount++
                                                cardIndex++
                                                isFlipped = false
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = CurveColors.EmeraldMastered,
                                                contentColor = Color.White
                                            )
                                        ) {
                                            Text("Got It ✓", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        } else if (activeTab == 1) {
                            if (impQuestions.isEmpty()) {
                                Text(
                                    "No PYQ IMP questions linked to this chapter yet. Review your textbook concepts & derivations.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    impQuestions.forEach { q ->
                                        Surface(
                                            color = CurveColors.SurfaceElevated,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp)) {
                                                Text(q.questionText, style = MaterialTheme.typography.bodyMedium)
                                                Text(
                                                    "Asked ${q.frequencyCount}/${q.totalPapersAnalyzed} papers · ${q.estimatedMarks}M",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = CurveColors.AmberImp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = ch.quickNotes.ifBlank { "No quick notes saved yet. You can add formulas & photos on the Chapter Detail screen." },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            val paths = remember(ch.attachmentUrisJson) {
                                runCatching { Json.decodeFromString<List<String>>(ch.attachmentUrisJson) }.getOrDefault(emptyList())
                            }
                            if (paths.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    paths.forEach { path ->
                                        val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = "Formula",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(120.dp)
                                                    .clip(RoundedCornerShape(12.dp))
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // 4-Level Recall Rating Gate updating the Forgetting Curve
                val now = System.currentTimeMillis()
                val elapsedMinutes = max(1, (totalSecondsConfigured - remainingSeconds) / 60)

                Luxury3DCard(isGoldAccent = true) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = CurveColors.GoldChampagne)
                            Text("How well did you recall it?", style = MaterialTheme.typography.titleLarge)
                        }
                        Text(
                            "Your answer updates the forgetting curve and schedules the next reminder automatically.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (reviewedCount > 0) {
                            Surface(
                                color = CurveColors.GoldChampagne.copy(alpha = 0.18f),
                                shape = RoundedCornerShape(999.dp)
                            ) {
                                Text(
                                    "Flashcard check: $gotItCount / $reviewedCount got it",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = CurveColors.GoldDeep,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }

                        val ratingOptions = listOf(
                            Triple(ForgettingCurveEngine.RATING_FORGOT, "Forgot (Restart Curve)", CurveColors.RedCritical),
                            Triple(ForgettingCurveEngine.RATING_HARD, "Hard (Tighten Curve)", CurveColors.GoldDeep),
                            Triple(ForgettingCurveEngine.RATING_GOOD, "Good (Stay on Curve)", CurveColors.ObsidianBlack),
                            Triple(ForgettingCurveEngine.RATING_EASY, "Easy (Stretch Curve)", CurveColors.EmeraldMastered)
                        )

                        ratingOptions.forEach { (rating, label, btnColor) ->
                            val previewDays = ForgettingCurveEngine.previewNextIntervalDays(
                                chapter = ch,
                                recallRating = rating,
                                nowMillis = now,
                                examDateEpochDay = subject?.examDateEpochDay
                            )
                            val intervalText = if (previewDays < 1.0) "Later today" else "Next in ${previewDays.roundToInt()}d"
                            Button(
                                onClick = {
                                    scope.launch {
                                        repo.completeChapterRevision(
                                            chapterId = ch.id,
                                            recallRating = rating,
                                            durationMinutes = elapsedMinutes
                                        )
                                        onDone()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = btnColor.copy(alpha = 0.14f),
                                    contentColor = CurveColors.TextPrimary
                                )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(label, fontWeight = FontWeight.Bold, color = btnColor)
                                    Text(intervalText, style = MaterialTheme.typography.labelLarge, color = CurveColors.TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
