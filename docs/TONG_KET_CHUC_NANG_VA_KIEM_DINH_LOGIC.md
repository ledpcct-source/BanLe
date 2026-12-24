# TỔNG KẾT CHỨC NĂNG, KIỂM ĐỊNH LUỒNG DỮ LIỆU 3 CHẾ ĐỘ & ĐỀ XUẤT CẢI TIẾN
**Dự án:** `KitPOS — Quản Lý Quán • Sân • Shop POS` (`QuanLySan_ComposeMultiplatform`)  
**Nền tảng:** Kotlin Multiplatform + Compose Multiplatform (Windows / macOS / Linux Desktop, Android, iOS)  
**Ngày kiểm định:** 07/12/2026  

---

## PHẦN 1. TỔNG KẾT TOÀN BỘ CHỨC NĂNG CỦA PHẦN MỀM

### 1.1. Kiến trúc Đa nền tảng & Đa mô hình
- **100% Giao diện chia sẻ (`commonMain`):** Chạy đồng nhất trên Máy tính thu ngân (**Windows/macOS/Linux**), Máy tính bảng & Điện thoại (**Android / iOS**), tự động thích ứng bố cục 3 cấp (`Desktop Left Sidebar`, `Tablet Navigation Rail`, `Phone Bottom Bar + Horizontal Swipe Pager`).
- **3 Mô hình kinh doanh (`BusinessModel`):**
  1. **☕ Quán Cà phê / Quán ăn (`CAFE_QUAN_AN`):** Phục vụ tại bàn & mang về (`0 đ/giờ`), gọi món nhanh, tách dòng khuyến mãi, trừ kho nguyên liệu theo định lượng công thức.
  2. **🏟️ Sân thể thao / Bida / Karaoke (`SAN_THE_THAO`):** Tự động đếm phút và tính tiền giờ theo đơn giá sân/bàn + cộng dồn tiền đồ uống, phụ kiện, dịch vụ gọi kèm.
  3. **🛍️ Shop / Cửa hàng bán lẻ (`SHOP_BAN_HANG`):** Bán hàng theo đơn, quét mã vạch, quản lý Xuất - Nhập - Tồn trực tiếp 1-1 theo sản phẩm, quản lý Lô & Hạn sử dụng (FEFO), Nhà cung cấp & Công nợ, Bảo hành theo hóa đơn.
- **4 Chế độ nguồn dữ liệu (`ServerType`):**
  1. **💾 SQLite Cục bộ (`SQLITE_LOCAL`):** Hoạt động 100% Offline trên máy tính/thiết bị với cơ chế `WAL mode`, an toàn khi mất mạng Internet.
  2. **📡 Máy chủ nội bộ LAN (`MAY_QUAY` — Ktor CIO Embedded Server + SSE + UDP Discovery):** Máy tính quầy đóng vai trò máy chủ SQLite (mặc định cổng `8686`, bảo vệ bằng mã PIN + QR Code); điện thoại nhân viên cùng Wi-Fi quét QR để gọi món, đồng bộ tức thời `< 50ms` qua Server-Sent Events (SSE) và có hàng đợi lưu tạm `PosOutbox` khi rớt Wi-Fi.
  3. **🏢 Máy chủ LAN Backend (`NOI_BO`):** Kết nối REST API tới máy chủ Spring Boot nội bộ.
  4. **🔥 Đám mây (`FIREBASE`):** Kết nối đồng bộ dữ liệu từ xa qua Internet/4G.

---

### 1.2. Danh mục 8 Phân hệ Nghiệp vụ Chính

