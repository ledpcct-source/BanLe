# HỒ SƠ TRI THỨC TOÀN DIỆN PHẦN MỀM KITSOFT POS PRO (PHỤC VỤ AI LOCAL & CHATBOT NỘI BỘ)

> **Tài liệu Tri thức Chuẩn (Knowledge Base / RAG Corpus)** tổng hợp toàn bộ phân hệ, quy trình nghiệp vụ, thao tác hướng dẫn người dùng (Q&A), thuật toán **AI Tổng hợp Đi chợ / Nhập hàng** và **AI Phát hiện Bất thường** của phần mềm **Quản Lý Quán Cà Phê, Quán Ăn, Sân Thể Thao & Shop Bán Lẻ (`QuanLySan_ComposeMultiplatform`)**.
> Định dạng được tối ưu hóa theo từng khối độc lập (`## [KB-XX]`) để nạp trực tiếp vào **Chatbot Nội Bộ Offline**, **Vector Database (RAG)** hoặc làm **System Prompt cho Ollama / LM Studio / Local LLM**.

---

## 1. BẢNG TỔNG HỢP CÁC PHÂN HỆ & CHỨC NĂNG CHÍNH CỦA PHẦN MỀM

| Mã Phân Hệ | Tên Menu Giao Diện | Mô hình áp dụng | Chức năng cốt lõi |
| :--- | :--- | :---: | :--- |
| `SAN_BAI` | **Sơ đồ Bàn / Sơ đồ Sân / Đơn bán hàng / Chỉ bán hàng** | Cafe, Quán ăn, Sân bãi, Shop | Mở bàn/sân, tính tiền giờ tự động (với sân thể thao/bida), gọi món nhanh, đổi giá món giá động, tạm thu đặt cọc, chốt **Tính tiền** (khách kiểm đơn), **Hủy món sai/dư** có lý do, và **Thu tiền** (Tiền mặt / VietQR). |
| `DAT_TRUOC` | **Đặt trước / Lịch hẹn** | Cafe, Sân thể thao | Đặt lịch hẹn bàn/sân theo khung giờ, lưu tên & SĐT khách, tiền cọc trước, nhận bàn/sân 1 chạm khi khách tới. |
| `THUC_DON` | **Thực đơn / Hàng hóa & Khuyến mãi** | Tất cả | Thêm/sửa/xóa món ăn, đồ uống, hàng hóa; đánh dấu món bán chạy (`⭐`); cấu hình **Món Giá Động** (mua dùm/thời giá); gán mã vạch; thiết lập công thức định lượng nguyên liệu; tạo chương trình **Khuyến mãi** tự động tách dòng giảm giá. |
| `KHO_VAT_LIEU` | **Kho Vật Liệu / Xuất - Nhập - Tồn** | Cafe, Sân bãi, Shop (bật Kho) | Quản lý nguyên vật liệu (`gram`, `ml`, `lon`, `kg`...) hoặc hàng hóa 1-1; lập phiếu **Nhập kho / Đi chợ** (có đơn giá, số lô, hạn sử dụng, nhà cung cấp); Xuất hủy/hao hụt; Kiểm kê & **Chốt tồn đầu kỳ**; Quản lý công nợ Nhà cung cấp (`NCC`). |
| `NHAN_SU` | **Nhân viên & Sổ thu / Bàn giao ca** | Tất cả | Tạo tài khoản nhân viên (Quản lý, Thu ngân, Phục vụ); phân quyền chi tiết từng thao tác; theo dõi tiền mặt & chuyển khoản từng nhân viên đã thu trong ca; xác nhận **Bàn giao tiền mặt** cho quản lý. |
| `BAO_CAO` | **Báo cáo Kinh doanh, Hủy món & Lợi nhuận ròng** | Tất cả | **Tab 1:** Tổng quan doanh thu hôm nay & biểu đồ tỷ trọng.<br>**Tab 2:** Chi tiết Doanh thu & Khuyến mãi (lịch sử từng hóa đơn).<br>**Tab 3:** Thống kê Hủy món (`ID_NVIEN_HUY`, người hủy, giờ hủy, lý do).<br>**Tab 4:** Sổ **Chi phí vận hành** (Lương nhân viên, Mặt bằng, Điện nước, Mua vặt) & tính **Lợi nhuận ròng (P&L)**. |
| `CAI_DAT` | **Cài đặt Hệ thống, Máy chủ LAN & Bản quyền** | Quản lý | Chuyển đổi 3 Chế độ vận hành (`Chỉ bán hàng`, `Đơn giản`, `Chuyên nghiệp`); Wizard chuyển đổi mô hình (`Shop ↔ Cà phê / Sân`); Bật **Máy chủ nội bộ (cổng 8686)** & mã QR cho điện thoại nhân viên kết nối; Sao lưu Offline & **Chuyển dữ liệu sang máy mới qua Wi-Fi**; Kích hoạt **Bản quyền Pro** (`HWID`, Tháng/Năm/Vĩnh viễn, nâng cấp số máy con). |
| `AI_ASSISTANT` | **Trợ lý AI Nội bộ (Chatbot)** | Tất cả | Giải đáp hướng dẫn sử dụng tức thì, điều hướng mở nhanh màn hình, **Tổng hợp danh sách Đi chợ / Nhập hàng thông minh**, tra cứu doanh thu/chi phí đi chợ và **Quét cảnh báo Bất thường toàn diện**. |

