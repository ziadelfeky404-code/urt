const invoke = window.__TAURI__.core.invoke;

const TAB_TITLES = {
  dashboard: ["Dashboard", "Every remote feature in one organized place."],
  devices: ["Devices & Pairing", "Scan, pair, trust, battery and plugin settings."],
  screen: ["Screen Control", "Mirror, system keys, quality profiles and privacy."],
  kde: ["KDE Connect", "Clipboard, ring, notifications, media and remote input."],
  camera: ["Camera", "CamDroid-style stream, lens control and virtual camera."],
  mic: ["Microphone", "WO Mic-style PCM stream, level meter and virtual mic."],
  meetings: ["Meetings", "Pre-call check and in-call shortcuts for Zoom/Meet/Teams."],
  files: ["Files", "Dual-pane transfer with progress and commands."],
  settings: ["Settings / Status", "Tool status and protocol reference."],
};
const tabs = Object.keys(TAB_TITLES);
const state = { devices: [], streams: [], tools: {}, info: null, reconnect: true, scopes: "all" };

function $(id){ return document.getElementById(id); }
function log(msg){
  const box = $("logBox");
  const line = document.createElement("div");
  line.className = "log-line";
  line.textContent = `[${new Date().toLocaleTimeString()}] ${msg}`;
  box.appendChild(line);
  box.scrollTop = box.scrollHeight;
}
function escapeHtml(s){ return (s||"").replace(/[&<>"']/g, m=>({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;" }[m])); }
function selectedDeviceId(){ return $("deviceSelect").value || ""; }
function controlIp(){ return $("controlIp").value.trim(); }
function controlPort(){ return Number($("controlPort").value || 8765); }

function showTab(name){
  tabs.forEach(t=>{
    const el = $("tab-"+t); if(el) el.classList.toggle("active", t===name);
    const btn = document.querySelector(`.nav-btn[data-tab="${t}"]`); if(btn) btn.classList.toggle("active", t===name);
  });
  $("pageTitle").textContent = TAB_TITLES[name][0];
  $("pageSubtitle").textContent = TAB_TITLES[name][1];
}

// ---------------------------------------------------------------------------
// Rendering
// ---------------------------------------------------------------------------
function renderDevices(){
  const sel = $("deviceSelect");
  const current = sel.value;
  sel.innerHTML = "";
  const ph = document.createElement("option");
  ph.value = "";
  ph.textContent = state.devices.length ? "-- Select device --" : "-- No device found --";
  sel.appendChild(ph);
  for(const d of state.devices){
    const opt = document.createElement("option");
    opt.value = d.id;
    opt.textContent = `${d.name} | ${d.id} | ${d.transport} | ${d.status}`;
    sel.appendChild(opt);
  }
  if(current && state.devices.some(d=>d.id===current)) sel.value = current;
  else if(state.devices[0]) sel.value = state.devices[0].id;
  renderDeviceMeta();
}
function renderDeviceMeta(){
  const id = selectedDeviceId();
  const d = state.devices.find(x=>x.id===id);
  $("deviceMeta").textContent = d
    ? `Selected: ${d.name} (${d.id}) — ${d.status}${d.ip && d.ip!=="usb" ? ` · ${d.ip}:${d.port}` : ""}`
    : "No device selected. Connect by USB (with USB debugging) or scan the LAN.";
}
function renderTools(){
  const items = [
    ["ADB (bundled)", !!state.tools.adb, false],
    ["scrcpy (bundled)", !!state.tools.scrcpy, false],
    ["KDE Connect (8765 channel)", true, false],
    ["Legacy KDE CLI (fallback)", !!state.tools.kdeconnect_cli, true],
    ["kdeconnectd", !!state.tools.kdeconnectd, true],
  ];
  const html = items.map(([name,ok,optional])=>{
    const cls = ok ? "badge-ok" : (optional ? "badge-warn" : "badge-missing");
    const label = ok ? "Ready" : (optional ? "Optional" : "Missing");
    return `<div class="status-item"><span>${name}</span><span class="${cls}">${label}</span></div>`;
  }).join("");
  $("toolsStatus").innerHTML = html;
  $("quickStatus").innerHTML = html + `
    <div class="status-item"><span>Control channel</span><span class="badge-warn">TCP 8765</span></div>
    <div class="status-item"><span>Camera / Mic</span><span class="badge-warn">4747 / 8123</span></div>
    <div class="status-item"><span>KDE protocol</span><span class="badge-warn">1716</span></div>`;
}
function renderStreams(){
  const box = $("streamsList");
  if(!state.streams.length){ box.innerHTML = `<div class="muted">No active sessions.</div>`; return; }
  box.innerHTML = state.streams.map(s=>`
    <div class="stream">
      <div>
        <div><strong>${escapeHtml(s.capability)}</strong> — ${escapeHtml(s.device_id)}
          <span class="${s.status==='Running'?'badge-ok':(s.status==='Error'?'badge-missing':'badge-warn')}">${escapeHtml(s.status)}</span></div>
        <div class="stream-meta">${escapeHtml(s.url||"")} ${escapeHtml(s.details||"")} ${escapeHtml(s.error||"")}</div>
      </div>
      <button class="btn" data-stop="${escapeHtml(s.stream_id)}">Stop</button>
    </div>`).join("");
  box.querySelectorAll("[data-stop]").forEach(btn=>{
    btn.addEventListener("click", ()=>stopStream(btn.getAttribute("data-stop")));
  });
}
function renderInfo(info){
  state.info = info;
  const el = $("deviceInfo");
  if(!info || Object.keys(info).length===0){ el.innerHTML = `<span class="muted">No info returned.</span>`; return; }
  el.innerHTML = Object.entries(info).map(([k,v])=>
    `<div class="status-item"><span>${escapeHtml(k)}</span><strong>${escapeHtml(typeof v==="object"?JSON.stringify(v):String(v))}</strong></div>`
  ).join("");
}