| STT | Phân hệ (Nhãn mặc định) | Chức năng chi tiết |
| :--- | :--- | :--- |
| **1** | **🪑 Sơ đồ bàn / Sơ đồ sân / Chỉ bán hàng** | • Xem trạng thái trực quan (Trống, Đang phục vụ, Đã chốt tính tiền chờ thu, Đặt trước).<br>• Hỗ trợ kéo thả sắp xếp vị trí bàn/sân, lọc theo khu vực/tầng, cấu hình 1–3 hàng ngang hoặc lưới 1–4 cột.<br>• Giao diện **Chỉ bán hàng (`ChiBanHangScreen`)** tối ưu cho quầy bán nhanh không dùng sơ đồ bàn.<br>• Mở bàn, gọi món nhanh nhiều cột, sửa giá bán linh hoạt (món giá động), ghi chú món, hủy/giảm món có lưu vết nhân viên & lý do hủy.<br>• Quy trình thanh toán chuẩn: **Tạm thu/Đặt cọc** ➔ **Chốt tính tiền (in phiếu tạm tính)** ➔ **Thu tiền (Tiền mặt / Chuyển khoản VietQR)** & in lại hóa đơn gần nhất. |
| **2** | **📅 Đặt trước** | • Tạo lịch hẹn đặt bàn/sân theo khung giờ, tên khách, số điện thoại và ghi chú.<br>• Theo dõi số lượng lịch hẹn trực tiếp trên huy hiệu (badge) thanh điều hướng. |
| **3** | **☕ Thực đơn / Hàng hóa** | • Quản lý danh mục món ăn, đồ uống, dịch vụ, mặt hàng bán lẻ (ảnh món, mã hàng, mã vạch, đơn vị tính, giá vốn, giá bán, món yêu thích, món giá động).<br>• Thiết lập **Định lượng nguyên liệu (`thanh_phan_mon`)** cho từng món (sao chép nhanh công thức từ món tương tự, tự động tính lại giá vốn món khi giá nguyên liệu đổi).<br>• Quản lý **Chương trình Khuyến mãi (`KhuyenMaiTabContent`)** dạng Master-Detail: giảm % riêng cho từng món/nhóm món, lọc theo Thứ trong tuần, giới hạn thời hạn ngày, đơn tối thiểu và giới hạn tổng số lượt áp dụng. |
| **4** | **📦 Tồn kho** *(đổi từ Kho vật liệu)* | • **Chế độ Quán/Sân:** Quản lý danh mục vật tư/nguyên liệu, nhập kho đi chợ (cập nhật giá vốn), xuất hủy hao hụt, kiểm kê thực tế, cảnh báo chạm tồn tối thiểu.<br>• **Chế độ Shop / Kho nâng cao:** Phiếu nhập hàng nhiều dòng, tính **giá vốn bình quân gia quyền**, quản lý **Lô & Hạn sử dụng (xuất kho theo chuẩn FEFO)**, quản lý **Nhà cung cấp & Sổ công nợ/Phiếu chi trả nợ NCC**, tra cứu **Bảo hành sản phẩm** theo hóa đơn, báo cáo Xuất - Nhập - Tồn (XNT). |
| **5** | **💸 Chi phí** | • Giao diện danh sách tối giản quản lý các khoản chi phí phát sinh & định kỳ (Thuê mặt bằng, Điện/Nước/Internet, Mua vật tư lẻ, Lương nhân viên, Bảo trì, Khác).<br>• Hộp thoại **Thêm / Sửa chi phí** hỗ trợ nhập tổng tiền theo khoảng thời gian linh hoạt (VD: `1 ngày`, `1 tháng = 30 ngày`, `1.5 tháng = 45 ngày`, `6 tháng = 180 ngày`...) — tự động chia đều mức chi phí/ngày phục vụ tính lợi nhuận bên Báo cáo. |
| **6** | **👥 Nhân viên & Thu** | • Quản lý hồ sơ nhân viên, mật khẩu, lương định mức tháng và bật/tắt trạng thái làm việc.<br>• Hệ thống **Phân quyền chi tiết (RBAC)** với 5 vai trò mẫu (*Admin, Quản lý, Thu ngân, Phục vụ, Thủ kho*) và **11 quyền hạn độc lập**.<br>• **Sổ thu nhân viên & Bàn giao ca (`phieu_thu`, `phieu_ban_giao_thu`):** Tách bạch số tiền từng nhân viên đã Tạm thu / Thu thanh toán (Tiền mặt vs Chuyển khoản), đối soát tiền mặt thực nộp và ghi nhận chênh lệch thừa/thiếu khi bàn giao ca. |
| **7** | **📊 Báo cáo** | • Thống kê Doanh thu gộp, Khuyến mãi, Doanh thu thuần, Tiền giờ vs Tiền dịch vụ, Tiền mặt vs Chuyển khoản; tách riêng các đơn *"Đã chốt tính tiền nhưng chưa thu tiền"*.<br>• **Báo cáo Lợi nhuận ròng (P&L):** `Doanh thu thuần − Giá vốn hàng bán (COGS) − Chi phí vận hành phân bổ theo ngày (gồm cả lương định mức tự phân bổ) = Lợi nhuận ròng`, kèm công cụ **Đồng bộ giá vốn hồi tố** cho hóa đơn cũ và bảng lợi nhuận chi tiết từng ngày.<br>• **Thống kê Hủy món:** Tổng hợp số lần hủy, số lượng và giá trị tiền hủy theo từng nhân viên để chống thất thoát gian lận. |
| **8** | **⚙️ Cài đặt & Tiện ích Hệ thống** | • Chia 5 nhóm khoa học: **Cửa hàng & Máy in** (thông tin quán, Wifi in cuối bill, máy in nhiệt 58mm), **Vận hành & Sơ đồ** (3 chế độ vận hành, sơ đồ bàn, nâng cấp mô hình & chốt tồn đầu kỳ), **Giao diện & Hiển thị** (**Ẩn/Hiện & Đặt nhãn tùy ý cho từng mục Menu bên trái**, 5 bảng màu Theme, Dark Mode, tỷ lệ cỡ chữ & kích thước tên đối tượng), **Kết nối & Sao lưu** (Máy chủ LAN QR/PIN, xuất/nhập file Backup JSON, chuyển dữ liệu sang PC mới qua LAN), **Bản quyền & Hệ thống** (Gói Free/Pro, quản lý slot thiết bị con, kiểm tra cập nhật & xem Nhật ký chẩn đoán hệ thống).<br>• Tích hợp **Trợ lý AI nội bộ Offline (`PosChatbotPanel`)**: Dự báo danh sách cần đi chợ hôm nay, thống kê ngân sách nhập hàng, phát hiện bất thường vận hành và hướng dẫn thao tác nhanh. |

