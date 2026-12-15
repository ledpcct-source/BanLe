# Quy Tắc Thiết Kế Giao Diện — KitSoft POS Multiplatform

Tài liệu quy chuẩn UI/UX áp dụng thống nhất cho cả **Desktop**, **Điện thoại** và **Điện thoại gập** (được đồng bộ với rule gốc [AGENTS.md](../AGENTS.md)).

## 1. Quy tắc Không Lặp Thông Tin (Single Display per Screen)
- Trong cùng một khung hình đang hiển thị, **mỗi thông tin chỉ xuất hiện 1 lần** tại vị trí chính.
- **Ví dụ thực tế:**
  - Màn hình *Chỉ bán hàng*: Thanh trên bên trái đã hiển thị tên bàn/khách (**Khách vãng lai**) -> Cột phải chỉ hiển thị tiêu đề **"🛒 Món đã chọn"** (hoặc **"🧾 Hóa đơn đã Tính tiền"**), **không lặp lại** `• Khách vãng lai`.
  - Màn hình *Chọn món nhanh* (2 cột): `AppHeader` đã hiển thị tên bàn và tên khách -> Cột giỏ hàng bên phải không lặp lại `EntityNameBanner` tên bàn/khách nữa.
  - Màn hình *Thanh toán*: `EntityNameBanner` đã làm nổi bật tên bàn/sân + khách -> `AppHeader` chỉ cần tiêu đề **"Thanh toán"**.

## 2. Quy tắc Phân Tách Thông Tin Chọn Món & Quản Lý
- **Giao diện Chọn món / Bán hàng** (`MenuQuickOrderScreen`, danh sách chọn món trong `ChiBanHangScreen`):
  - Chỉ hiển thị thông tin phục vụ tốc độ chọn món: **Ảnh/Icon, Tên món, Đơn giá, ĐVT, Nhóm/Tồn (nếu cần), Nút cộng/trừ**.
  - **Không hiển thị** nhãn quản trị như `🏷️ Giá động` trên thẻ/hàng chọn món.
  - Chỉ hiển thị nút tương tác `Đổi giá / Nhập giá` **sau khi món giá động đã được chọn vào giỏ đơn**.
- **Giao diện Quản lý món / Hàng hóa** (`MenuScreen`, `ShopKhoComponents`, `DialogThemMonDichVu`):
  - Hiển thị đầy đủ các thuộc tính cấu hình như **`🏷️ Giá động`**, giá vốn, định lượng, quản lý tồn, mã vạch... để chủ quán dễ kiểm soát danh mục.

## 3. Quy tắc Bố Cục Material Design & Thiết Bị Di Động
- Dùng Card Material Design có `elevation` rõ ràng, không lẹm màu.
- Hạn chế tối đa subtitle giải thích dài dòng; tiêu đề in đậm header rút gọn tối đa **5 từ** (`...`).
- Nút bấm, badge, chip cố định **1 dòng** (`maxLines = 1, softWrap = false`), không để gãy dòng xấu trên điện thoại.
- Hộp thoại (`Dialog`) trên di động luôn giới hạn tối đa **95% chiều cao màn hình** và có vùng cuộn.
- Tắt hoàn toàn các giao diện xem log ở chế độ Production.
