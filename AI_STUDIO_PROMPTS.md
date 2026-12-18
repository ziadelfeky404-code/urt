# URT — Google AI Studio Prompts

شمّاع (منصور) — النسخة دي جاهزة للنسخ واللصق في Google AI Studio.
اكتب البرومبت بالإنجليزي (AI Studio بيفهمه أحسن)، والشرح تحته بالعربي.

---

## 1) البرومبت الأول: ابنِ تطبيق الأندرويد الرفيق واربطه بنسخة الكمبيوتر

انسخ كل الكود بين السطرين `=== PROMPT 1 START ===` و `=== PROMPT 1 END ===` واضعه في AI Studio.

=== PROMPT 1 START ===
You are building the Android companion app for an open-source project called **URT (Universal Remote Toolkit)**. The Windows desktop app is already built with Tauri 2 + Rust backend + HTML/CSS/JS frontend. It bundles ADB and scrcpy and provides: device discovery/connection, screen mirror/control, file transfer (push/pull), camera stream helper, microphone helper, and KDE Connect-style actions.

Your job: generate a complete, buildable **Android app (Kotlin + Jetpack Compose, minSdk 26, targetSdk 35, Gradle/KTS)** that acts as the phone side and talks to this Windows app. Use only open-source / standard Android APIs. Do not copy proprietary code from AnyDesk, DroidCam, WO Mic, or KDE Connect.

### Required architecture / communication contract

Implement all of these channels so the desktop app can talk to the phone:

1. **Discovery + Control channel (TCP, port 8765, JSON lines)**
   - A foreground service `UrtControlService` listens on `0.0.0.0:8765`.
   - Each message is one line of UTF-8 JSON: `{"type":"...","id":"...","payload":{...}}`.
   - Reply with `{"type":"...","id":"<same id>","payload":{...}}`.
   - Support these request types:
     - `ping` → reply `{"ok":true,"deviceName":"...","battery":<0-100>,"charging":bool}`
     - `get_info` → model, Android version, battery, wifi IP
     - `get_notifications` → list of recent notification titles/text (uses `NotificationListenerService`)
     - `get_clipboard` / `set_clipboard` (text)
     - `share_text` / `share_file` (receive text or file path into app storage)
     - `ring` → play a loud tone / vibrate at max volume
     - `input_text` / `key_event` → inject text or key via `AccessibilityService`
     - `take_screenshot` → return a JPEG as base64
   - Include a pairing screen: show a 6-digit code the user types into the Windows app's WiFi ADB Pair field.

2. **Camera stream (MJPEG over HTTP, port 4747)**
   - `GET /video` returns `multipart/x-mixed-replace; boundary=--jpgboundary` with JPEG frames from `Camera2`.
   - `GET /snapshot` returns a single JPEG.
   - `GET /status` returns JSON with camera state, resolution, fps.
   - Config screen: choose front/back camera, resolution (640p/720p/1080p), fps, JPEG quality.

3. **Microphone stream (raw PCM over TCP, port 8123)**
   - Stream 16-bit PCM mono, 16000 Hz, little-endian, chunks of 640 bytes (20 ms).
   - `GET /status` on a small HTTP helper port 8124 returns JSON with mic state and level (dB).
   - Use `AudioRecord` with `VOICE_COMMUNICATION` source and `AudioSource.MIC` fallback.

4. **Screen / control**
   - Do NOT reimplement scrcpy. The Windows app uses ADB + scrcpy for screen mirror and control.
   - Just expose `get_info` so the desktop app can show device model/battery.

