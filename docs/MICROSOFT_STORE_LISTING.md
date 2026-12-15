# HỒ SƠ KHAI BÁO MICROSOFT STORE (PARTNER CENTER STORE LISTING)
**Ứng dụng:** `KitPOS - Quản Lý Quán, Sân & Shop POS`  
**Nhà phát triển (Publisher):** `KitSoft`  
**Định dạng gói Windows:** Win32 `.msi` (`./gradlew :composeApp:packageMsi`) hoặc `.msix` (`x64`)  

> Tài liệu này được biên soạn theo **đúng giới hạn ký tự, giới hạn tổng số từ khóa (≤ 21 từ) và quy tắc kiểm duyệt Win32 của Microsoft Partner Center**. Bạn chỉ cần sao chép từng mục tương ứng dán vào trang nộp ứng dụng.

---

## 1. THÔNG TIN GÓI CÀI ĐẶT & ĐỊNH DANH (PACKAGES & PROPERTIES)

| Trường khai báo trên Partner Center | Giá trị điền khuyến nghị | Ghi chú kỹ thuật |
| :--- | :--- | :--- |
| **App Name (Reserve Name - Tiếng Việt)** | `KitPOS - Quản Lý Quán, Sân & Shop POS` | Phương án dự phòng nếu trùng: `KitPOS Quản Lý Bán Hàng Cafe Sân Shop` |
| **App Name (Reserve Name - Quốc tế)** | `KitPOS - Cafe, Court & Retail POS` | Khai báo thêm ngôn ngữ `English (United States)` nếu phát hành toàn cầu |
| **Package Type** | `MSI` (Win32 Desktop App) | Tạo từ lệnh `.\gradlew.bat :composeApp:packageMsi` (`composeApp/build/compose/binaries/main/msi/`) |
| **Architecture** | `x64` | Windows 10 version 1809 (Build 17763) trở lên / Windows 11 |
| **Installer Parameters (Silent Switches)** | `/qn /norestart` | Bắt buộc với gói Win32 MSI để Microsoft Store cài tự động không bật hộp thoại |
| **Requires Administrator Elevation?** | `No` *(Per-user install)* | Trong `build.gradle.kts` đang cấu hình `perUserInstall = true` |
| **Category (Danh mục chính)** | `Business` *(Doanh nghiệp)* | — |
| **Subcategory (Danh mục phụ)** | `Inventory & POS` *(Kho hàng & Điểm bán hàng)* | Nếu tài khoản vùng chưa mở mục phụ này, chọn `Accounting & Finance` |
| **Pricing (Giá bán)** | `Free` *(Miễn phí tải về)* | Tích chọn *"This product has in-app purchases"* nếu có nâng cấp gói Pro trong ứng dụng |
| **Privacy Policy URL** | `https://<ten-mien-cua-ban>/privacy/` | Trỏ trực tiếp tới trang `docs/privacy/index.html` đính kèm trong dự án |
| **Website / Support URL** | `https://<ten-mien-cua-ban>/` | Email hỗ trợ: `support@kitsoft.vn` *(cập nhật theo email thật của bạn)* |

---

## 2. KHAI BÁO XẾP HẠNG ĐỘ TUỔI (AGE RATINGS — BẢNG HỎI IARC)

Khi trả lời bảng câu hỏi **IARC** trên Partner Center:
- **Loại ứng dụng:** `Utility / Productivity / Business Software` (Phần mềm tiện ích kinh doanh)
- **Tất cả câu hỏi về Bạo lực, Tình dục, Cờ bạc, Ngôn từ kích động, Chất kích thích:** Chọn **`No` (Không)**
- **Does the app allow users to interact or exchange content online with other users?** ➔ Chọn **`No`** *(Ứng dụng chỉ đồng bộ dữ liệu bán hàng nội bộ trong mạng LAN của cửa hàng, không có mạng xã hội mở)*
- **Does the app share the user's current physical location with other users?** ➔ Chọn **`No`**
- **Does the app allow purchases of digital/subscription goods?** ➔ Chọn **`Yes`** nếu giữ màn hình nâng cấp bản quyền Pro, **`No`** nếu phát hành miễn phí hoàn toàn.
- **Kết quả xếp hạng đạt được:** **`IARC 3+` / `ESRB Everyone` / `PEGI 3`** (Phù hợp mọi lứa tuổi, duyệt nhanh nhất).

