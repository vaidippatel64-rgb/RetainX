package com.curveguard.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import com.curveguard.app.ai.GeminiApiClient
import com.curveguard.app.ai.Pyq8020Analyzer
import com.curveguard.app.ai.StudyCoachAgent
import com.curveguard.app.ai.SyllabusPdfParser
import com.curveguard.app.alarm.AlarmOrchestrator
import com.curveguard.app.alarm.DailyPlanRefreshWorker
import com.curveguard.app.audio.CommuteAudioPlayer
import com.curveguard.app.data.StudyRepository
import com.curveguard.app.data.local.BackupRepository
import com.curveguard.app.data.local.CurveGuardDatabase
import com.curveguard.app.data.local.SettingsRepository
import com.curveguard.app.data.local.UndoRedoManager
import com.curveguard.app.overlay.HoverAgentOverlayService
import com.curveguard.app.sync.AppUpdateChecker
import com.curveguard.app.sync.CloudSyncManager
import com.curveguard.app.sync.LocalWebSyncServer
import com.curveguard.app.widget.CurveGuardWidget
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(private val app: Application) {
    val database: CurveGuardDatabase = CurveGuardDatabase.build(app)
    val settingsRepository: SettingsRepository = SettingsRepository(app)
    val geminiApiClient: GeminiApiClient = GeminiApiClient()
    val appUpdateChecker: AppUpdateChecker = AppUpdateChecker()
    val syllabusPdfParser: SyllabusPdfParser = SyllabusPdfParser(geminiApiClient)
    val pyq8020Analyzer: Pyq8020Analyzer = Pyq8020Analyzer(geminiApiClient)
    val coachAgent: StudyCoachAgent = StudyCoachAgent(geminiApiClient)
    val backupRepository: BackupRepository = BackupRepository(app, database, settingsRepository)
    val undoRedoManager: UndoRedoManager = UndoRedoManager()
    val commuteAudioPlayer: CommuteAudioPlayer by lazy { CommuteAudioPlayer(app) }

    val alarmOrchestrator: AlarmOrchestrator by lazy {
        AlarmOrchestrator(app, database, settingsRepository)
    }

    val localWebSyncServer: LocalWebSyncServer by lazy {
        LocalWebSyncServer(app, studyRepository, coachAgent)
    }

    val cloudSyncManager: CloudSyncManager by lazy {
        CloudSyncManager(
            database = database,
            settingsRepository = settingsRepository,
            onRemoteApplied = {
                alarmOrchestrator.rescheduleAll()
                CurveGuardWidget.refreshAll(app)
                localWebSyncServer.broadcastChange()
            }
        )
    }

    val studyRepository: StudyRepository by lazy {
        StudyRepository(
            db = database,
            settingsRepository = settingsRepository,
            coachAgent = coachAgent,
            undoRedoManager = undoRedoManager,
            onScheduleMutated = {
                alarmOrchestrator.rescheduleAll()
                CurveGuardWidget.refreshAll(app)
                HoverAgentOverlayService.syncStateIfActive(app, settingsRepository.getSettings().hoverOrbEnabled)
                localWebSyncServer.broadcastChange()
                cloudSyncManager.schedulePush()
            }
        )
    }
}

class CurveGuardApp : Application() {
    lateinit var container: AppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        PDFBoxResourceLoader.init(applicationContext)
        createNotificationChannels()
        container = AppContainer(this)

        appScope.launch {
            container.studyRepository.ensureDefaultsSeeded()
            container.alarmOrchestrator.rescheduleAll()
            DailyPlanRefreshWorker.enqueuePeriodic(this@CurveGuardApp)
            val settings = container.settingsRepository.getSettings()
            if (settings.hoverOrbEnabled) {
                HoverAgentOverlayService.syncStateIfActive(this@CurveGuardApp, true)
            }
            if (settings.localSyncServerEnabled) {
                container.localWebSyncServer.start()
            }
            container.cloudSyncManager.startPollingLoop()
        }
    }

    private fun createNotificationChannels() {
        val nm = getSystemService(NotificationManager::class.java) ?: return

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val alarmAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val alarmChannel = NotificationChannel(
            CHANNEL_ALARM,
            "Strict Revision Alarms",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen lock-screen alarms for overdue and IMP study chapters"
            setSound(alarmSound, alarmAudio)
            enableVibration(true)
            setBypassDnd(true)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val overlayChannel = NotificationChannel(
            CHANNEL_OVERLAY,
            "Hovering AI & Nag Service",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Keeps the Mini AI Hovering Orb and overdue escalation active during Free hours"
            setShowBadge(false)
        }

        val reminderChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Daily Plan & IMP Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "General roadmap updates and IMP day summaries"
        }

        nm.createNotificationChannel(alarmChannel)
        nm.createNotificationChannel(overlayChannel)
        nm.createNotificationChannel(reminderChannel)
    }

    companion object {
        const val CHANNEL_ALARM = "curveguard_alarm"
        const val CHANNEL_OVERLAY = "curveguard_overlay"
        const val CHANNEL_REMINDERS = "curveguard_reminders"
    }
}
