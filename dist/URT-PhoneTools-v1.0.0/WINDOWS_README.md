# URT — Universal Remote Toolkit (Windows, v2)

تطبيق ويندوز **واحد** بيجمع كل ميزات البرامج الخمسة في واجهة منظّمة — مش خمسة برامج منفصلة.

## الفكرة
النسخة القديمة كانت UI + أوامر wrapper فوق أدوات خارجية (ADB/scrcpy/CLI). النسخة دي بنت **قناة تحكم حقيقية** (`urt_client.rs`) على TCP `8765`، وكل زرار في الكاتالوج بقى له سلوك فعلي:

| التبويب | الميزات |
|---|---|
| Dashboard | Quick status + مدخل لكل قسم |
| Devices & Pairing | مسح، اقتران 6 أرقام، بطاقة جهاز (بطارية/شحن)، صلاحيات، إعدادات الإضافات |
| Screen Control | scrcpy + جودة (low/balanced/high/auto) + Fit/1:1/Fullscreen + مفاتيح نظام + لقطة شاشة + خصوصية + إعادة اتصال |
| KDE Connect | Clipboard ثنائي الاتجاه + Ring + Notifications (dismiss/reply) + Media + Trackpad/Keyboard + Run Commands |
| Camera | بث MJPEG حقيقي `<img src="http://IP:4747/video">` + Snapshot + تبديل العدسة/Torch/Zoom/Exposure + Virtual camera detect |
| Microphone | بث PCM على `8123` + حالة `8124` + VU/dBFS + Mute/PTT + Gain/Jitter + Virtual mic detect |
| Meetings | فحص قبل المكالمة + تفعيل نافذة الاجتماع + اختصارات Win32 حقيقية (Mute/Video/Share/Hand/Chat/Leave) |
| Files | مدير ملفات مزدوج + push/pull ADB + progress + mkdir/rename/delete |
| Settings | حالة الأدوات ومرجع المنافذ |

## المنافذ
- `8765` — قناة التحكم NDJSON: `{"id","type","payload"}` → `{"id","ok","error","data"}`
- `4747` — كاميرا MJPEG: `/video`, `/snapshot`, `/status`
- `8123` — مايك PCM 16-bit mono 16kHz (640-byte frames)
- `8124` — حالة المايك: `/status`, `/audio.wav`
- `1716` — KDE Connect (بروتوكول mDNS/TCP)
- `5555` — ADB TCP (اختياري)

## ملاحظة صادقة عن Virtual Camera/Mic
Tauri/Rust يقدر يجلب البث ويعرضه جوه التطبيق، لكن **ظهور الهاتف ككاميرا/مايك في Zoom أو Teams محتاج driver على ويندوز** (DirectShow virtual camera / virtual audio cable). التطبيق يكتشف وجود الـ driver ويرشدك خطوة واحدة لو مش موجود — مش بيدّعي إن الميزة شغالة وهي مش شغالة.

أزرار الاجتماعات نفسها شغالة باختصارات Win32 حقيقية بـ `keybd_event`، والتطبيق بيفعّل نافذة الاجتماع تلقائيًا قبل إرسال الاختصار.

##_build
```powershell
cd windows-tauri
cargo build --release --manifest-path src-tauri/Cargo.toml
# أو: .\build_and_package.ps1
```
ADB و scrcpy مدمجين داخل الـ EXE (include_bytes) وبيتحلوا تلقائيًا في `%LOCALAPPDATA%\URT-PhoneTools\tools`.

## مزامنة الأندرويد
استخدم `AI_STUDIO_PROMPTS_V2.md` في مجلد `URT-PhoneTools` لتوليد تطبيق الأندرويد بالسيرفرات الحقيقية، وبعد أي تعديل الصق كتلة `=== URT HANDOFF ===` عشان ننفّذ نفس الميزة هنا.