---

## 2. KHO TRI THỨC HƯỚNG DẪN SỬ DỤNG CHI TIẾT (CÂU HỎI THƯỜNG GẶP - FAQ)

### [KB-01] Thêm món mới & Cấu hình Món Giá Động (mua dùm / thời giá)
- **Câu hỏi mẫu:** *Thêm món như thế nào? Tạo hàng hóa mới ở đâu? Làm sao tạo món giá động để mua dùm cho khách rồi sửa giá sau?*
- **Từ khóa (`AI_KEYWORDS`):** `them mon`, `tao mon moi`, `them hang hoa`, `them do uong`, `mon gia dong`, `sua gia mon`, `mua dum`, `thoi gia`.
- **Quy trình thực hiện:**
  1. Mở menu **☕ Thực đơn** (hoặc **🛍️ Hàng hóa** ở chế độ Shop), bấm nút **`+ Thêm món`** ở góc phải trên (hoặc bấm dấu `+` ngay trong màn hình Chọn món nhanh).
  2. Nhập **Tên món**, **Đơn vị tính** (`Ly`, `Phần`, `Lon`, `Cái`...), **Giá bán mặc định** và chọn **Nhóm món**.
  3. **Đối với Món Giá Động (VD: Mua dùm đồ ăn ngoài, Hải sản thời giá, Phụ thu tùy biến):** Tích chọn ô **`🏷️ Món giá động (cho phép bấm sửa giá sau khi chọn món)`** trước khi bấm Lưu.
  4. Khi bán hàng, sau khi chọn món giá động vào đơn, nhân viên chỉ cần chạm trực tiếp vào nhãn **`✏️ Đổi giá`** màu vàng cam trên dòng món để nhập đúng số tiền thực tế.

