# URT — خطة تنفيذ الكاتالوج (Windows Tauri/Rust + Android Kotlin/Compose)

الكاتالوج المرفق من المستخدم هو **المرجع (Reference Spec)**. لازم كل زرار يتنفّذ بسلوكه المذكور، أو يُعلن صراحة إن مستحيل بدون driver/SDK.

## قاعدة حاكمة: ثلاث فئات

| الفئة | المعنى | أمثلة |
|---|---|---|
| **A — قابل للتنفيذ مباشرة** | بـ `8765` NDJSON + `scrcpy` + ADB + HTTP endpoints الموجودة أصلاً | Pairing، ping/info، بطارية، clipboard، share text، ring، notifications، remote input، system keys، screenshot، run commands، quality profiles، dual-pane files، pre-call check، shortcuts |
| **B — محتاج driver على Windows** | مش ممكن بـ Tauri/Rust لوحدهم؛ محتاج Virtual Audio Cable / virtual camera driver | Virtual Mic Output، Virtual Camera، Monitor speakers كـ device |
| **C — محتاج SDK/منصة خارجية** | API مش مفتوحة أو محتاجة موافقة مطور | تحكم مباشر في Zoom/Meet/Teams (غير الاختصارات)، Bluetooth transport، Qt-style media SMTC على ويندوز |

## الفئة A — خريطة الزرار للعقد (قابلة للتنفيذ فورًا)

القناة: TCP `IP:8765`، سطر JSON لكل أمر، والرد بنفس `id`.

| الزرار / الميزة | `type` | payload | ملاحظة |
|---|---|---|---|
| Refresh / Scan | `ping`, `get_info` | `{}` | + mDNS محلي + ADB devices |
| Device Card | `get_info` | `{}` | model, android version, battery, charging, wifi ip |
| Pair | `pair` | `{"code":"123456"}` | TTL 120s + rate limit |
| Unpair | `unpair` | `{}` | حذف التوكن |
| Send File | `share_file` | `{"path":"...","name":"..."}` | مجزأ + SHA-256 + resume |
| Clipboard get/set | `get_clipboard` / `set_clipboard` | `{"text":"..."}` | debounce 300ms + echo guard |
| Share URL/Text | `share_text` | `{"text":"..."}` | |
| Ring / Stop | `ring` | `{"action":"start"\|"stop"}` | |
| Notifications | `get_notifications` | `{}` | + dismiss/reply |
| Media | `media_control` | `{"action":"play\|pause\|next\|prev\|seek\|volume\|mute","value":..}` | |
| Remote Input | `input_text` / `key_event` / `pointer` | `{"text":..}` / `{"key":..}` / `{"dx":..,"dy":..,"button":..}` | accessibility |
| System keys | `key_event` | `{"key":"BACK\|HOME\|RECENTS\|POWER_DIALOG\|LOCK_SCREEN"}` | |
| Screenshot | `take_screenshot` | `{}` | JPEG base64، يفشل مع FLAG_SECURE |
| Flashlight | `flashlight` | `{"on":bool}` | مثال في برومبت AI Studio |
| Run Commands | `run_command` | `{"cmd":"LOCK\|OPEN_FOLDER\|..."}` | whitelist فقط |
| Quality profiles | scrcpy args | `--video-bit-rate --max-fps --max-size` | إعادة تشغيل الجلسة بسلاسة |
| Display Fit/1:1/Full | scrcpy/native window | `--fullscreen`, window bounds | |
| Privacy dim | scrcpy | `--turn-screen-off` | |
| Disconnect | `stop_stream` | | kill + wait للعمليات اليتيمة |

## الفئة B — اللي لازم نقول فيه الحقيقة للمستخدم

