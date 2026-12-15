# BÁO CÁO KIỂM THỬ TOÀN DIỆN HỆ THỐNG KITPOS (MÁY CHỦ PC & APP MÔ PHỎNG ANDROID)

- **Ngày thực hiện kiểm thử:** Đêm 05/12 – Rạng sáng 06/12/2026
- **Vai trò kiểm thử:** Người dùng thực tế (Chủ quán/Admin, Quản lý ca, Thu ngân, Nhân viên phục vụ, Thủ kho) kết hợp Kiểm thử viên kỹ thuật (QA/Dev)
- **Môi trường chạy thực tế:**
  - **Máy chủ chính (Host PC):** Chạy trực tiếp bản đóng gói độc lập `dist\QuanLySanCafePOS-Portable\QuanLySanCafePOS.exe` (Windows 11 x64, Java 17 Runtime nhúng sẵn, SQLite WAL mode, Ktor CIO LAN Server).
  - **Thiết bị kết nối (Mô phỏng Android POS):** Chạy tiến trình độc lập `QuanLySanCafePOS.exe --role=android-sim` (khung hình điện thoại `420×880 dp`, thư mục lưu trữ tách biệt hoàn toàn, kết nối qua IP mạng LAN thực tế `192.168.1.100` bằng HTTP RPC + luồng đẩy SSE `/pos/events` + tự tìm IP UDP `8687`) kết hợp bộ kiểm thử tự động đa luồng giả lập 12 điện thoại thao tác đồng thời.
- **Kết quả tổng thể:** **22 / 22 kịch bản ĐẠT (100%)** — Cả tiến trình giao diện Máy chủ PC lẫn App mô phỏng Android hoạt động ổn định xuyên suốt (`Responding = True`), **0 lần văng/tự đóng ứng dụng**.

---

## 1. Phân tích nguyên nhân & Khắc phục lỗi "Máy chủ PC tự đóng khi thao tác kết nối"

Qua kiểm tra chuyên sâu mã nguồn và tái hiện thực nghiệm trên bản Portable (`console = false`), hiện tượng ứng dụng trên máy tính đôi lúc thao tác bình thường nhưng **văng tự đóng ngay khi bật/đổi kết nối hoặc khi điện thoại kết nối vào** xuất phát từ **3 nguyên nhân kỹ thuật gốc rễ**:

### Nguyên nhân 1 (Chính yếu): Ngoại lệ bất đồng bộ trong Ktor CIO + Cơ chế tự thoát mặc định của Compose Desktop
- **Hiện tượng kỹ thuật:** Khi bật/tắt nhanh công tắc Máy chủ nội bộ, bấm lưu lại Cổng/PIN hoặc khi cổng `8686` chưa kịp giải phóng trên Windows (`BindException: Address already in use`), hàm `embeddedServer(CIO).start(wait = false)` sinh ra coroutine nội bộ `HttpServerKt$httpServer$acceptJob$1` không gắn `CoroutineExceptionHandler`. Ngoại lệ này bắn thẳng ra `Thread.defaultUncaughtExceptionHandler`. Trong Compose Multiplatform Desktop (`application {}`), bộ bắt lỗi mặc định sẽ ném lại ngoại lệ lên luồng giao diện Swing và gọi `exitApplication()` làm cửa sổ **tự tắt tức khắc không hiện thông báo** (do `console = false`).
- **Đã khắc phục:**
  1. Kiểm tra thăm dò cổng mạng (`ServerSocket` với `reuseAddress = true`, tự thử lại êm ái khi vừa đóng cổng cũ) trước khi khởi tạo Ktor CIO.
  2. Cấu hình `serverConfig { parentCoroutineContext = SupervisorJob() + Dispatchers.IO + ktorExceptionHandler }` để thu hồi mọi lỗi socket bất đồng bộ ngay bên trong tầng mạng.
  3. Ghi đè `Thread.setDefaultUncaughtExceptionHandler` và `LocalWindowExceptionHandlerFactory` trong `Main.kt` để **chặn đứng hành vi tự tắt cửa sổ**, ghi đầy đủ StackTrace vào DB/File log và hiển thị hộp thoại cảnh báo an toàn cho người dùng tiếp tục làm việc.

