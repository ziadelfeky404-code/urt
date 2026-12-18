package com.example.scrcpy

import com.example.core.UrtLogger
import com.example.model.ScrcpySettings
import com.example.model.SignalingEnvelope
import com.example.network.SignalingClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class ScrcpyController(private val signalingClient: SignalingClient) {

    fun isAdbWifiLikelyEnabled(): Boolean {
        return runCatching {
            val process = Runtime.getRuntime().exec(arrayOf("getprop", "service.adb.tcp.port"))
            val value = process.inputStream.bufferedReader().readText().trim()
            value.toIntOrNull()?.let { it > 0 } ?: false
        }.getOrDefault(false)
    }

    suspend fun probeScrcpyTunnel(hostIp: String, port: Int): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(hostIp, port), 1200)
            }
            true
        }.getOrDefault(false)
    }

    fun sendScrcpyConfig(deviceId: String, settings: ScrcpySettings): Boolean {
        val payload = "res=${settings.resolution};bitrate=${settings.bitrateMbps}M;fps=${settings.fps};codec=${settings.codec};stayAwake=${settings.stayAwake};showTouches=${settings.showTouches}"
        UrtLogger.info("scrcpy", "Dispatching scrcpy config: $payload")
        return signalingClient.sendEnvelope(
            SignalingEnvelope(
                type = "scrcpy_config",
                deviceId = deviceId,
                payload = payload
            )
        )
    }

    fun sendControlAction(deviceId: String, action: String): Boolean {
        UrtLogger.info("scrcpy", "Sending control event '$action' to $deviceId")
        return signalingClient.sendEnvelope(
            SignalingEnvelope(
                type = "scrcpy_input",
                deviceId = deviceId,
                payload = action
            )
        )
    }
}
