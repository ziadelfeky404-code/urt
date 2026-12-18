# Testing Guide — URT Phone Tools

## Automated JVM Unit Tests
Located in `app/src/test/java/com/example/UrtProtocolTest.kt`:

- `parseJsonQrPayload_extractsFields`: Verifies QR pairing payload JSON parsing.
- `parseInvalidQrPayload_returnsNull`: Ensures non-URT QR payloads are safely rejected.
- `stunBindingRequest_hasCorrectHeaderAndCookie`: Validates RFC 5389 STUN Binding Request framing.
- `stunXorMappedAddress_decodesIpAndPort`: Validates XOR-MAPPED-ADDRESS IPv4 & port decoding.
- `parseRangeHeader_returnsExpectedStartByte`: Verifies HTTP byte-range resume offset parsing.
- `signalingEnvelope_roundTripsJson`: Verifies WebRTC SDP/ICE envelope serialization.
- `kdeConnectPacket_serializesCorrectly`: Verifies KDE Connect packet JSON serialization.

Run tests with:
```bash
./gradlew :app:testDebugUnitTest
```

## Manual Device Verification Checklist
1. **Discovery & Pairing**: Scan QR or enter Windows IP + PIN; confirm host appears in Dashboard hero card.
2. **Camera & Mic**: Grant runtime `CAMERA` and `RECORD_AUDIO` permissions; verify CameraX preview and live dBFS VU meter.
3. **scrcpy & KDE Connect**: Adjust codec/resolution, send test ping & clipboard sync, verify foreground notification appears during active streams.
4. **File Transfer**: Start LAN server (`:8080`), pick files via SAF/Photo Picker, inspect WorkManager queue progress.