---

## PHẦN 2. KIỂM ĐỊNH LUỒNG DỮ LIỆU & LOGIC GIỮA 3 CHẾ ĐỘ VẬN HÀNH

Hệ thống điều phối 3 chế độ vận hành thông qua `OperatingMode` (`composeApp/src/commonMain/kotlin/com/kitsoft/quanlysan/config/OperatingMode.kt`) và bộ chuyển đổi bất đồng bộ có khóa `Mutex` + `Timeout` là `ServerConfigSync` (`ServerConfigSync.kt`).

### 2.1. Sơ đồ Luồng Dữ liệu Tổng thể theo 3 Chế độ

```mermaid
flowchart TD
    subgraph UI["Tầng Giao Diện & Chế Độ Vận Hành"]
        M1["💰 CHỈ BÁN HÀNG (CHI_BAN_HANG)\nBàn khách lẻ mặc định #900\nKhông sơ đồ kho • Thu nhanh"]
        M2["🟢 ĐƠN GIẢN (DON_GIAN)\nSơ đồ Bàn/Sân/Đơn • Thu nhanh\nĐếm tồn 1-1 cơ bản (cho phép âm kho)"]
        M3["🔵 CHUYÊN NGHIỆP (CHUYEN_NGHIEP)\nĐầy đủ Tạm thu • Định lượng • Kho nâng cao\nChặn bán hết hàng • Bàn giao ca • Đặt trước"]
    end

    M1 --> ORDER["1. Mở đơn & Gọi món (moSan / themMon)\nGhi bảng danh_sach_san + hoa_don + chi_tiet_mon\nGhi nhận gia_von_luc_ban & tách dòng Khuyến mãi"]
    M2 --> ORDER
    M3 --> ORDER

    ORDER --> TAM_THU{"Có bật TAM_THU?"}
    TAM_THU -- "Chuyên nghiệp (Bật)" --> PT_TAM["Ghi phieu_thu (loai = TAM_THU)\nCập nhật da_tam_thu trên bàn & hóa đơn"]
    TAM_THU -- "Chỉ bán hàng / Đơn giản (Tắt)" --> CHOT

    PT_TAM --> CHOT["2. Chốt tính tiền (chotTinhTien)\nda_chot_tinh_tien = 1 (Khách kiểm đơn / In tạm tính)"]
    CHOT --> THU["3. Thu tiền & Đóng đơn (traSan)\nhoa_don.tinh_trang = DA_THANH_TOAN\nGhi phieu_thu (THU_THANH_TOAN = tong_tien - da_tam_thu)\nCộng +1 so_luot_da_dung cho CTKM"]

    THU --> KHO{"Cơ chế Trừ Kho khi Thu tiền\n(LocalKhoService.truKhoTheoHoaDonInternal)"}
    KHO -- "CHI_BAN_HANG\n(dinhLuong=0, demTon=0)" --> K0["Không trừ kho\nKhông sinh phieu_kho"]
    KHO -- "DON_GIAN hoặc SHOP\n(dinhLuong=0, demTon=1)" --> K1["Trừ tồn 1-1 trên mon_dich_vu.sl_ton\nSinh phieu_kho (id_food > 0) + Trừ lô FEFO"]
    KHO -- "CHUYEN_NGHIEP Cafe/Sân\n(dinhLuong=1)" --> K2["Trừ nguyên liệu trên vat_tu.sl_ton\ntheo công thức thanh_phan_mon\nSinh phieu_kho (id_vtu > 0)"]

    K0 --> PNL["4. Báo cáo Doanh thu & Lợi nhuận ròng (P&L)\nLãi ròng = Doanh thu thuần - Giá vốn lúc bán - Chi phí chia ngày"]
    K1 --> PNL
    K2 --> PNL
```

