URT Phone Tools v1.0.0
======================

Universal Remote Toolkit - Phone Camera, Mic, Screen, KDE Connect

FEATURES:
📷 Phone Camera - Stream phone camera to PC via WebRTC
🎤 Microphone - Use phone as wireless microphone
📺 Screen Mirroring - View & control phone via scrcpy
🔗 KDE Connect - Clipboard, notifications, files, SMS, battery

REQUIREMENTS:
• Windows 10/11 (64-bit)
• Phone with Android 7.0+
• USB cable (for ADB) or same WiFi network

INSTALLATION:
1. Install ADB: https://developer.android.com/studio/releases/platform-tools
2. Install scrcpy: https://github.com/Genymobile/scrcpy/releases/latest
3. Install KDE Connect: https://kdeconnect.kde.org/ (optional)
4. Run URT-PhoneTools.exe

USAGE:
1. Enable USB Debugging on phone (Settings > Developer Options)
2. Connect phone via USB
3. Allow USB debugging prompt on phone
4. Launch URT-PhoneTools.exe
5. Click "Refresh Devices"
6. Select your device
7. Click Camera/Mic/Screen/KDE Connect buttons

TROUBLESHOOTING:
• No devices found: Enable USB Debugging, check ADB (run 'adb devices')
• scrcpy not working: Install scrcpy from GitHub releases
• KDE Connect not pairing: Ensure both devices on same WiFi
• Camera/Mic not working: Check Windows privacy settings

SUPPORT:
GitHub: https://github.com/urt/urt-phonetools
Issues: https://github.com/urt/urt-phonetools/issues

LICENSE: GPL-3.0-or-later
Based on: RustDesk, scrcpy, KDE Connect, egui
