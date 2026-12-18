<#
.SYNOPSIS
Capture screenshot of URT Phone Tools main window
#>

Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

# Find all urt-phonetools processes
$processes = Get-Process -Name "urt-phonetools" | Where-Object { $_.MainWindowHandle -ne 0 -and $_.MainWindowHandle -ne [IntPtr]::Zero }
if (-not $processes) {
    Write-Host "ERROR: No urt-phonetools processes with valid window handle found!"
    Get-Process -Name "urt-phonetools" | Format-Table Id, ProcessName, MainWindowHandle, MainWindowTitle -AutoSize
    exit 1
}

Write-Host "Found $($processes.Count) urt-phonetools process(es) with valid handles:"

foreach ($process in $processes) {
    Write-Host "  PID: $($process.Id), Handle: $($process.MainWindowHandle), Title: '$($process.MainWindowTitle)'"
}

# Try each process to find the main window
$mainProcess = $null
$mainHwnd = [IntPtr]::Zero

foreach ($process in $processes) {
    $hwnd = $process.MainWindowHandle
    if ($hwnd -eq 0 -or $hwnd -eq [IntPtr]::Zero) { continue }
    
    Add-Type @"
using System;
using System.Runtime.InteropServices;
public class Win32 {
    [DllImport("user32.dll")]
    public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll")]
    public static extern bool IsIconic(IntPtr hWnd);
    [DllImport("user32.dll")]
    public static extern bool IsWindowVisible(IntPtr hWnd);
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left; public int Top; public int Right; public int Bottom;
    }
}
"@
    
    $rect = New-Object Win32+RECT
    [Win32]::GetWindowRect($hwnd, [ref]$rect) | Out-Null
    $width = $rect.Right - $rect.Left
    $height = $rect.Bottom - $rect.Top
    $visible = [Win32]::IsWindowVisible($hwnd)
    $minimized = [Win32]::IsIconic($hwnd)
    
    Write-Host "  PID: $($process.Id), Handle: $hwnd, Size: ${width}x${height}, Visible: $visible, Minimized: $minimized"
    
    # Prefer largest visible non-minimized window
    if ($visible -and -not $minimized -and $width -gt 100 -and $height -gt 100) {
        $mainHwnd = $hwnd
        $mainProcess = $process
        break
    }
    elseif ($mainHwnd -eq 0 -or $mainHwnd -eq [IntPtr]::Zero) {
        # Fallback to first valid
        $mainHwnd = $hwnd
        $mainProcess = $process
    }
}

if ($mainHwnd -eq 0 -or $mainHwnd -eq [IntPtr]::Zero) {
    Write-Host "ERROR: Could not find suitable main window!"
    exit 1
}

$hwnd = $mainHwnd
$process = $mainProcess

Write-Host "Using main window: PID=$($process.Id), Handle=$hwnd"

# Restore if minimized
Add-Type @"
using System;
using System.Runtime.InteropServices;
public class Win32 {
    [DllImport("user32.dll")]
    public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll")]
    public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")]
    public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);
    [DllImport("user32.dll")]
    public static extern bool IsIconic(IntPtr hWnd);
    [DllImport("user32.dll")]
    public static extern bool IsWindowVisible(IntPtr hWnd);
    [DllImport("user32.dll")]
    public static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, int nFlags);
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left; public int Top; public int Right; public int Bottom;
    }
}
"@

$isMinimized = [Win32]::IsIconic($hwnd)
if ($isMinimized) {
    Write-Host "Window is minimized, restoring..."
    [Win32]::ShowWindow($hwnd, 9)  # SW_RESTORE = 9
    Start-Sleep -Milliseconds 500
}

# Bring to front
[Win32]::SetForegroundWindow($hwnd) | Out-Null
Start-Sleep -Milliseconds 500

# Get window rect
$rect = New-Object Win32+RECT
[Win32]::GetWindowRect($hwnd, [ref]$rect) | Out-Null
$width = $rect.Right - $rect.Left
$height = $rect.Bottom - $rect.Top
Write-Host "Window size: ${width}x${height}"

if ($width -lt 100 -or $height -lt 100) {
    Write-Host "WARNING: Window size seems too small (${width}x${height})"
}

# Capture using PrintWindow
$bmp = New-Object System.Drawing.Bitmap($width, $height)
$graphics = [System.Drawing.Graphics]::FromImage($bmp)
$hdc = $graphics.GetHdc()
$result = [Win32]::PrintWindow($hwnd, $hdc, 2)  # PW_RENDERFULLCONTENT = 2
$graphics.ReleaseHdc($hdc)
$graphics.Dispose()

if (-not $result) {
    Write-Host "PrintWindow failed, using CopyFromScreen fallback..."
    $graphics = [System.Drawing.Graphics]::FromImage($bmp)
    $size = New-Object System.Drawing.Size($width, $height)
    $graphics.CopyFromScreen($rect.Left, $rect.Top, 0, 0, $size)
    $graphics.Dispose()
}

$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outputPath = "D:\projects\URT-PhoneTools\URT_PhoneTools_${timestamp}.png"
$bmp.Save($outputPath, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

Write-Host "Screenshot saved to: $outputPath"
explorer /select,"$outputPath"