### 2.2. Ma trận Đối chiếu 11 Cờ Logic giữa 3 Chế độ (`TinhNang`)

| Tính năng (`TinhNang`) | 💰 Chỉ bán hàng | 🟢 Đơn giản | 🔵 Chuyên nghiệp | Tác động trực tiếp lên Luồng Dữ liệu SQLite |
| :--- | :---: | :---: | :---: | :--- |
| `THU_TIEN_NHANH` | ✅ Bật | ✅ Bật | ❌ Tắt | Bật: Bỏ bước tích xác nhận phụ sau khi đã bấm *Tính tiền*. (*Lưu ý: Cả 3 chế độ vẫn bắt buộc `da_chot_tinh_tien = 1` ở tầng DB `traSan`*). |
| `TAM_THU` | ❌ Tắt | ❌ Tắt | ✅ Bật | Tắt: `LocalSqliteService.tamThu()` chặn cứng ở tầng DB, mọi hóa đơn thu 1 lần duy nhất khi thanh toán. |
| `DINH_LUONG` | ❌ Tắt | ❌ Tắt | ✅ Bật | Bật (trên Cafe/Sân): Trừ `vat_tu.sl_ton` theo `thanh_phan_mon`, tự tính `mon_dich_vu.gia_von = Σ(định lượng × giá vật tư)`. |
| `DEM_TON` | ❌ Tắt | ✅ Bật | ✅ Bật | Bật (khi `isShopMode` hoặc `dinhLuong = false`): Trừ 1-1 vào `mon_dich_vu.sl_ton`. |
| `CHAN_BAN_HET_HANG` | ❌ Tắt | ❌ Tắt | ✅ Bật | Bật (trên Shop): `verifyShopStockAvailableInternal` tính cả số lượng đang nằm ở các đơn `DANG_THUE` khác (`reservedOther`) để chặn vượt tồn. |
| `KHO_NANG_CAO` | ❌ Tắt | ❌ Tắt | ✅ Bật | Mở Phiếu nhập nhiều dòng, Lô/HSD FEFO, Nhà cung cấp & Công nợ, Báo cáo XNT. |
| `BAO_HANH` | ❌ Tắt | ❌ Tắt | ✅ Bật | Hiển thị & tra cứu `chi_tiet_mon.bao_hanh_thang` chụp tại thời điểm bán. |
| `MA_VACH` | ❌ Tắt | ✅ Bật | ✅ Bật | Tìm kiếm/gọi món và nhập kho bằng `mon_dich_vu.ma_vach` / Camera QR-Barcode. |
| `DAT_TRUOC` | ❌ Tắt | ❌ Tắt | ✅ Bật | Ẩn/hiện phân hệ Đặt trước (`hoa_don.tinh_trang = 'DAT_TRUOC'`). |
| `SO_THU_BAN_GIAO` | ❌ Tắt | ❌ Tắt | ✅ Bật | Tắt: Vẫn ghi `phieu_thu` ngầm dưới DB nhưng UI Nhân sự rút gọn thành *"Doanh thu theo NV"*, ẩn quy trình nộp quỹ bàn giao ca. |
| `BAO_CAO_NANG_CAO` | ❌ Tắt | ❌ Tắt | ✅ Bật | Mở phân tích Lãi gộp, Giá vốn (COGS) và Bảng tính Lợi nhuận ròng P&L. |

---

## PHẦN 3. CÁC LỖ HỔNG LOGIC, DỮ LIỆU & BẢO MẬT PHÁT HIỆN QUA KIỂM ĐỊNH

Qua rà soát trực tiếp mã nguồn tầng SQLite, tầng chuyển đổi chế độ và tầng đồng bộ mạng LAN, dưới đây là **8 lỗ hổng thực tế** cần lưu ý:

