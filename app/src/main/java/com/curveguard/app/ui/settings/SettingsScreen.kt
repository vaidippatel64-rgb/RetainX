package com.curveguard.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.BuildConfig
import com.curveguard.app.ai.GeminiApiClient
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.overlay.AiQuickSheetActivity
import com.curveguard.app.overlay.HoverAgentOverlayService
import com.curveguard.app.sync.AppUpdateInfo
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.components.PermissionHelper
import com.curveguard.app.ui.theme.CurveColors
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    container: AppContainer,
    onOpenWeeklyQuietHours: () -> Unit,
    onOpenReliabilitySetup: () -> Unit,
    onOpenDistractionShield: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    val syncServerRunning by container.localWebSyncServer.isRunning.collectAsStateWithLifecycle()
    val syncClientsCount by container.localWebSyncServer.connectedClients.collectAsStateWithLifecycle()

    var apiKeyInput by remember { mutableStateOf("") }
    var customModelInput by remember(settings.geminiModelId) { mutableStateOf(settings.geminiModelId) }
    var discoveredModels by remember { mutableStateOf(GeminiApiClient.RECOMMENDED_MODELS) }
    var aiStatusMsg by remember { mutableStateOf<String?>(null) }
    var backupMsg by remember { mutableStateOf<String?>(null) }
    var updateInfo by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var updateStatusMsg by remember { mutableStateOf<String?>(null) }
    var checkingUpdate by remember { mutableStateOf(false) }

    var cloudUrlInput by remember(settings.cloudSyncUrl) { mutableStateOf(settings.cloudSyncUrl) }
    var cloudCodeInput by remember(settings.cloudSyncCode) { mutableStateOf(settings.cloudSyncCode) }
    var cloudStatusMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        apiKeyInput = container.settingsRepository.getDecryptedApiKey()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            container.backupRepository.exportToUri(uri)
                .onSuccess { count -> backupMsg = "Exported $count chapters cleanly." }
                .onFailure { err -> backupMsg = "Export failed: ${err.message}" }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            container.backupRepository.importFromUri(uri)
                .onSuccess { count ->
                    container.alarmOrchestrator.rescheduleAll()
                    backupMsg = "Restored $count chapters from backup."
                }
                .onFailure { err -> backupMsg = "Import failed: ${err.message}" }
        }
    }

    val lanUrls = remember(syncServerRunning) { container.localWebSyncServer.getLocalUrls() }

    Scaffold(containerColor = CurveColors.CreamCanvas) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text("Settings, Web Sync & AI", style = MaterialTheme.typography.headlineSmall)
            }

            // Laptop Web Sync & Optional Cloud Sync (3D Obsidian & Gold Card)
            item {
                ObsidianGold3DCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Rounded.LaptopMac, contentDescription = null, tint = CurveColors.GoldLight)
                                Column {
                                    Text("Live Laptop Web Sync", style = MaterialTheme.typography.titleMedium, color = CurveColors.IvoryOnDark)
                                    Text(
                                        text = if (syncServerRunning) "Active · $syncClientsCount laptop tab(s) live" else "Server paused",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CurveColors.GoldLight
                                    )
                                }
                            }
                            Switch(
                                checked = settings.localSyncServerEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        container.settingsRepository.setLocalSyncServerEnabled(enabled)
                                        if (enabled) container.localWebSyncServer.start()
                                        else container.localWebSyncServer.stop()
                                    }
                                }
                            )
                        }

                        if (syncServerRunning) {
                            Text(
                                text = "Open on your laptop (USB via open-curveguard-web.ps1, or same Wi-Fi/Hotspot):\n" +
                                    lanUrls.joinToString("\n"),
                                style = MaterialTheme.typography.bodySmall,
                                color = CurveColors.IvoryOnDark.copy(alpha = 0.85f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = CurveColors.GoldLight)
                                Text("5G Cloud Sync (Optional Firebase RTDB)", style = MaterialTheme.typography.bodyMedium, color = CurveColors.IvoryOnDark)
                            }
                            Switch(
                                checked = settings.cloudSyncEnabled,
                                onCheckedChange = { enabled ->
                                    scope.launch {
                                        container.settingsRepository.setCloudSyncConfig(enabled, cloudUrlInput, cloudCodeInput)
                                    }
                                }
                            )
                        }

                        if (settings.cloudSyncEnabled || cloudUrlInput.isNotBlank()) {
                            OutlinedTextField(
                                value = cloudUrlInput,
                                onValueChange = { cloudUrlInput = it },
                                label = { Text("Firebase RTDB URL (optional)", color = CurveColors.GoldLight) },
                                placeholder = { Text("https://your-db.firebaseio.com") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = cloudCodeInput,
                                onValueChange = { cloudCodeInput = it },
                                label = { Text("Sync Room Code", color = CurveColors.GoldLight) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setCloudSyncConfig(true, cloudUrlInput, cloudCodeInput)
                                        cloudStatusMsg = "Syncing with Cloud DB..."
                                        container.cloudSyncManager.testConnectionAndSync(cloudUrlInput, cloudCodeInput)
                                            .onSuccess { msg -> cloudStatusMsg = msg }
                                            .onFailure { err -> cloudStatusMsg = "Cloud error: ${err.message}" }
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CurveColors.GoldChampagne,
                                    contentColor = CurveColors.ObsidianBlack
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save & Sync Cloud Now", fontWeight = FontWeight.Bold)
                            }
                            cloudStatusMsg?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall, color = CurveColors.GoldLight)
                            }
                        }
                    }
                }
            }

            // Navigation Cards: Weekly Quiet Schedule & Reliability Setup
            item {
                Luxury3DCard {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenWeeklyQuietHours)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = CurveColors.ObsidianBlack)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Weekly Class & Quiet Schedule", style = MaterialTheme.typography.titleMedium)
                                Text("Mon–Sun hourly template (overridable daily on Today tab)", style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = CurveColors.TextMuted)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenReliabilitySetup)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = CurveColors.GoldDeep)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Android 15 & Vivo Reliability Setup", style = MaterialTheme.typography.titleMedium)
                                Text("Lock-screen alarm, overlay permissions & 10s live alarm test", style = MaterialTheme.typography.bodySmall)
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = CurveColors.TextMuted)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenDistractionShield)
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = CurveColors.EmeraldMastered)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Level 4 Distraction Shield", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    if (settings.distractionShieldEnabled) "Active during timers · WhatsApp & Calls Always Allowed"
                                    else "Block Instagram/YouTube during timers (WhatsApp safe)",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = CurveColors.TextMuted)
                        }
                    }
                }
            }

            // Study & Level 3 Strictness Card
            item {
                Luxury3DCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Study & Level 3 Enforcement", style = MaterialTheme.typography.titleMedium)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Default Revision Timer", style = MaterialTheme.typography.bodyMedium)
                                Text("${settings.defaultRevisionTimerMinutes} minutes (increasable live during study)", style = MaterialTheme.typography.labelSmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository.setDefaultRevisionTimerMinutes(settings.defaultRevisionTimerMinutes - 5)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) { Text("-5m") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository.setDefaultRevisionTimerMinutes(settings.defaultRevisionTimerMinutes + 5)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) { Text("+5m") }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Overdue Floating Nag Interval", style = MaterialTheme.typography.bodyMedium)
                                Text("Every ${settings.nagIntervalMinutes} minutes outside Quiet hours", style = MaterialTheme.typography.labelSmall)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository.setNagIntervalMinutes(settings.nagIntervalMinutes - 5)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) { Text("-5m") }
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            container.settingsRepository.setNagIntervalMinutes(settings.nagIntervalMinutes + 5)
                                        }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                                ) { Text("+5m") }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Mini AI Hovering Orb", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text("Floating AI agent + Level 3 overdue nag over other apps", style = MaterialTheme.typography.labelSmall)
                            }
                            Switch(
                                checked = settings.hoverOrbEnabled,
                                onCheckedChange = { enabled ->
                                    if (enabled && !PermissionHelper.inspect(context).overlayGranted) {
                                        PermissionHelper.openOverlaySettings(context)
                                    } else {
                                        scope.launch {
                                            container.settingsRepository.setHoverOrbEnabled(enabled)
                                            HoverAgentOverlayService.syncStateIfActive(context, enabled)
                                        }
                                    }
                                }
                            )
                        }

                        AssistChip(
                            onClick = { context.startActivity(Intent(context, AiQuickSheetActivity::class.java)) },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
                            label = { Text("Open Mini AI Coach Sheet Now") }
                        )
                    }
                }
            }

            // Gemini AI Key & Model Selector Card
            item {
                Luxury3DCard(isGoldAccent = true) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Google AI Studio (Gemini) Config", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Encrypted at rest with AndroidKeyStore AES-GCM. Powers Syllabus PDF weightage sorting, PYQ 80/20 IMP analysis, and live AI swaps.",
                            style = MaterialTheme.typography.bodySmall
                        )

                        OutlinedTextField(
                            value = apiKeyInput,
                            onValueChange = { apiKeyInput = it },
                            label = { Text("Google AI Studio API Key") },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Text("Select Gemini Model:", style = MaterialTheme.typography.labelSmall)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            discoveredModels.forEach { model ->
                                FilterChip(
                                    selected = customModelInput == model,
                                    onClick = {
                                        customModelInput = model
                                        scope.launch { container.settingsRepository.setGeminiModelId(model) }
                                    },
                                    label = { Text(model) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = customModelInput,
                            onValueChange = { customModelInput = it },
                            label = { Text("Active / Custom Model ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val requested = customModelInput.trim().ifEmpty { "gemini-4-hydrogen" }
                                        container.settingsRepository.setApiKey(apiKeyInput)
                                        container.settingsRepository.setGeminiModelId(requested)
                                        aiStatusMsg = "Testing key with $requested..."
                                        container.geminiApiClient.testConnection(apiKeyInput, requested)
                                            .onSuccess { used ->
                                                aiStatusMsg = if (used == requested) {
                                                    "Connected! Verified model: $used"
                                                } else {
                                                    "Key valid! $requested busy/restricted right now — live fallback verified via $used."
                                                }
                                            }
                                            .onFailure { err -> aiStatusMsg = "Test failed: ${err.message}" }
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CurveColors.ObsidianBlack,
                                    contentColor = CurveColors.GoldLight
                                )
                            ) {
                                Text("Save & Test Key", fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        container.settingsRepository.setApiKey(apiKeyInput)
                                        aiStatusMsg = "Fetching available models..."
                                        container.geminiApiClient.listAvailableModels(apiKeyInput)
                                            .onSuccess { list ->
                                                if (list.isNotEmpty()) {
                                                    discoveredModels = (GeminiApiClient.RECOMMENDED_MODELS + list).distinct()
                                                    aiStatusMsg = "Loaded ${list.size} Gemini models from your key."
                                                } else {
                                                    aiStatusMsg = "No generateContent models returned."
                                                }
                                            }
                                            .onFailure { err -> aiStatusMsg = "Model fetch error: ${err.message}" }
                                    }
                                }
                            ) {
                                Text("Fetch Models")
                            }
                        }

                        aiStatusMsg?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = CurveColors.GoldDeep)
                        }
                    }
                }
            }

            // Local JSON Backup Card
            item {
                Luxury3DCard {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Backup, contentDescription = null, tint = CurveColors.ObsidianBlack)
                            Text("Offline Backup & Restore", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { exportLauncher.launch("curveguard_backup.json") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Export JSON") }
                            OutlinedButton(
                                onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) },
                                modifier = Modifier.weight(1f)
                            ) { Text("Import JSON") }
                        }
                        backupMsg?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = CurveColors.EmeraldMastered)
                        }
                    }
                }
            }

            // App Version & GitHub Releases Update Checker
            item {
                Luxury3DCard(isGoldAccent = updateInfo != null) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CloudSync, contentDescription = null, tint = CurveColors.GoldDeep)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("App Version & Updates", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Installed: RetainX v${BuildConfig.VERSION_NAME}",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = {
                                    if (checkingUpdate) return@Button
                                    checkingUpdate = true
                                    updateStatusMsg = "Checking GitHub Releases..."
                                    scope.launch {
                                        container.appUpdateChecker.checkForUpdate(
                                            currentVersion = BuildConfig.VERSION_NAME,
                                            forceRefresh = true
                                        ).onSuccess { found ->
                                            updateInfo = found
                                            updateStatusMsg = if (found != null) {
                                                "v${found.latestVersion} ready!"
                                            } else {
                                                "You're up to date (v${BuildConfig.VERSION_NAME})."
                                            }
                                        }.onFailure { err ->
                                            updateStatusMsg = "Update check failed: ${err.message}"
                                        }
                                        checkingUpdate = false
                                    }
                                },
                                enabled = !checkingUpdate,
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CurveColors.ObsidianBlack,
                                    contentColor = CurveColors.GoldLight
                                )
                            ) {
                                Text(if (checkingUpdate) "Checking..." else "Check for Updates")
                            }
                            updateInfo?.let { upd ->
                                OutlinedButton(
                                    onClick = {
                                        runCatching {
                                            val url = upd.apkDownloadUrl ?: upd.releaseUrl
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                        }
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Download APK")
                                }
                            }
                        }
                        updateStatusMsg?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (updateInfo != null) CurveColors.GoldDeep else CurveColors.EmeraldMastered
                            )
                        }
                    }
                }
            }
        }
    }
}