### [KB-02] Quy trình Bán hàng, Tính tiền & Thu tiền chuẩn (3 Giai đoạn)
- **Câu hỏi mẫu:** *Tính tiền như thế nào? Tại sao nút Thu tiền bị khóa? Quy trình gọi món và thanh toán ra sao?*
- **Từ khóa (`AI_KEYWORDS`):** `tinh tien`, `thu tien`, `thanh toan`, `tra ban`, `tra san`, `in hoa don`, `khoa thu tien`, `bam tinh tien truoc`.
- **Quy trình chuẩn áp dụng cho MỌI chế độ vận hành:**
  1. **Bước 1 — Mở bàn & Gọi món nháp:** Chọn bàn/sân trống bấm **Mở** (hoặc **Mở bán** ở chế độ Chỉ bán hàng) -> Chọn các món khách gọi. Ở giai đoạn chưa chốt tính tiền này, nhân viên tăng/giảm hoặc xóa nháp tự do (không tính là hủy món).
  2. **Bước 2 — Khách kêu Tính tiền (`🧾 Tính tiền`):** Bấm nút **`🧾 Tính tiền`** (hoặc **`Tính tiền & In`**) để chốt hóa đơn báo khách kiểm tra.
  3. **Bước 3 — Khách kiểm đơn & Thu tiền (`💵 Thu tiền`):**
     - Nếu hóa đơn đúng: Chọn hình thức **💵 Tiền mặt** hoặc **📲 Chuyển khoản QR**, rồi bấm **`💵 THU TIỀN`** để hoàn tất doanh thu và đóng bàn.
     - Nếu khách phát hiện **sai món / dư món** sau khi đã Tính tiền: Bấm nút **`(-)`** hoặc **`[✕ Hủy]`** trên món đó -> nhập lý do bắt buộc để hệ thống trừ món và lưu vào sổ thống kê hủy, sau đó bấm **`💵 THU TIỀN`** bình thường.

### [KB-03] Hủy món sai/dư & Xem Thống kê Hủy món (`ID_NVIEN_HUY`)
- **Câu hỏi mẫu:** *Hủy món như thế nào? Xem nhân viên nào hủy món ở đâu? Tại sao sau khi thu tiền không hủy được nữa?*
- **Từ khóa (`AI_KEYWORDS`):** `huy mon`, `xoa mon`, `khach doi y`, `du mon`, `sai mon`, `thong ke huy mon`, `ai huy mon`, `ly do huy`.
- **Quy tắc chống thất thoát:**
  - **Trước khi bấm Tính tiền:** Giảm/xóa món chỉ tính là sửa nháp khi lên đơn.
  - **Sau khi đã bấm Tính tiền (nhưng chưa Thu tiền):** Khi khách kiểm bill phát hiện dư/nhầm món, bấm **`(-)`** (hủy lẻ 1 phần) hoặc **`[✕ Hủy]`** (chọn số lượng hủy hoặc hủy hết) -> **Bắt buộc chọn/nhập lý do hủy** (*Gọi nhầm món, Nhập dư / sai SL, Sai đơn giá, Khách đổi ý...*). Hệ thống tự lưu `ID_NVIEN_HUY` của tài khoản thao tác.
  - **Sau khi đã Thu tiền:** Hóa đơn đã chốt doanh thu và trừ kho, **tuyệt đối khóa không cho hủy món nữa**.
  - **Xem báo cáo hủy:** Vào menu **📊 Báo cáo** $\rightarrow$ chọn tab **`🗑️ Thống kê Hủy món`**.

### [KB-04] Thêm Nhân viên, Phân quyền & Bàn giao tiền cuối ca
- **Câu hỏi mẫu:** *Thêm nhân viên như thế nào? Tạo tài khoản cho thu ngân / phục vụ ra sao? Khóa không cho nhân viên xóa món hoặc xem báo cáo ở đâu? Bàn giao ca thế nào?*
- **Từ khóa (`AI_KEYWORDS`):** `them nhan vien`, `tao tai khoan`, `phan quyen`, `doi mat khau nhan vien`, `ban giao ca`, `nop tien mat`, `so thu nhan vien`.
- **Quy trình thực hiện:**
  1. Đăng nhập tài khoản **Quản lý (`admin`)** $\rightarrow$ mở menu **👥 Nhân viên & Thu**.
  2. Chuyển sang mục **Quản lý Nhân sự** $\rightarrow$ bấm **`+ Thêm nhân viên`**.
  3. Nhập **Họ tên**, **Tài khoản đăng nhập**, **Mật khẩu**, chọn vai trò (**Quản lý / Thu ngân / Phục vụ**) và tích chọn từng quyền chi tiết (*Mở bàn & gọi món, Giảm/hủy món, Tạm thu, Tính tiền, Thu tiền, Quản lý kho, Xem báo cáo chung...*).
  4. **Đối soát & Bàn giao ca:** Tại tab **Sổ thu & Bàn giao**, hệ thống tách rõ mỗi nhân viên đã thu bao nhiêu Tiền mặt và Chuyển khoản. Cuối ca bấm **`🤝 Nhận bàn giao`** để xác nhận nhân viên nộp tiền mặt về quỹ chính.

