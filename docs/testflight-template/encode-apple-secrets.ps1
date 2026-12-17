<#
.SYNOPSIS
    Công cụ mã hóa chứng chỉ Apple (.p12, .mobileprovision, .p8) sang Base64 chuẩn 1 dòng
    và tự động đọc thông tin Provisioning Profile trên Windows để dán vào GitHub Secrets.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\docs\testflight-template\encode-apple-secrets.ps1 `
        -P12Path "C:\AppleCerts\ios_distribution.p12" `
        -ProfilePath "C:\AppleCerts\MyApp_AppStore.mobileprovision" `
        -P8Path "C:\AppleCerts\AuthKey_ABCD123456.p8" `
        -OutputFile ".\apple_github_secrets.txt"
#>

param(
    [Parameter(Mandatory = $true, HelpMessage = "Đường dẫn tới file Apple Distribution .p12")]
    [string]$P12Path,

    [Parameter(Mandatory = $true, HelpMessage = "Đường dẫn tới file App Store .mobileprovision")]
    [string]$ProfilePath,

    [Parameter(Mandatory = $true, HelpMessage = "Đường dẫn tới file App Store Connect API Key AuthKey_XXXX.p8")]
    [string]$P8Path,

    [Parameter(Mandatory = $false, HelpMessage = "File xuất kết quả tạm để copy vào GitHub Secrets (TUYỆT ĐỐI KHÔNG COMMIT FILE NÀY)")]
    [string]$OutputFile = ""
)

$ErrorActionPreference = "Stop"

foreach ($p in @($P12Path, $ProfilePath, $P8Path)) {
    if (-not (Test-Path -LiteralPath $p)) {
        throw "Không tìm thấy file: $p"
    }
}

$p12Bytes = [System.IO.File]::ReadAllBytes((Resolve-Path -LiteralPath $P12Path))
$p12Base64 = [System.Convert]::ToBase64String($p12Bytes)

$profileBytes = [System.IO.File]::ReadAllBytes((Resolve-Path -LiteralPath $ProfilePath))
$profileBase64 = [System.Convert]::ToBase64String($profileBytes)

$p8RawText = [System.IO.File]::ReadAllText((Resolve-Path -LiteralPath $P8Path)).Trim()
$p8Base64 = [System.Convert]::ToBase64String([System.Text.Encoding]::UTF8.GetBytes($p8RawText))

# Trích xuất thông tin XML Plist nằm bên trong file .mobileprovision ngay trên Windows
$profileAscii = [System.Text.Encoding]::UTF8.GetString($profileBytes)
$plistStart = $profileAscii.IndexOf("<?xml")
$plistEnd = $profileAscii.IndexOf("</plist>")
$teamId = ""
$profileName = ""
$profileUuid = ""
$appId = ""
$expDate = ""

if ($plistStart -ge 0 -and $plistEnd -gt $plistStart) {
    $plistXmlText = $profileAscii.Substring($plistStart, ($plistEnd + 8) - $plistStart)
    [xml]$plistXml = $plistXmlText
    $dictNodes = $plistXml.plist.dict.ChildNodes
    for ($i = 0; $i -lt $dictNodes.Count; $i++) {
        if ($dictNodes[$i].Name -eq "key") {
            $k = $dictNodes[$i].InnerText
            $valNode = $dictNodes[$i + 1]
            switch ($k) {
                "Name" { $profileName = $valNode.InnerText }
                "UUID" { $profileUuid = $valNode.InnerText }
                "ExpirationDate" { $expDate = $valNode.InnerText }
                "TeamIdentifier" { $teamId = $valNode.string }
                "Entitlements" {
                    $entNodes = $valNode.ChildNodes
                    for ($j = 0; $j -lt $entNodes.Count; $j++) {
                        if ($entNodes[$j].Name -eq "key" -and $entNodes[$j].InnerText -eq "application-identifier") {
                            $appId = $entNodes[$j + 1].InnerText
                        }
                    }
                }
            }
        }
    }
}

$bundleId = $appId
if ($teamId -and $appId.StartsWith("$teamId.")) {
    $bundleId = $appId.Substring($teamId.Length + 1)
}

# Tự động đoán KEY_ID từ tên file AuthKey_XXXXXX.p8
$p8FileName = [System.IO.Path]::GetFileNameWithoutExtension($P8Path)
$detectedKeyId = "<NHAP_KEY_ID>"
if ($p8FileName -match "^AuthKey_([A-Za-z0-9]+)$") {
    $detectedKeyId = $Matches[1]
}

$report = @"
================================================================================
THÔNG TIN TRÍCH XUẤT TỪ PROVISIONING PROFILE & API KEY
================================================================================
Profile Name    : $profileName
Profile UUID    : $profileUuid
Team ID         : $teamId
Bundle ID       : $bundleId
Expiration Date : $expDate
Detected Key ID : $detectedKeyId

================================================================================
DANH SÁCH 8 GITHUB SECRETS CẦN TẠO (Settings -> Secrets and variables -> Actions)
================================================================================

1. APPLE_TEAM_ID
$teamId

2. APPLE_BUNDLE_ID
$bundleId

3. APPLE_CERTIFICATE_PASSWORD
<Nhập mật khẩu lúc xuất file .p12>

4. APP_STORE_CONNECT_KEY_ID
$detectedKeyId

5. APP_STORE_CONNECT_ISSUER_ID
<Lấy Issuer ID dạng UUID trên trang App Store Connect -> Users and Access -> Integrations -> Team Keys>

6. APPLE_PROVISIONING_PROFILE_NAME (Tùy chọn dự phòng)
$profileName

7. APPLE_CERTIFICATE_BASE64
$p12Base64

8. APPLE_PROVISIONING_PROFILE_BASE64
$profileBase64

9. APP_STORE_CONNECT_PRIVATE_KEY (Hỗ trợ cả Base64 lẫn nội dung .p8 gốc)
$p8Base64
"@

if ($OutputFile) {
    [System.IO.File]::WriteAllText($OutputFile, $report, [System.Text.Encoding]::UTF8)
    Write-Host "✅ Đã xuất toàn bộ GitHub Secrets ra file: $OutputFile" -ForegroundColor Green
    Write-Host "⚠️ LƯU Ý: Hãy xóa file '$OutputFile' ngay sau khi dán lên GitHub Secrets (KHÔNG commit vào Git)!" -ForegroundColor Yellow
} else {
    Write-Output $report
}
