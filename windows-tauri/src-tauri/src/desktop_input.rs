// Native Windows input bridge for the Meeting Deck.
// Sends real keyboard shortcuts to the foreground meeting window using the
// Win32 keybd_event API. No external crate, no driver, no extra download.
//
// The meeting apps (Zoom / Google Meet in a browser / Teams) expose keyboard
// shortcuts. This is the only legal, SDK-free way to control them.

use anyhow::{anyhow, Result};

type Hwnd = *mut std::ffi::c_void;
type EnumProc = unsafe extern "system" fn(Hwnd, usize) -> i32;

#[link(name = "user32")]
extern "system" {
    fn keybd_event(bVk: u8, bScan: u8, dwFlags: u32, dwExtraInfo: usize);
    fn GetForegroundWindow() -> Hwnd;
    fn GetWindowTextW(hWnd: Hwnd, lpString: *mut u16, nMaxCount: i32) -> i32;
    fn EnumWindows(lpEnumFunc: EnumProc, lParam: usize) -> i32;
    fn IsWindowVisible(hWnd: Hwnd) -> i32;
    fn SetForegroundWindow(hWnd: Hwnd) -> i32;
    fn ShowWindow(hWnd: Hwnd, nCmdShow: i32) -> i32;
}

const KEYEVENTF_KEYUP: u32 = 0x0002;

fn vk(token: &str) -> Option<u8> {
    let t = token.trim().to_ascii_lowercase();
    Some(match t.as_str() {
        "ctrl" | "control" => 0x11,
        "shift" => 0x10,
        "alt" => 0x12,
        "win" => 0x5B,
        "enter" => 0x0D,
        "esc" | "escape" => 0x1B,
        "space" => 0x20,
        "tab" => 0x09,
        "backspace" => 0x08,
        "del" | "delete" => 0x2E,
        "home" => 0x24,
        "end" => 0x23,
        "up" => 0x26,
        "down" => 0x28,
        "left" => 0x25,
        "right" => 0x27,
        "f1" => 0x70, "f2" => 0x71, "f3" => 0x72, "f4" => 0x73,
        "f5" => 0x74, "f6" => 0x75, "f7" => 0x76, "f8" => 0x77,
        "f9" => 0x78, "f10" => 0x79, "f11" => 0x7A, "f12" => 0x7B,
        _ => {
            let b = t.as_bytes();
            if b.len() == 1 && b[0].is_ascii_alphanumeric() {
                b[0].to_ascii_uppercase()
            } else if t.len() == 1 {
                t.as_bytes()[0]
            } else {
                return None;
            }
        }
    })
}

pub fn foreground_title() -> String {
    unsafe {
        let hwnd = GetForegroundWindow();
        if hwnd.is_null() {
            return "Unknown window".to_string();
        }
        let mut buf = [0u16; 256];
        let n = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
        if n <= 0 {
            return "Unknown window".to_string();
        }
        String::from_utf16_lossy(&buf[..n as usize])
    }
}

/// Bring a meeting window (Zoom / Teams / browser with Meet) to the foreground.
/// Returns the matched window title, or empty string if none found.
pub fn activate_meeting_window() -> String {
    struct Find { found: String }
    unsafe extern "system" fn callback(hwnd: Hwnd, lparam: usize) -> i32 {
        if IsWindowVisible(hwnd) == 0 { return 1; }
        let mut buf = [0u16; 256];
        let n = GetWindowTextW(hwnd, buf.as_mut_ptr(), buf.len() as i32);
        if n <= 0 { return 1; }
        let title = String::from_utf16_lossy(&buf[..n as usize]);
        let lower = title.to_ascii_lowercase();
        let is_meeting = lower.contains("zoom")
            || lower.contains("microsoft teams")
            || lower.contains("google meet")
            || lower.contains("meet.google.com")
            || lower.contains("teams")
            || lower.contains("webex");
        if is_meeting {
            let f = &mut *(lparam as *mut Find);
            f.found = title;
            ShowWindow(hwnd, 9); // SW_RESTORE
            SetForegroundWindow(hwnd);
            return 0; // stop enumeration
        }
        1
    }
    let mut find = Find { found: String::new() };
    unsafe { EnumWindows(callback, &mut find as *mut Find as usize); }
    find.found
}

/// Send a shortcut like "ctrl+shift+m" to the foreground window.
/// Keys are pressed in order, released in reverse order.
pub fn send_shortcut(spec: &str) -> Result<String> {
    let parts: Vec<u8> = spec
        .split('+')
        .map(vk)
        .collect::<Option<Vec<_>>>()
        .ok_or_else(|| anyhow!("Unknown shortcut: {}", spec))?;
    if parts.is_empty() || parts.len() > 5 {
        return Err(anyhow!("Invalid shortcut: {}", spec));
    }

    let title = foreground_title();
    unsafe {
        for &k in &parts {
            keybd_event(k, 0, 0, 0);
        }
        for &k in parts.iter().rev() {
            keybd_event(k, 0, KEYEVENTF_KEYUP, 0);
        }
    }
    Ok(format!("Sent {} to: {}", spec, title))
}
