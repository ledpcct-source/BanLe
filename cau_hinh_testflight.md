# Chuẩn Cấu Hình Build & Upload iOS TestFlight Tối Ưu Nhất (Compose Multiplatform)

Tài liệu này đúc kết bộ cấu hình **chuẩn sản xuất (Production-Verified)** từ dự án `BanLe` để dùng làm khuôn mẫu chung cho tất cả các ứng dụng **Compose Multiplatform (Android + Desktop + iOS iPhone/iPad)** về sau — cho phép lập trình viên làm việc hoàn toàn trên **Windows** và tự động đóng gói `.ipa`, ký số, đẩy thẳng lên **Apple TestFlight** qua **GitHub Actions** với thời gian nhanh nhất và không lỗi vặt.

---

## 1. Hiệu năng thực tế đã kiểm chứng

Số liệu đo thực tế từ tiến trình upload TestFlight thành công (`BanLe v1.0.16`, runner `macos-26-intel`):

| Giai đoạn | Cold Build (đổi code Kotlin) | Warm Build (trúng cache Kotlin Framework) |
| :--- | :---: | :---: |
| Khởi tạo Xcode 26+ & Khôi phục 4 lớp Cache | ~1 phút 25 giây | ~1 phút 20 giây |
| Biên dịch & Link `ComposeApp.framework` (`iosArm64`) | ~29 phút | **0 giây (Bỏ qua hoàn toàn)** |
| `xcodebuild archive` (`iphoneos` — iPhone & iPad) | ~1 phút 50 giây | ~1 phút 45 giây |
| Lưu cache `ComposeApp.framework` cho lần sau | **5 giây** | 0 giây |
| Xuất `.ipa` (`exportArchive`) + Kiểm tra `codesign` | **10 giây** | **10 giây** |
| Upload trực tiếp lên **Apple TestFlight** (`altool`) | ~2 phút 18 giây | ~2 phút 15 giây |
| Lưu file `.ipa` lên GitHub Artifact (`compression-level: 0`) | **3 giây** | **3 giây** |
| **Tổng thời gian lên TestFlight** | **~35 phút** | **~5 phút** |

---

## 2. Bộ file cấu hình mẫu lưu sẵn trong dự án

Toàn bộ các file cấu hình cần thiết để tái sử dụng cho ứng dụng mới đã được đóng gói sẵn trong thư mục `docs/testflight-template/` (được cấu hình `paths-ignore` để không kích hoạt CI thừa):

| File mẫu lưu sẵn | Vị trí cần copy tới ở dự án mới | Vai trò |
| :--- | :--- | :--- |
| `docs/testflight-template/ios-testflight.yml` | `.github/workflows/ios-testflight.yml` | Workflow GitHub Actions chuẩn 4 lớp cache, tự chọn Xcode 26+, tự cấp 8 GB RAM, đóng gói & upload TestFlight |
| `docs/testflight-template/Config.xcconfig` | `iosApp/Configuration/Config.xcconfig` | Khai báo `TEAM_ID`, `BUNDLE_ID`, `APP_NAME`, `MARKETING_VERSION`, `CURRENT_PROJECT_VERSION` |
| `docs/testflight-template/ExportOptions.plist` | `iosApp/ExportOptions.plist` | Cấu hình xuất `.ipa` chuẩn `app-store-connect`, tắt `uploadSymbols`, bật `stripSwiftSymbols` |
| `docs/testflight-template/Info.plist` | `iosApp/iosApp/Info.plist` | Khai báo chuẩn iPhone/iPad (`arm64`), 120Hz ProMotion, miễn hỏi mã hóa `ITSAppUsesNonExemptEncryption`, chuỗi xin quyền Tiếng Việt |
| `docs/testflight-template/kmp-ios-gradle-snippet.kts` | `settings.gradle.kts`, `composeApp/build.gradle.kts`, `project.pbxproj` | Đoạn mã lọc riêng target `iosArm64()` khi truyền `-PiosDeviceOnly=true` và script nhúng Xcode |
| `docs/testflight-template/encode-apple-secrets.ps1` | Chạy trực tiếp trên Windows PowerShell | Tự động đọc `.mobileprovision` ngay trên Windows và xuất 8 GitHub Secrets dạng Base64 chuẩn 1 dòng |
| `docs/testflight-template/extract-used-icons.py` | Chạy bằng Python khi thêm icon mới | Tách riêng đúng các Material Icons đang dùng để gỡ bỏ gói nặng `compose.materialIconsExtended` |