---

## 3. STORE LISTING — TIẾNG VIỆT (`Vietnamese - vi-VN`)

### 3.1. Product Name & Short Title
- **Product Name:** `KitPOS - Quản Lý Quán, Sân & Shop POS`
- **Short Title (≤ 50 ký tự):** `KitPOS Bán Hàng` *(15 ký tự)*
- **Voice Title:** `KitPOS Quản Lý Bán Hàng`

### 3.2. Short Description (Giới hạn nghiêm ngặt ≤ 270 ký tự)
> *(Độ dài bản dưới đây: **236 ký tự** — an toàn 100%)*

```text
Phần mềm quản lý bán hàng POS Offline đa năng cho Quán Cà phê, Quán ăn, Sân thể thao (Cầu lông, Bida, Pickleball) và Shop bán lẻ. Hỗ trợ 3 chế độ từ tối giản đến chuyên nghiệp, kết nối điện thoại gọi món qua Wi-Fi nội bộ, in bill & VietQR.
```

### 3.3. Full Description (Giới hạn ≤ 10.000 ký tự)
```text
KitPOS là phần mềm quản lý bán hàng và vận hành cửa hàng (POS) hiện đại, hoạt động mượt mà 100% Offline bằng cơ sở dữ liệu SQLite nội bộ ngay trên máy tính Windows — không lo gián đoạn bán hàng khi mất mạng Internet, không phụ thuộc máy chủ đám mây.

Phần mềm được thiết kế linh hoạt cho 3 mô hình kinh doanh phổ biến nhất hiện nay:
• Quán Cà phê, Trà sữa, Quán ăn, Nhà hàng: Quản lý sơ đồ bàn theo tầng/khu vực, đơn mang về, gọi món nhanh, định lượng nguyên vật liệu pha chế và tách dòng khuyến mãi thông minh.
• Sân thể thao (Cầu lông, Pickleball, Tennis), Bida, Karaoke, Phòng game: Tự động đếm phút và tính tiền giờ chính xác kết hợp gọi thêm nước uống, phụ kiện, dịch vụ trên cùng một hóa đơn.
• Shop & Cửa hàng tạp hóa, bán lẻ: Bán hàng nhanh bằng mã vạch, quản lý Xuất - Nhập - Tồn trực tiếp, theo dõi Lô & Hạn sử dụng (FEFO), công nợ Nhà cung cấp và tra cứu Bảo hành theo hóa đơn.

ĐIỂM NỔI BẬT CỦA KITPOS:

1. Ba Chế độ Vận hành linh hoạt theo quy mô cửa hàng
• Chế độ Chỉ bán hàng: Tối giản tối đa — lên đơn, chốt tính tiền và thu tiền ngay, không cần thiết lập kho phức tạp.
• Chế độ Đơn giản: Có sơ đồ bàn/sân và đếm tồn kho 1-1 cơ bản, vẫn cho phép bán linh hoạt khi chưa kịp nhập kho.
• Chế độ Chuyên nghiệp: Đầy đủ Tạm thu/Đặt cọc, trừ kho định lượng, chặn bán khi hết hàng, quản lý lô hạn dùng, bảo hành và bàn giao ca thu ngân.

2. Kết nối Điện thoại Nhân viên qua Wi-Fi Nội bộ (Máy quầy LAN)
• Biến máy tính thu ngân Windows thành Máy chủ nội bộ chỉ với 1 cú nhấp chuột.
• Nhân viên dùng điện thoại quét mã QR để mở bàn, gọi món tại chỗ và đồng bộ tức thời về máy quầy dưới 50ms mà không tốn phí thuê server hàng tháng.
• Tự động lưu tạm đơn gọi món trên điện thoại khi Wi-Fi chập chờn và đồng bộ lại ngay khi có sóng.

3. Quản lý Tồn kho, Chi phí & Báo cáo Lợi nhuận Ròng minh bạch
• Ghi nhận các khoản chi phí phát sinh và định kỳ (thuê mặt bằng, điện nước, mua vật tư theo ngày/tháng/nhiều tháng) với khả năng tự động phân bổ theo ngày.
• Báo cáo trực quan Doanh thu thuần, Tiền mặt vs Chuyển khoản VietQR, Giá vốn hàng bán (COGS), Lợi nhuận ròng và Thống kê hủy món theo từng nhân viên giúp chống thất thoát hiệu quả.

4. Cá nhân hóa Giao diện cao & An toàn Dữ liệu tuyệt đối
• Tùy chỉnh ẩn/hiện và tự đặt nhãn tên gọi cho từng mục menu bên trái theo thói quen của chủ quán.
• Hỗ trợ 5 bảng màu giao diện, Chế độ nền tối (Dark Mode) dịu mắt và phóng to cỡ chữ cho màn hình cảm ứng quầy POS.
• Hỗ trợ in phiếu tạm tính & hóa đơn máy in nhiệt 58mm, sao lưu dữ liệu ra tệp tin máy tính và chuyển dữ liệu sang máy tính mới dễ dàng qua mạng LAN.
```

