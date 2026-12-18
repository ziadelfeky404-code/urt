# URT v2 — Google AI Studio prompts (protocol-accurate companion)

> The Windows app now speaks a **real** control channel. The previous Android app
> was UI + placeholders (no servers on 8765/4747/8123/8124). Paste the prompt below
> into Google AI Studio to regenerate the companion with **working servers** that
> match the Windows app exactly, then paste the handoff block back to implement
> new features on Windows.

---

## Prompt 1 — Build the real Android companion (all features)

```text
You are building the Android companion for URT (Universal Remote Toolkit), an open-source project. The Windows desktop app is Tauri 2 + Rust + HTML/CSS/JS. It bundles ADB and scrcpy. Your job: generate a COMPLETE, BUILDABLE Kotlin + Jetpack Compose app (minSdk 26, targetSdk 35, Gradle KTS) that implements REAL network servers — not placeholders, not "SDP summary" strings — and matches the Windows contract below exactly. Use only standard Android/open-source APIs. Do not copy code from AnyDesk, DroidCam, WO Mic, or KDE Connect.

=== CONTROL CHANNEL (TCP, port 8765, NDJSON) ===
Foreground service UrtControlService binds 0.0.0.0:8765. Each line is ONE UTF-8 JSON object.
REQUEST:  {"id":"uuid","type":"...","payload":{...}}
RESPONSE: {"id":"<same id>","ok":true|false,"error":{"code":"...","message":"..."},"data":{...}}
Always reply with the same id. Unknown type -> ok:false, error.code="ERR_UNKNOWN_TYPE".
Implement these types (payload -> data):
- ping {} -> {ok, deviceName, battery, charging, wifiIp}
- get_info {} -> {model, androidVersion, battery, charging, wifiIp, serial, sdk}
- pair {code:"123456",name?} -> {ok,token} ; 6-digit code, TTL 120s, rate-limit 5 tries. Save token in EncryptedSharedPreferences (TrustedDevices).
- pair_accept {code} / pair_reject {} -> {ok}
- unpair {} -> {ok}  (delete token, close session)
- get_clipboard {} -> {text} ; set_clipboard {text} -> {ok}
- clipboard_pause {paused:bool} -> {ok} ; automatic two-way clipboard sync with 300ms debounce + echo guard (only when foreground/allowed by Android).
- share_text {text} -> {ok} ; ring {action:"start"|"stop"} -> {ok} (ringtone at max volume + vibrate + wake screen; stop from any side)
- get_notifications {} -> {notifications:[{key,packageName,appName,title,text,time,replyable}]} via NotificationListenerService
- dismiss_notification {key} / reply_notification {key,text} -> {ok}
- notification blocklist: get_blocklist/set_blocklist {packages:[]} -> {packages:[]}
- media_control {action:"playpause"|"prev"|"next"|"seek"|"volume"|"mute", value?} -> {ok, state} via MediaSessionManager/MediaController; player selector list.
- pointer {dx,dy,button} / click {button:"left"|"right"|"middle"} / key_event {key} / input_text {text} -> {ok} via AccessibilityService dispatchGesture / performAction.
- take_screenshot {} -> {jpegBase64} (Android 11+ MediaProjection; FLAG_SECURE -> ok:false,error.code="ERR_SECURE")
- run_command {cmd:"lock"|"open_folder"|"sleep"|"screenshot"} -> {ok} — whitelist ONLY, no arbitrary shell.
- flashlight {on:bool} -> {ok} via CameraManager.setTorchMode (back camera only)
- camera_config {resolution,fps,quality,orientation,zoom,exposure,thermal} / camera_control {action,value} / camera_stop / camera_snapshot -> configure Camera2 use cases.
- camera switch {action:"switch"}, torch, mirror, rotate, autofocus, zoom, exposure.
- mic_config {transport,source,sampleRate,jitter,gain}, mic_mute {muted}, mic_ptt {on}, mic_stop, mic_test -> configure AudioRecord.
- meeting_shortcut {action,key,antiEcho} -> {ok} (Android side just acknowledges; Windows sends keys to the meeting window; Android keeps anti-echo/gain state)
- virtual_device_detect {kind:"camera"|"microphone"} -> {found:false, hint:"Windows driver required"} (Android has no Windows device visibility)
- set_plugins {plugins:{clipboard,notifications,battery,share,media,remoteInput,commands}} -> {ok} (enforce each toggle)
- request_permission {permission} -> {ok, granted} (open settings if needed)
- file_op {op:"mkdir"|"rename"|"delete",name?,from?,to?,path} -> {ok} — confine to Downloads/URT sandbox.
- mic_monitor {} -> {ok,monitoring:bool} — toggle local speaker monitoring; warn about echo, recommend headphones.
- open_settings {target:"notification_access"|"accessibility"|"microphone"|"camera"} -> {ok,opened} — open the matching Android settings screen.
- session_config {reconnect:bool,scopes:[...]}, session_disconnect {} -> {ok} (clean sockets, release camera/mic, stop WakeLock)
Sensitive commands require a paired token; ping/get_info always allowed. On service stop close all sockets, release CameraDevice/AudioRecord, stop WakeLock, no orphan threads.

=== CAMERA (HTTP, port 4747) ===
- GET /video -> multipart/x-mixed-replace; boundary=--jpgboundary ; Camera2 YUV->JPEG frames at configured fps/quality.
- GET /snapshot -> single JPEG. GET /status -> JSON {running,resolution,fps,quality,orientation,clients,torch,thermal}.
- Switching lens must NOT close the server or drop other clients; per-client sockets independent. Auto-throttle on thermal/battery; torch disabled on front lens.

=== MICROPHONE (port 8123 TCP + HTTP 8124) ===
- TCP 8123: continuous 16-bit PCM mono, 16000 Hz, little-endian, 640-byte (20ms) frames. Optional 48000 Hz if configured.
- AudioRecord source VOICE_COMMUNICATION with fallback to MIC; record actual source in status.
- HTTP 8124: GET /status -> {running,source,sampleRate,muted,ptt,levelDbfs,clients}; GET /audio.wav -> WAV-wrapped live stream for quick test.
- Live dBFS meter (RMS) with clipping warning; mute keeps connection but sends silence; PTT fail-safe stops on focus loss.

=== FILE TRANSFER ===
Resumable chunked transfer with SHA-256 and offset (Range). Save to Downloads/URT via MediaStore; filename collisions get a numeric suffix. Keep existing LAN file server on 8080 with GET /files manifest and Range support.

=== UI (Jetpack Compose, Material 3, dark, large touch targets) ===
Cards: Status, Pairing (6-digit code + trusted devices), Camera (preview + lens/torch/zoom/exposure), Microphone (VU meter + mute/PTT), Permissions (one-tap settings), Logs. Show phone IP and all 4 ports (8765/4747/8123/8124) clearly. No placeholders: every button must call a real implementation.

=== DELIVERABLE ===
Full file tree with complete file contents (no placeholders): AndroidManifest.xml, build.gradle.kts, all Kotlin sources, README, and protocol.json describing EVERY message type and endpoint with request/response examples. Keep everything open-source and legal.

=== HANDOFF RULE ===
After ANY change, end your reply with the HANDOFF BLOCK from the next prompt so the Windows app can implement the same feature.
```

