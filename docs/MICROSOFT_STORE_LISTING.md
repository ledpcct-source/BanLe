# HỒ SƠ KHAI BÁO MICROSOFT STORE SONG NGỮ (VIETNAMESE & ENGLISH)
## MICROSOFT PARTNER CENTER BILINGUAL STORE LISTING (`vi-VN` & `en-US`)

**Ứng dụng (Reserved App Name):** `Bán Lẹ`  
**Nhà phát hành (PublisherDisplayName):** `PIC2AI`  
**Microsoft Store ID:** `9NTTD59NL4S6` (`https://apps.microsoft.com/detail/9NTTD59NL4S6`)  
**Package/Identity/Name:** `PIC2AI.BnL` *(Viết liền không có khoảng trắng sau dấu chấm)*  
**Package/Identity/Publisher:** `CN=88CB712E-0F7D-48C1-B3C5-070C3CF2D183`  
**Package Family Name (PFN):** `PIC2AI.BnL_a3xqbgmemtykt`  
**Package SID:** `S-1-15-2-813585468-2724686424-2226965887-1919952457-2664328693-3816410482-650598549`  
**Định dạng gói nộp Store (Package Format):** **`.msix` (`x64`)** tạo tự động bằng `.\build_msix.bat`

> Hồ sơ này bao gồm đầy đủ hai ngôn ngữ **Tiếng Việt (`Vietnamese - vi-VN`)** và **Tiếng Anh (`English - en-US`)**, tuân thủ nghiêm ngặt giới hạn ký tự (`Short Description ≤ 270`, `Feature ≤ 200`, `Caption ≤ 200`), giới hạn **tổng số từ đơn Search Terms ≤ 21 từ** và quy chuẩn kiểm duyệt MSIX Desktop Bridge (Policy 10.1 – 10.8) của Microsoft Partner Center.

---

## 1. THÔNG TIN KỸ THUẬT GÓI & THUỘC TÍNH CHUNG (PACKAGES & PROPERTIES)

| Trường trên Partner Center (Field) | Giá trị khai báo (Recommended Value) | Ghi chú kỹ thuật (Technical Notes) |
| :--- | :--- | :--- |
| **App Name (Reserved Name)** | `Bán Lẹ` | Khớp 100% với `<Properties><DisplayName>Bán Lẹ</DisplayName></Properties>` trong `AppxManifest.xml` |
| **Package/Identity/Name** | `PIC2AI.BnL` | Viết liền không dấu cách (lưu ý trình duyệt dịch tự động hay chèn nhầm dấu cách thành `PIC2AI. BnL`) |
| **Package/Identity/Publisher** | `CN=88CB712E-0F7D-48C1-B3C5-070C3CF2D183` | Đã cấu hình sẵn trong `build_msix.bat` |
| **PublisherDisplayName** | `PIC2AI` | Đã cấu hình sẵn trong `build_msix.bat` & `composeApp/build.gradle.kts` |
| **Store ID & Direct Store URL** | `9NTTD59NL4S6` | `https://apps.microsoft.com/detail/9NTTD59NL4S6` *(đã tích hợp sẵn vào `AppUpdateService.kt`)* |
| **Package Type & Architecture** | **`MSIX` (`x64`)** | Xuất ra tại `dist\msix\BanLe-v1.0.x.0.msix` (hỗ trợ Windows 10 Build 17763+ & Windows 11) |
| **Category / Subcategory** | `Business` ➔ `Inventory & POS` | Nếu tài khoản vùng chưa mở mục phụ `Inventory & POS`, chọn `Accounting & Finance` |
| **Base Price (Pricing)** | `Free` *(Miễn phí tải bộ cài)* | Mô hình phần mềm B2B đăng nhập bằng tài khoản cửa hàng đã cấp phát |
| **Does this product contain ads?** | `No` *(Không chứa quảng cáo)* | Ứng dụng và Trợ lý AI cam kết 100% không chứa quảng cáo |
| **In-app purchases?** | `No` | Không bán gói số hay gắn cổng thanh toán bên trong giao diện Windows App |
| **Privacy Policy URL (VI)** | `https://ledpcct-source.github.io/BanLe/privacy/?lang=vi` | Trỏ tới tệp `docs/privacy/index.html` (hoặc tên miền riêng của bạn) |
| **Privacy Policy URL (EN)** | `https://ledpcct-source.github.io/BanLe/privacy/?lang=en` | Tự động mở giao diện Tiếng Anh cho người dùng & kiểm duyệt viên quốc tế |
| **Copyright and trademark info** | `© 2026 PIC2AI. All rights reserved.` | Điền giống nhau cho cả bản `vi-VN` và `en-US` |
| **Support Contact Info** | `support@kitsoft.vn` *(hoặc email hỗ trợ PIC2AI)* | Bắt buộc là email đang hoạt động thực tế |

---

## 2. BẢNG HỎI XẾP HẠNG ĐỘ TUỔI (AGE RATINGS — IARC QUESTIONNAIRE)

