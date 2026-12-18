package com.example.kdeconnect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.example.core.UrtLogger
import com.example.model.KdeConnectPluginConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket

@Serializable
data class KdeConnectPacket(
    val id: Long,
    val type: String,
    val body: Map<String, String> = emptyMap()
)

data class KdeDeviceSnapshot(
    val deviceId: String,
    val deviceName: String,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val kdeAppInstalled: Boolean,
    val lastClipboardPreview: String
)

class KdeConnectClient(private val context: Context) {

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun buildIdentityPacket(deviceId: String): String {
        val packet = KdeConnectPacket(
            id = System.currentTimeMillis(),
            type = "kdeconnect.identity",
            body = mapOf(
                "deviceId" to deviceId,
                "deviceName" to Build.MODEL,
                "deviceType" to "phone",
                "protocolVersion" to "7"
            )
        )
        return json.encodeToString(packet) + "\n"
    }

    fun buildPingPacket(message: String = "Ping from URT Phone Tools"): String {
        val packet = KdeConnectPacket(
            id = System.currentTimeMillis(),
            type = "kdeconnect.ping",
            body = mapOf("message" to message)
        )
        return json.encodeToString(packet) + "\n"
    }

    fun buildBatteryPacket(): String {
        val (level, charging) = readBatteryState()
        val packet = KdeConnectPacket(
            id = System.currentTimeMillis(),
            type = "kdeconnect.battery",
            body = mapOf(
                "currentCharge" to level.toString(),
                "isCharging" to charging.toString(),
                "thresholdEvent" to "0"
            )
        )
        return json.encodeToString(packet) + "\n"
    }

    fun buildClipboardPacket(): String {
        val text = readClipboardText()
        val packet = KdeConnectPacket(
            id = System.currentTimeMillis(),
            type = "kdeconnect.clipboard",
            body = mapOf("content" to text)
        )
        return json.encodeToString(packet) + "\n"
    }

    fun readBatteryState(): Pair<Int, Boolean> {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        return pct to charging
    }

    fun readClipboardText(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return ""
        val clip = cm.primaryClip ?: return ""
        if (clip.itemCount == 0) return ""
        return clip.getItemAt(0).coerceToText(context)?.toString() ?: ""
    }

    fun writeClipboardText(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("URT Synced Clipboard", text))
    }

    fun getDeviceSnapshot(): KdeDeviceSnapshot {
        val (pct, charging) = readBatteryState()
        return KdeDeviceSnapshot(
            deviceId = "${Build.MANUFACTURER}_${Build.MODEL}".replace(" ", "_"),
            deviceName = Build.MODEL,
            batteryPercent = pct,
            isCharging = charging,
            kdeAppInstalled = isKdeConnectInstalled(),
            lastClipboardPreview = readClipboardText().take(80)
        )
    }

    fun isKdeConnectInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("org.kde.kdeconnect_tp", 0)
            true
        }.getOrDefault(false)
    }

    suspend fun sendPacketOverTcp(
        hostIp: String,
        port: Int,
        packetJson: String,
        plugins: KdeConnectPluginConfig
    ): Result<String> = withContext(Dispatchers.IO) {
        val targetPort = port.coerceIn(1714, 1764)
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(hostIp, targetPort), 1500)
                val writer = OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8)
                writer.write(buildIdentityPacket("${Build.MANUFACTURER}_${Build.MODEL}"))
                if (plugins.batteryEnabled) {
                    writer.write(buildBatteryPacket())
                }
                writer.write(packetJson)
                writer.flush()
            }
            UrtLogger.net("KDEConnect", "Sent packet to $hostIp:$targetPort")
            "Delivered packet to $hostIp:$targetPort"
        }.onFailure {
            UrtLogger.warn("KDEConnect", "TCP $hostIp:$targetPort unreachable: ${it.message}")
        }
    }
}
