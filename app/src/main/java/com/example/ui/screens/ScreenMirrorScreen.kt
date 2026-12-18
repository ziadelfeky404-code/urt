package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.Capability
import com.example.model.ScrcpySettings
import com.example.model.StreamState
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@Composable
fun ScreenMirrorScreen(
    uiState: MainUiState,
    onUpdateScrcpySettings: (ScrcpySettings) -> Unit,
    onStartScrcpy: (ScrcpySettings) -> Unit,
    onStopScrcpy: () -> Unit,
    onSendControl: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val settings = uiState.scrcpySettings
    val activeStream = uiState.streams.firstOrNull {
        it.capability == Capability.SCREEN && it.status == StreamState.RUNNING
    }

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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            Icon(Icons.Filled.ScreenShare, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("scrcpy Screen Mirroring", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusBadge(
                            label = if (activeStream != null) "Active" else "Ready",
                            color = if (activeStream != null) StatusGreen else MaterialTheme.colorScheme.outline
                        )
                    }

                    Text(
                        text = activeStream?.url ?: "scrcpy://${uiState.selectedDeviceId ?: "usb"}",
                        style = MaterialTheme.typography.labelMedium,
                        fontFamily = MonoFontFamily,
                        color = MaterialTheme.colorScheme.primary
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (activeStream == null) {
                            Button(
                                onClick = { onStartScrcpy(settings) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("start_scrcpy_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Start Mirror Session")
                            }
                        } else {
                            Button(
                                onClick = onStopScrcpy,
                                colors = ButtonDefaults.buttonColors(containerColor = StatusRed),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("stop_scrcpy_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Mirror")
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
                                }
                            }
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("ADB WiFi")
                        }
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Stream Parameters", style = MaterialTheme.typography.titleMedium)

                    Text("Max Resolution", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1280x720" to "720p", "1920x1080" to "1080p", "2560x1440" to "1440p").forEach { (res, label) ->
                            FilterChip(
                                selected = settings.resolution == res,
                                onClick = { onUpdateScrcpySettings(settings.copy(resolution = res)) },
                                label = { Text(label) }
                            )
                        }
                    }

                    Text("Video Codec & FPS", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("H.264", "H.265").forEach { codec ->
                            FilterChip(
                                selected = settings.codec == codec,
                                onClick = { onUpdateScrcpySettings(settings.copy(codec = codec)) },
                                label = { Text(codec) }
                            )
                        }
                        listOf(30, 60).forEach { fps ->
                            FilterChip(
                                selected = settings.fps == fps,
                                onClick = { onUpdateScrcpySettings(settings.copy(fps = fps)) },
                                label = { Text("${fps}fps") }
                            )
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Bitrate", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "${settings.bitrateMbps} Mbps",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = MonoFontFamily
                            )
                        }
                        Slider(
                            value = settings.bitrateMbps.toFloat(),
                            onValueChange = {
                                onUpdateScrcpySettings(settings.copy(bitrateMbps = it.toInt().coerceIn(2, 16)))
                            },
                            valueRange = 2f..16f
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Stay Awake", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.stayAwake,
                            onCheckedChange = { onUpdateScrcpySettings(settings.copy(stayAwake = it)) }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show Touches", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = settings.showTouches,
                            onCheckedChange = { onUpdateScrcpySettings(settings.copy(showTouches = it)) }
                        )
                    }
                }
            }
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Remote Control Input Channel", style = MaterialTheme.typography.titleMedium)

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    onSendControl("tap:${offset.x.toInt()},${offset.y.toInt()}")
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.TouchApp, contentDescription = "Touchpad")
                                Text("Tap to send pointer coordinate event")
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { onSendControl("KEYCODE_BACK") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back key", modifier = Modifier.size(18.dp))
                        }
                        FilledTonalButton(
                            onClick = { onSendControl("KEYCODE_HOME") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Home, contentDescription = "Home key", modifier = Modifier.size(18.dp))
                        }
                        FilledTonalButton(
                            onClick = { onSendControl("KEYCODE_APP_SWITCH") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Layers, contentDescription = "Recents key", modifier = Modifier.size(18.dp))
                        }
                        FilledTonalButton(
                            onClick = { onSendControl("KEYCODE_POWER") },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.PowerSettingsNew, contentDescription = "Power / Wake key", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
