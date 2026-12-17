@echo off
chcp 65001 >nul
setlocal

echo ====================================================================
echo   BUILD FILE APK ANDROID - QUAN LY QUAN CAFE / SAN / SHOP BAN LE POS
echo   (Ho tro ket noi Wi-Fi May quay, QR Scanner, SQLite Offline)
echo ====================================================================
echo.

set "ROOT_DIR=%~dp0"
set "APK_SRC_DEFAULT=%ROOT_DIR%composeApp\build\outputs\apk\release\composeApp-release.apk"
set "APK_SRC_ALT=%ROOT_DIR%composeApp\build_apk\outputs\apk\release\composeApp-release.apk"
set "DIST_ROOT=%ROOT_DIR%dist"
set "APK_OUT=%DIST_ROOT%\QuanLySanCafePOS-Release.apk"
set "APK_OUT_LEGACY=%DIST_ROOT%\QuanLySanCafePOS-Debug.apk"
set "ADB_EXE=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
set "APK_FOUND="
set "NO_PROMPT=0"
set "PROD_GRADLE_ARG="
set "BUILD_FLAVOR_DESC=Theo bien AppConfig.IS_PRODUCTION_BUILD trong ma nguon"

for %%A in (%*) do (
    if /I "%%~A"=="--no-prompt" set "NO_PROMPT=1"
    if /I "%%~A"=="--prod" (
        set "PROD_GRADLE_ARG=-PproductionBuild=true"
        set "BUILD_FLAVOR_DESC=PRODUCTION (Chi che do cuc don gian - Ban hang don)"
    )
    if /I "%%~A"=="--test" (
        set "PROD_GRADLE_ARG=-PproductionBuild=false"
        set "BUILD_FLAVOR_DESC=TEST (Mo du 4 che do van hanh de kiem thu)"
    )
)

echo [CHE DO BUILD] %BUILD_FLAVOR_DESC%
echo [1/4] Dang bien dich, lam roi ma R8/ProGuard va ky file APK Public Release (:composeApp:assembleRelease)...
echo.
if exist "%ROOT_DIR%composeApp\build" (
    attrib -R /S /D "%ROOT_DIR%composeApp\build\*" >nul 2>&1
    rmdir /s /q "%ROOT_DIR%composeApp\build\intermediates\merged_res_blame_folder" >nul 2>&1
)
if exist "%APK_SRC_DEFAULT%" del /f /q "%APK_SRC_DEFAULT%" >nul 2>&1
if exist "%APK_SRC_ALT%" del /f /q "%APK_SRC_ALT%" >nul 2>&1
if exist "%APK_OUT%" del /f /q "%APK_OUT%" >nul 2>&1

call "%ROOT_DIR%gradlew.bat" :composeApp:assembleRelease %PROD_GRADLE_ARG% "-Pkotlin.daemon.jvmargs=-Xmx3584M" --no-parallel --console=plain
if %ERRORLEVEL% equ 0 if exist "%APK_SRC_DEFAULT%" (
    set "APK_FOUND=%APK_SRC_DEFAULT%"
    goto :copy_apk
)

echo.
echo [THONG BAO] Thu muc build mac dinh dang bi khoa hoac xung dot quyen.
echo             Dang build sang thu muc rieng (composeApp\build_apk)...
if exist "%ROOT_DIR%composeApp\build_apk" (
    attrib -R /S /D "%ROOT_DIR%composeApp\build_apk\*" >nul 2>&1
    rmdir /s /q "%ROOT_DIR%composeApp\build_apk\intermediates\merged_res_blame_folder" >nul 2>&1
)
set "INIT_FILE=%TEMP%\kitpos_apk_build.init.gradle.kts"
(
echo allprojects {
echo     layout.buildDirectory.set^(file^("${projectDir}/build_apk"^)^)
echo }
) > "%INIT_FILE%"

call "%ROOT_DIR%gradlew.bat" :composeApp:assembleRelease -I "%INIT_FILE%" -PskipVersionBump=true %PROD_GRADLE_ARG% "-Pkotlin.daemon.jvmargs=-Xmx3584M" --no-parallel --console=plain
set "GRADLE_ERR=%ERRORLEVEL%"
if exist "%INIT_FILE%" del /f /q "%INIT_FILE%" >nul 2>&1

if not "%GRADLE_ERR%"=="0" (
    echo.
    echo [LOI] Build APK that bai! Vui long kiem tra log loi phia tren.
    if "%NO_PROMPT%"=="0" pause
    exit /b 1
)

if exist "%APK_SRC_ALT%" (
    set "APK_FOUND=%APK_SRC_ALT%"
) else (
    echo [LOI] Khong tim thay file APK sau khi build!
    if "%NO_PROMPT%"=="0" pause
    exit /b 1
)