- **App Category / Type:** `Utility / Productivity / Business Software` *(Phần mềm tiện ích quản lý kinh doanh)*.
- **Violence, Fear, Sexuality, Gambling, Horrific Content, Profanity, Controlled Substances (Alcohol / Tobacco / Drugs):** Chọn **`No`** cho tất cả các câu.
- **Does the app allow users to interact or exchange content online with other users?** ➔ **`No`** *(Chỉ đồng bộ hóa đơn nội bộ giữa các thiết bị trong cùng cửa hàng, không có mạng xã hội mở)*.
- **Does the app share the user's current physical location with other users?** ➔ **`No`**.
- **Does the app allow purchases of digital goods?** ➔ **`No`**.
- **Kết quả xếp hạng (Expected Rating):** **`IARC 3+` / `ESRB Everyone` / `PEGI 3`**.

---

## 3. CHỌN ĐÚNG BẢN MÔ TẢ THEO CHẾ ĐỘ ĐÓNG GÓI (`--test` vs `--prod`)

- **Phương án A — Bản POS Đầy đủ đa năng (4 chế độ vận hành + 6 mô hình kinh doanh + LAN Server):** Dùng **Mục 4A (Tiếng Việt)** và **Mục 5A (Tiếng Anh)**.
- **Phương án B — Bản khóa cứng Chế độ "Bán hàng đơn" (`.\build_msix.bat --prod` / `-PproductionBuild=true`):** Dùng **Mục 4B (Tiếng Việt)** và **Mục 5B (Tiếng Anh)** để mô tả khớp 100% với giao diện đơn giản mà kiểm duyệt viên nhìn thấy (*Microsoft Policy 10.1*).

---

## 4A. STORE LISTING — TIẾNG VIỆT (`Vietnamese - vi-VN`) [BẢN POS ĐẦY ĐỦ]

### 4A.1. Product Name & Titles
- **Product Name:** `Bán Lẹ`
- **Short Title (≤ 50 ký tự):** `Bán Lẹ` *(6 ký tự)*
- **Voice Title:** `Bán Lẹ`
- **Copyright and trademark info:** `© 2026 PIC2AI. Bảo lưu mọi quyền.`

### 4A.2. Short Description (Giới hạn ≤ 270 ký tự — Độ dài thực tế: **242 ký tự**)
```text
Phần mềm quản lý bán hàng POS Offline-First nhanh gọn cho Quán Cà phê, Quán ăn, Sân thể thao (Pickleball, Cầu lông, Bida) và Shop bán lẻ. Hỗ trợ gọi món giọng nói Tiếng Việt, kết nối điện thoại qua Wi-Fi nội bộ, in hóa đơn nhiệt Bluetooth & QR.
```

### 4A.3. Full Description (Giới hạn ≤ 10.000 ký tự)
```text
Bán Lẹ là phần mềm quản lý bán hàng, tính tiền và vận hành cửa hàng (POS) hiện đại trên máy tính Windows, hoạt động mượt mà theo kiến trúc Offline-First với cơ sở dữ liệu SQLite cục bộ — bán hàng và in hóa đơn ổn định ngay cả khi mất kết nối Internet.

Phần mềm tích hợp sẵn dữ liệu mẫu trung lập và quy trình chuyên biệt cho 6 mô hình kinh doanh phổ biến:
• Quán Cà phê, Trà sữa, Quán ăn: Quản lý sơ đồ bàn trực quan (dạng lưới & sơ đồ 2D tự do), đơn mang về, định lượng nguyên liệu pha chế và tách dòng khuyến mãi tự động.
• Sân thể thao (Pickleball, Cầu lông, Tennis), Bida: Tự động tính tiền giờ theo khung ca ngày/tối kết hợp gọi thêm nước uống, thuê vợt, phụ kiện trên cùng một hóa đơn.
• Shop Thời trang & Quần áo: Quản lý bán lẻ tại quầy, phòng thử đồ, đơn giữ hàng và đơn giao Ship COD.
• Vựa Trái cây & Nông sản: Hỗ trợ cân ký số lẻ linh hoạt, đóng giỏ quà theo giá động và kiểm soát hạn sử dụng.
• Cửa hàng Máy tính & Linh kiện: Quản lý đơn lắp ráp PC, phiếu dịch vụ kỹ thuật và tra cứu thời hạn bảo hành theo hóa đơn.
• Cửa hàng Tạp hóa & Bán lẻ tổng hợp: Quét mã vạch bán hàng nhanh, quản lý Xuất - Nhập - Tồn và công nợ nhà cung cấp.

TÍNH NĂNG NỔI BẬT:

1. Bốn Chế độ Vận hành linh hoạt từ Tối giản đến Chuyên sâu
• Bán hàng đơn (Phiếu Hóa Đơn): Bảng nhập hóa đơn nhiều dòng tốc độ cao kèm Micro đọc giọng nói Tiếng Việt liên tục.
• Chỉ bán hàng: Lên đơn, báo khách kiểm đơn và thu tiền gọn nhẹ, không ràng buộc quy trình kho.
• Chế độ Đơn giản: Có sơ đồ bàn/sân và đếm tồn kho 1-1 cơ bản, vẫn cho phép bán linh hoạt khi chưa kịp nhập phiếu.
• Chế độ Chuyên nghiệp: Đầy đủ tạm thu/đặt cọc, trừ kho định lượng, lô & hạn dùng (FEFO), nhà cung cấp, bảo hành và bàn giao ca.

2. Gọi món Giọng nói Tiếng Việt & Trợ lý AI Nội bộ thông minh
• Đọc trực tiếp tên món và số lượng bằng tiếng Việt để tự động tách dòng vào hóa đơn, tiết kiệm tối đa thời gian gõ phím lúc đông khách.
• Trợ lý AI chạy 100% cục bộ trên máy giúp tự động tổng hợp Phiếu đi chợ/nhập hàng theo mức tiêu hao 14 ngày, cảnh báo biến động giá nhập, âm tồn kho, bàn mở quên đóng hoặc nhân viên hủy món bất thường.

3. Kết nối Điện thoại Nhân viên qua Wi-Fi Nội bộ & In Hóa đơn Nhiệt Trực Tiếp
• Biến máy tính Windows tại quầy thành Máy chủ LAN nội bộ: điện thoại nhân viên chỉ cần quét mã QR cùng Wi-Fi để mở bàn, gọi món và đồng bộ tức thời dưới 50ms.
• Kết nối trực tiếp máy in hóa đơn nhiệt POS 58mm/80mm qua Bluetooth trên Windows, cổng USB, mạng LAN hoặc in khổ A4/A5 cùng mã QR chuyển khoản tự động.

4. Báo cáo Lợi nhuận Ròng minh bạch & An toàn Dữ liệu
• Theo dõi đầy đủ Doanh thu thực thu (tách bạch Tiền mặt & Chuyển khoản), tách riêng đơn đã tính tiền chờ thu, Giá vốn hàng bán và phân bổ Chi phí định kỳ (mặt bằng, điện nước, lương) theo ngày.
• Phân quyền chi tiết cho từng nhân viên, lưu vết lịch sử in phiếu/hủy món, hỗ trợ sao lưu cục bộ và chuyển dữ liệu sang máy tính mới nhanh chóng qua mạng LAN.
```

