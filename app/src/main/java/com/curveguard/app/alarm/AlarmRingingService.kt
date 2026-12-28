package com.curveguard.app.alarm

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.R

class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        if (action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val chapterId = intent?.getLongExtra(AlarmOrchestrator.EXTRA_CHAPTER_ID, -1L) ?: -1L
        val chapterTitle = intent?.getStringExtra(AlarmOrchestrator.EXTRA_CHAPTER_TITLE) ?: "Revision Due"
        val subjectName = intent?.getStringExtra(AlarmOrchestrator.EXTRA_SUBJECT_NAME) ?: "CurveGuard"
        val subjectColor = intent?.getLongExtra(AlarmOrchestrator.EXTRA_SUBJECT_COLOR, 0xFF22D3EE) ?: 0xFF22D3EE
        val isImp = intent?.getBooleanExtra(AlarmOrchestrator.EXTRA_IS_IMP, false) ?: false
        val retentionPct = intent?.getIntExtra(AlarmOrchestrator.EXTRA_RETENTION_PCT, 80) ?: 80
        val snoozeCount = intent?.getIntExtra(AlarmOrchestrator.EXTRA_SNOOZE_COUNT, 0) ?: 0
        val isTest = intent?.getBooleanExtra(AlarmOrchestrator.EXTRA_IS_TEST_ALARM, false) ?: false

        val activityIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(AlarmOrchestrator.EXTRA_CHAPTER_ID, chapterId)
            putExtra(AlarmOrchestrator.EXTRA_CHAPTER_TITLE, chapterTitle)
            putExtra(AlarmOrchestrator.EXTRA_SUBJECT_NAME, subjectName)
            putExtra(AlarmOrchestrator.EXTRA_SUBJECT_COLOR, subjectColor)
            putExtra(AlarmOrchestrator.EXTRA_IS_IMP, isImp)
            putExtra(AlarmOrchestrator.EXTRA_RETENTION_PCT, retentionPct)
            putExtra(AlarmOrchestrator.EXTRA_SNOOZE_COUNT, snoozeCount)
            putExtra(AlarmOrchestrator.EXTRA_IS_TEST_ALARM, isTest)
        }

        val fullScreenPending = PendingIntent.getActivity(
            this,
            2001,
            activityIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val titlePrefix = if (isImp) "🔥 80/20 IMP DUE: " else "Revision Alarm: "
        val notification: Notification = NotificationCompat.Builder(this, CurveGuardApp.CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_curve)
            .setContentTitle("$titlePrefix$chapterTitle")
            .setContentText("$subjectName · Memory at $retentionPct% — Tap to start revision")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPending, true)
            .setContentIntent(fullScreenPending)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        acquireWakeLock()
        startAlarmAudioAndVibration()

        // Directly launch full-screen activity as well (works reliably when unlocked or granted FSI)
        runCatching { startActivity(activityIntent) }

        return START_NOT_STICKY
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (wakeLock == null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "CurveGuard::AlarmWakeLock")
                .apply { setReferenceCounted(false) }
        }
        wakeLock?.acquire(3 * 60 * 1000L)
    }

    private fun startAlarmAudioAndVibration() {
        if (mediaPlayer == null) {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            mediaPlayer = runCatching {
                MediaPlayer().apply {
                    setDataSource(this@AlarmRingingService, uri)
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    isLooping = true
                    prepare()
                    start()
                }
            }.getOrNull()
        }

        val vib = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator = vib
        val pattern = longArrayOf(0L, 600L, 400L, 600L, 800L)
        vib.vibrate(VibrationEffect.createWaveform(pattern, 0))
    }

    override fun onDestroy() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        runCatching {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 4101
        const val ACTION_STOP = "com.curveguard.app.STOP_ALARM"

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmRingingService::class.java))
        }
    }
}
