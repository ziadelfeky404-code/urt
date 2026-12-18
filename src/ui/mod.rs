// UI module - egui based interface

use crate::phone::{Capability, PhoneDevice, PhoneManager, StreamConfig, StreamState, StreamStatus, ToolStatus};
use eframe::egui;
use std::sync::Arc;
use std::time::Instant;
use tokio::sync::mpsc;

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Tab {
    Dashboard,
    Screen,
    Camera,
    Mic,
    KdeConnect,
    Files,
    Settings,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Theme {
    Light,
    Dark,
}

#[derive(Debug, Clone)]
pub enum AppEvent {
    DevicesUpdated,
    StreamsUpdated(Vec<StreamStatus>),
}

pub struct PhoneToolsApp {
    phone_manager: Arc<tokio::sync::Mutex<PhoneManager>>,
    _event_tx: mpsc::UnboundedSender<AppEvent>,

    tab: Tab,
    theme: Theme,
    selected_device: Option<String>,
    devices: Vec<PhoneDevice>,
    streams: Vec<StreamStatus>,
    tools: ToolStatus,
    last_refresh: Instant,
    status_line: String,
    log_lines: Vec<String>,

    // ADB / network
    adb_ip: String,
    adb_port: String,
    adb_pair_port: String,
    adb_pair_code: String,
    tcpip_port: String,

    // screen (scrcpy)
    resolution: String,
    fps: u32,
    bitrate_kbps: u32,
    audio_enabled: bool,
    no_control: bool,
    stay_awake: bool,
    turn_screen_off: bool,
    always_on_top: bool,
    fullscreen: bool,
    show_touches: bool,
    record_path: String,

    // camera/mic
    remote_ip: String,
    camera_port: String,
    mic_port: String,

    // file transfer
    local_path: String,
    remote_path: String,
}

impl PhoneToolsApp {
    pub fn new(
        phone_manager: Arc<tokio::sync::Mutex<PhoneManager>>,
        event_tx: mpsc::UnboundedSender<AppEvent>,
    ) -> Self {
        Self {
            phone_manager,
            _event_tx: event_tx,
            tab: Tab::Dashboard,
            theme: Theme::Dark,
            selected_device: None,
            devices: Vec::new(),
            streams: Vec::new(),
            tools: ToolStatus::default(),
            last_refresh: Instant::now(),
            status_line: "Ready. Connect phone by USB and enable USB debugging, then click Refresh.".to_string(),
            log_lines: vec!["URT Phone Tools started.".to_string()],

            adb_ip: String::new(),
            adb_port: "5555".to_string(),
            adb_pair_port: "37123".to_string(),
            adb_pair_code: String::new(),
            tcpip_port: "5555".to_string(),

            resolution: "1280".to_string(),
            fps: 30,
            bitrate_kbps: 8000,
            audio_enabled: false,
            no_control: false,
            stay_awake: true,
            turn_screen_off: false,
            always_on_top: false,
            fullscreen: false,
            show_touches: true,
            record_path: String::new(),

            remote_ip: String::new(),
            camera_port: "4747".to_string(),
            mic_port: "8123".to_string(),

            local_path: String::new(),
            remote_path: "/sdcard/Download/".to_string(),
        }
    }

    pub fn initialize(&mut self, cc: &eframe::CreationContext<'_>) {
        self.apply_theme(&cc.egui_ctx);
        self.refresh_tools();
        self.refresh_devices();
        self.refresh_streams();
    }

    fn log(&mut self, msg: impl Into<String>) {
        let m = msg.into();
        self.status_line = m.clone();
        self.log_lines.push(m);
        if self.log_lines.len() > 200 {
            let drain = self.log_lines.len() - 200;
            self.log_lines.drain(0..drain);
        }
    }

    fn apply_theme(&self, ctx: &egui::Context) {
        match self.theme {
            Theme::Dark => ctx.set_visuals(egui::Visuals::dark()),
            Theme::Light => ctx.set_visuals(egui::Visuals::light()),
        }
    }

    fn refresh_tools(&mut self) {
        let mgr = self.phone_manager.clone();
        self.tools = futures::executor::block_on(async move { mgr.lock().await.check_tools().await });
    }

    fn refresh_devices(&mut self) {
        let mgr = self.phone_manager.clone();
        self.devices = futures::executor::block_on(async move {
            let m = mgr.lock().await;
            let _ = m.discover_devices().await;
            m.get_devices_cached().await
        });
        if self.selected_device.is_none() {
            self.selected_device = self.devices.first().map(|d| d.id.clone());
        } else if let Some(sel) = &self.selected_device {
            if !self.devices.iter().any(|d| &d.id == sel) {
                self.selected_device = self.devices.first().map(|d| d.id.clone());
            }
        }
        self.last_refresh = Instant::now();
        self.log(format!("Found {} device(s).", self.devices.len()));
    }

    fn refresh_streams(&mut self) {
        let mgr = self.phone_manager.clone();
        self.streams = futures::executor::block_on(async move { mgr.lock().await.get_streams().await });
    }

    fn selected_device_obj(&self) -> Option<&PhoneDevice> {
        let id = self.selected_device.as_ref()?;
        self.devices.iter().find(|d| &d.id == id)
    }

    fn ensure_device(&mut self) -> Option<String> {
        if let Some(id) = self.selected_device.clone() {
            return Some(id);
        }
        self.log("Select a device first (USB or WiFi ADB).");
        None
    }

    fn start_screen(&mut self) {
        let Some(device_id) = self.ensure_device() else { return; };
        let config = StreamConfig {
            device_id,
            capability: Capability::Screen,
            resolution: Some(self.resolution.clone()),
            fps: Some(self.fps),
            bitrate: Some(self.bitrate_kbps),
            audio: self.audio_enabled,
            no_control: self.no_control,
            stay_awake: self.stay_awake,
            turn_screen_off: self.turn_screen_off,
            always_on_top: self.always_on_top,
            fullscreen: self.fullscreen,
            show_touches: self.show_touches,
            record_path: if self.record_path.trim().is_empty() { None } else { Some(self.record_path.trim().to_string()) },
            ..Default::default()
        };
        self.start_config(config);
    }

    fn start_camera(&mut self) {
        let device_id = self.selected_device.clone().unwrap_or_default();
        let config = StreamConfig {
            device_id,
            capability: Capability::Camera,
            remote_ip: if self.remote_ip.trim().is_empty() { None } else { Some(self.remote_ip.trim().to_string()) },
            remote_port: self.camera_port.trim().parse().ok(),
            ..Default::default()
        };
        self.start_config(config);
    }

    fn start_mic(&mut self) {
        let device_id = self.selected_device.clone().unwrap_or_default();
        let config = StreamConfig {
            device_id,
            capability: Capability::Microphone,
            remote_ip: if self.remote_ip.trim().is_empty() { None } else { Some(self.remote_ip.trim().to_string()) },
            remote_port: self.mic_port.trim().parse().ok(),
            ..Default::default()
        };
        self.start_config(config);
    }

    fn start_kde(&mut self) {
        let device_id = self.selected_device.clone().unwrap_or_else(|| "kdeconnect".to_string());
        let config = StreamConfig { device_id, capability: Capability::KdeConnect, ..Default::default() };
        self.start_config(config);
    }

    fn start_config(&mut self, config: StreamConfig) {
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.start_stream(config).await });
        match res {
            Ok(s) => {
                if let Some(err) = s.error {
                    self.log(format!("Error: {}", err));
                } else {
                    self.log(format!(
                        "Started: {:?} {} {}",
                        s.capability,
                        s.url.unwrap_or_default(),
                        s.details.unwrap_or_default()
                    ));
                }
            }
            Err(e) => self.log(format!("Error: {}", e)),
        }
        self.refresh_streams();
    }

    fn stop_stream(&mut self, id: &str) {
        let mgr = self.phone_manager.clone();
        let stream_id = id.to_string();
        let _ = futures::executor::block_on(async move { mgr.lock().await.stop_stream(&stream_id).await });
        self.refresh_streams();
        self.log("Stopped.");
    }

    fn stop_all(&mut self) {
        let mgr = self.phone_manager.clone();
        let _ = futures::executor::block_on(async move { mgr.lock().await.stop_all().await });
        self.refresh_streams();
        self.log("Stopped all sessions.");
    }

    fn adb_connect(&mut self) {
        let ip = self.adb_ip.trim().to_string();
        let port: u16 = self.adb_port.trim().parse().unwrap_or(5555);
        if ip.is_empty() { self.log("Enter phone IP first."); return; }
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.connect_adb_tcp(&ip, port).await });
        self.log(match res { Ok(v) => format!("ADB connect: {}", v), Err(e) => format!("ADB connect error: {}", e) });
        self.refresh_devices();
    }
    fn adb_disconnect(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a device."); return; };
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.disconnect_adb(&id).await });
        self.log(match res { Ok(v) => format!("ADB disconnect: {}", v), Err(e) => format!("ADB disconnect error: {}", e) });
        self.refresh_devices();
    }
    fn adb_pair(&mut self) {
        let ip = self.adb_ip.trim().to_string();
        let port: u16 = self.adb_pair_port.trim().parse().unwrap_or(37123);
        let code = self.adb_pair_code.trim().to_string();
        if ip.is_empty() || code.is_empty() { self.log("Enter IP + pair port + pair code."); return; }
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.adb_pair(&ip, port, &code).await });
        self.log(match res { Ok(v) => format!("ADB pair: {}", v), Err(e) => format!("ADB pair error: {}", e) });
    }
    fn adb_tcpip(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a USB device first."); return; };
        let port: u16 = self.tcpip_port.trim().parse().unwrap_or(5555);
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.adb_tcpip(&id, port).await });
        self.log(match res { Ok(v) => format!("ADB tcpip: {}", v), Err(e) => format!("ADB tcpip error: {}", e) });
    }
    fn adb_push(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a device."); return; };
        if self.local_path.trim().is_empty() { self.log("Set local path."); return; }
        let local = self.local_path.trim().to_string();
        let remote = self.remote_path.trim().to_string();
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.adb_push(&id, &local, &remote).await });
        self.log(match res { Ok(v) => format!("Push OK: {}", v), Err(e) => format!("Push error: {}", e) });
    }
    fn adb_pull(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a device."); return; };
        if self.local_path.trim().is_empty() || self.remote_path.trim().is_empty() { self.log("Set local and remote path."); return; }
        let local = self.local_path.trim().to_string();
        let remote = self.remote_path.trim().to_string();
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.adb_pull(&id, &remote, &local).await });
        self.log(match res { Ok(v) => format!("Pull OK: {}", v), Err(e) => format!("Pull error: {}", e) });
    }
    fn kde_ping(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a KDE Connect device."); return; };
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.kdeconnect_ping(&id).await });
        self.log(match res { Ok(v) => format!("Ping: {}", v), Err(e) => format!("Ping error: {}", e) });
    }
    fn kde_share(&mut self) {
        let Some(id) = self.selected_device.clone() else { self.log("Select a KDE Connect device."); return; };
        let path = self.local_path.trim().to_string();
        if path.is_empty() { self.log("Set local file path first."); return; }
        let mgr = self.phone_manager.clone();
        let res = futures::executor::block_on(async move { mgr.lock().await.kdeconnect_share(&id, &path).await });
        self.log(match res { Ok(v) => format!("Share: {}", v), Err(e) => format!("Share error: {}", e) });
    }

    fn top_bar(&mut self, ctx: &egui::Context) {
        egui::TopBottomPanel::top("top").show(ctx, |ui| {
            ui.add_space(8.0);
            ui.horizontal_wrapped(|ui| {
                ui.label(egui::RichText::new("URT Phone Tools").size(26.0).strong());
                ui.label(egui::RichText::new("  Control your phone from Windows").color(egui::Color32::GRAY));
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("Light").clicked() { self.theme = Theme::Light; self.apply_theme(ctx); }
                    if ui.button("Dark").clicked() { self.theme = Theme::Dark; self.apply_theme(ctx); }
                    if ui.button("Refresh").clicked() { self.refresh_tools(); self.refresh_devices(); self.refresh_streams(); }
                });
            });
            ui.add_space(6.0);
            ui.horizontal_wrapped(|ui| {
                nav_btn(ui, &mut self.tab, Tab::Dashboard, "Dashboard");
                nav_btn(ui, &mut self.tab, Tab::Screen, "Screen");
                nav_btn(ui, &mut self.tab, Tab::Camera, "Camera");
                nav_btn(ui, &mut self.tab, Tab::Mic, "Microphone");
                nav_btn(ui, &mut self.tab, Tab::KdeConnect, "KDE Connect");
                nav_btn(ui, &mut self.tab, Tab::Files, "Files");
                nav_btn(ui, &mut self.tab, Tab::Settings, "Settings");
            });
            ui.add_space(8.0);
        });
    }

    fn device_panel(&mut self, ui: &mut egui::Ui) {
        ui.group(|ui| {
            ui.label(egui::RichText::new("1) Select device").strong());
            ui.horizontal_wrapped(|ui| {
                egui::ComboBox::from_id_salt("device")
                    .selected_text(self.selected_device.clone().unwrap_or_else(|| "-- Select device --".to_string()))
                    .width(420.0)
                    .show_ui(ui, |ui| {
                        for d in &self.devices {
                            let label = format!("{} | {} | {} | {}", d.name, d.id, d.transport, d.status);
                            ui.selectable_value(&mut self.selected_device, Some(d.id.clone()), label);
                        }
                    });
                if ui.button("Refresh devices").clicked() { self.refresh_devices(); self.refresh_streams(); }
            });
            if let Some(d) = self.selected_device_obj() {
                ui.label(format!("Selected: {}  ({})  status: {}", d.name, d.id, d.status));
            } else {
                ui.colored_label(egui::Color32::YELLOW, "No device selected. Connect phone via USB and allow USB debugging.");
            }
            ui.collapsing("WiFi ADB (optional)", |ui| {
                ui.horizontal_wrapped(|ui| {
                    ui.label("Phone IP:"); ui.add(egui::TextEdit::singleline(&mut self.adb_ip).desired_width(130.0));
                    ui.label("Port:"); ui.add(egui::TextEdit::singleline(&mut self.adb_port).desired_width(60.0));
                    if ui.button("Connect").clicked() { self.adb_connect(); }
                    if ui.button("Disconnect").clicked() { self.adb_disconnect(); }
                });
                ui.horizontal_wrapped(|ui| {
                    ui.label("Pair port:"); ui.add(egui::TextEdit::singleline(&mut self.adb_pair_port).desired_width(70.0));
                    ui.label("Pair code:"); ui.add(egui::TextEdit::singleline(&mut self.adb_pair_code).desired_width(80.0));
                    if ui.button("Pair").clicked() { self.adb_pair(); }
                    ui.label("tcpip:"); ui.add(egui::TextEdit::singleline(&mut self.tcpip_port).desired_width(60.0));
                    if ui.button("Enable tcpip").clicked() { self.adb_tcpip(); }
                });
            });
        });
    }

    fn dashboard(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Choose a tool").size(20.0).strong());
        ui.add_space(6.0);
        ui.horizontal_wrapped(|ui| {
            if big_card(ui, "Screen Control", "Mirror and control phone (scrcpy)").clicked() { self.tab = Tab::Screen; }
            if big_card(ui, "Camera", "Use phone camera stream (DroidCam/IP Webcam)").clicked() { self.tab = Tab::Camera; }
            if big_card(ui, "Microphone", "Use phone mic (WO Mic setup)").clicked() { self.tab = Tab::Mic; }
            if big_card(ui, "KDE Connect", "Ping / share file / pairing helper").clicked() { self.tab = Tab::KdeConnect; }
            if big_card(ui, "Files", "Send / pull files with ADB").clicked() { self.tab = Tab::Files; }
        });
        ui.add_space(10.0);
        ui.group(|ui| {
            ui.label(egui::RichText::new("Quick status").strong());
            ui.horizontal_wrapped(|ui| {
                status_chip(ui, "ADB", self.tools.adb);
                status_chip(ui, "scrcpy", self.tools.scrcpy);
                status_chip(ui, "KDE Connect", self.tools.kdeconnect_cli);
            });
        });
    }

    fn screen_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Screen Control").size(22.0).strong());
        ui.label("Mirror and control your Android phone from this PC using scrcpy.");
        ui.add_space(8.0);
        if ui.add(egui::Button::new(egui::RichText::new("▶ Start screen mirror").size(16.0)).min_size(egui::vec2(220.0, 36.0))).clicked() {
            self.start_screen();
        }
        ui.add_space(8.0);
        ui.collapsing("Options", |ui| {
            ui.horizontal_wrapped(|ui| {
                ui.label("Max size:"); ui.add(egui::TextEdit::singleline(&mut self.resolution).desired_width(70.0));
                ui.label("FPS:"); ui.add(egui::DragValue::new(&mut self.fps).range(1..=120));
                ui.label("Bitrate (kbps):"); ui.add(egui::DragValue::new(&mut self.bitrate_kbps).range(500..=20000).speed(100));
            });
            ui.horizontal_wrapped(|ui| {
                ui.checkbox(&mut self.audio_enabled, "Audio");
                ui.checkbox(&mut self.no_control, "View only");
                ui.checkbox(&mut self.stay_awake, "Stay awake");
                ui.checkbox(&mut self.turn_screen_off, "Turn screen off");
                ui.checkbox(&mut self.always_on_top, "Always on top");
                ui.checkbox(&mut self.fullscreen, "Fullscreen");
                ui.checkbox(&mut self.show_touches, "Show touches");
            });
            ui.horizontal_wrapped(|ui| {
                ui.label("Record to file (optional):");
                ui.add(egui::TextEdit::singleline(&mut self.record_path).desired_width(360.0).hint_text("D:\\videos\\phone.mp4"));
            });
        });
        ui.add_space(6.0);
        ui.small("Note: This is local USB/WiFi ADB control (open-source). Full AnyDesk internet remote access needs a phone agent + signaling server.");
    }

    fn camera_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Camera").size(22.0).strong());
        ui.label("Connect to a phone camera stream (DroidCam / IP Webcam style).");
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            ui.label("Phone IP:"); ui.add(egui::TextEdit::singleline(&mut self.remote_ip).desired_width(140.0));
            ui.label("Port:"); ui.add(egui::TextEdit::singleline(&mut self.camera_port).desired_width(80.0));
        });
        if ui.add(egui::Button::new("▶ Open camera stream").min_size(egui::vec2(200.0, 34.0))).clicked() { self.start_camera(); }
        ui.add_space(6.0);
        ui.small("Tip: start DroidCam/IP Webcam on the phone, then enter the IP and port shown by the app.");
    }

    fn mic_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Microphone").size(22.0).strong());
        ui.label("Use your phone as a microphone (WO Mic style).");
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            ui.label("Phone IP (optional):"); ui.add(egui::TextEdit::singleline(&mut self.remote_ip).desired_width(140.0));
            ui.label("Port:"); ui.add(egui::TextEdit::singleline(&mut self.mic_port).desired_width(80.0));
        });
        if ui.add(egui::Button::new("▶ Start mic setup").min_size(egui::vec2(200.0, 34.0))).clicked() { self.start_mic(); }
        ui.add_space(6.0);
        ui.small("Note: a real Windows microphone device needs WO Mic driver/client (or a custom audio bridge).");
    }

    fn kde_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("KDE Connect").size(22.0).strong());
        ui.label("Use KDE Connect features installed on this PC.");
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            if ui.button("Start / Check KDE Connect").clicked() { self.start_kde(); }
            if ui.button("Ping selected device").clicked() { self.kde_ping(); }
            if ui.button("Share local file").clicked() { self.kde_share(); }
        });
        ui.add_space(6.0);
        ui.small("Full KDE Connect features (notifications, clipboard, SMS, media, remote input) work through the KDE Connect apps on both devices.");
    }

    fn files_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Files (ADB)").size(22.0).strong());
        ui.label("Send or pull files using ADB.");
        ui.add_space(8.0);
        ui.horizontal_wrapped(|ui| {
            ui.label("Local path:");
            ui.add(egui::TextEdit::singleline(&mut self.local_path).desired_width(420.0).hint_text("C:\\Users\\...\\file.jpg"));
        });
        ui.horizontal_wrapped(|ui| {
            ui.label("Remote path:");
            ui.add(egui::TextEdit::singleline(&mut self.remote_path).desired_width(420.0).hint_text("/sdcard/Download/file.jpg"));
        });
        ui.horizontal_wrapped(|ui| {
            if ui.button("⬆ Send to phone").clicked() { self.adb_push(); }
            if ui.button("⬇ Pull from phone").clicked() { self.adb_pull(); }
        });
    }

    fn settings_tab(&mut self, ui: &mut egui::Ui) {
        ui.label(egui::RichText::new("Settings / Status").size(22.0).strong());
        ui.add_space(6.0);
        status_chip(ui, "ADB installed", self.tools.adb);
        status_chip(ui, "scrcpy installed", self.tools.scrcpy);
        status_chip(ui, "KDE Connect CLI installed", self.tools.kdeconnect_cli);
        status_chip(ui, "kdeconnectd installed", self.tools.kdeconnectd);
        ui.add_space(10.0);
        ui.label("What this app does (open-source):");
        ui.label("- Screen mirror/control via scrcpy");
        ui.label("- ADB device connect/pair/file transfer");
        ui.label("- Camera/mic connection helpers (DroidCam / WO Mic style)");
        ui.label("- KDE Connect basic actions (ping/share)");
    }

    fn streams_panel(&mut self, ui: &mut egui::Ui) {
        ui.group(|ui| {
            ui.horizontal(|ui| {
                ui.label(egui::RichText::new("Active sessions").strong());
                if ui.button("Refresh").clicked() { self.refresh_streams(); }
                if ui.button("Stop all").clicked() { self.stop_all(); }
            });
            if self.streams.is_empty() {
                ui.label("No active sessions.");
            } else {
                for s in self.streams.clone() {
                    ui.horizontal_wrapped(|ui| {
                        ui.label(format!("{:?}", s.capability));
                        ui.label(&s.device_id);
                        ui.label(match s.status { StreamState::Running => "Running", StreamState::Starting => "Starting", StreamState::Error => "Error", StreamState::Stopped => "Stopped" });
                        if let Some(d) = &s.details { ui.small(d); }
                        if let Some(err) = &s.error { ui.colored_label(egui::Color32::RED, err); }
                        if ui.button("Stop").clicked() { self.stop_stream(&s.stream_id); }
                    });
                }
            }
        });
    }

    fn logs_panel(&mut self, ui: &mut egui::Ui) {
        ui.group(|ui| {
            ui.label(egui::RichText::new("Log").strong());
            egui::ScrollArea::vertical().max_height(120.0).stick_to_bottom(true).show(ui, |ui| {
                for line in self.log_lines.iter().rev().take(60).rev() {
                    ui.label(line);
                }
            });
        });
    }
}