### 4A.4. Product Features (10 dòng, mỗi dòng ≤ 200 ký tự)
```text
Lưu trữ SQLite cục bộ (Offline-First) tốc độ cao, bán hàng và in hóa đơn không gián đoạn khi mất mạng Internet.
Tối ưu sẵn 6 mô hình: Cafe/Quán ăn, Sân thể thao/Bida tính giờ theo ca, Shop Thời trang, Trái cây, Máy tính & Tạp hóa.
4 chế độ vận hành linh hoạt: Bán hàng đơn (Phiếu hóa đơn), Chỉ bán hàng, Đơn giản và Chuyên nghiệp.
Nhập món nhanh bằng giọng nói Tiếng Việt liên tục và hỗ trợ súng quét mã vạch USB tại quầy thu ngân.
Trợ lý AI nội bộ tự động gợi ý danh sách đi chợ/nhập hàng 7 ngày và rà soát cảnh báo bất thường vận hành.
Máy chủ LAN nội bộ tích hợp sẵn: điện thoại nhân viên quét mã QR gọi món cùng Wi-Fi, đồng bộ tức thời.
In hóa đơn nhiệt 58mm/80mm trực tiếp qua Bluetooth Windows, USB, LAN hoặc in phiếu khổ A4/A5 kèm mã QR thanh toán.
Quản lý Kho Xuất - Nhập - Tồn, trừ kho theo công thức định lượng, theo dõi Lô hạn dùng và tra cứu Bảo hành.
Báo cáo Doanh thu, Giá vốn, Chi phí phân bổ theo ngày, Lợi nhuận ròng, Sổ thu bàn giao ca và Nhật ký hủy món.
Giao diện chuẩn Material Design gọn gàng, không quảng cáo, hỗ trợ Dark Mode và sơ đồ bàn 2D trực quan.
```

### 4A.5. Search Terms / Keywords (`vi-VN` — 6 cụm, tổng **19 từ đơn ≤ 21 từ**)
1. `phan mem ban hang` *(4 từ)*
2. `quan ly quan cafe` *(4 từ)*
3. `pos tinh tien` *(3 từ)*
4. `quan ly san bida` *(4 từ)*
5. `in hoa don` *(3 từ)*
6. `banle` *(1 từ)*

### 4A.6. What's New in This Version (`vi-VN` — Release Notes `v1.0.28.0`)
```text
Phiên bản 1.0.28.0:
• Bổ sung chế độ Bán hàng đơn (Phiếu Hóa Đơn) tốc độ cao kèm nhập liệu giọng nói Tiếng Việt liên tục.
• Hỗ trợ in trực tiếp ra máy in nhiệt Bluetooth POS 58mm/80mm trên Windows 10/11 không cần cài đặt driver phức tạp.
• Nâng cấp Sơ đồ bàn/sân 2D trực quan, bảng quản lý dữ liệu gọn gàng và Trợ lý AI nội bộ phân tích nhập hàng & bất thường.
• Mở rộng trọn bộ 6 mô hình kinh doanh mẫu và tăng cường bảo mật đăng nhập tài khoản đa thiết bị.
```

---

## 4B. STORE LISTING — TIẾNG VIỆT (`vi-VN`) [DỰ PHÒNG CHO BẢN KHÓA "BÁN HÀNG ĐƠN" `--prod`]

- **Short Description (221 / 270 ký tự):**
  ```text
  Phần mềm lập phiếu hóa đơn bán hàng nhanh trên Windows hoạt động Offline ổn định. Hỗ trợ bảng nhập liệu nhiều dòng, đọc tên món & số lượng bằng giọng nói Tiếng Việt, in hóa đơn nhiệt Bluetooth/USB/A4 kèm QR & tổng hợp thu.
  ```
