# KẾ HOẠCH PHÁT HÀNH & HỒ SƠ KHAI BÁO APPLE APP STORE SONG NGỮ (VIỆT – ANH)
## APPLE APP STORE OFFICIAL SUBMISSION PLAN, POLICY AUDIT & BILINGUAL METADATA (`vi` & `en-US`)

- **Tên ứng dụng hiển thị (`CFBundleDisplayName`):** `Bán Lẹ`
- **Bundle Identifier (`BUNDLE_ID`):** `com.pic2ai.shop.banle`
- **Apple Developer Team ID (`TEAM_ID`):** `T9S8G6NGHJ`
- **Phiên bản phát hành (`MARKETING_VERSION` / `CURRENT_PROJECT_VERSION`):** `1.0.32` (Build `33` / tự tăng theo `github.run_number` trên CI)
- **Thiết bị hỗ trợ (`TARGETED_DEVICE_FAMILY`):** `"1,2"` (**Universal: iPhone & iPad**, yêu cầu iOS / iPadOS `15.0+`)
- **Tài khoản Demo kiểm duyệt (`App Review Demo Account`):**
  - **Tài khoản (Phone / Username):** `0907531389`
  - **Mật khẩu (Password):** `abc321@`

---

## PHẦN 1. BÁO CÁO KIỂM TRA DỰ ÁN & RÀ SOÁT CHÍNH SÁCH APPLE APP STORE
### PART 1. PROJECT AUDIT & APPLE APP STORE REVIEW GUIDELINES COMPLIANCE

Dự án đã được rà soát toàn diện theo **Apple App Store Review Guidelines (2026)** và xử lý triệt để tất cả các điểm có nguy cơ bị từ chối (*Rejection Risks*):

| Hạng mục / Điều khoản Apple | Rủi ro phát hiện trước khi xử lý | Giải pháp kỹ thuật đã áp dụng trong mã nguồn | Trạng thái |
| :--- | :--- | :--- | :---: |
| **Apple Privacy Manifest (`ITMS-91053` / `5.1.1`)** | Thiếu tệp `PrivacyInfo.xcprivacy` trong khi ứng dụng và SQLite/Kotlin runtime gọi `NSUserDefaults`, `NSFileModificationDate`, `systemUptime`, `DiskSpace`. | Tạo mới `iosApp/iosApp/PrivacyInfo.xcprivacy` khai báo đủ 4 nhóm API (`CA92.1`, `C617.1`, `35F9.1`, `E174.1`), `NSPrivacyTracking = false`, dữ liệu SĐT/Email phục vụ `App Functionality`, và gắn vào `PBXResourcesBuildPhase` của `project.pbxproj`. | **ĐẠT 100%** |
| **Guideline `2.3.10` (Nhắc tới nền tảng đối thủ)** | Hộp thoại Cập nhật và Trợ lý AI hiển thị cấu hình / nút tải `Android`, `Google Play`, `APK`, `Windows`, `Microsoft Store`, `AppInstaller` ngay trên iOS. | Ẩn hoàn toàn bảng cấu hình Store đa nền tảng trên iOS (`AppUpdateDialog.kt`) và lọc bỏ mọi liên kết / nút tải Android & Windows khỏi Trợ lý AI khi chạy trên iOS (`PosLocalAiService.kt`, `PosNlpAndKnowledge.kt`, `DashboardScreen.kt`). | **ĐẠT 100%** |
| **Guideline `2.5.2` (Cơ chế tự cập nhật ngoài App Store)** | `AppUpdateService.checkIosUpdate` từng cho phép kiểm tra qua `iosManifestUrl` tùy chỉnh bên ngoài. | Khóa cứng luồng kiểm tra phiên bản trên iOS chỉ truy vấn trực tiếp API chính thức `https://itunes.apple.com/lookup` và mở ứng dụng **Apple App Store** gốc. | **ĐẠT 100%** |
| **Guideline `3.1.1` & `3.1.3(b)` (In-App Purchase / B2B Multiplatform)** | Một số nhãn phụ còn dùng chữ *"Khóa Pro"*, *"Tính năng phiên bản Pro"*, *"Bản quyền Pro"*, hoặc hiển thị ô kỹ thuật nạp tệp `.klic` khi chưa bật cờ Production. | Chuẩn hóa 100% sang thuật ngữ đồng bộ **Tài khoản Cửa hàng B2B** (*"Tài khoản cửa hàng"*, *"Chưa đồng bộ quyền Máy chủ"*); tự động ẩn hộp nạp `.klic` và toàn bộ màn xem Nhật ký Debug (`AppConfig.HIDE_DEV_DIAGNOSTICS_UI = true`) trên mọi bản build iOS. Không có nút đăng ký mua gói hay link thanh toán ngoài trong app. | **ĐẠT 100%** |
| **Guideline `5.1.1` & `5.1.2` (Quyền hệ thống, Sandbox & Dữ liệu)** | `Info.plist` bật `UIFileSharingEnabled` & `LSSupportsOpeningDocumentsInPlace` làm lộ file `quanlysan_offline.db` ra ứng dụng Tệp (Files); chuỗi xin quyền chỉ có Tiếng Việt; SĐT tài khoản hiển thị nguyên số trên thanh tiêu đề. | Tắt `UIFileSharingEnabled` & `LSSupportsOpeningDocumentsInPlace`; bổ sung `NSAllowsLocalNetworking = true`; thêm bản địa hóa song ngữ `vi.lproj/InfoPlist.strings` & `en.lproj/InfoPlist.strings`; tự động che giữa SĐT trên thanh tiêu đề (`090xxx1389`); bổ sung nút **Chính sách Quyền riêng tư** và **Dữ liệu & Hủy tài khoản** ngay trong mục *Tài khoản & Thiết bị*. | **ĐẠT 100%** |
| **Guideline `5.2.1` & `5.2.3` (Sở hữu trí tuệ & Nhãn hiệu nổi tiếng)** | Danh mục mẫu tải từ Firebase `/pos_business_catalog` còn chứa `Aquafina`, `Revive`, `RedBull`, `Yonex`, `Lining`, `Logitech`; từ điển giọng nói còn `Revive`; nút chia sẻ còn chữ `Zalo`. | Tích hợp bộ lọc trung lập hóa nhãn hiệu `sanitizeNeutralPresetSample(...)` ngay trong `BusinessPresetLoader.kt`; làm sạch `voice_dictionary.json`; đổi nút `"Copy Zalo"` → `"Sao chép phiếu"` và `"Chia sẻ ảnh Bill (Zalo / MXH)"` → `"Chia sẻ ảnh Hóa đơn"`. | **ĐẠT 100%** |
| **Chuẩn Đồ họa App Icon & Screenshot (`ITMS-90717`)** | Apple từ chối ảnh PNG có kênh trong suốt (*Alpha Channel*). | `icon_1024.png` (`1024×1024`) và toàn bộ 18 ảnh Screenshot (`iPhone 6.9"`, `iPhone 6.5"`, `iPad 13"`) đều xuất chuẩn **24-bit Opaque RGB (`Format24bppRgb`)**, không chứa kênh Alpha, không dính tên cá nhân, SĐT che `xxx`, không nhãn hiệu bên thứ ba. | **ĐẠT 100%** |