### 🔴 Lỗ hổng 1 (Mức Cao — Toàn vẹn dữ liệu Sao lưu & Chuyển máy)
**Bản ghi Sao lưu / Khôi phục / Chuyển PC (`exportFullSnapshot` & `importSnapshot`) làm rơi mất dữ liệu Khuyến mãi, Giá vốn lúc bán, Phương thức thanh toán và Bảo hành**
- **Vị trí mã nguồn:** `LocalSqliteService.kt` (dòng `4751–4829` và `4931–5012`).
- **Nguyên nhân:**
  1. Câu lệnh `SELECT` bảng `hoa_don` trong `exportFullSnapshot` chỉ đọc 15 cột cơ bản, **bỏ sót** `hinh_thuc_tt`, `da_tam_thu`, `giam_gia`, `ten_khuyen_mai`, `id_kmai`, `nguoi_mo`, `nguoi_tinh_tien`, `nguoi_thu_tien`, `tai_khoan_thu`. Khi khôi phục sang máy mới, **100% hóa đơn lịch sử bị ép về `'TIEN_MAT'`** (lệch báo cáo Chuyển khoản vs Tiền mặt), mất toàn bộ số tiền giảm giá và tên thu ngân.
  2. Câu lệnh `SELECT` bảng `chi_tiet_mon` **bỏ sót** `gia_von_luc_ban`, `bao_hanh_thang`, `is_kmai`, `id_kmai`, `ptram_kmai`. Sau khi khôi phục, **toàn bộ Giá vốn lịch sử về `0 đ`** (khiến báo cáo Lãi gộp / Lợi nhuận ròng sai lệch), các dòng tách khuyến mãi mất cờ `is_kmai = 1` và mất hạn bảo hành đã bán.
  3. Hai bảng `khuyen_mai` và `khuyen_mai_ctiet` chưa được đưa vào `SqliteFullBackupSnapshot`.

---

### 🔴 Lỗ hổng 2 (Mức Cao — Liên thông giữa 3 Chế độ vận hành)
**Chuyển sang chế độ `Chỉ bán hàng (CHI_BAN_HANG)` khi đang có Bàn/Sân mở dở dang làm "ẩn treo" hóa đơn và tiền Tạm thu**
- **Vị trí mã nguồn:** `ServerConfigSync.kt` (dòng `198–228`), `DashboardScreen.kt` (dòng `1256`), `ChiBanHangScreen.kt`.
- **Nguyên nhân:** Khi quán đang ở chế độ `Đơn giản` hoặc `Chuyên nghiệp` và có các bàn đang mở (`tinh_trang = 'DANG_THUE'`, ví dụ `Bàn 01`, `Bàn 02` đã gọi món hoặc đã nhận tiền cọc `TAM_THU`), nếu quản lý bấm chuyển sang **`Chỉ bán hàng`**, hệ thống cho chuyển ngay mà không kiểm tra bàn đang mở. Màn hình `ChiBanHangScreen` chỉ thao tác trên duy nhất bàn khách lẻ `#900`, khiến các đơn `DANG_THUE` ở `Bàn 01`, `Bàn 02` bị ẩn hoàn toàn:
  - Tiền `TAM_THU` của các bàn đó vẫn nằm trong sổ `tienMatChuaNop` của nhân viên nhưng thu ngân không thấy bàn đâu để tất toán.
  - Ở mô hình Shop, số lượng hàng trong các bàn bị ẩn vẫn bị tính vào `reservedOther` (`LocalSqliteService.kt:1908`), gây khóa tồn kho ảo.

---

### 🔴 Lỗ hổng 3 (Mức Cao — Logic Tồn kho giữa `Đơn giản` và `Chuyên nghiệp`)
**Tồn tại "2 sổ tồn kho song song" (`mon_dich_vu.sl_ton` vs `vat_tu.sl_ton`) gây đứt gãy số liệu khi đổi chế độ hoặc bán món không pha chế**
- **Vị trí mã nguồn:** `LocalKhoService.kt` (dòng `530–551`), `LocalSqliteService.kt` (dòng `1896`).
- **Nguyên nhân:**
  1. Trên mô hình **Quán Cafe / Sân thể thao**:
     - Ở **Chế độ Đơn giản** (`dinhLuong = false, demTon = true`), khi thanh toán hệ thống trừ tồn 1-1 vào cột **`mon_dich_vu.sl_ton`**.
     - Khi nâng lên **Chế độ Chuyên nghiệp** (`dinhLuong = true, demTon = true`), nhánh `else if (OperatingMode.dinhLuong)` chiếm quyền ưu tiên tuyệt đối và chỉ trừ bảng **`vat_tu`** (theo `thanh_phan_mon`). Hệ quả kép:
       - Toàn bộ số tồn đã nhập trước đó ở `mon_dich_vu.sl_ton` trong chế độ *Đơn giản* bị bỏ không.
       - Các mặt hàng bán sẵn trong quán Cafe/Sân cầu lông (như *Nước suối đóng chai, Nước tăng lực, Ống cầu lông, Quấn cán vợt*) nếu người dùng chỉ bật `quan_ly_ton = 1` trên món mà không tạo công thức nguyên liệu giả bên `vat_tu` thì **sẽ không được trừ tồn kho** khi ở chế độ *Chuyên nghiệp*!
  2. Ngoài ra, hàm `verifyShopStockAvailableInternal` (`LocalSqliteService.kt:1896`) khóa cứng điều kiện `if (AppConfig.isShopMode && ...)`, dẫn đến khi ở mô hình Cafe/Sân dù quản lý có bật công tắc **`Chặn bán khi hết hàng (CHAN_BAN_HET_HANG)`** trong Cài đặt thì công tắc này hoàn toàn không có tác dụng.

