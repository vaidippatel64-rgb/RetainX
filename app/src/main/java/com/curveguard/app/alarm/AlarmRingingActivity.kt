package com.curveguard.app.alarm

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.MainActivity
import com.curveguard.app.ui.theme.CurveGuardTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full-screen lock-screen alarm takeover with Balanced Strict Level 3 gating:
 * - No trivial 1-tap dismiss
 * - Start Revision launches directly into Revision Focus Timer
 * - Max 2 snoozes requiring a 3-second press-and-hold
 * - 1-tap "Unexpected Class (Mute 1 hr)" emergency escape
 */
class AlarmRingingActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockScreenDisplay()

        val chapterId = intent.getLongExtra(AlarmOrchestrator.EXTRA_CHAPTER_ID, -1L)
        val chapterTitle = intent.getStringExtra(AlarmOrchestrator.EXTRA_CHAPTER_TITLE) ?: "Chapter Due"
        val subjectName = intent.getStringExtra(AlarmOrchestrator.EXTRA_SUBJECT_NAME) ?: "Engineering"
        val subjectColor = intent.getLongExtra(AlarmOrchestrator.EXTRA_SUBJECT_COLOR, 0xFF22D3EE)
        val isImp = intent.getBooleanExtra(AlarmOrchestrator.EXTRA_IS_IMP, false)
        val retentionPct = intent.getIntExtra(AlarmOrchestrator.EXTRA_RETENTION_PCT, 78)
        val snoozeCount = intent.getIntExtra(AlarmOrchestrator.EXTRA_SNOOZE_COUNT, 0)
        val isTest = intent.getBooleanExtra(AlarmOrchestrator.EXTRA_IS_TEST_ALARM, false)

        val app = application as CurveGuardApp

        setContent {
            CurveGuardTheme {
                val scope = rememberCoroutineScope()
                AlarmRingingScreen(
                    subjectName = subjectName,
                    subjectColor = Color(subjectColor),
                    chapterTitle = chapterTitle,
                    isImp = isImp,
                    retentionPct = retentionPct,
                    snoozeCount = snoozeCount,
                    isTest = isTest,
                    onStartRevision = {
                        AlarmRingingService.stop(this)
                        val launchMain = Intent(this, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            if (chapterId > 0L) {
                                putExtra(MainActivity.EXTRA_NAV_CHAPTER_TIMER_ID, chapterId)
                            }
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            val km = getSystemService(KeyguardManager::class.java)
                            km?.requestDismissKeyguard(this, null)
                        }
                        startActivity(launchMain)
                        finish()
                    },
                    onHoldSnoozeComplete = {
                        scope.launch {
                            AlarmRingingService.stop(this@AlarmRingingActivity)
                            if (chapterId > 0L) {
                                app.container.studyRepository.incrementSnoozeForChapter(chapterId)
                            }
                            app.container.alarmOrchestrator.scheduleSnoozeAlarm(
                                delayMinutes = 10,
                                chapterId = chapterId,
                                chapterTitle = chapterTitle,
                                subjectName = subjectName,
                                subjectColor = subjectColor,
                                isImp = isImp,
                                retentionPercent = retentionPct,
                                snoozeCount = snoozeCount + 1
                            )
                            finish()
                        }
                    },
                    onUnexpectedClassMute = {
                        scope.launch {
                            AlarmRingingService.stop(this@AlarmRingingActivity)
                            app.container.studyRepository.muteTemporarily(60)
                            finish()
                        }
                    }
                )
            }
        }
    }

    private fun configureLockScreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
}