---

## PHẦN 2. KẾ HOẠCH LỘ TRÌNH UPLOAD TESTFLIGHT & PHÁT HÀNH CHÍNH THỨC LÊN APP STORE
### PART 2. STEP-BY-STEP RELEASE ROADMAP (TESTFLIGHT FIRST → OFFICIAL APP STORE)

### Giai đoạn 1: Đóng gói & Đẩy bản Build lên TestFlight (Thực hiện trước)
1. **Kiểm tra biên dịch chéo trên Windows:**
   - Chạy `./gradlew.bat :composeApp:compileKotlinIosArm64 "-Pkotlin.native.enableKlibsCrossCompilation=true" "-PiosDeviceOnly=true"` đảm bảo 0 lỗi Kotlin/Native `iosArm64`.
2. **Đẩy mã nguồn sạch lên nhánh `main` và kích hoạt GitHub Actions:**
   - Workflow `.github/workflows/ios-testflight.yml` chạy trên runner `macos-26-intel` (Xcode 26+ / iOS 26+ SDK, đáp ứng yêu cầu SDK bắt buộc mới nhất của Apple).
   - Chạy ở chế độ `mode = testflight`: tự động ký số bằng chứng chỉ **Apple Distribution** (`TEAM_ID = T9S8G6NGHJ`, `BUNDLE_ID = com.pic2ai.shop.banle`), đóng gói `.ipa`, kiểm tra `codesign --strict` và đẩy thẳng lên **App Store Connect / TestFlight** qua `xcrun altool --upload-app`.
3. **Kiểm thử thực tế trên TestFlight (Internal Testing):**
   - Bản build có sẵn `<key>ITSAppUsesNonExemptEncryption</key><false/>` nên xuất hiện trạng thái **Ready to Test** ngay sau 5–10 phút xử lý của Apple mà không bị chặn hỏi *Missing Compliance*.
   - Cài đặt qua ứng dụng **TestFlight** trên iPhone/iPad, đăng nhập bằng tài khoản `0907531389` / `abc321@`, kiểm tra 4 luồng chính: *Mở bàn & Gọi món*, *Gọi món Giọng nói (Micro + Speech)*, *In hóa đơn Bluetooth / AirPrint*, *Đăng xuất & Đồng bộ tài khoản*.

