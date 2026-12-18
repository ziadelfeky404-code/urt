package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.R
import com.example.model.AppThemeMode
import com.example.model.StreamDefaults
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.components.authenticateWithBiometrics
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen

@Composable
fun SettingsScreen(
    uiState: MainUiState,
    onSetThemeMode: (AppThemeMode) -> Unit,
    onUpdateStreamDefaults: (StreamDefaults) -> Unit,
    onSetAutoStartOnBoot: (Boolean) -> Unit,
    onClearCredentials: () -> Unit,
    onClearLogs: () -> Unit,
    onExportLogsText: () -> String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var showAboutDialog by remember { mutableStateOf(false) }

    val powerManager = remember { context.getSystemService(PowerManager::class.java) }
    val batteryIgnored = remember(powerManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
        } else true
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Theme Selector
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.theme_label), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("theme_chip_${mode.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // Security & System Management
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Security & Background", style = MaterialTheme.typography.titleMedium)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusBadge("TLS 1.3 Enforced", StatusGreen)
                        StatusBadge("Cleartext Disabled", StatusGreen)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-start on Boot", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Resume companion discovery check at startup",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = uiState.autoStartOnBoot,
                            onCheckedChange = onSetAutoStartOnBoot
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.BatterySaver, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (batteryIgnored) "Battery Unrestricted" else "Battery Settings")
                        }

                        OutlinedButton(
                            onClick = {
                                authenticateWithBiometrics(
                                    activity = activity,
                                    title = "Clear Trusted Credentials",
                                    subtitle = "Authenticate to wipe paired hosts and certificate pins",
                                    onAuthenticated = onClearCredentials,
                                    onFallbackOrCancel = {}
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Wipe Pins")
                        }
                    }
                }
            }
        }

        // One-Tap Permissions Card
        item {
            val notifEnabled = com.example.service.UrtNotificationListenerService.isEnabled()
            val a11yEnabled = com.example.service.UrtAccessibilityService.isEnabled()
            val camGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val micGranted = androidx.core.content.ContextCompat.checkSelfPermission(
                context, android.Manifest.permission.RECORD_AUDIO
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("System Permissions (One-Tap)", style = MaterialTheme.typography.titleMedium)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } },
                            modifier = Modifier.weight(1f).testTag("perm_notif_access_btn")
                        ) { Text(if (notifEnabled) "Notif ✓" else "Notif Access") }
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                            modifier = Modifier.weight(1f).testTag("perm_a11y_btn")
                        ) { Text(if (a11yEnabled) "A11y ✓" else "Accessibility") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("perm_cam_btn")
                        ) { Text(if (camGranted) "Camera ✓" else "Camera") }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                                }
                            },
                            modifier = Modifier.weight(1f).testTag("perm_mic_btn")
                        ) { Text(if (micGranted) "Mic ✓" else "Microphone") }
                    }
                }
            }
        }

        // Installed Tools & Diagnostics
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.installed_tools_label), style = MaterialTheme.typography.titleMedium)

                    uiState.toolDiagnostics.forEach { tool ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (tool.installed) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                                    contentDescription = tool.name,
                                    tint = if (tool.installed) StatusGreen else StatusAmber,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(tool.name, style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        tool.statusText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tool.downloadUrl)))
                                    }
                                }
                            ) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = "Open ${tool.name} page", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Docs")
                            }
                        }
                    }
                }
            }
        }

        // Default Stream Settings
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(stringResource(R.string.default_stream_settings_label), style = MaterialTheme.typography.titleMedium)
                    val defaults = uiState.streamDefaults

                    Text("Default Resolution", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1280x720", "1920x1080").forEach { res ->
                            FilterChip(
                                selected = defaults.resolution == res,
                                onClick = { onUpdateStreamDefaults(defaults.copy(resolution = res)) },
                                label = { Text(res) }
                            )
                        }
                    }

                    Text("Default FPS & Bitrate", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60).forEach { fps ->
                            FilterChip(
                                selected = defaults.fps == fps,
                                onClick = { onUpdateStreamDefaults(defaults.copy(fps = fps)) },
                                label = { Text("${fps}fps") }
                            )
                        }
                        listOf(4000, 8000).forEach { kbps ->
                            FilterChip(
                                selected = defaults.bitrateKbps == kbps,
                                onClick = { onUpdateStreamDefaults(defaults.copy(bitrateKbps = kbps)) },
                                label = { Text("${kbps / 1000}M") }
                            )
                        }
                    }
                }
            }
        }

        // Live Logs Viewer & Export
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Diagnostic Logs (${uiState.logs.size})", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = onClearLogs) {
                                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear logs", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Clear")
                            }
                            FilledTonalButton(
                                onClick = {
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "URT Phone Tools Logs")
                                        putExtra(Intent.EXTRA_TEXT, onExportLogsText().ifEmpty { "No logs recorded yet." })
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export URT Logs"))
                                }
                            ) {
                                Icon(Icons.Filled.Share, contentDescription = "Export logs", modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export")
                            }
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            val recent = uiState.logs.takeLast(8)
                            if (recent.isEmpty()) {
                                Text(
                                    "No log events recorded yet.",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily
                                )
                            } else {
                                recent.forEach { entry ->
                                    Text(
                                        text = entry.formatted(),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = { showAboutDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("About URT Phone Tools v1.0.0")
                    }
                }
            }
        }
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text(stringResource(R.string.about_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.about_description))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "License: GPL-3.0-or-later\nProtocol: WebRTC + WSS TLS 1.3 + KDE Connect v7",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
