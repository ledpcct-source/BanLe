---
description: Quy tắc thiết kế giao diện (UI/UX) bắt buộc cho dự án BanLe (Compose Multiplatform POS).
---

# Quy Tắc Thiết Kế Giao Diện (UI/UX Rules)

Mọi màn hình, hộp thoại và thành phần giao diện trong `BanLe` phải tuân thủ nghiêm ngặt các quy tắc sau:

## 1. Không lặp lại cùng một thông tin trên cùng một giao diện (No Duplicate Info per Screen)
- Mỗi mẩu thông tin (ví dụ: tên bàn/sân, tên khách như *"Khách vãng lai"*, trạng thái đơn, tổng số món, tên chương trình khuyến mãi) chỉ hiển thị **một lần duy nhất** tại vị trí chính trên cùng một màn hình đang nhìn thấy.
- **Cấm** hiển thị cùng một thông tin ở cả cột trái và cột phải (ví dụ: cột trái/thanh trên đã có *"Khách vãng lai"* thì cột phải *"Món đã chọn"* không lặp lại *"• Khách vãng lai"* nữa), hoặc lặp lại giữa `AppHeader` và banner ngay bên dưới.

## 2. Phân tách thông tin Quản trị và thông tin Bán hàng / Chọn món (Context-Appropriate Metadata)
- Các nhãn/thuộc tính cấu hình quản trị như **`Giá động`** (*`🏷️ Giá động`*), thông số định lượng, ghi chú cấu hình kho... **CHỈ hiển thị tại giao diện Quản lý** (VD: `MenuScreen`, `ShopKhoComponents`, hộp thoại Thêm/Sửa món).
- **KHÔNG hiển thị** các nhãn cấu hình này trên **giao diện Chọn món / Bán hàng** (`MenuQuickOrderScreen`, bảng chọn món của `ChiBanHangScreen`) để giao diện chọn món sạch, thoáng và dễ quét mắt.
- Với món có `isGiaDong = true` ở màn hình bán hàng: **chỉ hiển thị nút tương tác nhập/đổi giá sau khi món đã được chọn vào đơn**, không gắn nhãn *"Giá động"* lên thẻ chọn món chưa chọn.

## 3. Gọn gàng, chuẩn Material Design & Di động / Điện thoại gập
- Ưu tiên Card chuẩn Material Design có bóng đổ nhẹ (`elevation`), tránh lẹm màu và tránh nhiều câu subtitle giải thích rườm rà.
- Tiêu đề nhãn in đậm ở `AppHeader` giữ ngắn gọn (tối đa 5 từ, dài hơn tự rút gọn `...`).
- Mọi nút bấm, chip và badge dùng `maxLines = 1, softWrap = false` (hoặc `overflow = TextOverflow.Ellipsis`), không để chữ nhảy xuống nhiều dòng trên điện thoại / điện thoại gập.
- Mọi hộp thoại (`Dialog`) trên di động giới hạn chiều cao tối đa **95% màn hình** (`windowInfo.heightDp * 0.95f`) và cuộn được, ưu tiên xếp dọc khi màn hình hẹp.
- Ở chế độ Production (`AppConfig.IS_PRODUCTION_MODE = true`), ẩn toàn bộ giao diện xem log / debug.

## 4. Quy chuẩn Bảng quản lý, Thanh tìm kiếm & Thẻ tổng quan cho "Bán Lẹ" (Compact Table, Unified Toolbar & Slim KPI)
- **Hiển thị dạng Bảng dữ liệu (`PosDataTableCard`)**: Các phân hệ quản lý danh sách và số liệu (như *Tồn kho*, *Phiếu xuất/nhập*, *Báo cáo*, *Theo dõi in*...) bắt buộc hiển thị theo **dạng bảng (Data Table)** có thanh tiêu đề cột cố định, đường kẻ phân dòng mảnh và nền dòng xen kẽ nhẹ để hiển thị được nhiều dòng trên một khung nhìn, thay vì dùng các Card to nhiều tầng tốn diện tích.
- **Ô tìm kiếm nằm cùng hàng với các nút chức năng chính**: Thanh tìm kiếm (`PosSearchField` gọn `38.dp`) phải đặt **cùng một hàng ngang** với các nút thao tác chính (như `+ Thêm`, `Nhập`, `Xuất`), không tách ô tìm kiếm chiếm riêng một dòng độc lập bên dưới thanh công cụ.
- **Card tổng quan (KPI) nhỏ gọn, vừa tầm nhìn**: Thẻ thống kê tổng quan (`KpiMetricCard`) thiết kế mỏng gọn (padding `7–10.dp`, icon nhỏ `20–22.dp`, giá trị chính `14–16.sp` trên 1 dòng), bỏ các câu subtitle giải thích dài dòng để nhường tối đa không gian hiển thị cho bảng dữ liệu bên dưới.
