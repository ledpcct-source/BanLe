---
description: Quy tắc thiết kế giao diện (UI/UX), mã màu trung tâm và quy trình hoạt động nghiệp vụ bắt buộc cho dự án BanLe (Compose Multiplatform POS).
---

# Quy Tắc Thiết Kế Giao Diện & Quy Trình Hoạt Động Bắt Buộc (`BanLe`)

Mọi màn hình, hộp thoại, luồng xử lý dữ liệu và thành phần giao diện trong `BanLe` phải tuân thủ nghiêm ngặt các quy tắc sau mà không cần người dùng nhắc lại:

## 1. Không lặp lại cùng một thông tin hoặc nút cùng chức năng trên một giao diện (No Duplicate Info / Buttons per Screen)
- Mỗi mẩu thông tin (ví dụ: tên bàn/sân, tên khách như *"Khách vãng lai"*, trạng thái đơn, tổng số món, tên chương trình khuyến mãi) và mỗi nút chức năng chỉ hiển thị **một lần duy nhất** tại vị trí chính trên cùng một màn hình đang nhìn thấy.
- **Cấm** hiển thị cùng một thông tin ở cả cột trái và cột phải (ví dụ: cột trái/thanh trên đã có *"Khách vãng lai"* thì cột phải *"Món đã chọn"* không lặp lại *"• Khách vãng lai"* nữa), hoặc lặp lại giữa `AppHeader` và banner ngay bên dưới.

## 2. Phân tách thông tin Quản trị và thông tin Bán hàng / Chọn món (Context-Appropriate Metadata)
- Các nhãn/thuộc tính cấu hình quản trị như **`Giá động`** (*`🏷️ Giá động`*), thông số định lượng, ghi chú cấu hình kho... **CHỈ hiển thị tại giao diện Quản lý** (VD: `MenuScreen`, `ShopKhoComponents`, hộp thoại Thêm/Sửa món).
- **KHÔNG hiển thị** các nhãn cấu hình này trên **giao diện Chọn món / Bán hàng** (`MenuQuickOrderScreen`, bảng chọn món của `ChiBanHangScreen`) để giao diện chọn món sạch, thoáng và dễ quét mắt.
- Với món có `isGiaDong = true` ở màn hình bán hàng: **chỉ hiển thị nút tương tác nhập/đổi giá sau khi món đã được chọn vào đơn**, không gắn nhãn *"Giá động"* lên thẻ chọn món chưa chọn.

## 3. Gọn gàng, chuẩn Material Design & Di động / Điện thoại gập
- Ưu tiên Card chuẩn Material Design có bóng đổ nhẹ (`elevation = 2.dp`), bo góc sạch sẽ, tránh lẹm màu và tránh nhiều câu subtitle giải thích rườm rà.
- Tiêu đề nhãn in đậm ở `AppHeader` giữ ngắn gọn (tối đa 5 từ, dài hơn tự rút gọn `...`).
- Mọi nút bấm, chip và badge dùng `maxLines = 1, softWrap = false` (hoặc `overflow = TextOverflow.Ellipsis`), không để chữ nhảy xuống nhiều dòng trên điện thoại / điện thoại gập.
- Mọi hộp thoại (`Dialog`) trên di động giới hạn chiều cao tối đa **95% màn hình** (`windowInfo.heightDp * 0.95f`) và cuộn được, ưu tiên xếp dọc khi màn hình hẹp.
- Ở chế độ Production (`AppConfig.IS_PRODUCTION_MODE = true`), ẩn toàn bộ giao diện xem log / debug và không hiển thị công khai mã PIN ghép đôi LAN trên thanh tiêu đề.