### Nguyên nhân 2 (Nghiêm trọng khi có điện thoại kết nối): Đụng độ con trỏ native JNI `SQLiteConnection` giữa luồng UI và luồng LAN Server
- **Hiện tượng kỹ thuật:** Toàn bộ các hàm đọc/ghi trong `LocalSqliteService` đều khóa `dbMutex`, **ngoại trừ** hàm `getTodayPaidSummaryBlocking()` được gọi trực tiếp trên luồng giao diện (`SanRepository.getKpiReport()`) không qua `dbMutex`. Ngay khoảnh khắc điện thoại kết nối và gửi RPC vào Ktor Server (đang chạy câu lệnh trên con trỏ C++ `sqlite3*` của `BundledSQLiteDriver`), giao diện Máy chủ đồng thời vẽ lại số liệu KPI và gọi `conn.prepare()` trên **cùng một con trỏ native `SQLiteConnection`**, gây lỗi bộ nhớ tầng C++ (`STATUS_ACCESS_VIOLATION` — tắt phụt tiến trình `.exe`).
- **Đã khắc phục:**
  1. Loại bỏ hoàn toàn việc truy cập `SQLiteConnection` trực tiếp từ luồng UI trong `getTodayPaidSummaryBlocking()`, chuyển sang đọc từ bộ đệm RAM `@Volatile` được cập nhật tự động bên trong khóa `dbMutex`.
  2. Bổ sung `PRAGMA busy_timeout = 5000;` cho kết nối SQLite WAL.

### Nguyên nhân 3: Cập nhật biến trạng thái `mutableStateOf` của Compose từ luồng mạng nền
- **Hiện tượng kỹ thuật:** Các biến `LanConnectionState.status`, `PosOutbox.items`, `SanRepository.lastFetchDurationMs`, `MenuApiClient.lastDebugSql` được ghi trực tiếp từ luồng `Dispatchers.IO` / `Default` trong lúc giao diện đang đọc frame Compose, dễ gây `IllegalStateException` của hệ thống Snapshot khi nhiều gói tin SSE/RPC đổ về dồn dập.
- **Đã khắc phục:** Bọc toàn bộ cập nhật trạng thái đa luồng trong `Snapshot.withMutableSnapshot { ... }` và chuyển các biến debug nền sang `@Volatile`.

### Lỗi nghiệp vụ phát hiện thêm trong quá trình kiểm thử đóng vai người dùng & Đã vá ngay
- **Phát hiện (`TC-C2`):** Khi nhân viên phục vụ thao tác trên bàn Cà phê/Quán ăn hoặc đơn Shop (`donGiaGio = 0đ`), nếu gõ nhầm thừa số 0 ở bước **Tạm thu** (ví dụ đơn `74,000đ`, đã tạm thu `30,000đ` còn `44,000đ` nhưng bấm tạm thu tiếp `90,000đ`), hệ thống cũ vẫn cho lưu khiến tổng tạm thu vượt tổng hóa đơn.
- **Đã khắc phục:** Trong `LocalSqliteService.tamThu`, với các bàn/đơn không tính giờ theo phút (`donGiaGio == 0đ`), bắt buộc đơn phải có món và chặn nghiêm ngặt nếu `soTien > conPhaiThu`. Riêng mô hình **Sân thể thao / Bida (`donGiaGio > 0đ`)** vẫn cho phép nhận tiền cọc sân ngay từ phút mở sân đầu tiên (`TC-F1`).

---

## 2. Bổ sung Hộp thoại Loading kết nối & Hệ thống Nhật ký Khởi tạo / Lỗi (DB + File)