---

## Prompt 2 — Force a structured handoff block after every Android change

```text
After any change you make to this Android app, ALWAYS end your reply with a HANDOFF BLOCK in exactly this format so the Windows desktop app (Tauri 2 + Rust) can implement the same feature:

=== URT HANDOFF ===
FEATURE_NAME: <short english name>
SUMMARY: <one sentence, english>
NEW_ENDPOINTS:
  - <METHOD> <path or tcp port> -> <request JSON example> => <response JSON example>
CHANGED_ENDPOINTS:
  - <endpoint> : <old> -> <new>
NEW_PERMISSIONS:
  - <permission>
ANDROID_SIDE_NOTES: <port, codec, sample rate, codec quality, edge case behavior>
DESKTOP_TODO:
  - <Rust command name in lib.rs>
  - <UI tab + button id in index.html>
  - <handler in main.js>
PROTOCOL_JSON_DIFF:
  <valid JSON snippet of new/changed message types>
=== END HANDOFF ===

Rules: never omit the block, even for tiny changes. English only inside the block. Write "none" when a section is empty. Keep JSON valid with concrete examples. Use the exact envelope {"id","type","payload"} -> {"id","ok","error","data"}.
```

---

## What the Windows side already implements (for the handoff receiver)

- `urt_set_target`, `urt_call`, `urt_probe`, `urt_scan`, `urt_get_info` — generic NDJSON client on 8765.
- `adb_keyevent`, `adb_screencap`, `adb_shell_list` — real ADB actions (work with stock Android + USB debugging, no companion needed).
- UI tabs: dashboard, devices, screen, kde, camera, mic, meetings, files, settings.
- Camera preview uses `<img src="http://IP:4747/video">`; snapshot uses `/snapshot`; mic status uses `http://IP:8124/status`.
- Feature buttons call message types listed in Prompt 1 via `urt_call`.
