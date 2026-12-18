@echo off
echo Creating desktop shortcut...
powershell -Command "
\ = New-Object -ComObject WScript.Shell
\ = \.CreateShortcut('\C:\Users\ziad elfky\Desktop\URT Phone Tools.lnk')
\.TargetPath = '%CD%\URT-PhoneTools.exe'
\.WorkingDirectory = '%CD%'
\.Description = 'Universal Remote Toolkit - Phone Tools'
\.Save()
"
echo Shortcut created on Desktop.
pause
