@echo off
chcp 65001 >nul
setlocal
set PORT=%1
if "%PORT%"=="" set PORT=8080
powershell -ExecutionPolicy Bypass -File "%~dp0run.ps1" -Port %PORT%
endlocal