impl eframe::App for PhoneToolsApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        ctx.request_repaint_after(std::time::Duration::from_secs(2));
        self.top_bar(ctx);

        egui::TopBottomPanel::bottom("status").show(ctx, |ui| {
            ui.horizontal_wrapped(|ui| {
                ui.label(format!("Devices: {} | Sessions: {}", self.devices.len(), self.streams.len()));
                ui.separator();
                ui.label(&self.status_line);
            });
        });

        egui::CentralPanel::default().show(ctx, |ui| {
            egui::ScrollArea::vertical().auto_shrink([false; 2]).show(ui, |ui| {
                self.device_panel(ui);
                ui.add_space(8.0);
                match self.tab {
                    Tab::Dashboard => self.dashboard(ui),
                    Tab::Screen => self.screen_tab(ui),
                    Tab::Camera => self.camera_tab(ui),
                    Tab::Mic => self.mic_tab(ui),
                    Tab::KdeConnect => self.kde_tab(ui),
                    Tab::Files => self.files_tab(ui),
                    Tab::Settings => self.settings_tab(ui),
                }
                ui.add_space(8.0);
                self.streams_panel(ui);
                ui.add_space(8.0);
                self.logs_panel(ui);
            });
        });
    }
}

fn nav_btn(ui: &mut egui::Ui, tab: &mut Tab, value: Tab, label: &str) {
    let selected = *tab == value;
    let text = if selected { format!("[ {} ]", label) } else { label.to_string() };
    if ui.selectable_label(selected, egui::RichText::new(text).size(15.0)).clicked() {
        *tab = value;
    }
}

