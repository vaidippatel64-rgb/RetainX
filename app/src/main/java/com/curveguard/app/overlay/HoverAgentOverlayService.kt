package com.curveguard.app.overlay

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.MainActivity
import com.curveguard.app.R
import com.curveguard.app.domain.DistractionShieldPolicy
import com.curveguard.app.domain.ForgettingCurveEngine
import com.curveguard.app.domain.QuietHoursEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Android 15 specialUse foreground service hosting both:
 * 1) Collapsible Mini AI Hovering Orb (opens AiQuickSheetActivity)
 * 2) Level 3 Repeating Floating Overdue Nag Card (respecting Class / Quiet hours)
 */
class HoverAgentOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var monitorJob: Job? = null
    private var shieldJob: Job? = null

    private var orbView: View? = null
    private var orbParams: WindowManager.LayoutParams? = null
    private var nagCardView: View? = null
    private var shieldCurtainView: View? = null
    private var lastNagShownMillis: Long = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val openMainIntent = PendingIntent.getActivity(
            this,
            3001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CurveGuardApp.CHANNEL_OVERLAY)
            .setSmallIcon(R.drawable.ic_stat_curve)
            .setContentTitle("CurveGuard AI Monitor Active")
            .setContentText("Hovering AI coach & Level 3 overdue reminders follow your Quiet Hours.")
            .setOngoing(true)
            .setContentIntent(openMainIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val forceTestNag = intent?.getBooleanExtra(EXTRA_TEST_NAG, false) ?: false
        if (forceTestNag) {
            showTestNagNow()
        }

        startMonitoringLoop()
        startShieldLoop()
        return START_STICKY
    }

    private fun startMonitoringLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                refreshOverlayState()
                delay(30_000L)
            }
        }
    }

    private suspend fun refreshOverlayState() {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        val app = applicationContext as CurveGuardApp
        val settings = app.container.settingsRepository.getSettings()
        val weekly = app.container.database.quietHoursDao().getWeeklySlots()
        val daily = app.container.database.quietHoursDao().getDailyOverrides()
        val now = System.currentTimeMillis()
        val isQuiet = QuietHoursEngine.isQuietAt(
            epochMillis = now,
            weeklySlots = weekly,
            dailyOverrides = daily,
            muteUntilEpochMillis = settings.muteUntilEpochMillis
        )

        if (isQuiet) {
            detachOrb()
            detachNagCard()
            return
        }

        val chapters = app.container.database.chapterDao().getAll()
        val subjects = app.container.database.subjectDao().getAll().associateBy { it.id }
        val overdue = chapters
            .filter { ForgettingCurveEngine.isOverdue(it, now) }
            .sortedWith(
                compareByDescending<com.curveguard.app.data.local.ChapterEntity> { it.isImpChapter }
                    .thenBy { ForgettingCurveEngine.currentRetention(it, now) }
            )

        if (settings.hoverOrbEnabled) {
            attachOrUpdateOrb(
                overdueCount = overdue.size,
                hasImpOverdue = overdue.any { it.isImpChapter }
            )
        } else {
            detachOrb()
        }

        // Trigger Level 3 overdue nag card every nagIntervalMinutes when overdue chapters exist
        val intervalMs = settings.nagIntervalMinutes.coerceAtLeast(5) * 60_000L
        if (overdue.isNotEmpty() && (now - lastNagShownMillis >= intervalMs)) {
            val top = overdue.first()
            val subjName = subjects[top.subjectId]?.name ?: "Study"
            val pct = (ForgettingCurveEngine.currentRetention(top, now) * 100).roundToInt()
            lastNagShownMillis = now
            showNagCard(
                chapterId = top.id,
                chapterTitle = top.title,
                subjectName = subjName,
                isImp = top.isImpChapter,
                retentionPct = pct
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachOrUpdateOrb(overdueCount: Int, hasImpOverdue: Boolean) {
        val label = when {
            overdueCount > 0 && hasImpOverdue -> "🔥 $overdueCount IMP"
            overdueCount > 0 -> "⚠ $overdueCount Due"
            else -> "AI ✓"
        }
        val borderColor = when {
            hasImpOverdue -> Color.parseColor("#C59B38")
            overdueCount > 0 -> Color.parseColor("#B91C1C")
            else -> Color.parseColor("#E7CC80")
        }

        val existing = orbView as? TextView
        if (existing != null) {
            existing.text = label
            (existing.background as? GradientDrawable)?.setStroke(dp(2), borderColor)
            return
        }

        val pill = TextView(this).apply {
            text = label
            setTextColor(Color.WHITE)
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(8), dp(12), dp(8))
            elevation = dp(8).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#F2121217"))
                setStroke(dp(2), borderColor)
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = dp(12)
            y = dp(220)
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false

        pill.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (downX - event.rawX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (abs(dx) > dp(4) || abs(dy) > dp(4)) moved = true
                    params.x = (startX + dx).coerceAtLeast(0)
                    params.y = (startY + dy).coerceAtLeast(dp(40))
                    runCatching { windowManager.updateViewLayout(pill, params) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        val sheetIntent = Intent(this, AiQuickSheetActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(sheetIntent)
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            windowManager.addView(pill, params)
            orbView = pill
            orbParams = params
        }
    }

    private fun showTestNagNow() {
        lastNagShownMillis = System.currentTimeMillis()
        showNagCard(
            chapterId = -1L,
            chapterTitle = "Virtual Memory & Page Replacement (Test)",
            subjectName = "Operating Systems",
            isImp = true,
            retentionPct = 76
        )
    }

    private fun showNagCard(
        chapterId: Long,
        chapterTitle: String,
        subjectName: String,
        isImp: Boolean,
        retentionPct: Int
    ) {
        detachNagCard()
        if (!Settings.canDrawOverlays(this)) return

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(18).toFloat()
                setColor(Color.parseColor("#F7121217"))
                setStroke(
                    dp(2),
                    if (isImp) Color.parseColor("#C59B38") else Color.parseColor("#B91C1C")
                )
            }
        }

        val header = TextView(this).apply {
            text = if (isImp) "🔥 80/20 IMP OVERDUE · $subjectName" else "⚠ MEMORY DROPPING · $subjectName"
            setTextColor(if (isImp) Color.parseColor("#FBBF24") else Color.parseColor("#F87171"))
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
        }
        val title = TextView(this).apply {
            text = "$chapterTitle ($retentionPct% retention)"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(4), 0, dp(10))
        }

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        val startBtn = Button(this).apply {
            text = "Start Revision"
            textSize = 12f
            setTextColor(Color.parseColor("#121217"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#E7CC80"))
            setOnClickListener {
                detachNagCard()
                val launch = Intent(this@HoverAgentOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    if (chapterId > 0L) putExtra(MainActivity.EXTRA_NAV_CHAPTER_TIMER_ID, chapterId)
                }
                startActivity(launch)
            }
        }

        val muteBtn = Button(this).apply {
            text = "Class (Mute 1h)"
            textSize = 12f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#334155"))
            setOnClickListener {
                detachNagCard()
                val app = applicationContext as CurveGuardApp
                serviceScope.launch(Dispatchers.IO) {
                    app.container.studyRepository.muteTemporarily(60)
                }
            }
        }

        val aiBtn = Button(this).apply {
            text = "AI Swap"
            textSize = 12f
            setTextColor(Color.parseColor("#FDE68A"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#1E293B"))
            setOnClickListener {
                detachNagCard()
                val sheet = Intent(this@HoverAgentOverlayService, AiQuickSheetActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    putExtra(AiQuickSheetActivity.EXTRA_INITIAL_PROMPT, "Swap '$chapterTitle' with another chapter")
                }
                startActivity(sheet)
            }
        }

        btnRow.addView(startBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f).apply {
            marginEnd = dp(6)
        })
        btnRow.addView(aiBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f).apply {
            marginEnd = dp(6)
        })
        btnRow.addView(muteBtn, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f))

        container.addView(header)
        container.addView(title)
        container.addView(btnRow)

        val params = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(28),
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(48)
        }

        runCatching {
            windowManager.addView(container, params)
            nagCardView = container
        }
    }

    private fun startShieldLoop() {
        shieldJob?.cancel()
        shieldJob = serviceScope.launch {
            while (isActive) {
                evaluateDistractionShield()
                delay(1_500L)
            }
        }
    }

    private suspend fun evaluateDistractionShield() {
        if (!Settings.canDrawOverlays(this)) {
            detachShieldCurtain()
            return
        }
        val session = ActiveFocusSessionStore.state.value
        val app = applicationContext as CurveGuardApp
        val settings = app.container.settingsRepository.getSettings()
        val now = System.currentTimeMillis()
        val emergencyPassActive = session.emergencyPassUntilMillis > now

        if (!session.isActive || !settings.distractionShieldEnabled || emergencyPassActive) {
            detachShieldCurtain()
            return
        }

        if (!hasUsageStatsPermission()) {
            detachShieldCurtain()
            return
        }

        val foregroundPkg = detectRecentForegroundPackage(now)
        val blockedSet = DistractionShieldPolicy.parseCsvSet(settings.blockedPackagesCsv)
        val allowedSet = DistractionShieldPolicy.parseCsvSet(settings.allowedPackagesCsv)

        val shouldBlock = DistractionShieldPolicy.shouldBlockPackage(
            packageName = foregroundPkg,
            shieldEnabled = settings.distractionShieldEnabled,
            sessionActive = session.isActive,
            emergencyPassActive = false,
            blockedPackages = blockedSet,
            allowedPackages = allowedSet
        )
        if (shouldBlock) {
            showShieldCurtain(session, foregroundPkg)
        } else {
            detachShieldCurtain()
        }
    }

    private fun hasUsageStatsPermission(): Boolean {
        val appOps = getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        } else {
            appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    private fun detectRecentForegroundPackage(nowMillis: Long): String {
        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return ""
        val events = runCatching { usm.queryEvents(nowMillis - 10_000L, nowMillis) }.getOrNull() ?: return ""
        val evt = UsageEvents.Event()
        var latestPkg = ""
        var latestTs = 0L
        while (events.hasNextEvent()) {
            events.getNextEvent(evt)
            val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                evt.eventType == UsageEvents.Event.ACTIVITY_RESUMED
            } else {
                @Suppress("DEPRECATION")
                evt.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
            }
            if (isResumed && evt.timeStamp >= latestTs && !evt.packageName.isNullOrBlank()) {
                latestTs = evt.timeStamp
                latestPkg = evt.packageName
            }
        }
        return latestPkg
    }

    private fun showShieldCurtain(session: ActiveFocusSession, blockedPkg: String) {
        if (!Settings.canDrawOverlays(this)) return
        if (shieldCurtainView != null) {
            val timerLabel = shieldCurtainView?.findViewWithTag<TextView>("cg_shield_timer")
            val mins = session.remainingSeconds / 60
            val secs = session.remainingSeconds % 60
            timerLabel?.text = "Focus Time Remaining: %02d:%02d".format(mins, secs)
            return
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(48), dp(28), dp(48))
            setBackgroundColor(Color.parseColor("#FA121217"))
        }

        val badge = TextView(this).apply {
            text = "🛡️ LEVEL 4 FOCUS SHIELD · WHATSAPP ALWAYS ALLOWED"
            setTextColor(Color.parseColor("#E7CC80"))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val title = TextView(this).apply {
            text = "Stay Focused on ${session.subjectName.ifBlank { "Your Study" }}"
            setTextColor(Color.parseColor("#FAF6EE"))
            textSize = 23f
            typeface = Typeface.SERIF
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(6))
        }
        val chapterText = TextView(this).apply {
            text = session.chapterTitle
            setTextColor(Color.parseColor("#E7CC80"))
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        }
        val mins = session.remainingSeconds / 60
        val secs = session.remainingSeconds % 60
        val timerText = TextView(this).apply {
            tag = "cg_shield_timer"
            text = "Focus Time Remaining: %02d:%02d".format(mins, secs)
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.MONOSPACE
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        val blockedHint = TextView(this).apply {
            text = "Blocked distraction: $blockedPkg (Phone, Messages & WhatsApp remain open anytime)"
            setTextColor(Color.parseColor("#CFC6B4"))
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(24))
        }

        val returnBtn = Button(this).apply {
            text = "Return to Study Timer"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#121217"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#E7CC80"))
            setPadding(dp(20), dp(14), dp(20), dp(14))
            setOnClickListener {
                detachShieldCurtain()
                val launch = Intent(this@HoverAgentOverlayService, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    if (session.chapterId > 0L) putExtra(MainActivity.EXTRA_NAV_CHAPTER_TIMER_ID, session.chapterId)
                }
                startActivity(launch)
            }
        }

        val passBtn = Button(this).apply {
            text = "Emergency 2-Min Pass"
            textSize = 13f
            setTextColor(Color.parseColor("#FAF6EE"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#2A2A36"))
            setOnClickListener {
                ActiveFocusSessionStore.grantEmergencyPass(2)
                detachShieldCurtain()
            }
        }

        val stopBtn = Button(this).apply {
            text = "End Focus Session"
            textSize = 12f
            setTextColor(Color.parseColor("#FCA5A5"))
            backgroundTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#3F1D1D"))
            setOnClickListener {
                ActiveFocusSessionStore.stopSession()
                detachShieldCurtain()
            }
        }

        root.addView(badge)
        root.addView(title)
        root.addView(chapterText)
        root.addView(timerText)
        root.addView(blockedHint)
        root.addView(returnBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(10)
        })
        root.addView(passBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(8)
        })
        root.addView(stopBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )

        runCatching {
            windowManager.addView(root, params)
            shieldCurtainView = root
        }
    }

    private fun detachShieldCurtain() {
        shieldCurtainView?.let { runCatching { windowManager.removeView(it) } }
        shieldCurtainView = null
    }

    private fun detachOrb() {
        orbView?.let { runCatching { windowManager.removeView(it) } }
        orbView = null
        orbParams = null
    }

    private fun detachNagCard() {
        nagCardView?.let { runCatching { windowManager.removeView(it) } }
        nagCardView = null
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onDestroy() {
        monitorJob?.cancel()
        shieldJob?.cancel()
        serviceScope.cancel()
        detachOrb()
        detachNagCard()
        detachShieldCurtain()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4201
        const val EXTRA_TEST_NAG = "extra_test_nag"

        fun syncStateIfActive(context: Context, enabled: Boolean) {
            if (!enabled && !ActiveFocusSessionStore.state.value.isActive) {
                context.stopService(Intent(context, HoverAgentOverlayService::class.java))
                return
            }
            if (!Settings.canDrawOverlays(context)) {
                context.stopService(Intent(context, HoverAgentOverlayService::class.java))
                return
            }
            val intent = Intent(context, HoverAgentOverlayService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun startForFocusShield(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, HoverAgentOverlayService::class.java)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun triggerTestNag(context: Context) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, HoverAgentOverlayService::class.java).apply {
                putExtra(EXTRA_TEST_NAG, true)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }
    }
}
