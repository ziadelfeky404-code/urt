package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.Capability
import com.example.model.TransportType
import com.example.model.WebSocketStatus
import com.example.ui.MainUiState
import com.example.ui.components.ActiveStreamCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    uiState: MainUiState,
    onRefreshDevices: () -> Unit,
    onSelectDevice: (String) -> Unit,
    onConnectHost: () -> Unit,
    onDisconnectHost: () -> Unit,
    onOpenPairing: () -> Unit,
    onOpenCamera: () -> Unit,
    onOpenMic: () -> Unit,
    onOpenScreenMirror: () -> Unit,
    onOpenKdeConnect: () -> Unit,
    onOpenFileTransfer: () -> Unit,
    onOpenMeetingDeck: () -> Unit,
    onStopStream: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var deviceDropdownExpanded by remember { mutableStateOf(false) }

    val selectedDevice = uiState.devices.firstOrNull { it.id == uiState.selectedDeviceId }
    val wsColor = when (uiState.wsStatus) {
        WebSocketStatus.CONNECTED -> StatusGreen
        WebSocketStatus.CONNECTING -> StatusAmber
        WebSocketStatus.ERROR -> StatusRed
        WebSocketStatus.DISCONNECTED -> MaterialTheme.colorScheme.outline
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Connection Banner
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                    MaterialTheme.colorScheme.surface
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.small,
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Computer,
                                        contentDescription = "Windows Host Status",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(24.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = uiState.activeHost?.name ?: "No Windows PC Paired",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = uiState.localIp?.let { "Phone IP: $it" } ?: "Wi-Fi offline",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontFamily = MonoFontFamily,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Ports: 8765 (Ctrl) • 4747 (Cam) • 8123/8124 (Mic) • 8080 (Files)",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = MonoFontFamily,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            StatusBadge(label = uiState.wsStatus.label, color = wsColor)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (uiState.activeHost != null) {
                                if (uiState.wsStatus == WebSocketStatus.CONNECTED) {
                                    FilledTonalButton(
                                        onClick = onDisconnectHost,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("disconnect_host_button")
                                    ) {
                                        Text("Disconnect")
                                    }
                                } else {
                                    Button(
                                        onClick = onConnectHost,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("connect_host_button")
                                    ) {
                                        Text("Connect TLS")
                                    }
                                }
                            }
                            FilledTonalButton(
                                onClick = onOpenPairing,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pair_device_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.QrCodeScanner,
                                    contentDescription = "Pair via QR or mDNS",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Pair PC")
                            }
                        }
                    }
                }
            }
        }

        // Device Selector Section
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.select_device_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        IconButton(
                            onClick = onRefreshDevices,
                            enabled = !uiState.isRefreshing,
                            modifier = Modifier.testTag("refresh_devices_button")
                        ) {
                            if (uiState.isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.refresh_devices)
                                )
                            }
                        }
                    }

                    ExposedDropdownMenuBox(
                        expanded = deviceDropdownExpanded,
                        onExpandedChange = { deviceDropdownExpanded = !deviceDropdownExpanded }
                    ) {
                        val displayLabel = selectedDevice?.let {
                            "${it.name} (${it.transport.label}) • ${it.ip}:${it.port}"
                        } ?: stringResource(R.string.choose_device_placeholder)

                        OutlinedTextField(
                            value = displayLabel,
                            onValueChange = {},
                            readOnly = true,
                            singleLine = true,
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = deviceDropdownExpanded)
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (selectedDevice?.transport) {
                                        TransportType.USB -> Icons.Filled.Usb
                                        else -> Icons.Filled.Wifi
                                    },
                                    contentDescription = null
                                )
                            },
                            modifier = Modifier
                                .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                                .testTag("device_selector_field")
                        )

                        ExposedDropdownMenu(
                            expanded = deviceDropdownExpanded,
                            onDismissRequest = { deviceDropdownExpanded = false }
                        ) {
                            if (uiState.devices.isEmpty()) {
                                DropdownMenuItem(
                                    text = { Text("No devices discovered yet") },
                                    onClick = {
                                        deviceDropdownExpanded = false
                                        onOpenPairing()
                                    }
                                )
                            } else {
                                uiState.devices.forEach { device ->
                                    DropdownMenuItem(
                                        text = {
                                            Column {
                                                Text(device.name, fontWeight = FontWeight.SemiBold)
                                                Text(
                                                    "${device.model} • ${device.transport.label} • ${device.ip}:${device.port}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        },
                                        onClick = {
                                            onSelectDevice(device.id)
                                            deviceDropdownExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.devices.isEmpty()) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = StatusAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.WarningAmber,
                                        contentDescription = "Warning",
                                        tint = StatusAmber,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.no_devices_title),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = StatusAmber
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.no_devices_tip_usb),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = stringResource(R.string.no_devices_tip_wifi),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = stringResource(R.string.no_devices_tip_network),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick Actions (4 Primary Capabilities + File Transfer)
        item {
            Text(
                text = stringResource(R.string.phone_features_title),
                style = MaterialTheme.typography.titleLarge
            )
        }

        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val twoColumns = maxWidth >= 340.dp
                val actions = listOf(
                    QuickActionSpec(
                        tag = "feature_camera_card",
                        title = Capability.CAMERA.displayName,
                        subtitle = Capability.CAMERA.description,
                        icon = Icons.Filled.Videocam,
                        onClick = onOpenCamera
                    ),
                    QuickActionSpec(
                        tag = "feature_mic_card",
                        title = Capability.MICROPHONE.displayName,
                        subtitle = Capability.MICROPHONE.description,
                        icon = Icons.Filled.Mic,
                        onClick = onOpenMic
                    ),
                    QuickActionSpec(
                        tag = "feature_screen_card",
                        title = Capability.SCREEN.displayName,
                        subtitle = Capability.SCREEN.description,
                        icon = Icons.Filled.ScreenShare,
                        onClick = onOpenScreenMirror
                    ),
                    QuickActionSpec(
                        tag = "feature_kde_card",
                        title = Capability.KDE_CONNECT.displayName,
                        subtitle = Capability.KDE_CONNECT.description,
                        icon = Icons.Filled.Link,
                        onClick = onOpenKdeConnect
                    )
                )

                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (twoColumns) {
                        actions.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { spec ->
                                    QuickActionCard(
                                        spec = spec,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    } else {
                        actions.forEach { spec ->
                            QuickActionCard(spec = spec, modifier = Modifier.fillMaxWidth())
                        }
                    }

                    // File Transfer Card
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feature_files_card")
                            .clickable(onClick = onOpenFileTransfer),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.FolderShared,
                                    contentDescription = Capability.FILE_TRANSFER.displayName,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Capability.FILE_TRANSFER.displayName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = if (uiState.fileServerRunning) {
                                        "HTTP LAN server active on port ${uiState.fileServerPort}"
                                    } else {
                                        Capability.FILE_TRANSFER.description
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open File Transfer",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Meeting Deck Card (Zoom / Google Meet / Teams)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feature_meeting_card")
                            .clickable(onClick = onOpenMeetingDeck),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = MaterialTheme.shapes.small,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Computer,
                                    contentDescription = Capability.MEETING_DECK.displayName,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(22.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = Capability.MEETING_DECK.displayName,
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = Capability.MEETING_DECK.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Open Meeting Deck",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Active Streams Section
        if (uiState.streams.isNotEmpty()) {
            item {
                Text(
                    text = stringResource(R.string.active_streams_title),
                    style = MaterialTheme.typography.titleLarge
                )
            }
            items(uiState.streams, key = { it.streamId }) { stream ->
                ActiveStreamCard(
                    stream = stream,
                    onStop = { onStopStream(stream.streamId) }
                )
            }
        }
    }
}

private data class QuickActionSpec(
    val tag: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val onClick: () -> Unit
)

@Composable
private fun QuickActionCard(
    spec: QuickActionSpec,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .height(126.dp)
            .testTag(spec.tag)
            .clickable(onClick = spec.onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            ) {
                Icon(
                    imageVector = spec.icon,
                    contentDescription = spec.title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(8.dp)
                        .size(22.dp)
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = spec.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