### [KB-05] Kết nối Điện thoại Nhân viên vào Máy chủ Quầy qua Wi-Fi LAN
- **Câu hỏi mẫu:** *Làm sao kết nối điện thoại nhân viên vào máy tính chủ? Quét QR máy quầy ở đâu? Nâng cấp số lượng máy con như thế nào?*
- **Từ khóa (`AI_KEYWORDS`):** `ket noi may chu`, `ket noi may quay`, `dien thoai nhan vien`, `quet qr lan`, `them may con`, `ma pin may chu`, `cong 8686`.
- **Quy trình thực hiện:**
  1. **Trên Máy tính Quầy (Máy chủ):** Vào **⚙️ Cài đặt** $\rightarrow$ mục **Dữ liệu & Máy chủ**, chọn **SQLite Cục bộ** và gạt bật **`📡 Chế độ Máy chủ nội bộ (cổng 8686)`** $\rightarrow$ bấm **`Hiện mã QR kết nối`** để lấy Địa chỉ IP và Mã PIN 6 số.
  2. **Trên Điện thoại Nhân viên:** Bắt **cùng mạng Wi-Fi** với máy tính quầy $\rightarrow$ ở màn hình Đăng nhập (hoặc Cài đặt) chọn **Kết nối Máy quầy (Wi-Fi)** $\rightarrow$ bấm **Quét QR** (hoặc **`🔍 Tự tìm máy quầy`**) $\rightarrow$ Lưu kết nối.
  3. **Quản lý số lượng máy con:** Vào **⚙️ Cài đặt** $\rightarrow$ **`🔑 Bản quyền & Máy con`** trên máy chủ để xem danh sách thiết bị đã đăng ký (`1/1` ở gói Free, `2/2` ở gói Pro chuẩn, hoặc gỡ máy cũ khi nhân viên đổi điện thoại). Khi cần dùng nhiều máy con hơn, chỉ cần nhập mã Key nâng cấp máy con.

### [KB-06] Quản lý Kho Xuất - Nhập - Tồn, Định lượng Món & Nhà cung cấp
- **Câu hỏi mẫu:** *Nhập kho như thế nào? Cài đặt định lượng cà phê sữa để tự trừ kho làm sao? Xem công nợ nhà cung cấp ở đâu?*
- **Từ khóa (`AI_KEYWORDS`):** `nhap kho`, `xuat nhap ton`, `dinh luong`, `cong thuc mon`, `tru kho`, `kiem ke`, `nha cung cap`, `cong no`, `chot ton dau ky`.
- **Quy trình thực hiện:**
  1. **Bật Kho (nếu đang ẩn):** Vào **⚙️ Cài đặt** $\rightarrow$ **Chế độ vận hành** $\rightarrow$ chọn **Chuyên nghiệp** (hoặc bấm **`📦 Chốt Tồn Đầu Kỳ Kho XNT`** để khai báo số lượng tồn và giá vốn ban đầu).
  2. **Nhập hàng / Đi chợ:** Mở menu **📦 Kho vật liệu** $\rightarrow$ bấm **`+ Nhập kho`**, chọn nguyên liệu (hoặc mặt hàng với Shop), nhập số lượng, đơn giá nhập, nhà cung cấp, hạn sử dụng (nếu có).
  3. **Thiết lập Định lượng cho Quán Cafe / Quán ăn:** Mở **☕ Thực đơn** $\rightarrow$ bấm biểu tượng **⚖️ Định lượng** trên món (VD: *Cà phê sữa đá* = `20 gram` Cà phê bột + `30 ml` Sữa đặc + `150 gram` Đá viên). Mỗi khi bấm **Thu tiền**, kho tự động trừ đúng lượng nguyên liệu và tính ra **Giá vốn lúc bán**.

