<# 
.SYNOPSIS
    Build and create installer for URT Phone Tools

.DESCRIPTION
    Compiles the Rust application in release mode and creates a Windows installer
    using Inno Setup or a simple zip package.
#>

param(
    [switch]$CreateInstaller,
    [string]$OutputDir = "D:\projects\URT-PhoneTools\dist"
)

$ErrorActionPreference = "Stop"

Write-Host "╔══════════════════════════════════════════════════════════════╗" -ForegroundColor Cyan
Write-Host "║  URT Phone Tools - Build & Package Script                     ║" -ForegroundColor Cyan
Write-Host "╚══════════════════════════════════════════════════════════════╝" -ForegroundColor Cyan

# Build in release mode
Write-Host "`n[1/4] Building release binary..." -ForegroundColor Yellow
cmd /c "cd D:\projects\URT-PhoneTools && cargo build --release 2>&1"
if ($LASTEXITCODE -ne 0) {
    Write-Error "Build failed!"
    exit 1
}
Write-Host "  ✓ Build successful" -ForegroundColor Green

# Find the binary
$binaryPath = "D:\projects\URT-PhoneTools\target\release\urt-phonetools.exe"
if (-not (Test-Path $binaryPath)) {
    Write-Error "Binary not found at $binaryPath"
    exit 1
}

Write-Host "`n[2/4] Preparing distribution files..." -ForegroundColor Yellow
$distDir = "$OutputDir\URT-PhoneTools-v1.0.0"
if (Test-Path $distDir) { Remove-Item -Recurse -Force $distDir }
New-Item -ItemType Directory -Force -Path $distDir | Out-Null

# Copy binary
Copy-Item $binaryPath -Destination "$distDir\URT-PhoneTools.exe"
Write-Host "  ✓ Binary copied" -ForegroundColor Green

# Create README
@"
URT Phone Tools v1.0.0
======================

Universal Remote Toolkit - Phone Camera, Mic, Screen, KDE Connect

FEATURES:
📷 Phone Camera - Stream phone camera to PC via WebRTC
🎤 Microphone - Use phone as wireless microphone
📺 Screen Mirroring - View & control phone via scrcpy
🔗 KDE Connect - Clipboard, notifications, files, SMS, battery

REQUIREMENTS:
• Windows 10/11 (64-bit)
• Phone with Android 7.0+
• USB cable (for ADB) or same WiFi network

INSTALLATION:
1. Install ADB: https://developer.android.com/studio/releases/platform-tools
2. Install scrcpy: https://github.com/Genymobile/scrcpy/releases/latest
3. Install KDE Connect: https://kdeconnect.kde.org/ (optional)
4. Run URT-PhoneTools.exe

USAGE:
1. Enable USB Debugging on phone (Settings > Developer Options)
2. Connect phone via USB
3. Allow USB debugging prompt on phone
4. Launch URT-PhoneTools.exe
5. Click "Refresh Devices"
6. Select your device
7. Click Camera/Mic/Screen/KDE Connect buttons

TROUBLESHOOTING:
• No devices found: Enable USB Debugging, check ADB (run 'adb devices')
• scrcpy not working: Install scrcpy from GitHub releases
• KDE Connect not pairing: Ensure both devices on same WiFi
• Camera/Mic not working: Check Windows privacy settings

SUPPORT:
GitHub: https://github.com/urt/urt-phonetools
Issues: https://github.com/urt/urt-phonetools/issues

LICENSE: GPL-3.0-or-later
Based on: RustDesk, scrcpy, KDE Connect, egui
"@ | Set-Content -Path "$distDir\README.txt" -Encoding UTF8

# Create uninstall script
@"
@echo off
echo Uninstalling URT Phone Tools...
taskkill /f /im "URT-PhoneTools.exe" 2>nul
rmdir /s /q "%~dp0"
echo Uninstall complete.
pause
"@ | Set-Content -Path "$distDir\uninstall.bat" -Encoding ASCII

# Create desktop shortcut creator
@"
@echo off
echo Creating desktop shortcut...
powershell -Command "
\$shell = New-Object -ComObject WScript.Shell
\$shortcut = \$shell.CreateShortcut('\$env:USERPROFILE\Desktop\URT Phone Tools.lnk')
\$shortcut.TargetPath = '%CD%\URT-PhoneTools.exe'
\$shortcut.WorkingDirectory = '%CD%'
\$shortcut.Description = 'Universal Remote Toolkit - Phone Tools'
\$shortcut.Save()
"
echo Shortcut created on Desktop.
pause
"@ | Set-Content -Path "$distDir\create_shortcut.bat" -Encoding ASCII

