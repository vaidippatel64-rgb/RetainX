package com.curveguard.app.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.curveguard.app.AppContainer
import com.curveguard.app.data.local.AppSettings
import com.curveguard.app.domain.DistractionShieldPolicy
import com.curveguard.app.ui.components.Luxury3DCard
import com.curveguard.app.ui.components.ObsidianGold3DCard
import com.curveguard.app.ui.components.PermissionHelper
import com.curveguard.app.ui.theme.CurveColors
import kotlinx.coroutines.launch

private data class LaunchAppEntry(
    val packageName: String,
    val label: String,
    val isEmergencyWhitelisted: Boolean
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DistractionShieldScreen(
    container: AppContainer,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by container.settingsRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = AppSettings())
    var perms by remember { mutableStateOf(PermissionHelper.inspect(context)) }
    var searchQuery by remember { mutableStateOf("") }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                perms = PermissionHelper.inspect(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val installedApps = remember {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN, null).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }
            .getOrDefault(emptyList())
        val map = linkedMapOf<String, LaunchAppEntry>()
        for (ri in resolved) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName) continue
            val lbl = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            map[pkg] = LaunchAppEntry(
                packageName = pkg,
                label = lbl,
                isEmergencyWhitelisted = pkg in DistractionShieldPolicy.EMERGENCY_ALWAYS_ALLOWED_PACKAGES
            )
        }
        // Include preset apps even if not returned by launcher query
        val knownLabels = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.instagram.android" to "Instagram",
            "com.google.android.youtube" to "YouTube",
            "com.snapchat.android" to "Snapchat",
            "com.facebook.katana" to "Facebook",
            "com.reddit.android" to "Reddit",
            "com.netflix.mediaclient" to "Netflix"
        )
        knownLabels.forEach { (pkg, lbl) ->
            if (!map.containsKey(pkg)) {
                map[pkg] = LaunchAppEntry(
                    packageName = pkg,
                    label = lbl,
                    isEmergencyWhitelisted = pkg in DistractionShieldPolicy.EMERGENCY_ALWAYS_ALLOWED_PACKAGES
                )
            }
        }
        map.values.sortedWith(
            compareByDescending<LaunchAppEntry> { it.isEmergencyWhitelisted }
                .thenBy { it.label.lowercase() }
        )
    }

    val blockedSet = remember(settings.blockedPackagesCsv) {
        DistractionShieldPolicy.parseCsvSet(settings.blockedPackagesCsv)
    }
    val emergencyList = remember(installedApps) { installedApps.filter { it.isEmergencyWhitelisted } }
    val otherApps = remember(installedApps, searchQuery) {
        val q = searchQuery.trim().lowercase()
        installedApps.filter { !it.isEmergencyWhitelisted }
            .filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
            .sortedWith(
                compareByDescending<LaunchAppEntry> { it.packageName in blockedSet }
                    .thenBy { it.label.lowercase() }
            )
    }

    Scaffold(
        containerColor = CurveColors.CreamCanvas,
        topBar = {
            TopAppBar(
                title = { Text("Level 4 Distraction Shield") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = CurveColors.CreamCanvas,
                    titleContentColor = CurveColors.TextPrimary
                ),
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
                ObsidianGold3DCard {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = CurveColors.GoldLight)
                            Text(
                                "Focus Shield · WhatsApp & Calls Safe",
                                style = MaterialTheme.typography.titleMedium,
                                color = CurveColors.GoldLight
                            )
                        }
                        Text(
                            "Only activates while your Revision Focus Timer is actively ticking. Uses Android Usage Access (app package name only—zero chat or message reading). WhatsApp, Phone, Messages & PDF readers remain open for emergencies.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CurveColors.IvoryOnDark.copy(alpha = 0.85f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (settings.distractionShieldEnabled) "Shield Enabled During Timers" else "Shield Off",
                                style = MaterialTheme.typography.titleSmall,
                                color = CurveColors.GoldLight
                            )
                            Switch(
                                checked = settings.distractionShieldEnabled,
                                onCheckedChange = { on ->
                                    scope.launch { container.settingsRepository.setDistractionShieldEnabled(on) }
                                }
                            )
                        }
                    }
                }
            }

            if (!perms.usageAccessGranted || !perms.overlayGranted) {
                item {
                    Luxury3DCard(isGoldAccent = true) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Required Permissions", style = MaterialTheme.typography.titleMedium)
                            if (!perms.usageAccessGranted) {
                                Button(
                                    onClick = { PermissionHelper.openUsageAccessSettings(context) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CurveColors.ObsidianBlack,
                                        contentColor = CurveColors.GoldLight
                                    )
                                ) {
                                    Text("Grant Usage Access Permission", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (!perms.overlayGranted) {
                                Button(
                                    onClick = { PermissionHelper.openOverlaySettings(context) },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CurveColors.GoldChampagne,
                                        contentColor = CurveColors.ObsidianBlack
                                    )
                                ) {
                                    Text("Grant Display Over Other Apps", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text(
                    text = "EMERGENCY & STUDY WHITELIST (ALWAYS ALLOWED)",
                    style = MaterialTheme.typography.labelLarge,
                    color = CurveColors.EmeraldMastered
                )
            }

            items(emergencyList, key = { "allow_${it.packageName}" }) { app ->
                Luxury3DCard(cornerRadius = 14.dp) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = CurveColors.EmeraldMastered)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
                        }
                        Surface(
                            color = CurveColors.EmeraldMastered.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = CurveColors.EmeraldMastered, modifier = Modifier.width(14.dp))
                                Text("Always Allowed", style = MaterialTheme.typography.labelSmall, color = CurveColors.EmeraldMastered, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "SELECT DISTRACTING APPS TO BLOCK DURING TIMERS",
                    style = MaterialTheme.typography.labelLarge,
                    color = CurveColors.GoldDeep
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(otherApps, key = { "blk_${it.packageName}" }) { app ->
                val isBlocked = app.packageName in blockedSet
                Luxury3DCard(cornerRadius = 14.dp, isGoldAccent = isBlocked) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.label, style = MaterialTheme.typography.titleSmall)
                            Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
                        }
                        Switch(
                            checked = isBlocked,
                            onCheckedChange = { block ->
                                val next = blockedSet.toMutableSet()
                                if (block) next.add(app.packageName) else next.remove(app.packageName)
                                scope.launch {
                                    container.settingsRepository.setBlockedPackagesCsv(
                                        DistractionShieldPolicy.toCsv(next)
                                    )
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