### [KB-07] Ghi Chi phí Lương Nhân viên, Điện nước, Mặt bằng & Xem Lợi nhuận ròng
- **Câu hỏi mẫu:** *Nhập lương nhân viên, tiền thuê mặt bằng, tiền điện nước ở đâu? Làm sao tính được lợi nhuận ròng thực tế của quán?*
- **Từ khóa (`AI_KEYWORDS`):** `loi nhuan rong`, `lai lo`, `tra luong nhan vien`, `tien luong`, `thue mat bang`, `tien nha`, `dien nuoc`, `chi phi van hanh`, `gia von`.
- **Quy trình thực hiện:**
  1. Mở menu **📊 Báo cáo** $\rightarrow$ chọn tab **`💰 Chi phí & Lợi nhuận ròng`**.
  2. Bấm **`+ Ghi phiếu chi`** (hoặc các nút nhanh **`👥 + Lương NV`**, **`🏠 + Mặt bằng`**, **`⚡ + Điện nước`**, **`🧊 + Mua vặt`**).
  3. Với các khoản cố định cả tháng (Lương, Mặt bằng, Điện nước), tích chọn **`Phân bổ đều theo ngày trong tháng (MM/YYYY)`** để khi xem báo cáo *Hôm nay* hệ thống tự chia `1/30` tháng giúp biết chính xác ngày hôm nay quán lời hay lỗ.
  4. Hệ thống tự tính: **Lợi nhuận ròng = (Doanh thu gộp − Khuyến mãi) − Giá vốn hàng bán − Tổng chi phí vận hành**.

### [KB-08] Áp dụng Khuyến mãi, Tạm thu đặt cọc & Đặt bàn/sân trước
- **Câu hỏi mẫu:** *Tạo khuyến mãi giảm giá 10% như thế nào? Khách đặt cọc tạm thu trước làm sao? Đặt lịch sân trước ở đâu?*
- **Từ khóa (`AI_KEYWORDS`):** `khuyen mai`, `giam gia`, `voucher`, `tam thu`, `dat coc`, `dat san truoc`, `dat ban truoc`, `lich hen`.
- **Quy trình thực hiện:**
  - **Tạo Khuyến mãi:** Vào **☕ Thực đơn** $\rightarrow$ tab **`🎁 Khuyến mãi`** $\rightarrow$ tạo chương trình giảm theo `%` hoặc số tiền, chọn món áp dụng, ngày trong tuần và giới hạn số lượt. Khi thanh toán, chọn thẻ KM để hệ thống tự tách dòng giảm giá rõ ràng trên bill.
  - **Tạm thu / Đặt cọc trên bàn đang mở:** Mở màn hình **Thanh toán** của bàn $\rightarrow$ bấm **`💵 + Tạm thu`** nhập số tiền khách đưa trước (tự trừ vào phần *Còn phải thu* lúc chốt đơn).
  - **Đặt lịch hẹn trước:** Mở menu **📅 Đặt trước** $\rightarrow$ bấm **`+ Đặt lịch mới`** nhập tên khách, SĐT, giờ hẹn. Khi khách tới chỉ cần bấm **Nhận bàn/sân ngay**.