## 4. Quy chuẩn Bảng quản lý, Thanh tìm kiếm & Thẻ tổng quan cho "Bán Lẹ" (Compact Table, Unified Toolbar & Slim KPI)
- **Hiển thị dạng Bảng dữ liệu (`PosDataTableCard`)**: Các phân hệ quản lý danh sách và số liệu (như *Tồn kho*, *Phiếu xuất/nhập*, *Báo cáo*, *Theo dõi in*...) bắt buộc hiển thị theo **dạng bảng (Data Table)** có thanh tiêu đề cột cố định, đường kẻ phân dòng mảnh và nền dòng xen kẽ nhẹ để hiển thị được nhiều dòng trên một khung nhìn, thay vì dùng các Card to nhiều tầng tốn diện tích.
- **Ô tìm kiếm nằm cùng hàng với các nút chức năng chính**: Thanh tìm kiếm (`PosSearchField` gọn `38.dp`) phải đặt **cùng một hàng ngang** với các nút thao tác chính (như `+ Thêm`, `Nhập`, `Xuất`), không tách ô tìm kiếm chiếm riêng một dòng độc lập bên dưới thanh công cụ.
- **Card tổng quan (KPI) nhỏ gọn, vừa tầm nhìn**: Thẻ thống kê tổng quan (`KpiMetricCard`) thiết kế mỏng gọn (padding `7–10.dp`, icon nhỏ `20–22.dp`, giá trị chính `14–16.sp` trên 1 dòng), bỏ các câu subtitle giải thích dài dòng để nhường tối đa không gian hiển thị cho bảng dữ liệu bên dưới.

## 5. Quy tắc Hoạt động Nghiệp vụ Mở bàn – Gọi món – Tính tiền (Mandatory POS Operational Workflow)
- **5.1. Click vào bàn KHÔNG tự tạo hóa đơn — Nút `Mở bàn` mới là tính bắt đầu:**
  - Click vào thân thẻ bàn (hoặc bàn trên sơ đồ 2D) khi bàn đang **Trống / Đặt trước** chỉ mở xem bàn ở trạng thái **chưa mở**, tuyệt đối **không** tự động gọi `moSan` / `moSanSync` tạo hóa đơn ngầm.
  - Chỉ khi bấm nút **`Mở bàn`** (trên thẻ bàn hoặc nút **`Mở bàn (Bắt đầu)`** trong màn gọi món) mới khởi tạo hóa đơn và bắt đầu tính giờ phục vụ.
  - **Khi chưa mở bàn mà chọn món** (chạm món, quét mã vạch hoặc thu âm giọng nói): giao diện phải hiển thị rõ trạng thái khóa mờ (không chạy hiệu ứng hover/ripple giả tạo) **VÀ** bắt buộc chặn lại, bật **hộp thoại cảnh báo (`Dialog` chặn thao tác, tuyệt đối không chỉ dùng flash overlay vài trăm mili-giây)** nêu rõ chưa mở đơn/bàn kèm nút `Đóng` và `Mở <đơn/bàn> ngay`. Tuyệt đối không tự mở bàn ngầm.
  - **Khi bàn đang mở** (`DANG_THUE`, kể cả đang phục vụ hay đã tạm tính chờ thu): bấm vào bàn ở mọi chế độ vận hành **luôn nhảy vào giao diện Gọi món (`MenuQuickOrderScreen`)**, không bao giờ nhảy thẳng sang màn Thanh toán.
- **5.2. Chọn món tự động ghi thẳng vào hóa đơn — Cấm làm nút `"Ghi món"`:**
  - Ở **mọi chế độ vận hành** (`Đơn giản`, `Chuyên nghiệp`...), một khi bàn đã mở, mọi thao tác chạm chọn món, tăng/giảm số lượng hoặc đổi giá món đều **tự động ghi trực tiếp vào hóa đơn** ngay lập tức.
  - **Tuyệt đối không** tạo nút *"Ghi món"*, *"Ghi món vào đơn"* hay *"Cập nhật đơn"*.
