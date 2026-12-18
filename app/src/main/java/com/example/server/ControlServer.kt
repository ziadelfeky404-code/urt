package com.example.server

import android.os.Build
import com.example.core.UrtLogger
import com.example.model.KdeConnectPluginConfig
import com.example.model.NotificationMirrorItem
import com.example.network.PairingRateLimiter
import com.example.network.UrtCommandRequest
import com.example.network.UrtProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * Full NDJSON control channel server bound to 0.0.0.0:8765.
 * Matches every command type in the URT Windows Tauri/Rust contract.
 */
class ControlServer(
    private val isValidToken: (String?) -> Boolean,
    private val getInfoProvider: () -> InfoSnapshot,
    private val getPlugins: () -> KdeConnectPluginConfig,
    private val onSetPlugins: (KdeConnectPluginConfig) -> Unit,
    private val getActivePairCode: () -> Pair<String, Long>?,
    private val onPairAccepted: (peerName: String, peerIp: String, token: String) -> Unit,
    private val onPairRejected: () -> Unit,
    private val onUnpair: () -> Unit,
    private val getClipboard: () -> String,
    private val setClipboard: (String) -> Unit,
    private val onClipboardPause: (Boolean) -> Unit,
    private val onShareText: (String) -> Unit,
    private val onRingAction: (String) -> Unit,
    private val getNotifications: () -> List<NotificationMirrorItem>,
    private val onDismissNotification: (String) -> Boolean,
    private val onReplyNotification: (String, String) -> Boolean,
    private val getBlocklist: () -> Set<String>,
    private val onSetBlocklist: (Set<String>) -> Unit,
    private val onMediaControl: (String, String?) -> String,
    private val onPointer: (Float, Float, String?) -> Boolean,
    private val onClick: (String) -> Boolean,
    private val onKeyEvent: (String) -> Boolean,
    private val onInputText: (String) -> Boolean,
    private val onTakeScreenshot: () -> Pair<String?, Pair<String, String>?>,
    private val onRunCommand: (String) -> Pair<Boolean, String?>,
    private val onFlashlight: (Boolean) -> Boolean,
    private val onCameraConfig: (JsonObject) -> Unit,
    private val onCameraControl: (String, String?) -> Boolean,
    private val onCameraStop: () -> Unit,
    private val onCameraSnapshot: () -> String?,
    private val onMicConfig: (JsonObject) -> Unit,
    private val onMicMute: (Boolean) -> Unit,
    private val onMicPtt: (Boolean) -> Unit,
    private val onMicStop: () -> Unit,
    private val onMicTest: () -> Boolean,
    private val onMicMonitorToggle: () -> Boolean,
    private val onMeetingShortcut: (String, String?, Boolean?) -> Unit,
    private val onRequestPermission: (String) -> Boolean,
    private val onFileOp: (String, JsonObject) -> Pair<Boolean, String?>,
    private val onOpenSettings: (String) -> Boolean,
    private val onSessionConfig: (Boolean, List<String>) -> Unit,
    private val onSessionDisconnect: () -> Unit
) {
    data class InfoSnapshot(
        val deviceName: String,
        val model: String,
        val androidVersion: String,
        val sdk: Int,
        val serial: String,
        val batteryPercent: Int,
        val isCharging: Boolean,
        val localIp: String?,
        val camRunning: Boolean,
        val micRunning: Boolean
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rateLimiter = PairingRateLimiter()
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    fun start(port: Int = UrtProtocol.CONTROL_PORT) {
        if (_isRunning.value) return
        acceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(port, 16, InetAddress.getByName("0.0.0.0"))
                serverSocket = ss
                _isRunning.value = true
                UrtLogger.net("ControlServer", "Listening on 0.0.0.0:$port (NDJSON)")
                while (isActive && !ss.isClosed) {
                    val client = ss.accept()
                    launch { handleClient(client) }
                }
            }.onFailure {
                if (_isRunning.value) UrtLogger.warn("ControlServer", "Stopped: ${it.message}")
            }.also {
                _isRunning.value = false
                _connectedClients.value = 0
            }
        }
    }

    fun stop() {
        _isRunning.value = false
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _connectedClients.value = 0
        UrtLogger.net("ControlServer", "Control server stopped cleanly")
    }

    private fun handleClient(socket: Socket) {
        _connectedClients.value = (_connectedClients.value + 1).coerceAtLeast(1)
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        try {
            socket.soTimeout = 90_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
            while (!socket.isClosed) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) continue
                val req = UrtProtocol.parseRequest(line)
                val response = if (req == null) {
                    UrtProtocol.error("unknown", "ERR_BAD_JSON", "Malformed NDJSON request")
                } else {
                    dispatchRequest(req, remoteIp)
                }
                writer.write(response)
                writer.flush()
            }
        } catch (_: Throwable) {
            // Peer closed connection
        } finally {
            runCatching { socket.close() }
            _connectedClients.value = (_connectedClients.value - 1).coerceAtLeast(0)
        }
    }

    private fun dispatchRequest(req: UrtCommandRequest, remoteIp: String): String {
        val p = req.payload
        val publicTypes = setOf("ping", "get_info", "pair", "pair_accept", "pair_reject")
        if (req.type !in publicTypes && !isValidToken(req.token)) {
            return UrtProtocol.error(req.id, "ERR_UNAUTHORIZED", "Valid paired device_token required for '${req.type}'")
        }

        val plugins = getPlugins()

        return when (req.type) {
            "ping" -> {
                val info = getInfoProvider()
                UrtProtocol.ok(req.id, buildJsonObject {
                    put("ok", true)
                    put("deviceName", info.deviceName)
                    put("battery", info.batteryPercent)
                    put("charging", info.isCharging)
                    put("wifiIp", info.localIp ?: "")
                })
            }

            "get_info" -> {
                val info = getInfoProvider()
                UrtProtocol.ok(req.id, buildJsonObject {
                    put("model", info.model)
                    put("androidVersion", info.androidVersion)
                    put("battery", info.batteryPercent)
                    put("charging", info.isCharging)
                    put("wifiIp", info.localIp ?: "")
                    put("serial", info.serial)
                    put("sdk", info.sdk)
                })
            }

            "pair" -> handlePair(req.id, p, remoteIp)

            "pair_accept" -> {
                val code = p.str("code").orEmpty()
                val active = getActivePairCode()
                if (active == null || code != active.first) {
                    UrtProtocol.error(req.id, "ERR_INVALID_CODE", "Pairing code mismatch or expired")
                } else {
                    val token = UrtProtocol.generateDeviceToken()
                    onPairAccepted(p.str("name") ?: "Windows PC", remoteIp, token)
                    UrtProtocol.ok(req.id, buildJsonObject { put("ok", true); put("token", token) })
                }
            }

            "pair_reject" -> {
                onPairRejected()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "unpair" -> {
                onUnpair()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "get_clipboard" -> {
                if (!plugins.clipboardEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Clipboard plugin disabled")
                UrtProtocol.ok(req.id, buildJsonObject { put("text", getClipboard()) })
            }

            "set_clipboard" -> {
                if (!plugins.clipboardEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Clipboard plugin disabled")
                setClipboard(p.str("text").orEmpty())
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "clipboard_pause" -> {
                onClipboardPause(p.bool("paused") ?: false)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "share_text" -> {
                onShareText(p.str("text").orEmpty())
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "ring" -> {
                val action = p.str("action") ?: "start"
                onRingAction(action)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "get_notifications" -> {
                if (!plugins.notificationsEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Notifications plugin disabled")
                val arr = buildJsonArray {
                    getNotifications().forEach { n ->
                        add(buildJsonObject {
                            put("key", n.id)
                            put("packageName", n.packageName)
                            put("appName", n.appName)
                            put("title", n.title)
                            put("text", n.text)
                            put("time", n.timestampEpochSec * 1000L)
                            put("replyable", n.canReply)
                        })
                    }
                }
                UrtProtocol.ok(req.id, buildJsonObject { put("notifications", arr) })
            }

            "dismiss_notification" -> {
                val ok = onDismissNotification(p.str("key").orEmpty())
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_DISMISS_FAILED", "Could not dismiss notification")
            }

            "reply_notification" -> {
                val ok = onReplyNotification(p.str("key").orEmpty(), p.str("text").orEmpty())
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_REPLY_FAILED", "Notification not replyable or listener disabled")
            }

            "get_blocklist" -> UrtProtocol.ok(req.id, buildJsonObject {
                put("packages", buildJsonArray { getBlocklist().forEach { add(JsonPrimitive(it)) } })
            })

            "set_blocklist" -> {
                val pkgs = p["packages"]?.let { el ->
                    runCatching { el.jsonArray.mapNotNull { it.jsonPrimitive.contentOrNull }.toSet() }.getOrDefault(emptySet())
                } ?: emptySet()
                onSetBlocklist(pkgs)
                UrtProtocol.ok(req.id, buildJsonObject {
                    put("packages", buildJsonArray { pkgs.forEach { add(JsonPrimitive(it)) } })
                })
            }

            "media_control" -> {
                if (!plugins.mediaControlEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Media plugin disabled")
                val state = onMediaControl(p.str("action") ?: "playpause", p.str("value"))
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true); put("state", state) })
            }

            "pointer" -> {
                if (!plugins.remoteInputEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Remote Input disabled")
                val ok = onPointer(p.float("dx") ?: 0f, p.float("dy") ?: 0f, p.str("button"))
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_A11Y_DISABLED", "Enable Accessibility Service for pointer control")
            }

            "click" -> {
                if (!plugins.remoteInputEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Remote Input disabled")
                val ok = onClick(p.str("button") ?: "left")
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_A11Y_DISABLED", "Enable Accessibility Service for click control")
            }

            "key_event" -> {
                if (!plugins.remoteInputEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Remote Input disabled")
                val ok = onKeyEvent(p.str("key").orEmpty())
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_A11Y_DISABLED", "Key event unsupported or Accessibility disabled")
            }

            "input_text" -> {
                if (!plugins.remoteInputEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Remote Input disabled")
                val ok = onInputText(p.str("text").orEmpty())
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_INPUT_FAILED", "No focused text field or Accessibility disabled")
            }

            "take_screenshot" -> {
                val (b64, err) = onTakeScreenshot()
                if (b64 != null) UrtProtocol.ok(req.id, buildJsonObject { put("jpegBase64", b64) })
                else UrtProtocol.error(req.id, err?.first ?: "ERR_SCREENSHOT", err?.second ?: "Screenshot unavailable")
            }

            "run_command" -> {
                if (!plugins.commandsEnabled) return UrtProtocol.error(req.id, "ERR_PLUGIN_DISABLED", "Commands plugin disabled")
                val cmd = p.str("cmd") ?: p.str("commandId").orEmpty()
                val (ok, errMsg) = onRunCommand(cmd)
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_NOT_ALLOWED", errMsg ?: "Command '$cmd' is not whitelisted")
            }

            "flashlight" -> {
                val ok = onFlashlight(p.bool("on") ?: false)
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_TORCH_FAILED", "Back camera torch unavailable")
            }

            "camera_config" -> {
                onCameraConfig(p)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "camera_control" -> {
                val ok = onCameraControl(p.str("action").orEmpty(), p.str("value"))
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_CAMERA_CONTROL", "Unsupported camera action")
            }

            "camera_stop" -> {
                onCameraStop()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "camera_snapshot" -> {
                val b64 = onCameraSnapshot()
                if (b64 != null) UrtProtocol.ok(req.id, buildJsonObject { put("jpegBase64", b64) })
                else UrtProtocol.error(req.id, "ERR_NO_FRAME", "No camera frame available yet")
            }

            "mic_config" -> {
                onMicConfig(p)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "mic_mute" -> {
                onMicMute(p.bool("muted") ?: false)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "mic_ptt" -> {
                onMicPtt(p.bool("on") ?: false)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "mic_stop" -> {
                onMicStop()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "mic_test" -> {
                val ok = onMicTest()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", ok) })
            }

            "mic_monitor" -> {
                val monitoring = onMicMonitorToggle()
                UrtProtocol.ok(req.id, buildJsonObject {
                    put("ok", true)
                    put("monitoring", monitoring)
                    put("warning", "Use headphones to avoid echo feedback loops")
                })
            }

            "meeting_shortcut" -> {
                onMeetingShortcut(p.str("action").orEmpty(), p.str("key"), p.bool("antiEcho"))
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "virtual_device_detect" -> UrtProtocol.ok(req.id, buildJsonObject {
                put("found", false)
                put("hint", "Windows driver required")
            })

            "set_plugins" -> {
                val obj = p["plugins"]?.let { runCatching { it.jsonObject }.getOrNull() } ?: p
                val updated = plugins.copy(
                    clipboardEnabled = obj.bool("clipboard") ?: plugins.clipboardEnabled,
                    notificationsEnabled = obj.bool("notifications") ?: plugins.notificationsEnabled,
                    batteryEnabled = obj.bool("battery") ?: plugins.batteryEnabled,
                    fileSystemEnabled = obj.bool("share") ?: plugins.fileSystemEnabled,
                    mediaControlEnabled = obj.bool("media") ?: plugins.mediaControlEnabled,
                    remoteInputEnabled = obj.bool("remoteInput") ?: plugins.remoteInputEnabled,
                    commandsEnabled = obj.bool("commands") ?: plugins.commandsEnabled
                )
                onSetPlugins(updated)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "request_permission" -> {
                val granted = onRequestPermission(p.str("permission").orEmpty())
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true); put("granted", granted) })
            }

            "file_op" -> {
                val (ok, err) = onFileOp(p.str("op").orEmpty(), p)
                if (ok) UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
                else UrtProtocol.error(req.id, "ERR_FILE_OP", err ?: "File operation failed")
            }

            "open_settings" -> {
                val opened = onOpenSettings(p.str("target").orEmpty())
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true); put("opened", opened) })
            }

            "session_config" -> {
                val reconnect = p.bool("reconnect") ?: true
                val scopes = (p["scopes"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
                onSessionConfig(reconnect, scopes)
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            "session_disconnect" -> {
                onSessionDisconnect()
                UrtProtocol.ok(req.id, buildJsonObject { put("ok", true) })
            }

            else -> UrtProtocol.error(req.id, "ERR_UNKNOWN_TYPE", "Unsupported command '${req.type}'")
        }
    }

    private fun handlePair(id: String, p: JsonObject, remoteIp: String): String {
        if (rateLimiter.isLockedOut()) {
            val rem = rateLimiter.remainingLockoutSeconds()
            return UrtProtocol.error(id, "ERR_RATE_LIMITED", "Locked out for ${rem}s after too many attempts")
        }
        val code = p.str("code").orEmpty()
        val peerName = p.str("name") ?: "Windows PC"
        val active = getActivePairCode()
        val now = System.currentTimeMillis() / 1000L
        if (active == null || now > active.second) {
            return UrtProtocol.error(id, "ERR_PAIR_EXPIRED", "Pairing code expired or inactive")
        }
        if (code != active.first) {
            val locked = rateLimiter.recordFailure(now)
            return UrtProtocol.error(
                id,
                if (locked) "ERR_RATE_LIMITED" else "ERR_INVALID_CODE",
                if (locked) "Max 5 attempts reached; locked for 60s" else "Invalid 6-digit pairing code"
            )
        }
        rateLimiter.reset()
        val token = UrtProtocol.generateDeviceToken()
        onPairAccepted(peerName, remoteIp, token)
        return UrtProtocol.ok(id, buildJsonObject {
            put("ok", true)
            put("token", token)
            put("deviceName", Build.MODEL)
        })
    }

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.contentOrNull }.getOrNull()
    private fun JsonObject.bool(key: String): Boolean? = runCatching { this[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()
    private fun JsonObject.float(key: String): Float? = runCatching { this[key]?.jsonPrimitive?.floatOrNull }.getOrNull()
}
