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
