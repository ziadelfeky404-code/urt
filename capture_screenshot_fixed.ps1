<#
.SYNOPSIS
Capture screenshot of URT Phone Tools window
#>

Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

# Find the URT Phone Tools process
$processes = Get-Process -Name "urt-phonetools" | Where-Object { $_.MainWindowTitle -like "*URT Phone Tools*" }
if (-not $processes) {
    Write-Host "ERROR: No URT Phone Tools window found!"
    Write-Host "Running processes:"
    Get-Process -Name "urt-phonetools" | Format-Table Id, ProcessName, MainWindowTitle -AutoSize
    exit 1
}

$process = $processes | Select-Object -First 1
$hwnd = $process.MainWindowHandle

if ($hwnd -eq [IntPtr]::Zero -or $hwnd -eq 0) {
    Write-Host "ERROR: Window handle is zero!"
    exit 1
}

Write-Host "Found process: $($process.ProcessName) (PID: $($process.Id))"
Write-Host "Window Title: $($process.MainWindowTitle)"
Write-Host "Window Handle: $hwnd"

# Check if window is minimized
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
    public static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, int nFlags);
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left; public int Top; public int Right; public int Bottom;
    }
}
"@

# Check if minimized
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
    Write-Host "Window might be minimized or not fully rendered"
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