// ---------------------------------------------------------------------------
// Generic control-channel helper — the backbone for all catalog buttons
// ---------------------------------------------------------------------------
async function urt(type, payload={}, quiet=false){
  if(!controlIp()){ if(!quiet) log("Set the phone Control IP first (top bar)."); throw new Error("No control IP"); }
  try{
    await invoke("urt_set_target", { ip: controlIp(), port: controlPort() });
    const data = await invoke("urt_call", { msgType: type, payload, timeoutMs: 5000 });
    if(!quiet) log(`${type} → ${JSON.stringify(data)}`);
    return data;
  }catch(e){ if(!quiet) log(`${type} error: ${e}`); throw e; }
}
async function urtSoft(type, payload={}){ try{ return await urt(type, payload, true); }catch(e){ return null; } }

async function refreshTools(){ try{ state.tools = await invoke("get_tools"); renderTools(); }catch(e){ log("Tools: "+e); } }
async function refreshDevices(){ try{ state.devices = await invoke("discover_devices"); renderDevices(); log(`Found ${state.devices.length} device(s).`); }catch(e){ log("Discovery: "+e); } }
async function refreshStreams(){ try{ state.streams = await invoke("get_streams"); renderStreams(); }catch(e){ log("Streams: "+e); } }
async function refreshAll(){ await Promise.all([refreshTools(), refreshDevices(), refreshStreams()]); }

async function runStart(config){
  try{
    log(`Starting ${config.capability}…`);
    const res = await invoke("start_stream", { config });
    if(res.error) log("Error: "+res.error); else log(`Started ${res.capability} ${res.url||""} ${res.details||""}`.trim());
    await refreshStreams();
  }catch(e){ log("Start error: "+e); }
}
async function stopStream(streamId){
  try{ await invoke("stop_stream", { streamId }); log("Session stopped."); await refreshStreams(); }
  catch(e){ log("Stop error: "+e); }
}
async function stopAll(){
  try{ await invoke("stop_all"); log("All sessions stopped."); await refreshStreams(); }
  catch(e){ log("Stop all: "+e); }
}