### [KB-09] Chuyển đổi Mô hình (`Shop ↔ Cà phê / Sân`) & Chuyển dữ liệu sang Máy tính mới
- **Câu hỏi mẫu:** *Đang dùng Shop muốn nâng cấp sang Quán Cà phê không mất hóa đơn cũ làm thế nào? Đổi máy tính mới chuyển dữ liệu và bản quyền qua bằng cách nào?*
- **Từ khóa (`AI_KEYWORDS`):** `chuyen mo hinh`, `shop sang cafe`, `doi may tinh`, `chuyen du lieu sang may moi`, `sao luu khoi phuc`, `ban quyen pro`, `hwid`, `ma thu hoi`.
- **Quy trình thực hiện:**
  - **Nâng cấp đổi mô hình (`Shop ↔ Cafe / Sân`):** Vào **⚙️ Cài đặt** $\rightarrow$ mục **Chế độ vận hành** $\rightarrow$ bấm **`Đổi Mô hình (Shop ↔ Cafe/Sân)`**. Hệ thống tự sao lưu an toàn, bảo toàn 100% hóa đơn lịch sử, tự ánh xạ hàng tồn 1-1 sang Vật tư và tạo sẵn sơ đồ Bàn/Sân mới.
  - **Chuyển dữ liệu sang Máy tính mới:** Mở **Sao lưu & Đồng bộ** $\rightarrow$ chọn tab **`🔄 Chuyển máy mới`**. Trên Máy cũ bật phát dữ liệu lấy **IP + Mã PIN 6 số**, sang Máy mới nhập IP + Mã PIN và bấm **`⚡ KÉO TOÀN BỘ DỮ LIỆU SANG MÁY NÀY`** (kéo trọn vẹn bàn, món, kho, nhân viên, hóa đơn & sổ chi phí qua Wi-Fi trong vài giây).
  - **Chuyển Bản quyền Pro sang Máy mới:** Vào **⚙️ Cài đặt** $\rightarrow$ **`🔑 Bản quyền & Máy con`** trên máy cũ, bấm **Hủy bản quyền để chuyển sang máy mới** lấy mã `KSD1...` gửi kèm Mã máy CPU (`KSPOS-...`) của máy mới cho KitSoft cấp lại miễn phí.

### [KB-10] Tra cứu nhanh Số hóa đơn & Doanh thu bán được (Hôm nay / 7 ngày / 30 ngày)
- **Câu hỏi mẫu:** *Hôm nay bán được bao nhiêu hóa đơn? Hôm nay bán được bao nhiêu tiền? Hôm nay có mấy đơn đã tính tiền nhưng chưa thu?*
- **Từ khóa (`AI_KEYWORDS`):** `hom nay ban duoc`, `bao nhieu hoa don`, `bao nhieu tien`, `doanh thu hom nay`, `hoa don chua thu`, `tinh tien chua thu`.
- **Quy tắc báo cáo & Dữ liệu AI Local tra cứu trực tiếp:**
  - **Tách riêng hóa đơn Tính tiền chưa Thu tiền:** Chỉ hóa đơn đã bấm **💵 Thu tiền (`DA_THANH_TOAN`)** mới được cộng vào **Tổng doanh thu**; hóa đơn mới bấm **🧾 Tính tiền** nhưng chưa thu tiền được liệt kê thành nhóm riêng (`⏳ Hóa đơn đã Tính tiền — Chưa thu tiền`) và không cộng vào doanh thu.
  - Tra cứu tức thì: **Số hóa đơn đã thu**, **Tổng doanh thu đã thu** (TM / CK / Đã KM), **Hóa đơn tính tiền chưa thu**, **Bàn đang mở** và **Lợi nhuận ròng** (bao gồm lương định mức theo `ID_NHANVIEN` & các khoản chi phí gắn nhân viên).

### [KB-11] Sử dụng trên Điện thoại & Đường dẫn trang Web tải phần mềm theo phiên bản
- **Câu hỏi mẫu:** *Tôi muốn sử dụng trên điện thoại. Tôi muốn tải phần mềm. Link trang web tải cho Windows / Android / iOS ở đâu?*
- **Từ khóa (`AI_KEYWORDS`):** `su dung tren dien thoai`, `toi muon su dung tren dien thoai`, `tai phan mem`, `toi muon tai phan mem`, `trang web tai`, `link tai`, `download`.
- **Quy trình hỗ trợ:**
  - Chatbot trả lời kèm URL trang tải trực tiếp từ `AppUpdateService` ứng với từng hệ điều hành (**Windows -> Microsoft Store / AppInstaller**, **Android -> Google Play / APK JSON**, **iOS -> App Store**) và hiện các nút mở thẳng trình duyệt tới đúng trang web tải, cùng nút bật **QR kết nối Điện thoại** nếu người dùng muốn nối vào Máy quầy qua Wi-Fi.

