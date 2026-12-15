@echo off
chcp 65001 >nul
setlocal

echo ====================================================================
echo   DONG GOI BAN PORTABLE WINDOWS (CHAY KHONG CAN CAI JAVA)
echo   Ung dung: Quan Ly Quan Cafe / San The Thao / Shop Ban Le POS
echo ====================================================================
echo.

set "ROOT_DIR=%~dp0"
set "BUILD_COMPOSE_ROOT=%ROOT_DIR%composeApp\build\compose"
set "BUILD_APP_ROOT=%BUILD_COMPOSE_ROOT%\binaries\main\app"
set "BUILD_OUT_DEFAULT=%BUILD_APP_ROOT%\QuanLySanCafePOS"
set "BUILD_OUT_ALT=%ROOT_DIR%composeApp\build_portable\compose\binaries\main\app\QuanLySanCafePOS"
set "BUILD_OUT="
set "DIST_ROOT=%ROOT_DIR%dist"
set "PORTABLE_DIR=%DIST_ROOT%\QuanLySanCafePOS-Portable"
set "ZIP_FILE=%DIST_ROOT%\QuanLySanCafePOS-Portable.zip"

echo [1/3] Dang bien dich va dong goi Portable (createDistributable)...
echo       (Lan dau co the mat 1-2 phut de dong goi Java Runtime + SQLite + Ktor Server)
echo.
if exist "%BUILD_COMPOSE_ROOT%" (
    attrib -R /S /D "%BUILD_COMPOSE_ROOT%\*" >nul 2>&1
    rmdir /s /q "%BUILD_COMPOSE_ROOT%\tmp" >nul 2>&1
    rmdir /s /q "%BUILD_APP_ROOT%" >nul 2>&1
)
call "%ROOT_DIR%gradlew.bat" :composeApp:createDistributable --console=plain
if %ERRORLEVEL% equ 0 if exist "%BUILD_OUT_DEFAULT%\QuanLySanCafePOS.exe" (
    set "BUILD_OUT=%BUILD_OUT_DEFAULT%"
    goto :copy_portable
)

echo.
echo [THONG BAO] Thu muc build mac dinh bi khoa hoac xung dot quyen.
echo             Dang dong goi sang thu muc rieng (composeApp\build_portable)...
if exist "%ROOT_DIR%composeApp\build_portable\compose" (
    attrib -R /S /D "%ROOT_DIR%composeApp\build_portable\compose\*" >nul 2>&1
    rmdir /s /q "%ROOT_DIR%composeApp\build_portable\compose\tmp" >nul 2>&1
    rmdir /s /q "%ROOT_DIR%composeApp\build_portable\compose\binaries\main\app" >nul 2>&1
)
set "INIT_PORTABLE=%TEMP%\kitpos_portable_build.init.gradle.kts"
(
echo allprojects {
echo     layout.buildDirectory.set^(file^("${projectDir}/build_portable"^)^)
echo }
) > "%INIT_PORTABLE%"
call "%ROOT_DIR%gradlew.bat" :composeApp:createDistributable -I "%INIT_PORTABLE%" --console=plain
set "GRADLE_ERR=%ERRORLEVEL%"
if exist "%INIT_PORTABLE%" del /f /q "%INIT_PORTABLE%" >nul 2>&1
if not "%GRADLE_ERR%"=="0" (
    echo.
    echo [LOI] Dong goi that bai! Hay dong cua so ung dung dang mo ^(neu co^) roi thu lai.
    if /I not "%~1"=="--no-prompt" pause
    exit /b 1
)
if exist "%BUILD_OUT_ALT%\QuanLySanCafePOS.exe" (
    set "BUILD_OUT=%BUILD_OUT_ALT%"
) else (
    echo.
    echo [LOI] Khong tim thay file QuanLySanCafePOS.exe sau khi build!
    if /I not "%~1"=="--no-prompt" pause
    exit /b 1
)

:copy_portable

echo.
echo [2/3] Dang sao chep sang thu muc %PORTABLE_DIR% ...
if not exist "%DIST_ROOT%" mkdir "%DIST_ROOT%"
if exist "%PORTABLE_DIR%" (
    attrib -R /S /D "%PORTABLE_DIR%\*" >nul 2>&1
    rmdir /s /q "%PORTABLE_DIR%"
)
xcopy /E /I /Y /Q "%BUILD_OUT%" "%PORTABLE_DIR%" >nul
if %ERRORLEVEL% neq 0 (
    echo [LOI] Khong the sao chep thu muc Portable! Thu dong ung dung neu dang chay tu thu muc dist.
    if /I not "%~1"=="--no-prompt" pause
    exit /b 1
)

