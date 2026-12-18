package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.QrCodeHelper
import com.example.model.QrPairingPayload
import com.example.model.TransportType
import com.example.ui.MainUiState
import com.example.ui.components.StatusBadge
import com.example.ui.components.authenticateWithBiometrics
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.StatusGreen
import java.util.concurrent.Executors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairingScreen(
    uiState: MainUiState,
    suite: com.example.data.UrtSuiteCoordinator,
    onRefreshDevices: () -> Unit,
    onPairHost: (name: String, ip: String, wsPort: Int, pin: String, certPin: String) -> Unit,
    onRemoveHost: (String) -> Unit,
    onSelectDevice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    var selectedTab by remember { mutableIntStateOf(0) }
    val localPairCode by suite.localPairCode.collectAsStateWithLifecycle()
    val pendingRequest by suite.pendingPairRequest.collectAsStateWithLifecycle()
    var nowSec by remember { mutableStateOf(System.currentTimeMillis() / 1000L) }
    androidx.compose.runtime.LaunchedEffect(localPairCode) {
        while (localPairCode != null) {
            nowSec = System.currentTimeMillis() / 1000L
            kotlinx.coroutines.delay(1000L)
        }
    }

    var hostName by remember { mutableStateOf("Windows PC") }
    var hostIp by remember { mutableStateOf("") }
    var hostPort by remember { mutableStateOf("8443") }
    var pairingPin by remember { mutableStateOf("") }
    var certPin by remember { mutableStateOf("") }
    var qrStatusMessage by remember { mutableStateOf<String?>(null) }

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPerm = granted
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text("Discover & PIN") }
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("QR Scan") }
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = { Text("My QR") }
                )
            }
        }

        if (selectedTab == 0) {
            pendingRequest?.let { req ->
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Incoming Pair Request: ${req.peerName}", style = MaterialTheme.typography.titleMedium)
                            Text("IP: ${req.peerIp} • Verify Code: ${req.code}", fontFamily = MonoFontFamily)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = suite::acceptPendingPair, modifier = Modifier.weight(1f).testTag("pair_accept_btn")) {
                                    Text("Accept")
                                }
                                OutlinedButton(onClick = suite::rejectPendingPair, modifier = Modifier.weight(1f).testTag("pair_reject_btn")) {
                                    Text("Reject")
                                }
                            }
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("6-Digit Pairing Code (TTL 120s)", style = MaterialTheme.typography.titleSmall)
                            val active = localPairCode
                            val remaining = if (active != null) (active.second - nowSec).coerceAtLeast(0L) else 0L
                            Text(
                                text = if (active != null && remaining > 0) "${active.first}  (${remaining}s left)" else "Tap Generate to allow PC pairing",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        FilledTonalButton(onClick = suite::generateLocalPairCode, modifier = Modifier.testTag("generate_pair_code_btn")) {
                            Text("Generate")
                        }
                    }
                }
            }

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Pair Windows Host (TLS + PIN)", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = hostName,
                            onValueChange = { hostName = it },
                            label = { Text("Host Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = hostIp,
                                onValueChange = { hostIp = it },
                                label = { Text("Windows IP") },
                                placeholder = { Text("192.168.1.100") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(2f)
                                    .testTag("pairing_ip_input")
                            )
                            OutlinedTextField(
                                value = hostPort,
                                onValueChange = { hostPort = it.filter { ch -> ch.isDigit() } },
                                label = { Text("WS Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = pairingPin,
                                onValueChange = { pairingPin = it.filter { ch -> ch.isDigit() }.take(8) },
                                label = { Text("Pairing PIN") },
                                placeholder = { Text("6-digit PIN") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pairing_pin_input")
                            )
                            OutlinedTextField(
                                value = certPin,
                                onValueChange = { certPin = it },
                                label = { Text("TLS SHA-256 Pin (optional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                        }

                        Button(
                            onClick = {
                                if (hostIp.isNotBlank()) {
                                    authenticateWithBiometrics(
                                        activity = activity,
                                        title = "Confirm Host Pairing",
                                        subtitle = "Authenticate to trust $hostIp",
                                        onAuthenticated = {
                                            onPairHost(
                                                hostName,
                                                hostIp,
                                                hostPort.toIntOrNull() ?: 8443,
                                                pairingPin,
                                                certPin
                                            )
                                        },
                                        onFallbackOrCancel = { msg ->
                                            qrStatusMessage = msg
                                        }
                                    )
                                }
                            },
                            enabled = hostIp.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("confirm_pair_button")
                        ) {
                            Icon(Icons.Filled.Security, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Verify & Pair Windows Host")
                        }

                        qrStatusMessage?.let {
                            Text(
                                text = it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LAN mDNS & USB Discovery", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(
                        onClick = onRefreshDevices,
                        modifier = Modifier.testTag("pairing_scan_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scan")
                    }
                }
            }

            if (uiState.devices.isEmpty()) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("No mDNS or USB peers detected yet", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Searching _urt._tcp., _kdeconnect._tcp., _adb-tls-connect._tcp., and USB OTG.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(uiState.devices, key = { it.id }) { dev ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (dev.transport == TransportType.USB) Icons.Filled.Usb else Icons.Filled.Wifi,
                                contentDescription = dev.transport.label,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(dev.name, fontWeight = FontWeight.SemiBold)
                                    if (dev.isPaired) {
                                        StatusBadge("Paired", StatusGreen)
                                    }
                                }
                                Text(
                                    text = "${dev.transport.label} • ${dev.ip}:${dev.port}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (dev.ip != "usb") {
                                        hostName = dev.name
                                        hostIp = dev.ip
                                        hostPort = dev.port.toString()
                                    }
                                    onSelectDevice(dev.id)
                                }
                            ) {
                                Text("Select")
                            }
                        }
                    }
                }
            }

            if (uiState.pairedHosts.isNotEmpty()) {
                item {
                    Text("Trusted Windows PCs", style = MaterialTheme.typography.titleMedium)
                }
                items(uiState.pairedHosts, key = { it.id }) { host ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = "Trusted host",
                                tint = StatusGreen
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(host.name, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "wss://${host.ip}:${host.wsPort}/ws",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(
                                onClick = { onRemoveHost(host.id) },
                                modifier = Modifier.testTag("unpair_${host.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Remove paired host"
                                )
                            }
                        }
                    }
                }
            }
        } else if (selectedTab == 1) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Scan Windows URT Pairing QR", style = MaterialTheme.typography.titleMedium)
                        if (!hasCameraPerm) {
                            Text(
                                "Camera permission is required to scan the QR code displayed in the Windows URT app.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(
                                onClick = { cameraPermLauncher.launch(Manifest.permission.CAMERA) },
                                modifier = Modifier.testTag("grant_qr_camera_button")
                            ) {
                                Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Enable Camera Scanner")
                            }
                        } else {
                            QrCameraScannerBox(
                                onQrDecoded = { raw ->
                                    val parsed = QrCodeHelper.parsePairingPayload(raw)
                                    if (parsed != null) {
                                        hostName = parsed.name
                                        hostIp = parsed.host
                                        hostPort = parsed.port.toString()
                                        pairingPin = parsed.pin
                                        certPin = parsed.certPin
                                        qrStatusMessage = "QR scanned: ${parsed.name} (${parsed.host})"
                                        onPairHost(parsed.name, parsed.host, parsed.port, parsed.pin, parsed.certPin)
                                        selectedTab = 0
                                    } else {
                                        qrStatusMessage = "Unrecognized QR format: ${raw.take(40)}"
                                    }
                                }
                            )
                            qrStatusMessage?.let {
                                Text(it, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        } else {
            item {
                val localIp = uiState.localIp ?: "192.168.1.50"
                val myUri = QrCodeHelper.buildPairingUri(
                    QrPairingPayload(
                        host = localIp,
                        port = 8443,
                        name = android.os.Build.MODEL,
                        pin = "482910"
                    )
                )
                val qrBitmap = remember(myUri) { QrCodeHelper.generateQrBitmap(myUri, 512) }

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.QrCode2, contentDescription = null)
                            Text("Android Endpoint QR", style = MaterialTheme.typography.titleMedium)
                        }
                        if (qrBitmap != null) {
                            Surface(
                                shape = MaterialTheme.shapes.medium,
                                color = androidx.compose.ui.graphics.Color.White
                            ) {
                                Image(
                                    bitmap = qrBitmap.asImageBitmap(),
                                    contentDescription = "Pairing QR Code",
                                    modifier = Modifier
                                        .size(220.dp)
                                        .padding(12.dp)
                                )
                            }
                        }
                        Text(
                            text = myUri,
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = MonoFontFamily,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QrCameraScannerBox(
    onQrDecoded: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    var alreadyDecoded by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(260.dp)
    ) {
        AndroidView(
            factory = { ctx ->
                val previewView = PreviewView(ctx)
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    val provider = providerFuture.get()
                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                    analysis.setAnalyzer(executor) { imageProxy ->
                        if (!alreadyDecoded) {
                            val plane = imageProxy.planes.firstOrNull()
                            if (plane != null) {
                                val buf = plane.buffer
                                val bytes = ByteArray(buf.remaining())
                                buf.get(bytes)
                                val decoded = QrCodeHelper.decodeYuvFrame(
                                    bytes,
                                    imageProxy.width,
                                    imageProxy.height
                                )
                                if (decoded != null) {
                                    alreadyDecoded = true
                                    ContextCompat.getMainExecutor(ctx).execute {
                                        onQrDecoded(decoded)
                                    }
                                }
                            }
                        }
                        imageProxy.close()
                    }
                    runCatching {
                        provider.unbindAll()
                        provider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis
                        )
                    }
                }, ContextCompat.getMainExecutor(ctx))
                previewView
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
