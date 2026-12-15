# BanLe (KMP + Compose Multiplatform POS)

Dự án ứng dụng POS Quản Lý Bán Lẻ, Quán Cafe, Quán Ăn & Sân Thể Thao đa nền tảng (**Android, Desktop & iOS**), chia sẻ **100% Giao diện UI** bằng **Compose Multiplatform (Jetpack Compose for Multiplatform)**.

---

## 🌟 Tính Năng Trọng Tâm

1. **100% Shared UI**:
   - Viết giao diện 1 lần duy nhất bằng Kotlin Compose tại `composeApp/src/commonMain`, chạy nguyên bản trên cả **Android** và **iOS**.
2. **Khả năng Tùy Biến Giao Diện Cao Cho Mobile (`SettingScreen`)**:
   - **Đa dạng Theme Màu**:
     - 🟢 *Xanh Ngọc Thể Thao* (Emerald Sports POS)
     - 🔵 *Xanh Đại Dương* (Ocean Blue)
     - 🟠 *Cam Hoàng Hôn* (Sunset Coral)
     - 🖤 *Đêm Huyền Bí* (Midnight Neon OLED Dark Mode)
   - **Tùy biến Bố cục Lưới Sân (Grid Columns)**:
     - `1 Cột`: Tối ưu cho điện thoại màn hình nhỏ, cầm 1 tay.
     - `2 Cột`: Tiêu chuẩn cho smartphone hiện đại.
     - `3 Cột`: Tối ưu cho Máy tính bảng iPad / Android Tablet / Thiết bị POS chuyên dụng (Sunmi, Pax, iMin).
   - **Tùy biến Danh xưng Đơn vị**:
     - Cho phép đổi tên gọi phù hợp từng mô hình kinh doanh: *Sân*, *Bàn* (Bida, Cafe), *Phòng* (VIP/Gym), *Kiot*.
3. **Hiệu ứng Flash Screen Loading Mượt Mà (`FlashLoadingOverlay.kt`)**:
   - Tái hiện đầy đủ phong cách kính mờ Glassmorphism, vòng tròn xoay gradient kép, hiệu ứng nhịp tim (pulse glow) và thanh tiến trình gradient quét sáng khi chuyển tab hay làm mới dữ liệu.
4. **Nghiệp Vụ Sân Bãi Toàn Diện**:
   - **Màn hình Sân bãi**: Thẻ sân hiển thị trạng thái trực quan (*Đang chơi, Trống, Đặt trước*), tính giờ real-time, badge đồ uống gọi thêm.
   - **Mở sân nhanh**: Nhập tên khách, số điện thoại, ghi nhận giờ bắt đầu.
   - **Đặt trước**: Quản lý lịch hẹn, đặt cọc, nhận sân chỉ với 1 chạm.
   - **Gọi nước & Dịch vụ**: Menu đồ uống, dụng cụ thi đấu (cầu lông, bóng pickleball, thuê vợt), tự động tính vào tổng hóa đơn sân.
   - **Thanh toán & Trả sân**: Tính tiền giờ + tiền dịch vụ, hỗ trợ tiền mặt và VietQR chuyển khoản tức thời.
   - **Báo cáo kinh doanh**: KPI tổng doanh thu, cơ cấu tỷ trọng tiền giờ vs dịch vụ.

---

## 📁 Cấu Trúc Dự Án

```
BanLe/
├── gradle/
│   ├── libs.versions.toml             # Quản lý phiên bản dependencies tập trung
│   └── wrapper/                       # Gradle wrapper 8.10.2
├── settings.gradle.kts                # Cấu hình repositories và module include
├── build.gradle.kts                   # Root build script
├── composeApp/
│   ├── build.gradle.kts               # Cấu hình Kotlin Multiplatform + Android + iOS
│   └── src/
│       ├── commonMain/kotlin/com/kitsoft/quanlysan/
│       │   ├── App.kt                 # Root Composable
│       │   ├── Platform.kt            # Expect declaration
│       │   ├── model/Models.kt        # Domain models (San, LoaiSan, MonDichVu...)
│       │   ├── data/SanRepository.kt  # StateFlow Repository + Business Logic
│       │   ├── theme/                 # Design System (Color, Theme, Presets)
│       │   └── ui/
│       │       ├── components/        # CourtCard, FlashLoadingOverlay, BottomSheets...
│       │       └── screens/           # Dashboard, SanBai, DatSan, Menu, BaoCao, Setting
│       ├── androidMain/               # Android specific (MainActivity, Platform.android.kt)
│       └── iosMain/                   # iOS specific (MainViewController, Platform.ios.kt)
└── iosApp/
    ├── iosApp/
    │   ├── iOSApp.swift               # Điểm khởi chạy iOS SwiftUI
    │   └── ContentView.swift          # Nhúng ComposeUIViewController vào SwiftUI
    └── iosApp.xcodeproj/
```

---

## 🚀 Hướng Dẫn Chạy Dự Án

### 1. Môi trường yêu cầu
- **JDK 17** hoặc **JDK 21** (Đã có sẵn Temurin 21 trên máy).
- **Android Studio** (Ladybug / Koala hoặc mới hơn).
- **Xcode** (nếu build iOS trên macOS).

### 2. Chạy ứng dụng trên Android
- Mở thư mục `QuanLySan_ComposeMultiplatform` bằng **Android Studio**.
- Chọn target `composeApp` -> Chọn máy ảo Android hoặc điện thoại thật cắm cáp USB -> Bấm nút **Run (Shift + F10)**.
- Hoặc dùng terminal:
  ```bash
  ./gradlew :composeApp:assembleDebug
  ```

### 3. Chạy ứng dụng trên iOS (yêu cầu macOS)
- Mở thư mục `iosApp/iosApp.xcodeproj` bằng **Xcode**.
- Chọn thiết bị iPhone Simulator (ví dụ iPhone 16 Pro) -> Bấm **Run (Cmd + R)**.
- Xcode sẽ tự động gọi Gradle task `:composeApp:embedAndSignAppleFrameworkForXcode` và nạp ứng dụng Compose lên iOS.

### 4. Chạy ứng dụng trên Máy tính Desktop (Windows / macOS / Linux)
- Chạy trực tiếp bằng file chạy nhanh:
  - Nhấp đúp vào file `run-desktop.bat` tại thư mục gốc dự án.
- Hoặc dùng terminal:
  ```bash
  ./gradlew :composeApp:run
  ```
- Cơ sở dữ liệu **SQLite Cục bộ (Offline)** trên máy tính được lưu tự động tại `~/.quanlysan_pos/database/quanlysan_offline.db`, các tệp sao lưu xuất ra thư mục `Downloads/QuanLyPosBackup`.

### 5. Kết nối API Backend Spring Boot
- Khi triển khai thực tế, bạn chỉ cần thay thế `SanRepository.kt` bằng Ktor Client gọi đến server Spring Boot backend (đang chạy ở cổng `8081`):
  - Android Emulator: gọi `http://10.0.2.2:8081/api/...`
  - iOS Simulator: gọi `http://localhost:8081/api/...`
  - Điện thoại thật: gọi qua IP LAN máy chủ `http://192.168.x.x:8081/api/...`
