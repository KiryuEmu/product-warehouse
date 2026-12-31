@echo off
rem Windows wrapper that avoids PowerShell execution-policy prompts: migrate.cmd --help
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0migrate.ps1" %*
exit /b %ERRORLEVEL%
