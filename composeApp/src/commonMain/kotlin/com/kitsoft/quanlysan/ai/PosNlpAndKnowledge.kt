package com.kitsoft.quanlysan.ai

import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import kotlin.math.min

/**
 * Điều hướng nhanh từ câu trả lời của Chatbot sang đúng màn hình chức năng (hỗ trợ truyền dữ liệu điền sẵn vào dialog).
 */
data class AiQuickAction(
    val actionId: String,
    val label: String,
    val targetTabCode: String = "",
    val payload: Map<String, String> = emptyMap()
)

data class PosKnowledgeEntry(
    val id: String,
    val category: String,
    val title: String,
    val sampleQuestions: List<String>,
    val phraseKeywords: List<String>,
    val answerMarkdown: String,
    val quickAction: AiQuickAction? = null,
    val extraQuickActions: List<AiQuickAction> = emptyList()
) {
    val allQuickActions: List<AiQuickAction>
        get() = listOfNotNull(quickAction) + extraQuickActions
}

/**
 * Bộ tiền xử lý Ngôn ngữ Tự nhiên (NLP) tiếng Việt chuyên biệt cho nghiệp vụ POS:
 *  1. Chuẩn hóa chữ thường & khử dấu tiếng Việt (hỗ trợ người dùng gõ không dấu / gõ nhanh trên điện thoại).
 *  2. Khử từ viết tắt & tiếng lóng POS (SLANG_DICT: nv -> nhan vien, km -> khuyen mai, hd -> hoa don...).
 *  3. Sửa lỗi gõ Telex phổ biến & gom cụm từ đồng nghĩa (SYNONYM_DICT).
 *  4. Loại bỏ hư từ / từ dừng câu hỏi (STOP_WORDS) và chấm điểm khớp cụm từ + Damerau-Levenshtein.
 */
object PosNlpProcessor {

    private val slangDict: Map<String, String> = mapOf(
        "nv" to "nhan vien",
        "nvien" to "nhan vien",
        "hd" to "hoa don",
        "hdon" to "hoa don",
        "bill" to "hoa don",
        "km" to "khuyen mai",
        "ctkm" to "khuyen mai",
        "voucher" to "khuyen mai",
        "xnt" to "xuat nhap ton",
        "ncc" to "nha cung cap",
        "ck" to "chuyen khoan",
        "tm" to "tien mat",
        "mb" to "mat bang",
        "dn" to "dien nuoc",
        "dt" to "doanh thu",
        "ln" to "loi nhuan",
        "gv" to "gia von",
        "sl" to "so luong",
        "hsd" to "han su dung",
        "pc" to "may tinh",
        "ko" to "khong",
        "k" to "khong",
        "dc" to "duoc",
        "dk" to "dang ky",
        "mk" to "mat khau",
        "pass" to "mat khau",
        "tk" to "tai khoan",
        "qc" to "quang cao",
        "sp" to "san pham",
        "tui" to "toi",
        "ver" to "phien ban",
        "version" to "phien ban"
    )

    private val wrongSpellingDict: Map<String, String> = mapOf(
        "theem" to "them",
        "tinhs" to "tinh",
        "tieenf" to "tien",
        "nhaan" to "nhan",
        "vieen" to "vien",
        "huyr" to "huy",
        "xoas" to "xoa",
        "khoa" to "khoa",
        "nhaap" to "nhap",
        "xuaat" to "xuat",
        "loiwj" to "loi",
        "nhuaanj" to "nhuan",
        "luowng" to "luong"
    )

    private val phraseSynonyms: List<Pair<String, String>> = listOf(
        "tra ban" to "thu tien",
        "tra san" to "thu tien",
        "thanh toan" to "tinh tien thu tien",
        "chot don" to "tinh tien",
        "tao mon" to "them mon",
        "them hang" to "them mon",
        "them do uong" to "them mon",
        "mua dum" to "mon gia dong",
        "thoi gia" to "mon gia dong",
        "doi gia" to "mon gia dong",
        "sua gia" to "mon gia dong",
        "du mon" to "huy mon",
        "goi nham" to "huy mon",
        "tra mon" to "huy mon",
        "bo mon" to "huy mon",
        "tien nha" to "thue mat bang",
        "thue nha" to "thue mat bang",
        "tien dien" to "dien nuoc",
        "tien nuoc" to "dien nuoc",
        "tien luong" to "luong nhan vien",
        "tra luong" to "luong nhan vien",
        "lai rong" to "loi nhuan rong",
        "lai lo" to "loi nhuan rong",
        "ban duoc bao nhieu" to "doanh thu hom nay",
        "co may don" to "bao nhieu hoa don",
        "co may hoa don" to "bao nhieu hoa don",
        "can mua gi" to "di cho",
        "mua nguyen lieu" to "di cho",
        "len danh sach mua" to "di cho",
        "nhap hang hom nay" to "di cho",
        "gian lan" to "bat thuong",
        "kiem tra loi" to "bat thuong",
        "canh bao" to "bat thuong",
        "chuyen may moi" to "chuyen may moi",
        "vat tu" to "vat lieu",
        "nguyen lieu" to "vat lieu",
        "ket noi voi dien thoai" to "ket noi dien thoai",
        "noi dien thoai" to "ket noi dien thoai",
        "ma qr ket noi" to "qr ket noi",
        "con may ngay" to "con bao nhieu ngay",
        "khi nao het han" to "han ban quyen",
        "bao gio het han" to "han ban quyen",
        "con han khong" to "han ban quyen",
        "dang xai ban gi" to "dang dung phien ban gi",
        "dang xai phien ban" to "dang dung phien ban",
        "xai ban nao" to "dang dung phien ban gi",
        "dung ban nao" to "dang dung phien ban gi",
        "dung ban gi" to "dang dung phien ban gi"
    )

    private val stopWords: Set<String> = setOf(
        "la", "gi", "nhu", "the", "nao", "lam", "sao", "o", "dau", "cho", "hoi",
        "minh", "toi", "em", "anh", "chi", "ad", "admin", "oi", "nhe", "nha", "a",
        "voi", "cach", "huong", "dan", "chi", "giup", "muon", "can", "co", "thi",
        "va", "cua", "trong", "tren", "de", "khi", "neu", "vay", "ha", "khong"
    )

