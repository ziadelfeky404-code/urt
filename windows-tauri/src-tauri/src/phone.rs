// Phone module - Device management, capabilities, streams

use anyhow::{anyhow, Context, Result};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::{SystemTime, UNIX_EPOCH};
use tokio::process::Command;
use tokio::sync::Mutex;
use uuid::Uuid;
use std::env;

// ---------------------------------------------------------------------------
// Bundled open-source tools (ADB + scrcpy). They are embedded into the EXE and
// extracted to %LOCALAPPDATA%\URT-PhoneTools\tools on first run, so the app
// works immediately after download with no extra installation.
// ---------------------------------------------------------------------------
static TOOL_FILES: &[(&str, &[u8])] = &[
    ("adb.exe", include_bytes!("../tools/adb.exe")),
    ("AdbWinApi.dll", include_bytes!("../tools/AdbWinApi.dll")),
    ("AdbWinUsbApi.dll", include_bytes!("../tools/AdbWinUsbApi.dll")),
    ("scrcpy.exe", include_bytes!("../tools/scrcpy.exe")),
    ("scrcpy-server", include_bytes!("../tools/scrcpy-server")),
    ("SDL3.dll", include_bytes!("../tools/SDL3.dll")),
    ("avcodec-63.dll", include_bytes!("../tools/avcodec-63.dll")),
    ("avformat-63.dll", include_bytes!("../tools/avformat-63.dll")),
    ("avutil-61.dll", include_bytes!("../tools/avutil-61.dll")),
    ("swresample-7.dll", include_bytes!("../tools/swresample-7.dll")),
    ("libusb-1.0.dll", include_bytes!("../tools/libusb-1.0.dll")),
];

pub fn tools_dir() -> PathBuf {
    let base = env::var("LOCALAPPDATA")
        .map(PathBuf::from)
        .unwrap_or_else(|_| env::temp_dir());
    base.join("URT-PhoneTools").join("tools")
}

pub fn ensure_tools() -> Result<PathBuf> {
    let dir = tools_dir();
    std::fs::create_dir_all(&dir).context("Cannot create tools directory")?;
    for (name, data) in TOOL_FILES {
        let path = dir.join(name);
        let outdated = std::fs::metadata(&path)
            .map(|m| m.len() != data.len() as u64)
            .unwrap_or(true);
        if outdated {
            std::fs::write(&path, data)
                .with_context(|| format!("Cannot write bundled tool {}", name))?;
        }
    }
    Ok(dir)
}

fn tool_path(name: &str) -> String {
    let file = if name == "scrcpy-server" || name.ends_with(".dll") {
        name.to_string()
    } else if cfg!(windows) {
        format!("{}.exe", name)
    } else {
        name.to_string()
    };

    let bundled = tools_dir().join(&file);
    if bundled.exists() {
        return bundled.to_string_lossy().to_string();
    }
    if let Ok(exe) = env::current_exe() {
        if let Some(parent) = exe.parent() {
            let local = parent.join("tools").join(&file);
            if local.exists() {
                return local.to_string_lossy().to_string();
            }
            let beside = parent.join(&file);
            if beside.exists() {
                return beside.to_string_lossy().to_string();
            }
        }
    }
    name.to_string()
}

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
    pub status: String,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamConfig {
    pub device_id: String,
    pub capability: Capability,
    pub resolution: Option<String>,
    pub fps: Option<u32>,
    pub bitrate: Option<u32>,
    // scrcpy extras
    pub audio: bool,
    pub no_control: bool,
    pub stay_awake: bool,
    pub turn_screen_off: bool,
    pub always_on_top: bool,
    pub fullscreen: bool,
    pub show_touches: bool,
    pub record_path: Option<String>,
    // DroidCam/WO Mic style
    pub remote_ip: Option<String>,
    pub remote_port: Option<u16>,
}