### 3.4. Product Features (Tối đa 20 dòng, mỗi dòng ≤ 200 ký tự)
```text
Hoạt động 100% Offline trên SQLite cục bộ nhanh và ổn định, không gián đoạn khi đứt cáp hay mất Internet.
Hỗ trợ 3 mô hình trong 1: Quán Cafe/Nhà hàng, Sân thể thao/Bida tính tiền giờ tự động và Shop bán lẻ.
Chuyển đổi tức thì giữa 3 chế độ vận hành: Chỉ bán hàng tối giản, Đơn giản và Chuyên nghiệp.
Tích hợp Máy chủ LAN nội bộ: điện thoại nhân viên quét mã QR gọi món cùng Wi-Fi, đồng bộ tức thời.
Hỗ trợ thanh toán Tiền mặt, Chuyển khoản mã VietQR tự động, Tạm thu đặt cọc và in hóa đơn nhiệt 58mm.
Quản lý Tồn kho thông minh: trừ nguyên liệu theo định lượng công thức hoặc trừ tồn 1-1 kèm Lô & Hạn dùng.
Quản lý Chương trình Khuyến mãi linh hoạt theo từng món, khung ngày, thứ trong tuần và giới hạn số lượt.
Ghi chép sổ Chi phí phát sinh & định kỳ, tự động chia theo ngày để tính Báo cáo Lợi nhuận ròng chính xác.
Phân quyền nhân viên chi tiết 11 quyền hạn, theo dõi sổ thu từng nhân viên, bàn giao ca và nhật ký hủy món.
Tùy biến ẩn/hiện menu bên trái, tự đặt tên nhãn menu, chế độ Dark Mode và điều chỉnh cỡ chữ quầy POS.
```

### 3.5. Search Terms / Keywords (Tối đa 7 cụm từ, mỗi cụm ≤ 40 ký tự, TỔNG SỐ TỪ ĐƠN ≤ 21 TỪ)
> ⚠️ **Lưu ý cực kỳ quan trọng của Partner Center:** Tổng tất cả các từ đơn cộng lại của cả 7 ô không được vượt quá **21 từ** (nếu vượt Partner Center sẽ báo lỗi đỏ). Bộ 7 từ khóa dưới đây gồm đúng **18 từ đơn** — đạt chuẩn 100%:

1. `phan mem ban hang` *(4 từ)*
2. `quan ly quan cafe` *(4 từ)*
3. `pos tinh tien` *(3 từ)*
4. `quan ly san bida` *(4 từ)*
5. `ton kho` *(2 từ)*
6. `kitpos` *(1 từ)*

*(Tổng cộng: 4 + 4 + 3 + 4 + 2 + 1 = **18 từ đơn** ≤ 21 từ — hợp lệ tuyệt đối!)*

### 3.6. What's New in This Version (Release Notes `v1.0.0`)
```text
Phiên bản 1.0.0 chính thức:
• Giao diện Material Design sắc nét, hỗ trợ 5 chủ đề màu sắc và chế độ nền tối (Dark Mode).
• Hỗ trợ trọn bộ 3 mô hình (Quán Cafe/Ăn uống, Sân thể thao/Bida tính giờ, Shop bán lẻ) và 3 chế độ vận hành.
• Bổ sung phân hệ Chi phí tối giản và tùy chọn Ẩn/Hiện, đặt tên nhãn tùy ý cho thanh Menu bên trái trong Cài đặt.
• Tích hợp Máy chủ LAN nội bộ kết nối điện thoại qua mã QR và công cụ sao lưu, chuyển máy tính nhanh chóng.
```