- **5.3. Quy trình thanh toán chuẩn 2 bước & Dấu check xác nhận thu tiền:**
  - Khi đã có món trong hóa đơn: **Bước 1** là bấm **`Tạm tính`**, **Bước 2** là bấm **`Thu tiền`**. **Cấm** dùng các nhãn gây hiểu lầm như *"Chốt bill"* hoặc *"Thu nhanh"*.
  - Tại **Bước 2 (`Thu tiền`)** — đây là thao tác tài chính quan trọng — bắt buộc phải có **dấu check xác nhận số tiền cần thu** (`☑ Xác nhận thu đủ <số tiền>`) mới mở khóa nút `Thu tiền` (nếu số tiền phải thu thay đổi do khuyến mãi / tạm thu / thêm bớt món thì phải tự động reset dấu check để xác nhận lại).

## 6. Hệ thống Mã màu Trung tâm Đồng bộ theo Cài đặt chung (Unified Dynamic Theme Tokens)
- Toàn bộ giao diện bắt buộc sử dụng bảng mã màu trung tâm động (`PosThemePalette`, `PosColors.HeaderBg`, `PosColors.HeroGradient`, `PosColors.Primary`, `PosColors.Accent`, `PosColors.Border`, `PosColors.TextPrimary`... trong `Color.kt` và `MaterialTheme.colorScheme` trong `Theme.kt`).
- **Cấm** gán cứng mã màu hex lệch chủ đề hoặc lưu biến màu `val` tĩnh cấp file khiến giao diện không đổi màu khi người dùng đổi **Chủ đề màu sắc (`ThemePreset`)** hoặc **Chế độ nền tối (`Dark Mode`)** trong Cài đặt chung.

## 7. Quy tắc Toàn vẹn & Ràng buộc Dữ liệu Bắt buộc (Mandatory Data Integrity Rules)
- **7.1. Mọi thao tác món đều bắt buộc phải có hóa đơn đang mở hợp lệ:**
  - Mọi lệnh thêm món, đổi số lượng hoặc sửa đơn giá trong `chi_tiet_mon` tại **tất cả các lớp dữ liệu** (`LocalSqliteService`, `PosLanRpcDispatcher`, `SanRepository`, `SanApiClient`, `PosLanOfflineCache`) bắt buộc phải kiểm tra đồng thời:
    1. `danh_sach_san.tinh_trang = 'DANG_THUE'`
    2. `danh_sach_san.id_hdon_hien_tai > 0` (và khớp với `idHdon` gửi lên nếu có)
    3. `hoa_don.tinh_trang = 'DANG_PHUC_VU'`
  - Nếu vi phạm bất kỳ điều kiện nào: bắt buộc **từ chối và ném lỗi/thông báo rõ ràng**, tuyệt đối không âm thầm bỏ qua và không ghi bản ghi mồ côi vào `chi_tiet_mon`.
- **7.2. Cấm tự mở đơn ngầm và cấm tự bịa khóa ngoại hóa đơn:**
  - **Cấm** tự động gọi `moSan` / `moSanSync` bên trong luồng gọi món (`themMon`, `capNhatChiTietMon`, `PosLanRpcDispatcher`, `SanRepository`).
  - **Cấm** gán tạm `id_hdon = id_ban`, `id_hdon = timestamp` hay tự chuyển `tinh_trang = 'DANG_THUE'` trong bộ nhớ đệm offline (`PosLanOfflineCache.recalcAndSave`) khi thêm/cập nhật món.
- **7.3. Đồng bộ UX khóa trạng thái với ràng buộc dữ liệu:**
  - Khi đơn/bàn chưa mở (`!isTableOpened`), mọi dòng/thẻ món và nút `Chọn` / `+` trên UI phải thể hiện trạng thái khóa mờ (icon khóa `Lock`, không hiệu ứng hover/ripple giả), nhưng vẫn bắt sự kiện chạm để **bật hộp thoại cảnh báo modal** rõ ràng trên mọi màn hình (kể cả khi mở trong `Dialog` trên desktop/mobile).
