package com.example.model

import kotlinx.serialization.Serializable

enum class TransportType(val label: String) {
    USB("USB"),
    WIFI("WiFi"),
    TCP("TCP"),
    BLUETOOTH("Bluetooth")
}

enum class DeviceConnectionState(val label: String) {
    DISCOVERED("Discovered"),
    PAIRED("Paired"),
    CONNECTED("Connected"),
    DEGRADED("Degraded"),
    PARTIAL("Partial")
}

enum class Capability(val displayName: String, val description: String) {
    CAMERA("Camera", "CamDroid MJPEG & WebRTC stream"),
    MICROPHONE("Microphone", "WO Mic PCM 16kHz & Opus"),
    SCREEN("Screen (scrcpy)", "AnyDesk-style control & mirror"),
    FILE_TRANSFER("File Transfer", "Dual-pane LAN file manager"),
    CLIPBOARD("Clipboard", "Sync clipboard across devices"),
    NOTIFICATIONS("Notifications", "Mirror device notifications"),
    SMS("SMS", "Send and receive SMS messages"),
    BATTERY("Battery", "Monitor device battery level"),
    KDE_CONNECT("KDE Connect", "Clipboard, media, ring, commands"),
    MEETING_DECK("Meeting Deck", "Zoom, Meet & Teams controls")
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
    val certPinSha256: String? = null,
    val connectionState: DeviceConnectionState = DeviceConnectionState.DISCOVERED,
    val batteryPercent: Int? = null,
    val isCharging: Boolean = false
)

@Serializable
data class PairedHost(
    val id: String,
    val name: String,
    val ip: String,
    val wsPort: Int = 8443,
    val controlPort: Int = 8765,
    val filePort: Int = 8080,
    val kdePort: Int = 1716,
    val pinCode: String = "",
    val deviceToken: String = "",
    val certPinSha256: String = "",
    val pairedAtEpochSec: Long = 0L
)

