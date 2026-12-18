package com.example.server

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.example.core.UrtLogger
import com.example.model.AudioSourceMode
import com.example.model.WoMicState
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * WO Mic compatible audio streaming host:
 * - TCP raw PCM on 0.0.0.0:8123 (16-bit PCM mono 16kHz LE, 640 bytes / 20ms frame default)
 * - HTTP status & WAV stream on 0.0.0.0:8124 (GET /status, GET /audio.wav)
 */
class WoMicAudioServer(
    private val onLevelChanged: (levelNorm: Float, dbFs: Float, isClipping: Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var pcmServerSocket: ServerSocket? = null
    private var httpServerSocket: ServerSocket? = null
    private var captureJob: Job? = null
    private var pcmAcceptJob: Job? = null
    private var httpAcceptJob: Job? = null

    private val pcmClients = CopyOnWriteArrayList<OutputStream>()
    private val wavClients = CopyOnWriteArrayList<OutputStream>()

    @Volatile var currentGain: Float = 1.0f
    @Volatile var isMuted: Boolean = false
    @Volatile var pushToTalkRequired: Boolean = false
    @Volatile var pushToTalkHeld: Boolean = false
    @Volatile var monitorSpeakers: Boolean = false
    @Volatile var latestDbFs: Float = -60f
    @Volatile var activeSourceLabel: String = "Idle"
    @Volatile var sampleRateHz: Int = 16000
    @Volatile var isStereo: Boolean = false

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _connectedClients = MutableStateFlow(0)
    val connectedClients: StateFlow<Int> = _connectedClients.asStateFlow()

    @SuppressLint("MissingPermission")
    fun start(state: WoMicState) {
        if (_isRunning.value) stop()
        sampleRateHz = state.sampleRateHz
        isStereo = state.isStereo
        isMuted = state.isMuted
        monitorSpeakers = state.monitorSpeakers
        _isRunning.value = true

        pcmAcceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(state.pcmPort, 8, InetAddress.getByName("0.0.0.0"))
                pcmServerSocket = ss
                UrtLogger.net("WoMic", "PCM TCP server listening on 0.0.0.0:${state.pcmPort}")
                while (isActive && !ss.isClosed) {
                    val sock = ss.accept()
                    val out = sock.getOutputStream()
                    pcmClients.add(out)
                    updateClientCount()
                }
            }
        }

        httpAcceptJob = scope.launch {
            runCatching {
                val ss = ServerSocket(state.statusPort, 8, InetAddress.getByName("0.0.0.0"))
                httpServerSocket = ss
                UrtLogger.net("WoMic", "HTTP status/WAV listening on 0.0.0.0:${state.statusPort}")
                while (isActive && !ss.isClosed) {
                    val sock = ss.accept()
                    launch { handleHttpClient(sock) }
                }
            }
        }

        captureJob = scope.launch { runAudioCapture(state) }
    }

    fun stop() {
        _isRunning.value = false
        captureJob?.cancel()
        pcmAcceptJob?.cancel()
        httpAcceptJob?.cancel()
        captureJob = null
        pcmAcceptJob = null
        httpAcceptJob = null
        pcmClients.forEach { runCatching { it.close() } }
        wavClients.forEach { runCatching { it.close() } }
        pcmClients.clear()
        wavClients.clear()
        runCatching { pcmServerSocket?.close() }
        runCatching { httpServerSocket?.close() }
        pcmServerSocket = null
        httpServerSocket = null
        activeSourceLabel = "Idle"
        latestDbFs = -60f
        _connectedClients.value = 0
        onLevelChanged(0f, -60f, false)
        UrtLogger.info("WoMic", "Audio server stopped and AudioRecord released")
    }

    @SuppressLint("MissingPermission")
    private fun runAudioCapture(state: WoMicState) {
        val channelConfig = if (state.isStereo) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
        val channels = if (state.isStereo) 2 else 1
        val minBuf = AudioRecord.getMinBufferSize(
            state.sampleRateHz,
            channelConfig,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(1280)

        // Exact 20ms framing: 16000Hz * 1ch * 2bytes * 0.02s = 640 bytes (320 shorts)
        val frameShorts = ((state.sampleRateHz * channels) / 50).coerceAtLeast(320)
        val primarySource = if (state.requestedSource == AudioSourceMode.VOICE_COMMUNICATION) {
            MediaRecorder.AudioSource.VOICE_COMMUNICATION
        } else {
            MediaRecorder.AudioSource.MIC
        }

        var recorder = createRecorder(primarySource, state.sampleRateHz, channelConfig, minBuf)
        var usedSource = if (primarySource == MediaRecorder.AudioSource.VOICE_COMMUNICATION) {
            "VOICE_COMMUNICATION"
        } else {
            "MIC"
        }

        if (recorder == null && primarySource != MediaRecorder.AudioSource.MIC) {
            UrtLogger.warn("WoMic", "VOICE_COMMUNICATION unavailable, falling back to MIC")
            recorder = createRecorder(MediaRecorder.AudioSource.MIC, state.sampleRateHz, channelConfig, minBuf)
            usedSource = "MIC (fallback)"
        }

        if (recorder == null) {
            activeSourceLabel = "Error"
            UrtLogger.error("WoMic", "Failed to initialize AudioRecord")
            return
        }

        activeSourceLabel = usedSource
        val sessionId = recorder.audioSessionId
        val ns = if (state.nsEnabled && NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(sessionId) }.getOrNull() else null
        val aec = if (state.aecEnabled && AcousticEchoCanceler.isAvailable()) runCatching { AcousticEchoCanceler.create(sessionId) }.getOrNull() else null
        val agc = if (state.agcEnabled && AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(sessionId) }.getOrNull() else null

        var monitorTrack: AudioTrack? = null
        val shortBuf = ShortArray(frameShorts)
        val byteBuf = ByteBuffer.allocate(frameShorts * 2).order(ByteOrder.LITTLE_ENDIAN)
        val silenceBytes = ByteArray(frameShorts * 2)

        try {
            recorder.startRecording()
            while (_isRunning.value) {
                val read = recorder.read(shortBuf, 0, frameShorts)
                if (read <= 0) continue

                val shouldMute = isMuted || (pushToTalkRequired && !pushToTalkHeld)
                var sumSq = 0.0
                var peak = 0
                byteBuf.clear()

                for (i in 0 until read) {
                    val sample = if (shouldMute) 0f else (shortBuf[i] * currentGain)
                    val clamped = sample.coerceIn(-32768f, 32767f).toInt().toShort()
                    val v = abs(clamped.toInt())
                    if (v > peak) peak = v
                    sumSq += clamped.toDouble() * clamped.toDouble()
                    byteBuf.putShort(clamped)
                }

                val rms = sqrt(sumSq / read.coerceAtLeast(1))
                val db = if (rms > 1.0) (20.0 * log10(rms / 32767.0)).toFloat() else -60f
                val norm = min(1f, (peak / 20000f))
                val clipping = !shouldMute && peak >= 31500
                latestDbFs = max(-60f, db)
                onLevelChanged(if (shouldMute) 0f else norm, latestDbFs, clipping)

                val payload = if (shouldMute) silenceBytes else byteBuf.array()
                val byteLen = read * 2
                broadcast(pcmClients, payload, byteLen)
                broadcast(wavClients, payload, byteLen)

                if (monitorSpeakers && !shouldMute) {
                    if (monitorTrack == null) {
                        monitorTrack = createMonitorTrack(state.sampleRateHz, channels)
                        runCatching { monitorTrack?.play() }
                    }
                    runCatching { monitorTrack?.write(payload, 0, byteLen) }
                } else if (!monitorSpeakers && monitorTrack != null) {
                    runCatching { monitorTrack?.stop(); monitorTrack?.release() }
                    monitorTrack = null
                }
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { ns?.release() }
            runCatching { aec?.release() }
            runCatching { agc?.release() }
            runCatching { monitorTrack?.stop(); monitorTrack?.release() }
            runCatching { recorder.stop() }
            recorder.release()
        }
    }

    @SuppressLint("MissingPermission")
    private fun createRecorder(source: Int, rate: Int, channelCfg: Int, minBuf: Int): AudioRecord? {
        val rec = runCatching {
            AudioRecord(source, rate, channelCfg, AudioFormat.ENCODING_PCM_16BIT, minBuf)
        }.getOrNull() ?: return null
        return if (rec.state == AudioRecord.STATE_INITIALIZED) rec else {
            rec.release()
            null
        }
    }

    private fun createMonitorTrack(rate: Int, channels: Int): AudioTrack? {
        val outCfg = if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuf = AudioTrack.getMinBufferSize(rate, outCfg, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1280)
        return runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(outCfg)
                        .build()
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()
    }

    private fun broadcast(list: CopyOnWriteArrayList<OutputStream>, data: ByteArray, length: Int) {
        if (list.isEmpty()) return
        for (out in list) {
            try {
                out.write(data, 0, length)
                out.flush()
            } catch (_: Throwable) {
                runCatching { out.close() }
                list.remove(out)
                updateClientCount()
            }
        }
    }

    private fun handleHttpClient(socket: Socket) {
        try {
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), Charsets.UTF_8))
            val requestLine = reader.readLine() ?: return
            val path = requestLine.split(" ").getOrNull(1) ?: "/"
            val out = socket.getOutputStream()

            if (path.startsWith("/status")) {
                val jsonBody = buildJsonObject {
                    put("running", _isRunning.value)
                    put("streaming", _isRunning.value)
                    put("source", activeSourceLabel)
                    put("sampleRate", sampleRateHz)
                    put("channels", if (isStereo) 2 else 1)
                    put("muted", isMuted)
                    put("ptt", pushToTalkRequired && pushToTalkHeld)
                    put("levelDbfs", latestDbFs)
                    put("dbfs", latestDbFs)
                    put("clients", _connectedClients.value)
                    put("pcmPort", UrtProtocol.WOMIC_PCM_PORT)
                    put("statusPort", UrtProtocol.WOMIC_STATUS_PORT)
                }.toString()
                val header = "HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: ${jsonBody.toByteArray().size}\r\nConnection: close\r\n\r\n"
                out.write(header.toByteArray(Charsets.UTF_8))
                out.write(jsonBody.toByteArray(Charsets.UTF_8))
                out.flush()
                socket.close()
            } else if (path.startsWith("/audio.wav")) {
                val channels = if (isStereo) 2 else 1
                val wavHeader = buildStreamingWavHeader(sampleRateHz, channels, 16)
                val httpHeader = "HTTP/1.1 200 OK\r\nContent-Type: audio/wav\r\nCache-Control: no-cache\r\nConnection: close\r\n\r\n"
                out.write(httpHeader.toByteArray(Charsets.UTF_8))
                out.write(wavHeader)
                out.flush()
                wavClients.add(out)
                updateClientCount()
            } else {
                val body = "URT WO Mic Host — /status | /audio.wav"
                val header = "HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n"
                out.write(header.toByteArray(Charsets.UTF_8))
                out.write(body.toByteArray(Charsets.UTF_8))
                out.flush()
                socket.close()
            }
        } catch (_: Throwable) {
            runCatching { socket.close() }
        }
    }

    private fun buildStreamingWavHeader(sampleRate: Int, channels: Int, bitsPerSample: Int): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = (channels * bitsPerSample / 8).toShort()
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("RIFF".toByteArray())
        buf.putInt(0x7FFFFFFF)
        buf.put("WAVE".toByteArray())
        buf.put("fmt ".toByteArray())
        buf.putInt(16)
        buf.putShort(1) // PCM
        buf.putShort(channels.toShort())
        buf.putInt(sampleRate)
        buf.putInt(byteRate)
        buf.putShort(blockAlign)
        buf.putShort(bitsPerSample.toShort())
        buf.put("data".toByteArray())
        buf.putInt(0x7FFFFFFF)
        return buf.array()
    }

    private fun updateClientCount() {
        _connectedClients.value = pcmClients.size + wavClients.size
    }
}