Write-Host "  ✓ Distribution files ready" -ForegroundColor Green

# Create ZIP package
Write-Host "`n[3/4] Creating ZIP package..." -ForegroundColor Yellow
$zipPath = "$OutputDir\URT-PhoneTools-v1.0.0-windows.zip"
if (Test-Path $zipPath) { Remove-Item $zipPath }
Compress-Archive -Path "$distDir\*" -DestinationPath $zipPath -Force
Write-Host "  ✓ ZIP created: $zipPath" -ForegroundColor Green

# Create Inno Setup installer if requested
if ($CreateInstaller) {
    Write-Host "`n[4/4] Creating Inno Setup installer..." -ForegroundColor Yellow
    
    $issContent = @"
; URT Phone Tools Inno Setup Script
#define MyAppName "URT Phone Tools"
#define MyAppVersion "1.0.0"
#define MyAppPublisher "URT Team"
#define MyAppURL "https://github.com/urt/urt-phonetools"
#define MyAppExeName "URT-PhoneTools.exe"

[Setup]
AppId={{{8F3E2D1A-4B5C-6D7E-8F9A-0B1C2D3E4F5H}}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppPublisher={#MyAppPublisher}
AppPublisherURL={#MyAppURL}
AppSupportURL={#MyAppURL}
AppUpdatesURL={#MyAppURL}
DefaultDirName={autopf}\{#MyAppName}
DisableProgramGroupPage=yes
LicenseFile=README.txt
OutputDir=.
OutputBaseFilename=URT-PhoneTools-Setup-v{#MyAppVersion}
SetupIconFile=URT-PhoneTools.exe
UninstallDisplayIcon=URT-PhoneTools.exe
Compression=lzma
SolidCompression=yes
WizardStyle=modern
PrivilegesRequired=lowest

[Languages]
Name: "english"; MessagesFile: "compiler:Default.isl"

[Tasks]
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked
Name: "quicklaunchicon"; Description: "{cm:CreateQuickLaunchIcon}"; GroupDescription: "{cm:AdditionalIcons}"; Flags: unchecked; OnlyBelowVersion: 0,6.1

[Files]
Source: "URT-PhoneTools.exe"; DestDir: "{app}"; Flags: ignoreversion
Source: "README.txt"; DestDir: "{app}"; Flags: ignoreversion
Source: "uninstall.bat"; DestDir: "{app}"; Flags: ignoreversion
Source: "create_shortcut.bat"; DestDir: "{app}"; Flags: ignoreversion

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{group}\{cm:UninstallProgram,{#MyAppName}}"; Filename: "{uninstallexe}"
Name: "{commondesktop}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon
Name: "{userappdata}\Microsoft\Internet Explorer\Quick Launch\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: quicklaunchicon

[Run]
Filename: "{app}\create_shortcut.bat"; Description: "{cm:LaunchProgram,{#StringChange(MyAppName, '&', '&&')}}"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
Type: filesandordirs; Name: "{app}"
"@
    
    Set-Content -Path "$distDir\setup.iss" -Value $issContent -Encoding UTF8
    
    # Check if Inno Setup is available
    $innopath = "C:\Program Files (x86)\Inno Setup 6\ISCC.exe"
    if (Test-Path $innopath) {
        Write-Host "  Building installer with Inno Setup..." -ForegroundColor Yellow
        & $innopath "$distDir\setup.iss"
        Write-Host "  ✓ Installer created" -ForegroundColor Green
    } else {
        Write-Warning "Inno Setup not found. Skipping installer creation."
        Write-Host "  Download from: https://jrsoftware.org/isdl.php" -ForegroundColor Yellow
    }
}

Write-Host "`n╔══════════════════════════════════════════════════════════════╗" -ForegroundColor Cyan
Write-Host "║  BUILD COMPLETE!                                             ║" -ForegroundColor Cyan
Write-Host "╚══════════════════════════════════════════════════════════════╝" -ForegroundColor Cyan
Write-Host ""
Write-Host "Distribution folder: $distDir" -ForegroundColor White
Write-Host "ZIP package: $zipPath" -ForegroundColor White
if ($CreateInstaller -and (Test-Path "C:\Program Files (x86)\Inno Setup 6\ISCC.exe")) {
    Write-Host "Installer: $distDir\URT-PhoneTools-Setup-v1.0.0.exe" -ForegroundColor White
}
Write-Host ""
Write-Host "To install: Run create_shortcut.bat or copy folder to desired location" -ForegroundColor Yellow