- **Full Description:**
  ```text
  Bán Lẹ là phần mềm lập phiếu hóa đơn bán hàng tốc độ cao trên máy tính Windows, thiết kế tối giản như tờ hóa đơn thực tế giúp chủ cửa hàng lên đơn, in phiếu và tổng hợp doanh thu ngay lập tức mà không cần thiết lập kho phức tạp.

  ĐIỂM NỔI BẬT:
  • Bảng nhập liệu Hóa đơn trực quan (15+ dòng trên một khung nhìn): Nhập nhanh tên hàng, số lượng, đơn giá, món giá linh hoạt và tự động tính thành tiền chính xác.
  • Nhập đơn bằng Giọng nói Tiếng Việt liên tục: Bấm biểu tượng Micro và đọc tên món kèm số lượng để phần mềm tự động điền vào dòng hóa đơn.
  • Hoạt động Offline bằng SQLite cục bộ trên máy tính: Dữ liệu lưu an toàn ngay trên thiết bị, không lo gián đoạn khi mất mạng.
  • In hóa đơn đa khổ giấy: Kết nối trực tiếp máy in nhiệt Bluetooth 58mm/80mm trên Windows, máy in USB/LAN hoặc in phiếu khổ A4/A5 kèm mã QR chuyển khoản.
  • Tổng hợp Doanh thu & Quản lý Danh mục gọn nhẹ: Thống kê nhanh số hóa đơn đã thu, tiền mặt, chuyển khoản theo ngày/tuần/tháng, giao diện sạch không quảng cáo và hỗ trợ chế độ nền tối (Dark Mode).
  ```
- **Product Features (5 dòng, mỗi dòng ≤ 200 ký tự):**
  ```text
  Bảng lập phiếu hóa đơn trực quan hiển thị trên 15 dòng mặt hàng, tính tổng tiền và chiết khấu tức thì.
  Nhập tên món, số lượng và đơn giá nhanh bằng giọng nói Tiếng Việt liên tục chỉ với một cú nhấp Micro.
  Hoạt động Offline ổn định bằng cơ sở dữ liệu SQLite cục bộ ngay trên máy tính Windows, không lo mất mạng.
  In phiếu hóa đơn trực tiếp qua máy in nhiệt Bluetooth 58mm/80mm, máy in USB/LAN hoặc khổ giấy A4/A5 kèm mã QR.
  Thống kê tổng hợp doanh thu Tiền mặt và Chuyển khoản minh bạch theo ngày, tuần, tháng, hoàn toàn không quảng cáo.
  ```

---

## 5A. STORE LISTING — TIẾNG ANH (`English - en-US`) [FULL MULTI-MODEL POS EDITION]

> 💡 **Mẹo chọn Product Name cho ngôn ngữ `English (United States)`:** Trên Partner Center, ô *Product name* là danh sách chọn từ các tên đã đặt chỗ (*Reserved names*). Bạn có thể chọn luôn **`Bán Lẹ`** (khớp ngay với `<DisplayName>Bán Lẹ</DisplayName>` trong gói `.msix` mà không cần cấu hình tài nguyên đa ngôn ngữ `resources.pri`), rồi dùng `Short Title` là `BanLe POS` để người dùng quốc tế dễ đọc.

### 5A.1. Product Name & Titles
- **Product Name:** `Bán Lẹ` *(hoặc `BanLe POS` nếu bạn đặt chỗ thêm tên phụ trong Manage app names)*
- **Short Title (≤ 50 chars):** `BanLe POS` *(9 chars)*
- **Voice Title:** `BanLe POS`
- **Copyright and trademark info:** `© 2026 PIC2AI. All rights reserved.`

### 5A.2. Short Description (Limit ≤ 270 chars — Exact length: **253 characters**)
```text
Fast offline-first Point of Sale (POS) software for Cafes, Restaurants, Hourly Sports Courts (Pickleball, Badminton, Billiards), and Retail Shops. Features voice order entry, local Wi-Fi staff phone sync, Bluetooth thermal printing & local AI insights.
```

