package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.model.Capability
import com.example.ui.navigation.CameraRoute
import com.example.ui.navigation.DashboardRoute
import com.example.ui.navigation.FileTransferRoute
import com.example.ui.navigation.KdeConnectRoute
import com.example.ui.navigation.MeetingDeckRoute
import com.example.ui.navigation.MicRoute
import com.example.ui.navigation.PairingRoute
import com.example.ui.navigation.ScreenMirrorRoute
import com.example.ui.navigation.SettingsRoute
import com.example.ui.screens.CameraScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.FileTransferScreen
import com.example.ui.screens.KdeConnectScreen
import com.example.ui.screens.MeetingDeckScreen
import com.example.ui.screens.MicScreen
import com.example.ui.screens.PairingScreen
import com.example.ui.screens.ScreenMirrorScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.UrtPhoneToolsTheme

private data class TopNavItem(
    val route: Any,
    val label: String,
    val icon: ImageVector,
    val testTag: String
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UrtApp(
    viewModel: MainViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val destination = backStackEntry?.destination
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var overflowExpanded by remember { mutableStateOf(false) }

    // Request POST_NOTIFICATIONS cleanly on Android 13+
    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.statusMessage) {
        val msg = uiState.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearStatusMessage()
    }

    val topDestinations = listOf(
        TopNavItem(DashboardRoute, stringResource(R.string.nav_dashboard), Icons.Filled.Dashboard, "nav_dashboard"),
        TopNavItem(PairingRoute, stringResource(R.string.nav_pairing), Icons.Filled.QrCodeScanner, "nav_pairing"),
        TopNavItem(CameraRoute, stringResource(R.string.nav_streams), Icons.Filled.Videocam, "nav_streams"),
        TopNavItem(FileTransferRoute, stringResource(R.string.nav_files), Icons.Filled.FolderShared, "nav_files"),
        TopNavItem(SettingsRoute, stringResource(R.string.nav_settings), Icons.Filled.Settings, "nav_settings")
    )

    val isSubDetailRoute = destination?.let { dest ->
        dest.hasRoute<MicRoute>() || dest.hasRoute<ScreenMirrorRoute>() ||
            dest.hasRoute<KdeConnectRoute>() || dest.hasRoute<MeetingDeckRoute>()
    } == true

    val screenTitle = when {
        destination?.hasRoute<PairingRoute>() == true -> stringResource(R.string.nav_pairing)
        destination?.hasRoute<CameraRoute>() == true -> "CamDroid (:4747)"
        destination?.hasRoute<MicRoute>() == true -> "WO Mic (:8123)"
        destination?.hasRoute<ScreenMirrorRoute>() == true -> "Remote Screen (scrcpy)"
        destination?.hasRoute<KdeConnectRoute>() == true -> "KDE Connect"
        destination?.hasRoute<MeetingDeckRoute>() == true -> "Meeting Deck"
        destination?.hasRoute<FileTransferRoute>() == true -> "LAN File Manager"
        destination?.hasRoute<SettingsRoute>() == true -> stringResource(R.string.settings_title)
        else -> stringResource(R.string.app_name)
    }

    fun navigateTop(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    UrtPhoneToolsTheme(themeMode = uiState.themeMode) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = screenTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            if (isSubDetailRoute) {
                                IconButton(
                                    onClick = { navController.popBackStack() },
                                    modifier = Modifier.testTag("top_back_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Navigate back"
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.refreshDevices() },
                                modifier = Modifier.testTag("top_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.refresh_devices)
                                )
                            }
                            IconButton(
                                onClick = { overflowExpanded = true },
                                modifier = Modifier.testTag("top_overflow_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.MoreVert,
                                    contentDescription = "More tools and links"
                                )
                            }
                            DropdownMenu(
                                expanded = overflowExpanded,
                                onDismissRequest = { overflowExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Camera Stream") },
                                    onClick = {
                                        overflowExpanded = false
                                        navController.navigate(CameraRoute)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Wireless Microphone") },
                                    onClick = {
                                        overflowExpanded = false
                                        navController.navigate(MicRoute)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Screen Mirror (scrcpy)") },
                                    onClick = {
                                        overflowExpanded = false
                                        navController.navigate(ScreenMirrorRoute)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("KDE Connect") },
                                    onClick = {
                                        overflowExpanded = false
                                        navController.navigate(KdeConnectRoute)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Meeting Deck (Zoom/Meet/Teams)") },
                                    onClick = {
                                        overflowExpanded = false
                                        navController.navigate(MeetingDeckRoute)
                                    }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Download scrcpy") },
                                    onClick = {
                                        overflowExpanded = false
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/Genymobile/scrcpy/releases/latest"))
                                            )
                                        }
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("URT GitHub Repo") },
                                    onClick = {
                                        overflowExpanded = false
                                        runCatching {
                                            context.startActivity(
                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/ziadelfeky404-code/urt"))
                                            )
                                        }
                                    }
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Persistent Status Strip matching desktop status bar
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Devices: ${uiState.devices.size} | Streams: ${uiState.streams.size} | Refresh: ${uiState.secondsSinceRefresh}s ago",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = stringResource(R.string.app_version),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontFamily = MonoFontFamily,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!useRail) {
                            NavigationBar {
                                topDestinations.forEach { item ->
                                    val selected = when (item.route) {
                                        is DashboardRoute -> destination?.hasRoute<DashboardRoute>() == true
                                        is PairingRoute -> destination?.hasRoute<PairingRoute>() == true
                                        is CameraRoute -> destination?.hasRoute<CameraRoute>() == true ||
                                            destination?.hasRoute<MicRoute>() == true ||
                                            destination?.hasRoute<ScreenMirrorRoute>() == true ||
                                            destination?.hasRoute<KdeConnectRoute>() == true ||
                                            destination?.hasRoute<MeetingDeckRoute>() == true
                                        is FileTransferRoute -> destination?.hasRoute<FileTransferRoute>() == true
                                        is SettingsRoute -> destination?.hasRoute<SettingsRoute>() == true
                                        else -> false
                                    }
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { navigateTop(item.route) },
                                        icon = { Icon(item.icon, contentDescription = item.label) },
                                        label = {
                                            Text(
                                                text = item.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        },
                                        modifier = Modifier.testTag(item.testTag)
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useRail) {
                        NavigationRail {
                            topDestinations.forEach { item ->
                                val selected = when (item.route) {
                                    is DashboardRoute -> destination?.hasRoute<DashboardRoute>() == true
                                    is PairingRoute -> destination?.hasRoute<PairingRoute>() == true
                                    is CameraRoute -> destination?.hasRoute<CameraRoute>() == true ||
                                        destination?.hasRoute<MicRoute>() == true ||
                                        destination?.hasRoute<ScreenMirrorRoute>() == true ||
                                        destination?.hasRoute<KdeConnectRoute>() == true ||
                                            destination?.hasRoute<MeetingDeckRoute>() == true
                                    is FileTransferRoute -> destination?.hasRoute<FileTransferRoute>() == true
                                    is SettingsRoute -> destination?.hasRoute<SettingsRoute>() == true
                                    else -> false
                                }
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { navigateTop(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label) },
                                    modifier = Modifier.testTag(item.testTag)
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NavHost(
                            navController = navController,
                            startDestination = DashboardRoute,
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 840.dp)
                        ) {
                            composable<DashboardRoute> {
                                DashboardScreen(
                                    uiState = uiState,
                                    onRefreshDevices = viewModel::refreshDevices,
                                    onSelectDevice = viewModel::selectDevice,
                                    onConnectHost = viewModel::connectActiveHost,
                                    onDisconnectHost = viewModel::disconnectHost,
                                    onOpenPairing = { navigateTop(PairingRoute) },
                                    onOpenCamera = { navController.navigate(CameraRoute) },
                                    onOpenMic = { navController.navigate(MicRoute) },
                                    onOpenScreenMirror = { navController.navigate(ScreenMirrorRoute) },
                                    onOpenKdeConnect = { navController.navigate(KdeConnectRoute) },
                                    onOpenFileTransfer = { navigateTop(FileTransferRoute) },
                                    onOpenMeetingDeck = { navController.navigate(MeetingDeckRoute) },
                                    onStopStream = viewModel::stopStream
                                )
                            }

                            composable<PairingRoute> {
                                PairingScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onRefreshDevices = viewModel::refreshDevices,
                                    onPairHost = viewModel::pairWindowsHost,
                                    onRemoveHost = viewModel::removePairedHost,
                                    onSelectDevice = viewModel::selectDevice
                                )
                            }

                            composable<CameraRoute> {
                                CameraScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onRunStunProbe = viewModel::runStunProbe,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<MicRoute> {
                                MicScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onMicGainChange = viewModel::setMicGain,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<ScreenMirrorRoute> {
                                ScreenMirrorScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onUpdateScrcpySettings = viewModel::updateScrcpySettings,
                                    onStartScrcpy = { settings ->
                                        viewModel.startCapabilityStream(
                                            capability = Capability.SCREEN,
                                            resolutionOverride = settings.resolution,
                                            fpsOverride = settings.fps,
                                            bitrateKbpsOverride = settings.bitrateMbps * 1000,
                                            codecOverride = settings.codec
                                        )
                                    },
                                    onStopScrcpy = { viewModel.stopAllStreamsOf(Capability.SCREEN) },
                                    onSendControl = viewModel::sendScrcpyControl,
                                    onOpenFileTransfer = { navigateTop(FileTransferRoute) },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<KdeConnectRoute> {
                                KdeConnectScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onUpdatePlugins = viewModel::updateKdePlugins,
                                    onSendPing = viewModel::sendKdePing,
                                    onSyncClipboard = viewModel::syncKdeClipboard,
                                    onOpenFileTransfer = { navigateTop(FileTransferRoute) },
                                    onGetKdeLaunchIntent = viewModel::getKdeConnectLaunchIntent,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<MeetingDeckRoute> {
                                MeetingDeckScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable<FileTransferRoute> {
                                FileTransferScreen(
                                    uiState = uiState,
                                    suite = viewModel.suite,
                                    onToggleFileServer = viewModel::toggleLanFileServer,
                                    onAddFiles = viewModel::addFilesToTransfer
                                )
                            }

                            composable<SettingsRoute> {
                                SettingsScreen(
                                    uiState = uiState,
                                    onSetThemeMode = viewModel::setThemeMode,
                                    onUpdateStreamDefaults = viewModel::updateStreamDefaults,
                                    onSetAutoStartOnBoot = viewModel::setAutoStartOnBoot,
                                    onClearCredentials = viewModel::clearAllSecurityCredentials,
                                    onClearLogs = viewModel::clearLogs,
                                    onExportLogsText = viewModel::exportLogsText
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