---

### 🔴 Lỗ hổng 4 (Mức Cao — Bảo mật Mạng LAN & Phân quyền RBAC)
**Lộ mật khẩu Plaintext qua RPC LAN, thiếu kiểm tra quyền ở tầng RPC và có thể giả mạo `actorUsername`**
- **Vị trí mã nguồn:** `PosLanRpcDispatcher.kt` (dòng `117–120`, `198–245`, `825–971`), `LocalSqliteService.kt` (`nhan_vien.mat_khau`).
- **Nguyên nhân:**
  1. Mật khẩu nhân viên đang lưu dạng văn bản thuần (`plaintext`) trong cột `nhan_vien.mat_khau`. Đặc biệt, RPC `"getDanhSachNhanVien"` trả toàn bộ danh sách `D_NHANVIEN` (kèm `matKhau`) về cho mọi máy con kết nối LAN.
  2. Một số RPC nhạy cảm trong `PosLanRpcDispatcher.kt` chưa kiểm tra `requirePermissionInternal`:
     - `themChiPhiVanHanh`, `capNhatChiPhiVanHanh`, `xoaChiPhiVanHanh`, `dongBoGiaVonHoiTo` (nhân viên không có quyền quản lý vẫn có thể gọi qua API LAN).
     - `themSan`, `renameSan`, `huyMoSan`, `saveVatTu`, `deleteVatTu`, `nhapKho`, `xuatHuy`, `kiemKe`, `saveDinhLuong`.
  3. Định danh người thực thi trên LAN hiện dựa vào chuỗi `"actorUsername"` do client tự đính kèm trong JSON thay vì `SessionToken` sinh ra sau bước `"login"`.

---

### 🟠 Lỗ hổng 5 (Mức Trung bình–Cao — Tính nguyên tử SQLite khi Thanh toán)
**Hàm chốt thanh toán `traSan` chưa bọc trong một SQLite Transaction duy nhất**
- **Vị trí mã nguồn:** `LocalSqliteService.kt` (dòng `2851–3115`).
- **Nguyên nhân:** Quá trình thu tiền thực hiện liên tiếp 6 bước ghi (`rebuildKhuyenMaiLinesInternal` ➔ `UPDATE hoa_don` ➔ `UPDATE khuyen_mai` ➔ `INSERT phieu_thu` ➔ `truKhoTheoHoaDonInternal` ➔ `UPDATE danh_sach_san SET tinh_trang = 'TRONG'`) ở chế độ auto-commit rời rạc. Nếu máy thu ngân mất điện hoặc sập nguồn đúng giữa chừng, hóa đơn có thể đã chuyển sang `DA_THANH_TOAN` nhưng bàn chưa về `TRONG` hoặc chưa ghi nhận `phieu_thu` vào sổ ca nhân viên.

---

### 🟠 Lỗ hổng 6 (Mức Trung bình–Cao — Đồng bộ Hàng đợi Offline `PosOutbox`)
**Điện thoại mất Wi-Fi khi gửi lại (`PosOutbox.flush`) có thể đẩy nhầm món của khách cũ vào hóa đơn khách mới**
- **Vị trí mã nguồn:** `PosOutbox.kt` (dòng `71–101`) & `PosLanRpcDispatcher.kt` (dòng `268–305`).
- **Nguyên nhân:** Khi nhân viên gọi món trên điện thoại lúc mất Wi-Fi, lệnh `themMon` được xếp vào `PosOutbox`. Nếu trong lúc điện thoại chưa kịp kết nối lại, khách ở bàn đó đã thanh toán xong tại quầy PC (bàn về `TRONG` hoặc đã mở lượt khách mới với `idHdon` mới):
  - Khi điện thoại có Wi-Fi lại, `PosLanRpcDispatcher` dòng `272–275` tự lấy `currentSan.idHdonHienTai` (hoặc tự gọi `moSan` mở bàn mới nếu bàn đang `TRONG`), dẫn tới **cộng nhầm món cũ vào hóa đơn đoàn khách mới** hoặc tự mở bàn "ma".
  - Đồng thời, nếu Máy quầy trả lỗi nghiệp vụ (`PosServerException`, ví dụ món vừa hết hàng), `PosOutbox` dòng `89` tự động `drop(1)` xóa luôn lệnh đó mà không giữ lại trong danh sách cảnh báo để nhân viên xử lý lại với khách.