> **Tham chiếu bộ file thực tế đang chạy của dự án `BanLe`:**
> - Workflow chính: `.github/workflows/ios-testflight.yml`
> - Cấu hình phiên bản & định danh iOS: `iosApp/Configuration/Config.xcconfig`
> - Tùy chọn xuất IPA: `iosApp/ExportOptions.plist`
> - Khai báo quyền & thông tin ứng dụng iOS: `iosApp/iosApp/Info.plist`
> - Cấu hình Xcode project: `iosApp/iosApp.xcodeproj/project.pbxproj`

---

## 3. Bảy nguyên tắc tối ưu bắt buộc (Tránh 100% lỗi CI & tiết kiệm tối đa thời gian)

### 3.1. Chỉ build duy nhất cho thiết bị iPhone & iPad thật (`iphoneos` / `iosArm64`)
Mặc định dự án KMP và Xcode thường bật cả Simulator (`iosSimulatorArm64`, `iosX64`), Mac Catalyst, Mac Designed for iPad, VisionOS (`xrOS`), thậm chí kéo theo các module Desktop phụ.
- **Ở Gradle (`composeApp/build.gradle.kts` & `settings.gradle.kts`)**: Dùng cờ `-PiosDeviceOnly=true` để chỉ đăng ký duy nhất `iosArm64()` và không nạp các module công cụ Desktop.
- **Ở Xcode & CLI (`xcodebuild`)**: Khóa cứng:
  ```text
  SUPPORTED_PLATFORMS=iphoneos
  TARGETED_DEVICE_FAMILY="1,2"
  SUPPORTS_MACCATALYST=NO
  SUPPORTS_MAC_DESIGNED_FOR_IPHONE_IPAD=NO
  SUPPORTS_XR_DESIGNED_FOR_IPHONE_IPAD=NO
  ```

### 3.2. Mặc định dùng Runner `macos-26-intel` (kèm tùy chọn chuyển sang ARM64)
- Trên GitHub Actions, nhóm runner Apple Silicon (`macos-26`, `xcode-27`) thường xuyên bị nghẽn hàng đợi 15+ phút dẫn đến hủy job (*"The job was not acquired by Runner of type hosted"*), và chỉ có **7 GB RAM**.
- Runner **`macos-26-intel`** nhận máy ngay lập tức, có sẵn **4 nhân CPU + 14 GB RAM** (gấp đôi RAM cho trình gom link Kotlin/Native) và cài sẵn **Xcode 26.6+ / iOS 26.5+ SDK** (đáp ứng yêu cầu bắt buộc dùng iOS 26 SDK trở lên của Apple Store từ tháng 4/2026).
- **Lưu ý quan trọng về Cache `~/.konan`**: Khóa cache bắt buộc phải chứa `${{ runner.arch }}` (`<app>-konan-${{ runner.os }}-${{ runner.arch }}-...`) để toolchain `X64` (Intel) và `ARM64` (Apple Silicon) không ghi đè làm hỏng nhau khi đổi runner.

### 3.3. Cấp `-Xmx8192M` trực tiếp cho `org.gradle.jvmargs` (Xử lý dứt điểm lỗi OOM trên Kotlin 2.1+)
- Từ **Kotlin Gradle Plugin 2.1.0+**, task nặng nhất là `:composeApp:linkReleaseFrameworkIosArm64` mặc định chạy **in-process ngay bên trong tiến trình Gradle Daemon** (`shouldRunInProcessMode = true`), hoàn toàn **bỏ qua** biến `kotlin.native.jvmArgs`!
- Nếu `org.gradle.jvmargs` chỉ để `2048M` hoặc `3072M`, bước link framework sẽ sập ở phút thứ 20 với lỗi:
  `e: java.lang.OutOfMemoryError: Java heap space: failed reallocation of scalar replaced objects`.
