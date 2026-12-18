package com.example.filetransfer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.core.UrtLogger
import com.example.model.FileTransferItem
import com.example.model.TransferDirection
import com.example.model.TransferState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID

class LanFileServer(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverJob: Job? = null
    private var serverSocket: ServerSocket? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _port = MutableStateFlow(8080)
    val port: StateFlow<Int> = _port.asStateFlow()

    private val _hostedFiles = MutableStateFlow<List<FileTransferItem>>(emptyList())
    val hostedFiles: StateFlow<List<FileTransferItem>> = _hostedFiles.asStateFlow()

    fun addHostedUri(uri: Uri): FileTransferItem {
        val (name, size) = queryMeta(uri)
        val item = FileTransferItem(
            id = UUID.randomUUID().toString(),
            fileName = name,
            uriString = uri.toString(),
            sizeBytes = size,
            transferredBytes = 0L,
            direction = TransferDirection.HOSTED,
            state = TransferState.COMPLETED
        )
        _hostedFiles.value = _hostedFiles.value + item
        UrtLogger.info("FileServer", "Hosted file '$name' ($size bytes)")
        return item
    }

    fun startServer(listenPort: Int = 8080) {
        if (_isRunning.value) return
        _port.value = listenPort
        serverJob = scope.launch {
            runCatching {
                val socket = ServerSocket(listenPort)
                serverSocket = socket
                _isRunning.value = true
                UrtLogger.net("FileServer", "LAN HTTP file server listening on port $listenPort (Range resume enabled)")
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClient(client) }
                }
            }.onFailure {
                UrtLogger.error("FileServer", "Server failed on port $listenPort: ${it.message}")
            }
            _isRunning.value = false
        }
    }

    fun stopServer() {
        runCatching { serverSocket?.close() }
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        _isRunning.value = false
        UrtLogger.net("FileServer", "LAN file server stopped")
    }

    private fun handleClient(client: Socket) {
        client.use { sock ->
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val out = BufferedOutputStream(sock.getOutputStream())
            val requestLine = reader.readLine() ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0]
            val path = parts[1]

            val headers = mutableMapOf<String, String>()
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isBlank()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            if (method == "GET" && (path == "/" || path == "/files")) {
                val jsonItems = _hostedFiles.value.joinToString(",") {
                    """{"id":"${it.id}","name":"${it.fileName.replace("\"", "")}","size":${it.sizeBytes}}"""
                }
                val body = """{"service":"URT File Server","files":[$jsonItems]}""".toByteArray()
                val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nAccept-Ranges: bytes\r\nContent-Length: ${body.size}\r\n\r\n"
                out.write(header.toByteArray())
                out.write(body)
                out.flush()
                return
            }

            if (method == "GET" && path.startsWith("/files/")) {
                val fileId = path.removePrefix("/files/")
                val target = _hostedFiles.value.firstOrNull { it.id == fileId }
                if (target == null) {
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    out.flush()
                    return
                }
                val uri = Uri.parse(target.uriString)
                val rangeHeader = headers["range"]
                val total = target.sizeBytes.coerceAtLeast(0L)
                val startByte = parseRangeStart(rangeHeader, total)
                val statusLine = if (startByte > 0) "HTTP/1.1 206 Partial Content" else "HTTP/1.1 200 OK"
                val contentLength = (total - startByte).coerceAtLeast(0L)

                val respHeader = buildString {
                    append("$statusLine\r\n")
                    append("Content-Type: application/octet-stream\r\n")
                    append("Accept-Ranges: bytes\r\n")
                    if (startByte > 0 && total > 0) {
                        append("Content-Range: bytes $startByte-${total - 1}/$total\r\n")
                    }
                    append("Content-Length: $contentLength\r\n\r\n")
                }
                out.write(respHeader.toByteArray())

                context.contentResolver.openInputStream(uri)?.use { rawIn ->
                    val buffered = BufferedInputStream(rawIn)
                    if (startByte > 0) buffered.skip(startByte)
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = buffered.read(buf)
                        if (read <= 0) break
                        out.write(buf, 0, read)
                    }
                }
                out.flush()
                return
            }

            out.write("HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\n\r\n".toByteArray())
            out.flush()
        }
    }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: "shared_file"
        var size = 0L
        runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                    if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    companion object {
        fun parseRangeStart(rangeHeader: String?, totalLength: Long): Long {
            if (rangeHeader.isNullOrBlank() || !rangeHeader.startsWith("bytes=")) return 0L
            val spec = rangeHeader.removePrefix("bytes=").substringBefore("-")
            val parsed = spec.toLongOrNull() ?: return 0L
            return if (totalLength > 0) parsed.coerceIn(0L, totalLength - 1) else parsed.coerceAtLeast(0L)
        }
    }
}
