# Pairing Flow — URT Phone Tools

## 1. Discovery Mechanisms
1. **LAN mDNS (`NsdManager`)**: Searches for `_urt._tcp.`, `_kdeconnect._tcp.`, `_adb-tls-connect._tcp.`, and `_scrcpy._tcp.`.
2. **USB Host (`UsbManager`)**: Inspects attached USB devices/interfaces for ADB or media classes.
3. **QR Code Pairing (`PairingScreen`)**: Uses CameraX `ImageAnalysis` + ZXing to scan either JSON (`{"host","port","name","pin","certPin"}`) or URI (`urt://pair?host=...&port=...&name=...&pin=...&fp=...`).
4. **Manual TCP Entry**: Accepts Windows IP, WebSocket port (`8443`), 6-digit PIN, and optional SHA-256 certificate pin.

## 2. Verification & Persistence
- Saving a trusted Windows host or wiping stored certificate pins triggers `BiometricPrompt` (`BIOMETRIC_WEAK | DEVICE_CREDENTIAL`) when enrolled on the device.
- Paired hosts, PINs, and certificate pins are stored in `EncryptedSharedPreferences` (`AES256_SIV` keys, `AES256_GCM` values).
- Once paired, `SignalingClient` opens a TLS 1.3 WebSocket (`wss://<ip>:<port>/ws`) with `CertificatePinner` enforced when a SHA-256 pin is provided.
