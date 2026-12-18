const invoke = window.__TAURI__.core.invoke;

const tabs = ["dashboard","screen","camera","mic","kde","files","settings"];
const state = { devices: [], streams: [], tools: {} };

function $(id){ return document.getElementById(id); }
function log(msg){
  const box = $("logBox");
  const line = document.createElement("div");
  line.className = "log-line";
  const t = new Date().toLocaleTimeString();
  line.textContent = `[${t}] ${msg}`;
  box.appendChild(line);
  box.scrollTop = box.scrollHeight;
}
function setStatus(msg){ $("deviceMeta").textContent = msg; }

function showTab(name){
  tabs.forEach(t=>{
    $("tab-"+t).classList.toggle("active", t===name);
    document.querySelector(`.nav-btn[data-tab="${t}"]`).classList.toggle("active", t===name);
  });
  const titles = {
    dashboard:["Dashboard","Control your phone from Windows in one place."],
    screen:["Screen Control","Mirror and control your phone screen (scrcpy)."],
    camera:["Camera","Connect phone camera stream (DroidCam / IP Webcam style)."],
    mic:["Microphone","Set up/use phone microphone (WO Mic style)."],
    kde:["KDE Connect","Pair, ping, and share files via KDE Connect."],
    files:["Files","Transfer files between PC and phone via ADB."],
    settings:["Settings / Status","Tool status and settings."],
  };
  $("pageTitle").textContent = titles[name][0];
  $("pageSubtitle").textContent = titles[name][1];
}

function selectedDeviceId(){ return $("deviceSelect").value || ""; }

function renderDevices(){
  const sel = $("deviceSelect");
  const current = sel.value;
  sel.innerHTML = "";
  const placeholder = document.createElement("option");
  placeholder.value = "";
  placeholder.textContent = state.devices.length ? "-- Select device --" : "-- No device found --";
  sel.appendChild(placeholder);
  for(const d of state.devices){
    const opt = document.createElement("option");
    opt.value = d.id;
    opt.textContent = `${d.name} | ${d.id} | ${d.transport} | ${d.status}`;
    sel.appendChild(opt);
  }
  if (current && state.devices.some(d=>d.id===current)) sel.value = current;
  else if (state.devices[0]) sel.value = state.devices[0].id;
  renderDeviceMeta();
}
function renderDeviceMeta(){
  const id = selectedDeviceId();
  const d = state.devices.find(x=>x.id===id);
  $("deviceMeta").textContent = d ? `Selected: ${d.name} (${d.id}) - ${d.status}` : "No device selected. Connect phone by USB and enable USB debugging.";
}

function renderTools(){
  const items = [
    ["ADB (bundled)", !!state.tools.adb, false],
    ["scrcpy (bundled)", !!state.tools.scrcpy, false],
    ["KDE Connect CLI", !!state.tools.kdeconnect_cli, true],
    ["kdeconnectd", !!state.tools.kdeconnectd, true],
  ];
  const html = items.map(([name,ok,optional])=>{
    const cls = ok ? 'badge-ok' : (optional ? 'badge-warn' : 'badge-missing');
    const label = ok ? 'Ready' : (optional ? 'Optional' : 'Missing');
    return `<div class="status-item"><span>${name}</span><span class="${cls}">${label}</span></div>`;
  }).join("");
  $("toolsStatus").innerHTML = html;
  $("quickStatus").innerHTML = html;
}

