package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.UrtSuiteCoordinator
import com.example.model.CameraResolutionPreset
import com.example.model.OrientationLock
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusGreen
import com.example.ui.theme.StatusRed
import java.util.concurrent.Executors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CameraScreen(
    uiState: MainUiState,
    suite: UrtSuiteCoordinator,
    onRunStunProbe: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val camState by suite.camDroidState.collectAsStateWithLifecycle()
    val serverRunning by suite.camDroidServer.isRunning.collectAsStateWithLifecycle()
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var frameCount by remember { mutableIntStateOf(0) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPerm = it
    }

    val ip = uiState.localIp ?: "127.0.0.1"
    val baseUrl = "http://$ip:${camState.port}"

    fun copyUrl(text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.setPrimaryClip(ClipData.newPlainText("URT Stream URL", text))
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Preview & Live Controls
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("CamDroid (MJPEG :${camState.port})", style = MaterialTheme.typography.titleMedium)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusBadge(
                                label = if (serverRunning) "Live (${camState.connectedClients})" else "Standby",
                                color = if (serverRunning) StatusGreen else MaterialTheme.colorScheme.outline
                            )
                            IconButton(
                                onClick = { suite.updateCamDroidConfig { it.copy(useFrontCamera = !it.useFrontCamera) } },
                                modifier = Modifier.testTag("switch_camera_lens_button")
                            ) {
                                Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch front or back camera")
                            }
                        }
                    }

                    if (!hasCameraPerm) {
                        Surface(
                            modifier = Modifier.fillMaxWidth().height(210.dp),
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text("Camera Permission Needed", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(6.dp))
                                Text("Grant camera access to preview and host /video, /snapshot, /status.", style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.height(12.dp))
                                Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }, modifier = Modifier.testTag("grant_camera_perm_button")) {
                                    Text("Grant Camera Access")
                                }
                            }
                        }
                    } else {
                        CamDroidPreviewBox(
                            useFrontCamera = camState.useFrontCamera,
                            torchEnabled = camState.torchEnabled,
                            zoomRatio = camState.zoomRatio,
                            exposureIndex = camState.exposureIndex,
                            onCameraBound = { cameraRef = it },
                            onFrame = { proxy ->
                                frameCount++
                                suite.onCameraFrameAvailable(proxy)
                            }
                        )
                    }

                    // Torch / Focus Lock / Rotate / Mirror row
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = {
                                val nextTorch = !camState.torchEnabled
                                suite.updateCamDroidConfig { it.copy(torchEnabled = nextTorch) }
                                runCatching { cameraRef?.cameraControl?.enableTorch(nextTorch) }
                            },
                            enabled = !camState.useFrontCamera,
                            modifier = Modifier.weight(1f).testTag("cam_torch_btn")
                        ) {
                            Icon(if (camState.torchEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff, contentDescription = "Torch", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(
                            onClick = { suite.updateCamDroidConfig { it.copy(focusLocked = !it.focusLocked) } },
                            modifier = Modifier.weight(1f).testTag("cam_focus_lock_btn")
                        ) {
                            Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Lock focus", modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (camState.focusLocked) "Locked" else "AF")
                        }
                        FilledTonalButton(
                            onClick = { suite.updateCamDroidConfig { it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) } },
                            modifier = Modifier.weight(1f).testTag("cam_rotate_btn")
                        ) {
                            Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90", modifier = Modifier.size(16.dp))
                        }
                        FilledTonalButton(
                            onClick = { suite.updateCamDroidConfig { it.copy(flipHorizontal = !it.flipHorizontal) } },
                            modifier = Modifier.weight(1f).testTag("cam_flip_btn")
                        ) {
                            Icon(Icons.Filled.Flip, contentDescription = "Flip horizontal", modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!serverRunning) {
                            Button(
                                onClick = {
                                    if (!hasCameraPerm) permLauncher.launch(Manifest.permission.CAMERA)
                                    else suite.startCamDroid()
                                },
                                modifier = Modifier.weight(1f).testTag("start_camera_stream_button")
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Start Server (:4747)")
                            }
                        } else {
                            Button(
                                onClick = { suite.stopCamDroid() },
                                colors = ButtonDefaults.buttonColors(containerColor = StatusRed),
                                modifier = Modifier.weight(1f).testTag("stop_camera_stream_button")
                            ) {
                                Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Server")
                            }
                        }
                        FilledTonalButton(onClick = onRunStunProbe, modifier = Modifier.testTag("probe_stun_button")) {
                            Text("STUN")
                        }
                    }
                }
            }
        }

        // Video Quality, Zoom, EV & Orientation
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Video Settings", style = MaterialTheme.typography.titleMedium)

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CameraResolutionPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = camState.resolution == preset,
                                onClick = { suite.updateCamDroidConfig { it.copy(resolution = preset) } },
                                label = { Text(preset.label) }
                            )
                        }
                        listOf(15, 24, 30).forEach { targetFps ->
                            FilterChip(
                                selected = camState.targetFps == targetFps,
                                onClick = { suite.updateCamDroidConfig { it.copy(targetFps = targetFps) } },
                                label = { Text("${targetFps}fps") }
                            )
                        }
                    }

                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OrientationLock.entries.forEach { lock ->
                            FilterChip(
                                selected = camState.orientationLock == lock,
                                onClick = { suite.updateCamDroidConfig { it.copy(orientationLock = lock) } },
                                label = { Text(lock.label) }
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("JPEG Quality", style = MaterialTheme.typography.bodyMedium)
                        Text("${camState.jpegQuality}%", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = camState.jpegQuality.toFloat(),
                        onValueChange = { suite.updateCamDroidConfig { st -> st.copy(jpegQuality = it.toInt().coerceIn(40, 95)) } },
                        valueRange = 40f..95f
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Zoom", style = MaterialTheme.typography.bodyMedium)
                        Text(String.format(java.util.Locale.US, "%.1fx", camState.zoomRatio), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = camState.zoomRatio,
                        onValueChange = {
                            suite.updateCamDroidConfig { st -> st.copy(zoomRatio = it) }
                            runCatching { cameraRef?.cameraControl?.setZoomRatio(it) }
                        },
                        valueRange = 1.0f..4.0f
                    )

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Exposure (EV)", style = MaterialTheme.typography.bodyMedium)
                        Text("${camState.exposureIndex}", fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = camState.exposureIndex.toFloat(),
                        onValueChange = {
                            val idx = it.toInt()
                            suite.updateCamDroidConfig { st -> st.copy(exposureIndex = idx) }
                            runCatching { cameraRef?.cameraControl?.setExposureCompensationIndex(idx) }
                        },
                        valueRange = -4f..4f
                    )
                }
            }
        }

        // Battery, Thermal Guard & Stream URLs
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Filled.BatteryChargingFull, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Battery ${camState.batteryPercent}% • Thermal: ${camState.thermalStatus}", style = MaterialTheme.typography.bodyMedium)
                        }
                        StatusBadge(
                            label = camState.thermalStatus,
                            color = if (camState.thermalStatus in listOf("Hot", "Critical")) StatusAmber else StatusGreen
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Auto-Throttle on High Temp", style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = camState.autoThrottleEnabled,
                            onCheckedChange = { suite.updateCamDroidConfig { st -> st.copy(autoThrottleEnabled = it) } }
                        )
                    }

                    Text("Stream URLs (Frames: $frameCount)", style = MaterialTheme.typography.titleSmall)
                    listOf("$baseUrl/video", "$baseUrl/snapshot", "$baseUrl/status").forEach { url ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(url, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            IconButton(onClick = { copyUrl(url) }) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $url")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CamDroidPreviewBox(
    useFrontCamera: Boolean,
    torchEnabled: Boolean,
    zoomRatio: Float,
    exposureIndex: Int,
    onCameraBound: (Camera) -> Unit,
    onFrame: (androidx.camera.core.ImageProxy) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
            .pointerInput(cameraRef, previewViewRef) {
                detectTapGestures { offset ->
                    val pv = previewViewRef ?: return@detectTapGestures
                    val cam = cameraRef ?: return@detectTapGestures
                    val point = pv.meteringPointFactory.createPoint(offset.x, offset.y)
                    val action = FocusMeteringAction.Builder(point).build()
                    runCatching { cam.cameraControl.startFocusAndMetering(action) }
                }
            }
    ) {
        AndroidView(
            factory = { ctx -> PreviewView(ctx).also { previewViewRef = it } },
            update = { previewView ->
                val providerFuture = ProcessCameraProvider.getInstance(context)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { proxy ->
                        onFrame(proxy)
                        proxy.close()
                    }
                    val selector = if (useFrontCamera) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    runCatching {
                        provider.unbindAll()
                        val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                        cameraRef = cam
                        onCameraBound(cam)
                        runCatching { cam.cameraControl.enableTorch(if (useFrontCamera) false else torchEnabled) }
                        runCatching { cam.cameraControl.setZoomRatio(zoomRatio) }
                        runCatching { cam.cameraControl.setExposureCompensationIndex(exposureIndex) }
                    }
                }, ContextCompat.getMainExecutor(context))
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
