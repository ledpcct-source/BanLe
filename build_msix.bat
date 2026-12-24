@echo off
setlocal
set "SELF_BAT=%~f0"
set "BUILD_MSIX_ARGS=%*"
powershell.exe -NoProfile -ExecutionPolicy Bypass -Command "$raw = [System.IO.File]::ReadAllText($env:SELF_BAT, [System.Text.Encoding]::UTF8); $marker = '# === ' + 'PS_MAIN_START ==='; $idx = $raw.IndexOf($marker); if ($idx -lt 0) { throw 'Missing PS_MAIN_START block in build_msix.bat' }; $sb = [scriptblock]::Create($raw.Substring($idx)); & $sb"
set "PS_EXIT=%ERRORLEVEL%"
exit /b %PS_EXIT%

# === PS_MAIN_START ===
$ErrorActionPreference = "Stop"
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8

function Decode-Utf8B64([string]$b64) {
    return [System.Text.Encoding]::UTF8.GetString([System.Convert]::FromBase64String($b64))
}

# ==============================================================================
# CAU HINH DINH DANH CHINH THUC MICROSOFT PARTNER CENTER (PRODUCT IDENTITY)
#   Package/Identity/Name                : PIC2AI.BnL
#   Package/Identity/Publisher           : CN=88CB712E-0F7D-48C1-B3C5-070C3CF2D183
#   Package/Properties/PublisherDisplay  : PIC2AI
#   Package Family Name (PFN)            : PIC2AI.BnL_a3xqbgmemtykt
#   Store ID                             : 9NTTD59NL4S6
# ==============================================================================
$MSIX_IDENTITY_NAME          = "PIC2AI.BnL"
$MSIX_PUBLISHER              = "CN=88CB712E-0F7D-48C1-B3C5-070C3CF2D183"
$MSIX_PUBLISHER_DISPLAY_NAME = "PIC2AI"
$MSIX_STORE_ID               = "9NTTD59NL4S6"
$MSIX_EXPECTED_PFN           = "PIC2AI.BnL_a3xqbgmemtykt"
# Mac dinh DisplayName khop 100% voi ten da dat cho tren Partner Center: "Bán Lẹ"
$MSIX_DISPLAY_NAME           = Decode-Utf8B64 "QsOhbiBM4bq5"
# Mac dinh ShortName tren Start Tile: "Bán Lẹ"
$MSIX_SHORT_NAME             = Decode-Utf8B64 "QsOhbiBM4bq5"
# Mac dinh: "Phần mềm quản lý bán hàng POS Offline-First cho Quán Cà phê, Quán ăn, Sân thể thao và Shop bán lẻ."
$MSIX_DESCRIPTION            = Decode-Utf8B64 "UGjhuqduIG3hu4FtIHF14bqjbiBsw70gYsOhbiBow6BuZyBQT1MgT2ZmbGluZS1GaXJzdCBjaG8gUXXDoW4gQ8OgIHBow6osIFF1w6FuIMSDbiwgU8OibiB0aOG7gyB0aGFvIHbDoCBTaG9wIGLDoW4gbOG6uy4="
$MSIX_TILE_BG_COLOR          = "#1E3C72"
$MSIX_FILE_PREFIX            = "BanLe"

# ==============================================================================
# PHAN TICH THAM SO DONG LENH
#   --prod         : Build Production (-PproductionBuild=true)
#   --test         : Build Full 4 che do (-PproductionBuild=false)
#   --keep-version : Giu nguyen version hien tai trong version.properties (khong +1)
#   --minor        : Tang VERSION_MINOR (+1) va reset VERSION_PATCH = 0
#   --major        : Tang VERSION_MAJOR (+1) va reset MINOR = 0, PATCH = 0
#   --sign-dev     : Tu ky chung chi thu nghiem cuc bo (.pfx) de cai thu tren may
#   --no-prompt    : Chay tu dong khong hoi mo thu muc cuoi cung (dung cho CI)
# ==============================================================================
$rawArgs = if ($env:BUILD_MSIX_ARGS) {
    ($env:BUILD_MSIX_ARGS -split '\s+') | Where-Object { $_ -ne "" }
} else {
    @()
}

$noPrompt        = $false
$keepVersion     = $false
$bumpMode        = "PATCH"
$signDev         = $false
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
        "--sign-dev"     { $signDev = $true }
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