1. **Hộp thoại Loading trực quan (`ConnectionLoadingDialog`):**
   - Tự động hiển thị và khóa bấm đúp ở mọi điểm thao tác kết nối:
     - Bật / Tắt / Đổi cổng & mã PIN Máy chủ nội bộ trên PC (`LanHostPlatform.isSwitchingFlow`).
     - Quét tìm địa chỉ IP tự động trong mạng Wi-Fi (`Tự tìm IP` trên màn hình Đăng nhập & Cài đặt).
     - Kiểm tra kết nối & xác thực mã PIN (`ServerConfigDialog`, `SettingScreen`, `BackupSyncDialog` — kèm giới hạn `HttpTimeout` 4.5s–7s chống treo vô hạn khi nhập sai IP).
     - Đăng nhập vào Máy quầy từ điện thoại và bấm đồng bộ lại khi chập chờn mạng trên thanh tiêu đề Dashboard.
2. **Ghi nhận Nhật ký Khởi tạo, Kết nối & Lỗi kép (Tệp `.log` + Bảng SQLite `system_logs`):**
   - **Tệp log trên ổ đĩa (ghi đồng bộ ngay từ dòng đầu tiên hàm `main()` / `MainActivity.onCreate()`):**
     - Trên Máy tính: `%USERPROFILE%\.quanlysan_pos\logs\kitpos-YYYY-MM-DD.log` và tệp chuyên chứa cảnh báo/lỗi `kitpos-errors.log` (tự động xoay vòng khi vượt 5 MB).
     - Trên App mô phỏng Android: `%USERPROFILE%\.quanlysan_pos_android_sim\logs\...`
     - Trên Điện thoại Android thực: `<App ExternalFilesDir>/logs/kitpos-YYYY-MM-DD.log` và `kitpos-errors.log`.
   - **Bảng SQLite `system_logs`:** Lưu đầy đủ `ngay_gio`, `muc_do` (`INFO`, `WARN`, `ERROR`, `FATAL`), `nguon` (`STARTUP`, `CONNECT`, `LAN_AUTH`, `RPC_DISPATCH`, `UNCAUGHT_THREAD`, `UI_WINDOW`), `thong_diep`, `chi_tiet` (StackTrace đầy đủ) và `thiet_bi`.
   - **Trình xem trực tiếp cho Dev trong Cài đặt:** Tại **Cài đặt -> Dữ liệu & Sao lưu -> Nhật ký khởi tạo, kết nối & lỗi (Dev Log)**, có thể bấm **"Xem Nhật ký DB & File"** (lọc riêng lỗi, bung xem StackTrace) hoặc **"Mở thư mục Log"**.

### Mẫu log thực tế ghi nhận từ phiên chạy kiểm thử
```text
[06/12/2026 00:40:43.444] [INFO] [STARTUP] (DesktopHost/main#1) Khởi động tiến trình ứng dụng — Mode=DESKTOP_HOST | OS=Windows 11 10.0 (amd64) | Java 17.0.21.0.3 | DataDir=...\kitpos_e2e_cafe
[06/12/2026 00:40:43.526] [INFO] [STARTUP] (DesktopHost/main#1) Đã nạp cấu hình lưu trữ — ServerType=SQLITE_LOCAL, BusinessModel=CAFE_QUAN_AN, LanHostEnabled=true, LanPort=18686
[06/12/2026 00:40:43.745] [INFO] [STARTUP] (DesktopHost/DefaultDispatcher-worker-1#23) SQLite cục bộ sẵn sàng (WAL mode) — Size=1778KB | Bàn/Đơn=9 | Món=14 | HĐ đã thu=0
[06/12/2026 00:40:44.175] [INFO] [CONNECT] (DesktopHost/DefaultDispatcher-worker-5#32) Đã bật Máy chủ nội bộ (SQLite Host): IPs=[192.168.1.100] • Port=18686 • PIN=686868
[06/12/2026 00:40:53.268] [WARN] [LAN_AUTH] (DesktopHost/DefaultDispatcher-worker-5#32) Từ chối kết nối từ 192.168.1.100 do nhập sai mã PIN
[06/12/2026 00:40:53.286] [INFO] [CONNECT] (DesktopHost/DefaultDispatcher-worker-9#42) Thiết bị mới kết nối vào Máy quầy: Android_SSE_Client (192.168.1.100)
```