@Composable
private fun AlarmRingingScreen(
    subjectName: String,
    subjectColor: Color,
    chapterTitle: String,
    isImp: Boolean,
    retentionPct: Int,
    snoozeCount: Int,
    isTest: Boolean,
    onStartRevision: () -> Unit,
    onHoldSnoozeComplete: () -> Unit,
    onUnexpectedClassMute: () -> Unit
) {
    val maxSnoozes = 2
    val canSnooze = snoozeCount < maxSnoozes
    var isHolding by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }
    val animatedProgress by animateFloatAsState(targetValue = holdProgress, label = "snoozeHold")

    LaunchedEffect(isHolding) {
        if (!isHolding) {
            holdProgress = 0f
            return@LaunchedEffect
        }
        val stepMs = 50L
        val totalMs = 3000L
        var elapsed = 0L
        while (isHolding && elapsed < totalMs) {
            delay(stepMs)
            elapsed += stepMs
            holdProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
        }
        if (isHolding && elapsed >= totalMs) {
            isHolding = false
            onHoldSnoozeComplete()
        }
    }

    val bgGradient = Brush.verticalGradient(
        colors = listOf(
            if (isImp) Color(0xFF2B1408) else Color(0xFF0A1224),
            Color(0xFF070B14)
        )
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(bgGradient)
            .systemBarsPadding()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top status pill
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(subjectColor.copy(alpha = 0.18f))
                    .border(1.dp, subjectColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Rounded.Alarm, contentDescription = null, tint = subjectColor, modifier = Modifier.size(18.dp))
                Text(
                    text = if (isTest) "$subjectName · TEST ALARM" else subjectName.uppercase(),
                    color = subjectColor,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            if (isImp) {
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFFF59E0B).copy(alpha = 0.22f))
                        .border(1.dp, Color(0xFFF59E0B), RoundedCornerShape(50))
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Icon(
                        Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = Color(0xFFFBBF24),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "80/20 HIGH-YIELD IMP CHAPTER",
                        color = Color(0xFFFDE68A),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }

        // Center memory gauge & chapter title
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(144.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF131B2E))
                    .border(
                        width = 6.dp,
                        color = if (retentionPct < 80) Color(0xFFEF4444) else Color(0xFFF59E0B),
                        shape = CircleShape
                    )
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "$retentionPct%",
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Black,
                        color = if (retentionPct < 80) Color(0xFFF87171) else Color(0xFFFBBF24)
                    )
                    Text(
                        text = "MEMORY",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))
            Text(
                text = chapterTitle,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Forgetting curve threshold crossed. Start a 10-min focused revision to lock memory back to 100%.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFF94A3B8),
                textAlign = TextAlign.Center
            )
        }

        // Bottom Level 3 controls
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Button(
                onClick = onStartRevision,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF22D3EE),
                    contentColor = Color(0xFF04101B)
                )
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "START REVISION TIMER",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.sp
                )
            }

            // 3-second hold-to-snooze gate
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .pointerInput(canSnooze) {
                        if (!canSnooze) return@pointerInput
                        detectTapGestures(
                            onPress = {
                                isHolding = true
                                tryAwaitRelease()
                                isHolding = false
                            }
                        )
                    },
                color = Color(0xFF1A243B),
                shape = RoundedCornerShape(16.dp)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(animatedProgress)
                            .background(Color(0xFFF59E0B).copy(alpha = 0.45f))
                    )
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Snooze,
                            contentDescription = null,
                            tint = if (canSnooze) Color(0xFFFBBF24) else Color(0xFF64748B)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = if (canSnooze) {
                                "HOLD 3s TO SNOOZE 10 MIN ($snoozeCount/$maxSnoozes used)"
                            } else {
                                "SNOOZE LIMIT REACHED (2/2) — START REVISION"
                            },
                            color = if (canSnooze) Color(0xFFE2E8F0) else Color(0xFF64748B),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onUnexpectedClassMute,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Rounded.School, contentDescription = null, tint = Color(0xFF94A3B8))
                Spacer(modifier = Modifier.size(8.dp))
                Text(
                    text = "Unexpected Class / Outing (Mute 1 hr)",
                    color = Color(0xFFCBD5E1)
                )
            }
        }
    }
}
