package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UrtSuiteCoordinator
import com.example.model.AudioSourceMode
import com.example.model.AudioTransport
import com.example.model.JitterMode
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MicScreen(
    uiState: MainUiState,
    suite: UrtSuiteCoordinator,
    onMicGainChange: (Float) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val woState by suite.woMicState.collectAsStateWithLifecycle()
    val liveLevel by suite.micLevel.collectAsStateWithLifecycle()
    val liveDb by suite.micDb.collectAsStateWithLifecycle()
    var showEchoWarning by remember { mutableStateOf(false) }

    var hasAudioPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasAudioPerm = granted
        if (granted) suite.startWoMic()
    }

    // Fail-safe release for Push-to-Talk when leaving screen
    DisposableEffect(Unit) {
        onDispose { suite.setPushToTalkHeld(false) }
    }

    val animatedLevel by animateFloatAsState(targetValue = liveLevel, animationSpec = spring(), label = "mic_vu")
    val ip = uiState.localIp ?: "127.0.0.1"

    fun copyText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("URT Audio URL", text))
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Primary Live Meter & Start/Stop
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("WO Mic (PCM :${woState.pcmPort})", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (woState.isClipping) StatusBadge("CLIP", StatusRed)
                            StatusBadge(
                                label = if (woState.isStreaming) "Live (${woState.connectedClients})" else "Idle",
                                color = if (woState.isStreaming) StatusGreen else MaterialTheme.colorScheme.outline
                            )
                        }
                    }

                    val trackBg = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                        val segments = 24
                        val gap = 4.dp.toPx()
                        val segWidth = (size.width - gap * (segments - 1)) / segments
                        val activeCount = (animatedLevel * segments).toInt()
                        for (i in 0 until segments) {
                            val color = when {
                                i >= activeCount -> trackBg
                                i > segments * 0.8f -> StatusRed
                                i > segments * 0.6f -> StatusAmber
                                else -> StatusGreen
                            }
                            drawRoundRect(
                                color = color,
                                topLeft = Offset(i * (segWidth + gap), 0f),
                                size = Size(segWidth, size.height),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(String.format(java.util.Locale.US, "%.1f dBFS • %s", liveDb, woState.activeSource), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                        Text("${woState.sampleRateHz}Hz ${if (woState.isStereo) "Stereo" else "Mono"}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!woState.isStreaming) {
                            Button(
                                onClick = {
                                    if (hasAudioPerm) suite.startWoMic()
                                    else permLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier.weight(1f).testTag("start_mic_stream_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (hasAudioPerm) "Start Audio" else "Grant & Start")
                            }
                        } else {
                            Button(
                                onClick = { suite.stopWoMic() },
                                colors = ButtonDefaults.buttonColors(containerColor = StatusRed),
                                modifier = Modifier.weight(1f).testTag("stop_mic_stream_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop")
                            }
                        }
                        FilledTonalButton(
                            onClick = { suite.updateWoMicConfig { it.copy(isMuted = !it.isMuted) } },
                            modifier = Modifier.testTag("mic_mute_button")
                        ) {
                            Icon(if (woState.isMuted) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = "Toggle mute", modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (woState.isMuted) "Unmute" else "Mute")
                        }
                    }

                    // Push-to-Talk Hold Pad
                    if (woState.pushToTalkActive) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            suite.setPushToTalkHeld(true)
                                            tryAwaitRelease()
                                            suite.setPushToTalkHeld(false)
                                        }
                                    )
                                }
                                .testTag("mic_ptt_hold_pad")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("HOLD TO TALK (Fail-safe auto-mute on release)", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }
        }

        // Transport, Source & DSP Quality Settings
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Transport & Audio Quality", style = MaterialTheme.typography.titleMedium)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioTransport.entries.forEach { t ->
                            FilterChip(
                                selected = woState.transport == t,
                                onClick = { suite.updateWoMicConfig { it.copy(transport = t) } },
                                label = { Text(t.label) }
                            )
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AudioSourceMode.entries.forEach { s ->
                            FilterChip(
                                selected = woState.requestedSource == s,
                                onClick = { suite.updateWoMicConfig { it.copy(requestedSource = s) } },
                                label = { Text(s.label) }
                            )
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(16000 to "16kHz (20ms)", 48000 to "48kHz").forEach { (rate, lbl) ->
                            FilterChip(
                                selected = woState.sampleRateHz == rate,
                                onClick = { suite.updateWoMicConfig { it.copy(sampleRateHz = rate) } },
                                label = { Text(lbl) }
                            )
                        }
                        JitterMode.entries.forEach { jm ->
                            FilterChip(
                                selected = woState.jitterMode == jm,
                                onClick = { suite.updateWoMicConfig { it.copy(jitterMode = jm) } },
                                label = { Text(jm.label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Gain", style = MaterialTheme.typography.bodyMedium)
                        Text(String.format(java.util.Locale.US, "%.1fx", uiState.micGain), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(value = uiState.micGain, onValueChange = onMicGainChange, valueRange = 0.5f..3.0f)

                    MicToggle("Push-to-Talk Mode", woState.pushToTalkActive) { suite.updateWoMicConfig { st -> st.copy(pushToTalkActive = it) } }
                    MicToggle("Noise Suppression (NS)", woState.nsEnabled) { suite.updateWoMicConfig { st -> st.copy(nsEnabled = it) } }
                    MicToggle("Echo Cancellation (AEC)", woState.aecEnabled) { suite.updateWoMicConfig { st -> st.copy(aecEnabled = it) } }
                    MicToggle("Auto Gain Control (AGC)", woState.agcEnabled) { suite.updateWoMicConfig { st -> st.copy(agcEnabled = it) } }
                    MicToggle("Monitor in Speakers", woState.monitorSpeakers) { enabled ->
                        if (enabled) showEchoWarning = true
                        else suite.updateWoMicConfig { it.copy(monitorSpeakers = false) }
                    }
                }
            }
        }

        // Connection Info Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Connection Info", style = MaterialTheme.typography.titleSmall)
                    Text("TCP Raw PCM (16-bit LE, 640B/20ms): $ip:${woState.pcmPort}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    listOf("http://$ip:${woState.statusPort}/status", "http://$ip:${woState.statusPort}/audio.wav").forEach { url ->
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(url, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { copyText(url) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $url")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEchoWarning) {
        AlertDialog(
            onDismissRequest = { showEchoWarning = false },
            icon = { Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = StatusAmber) },
            title = { Text("Feedback / Echo Warning") },
            text = { Text("Playing microphone audio through device speakers can cause loud echo loops unless headphones are connected. Enable Monitor anyway?") },
            confirmButton = {
                Button(onClick = {
                    suite.updateWoMicConfig { it.copy(monitorSpeakers = true) }
                    showEchoWarning = false
                }) { Text("Enable") }
            },
            dismissButton = { TextButton(onClick = { showEchoWarning = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun MicToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
