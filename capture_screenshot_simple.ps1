<#
.SYNOPSIS
Capture screenshot of URT Phone Tools window
#>

Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

# Find the window
$process = Get-Process -Name "urt-phonetools" | Select-Object -First 1
if (-not $process) {
    Write-Host "ERROR: urt-phonetools process not found!"
    exit 1
}

$hwnd = $process.MainWindowHandle
if ($hwnd -eq [IntPtr]::Zero -or $hwnd -eq 0) {
    Write-Host "ERROR: Window handle is zero!"
    exit 1
}

Write-Host "Found window handle: $hwnd"

# Get window rect using Win32 API
Add-Type @"
using System;
using System.Runtime.InteropServices;
public class Win32 {
    [DllImport("user32.dll")]
    public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    [DllImport("user32.dll")]
    public static extern bool SetForegroundWindow(IntPtr hWnd);
    [DllImport("user32.dll")]
    public static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, int nFlags);
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left; public int Top; public int Right; public int Bottom;
    }
}
"@

# Get window rect
$rect = New-Object Win32+RECT
[Win32]::GetWindowRect($hwnd, [ref]$rect) | Out-Null
$width = $rect.Right - $rect.Left
$height = $rect.Bottom - $rect.Top
Write-Host "Window size: ${width}x${height}"

# Bring to front
[Win32]::SetForegroundWindow($hwnd) | Out-Null
Start-Sleep -Milliseconds 500

# Capture using PrintWindow
$bmp = New-Object System.Drawing.Bitmap($width, $height)
$graphics = [System.Drawing.Graphics]::FromImage($bmp)
$hdc = $graphics.GetHdc()
$result = [Win32]::PrintWindow($hwnd, $hdc, 2)
$graphics.ReleaseHdc($hdc)
$graphics.Dispose()

if (-not $result) {
    Write-Host "PrintWindow failed, using CopyFromScreen fallback..."
    $graphics = [System.Drawing.Graphics]::FromImage($bmp)
    $size = New-Object System.Drawing.Size($width, $height)
    $graphics.CopyFromScreen(0, 0, 0, 0, $size)
    $graphics.Dispose()
}

$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outputPath = "D:\projects\URT-PhoneTools\URT_PhoneTools_${timestamp}.png"
$bmp.Save($outputPath, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

Write-Host "Screenshot saved to: $outputPath"
explorer /select,"$outputPath"