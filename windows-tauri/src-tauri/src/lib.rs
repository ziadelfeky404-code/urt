mod phone;

use phone::{Capability, PhoneDevice, PhoneManager, StreamConfig, StreamStatus, ToolStatus};
use std::sync::Arc;
use tauri::State;
use tokio::sync::Mutex;

struct AppState {
    manager: Arc<Mutex<PhoneManager>>,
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

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    if let Err(e) = phone::ensure_tools() {
        eprintln!("Warning: could not extract bundled tools: {}", e);
    }
    let manager = Arc::new(Mutex::new(PhoneManager::new()));
    tauri::Builder::default()
        .plugin(tauri_plugin_opener::init())
        .manage(AppState { manager })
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
            open_external
        ])
        .run(tauri::generate_context!())
        .expect("error while running tauri application");
}
