package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.LogEntry
import com.example.core.UrtLogger
import com.example.data.PhoneManager
import com.example.data.PreferencesRepository
import com.example.data.UrtSuiteCoordinator
import com.example.kdeconnect.KdeDeviceSnapshot
import com.example.model.AppThemeMode
import com.example.model.Capability
import com.example.model.FileTransferItem
import com.example.model.KdeConnectPluginConfig
import com.example.model.PairedHost
import com.example.model.PhoneDevice
import com.example.model.ScrcpySettings
import com.example.model.StreamConfig
import com.example.model.StreamDefaults
import com.example.model.StreamStatus
import com.example.model.ToolDiagnostic
import com.example.model.WebSocketStatus
import com.example.network.StunResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class MainUiState(
    val devices: List<PhoneDevice> = emptyList(),
    val pairedHosts: List<PairedHost> = emptyList(),
    val activeHost: PairedHost? = null,
    val selectedDeviceId: String? = null,
    val streams: List<StreamStatus> = emptyList(),
    val wsStatus: WebSocketStatus = WebSocketStatus.DISCONNECTED,
    val wsError: String? = null,
    val stunResult: StunResult? = null,
    val toolDiagnostics: List<ToolDiagnostic> = emptyList(),
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val streamDefaults: StreamDefaults = StreamDefaults(),
    val scrcpySettings: ScrcpySettings = ScrcpySettings(),
    val kdePlugins: KdeConnectPluginConfig = KdeConnectPluginConfig(),
    val kdeSnapshot: KdeDeviceSnapshot? = null,
    val autoStartOnBoot: Boolean = false,
    val micGain: Float = 1.0f,
    val opusFecEnabled: Boolean = true,
    val micLevel: Float = 0f,
    val micDb: Float = -60f,
    val fileServerRunning: Boolean = false,
    val fileServerPort: Int = 8080,
    val hostedFiles: List<FileTransferItem> = emptyList(),
    val uploadQueue: List<FileTransferItem> = emptyList(),
    val isRefreshing: Boolean = false,
    val secondsSinceRefresh: Long = 0L,
    val localIp: String? = null,
    val logs: List<LogEntry> = emptyList(),
    val statusMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val phoneManager = PhoneManager(application.applicationContext)
    private val prefsRepo = PreferencesRepository(application.applicationContext)

    val suite = UrtSuiteCoordinator(
        context = application.applicationContext,
        kdeConnectClient = phoneManager.kdeConnectClient,
        isValidToken = { token ->
            !token.isNullOrBlank() && phoneManager.credentialStore.pairedHosts.value.any { it.deviceToken == token }
        },
        onHostPairedFromRemote = { name, ip, token ->
            viewModelScope.launch {
                val host = phoneManager.pairHost(name, ip, 8443, "", "")
                phoneManager.credentialStore.savePairedHost(host.copy(deviceToken = token))
            }
        },
        onUnpairAll = {
            phoneManager.credentialStore.clearAllPinsAndHosts()
            phoneManager.disconnectHost()
        },
        onStatusBanner = { msg ->
            statusMessage.value = msg
        }
    )

    private val selectedDeviceId = MutableStateFlow<String?>(null)
    private val isRefreshing = MutableStateFlow(false)
    private val lastRefreshEpochSec = MutableStateFlow(System.currentTimeMillis() / 1000L)
    private val secondsSinceRefresh = MutableStateFlow(0L)
    private val toolDiagnostics = MutableStateFlow(phoneManager.getToolDiagnostics())
    private val localIp = MutableStateFlow(phoneManager.getLocalWifiIpv4())
    private val kdeSnapshot = MutableStateFlow(phoneManager.getKdeSnapshot())
    private val statusMessage = MutableStateFlow<String?>(null)

    private val networkFlow = combine(
        phoneManager.devices,
        phoneManager.credentialStore.pairedHosts,
        phoneManager.credentialStore.activeHostId,
        phoneManager.activeStreams,
        phoneManager.signalingClient.status,
        phoneManager.signalingClient.lastError,
        phoneManager.stunResult
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        NetworkSnapshot(
            devices = arr[0] as List<PhoneDevice>,
            pairedHosts = arr[1] as List<PairedHost>,
            activeHostId = arr[2] as String?,
            streams = arr[3] as List<StreamStatus>,
            wsStatus = arr[4] as WebSocketStatus,
            wsError = arr[5] as String?,
            stunResult = arr[6] as StunResult?
        )
    }

    private val prefsFlow = combine(
        prefsRepo.themeModeFlow,
        prefsRepo.streamDefaultsFlow,
        prefsRepo.scrcpySettingsFlow,
        prefsRepo.kdePluginConfigFlow,
        prefsRepo.autoStartBootFlow,
        prefsRepo.micGainFlow,
        prefsRepo.opusFecFlow
    ) { arr ->
        val micGain = arr[5] as Float
        phoneManager.currentMicGain = micGain
        PrefsSnapshot(
            themeMode = arr[0] as AppThemeMode,
            streamDefaults = arr[1] as StreamDefaults,
            scrcpySettings = arr[2] as ScrcpySettings,
            kdePlugins = arr[3] as KdeConnectPluginConfig,
            autoStartOnBoot = arr[4] as Boolean,
            micGain = micGain,
            opusFecEnabled = arr[6] as Boolean
        )
    }

    private val mediaAndFilesFlow = combine(
        phoneManager.micLevel,
        phoneManager.micDb,
        phoneManager.lanFileServer.isRunning,
        phoneManager.lanFileServer.port,
        phoneManager.lanFileServer.hostedFiles,
        phoneManager.uploadQueue
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        MediaFilesSnapshot(
            micLevel = arr[0] as Float,
            micDb = arr[1] as Float,
            fileServerRunning = arr[2] as Boolean,
            fileServerPort = arr[3] as Int,
            hostedFiles = arr[4] as List<FileTransferItem>,
            uploadQueue = arr[5] as List<FileTransferItem>
        )
    }

    private val metaFlow = combine(
        selectedDeviceId,
        isRefreshing,
        secondsSinceRefresh,
        toolDiagnostics,
        localIp,
        kdeSnapshot,
        UrtLogger.logs,
        statusMessage
    ) { arr ->
        @Suppress("UNCHECKED_CAST")
        MetaSnapshot(
            selectedDeviceId = arr[0] as String?,
            isRefreshing = arr[1] as Boolean,
            secondsSinceRefresh = arr[2] as Long,
            toolDiagnostics = arr[3] as List<ToolDiagnostic>,
            localIp = arr[4] as String?,
            kdeSnapshot = arr[5] as KdeDeviceSnapshot?,
            logs = arr[6] as List<LogEntry>,
            statusMessage = arr[7] as String?
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        networkFlow,
        prefsFlow,
        mediaAndFilesFlow,
        metaFlow
    ) { net, prefs, mf, meta ->
        val activeHost = net.pairedHosts.firstOrNull { it.id == net.activeHostId }
            ?: net.pairedHosts.firstOrNull()
        val effectiveSelectedId = meta.selectedDeviceId
            ?: activeHost?.id
            ?: net.devices.firstOrNull()?.id

        MainUiState(
            devices = net.devices,
            pairedHosts = net.pairedHosts,
            activeHost = activeHost,
            selectedDeviceId = effectiveSelectedId,
            streams = net.streams,
            wsStatus = net.wsStatus,
            wsError = net.wsError,
            stunResult = net.stunResult,
            toolDiagnostics = meta.toolDiagnostics,
            themeMode = prefs.themeMode,
            streamDefaults = prefs.streamDefaults,
            scrcpySettings = prefs.scrcpySettings,
            kdePlugins = prefs.kdePlugins,
            kdeSnapshot = meta.kdeSnapshot,
            autoStartOnBoot = prefs.autoStartOnBoot,
            micGain = prefs.micGain,
            opusFecEnabled = prefs.opusFecEnabled,
            micLevel = mf.micLevel,
            micDb = mf.micDb,
            fileServerRunning = mf.fileServerRunning,
            fileServerPort = mf.fileServerPort,
            hostedFiles = mf.hostedFiles,
            uploadQueue = mf.uploadQueue,
            isRefreshing = meta.isRefreshing,
            secondsSinceRefresh = meta.secondsSinceRefresh,
            localIp = meta.localIp,
            logs = meta.logs,
            statusMessage = meta.statusMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = MainUiState(
            toolDiagnostics = phoneManager.getToolDiagnostics(),
            localIp = phoneManager.getLocalWifiIpv4(),
            kdeSnapshot = phoneManager.getKdeSnapshot()
        )
    )

    init {
        refreshDevices()
        viewModelScope.launch {
            while (isActive) {
                delay(30_000L)
                refreshDevices()
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(1_000L)
                val now = System.currentTimeMillis() / 1000L
                secondsSinceRefresh.value = (now - lastRefreshEpochSec.value).coerceAtLeast(0L)
            }
        }
    }

    fun refreshDevices() {
        if (isRefreshing.value) return
        viewModelScope.launch {
            isRefreshing.value = true
            phoneManager.discoverDevices()
            lastRefreshEpochSec.value = System.currentTimeMillis() / 1000L
            secondsSinceRefresh.value = 0L
            toolDiagnostics.value = phoneManager.getToolDiagnostics()
            localIp.value = phoneManager.getLocalWifiIpv4()
            kdeSnapshot.value = phoneManager.getKdeSnapshot()
            isRefreshing.value = false
        }
    }

    fun selectDevice(deviceId: String) {
        selectedDeviceId.value = deviceId
        val matchingHost = uiState.value.pairedHosts.firstOrNull { it.id == deviceId }
        if (matchingHost != null) {
            phoneManager.connectToHost(matchingHost)
        }
    }

    fun pairWindowsHost(name: String, ip: String, wsPort: Int, pin: String, certPin: String) {
        viewModelScope.launch {
            val host = phoneManager.pairHost(name, ip, wsPort, pin, certPin)
            selectedDeviceId.value = host.id
            statusMessage.value = "Paired with ${host.name} (${host.ip})"
        }
    }

    fun connectActiveHost() {
        val host = uiState.value.activeHost ?: return
        phoneManager.connectToHost(host)
    }

    fun disconnectHost() {
        phoneManager.disconnectHost()
    }

    fun removePairedHost(hostId: String) {
        viewModelScope.launch {
            phoneManager.removePairedHost(hostId)
            if (selectedDeviceId.value == hostId) {
                selectedDeviceId.value = null
            }
            statusMessage.value = "Unpaired host $hostId"
        }
    }

    fun clearAllSecurityCredentials() {
        phoneManager.credentialStore.clearAllPinsAndHosts()
        phoneManager.disconnectHost()
        statusMessage.value = "Cleared paired credentials and certificate pins"
    }

    fun runStunProbe() {
        viewModelScope.launch {
            val res = phoneManager.probeStun()
            statusMessage.value = if (res.reflexiveAddress != null) {
                "STUN reflexive ICE: ${res.reflexiveAddress}:${res.port}"
            } else {
                "STUN probe unavailable (offline or blocked)"
            }
        }
    }

    fun startCapabilityStream(
        capability: Capability,
        resolutionOverride: String? = null,
        fpsOverride: Int? = null,
        bitrateKbpsOverride: Int? = null,
        codecOverride: String? = null
    ) {
        val deviceId = uiState.value.selectedDeviceId ?: "local-device"
        val defaults = uiState.value.streamDefaults
        viewModelScope.launch {
            val res = phoneManager.startStream(
                StreamConfig(
                    deviceId = deviceId,
                    capability = capability,
                    resolution = resolutionOverride ?: defaults.resolution,
                    fps = fpsOverride ?: defaults.fps,
                    bitrateKbps = bitrateKbpsOverride ?: defaults.bitrateKbps,
                    videoCodec = codecOverride ?: "H.264"
                )
            )
            statusMessage.value = res.error ?: "${capability.displayName} ${res.status.label.lowercase()}"
        }
    }

    fun stopStream(streamId: String) {
        viewModelScope.launch {
            phoneManager.stopStream(streamId)
        }
    }

    fun stopAllStreamsOf(capability: Capability) {
        viewModelScope.launch {
            uiState.value.streams
                .filter { it.capability == capability }
                .forEach { phoneManager.stopStream(it.streamId) }
        }
    }

    fun sendScrcpyControl(action: String) {
        val deviceId = uiState.value.selectedDeviceId ?: "local-device"
        val sent = phoneManager.scrcpyController.sendControlAction(deviceId, action)
        statusMessage.value = if (sent) {
            "Sent control: $action"
        } else {
            "Queued control '$action' (connect WebSocket to deliver)"
        }
    }

    fun updateScrcpySettings(settings: ScrcpySettings) {
        viewModelScope.launch {
            prefsRepo.setScrcpySettings(settings)
            val deviceId = uiState.value.selectedDeviceId ?: "local-device"
            phoneManager.scrcpyController.sendScrcpyConfig(deviceId, settings)
        }
    }

    fun updateKdePlugins(config: KdeConnectPluginConfig) {
        suite.syncPluginsFromPrefs(config)
        viewModelScope.launch {
            prefsRepo.setKdePluginConfig(config)
        }
    }

    fun sendKdePing() {
        val host = uiState.value.activeHost
        val targetIp = host?.ip ?: uiState.value.devices.firstOrNull { it.ip != "usb" }?.ip
        if (targetIp == null) {
            statusMessage.value = "Pair or select a WiFi/TCP device first"
            return
        }
        viewModelScope.launch {
            val res = phoneManager.sendKdePing(targetIp, host?.kdePort ?: 1716, uiState.value.kdePlugins)
            statusMessage.value = res.getOrElse { it.message ?: "Ping failed" }
        }
    }

    fun syncKdeClipboard() {
        val host = uiState.value.activeHost
        val targetIp = host?.ip ?: uiState.value.devices.firstOrNull { it.ip != "usb" }?.ip
        kdeSnapshot.value = phoneManager.getKdeSnapshot()
        if (targetIp == null) {
            statusMessage.value = "Clipboard read locally; pair a WiFi host to push"
            return
        }
        viewModelScope.launch {
            val res = phoneManager.syncKdeClipboard(targetIp, host?.kdePort ?: 1716, uiState.value.kdePlugins)
            statusMessage.value = res.getOrElse { it.message ?: "Clipboard sync failed" }
        }
    }

    fun toggleLanFileServer() {
        if (phoneManager.lanFileServer.isRunning.value) {
            phoneManager.lanFileServer.stopServer()
        } else {
            phoneManager.lanFileServer.startServer(8080)
        }
    }

    fun addFilesToTransfer(uris: List<Uri>) {
        val host = uiState.value.activeHost
        uris.forEach { uri ->
            phoneManager.enqueueFileUpload(uri, host)
        }
        if (uris.isNotEmpty()) {
            statusMessage.value = "Queued ${uris.size} file(s) for transfer & LAN hosting"
        }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun updateStreamDefaults(defaults: StreamDefaults) {
        viewModelScope.launch { prefsRepo.setStreamDefaults(defaults) }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoStartBoot(enabled) }
    }

    fun setMicGain(gain: Float) {
        phoneManager.currentMicGain = gain
        suite.setWoMicGain(gain)
        viewModelScope.launch { prefsRepo.setMicGain(gain) }
    }

    fun setOpusFec(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOpusFec(enabled) }
    }

    fun clearLogs() {
        UrtLogger.clear()
    }

    fun exportLogsText(): String = UrtLogger.exportText()

    fun getKdeConnectLaunchIntent(): Intent? = phoneManager.getLaunchKdeConnectIntent()

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    override fun onCleared() {
        super.onCleared()
        suite.shutdownAll()
        phoneManager.cleanup()
    }

    private data class NetworkSnapshot(
        val devices: List<PhoneDevice>,
        val pairedHosts: List<PairedHost>,
        val activeHostId: String?,
        val streams: List<StreamStatus>,
        val wsStatus: WebSocketStatus,
        val wsError: String?,
        val stunResult: StunResult?
    )

    private data class PrefsSnapshot(
        val themeMode: AppThemeMode,
        val streamDefaults: StreamDefaults,
        val scrcpySettings: ScrcpySettings,
        val kdePlugins: KdeConnectPluginConfig,
        val autoStartOnBoot: Boolean,
        val micGain: Float,
        val opusFecEnabled: Boolean
    )

    private data class MediaFilesSnapshot(
        val micLevel: Float,
        val micDb: Float,
        val fileServerRunning: Boolean,
        val fileServerPort: Int,
        val hostedFiles: List<FileTransferItem>,
        val uploadQueue: List<FileTransferItem>
    )

    private data class MetaSnapshot(
        val selectedDeviceId: String?,
        val isRefreshing: Boolean,
        val secondsSinceRefresh: Long,
        val toolDiagnostics: List<ToolDiagnostic>,
        val localIp: String?,
        val kdeSnapshot: KdeDeviceSnapshot?,
        val logs: List<LogEntry>,
        val statusMessage: String?
    )
}