// ---------------------------------------------------------------------------
// Device / pairing
// ---------------------------------------------------------------------------
async function getInfo(){
  if(!controlIp()){ log("Enter the phone Control IP first."); return; }
  try{
    await invoke("urt_set_target", { ip: controlIp(), port: controlPort() });
    const info = await invoke("urt_get_info");
    renderInfo(info); log("Device info loaded.");
  }catch(e){ log("get_info: "+e); }
}
async function setTarget(){
  try{ log(await invoke("urt_set_target", { ip: controlIp(), port: controlPort() })); }
  catch(e){ log("Set target: "+e); }
}
async function probe(){
  if(!controlIp()){ log("Enter an IP first."); return; }
  try{ log(await invoke("urt_probe", { ip: controlIp(), port: controlPort() }) ? "✅ Phone control channel reachable." : "❌ No reply on 8765 — start the URT service on the phone."); }
  catch(e){ log("Probe: "+e); }
}
async function scanLan(){
  const subnet = $("scanSubnet").value.trim();
  if(!subnet){ log("Enter subnet, e.g. 192.168.1"); return; }
  $("scanResult").textContent = "Scanning…";
  try{
    const found = await invoke("urt_scan", { subnet });
    $("scanResult").textContent = found.length ? `Found: ${found.join(", ")}` : "No phones replied on port 8765.";
    if(found[0]){ $("controlIp").value = found[0]; log(`Auto-selected ${found[0]}`); }
  }catch(e){ $("scanResult").textContent = "Scan failed."; log("Scan: "+e); }
}
async function pair(){ await urt("pair", { code: $("pairPinInput").value.trim(), name: $("deviceNameInput").value.trim() }); }
async function unpair(){ await urt("unpair", {}); }
async function acceptPair(){ await urt("pair_accept", { code: $("pairPinInput").value.trim() }); }
async function rejectPair(){ await urt("pair_reject", {}); }

function pluginState(){
  const o = {};
  document.querySelectorAll("#pluginToggles input[data-plugin]").forEach(c=>{ o[c.dataset.plugin] = c.checked; });
  return o;
}
async function setPlugins(){ const s = pluginState(); await urt("set_plugins", { plugins: s }); }
function bindPlugins(){ document.querySelectorAll("#pluginToggles input[data-plugin]").forEach(c=>c.addEventListener("change", setPlugins)); }

async function grantPermission(kind){
  const map = { notifications:"notification_listener", accessibility:"accessibility", microphone:"RECORD_AUDIO", camera:"CAMERA" };
  await urt("request_permission", { permission: map[kind] });
}

// ---------------------------------------------------------------------------
// Screen / AnyDesk-style actions (real ADB where possible)
// ---------------------------------------------------------------------------
async function startScreen(){
  const device_id = selectedDeviceId(); if(!device_id){ log("Select a device first."); return; }
  await runStart({
    device_id, capability:"Screen",
    resolution:$("scrMaxSize").value||"1280", fps:Number($("scrFps").value||30), bitrate:Number($("scrBitrate").value||8000),
    audio:$("scrAudio").checked, no_control:$("scrNoControl").checked, stay_awake:$("scrStayAwake").checked,
    turn_screen_off:$("scrTurnScreenOff").checked, always_on_top:$("scrAlwaysOnTop").checked,
    fullscreen:$("scrFullscreen").checked, show_touches:$("scrShowTouches").checked,
    record_path:$("scrRecord").value||null, remote_ip:null, remote_port:null
  });
}
const QUALITY = {
  low:    { fps:15, bitrate:2500, size:960, fullscreen:false },
  balanced:{ fps:30, bitrate:8000, size:1280, fullscreen:false },
  high:   { fps:60, bitrate:16000, size:1920, fullscreen:false },
  auto:   { fps:30, bitrate:8000, size:1280, fullscreen:false },
};
function applyQuality(name){
  const q = QUALITY[name]; if(!q) return;
  $("scrFps").value = q.fps; $("scrBitrate").value = q.bitrate; $("scrMaxSize").value = q.size;
  $("pageSubtitle").textContent = `Quality profile: ${name} (applies on next Start).`;
  $("qualityLabel").textContent = name[0].toUpperCase()+name.slice(1);
  log(`Quality profile ${name} applied. Restart the screen session to take effect.`);
}
function applyDisplay(mode){
  $("scrFullscreen").checked = mode==="fullscreen";
  $("scrMaxSize").value = mode==="1:1" ? "0" : (mode==="fit"?"1280":$("scrMaxSize").value);
  log(`Display mode: ${mode}. Restart screen session if needed.`);
}
async function adbKey(key){
  const id = selectedDeviceId(); if(!id){ log("Select a device first."); return; }
  try{ log(await invoke("adb_keyevent", { deviceId:id, key:String(key) })); }catch(e){ log("Key error: "+e); }
}
async function screenshot(){
  const id = selectedDeviceId(); if(!id){ log("Select a device first."); return; }
  try{ log("Saved: " + await invoke("adb_screencap", { deviceId:id, path:$("screenshotPath").value })); }
  catch(e){ log("Screenshot: "+e); }
}