---

### 🟡 Lỗ hổng 7 (Mức Trung bình — Nghiệp vụ Đặt trước `DAT_TRUOC`)
**Lịch đặt trước chưa kiểm tra trùng khung giờ, đổi trạng thái bàn sớm và chưa tự động gắn với lượt Nhận bàn (`moSan`)**
- **Vị trí mã nguồn:** `LocalSqliteService.kt` (dòng `3411–3466` và `1781–1869`).
- **Nguyên nhân:**
  1. `datSanTruoc` chưa kiểm tra trùng khung giờ (`gioBd..gioKt`) trên cùng `idBan` và cùng `ngay_dat`.
  2. Dù đặt lịch cho **ngày mai / tuần sau**, câu lệnh `UPDATE danh_sach_san` vẫn đổi ngay trạng thái bàn hôm nay sang `DAT_TRUOC`. Khi một đoàn khách vãng lai vào ngồi hôm nay rồi thanh toán (`traSan`), bàn bị reset về `TRONG` làm mất nhãn `DAT_TRUOC`; ngược lại bản ghi `hoa_don (tinh_trang = 'DAT_TRUOC')` không được chuyển trạng thái khi khách đặt đến nhận bàn (`moSan` đang tạo một `id_hdon` mới độc lập).

---

### 🟡 Lỗ hổng 8 (Mức Trung bình — Đua tranh lượt Khuyến mãi cuối & Giá vốn lúc bán trong Chế độ `Chỉ bán hàng`)
- **Đua tranh lượt Khuyến mãi (`LocalSqliteService.kt:3884, 3048`):** Số lượt đã dùng (`so_luot_da_dung`) chỉ cộng `+1` lúc bấm *Thu tiền*, không giữ chỗ (reserve) trên các bàn đang áp khuyến mãi. Nếu CTKM chỉ còn 1 lượt cuối và 2 bàn cùng áp dụng, bàn thanh toán sau sẽ bị báo lỗi hết lượt ngay tại quầy dù đã in phiếu tạm tính có giảm giá cho khách.
- **Giá vốn khi khởi đầu ở `Chỉ bán hàng` (`LocalSqliteService.kt:1884, 5600`):** Ở chế độ `Chỉ bán hàng`, người dùng không nhập giá vốn lúc đầu nên `chi_tiet_mon.gia_von_luc_ban = 0`. Phần mềm đã có nút *"Đồng bộ giá vốn hồi tố"* rất hay trong Báo cáo P&L, nhưng khi người dùng nâng cấp từ `Chỉ bán hàng` lên `Đơn giản / Chuyên nghiệp` qua Wizard chốt tồn đầu kỳ (`chotTonDauKyNhanh`), hệ thống chưa tự động hỏi/chạy `dongBoGiaVonHoiTo()`, khiến báo cáo lợi nhuận các ngày trước vẫn báo giá vốn bằng 0 cho tới khi người dùng tự tìm thấy nút đồng bộ nhỏ trong Báo cáo.

---

## PHẦN 4. ĐỀ XUẤT LỘ TRÌNH CẢI TIẾN (THEO ĐỘ ƯU TIÊN)

> ✅ **CẬP NHẬT TRẠNG THÁI (07/12/2026):** Toàn bộ **6 hạng mục trọng yếu thuộc Nhóm P0 và Nhóm P1** bên dưới **ĐÃ ĐƯỢC VÁ TRỰC TIẾP VÀO MÃ NGUỒN** (`PasswordHasher.kt`, `LocalSqliteService.kt`, `LocalKhoService.kt`, `ServerConfigSync.kt`, `PosLanProtocol.kt`, `PosLanClient.kt`, `PosOutbox.kt`, `PosLanRpcDispatcher.kt`, `SessionManager.kt`, `AuthApiClient.kt`, `NhanSuRepository.kt`, `Models.kt`).

### 🚀 Nhóm P0 — Ưu tiên Khắc phục Ngay (ĐÃ VÁ HOÀN TẤT ✅)
1. **Nâng cấp `SqliteFullBackupSnapshot` lên `version = 6`:**
   - Bổ sung đầy đủ 100% các cột của `hoa_don` (`hinh_thuc_tt`, `giam_gia`, `id_kmai`, `ten_khuyen_mai`, `da_tam_thu`, `nguoi_mo`, `nguoi_tinh_tien`, `nguoi_thu_tien`, `tai_khoan_thu`) và `chi_tiet_mon` (`gia_von_luc_ban`, `bao_hanh_thang`, `is_kmai`, `id_kmai`, `ptram_kmai`), đồng thời thêm 2 danh sách `khuyenMai` & `khuyenMaiChiTiet` vào gói sao lưu/chuyển máy.