:: Tao file huong dan su dung nhanh trong thu muc Portable
(
echo ====================================================================
echo   HUONG DAN CHAY PORTABLE VA KET NOI DIEN THOAI TRONG MANG WI-FI
echo ====================================================================
echo.
echo 1. Chay file: QuanLySanCafePOS.exe ^(khong can cai Java^).
echo 2. Dang nhap nhanh:
echo    - Chon "SQLite May" -^> Bam "Vao ban hang ngay".
echo    - Hoac nhap: Ma quan QUAN01 / Tai khoan admin / Mat khau 123456.
echo 3. Bat May chu noi bo cho Dien thoai ket noi:
echo    - Vao Cai dat -^> Du lieu ^& Sao luu -^> Bat "Cho phep Dien thoai ket noi".
echo    - Hoac bam truc tiep nut "IP: ..." o goc tren ben phai man hinh chinh.
echo    - Khi Windows Firewall hoi quyen mang Private/Public -^> bam "Allow access".
echo 4. Tren Dien thoai ^(cung mang Wi-Fi voi may tinh^):
echo    - Chon che do "May quay" -^> Quet ma QR tren man hinh may tinh
echo      hoac bam "Tu tim IP" / nhap IP + Cong ^(mac dinh 8686^) + Ma PIN.
echo.
echo * Thu muc luu du lieu SQLite va cau hinh: %%USERPROFILE%%\.quanlysan_pos\
echo * Thu muc sao luu thu cong: %%USERPROFILE%%\Downloads\QuanLyPosBackup\
) > "%PORTABLE_DIR%\HUONG-DAN-KET-NOI.txt"

:: Tao file mo nhanh firewall (tuy chon chay voi quyen Admin neu mang bi chan)
(
echo @echo off
echo chcp 65001 ^>nul
echo echo Dang mo cong Windows Firewall cho May chu noi bo KitPOS ^(TCP 8686, UDP 8687^)...
echo netsh advfirewall firewall delete rule name="KitPOS LAN Server TCP" ^>nul 2^>^&1
echo netsh advfirewall firewall delete rule name="KitPOS LAN Discovery UDP" ^>nul 2^>^&1
echo netsh advfirewall firewall add rule name="KitPOS LAN Server TCP" dir=in action=allow protocol=TCP localport=8686
echo netsh advfirewall firewall add rule name="KitPOS LAN Discovery UDP" dir=in action=allow protocol=UDP localport=8687
echo echo Hoan tat! Neu bao "requires elevation", hay chuot phai chon "Run as administrator".
echo pause
) > "%PORTABLE_DIR%\Mo-Cong-Firewall-8686.bat"

echo.
echo [3/3] Dang nen thanh file %ZIP_FILE% de copy sang may tinh khac...
if exist "%ZIP_FILE%" del /f /q "%ZIP_FILE%"
ping -n 2 127.0.0.1 >nul
where tar >nul 2>&1
if %ERRORLEVEL% equ 0 (
    tar -a -c -f "%ZIP_FILE%" -C "%PORTABLE_DIR%" .
)
if not exist "%ZIP_FILE%" (
    powershell -NoProfile -Command "Compress-Archive -Path '%PORTABLE_DIR%\*' -DestinationPath '%ZIP_FILE%' -Force"
)
if not exist "%ZIP_FILE%" (
    echo [CANH BAO] Chua nen duoc file .zip ^(co the dang bi phan mem diet virus quet^). Ban van co the copy truc tiep thu muc %PORTABLE_DIR%
)

echo.
echo ====================================================================
echo   THANH CONG! BAN CO THE COPY SANG MAY TINH KHAC DE CHAY THU:
echo   - Thu muc chay truc tiep: %PORTABLE_DIR%\QuanLySanCafePOS.exe
echo   - File nen copy qua USB/Zalo: %ZIP_FILE%
echo ====================================================================
echo.
if /I "%~1"=="--no-prompt" goto :eof
choice /C YN /N /M "Ban co muon mo thu muc dist va chay thu ngay khong? [Y/N]: "
if errorlevel 2 goto :eof
explorer "%DIST_ROOT%"
start "" "%PORTABLE_DIR%\QuanLySanCafePOS.exe"