---

## 3. Kết quả kiểm thử chi tiết 22 kịch bản (Đóng vai người dùng thực tế)

| Mã TC | Phân hệ / Vai trò | Nội dung kiểm thử thực tế | Số liệu / Phản hồi ghi nhận | Kết quả |
| :--- | :--- | :--- | :--- | :---: |
| **TC-A1** | Kết nối LAN / Nhân viên | Bấm **Tự tìm IP** qua giao thức UDP Broadcast `8687` | Tìm thấy `KITPOS_SERVER_V1\|18686\|May Quay Cafe PC` chỉ sau **6 ms** | **ĐẠT** |
| **TC-A2** | Bảo mật mạng Wi-Fi | Điện thoại nhập sai mã PIN (`000000`) gọi vào Máy chủ | Chặn ngay lập tức với `HTTP 401 Unauthorized`, ghi cảnh báo `LAN_AUTH` vào log | **ĐẠT** |
| **TC-A3** | Đồng bộ thời gian thực | Điện thoại đặt bàn trước & theo dõi luồng đẩy SSE `/pos/events` | Nhận tín hiệu `INIT` và sự kiện `SAN` sau **51–64 ms** (không cần hỏi vòng gây tốn pin) | **ĐẠT** |
| **TC-A4** | Mất mạng / Hàng đợi tạm | Gửi lặp cùng `requestId` như khi điện thoại có Wi-Fi lại đẩy `PosOutbox` | Cả 2 lần trả về cùng 1 mã hóa đơn, **không mở bàn/ghi món trùng lặp** | **ĐẠT** |
| **TC-A5** | Chịu tải đa thiết bị | **12 luồng giả lập 12 điện thoại** bắn **100 RPC song song** vào SQLite Máy chủ | **100/100 thành công** trong **109 ms** (trung bình **~1.1 ms/yêu cầu**), PC mượt 100% | **ĐẠT** |
| **TC-B1** | Chủ quán (`admin`) | Thử khóa/xóa tài khoản Admin duy nhất của cửa hàng | Chặn an toàn: *"Không thể xóa/khóa tài khoản Admin duy nhất của hệ thống!"* | **ĐẠT** |
| **TC-B2** | Quản trị Nhân sự | Tạo 4 nhân sự (`quanly01`, `thungan01`, `phucvu01`, `thukho01`) với công tắc quyền riêng | `phucvu01` chỉ có `MO_BAN_GOI_MON, TAM_THU, TINH_TIEN` (đã tắt Thu tiền, Xóa món, Nhập kho) | **ĐẠT** |
| **TC-B3** | Nhân viên (`thukho01`) | Tự đổi mật khẩu cá nhân & thử đăng nhập lại bằng mật khẩu cũ | Mật khẩu cũ bị từ chối, mật khẩu mới đăng nhập thành công | **ĐẠT** |
| **TC-B4** | Kiểm soát gian lận | Dùng `phucvu01` cố tình gọi thẳng lệnh **Xóa món** và **Thu tiền đóng bàn** | SQLite chặn cứng cả 2 thao tác: *"Nhân viên 'Le Phuc Vu' không được cấp quyền..."* | **ĐẠT** |
| **TC-C1** | Phục vụ (Quán Cafe) | Mở `Bàn 01`, gọi `2 Cà phê sữa đá` + `1 Trà đào cam sả` (`74,000đ`), **Tạm thu `30,000đ` TM** & bấm **Tính tiền** | `Đã tạm thu = 30,000đ`, `Còn phải thu = 44,000đ`, bật cờ `ĐÃ TÍNH` trên sơ đồ bàn | **ĐẠT** |
| **TC-C2** | Phục vụ (Chống nhầm số) | Thử bấm **Tạm thu `90,000đ`** vượt quá `44,000đ` còn phải thu trên `Bàn 01` | Hệ thống từ chối: *"Số tiền tạm thu vượt quá số tiền còn phải thu của đơn (44000 đ)!"* | **ĐẠT** |
| **TC-C3** | Thu ngân (Quán Cafe) | Thu ngân đăng nhập, bấm **Thu tiền `44,000đ` còn lại (Chuyển khoản)** | Đóng `Bàn 01`, tự động trừ nguyên liệu pha chế theo định lượng (`BAN_HANG`) | **ĐẠT** |
| **TC-D1** | Quản lý Thu Nhân viên | Kiểm tra bảng tổng hợp tiền thu từng nhân viên trong ca | Tách chuẩn xác: `phucvu01` giữ TM chưa nộp `30,000đ`; `thungan01` thu CK `44,000đ` (TM giữ `0đ`) | **ĐẠT** |
| **TC-D2** | Quản lý (Bàn giao ca) | Xác nhận nhận bàn giao tiền mặt từ `phucvu01` (thực nộp `28,000đ`, thiếu `2,000đ`) | Lưu biên bản đối soát `Chênh lệch = -2,000đ`, đưa tiền mặt chưa nộp của `phucvu01` về `0đ` | **ĐẠT** |
| **TC-E1** | Chủ Shop (`SHOP_BAN_HANG`) | Khởi chạy chế độ **Shop / Cửa hàng bán lẻ** & đồng bộ cấu hình sang Android | Đồng bộ tự động `businessModel = SHOP_BAN_HANG`, đơn vị gọi là **`Đơn`** | **ĐẠT** |
| **TC-E2** | Thủ kho Shop | Tạo `Giày Cầu Lông Yonex` (Giá nhập `200k`, chọn `+25%` = `250k`, Tồn đầu `3`), sau đó nhập thêm `2 Đôi` & nâng giá bán `+30%` (`260k`) | Cộng tồn trực tiếp lên **`5 Đôi`**, cập nhật giá bán mới **`260,000đ`** | **ĐẠT** |
| **TC-E3** | Nhân viên bán Shop | Tạo đơn lẻ, thử chọn mua **`6 Đôi`** trong khi tồn kho chỉ có **`5 Đôi`** | Chặn bán ngay: *"Không đủ tồn kho... Tồn kho: 5 Đôi • Có thể bán tối đa: 5 Đôi."* | **ĐẠT** |
| **TC-E4** | Khóa bán khi Hết hàng | Bán hết `5 Đôi` -> Tồn về **`0`**; mở đơn tiếp theo thử bán **`1 Đôi`** | Chặn tuyệt đối: *"Mặt hàng 'Giày Cầu Lông Yonex' đã HẾT HÀNG (Tồn kho: 0), không thể bán!"* | **ĐẠT** |
| **TC-E5** | Dịch vụ đi kèm tại Shop | Bán mục dịch vụ `Công đan cước vợt` (`quanLyTon = 0`, `slTon = 0`) | Cho phép lên đơn và thanh toán bình thường vì là dịch vụ không quản lý tồn vật lý | **ĐẠT** |
| **TC-E6** | Kế toán / Chủ Shop | Kiểm tra **Báo cáo Xuất - Nhập - Tồn 1-1** (không định lượng) | Khớp tuyệt đối: `Tồn đầu 3 + Nhập 2 - Xuất bán 5 = Tồn cuối 0`; `Doanh thu 1,300,000đ - Giá vốn 1,000,000đ = Lãi gộp 300,000đ` | **ĐẠT** |
| **TC-F1** | Sân thể thao / Bida | Mở `Sân Cầu Lông 01` (`80,000đ/giờ`), nhận tiền cọc **Tạm thu `50,000đ`** ngay phút 0 & Thanh toán | Cho phép nhận cọc đầu giờ hợp lệ trên sân tính giờ, hoàn tất trả sân chính xác | **ĐẠT** |
| **TC-F2** | Kiểm soát Dev Log | Truy vấn bảng `system_logs` & kiểm tra sức khỏe 4 cửa sổ `.exe` sau toàn bộ bài test | Lưu đủ log `STARTUP`, `CONNECT`, `LAN_AUTH`, `RPC_DISPATCH`; **100% cửa sổ phản hồi mượt** | **ĐẠT** |
| **TC-G1** | Chế độ **Chỉ bán hàng** (`CHI_BAN_HANG`) | Tạo mặt hàng tồn `0`, bán `3` sản phẩm (`540,000đ`) & bấm **Thu tiền 1 bước** | Bán mượt không chặn kho; doanh thu tăng ngay `540,000đ`; `slTon` giữ nguyên `0.0` và `phieu_kho = 0` | **ĐẠT** |
| **TC-G2** | Chặn Tạm thu khi tắt cờ | Gọi `tamThu` khi đang ở chế độ **Chỉ bán hàng** (`TAM_THU=0`) | Máy chủ từ chối rõ ràng: *"Chức năng Tạm thu đang tắt... Vui lòng bấm Thu tiền trực tiếp!"* | **ĐẠT** |
| **TC-G3** | Chế độ **Đơn giản** (`DON_GIAN`) | Mặt hàng tồn `2`, bán `3` cái (`75,000đ`) & thu tiền 1 bước | Cho phép bán vượt tồn (`CHAN_BAN_HET_HANG=0`), cộng doanh thu lên `615,000đ`, trừ tồn 1-1 về `-1.0` | **ĐẠT** |
| **TC-G4** | Chế độ **Chuyên nghiệp** (`CHUYEN_NGHIEP`) | Chuyển sang Chuyên nghiệp: thử bán mặt hàng đang âm tồn, sau đó bán mặt hàng còn tồn có `Tạm thu` + `Thu tiền` | Chặn cứng mặt hàng hết hàng (`đã HẾT HÀNG`); mặt hàng còn tồn tạm thu `300k` + thu `600k` chuẩn xác, tồn `2 -> 1` | **ĐẠT** |
| **TC-G5** | Quán Cà phê ở **Chỉ bán hàng** | Mô hình `CAFE_QUAN_AN` chọn **Chỉ bán hàng**, bán `2` ly (`70,000đ`) & thu tiền | Cộng ngay vào doanh thu (`1,585,000đ`), không trừ nguyên vật liệu định lượng | **ĐẠT** |
| **TC-G6** | Phân quyền đổi chế độ | Tài khoản `phucvu01` (không có quyền `QUAN_LY_NHAN_SU`) thử gọi RPC đổi chế độ vận hành | Máy chủ chặn cứng theo quyền nhân sự; tiến trình Host PC & Android Sim hoạt động ổn định 100% | **ĐẠT** |
| **TC-G7** | Bàn mặc định `"Khách vãng lai"` & Đổi tên | Khởi chạy **Chỉ bán hàng** trên Desktop (không thêm bàn, không khu vực/bố cục) | Khởi tạo mặc định bàn **`Khách vãng lai`** (`idBan=900`); đổi tên sang `Quay Ban Le So 1` lưu bền vững | **ĐẠT** |
| **TC-G8** | Hủy lượt mở bán chưa thu | Bấm **Mở bán** rồi bấm **Hủy lượt** khi chưa thu tiền | Đưa bàn về `TRONG`, **0 hóa đơn ảo `0đ`** phát sinh trong doanh thu | **ĐẠT** |
| **TC-G9** | Giữ lịch sử món đơn cuối sau thu tiền | Mở bán -> chọn 2 món (`62,000đ`) -> bấm **Thu tiền** | Hóa đơn trả `tenBan`, `tongTien = 62,000đ`, đủ 2 dòng món (`getLastPaidReceipt`) và người thu tiền | **ĐẠT** |
| **TC-G10** | Ai bấm Thu tiền tính doanh thu người đó (mọi chế độ) | `nv_mo` mở bàn & gọi món; lần lượt `thungan_thu` và `admin` bấm **Thu tiền** qua cả 3 chế độ | `nv_mo = 0đ`, `thungan_thu = 80,000đ (2 đơn)`, `admin = 22,000đ (1 đơn)` — ghi đúng 100% cho người bấm Thu tiền | **ĐẠT** |
| **TC-G11** | Tab **Khuyến mãi** trong Thực đơn (`khuyen_mai`) | Tạo khuyến mãi `KM10` (`Giam 10% Khai Truong`), kiểm tra danh sách, bật/tắt & xóa | Lưu SQLite chuẩn xác, hỗ trợ giảm theo `%` hoặc `đ` (toàn đơn hoặc theo món), bật/tắt nhanh & xóa mượt | **ĐẠT** |
| **TC-G12** | Áp dụng Khuyến mãi & Tính doanh thu thực thu | Đơn `62,000đ` áp dụng `KM10 (-6,200đ)` do `thungan_thu` xác nhận thu tiền | Doanh thu & `LastPaidReceipt` ghi đúng `55,800đ` (`giamGia = 6,200đ`) tính 100% cho `thungan_thu`, `nv_mo = 0đ` | **ĐẠT** |
| **TC-H1** | Quản lý KM theo từng món kiểu Vaadin (`khuyen_mai_ctiet`) | Tạo 1 CTKM `KM Nhậu Cuối Tuần` (`soLuotToiDa = 2`), gán `Bia Tiger` giảm **`5%`** và `Khô Mực Nướng` giảm **`10%`**, để `Nước Suối` không giảm | Bảng `khuyen_mai_ctiet` lưu riêng đúng `%` từng món ngay trong cùng 1 chương trình (`soMonApDung = 2`, `soLuotConLai = 2`) | **ĐẠT** |
| **TC-H2** | Vòng lặp `for` tách dòng KM từng món trong `chi_tiet_mon` | Gọi `2 Bia (40k) + 1 Khô Mực (120k) + 1 Nước Suối (10k)` -> bấm **Áp khuyến mãi**, sau đó tăng Bia lên `4 Lon` | Tách chuẩn **5 dòng** (`3 món gốc + 2 dòng 🎁 KM`: Bia `-5%` và Mực `-10%`, Nước suối không sinh dòng KM); tăng Bia `2 -> 4` tự cập nhật dòng KM thành `-4,000đ` (`tongTien = 194,000đ`) | **ĐẠT** |
| **TC-H3** | Quản lý lượt khuyến mãi & Chặn khi hết lượt | Thu tiền đơn 1 (`194k`) và đơn 2 (`235k`, chế độ Chỉ bán hàng) dùng hết `2/2` lượt; mở đơn 3 thử áp lại `KM_NHAU` | Sau đơn 1: `soLuotConLai = 1`; sau đơn 2: `soLuotConLai = 0` (`LastPaidReceipt` giữ đủ 4 dòng tách KM); đơn 3 chặn chính xác: *"đã hết lượt áp dụng (2/2 lượt)"* | **ĐẠT** |
| **TC-H4** | Báo cáo chi tiết Doanh thu & Khuyến mãi (`BaoCaoScreen`) | Truy vấn `getDoanhThuVaKhuyenMaiReport` sau 2 hóa đơn có khuyến mãi do `thungan_km` thu | Khớp tuyệt đối: `Doanh thu gốc = 470,000đ`, `Đã khuyến mãi = 41,000đ`, `Thực thu = 429,000đ` (`TM 194k + CK 235k`), `Còn 0/2 lượt`, ghi `429,000đ` cho `thungan_km` | **ĐẠT** |

