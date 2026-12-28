package com.curveguard.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.curveguard.app.ui.components.AppMode
import com.curveguard.app.ui.navigation.CurveGuardNavHost
import com.curveguard.app.ui.theme.CurveGuardTheme

class MainActivity : ComponentActivity() {

    private var pendingTimerChapterId by mutableStateOf<Long?>(null)
    private var requestedAppMode by mutableStateOf<AppMode?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        handleIntent(intent)

        val app = application as CurveGuardApp
        setContent {
            CurveGuardTheme {
                CurveGuardNavHost(
                    container = app.container,
                    initialChapterTimerId = pendingTimerChapterId,
                    requestedAppMode = requestedAppMode,
                    onConsumedInitialNav = { pendingTimerChapterId = null },
                    onConsumedAppMode = { requestedAppMode = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val chId = intent?.getLongExtra(EXTRA_NAV_CHAPTER_TIMER_ID, -1L) ?: -1L
        if (chId > 0L) {
            pendingTimerChapterId = chId
        }
        val openedViaVaultIcon = intent?.component?.className?.endsWith("VaultLauncherAlias") == true ||
            intent?.getBooleanExtra(EXTRA_OPEN_VAULT, false) == true
        if (openedViaVaultIcon) {
            requestedAppMode = AppMode.VAULT
        }
    }

    companion object {
        const val EXTRA_NAV_CHAPTER_TIMER_ID = "extra_nav_chapter_timer_id"
        const val EXTRA_OPEN_VAULT = "extra_open_vault"
    }
}