impl Default for StreamConfig {
    fn default() -> Self {
        Self {
            device_id: String::new(),
            capability: Capability::Screen,
            resolution: Some("1280x720".to_string()),
            fps: Some(30),
            bitrate: Some(8000),
            audio: false,
            no_control: false,
            stay_awake: true,
            turn_screen_off: false,
            always_on_top: false,
            fullscreen: false,
            show_touches: true,
            record_path: None,
            remote_ip: None,
            remote_port: None,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct StreamStatus {
    pub stream_id: String,
    pub device_id: String,
    pub capability: Capability,
    pub status: StreamState,
    pub url: Option<String>,
    pub error: Option<String>,
    pub details: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
pub enum StreamState {
    Starting,
    Running,
    Stopped,
    Error,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct ToolStatus {
    pub adb: bool,
    pub scrcpy: bool,
    pub kdeconnect_cli: bool,
    pub kdeconnectd: bool,
}

pub struct PhoneManager {
    devices: Arc<Mutex<HashMap<String, PhoneDevice>>>,
    active_streams: Arc<Mutex<HashMap<String, StreamStatus>>>,
    stream_processes: Arc<Mutex<HashMap<String, tokio::process::Child>>>,
    kdeconnect_process: Arc<Mutex<Option<tokio::process::Child>>>,
}

impl PhoneManager {
    pub fn new() -> Self {
        Self {
            devices: Arc::new(Mutex::new(HashMap::new())),
            active_streams: Arc::new(Mutex::new(HashMap::new())),
            stream_processes: Arc::new(Mutex::new(HashMap::new())),
            kdeconnect_process: Arc::new(Mutex::new(None)),
        }
    }

    pub async fn discover_devices(&self) -> Result<Vec<PhoneDevice>> {
        let mut devices = Vec::new();

        if let Ok(adb_devices) = self.list_adb_devices().await {
            devices.extend(adb_devices);
        }

        if let Ok(kde_devices) = self.list_kdeconnect_devices().await {
            for kd in kde_devices {
                if !devices.iter().any(|d| d.id == kd.id || d.name == kd.name) {
                    devices.push(kd);
                }
            }
        }

        let mut cache = self.devices.lock().await;
        cache.clear();
        for d in &devices {
            cache.insert(d.id.clone(), d.clone());
        }

        Ok(devices)
    }

    pub async fn get_devices(&self) -> Vec<PhoneDevice> {
        self.devices.lock().await.values().cloned().collect()
    }

    pub async fn get_devices_cached(&self) -> Vec<PhoneDevice> {
        self.devices.lock().await.values().cloned().collect()
    }

    pub fn get_devices_cached_sync(&self) -> Vec<PhoneDevice> {
        futures::executor::block_on(self.get_devices_cached())
    }

    pub fn discover_devices_sync(&self) -> Result<Vec<PhoneDevice>> {
        futures::executor::block_on(self.discover_devices())
    }

    pub fn get_streams_sync(&self) -> Vec<StreamStatus> {
        futures::executor::block_on(self.get_streams())
    }

    pub async fn get_streams(&self) -> Vec<StreamStatus> {
        self.active_streams.lock().await.values().cloned().collect()
    }

    pub async fn start_stream(&self, config: StreamConfig) -> Result<StreamStatus> {
        let stream_id = Uuid::new_v4().to_string();
        let mut status = StreamStatus {
            stream_id: stream_id.clone(),
            device_id: config.device_id.clone(),
            capability: config.capability.clone(),
            status: StreamState::Starting,
            url: None,
            error: None,
            details: None,
        };

        self.active_streams
            .lock()
            .await
            .insert(stream_id.clone(), status.clone());

        let result = match config.capability {
            Capability::Camera => self.start_camera_stream(&config).await,
            Capability::Microphone => self.start_mic_stream(&config).await,
            Capability::Screen => self.start_scrcpy_stream(&config, &stream_id).await,
            Capability::KdeConnect => self.start_kdeconnect(&stream_id).await,
            Capability::FileTransfer => Err(anyhow!("Use file transfer actions from UI")),
            _ => Err(anyhow!("Unsupported capability")),
        };

        match result {
            Ok((url, details)) => {
                status.status = StreamState::Running;
                status.url = Some(url);
                status.details = details;
            }
            Err(e) => {
                status.status = StreamState::Error;
                status.error = Some(e.to_string());
            }
        }

        self.active_streams
            .lock()
            .await
            .insert(stream_id, status.clone());
        Ok(status)
    }

    pub async fn stop_stream(&self, stream_id: &str) -> Result<()> {
        if let Some(mut child) = self.stream_processes.lock().await.remove(stream_id) {
            let _ = child.kill().await;
        }
        self.active_streams.lock().await.remove(stream_id);
        Ok(())
    }

    pub async fn stop_all(&self) -> Result<()> {
        let ids: Vec<String> = self
            .stream_processes
            .lock()
            .await
            .keys()
            .cloned()
            .collect();
        for id in ids {
            let _ = self.stop_stream(&id).await;
        }
        if let Some(mut child) = self.kdeconnect_process.lock().await.take() {
            let _ = child.kill().await;
        }
        Ok(())
    }

    pub async fn check_tools(&self) -> ToolStatus {
        ToolStatus {
            adb: Command::new(tool_path("adb")).arg("version").output().await.is_ok(),
            scrcpy: Command::new(tool_path("scrcpy"))
                .arg("--version")
                .output()
                .await
                .is_ok(),
            kdeconnect_cli: Command::new(tool_path("kdeconnect-cli"))
                .arg("--version")
                .output()
                .await
                .is_ok(),
            kdeconnectd: Command::new(tool_path("kdeconnectd"))
                .arg("--version")
                .output()
                .await
                .is_ok(),
        }
    }

    pub fn check_tools_sync(&self) -> ToolStatus {
        futures::executor::block_on(self.check_tools())
    }

    async fn list_adb_devices(&self) -> Result<Vec<PhoneDevice>> {
        let output = Command::new(tool_path("adb"))
            .args(["devices", "-l"])
            .output()
            .await
            .context("Bundled ADB could not be started. Try running the app as administrator.")?;
        let stdout = String::from_utf8_lossy(&output.stdout);

        let mut devices = Vec::new();
        for line in stdout.lines().skip(1) {
            let line = line.trim();
            if line.is_empty() {
                continue;
            }
            let parts: Vec<&str> = line.split_whitespace().collect();
            if parts.len() < 2 {
                continue;
            }
            let serial = parts[0].to_string();
            let state = parts[1].to_string();
            if state != "device" && state != "unauthorized" && state != "offline" {
                continue;
            }

            let mut model = serial.clone();
            let mut product = String::new();
            for p in &parts[2..] {
                if let Some(v) = p.strip_prefix("model:") {
                    model = v.replace('_', " ");
                }
                if let Some(v) = p.strip_prefix("product:") {
                    product = v.to_string();
                }
            }
            if model == serial {
                if let Ok(model_output) = Command::new(tool_path("adb"))
                    .args(["-s", &serial, "shell", "getprop", "ro.product.model"])
                    .output()
                    .await
                {
                    let m = String::from_utf8_lossy(&model_output.stdout)
                        .trim()
                        .to_string();
                    if !m.is_empty() {
                        model = m;
                    }
                }
            }

            let transport = if serial.contains(':')
                || serial.starts_with("192.168.")
                || serial.starts_with("10.")
                || serial.starts_with("100.")
            {
                TransportType::Wifi
            } else {
                TransportType::USB
            };
            let (ip, port) = parse_ip_port(&serial);

            devices.push(PhoneDevice {
                id: serial.clone(),
                name: if product.is_empty() {
                    model.clone()
                } else {
                    format!("{} ({})", model, product)
                },
                model,
                ip,
                port,
                transport,
                capabilities: vec![
                    Capability::Camera,
                    Capability::Microphone,
                    Capability::Screen,
                    Capability::FileTransfer,
                    Capability::Clipboard,
                    Capability::Notifications,
                    Capability::KdeConnect,
                ],
                last_seen: now_ts(),
                status: state,
            });
        }
        Ok(devices)
    }

    async fn list_kdeconnect_devices(&self) -> Result<Vec<PhoneDevice>> {
        let output = Command::new(tool_path("kdeconnect-cli"))
            .args(["-l", "--name-only"])
            .output()
            .await
            .context("kdeconnect-cli not available")?;
        let stdout = String::from_utf8_lossy(&output.stdout);
        let mut devices = Vec::new();
        for line in stdout.lines() {
            let line = line.trim();
            if line.is_empty() {
                continue;
            }
            devices.push(PhoneDevice {
                id: format!("kde:{}", line),
                name: line.to_string(),
                model: "KDE Connect".to_string(),
                ip: "lan".to_string(),
                port: 1716,
                transport: TransportType::Wifi,
                capabilities: vec![
                    Capability::KdeConnect,
                    Capability::FileTransfer,
                    Capability::Clipboard,
                    Capability::Notifications,
                ],
                last_seen: now_ts(),
                status: "paired/known".to_string(),
            });
        }
        Ok(devices)
    }

    pub async fn connect_adb_tcp(&self, ip: &str, port: u16) -> Result<String> {
        let target = format!("{}:{}", ip.trim(), port);
        let output = Command::new(tool_path("adb")).args(["connect", &target]).output().await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        Ok(out.trim().to_string())
    }

    pub async fn disconnect_adb(&self, id: &str) -> Result<String> {
        let output = Command::new(tool_path("adb")).args(["disconnect", id]).output().await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        Ok(out.trim().to_string())
    }

    pub async fn adb_pair(&self, ip: &str, port: u16, code: &str) -> Result<String> {
        let target = format!("{}:{}", ip.trim(), port);
        let output = Command::new(tool_path("adb"))
            .args(["pair", &target, code.trim()])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        Ok(out.trim().to_string())
    }

    pub async fn adb_tcpip(&self, device_id: &str, port: u16) -> Result<String> {
        let output = Command::new(tool_path("adb"))
            .args(["-s", device_id, "tcpip", &port.to_string()])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        Ok(out.trim().to_string())
    }

    pub async fn adb_push(&self, device_id: &str, local: &str, remote: &str) -> Result<String> {
        let output = Command::new(tool_path("adb"))
            .args(["-s", device_id, "push", local, remote])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out));
        }
        Ok(out.trim().to_string())
    }

    pub async fn adb_pull(&self, device_id: &str, remote: &str, local: &str) -> Result<String> {
        let output = Command::new(tool_path("adb"))
            .args(["-s", device_id, "pull", remote, local])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out));
        }
        Ok(out.trim().to_string())
    }

    /// List files on the phone via `adb shell ls`.
    pub async fn adb_shell_list(&self, device_id: &str, path: &str) -> Result<String> {
        let output = Command::new(tool_path("adb"))
            .args(["-s", device_id, "shell", "ls", "-la", path])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out.trim().to_string()));
        }
        Ok(out.trim().to_string())
    }

    /// Send a real Android key event via `adb shell input keyevent`.
    /// Accepts numeric codes or names (BACK, HOME, APP_SWITCH, POWER, ...).
    pub async fn adb_keyevent(&self, device_id: &str, key: &str) -> Result<String> {
        let output = Command::new(tool_path("adb"))
            .args(["-s", device_id, "shell", "input", "keyevent", key])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out.trim().to_string()));
        }
        Ok(out.trim().to_string())
    }

    /// Capture the phone screen with `adb exec-out screencap -p` into a local file.
    pub async fn adb_screencap(&self, device_id: &str, path: &str) -> Result<String> {
        let mut child = Command::new(tool_path("adb"))
            .args(["-s", device_id, "exec-out", "screencap", "-p"])
            .stdout(std::process::Stdio::piped())
            .spawn()?;
        let mut file = tokio::fs::File::create(path).await
            .with_context(|| format!("Cannot create screenshot file {}", path))?;
        if let Some(mut stdout) = child.stdout.take() {
            tokio::io::copy(&mut stdout, &mut file).await?;
        }
        let status = child.wait().await?;
        if !status.success() {
            return Err(anyhow!("screencap failed on device {}", device_id));
        }
        Ok(path.to_string())
    }

    pub async fn kdeconnect_ping(&self, device: &str) -> Result<String> {
        let name = device.strip_prefix("kde:").unwrap_or(device);
        let output = Command::new(tool_path("kdeconnect-cli"))
            .args(["--name", name, "--ping"])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if output.status.success() {
            return Ok(out.trim().to_string());
        }
        let output = Command::new(tool_path("kdeconnect-cli"))
            .args(["--device", device, "--ping"])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out));
        }
        Ok(out.trim().to_string())
    }

    pub async fn kdeconnect_share(&self, device: &str, path: &str) -> Result<String> {
        let name = device.strip_prefix("kde:").unwrap_or(device);
        let output = Command::new(tool_path("kdeconnect-cli"))
            .args(["--name", name, "--share", path])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if output.status.success() {
            return Ok(out.trim().to_string());
        }
        let output = Command::new(tool_path("kdeconnect-cli"))
            .args(["--device", device, "--share", path])
            .output()
            .await?;
        let out = format!(
            "{}{}",
            String::from_utf8_lossy(&output.stdout),
            String::from_utf8_lossy(&output.stderr)
        );
        if !output.status.success() {
            return Err(anyhow!(out));
        }
        Ok(out.trim().to_string())
    }

    pub async fn open_url(&self, url: &str) -> Result<()> {
        Command::new("cmd").args(["/C", "start", "", url]).spawn()?;
        Ok(())
    }

    async fn start_camera_stream(&self, config: &StreamConfig) -> Result<(String, Option<String>)> {
        // DroidCam / IP Webcam style: open MJPEG/video endpoint in browser/VLC.
        let ip = config.remote_ip.clone().unwrap_or_default();
        let port = config.remote_port.unwrap_or(4747);
        if ip.trim().is_empty() {
            return Ok((
                "camera://configure".to_string(),
                Some("أدخل IP الهاتف ومنفذ DroidCam/IP Webcam (مثال 4747) ثم Start. يمكن أيضًا استخدام scrcpy لعرض الشاشة/الكاميرا حسب الإعداد.".to_string()),
            ));
        }
        let url = format!("http://{}:{}/video", ip.trim(), port);
        let _ = self.open_url(&url).await;
        Ok((url, Some("تم فتح بث الكاميرا. تأكد أن تطبيق DroidCam/IP Webcam يعمل على الهاتف.".to_string())))
    }

    async fn start_mic_stream(&self, config: &StreamConfig) -> Result<(String, Option<String>)> {
        // WO Mic style: best-effort helper (open client or audio URL)
        let ip = config.remote_ip.clone().unwrap_or_default();
        let port = config.remote_port.unwrap_or(8123);
        if ip.trim().is_empty() {
            // Try WO Mic client default install path
            let _ = Command::new("cmd")
                .args(["/C", "start", "", "C:\\Program Files\\WO Mic\\WOMicClient.exe"])
                .spawn();
            return Ok((
                "mic://configure".to_string(),
                Some("لم يتم تحديد IP. إذا كان WO Mic مثبتًا سيفتح الآن. اختر Transport (USB/WiFi/Bluetooth) ثم Connect. بديل: أدخل IP/Port لمصدر صوت HTTP.".to_string()),
            ));
        }
        let url = format!("http://{}:{}/audio.wav", ip.trim(), port);
        let _ = self.open_url(&url).await;
        Ok((url, Some("تم فتح مصدر الصوت. لأفضلLatency وجودة استخدم WO Mic Client + Driver على Windows.".to_string())))
    }

    async fn start_scrcpy_stream(
        &self,
        config: &StreamConfig,
        stream_id: &str,
    ) -> Result<(String, Option<String>)> {
        let device_id = &config.device_id;
        if device_id.trim().is_empty() {
            return Err(anyhow!("No device selected"));
        }
        let max_size = config
            .resolution
            .as_deref()
            .unwrap_or("1280")
            .split('x')
            .next()
            .unwrap_or("1280");
        let bitrate = config.bitrate.unwrap_or(8000);
        let fps = config.fps.unwrap_or(30);

        let scrcpy_check = Command::new(tool_path("scrcpy")).arg("--version").output().await;
        if scrcpy_check.is_err() {
            return Err(anyhow!(
                "Bundled scrcpy could not be started. Check that no antivirus is blocking URT-PhoneTools\\tools."
            ));
        }

        let mut cmd = tokio::process::Command::new(tool_path("scrcpy"));
        cmd.arg("-s")
            .arg(device_id)
            .arg("--max-size")
            .arg(max_size)
            .arg("--video-bit-rate")
            .arg(format!("{}K", bitrate.max(500)))
            .arg("--max-fps")
            .arg(fps.to_string())
            .arg("--window-title")
            .arg(format!("URT Screen - {}", device_id));

        // scrcpy 2+ audio can be enabled; keep optional
        if !config.audio {
            cmd.arg("--no-audio");
        }
        if config.no_control {
            cmd.arg("--no-control");
        }
        if config.stay_awake {
            cmd.arg("--stay-awake");
        }
        if config.turn_screen_off {
            cmd.arg("--turn-screen-off");
        }
        if config.always_on_top {
            cmd.arg("--always-on-top");
        }
        if config.fullscreen {
            cmd.arg("--fullscreen");
        }
        if config.show_touches {
            cmd.arg("--show-touches");
        }
        if let Some(rec) = &config.record_path {
            if !rec.trim().is_empty() {
                // ensure parent exists best-effort
                if let Some(parent) = PathBuf::from(rec).parent() {
                    let _ = std::fs::create_dir_all(parent);
                }
                cmd.arg("--record").arg(rec.trim());
            }
        }

        let child = cmd
            .kill_on_drop(true)
            .spawn()
            .context("Failed to start scrcpy")?;
        self.stream_processes
            .lock()
            .await
            .insert(stream_id.to_string(), child);
        Ok((
            format!("scrcpy://{}", device_id),
            Some(format!(
                "scrcpy started ({}fps, {}kbps, max {})",
                fps, bitrate, max_size
            )),
        ))
    }

    async fn start_kdeconnect(&self, _stream_id: &str) -> Result<(String, Option<String>)> {
        let cli = Command::new(tool_path("kdeconnect-cli")).arg("--version").output().await;
        if cli.is_err() {
            return Err(anyhow!(
                "KDE Connect not installed. Install from https://kdeconnect.kde.org/"
            ));
        }

        // Try to start daemon/app best-effort (may already be running)
        let mut started = false;
        for candidate in ["kdeconnect-app", "kdeconnect-indicator", "kdeconnectd"] {
            if let Ok(child) = tokio::process::Command::new(tool_path(candidate))
                .kill_on_drop(true)
                .spawn()
            {
                *self.kdeconnect_process.lock().await = Some(child);
                started = true;
                break;
            }
        }

        let msg = if started {
            "KDE Connect process started. Pair your phone from KDE Connect app."
        } else {
            "KDE Connect CLI detected. افتح KDE Connect على الهاتف/الكمبيوتر وأكمل المزاوجة."
        };
        Ok(("kdeconnect://devices".to_string(), Some(msg.to_string())))
    }
}

fn now_ts() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

fn parse_ip_port(id: &str) -> (String, u16) {
    if let Some((ip, port)) = id.rsplit_once(':') {
        if let Ok(p) = port.parse::<u16>() {
            return (ip.to_string(), p);
        }
    }
    ("usb".to_string(), 5555)
}
