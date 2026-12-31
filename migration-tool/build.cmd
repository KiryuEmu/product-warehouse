@echo off
rem Build and test the migration tool; forwards arguments to build.ps1 (e.g. -Offline -Maven "D:\...\mvn.cmd").
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0build.ps1" %*
exit /b %ERRORLEVEL%
