@echo off
echo Uninstalling URT Phone Tools...
taskkill /f /im "URT-PhoneTools.exe" 2>nul
rmdir /s /q "%~dp0"
echo Uninstall complete.
pause