    data class NormalizedQuery(
        val raw: String,
        val normalizedFull: String,
        val meaningfulTokens: List<String>
    )

    fun normalize(input: String): NormalizedQuery {
        val unaccented = input
            .lowercase()
            .removeVietnameseAccents()
            .replace("đ", "d")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (unaccented.isBlank()) {
            return NormalizedQuery(input, "", emptyList())
        }

        val mappedTokens = unaccented.split(" ").flatMap { rawTok ->
            val fixed = wrongSpellingDict[rawTok] ?: rawTok
            val expanded = slangDict[fixed] ?: fixed
            expanded.split(" ")
        }

        var joined = mappedTokens.joinToString(" ")
        for ((src, dst) in phraseSynonyms) {
            if (joined.contains(src)) {
                joined = "$joined $dst"
            }
        }

        val meaningful = joined.split(" ")
            .map { it.trim() }
            .filter { it.isNotBlank() && it !in stopWords }
            .distinct()

        return NormalizedQuery(
            raw = input,
            normalizedFull = joined,
            meaningfulTokens = meaningful
        )
    }

    fun scoreMatch(query: NormalizedQuery, entry: PosKnowledgeEntry): Double {
        if (query.normalizedFull.isBlank()) return 0.0
        var score = 0.0

        for (kwRaw in entry.phraseKeywords) {
            val kw = kwRaw.lowercase().removeVietnameseAccents().trim()
            if (kw.isBlank()) continue
            if (query.normalizedFull.contains(kw)) {
                val wordCount = kw.split(" ").size
                score += 4.5 + wordCount * 1.8
            } else {
                val kwTokens = kw.split(" ").filter { it.isNotBlank() && it !in stopWords }
                if (kwTokens.isNotEmpty()) {
                    val matched = kwTokens.count { kt ->
                        query.meaningfulTokens.any { qt -> qt == kt || (kt.length >= 4 && levenshtein(qt, kt) <= 1) }
                    }
                    if (matched == kwTokens.size) {
                        score += 3.2 + matched * 1.1
                    } else if (matched > 0) {
                        score += matched * 0.85
                    }
                }
            }
        }

        val titleNorm = entry.title.lowercase().removeVietnameseAccents()
        query.meaningfulTokens.forEach { qt ->
            if (qt.length >= 3 && titleNorm.contains(qt)) {
                score += 1.1
            }
        }
        return score
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            for (j in prev.indices) prev[j] = curr[j]
        }
        return prev[b.length]
    }
}

/**
 * Kho Tri Thức Toàn Diện của Phần mềm POS (dùng cho cả Chatbot Offline & làm ngữ cảnh System Prompt cho AI Local).
 */
object PosAiKnowledgeCatalog {