### 5A.3. Full Description (Limit ≤ 10,000 chars)
```text
Bán Lẹ (BanLe POS) is a modern, high-speed Point of Sale (POS) and store management application for Windows desktops. Built on an Offline-First architecture powered by an embedded local SQLite database, it keeps your checkout counter, billing, and receipt printing running smoothly without interruption—even during internet outages.

Tailored out-of-the-box workflows and clean sample catalogs for 6 popular business models:
• Cafes, Tea Shops & Restaurants: Manage visual table floor plans (grid view & freeform 2D canvas), takeaway orders, recipe ingredient deduction, and automatic promotion line splitting.
• Sports Courts (Pickleball, Badminton, Tennis) & Billiards Clubs: Automated hourly and minute-by-minute court billing with day/evening shift rates, combined seamlessly with drinks, equipment rentals, and pro-shop items on a single invoice.
• Fashion & Apparel Boutiques: Streamline counter checkout, fitting-room holds, layaways, and COD delivery orders.
• Fresh Fruit & Produce Stores: Support fractional weight billing (kg/g), dynamic pricing for custom gift baskets, and batch expiration tracking.
• Computer & Electronics Shops: Handle custom PC build orders, technical repair tickets, and instant warranty period lookups by invoice or customer phone number.
• General Retail & Grocery Stores: Rapid USB barcode checkout, real-time Stock-In / Stock-Out / Inventory tracking, and supplier accounts payable ledgers.

KEY HIGHLIGHTS:

1. Four Flexible Operating Modes That Scale With Your Store
• Single-Invoice Mode (Rapid Invoice Sheet): A streamlined 15+ row spreadsheet-style invoice pad featuring continuous voice order dictation.
• Sales-Only Mode: Fast order entry, customer bill verification, and payment collection with zero inventory setup required.
• Simple Mode: Visual table/court map plus straightforward 1-to-1 item stock counting that never blocks sales during busy hours.
• Professional Mode: Full deposits/prepayments, recipe-based raw material deduction, batch & expiry tracking (FEFO), supplier debt management, warranty lookup, and cashier shift handovers.

2. Continuous Voice Order Input & 100% On-Device AI Assistant
• Dictate item names and quantities naturally to populate invoice lines hands-free during peak hours.
• Built-in Local AI Assistant runs 100% offline on your SQLite data to generate 7-day smart restocking lists based on 14-day consumption trends, flag purchase price spikes, detect negative stock, warn about long-open tables, and audit post-billing item voids.

3. Local Wi-Fi (LAN) Staff Mobile Sync & Driverless Bluetooth Thermal Printing
• Turn your Windows cashier PC into a Local LAN Host in one click: companion staff phones on the same Wi-Fi simply scan a QR code to open tables and sync orders in under 50ms with zero monthly cloud server fees.
• Print provisional checks and final payment receipts directly to paired 58mm/80mm Bluetooth POS thermal printers on Windows 10/11 without complex printer drivers, or print via USB, LAN (port 9100), and A4/A5 sheets with instant payment QR codes.

4. Transparent Net Profit Analytics & Complete Data Ownership
• Track collected revenue (clearly separated into Cash vs. Bank Transfer), keep billed-but-unpaid checks isolated from actual revenue, monitor Cost of Goods Sold (COGS), and automatically prorate recurring operating expenses (rent, utilities, salaries) by day.
• Granular role-based staff permissions, full print & item-void audit trails, zero advertisements, local file backups, and effortless PC-to-PC migration over your local LAN.
```

### 5A.4. Product Features (`en-US` — 10 bullets, each ≤ 200 chars)
```text
Offline-First local SQLite database ensures fast, uninterrupted checkout and billing even without internet access.
Pre-configured for 6 business types: Cafe/Dining, Hourly Sports Courts/Billiards, Apparel, Produce, PC & Retail Shops.
4 adaptable operating modes: Single-Invoice Sheet, Sales-Only, Simple Inventory, and full Professional POS.
Hands-free continuous voice order entry plus plug-and-play USB barcode scanner support for rapid counter checkout.
100% on-device AI Assistant generates smart 7-day restocking lists and detects operational or pricing anomalies.
Built-in Local Wi-Fi (LAN) Host lets staff smartphones scan a QR code to take tableside orders in real time.
Direct Windows Bluetooth thermal printing for 58mm/80mm POS printers alongside USB, LAN, A4/A5 & QR payment bills.
Comprehensive inventory control with recipe ingredient deduction, batch expiration (FEFO), and warranty lookup.
Clear Net Profit reports with daily prorated expenses, COGS, cashier shift handovers, and item-void audit logs.
Clean, ad-free Material Design interface featuring Dark Mode, interactive 2D floor plans, and easy LAN PC migration.
```

### 5A.5. Search Terms / Keywords (`en-US` — 7 terms, total **19 single words ≤ 21 words limit**)
1. `offline pos software` *(3 words)*
2. `cafe restaurant pos` *(3 words)*
3. `court hourly billing` *(3 words)*
4. `retail inventory pos` *(3 words)*
5. `thermal receipt printer` *(3 words)*
6. `point of sale` *(3 words)*
7. `banle` *(1 word)*

*(Word count verification: 3 + 3 + 3 + 3 + 3 + 3 + 1 = **19 single words** ≤ 21 words — 100% compliant!)*

### 5A.6. What's New in This Version (`en-US` — Release Notes `v1.0.28.0`)
```text
Version 1.0.28.0:
• Added high-speed Single-Invoice Mode (15+ row invoice pad) with continuous voice order input.
• Added direct driverless Bluetooth RFCOMM printing for 58mm and 80mm POS thermal printers on Windows 10 and Windows 11.
• Enhanced interactive 2D table/court floor plans, compact Material Design data tables, and on-device AI restocking & anomaly insights.
• Expanded neutral sample catalogs across all 6 business models and strengthened multi-device account session security.
```

---

## 5B. STORE LISTING — TIẾNG ANH (`en-US`) [BACKUP FOR SINGLE-INVOICE EDITION `--prod`]

- **Short Description (232 / 270 chars):**
  ```text
  Fast offline Windows invoice and point-of-sale billing pad. Features a clean 15+ row multi-line invoice table, continuous voice item entry, direct Bluetooth 58mm/80mm & A4 receipt printing with payment QR codes, and revenue reports.
  ```