### [KB-12] Quyền lợi Bản Miễn phí (`Free`), Dùng thử Pro 14 ngày & Gói Pro Trả phí
- **Câu hỏi mẫu:** *Nếu tôi mua gói Pro hay bản trả tiền thì được gì? Nếu tôi xài miễn phí thì được gì?*
- **Từ khóa (`AI_KEYWORDS`):** `mua goi pro`, `ban tra tien`, `xai free`, `xai mien phi`, `xai thi duoc gi`, `so sanh free pro`.
- **Thông số chính xác từ `LicenseManager` & `LicenseModels`:**
  - **Dùng thử Pro (`TRIAL_PRO` - 14 ngày đầu):** 1 Máy chủ + 2 Máy con, không giới hạn hóa đơn/ngày, không quảng cáo.
  - **Bản Miễn phí (`FREE`):** Dùng miễn phí không giới hạn số ngày, tối đa **10 hóa đơn thanh toán/ngày**, có banner quảng cáo.
  - **Bản Pro Trả phí (`MONTHLY` / `SIX_MONTHS` / `YEARLY` / `LIFETIME`):** Mặc định **1 Máy chủ + 2 Máy con** (hoặc mở rộng *N* máy con), **không giới hạn hóa đơn/ngày**, **không quảng cáo**, mở khóa đầy đủ addon (`KHO_XNT`, `CHI_PHI_LOI_NHUAN`, `CLOUD_SYNC`), ân hạn 3 ngày và tự chuyển bản quyền sang thiết bị mới bằng tài khoản Email/SĐT đăng nhập.

### [KB-13] Tra cứu Số ngày Bản quyền còn lại & Phiên bản phần mềm đang sử dụng
- **Câu hỏi mẫu:** *Bản quyền tui còn bao nhiêu ngày? Tôi đang xài phiên bản gì? Gói Pro của tôi khi nào hết hạn?*
- **Từ khóa (`AI_KEYWORDS`):** `ban quyen con bao nhieu ngay`, `con may ngay`, `han ban quyen`, `khi nao het han`, `toi dang xai phien ban gi`, `dang dung phien ban gi`, `phien ban hien tai`, `kiem tra ban quyen`, `kiem tra phien ban`.
- **Dữ liệu thời gian thực AI trả lời trực tiếp (`PosLocalAiService.buildCurrentLicenseAndVersionStatusResponse`):**
  - **Phiên bản phần mềm đang dùng:** Số hiệu `KitSoft POS vX.Y.Z (Build N)` và nền tảng hiện tại (`Android`, `Windows`, `iOS`).
  - **Gói đang sử dụng & Số ngày bản quyền còn lại:** Đọc trực tiếp từ `LicenseManager.refreshStatus()` và `LicenseCloudService.currentAccount` (hiển thị rõ `Vĩnh viễn`, `Còn X ngày (hết hạn dd/MM/yyyy)`, `Đang ân hạn còn X ngày`, `Dùng thử còn X ngày`, hoặc `Bản Free không giới hạn ngày — hôm nay đã dùng X/10 hóa đơn, còn Y hóa đơn`).

---

## 3. ĐẶC TẢ AI TỔNG HỢP ĐI CHỢ / NHẬP HÀNG & PHÁT HIỆN BẤT THƯỜNG

### 3.1. Thuật toán Tổng hợp Danh sách Đi chợ / Nhập hàng thông minh (`Smart Restock & Market Planner`)
1. **Tính tốc độ tiêu hao bình quân ngày ($AVG_{tiêu\_hao}$):**
   - Quét dữ liệu bán hàng & xuất kho trong $D = 14$ ngày gần nhất (`phieu_kho` loại `XUAT_BAN` / `XUAT` hoặc quy đổi từ `chi_tiet_mon` × `thanh_phan_mon`).
   - Số ngày dự trữ mục tiêu mặc định: $T_{dự\_trữ} = 7$ ngày.
2. **Công thức đề xuất lượng cần mua ngoài chợ (`SL_CAN_MUA`):**
   $$\text{Nhu cầu chuẩn} = \max\left(\text{SL\_TOI\_THIEU} \times 1.5,\; AVG_{tiêu\_hao/ngày} \times 7\right)$$
   $$\text{SL cần mua} = \max\left(0,\; \text{Nhu cầu chuẩn} - \text{SL\_TON\_HIEN\_TAI}\right)$$
