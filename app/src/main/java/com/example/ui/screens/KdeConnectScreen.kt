package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UrtSuiteCoordinator
import com.example.model.KdeConnectPluginConfig
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@Composable
fun KdeConnectScreen(
    uiState: MainUiState,
    suite: UrtSuiteCoordinator,
    onUpdatePlugins: (KdeConnectPluginConfig) -> Unit,
    onSendPing: () -> Unit,
    onSyncClipboard: () -> Unit,
    onOpenFileTransfer: () -> Unit,
    onGetKdeLaunchIntent: () -> Intent?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val snapshot = uiState.kdeSnapshot
    val plugins = uiState.kdePlugins
    val isRinging by suite.ringController.isRinging.collectAsStateWithLifecycle()
    val notifications by suite.notifications.collectAsStateWithLifecycle()
    val mediaState by suite.mediaState.collectAsStateWithLifecycle()
    val commands by suite.whitelistedCommands.collectAsStateWithLifecycle()
    val controlRunning by suite.controlServer.isRunning.collectAsStateWithLifecycle()
    var showShareDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header & Core Actions
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("KDE Connect", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusBadge(
                            label = if (controlRunning) ":8765 Live" else "Standby",
                            color = if (controlRunning) StatusGreen else StatusAmber
                        )
                    }

                    if (snapshot != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.BatteryChargingFull, contentDescription = "Battery", modifier = Modifier.size(18.dp))
                            Text(
                                "${snapshot.deviceName} • ${snapshot.batteryPercent}%${if (snapshot.isCharging) " (Charging)" else ""}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Text(
                            "Control: ${uiState.localIp ?: "0.0.0.0"}:8765 (NDJSON) • KDE TCP 1714-1764",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Ring My Phone / Stop Ringing
                    Button(
                        onClick = { suite.toggleRing() },
                        colors = if (isRinging) ButtonDefaults.buttonColors(containerColor = StatusRed) else ButtonDefaults.buttonColors(),
                        modifier = Modifier.fillMaxWidth().testTag("kde_ring_button")
                    ) {
                        Icon(
                            if (isRinging) Icons.Filled.NotificationsOff else Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isRinging) "Stop Ringing" else "Ring My Phone (Find My Device)")
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = onSendPing, modifier = Modifier.weight(1f).testTag("kde_ping_button")) {
                            Text("Ping")
                        }
                        FilledTonalButton(onClick = onSyncClipboard, modifier = Modifier.weight(1f).testTag("kde_clipboard_button")) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Send Clip")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onOpenFileTransfer, modifier = Modifier.weight(1f).testTag("kde_send_file_btn")) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Files")
                        }
                        OutlinedButton(onClick = { showShareDialog = true }, modifier = Modifier.weight(1f).testTag("kde_share_url_btn")) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share URL")
                        }
                    }

                    // Clipboard Auto Sync + Pause
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto Clipboard Sync", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                if (plugins.clipboardPaused) "Paused temporarily" else "Bidirectional 300ms debounce",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { onUpdatePlugins(plugins.copy(clipboardPaused = !plugins.clipboardPaused)) },
                            modifier = Modifier.testTag("kde_clip_pause_btn")
                        ) {
                            Icon(if (plugins.clipboardPaused) Icons.Filled.PlayArrow else Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (plugins.clipboardPaused) "Resume" else "Pause")
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = plugins.autoClipboardSync,
                            onCheckedChange = { onUpdatePlugins(plugins.copy(autoClipboardSync = it)) }
                        )
                    }

                    FilledTonalButton(
                        onClick = {
                            val launch = onGetKdeLaunchIntent()
                            if (launch != null) context.startActivity(launch)
                            else runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://kdeconnect.kde.org/")))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (snapshot?.kdeAppInstalled == true) "Open KDE Connect App" else "Get KDE Connect App")
                    }
                }
            }
        }

        // Notifications Feed
        item {
            KdeNotificationsPanel(
                notifications = notifications,
                onDismiss = suite::dismissNotification,
                onClearAll = suite::clearAllNotifications,
                onReply = suite::replyToNotification,
                onOpenListenerSettings = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                }
            )
        }

        // Media Control
        item {
            KdeMediaControlPanel(
                media = mediaState,
                onAction = suite::dispatchMediaAction,
                onSeek = suite::setMediaSeek,
                onVolumeChange = suite::setMediaVolume,
                onSelectPlayer = suite::selectMediaPlayer
            )
        }

        // Remote Input Trackpad & Keyboard
        item {
            KdeRemoteInputPanel(
                onSendInput = { type, value ->
                    when (type) {
                        "mouse_move" -> {
                            val parts = value.split(",")
                            val dx = parts.getOrNull(0)?.toFloatOrNull() ?: 0f
                            val dy = parts.getOrNull(1)?.toFloatOrNull() ?: 0f
                            com.example.service.UrtAccessibilityService.pointer(dx, dy, null)
                        }
                        "mouse_click" -> {
                            val btn = when (value) {
                                "RMB" -> "right"
                                "MMB" -> "middle"
                                else -> "left"
                            }
                            com.example.service.UrtAccessibilityService.click(btn)
                        }
                        "input_text" -> com.example.service.UrtAccessibilityService.sendText(value)
                        "key_event" -> com.example.service.UrtAccessibilityService.keyEvent(value)
                    }
                }
            )
        }

        // Whitelisted Run Commands
        item {
            KdeRunCommandsPanel(
                commands = commands,
                onExecute = suite::executeWhitelistedCommand,
                onAddCommand = suite::addWhitelistedCommand
            )
        }

        // Plugins & Permission Shortcuts
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Plugins & Permissions", style = MaterialTheme.typography.titleMedium)
                    PluginToggleRow("Battery Monitor", "Share phone battery level & charging", plugins.batteryEnabled) {
                        onUpdatePlugins(plugins.copy(batteryEnabled = it))
                    }
                    PluginToggleRow("Clipboard", "Sync clipboard text", plugins.clipboardEnabled) {
                        onUpdatePlugins(plugins.copy(clipboardEnabled = it))
                    }
                    PluginToggleRow("Notifications", "Forward active notifications", plugins.notificationsEnabled) {
                        onUpdatePlugins(plugins.copy(notificationsEnabled = it))
                    }
                    PluginToggleRow("Media Control", "Play/Pause/Seek/Volume remote", plugins.mediaControlEnabled) {
                        onUpdatePlugins(plugins.copy(mediaControlEnabled = it))
                    }
                    PluginToggleRow("Remote Input", "Trackpad & keyboard forwarding", plugins.remoteInputEnabled) {
                        onUpdatePlugins(plugins.copy(remoteInputEnabled = it))
                    }
                    PluginToggleRow("Run Commands", "Whitelisted quick actions", plugins.commandsEnabled) {
                        onUpdatePlugins(plugins.copy(commandsEnabled = it))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("Accessibility") }
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("Notif Access") }
                    }
                }
            }
        }
    }

    if (showShareDialog) {
        var draft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showShareDialog = false },
            title = { Text("Share URL or Text") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("URL or text message") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    suite.shareTextOrUrl(draft)
                    showShareDialog = false
                }) { Text("Share") }
            },
            dismissButton = { TextButton(onClick = { showShareDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PluginToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