- **Full Description:**
  ```text
  Bán Lẹ (BanLe POS) is a streamlined, high-speed invoice and counter billing application for Windows desktops. Designed around a familiar multi-row paper invoice layout, it lets merchants create bills, print receipts, and track daily revenue immediately without complex inventory setup.

  KEY FEATURES:
  • Intuitive Multi-Row Invoice Pad (15+ visible rows): Quickly enter item names, fractional or whole quantities, unit prices, and flexible custom-priced items with instant total calculation.
  • Continuous Voice Item Entry: Click the Microphone button and dictate items and quantities naturally to populate invoice rows hands-free.
  • Reliable Offline-First SQLite Storage: All invoices and product catalogs are stored safely on your local Windows PC, working seamlessly without an internet connection.
  • Versatile Receipt & Invoice Printing: Print directly to paired 58mm/80mm Bluetooth thermal printers on Windows, USB/LAN printers, or standard A4/A5 paper with automatic bank-transfer QR codes.
  • Clear Revenue Summary & Ad-Free Workspace: Track paid invoices separated by Cash and Bank Transfer across daily, weekly, and monthly views in a clean, ad-free interface with Dark Mode support.
  ```
- **Product Features (5 bullets, each ≤ 200 chars):**
  ```text
  Spreadsheet-style 15+ row invoice pad for ultra-fast counter billing, flexible pricing, and instant totals.
  Continuous hands-free voice dictation converts spoken item names and quantities directly into invoice rows.
  100% offline-capable local SQLite database keeps your store billing reliably even without internet connectivity.
  Direct Bluetooth 58mm/80mm thermal receipt printing on Windows plus USB, LAN, and A4/A5 invoice formats with QR.
  Clean, ad-free interface with Dark Mode and instant daily, weekly, and monthly Cash vs. Bank Transfer summaries.
  ```

---

## 6. QUY CHUẨN ĐỒ HỌA & CHÚ THÍCH ẢNH SONG NGỮ (GRAPHIC ASSETS & BILINGUAL CAPTIONS)

| Tài nguyên (Asset Type) | Kích thước (px) | Số lượng | Yêu cầu kỹ thuật (Partner Center Requirements) |
| :--- | :---: | :---: | :--- |
| **Desktop Screenshots** *(Bắt buộc)* | **`1920 × 1080`** (PNG, 16:9) | 4 – 6 ảnh | Không chứa tên thương hiệu thương mại bên thứ ba (toàn bộ 6 bộ dữ liệu mẫu hiện đã sạch 100%). |
| **Store Logo (1:1)** *(Khuyến nghị)* | **`300 × 300`** (PNG) | 1 ảnh | Trích xuất từ `icon_app.png` nền đặc sắc nét. |
| **Poster Art (2:3)** *(Khuyến nghị)* | **`720 × 1080`** (PNG) | 1 ảnh | Ảnh bìa dọc hiển thị trên thẻ khám phá Microsoft Store Windows 11. |
| **Box Art (1:1)** *(Tùy chọn)* | **`1080 × 1080`** (PNG) | 1 ảnh | Ảnh vuông độ phân giải cao. |

### Bộ 5 Ảnh Chụp Màn Hình Đã Chuẩn Bị Sẵn (`docs/store-screenshots/` — `1920 × 1080` PNG) & Chú Thích Song Ngữ (≤ 200 ký tự / ảnh)

> 📁 Toàn bộ 5 ảnh dưới đây đã được kết xuất trực tiếp từ giao diện Desktop ở độ phân giải chuẩn **`1920 × 1080` (16:9 PNG)** với 100% dữ liệu giả lập cô lập (không chứa IP mạng thật, không lộ tài khoản/SĐT thật, không chứa tên thương hiệu bên thứ ba):

| Thứ tự | Tệp ảnh sẵn sàng upload (`docs/store-screenshots/`) | Caption Tiếng Việt (`vi-VN`) | Caption Tiếng Anh (`en-US`) |
| :---: | :--- | :--- | :--- |
| **Ảnh 1** | `01-so-do-ban-truc-quan.png` | `Sơ đồ bàn và sân trực quan theo khu vực, tự động đếm giờ và cập nhật trạng thái đơn theo thời gian thực.` | `Interactive table and court floor plan with live status badges and automated shift-based hourly billing.` |
| **Ảnh 2** | `02-hoa-don-nhanh-giong-noi.png` | `Phiếu hóa đơn nhanh 15+ dòng trực quan như giấy in, hỗ trợ đọc tên món và số lượng bằng giọng nói liên tục.` | `Streamlined 15+ row multi-line invoice pad with continuous hands-free voice item dictation and instant totals.` |
| **Ảnh 3** | `03-thanh-toan-khuyen-mai-qr.png` | `Kiểm tra chi tiết món, tự động tách dòng chiết khấu Khuyến mãi và thanh toán nhanh Tiền mặt hoặc mã QR.` | `Review itemized checks with automatic promotional discount lines and instant Cash or QR code checkout.` |
| **Ảnh 4** | `04-quan-ly-ton-kho-xnt.png` | `Bảng quản lý Tồn kho Xuất - Nhập - Tồn gọn gàng, hỗ trợ định lượng nguyên liệu và cảnh báo mặt hàng sắp hết.` | `Compact inventory data table supporting recipe ingredient deduction and automatic low-stock alerts.` |
| **Ảnh 5** | `05-bao-cao-loi-nhuan-tro-ly-ai.png` | `Báo cáo Doanh thu thực thu, Chi phí vận hành, Lợi nhuận ròng và Trợ lý AI nội bộ gợi ý nhập hàng.` | `Transparent Net Profit analytics, operating expenses, and 100% on-device AI restocking & anomaly insights.` |

---

## 7. GIẢI TRÌNH QUYỀN HẠN CHẾ `runFullTrust` (`RESTRICTED CAPABILITY JUSTIFICATION`)