3. **Thống kê kinh phí Đi chợ / Nhập kho:**
   - Theo dõi **Bình quân tiền đi chợ/ngày**, **Tổng chi phí đi chợ tuần này**, **Tổng chi phí đi chợ tháng này**, và gom nhóm danh sách mua theo từng **Nhà cung cấp (`ten_ncc`)** để gửi tin nhắn đặt hàng 1 chạm.

### 3.2. Bảng Quy tắc AI Phát hiện Bất thường (Đi chợ • Kho • Bán hàng • Thu ngân)

| Mã Cảnh Báo | Phân nhóm | Mức độ | Điều kiện kích hoạt | Khuyến nghị xử lý của AI |
| :--- | :---: | :---: | :--- | :--- |
| `HET_HANG_AM_KHO` | Kho & Đi chợ | 🔴 `CRITICAL` | `sl_ton <= 0` (đặc biệt `sl_ton < 0` âm kho) | Bổ sung vào danh sách đi chợ ngay hoặc kiểm kê lại tồn thực tế. |
| `SAP_HET_TON` | Kho & Đi chợ | 🟡 `WARNING` | `0 < sl_ton <= sl_toi_thieu` | Chuẩn bị đặt hàng nhà cung cấp trước khi đứt nguyên liệu bán ca tối/cuối tuần. |
| `BIEN_DONG_GIA_NHAP` | Đi chợ | 🔴 `CRITICAL` ($\ge 25\%$)<br>🟡 `WARNING` ($\ge 10\%$) | Đơn giá phiếu nhập mới lệch $\ge 10\%$ so với lần nhập trước của cùng nguyên liệu | Kiểm tra lại giá thị trường hoặc kiểm tra xem có nhập nhầm đơn vị tính (thùng vs lon, kg vs gram) không. |
| `KLUONG_MUA_DOT_BIEN` | Đi chợ | 🟡 `WARNING` | Lượng nhập $\ge 1.75 \times AVG_{15}$ (trung bình 15 lần nhập trước) | Rà soát xem có gõ dư số `0` trên phiếu nhập kho hoặc mua tích trữ quá mức gây đọng vốn. |
| `DOI_NHA_CUNG_CAP` | Đi chợ | 🔵 `INFO` | `ten_ncc` lần nhập mới khác `ten_ncc` lần nhập liền trước | Đối chiếu lại chất lượng nguyên liệu và thỏa thuận công nợ của NCC mới. |
| `HUY_MON_NHIEU` | Thu ngân | 🔴 `CRITICAL` ($\ge 5$ lần)<br>🟡 `WARNING` ($\ge 3$ lần) | Nhân viên phát sinh nhiều lượt hủy món sau khi đã bấm **Tính tiền** (`ID_NVIEN_HUY`) trong ngày | Kiểm tra lại quy trình ghi order và đối chiếu lý do hủy trong tab `Thống kê Hủy món`. |
| `BAN_DUOI_GIA_VON` | Giá bán | 🔴 `CRITICAL` | Món có `don_gia <= 0` (không phải giá động) hoặc `gia_von > don_gia` | Cập nhật lại giá bán hoặc kiểm tra lại định lượng nguyên liệu đang bị khai sai đơn vị. |
| `BAN_MO_QUA_LAU` | Vận hành | 🟡 `WARNING` | Bàn / Sân đang mở liên tục $> 5$ giờ chưa chốt thu tiền | Kiểm tra xem khách đã về nhưng nhân viên quên bấm Thu tiền đóng bàn hay chưa. |
| `TIEN_CA_CHUA_NOP` | Quỹ tiền mặt | 🟡 `WARNING` | Nhân viên giữ tiền mặt đã thu chưa bàn giao $> 2.000.000$ đ | Nhắc thu ngân/nhân viên thực hiện Bàn giao tiền mặt cuối ca để an toàn quỹ. |