# Cho phep ghi de cau hinh dinh danh Store tu file tuy chon msix.properties (neu co)
$msixPropsFile = Join-Path $rootDir "msix.properties"
if (Test-Path $msixPropsFile) {
    foreach ($line in [System.IO.File]::ReadAllLines($msixPropsFile, [System.Text.Encoding]::UTF8)) {
        $trimmed = $line.Trim()
        if ($trimmed -eq "" -or $trimmed.StartsWith("#")) { continue }
        $eq = $trimmed.IndexOf("=")
        if ($eq -gt 0) {
            $k = $trimmed.Substring(0, $eq).Trim()
            $v = $trimmed.Substring($eq + 1).Trim()
            if ($v -ne "") {
                switch ($k) {
                    "MSIX_IDENTITY_NAME"          { $MSIX_IDENTITY_NAME = $v }
                    "MSIX_PUBLISHER"              { $MSIX_PUBLISHER = $v }
                    "MSIX_PUBLISHER_DISPLAY_NAME" { $MSIX_PUBLISHER_DISPLAY_NAME = $v }
                    "MSIX_DISPLAY_NAME"           { $MSIX_DISPLAY_NAME = $v }
                    "MSIX_SHORT_NAME"             { $MSIX_SHORT_NAME = $v }
                    "MSIX_DESCRIPTION"            { $MSIX_DESCRIPTION = $v }
                    "MSIX_TILE_BG_COLOR"          { $MSIX_TILE_BG_COLOR = $v }
                    "MSIX_FILE_PREFIX"            { $MSIX_FILE_PREFIX = $v }
                }
            }
        }
    }
}

# Tu dong loai bo khoang trang thua trong Identity Name (phong truong hop copy tu trinh duyet dich tu dong nhu "PIC2AI. BnL")
$MSIX_IDENTITY_NAME = ($MSIX_IDENTITY_NAME -replace '\s+', '')
$MSIX_PUBLISHER     = $MSIX_PUBLISHER.Trim()

Write-Host "======================================================================" -ForegroundColor Cyan
Write-Host "  DONG GOI BO CAI WINDOWS MSIX (CHUAN MICROSOFT STORE)" -ForegroundColor Cyan
Write-Host "  Ung dung : $MSIX_DISPLAY_NAME ($MSIX_IDENTITY_NAME | Store ID: $MSIX_STORE_ID)" -ForegroundColor Cyan
Write-Host "  Publisher: $MSIX_PUBLISHER ($MSIX_PUBLISHER_DISPLAY_NAME)" -ForegroundColor Cyan
Write-Host "  PFN      : $MSIX_EXPECTED_PFN" -ForegroundColor Cyan
Write-Host "  Che do   : $buildFlavorDesc" -ForegroundColor Cyan
Write-Host "======================================================================" -ForegroundColor Cyan
Write-Host ""

# ==============================================================================
# BUOC 0: TIM CONG CU MAKEAPPX.EXE (WINDOWS SDK / WINGET MSIX TOOLKIT)
# ==============================================================================
function Find-WindowsSdkTool([string]$exeName) {
    $cmd = Get-Command $exeName -ErrorAction SilentlyContinue
    if ($cmd -and (Test-Path $cmd.Source)) { return $cmd.Source }

    $wingetPkgs = Join-Path $env:LOCALAPPDATA "Microsoft\WinGet\Packages"
    if (Test-Path $wingetPkgs) {
        $foundWinget = Get-ChildItem -Path $wingetPkgs -Recurse -Filter $exeName -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName -match "x64" -or $_.FullName -notmatch "arm64|x86" } |
            Sort-Object LastWriteTime -Descending |
            Select-Object -First 1
        if ($foundWinget) { return $foundWinget.FullName }
    }

    $sdkRoot = "${env:ProgramFiles(x86)}\Windows Kits\10\bin"
    if (Test-Path $sdkRoot) {
        $foundSdk = Get-ChildItem -Path $sdkRoot -Recurse -Filter $exeName -ErrorAction SilentlyContinue |
            Where-Object { $_.FullName -match "\\x64\\" } |
            Sort-Object FullName -Descending |
            Select-Object -First 1
        if ($foundSdk) { return $foundSdk.FullName }
    }
    return $null
}