// ---------------------------------------------------------------------------
// KDE Connect
// ---------------------------------------------------------------------------
async function kdeScan(){ log("Scanning KDE devices via control channel + ADB…"); await refreshDevices(); const r = await urtSoft("get_info"); renderInfo(r); }
async function clipGet(){ const r = await urt("get_clipboard", {}); if(r && r.text!==undefined) $("clipText").value = r.text; }
async function clipSet(){ await urt("set_clipboard", { text:$("clipText").value }); }
let clipPaused = false;
function clipPause(){ clipPaused = !clipPaused; $("clipPauseBtn").textContent = clipPaused ? "Resume" : "Pause"; urtSoft("clipboard_pause", { paused:clipPaused }); }
async function shareText(){ await urt("share_text", { text:$("shareTextInput").value }); }
async function ring(action){ await urt("ring", { action }); }
async function refreshNotifications(){
  const r = await urtSoft("get_notifications", {});
  const el = $("notifList");
  if(!r || !r.notifications || r.notifications.length===0){ el.innerHTML = `<span class="muted">No notifications (or notification access not granted).</span>`; return; }
  el.innerHTML = r.notifications.map((n,i)=>`
    <div class="status-item" style="margin:6px 0;flex-wrap:wrap">
      <div><strong>${escapeHtml(n.appName||n.packageName||"App")}</strong> · ${escapeHtml(n.title||"")}<div class="muted small">${escapeHtml(n.text||"")} · ${escapeHtml(n.time||"")}</div></div>
      <div class="row wrap"><button class="btn" data-dismiss="${i}">Dismiss</button>${n.replyable?`<button class="btn" data-reply="${i}">Reply</button>`:""}</div>
    </div>`).join("");
  el.querySelectorAll("[data-dismiss]").forEach(b=>b.addEventListener("click", async()=>{
    const n = r.notifications[Number(b.dataset.dismiss)]; await urt("dismiss_notification", { key:n.key||n.id }); refreshNotifications();
  }));
  el.querySelectorAll("[data-reply]").forEach(b=>b.addEventListener("click", async()=>{
    const n = r.notifications[Number(b.dataset.reply)];
    const text = prompt("Quick reply:"); if(text) await urt("reply_notification", { key:n.key||n.id, text });
  }));
}
async function media(action){ await urt("media_control", { action, value:null }); }
async function mediaSeek(){ await urt("media_control", { action:"seek", value:Number($("mediaSeek").value) }); }
async function mediaVolume(){ await urt("media_control", { action:"volume", value:Number($("mediaVolume").value) }); }
async function notifSettings(){ await urt("open_settings", { target:"notification_access" }); }

// Trackpad — sends relative pointer deltas
function bindTouchpad(){
  const pad = $("touchpad"); let last = null;
  pad.addEventListener("pointerdown", e=>{ last = {x:e.clientX,y:e.clientY}; pad.setPointerCapture(e.pointerId); });
  pad.addEventListener("pointermove", e=>{
    if(!last) return;
    const dx = e.clientX-last.x, dy = e.clientY-last.y;
    last = {x:e.clientX,y:e.clientY};
    urtSoft("pointer", { dx, dy, button: e.buttons===2?"right":"left" });
  });
  pad.addEventListener("pointerup", e=>{ last=null; urtSoft("click", { button: e.button===2?"right":"left" }); });
}

async function sendInputText(){ await urt("input_text", { text:$("inputText").value }); }
const COMMANDS = { "LOCK":"lock", "OPEN_FOLDER":"open_folder", "SLEEP":"sleep", "SCREENSHOT":"screenshot" };
function renderCommands(){
  const el = $("commandList");
  el.innerHTML = Object.entries(COMMANDS).map(([label,cmd])=>
    `<button class="btn command-btn" data-cmd="${cmd}">${label}<span class="cmd-remove" data-remove="${cmd}">✕</span></button>`).join("") +
    `<button class="btn" id="addCmdInline">+ Add command</button>`;
  el.querySelectorAll("[data-cmd]").forEach(b=>b.addEventListener("click", e=>{
    if(e.target.dataset.remove) return;
    urtSoft("run_command", { cmd:b.dataset.cmd });
  }));
  $("addCmdInline").addEventListener("click", addCommand);
}
function addCommand(){
  const name = prompt("Command name:"); if(!name) return;
  const cmd = prompt("Whitelisted command id (lock/open_folder/sleep/screenshot):"); if(!cmd) return;
  COMMANDS[name] = cmd; renderCommands();
}