data class PendingPairRequest(
    val requestId: String,
    val peerName: String,
    val peerIp: String,
    val code: String,
    val expiresAtEpochSec: Long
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

enum class QualityProfile(val label: String, val bitrateMbps: Int, val fps: Int, val resolution: String) {
    LOW_LATENCY("Low Latency", 3, 30, "1280x720"),
    BALANCED("Balanced", 8, 60, "1920x1080"),
    HIGH_QUALITY("Best Quality", 14, 60, "2560x1440"),
    AUTO("Auto", 6, 30, "1920x1080")
}

enum class DisplayFitMode(val label: String) {
    FIT("Fit"),
    ONE_TO_ONE("1:1"),
    FULLSCREEN("Fullscreen")
}

data class SessionScopes(
    val control: Boolean = true,
    val clipboard: Boolean = true,
    val audio: Boolean = true,
    val files: Boolean = true,
    val privacy: Boolean = false
)

data class RecentSessionEntry(
    val id: String,
    val name: String,
    val address: String,
    val isFavorite: Boolean = false,
    val lastConnectedEpochSec: Long = 0L
)

data class ScrcpySettings(
    val resolution: String = "1920x1080",
    val bitrateMbps: Int = 8,
    val fps: Int = 60,
    val codec: String = "H.264",
    val stayAwake: Boolean = true,
    val showTouches: Boolean = true,
    val qualityProfile: QualityProfile = QualityProfile.BALANCED,
    val displayFitMode: DisplayFitMode = DisplayFitMode.FIT,
    val hwAcceleration: Boolean = true,
    val audioEnabled: Boolean = true,
    val privacyDim: Boolean = false,
    val autoReconnect: Boolean = true,
    val controlLocked: Boolean = false,
    val clipboardAllowed: Boolean = true,
    val filesAllowed: Boolean = true
)

data class KdeConnectPluginConfig(
    val batteryEnabled: Boolean = true,
    val clipboardEnabled: Boolean = true,
    val autoClipboardSync: Boolean = true,
    val clipboardPaused: Boolean = false,
    val notificationsEnabled: Boolean = true,
    val smsEnabled: Boolean = false,
    val fileSystemEnabled: Boolean = true,
    val pingEnabled: Boolean = true,
    val mediaControlEnabled: Boolean = true,
    val remoteInputEnabled: Boolean = true,
    val commandsEnabled: Boolean = true,
    val blockedPackages: Set<String> = emptySet()
)

data class NotificationMirrorItem(
    val id: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestampEpochSec: Long,
    val canReply: Boolean = false
)

data class MediaPlayerState(
    val playerName: String = "No active player",
    val availablePlayers: List<String> = emptyList(),
    val title: String = "No media playing",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val positionSec: Int = 0,
    val durationSec: Int = 0,
    val volumePercent: Int = 70,
    val isMuted: Boolean = false
)

@Serializable
data class RunCommandItem(
    val id: String,
    val label: String,
    val actionKey: String,
    val description: String = "",
    val requiresConfirmation: Boolean = false
)

enum class AudioTransport(val label: String) {
    WIFI("Wi-Fi"),
    USB("USB (ADB)"),
    BLUETOOTH("Bluetooth")
}

enum class AudioSourceMode(val label: String) {
    VOICE_COMMUNICATION("Voice Comm (NS/AEC)"),
    MIC("Raw MIC")
}

enum class JitterMode(val label: String) {
    LOW_LATENCY("Low Latency"),
    STABLE("Stable Buffer")
}

data class WoMicState(
    val isStreaming: Boolean = false,
    val transport: AudioTransport = AudioTransport.WIFI,
    val requestedSource: AudioSourceMode = AudioSourceMode.VOICE_COMMUNICATION,
    val activeSource: String = "Idle",
    val sampleRateHz: Int = 16000,
    val isStereo: Boolean = false,
    val isMuted: Boolean = false,
    val pushToTalkActive: Boolean = false,
    val nsEnabled: Boolean = true,
    val aecEnabled: Boolean = true,
    val agcEnabled: Boolean = true,
    val jitterMode: JitterMode = JitterMode.LOW_LATENCY,
    val monitorSpeakers: Boolean = false,
    val isClipping: Boolean = false,
    val connectedClients: Int = 0,
    val pcmPort: Int = 8123,
    val statusPort: Int = 8124,
    val lastError: String? = null
)

enum class CameraResolutionPreset(val label: String, val width: Int, val height: Int) {
    P640("640p", 640, 480),
    P720("720p", 1280, 720),
    P1080("1080p", 1920, 1080)
}

enum class OrientationLock(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

data class CamDroidState(
    val isServerRunning: Boolean = false,
    val port: Int = 4747,
    val useFrontCamera: Boolean = false,
    val torchEnabled: Boolean = false,
    val focusLocked: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val exposureIndex: Int = 0,
    val resolution: CameraResolutionPreset = CameraResolutionPreset.P720,
    val targetFps: Int = 30,
    val jpegQuality: Int = 75,
    val orientationLock: OrientationLock = OrientationLock.AUTO,
    val rotationDegrees: Int = 0,
    val flipHorizontal: Boolean = false,
    val connectedClients: Int = 0,
    val thermalStatus: String = "Nominal",
    val autoThrottleEnabled: Boolean = true,
    val batteryPercent: Int = 100,
    val lastError: String? = null
)

enum class MeetingPlatform(val label: String) {
    ZOOM("Zoom"),
    GOOGLE_MEET("Google Meet"),
    MICROSOFT_TEAMS("Teams")
}

enum class VideoFallbackMode(val label: String) {
    BLACK("Black Screen"),
    STATIC_CARD("Paused Card")
}

data class MeetingDeckState(
    val platform: MeetingPlatform = MeetingPlatform.ZOOM,
    val inCall: Boolean = false,
    val micMuted: Boolean = false,
    val videoEnabled: Boolean = true,
    val fallbackMode: VideoFallbackMode = VideoFallbackMode.STATIC_CARD,
    val screenSharing: Boolean = false,
    val handRaised: Boolean = false,
    val chatOpen: Boolean = false,
    val participantsOpen: Boolean = false,
    val antiEchoEnabled: Boolean = true,
    val lastActionStatus: String? = null
)

data class LocalFileEntry(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModifiedEpochSec: Long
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
    val sha256: String? = null,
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
