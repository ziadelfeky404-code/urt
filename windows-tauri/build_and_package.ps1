<#
.SYNOPSIS
    Build the self-contained URT Phone Tools (Tauri) EXE and package it.
.DESCRIPTION
    ADB and scrcpy are embedded into the EXE at compile time. On first run the
    app extracts them to %LOCALAPPDATA%\URT-PhoneTools\tools automatically.
#>
$ErrorActionPreference = "Stop"

Write-Host "[1/3] Building release EXE (this embeds ADB + scrcpy, ~30MB)..." -ForegroundColor Yellow
Push-Location "D:\projects\URT-PhoneTools\windows-tauri\src-tauri"
cargo build --release
if ($LASTEXITCODE -ne 0) { Pop-Location; throw "Build failed" }
Pop-Location

$src = "D:\projects\URT-PhoneTools\windows-tauri\src-tauri\target\release\urt-tauri.exe"
if (-not (Test-Path $src)) { throw "EXE not found: $src" }

Write-Host "[2/3] Copying to delivery locations..." -ForegroundColor Yellow
$deliveries = @(
    "D:\projects\URT-PhoneTools\URT-PhoneTools-Tauri.exe",
    "D:\projects\URT-PhoneTools\dist\URT-PhoneTools-v1.0.0\URT-PhoneTools-Tauri.exe"
)
foreach ($d in $deliveries) {
    New-Item -ItemType Directory -Force -Path (Split-Path $d) | Out-Null
    Copy-Item -Force $src $d
}

Write-Host "[3/3] Creating ZIP..." -ForegroundColor Yellow
$zip = "D:\projects\URT-PhoneTools\dist\URT-PhoneTools-v1.0.0-windows.zip"
if (Test-Path $zip) { Remove-Item -Force $zip }
Compress-Archive -Force -Path "D:\projects\URT-PhoneTools\dist\URT-PhoneTools-v1.0.0\*" -DestinationPath $zip

Get-Item $src, $deliveries[0], $zip | Select-Object Name, Length, LastWriteTime | Format-Table -AutoSize
Write-Host "Done. Run URT-PhoneTools-Tauri.exe directly - no extra downloads needed." -ForegroundColor Green