- **Chuẩn bắt buộc**:
  - Trên runner > 8 GB RAM (`macos-26-intel` 14 GB): đặt `org.gradle.jvmargs=-Xmx8192M -XX:+UseG1GC` (và `kotlin.native.jvmArgs=-Xmx8192M`).
  - Trên runner <= 8 GB RAM (`macos-26` ARM64 7 GB): tự hạ xuống `-Xmx5120M` và giới hạn `kotlin.native.parallelThreads=2`.
  - Ngay sau khi `linkReleaseFrameworkIosArm64` chạy xong, gọi `./gradlew --stop` để giải phóng toàn bộ 8 GB RAM trước khi gọi `xcodebuild archive`.

### 3.4. Tuyệt đối KHÔNG dùng `compose.materialIconsExtended`
- Thư viện `material-icons-extended.klib` chứa gần 10.000 icon (~18 MB mã Kotlin IR thuần), nặng gấp gần **2 lần** tổng `runtime + ui + foundation + material3` cộng lại, làm chậm bước biên dịch và link Kotlin/Native lên gấp 2–3 lần.
- **Giải pháp chuẩn**: Chỉ khai báo `org.jetbrains.compose.material:material-icons-core` (346 KB) trong `build.gradle.kts`, sau đó chạy `python docs/testflight-template/extract-used-icons.py` để trích xuất đúng các icon mà ứng dụng thực sự gọi (~100–250 KB).

### 3.5. Cache thư mục thật `ComposeApp.framework` bằng `cp -RL` & lấy đúng tên SDK bằng `xcrun --show-sdk-version`
Hai lỗi kinh điển khiến cache framework iOS không bao giờ trúng trên CI nếu làm theo cách thông thường:
1. **Tên thư mục SDK của Xcode có kèm số phiên bản phụ**: Xcode tìm framework tại `composeApp/build/xcode-frameworks/Release/$(SDK_NAME)` — trong đó `$(SDK_NAME)` là `iphoneos26.5` chứ **không phải** `iphoneos`. Ngoài ra lệnh `xcrun` trên macOS **không tồn tại cờ `--show-sdk-name`** (sẽ báo lỗi exit code 64). Phải ghép chính xác bằng:
   ```bash
   IOS_SDK_VER=$(xcrun --show-sdk-version --sdk iphoneos)
   IOS_SDK_NAME="iphoneos${IOS_SDK_VER}"
   ```
2. **Symlink rỗng**: Task `embedAndSignAppleFrameworkForXcode` mặc định chỉ tạo **symlink** trỏ ngược ra ngoài thư mục `xcode-frameworks`, khiến `actions/cache` không lưu được file nhị phân thật.
   - **Cách chuẩn**: Gọi trực tiếp `./gradlew :composeApp:linkReleaseFrameworkIosArm64 -PiosDeviceOnly=true`, sau đó dùng **`cp -RL`** (dereference symlink thành thư mục thật) chép vào `composeApp/build/xcode-frameworks/Release/${IOS_SDK_NAME}/` và truyền biến môi trường `OVERRIDE_KOTLIN_BUILD_IDE_SUPPORTED=YES` cho `xcodebuild`.

### 3.6. Tối ưu tốc độ xuất `.ipa`, Upload TestFlight và lưu Artifact
- **Tắt tạo & upload dSYM trên CI**: Truyền `DEBUG_INFORMATION_FORMAT=dwarf`, `DEAD_CODE_STRIPPING=YES`, `COMPILER_INDEX_STORE_ENABLE=NO` khi chạy `xcodebuild`, và đặt `<key>uploadSymbols</key><false/>` trong `ExportOptions.plist`. File `.ipa` gọn nhẹ tối đa, bước `exportArchive` chỉ tốn **10 giây**.
- **Tự động miễn hỏi mã hóa trên TestFlight**: Thêm `<key>ITSAppUsesNonExemptEncryption</key><false/>` vào `Info.plist` để ngay khi Apple xử lý xong bản build là Tester cài được ngay, không bị chặn bởi cảnh báo *"Missing Compliance"* trên App Store Connect.
- **Thứ tự chuẩn cuối pipeline**:
  1. Upload `.ipa` thẳng lên Apple TestFlight trước bằng `xcrun altool --upload-app`.
  2. Lưu `.ipa` lên GitHub Artifact với **`compression-level: 0`** (vì `.ipa` vốn đã được nén ZIP, tắt nén lặp lại giúp bước lưu artifact hoàn tất trong **3 giây**).

