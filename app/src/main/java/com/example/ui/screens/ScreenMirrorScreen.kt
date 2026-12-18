package com.example.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Screenshot
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UrtSuiteCoordinator
import com.example.model.Capability
import com.example.model.DisplayFitMode
import com.example.model.QualityProfile
import com.example.model.ScrcpySettings
import com.example.model.StreamState
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScreenMirrorScreen(
    uiState: MainUiState,
    suite: UrtSuiteCoordinator,
    onUpdateScrcpySettings: (ScrcpySettings) -> Unit,
    onStartScrcpy: (ScrcpySettings) -> Unit,
    onStopScrcpy: () -> Unit,
    onSendControl: (String) -> Unit,
    onOpenFileTransfer: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val settings = uiState.scrcpySettings
    val activeStream = uiState.streams.firstOrNull {
        it.capability == Capability.SCREEN && it.status == StreamState.RUNNING
    }
    val recentSessions by suite.recentSessions.collectAsStateWithLifecycle()
    val scopes by suite.activeScopes.collectAsStateWithLifecycle()

    var addressInput by remember { mutableStateOf(uiState.activeHost?.ip ?: "") }
    var showScopesDialog by remember { mutableStateOf(false) }
    var whiteboardActive by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Address / Connect / File Transfer Only (AnyDesk Home)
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
                            Icon(Icons.Filled.ScreenShare, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("Remote Screen (AnyDesk / scrcpy)", style = MaterialTheme.typography.titleMedium)
                        }
                        StatusBadge(
                            label = if (activeStream != null) "Active" else "Ready",
                            color = if (activeStream != null) StatusGreen else MaterialTheme.colorScheme.outline
                        )
                    }

                    OutlinedTextField(
                        value = addressInput,
                        onValueChange = { addressInput = it },
                        label = { Text("Remote Address / Device ID") },
                        placeholder = { Text("192.168.1.10 or USB serial") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("scrcpy_address_input")
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (activeStream == null) {
                            Button(
                                onClick = {
                                    suite.recordRecentSession(addressInput.ifBlank { "USB Device" }, addressInput.ifBlank { "usb" })
                                    onStartScrcpy(settings)
                                },
                                modifier = Modifier.weight(1f).testTag("start_scrcpy_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Connect")
                            }
                        } else {
                            Button(
                                onClick = onStopScrcpy,
                                colors = ButtonDefaults.buttonColors(containerColor = StatusRed),
                                modifier = Modifier.weight(1f).testTag("stop_scrcpy_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Disconnect")
                            }
                        }
                        FilledTonalButton(onClick = onOpenFileTransfer, modifier = Modifier.testTag("scrcpy_files_only_btn")) {
                            Icon(Icons.Filled.FolderShared, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Files Only")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showScopesDialog = true }, modifier = Modifier.weight(1f).testTag("scrcpy_scopes_btn")) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Session Scopes")
                        }
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } },
                            modifier = Modifier.weight(1f)
                        ) { Text("ADB WiFi") }
                    }
                }
            }
        }

        // Recent Sessions & Favorites
        if (recentSessions.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recent Sessions & Favorites", style = MaterialTheme.typography.titleSmall)
                        recentSessions.sortedByDescending { it.isFavorite }.forEach { entry ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, fontWeight = FontWeight.Medium)
                                    Text(entry.address, style = MaterialTheme.typography.labelSmall, fontFamily = MonoFontFamily)
                                }
                                IconButton(onClick = { suite.toggleFavoriteSession(entry.id) }) {
                                    Icon(
                                        if (entry.isFavorite) Icons.Filled.Star else Icons.Filled.StarOutline,
                                        contentDescription = "Toggle favorite",
                                        tint = if (entry.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                }
                                TextButton(onClick = { addressInput = entry.address; onStartScrcpy(settings) }) {
                                    Text("Go")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Quality Profiles & Display Fit
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Quality Profiles & Display", style = MaterialTheme.typography.titleMedium)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = settings.qualityProfile == profile,
                                onClick = {
                                    onUpdateScrcpySettings(
                                        settings.copy(
                                            qualityProfile = profile,
                                            bitrateMbps = profile.bitrateMbps,
                                            fps = profile.fps,
                                            resolution = profile.resolution
                                        )
                                    )
                                },
                                label = { Text(profile.label) }
                            )
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DisplayFitMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.displayFitMode == mode,
                                onClick = { onUpdateScrcpySettings(settings.copy(displayFitMode = mode)) },
                                label = { Text(mode.label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bitrate", style = MaterialTheme.typography.bodyMedium)
                        Text("${settings.bitrateMbps} Mbps • ${settings.fps} fps", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = settings.bitrateMbps.toFloat(),
                        onValueChange = { onUpdateScrcpySettings(settings.copy(bitrateMbps = it.toInt().coerceIn(2, 16))) },
                        valueRange = 2f..16f
                    )

                    ToggleRow("HW Acceleration", settings.hwAcceleration) { onUpdateScrcpySettings(settings.copy(hwAcceleration = it)) }
                    ToggleRow("Audio Forwarding", settings.audioEnabled) { onUpdateScrcpySettings(settings.copy(audioEnabled = it)) }
                    ToggleRow("Privacy / Dim Phone Screen", settings.privacyDim) { onUpdateScrcpySettings(settings.copy(privacyDim = it)) }
                    ToggleRow("Auto-Reconnect (Backoff)", settings.autoReconnect) { onUpdateScrcpySettings(settings.copy(autoReconnect = it)) }
                    ToggleRow("Stay Awake", settings.stayAwake) { onUpdateScrcpySettings(settings.copy(stayAwake = it)) }
                }
            }
        }

        // Actions, System Keys & Whiteboard Annotation
        item {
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
                        Text("Session Toolbar & Keys", style = MaterialTheme.typography.titleMedium)
                        FilterChip(
                            selected = whiteboardActive,
                            onClick = { whiteboardActive = !whiteboardActive },
                            leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Annotate") }
                        )
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(onClick = { onSendControl("ACTION_SCREENSHOT") }) {
                            Icon(Icons.Filled.Screenshot, contentDescription = "Screenshot", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Shot")
                        }
                        FilledTonalButton(onClick = { onSendControl("KEYCODE_BACK") }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onSendControl("KEYCODE_HOME") }) {
                            Icon(Icons.Filled.Home, contentDescription = "Home", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onSendControl("KEYCODE_APP_SWITCH") }) {
                            Icon(Icons.Filled.Layers, contentDescription = "Recents", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onSendControl("ACTION_NOTIFICATIONS") }) {
                            Icon(Icons.Filled.Notifications, contentDescription = "Notifications", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onSendControl("POWER_DIALOG") }) {
                            Icon(Icons.Filled.PowerSettingsNew, contentDescription = "Power dialog", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onSendControl("LOCK_SCREEN") }) {
                            Icon(Icons.Filled.Lock, contentDescription = "Lock screen", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(onClick = { onUpdateScrcpySettings(settings.copy(privacyDim = !settings.privacyDim)) }) {
                            Icon(Icons.Filled.VisibilityOff, contentDescription = "Privacy dim", modifier = Modifier.size(16.dp))
                        }
                    }

                    if (whiteboardActive) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth().height(160.dp)
                        ) {
                            Box {
                                val strokeColor = MaterialTheme.colorScheme.primary
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {
                                            detectDragGestures(
                                                onDragStart = { currentStroke = listOf(it) },
                                                onDragEnd = {
                                                    if (currentStroke.size > 1) strokes.add(currentStroke)
                                                    currentStroke = emptyList()
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    currentStroke = currentStroke + change.position
                                                }
                                            )
                                        }
                                ) {
                                    (strokes + listOf(currentStroke)).forEach { pts ->
                                        if (pts.size > 1) {
                                            val path = Path().apply {
                                                moveTo(pts.first().x, pts.first().y)
                                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                                            }
                                            drawPath(path, color = strokeColor, style = Stroke(width = 6f, cap = StrokeCap.Round))
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { strokes.clear(); currentStroke = emptyList() },
                                    modifier = Modifier.align(Alignment.TopEnd)
                                ) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Clear annotations")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showScopesDialog) {
        AlertDialog(
            onDismissRequest = { showScopesDialog = false },
            title = { Text("Session Permissions (Scopes)") },
            text = {
                Column {
                    ScopeCheck("Keyboard / Mouse Control", scopes.control) { suite.updateSessionScopes(scopes.copy(control = it)) }
                    ScopeCheck("Clipboard Sync", scopes.clipboard) { suite.updateSessionScopes(scopes.copy(clipboard = it)) }
                    ScopeCheck("Audio Forwarding", scopes.audio) { suite.updateSessionScopes(scopes.copy(audio = it)) }
                    ScopeCheck("File Manager", scopes.files) { suite.updateSessionScopes(scopes.copy(files = it)) }
                    ScopeCheck("Privacy / Dim Screen", scopes.privacy) { suite.updateSessionScopes(scopes.copy(privacy = it)) }
                }
            },
            confirmButton = { Button(onClick = { showScopesDialog = false }) { Text("Apply") } }
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ScopeCheck(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChange)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