> 💡 **Vì sao Partner Center hỏi quyền `runFullTrust`?**
> Gói `.msix` của **Bán Lẹ** đóng gói ứng dụng Desktop Win32/JVM độc lập (`QuanLySanCafePOS.exe`, `EntryPoint="Windows.FullTrustApplication"`) theo chuẩn **Microsoft MSIX Desktop Bridge**. Mọi ứng dụng Desktop Bridge (Win32, Kotlin/JVM, .NET Desktop, Electron...) **bắt buộc** phải có `<rescap:Capability Name="runFullTrust" />` trong `AppxManifest.xml` thì Windows mới cho phép khởi chạy tiến trình `.exe`.
>
> ⚠️ **Lưu ý quan trọng khi điền trên Partner Center:**
> - **Bắt buộc dán bằng Tiếng Anh** (đội kiểm duyệt chứng nhận Microsoft Store toàn cầu đọc tiếng Anh).
> - Nếu ô nhập xuất hiện ngay tại mục **`Submission options` / `App declarations` (Tùy chọn gửi / Khai báo ứng dụng)** -> dán **Mẫu 7.1** (nếu ô giới hạn 500 ký tự) hoặc **Mẫu 7.2** (nếu ô cho phép 1.500–2.000+ ký tự).
> - Nếu tài khoản mới hiển thị thông báo chặn kèm đường dẫn **xin phê duyệt quyền cho tài khoản** (*Request approval / Contact support*): bấm vào link hỗ trợ đó, chọn chủ đề *App submissions / Restricted capabilities approval*, và gửi **Mẫu 7.3** bên dưới (thường được duyệt trong 24–48 giờ làm việc).

### 7.1. Bản Giải Trình Ngắn Gọn (Dùng khi ô nhập giới hạn ≤ 500 ký tự — Đúng **493 ký tự**)
```text
Bán Lẹ (PIC2AI.BnL) is a Kotlin/Compose Desktop Win32 POS app packaged via MSIX Desktop Bridge (Windows.FullTrustApplication) with an embedded JVM runtime, requiring runFullTrust to launch. It uses Win32 APIs for driverless WinSock2 Bluetooth RFCOMM & USB/LAN ESC/POS thermal receipt printing, local SQLite WAL storage, and optional local Wi-Fi staff order sync. It runs strictly as standard user (asInvoker), requests no UAC admin rights, installs no drivers/services, and uninstalls cleanly.
```

### 7.2. Bản Giải Trình Chi Tiết Chuẩn Microsoft Policy 10.2 (Khuyên dùng khi ô nhập cho phép ≥ 1.200 ký tự)
```text
"Bán Lẹ" (Package Identity: PIC2AI.BnL, Store ID: 9NTTD59NL4S6) is a Point-of-Sale (POS) and store management desktop application built with Kotlin Multiplatform / Compose Desktop and packaged via MSIX Desktop Bridge (EntryPoint="Windows.FullTrustApplication") with a self-contained JVM runtime (QuanLySanCafePOS.exe).

Technical reasons why runFullTrust is required and UWP AppContainer is insufficient:
1. Desktop Bridge Win32/JVM Runtime Execution: As a packaged Win32 executable bundling a private Java runtime and Skia/Direct3D rendering engine, Windows requires the runFullTrust capability to launch the application process.
2. Direct POS Thermal Printer & Peripheral I/O: The app communicates directly with paired 58mm/80mm POS thermal receipt printers over native Win32 WinSock2 Bluetooth RFCOMM sockets (ws2_32.dll / AF_BTH), queries the Win32 Print Spooler for USB POS and A4/A5 invoice printers, sends ESC/POS commands over local TCP port 9100, and accesses Win32 audio capture (winmm.dll) for merchant-initiated voice order entry.
3. Offline-First Local SQLite WAL Database & Optional Local LAN Host: The app maintains a transactional local SQLite database in the user profile folder (%USERPROFILE%\.quanlysan_pos) and offers an optional, merchant-enabled local Wi-Fi HTTP/SSE server bound strictly to the store's private LAN so companion staff phones can synchronize table orders offline.

Security & Compliance Commitments:
- Executes strictly with standard current-user privileges (asInvoker) and NEVER requests UAC Administrator elevation.
- Installs NO kernel drivers, NO background Windows Services, NO startup auto-run hooks, and NO bundled third-party installers or adware.
- Modifies NO Windows OS files or system-wide registry keys, and uninstalls cleanly via standard MSIX package removal.
```

