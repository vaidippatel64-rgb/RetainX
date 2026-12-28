package com.curveguard.app.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.curveguard.app.CurveGuardApp
import com.curveguard.app.overlay.HoverAgentOverlayService
import com.curveguard.app.widget.CurveGuardWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val app = context.applicationContext as CurveGuardApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.container.alarmOrchestrator.rescheduleAll()
                CurveGuardWidget.refreshAll(context)
                val settings = app.container.settingsRepository.getSettings()
                if (settings.hoverOrbEnabled) {
                    HoverAgentOverlayService.syncStateIfActive(context, true)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
