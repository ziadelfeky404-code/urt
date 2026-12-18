<#
.SYNOPSIS
Capture screenshot of URT Phone Tools window
#>

Add-Type @"
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;

public class ScreenCapture {
    [DllImport("user32.dll")]
    public static extern IntPtr FindWindow(string lpClassName, string lpWindowName);
    
    [DllImport("user32.dll")]
    public static extern bool GetWindowRect(IntPtr hWnd, out RECT lpRect);
    
    [DllImport("user32.dll")]
    public static extern bool SetForegroundWindow(IntPtr hWnd);
    
    [DllImport("user32.dll")]
    public static extern bool PrintWindow(IntPtr hWnd, IntPtr hdcBlt, int nFlags);
    
    [DllImport("user32.dll")]
    public static extern bool IsWindowVisible(IntPtr hWnd);
    
    [StructLayout(LayoutKind.Sequential)]
    public struct RECT {
        public int Left;
        public int Top;
        public int Right;
        public int Bottom;
    }
}
"@

# Find the URT Phone Tools window
$windowTitle = "URT Phone Tools"
$hwnd = [ScreenCapture]::FindWindow($null, $windowTitle)

if ($hwnd -eq IntPtr::Zero) {
    Write-Host "Window not found. Trying partial match..."
    # Try to find by partial title
    Add-Type @"
using System;
using System.Runtime.InteropServices;
public class WindowEnum {
    [DllImport("user32.dll")]
    public static extern bool EnumWindows(EnumWindowsProc lpEnumFunc, IntPtr lParam);
    [DllImport("user32.dll")]
    public static extern int GetWindowText(IntPtr hWnd, System.Text.StringBuilder lpString, int nMaxCount);
    [DllImport("user32.dll")]
    public static extern bool IsWindowVisible(IntPtr hWnd);
    public delegate bool EnumWindowsProc(IntPtr hWnd, IntPtr lParam);
}
"@
    
    $windows = @()
    [WindowEnum]::EnumWindows({
        param($hwnd, $lParam)
        if ([WindowEnum]::IsWindowVisible($hwnd)) {
            $sb = New-Object System.Text.StringBuilder(256)
            [WindowEnum]::GetWindowText($hwnd, $sb, 256) | Out-Null
            $title = $sb.ToString()
            if ($title -like "*URT Phone Tools*") {
                $global:foundHwnd = $hwnd
                return $false
            }
        }
        return $true
    }, IntPtr::Zero) | Out-Null
    
    $hwnd = $global:foundHwnd
}

if ($hwnd -eq IntPtr::Zero -or $hwnd -eq 0) {
    Write-Host "ERROR: URT Phone Tools window not found!"
    Write-Host "Make sure the application is running and visible."
    exit 1
}

Write-Host "Found window handle: $hwnd"

# Bring window to front
[ScreenCapture]::SetForegroundWindow($hwnd) | Out-Null
Start-Sleep -Milliseconds 500

# Get window dimensions
$rect = New-Object ScreenCapture+RECT
[ScreenCapture]::GetWindowRect($hwnd, [ref]$rect) | Out-Null

$width = $rect.Right - $rect.Left
$height = $rect.Bottom - $rect.Top

Write-Host "Window size: ${width}x${height}"

# Capture using PrintWindow (works for hardware-accelerated windows)
$bmp = New-Object System.Drawing.Bitmap($width, $height)
$graphics = [System.Drawing.Graphics]::FromImage($bmp)
$hdc = $graphics.GetHdc()

# PW_RENDERFULLCONTENT = 0x00000002
$result = [ScreenCapture]::PrintWindow($hwnd, $hdc, 2)

$graphics.ReleaseHdc($hdc)
$graphics.Dispose()

if (-not $result) {
    Write-Host "PrintWindow failed, trying BitBlt fallback..."
    $hdcScreen = [System.Drawing.Graphics]::FromHwnd(IntPtr::Zero).GetHdc()
    $hdcMem = $graphics.GetHdc()
    [System.Runtime.InteropServices.Marshal]::Copy($hdcScreen, 0, $hdcMem, 1) | Out-Null
    # Fallback to simple copy
    $graphics.CopyFromScreen($rect.Left, $rect.Top, 0, 0, New-Object System.Drawing.Size($width, $height), [System.Drawing.CopyPixelOperation]::SourceCopy)
}

# Save screenshot
$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outputPath = "D:\projects\URT-PhoneTools\URT_PhoneTools_${timestamp}.png"
$bmp.Save($outputPath, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

Write-Host "Screenshot saved to: $outputPath"

# Open the folder
explorer /select,"$outputPath"