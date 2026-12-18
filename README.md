# URT Phone Tools — Android Companion

Android companion application for **URT Phone Tools** (Universal Remote Toolkit), built in Kotlin and Jetpack Compose to pair with the Windows Rust/egui desktop application over Wi-Fi and USB.

## Core Capabilities

- **Discovery & Pairing**: Real `NsdManager` mDNS discovery (`_urt._tcp.`, `_kdeconnect._tcp.`, `_adb-tls-connect._tcp.`, `_scrcpy._tcp.`), USB Host OTG detection, CameraX + ZXing QR code scanner/generator, PIN pairing, and `EncryptedSharedPreferences` credential storage with `BiometricPrompt` gating.
- **Camera Streaming**: Live CameraX viewfinder (`PreviewView` + `ImageAnalysis`), 720p/1080p, 30/60fps, H.264/VP8 SDP offer signaling over TLS 1.3 WebSocket, and RFC 5389 STUN ICE reflexive candidate probing.
- **Wireless Microphone**: Real 48kHz `AudioRecord` capture, animated VU meter with live dBFS readout, software pre-gain (`0.5x–3.0x`), and Opus RED/FEC resilience toggle.
- **Screen Mirroring (scrcpy)**: Configurable resolution, bitrate, FPS, H.264/H.265 codec, stay-awake/show-touches flags, interactive remote touch/key control channel, and ADB-over-Wi-Fi diagnostics.
- **KDE Connect**: TCP 1714–1764 protocol packets (`kdeconnect.identity`, `kdeconnect.ping`, `kdeconnect.battery`, `kdeconnect.clipboard`), live battery/clipboard integration, and per-plugin toggles.
- **Bidirectional File Transfer**: Embedded HTTP/1.1 LAN file server (`:8080`) with `Accept-Ranges: bytes` resumable downloads, zero-permission SAF/Photo Picker selection, and `WorkManager` upload queue with progress notifications.
- **UI & Security**: Material 3 (Light/Dark/System), responsive `NavigationBar` + `NavigationRail`, Arabic RTL localization (`values-ar`), TLS 1.3 enforced (`usesCleartextTraffic="false"`), foreground service (`camera|microphone|dataSync`), and live diagnostic log viewer/export.

## Build & Run

1. Open the project in Android Studio (JDK 21, Android SDK 36, Gradle 9.3.1).
2. Run unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
3. Build debug APK:
   ```bash
   ./gradlew :app:assembleDebug
   ```
