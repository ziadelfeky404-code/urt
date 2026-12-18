package com.example.data

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.util.Base64
import android.view.KeyEvent
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import com.example.core.UrtLogger
import com.example.filetransfer.UrtFileManager
import com.example.kdeconnect.KdeConnectClient
import com.example.model.AudioSourceMode
import com.example.model.AudioTransport
import com.example.model.CamDroidState
import com.example.model.CameraResolutionPreset
import com.example.model.JitterMode
import com.example.model.KdeConnectPluginConfig
import com.example.model.LocalFileEntry
import com.example.model.MediaPlayerState
import com.example.model.MeetingDeckState
import com.example.model.NotificationMirrorItem
import com.example.model.OrientationLock
import com.example.model.PendingPairRequest
import com.example.model.RecentSessionEntry
import com.example.model.RunCommandItem
import com.example.model.SessionScopes
import com.example.model.WoMicState
import com.example.network.UrtProtocol
import com.example.server.CamDroidServer
import com.example.server.ControlServer
import com.example.server.RingAlarmController
import com.example.server.WoMicAudioServer
import com.example.service.UrtAccessibilityService
import com.example.service.UrtControlService
import com.example.service.UrtNotificationListenerService
import com.example.service.UrtStreamingService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID

/**
 * Coordinates all 5 URT Phone Tools modules and real system services:
 * - UrtControlService (:8765 NDJSON + WakeLock)
 * - CamDroidServer (:4747 MJPEG /video, /snapshot, /status)
 * - WoMicAudioServer (:8123 TCP PCM + :8124 HTTP /status & /audio.wav)
 * - UrtNotificationListenerService (live feed, cancel, RemoteInput reply, blocklist)
 * - UrtAccessibilityService (pointer, click, keys, input_text, screenshot)
 */
