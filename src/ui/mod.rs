// UI module - egui based interface

use crate::phone::{PhoneManager, PhoneDevice, StreamConfig, Capability, StreamStatus, StreamState};
use anyhow::Result;
use egui::{Color32, RichText, Stroke, Vec2, ScrollArea, Frame, Sense, ComboBox};
use std::process::Command;
use std::sync::Arc;
use std::time::{Duration, Instant};
use tokio::sync::{mpsc, Mutex};
use futures::executor::block_on;

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum SelectedCapability {
    Camera,
    Microphone,
    Screen,
    KdeConnect,
    None,
}

#[derive(Debug, Clone, Copy, PartialEq)]
pub enum Theme {
    Light,
    Dark,
    System,
}

#[derive(Debug, Clone)]
pub enum AppEvent {
    DevicesUpdated,
    StreamsUpdated(Vec<StreamStatus>),
    StreamStarted(StreamStatus),
    StreamStopped(String),
    Error(String),
    Notification(String),
}

pub struct PhoneToolsApp {
    phone_manager: Arc<Mutex<PhoneManager>>,
    event_tx: mpsc::UnboundedSender<AppEvent>,
    selected_device: Option<String>,
    selected_capability: SelectedCapability,
    devices: Vec<PhoneDevice>,
    streams: Vec<StreamStatus>,
    loading: bool,
    scrcpy_installed: bool,
    kdeconnect_installed: bool,
    last_refresh: Instant,
    show_settings: bool,
    theme: Theme,
}

impl PhoneToolsApp {
    pub fn new(phone_manager: Arc<Mutex<PhoneManager>>, event_tx: mpsc::UnboundedSender<AppEvent>) -> Self {
        Self {
            phone_manager,
            event_tx,
            selected_device: None,
            selected_capability: SelectedCapability::None,
            devices: Vec::new(),
            streams: Vec::new(),
            loading: false,
            scrcpy_installed: false,
            kdeconnect_installed: false,
            last_refresh: Instant::now(),
            show_settings: false,
            theme: Theme::System,
        }
    }

    pub fn initialize(&mut self, cc: &eframe::CreationContext<'_>) {
        self.apply_theme(&cc.egui_ctx);
        self.check_tools();
    }

    fn apply_theme(&self, ctx: &egui::Context) {
        match self.theme {
            Theme::Dark => ctx.set_visuals(egui::Visuals::dark()),
            Theme::Light => ctx.set_visuals(egui::Visuals::light()),
            Theme::System => {},
        }
    }

    fn check_tools(&mut self) {
        self.scrcpy_installed = Command::new("scrcpy").arg("--version").output().is_ok();
        self.kdeconnect_installed = Command::new("kdeconnectd").arg("--version").output().is_ok();
    }

    fn refresh_devices(&mut self) {
        let _ = block_on(self.phone_manager.lock()).discover_devices_sync();
    }

    fn start_selected_capability(&mut self) {
        if let Some(device_id) = &self.selected_device {
            let capability = match self.selected_capability {
                SelectedCapability::Camera => Capability::Camera,
                SelectedCapability::Microphone => Capability::Microphone,
                SelectedCapability::Screen => Capability::Screen,
                SelectedCapability::KdeConnect => Capability::KdeConnect,
                _ => return,
            };

            let config = StreamConfig {
                device_id: device_id.clone(),
                capability,
                resolution: Some("1280x720".to_string()),
                fps: Some(30),
                bitrate: Some(4000),
            };

            let _ = block_on(self.phone_manager.lock()).start_stream(config);
        }
    }

    fn render_stream(&mut self, ui: &mut egui::Ui, stream: &StreamStatus) {
        let frame = egui::Frame::none()
            .fill(if stream.status == StreamState::Running {
                egui::Color32::from_rgb(0, 50, 0)
            } else if stream.status == StreamState::Error {
                egui::Color32::from_rgb(50, 0, 0)
            } else {
                egui::Color32::from_rgb(50, 50, 0)
            })
            .rounding(egui::Rounding::same(8.0))
            .inner_margin(12.0);
        frame.show(ui, |ui| {
            ui.horizontal(|ui| {
                let (icon, label) = match stream.capability {
                    crate::phone::Capability::Camera => ("📷", "Camera"),
                    crate::phone::Capability::Microphone => ("🎤", "Microphone"),
                    crate::phone::Capability::Screen => ("📺", "Screen"),
                    crate::phone::Capability::KdeConnect => ("🔗", "KDE Connect"),
                    _ => ("📡", "Unknown"),
                };
                ui.label(egui::RichText::new(icon).size(24.0));
                ui.vertical(|ui| {
                    ui.label(egui::RichText::new(label).size(16.0).strong());
                    ui.label(format!("Device: {} | Status: {:?}", stream.device_id, stream.status));
                    if let Some(url) = &stream.url {
                        ui.label(egui::RichText::new(format!("URL: {}", url)).size(11.0).color(egui::Color32::LIGHT_BLUE));
                    }
                    if let Some(err) = &stream.error {
                        ui.colored_label(egui::Color32::RED, format!("Error: {}", err));
                    }
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("⏹ Stop").clicked() {
                        let _ = block_on(self.phone_manager.lock()).stop_stream(&stream.stream_id);
                    }
                });
            });
        });
    }
}