// ---------------------------------------------------------------------------
// Camera
// ---------------------------------------------------------------------------
let cameraOn = false;
function cameraUrl(path){ return `http://${$("camIp").value.trim()||controlIp()}:${$("camPort").value||4747}${path}`; }
async function startCamera(){
  if(cameraOn){
    $("camPreview").src = ""; cameraOn = false; $("startCameraBtn").textContent = "Start stream";
    urtSoft("camera_stop", {}); log("Camera preview stopped."); return;
  }
  const ip = $("camIp").value.trim() || controlIp(); if(!ip){ log("Enter camera IP."); return; }
  await urtSoft("camera_config", {
    resolution:$("camResolution").value, fps:Number($("camFps").value), quality:Number($("camQuality").value),
    orientation:$("camOrientation").value, zoom:Number($("camZoom").value), exposure:Number($("camExposure").value),
    thermal:$("camGuard").value
  });
  $("camPreview").src = cameraUrl("/video");
  cameraOn = true; $("startCameraBtn").textContent = "Stop stream"; log("Camera preview: "+cameraUrl("/video"));
}
async function camSnapshot(){
  const a = document.createElement("a"); a.href = cameraUrl("/snapshot"); a.download = "urt-snapshot.jpg"; a.click();
  urtSoft("camera_snapshot", {}); log("Snapshot requested.");
}
async function camControl(action){
  const payload = { action };
  if(action==="zoom") payload.value = Number($("camZoom").value);
  if(action==="exposure") payload.value = Number($("camExposure").value);
  if(action==="resolution") payload.value = $("camResolution").value;
  if(action==="fps") payload.value = Number($("camFps").value);
  if(action==="quality") payload.value = Number($("camQuality").value);
  if(action==="orientation") payload.value = $("camOrientation").value;
  await urtSoft("camera_control", payload);
}
async function copyCamUrl(){
  try{ await navigator.clipboard.writeText(cameraUrl("/video")); log("Copied "+cameraUrl("/video")); }
  catch(e){ log("Copy failed: "+e); }
}
async function virtualCamDetect(){
  const r = await urtSoft("virtual_device_detect", { kind:"camera" });
  log(r ? `Virtual camera: ${JSON.stringify(r)}` : "No virtual camera driver detected. Install OBS Virtual Camera or a DirectShow virtual camera driver, then rescan.");
}

// ---------------------------------------------------------------------------
// Microphone
// ---------------------------------------------------------------------------
let micOn = false, micMuted = false;
async function startMic(){
  if(micOn){
    $("micInfo").value = "Idle"; micOn=false; $("startMicBtn").textContent="Start stream";
    await urtSoft("mic_stop", {}); log("Mic stream stopped."); return;
  }
  await urtSoft("mic_config", {
    transport:$("micTransport").value, source:$("micSource").value, sampleRate:Number($("micRate").value),
    jitter:$("micJitter").value, gain:Number($("micGain").value)/100
  });
  micOn=true; $("startMicBtn").textContent="Stop stream"; $("micInfo").value=`Listening · ${controlIp()||$("micIp").value}:${$("micPort").value}`;
  log("Mic configured on phone — start the URT service and allow RECORD_AUDIO.");
}
function toggleMute(){ micMuted=!micMuted; $("micMuteBtn").textContent=micMuted?"Unmute":"Mute"; urtSoft("mic_mute", { muted:micMuted }); }
function bindPtt(){
  const b = $("micPttBtn");
  b.addEventListener("pointerdown", ()=>urtSoft("mic_ptt", { on:true }));
  ["pointerup","pointerleave"].forEach(ev=>b.addEventListener(ev, ()=>urtSoft("mic_ptt", { on:false })));
}
function bindMonitor(){ $("micMonitorBtn").addEventListener("click", ()=>{ urtSoft("mic_monitor",{}); log("Local monitor toggled — use headphones to avoid echo."); }); }
async function micStatus(){
  const ip = $("micIp").value.trim() || controlIp(); if(!ip){ log("Enter mic IP."); return; }
  try{
    const res = await fetch(`http://${ip}:${$("micStatusPort").value||8124}/status`);
    const data = await res.json(); log("Mic status: "+JSON.stringify(data));
    if(typeof data.level==="number") setLevel(data.level);
  }catch(e){ log("Mic status HTTP: "+e); }
}
function setLevel(v){ $("micLevel").style.setProperty("--level", `${Math.min(100,Math.max(0,v))}%`); $("micDb").textContent = `${typeof v==="number"?v.toFixed(1):v} dBFS`; }
async function virtualMicDetect(){
  const r = await urtSoft("virtual_device_detect", { kind:"microphone" });
  log(r ? `Virtual mic: ${JSON.stringify(r)}` : "No virtual audio driver detected. Install VB-CABLE / Scream, then rescan.");
}