### 7.3. Mẫu Gửi Ticket Xin Mở Quyền `runFullTrust` Cho Tài Khoản Mới *(Chỉ dùng nếu Partner Center khóa nút Submit và yêu cầu Request Approval)*
```text
Subject: Request approval for restricted capability "runFullTrust" — Store ID: 9NTTD59NL4S6 (PIC2AI.BnL)

Hello Microsoft Store Certification Team,

We would like to request approval to use the "runFullTrust" restricted capability for our MSIX Desktop Bridge business application:
- App Name: Bán Lẹ
- Store ID: 9NTTD59NL4S6
- Package Identity Name: PIC2AI.BnL
- Publisher Display Name: PIC2AI

Justification:
"Bán Lẹ" is an Offline-First Point-of-Sale (POS) desktop application for cafes, restaurants, sports courts, and retail stores, built with Kotlin Multiplatform / Compose Desktop and packaged via MSIX Desktop Bridge (Windows.FullTrustApplication) with a self-contained JVM runtime.

It requires "runFullTrust" to:
1. Launch the self-contained Win32/JVM desktop executable (QuanLySanCafePOS.exe).
2. Communicate directly with POS receipt printers via native Win32 WinSock2 Bluetooth RFCOMM sockets (58mm/80mm thermal printers), Win32 Print Spooler (USB/A4/A5 printers), and local TCP port 9100 ESC/POS network printers.
3. Operate a local transactional SQLite database (%USERPROFILE%\.quanlysan_pos) and an optional merchant-enabled local Wi-Fi (LAN) sync host for companion staff handheld devices within the store.

Security guarantees: The app runs strictly as a standard user (asInvoker), never requests UAC elevation, installs no drivers or Windows services, bundles no third-party software/ads, and uninstalls cleanly via MSIX.

Thank you for your review and support!
Best regards,
PIC2AI
```

*(Tóm tắt nghĩa Tiếng Việt để bạn đối chiếu: Giải trình rõ ứng dụng `Bán Lẹ - PIC2AI.BnL` là phần mềm POS Desktop đóng gói theo chuẩn MSIX Desktop Bridge kèm bộ chạy JVM nội bộ nên bắt buộc cần `runFullTrust` để khởi chạy tiến trình `.exe`, kết nối trực tiếp máy in hóa đơn nhiệt Bluetooth RFCOMM / USB / LAN cổng 9100, lưu cơ sở dữ liệu SQLite Offline trong thư mục người dùng và đồng bộ điện thoại nhân viên qua Wi-Fi nội bộ; đồng thời cam kết chỉ chạy ở quyền người dùng thường `asInvoker`, không xin quyền Admin UAC, không cài driver hay dịch vụ ngầm và gỡ cài đặt sạch 100% qua MSIX.)*

---

## 8. GHI CHÚ CHO KIỂM DUYỆT VIÊN MICROSOFT (`NOTES FOR CERTIFICATION`)

> 🚨 **BẮT BUỘC KIỂM TRA TRƯỚC KHI BẤM SUBMIT:**
> Màn hình `LoginScreen.kt` trên Windows yêu cầu đăng nhập **Tài khoản cửa hàng B2B (Email hoặc Số điện thoại + Mật khẩu ≥ 6 ký tự)** xác thực qua `LicenseCloudService.loginB2bAccount`.
> Hãy tạo sẵn 1 tài khoản kiểm duyệt đã kích hoạt gói `YEARLY`/`LIFETIME` (`ALL` models) trên Firebase với **`mustChangePassword = false`** và **`transferCountInMonth = 0`**, sau đó thay đúng Email + Mật khẩu thật vào đoạn tiếng Anh dưới đây rồi dán vào ô **`Notes for certification`** trên Partner Center:

```text
TESTING INSTRUCTIONS FOR MICROSOFT STORE CERTIFICATION REVIEWER:

1. Pre-Activated B2B Demo Account Credentials (Required for Sign-In):
   "Bán Lẹ" (Package Identity: PIC2AI.BnL / Store ID: 9NTTD59NL4S6) is a B2B multi-platform Point-of-Sale (POS) application where merchant accounts are pre-provisioned by the organization administrator (no in-app purchases or external payment links are presented in the app). Please use the following active demo credentials to sign in and test all features:
   - Email / Phone (Số điện thoại hoặc Email): reviewer@pic2ai.com   <-- [REPLACE WITH REAL ACTIVE DEMO EMAIL/PHONE ON FIREBASE]
   - Password (Mật khẩu): BanLePos2026                               <-- [REPLACE WITH REAL PASSWORD OF DEMO ACCOUNT]
   (Note: If prompted to transfer the active device session to your test VM, click the green confirm button "Chuyển sang máy này" to activate immediately, and select any sample business preset on first launch.)

2. Restricted Capability Justification (runFullTrust — MSIX Desktop Bridge):
   - Packaged as a Win32/JVM Compose Desktop application (EntryPoint="Windows.FullTrustApplication", QuanLySanCafePOS.exe) requiring runFullTrust to execute its self-contained runtime, access Win32 WinSock2 Bluetooth RFCOMM & USB/LAN ESC/POS receipt printers, and manage local SQLite storage.
   - Runs strictly under standard user privileges (asInvoker), requests no UAC elevation, installs no drivers or background Windows services, and uninstalls cleanly.

3. Offline-First Local SQLite Storage:
   - All store operational data (catalogs, tables/courts, invoices, inventory, expenses, and reports) is stored locally in an on-device SQLite database at `%USERPROFILE%\.quanlysan_pos\database\quanlysan_offline.db`.
   - The app contains zero third-party advertisements and collects no hardware serials, MAC addresses, or IMEI numbers.

4. Optional POS Hardware & Local Wi-Fi Features:
   - Receipt Printing (Windows Bluetooth RFCOMM 58mm/80mm, USB, LAN, or A4/A5) and Voice Order Entry (Microphone) are optional merchant conveniences; every POS screen, invoicing workflow, AI report, and setting can be fully tested without a physical thermal printer or microphone attached.
   - The optional "Local LAN Host" feature (only active when explicitly enabled by the merchant in Settings) binds strictly to the local network for companion staff phone syncing within the store's Wi-Fi and transmits no operational data to external servers.
```