---

## 4. Hướng dẫn chạy thử nhanh vào ngày mai

1. **Chạy thử ngay 2 máy (1 Máy chủ PC + 1 App mô phỏng Android) trên cùng máy tính:**
   - Nhấp đúp tệp **`chay-thu-2-may.bat`** ở thư mục gốc dự án.
   - Cửa sổ lớn ở giữa là **Máy chủ chính PC**: Đăng nhập (`admin` / `123456` hoặc bấm *Vào bán hàng ngay*) -> Bấm nút **`IP: ...`** góc trên bên phải để bật Máy chủ và xem **Mã PIN 6 số**.
   - Cửa sổ dọc bên phải là **App mô phỏng Android**: Bấm **`Tự tìm IP`** -> Nhập **Mã PIN** hiển thị trên Máy chủ -> Đăng nhập bằng tài khoản `admin` hoặc tài khoản nhân viên vừa tạo trong mục **Nhân sự & Thu**.
2. **Chạy trên Máy tính thực & Điện thoại Android thực cùng mạng Wi-Fi:**
   - **Máy tính Windows:** Chạy `dist\QuanLySanCafePOS-Portable\QuanLySanCafePOS.exe` (hoặc giải nén từ `dist\QuanLySanCafePOS-Portable.zip`). Nếu Windows hỏi quyền mạng lần đầu, chọn **Allow access** (hoặc chạy `Mo-Cong-Firewall-8686.bat` bằng quyền Administrator nếu mạng chặn).
   - **Điện thoại Android:** Cài tệp `dist\QuanLySanCafePOS-Debug.apk` (đã kiểm định chữ ký APK v2 hợp lệ) -> Chọn chế độ **`📡 Máy quầy`** -> Bấm **`Quét mã QR`** trên màn hình máy tính (hoặc bấm **`Tự tìm IP`**).