### 3.7. Tách bạch chế độ `verify_build` (tự động) và `testflight` (chủ động)
- Mọi lệnh `git push` lên `main` (khi có sửa code Kotlin/iOS) chỉ chạy chế độ `verify_build` (không ký số, không cần Secrets, không đẩy rác lên TestFlight).
- Chỉ khi người phát triển chủ động vào tab **Actions → chọn workflow → Run workflow → chọn `mode: testflight`**, hệ thống mới ký chứng chỉ phân phối và upload lên TestFlight.

---

## 4. Quy trình 5 bước thiết lập cho ứng dụng mới (Làm hoàn toàn trên Windows)

### Bước 1: Chuẩn bị 3 thông tin chứng chỉ Apple (Chỉ làm 1 lần cho mỗi App)
Nếu không có máy Mac, bạn tạo file chứng chỉ `.p12` ngay trên Windows bằng **OpenSSL** (có sẵn trong `C:\Program Files\Git\usr\bin\openssl.exe`):

```powershell
# 1. Tạo khóa riêng tư (Private Key) và file yêu cầu chứng chỉ (.certSigningRequest)
& "C:\Program Files\Git\usr\bin\openssl.exe" genrsa -out ios_distribution.key 2048
& "C:\Program Files\Git\usr\bin\openssl.exe" req -new -key ios_distribution.key -out ios_distribution.certSigningRequest -subj "/emailAddress=you@example.com/CN=Your Name/C=VN"

# 2. Lên https://developer.apple.com/account/resources/certificates/list
#    -> Tạo chứng chỉ "Apple Distribution" -> Upload file ios_distribution.certSigningRequest -> Tải file distribution.cer về.

# 3. Đổi distribution.cer sang PEM và đóng gói thành file .p12 (đặt mật khẩu cho .p12)
& "C:\Program Files\Git\usr\bin\openssl.exe" x509 -in distribution.cer -inform DER -out distribution.pem -outform PEM
& "C:\Program Files\Git\usr\bin\openssl.exe" pkcs12 -export -inkey ios_distribution.key -in distribution.pem -out ios_distribution.p12 -passout pass:"MatKhauP12CuaBan"
```

Tiếp theo trên trang Apple Developer & App Store Connect:
1. **Identifiers**: Đăng ký Bundle ID của ứng dụng (ví dụ `com.yourcompany.yourapp`).
2. **Profiles**: Tạo Provisioning Profile loại **App Store Connect**, gắn với Bundle ID và chứng chỉ `Apple Distribution` vừa tạo → tải file `.mobileprovision` về.
3. **App Store Connect**:
   - Tạo App mới với đúng Bundle ID trên.
   - Vào **Users and Access → Integrations → Team Keys** → Tạo API Key quyền *App Manager* hoặc *Developer* → Ghi lại **Issuer ID**, **Key ID** và tải file `AuthKey_XXXXXX.p8`.

### Bước 2: Mã hóa & nạp 8 GitHub Secrets bằng script có sẵn
Chạy script PowerShell trong bộ mẫu để tự động đọc thông tin từ `.mobileprovision` và sinh toàn bộ chuỗi Base64 sạch:

```powershell
powershell -ExecutionPolicy Bypass -File .\docs\testflight-template\encode-apple-secrets.ps1 `
    -P12Path "D:\Certs\ios_distribution.p12" `
    -ProfilePath "D:\Certs\YourApp_AppStore.mobileprovision" `
    -P8Path "D:\Certs\AuthKey_XXXXXX.p8" `
    -OutputFile ".\apple_secrets_temp.txt"
```

Mở GitHub repository của dự án → **Settings → Secrets and variables → Actions → New repository secret**, dán lần lượt 8 biến từ file kết quả (xong nhớ xóa `apple_secrets_temp.txt`):