$makeAppxExe = Find-WindowsSdkTool "MakeAppx.exe"
if (-not $makeAppxExe) {
    Write-Host "[THONG BAO] Chua tim thay MakeAppx.exe. Dang tu dong cai Microsoft.MSIX-Toolkit qua WinGet..." -ForegroundColor Yellow
    $wingetCmd = Get-Command "winget.exe" -ErrorAction SilentlyContinue
    if ($wingetCmd) {
        & winget.exe install --id Microsoft.MSIX-Toolkit --exact --accept-package-agreements --accept-source-agreements
        $makeAppxExe = Find-WindowsSdkTool "MakeAppx.exe"
    }
}
if (-not $makeAppxExe) {
    Write-Host "[LOI] Khong tim thay cong cu MakeAppx.exe tren may tinh!" -ForegroundColor Red
    Write-Host "      Hay chay lenh: winget install Microsoft.MSIX-Toolkit" -ForegroundColor Yellow
    if (-not $noPrompt) { Read-Host "Nhan Enter de dong" }
    exit 1
}
Write-Host "[CONG CU] MakeAppx : $makeAppxExe" -ForegroundColor DarkGray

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

    $newVersionText = @(
        "# Tu dong tang VERSION_PATCH va VERSION_CODE moi lan dong goi APK / MSIX"
        "VERSION_MAJOR=$verMajor"
        "VERSION_MINOR=$verMinor"
        "VERSION_PATCH=$verPatch"
        "VERSION_CODE=$verCode"
    ) -join [Environment]::NewLine

    [System.IO.File]::WriteAllText($versionFile, $newVersionText + [Environment]::NewLine, $utf8NoBom)
    $versionWasBumped = $true
}

$appVer3  = "$verMajor.$verMinor.$verPatch"
# Luu y Microsoft Store: Thanh phan thu 4 (Revision) cua MSIX BAT BUOC la .0 khi nop len Store!
$msixVer4 = "$verMajor.$verMinor.$verPatch.0"

if ($versionWasBumped) {
    Write-Host "[1/5] Da tang phien ban tu dong: v$oldVer3 (code $oldCode) -> v$appVer3 | MSIX v$msixVer4 (code $verCode)" -ForegroundColor Green
} else {
    Write-Host "[1/5] Giu nguyen phien ban hien tai: v$appVer3 | MSIX v$msixVer4 (code $verCode)" -ForegroundColor Yellow
}

$stagingDir = Join-Path $rootDir "composeApp\build_msix_staging"
$tempInitGradle = Join-Path $env:TEMP "banle_msix_alt_build.init.gradle.kts"

