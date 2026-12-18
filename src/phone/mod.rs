// Phone module - Device management, capabilities, streams

use anyhow::{Context, Result};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::process::Command;
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::sync::Mutex;
use uuid::Uuid;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum TransportType {
    USB,
    Wifi,
    Tcp,
}

impl std::fmt::Display for TransportType {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        match self {
            TransportType::USB => write!(f, "USB"),
            TransportType::Wifi => write!(f, "WiFi"),
            TransportType::Tcp => write!(f, "TCP"),
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq, Hash)]
pub enum Capability {
    Camera,
    Microphone,
    Screen,
    FileTransfer,
    Clipboard,
    Notifications,
    Sms,
    Battery,
    KdeConnect,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PhoneDevice {
    pub id: String,
    pub name: String,
    pub model: String,
    pub ip: String,
    pub port: u16,
    pub transport: TransportType,
    pub capabilities: Vec<Capability>,
    pub last_seen: u64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamConfig {
    pub device_id: String,
    pub capability: Capability,
    pub resolution: Option<String>,
    pub fps: Option<u32>,
    pub bitrate: Option<u32>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamStatus {
    pub stream_id: String,
    pub device_id: String,
    pub capability: Capability,
    pub status: StreamState,
    pub url: Option<String>,
    pub error: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum StreamState {
    Starting,
    Running,
    Stopped,
    Error,
}

pub struct PhoneManager {
    devices: Arc<Mutex<HashMap<String, PhoneDevice>>>,
    active_streams: Arc<Mutex<HashMap<String, StreamStatus>>>,
    kdeconnect_process: Arc<Mutex<Option<tokio::process::Child>>>,
    scrcpy_process: Arc<Mutex<Option<tokio::process::Child>>>,
}

impl PhoneManager {
    pub fn new() -> Self {
        Self {
            devices: Arc::new(Mutex::new(HashMap::new())),
            active_streams: Arc::new(Mutex::new(HashMap::new())),
            kdeconnect_process: Arc::new(Mutex::new(None)),
            scrcpy_process: Arc::new(Mutex::new(None)),
        }
    }

    pub async fn discover_devices(&self) -> Result<Vec<PhoneDevice>> {
        let mut devices = Vec::new();
        
        // 1. ADB devices (USB)
        if let Ok(adb_devices) = self.list_adb_devices().await {
            devices.extend(adb_devices);
        }

        // 2. mDNS discovery (KDE Connect, scrcpy TCP) - simplified for now
        // mDNS discovery would require proper mdns crate usage
        
        // Update cache
        let mut cache = self.devices.lock().await;
        for d in &devices {
            cache.insert(d.id.clone(), d.clone());
        }

        Ok(devices)
    }

    pub async fn get_devices(&self) -> Vec<PhoneDevice> {
        self.devices.lock().await.values().cloned().collect()
    }

    pub async fn start_stream(&self, config: StreamConfig) -> Result<StreamStatus> {
        let stream_id = Uuid::new_v4().to_string();
        let status = StreamStatus {
            stream_id: stream_id.clone(),
            device_id: config.device_id.clone(),
            capability: config.capability.clone(),
            status: StreamState::Starting,
            url: None,
            error: None,
        };

        self.active_streams.lock().await.insert(stream_id.clone(), status.clone());

        let result = match config.capability {
            Capability::Camera => self.start_camera_stream(&config).await,
            Capability::Microphone => self.start_mic_stream(&config).await,
            Capability::Screen => self.start_scrcpy_stream(&config).await,
            Capability::KdeConnect => self.start_kdeconnect().await,
            _ => Err(anyhow::anyhow!("Unsupported capability")),
        };

        let mut final_status = status;
        match result {
            Ok(url) => {
                final_status.status = StreamState::Running;
                final_status.url = Some(url);
            }
            Err(e) => {
                final_status.status = StreamState::Error;
                final_status.error = Some(e.to_string());
            }
        }

        self.active_streams.lock().await.insert(stream_id, final_status.clone());
        Ok(final_status)
    }

    pub async fn stop_stream(&self, stream_id: &str) -> Result<()> {
        self.active_streams.lock().await.remove(stream_id);
        Ok(())
    }

    pub async fn get_streams(&self) -> Vec<StreamStatus> {
        self.active_streams.lock().await.values().cloned().collect()
    }

    pub async fn get_devices_cached(&self) -> Vec<PhoneDevice> {
        self.devices.lock().await.values().cloned().collect()
    }

    // Synchronous wrappers for UI thread
    pub fn get_streams_sync(&self) -> Vec<StreamStatus> {
        futures::executor::block_on(self.get_streams())
    }

    pub fn get_devices_cached_sync(&self) -> Vec<PhoneDevice> {
        futures::executor::block_on(self.get_devices_cached())
    }

    pub fn get_devices_sync(&self) -> Vec<PhoneDevice> {
        futures::executor::block_on(self.get_devices())
    }

    pub fn discover_devices_sync(&self) -> Result<Vec<PhoneDevice>> {
        futures::executor::block_on(self.discover_devices())
    }

    async fn list_adb_devices(&self) -> Result<Vec<PhoneDevice>> {
        let output = Command::new("adb")
            .args(["devices", "-l"])
            .output()
            .await?;
        let stdout = String::from_utf8_lossy(&output.stdout);
        
        let mut devices = Vec::new();
        for line in stdout.lines().skip(1) {
            let parts: Vec<&str> = line.split_whitespace().collect();
            if parts.len() >= 2 && parts[1] == "device" {
                let serial = parts[0];
                // Get model name
                let model_output = Command::new("adb")
                    .args(["-s", serial, "shell", "getprop", "ro.product.model"])
                    .output()
                    .await?;
                let model = String::from_utf8_lossy(&model_output.stdout).trim().to_string();
                
                devices.push(PhoneDevice {
                    id: serial.to_string(),
                    name: model.clone(),
                    model,
                    ip: "usb".to_string(),
                    port: 5555,
                    transport: TransportType::USB,
                    capabilities: vec![
                        Capability::Camera, 
                        Capability::Microphone, 
                        Capability::Screen, 
                        Capability::FileTransfer,
                        Capability::KdeConnect,
                    ],
                    last_seen: SystemTime::now().duration_since(UNIX_EPOCH).unwrap().as_secs(),
                });
            }
        }
        Ok(devices)
    }

    async fn start_camera_stream(&self, _config: &StreamConfig) -> Result<String> {
        // Placeholder - would implement WebRTC camera streaming
        Ok("webrtc://camera/stream".to_string())
    }

    async fn start_mic_stream(&self, _config: &StreamConfig) -> Result<String> {
        // Placeholder - would implement WebRTC audio streaming
        Ok("webrtc://mic/stream".to_string())
    }

    async fn start_scrcpy_stream(&self, config: &StreamConfig) -> Result<String> {
        let device_id = &config.device_id;
        let resolution = config.resolution.as_deref().unwrap_or("1920x1080");
        let bitrate = config.bitrate.unwrap_or(8000);
        let fps = config.fps.unwrap_or(30);
        
        // Check if scrcpy is available
        let scrcpy_check = Command::new("scrcpy").arg("--version").output().await;
        if scrcpy_check.is_err() {
            return Err(anyhow::anyhow!("scrcpy not installed. Download from https://github.com/Genymobile/scrcpy/releases"));
        }
        
        let mut cmd = Command::new("scrcpy");
        cmd.arg("-s").arg(device_id)
           .arg("--max-size").arg(resolution.split('x').next().unwrap_or("1920"))
           .arg("--bit-rate").arg(&format!("{}M", bitrate / 1000))
           .arg("--max-fps").arg(&fps.to_string())
           .arg("--no-audio")
           .arg("--window-title").arg(&format!("URT - {}", device_id))
           .arg("--stay-awake")
           .arg("--show-touches");
        
        let child = tokio::process::Command::from(cmd)
            .kill_on_drop(true)
            .spawn()?;
        
        // Store process
        *self.scrcpy_process.lock().await = Some(child);
        
        Ok(format!("scrcpy://{}", device_id))
    }

    async fn start_kdeconnect(&self) -> Result<String> {
        // Check if kdeconnectd is available
        let kdeconnect_check = Command::new("kdeconnectd").arg("--version").output().await;
        if kdeconnect_check.is_err() {
            return Err(anyhow::anyhow!("KDE Connect not installed. Install from https://kdeconnect.kde.org/"));
        }
        
        let child = tokio::process::Command::new("kdeconnectd")
            .arg("--daemon")
            .kill_on_drop(true)
            .spawn()?;
        
        *self.kdeconnect_process.lock().await = Some(child);
        
        Ok("kdeconnect://daemon".to_string())
    }

    pub async fn stop_scrcpy(&self) -> Result<()> {
        if let Some(mut child) = self.scrcpy_process.lock().await.take() {
            child.kill().await?;
        }
        Ok(())
    }

    pub async fn stop_kdeconnect(&self) -> Result<()> {
        if let Some(mut child) = self.kdeconnect_process.lock().await.take() {
            child.kill().await?;
        }
        Ok(())
    }
}