---

## 4. STORE LISTING — TIẾNG ANH (`English - en-US` — TÙY CHỌN MỞ RỘNG QUỐC TẾ)

- **Product Name:** `KitPOS - Cafe, Court & Retail POS`
- **Short Title (≤ 50 chars):** `KitPOS Offline POS`
- **Short Description (219 / 270 chars):**
  ```text
  All-in-one offline POS software for Cafes, Restaurants, Hourly Sports Courts (Badminton, Billiards, Pickleball), and Retail Shops. Features local Wi-Fi staff mobile ordering, inventory, expense tracking & thermal print.
  ```
- **Search Terms (15 words total ≤ 21 words limit):**
  1. `offline pos software` *(3)*
  2. `cafe restaurant pos` *(3)*
  3. `billiards court billing` *(3)*
  4. `retail inventory management` *(3)*
  5. `point of sale` *(3)*

---

## 5. DANH MỤC ẢNH CHỤP MÀN HÌNH & LOGO CẦN CHUẨN BỊ (GRAPHIC ASSETS)

| Loại hình ảnh trên Partner Center | Kích thước chuẩn (px) | Số lượng | Gợi ý nội dung chụp màn hình thuyết phục người dùng & kiểm duyệt viên |
| :--- | :---: | :---: | :--- |
| **Desktop Screenshots** *(Bắt buộc)* | **`1920 × 1080`** (PNG, 16:9) | 4 – 6 ảnh | **Ảnh 1:** Sơ đồ bàn/sân trực quan đang mở đơn & đếm giờ thực tế.<br>**Ảnh 2:** Giao diện Gọi món nhanh & Thanh toán mã QR / Tạm tính.<br>**Ảnh 3:** Màn hình Thực đơn & Chương trình Khuyến mãi theo món.<br>**Ảnh 4:** Màn hình Tồn kho & Định lượng nguyên vật liệu.<br>**Ảnh 5:** Màn hình Báo cáo Doanh thu & Bảng tính Lợi nhuận ròng.<br>**Ảnh 6:** Màn hình Cài đặt (Máy chủ LAN QR Code & Tùy biến Menu). |
| **Store Logo (1:1)** *(Khuyến nghị)* | **`300 × 300`** (PNG) | 1 ảnh | Biểu tượng logo ứng dụng nền đặc (không viền trong suốt quá mảnh). |
| **Poster Art (2:3)** *(Khuyến nghị)* | **`720 × 1080`** (PNG) | 1 ảnh | Ảnh bìa dọc hiển thị trên thẻ tìm kiếm Microsoft Store Windows 11. |
| **Box Art (1:1)** *(Tùy chọn)* | **`1080 × 1080`** (PNG) | 1 ảnh | Ảnh vuông độ phân giải cao. |

---

## 6. GHI CHÚ CHO KIỂM DUYỆT VIÊN MICROSOFT (NOTES FOR CERTIFICATION)

> 💡 **Mẹo đậu duyệt ngay lần đầu (Pass First Try):** Vì phần mềm có màn hình Đăng nhập khi mở lần đầu, **BẮT BUỘC** phải cung cấp tài khoản mặc định dưới đây vào ô **`Notes for certification`** trên Partner Center để nhân viên kiểm duyệt của Microsoft đăng nhập kiểm tra tính năng (tránh bị từ chối vì lỗi *"Unable to test behind login wall"*):

```text
TESTING INSTRUCTIONS FOR MICROSOFT CERTIFICATION REVIEWER:

1. Offline Operation:
   KitPOS is a self-contained offline desktop Point-of-Sale (POS) application using a local SQLite database stored in the user's profile folder (~/.quanlysan_pos). No external server or internet account registration is required to test or use the app.

2. Default Local Demo Credentials (pre-seeded automatically on first launch):
   - Store Code (Mã quán): QUAN01
   - Username (Tài khoản): admin
   - Password (Mật khẩu): 123456

3. Local LAN Sync Feature:
   The optional "LAN Host Server" feature allows companion devices on the same local Wi-Fi network to connect via a local IP and PIN. It only binds locally when enabled by the merchant and does not transmit user data to external third-party servers.
```
