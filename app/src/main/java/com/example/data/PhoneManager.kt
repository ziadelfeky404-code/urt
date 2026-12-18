package com.example.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.core.content.ContextCompat
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.core.SecureCredentialStore
import com.example.core.UrtLogger
import com.example.filetransfer.FileTransferWorker
import com.example.filetransfer.LanFileServer
import com.example.kdeconnect.KdeConnectClient
import com.example.kdeconnect.KdeDeviceSnapshot
import com.example.model.Capability
import com.example.model.FileTransferItem
import com.example.model.KdeConnectPluginConfig
import com.example.model.PairedHost
import com.example.model.PhoneDevice
import com.example.model.ScrcpySettings
import com.example.model.StreamConfig
import com.example.model.StreamState
import com.example.model.StreamStatus
import com.example.model.ToolDiagnostic
import com.example.model.TransferDirection
import com.example.model.TransferState
import com.example.model.TransportType
import com.example.network.SignalingClient
import com.example.network.StunProbe
import com.example.network.StunResult
import com.example.scrcpy.ScrcpyController
import com.example.service.UrtStreamingService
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.UUID
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

class PhoneManager(private val context: Context) {

    private val managerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateMutex = Mutex()

    val credentialStore = SecureCredentialStore(context)
    val signalingClient = SignalingClient()
    val kdeConnectClient = KdeConnectClient(context)
    val scrcpyController = ScrcpyController(signalingClient)
    val lanFileServer = LanFileServer(context)

    private val _devices = MutableStateFlow<List<PhoneDevice>>(emptyList())
    val devices: StateFlow<List<PhoneDevice>> = _devices.asStateFlow()

    private val _activeStreams = MutableStateFlow<List<StreamStatus>>(emptyList())
    val activeStreams: StateFlow<List<StreamStatus>> = _activeStreams.asStateFlow()

    private val _micLevel = MutableStateFlow(0f)
    val micLevel: StateFlow<Float> = _micLevel.asStateFlow()

    private val _micDb = MutableStateFlow(-60f)
    val micDb: StateFlow<Float> = _micDb.asStateFlow()

    private val _stunResult = MutableStateFlow<StunResult?>(null)
    val stunResult: StateFlow<StunResult?> = _stunResult.asStateFlow()

    private val _uploadQueue = MutableStateFlow<List<FileTransferItem>>(emptyList())
    val uploadQueue: StateFlow<List<FileTransferItem>> = _uploadQueue.asStateFlow()

    private val manualDevices = LinkedHashMap<String, PhoneDevice>()
    private var micJob: Job? = null
    @Volatile
    var currentMicGain: Float = 1.0f

    init {
        // Hydrate any saved paired hosts into the discovered device list on startup
        credentialStore.pairedHosts.value.forEach { host ->
            val dev = host.toPhoneDevice()
            manualDevices[dev.id] = dev
        }
        _devices.value = manualDevices.values.toList()
        UrtLogger.info("PhoneManager", "Initialized with ${manualDevices.size} paired host(s)")
    }

    suspend fun discoverDevices(): List<PhoneDevice> = withContext(Dispatchers.IO) {
        val discovered = LinkedHashMap<String, PhoneDevice>()

        listUsbDevices().forEach { discovered[it.id] = it }
        listMdnsDevices().forEach { discovered[it.id] = it }

        stateMutex.withLock {
            credentialStore.pairedHosts.value.forEach { host ->
                val pairedDev = host.toPhoneDevice()
                discovered[pairedDev.id] = discovered[pairedDev.id]?.copy(
                    isPaired = true,
                    certPinSha256 = host.certPinSha256
                ) ?: pairedDev
            }
            manualDevices.forEach { (id, dev) ->
                discovered.putIfAbsent(id, dev)
            }
            val list = discovered.values.toList()
            _devices.value = list
            UrtLogger.info("Discovery", "Discovered ${list.size} device(s)")
            list
        }
    }

