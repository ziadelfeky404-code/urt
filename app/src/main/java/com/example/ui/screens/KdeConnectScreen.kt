package com.example.ui.screens

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.KdeConnectPluginConfig
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen

@Composable
fun KdeConnectScreen(
    uiState: MainUiState,
    onUpdatePlugins: (KdeConnectPluginConfig) -> Unit,
    onSendPing: () -> Unit,
    onSyncClipboard: () -> Unit,
    onGetKdeLaunchIntent: () -> Intent?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val snapshot = uiState.kdeSnapshot
    val plugins = uiState.kdePlugins

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("KDE Connect (TCP 1714-1764)", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusBadge(
                            label = if (snapshot?.kdeAppInstalled == true) "App Installed" else "Built-in Protocol",
                            color = if (snapshot?.kdeAppInstalled == true) StatusGreen else StatusAmber
                        )
                    }

                    if (snapshot != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.BatteryChargingFull, contentDescription = "Battery level", modifier = Modifier.size(18.dp))
                            Text(
                                text = "${snapshot.deviceName} • Battery ${snapshot.batteryPercent}%${if (snapshot.isCharging) " (Charging)" else ""}",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Text(
                            text = "mDNS: _kdeconnect._tcp.local • ID: ${snapshot.deviceId}",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (snapshot.lastClipboardPreview.isNotBlank()) {
                            Text(
                                text = "Clipboard: \"${snapshot.lastClipboardPreview}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onSendPing,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kde_ping_button")
                        ) {
                            Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Send Ping")
                        }
                        FilledTonalButton(
                            onClick = onSyncClipboard,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("kde_clipboard_button")
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Sync Clip")
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            val launch = onGetKdeLaunchIntent()
                            if (launch != null) {
                                context.startActivity(launch)
                            } else {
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

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("KDE Connect Plugins", style = MaterialTheme.typography.titleMedium)

                    PluginToggleRow("Battery Monitor", "Share phone battery status", plugins.batteryEnabled) {
                        onUpdatePlugins(plugins.copy(batteryEnabled = it))
                    }
                    PluginToggleRow("Clipboard Sync", "Bidirectional clipboard sharing", plugins.clipboardEnabled) {
                        onUpdatePlugins(plugins.copy(clipboardEnabled = it))
                    }
                    PluginToggleRow("Notifications", "Forward Android notifications to Windows", plugins.notificationsEnabled) {
                        onUpdatePlugins(plugins.copy(notificationsEnabled = it))
                    }
                    PluginToggleRow("SMS Relay", "Sync SMS threads with Windows desktop", plugins.smsEnabled) {
                        onUpdatePlugins(plugins.copy(smsEnabled = it))
                    }
                    PluginToggleRow("FileSystem Expose", "Expose shared folder over SFTP/HTTP", plugins.fileSystemEnabled) {
                        onUpdatePlugins(plugins.copy(fileSystemEnabled = it))
                    }
                    PluginToggleRow("Ping", "Send test alerts between devices", plugins.pingEnabled) {
                        onUpdatePlugins(plugins.copy(pingEnabled = it))
                    }
                }
            }
        }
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
