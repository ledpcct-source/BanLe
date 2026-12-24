@echo off
setlocal
set "SELF_BAT=%~f0"
set "BUILD_MSI_ARGS=%*"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "$raw = [System.IO.File]::ReadAllText($env:SELF_BAT, [System.Text.Encoding]::UTF8); $marker = '# === ' + 'PS_MAIN_START ==='; $idx = $raw.IndexOf($marker); if ($idx -lt 0) { throw 'Missing PS_MAIN_START block in build_msi.bat' }; $sb = [scriptblock]::Create($raw.Substring($idx)); & $sb"
set "PS_EXIT=%ERRORLEVEL%"
exit /b %PS_EXIT%

# === PS_MAIN_START ===
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

# ==============================================================================
# CAU HINH DONG GOI BO CAI WINDOWS MSI (GUI TRUC TIEP CHO KHACH CAI DAT)
#   Nha phat hanh (Vendor) : PIC2AI
#   Nhom Start Menu        : PIC2AI
#   Upgrade UUID co dinh   : 9B7E4D2C-51A8-4F36-9E12-78C4A0B3D6E9
#   Kieu cai dat           : Per-User (khong doi quyen Admin, tu nang cap de ban cu)
# ==============================================================================
$MSI_APP_DISPLAY_NAME = "Ban Le POS"
$MSI_VENDOR           = "PIC2AI"
$MSI_UPGRADE_UUID     = "9B7E4D2C-51A8-4F36-9E12-78C4A0B3D6E9"
$MSI_FILE_PREFIX      = "BanLe-Setup"

# ==============================================================================
# PHAN TICH THAM SO DONG LENH
#   --prod         : Build Production (-PproductionBuild=true)
#   --test         : Build Full 4 che do (-PproductionBuild=false)
#   --keep-version : Giu nguyen version hien tai trong version.properties (khong +1)
#   --minor        : Tang VERSION_MINOR (+1) va reset VERSION_PATCH = 0
#   --major        : Tang VERSION_MAJOR (+1) va reset MINOR = 0, PATCH = 0
#   --no-prompt    : Chay tu dong khong hoi mo thu muc cuoi cung (dung cho CI)
# ==============================================================================
$rawArgs = if ($env:BUILD_MSI_ARGS) {
    ($env:BUILD_MSI_ARGS -split '\s+') | Where-Object { $_ -ne "" }
} else {
    @()
}

$noPrompt        = $false
$keepVersion     = $false
$bumpMode        = "PATCH"
$prodGradleArg   = ""
$buildFlavorDesc = "Theo bien AppConfig.IS_PRODUCTION_BUILD trong ma nguon"
$buildModeTag    = "DEFAULT"

foreach ($a in $rawArgs) {
    $cleanArg = $a.Trim('"').ToLowerInvariant()
    switch ($cleanArg) {
        "--no-prompt"    { $noPrompt = $true }
        "--keep-version" { $keepVersion = $true }
        "--minor"        { $bumpMode = "MINOR" }
        "--major"        { $bumpMode = "MAJOR" }
        "--prod" {
            $prodGradleArg = "-PproductionBuild=true"
            $buildFlavorDesc = "PRODUCTION (Che do Ban hang don - Phieu Hoa Don)"
            $buildModeTag = "PROD"
        }
        "--test" {
            $prodGradleArg = "-PproductionBuild=false"
            $buildFlavorDesc = "FULL POS (Day du 4 che do van hanh & 6 mo hinh)"
            $buildModeTag = "FULL"
        }
    }
}

$rootDir = Split-Path -Parent $env:SELF_BAT
Set-Location $rootDir

$utf8NoBom = New-Object System.Text.UTF8Encoding($false)

Write-Host "======================================================================" -ForegroundColor Cyan
Write-Host "  DONG GOI BO CAI WINDOWS MSI (CAI DAT TRUC TIEP KHONG CAN JAVA)" -ForegroundColor Cyan
Write-Host "  Ung dung     : $MSI_APP_DISPLAY_NAME ($MSI_VENDOR)" -ForegroundColor Cyan
Write-Host "  Upgrade UUID : $MSI_UPGRADE_UUID" -ForegroundColor Cyan
Write-Host "  Che do build : $buildFlavorDesc" -ForegroundColor Cyan
Write-Host "======================================================================" -ForegroundColor Cyan
Write-Host ""

