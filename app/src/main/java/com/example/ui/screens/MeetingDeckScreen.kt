package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UrtSuiteCoordinator
import com.example.model.MeetingPlatform
import com.example.model.VideoFallbackMode
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MeetingDeckScreen(
    uiState: MainUiState,
    suite: UrtSuiteCoordinator,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val meeting by suite.meetingState.collectAsStateWithLifecycle()
    val camRunning by suite.camDroidServer.isRunning.collectAsStateWithLifecycle()
    val micRunning by suite.woMicServer.isRunning.collectAsStateWithLifecycle()
    val camState by suite.camDroidState.collectAsStateWithLifecycle()
    val micLevel by suite.micLevel.collectAsStateWithLifecycle()
    val micDb by suite.micDb.collectAsStateWithLifecycle()
    var confirmLeave by remember { mutableStateOf(false) }

    val rttMs = uiState.stunResult?.latencyMs ?: 0L
    val lowBattery = camState.batteryPercent < 20
    val highLatency = rttMs > 180L

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Platform Selector & Pre-Call Check
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pre-Call Check (Meeting Deck)", style = MaterialTheme.typography.titleMedium)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MeetingPlatform.entries.forEach { platform ->
                            FilterChip(
                                selected = meeting.platform == platform,
                                onClick = { suite.updateMeetingState { it.copy(platform = platform) } },
                                label = { Text(platform.label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("URT Virtual Camera", style = MaterialTheme.typography.bodyMedium)
                        StatusBadge(if (camRunning) "Ready (:4747)" else "Off", if (camRunning) StatusGreen else StatusAmber)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("URT Virtual Mic", style = MaterialTheme.typography.bodyMedium)
                        StatusBadge(if (micRunning) "Ready (:8123)" else "Off", if (micRunning) StatusGreen else StatusAmber)
                    }

                    LinearProgressIndicator(progress = { micLevel.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                    Text(
                        String.format(java.util.Locale.US, "Mic Input: %.1f dBFS • Battery: %d%% • RTT: %dms", micDb, camState.batteryPercent, rttMs),
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (lowBattery || highLatency) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = StatusAmber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(18.dp))
                                Text(
                                    buildString {
                                        if (lowBattery) append("Battery below 20% — plug in charger. ")
                                        if (highLatency) append("High network latency (${rttMs}ms).")
                                    }.trim(),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // In-Meeting Controls
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${meeting.platform.label} Controls", style = MaterialTheme.typography.titleMedium)
                        StatusBadge(if (meeting.inCall) "In Call" else "Standby", if (meeting.inCall) StatusGreen else MaterialTheme.colorScheme.outline)
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = { suite.toggleMeetingMic() },
                            colors = if (meeting.micMuted) ButtonDefaults.buttonColors(containerColor = StatusRed) else ButtonDefaults.buttonColors(),
                            modifier = Modifier.weight(1f).testTag("meeting_mute_btn")
                        ) {
                            Icon(if (meeting.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (meeting.micMuted) "Unmute" else "Mute Mic")
                        }
                        Button(
                            onClick = { suite.toggleMeetingVideo() },
                            colors = if (!meeting.videoEnabled) ButtonDefaults.buttonColors(containerColor = StatusAmber) else ButtonDefaults.buttonColors(),
                            modifier = Modifier.weight(1f).testTag("meeting_video_btn")
                        ) {
                            Icon(if (meeting.videoEnabled) Icons.Filled.Videocam else Icons.Filled.VideocamOff, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (meeting.videoEnabled) "Stop Cam" else "Start Cam")
                        }
                    }

                    Text("Video Off Fallback Frame", style = MaterialTheme.typography.bodySmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VideoFallbackMode.entries.forEach { fm ->
                            FilterChip(
                                selected = meeting.fallbackMode == fm,
                                onClick = { suite.updateMeetingState { it.copy(fallbackMode = fm) } },
                                label = { Text(fm.label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { suite.updateMeetingState { it.copy(screenSharing = !it.screenSharing, lastActionStatus = "Screen share toggled") } },
                            modifier = Modifier.weight(1f).testTag("meeting_share_btn")
                        ) {
                            Icon(Icons.Filled.ScreenShare, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (meeting.screenSharing) "Stop Share" else "Share")
                        }
                        FilledTonalButton(
                            onClick = { suite.updateMeetingState { it.copy(handRaised = !it.handRaised, lastActionStatus = if (!it.handRaised) "Hand raised" else "Hand lowered") } },
                            modifier = Modifier.weight(1f).testTag("meeting_hand_btn")
                        ) {
                            Icon(Icons.Filled.PanTool, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (meeting.handRaised) "Lower" else "Hand")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { suite.updateMeetingState { it.copy(chatOpen = !it.chatOpen, lastActionStatus = "Toggled Chat panel") } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Chat, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Chat")
                        }
                        OutlinedButton(
                            onClick = { suite.updateMeetingState { it.copy(participantsOpen = !it.participantsOpen, lastActionStatus = "Toggled Participants") } },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("People")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Anti-Echo / Audio Isolation", style = MaterialTheme.typography.bodyMedium)
                            Text("Auto-disables speaker monitor during calls", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = meeting.antiEchoEnabled,
                            onCheckedChange = { suite.updateMeetingState { st -> st.copy(antiEchoEnabled = it) } }
                        )
                    }

                    meeting.lastActionStatus?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily, color = MaterialTheme.colorScheme.primary)
                    }

                    Button(
                        onClick = { confirmLeave = true },
                        colors = ButtonDefaults.buttonColors(containerColor = StatusRed),
                        modifier = Modifier.fillMaxWidth().testTag("meeting_leave_btn")
                    ) {
                        Icon(Icons.Filled.CallEnd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Leave / End Call")
                    }
                }
            }
        }
    }

    if (confirmLeave) {
        AlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = { Text("Leave ${meeting.platform.label} Meeting?") },
            text = { Text("This will send the leave shortcut and reset active call toggles.") },
            confirmButton = {
                Button(
                    onClick = { suite.leaveMeeting(); confirmLeave = false },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusRed)
                ) { Text("Leave Call") }
            },
            dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Stay") } }
        )
    }
}