### UI requirements (Jetpack Compose)
- Single screen with clear cards: **Status**, **Pairing**, **Camera**, **Microphone**, **Permissions**, **Logs**.
- One big START / STOP button for the foreground service.
- Show the phone's IP address and all active ports clearly.
- Dark theme, large touch targets, Material 3, readable typography.
- Permissions flow: `INTERNET`, `ACCESS_WIFI_STATE`, `FOREGROUND_SERVICE`, `CAMERA`, `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `BIND_NOTIFICATION_LISTENER_SERVICE`, `BIND_ACCESSIBILITY_SERVICE`, `WRITE_EXTERNAL_STORAGE` (legacy) / MediaStore for Android 13+.
- Provide exact `AndroidManifest.xml`, `build.gradle.kts`, and all Kotlin source files.

### Deliverable
Return a complete file tree with full file contents (no placeholders, no "..." omissions), plus:
- A short README explaining how to build and pair with the Windows app.
- A JSON file `protocol.json` describing every message type and endpoint above.

Keep everything open-source and legal. No proprietary SDKs, no reverse-engineered protocols.
=== PROMPT 1 END ===

الشرح بالعربي: البرومبت ده بيخلي AI Studio يولّد تطبيق أندرويد كامل (Kotlin/Compose) ببروتوكول واضح (TCP 8765 للتحكم، 4747 للكاميرا، 8123 للمايك)، عشان نسخة الكمبيوتر تعرف تتكلم معاه. جزء الشاشة والتحكم سيبنه لـ scrcpy/ADB زي ما هو.

---

## 2) البرومبت التاني: برومبت "التسليم" — لما تزود حاجة في تطبيق الأندرويد

استخدمه بعد ما AI Studio يضيف ميزة جديدة للتطبيق. انسخ البرومبت ده في AI Studio بعد كل تعديل، وهو هيطلع لك "كتلة تسليم" منظمة. بعدين ابعت الكتلة دي ليا (OpenCode) وأنا أضيف الميزة في نسخة الكمبيوتر.

=== PROMPT 2 START ===
After any change you make to this Android app, always end your reply with a HANDOFF BLOCK in exactly this format so the Windows desktop app (Tauri + Rust) can implement the same feature:

```
=== URT HANDOFF ===
FEATURE_NAME: <short english name>
SUMMARY: <one sentence, english>
NEW_ENDPOINTS:
  - <METHOD> <path or tcp port> -> <request JSON example> => <response JSON example>
CHANGED_ENDPOINTS:
  - <endpoint> : <old> -> <new>
NEW_PERMISSIONS:
  - <permission>
ANDROID_SIDE_NOTES: <any important behavior, port, codec, sample rate, etc.>
DESKTOP_TODO:
  - <what the Windows app must add: Rust command name, UI field, button, etc.>
PROTOCOL_JSON_DIFF:
  <valid JSON snippet of the new/changed message types>
=== END HANDOFF ===
```

Rules:
- Never omit the handoff block, even for small changes.
- Use English only inside the block.
- If no endpoints changed, write `none`.
- Keep JSON valid and include concrete examples, not descriptions.
=== PROMPT 2 END ===

الشرح بالعربي: البرومبت ده بي خلي AI Studio بعد كل تعديل يطلّع "كتلة تسليم" موحّدة (اسم الميزة، المنافذ، صيغة JSON، الصلاحيات، والمطلوب من نسخة الكمبيوتر). انت تبعت الكتلة دي ليا، وأنا أترجمها لـ Rust command + زر/حقل في واجهة Tauri.

---

## 3) مثال على كتلة التسليم (عشان تعرف الشكل)

=== EXAMPLE HANDOFF (for reference only) ===
```
=== URT HANDOFF ===
FEATURE_NAME: Flashlight control
SUMMARY: Turn the phone flashlight on/off from the desktop app.
NEW_ENDPOINTS:
  - TCP 8765 {"type":"flashlight","id":"1","payload":{"on":true}} => {"type":"flashlight","id":"1","payload":{"ok":true}}
CHANGED_ENDPOINTS:
  - none
NEW_PERMISSIONS:
  - android.permission.CAMERA
ANDROID_SIDE_NOTES: Uses CameraManager.setTorchMode on API 23+.
DESKTOP_TODO:
  - Add Rust command torch_control(device_id, on: bool) in lib.rs
  - Add a toggle button in the Camera tab of index.html + main.js
PROTOCOL_JSON_DIFF:
  {"flashlight":{"request":{"on":"bool"},"response":{"ok":"bool"}}}
=== END HANDOFF ===
```
=== END EXAMPLE ===

---

## ملاحظات مهمة
- نسخة الكمبيوتر بقت **مستقلة**: ADB و scrcpy مدمجين جوه الـ EXE وبيتطلعوا تلقائيًا في `%LOCALAPPDATA%\URT-PhoneTools\tools` أول تشغيل.
- KDE Connect على ويندوز مفيش له CLI رسمي، فالبرنامج بيعمله كـ "Optional" مش "Missing" — ده مش عطل.
- أي ميزة في تطبيق الأندرويد لازم ليها نظير في نسخة الكمبيوتر — برومبت 2 بيعمل كوبري بينهم.
