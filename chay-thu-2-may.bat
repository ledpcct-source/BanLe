@echo off
chcp 65001 >nul
setlocal

set "ROOT_DIR=%~dp0"
set "EXE_PATH=%ROOT_DIR%dist\QuanLySanCafePOS-Portable\QuanLySanCafePOS.exe"

if not exist "%EXE_PATH%" (
    echo [THONG BAO] Chua co ban Portable, dang build tu dong...
    call "%ROOT_DIR%build-portable.bat" --no-prompt
)

echo ====================================================================
echo   CHAY SONG SONG 2 UNG DUNG DE TEST KET NOI NOI BO (LAN):
echo   1. May chu chinh (PC SQLite + LAN Server tren cong 8686)
echo   2. App mo phong Dien thoai Android (che do May quay, kho luu rieng)
echo ====================================================================
echo.

start "" "%EXE_PATH%"
ping -n 3 127.0.0.1 >nul
start "" "%EXE_PATH%" --role=android-sim --allow-multi-instance --connect-host=127.0.0.1 --connect-port=8686

echo [OK] Da mo ca 2 cua so ung dung!
echo  - Tren cua so May chu PC: Dang nhap -^> Bấm dải "IP: ..." goc tren de Bat May chu va xem ma PIN.
echo  - Tren cua so Mo phong Android: Bam "Tu tim IP" -^> Nhap ma PIN cua May chu -^> Dang nhap.
echo  - Nhat ky log luu tai:
echo      + May chu PC: %%USERPROFILE%%\.quanlysan_pos\logs\
echo      + Mo phong Android: %%USERPROFILE%%\.quanlysan_pos_android_sim\logs\