// ---------------------------------------------------------------------------
// Meetings
// ---------------------------------------------------------------------------
async function precall(){
  const checks = [];
  checks.push(["Camera stream", cameraOn ? "OK" : "Not started"]);
  checks.push(["Mic stream", micOn ? "OK" : "Not started"]);
  checks.push(["Control channel", await urtSoft("ping", {}) ? "OK" : "Unreachable"]);
  const battery = await urtSoft("get_info", {});
  checks.push(["Battery", battery && battery.battery !== undefined ? `${battery.battery}%` : "Unknown"]);
  $("precallResult").innerHTML = checks.map(([k,v])=>`<div class="status-item"><span>${k}</span><strong class="${v==="OK"?"badge-ok":"badge-warn"}">${escapeHtml(String(v))}</strong></div>`).join("");
}
// Keyboard shortcuts sent to the active meeting window through the control channel.
const MEET_KEYS = {
  mute:"ctrl+m", video:"ctrl+shift+v", share:"ctrl+shift+s",
  hand:"alt+shift+h", chat:"ctrl+shift+h", participants:"ctrl+shift+p", leave:"ctrl+shift+q"
};
async function meet(action){
  const key = MEET_KEYS[action];
  if(action==="leave" && !confirm("End the meeting?")) return;
  try{
    const focused = await invoke("desktop_focus_meeting");
    if(focused) log(`Focused meeting window: ${focused}`);
    await new Promise(r=>setTimeout(r,150));
    const result = await invoke("desktop_shortcut", { spec:key });
    log(`⌨ ${action}: ${result}`);
  }catch(e){ log("Shortcut error: "+e); }
  urtSoft("meeting_shortcut", { action, key, antiEcho:$("antiEcho").checked, stillImage:$("stillImage").checked });
}

// ---------------------------------------------------------------------------
// Files
// ---------------------------------------------------------------------------
async function listPhone(){
  const id = selectedDeviceId(); if(!id){ log("Select a device."); return; }
  try{
    const out = await invoke("adb_shell_list", { deviceId:id, path:$("remotePath").value });
    $("phoneFiles").innerHTML = out.split("\n").filter(Boolean).map(f=>`<div class="file-row">${escapeHtml(f)}</div>`).join("");
  }catch(e){ log("List: "+e); }
}
async function pushFile(){
  const id = selectedDeviceId(); if(!id){ log("Select a device."); return; }
  $("fileProgressText").textContent = "Uploading…"; $("fileProgress").style.width = "35%";
  try{ log(await invoke("adb_push", { deviceId:id, local:$("localPath").value, remote:$("remotePath").value })); }
  catch(e){ log("Push: "+e); }
  $("fileProgress").style.width = "100%"; $("fileProgressText").textContent = "Done";
}
async function pullFile(){
  const id = selectedDeviceId(); if(!id){ log("Select a device."); return; }
  $("fileProgressText").textContent = "Downloading…"; $("fileProgress").style.width = "35%";
  try{ log(await invoke("adb_pull", { deviceId:id, remote:$("remotePath").value, local:$("localPath").value })); }
  catch(e){ log("Pull: "+e); }
  $("fileProgress").style.width = "100%"; $("fileProgressText").textContent = "Done";
}
async function fileOp(op){
  if(op==="folder"){ const n=prompt("Folder name:"); if(n) await urtSoft("file_op",{op:"mkdir",name:n,path:$("remotePath").value}); }
  if(op==="rename"){ const a=prompt("From:"), b=prompt("To:"); if(a&&b) await urtSoft("file_op",{op:"rename",from:a,to:b,path:$("remotePath").value}); }
  if(op==="delete"){ const n=prompt("Delete file (full name):"); if(n && confirm("Delete "+n+"?")) await urtSoft("file_op",{op:"delete",name:n,path:$("remotePath").value}); }
}

