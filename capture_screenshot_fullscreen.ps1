<#
.SYNOPSIS
Capture full screen
#>

Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms

$bounds = [System.Windows.Forms.Screen]::PrimaryScreen.Bounds
$width = $bounds.Width
$height = $bounds.Height

Write-Host "Screen size: ${width}x${height}"

$bmp = New-Object System.Drawing.Bitmap($width, $height)
$graphics = [System.Drawing.Graphics]::FromImage($bmp)
$size = New-Object System.Drawing.Size($width, $height)
$graphics.CopyFromScreen(0, 0, 0, 0, $size)
$graphics.Dispose()

$timestamp = Get-Date -Format "yyyyMMdd_HHmmss"
$outputPath = "D:\projects\URT-PhoneTools\URT_PhoneTools_FullScreen_${timestamp}.png"
$bmp.Save($outputPath, [System.Drawing.Imaging.ImageFormat]::Png)
$bmp.Dispose()

Write-Host "Full screen screenshot saved to: $outputPath"
explorer /select,"$outputPath"