| Tên GitHub Secret | Giá trị |
| :--- | :--- |
| `APPLE_TEAM_ID` | Mã Team 10 ký tự (ví dụ `T9S8G6NGHJ` — script tự trích xuất) |
| `APPLE_BUNDLE_ID` | Bundle ID của app (ví dụ `com.yourcompany.yourapp` — script tự trích xuất) |
| `APPLE_CERTIFICATE_BASE64` | Chuỗi Base64 của file `.p12` |
| `APPLE_CERTIFICATE_PASSWORD` | Mật khẩu đã đặt khi xuất file `.p12` |
| `APPLE_PROVISIONING_PROFILE_BASE64` | Chuỗi Base64 của file `.mobileprovision` |
| `APP_STORE_CONNECT_KEY_ID` | Mã Key ID 10 ký tự của file `AuthKey_<KEY_ID>.p8` |
| `APP_STORE_CONNECT_ISSUER_ID` | UUID Issuer ID trên trang App Store Connect |
| `APP_STORE_CONNECT_PRIVATE_KEY` | Chuỗi Base64 (hoặc toàn bộ nội dung văn bản gốc) của file `.p8` |

*(Tùy chọn dự phòng: `APPLE_PROVISIONING_PROFILE_NAME`, nhưng workflow đã tự động bóc tên Profile trực tiếp từ file `.mobileprovision` bằng `security cms` + `PlistBuddy`).*

### Bước 3: Copy bộ file cấu hình mẫu vào dự án mới
1. Copy `docs/testflight-template/ios-testflight.yml` → `.github/workflows/ios-testflight.yml` và sửa biến `APP_SLUG` ở mục `env:` thành tên viết liền của dự án (ví dụ `"QuanLyKho"`).
2. Copy `docs/testflight-template/Config.xcconfig` → `iosApp/Configuration/Config.xcconfig` và cập nhật `TEAM_ID`, `BUNDLE_ID`, `APP_NAME`, `MARKETING_VERSION`.
3. Copy `docs/testflight-template/ExportOptions.plist` → `iosApp/ExportOptions.plist`.
4. Kiểm tra `iosApp/iosApp/Info.plist` theo mẫu `docs/testflight-template/Info.plist`:
   - Có `<key>ITSAppUsesNonExemptEncryption</key><false/>`.
   - Đầy đủ các chuỗi `NS*UsageDescription` cho mọi quyền hệ thống mà app gọi (ví dụ: `NSPhotoLibraryUsageDescription` nếu có chọn ảnh từ thư viện — thiếu khóa này trên iOS app sẽ bị văng ngay khi mở hộp thoại chọn ảnh hoặc bị Apple từ chối ngay lúc upload!).
5. Áp dụng đoạn mã lọc `-PiosDeviceOnly=true` và gỡ `compose.materialIconsExtended` theo `docs/testflight-template/kmp-ios-gradle-snippet.kts`.

### Bước 4: Kiểm tra biên dịch iOS ngay trên máy Windows trước khi đẩy lên GitHub
Trước khi push code để chạy GitHub Actions, luôn chạy lệnh kiểm tra biên dịch chéo Kotlin/Native `iosArm64` ngay trên Windows PowerShell (mất chưa tới 30 giây nếu đã có cache local, giúp phát hiện sớm 99% lỗi import `platform.UIKit.*` hoặc thiếu API trên `iosMain`):

```powershell
# Lưu ý trên Windows PowerShell 5.1: BẮT BUỘC bọc các tham số -P có dấu chấm trong dấu ngoặc kép "..."
.\gradlew.bat :composeApp:compileKotlinIosArm64 "-Pkotlin.native.enableKlibsCrossCompilation=true" "-PiosDeviceOnly=true"
```

### Bước 5: Kích hoạt đóng gói & Upload TestFlight
1. Commit và push code lên nhánh `main`.
2. Trên GitHub → mở tab **Actions** → chọn **iOS Build & TestFlight (iPhone & iPad)** → bấm **Run workflow**:
   - **mode**: chọn `testflight`.
   - **marketing_version**: để trống (tự lấy từ `Config.xcconfig`) hoặc nhập phiên bản mong muốn (ví dụ `1.0.1`).
   - **build_number**: để trống (tự động lấy `github.run_number` luôn tăng dần, không bao giờ bị Apple báo lỗi trùng Build Number!).
   - **runner**: giữ mặc định `macos-26-intel`.
3. Sau khi bước **Upload trực tiếp lên Apple TestFlight** báo `No errors uploading ...`, đợi khoảng 3–10 phút để Apple xử lý xong là bản build sẽ xuất hiện sẵn sàng trên ứng dụng **TestFlight** của iPhone & iPad.

