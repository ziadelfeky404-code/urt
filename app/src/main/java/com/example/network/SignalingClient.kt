package com.example.network

import com.example.core.UrtLogger
import com.example.model.PairedHost
import com.example.model.SignalingEnvelope
import com.example.model.WebSocketStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.CertificatePinner
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.TlsVersion
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.concurrent.TimeUnit

class SignalingClient {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _status = MutableStateFlow(WebSocketStatus.DISCONNECTED)
    val status: StateFlow<WebSocketStatus> = _status.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _lastMessage = MutableStateFlow<SignalingEnvelope?>(null)
    val lastMessage: StateFlow<SignalingEnvelope?> = _lastMessage.asStateFlow()

    private var webSocket: WebSocket? = null

    fun buildTlsClient(host: PairedHost?): OkHttpClient {
        val tlsSpec = ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
            .tlsVersions(TlsVersion.TLS_1_3, TlsVersion.TLS_1_2)
            .build()

        val builder = OkHttpClient.Builder()
            .connectionSpecs(listOf(tlsSpec))
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .pingInterval(20, TimeUnit.SECONDS)

        if (host != null && host.certPinSha256.isNotBlank()) {
            val formattedPin = if (host.certPinSha256.startsWith("sha256/")) {
                host.certPinSha256
            } else {
                "sha256/${host.certPinSha256}"
            }
            val pinner = CertificatePinner.Builder()
                .add(host.ip, formattedPin)
                .build()
            builder.certificatePinner(pinner)
        }
        return builder.build()
    }

    fun connect(host: PairedHost) {
        disconnect()
        _status.value = WebSocketStatus.CONNECTING
        _lastError.value = null

        val url = "wss://${host.ip}:${host.wsPort}/ws"
        UrtLogger.net("WebSocket", "Connecting via TLS 1.3 to $url")

        val client = buildTlsClient(host)
        val request = Request.Builder().url(url).build()
        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _status.value = WebSocketStatus.CONNECTED
                UrtLogger.net("WebSocket", "Connected to ${host.name} ($url)")
                sendEnvelope(
                    SignalingEnvelope(
                        type = "hello",
                        deviceId = android.os.Build.MODEL,
                        payload = "URT-Android/1.0.0"
                    )
                )
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                UrtLogger.net("WebSocket", "RX: ${text.take(120)}")
                runCatching { json.decodeFromString<SignalingEnvelope>(text) }
                    .onSuccess { _lastMessage.value = it }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                _status.value = WebSocketStatus.DISCONNECTED
                UrtLogger.net("WebSocket", "Closing ($code): $reason")
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _status.value = WebSocketStatus.ERROR
                _lastError.value = t.message ?: "TLS WebSocket connection failed"
                UrtLogger.error("WebSocket", "Connection error: ${t.message}")
            }
        })
    }

    fun sendEnvelope(envelope: SignalingEnvelope): Boolean {
        val ws = webSocket ?: return false
        val encoded = json.encodeToString(envelope)
        val sent = ws.send(encoded)
        if (sent) {
            UrtLogger.net("WebSocket", "TX [${envelope.type}] -> ${envelope.deviceId}")
        }
        return sent
    }

    fun sendSdpOffer(deviceId: String, sdpSummary: String): Boolean {
        return sendEnvelope(
            SignalingEnvelope(
                type = "sdp_offer",
                deviceId = deviceId,
                sdp = sdpSummary
            )
        )
    }

    fun sendIceCandidate(deviceId: String, candidate: String): Boolean {
        return sendEnvelope(
            SignalingEnvelope(
                type = "ice_candidate",
                deviceId = deviceId,
                candidate = candidate,
                sdpMid = "0",
                sdpMLineIndex = 0
            )
        )
    }

    fun disconnect() {
        webSocket?.close(1000, "User disconnected")
        webSocket = null
        _status.value = WebSocketStatus.DISCONNECTED
    }
}
