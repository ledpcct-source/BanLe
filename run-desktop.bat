@echo off
chcp 65001 >nul
echo =========================================================
echo   KHOI CHAY QUAN LY QUAN CAFE / QUAN AN / SAN BAI POS
echo   Che do: Compose Desktop (Ho tro SQLite Offline)
echo =========================================================
call "%~dp0gradlew.bat" :composeApp:run
if %ERRORLEVEL% neq 0 (
    echo.
    echo [LOI] Khong the khoi chay ung dung Desktop!
    pause
)