function renderStreams(){
  const box = $("streamsList");
  if(!state.streams.length){ box.innerHTML = `<div class="muted">No active sessions.</div>`; return; }
  box.innerHTML = state.streams.map(s=>`
    <div class="stream">
      <div>
        <div><strong>${s.capability}</strong> - ${s.device_id} <span class="${s.status==='Running'?'badge-ok':(s.status==='Error'?'badge-missing':'badge-warn')}">${s.status}</span></div>
        <div class="stream-meta">${escapeHtml(s.url||"") } ${escapeHtml(s.details||"") } ${escapeHtml(s.error||"")}</div>
      </div>
      <button class="btn" data-stop="${s.stream_id}">Stop</button>
    </div>
  `).join("");
  box.querySelectorAll("[data-stop]").forEach(btn=>{
    btn.addEventListener("click", ()=>stopStream(btn.getAttribute("data-stop")));
  });
}
function escapeHtml(s){ return (s||"").replace(/[&<>"']/g, m=>({ "&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;" }[m])); }

async function refreshTools(){
  try { state.tools = await invoke("get_tools"); renderTools(); }
  catch(e){ log("Tools check error: " + e); }
}
async function refreshDevices(){
  try {
    state.devices = await invoke("discover_devices");
    renderDevices();
    log(`Found ${state.devices.length} device(s).`);
  } catch(e){ log("Device discovery error: " + e); }
}
async function refreshStreams(){
  try { state.streams = await invoke("get_streams"); renderStreams(); }
  catch(e){ log("Streams error: " + e); }
}
async function refreshAll(){ await Promise.all([refreshTools(), refreshDevices(), refreshStreams()]); }

async function startScreen(){
  const device_id = selectedDeviceId();
  if(!device_id){ log("Select a device first."); return; }
  const config = {
    device_id,
    capability: "Screen",
    resolution: $("scrMaxSize").value || "1280",
    fps: Number($("scrFps").value || 30),
    bitrate: Number($("scrBitrate").value || 8000),
    audio: $("scrAudio").checked,
    no_control: $("scrNoControl").checked,
    stay_awake: $("scrStayAwake").checked,
    turn_screen_off: $("scrTurnScreenOff").checked,
    always_on_top: $("scrAlwaysOnTop").checked,
    fullscreen: $("scrFullscreen").checked,
    show_touches: $("scrShowTouches").checked,
    record_path: $("scrRecord").value || null,
    remote_ip: null,
    remote_port: null
  };
  await runStart(config);
}
async function startCamera(){
  const config = {
    device_id: selectedDeviceId() || "camera",
    capability: "Camera",
    resolution: null, fps: null, bitrate: null,
    audio:false,no_control:false,stay_awake:false,turn_screen_off:false,always_on_top:false,fullscreen:false,show_touches:false,
    record_path:null,
    remote_ip: $("camIp").value || null,
    remote_port: Number($("camPort").value || 4747)
  };
  await runStart(config);
}
async function startMic(){
  const config = {
    device_id: selectedDeviceId() || "mic",
    capability: "Microphone",
    resolution:null,fps:null,bitrate:null,
    audio:false,no_control:false,stay_awake:false,turn_screen_off:false,always_on_top:false,fullscreen:false,show_touches:false,
    record_path:null,
    remote_ip: $("micIp").value || null,
    remote_port: Number($("micPort").value || 8123)
  };
  await runStart(config);
}
async function startKde(){
  const config = {
    device_id: selectedDeviceId() || "kdeconnect",
    capability: "KdeConnect",
    resolution:null,fps:null,bitrate:null,
    audio:false,no_control:false,stay_awake:false,turn_screen_off:false,always_on_top:false,fullscreen:false,show_touches:false,
    record_path:null, remote_ip:null, remote_port:null
  };
  await runStart(config);
}
async function runStart(config){
  try{
    log(`Starting ${config.capability}...`);
    const res = await invoke("start_stream", { config });
    if(res.error) log("Error: " + res.error);
    else log(`Started: ${res.capability} ${res.url||""} ${res.details||""}`.trim());
    await refreshStreams();
  }catch(e){ log("Start error: " + e); }
}
async function stopStream(streamId){
  try{ await invoke("stop_stream", { streamId }); log("Stopped session."); await refreshStreams(); }
  catch(e){ log("Stop error: " + e); }
}
async function stopAll(){
  try{ await invoke("stop_all"); log("Stopped all sessions."); await refreshStreams(); }
  catch(e){ log("Stop all error: " + e); }
}

async function adbConnect(){
  try{ const out = await invoke("adb_connect", { ip: $("adbIp").value, port: Number($("adbPort").value||5555) }); log(out); await refreshDevices(); }
  catch(e){ log("ADB connect error: " + e); }
}
async function adbPair(){
  try{ const out = await invoke("adb_pair", { ip: $("adbIp").value, port: Number($("pairPort").value||37123), code: $("pairCode").value }); log(out); }
  catch(e){ log("ADB pair error: " + e); }
}
async function adbTcpip(){
  const id = selectedDeviceId(); if(!id){ log("Select USB device first."); return; }
  try{ const out = await invoke("adb_tcpip", { deviceId: id, port: Number($("tcpipPort").value||5555) }); log(out); }
  catch(e){ log("tcpip error: " + e); }
}
async function adbDisconnect(){
  const id = selectedDeviceId(); if(!id){ log("Select device first."); return; }
  try{ const out = await invoke("adb_disconnect", { id }); log(out); await refreshDevices(); }
  catch(e){ log("Disconnect error: " + e); }
}
async function pushFile(){
  const id = selectedDeviceId(); if(!id){ log("Select device first."); return; }
  try{ const out = await invoke("adb_push", { deviceId:id, local:$("localPath").value, remote:$("remotePath").value }); log(out); }
  catch(e){ log("Push error: " + e); }
}
async function pullFile(){
  const id = selectedDeviceId(); if(!id){ log("Select device first."); return; }
  try{ const out = await invoke("adb_pull", { deviceId:id, remote:$("remotePath").value, local:$("localPath").value }); log(out); }
  catch(e){ log("Pull error: " + e); }
}
async function kdePing(){
  const id = selectedDeviceId(); if(!id){ log("Select device first."); return; }
  try{ const out = await invoke("kdeconnect_ping", { device: id }); log(out); }
  catch(e){ log("KDE ping error: " + e); }
}
async function kdeShare(){
  const id = selectedDeviceId(); if(!id){ log("Select device first."); return; }
  const path = $("localPath").value; if(!path){ log("Set Local path in Files tab first."); return; }
  try{ const out = await invoke("kdeconnect_share", { device: id, path }); log(out); }
  catch(e){ log("KDE share error: " + e); }
}

function bind(){
  document.querySelectorAll(".nav-btn[data-tab]").forEach(btn=>btn.addEventListener("click", ()=>showTab(btn.dataset.tab)));
  document.querySelectorAll("[data-goto]").forEach(btn=>btn.addEventListener("click", ()=>showTab(btn.dataset.goto)));
  $("refreshBtn").addEventListener("click", refreshAll);
  $("refreshDevicesBtn").addEventListener("click", async ()=>{ await refreshDevices(); await refreshStreams(); });
  $("stopAllBtn").addEventListener("click", stopAll);
  $("deviceSelect").addEventListener("change", renderDeviceMeta);

  $("startScreenBtn").addEventListener("click", startScreen);
  $("startCameraBtn").addEventListener("click", startCamera);
  $("startMicBtn").addEventListener("click", startMic);
  $("startKdeBtn").addEventListener("click", startKde);

  $("adbConnectBtn").addEventListener("click", adbConnect);
  $("adbPairBtn").addEventListener("click", adbPair);
  $("adbTcpipBtn").addEventListener("click", adbTcpip);
  $("adbDisconnectBtn").addEventListener("click", adbDisconnect);
  $("pushBtn").addEventListener("click", pushFile);
  $("pullBtn").addEventListener("click", pullFile);
  $("kdePingBtn").addEventListener("click", kdePing);
  $("kdeShareBtn").addEventListener("click", kdeShare);
}

window.addEventListener("DOMContentLoaded", async () => {
  bind();
  showTab("dashboard");
  log("App ready.");
  await refreshAll();
});