# ==============================================================================
# BUOC 0: KIEM TRA VA TU DONG BO SUNG WIX TOOLSET V3 (CANDLE.EXE & LIGHT.EXE)
# ==============================================================================
function Ensure-WixToolsetV3 {
    $candleCmd = Get-Command "candle.exe" -ErrorAction SilentlyContinue
    $lightCmd  = Get-Command "light.exe" -ErrorAction SilentlyContinue
    if ($candleCmd -and $lightCmd) {
        return (Split-Path -Parent $candleCmd.Source)
    }

    $candidateDirs = @(
        (Join-Path $env:LOCALAPPDATA "WiX3"),
        "${env:ProgramFiles(x86)}\WiX Toolset v3.14\bin",
        "${env:ProgramFiles(x86)}\WiX Toolset v3.11\bin",
        "$env:ProgramFiles\WiX Toolset v3.14\bin",
        "$env:ProgramFiles\WiX Toolset v3.11\bin"
    )
    foreach ($dir in $candidateDirs) {
        if ($dir -and (Test-Path (Join-Path $dir "candle.exe")) -and (Test-Path (Join-Path $dir "light.exe"))) {
            $env:PATH = "$dir;$env:PATH"
            return $dir
        }
    }

    $localWixDir = Join-Path $env:LOCALAPPDATA "WiX3"
    $wixZipPath  = Join-Path $env:TEMP "wix311-binaries.zip"
    $wixUrl      = "https://github.com/wixtoolset/wix3/releases/download/wix3112rtm/wix311-binaries.zip"

    Write-Host "[THONG BAO] Chua tim thay WiX Toolset v3 tren may. Dang tai wix311-binaries (~28 MB)..." -ForegroundColor Yellow
    [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
    Invoke-WebRequest -Uri $wixUrl -OutFile $wixZipPath -UseBasicParsing
    if (Test-Path $localWixDir) {
        Remove-Item -LiteralPath $localWixDir -Recurse -Force -ErrorAction SilentlyContinue
    }
    New-Item -ItemType Directory -Path $localWixDir -Force | Out-Null
    Expand-Archive -LiteralPath $wixZipPath -DestinationPath $localWixDir -Force
    Remove-Item -LiteralPath $wixZipPath -Force -ErrorAction SilentlyContinue

    if ((Test-Path (Join-Path $localWixDir "candle.exe")) -and (Test-Path (Join-Path $localWixDir "light.exe"))) {
        $env:PATH = "$localWixDir;$env:PATH"
        return $localWixDir
    }
    return $null
}

$wixBinDir = Ensure-WixToolsetV3
if (-not $wixBinDir) {
    Write-Host "[LOI] Khong tim thay hoac khong the tai WiX Toolset v3 (candle.exe / light.exe)!" -ForegroundColor Red
    if (-not $noPrompt) { Read-Host "Nhan Enter de dong" }
    exit 1
}
Write-Host "[CONG CU] WiX Toolset v3 : $wixBinDir" -ForegroundColor DarkGray

# ==============================================================================
# BUOC 1: DOC & TU DONG TANG VERSION TRONG version.properties (CO ROLLBACK KHI LOI)
# ==============================================================================
$versionFile = Join-Path $rootDir "version.properties"
$originalVersionContent = $null
$versionWasBumped = $false

$verMajor = 1
$verMinor = 0
$verPatch = 0
$verCode  = 1

if (Test-Path $versionFile) {
    $originalVersionContent = [System.IO.File]::ReadAllText($versionFile, [System.Text.Encoding]::UTF8)
    foreach ($line in ($originalVersionContent -split "`r?`n")) {
        $t = $line.Trim()
        if ($t -match "^VERSION_MAJOR\s*=\s*(\d+)$") { $verMajor = [int]$Matches[1] }
        elseif ($t -match "^VERSION_MINOR\s*=\s*(\d+)$") { $verMinor = [int]$Matches[1] }
        elseif ($t -match "^VERSION_PATCH\s*=\s*(\d+)$") { $verPatch = [int]$Matches[1] }
        elseif ($t -match "^VERSION_CODE\s*=\s*(\d+)$")  { $verCode  = [int]$Matches[1] }
    }
}

$oldVer3 = "$verMajor.$verMinor.$verPatch"
$oldCode = $verCode

if (-not $keepVersion) {
    switch ($bumpMode) {
        "MAJOR" {
            $verMajor += 1
            $verMinor = 0
            $verPatch = 0
        }
        "MINOR" {
            $verMinor += 1
            $verPatch = 0
        }
        default {
            $verPatch += 1
        }
    }
    $verCode += 1

    # Quy tac jpackage Windows MSI: Major [1..255], Minor [0..255], Patch [0..65535]
    if ($verMajor -lt 1) { $verMajor = 1 }

    $newVersionText = @(
        "# Tu dong tang VERSION_PATCH va VERSION_CODE moi lan dong goi APK / MSI / MSIX"
        "VERSION_MAJOR=$verMajor"
        "VERSION_MINOR=$verMinor"
        "VERSION_PATCH=$verPatch"
        "VERSION_CODE=$verCode"
    ) -join [Environment]::NewLine

    [System.IO.File]::WriteAllText($versionFile, $newVersionText + [Environment]::NewLine, $utf8NoBom)
    $versionWasBumped = $true
}

$appVer3 = "$verMajor.$verMinor.$verPatch"

if ($versionWasBumped) {
    Write-Host "[1/4] Da tang phien ban tu dong: v$oldVer3 (code $oldCode) -> v$appVer3 (code $verCode)" -ForegroundColor Green
} else {
    Write-Host "[1/4] Giu nguyen phien ban hien tai: v$appVer3 (code $verCode)" -ForegroundColor Yellow
}

$tempInitGradle = Join-Path $env:TEMP "banle_msi_alt_build.init.gradle.kts"

try {
    # ==========================================================================
    # BUOC 2: BIEN DICH VA DONG GOI BO CAI WINDOWS MSI (:composeApp:packageMsi)
    # ==========================================================================
    Write-Host ""
    Write-Host "[2/4] Dang bien dich bo cai Windows MSI x64 + Java Runtime + SQLite (:composeApp:packageMsi)..." -ForegroundColor Cyan
    Write-Host "      (Qua trinh nen MSI qua WiX Toolset co the mat 1 - 2 phut, vui long cho...)" -ForegroundColor DarkGray

    $gradlewBat    = Join-Path $rootDir "gradlew.bat"
    $defaultMsiDir = Join-Path $rootDir "composeApp\build\compose\binaries\main\msi"
    $altMsiDir     = Join-Path $rootDir "composeApp\build_msi\compose\binaries\main\msi"
    $builtMsiFile  = $null

    if (Test-Path $defaultMsiDir) {
        try { Remove-Item -LiteralPath $defaultMsiDir -Recurse -Force -ErrorAction Stop } catch {}
    }

    $gradleArgs = @(":composeApp:packageMsi", "-PskipVersionBump=true", "--console=plain")
    if ($prodGradleArg -ne "") { $gradleArgs += $prodGradleArg }

    & $gradlewBat @gradleArgs
    if ($LASTEXITCODE -eq 0 -and (Test-Path $defaultMsiDir)) {
        $builtMsiFile = Get-ChildItem -LiteralPath $defaultMsiDir -Filter "*.msi" -File |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
    }

    if (-not $builtMsiFile) {
        Write-Host ""
        Write-Host "[THONG BAO] Thu muc build mac dinh dang ban. Chuyen sang thu muc rieng composeApp\build_msi..." -ForegroundColor Yellow
        if (Test-Path $altMsiDir) {
            Remove-Item -LiteralPath $altMsiDir -Recurse -Force -ErrorAction SilentlyContinue
        }
        $initContent = 'allprojects { layout.buildDirectory.set(file("${projectDir}/build_msi")) }'
        [System.IO.File]::WriteAllText($tempInitGradle, $initContent, $utf8NoBom)

        $altArgs = @(":composeApp:packageMsi", "-I", $tempInitGradle, "-PskipVersionBump=true", "--console=plain")
        if ($prodGradleArg -ne "") { $altArgs += $prodGradleArg }

        & $gradlewBat @altArgs
        if ($LASTEXITCODE -eq 0 -and (Test-Path $altMsiDir)) {
            $builtMsiFile = Get-ChildItem -LiteralPath $altMsiDir -Filter "*.msi" -File |
                Sort-Object LastWriteTime -Descending |
                Select-Object -First 1
        }
        if (-not $builtMsiFile) {
            throw "Bien dich va dong goi Gradle :composeApp:packageMsi that bai (exit code $LASTEXITCODE)."
        }
    }

    # ==========================================================================
    # BUOC 3: SAO CHEP RA THU MUC PHAN PHOI dist\msi\ VA BAN MOI NHAT dist\
    # ==========================================================================
    Write-Host ""
    Write-Host "[3/4] Dang xuat file bo cai MSI ra thu muc dist\msi\ ..." -ForegroundColor Cyan

    $distRoot  = Join-Path $rootDir "dist"
    $msiOutDir = Join-Path $distRoot "msi"
    New-Item -ItemType Directory -Path $msiOutDir -Force | Out-Null

    $modeSuffix = if ($buildModeTag -eq "PROD") { "-Prod" } else { "" }
    $versionedMsiName = "$MSI_FILE_PREFIX$modeSuffix-v$appVer3.msi"
    $versionedMsiPath = Join-Path $msiOutDir $versionedMsiName
    $latestMsiPath    = Join-Path $distRoot "$MSI_FILE_PREFIX-Latest.msi"

    Copy-Item -LiteralPath $builtMsiFile.FullName -Destination $versionedMsiPath -Force
    Copy-Item -LiteralPath $versionedMsiPath -Destination $latestMsiPath -Force

    if (-not (Test-Path $versionedMsiPath) -or (Get-Item -LiteralPath $versionedMsiPath).Length -lt 10MB) {
        throw "Tep MSI xuat ra khong hop le hoac dung luong bat thuong: $versionedMsiPath"
    }

    # ==========================================================================
    # BUOC 4: GHI SO QUAN LY LICH SU CAC PHIEN BAN MSI DA TAO
    # ==========================================================================
    $fileInfo = Get-Item -LiteralPath $versionedMsiPath
    $sizeMb   = [Math]::Round($fileInfo.Length / 1MB, 2)
    $sha256   = (Get-FileHash -LiteralPath $versionedMsiPath -Algorithm SHA256).Hash.ToUpperInvariant()
    $nowStr   = (Get-Date).ToString("yyyy-MM-dd HH:mm:ss")

    $historyFile = Join-Path $msiOutDir "lich-su-build-msi.txt"
    if (-not (Test-Path $historyFile)) {
        $header = @(
            "========================================================================================================================"
            "  LICH SU DONG GOI BO CAI WINDOWS MSI - BAN LE POS (PIC2AI)"
            "========================================================================================================================"
            "Thoi gian tao       | MSI Version  | Code | Che do  | Dung luong | SHA-256 (16 ky tu dau) | Tep xuat ra"
            "--------------------+--------------+------+---------+------------+------------------------+-----------------------------"
        ) -join [Environment]::NewLine
        [System.IO.File]::WriteAllText($historyFile, $header + [Environment]::NewLine, $utf8NoBom)
    }

    $logRow = "{0,-19} | {1,-12} | {2,-4} | {3,-7} | {4,7} MB | {5,-22} | {6}" -f `
        $nowStr, "v$appVer3", $verCode, $buildModeTag, $sizeMb, ($sha256.Substring(0, 16) + "..."), $versionedMsiName
    [System.IO.File]::AppendAllText($historyFile, $logRow + [Environment]::NewLine, $utf8NoBom)

    Write-Host "[4/4] Da luu ban ghi quan ly phien ban vao: $historyFile" -ForegroundColor Green
    Write-Host ""
    Write-Host "======================================================================" -ForegroundColor Green
    Write-Host "  THANH CONG! BO CAI WINDOWS MSI v$appVer3 (Build $verCode) DA SAN SANG:" -ForegroundColor Green
    Write-Host "  * File theo version : $versionedMsiPath" -ForegroundColor White
    Write-Host "  * File ban moi nhat : $latestMsiPath" -ForegroundColor White
    Write-Host "  * Dung luong        : $sizeMb MB" -ForegroundColor White
    Write-Host "  * SHA-256           : $sha256" -ForegroundColor DarkGray
    Write-Host "  * Cai dat           : Khong can Java, khong doi quyen Admin, tu tao shortcut Desktop" -ForegroundColor DarkGray
    Write-Host "======================================================================" -ForegroundColor Green
    Write-Host ""
    Write-Host "--- Danh sach cac ban MSI hien co trong dist\msi ---" -ForegroundColor Cyan
    Get-ChildItem -Path $msiOutDir -Filter "*.msi" |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 8 |
        ForEach-Object {
            $mb = [Math]::Round($_.Length / 1MB, 2)
            Write-Host ("  [{0}]  {1,-34} ({2} MB)" -f $_.LastWriteTime.ToString("dd/MM/yyyy HH:mm"), $_.Name, $mb)
        }
    Write-Host ""

    if (-not $noPrompt) {
        $ans = Read-Host "Ban co muon mo thu muc dist\msi chua file MSI vua tao khong? [Y/N]"
        if ($ans -match "^[Yy]") {
            Start-Process "explorer.exe" -ArgumentList "`"$msiOutDir`""
        }
    }
    exit 0
} catch {
    Write-Host ""
    Write-Host "[LOI DONG GOI MSI] $($_.Exception.Message)" -ForegroundColor Red

    if ($versionWasBumped -and $null -ne $originalVersionContent) {
        [System.IO.File]::WriteAllText($versionFile, $originalVersionContent, $utf8NoBom)
        Write-Host "[KHOI PHUC] Da hoan tac version.properties ve lai v$oldVer3 (code $oldCode) do qua trinh build gap loi." -ForegroundColor Yellow
    }
    if (-not $noPrompt) {
        Read-Host "Nhan Enter de dong"
    }
    exit 1
} finally {
    if (Test-Path $tempInitGradle) {
        Remove-Item -LiteralPath $tempInitGradle -Force -ErrorAction SilentlyContinue
    }
}