---

## 5. Bảng tra cứu & xử lý sự cố thường gặp (Troubleshooting)

| Triệu chứng / Thông báo lỗi | Nguyên nhân gốc | Cách khắc phục chuẩn |
| :--- | :--- | :--- |
| Job đứng chờ 15 phút ở trạng thái *Queued* rồi tự hủy (`The job was not acquired by Runner of type hosted`) | Nhóm runner macOS ARM64 (`macos-26` / `xcode-27`) của GitHub hết máy trống | Chọn runner **`macos-26-intel`** (mặc định trong workflow mẫu, nhận máy tức thì và có 14 GB RAM) |
| `e: java.lang.OutOfMemoryError: Java heap space` tại bước `:composeApp:linkReleaseFrameworkIosArm64` | KGP 2.1+ chạy trình gom link Kotlin/Native **in-process** trong Gradle Daemon (`org.gradle.jvmargs`), phớt lờ `kotlin.native.jvmArgs` | Cấp `-Xmx8192M` cho `org.gradle.jvmargs` trên runner 14 GB (đã tự động hóa trong bước tối ưu RAM của `ios-testflight.yml`) |
| `xcrun: error: unrecognized option: --show-sdk-name` (exit code 64) | Công cụ `xcrun` của Xcode không hỗ trợ cờ `--show-sdk-name` | Dùng `IOS_SDK_VER=$(xcrun --show-sdk-version --sdk iphoneos)` rồi ghép `iphoneos${IOS_SDK_VER}` |
| Cache `ComposeApp.framework` báo `Cache hit` nhưng `xcodebuild` vẫn báo `framework not found ComposeApp` | Lưu nhầm symlink của `embedAndSignAppleFrameworkForXcode` hoặc sai tên thư mục `iphoneos` (thiếu hậu tố version SDK như `iphoneos26.5`) | Copy thư mục thật bằng `cp -RL` vào `Release/${IOS_SDK_NAME}/` và kiểm tra file nhị phân `ComposeApp.framework/ComposeApp` trước khi bật `SKIP_GRADLE_XCODE=YES` |
| `Redundant Binary Upload. You've already uploaded a build with build number 'X'` | Apple yêu cầu `CFBundleVersion` (`CURRENT_PROJECT_VERSION`) phải lớn hơn mọi bản đã từng upload | Để trống ô `build_number` khi bấm *Run workflow* (hệ thống tự gán `github.run_number` luôn tăng dần), hoặc nhập số lớn hơn số hiện tại trên App Store Connect |
| `No profiles for 'com.xxx' were found: Xcode couldn't find any provisioning profiles matching...` | `APPLE_BUNDLE_ID` hoặc `APPLE_TEAM_ID` không khớp với file `.mobileprovision`, hoặc chứng chỉ `.p12` không phải loại **Apple Distribution** | Chạy lại `encode-apple-secrets.ps1` trên Windows để kiểm tra đúng `Team ID`, `Bundle ID`, `Expiration Date` nằm trong `.mobileprovision` |
| Lỗi trên PowerShell Windows: `Cannot locate tasks that match '.native.enableKlibsCrossCompilation=true'` | Windows PowerShell 5.1 tự cắt chuỗi tại dấu chấm `.` khi tham số bắt đầu bằng dấu `-` mà không có ngoặc kép | Luôn bọc trong ngoặc kép: `"-Pkotlin.native.enableKlibsCrossCompilation=true"` |
| App trên iPhone/iPad không mở được thư viện ảnh hoặc bị Apple gửi email từ chối sau khi upload | Thiếu `NSPhotoLibraryUsageDescription` trong `Info.plist`, hoặc gọi `UIImagePickerController` đè lên Compose Dialog đang mở mà không đi từ top-most `presentedViewController` + cấu hình `popoverPresentationController` cho iPad | Khai báo đầy đủ khóa quyền trong `Info.plist`, gọi `PHPhotoLibrary.requestAuthorization`, tìm top-most `UIViewController` và gắn `popoverPresentationController` trên iPad (tham khảo `composeApp/src/iosMain/kotlin/com/kitsoft/quanlysan/data/local/LocalImagePlatform.ios.kt`) |