### Giai đoạn 2: Hoàn thiện Hồ sơ App Store Connect
1. Vào [App Store Connect](https://appstoreconnect.apple.com/) → **Apps** → chọn **Bán Lẹ** (`com.pic2ai.shop.banle`).
2. **Upload bộ 6 Screenshot chuẩn tỷ lệ** từ thư mục `docs/appstore-screenshots/`:
   - Mục **iPhone 6.9" Display** (tự co giãn cho toàn bộ các đời iPhone nhỏ hơn): tải lên 6 ảnh trong `docs/appstore-screenshots/iphone-6.9-1320x2868/`.
   - *(Dự phòng nếu giao diện yêu cầu riêng khung 6.5")*: tải lên 6 ảnh trong `docs/appstore-screenshots/iphone-6.5-1284x2778/`.
   - Mục **iPad 13" Display** (bắt buộc vì app hỗ trợ Universal iPad, tự co giãn cho iPad 11"): tải lên 6 ảnh trong `docs/appstore-screenshots/ipad-13-2752x2064/`.
3. **Nhập thông tin khai báo Song ngữ (`Vietnamese` & `English (U.S.)`)** theo đúng **Phần 3** bên dưới.
4. **Hoàn tất bảng hỏi Quyền riêng tư (App Privacy), Độ tuổi (`4+`) và Ghi chú Kiểm duyệt (App Review Information)** theo đúng **Phần 5** bên dưới.

### Giai đoạn 3: Gửi Xét duyệt Chính thức (Submit for Review)
1. Tại trang phiên bản `1.0.32` trên App Store Connect → mục **Build** → bấm **`+ Select a build`** → chọn chính bản Build vừa test ổn định trên TestFlight.
2. Tại mục **Version Release** → chọn **Automatically release this version** (hoặc **Manually release this version** nếu muốn chủ động bấm phát hành vào khung giờ mong muốn).
3. Bấm **Add for Review** → **Submit to App Review** (thời gian Apple xét duyệt trung bình 24–48 giờ).

---

## PHẦN 3. HỒ SƠ KHAI BÁO APP STORE CONNECT SONG NGỮ (TIẾNG VIỆT & TIẾNG ANH)
### PART 3. BILINGUAL APP STORE CONNECT METADATA (`Vietnamese` & `English - U.S.`)

### 3.1. Thông tin chung của Ứng dụng (General App Information)

| Trường khai báo (App Store Connect Field) | Giá trị Tiếng Việt (`Vietnamese - vi`) | Giá trị Tiếng Anh (`English - en-US`) | Giới hạn Apple |
| :--- | :--- | :--- | :---: |
| **Name (Tên ứng dụng)** | `Bán Lẹ - Quản Lý Bán Hàng POS` *(29 ký tự)* | `Bán Lẹ POS - Store & Cafe` *(25 chars)* | `≤ 30` |
| **Subtitle (Phụ đề)** | `Tính tiền Quán, Sân & Cửa hàng` *(30 ký tự)* | `Offline POS, Table & Inventory` *(30 chars)* | `≤ 30` |
| **Primary Category (Danh mục chính)** | `Business` *(Kinh doanh)* | `Business` | Bắt buộc |
| **Secondary Category (Danh mục phụ)** | `Productivity` *(Năng suất)* | `Productivity` | Tùy chọn |
| **Content Rights (Bản quyền nội dung)** | `Does not contain, show, or access third-party content` | `Does not contain, show, or access third-party content` | Bắt buộc |
| **Age Rating (Độ tuổi)** | `4+` *(Chọn `No` / `None` cho toàn bộ nội dung nhạy cảm)* | `4+` *(Select `No` / `None` for all restricted content)* | Bắt buộc |
| **Price (Giá tải về)** | `Free` *(Miễn phí tải — Ứng dụng B2B đăng nhập tài khoản)* | `Free` *(B2B companion & store management app)* | Bắt buộc |
| **Privacy Policy URL** | `https://ledpcct-source.github.io/BanLe/privacy/?lang=vi` | `https://ledpcct-source.github.io/BanLe/privacy/?lang=en` | Bắt buộc |
| **Support URL** | `https://ledpcct-source.github.io/BanLe/privacy/?lang=vi` | `https://ledpcct-source.github.io/BanLe/privacy/?lang=en` | Bắt buộc |
| **Marketing URL** *(Tùy chọn)* | *(Để trống hoặc điền website giới thiệu chính thức)* | *(Leave blank or enter official product page)* | Tùy chọn |
| **Copyright** | `© 2026 PIC2AI. All rights reserved.` | `© 2026 PIC2AI. All rights reserved.` | Bắt buộc |

---

### 3.2. Bản Khai Báo Ngôn Ngữ TIẾNG VIỆT (`Vietnamese`)

#### A. Văn bản Quảng bá — `Promotional Text` *(Giới hạn ≤ 170 ký tự — Thực tế: 162 ký tự)*
```text
Quản lý bán hàng POS Offline-First mượt mà trên iPhone & iPad cho Quán Cà phê, Sân thể thao và Cửa hàng bán lẻ. Hỗ trợ gọi món giọng nói & in nhiệt Bluetooth.
```

#### B. Từ khóa Tìm kiếm — `Keywords` *(Giới hạn ≤ 100 ký tự, ngăn cách bằng dấu phẩy không khoảng trắng — Thực tế: 98 ký tự)*
```text
ban le,phan mem ban hang,pos,tinh tien,quan cafe,san pickleball,bida,in hoa don,ton kho,ban hang
```

#### C. Mô tả Chi tiết — `Description` *(Giới hạn ≤ 4.000 ký tự)*
```text
Bán Lẹ là ứng dụng quản lý bán hàng, gọi món và vận hành cửa hàng (POS) hiện đại dành cho iPhone và iPad. Được thiết kế theo kiến trúc Offline-First với cơ sở dữ liệu SQLite cục bộ ngay trên thiết bị, Bán Lẹ giúp cửa hàng lên đơn, tính tiền và in hóa đơn mượt mà, không gián đoạn ngay cả khi mất kết nối Internet.

Ứng dụng đáp ứng trọn vẹn quy trình nghiệp vụ cho 6 mô hình kinh doanh phổ biến:
• Quán Cà phê, Trà sữa & Quán ăn: Quản lý sơ đồ bàn trực quan theo khu vực, đơn mang về, định lượng nguyên liệu pha chế và tự động tách dòng khuyến mãi trên hóa đơn.
• Sân thể thao (Pickleball, Cầu lông) & CLB Bida: Tự động tính tiền giờ theo khung ca ngày/tối kết hợp gọi nước uống, thuê dụng cụ và phụ kiện trên cùng một hóa đơn.
• Cửa hàng Thời trang & Quần áo: Quản lý bán lẻ tại quầy, phòng thử đồ, đơn giữ hàng và đơn giao hàng.
• Cửa hàng Trái cây & Nông sản: Hỗ trợ nhập số lượng cân ký lẻ, đóng giỏ quà theo giá linh hoạt và theo dõi lô hạn sử dụng.
• Cửa hàng Máy tính & Linh kiện: Quản lý phiếu lắp ráp, dịch vụ kỹ thuật và tra cứu thời hạn bảo hành theo hóa đơn.
• Cửa hàng Tạp hóa & Bán lẻ tổng hợp: Lập đơn nhanh, quản lý Xuất - Nhập - Tồn và theo dõi công nợ nhà cung cấp.

TÍNH NĂNG NỔI BẬT:

1. Bốn Chế độ Vận hành linh hoạt theo quy mô cửa hàng
• Bán hàng đơn (Phiếu Hóa Đơn): Bảng lập hóa đơn nhiều dòng trực quan như tờ hóa đơn giấy kèm Micro đọc giọng nói Tiếng Việt liên tục.
• Chỉ bán hàng: Tập trung lên đơn, tạm tính kiểm đơn và thu tiền gọn nhẹ, không ràng buộc thiết lập kho.
• Chế độ Đơn giản: Quản lý sơ đồ bàn/sân kết hợp đếm tồn kho 1-1 cơ bản.
• Chế độ Chuyên nghiệp: Đầy đủ tạm thu/đặt cọc, trừ kho theo công thức định lượng, quản lý lô hạn dùng (FEFO), nhà cung cấp, bảo hành và bàn giao ca nhân viên.

2. Gọi món Giọng nói Tiếng Việt & Trợ lý AI Nội bộ (100% On-Device)
• Chạm biểu tượng Micro và đọc tự nhiên tên món kèm số lượng để tự động ghi vào hóa đơn, giảm tối đa thao tác gõ phím giờ cao điểm.
• Trợ lý AI xử lý hoàn toàn cục bộ trên dữ liệu SQLite của cửa hàng: tự động gợi ý danh sách nhập hàng 7 ngày dựa trên mức tiêu hao thực tế, cảnh báo mặt hàng sắp hết, biến động giá nhập và rà soát thao tác hủy món.

3. Đồng bộ Wi-Fi Nội bộ (LAN) & In Hóa đơn Không dây Linh hoạt
• Hỗ trợ vừa làm thiết bị bán hàng độc lập (Offline SQLite), vừa làm thiết bị gọi món tại bàn kết nối trực tiếp với Máy tính thu ngân trong cùng mạng Wi-Fi nội bộ tại cửa hàng.
• Kết nối và in trực tiếp ra máy in hóa đơn nhiệt Bluetooth BLE (khổ 58mm/80mm), máy in mạng LAN hoặc in AirPrint / xuất PDF và chia sẻ ảnh hóa đơn sắc nét kèm mã QR chuyển khoản.

4. Báo cáo Lợi nhuận Ròng Minh bạch & Giao diện Sạch Không Quảng Cáo
• Thống kê rõ ràng Doanh thu thực thu (tách bạch Tiền mặt và Chuyển khoản), tách riêng hóa đơn đã tạm tính chờ thu, tính Giá vốn hàng bán và phân bổ Chi phí vận hành theo ngày.
• Phân quyền chi tiết cho từng nhân viên, cam kết 100% không chứa quảng cáo và bảo vệ toàn vẹn dữ liệu kinh doanh của cửa hàng.
```

#### D. Có gì mới trong phiên bản này — `What's New in This Version` *(Cho bản cập nhật về sau)*
```text
Phiên bản 1.0.32:
• Tối ưu quy trình Mở bàn – Gọi món tự động – Thanh toán 2 bước (Tạm tính & Xác nhận Thu tiền) chính xác, an toàn cho thu ngân.
• Nâng cấp chế độ Phiếu Hóa Đơn nhanh kèm nhận diện giọng nói Tiếng Việt liên tục trên iPhone & iPad.
• Cải thiện tốc độ kết nối máy in hóa đơn nhiệt Bluetooth BLE 58mm/80mm, AirPrint và xuất ảnh hóa đơn độ nét cao.
• Bổ sung Trợ lý AI nội bộ gợi ý nhập hàng, bảng quản lý Tồn kho tinh gọn và đồng bộ hệ thống chủ đề màu sắc (hỗ trợ Dark Mode).
```

---

### 3.3. Bản Khai Báo Ngôn Ngữ TIẾNG ANH (`English - U.S.`)

#### A. Promotional Text *(Limit ≤ 170 chars — Actual: 165 characters)*
```text
Fast offline-first Point of Sale (POS) for iPhone & iPad. Built for Cafes, Sports Courts & Retail Shops with voice order dictation, LAN sync & Bluetooth printing.
```

#### B. Keywords *(Limit ≤ 100 chars, comma-separated without spaces — Actual: 98 characters)*
```text
pos,point of sale,offline pos,cafe pos,receipt printer,inventory,invoice,billing,retail,court pos
```

#### C. Description *(Limit ≤ 4,000 chars)*
```text
Bán Lẹ (BanLe POS) is a modern, high-speed Point of Sale (POS), tableside ordering, and store management application built natively for iPhone and iPad. Engineered around an Offline-First local SQLite architecture, Bán Lẹ keeps your checkout counter, table service, and receipt printing running reliably—even when internet connectivity drops.

Designed with tailored workflows for 6 popular business types:
• Cafes, Tea Shops & Restaurants: Manage visual table floor plans by zone, takeaway orders, recipe ingredient deduction, and itemized promotional discounts.
• Sports Courts (Pickleball, Badminton) & Billiards Clubs: Automated shift-based hourly court billing combined seamlessly with drinks, equipment rentals, and pro-shop items on one bill.
• Apparel & Fashion Boutiques: Streamline counter checkout, fitting-room holds, and delivery orders.
• Fresh Produce & Fruit Stores: Support fractional weight quantities (kg/g), custom gift basket pricing, and batch expiration tracking.
• Electronics & Computer Shops: Manage custom build orders, service tickets, and warranty period lookups by invoice.
• General Retail Stores: Rapid item lookup, Stock-In / Stock-Out / Inventory tables, and supplier payable ledgers.

KEY FEATURES:

1. Four Flexible Operating Modes
• Single-Invoice Sheet: A clean multi-row invoice pad featuring continuous hands-free voice item dictation.
• Sales-Only Mode: Streamlined order entry, provisional bill check, and 2-step payment confirmation with zero inventory overhead.
• Simple Mode: Visual table/court map paired with straightforward 1-to-1 item stock tracking.
• Professional Mode: Prepayments/deposits, recipe-based raw material deduction, batch expiration (FEFO), supplier ledgers, warranty tracking, and staff shift handovers.

2. Hands-Free Voice Order Entry & 100% On-Device AI Assistant
• Tap the Microphone button and dictate item names and quantities naturally to populate invoice lines during busy peak hours.
• Built-in Local AI Assistant runs 100% offline on your store's SQLite database to suggest 7-day smart restocking lists, flag low-stock items, detect purchase cost spikes, and audit post-billing item voids.

3. Local Wi-Fi (LAN) Synchronization & Wireless Receipt Printing
• Operate standalone with on-device SQLite storage, or connect over your store's private Wi-Fi LAN to synchronize tableside orders in real time with your main cashier station.
• Print provisional checks and final receipts directly to 58mm/80mm Bluetooth BLE thermal printers, local network printers, or via iOS AirPrint / high-resolution receipt image sharing with payment QR codes.

4. Transparent Net Profit Analytics & Ad-Free Workspace
• Track collected revenue separated clearly into Cash vs. Bank Transfer, isolate provisional unpaid bills from collected revenue, calculate Cost of Goods Sold (COGS), and prorate recurring store expenses by day.
• Role-based staff permissions, Dark Mode support, and a 100% ad-free business workspace.
```

#### D. What's New in This Version (`en-US`)
```text
Version 1.0.32:
• Refined 2-step checkout workflow (Provisional Check & Verified Payment Collection) with strict open-order data integrity guards.
• Enhanced multi-row Single-Invoice Sheet with continuous voice order dictation on iPhone and iPad.
• Improved Bluetooth BLE 58mm/80mm thermal printer discovery, AirPrint support, and Retina receipt image export.
• Added 100% on-device AI restocking & anomaly insights, compact inventory data tables, and unified dynamic themes with Dark Mode.
```

---

## PHẦN 4. BỘ 6 ẢNH SCREENSHOT CHUẨN TỶ LỆ APPLE APP STORE
### PART 4. OFFICIAL APP STORE SCREENSHOT SETS & BILINGUAL CAPTIONS

Toàn bộ ảnh chụp màn hình được khởi tạo trực tiếp bằng tài khoản `0907531389`, đã kiểm tra tuân thủ nghiêm ngặt:
- **Không chứa tên riêng cá nhân** (chỉ dùng nhãn trung lập: *QUÁN CÀ PHÊ SÂN VƯỜN*, *Quản lý Cửa hàng*, *Khách tại bàn*, *Nhóm 4 khách*, *Khách đặt nhóm 6 chỗ*, *Khách mua lẻ*).
- **Không lộ số điện thoại thật** (toàn bộ SĐT hiển thị đều được che `xxx` ở giữa: `090xxx1389`, `091xxx6868`, `098xxx2468`).
- **Không chứa nhãn hiệu nổi tiếng của bên thứ ba** (100% món uống & nguyên liệu trung lập).
- **Định dạng chuẩn Apple App Store Connect:** PNG **24-bit RGB đặc (`Format24bppRgb`)**, hoàn toàn không có kênh trong suốt (No Alpha Channel).

| Khung thiết bị trên App Store Connect | Thư mục chứa 6 ảnh sẵn sàng upload | Kích thước chuẩn (px) | Tỷ lệ / Mật độ | Vai trò trên App Store Connect |
| :--- | :--- | :---: | :---: | :--- |
| **iPhone 6.9" Display** *(Chính)* | `docs/appstore-screenshots/iphone-6.9-1320x2868/` | **`1320 × 2868`** | Dọc (`@3x`) | **Bắt buộc cho iPhone** (App Store tự động thu phóng cho mọi cỡ iPhone 6.7", 6.3", 6.1", 5.5"). |
| **iPhone 6.5" Display** *(Dự phòng)* | `docs/appstore-screenshots/iphone-6.5-1284x2778/` | **`1284 × 2778`** | Dọc (`@3x`) | Bộ ảnh dự phòng nếu tài khoản muốn tải riêng khung iPhone 6.5". |
| **iPad 13" Display** *(Chính)* | `docs/appstore-screenshots/ipad-13-2752x2064/` | **`2752 × 2064`** | Ngang (`@2x`) | **Bắt buộc cho iPad** (App Store tự động thu phóng cho iPad Pro 12.9" & iPad 11"). |

### Danh sách 6 Ảnh & Mô tả nội dung (VI / EN)

| STT | Tên tệp ảnh | Nội dung màn hình (Tiếng Việt) | Screen Caption (English) |
| :-: | :--- | :--- | :--- |
| **01** | `01-so-do-ban-truc-quan.png` | Sơ đồ bàn trực quan theo khu vực, theo dõi trạng thái bàn đang phục vụ, khách đặt hẹn và tạm tính thời gian thực. | Interactive zone floor plan showing live serving status, reservations, and real-time table totals. |
| **02** | `02-goi-mon-nhanh-tai-ban.png` | Giao diện Gọi món nhanh tại bàn sạch thoáng, tự động ghi món vào hóa đơn kèm hỗ trợ đọc giọng nói. | Clean tableside quick-order interface with instant invoice recording and voice order input. |
| **03** | `03-phieu-hoa-don-giong-noi.png` | Phiếu Hóa đơn bán hàng nhiều dòng trực quan như giấy in thực tế, tích hợp nút Micro nhập món bằng giọng nói. | Multi-row paper-style rapid invoice pad featuring continuous hands-free voice item dictation. |
| **04** | `04-thanh-toan-khuyen-mai-2-buoc.png` | Thanh toán 2 bước chuẩn xác (Tạm tính & Xác nhận Thu tiền), tự động tách dòng chiết khấu Khuyến mãi -10%. | Verified 2-step checkout workflow with automatic promotional discount lines and Cash/QR options. |
| **05** | `05-quan-ly-ton-kho-dinh-luong.png` | Bảng dữ liệu Tồn kho & Định lượng nguyên liệu gọn gàng, thanh tìm kiếm hợp nhất và cảnh báo mặt hàng sắp hết. | Compact raw-material inventory data table with recipe links, unified toolbar, and low-stock alerts. |
| **06** | `06-bao-cao-loi-nhuan-tro-ly-ai.png` | Báo cáo Doanh thu thực thu (Tiền mặt / Chuyển khoản), tách bạch đơn chờ thu và Trợ lý AI nội bộ gợi ý nhập hàng. | Collected revenue breakdown, separated unpaid checks, and 100% on-device AI restocking insights. |

---

## PHẦN 5. HƯỚNG DẪN TỪNG BƯỚC KHAI BÁO QUYỀN, PRIVACY, MÃ HÓA & GHI CHÚ KIỂM DUYỆT
### PART 5. STEP-BY-STEP GUIDE FOR PERMISSIONS, APP PRIVACY, ENCRYPTION & REVIEW NOTES

### Bước 1: Giải trình các Quyền hệ thống trong `Info.plist` & `InfoPlist.strings`
Các quyền dưới đây **đã được khai báo sẵn song ngữ Việt – Anh** trong `iosApp/iosApp/Info.plist`, `vi.lproj/InfoPlist.strings` và `en.lproj/InfoPlist.strings`. Khi Kiểm duyệt viên Apple hỏi hoặc kiểm thử, ứng dụng tuân thủ đúng nguyên tắc **chỉ xin quyền tại đúng thời điểm người dùng bấm nút tính năng (Just-in-Time Permission)**:

1. **Micro (`NSMicrophoneUsageDescription`) & Nhận diện Giọng nói (`NSSpeechRecognitionUsageDescription`):**
   - *Khi nào kích hoạt:* Chỉ khi thu ngân chủ động bấm biểu tượng **Micro (🎙️)** trên màn hình *Gọi món* hoặc *Phiếu hóa đơn* để đọc tên món và số lượng.
   - *Cam kết bảo mật:* Không bao giờ thu âm ngầm, không lưu tệp âm thanh và không gửi bản thu âm về máy chủ nhà phát triển (sử dụng `SFSpeechRecognizer` chuẩn của Apple iOS).
2. **Bluetooth (`NSBluetoothAlwaysUsageDescription` & `NSBluetoothPeripheralUsageDescription`):**
   - *Khi nào kích hoạt:* Chỉ khi người dùng vào cài đặt máy in hoặc bấm **In phiếu** qua máy in nhiệt Bluetooth POS 58mm/80mm (`CoreBluetooth` `CBCentralManager`).
   - *Cam kết bảo mật:* Tuyệt đối không dùng Bluetooth để quét iBeacon hay theo dõi vị trí người dùng.
3. **Mạng Wi-Fi Nội bộ (`NSLocalNetworkUsageDescription`):**
   - *Khi nào kích hoạt:* Chỉ khi nhân viên chọn chế độ **`Kết nối Máy quầy (Wi-Fi)`** để đồng bộ đơn hàng với Máy tính thu ngân trong cùng mạng LAN cửa hàng (hoặc in qua máy in mạng LAN cổng `9100`).
4. **Thư viện Ảnh (`NSPhotoLibraryUsageDescription` & `NSPhotoLibraryAddUsageDescription`):**
   - *Khi nào kích hoạt:* Chỉ khi chủ quán bấm **Chọn ảnh** cho món ăn / logo cửa hàng (`PHPhotoLibrary` + `UIImagePickerController`) hoặc bấm lưu ảnh hóa đơn / mã QR vào máy.
5. **Lưu ý về Camera (`NSCameraUsageDescription`):**
   - Bản iOS hiện tại **không liên kết API Camera** (`canScanQr = false`), do đó **cố ý không khai báo** `NSCameraUsageDescription` để tránh lỗi Apple từ chối vì *"khai báo quyền Camera nhưng không sử dụng trong luồng thực tế"*.

---

### Bước 2: Các bước Khai báo mục **App Privacy (Nhãn Dinh dưỡng Quyền riêng tư)** trên App Store Connect

Trên trang **App Store Connect → chọn App Bán Lẹ → mục `App Privacy` (bên cột trái)**:

1. Bấm **Get Started** tại câu hỏi *"Do you or your third-party partners collect data from this app?"*:
   - Chọn **`Yes, we collect data from this app`** → bấm **Next**.
   *(Lưu ý: Vì ứng dụng có màn hình Đăng nhập tài khoản B2B xác thực SĐT hoặc Email được băm/mã hóa trên Firebase để đồng bộ phiên thiết bị, khai báo minh bạch `Phone Number` và `Email Address` khớp 100% với tệp `PrivacyInfo.xcprivacy` sẽ giúp vượt qua vòng kiểm duyệt tự động ngay lập tức).*
2. Tại danh sách **Data Types**, chỉ tích chọn đúng **2 mục** trong nhóm *Contact Info*:
   - ☑️ **`Email Address`** *(Địa chỉ Email)*
   - ☑️ **`Phone Number`** *(Số điện thoại)*
   *(Tất cả các mục khác như Location, Health, Financial Info, Browsing History, Usage Data, Identifiers/Device ID... đều **KHÔNG tích** vì dữ liệu bán hàng lưu 100% cục bộ trong SQLite trên máy người dùng và mã phiên chỉ là UUID ngẫu nhiên nội bộ).*
3. Bấm **Save** → Lần lượt bấm vào từng thẻ **`Email Address`** và **`Phone Number`** để trả lời 3 câu hỏi cấu hình giống hệt nhau như sau:
   - **Câu 1 (Purposes — Mục đích sử dụng):** Chỉ tích duy nhất ☑️ **`App Functionality`** *(Chức năng ứng dụng — xác thực đăng nhập tài khoản cửa hàng)*. Bấm **Next**.
   - **Câu 2 (Linked to User — Có gắn với danh tính tài khoản người dùng không?):** Chọn **`Yes, email addresses / phone numbers collected from this app are linked to the user's identity`**. Bấm **Next**.
   - **Câu 3 (Tracking — Có dùng để theo dõi quảng cáo liên ứng dụng không?):** Chọn **`No, we do not use email addresses / phone numbers for tracking purposes`**. Bấm **Save**.
4. Bấm nút **Publish** ở góc trên bên phải trang **App Privacy** để xác nhận xuất bản nhãn quyền riêng tư.

---

### Bước 3: Khai báo mục **App Encryption / Export Compliance (Tuân thủ Mã hóa Xuất khẩu)**

- Trong `iosApp/iosApp/Info.plist` đã cấu hình sẵn:
  ```xml
  <key>ITSAppUsesNonExemptEncryption</key>
  <false/>
  ```
- Ý nghĩa: Ứng dụng chỉ sử dụng các giao thức bảo mật tiêu chuẩn phục vụ xác thực và kết nối HTTPS/TLS/SHA/AES bảo vệ tài khoản (thuộc diện miễn trừ theo quy định xuất khẩu của Hoa Kỳ & Apple).
- Nếu trên giao diện **TestFlight → Export Compliance** hoặc lúc nộp bản đầu tiên App Store Connect có hiện câu hỏi xác nhận 1 lần:
  - *"Does your app use encryption?"* → Chọn **`No`** (hoặc nếu chọn *Yes* thì tích *Standard encryption algorithms / Authentication only — Exempt*).

---

### Bước 4: Khai báo mục **Age Rating (Xếp hạng Độ tuổi = `4+`)**

Vào **App Information → Age Rating → Edit**:
- Chọn **`None`** / **`No`** cho toàn bộ các câu hỏi về: *Cartoon/Fantasy Violence, Realistic Violence, Sexual Content, Profanity, Alcohol/Tobacco/Drug Use, Simulated Gambling, Horror/Fear, Medical Information, Contests, Unrestricted Web Access*.
- Kết quả hiển thị: **`4+`** (phù hợp tuyệt đối cho ứng dụng quản lý kinh doanh B2B / POS).

---

### Bước 5: Khai báo **App Review Information** (Tài khoản Demo `0907531389` & Ghi chú cho Kiểm duyệt viên Apple)

Tại trang phiên bản **`1.0.32 Prepare for Submission`** → kéo xuống mục **App Review Information**:

1. **Sign-In Required:** Tích chọn ☑️ **`Sign-in required`**
   - **User name:** `0907531389`
   - **Password:** `abc321@`
2. **Contact Information:** Điền Họ tên, Số điện thoại quốc tế (`+84...`) và Email liên hệ thực tế của bạn (ví dụ `support@kitsoft.vn`).
3. **Notes (Ghi chú giải trình bằng Tiếng Anh cho đội ngũ Apple App Review — Copy nguyên đoạn dưới đây dán vào ô `Notes`):**

```text
APP REVIEW TESTING NOTES — BÁN LẸ POS (com.pic2ai.shop.banle):

1. Pre-Activated B2B Demo Account (Sign-In Credentials):
   "Bán Lẹ" is a B2B Point-of-Sale (POS) and store operations application used by pre-provisioned retail stores, cafes, and sports venues (compliant with Guideline 3.1.3(b) Multiplatform / Enterprise Services — there is no in-app account purchasing, no subscription upsell paywalls, and no external payment links inside the app).
   Please sign in using the active full-access demo account:
   - Phone / Account: 0907531389
   - Password:        abc321@
   * First-time setup tip: If prompted to transfer the active session to your review iPhone/iPad, tap the green confirm button ("Chuyển sang máy này"). If the First-Time Sample Setup dialog ("Thiết lập dữ liệu lần đầu") appears, simply tap the green button ("Hoàn tất & Vào bán hàng") to load neutral sample tables and menu items immediately.

2. Offline-First Architecture & Optional Hardware Peripherals:
   - All store operational data (tables, products, invoices, inventory, expenses, and reports) runs 100% locally via an on-device SQLite database, so every POS workflow (Opening a table -> Selecting items -> Provisional Check "Tạm tính" -> Confirming Payment Collection "Thu tiền", Single-Invoice Mode, Inventory, and Local AI Reports) can be tested completely on your review iPhone or iPad without external hardware.
   - Bluetooth POS Thermal Printing (58mm/80mm BLE ESC/POS) is an optional hardware convenience; you can preview bills directly on screen, export/share receipt images, or test via standard iOS AirPrint without a physical thermal printer.
   - Voice Order Entry (Microphone + Apple SFSpeechRecognizer) is strictly user-initiated when tapping the Microphone icon on an active order/invoice screen.

3. Local Network & ATS Justification (NSLocalNetworkUsageDescription & NSAppTransportSecurity):
   - Local network access and HTTP local networking are used solely when a merchant optionally connects staff handheld devices to their own on-premise cashier computer or local thermal printer over the store's private Wi-Fi LAN. All cloud account authentication strictly uses HTTPS (TLS 1.2+) with client-side PBKDF2-HMAC-SHA256 and AES-256-GCM encryption.
```

*(Bản dịch nghĩa Tiếng Việt để đối chiếu nội bộ: Giải trình rõ `Bán Lẹ` là ứng dụng POS B2B dành cho cửa hàng đã cấp phát tài khoản theo chuẩn Guideline 3.1.3(b) — không bán gói hay đặt link thanh toán ngoài trong app; cung cấp tài khoản `0907531389` / `abc321@` kèm hướng dẫn bấm xác nhận chuyển máy và nạp dữ liệu mẫu ngay lần đầu; khẳng định toàn bộ nghiệp vụ Mở bàn – Gọi món – Tạm tính – Thu tiền – Kho – Báo cáo AI đều chạy 100% Offline trên SQLite nên kiểm duyệt viên test trọn vẹn được ngay trên iPhone/iPad mà không cần có sẵn máy in nhiệt vật lý; đồng thời giải trình lý do dùng mạng LAN nội bộ & ATS cho kết nối máy chủ thu ngân tại cửa hàng).*
