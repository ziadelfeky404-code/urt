# Protocol & API Specification — URT Phone Tools

## 1. Control & WebRTC Signaling (`wss://<windows-ip>:<port>/ws`)
All messages are UTF-8 JSON `SignalingEnvelope` frames over TLS 1.3 WebSocket:

```json
{
  "type": "sdp_offer | sdp_answer | ice_candidate | hello | scrcpy_config | scrcpy_input",
  "deviceId": "Pixel_9",
  "sdp": "v=0...",
  "candidate": "candidate:...",
  "sdpMid": "0",
  "sdpMLineIndex": 0,
  "payload": "optional control payload"
}
```

### scrcpy Input Payloads
- `KEYCODE_BACK`, `KEYCODE_HOME`, `KEYCODE_APP_SWITCH`, `KEYCODE_POWER`
- `tap:<x>,<y>`
- `res=<WxH>;bitrate=<N>M;fps=<30|60>;codec=<H.264|H.265>;stayAwake=<bool>;showTouches=<bool>`

## 2. KDE Connect Protocol (TCP `1714–1764`)
Newline-delimited JSON packets:
- `kdeconnect.identity` (`deviceId`, `deviceName`, `deviceType`, `protocolVersion: "7"`)
- `kdeconnect.ping` (`message`)
- `kdeconnect.battery` (`currentCharge`, `isCharging`, `thresholdEvent`)
- `kdeconnect.clipboard` (`content`)

## 3. Embedded LAN File Server (`:8080`)
- `GET /` or `GET /files` → JSON manifest `{"service":"URT File Server","files":[{"id","name","size"}]}`
- `GET /files/<id>` → Binary stream supporting `Range: bytes=<offset>-` (`206 Partial Content`)
- Upload client (`FileTransferWorker`) → `POST https://<windows-ip>:8080/upload` with `X-URT-Filename` header.
