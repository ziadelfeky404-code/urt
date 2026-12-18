package com.example.model

import kotlinx.serialization.Serializable

enum class TransportType(val label: String) {
    USB("USB"),
    WIFI("WiFi"),
    TCP("TCP")
}

enum class Capability(val displayName: String, val description: String) {
    CAMERA("Camera", "Stream phone camera to PC"),
    MICROPHONE("Microphone", "Use phone as wireless mic"),
    SCREEN("Screen (scrcpy)", "View & control phone screen"),
    FILE_TRANSFER("File Transfer", "Bidirectional LAN file transfer"),
    CLIPBOARD("Clipboard", "Sync clipboard across devices"),
    NOTIFICATIONS("Notifications", "Mirror device notifications"),
    SMS("SMS", "Send and receive SMS messages"),
    BATTERY("Battery", "Monitor device battery level"),
    KDE_CONNECT("KDE Connect", "Clipboard, notifications, files, SMS")
}

@Serializable
data class PhoneDevice(
    val id: String,
    val name: String,
    val model: String,
    val ip: String,
    val port: Int,
    val transport: TransportType,
    val capabilities: List<Capability>,
    val lastSeenEpochSec: Long,
    val isPaired: Boolean = false,
    val certPinSha256: String? = null
)

@Serializable
data class PairedHost(
    val id: String,
    val name: String,
    val ip: String,
    val wsPort: Int = 8443,
    val filePort: Int = 8080,
    val kdePort: Int = 1716,
    val pinCode: String = "",
    val certPinSha256: String = "",
    val pairedAtEpochSec: Long = 0L
)

data class StreamConfig(
    val deviceId: String,
    val capability: Capability,
    val resolution: String = "1280x720",
    val fps: Int = 30,
    val bitrateKbps: Int = 4000,
    val videoCodec: String = "H.264"
)

enum class StreamState(val label: String) {
    STARTING("Starting"),
    RUNNING("Running"),
    STOPPED("Stopped"),
    ERROR("Error")
}

data class StreamStatus(
    val streamId: String,
    val deviceId: String,
    val capability: Capability,
    val status: StreamState,
    val url: String? = null,
    val error: String? = null,
    val detail: String? = null
)

enum class AppThemeMode(val label: String) {
    LIGHT("Light"),
    DARK("Dark"),
    SYSTEM("System")
}

data class ToolDiagnostic(
    val id: String,
    val name: String,
    val installed: Boolean,
    val statusText: String,
    val downloadUrl: String
)

data class StreamDefaults(
    val resolution: String = "1280x720",
    val fps: Int = 30,
    val bitrateKbps: Int = 4000
)

data class ScrcpySettings(
    val resolution: String = "1920x1080",
    val bitrateMbps: Int = 8,
    val fps: Int = 60,
    val codec: String = "H.264",
    val stayAwake: Boolean = true,
    val showTouches: Boolean = true
)

data class KdeConnectPluginConfig(
    val batteryEnabled: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val notificationsEnabled: Boolean = true,
    val smsEnabled: Boolean = false,
    val fileSystemEnabled: Boolean = true,
    val pingEnabled: Boolean = true
)

enum class WebSocketStatus(val label: String) {
    DISCONNECTED("Disconnected"),
    CONNECTING("Connecting"),
    CONNECTED("Connected"),
    ERROR("Error")
}

enum class TransferDirection { UPLOAD, DOWNLOAD, HOSTED }

enum class TransferState { QUEUED, IN_PROGRESS, COMPLETED, FAILED, CANCELLED }

data class FileTransferItem(
    val id: String,
    val fileName: String,
    val uriString: String,
    val sizeBytes: Long,
    val transferredBytes: Long = 0L,
    val direction: TransferDirection = TransferDirection.UPLOAD,
    val state: TransferState = TransferState.QUEUED,
    val error: String? = null
)

@Serializable
data class SignalingEnvelope(
    val type: String,
    val deviceId: String,
    val sdp: String? = null,
    val candidate: String? = null,
    val sdpMid: String? = null,
    val sdpMLineIndex: Int? = null,
    val payload: String? = null
)

@Serializable
data class QrPairingPayload(
    val host: String,
    val port: Int = 8443,
    val name: String = "Windows PC",
    val pin: String = "",
    val certPin: String = ""
)
