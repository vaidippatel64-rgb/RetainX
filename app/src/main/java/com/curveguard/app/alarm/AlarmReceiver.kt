package com.curveguard.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.domain.QuietHoursEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as CurveGuardApp
        val isTest = intent.getBooleanExtra(AlarmOrchestrator.EXTRA_IS_TEST_ALARM, false)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (!isTest) {
                    val settings = app.container.settingsRepository.getSettings()
                    val weekly = app.container.database.quietHoursDao().getWeeklySlots()
                    val daily = app.container.database.quietHoursDao().getDailyOverrides()
                    val isQuiet = QuietHoursEngine.isQuietAt(
                        epochMillis = System.currentTimeMillis(),
                        weeklySlots = weekly,
                        dailyOverrides = daily,
                        muteUntilEpochMillis = settings.muteUntilEpochMillis
                    )
                    if (isQuiet) {
                        // Silently defer to next Free hour if user turned on Quiet / Mute
                        app.container.alarmOrchestrator.rescheduleAll()
                        return@launch
                    }
                }

                val serviceIntent = Intent(context, AlarmRingingService::class.java).apply {
                    putExtras(intent)
                }
                ContextCompat.startForegroundService(context, serviceIntent)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