impl eframe::App for PhoneToolsApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        egui::TopBottomPanel::top("menu_bar").show(ctx, |ui| {
            egui::menu::bar(ui, |ui| {
                ui.menu_button("File", |ui| {
                    if ui.button("Refresh Devices").clicked() { ui.close_menu(); }
                    if ui.button("Settings").clicked() { self.show_settings = true; ui.close_menu(); }
                    ui.separator();
                    if ui.button("Exit").clicked() { std::process::exit(0); }
                });
                ui.menu_button("Tools", |ui| {
                    if ui.button("Install scrcpy").clicked() { let _ = Command::new("cmd").args(["/C", "start", "", "https://github.com/Genymobile/scrcpy/releases/latest"]).spawn(); ui.close_menu(); }
                    if ui.button("Install KDE Connect").clicked() { let _ = Command::new("cmd").args(["/C", "start", "", "https://kdeconnect.kde.org/"]).spawn(); ui.close_menu(); }
                    if ui.button("Install ADB").clicked() { let _ = Command::new("cmd").args(["/C", "start", "", "https://developer.android.com/studio/releases/platform-tools"]).spawn(); ui.close_menu(); }
                });
                ui.menu_button("Theme", |ui| {
                    ui.selectable_value(&mut self.theme, Theme::Light, "Light");
                    ui.selectable_value(&mut self.theme, Theme::Dark, "Dark");
                    ui.selectable_value(&mut self.theme, Theme::System, "System");
                });
                ui.menu_button("Help", |ui| {
                    if ui.button("About").clicked() { ui.close_menu(); }
                    if ui.button("Documentation").clicked() { let _ = Command::new("cmd").args(["/C", "start", "", "https://github.com/urt/urt-phonetools"]).spawn(); ui.close_menu(); }
                });
            });
        });

        egui::CentralPanel::default().show(ctx, |ui| {
            ui.add_space(10.0);

            ui.horizontal(|ui| {
                ui.add_space(20.0);
                ui.heading(egui::RichText::new("📱 URT Phone Tools").size(28.0).strong());
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("⚙ Settings").clicked() { self.show_settings = true; }
                });
            });

            ui.add_space(10.0);
            ui.separator();
            ui.add_space(10.0);

            egui::Frame::none()
                .fill(ctx.style().visuals.faint_bg_color)
                .rounding(egui::Rounding::same(8.0))
                .inner_margin(16.0)
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.label(egui::RichText::new("📱 Select Device:").size(16.0).strong());
                        ui.add_space(10.0);
                        egui::ComboBox::from_label("")
                            .selected_text(self.selected_device.as_deref().unwrap_or("-- Choose a device --"))
                            .width(400.0)
                            .show_ui(ui, |ui| {
                                let devices = block_on(self.phone_manager.lock()).get_devices_cached_sync();
                                for device in &devices {
                                    let text = format!("{} ({}) - {} - {}", device.name, device.model, device.transport, device.ip);
                                    ui.selectable_value(&mut self.selected_device, Some(device.id.clone()), text);
                                }
                            });
                        if ui.button("🔄 Refresh").clicked() {
                            let _ = block_on(self.phone_manager.lock()).discover_devices_sync();
                        }
                    });

                    if block_on(self.phone_manager.lock()).get_devices_cached_sync().is_empty() {
                        ui.add_space(5.0);
                        ui.colored_label(egui::Color32::YELLOW, "⚠ No devices found. Make sure:");
                        ui.label("• Phone connected via USB with ADB debugging enabled");
                        ui.label("• Or phone on same WiFi with KDE Connect/scrcpy app");
                        ui.label("• ADB drivers installed on PC");
                    }
                });

            ui.add_space(15.0);
            ui.separator();
            ui.add_space(15.0);

            ui.horizontal(|ui| {
                ui.add_space(20.0);
                ui.label(egui::RichText::new("🎯 Phone Features:").size(18.0).strong());
            });
            ui.add_space(10.0);

            let capabilities = [
                (SelectedCapability::Camera, "📷", "Camera", "Stream phone camera to PC"),
                (SelectedCapability::Microphone, "🎤", "Microphone", "Use phone as wireless mic"),
                (SelectedCapability::Screen, "📺", "Screen (scrcpy)", "View & control phone screen"),
                (SelectedCapability::KdeConnect, "🔗", "KDE Connect", "Clipboard, notifications, files, SMS"),
            ];

            ui.horizontal_wrapped(|ui| {
                ui.add_space(20.0);
                for (cap, icon, label, desc) in capabilities {
                    let disabled = self.selected_device.is_none();
                    let btn = ui.add_enabled(!disabled, egui::Button::new(
                        egui::RichText::new(format!("{} {}", icon, label)).size(14.0)
                    ).min_size(egui::Vec2::new(160.0, 80.0)).wrap());

                    if btn.clicked() && !disabled {
                        self.selected_capability = cap;
                    }

                    if btn.hovered() {
                        ui.label(desc);
                    }
                }
            });

            ui.add_space(20.0);
            ui.separator();
            ui.add_space(10.0);

            let streams = block_on(self.phone_manager.lock()).get_streams_sync();
            if !streams.is_empty() {
                ui.horizontal(|ui| {
                    ui.add_space(20.0);
                    ui.label(egui::RichText::new("🔴 Active Streams:").size(18.0).strong());
                });
                ui.add_space(10.0);

                egui::ScrollArea::vertical().max_height(200.0).show(ui, |ui| {
                    for stream in &streams {
                        self.render_stream(ui, stream);
                        ui.add_space(5.0);
                    }
                });
            }

            if self.show_settings {
                let mut settings_open = self.show_settings;
                egui::Window::new("Settings")
                    .resizable(false)
                    .default_size([400.0, 500.0])
                    .open(&mut settings_open)
                    .show(ctx, |ui| {
                        ui.add_space(10.0);
                        ui.heading("Settings");
                        ui.separator();
                        ui.add_space(10.0);

                        ui.horizontal(|ui| {
                            ui.label("Theme:");
                            ui.selectable_value(&mut self.theme, Theme::Light, "Light");
                            ui.selectable_value(&mut self.theme, Theme::Dark, "Dark");
                            ui.selectable_value(&mut self.theme, Theme::System, "System");
                        });

                        ui.add_space(10.0);
                        ui.separator();
                        ui.add_space(10.0);

                        ui.label("Installed Tools:");
                        ui.horizontal(|ui| {
                            ui.label("scrcpy:");
                            if self.scrcpy_installed {
                                ui.colored_label(egui::Color32::GREEN, "✓ Installed");
                            } else {
                                ui.colored_label(egui::Color32::RED, "✗ Not installed");
                                if ui.button("Download").clicked() {
                                    let _ = Command::new("cmd").args(["/C", "start", "", "https://github.com/Genymobile/scrcpy/releases/latest"]).spawn();
                                }
                            }
                        });

                        ui.horizontal(|ui| {
                            ui.label("KDE Connect:");
                            if self.kdeconnect_installed {
                                ui.colored_label(egui::Color32::GREEN, "✓ Installed");
                            } else {
                                ui.colored_label(egui::Color32::RED, "✗ Not installed");
                                if ui.button("Download").clicked() {
                                    let _ = Command::new("cmd").args(["/C", "start", "", "https://kdeconnect.kde.org/"]).spawn();
                                }
                            }
                        });

                        ui.horizontal(|ui| {
                            ui.label("ADB:");
                            let adb_check = Command::new("adb").arg("--version").output();
                            if adb_check.is_ok() {
                                ui.colored_label(egui::Color32::GREEN, "✓ Installed");
                            } else {
                                ui.colored_label(egui::Color32::RED, "✗ Not installed");
                                if ui.button("Download").clicked() {
                                    let _ = Command::new("cmd").args(["/C", "start", "", "https://developer.android.com/studio/releases/platform-tools"]).spawn();
                                }
                            }
                        });

                        ui.add_space(20.0);
                        ui.separator();
                        ui.add_space(10.0);

                        ui.label("Default Stream Settings:");
                        ui.add_space(5.0);
                        ui.label("Resolution: 1280x720 (default)");
                        ui.label("FPS: 30 (default)");
                        ui.label("Bitrate: 4000 kbps (default)");

                        ui.add_space(20.0);
                        // Don't mutate settings_open here - let egui handle window close
                    });
                self.show_settings = settings_open;
            }
        });

        egui::TopBottomPanel::bottom("status_bar").show(ctx, |ui| {
            ui.horizontal(|ui| {
                ui.add_space(10.0);
                let device_count = block_on(self.phone_manager.lock()).get_devices_cached_sync().len();
                let stream_count = block_on(self.phone_manager.lock()).get_streams_sync().len();
                ui.label(format!("Devices: {} | Streams: {} | Last refresh: {:.0}s ago",
                    device_count, stream_count, self.last_refresh.elapsed().as_secs()));
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.label("URT Phone Tools v1.0.0");
                    ui.add_space(10.0);
                });
            });
        });
    }
}