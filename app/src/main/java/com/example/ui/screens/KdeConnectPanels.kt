package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.automirrored.filled.KeyboardReturn
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MediaPlayerState
import com.example.model.NotificationMirrorItem
import com.example.model.RunCommandItem
import com.example.ui.theme.MonoFontFamily

@Composable
fun KdeNotificationsPanel(
    notifications: List<NotificationMirrorItem>,
    onDismiss: (String) -> Unit,
    onClearAll: () -> Unit,
    onReply: (NotificationMirrorItem, String) -> Unit,
    onOpenListenerSettings: () -> Unit
) {
    var replyingItem by remember { mutableStateOf<NotificationMirrorItem?>(null) }
    var replyDraft by remember { mutableStateOf("") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Notifications, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Notifications (${notifications.size})", style = MaterialTheme.typography.titleMedium)
                }
                Row {
                    if (notifications.isNotEmpty()) {
                        IconButton(onClick = onClearAll, modifier = Modifier.testTag("kde_clear_notifs_btn")) {
                            Icon(Icons.Filled.ClearAll, contentDescription = "Clear all notifications")
                        }
                    }
                    TextButton(onClick = onOpenListenerSettings) { Text("Listener") }
                }
            }

            if (notifications.isEmpty()) {
                Text(
                    "No active mirrored notifications. Grant Notification Listener access if needed to push alerts to PC.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                notifications.forEach { item ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(item.appName, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                                IconButton(onClick = { onDismiss(item.id) }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Dismiss notification")
                                }
                            }
                            Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(item.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (item.canReply) {
                                TextButton(onClick = { replyingItem = item; replyDraft = "" }) {
                                    Text("Quick Reply")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    replyingItem?.let { item ->
        AlertDialog(
            onDismissRequest = { replyingItem = null },
            title = { Text("Reply to ${item.appName}") },
            text = {
                OutlinedTextField(
                    value = replyDraft,
                    onValueChange = { replyDraft = it },
                    label = { Text("Message") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onReply(item, replyDraft)
                    replyingItem = null
                }) { Text("Send") }
            },
            dismissButton = {
                TextButton(onClick = { replyingItem = null }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KdeMediaControlPanel(
    media: MediaPlayerState,
    onAction: (String) -> Unit,
    onSeek: (Int) -> Unit,
    onVolumeChange: (Int) -> Unit,
    onSelectPlayer: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Media Control", style = MaterialTheme.typography.titleMedium)
            }

            if (media.availablePlayers.size > 1) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    media.availablePlayers.forEach { p ->
                        FilterChip(
                            selected = p == media.playerName,
                            onClick = { onSelectPlayer(p) },
                            label = { Text(p) }
                        )
                    }
                }
            }

            Text(media.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            if (media.artist.isNotBlank()) {
                Text(media.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            if (media.durationSec > 0) {
                Slider(
                    value = media.positionSec.toFloat(),
                    onValueChange = { onSeek(it.toInt()) },
                    valueRange = 0f..media.durationSec.toFloat()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(onClick = { onAction("previous") }, modifier = Modifier.testTag("media_prev_btn")) {
                    Icon(Icons.Filled.SkipPrevious, contentDescription = "Previous track")
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalIconButton(onClick = { onAction("play_pause") }, modifier = Modifier.testTag("media_play_btn")) {
                    Icon(
                        if (media.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = if (media.isPlaying) "Pause" else "Play"
                    )
                }
                Spacer(Modifier.width(12.dp))
                FilledTonalIconButton(onClick = { onAction("next") }, modifier = Modifier.testTag("media_next_btn")) {
                    Icon(Icons.Filled.SkipNext, contentDescription = "Next track")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = { onAction("mute") }, modifier = Modifier.testTag("media_mute_btn")) {
                    Icon(
                        if (media.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = "Toggle mute"
                    )
                }
                Slider(
                    value = media.volumePercent.toFloat(),
                    onValueChange = { onVolumeChange(it.toInt()) },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f)
                )
                Text("${media.volumePercent}%", style = MaterialTheme.typography.labelMedium, fontFamily = MonoFontFamily)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KdeRemoteInputPanel(
    onSendInput: (type: String, value: String) -> Unit
) {
    var typedText by remember { mutableStateOf("") }
    var lastGesture by remember { mutableStateOf("Tap, drag, or use mouse buttons") }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.TouchApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Remote Input (Trackpad & Keyboard)", style = MaterialTheme.typography.titleMedium)
            }

            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = {
                                lastGesture = "Left Click"
                                onSendInput("mouse_click", "LMB")
                            },
                            onDoubleTap = {
                                lastGesture = "Right Click"
                                onSendInput("mouse_click", "RMB")
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            lastGesture = "Move (${dragAmount.x.toInt()}, ${dragAmount.y.toInt()})"
                            onSendInput("mouse_move", "${dragAmount.x.toInt()},${dragAmount.y.toInt()}")
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(lastGesture, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSendInput("mouse_click", "LMB") }, modifier = Modifier.weight(1f)) { Text("LMB") }
                OutlinedButton(onClick = { onSendInput("mouse_click", "MMB") }, modifier = Modifier.weight(1f)) { Text("MMB") }
                OutlinedButton(onClick = { onSendInput("mouse_click", "RMB") }, modifier = Modifier.weight(1f)) { Text("RMB") }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = typedText,
                    onValueChange = { typedText = it },
                    label = { Text("Send text to PC") },
                    leadingIcon = { Icon(Icons.Filled.Keyboard, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = {
                        if (typedText.isNotEmpty()) {
                            onSendInput("input_text", typedText)
                            typedText = ""
                        }
                    },
                    modifier = Modifier.testTag("kde_send_text_btn")
                ) { Text("Send") }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalButton(onClick = { onSendInput("key_event", "ENTER") }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardReturn, contentDescription = "Enter", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("ENTER")
                }
                FilledTonalButton(onClick = { onSendInput("key_event", "BACKSPACE") }) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "Backspace", modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("BKSP")
                }
                FilledTonalButton(onClick = { onSendInput("key_event", "ESC") }) { Text("ESC") }
                FilledTonalButton(onClick = { onSendInput("key_event", "BACK") }) { Text("BACK") }
                FilledTonalButton(onClick = { onSendInput("key_event", "HOME") }) { Text("HOME") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KdeRunCommandsPanel(
    commands: List<RunCommandItem>,
    onExecute: (RunCommandItem) -> Unit,
    onAddCommand: (label: String, actionKey: String, requiresConfirm: Boolean) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var confirmItem by remember { mutableStateOf<RunCommandItem?>(null) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.Terminal, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Run Commands (Whitelist)", style = MaterialTheme.typography.titleMedium)
                }
                FilledTonalButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("kde_add_cmd_btn")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Add")
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                commands.forEach { cmd ->
                    OutlinedButton(
                        onClick = {
                            if (cmd.requiresConfirmation) confirmItem = cmd else onExecute(cmd)
                        },
                        modifier = Modifier.testTag("kde_cmd_${cmd.actionKey}")
                    ) {
                        Text(cmd.label)
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var label by remember { mutableStateOf("") }
        var actionKey by remember { mutableStateOf("") }
        var reqConfirm by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("Add Whitelisted Command") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = label, onValueChange = { label = it }, label = { Text("Button Label") }, singleLine = true)
                    OutlinedTextField(value = actionKey, onValueChange = { actionKey = it }, label = { Text("Action Key (e.g. lock_pc)") }, singleLine = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = reqConfirm, onCheckedChange = { reqConfirm = it })
                        Text("Require confirmation before running", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onAddCommand(label, actionKey, reqConfirm)
                        showAddDialog = false
                    },
                    enabled = label.isNotBlank() && actionKey.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    confirmItem?.let { cmd ->
        AlertDialog(
            onDismissRequest = { confirmItem = null },
            title = { Text("Confirm Command") },
            text = { Text("Execute '${cmd.label}' (${cmd.actionKey}) on the remote device?") },
            confirmButton = {
                Button(onClick = {
                    onExecute(cmd)
                    confirmItem = null
                }) { Text("Run") }
            },
            dismissButton = { TextButton(onClick = { confirmItem = null }) { Text("Cancel") } }
        )
    }
}