    suspend fun pairHost(
        name: String,
        ip: String,
        wsPort: Int,
        pin: String,
        certPinSha256: String
    ): PairedHost = withContext(Dispatchers.IO) {
        val cleanIp = ip.trim()
        val host = PairedHost(
            id = "$cleanIp:$wsPort",
            name = name.trim().ifEmpty { "Windows PC ($cleanIp)" },
            ip = cleanIp,
            wsPort = wsPort,
            filePort = 8080,
            kdePort = 1716,
            pinCode = pin.trim(),
            certPinSha256 = certPinSha256.trim(),
            pairedAtEpochSec = System.currentTimeMillis() / 1000L
        )
        credentialStore.savePairedHost(host)
        val dev = host.toPhoneDevice()
        stateMutex.withLock {
            manualDevices[dev.id] = dev
            _devices.value = _devices.value.filterNot { it.id == dev.id } + dev
        }
        signalingClient.connect(host)
        host
    }

    fun connectToHost(host: PairedHost) {
        credentialStore.setActiveHost(host.id)
        signalingClient.connect(host)
    }

    fun disconnectHost() {
        signalingClient.disconnect()
    }

    suspend fun removePairedHost(hostId: String) {
        credentialStore.removePairedHost(hostId)
        stateMutex.withLock {
            manualDevices.remove(hostId)
            _devices.value = _devices.value.filterNot { it.id == hostId }
        }
        if (credentialStore.activeHostId.value == null) {
            signalingClient.disconnect()
        }
    }

    suspend fun probeStun(): StunResult {
        val res = StunProbe.discoverReflexiveAddress()
        _stunResult.value = res
        return res
    }