// ADB-only helpers
async function adbConnect(){ try{ log(await invoke("adb_connect",{ip:$("adbIp").value,port:Number($("adbPort").value||5555)})); await refreshDevices(); }catch(e){ log("ADB connect: "+e); } }
async function adbPair(){ try{ log(await invoke("adb_pair",{ip:$("adbIp").value,port:Number($("pairPort").value||37123),code:$("pairCode").value})); }catch(e){ log("ADB pair: "+e); } }
async function adbTcpip(){ const id=selectedDeviceId(); if(!id){log("Select USB device.");return;} try{ log(await invoke("adb_tcpip",{deviceId:id,port:Number($("tcpipPort").value||5555)})); }catch(e){ log("tcpip: "+e); } }
async function adbDisconnect(){ const id=selectedDeviceId(); if(!id){log("Select device.");return;} try{ log(await invoke("adb_disconnect",{id})); await refreshDevices(); }catch(e){ log("Disconnect: "+e); } }

// ---------------------------------------------------------------------------
// Wiring
// ---------------------------------------------------------------------------
function bind(){
  document.querySelectorAll(".nav-btn[data-tab]").forEach(b=>b.addEventListener("click",()=>showTab(b.dataset.tab)));
  document.querySelectorAll("[data-goto]").forEach(b=>b.addEventListener("click",()=>showTab(b.dataset.goto)));
  $("refreshBtn").addEventListener("click", refreshAll);
  $("refreshDevicesBtn").addEventListener("click", async()=>{ await refreshDevices(); await refreshStreams(); });
  $("stopAllBtn").addEventListener("click", stopAll);
  $("deviceSelect").addEventListener("change", renderDeviceMeta);

  $("setTargetBtn").addEventListener("click", setTarget);
  $("probeBtn").addEventListener("click", probe);
  $("scanBtn").addEventListener("click", scanLan);
  $("getInfoBtn").addEventListener("click", getInfo);
  $("pairBtn").addEventListener("click", pair);
  $("unpairBtn").addEventListener("click", unpair);
  $("acceptPairBtn").addEventListener("click", acceptPair);
  $("rejectPairBtn").addEventListener("click", rejectPair);
  bindPlugins();
  ["notifications","accessibility","microphone","camera"].forEach(k=>$("perm"+k[0].toUpperCase()+k.slice(1)+"Btn")?.addEventListener("click",()=>grantPermission(k)));

  $("startScreenBtn").addEventListener("click", startScreen);
  document.querySelectorAll(".quality-btn").forEach(b=>b.addEventListener("click",()=>applyQuality(b.dataset.quality)));
  document.querySelectorAll(".display-btn").forEach(b=>b.addEventListener("click",()=>applyDisplay(b.dataset.display)));
  document.querySelectorAll(".key-btn").forEach(b=>b.addEventListener("click",()=>adbKey(b.dataset.key)));
  $("screenshotBtn").addEventListener("click", screenshot);
  $("sessionReconnectBtn").addEventListener("click",()=>{
    state.reconnect=!state.reconnect; $("sessionReconnectBtn").textContent=`Auto-reconnect ${state.reconnect?"ON":"OFF"}`;
    urtSoft("session_config",{reconnect:state.reconnect,scopes:state.scopes});
  });
  $("sessionScopeBtn").addEventListener("click",()=>{
    const scopes = ["all","control","clipboard","audio","files","privacy"];
    let i = (scopes.indexOf(state.scopes)+1)%scopes.length; state.scopes=scopes[i];
    $("sessionScopeBtn").textContent=`Scopes: ${state.scopes}`; urtSoft("session_config",{reconnect:state.reconnect,scopes:state.scopes});
  });
  $("disconnectBtn").addEventListener("click",()=>{ stopAll(); urtSoft("session_disconnect",{}); });

  $("kdeScanBtn").addEventListener("click", kdeScan);
  $("clipGetBtn").addEventListener("click", clipGet);
  $("clipSetBtn").addEventListener("click", clipSet);
  $("clipPauseBtn").addEventListener("click", clipPause);
  $("shareTextBtn").addEventListener("click", shareText);
  $("ringBtn").addEventListener("click",()=>ring("start"));
  $("stopRingBtn").addEventListener("click",()=>ring("stop"));
  $("notifRefreshBtn").addEventListener("click", refreshNotifications);
  $("notifSettingsBtn").addEventListener("click", notifSettings);
  document.querySelectorAll(".media-btn").forEach(b=>b.addEventListener("click",()=>media(b.dataset.media)));
  $("mediaSeekBtn").addEventListener("click", mediaSeek);
  $("mediaVolumeBtn").addEventListener("click", mediaVolume);
  bindTouchpad();
  document.querySelectorAll(".mouse-btn").forEach(b=>b.addEventListener("click",()=>urtSoft("click",{button:b.dataset.mouse})));
  $("keyboardBtn").addEventListener("click",()=>$("inputText").focus());
  $("sendTextBtn").addEventListener("click", sendInputText);
  document.querySelectorAll(".kde-key").forEach(b=>b.addEventListener("click",()=>urtSoft("key_event",{key:b.dataset.key})));
  renderCommands();
  $("addCommandBtn").addEventListener("click", addCommand);

  $("startCameraBtn").addEventListener("click", startCamera);
  $("camSnapshotBtn").addEventListener("click", camSnapshot);
  $("camSwitchBtn").addEventListener("click",()=>camControl("switch"));
  $("camTorchBtn").addEventListener("click",()=>camControl("torch"));
  $("camMirrorBtn").addEventListener("click",()=>camControl("mirror"));
  $("camRotateBtn").addEventListener("click",()=>camControl("rotate"));
  $("camAutofocusBtn").addEventListener("click",()=>camControl("autofocus"));
  $("copyVideoUrlBtn").addEventListener("click", copyCamUrl);
  $("virtualCamBtn").addEventListener("click", virtualCamDetect);
  ["zoom","exposure","resolution","fps","quality","orientation"].forEach(k=>$( "cam"+k[0].toUpperCase()+k.slice(1))?.addEventListener("change",()=>camControl(k)));

  $("startMicBtn").addEventListener("click", startMic);
  $("micMuteBtn").addEventListener("click", toggleMute);
  bindPtt(); bindMonitor();
  $("micStatusBtn").addEventListener("click", micStatus);
  $("virtualMicBtn").addEventListener("click", virtualMicDetect);
  $("micTestBtn").addEventListener("click",()=>{ urtSoft("mic_test",{}); openExternal(`http://${$("micIp").value||controlIp()}:8124/audio.wav`); });

  $("precallBtn").addEventListener("click", precall);
  $("activeWindowBtn").addEventListener("click", async()=>{
    try{ const t = await invoke("desktop_foreground_title"); $("activeWindow").textContent = t; log("Active window: "+t); }
    catch(e){ log("Active window: "+e); }
  });
  Object.keys(MEET_KEYS).forEach(a=>$("meet"+a[0].toUpperCase()+a.slice(1)+"Btn")?.addEventListener("click",()=>meet(a)));

  $("refreshFilesBtn").addEventListener("click",()=>{ $("pcFiles").textContent=""; $("phoneFiles").textContent=""; });
  $("listPhoneBtn").addEventListener("click", listPhone);
  $("pushBtn").addEventListener("click", pushFile);
  $("pullBtn").addEventListener("click", pullFile);
  $("newFolderBtn").addEventListener("click",()=>fileOp("folder"));
  $("renameBtn").addEventListener("click",()=>fileOp("rename"));
  $("deleteBtn").addEventListener("click",()=>fileOp("delete"));

  $("adbConnectBtn").addEventListener("click", adbConnect);
  $("adbPairBtn").addEventListener("click", adbPair);
  $("adbTcpipBtn").addEventListener("click", adbTcpip);
  $("adbDisconnectBtn").addEventListener("click", adbDisconnect);
}

async function openExternal(url){ try{ await invoke("open_external", { url }); }catch(e){ log("Open: "+e); } }

window.addEventListener("DOMContentLoaded", async()=>{
  bind(); showTab("dashboard"); log("URT ready — every tool in one app.");
  await refreshAll();
});