- **Virtual Mic Output**: محتاج virtual audio driver (مثلاً VB-CABLE / WO Mic driver / Scream). Tauri/Rust يقدر ينتج PCM بس مش يسجّل نفسه كـ microphone device.
- **Virtual Camera**: محتاج directshow virtual camera driver (مثلاً OBS Virtual Camera أو driver مخصص). Rust يقدر يجلب MJPEG ويحطه في `<img>` جوه التطبيق، لكن مش يظهر كـ webcam في Zoom بدون driver.
- الحل العملي: نخلي التطبيق **يكتشف** لو الـ driver موجود ويفعّله، ولو مش موجود يعرض إرشاد خطوة واحدة بدل ما يدّعي إنه شغال.

## الفئة C — اللي مش ينفّذ كـ API

- Zoom/Meet/Teams: بنستخدم **اختصارات لوحة المفاتيح + إدارة النوافذ** بس (Mute، Video، Share، Raise hand، Chat، Leave). مفيش SDK عام يسمح بالتحكم المباشر.
- Bluetooth: محتاج stack أصلي على الأندرويد + pairing؛ نؤجّله.

## حالة التنفيذ الفعلي (تحديث اليوم)

### تم تنفيذه في الكود
- `urt_client.rs`: عميل TCP 8765 يرسل `{"id","type","payload"}` ويستقبل `{"id","ok","error","data"}` + `probe` + `scan`.
- `lib.rs`: أوامر `urt_set_target`, `urt_call`, `urt_probe`, `urt_scan`, `urt_get_info`, `adb_keyevent`, `adb_screencap`, `adb_shell_list`, `desktop_shortcut`, `desktop_foreground_title`.
- `desktop_input.rs`: اختصارات Win32 حقيقية للنافذة النشطة (اجتماعات Zoom/Meet/Teams) بدون SDK/driver.
- `index.html` + `main.js` + `styles.css`: 9 تبويبات (Dashboard, Devices, Screen, KDE, Camera, Mic, Meetings, Files, Settings) وكل أزرار الكاتالوج موصولة.
- `AI_STUDIO_PROMPTS_V2.md`: برومبت يولّد سيرفرات أندرويد حقيقية على 8765/4747/8123/8124 + ق handoff.

### اللي لسه محتاج عمل (المرحلة القادمة)
- rebuild + package + verify + push.
- اختبار واجهة مع AI Studio output.

## مراحل التنفيذ

### المرحلة 1 — قناة التحكم الموحّدة (أعلى قيمة)
- `windows-tauri/src-tauri/src/urt_client.rs`: TCP client بـ `call(type, payload)` + إدارة `id` + reconect + token.
- تسجيل أوامر Tauri لكل حاجة في جدول الفئة A.
- ربط `{ "ip": ..., "port": 8765 }` من واجهة Settings.

### المرحلة 2 — إعادة تنظيم UI (حل مشكلة "عك")
- Sidebar فيه 6 صفحات واضحة: Devices / Screen / KDE / Camera / Mic / Meetings + Settings.
- كل صفحة = بطاقات كبيرة بـ زرار واحد واضح + تفاصيل مطوية (details).
- منع تكرار الحقول: IP//port/device في مكان واحد أعلى الصفحة.

### المرحلة 3 — KDE Connect أصلي على ويندوز
- استبدال الاعتماد على `kdeconnect-cli` بـ client TCP 1716 مكتوب في Rust (identity/ping/battery/clipboard/share/ring).
- كده بيختفي الـ "Optional" ويبقى REAL.

### المرحلة 4 — طبقة الاجتماعات + الفئة B
- Pre-call check + أزرار الاختصارات.
- كشف الـ virtual devices المثبتة وإرشاد التفعيل.

## قواعد失败 موحّدة (من الكاتالوج)
- كل رد: `{"id","ok","error":{"code","message"},"data"}`.
- أوامر حساسة بعد pairing فقط + `device_token`.
- إيقاف الخدمة: إغلاق sockets + تحرير Camera/AudioRecord + WakeLock + قتل scrcpy/ADB orphan.
