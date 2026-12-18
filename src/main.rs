// Universal Remote Toolkit - Phone Tools
// Phone Camera, Microphone, Screen (scrcpy), KDE Connect Integration

use anyhow::{Context, Result};
use eframe::egui;
use notify_rust::Notification;
use single_instance::SingleInstance;
use std::sync::Arc;
use std::time::Duration;
use tokio::sync::{mpsc, Mutex};
use tracing::info;

mod phone;
mod ui;

use phone::{PhoneManager};
use ui::PhoneToolsApp;

#[tokio::main]
async fn main() -> Result<()> {
    // Initialize logging
    tracing_subscriber::fmt()
        .with_env_filter("info")
        .init();

    // Single instance check
    let _lock = SingleInstance::new("urt-phonetools").context("Another instance is already running")?;

    // Show startup notification
    Notification::new()
        .summary("URT Phone Tools")
        .body("Starting Universal Remote Toolkit...")
        .icon("phone")
        .show()?;

    info!("Starting URT Phone Tools v1.0.0");

    // Initialize phone manager
    let phone_manager = Arc::new(Mutex::new(PhoneManager::new()));
    
    // Discover devices on startup
    {
        let mgr = phone_manager.lock().await;
        let _ = mgr.discover_devices().await;
    }

    // Create channels for async communication
    let (tx, _rx) = mpsc::unbounded_channel::<ui::AppEvent>();
    let tx_clone = tx.clone();

    // Spawn background device discovery
    let phone_manager_bg = phone_manager.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(30));
        loop {
            interval.tick().await;
            let mgr = phone_manager_bg.lock().await;
            let _ = mgr.discover_devices().await;
            let _ = tx_clone.send(ui::AppEvent::DevicesUpdated);
        }
    });

    // Spawn stream monitoring
    let phone_manager_bg = phone_manager.clone();
    let tx_clone = tx.clone();
    tokio::spawn(async move {
        let mut interval = tokio::time::interval(Duration::from_secs(5));
        loop {
            interval.tick().await;
            let mgr = phone_manager_bg.lock().await;
            let streams = mgr.get_streams().await;
            let _ = tx_clone.send(ui::AppEvent::StreamsUpdated(streams));
        }
    });

    // Native GUI options
    let options = eframe::NativeOptions {
        viewport: egui::ViewportBuilder::default()
            .with_inner_size([1100.0, 760.0])
            .with_min_inner_size([980.0, 640.0])
            .with_title("URT Phone Tools - Universal Remote Toolkit")
            .with_icon(load_icon())
            .with_visible(true)
            .with_resizable(true)
            .with_decorations(true),
        centered: true,
        ..Default::default()
    };

    // Run GUI
    let phone_manager_clone = phone_manager.clone();
    let tx_clone = tx.clone();
    
    println!("Starting GUI...");
    let result = eframe::run_native(
        "URT Phone Tools",
        options,
        Box::new(move |cc| {
            setup_fonts(&cc.egui_ctx);
            println!("GUI context created, pixels_per_point: {:?}", cc.egui_ctx.pixels_per_point());
            let mut app = PhoneToolsApp::new(
                phone_manager_clone.clone(),
                tx_clone.clone(),
            );
            app.initialize(cc);
            println!("App initialized");
            Ok(Box::new(app) as Box<dyn eframe::App>)
        }),
    );
    
    println!("GUI finished with result: {:?}", result);
    match &result {
        Ok(_) => {
            println!("GUI exited successfully");
        }
        Err(e) => {
            eprintln!("GUI error: {:?}", e);
        }
    };
    std::thread::sleep(std::time::Duration::from_secs(2));
    Ok(())
}

fn load_icon() -> egui::IconData {
    // Simple phone icon as bytes (32x32 RGBA)
    let mut rgba = vec![0u8; 32 * 32 * 4];
    for y in 0..32 {
        for x in 0..32 {
            let idx = (y * 32 + x) * 4;
            let in_phone = x >= 8 && x < 24 && y >= 2 && y < 30;
            let in_screen = x >= 10 && x < 22 && y >= 5 && y < 25;
            let in_camera = x >= 14 && x < 18 && y == 3;
            if in_phone {
                if in_screen {
                    rgba[idx] = 30; rgba[idx+1] = 144; rgba[idx+2] = 255; rgba[idx+3] = 255;
                } else if in_camera {
                    rgba[idx] = 0; rgba[idx+1] = 0; rgba[idx+2] = 0; rgba[idx+3] = 255;
                } else {
                    rgba[idx] = 50; rgba[idx+1] = 50; rgba[idx+2] = 50; rgba[idx+3] = 255;
                }
            }
        }
    }
    egui::IconData { rgba, width: 32, height: 32 }
}

fn setup_fonts(ctx: &egui::Context) {
    let mut fonts = egui::FontDefinitions::default();
    // Prefer Windows fonts with Arabic support for clean UI text.
    let candidates = [
        ("segoeui", "C:\\Windows\\Fonts\\segoeui.ttf"),
        ("tahoma", "C:\\Windows\\Fonts\\tahoma.ttf"),
        ("arial", "C:\\Windows\\Fonts\\arial.ttf"),
    ];
    let mut installed = Vec::new();
    for (name, path) in candidates {
        if let Ok(data) = std::fs::read(path) {
            fonts.font_data.insert(name.to_owned(), egui::FontData::from_owned(data));
            installed.push(name.to_owned());
        }
    }
    if !installed.is_empty() {
        let prop = fonts.families.entry(egui::FontFamily::Proportional).or_default();
        for name in installed.iter().rev() {
            prop.insert(0, name.clone());
        }
        let mono = fonts.families.entry(egui::FontFamily::Monospace).or_default();
        if let Some(first) = installed.first() {
            mono.insert(0, first.clone());
        }
        ctx.set_fonts(fonts);
    }

    let mut style = (*ctx.style()).clone();
    style.spacing.item_spacing = egui::vec2(10.0, 8.0);
    style.spacing.button_padding = egui::vec2(14.0, 8.0);
    style.spacing.window_margin = egui::Margin::same(12.0);
    style.visuals.widgets.noninteractive.rounding = egui::Rounding::same(8.0);
    style.visuals.widgets.inactive.rounding = egui::Rounding::same(8.0);
    style.visuals.widgets.hovered.rounding = egui::Rounding::same(8.0);
    style.visuals.widgets.active.rounding = egui::Rounding::same(8.0);
    ctx.set_style(style);
}