class UrtSuiteCoordinator(
    private val context: Context,
    private val kdeConnectClient: KdeConnectClient,
    private val isValidToken: (String?) -> Boolean,
    private val onHostPairedFromRemote: (peerName: String, peerIp: String, token: String) -> Unit,
    private val onUnpairAll: () -> Unit = {},
    private val onStatusBanner: (String) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val ringController = RingAlarmController(context)
    val fileManager = UrtFileManager(context)
    val camDroidServer = CamDroidServer()

    private val _plugins = MutableStateFlow(KdeConnectPluginConfig())
    val plugins: StateFlow<KdeConnectPluginConfig> = _plugins.asStateFlow()

    private val _woMicState = MutableStateFlow(WoMicState())
    val woMicState: StateFlow<WoMicState> = _woMicState.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _micDb = MutableStateFlow(-60f)
    val micDb: StateFlow<Float> = _micDb.asStateFlow()

    val woMicServer = WoMicAudioServer { norm, db, clipping ->
        _micLevel.value = norm
        _micDb.value = db
        if (_woMicState.value.isClipping != clipping) {
            _woMicState.update { it.copy(isClipping = clipping) }
        }
    }

    private val _camDroidState = MutableStateFlow(CamDroidState())
    val camDroidState: StateFlow<CamDroidState> = _camDroidState.asStateFlow()

    private val _meetingState = MutableStateFlow(MeetingDeckState())
    val meetingState: StateFlow<MeetingDeckState> = _meetingState.asStateFlow()

    val notifications: StateFlow<List<NotificationMirrorItem>> = UrtNotificationListenerService.notifications

    private val _mediaState = MutableStateFlow(
        MediaPlayerState(
            playerName = "System Media",
            availablePlayers = listOf("System Media"),
            title = "Ready for media control",
            volumePercent = readSystemVolumePercent()
        )
    )
    val mediaState: StateFlow<MediaPlayerState> = _mediaState.asStateFlow()

    private val _whitelistedCommands = MutableStateFlow(UrtProtocol.defaultWhitelistedCommands())
    val whitelistedCommands: StateFlow<List<RunCommandItem>> = _whitelistedCommands.asStateFlow()

    private val _recentSessions = MutableStateFlow<List<RecentSessionEntry>>(emptyList())
    val recentSessions: StateFlow<List<RecentSessionEntry>> = _recentSessions.asStateFlow()

    private val _activeScopes = MutableStateFlow(SessionScopes())
    val activeScopes: StateFlow<SessionScopes> = _activeScopes.asStateFlow()

    private val _pendingPairRequest = MutableStateFlow<PendingPairRequest?>(null)
    val pendingPairRequest: StateFlow<PendingPairRequest?> = _pendingPairRequest.asStateFlow()

    private val _localPairCode = MutableStateFlow<Pair<String, Long>?>(null)
    val localPairCode: StateFlow<Pair<String, Long>?> = _localPairCode.asStateFlow()

    private val _localFileEntries = MutableStateFlow<List<LocalFileEntry>>(emptyList())
    val localFileEntries: StateFlow<List<LocalFileEntry>> = _localFileEntries.asStateFlow()

    private val _sharedClipboardText = MutableStateFlow("")
    val sharedClipboardText: StateFlow<String> = _sharedClipboardText.asStateFlow()

    // Clipboard echo guard & 300ms debounce
    @Volatile private var lastRemoteClipboardWrite: String = ""
    private var clipDebounceJob: Job? = null
    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        val cfg = _plugins.value
        if (!cfg.clipboardEnabled || !cfg.autoClipboardSync || cfg.clipboardPaused) return@OnPrimaryClipChangedListener
        clipDebounceJob?.cancel()
        clipDebounceJob = scope.launch {
            delay(300L)
            val text = kdeConnectClient.readClipboardText()
            if (text.isNotEmpty() && text != lastRemoteClipboardWrite) {
                _sharedClipboardText.value = text
                UrtLogger.info("Clipboard", "Auto-synced local clip (${text.length} chars)")
            }
        }
    }

    private var telemetryJob: Job? = null

    val controlServer = ControlServer(
        isValidToken = isValidToken,
        getInfoProvider = {
            val (pct, charging) = kdeConnectClient.readBatteryState()
            ControlServer.InfoSnapshot(
                deviceName = Build.MODEL,
                model = "${Build.MANUFACTURER} ${Build.MODEL}",
                androidVersion = Build.VERSION.RELEASE ?: "Unknown",
                sdk = Build.VERSION.SDK_INT,
                serial = "${Build.MANUFACTURER}_${Build.ID}".replace(" ", "_"),
                batteryPercent = pct,
                isCharging = charging,
                localIp = getLocalWifiIpv4(),
                camRunning = camDroidServer.isRunning.value,
                micRunning = woMicServer.isRunning.value
            )
        },
        getPlugins = { _plugins.value },
        onSetPlugins = { updated -> _plugins.value = updated },
        getActivePairCode = { _localPairCode.value },
        onPairAccepted = { name, ip, token ->
            onHostPairedFromRemote(name, ip, token)
            _localPairCode.value = null
            onStatusBanner("Paired with $name ($ip)")
        },
        onPairRejected = {
            _localPairCode.value = null
            _pendingPairRequest.value = null
            onStatusBanner("Pairing request rejected")
        },
        onUnpair = {
            onUnpairAll()
            sessionDisconnectClean()
            onStatusBanner("Unpaired and disconnected")
        },
        getClipboard = { kdeConnectClient.readClipboardText() },
        setClipboard = { text ->
            lastRemoteClipboardWrite = text
            _sharedClipboardText.value = text
            kdeConnectClient.writeClipboardText(text)
            onStatusBanner("Clipboard updated from remote host")
        },
        onClipboardPause = { paused ->
            _plugins.update { it.copy(clipboardPaused = paused) }
        },
        onShareText = { text ->
            lastRemoteClipboardWrite = text
            _sharedClipboardText.value = text
            kdeConnectClient.writeClipboardText(text)
            onStatusBanner("Received shared text/URL")
        },
        onRingAction = { action ->
            if (action == "stop") ringController.stopRinging() else ringController.startRinging()
        },
        getNotifications = { UrtNotificationListenerService.getActive() },
        onDismissNotification = { key -> UrtNotificationListenerService.dismiss(key) },
        onReplyNotification = { key, text -> UrtNotificationListenerService.reply(key, text) },
        getBlocklist = { UrtNotificationListenerService.getBlocklist() },
        onSetBlocklist = { pkgs ->
            UrtNotificationListenerService.setBlocklist(pkgs)
            _plugins.update { it.copy(blockedPackages = pkgs) }
        },
        onMediaControl = { action, value ->
            when (action.lowercase()) {
                "playpause", "play_pause" -> dispatchMediaAction("play_pause")
                "prev", "previous" -> dispatchMediaAction("previous")
                "next" -> dispatchMediaAction("next")
                "mute" -> dispatchMediaAction("mute")
                "volume" -> value?.toIntOrNull()?.let { setMediaVolume(it) }
                "seek" -> value?.toIntOrNull()?.let { setMediaSeek(it) }
            }
            if (_mediaState.value.isPlaying) "playing" else "paused"
        },
        onPointer = { dx, dy, button -> UrtAccessibilityService.pointer(dx, dy, button) },
        onClick = { button -> UrtAccessibilityService.click(button) },
        onKeyEvent = { key -> UrtAccessibilityService.keyEvent(key) },
        onInputText = { text -> UrtAccessibilityService.sendText(text) },
        onTakeScreenshot = {
            when (val res = UrtAccessibilityService.takeScreenshotBase64()) {
                is UrtAccessibilityService.ScreenshotResult.Ok -> res.jpegBase64 to null
                is UrtAccessibilityService.ScreenshotResult.Error -> null to (res.code to res.message)
            }
        },
        onRunCommand = { cmd -> executeRemoteWhitelistedCommand(cmd) },
        onFlashlight = { on -> setHardwareTorch(on) },
        onCameraConfig = { obj -> applyCameraConfigJson(obj) },
        onCameraControl = { action, value -> applyCameraControlAction(action, value) },
        onCameraStop = { stopCamDroid() },
        onCameraSnapshot = {
            camDroidServer.getLatestSnapshotBytes()?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        },
        onMicConfig = { obj -> applyMicConfigJson(obj) },
        onMicMute = { muted -> updateWoMicConfig { it.copy(isMuted = muted) } },
        onMicPtt = { on -> setPushToTalkHeld(on) },
        onMicStop = { stopWoMic() },
        onMicTest = {
            if (!woMicServer.isRunning.value) startWoMic()
            woMicServer.isRunning.value
        },
        onMicMonitorToggle = {
            val next = !_woMicState.value.monitorSpeakers
            updateWoMicConfig { it.copy(monitorSpeakers = next) }
            next
        },
        onMeetingShortcut = { action, _, antiEcho ->
            if (antiEcho != null) updateMeetingState { it.copy(antiEchoEnabled = antiEcho) }
            _meetingState.update { it.copy(lastActionStatus = "Meeting shortcut ack: $action") }
        },
        onRequestPermission = { perm ->
            when (perm.lowercase()) {
                "camera" -> ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                "microphone", "record_audio" -> ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                "notification_access" -> UrtNotificationListenerService.isEnabled()
                "accessibility" -> UrtAccessibilityService.isEnabled()
                else -> openAndroidSettingsTarget(perm)
            }
        },
        onFileOp = { op, obj -> handleSandboxFileOp(op, obj) },
        onOpenSettings = { target -> openAndroidSettingsTarget(target) },
        onSessionConfig = { reconnect, scopes ->
            _activeScopes.value = SessionScopes(
                control = "control" in scopes || scopes.isEmpty(),
                clipboard = "clipboard" in scopes || scopes.isEmpty(),
                audio = "audio" in scopes || scopes.isEmpty(),
                files = "files" in scopes || scopes.isEmpty(),
                privacy = "privacy" in scopes
            )
            UrtLogger.info("Session", "Configured scopes=$scopes reconnect=$reconnect")
        },
        onSessionDisconnect = { sessionDisconnectClean() }
    )

    init {
        refreshLocalFiles()
        refreshTelemetry()
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.addPrimaryClipChangedListener(clipboardListener)
        }
        controlServer.start(UrtProtocol.CONTROL_PORT)
        UrtControlService.onTeardownRequested = { shutdownAll() }
        UrtControlService.start(context)
        UrtStreamingService.onCleanStop = { shutdownAll() }

        telemetryJob = scope.launch {
            while (isActive) {
                delay(2000L)
                refreshTelemetry()
                _woMicState.update { it.copy(connectedClients = woMicServer.connectedClients.value, activeSource = woMicServer.activeSourceLabel) }
                _camDroidState.update { it.copy(connectedClients = camDroidServer.clientCount.value) }
                camDroidServer.updateMeta(_camDroidState.value)
            }
        }
    }

    fun syncPluginsFromPrefs(config: KdeConnectPluginConfig) {
        _plugins.value = config
    }

    fun openAndroidSettingsTarget(target: String): Boolean {
        val action = when (target.lowercase()) {
            "notification_access", "notifications" -> Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            "accessibility" -> Settings.ACTION_ACCESSIBILITY_SETTINGS
            "microphone", "camera", "app" -> Settings.ACTION_APPLICATION_DETAILS_SETTINGS
            else -> Settings.ACTION_SETTINGS
        }
        return runCatching {
            val intent = if (action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
                Intent(action, android.net.Uri.fromParts("package", context.packageName, null))
            } else Intent(action)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun setHardwareTorch(on: Boolean): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return false
            val backId = cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK &&
                    chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return false
            cm.setTorchMode(backId, on)
            updateCamDroidConfig { it.copy(torchEnabled = on) }
            true
        }.getOrDefault(false)
    }

    private fun executeRemoteWhitelistedCommand(cmd: String): Pair<Boolean, String?> {
        return when (cmd.lowercase()) {
            "lock", "lock_screen" -> UrtAccessibilityService.keyEvent("LOCK_SCREEN") to null
            "screenshot", "take_screenshot" -> UrtAccessibilityService.keyEvent("SCREENSHOT") to null
            "open_folder", "open_downloads" -> {
                onStatusBanner("Downloads/URT: ${_localFileEntries.value.size} item(s)")
                true to null
            }
            "sleep", "sleep_device" -> {
                val ok = UrtAccessibilityService.keyEvent("LOCK_SCREEN")
                ok to if (ok) null else "Accessibility required"
            }
            "ring_device" -> {
                ringController.startRinging()
                true to null
            }
            else -> false to "Command '$cmd' is not whitelisted"
        }
    }

    private fun applyCameraConfigJson(obj: JsonObject) {
        updateCamDroidConfig { st ->
            val res = when (obj["resolution"]?.jsonPrimitive?.contentOrNull) {
                "640p", "640x480" -> CameraResolutionPreset.P640
                "1080p", "1920x1080" -> CameraResolutionPreset.P1080
                "720p", "1280x720" -> CameraResolutionPreset.P720
                else -> st.resolution
            }
            val fps = obj["fps"]?.jsonPrimitive?.intOrNull ?: st.targetFps
            val quality = obj["quality"]?.jsonPrimitive?.intOrNull ?: st.jpegQuality
            val zoom = obj["zoom"]?.jsonPrimitive?.floatOrNull ?: st.zoomRatio
            val ev = obj["exposure"]?.jsonPrimitive?.intOrNull ?: st.exposureIndex
            val orient = when (obj["orientation"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                "portrait" -> OrientationLock.PORTRAIT
                "landscape" -> OrientationLock.LANDSCAPE
                "auto" -> OrientationLock.AUTO
                else -> st.orientationLock
            }
            st.copy(
                resolution = res,
                targetFps = fps.coerceIn(10, 30),
                jpegQuality = quality.coerceIn(40, 95),
                zoomRatio = zoom.coerceIn(1.0f, 4.0f),
                exposureIndex = ev.coerceIn(-4, 4),
                orientationLock = orient
            )
        }
    }

    private fun applyCameraControlAction(action: String, value: String?): Boolean {
        return when (action.lowercase()) {
            "switch" -> { updateCamDroidConfig { it.copy(useFrontCamera = !it.useFrontCamera) }; true }
            "torch" -> {
                val on = value?.toBooleanStrictOrNull() ?: !_camDroidState.value.torchEnabled
                setHardwareTorch(if (_camDroidState.value.useFrontCamera) false else on)
            }
            "mirror" -> { updateCamDroidConfig { it.copy(flipHorizontal = !it.flipHorizontal) }; true }
            "rotate" -> { updateCamDroidConfig { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) }; true }
            "autofocus" -> { updateCamDroidConfig { it.copy(focusLocked = !it.focusLocked) }; true }
            "zoom" -> { value?.toFloatOrNull()?.let { z -> updateCamDroidConfig { it.copy(zoomRatio = z.coerceIn(1f, 4f)) } }; true }
            "exposure" -> { value?.toIntOrNull()?.let { ev -> updateCamDroidConfig { it.copy(exposureIndex = ev.coerceIn(-4, 4)) } }; true }
            else -> false
        }
    }

    private fun applyMicConfigJson(obj: JsonObject) {
        obj["gain"]?.jsonPrimitive?.floatOrNull?.let { setWoMicGain(it.coerceIn(0.5f, 3.0f)) }
        updateWoMicConfig { st ->
            val transport = when (obj["transport"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                "usb" -> AudioTransport.USB
                "bluetooth" -> AudioTransport.BLUETOOTH
                "wifi" -> AudioTransport.WIFI
                else -> st.transport
            }
            val source = when (obj["source"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                "mic" -> AudioSourceMode.MIC
                "voice_communication" -> AudioSourceMode.VOICE_COMMUNICATION
                else -> st.requestedSource
            }
            val rate = obj["sampleRate"]?.jsonPrimitive?.intOrNull ?: st.sampleRateHz
            val jitter = when (obj["jitter"]?.jsonPrimitive?.contentOrNull?.lowercase()) {
                "stable" -> JitterMode.STABLE
                "low_latency", "low" -> JitterMode.LOW_LATENCY
                else -> st.jitterMode
            }
            st.copy(transport = transport, requestedSource = source, sampleRateHz = if (rate == 48000) 48000 else 16000, jitterMode = jitter)
        }
    }

    private fun handleSandboxFileOp(op: String, obj: JsonObject): Pair<Boolean, String?> {
        return when (op.lowercase()) {
            "mkdir" -> {
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = fileManager.createFolder(name)
                refreshLocalFiles()
                res.isSuccess to res.exceptionOrNull()?.message
            }
            "rename" -> {
                val from = obj["from"]?.jsonPrimitive?.contentOrNull ?: obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val to = obj["to"]?.jsonPrimitive?.contentOrNull ?: obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = fileManager.renameEntry(from, to)
                refreshLocalFiles()
                res.isSuccess to res.exceptionOrNull()?.message
            }
            "delete" -> {
                val path = obj["path"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val res = fileManager.deleteEntry(path)
                refreshLocalFiles()
                res.isSuccess to res.exceptionOrNull()?.message
            }
            else -> false to "Unsupported file_op '$op'"
        }
    }

    private fun refreshTelemetry() {
        val (pct, _) = kdeConnectClient.readBatteryState()
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus) {
                PowerManager.THERMAL_STATUS_NONE -> "Nominal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Warm"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate"
                PowerManager.THERMAL_STATUS_SEVERE -> "Hot"
                PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY,
                PowerManager.THERMAL_STATUS_SHUTDOWN -> "Critical"
                else -> "Nominal"
            }
        } else "Nominal"

        _camDroidState.update { state ->
            val throttledFps = if (state.autoThrottleEnabled && thermal in listOf("Hot", "Critical")) {
                state.targetFps.coerceAtMost(15)
            } else state.targetFps
            state.copy(batteryPercent = pct, thermalStatus = thermal, targetFps = throttledFps)
        }
        if (thermal == "Critical" && camDroidServer.isRunning.value) {
            stopCamDroid()
            onStatusBanner("CamDroid stopped safely due to critical thermal status")
        }
    }

    fun generateLocalPairCode() {
        val code = UrtProtocol.generateSixDigitCode()
        val expiresAt = (System.currentTimeMillis() / 1000L) + UrtProtocol.PAIR_TTL_SECONDS
        _localPairCode.value = code to expiresAt
        onStatusBanner("Generated 6-digit pairing code (valid 120s)")
    }

    fun acceptPendingPair() {
        val pending = _pendingPairRequest.value ?: return
        val token = UrtProtocol.generateDeviceToken()
        onHostPairedFromRemote(pending.peerName, pending.peerIp, token)
        _pendingPairRequest.value = null
        onStatusBanner("Accepted pairing with ${pending.peerName}")
    }

    fun rejectPendingPair() {
        val pending = _pendingPairRequest.value ?: return
        _pendingPairRequest.value = null
        onStatusBanner("Rejected pairing request from ${pending.peerName}")
    }

    fun toggleRing() {
        if (ringController.isRinging.value) {
            ringController.stopRinging()
            onStatusBanner("Find My Device alarm stopped")
        } else {
            ringController.startRinging()
            onStatusBanner("Find My Device alarm ringing")
        }
    }

    fun shareTextOrUrl(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        lastRemoteClipboardWrite = trimmed
        _sharedClipboardText.value = trimmed
        kdeConnectClient.writeClipboardText(trimmed)
        onStatusBanner("Shared text/URL copied locally & queued for peer")
    }

    fun dismissNotification(id: String) {
        UrtNotificationListenerService.dismiss(id)
    }

    fun clearAllNotifications() {
        UrtNotificationListenerService.getActive().forEach { UrtNotificationListenerService.dismiss(it.id) }
    }

    fun replyToNotification(item: NotificationMirrorItem, replyText: String) {
        if (replyText.isBlank()) return
        val ok = UrtNotificationListenerService.reply(item.id, replyText)
        onStatusBanner(if (ok) "Reply sent to ${item.appName}" else "Enable Notification Access to reply")
    }

    fun dispatchMediaAction(action: String) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        when (action) {
            "play_pause" -> {
                sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                _mediaState.update { it.copy(isPlaying = !it.isPlaying) }
            }
            "previous" -> sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
            "next" -> sendMediaKey(am, KeyEvent.KEYCODE_MEDIA_NEXT)
            "mute" -> {
                val muted = !_mediaState.value.isMuted
                am?.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
                _mediaState.update { it.copy(isMuted = muted) }
            }
        }
    }

    private fun sendMediaKey(am: AudioManager?, keyCode: Int) {
        if (am == null) return
        runCatching {
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
    }

    fun setMediaVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 100)
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null) {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, (max * clamped) / 100, 0) }
        }
        _mediaState.update { it.copy(volumePercent = clamped, isMuted = clamped == 0) }
    }

    fun setMediaSeek(positionSec: Int) {
        _mediaState.update { it.copy(positionSec = positionSec.coerceIn(0, it.durationSec.coerceAtLeast(1))) }
    }

    fun selectMediaPlayer(player: String) {
        _mediaState.update { it.copy(playerName = player) }
    }

    private fun readSystemVolumePercent(): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 70
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100) / max).coerceIn(0, 100)
    }

    fun addWhitelistedCommand(label: String, actionKey: String, requiresConfirm: Boolean) {
        val cleanLabel = label.trim()
        val cleanKey = actionKey.trim().lowercase().replace(Regex("[^a-z0-9_]"), "_")
        if (cleanLabel.isEmpty() || cleanKey.isEmpty()) return
        _whitelistedCommands.update {
            it + RunCommandItem("cmd_${UUID.randomUUID().toString().take(8)}", cleanLabel, cleanKey, requiresConfirmation = requiresConfirm)
        }
        onStatusBanner("Added whitelisted command '$cleanLabel'")
    }

    fun executeWhitelistedCommand(item: RunCommandItem) {
        if (!UrtProtocol.isCommandAllowed(item.id, _whitelistedCommands.value)) {
            onStatusBanner("ERR_NOT_ALLOWED: Command blocked")
            return
        }
        val (_, err) = executeRemoteWhitelistedCommand(item.actionKey)
        onStatusBanner(err ?: "Executed '${item.label}'")
    }

    fun recordRecentSession(name: String, address: String) {
        val clean = address.trim()
        if (clean.isEmpty()) return
        val existing = _recentSessions.value.firstOrNull { it.address == clean }
        val entry = RecentSessionEntry(
            id = existing?.id ?: clean,
            name = name.ifBlank { clean },
            address = clean,
            isFavorite = existing?.isFavorite ?: false,
            lastConnectedEpochSec = System.currentTimeMillis() / 1000L
        )
        _recentSessions.update { list -> listOf(entry) + list.filterNot { it.address == clean }.take(9) }
    }

    fun toggleFavoriteSession(id: String) {
        _recentSessions.update { list -> list.map { if (it.id == id) it.copy(isFavorite = !it.isFavorite) else it } }
    }

    fun updateSessionScopes(scopes: SessionScopes) {
        _activeScopes.value = scopes
    }

    fun startWoMic() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            _woMicState.update { it.copy(lastError = "RECORD_AUDIO permission required") }
            onStatusBanner("Grant Microphone permission first")
            return
        }
        val state = _woMicState.value.copy(isStreaming = true, lastError = null)
        _woMicState.value = state
        woMicServer.start(state)
        UrtStreamingService.start(context, "WO Mic streaming :${state.pcmPort} / :${state.statusPort}")
        onStatusBanner("WO Mic active on :${state.pcmPort} (PCM) & :${state.statusPort} (HTTP)")
    }

    fun stopWoMic() {
        woMicServer.stop()
        _woMicState.update { it.copy(isStreaming = false, activeSource = "Idle", connectedClients = 0, isClipping = false) }
        stopServiceIfAllIdle()
    }

    fun updateWoMicConfig(transform: (WoMicState) -> WoMicState) {
        val next = transform(_woMicState.value)
        _woMicState.value = next
        woMicServer.isMuted = next.isMuted
        woMicServer.monitorSpeakers = next.monitorSpeakers
        woMicServer.pushToTalkRequired = next.pushToTalkActive
        _meetingState.update { it.copy(micMuted = next.isMuted) }
    }

    fun setWoMicGain(gain: Float) {
        woMicServer.currentGain = gain
    }

    fun setPushToTalkHeld(held: Boolean) {
        woMicServer.pushToTalkHeld = held
    }

    fun startCamDroid() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            _camDroidState.update { it.copy(lastError = "CAMERA permission required") }
            onStatusBanner("Grant Camera permission first")
            return
        }
        val next = _camDroidState.value.copy(isServerRunning = true, lastError = null)
        _camDroidState.value = next
        camDroidServer.updateMeta(next)
        camDroidServer.start(next.port)
        UrtStreamingService.start(context, "CamDroid MJPEG active on :${next.port}/video")
    }

    fun stopCamDroid() {
        camDroidServer.stop()
        _camDroidState.update { it.copy(isServerRunning = false, connectedClients = 0) }
        stopServiceIfAllIdle()
    }

    fun updateCamDroidConfig(transform: (CamDroidState) -> CamDroidState) {
        val raw = transform(_camDroidState.value)
        val safeTorch = if (raw.useFrontCamera) false else raw.torchEnabled
        val next = raw.copy(torchEnabled = safeTorch)
        _camDroidState.value = next
        camDroidServer.updateMeta(next)
    }

    fun onCameraFrameAvailable(proxy: ImageProxy) {
        if (!camDroidServer.isRunning.value) return
        val quality = _camDroidState.value.jpegQuality.coerceIn(40, 95)
        runCatching {
            val nv21 = yuv420888ToNv21(proxy)
            val yuv = YuvImage(nv21, ImageFormat.NV21, proxy.width, proxy.height, null)
            val out = ByteArrayOutputStream()
            yuv.compressToJpeg(Rect(0, 0, proxy.width, proxy.height), quality, out)
            camDroidServer.pushJpegFrame(out.toByteArray())
        }
    }

    private fun yuv420888ToNv21(image: ImageProxy): ByteArray {
        val yBuffer = image.planes[0].buffer
        val uBuffer = image.planes[1].buffer
        val vBuffer = image.planes[2].buffer
        val ySize = yBuffer.remaining()
        val uSize = uBuffer.remaining()
        val vSize = vBuffer.remaining()
        val nv21 = ByteArray(ySize + uSize + vSize)
        yBuffer.get(nv21, 0, ySize)
        vBuffer.get(nv21, ySize, vSize)
        uBuffer.get(nv21, ySize + vSize, uSize)
        return nv21
    }

    fun updateMeetingState(transform: (MeetingDeckState) -> MeetingDeckState) {
        val next = transform(_meetingState.value)
        _meetingState.value = next
        if (next.micMuted != _woMicState.value.isMuted) {
            _woMicState.update { it.copy(isMuted = next.micMuted) }
            woMicServer.isMuted = next.micMuted
        }
        if (next.antiEchoEnabled && _woMicState.value.monitorSpeakers) {
            _woMicState.update { it.copy(monitorSpeakers = false) }
            woMicServer.monitorSpeakers = false
        }
    }

    fun toggleMeetingMic() {
        val muted = !_meetingState.value.micMuted
        updateMeetingState { it.copy(micMuted = muted, lastActionStatus = if (muted) "Mic muted (synced :8124)" else "Mic live") }
    }

    fun toggleMeetingVideo() {
        val enabled = !_meetingState.value.videoEnabled
        updateMeetingState {
            it.copy(videoEnabled = enabled, lastActionStatus = if (enabled) "Virtual camera live" else "Fallback: ${it.fallbackMode.label}")
        }
    }

    fun leaveMeeting() {
        _meetingState.update {
            it.copy(inCall = false, screenSharing = false, handRaised = false, chatOpen = false, participantsOpen = false, lastActionStatus = "Left ${it.platform.label}")
        }
        onStatusBanner("Meeting ended")
    }

    fun refreshLocalFiles() {
        _localFileEntries.value = fileManager.listEntries()
    }

    fun createLocalFolder(name: String) {
        fileManager.createFolder(name)
            .onSuccess { refreshLocalFiles(); onStatusBanner("Created folder '$name'") }
            .onFailure { onStatusBanner(it.message ?: "Failed to create folder") }
    }

    fun renameLocalEntry(oldPath: String, newName: String) {
        fileManager.renameEntry(oldPath, newName)
            .onSuccess { refreshLocalFiles(); onStatusBanner("Renamed to '$newName'") }
            .onFailure { onStatusBanner(it.message ?: "Rename failed") }
    }

    fun deleteLocalEntry(path: String) {
        fileManager.deleteEntry(path)
            .onSuccess { refreshLocalFiles(); onStatusBanner("Deleted item") }
            .onFailure { onStatusBanner(it.message ?: "Delete failed") }
    }

    private fun sessionDisconnectClean() {
        ringController.stopRinging()
        stopWoMic()
        stopCamDroid()
        UrtStreamingService.stop(context)
    }

    private fun stopServiceIfAllIdle() {
        if (!woMicServer.isRunning.value && !camDroidServer.isRunning.value) {
            UrtStreamingService.stop(context)
        }
    }

    fun getLocalWifiIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        }.getOrNull()
    }

    fun shutdownAll() {
        telemetryJob?.cancel()
        clipDebounceJob?.cancel()
        runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.removePrimaryClipChangedListener(clipboardListener)
        }
        ringController.stopRinging()
        woMicServer.stop()
        camDroidServer.stop()
        controlServer.stop()
        UrtControlService.stop(context)
    }
}