2. **Bọc Transaction nguyên tử cho `traSan` & `tamThu`:**
   - Sử dụng `BEGIN IMMEDIATE TRANSACTION;` ... `COMMIT;` (kèm `ROLLBACK;` trong `catch`) bao quanh toàn bộ quá trình chốt hóa đơn, ghi phiếu thu, cộng lượt khuyến mãi, trừ kho và trả bàn về `TRONG`.
3. **Chốt chặn an toàn khi chuyển sang chế độ `Chỉ bán hàng`:**
   - Trong `ServerConfigSync.doiCheDoAnToan(CheDoVanHanh.CHI_BAN_HANG)`, kiểm tra số bàn đang `DANG_THUE` (ngoài bàn `#900`). Nếu `> 0`, hiển thị cảnh báo yêu cầu thu ngân thanh toán hoặc hủy các bàn đang mở trước khi thu gọn về chế độ 1 bàn khách lẻ.

### ⚙️ Nhóm P1 — Chuẩn hóa Liên thông Logic 3 Chế độ & Mạng LAN
4. **Hợp nhất trừ kho "Lai (Hybrid)" cho Chế độ Chuyên nghiệp trên Cafe/Sân:**
   - Trong `LocalKhoService.truKhoTheoHoaDonInternal`: Khi cả `dinhLuong` và `demTon` cùng bật, với mỗi món trong hóa đơn:
     - Nếu món **có công thức** trong `thanh_phan_mon` ➔ trừ nguyên liệu ở bảng `vat_tu`.
     - Nếu món **không có công thức** nhưng `quan_ly_ton == 1` (như nước đóng chai, khăn lạnh, phụ kiện thể thao) ➔ tự động trừ 1-1 ở `mon_dich_vu.sl_ton`!
   - Nhờ vậy, quán Cafe/Sân vừa pha chế theo gram/ml vừa bán hàng đóng chai lẻ cực kỳ mượt và không bị lệch tồn khi chuyển từ *Đơn giản* lên *Chuyên nghiệp*.
5. **Gắn `expectedHdonId` / `sessionEpoch` vào `PosOutboxItem`:**
   - Khi điện thoại lưu tạm thao tác offline, ghi kèm `idHdon` tại thời điểm bấm. Lúc kết nối lại, nếu bàn trên Máy quầy đã đóng hoặc đổi sang `idHdon` của khách mới, không tự động nhét món vào đơn mới mà chuyển sang danh sách *"Món chờ thu ngân xác nhận"*.
6. **Mã hóa mật khẩu & Token phiên LAN:**
   - Băm mật khẩu nhân viên bằng `SHA-256 + Salt` qua `KitCrypto`, xóa trường `matKhau` khỏi JSON trả về của `getDanhSachNhanVien`, và cấp `sessionToken` lưu trong RAM trên Máy quầy khi gọi RPC `"login"` để xác thực quyền RBAC chuẩn xác cho mọi RPC ghi dữ liệu (bao gồm Chi phí, Kho, Thực đơn).

### ✨ Nhóm P2 — Cải tiến Trải nghiệm Người dùng & Thương mại hóa
7. **Hoàn thiện vòng đời Lịch Đặt Trước (`DAT_TRUOC`):**
   - Kiểm tra chống trùng khung giờ khi tạo lịch; chỉ bật trạng thái `DAT_TRUOC` trên sơ đồ bàn khi lịch hẹn thuộc ngày hôm nay (hoặc trước giờ hẹn ≤ 2 tiếng); thêm nút **"Nhận bàn"** chuyển trực tiếp bản ghi `DAT_TRUOC` sang `DANG_PHUC_VU` (kết chuyển luôn tiền cọc thành phiếu `TAM_THU`).
8. **Tự động gợi ý Đồng bộ Giá vốn khi nâng cấp chế độ:**
   - Ngay cuối bước *Chốt tồn đầu kỳ (`chotTonDauKyNhanh`)* khi nâng cấp từ `Chỉ bán hàng` lên `Đơn giản / Chuyên nghiệp`, thêm tùy chọn tích sẵn `[x] Áp dụng giá vốn vừa nhập cho các hóa đơn trước đây chưa có giá vốn` để bảng Lợi nhuận ròng chính xác ngay lập tức.
9. **Đóng gói chuẩn MSIX / Win32 Installer ký số cho Microsoft Store:**
   - Tắt cờ `AppConfig.isDebugMode = false` ở bản `release`, bổ sung thông tin phiên bản hiển thị trực tiếp ở chân Sidebar và hỗ trợ tham số cài đặt im lặng (`/quiet /norestart`) cho gói cài đặt Windows.