fn big_card(ui: &mut egui::Ui, title: &str, desc: &str) -> egui::Response {
    let desired = egui::vec2(260.0, 84.0);
    let (rect, resp) = ui.allocate_exact_size(desired, egui::Sense::click());
    let visuals = ui.style().interact(&resp);
    let fill = if resp.hovered() { visuals.bg_fill.gamma_multiply(1.1) } else { visuals.bg_fill };
    ui.painter().rect_filled(rect, 10.0, fill);
    ui.painter().rect_stroke(rect, 10.0, visuals.bg_stroke);
    ui.painter().text(rect.left_top() + egui::vec2(14.0, 14.0), egui::Align2::LEFT_TOP, title, egui::FontId::proportional(18.0), ui.visuals().text_color());
    ui.painter().text(rect.left_top() + egui::vec2(14.0, 44.0), egui::Align2::LEFT_TOP, desc, egui::FontId::proportional(13.0), ui.visuals().weak_text_color());
    resp
}

fn status_chip(ui: &mut egui::Ui, name: &str, ok: bool) {
    let (icon, color) = if ok { ("OK", egui::Color32::from_rgb(80, 200, 120)) } else { ("Missing", egui::Color32::from_rgb(240, 120, 120)) };
    ui.label(egui::RichText::new(format!("{}: {}", name, icon)).color(color));
    ui.add_space(8.0);
}
