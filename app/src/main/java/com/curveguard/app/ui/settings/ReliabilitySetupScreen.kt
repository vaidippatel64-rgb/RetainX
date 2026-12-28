package com.curveguard.app.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.curveguard.app.AppContainer
import com.curveguard.app.overlay.HoverAgentOverlayService
import com.curveguard.app.ui.components.PermissionHelper
import com.curveguard.app.ui.theme.CurveColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReliabilitySetupScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var perms by remember { mutableStateOf(PermissionHelper.inspect(context)) }
    var testMessage by remember { mutableStateOf<String?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHelper.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        perms = PermissionHelper.inspect(context)
    }

    Scaffold(
        containerColor = CurveColors.BgDark,
        topBar = {
            TopAppBar(
                title = { Text("Android 15 & Vivo Reliability") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = CurveColors.BgDark),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(
                    "Grant these 5 Android 15 permissions so CurveGuard's lock-screen alarms and Level 3 floating overdue overlays never get silenced by Vivo Funtouch OS.",
                    style = MaterialTheme.typography.bodySmall
                )
            }

            item {
                PermissionRowCard(
                    title = "1. Notifications",
                    subtitle = "Required for alarm alerts and active overlay service",
                    granted = perms.notificationsGranted,
                    onGrant = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            PermissionHelper.openNotificationSettings(context)
                        }
                    }
                )
            }

            item {
                PermissionRowCard(
                    title = "2. Exact Alarms & Reminders",
                    subtitle = "Lets AlarmManager wake the phone at the exact study hour",
                    granted = perms.exactAlarmGranted,
                    onGrant = { PermissionHelper.openExactAlarmSettings(context) }
                )
            }

            item {
                PermissionRowCard(
                    title = "3. Full-Screen Lock-Screen Alarm",
                    subtitle = "Android 14/15 gate for waking over lock screen like an alarm clock",
                    granted = perms.fullScreenIntentGranted,
                    onGrant = { PermissionHelper.openFullScreenIntentSettings(context) }
                )
            }

            item {
                PermissionRowCard(
                    title = "4. Display Over Other Apps",
                    subtitle = "Powers Level 3 overdue nag cards & Mini AI Hovering Orb",
                    granted = perms.overlayGranted,
                    onGrant = { PermissionHelper.openOverlaySettings(context) }
                )
            }

            item {
                PermissionRowCard(
                    title = "5. Unrestricted Battery",
                    subtitle = "Stops Doze & Vivo background killer from pausing alarms",
                    granted = perms.batteryUnrestricted,
                    onGrant = { PermissionHelper.requestBatteryOptimizationIgnore(context) }
                )
            }

            item {
                PermissionRowCard(
                    title = "6. Usage Access (Level 4 Distraction Shield)",
                    subtitle = "Only checks blocked distractions during active study timers — WhatsApp, Phone & Messages are ALWAYS allowed.",
                    granted = perms.usageAccessGranted,
                    onGrant = { PermissionHelper.openUsageAccessSettings(context) }
                )
            }

            // Vivo Funtouch OS Extra Tip Card
            item {
                Surface(
                    color = CurveColors.SurfaceCard,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Vivo / iQOO Funtouch OS Tip", style = MaterialTheme.typography.titleMedium, color = CurveColors.AmberImpLight)
                        Text(
                            "In Vivo App Info -> Battery -> choose 'Unrestricted', and enable 'Auto-start' in iManager / Background Permissions for rock-solid overnight reliability.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedButton(onClick = { PermissionHelper.openAppDetails(context) }) {
                            Text("Open App Info Settings")
                        }
                    }
                }
            }

            // Live Level 3 Test Bench
            item {
                Surface(
                    color = CurveColors.SurfaceElevated,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, CurveColors.CyanAccent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Live Level 3 Verification Bench", style = MaterialTheme.typography.titleMedium)
                        Button(
                            onClick = {
                                container.alarmOrchestrator.scheduleTestAlarmInSeconds(10)
                                testMessage = "Test alarm armed for 10 seconds from now — lock your phone screen to verify!"
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CurveColors.ObsidianBlack,
                                contentColor = CurveColors.GoldLight
                            )
                        ) {
                            Icon(Icons.Rounded.Alarm, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Full-Screen Alarm in 10s", fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                if (!perms.overlayGranted) {
                                    PermissionHelper.openOverlaySettings(context)
                                } else {
                                    HoverAgentOverlayService.triggerTestNag(context)
                                    testMessage = "Triggered Level 3 Overdue Floating Card — switch apps or view top of screen!"
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Layers, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Floating Overdue Overlay Now")
                        }

                        testMessage?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = CurveColors.EmeraldMastered)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRowCard(
    title: String,
    subtitle: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Surface(
        color = CurveColors.SurfaceCard,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                if (granted) CurveColors.EmeraldMastered.copy(alpha = 0.45f) else CurveColors.AmberImp.copy(alpha = 0.5f),
                RoundedCornerShape(14.dp)
            )
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
                contentDescription = null,
                tint = if (granted) CurveColors.EmeraldMastered else CurveColors.AmberImp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
            }
            if (!granted) {
                Button(onClick = onGrant, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                    Text("Grant")
                }
            } else {
                Text("OK", color = CurveColors.EmeraldMastered, fontWeight = FontWeight.Bold)
            }
        }
    }
}
