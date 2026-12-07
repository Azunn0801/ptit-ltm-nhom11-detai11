@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0"

if exist "out" rmdir /s /q "out"
mkdir "out"

(for /r src %%F in (*.java) do (
    set "P=%%~F"
    set "P=!P:\=/!"
    echo "!P!"
)) > out\sources.txt

echo [BUILD] Dang bien dich ma nguon trong src\ (--release 21)...
javac --release 21 -encoding UTF-8 -cp "lib/*" -d out @out\sources.txt
if errorlevel 1 (
    echo.
    echo [ERROR] Bien dich that bai! Kiem tra loi cu phap Java o tren.
    pause
    exit /b 1
)

echo [OK] Da bien dich xong src/! Dang mo Server ^& Client...
start "DeTai11 - UDP Server" java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.server.ServerFrame
timeout /t 1 /nobreak >nul
start "DeTai11 - UDP Client" java --enable-native-access=ALL-UNNAMED -cp "out;lib/*" ptit.ltm.detai11.client.ClientFrame
