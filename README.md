# URT Phone Tools — Android Companion

Android companion application for **URT (Universal Remote Toolkit)** built in Kotlin and Jetpack Compose to pair with the Windows Tauri 2 + Rust desktop app over Wi-Fi and USB.

## Live Local Servers & Ports

| Service | Protocol | Bind / Port | Endpoints / Format |
| --- | --- | --- | --- |
| **Control Channel** (`UrtControlService`) | TCP NDJSON | `0.0.0.0:8765` | Line-delimited UTF-8 JSON commands (see `protocol.json`) |
| **Camera Stream** (`CamDroidServer`) | HTTP | `0.0.0.0:4747` | `GET /video` (MJPEG), `GET /snapshot`, `GET /status` |
| **Microphone Stream** (`WoMicAudioServer`) | TCP | `0.0.0.0:8123` | 16-bit PCM mono LE, 16 kHz (640B/20ms) or 48 kHz |
| **Microphone Status & WAV** | HTTP | `0.0.0.0:8124` | `GET /status`, `GET /audio.wav` |
| **LAN File Server** (`LanFileServer`) | HTTP Range | `0.0.0.0:8080` | `GET /files`, `GET /files/{id}` (`Accept-Ranges: bytes`) |

## Core Android Services

- **`UrtControlService`**: Foreground service with `PARTIAL_WAKE_LOCK` and clean teardown of sockets, Camera, AudioRecord, and WakeLock on stop.
- **`UrtNotificationListenerService`**: Live notification feed, `cancelNotification`, `RemoteInput` inline replies, and per-package blocklist.
- **`UrtAccessibilityService`**: `dispatchGesture` pointer/click, `performGlobalAction` system keys, `ACTION_SET_TEXT` text entry, and API 30+ `takeScreenshot` (`ERR_SECURE` on `FLAG_SECURE`).

## Security

- Sensitive commands on port `8765` require a paired `device_token` stored in `EncryptedSharedPreferences`.
- `ping`, `get_info`, and `pair` are permitted without a token; pairing uses a 6-digit code with a 120s TTL and 5-attempt rate limit (60s lockout).
- `run_command` enforces a strict whitelist (`lock`, `open_folder`, `sleep`, `screenshot`, `ring_device`).
- `file_op` is strictly sandboxed inside `Downloads/URT`.

## Build & Test

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:assembleDebug
```