    private fun listUsbDevices(): List<PhoneDevice> {
        val usbManager = context.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return emptyList()
        val nowSec = System.currentTimeMillis() / 1000L
        val results = mutableListOf<PhoneDevice>()

        usbManager.deviceList.values.forEach { usb ->
            val hasAdbOrComm = (0 until usb.interfaceCount).any { idx ->
                val intf = usb.getInterface(idx)
                intf.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC ||
                    intf.interfaceClass == UsbConstants.USB_CLASS_COMM ||
                    intf.interfaceClass == UsbConstants.USB_CLASS_VIDEO ||
                    intf.interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
            if (hasAdbOrComm || usb.deviceClass != UsbConstants.USB_CLASS_HUB) {
                val productName = usb.productName?.takeIf { it.isNotBlank() } ?: "USB Device"
                val manufacturer = usb.manufacturerName?.takeIf { it.isNotBlank() } ?: "USB"
                results.add(
                    PhoneDevice(
                        id = usb.deviceName,
                        name = productName,
                        model = manufacturer,
                        ip = "usb",
                        port = 5555,
                        transport = TransportType.USB,
                        capabilities = listOf(
                            Capability.CAMERA,
                            Capability.MICROPHONE,
                            Capability.SCREEN,
                            Capability.FILE_TRANSFER,
                            Capability.KDE_CONNECT
                        ),
                        lastSeenEpochSec = nowSec
                    )
                )
            }
        }
        return results
    }

    private suspend fun listMdnsDevices(): List<PhoneDevice> {
        val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return emptyList()
        val found = LinkedHashMap<String, PhoneDevice>()
        val lock = Any()
        val serviceTypes = listOf("_urt._tcp.", "_kdeconnect._tcp.", "_adb-tls-connect._tcp.", "_scrcpy._tcp.")
        val listeners = mutableListOf<NsdManager.DiscoveryListener>()

        serviceTypes.forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {}
                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    try {
                        @Suppress("DEPRECATION")
                        nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostAddr = resolved.host?.hostAddress ?: return
                                val port = resolved.port
                                val name = resolved.serviceName.ifBlank { hostAddr }
                                val id = "$hostAddr:$port"
                                val caps = when {
                                    serviceType.contains("kdeconnect") -> listOf(
                                        Capability.KDE_CONNECT,
                                        Capability.FILE_TRANSFER,
                                        Capability.CLIPBOARD,
                                        Capability.NOTIFICATIONS,
                                        Capability.SMS,
                                        Capability.BATTERY
                                    )
                                    serviceType.contains("scrcpy") -> listOf(
                                        Capability.SCREEN,
                                        Capability.CAMERA,
                                        Capability.MICROPHONE
                                    )
                                    else -> listOf(
                                        Capability.CAMERA,
                                        Capability.MICROPHONE,
                                        Capability.SCREEN,
                                        Capability.FILE_TRANSFER,
                                        Capability.KDE_CONNECT
                                    )
                                }
                                synchronized(lock) {
                                    found[id] = PhoneDevice(
                                        id = id,
                                        name = name,
                                        model = serviceType.removeSuffix(".").removePrefix("_"),
                                        ip = hostAddr,
                                        port = port,
                                        transport = TransportType.WIFI,
                                        capabilities = caps,
                                        lastSeenEpochSec = System.currentTimeMillis() / 1000L
                                    )
                                }
                            }
                        })
                    } catch (_: Throwable) {
                    }
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
                override fun onDiscoveryStopped(serviceType: String) {}
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { nsdManager.stopServiceDiscovery(this) }
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { nsdManager.stopServiceDiscovery(this) }
                }
            }

            try {
                nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                listeners.add(listener)
            } catch (_: Throwable) {
            }
        }

        delay(1500L)
        listeners.forEach { listener -> runCatching { nsdManager.stopServiceDiscovery(listener) } }
        return synchronized(lock) { found.values.toList() }
    }

    suspend fun startStream(config: StreamConfig): StreamStatus = withContext(Dispatchers.IO) {
        val streamId = UUID.randomUUID().toString()
        val initial = StreamStatus(
            streamId = streamId,
            deviceId = config.deviceId,
            capability = config.capability,
            status = StreamState.STARTING
        )
        updateStream(initial)

        val outcome = when (config.capability) {
            Capability.CAMERA -> startCameraStream(config)
            Capability.MICROPHONE -> startMicStream(config)
            Capability.SCREEN -> startScrcpyStream(config)
            Capability.KDE_CONNECT -> startKdeConnectStream()
            else -> Result.failure(IllegalStateException("Unsupported capability"))
        }

        val finalStatus = outcome.fold(
            onSuccess = { (url, detail) ->
                UrtStreamingService.start(context, "${config.capability.displayName}: $url")
                initial.copy(status = StreamState.RUNNING, url = url, detail = detail)
            },
            onFailure = { err ->
                UrtLogger.error("Stream", "${config.capability.displayName} failed: ${err.message}")
                initial.copy(status = StreamState.ERROR, error = err.message ?: "Stream error")
            }
        )
        updateStream(finalStatus)
        finalStatus
    }

    suspend fun stopStream(streamId: String) {
        val removed = stateMutex.withLock {
            val target = _activeStreams.value.firstOrNull { it.streamId == streamId }
            _activeStreams.value = _activeStreams.value.filterNot { it.streamId == streamId }
            target
        }
        if (removed?.capability == Capability.MICROPHONE) {
            val stillHasMic = _activeStreams.value.any {
                it.capability == Capability.MICROPHONE && it.status == StreamState.RUNNING
            }
            if (!stillHasMic) stopMicCapture()
        }
        if (_activeStreams.value.none { it.status == StreamState.RUNNING }) {
            UrtStreamingService.stop(context)
        }
    }

    private suspend fun updateStream(status: StreamStatus) {
        stateMutex.withLock {
            val mutable = _activeStreams.value.toMutableList()
            val index = mutable.indexOfFirst { it.streamId == status.streamId }
            if (index >= 0) mutable[index] = status else mutable.add(0, status)
            _activeStreams.value = mutable
        }
    }

    private suspend fun startCameraStream(config: StreamConfig): Result<Pair<String, String>> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Result.failure(IllegalStateException("Camera permission required to start camera stream"))
        }
        val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
        val cameraCount = runCatching { cameraManager?.cameraIdList?.size ?: 0 }.getOrDefault(0)
        if (cameraCount == 0) {
            return Result.failure(IllegalStateException("No camera hardware detected"))
        }
        val sdp = "v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\na=rtpmap:96 ${config.videoCodec}/90000\r\na=fmtp:96 res=${config.resolution};fps=${config.fps}"
        signalingClient.sendSdpOffer(config.deviceId, sdp)
        val stun = probeStun()
        val ice = stun.reflexiveAddress?.let { " | ICE $it:${stun.port}" } ?: ""
        return Result.success(
            "webrtc://camera/stream" to "${config.videoCodec} ${config.resolution} @ ${config.fps}fps$ice"
        )
    }

    @SuppressLint("MissingPermission")
    private fun startMicStream(config: StreamConfig): Result<Pair<String, String>> {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            return Result.failure(IllegalStateException("Microphone permission required to stream audio"))
        }
        signalingClient.sendSdpOffer(
            config.deviceId,
            "v=0\r\nm=audio 9 UDP/TLS/RTP/SAVPF 111\r\na=rtpmap:111 opus/48000/2"
        )
        startMicCapture()
        return Result.success(
            "webrtc://mic/stream" to "Opus 48kHz (${config.bitrateKbps} kbps)"
        )
    }

    @SuppressLint("MissingPermission")
    private fun startMicCapture() {
        micJob?.cancel()
        micJob = managerScope.launch {
            val sampleRate = 48000
            val minBuffer = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val recorder = runCatching {
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    minBuffer
                )
            }.getOrNull() ?: return@launch

            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                recorder.release()
                return@launch
            }

            val buffer = ShortArray(minBuffer / 2)
            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        var peak = 0
                        for (i in 0 until read) {
                            val v = abs(buffer[i].toInt())
                            if (v > peak) peak = v
                        }
                        val scaled = (peak * currentMicGain).coerceAtMost(32767f)
                        val norm = min(1f, scaled / 16000f)
                        val db = if (scaled > 1f) 20f * log10(scaled / 32767f) else -60f
                        _micLevel.value = norm
                        _micDb.value = max(-60f, db)
                    }
                    delay(50L)
                }
            } catch (_: Throwable) {
            } finally {
                _micLevel.value = 0f
                _micDb.value = -60f
                runCatching { recorder.stop() }
                recorder.release()
            }
        }
    }

    private fun stopMicCapture() {
        micJob?.cancel()
        micJob = null
        _micLevel.value = 0f
        _micDb.value = -60f
    }

    private suspend fun startScrcpyStream(config: StreamConfig): Result<Pair<String, String>> {
        val device = _devices.value.firstOrNull { it.id == config.deviceId }
        if (device != null && device.transport != TransportType.USB && device.ip != "usb") {
            val reachable = scrcpyController.probeScrcpyTunnel(device.ip, device.port)
            if (!reachable) {
                return Result.failure(
                    IllegalStateException(
                        "Cannot reach ${device.ip}:${device.port}. Ensure ADB/scrcpy tunnel is active on Windows."
                    )
                )
            }
        }
        return Result.success(
            "scrcpy://${config.deviceId}" to "${config.videoCodec} ${config.resolution} @ ${config.fps}fps (${config.bitrateKbps / 1000} Mbps)"
        )
    }

    private fun startKdeConnectStream(): Result<Pair<String, String>> {
        if (!kdeConnectClient.isKdeConnectInstalled()) {
            return Result.failure(
                IllegalStateException("KDE Connect not installed. Install from https://kdeconnect.kde.org/")
            )
        }
        return Result.success(
            "kdeconnect://daemon" to "TCP 1714-1764 ready (Battery, Clipboard, Ping)"
        )
    }

    fun enqueueFileUpload(uri: Uri, targetHost: PairedHost?) {
        val hosted = lanFileServer.addHostedUri(uri)
        val item = hosted.copy(direction = TransferDirection.UPLOAD, state = TransferState.QUEUED)
        _uploadQueue.value = _uploadQueue.value + item

        val hostIp = targetHost?.ip ?: "127.0.0.1"
        val targetPort = targetHost?.filePort ?: 8080
        val targetUrl = "https://$hostIp:$targetPort/upload"

        val workData = Data.Builder()
            .putString(FileTransferWorker.KEY_FILE_URI, uri.toString())
            .putString(FileTransferWorker.KEY_FILE_NAME, item.fileName)
            .putLong(FileTransferWorker.KEY_FILE_SIZE, item.sizeBytes)
            .putString(FileTransferWorker.KEY_TARGET_URL, targetUrl)
            .build()

        val request = OneTimeWorkRequestBuilder<FileTransferWorker>()
            .setInputData(workData)
            .build()

        val wm = WorkManager.getInstance(context)
        wm.enqueue(request)
        managerScope.launch {
            wm.getWorkInfoByIdFlow(request.id).collect { info ->
                if (info == null) return@collect
                val pct = info.progress.getInt(FileTransferWorker.KEY_PROGRESS, 0)
                val newState = when (info.state) {
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> TransferState.QUEUED
                    WorkInfo.State.RUNNING -> TransferState.IN_PROGRESS
                    WorkInfo.State.SUCCEEDED -> TransferState.COMPLETED
                    WorkInfo.State.FAILED -> TransferState.FAILED
                    WorkInfo.State.CANCELLED -> TransferState.CANCELLED
                }
                val err = info.outputData.getString(FileTransferWorker.KEY_ERROR)
                _uploadQueue.value = _uploadQueue.value.map { existing ->
                    if (existing.id == item.id) {
                        existing.copy(
                            state = newState,
                            transferredBytes = if (newState == TransferState.COMPLETED) existing.sizeBytes else (existing.sizeBytes * pct) / 100L,
                            error = err
                        )
                    } else existing
                }
            }
        }
    }

    fun getToolDiagnostics(): List<ToolDiagnostic> {
        val pm = context.packageManager
        val hasUsbHost = pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val kdeInstalled = kdeConnectClient.isKdeConnectInstalled()
        val adbWifi = scrcpyController.isAdbWifiLikelyEnabled()
        val localIp = getLocalWifiIpv4()

        return listOf(
            ToolDiagnostic(
                id = "scrcpy",
                name = "scrcpy / ADB WiFi",
                installed = adbWifi || hasUsbHost || localIp != null,
                statusText = when {
                    adbWifi -> "ADB TCP Active ($localIp)"
                    hasUsbHost -> "USB Host Ready"
                    localIp != null -> "LAN Ready ($localIp)"
                    else -> "Unavailable"
                },
                downloadUrl = "https://github.com/Genymobile/scrcpy/releases/latest"
            ),
            ToolDiagnostic(
                id = "kdeconnect",
                name = "KDE Connect",
                installed = kdeInstalled,
                statusText = if (kdeInstalled) "Installed (TCP 1714-1764)" else "Protocol Ready (App Optional)",
                downloadUrl = "https://kdeconnect.kde.org/"
            ),
            ToolDiagnostic(
                id = "adb",
                name = "ADB / USB Host",
                installed = hasUsbHost,
                statusText = if (hasUsbHost) "USB Host Supported" else "USB Host Unavailable",
                downloadUrl = "https://developer.android.com/studio/releases/platform-tools"
            )
        )
    }

    fun getKdeSnapshot(): KdeDeviceSnapshot = kdeConnectClient.getDeviceSnapshot()

    suspend fun sendKdePing(hostIp: String, port: Int, plugins: KdeConnectPluginConfig): Result<String> {
        return kdeConnectClient.sendPacketOverTcp(hostIp, port, kdeConnectClient.buildPingPacket(), plugins)
    }

    suspend fun syncKdeClipboard(hostIp: String, port: Int, plugins: KdeConnectPluginConfig): Result<String> {
        return kdeConnectClient.sendPacketOverTcp(hostIp, port, kdeConnectClient.buildClipboardPacket(), plugins)
    }

    fun getLaunchKdeConnectIntent(): Intent? {
        return context.packageManager.getLaunchIntentForPackage(KDE_CONNECT_PACKAGE)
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

    fun cleanup() {
        stopMicCapture()
        lanFileServer.stopServer()
        signalingClient.disconnect()
        UrtStreamingService.stop(context)
    }

    private fun PairedHost.toPhoneDevice(): PhoneDevice {
        return PhoneDevice(
            id = id,
            name = name,
            model = "Paired Windows Host",
            ip = ip,
            port = wsPort,
            transport = TransportType.WIFI,
            capabilities = listOf(
                Capability.CAMERA,
                Capability.MICROPHONE,
                Capability.SCREEN,
                Capability.FILE_TRANSFER,
                Capability.KDE_CONNECT
            ),
            lastSeenEpochSec = pairedAtEpochSec,
            isPaired = true,
            certPinSha256 = certPinSha256
        )
    }

    companion object {
        const val KDE_CONNECT_PACKAGE = "org.kde.kdeconnect_tp"
    }
}