    val entries: List<PosKnowledgeEntry> = listOf(
        PosKnowledgeEntry(
            id = "KB_THEM_MON",
            category = "Thực đơn & Hàng hóa",
            title = "Cách thêm món ăn / đồ uống / hàng hóa mới",
            sampleQuestions = listOf("Thêm món như thế nào?", "Tạo đồ uống mới ở đâu?", "Cách thêm hàng hóa mới vào menu?"),
            phraseKeywords = listOf("them mon", "tao mon moi", "them do uong", "them hang hoa", "nhap menu", "tao thuc don"),
            answerMarkdown = """
                🍽️ **Cách thêm món / mặt hàng mới vào phần mềm:**
                1. Vào phân hệ **☕ Thực đơn** (hoặc **🛍️ Hàng hóa** nếu ở chế độ Shop).
                2. Bấm nút **`+ Thêm món`** ở góc phải phía trên (hoặc bấm biểu tượng **`⊕`** ngay trong màn hình Chọn món nhanh).
                3. Nhập **Tên món**, **Đơn vị tính** (*Ly, Phần, Lon, Cái...*), **Đơn giá bán** và chọn **Nhóm món**.
                4. *(Tùy chọn)* Tích **`⭐ Món bán chạy`** để món luôn ưu tiên nằm trên đầu, hoặc tích **`🏷️ Món giá động`** nếu là món mua dùm / thời giá.
                5. Bấm **`Lưu món`** là có thể bán ngay lập tức!
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_THEM_MON", "➕ Mở Thêm món ngay", "THUC_DON"),
            extraQuickActions = listOf(AiQuickAction("NAV_MENU", "🍽️ Mở màn hình Thực đơn", "THUC_DON"))
        ),
        PosKnowledgeEntry(
            id = "KB_MON_GIA_DONG",
            category = "Thực đơn & Hàng hóa",
            title = "Cách tạo và sửa giá Món Giá Động (mua dùm / thời giá)",
            sampleQuestions = listOf("Món giá động làm như thế nào?", "Mua dùm khách đổi giá lúc bán sao?", "Cách sửa giá món sau khi chọn?"),
            phraseKeywords = listOf("mon gia dong", "mua dum", "thoi gia", "doi gia mon", "sua gia sau khi chon", "gia linh hoat"),
            answerMarkdown = """
                🏷️ **Cách dùng tính năng Món Giá Động (Mua dùm / Thời giá):**
                • **Bước 1 (Khi tạo/sửa món):** Vào **☕ Thực đơn** -> Thêm hoặc Sửa món -> Tích chọn ô **`🏷️ Món giá động (cho phép sửa giá sau khi chọn)`** (có thể để giá mặc định `0 đ` hoặc giá gợi ý).
                • **Bước 2 (Khi bán hàng):** Sau khi chạm chọn món đó vào bàn/đơn, bấm trực tiếp vào nhãn màu vàng **`✏️ Đổi giá / Nhập giá`** ngay trên dòng món để gõ số tiền thực tế (VD: mua dùm hộp cơm 35.000 đ).
                • *Lưu ý:* Nếu đổi giá sau khi đã bấm Tính tiền, hệ thống sẽ yêu cầu bấm **`🧾 Tính tiền`** chốt lại hóa đơn trước khi Thu tiền.
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_THEM_MON", "➕ Tạo món Giá động", "THUC_DON"),
            extraQuickActions = listOf(AiQuickAction("NAV_MENU", "🍽️ Mở Thực đơn", "THUC_DON"))
        ),
        PosKnowledgeEntry(
            id = "KB_TINH_TIEN_THU_TIEN",
            category = "Bán hàng & Thanh toán",
            title = "Quy trình Tính tiền và Thu tiền chuẩn",
            sampleQuestions = listOf("Tính tiền như thế nào?", "Thu tiền làm sao?", "Tại sao nút Thu tiền bị khóa bắt bấm Tính tiền trước?"),
            phraseKeywords = listOf("tinh tien", "thu tien", "thanh toan", "tra ban", "tra san", "bam tinh tien truoc", "khoa nut thu tien"),
            answerMarkdown = """
                💵 **Quy trình Tính tiền -> Thu tiền chuẩn (chống nhầm lẫn ở mọi chế độ):**
                1. **Gọi món nháp:** Mở bàn/đơn và chọn món cho khách. Khi khách chưa kêu tính tiền, bạn tăng/giảm/xóa nháp thoải mái.
                2. **Khách kêu Tính tiền (`🧾 Tính tiền`):** Bấm nút **`🧾 Tính tiền`** (hoặc **`Tính tiền & In`**) để chốt số tiền và đưa khách kiểm tra hóa đơn.
                3. **Khách kiểm đơn:**
                   • Nếu **đúng hết**: Chọn **💵 Tiền mặt** hoặc **📲 Chuyển khoản QR**, rồi bấm **`💵 THU TIỀN`** để hoàn tất vào doanh thu.
                   • Nếu khách báo **dư món / nhầm món**: Bấm **`(-)`** hoặc **`[✕ Hủy]`** trên món đó -> nhập lý do hủy, sau đó bấm **`💵 THU TIỀN`** ngay!
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_SAN", "👉 Mở Sơ đồ Bán hàng", "SAN_BAI")
        ),
        PosKnowledgeEntry(
            id = "KB_HUY_MON",
            category = "Bán hàng & Kiểm soát thất thoát",
            title = "Quy định Hủy món sai/dư & Xem Thống kê Hủy món",
            sampleQuestions = listOf("Hủy món như thế nào?", "Xem danh sách món hủy ở đâu?", "Ai vừa hủy món trên hóa đơn?"),
            phraseKeywords = listOf("huy mon", "thong ke huy mon", "id nvien huy", "ly do huy", "khach bao du mon", "nhap sai mon", "danh sach huy"),
            answerMarkdown = """
                🗑️ **Quy tắc Hủy món & Kiểm soát gian lận (`ID_NVIEN_HUY`):**
                • **Trước khi bấm Tính tiền:** Xóa/giảm món chỉ là chỉnh đơn nháp, không tính vào thống kê hủy.
                • **Sau khi bấm `🧾 Tính tiền` (khách kiểm bill phát hiện sai/dư món):** Bấm **`(-)`** (hủy 1 phần) hoặc **`[✕ Hủy]`** (chọn số lượng hủy hoặc hủy hết) -> **Bắt buộc nhập lý do** (*Gọi nhầm món, Nhập dư / sai SL, Khách đổi ý...*). Phần mềm tự ghi nhận tên nhân viên hủy và giờ hủy.
                • **Sau khi đã `💵 Thu tiền`:** Hóa đơn đã khóa sổ, không cho phép hủy nữa.
                • **Xem lại lịch sử hủy:** Vào **📊 Báo cáo** -> chọn tab **`🗑️ Thống kê Hủy món`**.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_BAO_CAO", "👉 Mở Báo cáo Thống kê Hủy", "BAO_CAO")
        ),
        PosKnowledgeEntry(
            id = "KB_THEM_NHAN_VIEN",
            category = "Nhân sự & Phân quyền",
            title = "Cách thêm Nhân viên mới & Phân quyền chi tiết",
            sampleQuestions = listOf("Thêm nhân viên như thế nào?", "Tạo tài khoản cho thu ngân ở đâu?", "Phân quyền khóa xóa món cho nhân viên làm sao?"),
            phraseKeywords = listOf("them nhan vien", "tao nhan vien", "tao tai khoan", "phan quyen", "quyen nhan vien", "khoa quyen", "doi mat khau nhan vien"),
            answerMarkdown = """
                👥 **Cách thêm Nhân viên & Phân quyền chặt chẽ:**
                1. Dùng tài khoản Quản lý mở phân hệ **👥 Nhân viên & Thu**.
                2. Chọn mục **Quản lý Nhân sự** -> bấm nút **`+ Thêm nhân viên`**.
                3. Điền **Tên nhân viên**, **Tên đăng nhập**, **Mật khẩu**, cấu hình **💰 Lương định mức / tháng** (gắn theo mã `ID_NHANVIEN`) và chọn vai trò mẫu (**Quản lý / Thu ngân / Phục vụ**).
                4. Bạn có thể bật/tắt riêng từng quyền cho từng người: *Mở bàn gọi món, Giảm/hủy món, Tạm thu, Tính tiền, Thu tiền, Quản lý kho, Xem báo cáo chung*. Lương tháng cấu hình tại đây sẽ tự động được phân bổ vào **Báo cáo Lợi nhuận ròng**.
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_THEM_NHAN_VIEN", "➕ Mở Thêm nhân viên ngay", "NHAN_SU"),
            extraQuickActions = listOf(AiQuickAction("NAV_NHAN_SU", "👥 Mở Quản lý Nhân viên", "NHAN_SU"))
        ),
        PosKnowledgeEntry(
            id = "KB_BAN_GIAO_CA",
            category = "Nhân sự & Quỹ tiền mặt",
            title = "Đối soát Sổ thu Nhân viên & Bàn giao tiền mặt cuối ca",
            sampleQuestions = listOf("Bàn giao ca như thế nào?", "Xem nhân viên thu bao nhiêu tiền mặt ở đâu?", "Nộp tiền cuối ca làm sao?"),
            phraseKeywords = listOf("ban giao ca", "nop tien cuoi ca", "so thu nhan vien", "tien mat nhan vien giu", "doi soat tien thu"),
            answerMarkdown = """
                🤝 **Cách đối soát tiền thu & Bàn giao cuối ca:**
                1. Vào phân hệ **👥 Nhân viên & Thu**.
                2. Hệ thống tự động thống kê từng nhân viên trong ca đã thu bao nhiêu **💵 Tiền mặt** (cần nộp lại két) và bao nhiêu **📲 Chuyển khoản** (đã vào tài khoản chủ quán).
                3. Cuối ca, Quản lý đếm tiền mặt thực nhận -> bấm **`🤝 Nhận bàn giao`** trên dòng nhân viên đó -> nhập số tiền thực nộp để chốt sạch ca (tự ghi nhận chênh lệch thừa/thiếu nếu có).
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_NHAN_SU", "👉 Mở Sổ thu & Bàn giao ca", "NHAN_SU")
        ),
        PosKnowledgeEntry(
            id = "KB_THEM_VAT_LIEU",
            category = "Kho Xuất - Nhập - Tồn",
            title = "Cách thêm Vật liệu / Nguyên liệu mới vào Kho",
            sampleQuestions = listOf("Thêm vật liệu như thế nào?", "Tạo nguyên liệu mới ở đâu?", "Thêm mặt hàng vào kho làm sao?"),
            phraseKeywords = listOf("them vat lieu", "tao vat lieu", "them nguyen lieu", "tao nguyen lieu", "them vat tu", "vat lieu moi", "them hang kho"),
            answerMarkdown = """
                📦 **Cách thêm Vật liệu / Nguyên liệu mới vào Kho:**
                1. Vào phân hệ **📦 Tồn kho** (hoặc bấm nút **`➕ Thêm vật liệu ngay`** bên dưới).
                2. Nhập **Tên vật liệu / nguyên liệu**, **Đơn vị tính** (*gram, ml, kg, hộp, lon...*), **Đơn giá vốn**, **Tồn đầu kỳ** và **Mức tối thiểu cảnh báo sắp hết**.
                3. *(Tùy chọn)* Gán **Nhà cung cấp** quen để AI tự gom nhóm khi tổng hợp danh sách đi chợ.
                4. Bấm **Lưu vật liệu** xong bạn có thể ghép vào công thức định lượng từng món ăn/đồ uống!
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_THEM_VAT_LIEU", "➕ Mở Thêm vật liệu ngay", "KHO_VAT_LIEU"),
            extraQuickActions = listOf(AiQuickAction("NAV_KHO", "📦 Mở Tồn Kho", "KHO_VAT_LIEU"))
        ),
        PosKnowledgeEntry(
            id = "KB_NHAP_KHO_DINH_LUONG",
            category = "Kho Xuất - Nhập - Tồn",
            title = "Cách Nhập kho, Kiểm kê & Cài đặt Định lượng nguyên liệu",
            sampleQuestions = listOf("Nhập kho như thế nào?", "Cài đặt định lượng món cà phê sữa làm sao?", "Kiểm kê kho ở đâu?"),
            phraseKeywords = listOf("nhap kho", "xuat nhap ton", "kiem ke kho", "dinh luong", "cong thuc mon", "tru kho tu dong", "chot ton dau ky"),
            answerMarkdown = """
                📦 **Cách quản lý Kho Xuất - Nhập - Tồn & Định lượng tự động:**
                • **Nếu chưa thấy menu Kho:** Vào **⚙️ Cài đặt** -> **Chế độ vận hành** -> bấm **`Chốt Tồn Đầu Kỳ Kho XNT`** (hoặc bật chế độ *Chuyên nghiệp*).
                • **Đi chợ / Nhập kho mới:** Mở **📦 Tồn kho** -> bấm **`+ Nhập kho`**, chọn nguyên liệu/hàng hóa, nhập số lượng, đơn giá mua và Nhà cung cấp.
                • **Cài Định lượng (cho Cafe / Quán ăn):** Mở **☕ Thực đơn** -> bấm biểu tượng **⚖️ Định lượng** trên món (VD: *1 ly Bạc xỉu = 15g cà phê + 40ml sữa đặc + 60ml sữa tươi*). Khi bấm Thu tiền, phần mềm tự trừ đúng số gram/ml trong kho!
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_KHO", "📦 Mở Kho Xuất - Nhập - Tồn", "KHO_VAT_LIEU"),
            extraQuickActions = listOf(AiQuickAction("DIALOG_THEM_VAT_LIEU", "➕ Thêm vật liệu mới", "KHO_VAT_LIEU"))
        ),
        PosKnowledgeEntry(
            id = "KB_CHI_PHI_LOI_NHUAN",
            category = "Tài chính & Lợi nhuận ròng",
            title = "Cách ghi Lương nhân viên, Điện nước, Mặt bằng & Tính Lợi nhuận ròng",
            sampleQuestions = listOf("Nhập lương nhân viên, điện nước, tiền thuê mặt bằng ở đâu?", "Làm sao tính lợi nhuận ròng thực tế?"),
            phraseKeywords = listOf("loi nhuan rong", "chi phi van hanh", "luong nhan vien", "thue mat bang", "dien nuoc", "tinh lai lo", "dong bo gia von"),
            answerMarkdown = """
                💰 **Cách cấu hình Lương nhân viên & Tính Lợi nhuận ròng:**
                1. **Cấu hình lương cố định theo từng nhân viên:** Vào **👥 Nhân viên & Thu** -> chọn tab **Quản lý Nhân sự** -> nhập **💰 Lương định mức / tháng** cho từng `ID_NHANVIEN`. Khi chưa lập phiếu chi lương riêng, báo cáo Lợi nhuận ròng tự động phân bổ theo ngày từ định mức này.
                2. **Ghi phiếu chi thực tế gắn cho nhân viên:** Vào **📊 Báo cáo** -> **`💰 Chi phí & Lợi nhuận ròng`** -> **`+ Ghi phiếu chi`**. Chọn nhóm chi (**Lương NV, Mặt bằng, Điện nước, Mua vặt...**) và chọn **👤 Nhân viên gắn với khoản chi (`ID_NVIEN`)** (với Lương NV sẽ tự động điền mức lương đã cấu hình).
                3. Công thức tự động: **Lợi nhuận ròng = Doanh thu thuần − Giá vốn hàng bán − (Lương NV + Mặt bằng + Điện nước + Chi vặt)**.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_BAO_CAO", "👉 Mở Báo cáo Lợi nhuận ròng", "BAO_CAO")
        ),
        PosKnowledgeEntry(
            id = "KB_KET_NOI_MAY_QUAY",
            category = "Mạng LAN & Máy con",
            title = "Cách kết nối Điện thoại nhân viên vào Máy chủ Quầy (Wi-Fi LAN)",
            sampleQuestions = listOf("Kết nối điện thoại vào máy chủ như thế nào?", "Kết nối với điện thoại như thế nào?", "Lấy mã QR máy quầy ở đâu?", "Gỡ điện thoại nhân viên cũ để thêm máy mới làm sao?"),
            phraseKeywords = listOf("ket noi dien thoai", "ket noi voi dien thoai", "ket noi may quay", "ket noi may chu", "dien thoai nhan vien", "quet qr", "qr ket noi", "ket noi wifi", "ket noi lan", "ma pin 6 so", "cong 8686", "go may con", "them may con"),
            answerMarkdown = """
                📡 **Cách kết nối Điện thoại nhân viên vào Máy tính Quầy:**
                1. **Trên Máy tính Quầy:** Bấm nút **`📱 Bật QR kết nối Điện thoại`** ngay bên dưới (hoặc vào **⚙️ Cài đặt** -> bật **`Chế độ Máy chủ nội bộ (cổng 8686)`**) để hiện Mã QR + IP + Mã PIN 6 số.
                2. **Trên Điện thoại Nhân viên:** Bắt **cùng mạng Wi-Fi** với máy tính -> Chọn chế độ **`Kết nối Máy quầy (Wi-Fi)`** -> Bấm **Quét mã QR** (hoặc **Tự tìm Máy quầy**) là đồng bộ tức thì!
                3. **Đổi điện thoại / Nâng cấp thêm máy con:** Vào **⚙️ Cài đặt** -> **`🔑 Bản quyền & Máy con`** trên Máy chủ để bấm **Gỡ máy** cũ hoặc nhập mã License nâng cấp thêm số lượng máy con.
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_QR_KET_NOI", "📱 Bật QR kết nối Điện thoại", ""),
            extraQuickActions = listOf(AiQuickAction("NAV_CAI_DAT", "⚙️ Mở Cài đặt Kết nối", "CAI_DAT"))
        ),
        PosKnowledgeEntry(
            id = "KB_KHUYEN_MAI_TAM_THU_DAT_TRUOC",
            category = "Khuyến mãi • Tạm thu • Đặt trước",
            title = "Cách tạo Khuyến mãi giảm giá, Tạm thu cọc & Đặt sân/bàn trước",
            sampleQuestions = listOf("Tạo khuyến mãi giảm giá như thế nào?", "Tạm thu tiền cọc làm sao?", "Đặt lịch sân trước ở đâu?"),
            phraseKeywords = listOf("khuyen mai", "giam gia", "tam thu", "dat coc", "dat truoc", "lich hen dat san", "dat ban truoc"),
            answerMarkdown = """
                🎁 **Khuyến mãi, Tạm thu & Đặt hẹn trước:**
                • **Khuyến mãi tự tách dòng:** Mở **☕ Thực đơn** -> tab **`🎁 Khuyến mãi`** -> tạo CTKM giảm `%` hoặc tiền mặt và gán món. Khi thanh toán bấm chọn tên CTKM, bill tự tách dòng giảm giá rõ ràng.
                • **Tạm thu / Đặt cọc giữa giờ:** Tại màn hình **Thanh toán** của bàn đang mở -> bấm **`💵 + Tạm thu`** nhập số tiền khách ứng trước (sẽ tự trừ vào phần *Còn phải thu*).
                • **Đặt lịch hẹn trước:** Mở phân hệ **📅 Đặt trước** -> bấm **`+ Đặt lịch`** lưu giờ hẹn & SĐT khách.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_MENU", "👉 Mở Thực đơn & Khuyến mãi", "THUC_DON")
        ),
        PosKnowledgeEntry(
            id = "KB_CHUYEN_MO_HINH_CHUYEN_MAY",
            category = "Nâng cấp Mô hình & Chuyển máy mới",
            title = "Cách nâng cấp từ Shop sang Cà phê/Sân & Chuyển dữ liệu sang Máy tính mới",
            sampleQuestions = listOf("Chuyển từ Shop sang quán Cà phê làm thế nào?", "Đổi máy tính mới chuyển dữ liệu qua sao?", "Kích hoạt bản quyền Pro như thế nào?"),
            phraseKeywords = listOf("chuyen mo hinh", "shop sang cafe", "chuyen may moi", "chuyen du lieu", "ban quyen pro", "nhap key", "import license", "klic"),
            answerMarkdown = """
                🔄 **Nâng cấp Mô hình, Chuyển Máy mới & Bản quyền Pro:**
                • **Chuyển đổi `Shop ↔ Quán Cà phê / Sân bãi`:** Vào **⚙️ Cài đặt** -> bấm **`Đổi Mô hình (Shop ↔ Cafe/Sân)`**. Hệ thống tự sao lưu, giữ nguyên 100% hóa đơn lịch sử và ánh xạ tồn kho hàng sẵn có sang Vật tư 1-1!
                • **Chuyển dữ liệu sang Máy tính mới qua Wi-Fi:** Vào **Sao lưu & Đồng bộ** -> tab **`🔄 Chuyển máy mới`**, nhập **IP + Mã PIN 6 số** của máy cũ rồi bấm **`⚡ KÉO TOÀN BỘ DỮ LIỆU SANG MÁY NÀY`**.
                • **Kích hoạt / Chuyển Bản quyền Pro:** Vào **⚙️ Cài đặt** -> **`🔑 Bản quyền & Máy con`** để copy Mã máy CPU (`KSPOS-...`), dán Key hoặc chọn file `.klic` (Gói Tháng / Năm / Vĩnh viễn).
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_CAI_DAT", "👉 Mở Cài đặt Nâng cấp & Bản quyền", "CAI_DAT")
        ),
        PosKnowledgeEntry(
            id = "KB_MAY_IN_MA_VACH",
            category = "Thiết bị POS (Máy in & Mã vạch)",
            title = "Cách cài đặt Máy in hóa đơn nhiệt K58 và Quét mã vạch bán hàng",
            sampleQuestions = listOf("Cài máy in hóa đơn như thế nào?", "Đổi mật khẩu Wifi trên phiếu in ở đâu?", "Quét mã vạch sản phẩm làm sao?"),
            phraseKeywords = listOf("may in", "in hoa don", "in phieu", "pos 58", "bluetooth", "wifi tren phieu", "ma vach", "quet ma", "barcode"),
            answerMarkdown = """
                🖨️ **Cài đặt Máy in hóa đơn & Súng quét mã vạch:**
                • **Máy in nhiệt K58 / Bluetooth:** Vào **⚙️ Cài đặt** -> mục **`🏢 Thông tin quán & Máy in hóa đơn`** -> Gạt bật **Sử dụng máy in hóa đơn**, điền Tên quán, Địa chỉ, Hotline và mật khẩu Wifi in cuối phiếu -> Bấm Lưu.
                • **Gán & Quét mã vạch:** Khi thêm/sửa mặt hàng trong **Thực đơn / Hàng hóa**, nhập hoặc bắn mã vạch vào ô **Mã vạch**. Lúc bán hàng, dùng súng quét USB bắn thẳng hoặc bấm biểu tượng **`📷 Quét mã`** cạnh ô tìm kiếm để tự cộng `+1` vào đơn.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_CAI_DAT", "👉 Mở Cài đặt Máy in & Quán", "CAI_DAT")
        ),
        PosKnowledgeEntry(
            id = "KB_SU_DUNG_TREN_DIEN_THOAI",
            category = "Điện thoại & Tải App Mobile",
            title = "Sử dụng phần mềm trên Điện thoại (Android / iOS)",
            sampleQuestions = listOf(
                "Tôi muốn sử dụng trên điện thoại",
                "Cài phần mềm lên điện thoại làm sao?",
                "Tải app cho điện thoại Android hoặc iPhone ở đâu?"
            ),
            phraseKeywords = listOf(
                "su dung tren dien thoai", "toi muon su dung tren dien thoai",
                "dung tren dien thoai", "cai tren dien thoai", "cai len dien thoai",
                "tai ve dien thoai", "tai app dien thoai", "dung tren iphone", "dung tren android"
            ),
            answerMarkdown = """
                📱 **Sử dụng KitSoft POS trên Điện thoại (Android & iOS):**
                1. **Tải ứng dụng về điện thoại:** Mở đúng đường dẫn trang web tải phiên bản **Android** (Google Play) hoặc **iPhone / iPad** (Apple App Store) bằng các nút bên dưới.
                2. **Kết nối với Máy tính Quầy (Wi-Fi LAN):** Sau khi mở app trên điện thoại -> chọn **`Kết nối Máy quầy (Wi-Fi)`** -> bấm **Quét mã QR** từ máy chủ quầy (hoặc bấm **Tự tìm Máy quầy** cùng Wi-Fi) để bán hàng, gọi món và in bill đồng bộ tức thì.
            """.trimIndent(),
            quickAction = AiQuickAction("OPEN_DOWNLOAD_ANDROID", "🤖 Mở trang tải Android", ""),
            extraQuickActions = listOf(
                AiQuickAction("OPEN_DOWNLOAD_IOS", "🍎 Mở trang tải iPhone/iOS", ""),
                AiQuickAction("DIALOG_QR_KET_NOI", "📲 Bật QR kết nối Điện thoại", "")
            )
        ),
        PosKnowledgeEntry(
            id = "KB_TAI_PHAN_MEM",
            category = "Tải phần mềm & Cập nhật",
            title = "Trang Web tải bộ cài phần mềm theo từng phiên bản (Windows / Android / iOS)",
            sampleQuestions = listOf(
                "Tôi muốn tải phần mềm",
                "Link tải phần mềm ở đâu?",
                "Trang web tải bộ cài đặt cho máy tính Windows là gì?"
            ),
            phraseKeywords = listOf(
                "tai phan mem", "toi muon tai phan mem", "muon tai phan mem",
                "link tai phan mem", "trang web tai", "trang tai phan mem",
                "download phan mem", "tai bo cai", "bo cai dat", "tai ung dung"
            ),
            answerMarkdown = """
                ⬇️ **Tải phần mềm KitSoft POS đúng theo thiết bị đang dùng:**
                • **Máy tính Windows:** Tải & cập nhật qua trang web **Microsoft Store** (hoặc link AppInstaller cấu hình trong phần Cập nhật).
                • **Điện thoại Android:** Tải qua trang web **Google Play** (hoặc link APK cấu hình sẵn).
                • **iPhone / iPad (iOS):** Tải qua **Apple App Store**.
                Bấm trực tiếp các nút bên dưới để mở đúng trang web tải về hoặc cấu hình đường dẫn Store của quán.
            """.trimIndent(),
            quickAction = AiQuickAction("OPEN_DOWNLOAD_CURRENT", "🌐 Mở trang tải phiên bản này", ""),
            extraQuickActions = listOf(
                AiQuickAction("OPEN_DOWNLOAD_WINDOWS", "🪟 Mở trang tải Windows", ""),
                AiQuickAction("OPEN_DOWNLOAD_ANDROID", "🤖 Mở trang tải Android", ""),
                AiQuickAction("DIALOG_APP_UPDATE", "⚙️ Kiểm tra / Gắn link Store", "")
            )
        ),
        PosKnowledgeEntry(
            id = "KB_SO_SANH_FREE_VA_PRO",
            category = "Bản quyền Free • Trial • Pro",
            title = "Quyền lợi khi dùng Miễn phí (Free), Dùng thử 14 ngày & Mua gói Pro trả tiền",
            sampleQuestions = listOf(
                "Nếu tôi mua gói Pro hay bản trả tiền thì được gì?",
                "Nếu tôi xài bản miễn phí (Free) thì được gì?",
                "Gói Free khác gì so với gói Pro?"
            ),
            phraseKeywords = listOf(
                "mua goi pro", "ban tra tien", "goi pro duoc gi", "mua pro duoc gi",
                "xai free", "xai mien phi", "ban mien phi", "dung free", "mien phi duoc gi",
                "xai thi duoc gi", "so sanh free va pro", "quang cao", "10 hoa don", "dung thu 14 ngay"
            ),
            answerMarkdown = """
                👑 **So sánh quyền lợi Dùng thử, Bản Free và Gói Pro trả tiền:**
                • **🚀 Dùng thử Pro (14 ngày đầu - khi bật chương trình dùng thử):** Miễn phí 14 ngày đầy đủ tính năng Pro (**1 Máy chủ + 2 Máy con**, không giới hạn hóa đơn/ngày, không quảng cáo).
                • **🌱 Bản Miễn phí (`Free`):** Dùng miễn phí không giới hạn số ngày cho cửa hàng nhỏ với giới hạn tối đa **10 hóa đơn thanh toán/ngày** và có **banner quảng cáo**.
                • **👑 Gói Pro trả tiền (Tháng / 6 Tháng / Năm / Vĩnh viễn):**
                  1. **Không giới hạn số hóa đơn/ngày** và **tắt hoàn toàn quảng cáo**.
                  2. **Kết nối nhiều máy con:** Mặc định **1 Máy chủ + 2 Máy con** (có thể mở rộng lên *N máy con* theo nhu cầu quán).
                  3. **Đầy đủ nghiệp vụ nâng cao:** Kho Xuất - Nhập - Tồn & định lượng (`KHO_XNT`), Giá vốn & Báo cáo Lợi nhuận ròng (`CHI_PHI_LOI_NHUAN`), Đồng bộ Cloud (`CLOUD_SYNC`), đủ 3 mô hình (*Cafe/Quán ăn, Sân thể thao, Shop bán lẻ*) và hỗ trợ tự chuyển bản quyền qua tài khoản Email/SĐT khi đổi máy.
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_LICENSE", "🔑 Mở Kích hoạt & Xem gói Pro", ""),
            extraQuickActions = listOf(AiQuickAction("NAV_CAI_DAT", "⚙️ Mở Cài đặt Bản quyền", "CAI_DAT"))
        ),
        PosKnowledgeEntry(
            id = "KB_KIEM_TRA_BAN_QUYEN_PHIEN_BAN",
            category = "Bản quyền & Phiên bản",
            title = "Kiểm tra Bản quyền còn bao nhiêu ngày & Đang xài Phiên bản gì",
            sampleQuestions = listOf(
                "Bản quyền tui còn bao nhiêu ngày?",
                "Tôi đang xài phiên bản gì?",
                "Gói Pro của tôi khi nào hết hạn?"
            ),
            phraseKeywords = listOf(
                "ban quyen con bao nhieu ngay", "ban quyen toi con bao nhieu ngay",
                "con bao nhieu ngay", "con may ngay", "han ban quyen", "khi nao het han",
                "toi dang xai phien ban gi", "dang dung phien ban gi", "phien ban hien tai",
                "kiem tra ban quyen", "kiem tra phien ban"
            ),
            answerMarkdown = """
                🔑 **Kiểm tra Thời hạn Bản quyền & Phiên bản đang dùng:**
                • Bạn chỉ cần hỏi trực tiếp trong Chatbot: *"Bản quyền tui còn bao nhiêu ngày?"* hoặc *"Tôi đang xài phiên bản gì?"* để AI đọc trực tiếp trạng thái thực tế trên máy (**Số hiệu phiên bản `vX.Y.Z`**, **Gói `Free` hay `Pro`**, **Số ngày bản quyền còn lại / Ngày hết hạn**, hoặc **số hóa đơn miễn phí còn lại trong ngày**).
                • Bạn cũng có thể bấm nút **`🔑 Xem Bản quyền`** bên dưới để đăng nhập tài khoản Email/SĐT, gửi đăng ký nâng cấp Pro hoặc đồng bộ gia hạn.
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_LICENSE", "🔑 Xem / Đăng ký Bản quyền Pro", ""),
            extraQuickActions = listOf(AiQuickAction("DIALOG_APP_UPDATE", "🔄 Kiểm tra cập nhật phiên bản", ""))
        ),
        PosKnowledgeEntry(
            id = "KB_TRA_CUU_HOA_DON_DOANH_THU",
            category = "Tra cứu Doanh thu & Hóa đơn",
            title = "Tra cứu Hôm nay bán được bao nhiêu Hóa đơn, bao nhiêu Tiền & Đơn chưa thu",
            sampleQuestions = listOf(
                "Hôm nay bán được bao nhiêu hóa đơn?",
                "Hôm nay bán được bao nhiêu tiền?",
                "Hôm nay có mấy hóa đơn đã tính tiền nhưng chưa thu?"
            ),
            phraseKeywords = listOf(
                "hom nay ban duoc", "bao nhieu hoa don", "bao nhieu tien",
                "may don hom nay", "doanh thu hom nay", "hoa don chua thu", "chua thu tien"
            ),
            answerMarkdown = """
                📊 **Quy tắc tính Doanh thu & Tra cứu nhanh Hóa đơn:**
                • Bạn chỉ cần gõ trực tiếp vào Chatbot: *"Hôm nay bán được bao nhiêu hóa đơn?"* hoặc *"Hôm nay bán được bao nhiêu tiền?"* để AI tra cứu số liệu thực tế ngay lập tức.
                • **Tách riêng hóa đơn Đã Tính Tiền nhưng Chưa Thu Tiền:** Chỉ những hóa đơn đã bấm **💵 Thu tiền** mới được cộng vào **Tổng doanh thu**. Các hóa đơn mới bấm **🧾 Tính tiền** (chưa thu) được liệt kê tách riêng tại thẻ **`⏳ Hóa đơn đã Tính tiền — Chưa thu tiền`** ở phân hệ **📊 Báo cáo** để không làm sai lệch doanh thu thực tế.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_BAO_CAO", "👉 Mở Báo cáo Doanh thu & Hóa đơn", "BAO_CAO")
        ),
        PosKnowledgeEntry(
            id = "KB_THEM_MON_GIONG_NOI_CHATBOT",
            category = "Trợ lý AI & Giọng nói",
            title = "Thêm món nhanh bằng giọng nói qua Micro Chatbot",
            sampleQuestions = listOf(
                "Thêm món bằng giọng nói trong chatbot như thế nào?",
                "Bấm micro chatbot để tạo món nhanh sao?"
            ),
            phraseKeywords = listOf(
                "micro chatbot", "them mon bang giong noi", "noi de them mon",
                "giong noi chatbot", "them mon nhanh"
            ),
            answerMarkdown = """
                🎙️ **Thêm món siêu nhanh bằng Giọng nói ngay trong Chatbot:**
                1. Bấm biểu tượng **🎙️ Micro** ngay cạnh ô nhập tin nhắn Chatbot.
                2. Nói tự nhiên: *"Thêm món sinh tố mãng cầu"* hoặc *"Thêm món sinh tố sabo"* (có thể kèm giá như *"Thêm món trà đào 25k"*).
                3. Chatbot sẽ tự động **mở hộp thoại Thêm món**, điền sẵn **Tên món**, dò dữ liệu thực đơn hiện có để **đề xuất đúng Đơn vị tính (`Ly`, `Chai`, `Phần`, `Tô`...) & Nhóm món**, đồng thời **đưa con trỏ thẳng vào ô Đơn giá** để bạn nhập giá và bấm Lưu trong tích tắc!
            """.trimIndent(),
            quickAction = AiQuickAction("DIALOG_THEM_MON", "➕ Mở Thêm món ngay", "THUC_DON")
        ),
        PosKnowledgeEntry(
            id = "KB_GOI_MON_GIONG_NOI_MA_VACH",
            category = "Bán hàng & Giọng nói",
            title = "Gọi món bằng Giọng nói & Bật/tắt Cách nhập món trong Cài đặt",
            sampleQuestions = listOf(
                "Gọi món bằng giọng nói như thế nào?",
                "Tắt/bật nhập món bằng giọng nói hoặc mã vạch ở đâu?"
            ),
            phraseKeywords = listOf(
                "goi mon bang giong noi", "thu am goi mon", "cach nhap mon",
                "nhap bang giong noi", "nhap bang ma vach", "bat micro goi mon"
            ),
            answerMarkdown = """
                🎙️ **Gọi món liên tục bằng Giọng nói & Tùy chọn Cách nhập món:**
                • Tại màn hình Bán hàng / Gọi món, bấm nút **🎙️ Micro** và đọc lần lượt (VD: *"1 ly cà phê sữa"*, *"thêm 1 ly nữa"*, *"5 gói mì"*).
                • Phần mềm tự động **mở bàn nếu chưa mở**, **cộng dồn món trùng**, kiểm tra chính xác nguyên cụm tên món (tránh nhầm *"cà phê sữa"* với *"cà phê"*), và tự tạo món mới nếu chưa có trong thực đơn.
                • Để bật/tắt **Giọng nói** hoặc **Mã vạch**: vào **⚙️ Cài đặt** -> mục **Cách nhập món** (mặc định bật Giọng nói, tắt Mã vạch).
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_CAI_DAT", "⚙️ Mở Cài đặt Cách nhập món", "CAI_DAT")
        ),
        PosKnowledgeEntry(
            id = "KB_IN_PREVIEW_PDF_POS58",
            category = "In ấn & Hóa đơn",
            title = "Xem trước phiếu in, Xuất PDF & Kết nối máy in nhiệt POS 58",
            sampleQuestions = listOf(
                "In hóa đơn xem trước PDF và máy in POS 58 ở đâu?",
                "Khi bấm tính tiền hoặc thu tiền có tự hiện mẫu in không?"
            ),
            phraseKeywords = listOf(
                "in hoa don", "in phieu", "xem truoc in", "xuat pdf",
                "pos 58", "may in nhiet", "mau in da thu", "in tam tinh"
            ),
            answerMarkdown = """
                🖨️ **Xem trước hóa đơn, Xuất PDF & In nhiệt POS 58:**
                • Khi bấm **`🧾 Tính tiền`**: hộp thoại xem trước tự động hiện mẫu **`TẠM TÍNH • CHƯA THU`** để kiểm bill hoặc in đưa khách.
                • Khi bấm **`💵 Thu tiền`**: tự động hiện mẫu biên lai **`✓ ĐÃ THU TIỀN`** xác nhận đã thanh toán.
                • Ngay trong hộp thoại xem trước có sẵn nút **In / Lưu PDF** (hỗ trợ trực tiếp trên Android & Windows) và kết nối **máy in nhiệt POS 58** (Bluetooth / LAN / USB).
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_CAI_DAT", "⚙️ Cài đặt Máy in POS 58", "CAI_DAT")
        ),
        PosKnowledgeEntry(
            id = "KB_CHI_PHI_BAN_DON_GIAN_MENU",
            category = "Quản lý & Tùy chỉnh",
            title = "Chi phí phát sinh, Tồn kho, Khuyến mãi & Chế độ bàn đơn giản",
            sampleQuestions = listOf(
                "Nhập chi phí mặt bằng điện nước chia ngày ở đâu?",
                "Bật chế độ bàn đơn giản và ẩn/hiện menu bên trái ở đâu?"
            ),
            phraseKeywords = listOf(
                "chi phi phat sinh", "thue mat bang", "chia ngay loi nhuan",
                "che do ban don gian", "an hien menu", "doi nhan menu", "ton kho", "khuyen mai"
            ),
            answerMarkdown = """
                ✨ **Quản lý Chi phí, Tồn kho, Khuyến mãi & Tùy chỉnh giao diện:**
                • **💸 Chi phí:** Nhập chi phí theo khoảng thời gian (VD: mặt bằng 1 tháng, điện 6 tháng, bọc 45 ngày...) để phần mềm tự chia bình quân theo ngày vào lợi nhuận.
                • **📦 Tồn kho & 🎁 Khuyến mãi:** Đã tách riêng thành 2 mục độc lập ở menu trái, hỗ trợ cài đặt % giảm riêng cho từng món/nhóm món.
                • **⚙️ Cài đặt giao diện:** Có thể bật **Chế độ bàn đơn giản** (hiển thị được nhiều bàn hơn trên điện thoại) và **Tùy chọn ẩn/hiện hoặc đổi nhãn** từng mục trên menu bên trái.
            """.trimIndent(),
            quickAction = AiQuickAction("NAV_CAI_DAT", "⚙️ Mở Cài đặt Giao diện", "CAI_DAT")
        )
    )

    /**
     * Xuất tóm tắt tri thức gọn làm System Prompt khi kết nối thêm AI Local (Ollama / LM Studio).
     */
    fun buildCompactSystemPrompt(liveContextSummary: String): String = buildString {
        appendLine("Bạn là Trợ lý AI Nội bộ của phần mềm quản lý bán hàng KitSoft POS Pro (Quán Cà phê, Quán ăn, Sân thể thao, Shop).")
        appendLine("Hãy trả lời ngắn gọn, rõ ràng bằng tiếng Việt, hướng dẫn đúng tên nút trên giao diện phần mềm:")
        entries.forEach { e ->
            appendLine("- [${e.title}]: ${e.answerMarkdown.replace("\n", " ")}")
        }
        if (liveContextSummary.isNotBlank()) {
            appendLine("\nSố liệu trực tiếp hiện tại tại quán:")
            appendLine(liveContextSummary)
        }
    }
}
