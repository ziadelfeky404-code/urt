package com.example.server

import com.example.core.UrtLogger
import com.example.model.CamDroidState
import com.example.network.UrtProtocol
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

/**
 * CamDroid / DroidCam compatible HTTP MJPEG streaming server on 0.0.0.0:4747.
 * Endpoints:
 *   GET /video    (multipart/x-mixed-replace; boundary=--jpgboundary)
 *   GET /snapshot (image/jpeg)
 *   GET /status   (application/json)
 * Disconnecting one client never tears down the server or other clients.
 */
class CamDroidServer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val latestFrame = AtomicReference<ByteArray?>(null)
    private val mjpegClients = CopyOnWriteArrayList<ClientSession>()
    @Volatile private var currentMeta: CamDroidState = CamDroidState()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _clientCount = MutableStateFlow(0)
    val clientCount: StateFlow<Int> = _clientCount.asStateFlow()

    private class ClientSession(val socket: Socket, val out: OutputStream)

    fun start(port: Int = UrtProtocol.CAMDROID_PORT) {
        if (_isRunning.value) return
        acceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(port, 16, InetAddress.getByName("0.0.0.0"))
                serverSocket = ss
                _isRunning.value = true
                UrtLogger.net("CamDroid", "MJPEG HTTP server listening on 0.0.0.0:$port")
                while (isActive && !ss.isClosed) {
                    val sock = ss.accept()
                    launch { handleClient(sock) }
                }
            }.onFailure {
                if (_isRunning.value) UrtLogger.warn("CamDroid", "Server stopped: ${it.message}")
            }.also {
                _isRunning.value = false
                _clientCount.value = 0
            }
        }
    }

    fun stop() {
        _isRunning.value = false
        acceptJob?.cancel()
        acceptJob = null
        mjpegClients.forEach { runCatching { it.socket.close() } }
        mjpegClients.clear()
        runCatching { serverSocket?.close() }
        serverSocket = null
        _clientCount.value = 0
        UrtLogger.info("CamDroid", "MJPEG server stopped cleanly")
    }

    fun updateMeta(state: CamDroidState) {
        currentMeta = state
    }

    fun pushJpegFrame(jpegBytes: ByteArray) {
        latestFrame.set(jpegBytes)
        if (mjpegClients.isEmpty()) return
        val header = ("--jpgboundary\r\nContent-Type: image/jpeg\r\nContent-Length: ${jpegBytes.size}\r\n\r\n")
            .toByteArray(Charsets.US_ASCII)
        val tail = "\r\n".toByteArray(Charsets.US_ASCII)
        for (client in mjpegClients) {
            try {
                client.out.write(header)
                client.out.write(jpegBytes)
                client.out.write(tail)
                client.out.flush()
            } catch (_: Throwable) {
                runCatching { client.socket.close() }
                mjpegClients.remove(client)
                _clientCount.value = mjpegClients.size
            }
        }
    }

    fun getLatestSnapshotBytes(): ByteArray? = latestFrame.get()

    private suspend fun handleClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(" ").getOrNull(1) ?: "/"
            val out = socket.getOutputStream()

            when {
                path.startsWith("/status") -> {
                    val m = currentMeta
                    val body = buildJsonObject {
                        put("running", _isRunning.value)
                        put("port", m.port)
                        put("camera", if (m.useFrontCamera) "front" else "back")
                        put("resolution", "${m.resolution.width}x${m.resolution.height}")
                        put("fps", m.targetFps)
                        put("quality", m.jpegQuality)
                        put("jpegQuality", m.jpegQuality)
                        put("orientation", m.orientationLock.name.lowercase())
                        put("torch", m.torchEnabled)
                        put("zoom", m.zoomRatio)
                        put("rotation", m.rotationDegrees)
                        put("clients", _clientCount.value)
                        put("battery", m.batteryPercent)
                        put("thermal", m.thermalStatus)
                    }.toString()
                    val bytes = body.toByteArray(Charsets.UTF_8)
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray(Charsets.US_ASCII))
                    out.write(bytes)
                    out.flush()
                    socket.close()
                }

                path.startsWith("/snapshot") -> {
                    val frame = latestFrame.get()
                    if (frame == null) {
                        val msg = "No camera frame available yet"
                        val hdr = "HTTP/1.1 503 Service Unavailable\r\nContent-Length: ${msg.length}\r\nConnection: close\r\n\r\n"
                        out.write(hdr.toByteArray(Charsets.US_ASCII))
                        out.write(msg.toByteArray(Charsets.UTF_8))
                    } else {
                        val hdr = "HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
                        out.write(hdr.toByteArray(Charsets.US_ASCII))
                        out.write(frame)
                    }
                    out.flush()
                    socket.close()
                }

                path.startsWith("/video") -> {
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: multipart/x-mixed-replace; boundary=--jpgboundary\r\nCache-Control: no-cache\r\nPragma: no-cache\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray(Charsets.US_ASCII))
                    out.flush()
                    val session = ClientSession(socket, out)
                    mjpegClients.add(session)
                    _clientCount.value = mjpegClients.size
                    while (_isRunning.value && !socket.isClosed) {
                        delay(500L)
                    }
                }

                else -> {
                    val html = "<html><body><h3>URT CamDroid</h3><ul><li><a href='/video'>/video</a></li><li><a href='/snapshot'>/snapshot</a></li><li><a href='/status'>/status</a></li></ul></body></html>"
                    val hdr = "HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: ${html.length}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray(Charsets.US_ASCII))
                    out.write(html.toByteArray(Charsets.UTF_8))
                    out.flush()
                    socket.close()
                }
            }
        } catch (_: Throwable) {
            runCatching { socket.close() }
        }
    }
}
