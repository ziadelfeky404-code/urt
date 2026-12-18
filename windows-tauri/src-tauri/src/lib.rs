mod desktop_input;
mod phone;
mod urt_client;

use phone::{PhoneDevice, PhoneManager, StreamConfig, StreamStatus, ToolStatus};
use serde_json::{json, Value};
use std::sync::Arc;
use tauri::State;
use tokio::sync::Mutex;

struct AppState {
    manager: Arc<Mutex<PhoneManager>>,
    /// Last phone IP used by the unified control channel (port 8765).
    control_ip: Arc<Mutex<String>>,
    control_port: Arc<Mutex<u16>>,
}

#[tauri::command]
async fn get_tools(state: State<'_, AppState>) -> Result<ToolStatus, String> {
    Ok(state.manager.lock().await.check_tools().await)
}

#[tauri::command]
async fn discover_devices(state: State<'_, AppState>) -> Result<Vec<PhoneDevice>, String> {
    let mgr = state.manager.lock().await;
    mgr.discover_devices().await.map_err(|e| e.to_string())?;
    Ok(mgr.get_devices_cached().await)
}

#[tauri::command]
async fn get_devices(state: State<'_, AppState>) -> Result<Vec<PhoneDevice>, String> {
    Ok(state.manager.lock().await.get_devices_cached().await)
}

#[tauri::command]
async fn get_streams(state: State<'_, AppState>) -> Result<Vec<StreamStatus>, String> {
    Ok(state.manager.lock().await.get_streams().await)
}

