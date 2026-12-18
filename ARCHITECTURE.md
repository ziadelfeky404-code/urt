# Architecture — URT Phone Tools (Android)

The Android companion follows **MVVM + Repository + Clean Package Modularity** using Kotlin Coroutines, `StateFlow`, Jetpack Compose, and Material 3.

## Package Structure (`com.example`)

```
app/src/main/java/com/example/
├── MainActivity.kt              # FragmentActivity host with enableEdgeToEdge()
├── UrtApplication.kt            # Application class & NotificationChannels
├── model/PhoneModels.kt         # Domain models (PhoneDevice, PairedHost, StreamStatus, etc.)
├── core/
│   ├── QrCodeHelper.kt          # ZXing QR encoder & YUV frame decoder
│   ├── SecureCredentialStore.kt # EncryptedSharedPreferences host/PIN/cert storage
│   └── UrtLogger.kt             # Ring-buffer diagnostic logger & exporter
├── data/
│   ├── PhoneManager.kt          # Discovery, AudioRecord, Camera, stream orchestration
│   └── PreferencesRepository.kt # Jetpack DataStore preferences
├── network/
│   ├── SignalingClient.kt       # OkHttp TLS 1.3 + CertificatePinner WebSocket
│   └── StunProbe.kt             # RFC 5389 UDP STUN reflexive ICE probe
├── kdeconnect/
│   └── KdeConnectClient.kt      # KDE Connect v7 packet builder & TCP client
├── scrcpy/
│   └── ScrcpyController.kt      # scrcpy config/input dispatcher & ADB probe
├── filetransfer/
│   ├── LanFileServer.kt         # Embedded HTTP/1.1 range-resume server (:8080)
│   └── FileTransferWorker.kt    # WorkManager upload worker with progress notifications
├── service/
│   └── UrtStreamingService.kt   # ForegroundService & BootCompletedReceiver
└── ui/
    ├── MainViewModel.kt         # Unidirectional UI state & actions
    ├── UrtApp.kt                # Adaptive NavigationBar / NavigationRail shell
    ├── navigation/UrtRoutes.kt  # @Serializable type-safe Compose Navigation routes
    ├── components/              # Shared badges, active stream cards, BiometricPrompt
    ├── theme/                   # Color, Typography (Space Grotesk/Inter/JetBrains Mono), Shapes
    └── screens/                 # Dashboard, Pairing, Camera, Mic, ScreenMirror, KdeConnect, FileTransfer, Settings
```