---

## 5. Đánh giá góc độ người dùng & Đề xuất nhỏ tiếp theo (Tùy chọn)

- **Điểm mạnh nổi bật hiện tại:**
  - Tốc độ đồng bộ nội bộ cực nhanh (dò UDP `6ms`, đẩy thay đổi SSE `~55ms`, truy vấn SQLite `~1.1ms`), nhẹ máy và tiết kiệm pin trên điện thoại.
  - Luồng tách `Tính tiền` – `Tạm thu` – `Thu tiền` kết hợp `Nhận bàn giao tiền mặt` sát với thực tế vận hành quán/sân/shop có nhiều ca nhân viên, chống thất thoát tiền mặt hiệu quả.
  - Chế độ Shop XNT 1-1 trực quan, chọn nhanh `%` lợi nhuận từ giá nhập và khóa bán chặt chẽ khi hết hàng.
- **Đề xuất mở rộng thêm nếu cần trong giai đoạn tới:**
  1. **Quét mã vạch (Barcode EAN-13 / QR sản phẩm) khi bán hàng Shop:** Hiện điện thoại đã có thư viện Google Code Scanner cho kết nối QR; có thể gắn thêm nút quét mã vạch sản phẩm ngay trên màn hình gọi món Shop để chạm 1 lần tự nhảy mặt hàng vào giỏ.
  2. **Bình quân gia quyền giá vốn khi nhập nhiều lô giá khác nhau:** Hiện tại khi nhập lô hàng mới có giá nhập thay đổi, hệ thống cập nhật theo giá nhập mới nhất đúng yêu cầu đơn giản dễ hiểu; nếu về sau Shop nhập số lượng lớn nhiều đợt chênh giá nhiều, có thể thêm tùy chọn tự tính *Giá vốn bình quân gia quyền*.
  3. **In phiếu bàn giao ca 58mm:** Cho phép in nhanh biên bản nhận bàn giao tiền mặt cuối ca trên máy in nhiệt Bluetooth/LAN để nhân viên và quản lý ký xác nhận giấy.