#[tauri::command]
async fn start_stream(state: State<'_, AppState>, config: StreamConfig) -> Result<StreamStatus, String> {
    state.manager.lock().await.start_stream(config).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn stop_stream(state: State<'_, AppState>, stream_id: String) -> Result<(), String> {
    state.manager.lock().await.stop_stream(&stream_id).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn stop_all(state: State<'_, AppState>) -> Result<(), String> {
    state.manager.lock().await.stop_all().await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_connect(state: State<'_, AppState>, ip: String, port: u16) -> Result<String, String> {
    state.manager.lock().await.connect_adb_tcp(&ip, port).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_disconnect(state: State<'_, AppState>, id: String) -> Result<String, String> {
    state.manager.lock().await.disconnect_adb(&id).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_pair(state: State<'_, AppState>, ip: String, port: u16, code: String) -> Result<String, String> {
    state.manager.lock().await.adb_pair(&ip, port, &code).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_tcpip(state: State<'_, AppState>, device_id: String, port: u16) -> Result<String, String> {
    state.manager.lock().await.adb_tcpip(&device_id, port).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_push(state: State<'_, AppState>, device_id: String, local: String, remote: String) -> Result<String, String> {
    state.manager.lock().await.adb_push(&device_id, &local, &remote).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_pull(state: State<'_, AppState>, device_id: String, remote: String, local: String) -> Result<String, String> {
    state.manager.lock().await.adb_pull(&device_id, &remote, &local).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn kdeconnect_ping(state: State<'_, AppState>, device: String) -> Result<String, String> {
    state.manager.lock().await.kdeconnect_ping(&device).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn kdeconnect_share(state: State<'_, AppState>, device: String, path: String) -> Result<String, String> {
    state.manager.lock().await.kdeconnect_share(&device, &path).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn open_external(url: String) -> Result<(), String> {
    std::process::Command::new("cmd").args(["/C", "start", "", &url]).spawn().map_err(|e| e.to_string())?;
    Ok(())
}

// ---------------------------------------------------------------------------
// Unified control channel (TCP 8765). One generic command plus convenience
// wrappers so every catalog button maps to a real NDJSON message.
// ---------------------------------------------------------------------------

#[tauri::command]
async fn urt_set_target(state: State<'_, AppState>, ip: String, port: Option<u16>) -> Result<String, String> {
    *state.control_ip.lock().await = ip.clone();
    if let Some(p) = port {
        *state.control_port.lock().await = p;
    }
    Ok(format!("Target set to {}:{}", ip, port.unwrap_or(urt_client::DEFAULT_CONTROL_PORT)))
}

#[tauri::command]
async fn urt_call(
    state: State<'_, AppState>,
    msg_type: String,
    payload: Option<Value>,
    timeout_ms: Option<u64>,
) -> Result<Value, String> {
    let ip = state.control_ip.lock().await.clone();
    if ip.is_empty() {
        return Err("Set the phone IP in Settings / Device first.".to_string());
    }
    let port = *state.control_port.lock().await;
    let payload = payload.unwrap_or_else(|| json!({}));
    let timeout = timeout_ms.unwrap_or(5000);
    urt_client::call_data_with_timeout(&ip, port, &msg_type, payload, timeout)
        .await
        .map_err(|e| e.to_string())
}

#[tauri::command]
async fn urt_probe(ip: String, port: Option<u16>) -> Result<bool, String> {
    let p = port.unwrap_or(urt_client::DEFAULT_CONTROL_PORT);
    Ok(urt_client::probe(&ip, p).await.is_some())
}

#[tauri::command]
async fn urt_scan(state: State<'_, AppState>, subnet: String) -> Result<Vec<String>, String> {
    // subnet like "192.168.1" — probe .1..254 in parallel with short timeout.
    let port = *state.control_port.lock().await;
    let mut found = Vec::new();
    let mut tasks = Vec::new();
    for i in 1..=254u8 {
        let host = format!("{}.{}", subnet, i);
        let p = port;
        tasks.push(tokio::spawn(async move {
            match urt_client::probe(&host, p).await {
                Some(_) => Some(host),
                None => None,
            }
        }));
    }
    for task in tasks {
        if let Ok(Some(host)) = task.await {
            found.push(host);
        }
    }
    Ok(found)
}

#[tauri::command]
async fn urt_get_info(state: State<'_, AppState>) -> Result<Value, String> {
    let ip = state.control_ip.lock().await.clone();
    if ip.is_empty() {
        return Err("Set the phone IP first.".to_string());
    }
    let port = *state.control_port.lock().await;
    urt_client::get_info(&ip, port).await.map_err(|e| e.to_string())
}

/// Send a real Android key event via ADB (BACK/HOME/RECENTS/POWER/etc.).
#[tauri::command]
async fn adb_keyevent(state: State<'_, AppState>, device_id: String, key: String) -> Result<String, String> {
    let manager = state.manager.lock().await;
    manager.adb_keyevent(&device_id, &key).await.map_err(|e| e.to_string())
}

/// Capture the phone screen via ADB into a local PNG/JPEG file.
#[tauri::command]
async fn adb_screencap(state: State<'_, AppState>, device_id: String, path: String) -> Result<String, String> {
    let manager = state.manager.lock().await;
    manager.adb_screencap(&device_id, &path).await.map_err(|e| e.to_string())
}

#[tauri::command]
async fn adb_shell_list(state: State<'_, AppState>, device_id: String, path: String) -> Result<String, String> {
    let manager = state.manager.lock().await;
    manager.adb_shell_list(&device_id, &path).await.map_err(|e| e.to_string())
}

/// Send a real keyboard shortcut to the active Windows window (meeting deck).
#[tauri::command]
async fn desktop_shortcut(spec: String) -> Result<String, String> {
    desktop_input::send_shortcut(&spec).map_err(|e| e.to_string())
}

#[tauri::command]
async fn desktop_foreground_title() -> Result<String, String> {
    Ok(desktop_input::foreground_title())
}

#[tauri::command]
async fn desktop_focus_meeting() -> Result<String, String> {
    Ok(desktop_input::activate_meeting_window())
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    if let Err(e) = phone::ensure_tools() {
        eprintln!("Warning: could not extract bundled tools: {}", e);
    }
    let manager = Arc::new(Mutex::new(PhoneManager::new()));
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .manage(AppState {
            manager,
            control_ip: Arc::new(Mutex::new(String::new())),
            control_port: Arc::new(Mutex::new(urt_client::DEFAULT_CONTROL_PORT)),
        })
        .invoke_handler(tauri::generate_handler![
            get_tools,
            discover_devices,
            get_devices,
            get_streams,
            start_stream,
            stop_stream,
            stop_all,
            adb_connect,
            adb_disconnect,
            adb_pair,
            adb_tcpip,
            adb_push,
            adb_pull,
            kdeconnect_ping,
            kdeconnect_share,
            open_external,
            urt_set_target,
            urt_call,
            urt_probe,
            urt_scan,
            urt_get_info,
            adb_keyevent,
            adb_screencap,
            adb_shell_list,
            desktop_shortcut,
            desktop_foreground_title,
            desktop_focus_meeting
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
