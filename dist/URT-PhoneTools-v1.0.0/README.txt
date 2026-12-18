URT Phone Tools v1.0.0 (Windows) - SELF-CONTAINED
=================================================

شغّل URT-PhoneTools-Tauri.exe مباشرة (دبل كليك). مفيش Python ومفيش حاجة تتحمل زيادة.

الأدوات المدمجة جوه الـ EXE:
- ADB (Android platform-tools) - من Google، مفتوح المصدر (Apache 2.0)
- scrcpy 5.1 + SDL3 + FFmpeg DLLs - من Genymobile، مفتوح المصدر (Apache 2.0)

أول تشغيل، التطبيق بيفك الأدوات تلقائيًا في:
  %LOCALAPPDATA%\URT-PhoneTools\tools
وبعدين يستخدمها من هناك. لو حذفت المجلد، هيترجع يتعمل تاني.

ليه Quick Status كان بيقول Missing؟
لأن الكود كان بيدور على "adb" و "scrcpy" في PATH بتاع ويندوز فقط. دلوقتي بيدور في مجلد الأدوات المدمج أولًا، فـ ADB و scrcpy هيظهروا "Ready" تلقائيًا.

KDE Connect:
مفيش kdeconnect-cli رسمي على ويندوز (البرنامج الرسمي GUI/MSI فقط). عشان كده بيظهر "Optional" مش "Missing" -
ده مش عطل. الميزات الكاملة محتاجة تطبيق KDE Connect مثبت على الطرفين.

الأقسام:
- Dashboard: أزرار كبيرة لكل ميزة + Quick status
- Device: اختيار الجهاز + WiFi ADB (connect/pair/tcpip/disconnect)
- Screen: Start screen mirror عبر scrcpy (كل الخيارات جوه Options)
- Camera: ربط بث DroidCam / IP Webcam (IP:PORT)
- Microphone: إعداد WO Mic style
- KDE Connect: Ping / Share
- Files: ADB push/pull
- Settings / Status: حالة الأدوات + Active sessions + Log

تشغيل سريع:
1) شغّل URT-PhoneTools-Tauri.exe
2) وصّل الموبايل USB وفعّل USB Debugging ووافق على المطالبة على الموبايل
3) اضغط Refresh devices واختار الموبايل
4) روح Screen واضغط Start screen mirror

حدود واقعية (بصراحة):
- تحكم AnyDesk عبر الإنترنت (ID/Unattended) محتاج Android agent + signaling server.
- المايك كـ Windows microphone device محتاج WO Mic driver أو bridge.
- معاينة الكاميرا داخل نفس النافذة محتاجة companion/decoder (موجود في برومبت AI Studio).
- ملف AI_STUDIO_PROMPTS.md في مجلد المشروع فيه برومبتات جاهزة لعمل تطبيق الأندرويد الرفيق وربطه بالنسخة دي.

ترخيص الأدوات المدمجة: Apache License 2.0 (ADB و scrcpy). ملف LICENSE.txt مرفق في مجلد الأدوات.