:copy_apk
set "VER_MAJOR=1"
set "VER_MINOR=0"
set "VER_PATCH=1"
set "VER_CODE=2"
if exist "%ROOT_DIR%version.properties" (
    for /f "usebackq tokens=1,2 delims==" %%A in ("%ROOT_DIR%version.properties") do (
        if /I "%%A"=="VERSION_MAJOR" set "VER_MAJOR=%%B"
        if /I "%%A"=="VERSION_MINOR" set "VER_MINOR=%%B"
        if /I "%%A"=="VERSION_PATCH" set "VER_PATCH=%%B"
        if /I "%%A"=="VERSION_CODE" set "VER_CODE=%%B"
    )
)
set "APP_VER=%VER_MAJOR%.%VER_MINOR%.%VER_PATCH%"
set "APK_VER_OUT=%DIST_ROOT%\QuanLySanCafePOS-v%APP_VER%.apk"

echo.
echo [2/4] Dang sao chep APK v%APP_VER% (build %VER_CODE%) sang thu muc dist...
if not exist "%DIST_ROOT%" mkdir "%DIST_ROOT%"
copy /Y "%APK_FOUND%" "%APK_VER_OUT%" >nul
copy /Y "%APK_FOUND%" "%APK_OUT%" >nul
copy /Y "%APK_FOUND%" "%APK_OUT_LEGACY%" >nul
if %ERRORLEVEL% neq 0 (
    echo [LOI] Khong sao chep duoc file APK sang %APK_VER_OUT%
    if "%NO_PROMPT%"=="0" pause
    exit /b 1
)

echo [3/4] Dang kiem tra toan ven cau truc ZIP va chu ky APK...
powershell -NoProfile -Command "Add-Type -AssemblyName System.IO.Compression.FileSystem; $p = $env:APK_VER_OUT; $z = [System.IO.Compression.ZipFile]::OpenRead($p); $hasManifest = $null -ne $z.GetEntry('AndroidManifest.xml'); $hasDex = $null -ne $z.GetEntry('classes.dex'); $cnt = $z.Entries.Count; $z.Dispose(); if (-not ($hasManifest -and $hasDex -and $cnt -gt 10)) { throw 'Thieu thanh phan bat buoc trong APK' }; Write-Host ('[OK] Cau truc ZIP hop le (' + $cnt + ' muc, co AndroidManifest.xml & classes.dex).')"
if %ERRORLEVEL% neq 0 (
    echo [LOI] File APK bi hong cau truc ZIP/EOCD! Dang xoa file loi...
    del /f /q "%APK_VER_OUT%" >nul 2>&1
    del /f /q "%APK_OUT%" >nul 2>&1
    if "%NO_PROMPT%"=="0" pause
    exit /b 1
)

set "APKSIGNER_BAT="
if exist "%LOCALAPPDATA%\Android\Sdk\build-tools" (
    for /f "delims=" %%D in ('dir /b /ad /o-n "%LOCALAPPDATA%\Android\Sdk\build-tools" 2^>nul') do (
        if not defined APKSIGNER_BAT if exist "%LOCALAPPDATA%\Android\Sdk\build-tools\%%D\apksigner.bat" (
            set "APKSIGNER_BAT=%LOCALAPPDATA%\Android\Sdk\build-tools\%%D\apksigner.bat"
        )
    )
)
if defined APKSIGNER_BAT (
    call "%APKSIGNER_BAT%" verify "%APK_VER_OUT%" >nul 2>&1
    if %ERRORLEVEL% neq 0 (
        echo [LOI] Kiem tra chu ky APK ^(apksigner^) that bai! Dang xoa file loi...
        del /f /q "%APK_VER_OUT%" >nul 2>&1
        del /f /q "%APK_OUT%" >nul 2>&1
        if "%NO_PROMPT%"=="0" pause
        exit /b 1
    )
    echo [OK] Chu ky APK ^(apksigner verify^) hop le!
)

echo.
echo ====================================================================
echo   THANH CONG! FILE APK v%APP_VER% (Build %VER_CODE%) SAN SANG CAI DAT:
echo   - File APK theo version: %APK_VER_OUT%
echo   - File APK ban moi nhat: %APK_OUT%
echo ====================================================================
echo.

if "%NO_PROMPT%"=="1" goto :eof

if exist "%ADB_EXE%" (
    echo [4/4] Kiem tra dien thoai Android cam cap USB ^(ADB^)...
    "%ADB_EXE%" devices
    echo.
    choice /C YN /N /M "Ban co muon cai dat & mo app len dien thoai dang cam cap USB khong? [Y/N]: "
    if not errorlevel 2 (
        "%ADB_EXE%" install -r "%APK_OUT%"
        if %ERRORLEVEL% equ 0 (
            "%ADB_EXE%" shell monkey -p com.kitsoft.quanlysan -c android.intent.category.LAUNCHER 1 >nul 2>&1
            echo [OK] Da cai dat va mo ung dung tren dien thoai!
        ) else (
            echo [LOI] Khong cai duoc qua USB. Hay mo thu muc dist va gui file APK qua Zalo/USB.
            explorer "%DIST_ROOT%"
        )
        pause
        goto :eof
    )
)

choice /C YN /N /M "Ban co muon mo thu muc dist chua file APK khong? [Y/N]: "
if not errorlevel 2 explorer "%DIST_ROOT%"