try {
    # ==========================================================================
    # BUOC 2: BIEN DICH GOI UNG DUNG WINDOWS STANDALONE (:composeApp:createDistributable)
    # ==========================================================================
    Write-Host ""
    Write-Host "[2/5] Dang bien dich bo chay Windows x64 + Java Runtime + SQLite (:composeApp:createDistributable)..." -ForegroundColor Cyan

    $gradlewBat = Join-Path $rootDir "gradlew.bat"
    $defaultAppDir = Join-Path $rootDir "composeApp\build\compose\binaries\main\app\QuanLySanCafePOS"
    $altAppDir     = Join-Path $rootDir "composeApp\build_msix\compose\binaries\main\app\QuanLySanCafePOS"
    $resolvedAppDir = $null

    if (Test-Path $defaultAppDir) {
        try { Remove-Item -LiteralPath $defaultAppDir -Recurse -Force -ErrorAction Stop } catch {}
    }

    $gradleArgs = @(":composeApp:createDistributable", "-PskipVersionBump=true", "--console=plain")
    if ($prodGradleArg -ne "") { $gradleArgs += $prodGradleArg }

    & $gradlewBat @gradleArgs
    if ($LASTEXITCODE -eq 0 -and (Test-Path (Join-Path $defaultAppDir "QuanLySanCafePOS.exe"))) {
        $resolvedAppDir = $defaultAppDir
    } else {
        Write-Host ""
        Write-Host "[THONG BAO] Thu muc build mac dinh dang ban. Chuyen sang thu muc rieng composeApp\build_msix..." -ForegroundColor Yellow
        if (Test-Path $altAppDir) {
            Remove-Item -LiteralPath $altAppDir -Recurse -Force -ErrorAction SilentlyContinue
        }
        $initContent = 'allprojects { layout.buildDirectory.set(file("${projectDir}/build_msix")) }'
        [System.IO.File]::WriteAllText($tempInitGradle, $initContent, $utf8NoBom)

        $altArgs = @(":composeApp:createDistributable", "-I", $tempInitGradle, "-PskipVersionBump=true", "--console=plain")
        if ($prodGradleArg -ne "") { $altArgs += $prodGradleArg }

        & $gradlewBat @altArgs
        if ($LASTEXITCODE -ne 0 -or -not (Test-Path (Join-Path $altAppDir "QuanLySanCafePOS.exe"))) {
            throw "Bien dich Gradle createDistributable that bai (exit code $LASTEXITCODE)."
        }
        $resolvedAppDir = $altAppDir
    }

    # ==========================================================================
    # BUOC 3: DUNG THU MUC STAGING MSIX, SINH BO ICON CHUAN & APPXMANIFEST.XML
    # ==========================================================================
    Write-Host ""
    Write-Host "[3/5] Dang chuan bi cau truc goi MSIX, bo Visual Assets chuan Store & AppxManifest.xml..." -ForegroundColor Cyan

    if (Test-Path $stagingDir) {
        Remove-Item -LiteralPath $stagingDir -Recurse -Force
    }
    New-Item -ItemType Directory -Path $stagingDir -Force | Out-Null

    Copy-Item -Path (Join-Path $resolvedAppDir "*") -Destination $stagingDir -Recurse -Force

    $exeInStaging = Join-Path $stagingDir "QuanLySanCafePOS.exe"
    if (-not (Test-Path $exeInStaging)) {
        throw "Khong tim thay QuanLySanCafePOS.exe trong thu muc staging MSIX!"
    }

    # Sinh bo anh PNG dung kich thuoc pixel bat buoc cua Microsoft Store tu icon_app.png
    $iconSrc = Join-Path $rootDir "icon_app.png"
    if (-not (Test-Path $iconSrc)) {
        $iconSrc = Join-Path $rootDir "composeApp\src\desktopMain\resources\icon.png"
    }
    if (-not (Test-Path $iconSrc)) {
        throw "Khong tim thay tep anh goc icon_app.png de tao bo icon MSIX!"
    }

    $assetsDir = Join-Path $stagingDir "Assets"
    New-Item -ItemType Directory -Path $assetsDir -Force | Out-Null

    Add-Type -AssemblyName System.Drawing

    function New-ResizedPngAsset([string]$srcPath, [string]$destPath, [int]$width, [int]$height, [string]$bgHex) {
        $srcImg = [System.Drawing.Image]::FromFile($srcPath)
        try {
            $bmp = New-Object System.Drawing.Bitmap($width, $height, [System.Drawing.Imaging.PixelFormat]::Format32bppArgb)
            try {
                $g = [System.Drawing.Graphics]::FromImage($bmp)
                try {
                    $g.SmoothingMode      = [System.Drawing.Drawing2D.SmoothingMode]::HighQuality
                    $g.InterpolationMode  = [System.Drawing.Drawing2D.InterpolationMode]::HighQualityBicubic
                    $g.PixelOffsetMode    = [System.Drawing.Drawing2D.PixelOffsetMode]::HighQuality
                    $g.CompositingQuality = [System.Drawing.Drawing2D.CompositingQuality]::HighQuality

                    if ($width -ne $height) {
                        $bgColor = [System.Drawing.ColorTranslator]::FromHtml($bgHex)
                        $g.Clear($bgColor)
                        $boxSize = [int]([Math]::Round([Math]::Min($width, $height) * 0.84))
                        $offsetX = [int](($width - $boxSize) / 2)
                        $offsetY = [int](($height - $boxSize) / 2)
                        $g.DrawImage($srcImg, $offsetX, $offsetY, $boxSize, $boxSize)
                    } else {
                        $g.Clear([System.Drawing.Color]::Transparent)
                        $g.DrawImage($srcImg, 0, 0, $width, $height)
                    }
                } finally {
                    $g.Dispose()
                }
                $bmp.Save($destPath, [System.Drawing.Imaging.ImageFormat]::Png)
            } finally {
                $bmp.Dispose()
            }
        } finally {
            $srcImg.Dispose()
        }
    }

    New-ResizedPngAsset $iconSrc (Join-Path $assetsDir "StoreLogo.png")         50  50  $MSIX_TILE_BG_COLOR
    New-ResizedPngAsset $iconSrc (Join-Path $assetsDir "Square44x44Logo.png")   44  44  $MSIX_TILE_BG_COLOR
    New-ResizedPngAsset $iconSrc (Join-Path $assetsDir "Square150x150Logo.png") 150 150 $MSIX_TILE_BG_COLOR
    New-ResizedPngAsset $iconSrc (Join-Path $assetsDir "Wide310x150Logo.png")   310 150 $MSIX_TILE_BG_COLOR
    New-ResizedPngAsset $iconSrc (Join-Path $assetsDir "Square310x310Logo.png") 310 310 $MSIX_TILE_BG_COLOR

    function Escape-XmlAttr([string]$s) {
        return [System.Security.SecurityElement]::Escape($s)
    }

    $xmlIdName   = Escape-XmlAttr $MSIX_IDENTITY_NAME
    $xmlPub      = Escape-XmlAttr $MSIX_PUBLISHER
    $xmlPubDisp  = Escape-XmlAttr $MSIX_PUBLISHER_DISPLAY_NAME
    $xmlDispName = Escape-XmlAttr $MSIX_DISPLAY_NAME
    $xmlShort    = Escape-XmlAttr $MSIX_SHORT_NAME
    $xmlDesc     = Escape-XmlAttr $MSIX_DESCRIPTION
    $xmlBg       = Escape-XmlAttr $MSIX_TILE_BG_COLOR

    $manifestXml = @"
<?xml version="1.0" encoding="utf-8"?>
<Package
  xmlns="http://schemas.microsoft.com/appx/manifest/foundation/windows10"
  xmlns:uap="http://schemas.microsoft.com/appx/manifest/uap/windows10"
  xmlns:rescap="http://schemas.microsoft.com/appx/manifest/foundation/windows10/restrictedcapabilities"
  IgnorableNamespaces="uap rescap">

  <Identity
    Name="$xmlIdName"
    Publisher="$xmlPub"
    Version="$msixVer4"
    ProcessorArchitecture="x64" />

  <Properties>
    <DisplayName>$xmlDispName</DisplayName>
    <PublisherDisplayName>$xmlPubDisp</PublisherDisplayName>
    <Logo>Assets\StoreLogo.png</Logo>
  </Properties>

  <Dependencies>
    <TargetDeviceFamily
      Name="Windows.Desktop"
      MinVersion="10.0.17763.0"
      MaxVersionTested="10.0.26100.0" />
  </Dependencies>

  <Resources>
    <Resource Language="vi-VN" />
    <Resource Language="en-US" />
  </Resources>

  <Applications>
    <Application
      Id="BanLePOS"
      Executable="QuanLySanCafePOS.exe"
      EntryPoint="Windows.FullTrustApplication">
      <uap:VisualElements
        DisplayName="$xmlDispName"
        Description="$xmlDesc"
        BackgroundColor="$xmlBg"
        Square150x150Logo="Assets\Square150x150Logo.png"
        Square44x44Logo="Assets\Square44x44Logo.png">
        <uap:DefaultTile
          Wide310x150Logo="Assets\Wide310x150Logo.png"
          Square310x310Logo="Assets\Square310x310Logo.png"
          ShortName="$xmlShort" />
      </uap:VisualElements>
    </Application>
  </Applications>

  <Capabilities>
    <Capability Name="internetClient" />
    <Capability Name="privateNetworkClientServer" />
    <rescap:Capability Name="runFullTrust" />
  </Capabilities>
</Package>
"@

    $manifestPath = Join-Path $stagingDir "AppxManifest.xml"
    [System.IO.File]::WriteAllText($manifestPath, $manifestXml, $utf8NoBom)

    # ==========================================================================
    # BUOC 4: DONG GOI .MSIX BANG MAKEAPPX.EXE VA KIEM TRA TOAN VEN CAU TRUC
    # ==========================================================================
    $distRoot   = Join-Path $rootDir "dist"
    $msixOutDir = Join-Path $distRoot "msix"
    if (-not (Test-Path $msixOutDir)) {
        New-Item -ItemType Directory -Path $msixOutDir -Force | Out-Null
    }

    $versionedMsixName = "$MSIX_FILE_PREFIX-v$msixVer4.msix"
    $versionedMsixPath = Join-Path $msixOutDir $versionedMsixName
    $latestMsixPath    = Join-Path $distRoot "$MSIX_FILE_PREFIX-Latest.msix"

    Write-Host ""
    Write-Host "[4/5] Dang dong goi & kiem dinh schema MSIX v$msixVer4 bang MakeAppx.exe..." -ForegroundColor Cyan

    & $makeAppxExe pack /d $stagingDir /p $versionedMsixPath /o
    if ($LASTEXITCODE -ne 0 -or -not (Test-Path $versionedMsixPath)) {
        throw "MakeAppx.exe dong goi that bai (exit code $LASTEXITCODE)."
    }

    # Tuy chon: Tu ky chung chi thu nghiem cuc bo (--sign-dev) neu muon cai thu truc tiep tren Windows
    $signStatusNote = "Unsigned (San sang upload len Microsoft Partner Center de Store tu ky)"
    if ($signDev) {
        $signToolExe = Find-WindowsSdkTool "signtool.exe"
        if (-not $signToolExe) {
            throw "Khong tim thay signtool.exe de ky thu nghiem (--sign-dev)."
        }
        $ksDir = Join-Path $rootDir "keystore"
        if (-not (Test-Path $ksDir)) { New-Item -ItemType Directory -Path $ksDir -Force | Out-Null }
        $pfxPath = Join-Path $ksDir "msix-dev-test.pfx"
        $pfxPassPlain = "KitSoftMsixDev2026"
        $pfxPassSec = ConvertTo-SecureString -String $pfxPassPlain -Force -AsPlainText

        if (-not (Test-Path $pfxPath)) {
            Write-Host "      Dang tao chung chi tu ky cuc bo ($MSIX_PUBLISHER) -> keystore\msix-dev-test.pfx..." -ForegroundColor Yellow
            $cert = New-SelfSignedCertificate -Type Custom -Subject $MSIX_PUBLISHER -KeyUsage DigitalSignature `
                -FriendlyName "KitSoft MSIX Dev Test Cert" -CertStoreLocation "Cert:\CurrentUser\My" `
                -TextExtension @("2.5.29.37={text}1.3.6.1.5.5.7.3.3", "2.5.29.19={text}")
            Export-PfxCertificate -Cert $cert -FilePath $pfxPath -Password $pfxPassSec | Out-Null
        }
        & $signToolExe sign /fd SHA256 /f $pfxPath /p $pfxPassPlain $versionedMsixPath
        if ($LASTEXITCODE -ne 0) {
            throw "Ky so thu nghiem MSIX bang signtool.exe that bai (exit code $LASTEXITCODE)."
        }
        $signStatusNote = "Self-Signed SHA256 (keystore\msix-dev-test.pfx)"
    }

    # Kiem tra toan ven cau truc OPC/ZIP ben trong file .msix
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $zip = [System.IO.Compression.ZipFile]::OpenRead($versionedMsixPath)
    try {
        $entryCount = $zip.Entries.Count
        $requiredEntries = @("AppxManifest.xml", "AppxBlockMap.xml", "[Content_Types].xml", "QuanLySanCafePOS.exe", "Assets/StoreLogo.png")
        foreach ($req in $requiredEntries) {
            $found = $zip.Entries | Where-Object { $_.FullName.Replace('\', '/') -ieq $req } | Select-Object -First 1
            if (-not $found) {
                throw "Goi MSIX thieu thanh phan bat buoc: $req"
            }
        }
        Write-Host "[OK] Kiem dinh cau truc MSIX hop le ($entryCount tep ben trong, day du AppxManifest + AppxBlockMap)." -ForegroundColor Green
    } finally {
        $zip.Dispose()
    }

    Copy-Item -LiteralPath $versionedMsixPath -Destination $latestMsixPath -Force

    # ==========================================================================
    # BUOC 5: GHI SO QUAN LY LICH SU CAC PHIEN BAN MSIX DA TAO
    # ==========================================================================
    $fileInfo = Get-Item -LiteralPath $versionedMsixPath
    $sizeMb   = [Math]::Round($fileInfo.Length / 1MB, 2)
    $sha256   = (Get-FileHash -LiteralPath $versionedMsixPath -Algorithm SHA256).Hash.ToUpperInvariant()
    $nowStr   = (Get-Date).ToString("yyyy-MM-dd HH:mm:ss")

    $historyFile = Join-Path $msixOutDir "lich-su-build-msix.txt"
    if (-not (Test-Path $historyFile)) {
        $header = @(
            "========================================================================================================================"
            "  LICH SU DONG GOI PHIEN BAN WINDOWS MSIX - BAN LE POS (KITSOFT)"
            "========================================================================================================================"
            "Thoi gian tao       | MSIX Version | Code | Che do  | Dung luong | SHA-256 (16 ky tu dau) | Tep xuat ra"
            "--------------------+--------------+------+---------+------------+------------------------+-----------------------------"
        ) -join [Environment]::NewLine
        [System.IO.File]::WriteAllText($historyFile, $header + [Environment]::NewLine, $utf8NoBom)
    }

    $logRow = "{0,-19} | {1,-12} | {2,-4} | {3,-7} | {4,7} MB | {5,-22} | {6}" -f `
        $nowStr, "v$msixVer4", $verCode, $buildModeTag, $sizeMb, ($sha256.Substring(0, 16) + "..."), $versionedMsixName
    [System.IO.File]::AppendAllText($historyFile, $logRow + [Environment]::NewLine, $utf8NoBom)

    # Don dep thu muc staging tam
    Remove-Item -LiteralPath $stagingDir -Recurse -Force -ErrorAction SilentlyContinue

    Write-Host ""
    Write-Host "[5/5] Da luu ban ghi quan ly phien ban vao: $historyFile" -ForegroundColor Green
    Write-Host ""
    Write-Host "======================================================================" -ForegroundColor Green
    Write-Host "  THANH CONG! GOI MSIX v$msixVer4 (Build $verCode) DA SAN SANG:" -ForegroundColor Green
    Write-Host "  * File theo version : $versionedMsixPath" -ForegroundColor White
    Write-Host "  * File ban moi nhat : $latestMsixPath" -ForegroundColor White
    Write-Host "  * Dung luong        : $sizeMb MB" -ForegroundColor White
    Write-Host "  * SHA-256           : $sha256" -ForegroundColor DarkGray
    Write-Host "  * Chu ky goi        : $signStatusNote" -ForegroundColor DarkGray
    Write-Host "======================================================================" -ForegroundColor Green
    Write-Host ""
    Write-Host "--- Danh sach cac ban MSIX hien co trong dist\msix ---" -ForegroundColor Cyan
    Get-ChildItem -Path $msixOutDir -Filter "*.msix" |
        Sort-Object LastWriteTime -Descending |
        Select-Object -First 8 |
        ForEach-Object {
            $mb = [Math]::Round($_.Length / 1MB, 2)
            Write-Host ("  [{0}]  {1,-32} ({2} MB)" -f $_.LastWriteTime.ToString("dd/MM/yyyy HH:mm"), $_.Name, $mb)
        }
    Write-Host ""

    if (-not $noPrompt) {
        $ans = Read-Host "Ban co muon mo thu muc dist\msix chua file MSIX vua tao khong? [Y/N]"
        if ($ans -match "^[Yy]") {
            Start-Process "explorer.exe" -ArgumentList "`"$msixOutDir`""
        }
    }
    exit 0
} catch {
    Write-Host ""
    Write-Host "[LOI DONG GOI MSIX] $($_.Exception.Message)" -ForegroundColor Red

    if ($versionWasBumped -and $null -ne $originalVersionContent) {
        [System.IO.File]::WriteAllText($versionFile, $originalVersionContent, $utf8NoBom)
        Write-Host "[KHOI PHUC] Da hoan tac version.properties ve lai v$oldVer3 (code $oldCode) do qua trinh build gap loi." -ForegroundColor Yellow
    }
    if (Test-Path $stagingDir) {
        Remove-Item -LiteralPath $stagingDir -Recurse -Force -ErrorAction SilentlyContinue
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
