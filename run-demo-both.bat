@echo off
setlocal
cd /d "%~dp0"
if not exist "out\ptit\ltm\detai11\server\ServerFrame.class" (
    powershell -ExecutionPolicy Bypass -File "%~dp0build-and-test.ps1"
    if errorlevel 1 exit /b 1
)
start "DeTai11 - UDP Server" java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.server.ServerFrame
timeout /t 1 /nobreak >nul
start "DeTai11 - UDP Client" java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.client.ClientFrame
