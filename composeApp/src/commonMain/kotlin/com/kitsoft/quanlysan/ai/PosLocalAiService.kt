package com.kitsoft.quanlysan.ai

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.model.formatSo
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.license.LicenseCloudService
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.license.LicensePlan
import com.kitsoft.quanlysan.update.AppUpdateService
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.removeVietnameseAccents
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToLong

enum class AiSeverity(val label: String, val icon: String) {
    CRITICAL("Nghiêm trọng", "🔴"),
    WARNING("Cần lưu ý", "🟡"),
    INFO("Thông tin", "🔵")
}

data class AiAnomalyItem(
    val code: String,
    val category: String,
    val severity: AiSeverity,
    val title: String,
    val detail: String,
    val recommendation: String,
    val targetTabCode: String = ""
)

data class MarketNeedItem(
    val ten: String,
    val dviTinh: String,
    val slTonHienTai: Double,
    val slToiThieu: Double,
    val tieuHaoTbNgay: Double,
    val slDeXuatMua: Double,
    val donGiaDuKien: Long,
    val thanhTienDuKien: Long,
    val nhaCungCap: String,
    val isUrgent: Boolean
)

data class AiChatResponse(
    val answerMarkdown: String,
    val quickActions: List<AiQuickAction> = emptyList(),
    val autoAction: AiQuickAction? = null,
    val copyableSummary: String? = null,
    val suggestedFollowUps: List<String> = emptyList(),
    val anomalies: List<AiAnomalyItem> = emptyList()
)

/**
 * Động cơ AI Local Nội Bộ kết hợp:
 *  1. Tổng hợp Danh sách Đi chợ / Nhập hàng thông minh (dựa trên tồn kho + tiêu hao 14 ngày gần nhất + NCC).
 *  2. Thống kê Chi phí Đi chợ (TB ngày / tuần này / tháng này / biến động đơn giá >= 10%).
 *  3. AI Rà soát Bất thường đa chiều (Đi chợ tăng vọt >= 1.75x AVG_15, trượt giá >= 10%, đổi NCC, âm kho,
 *     nhân viên hủy món sau Tính tiền nhiều, bán dưới giá vốn, bàn mở quá 5h, tiền mặt ca chưa nộp).
 *  4. Hỏi đáp hướng dẫn sử dụng tức thì (< 5ms Offline) + Tùy chọn nối Ollama Local (http://localhost:11434).
 */
object PosLocalAiService {
    private const val KEY_OLLAMA_ENABLED = "KS_AI_OLLAMA_ENABLED_V1"
    private const val KEY_OLLAMA_URL = "KS_AI_OLLAMA_URL_V1"
    private const val KEY_OLLAMA_MODEL = "KS_AI_OLLAMA_MODEL_V1"
    private const val KEY_CHATBOT_AUTO_SPEAK = "KS_AI_CHATBOT_AUTO_SPEAK_V1"

    // Ngưỡng đối soát chuẩn từ đặc tả AI Phân tích Đi chợ & Bất thường
    private const val TY_LE_KLUONG_WARN = 1.75
    private const val TY_LE_KLUONG_CRITICAL = 2.50
    private const val TY_LE_TIEN_CRITICAL = 2.20
    private const val NGUONG_BIEN_DONG_GIA_WARN = 10.0
    private const val NGUONG_BIEN_DONG_GIA_CRITICAL = 25.0

    var ollamaEnabled: Boolean
        get() = KitStorage.getBoolean(KEY_OLLAMA_ENABLED, false)
        set(value) = KitStorage.putBoolean(KEY_OLLAMA_ENABLED, value)

    var chatbotAutoSpeak: Boolean
        get() = KitStorage.getBoolean(KEY_CHATBOT_AUTO_SPEAK, true)
        set(value) = KitStorage.putBoolean(KEY_CHATBOT_AUTO_SPEAK, value)

    var ollamaBaseUrl: String
        get() = KitStorage.getString(KEY_OLLAMA_URL, "http://127.0.0.1:11434")
        set(value) = KitStorage.putString(KEY_OLLAMA_URL, value.trim().trimEnd('/'))

    var ollamaModel: String
        get() = KitStorage.getString(KEY_OLLAMA_MODEL, "qwen2.5:3b")
        set(value) = KitStorage.putString(KEY_OLLAMA_MODEL, value.trim())

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val defaultSuggestedPrompts: List<String> = listOf(
        "🔑 Tài khoản còn bao nhiêu ngày sử dụng?",
        "📱 Tôi đang xài phiên bản gì?",
        "🎙️ Thêm món sinh tố mãng cầu",
        "🧾 Hôm nay bán được bao nhiêu hóa đơn?",
        "💵 Hôm nay bán được bao nhiêu tiền?",
        "🔑 Quyền lợi tài khoản & Kết nối máy con",
        "📱 Tôi muốn sử dụng trên điện thoại",
        "⬇️ Tôi muốn tải phần mềm",
        "🍽️ Thêm món như thế nào?",
        "📦 Thêm vật liệu như thế nào?",
        "👥 Thêm nhân viên như thế nào?",
        "📱 Kết nối với điện thoại như thế nào?",
        "🛒 Hôm nay cần đi chợ mua gì?",
        "🚨 Kiểm tra bất thường hôm nay"
    )

    suspend fun ask(question: String, repository: SanRepository?): AiChatResponse = withContext(Dispatchers.Default) {
        val qNorm = PosNlpProcessor.normalize(question)
        val full = qNorm.normalizedFull

        if (full.isBlank()) {
            return@withContext AiChatResponse(
                answerMarkdown = "Xin chào! Mình là **Trợ lý AI Nội bộ KitSoft POS**. Bạn có thể bấm **🎙️ Micro** nói *\"Thêm món sinh tố mãng cầu\"*, hỏi cách dùng tính năng, hoặc bấm nhanh **Đi chợ / Bất thường** nhé!",
                suggestedFollowUps = defaultSuggestedPrompts
            )
        }

        // 0. Nhóm Intent Hành động tức thì: THÊM MÓN / TẠO MÓN MỚI (VD: "thêm món sinh tố mãng cầu", "thêm món sinh tố sabo")
        val addDishCmd = parseAddDishCommand(question)
        if (addDishCmd != null) {
            return@withContext buildQuickAddDishResponse(addDishCmd, repository)
        }

        // 1. Nhóm Intent Động: BIẾN ĐỘNG ĐƠN GIÁ ĐI CHỢ / NHẬP KHO
        if (containsAny(full, "bien dong gia", "tang gia nhieu", "thay doi gia di cho", "nguyen lieu tang gia")) {
            return@withContext buildPriceFluctuationResponse()
        }

        // 2. Nhóm Intent Động: THỐNG KÊ CHI PHÍ ĐI CHỢ (TRUNG BÌNH NGÀY / TUẦN / THÁNG)
        if (containsAny(full, "di cho trung binh", "trung binh moi ngay di cho", "tuan nay di cho", "thang nay di cho", "chi phi di cho", "tien di cho")) {
            return@withContext buildMarketSpendStatsResponse()
        }

        // 3. Nhóm Intent Động: TỔNG HỢP DANH SÁCH CẦN ĐI CHỢ / NHẬP HÀNG HÔM NAY
        if (containsAny(full, "di cho", "can mua gi", "nhap hang hom nay", "het nguyen lieu", "sap het hang", "goi y mua hang")) {
            return@withContext buildSmartMarketListResponse()
        }

        // 4. Nhóm Intent Động: RÀ SOÁT BẤT THƯỜNG (ĐI CHỢ + KHO + HỦY MÓN + BÁN HÀNG)
        if (containsAny(full, "bat thuong", "kiem tra rui ro", "ra soat gian lan", "canh bao he thong", "phan tich di cho")) {
            return@withContext buildAnomalyAnalysisResponse(repository)
        }

        // 5. Nhóm Intent Động: TRA CỨU NHANH HÓA ĐƠN, DOANH THU & LỢI NHUẬN HÔM NAY / TUẦN / THÁNG
        if (containsAny(
                full,
                "doanh thu", "doanh so", "hom nay ban duoc", "ban duoc bao nhieu",
                "hom nay co may don", "hom nay co may hoa don", "bao nhieu hoa don", "may hoa don",
                "may don hom nay", "bao nhieu don", "bao nhieu tien", "thu duoc bao nhieu",
                "hoa don chua thu", "tinh tien chua thu", "chua thu tien", "tong doanh thu",
                "loi nhuan hom nay", "lai rong hom nay", "tinh hinh hom nay", "thong ke hom nay"
            )
        ) {
            return@withContext buildLiveRevenueSummaryResponse(repository, full)
        }

        // 5b. Nhóm Intent Động: SỬ DỤNG TRÊN ĐIỆN THOẠI / TẢI PHẦN MỀM THEO ĐÚNG TRANG WEB PHIÊN BẢN
        val wantsMobileUse = containsAny(
            full,
            "su dung tren dien thoai", "toi muon su dung tren dien thoai",
            "dung tren dien thoai", "cai tren dien thoai", "cai len dien thoai",
            "tai ve dien thoai", "tai app dien thoai", "app tren dien thoai",
            "dung tren iphone", "dung tren android", "tai cho dien thoai"
        )
        val wantsSoftwareDownload = containsAny(
            full,
            "tai phan mem", "toi muon tai phan mem", "muon tai phan mem",
            "link tai phan mem", "trang web tai", "trang tai phan mem",
            "download phan mem", "tai bo cai", "bo cai dat",
            "tai ung dung", "tai app", "link download"
        )
        if (wantsMobileUse || wantsSoftwareDownload) {
            return@withContext buildAppDownloadResponse(full, prefersMobile = wantsMobileUse && !wantsSoftwareDownload)
        }

        // 5b2. Nhóm Intent Động: KIỂM TRA SỐ NGÀY BẢN QUYỀN CÒN LẠI & PHIÊN BẢN ĐANG SỬ DỤNG
        val asksPlanBenefitComparisonOnly = containsAny(full, "duoc gi", "so sanh", "khac gi", "quyen loi") &&
            !containsAny(
                full,
                "bao nhieu ngay", "may ngay", "bao lau", "het han", "han ban quyen",
                "phien ban gi", "phien ban nao", "phien ban may", "dang xai", "dang dung"
            )
        val asksLicenseDaysRemaining = containsAny(
            full,
            "con bao nhieu ngay", "con may ngay", "han ban quyen", "thoi han ban quyen",
            "thoi han tai khoan", "han tai khoan", "ban quyen con", "kiem tra ban quyen",
            "xem ban quyen", "tinh trang ban quyen", "trang thai ban quyen"
        ) || (
            containsAny(full, "ban quyen", "tai khoan", "goi pro", "key pro", "han su dung", "dung thu", "license") &&
                containsAny(
                    full,
                    "bao nhieu ngay", "may ngay", "bao lau", "het han", "con han",
                    "con lai", "khi nao", "bao gio", "kiem tra", "hien tai", "cua toi", "toi con"
                )
            )
        val asksCurrentVersionUsed = !wantsMobileUse && !wantsSoftwareDownload && (
            containsAny(
                full,
                "phien ban gi", "phien ban nao", "phien ban may", "phien ban hien tai",
                "phien ban bao nhieu", "dang dung phien ban", "dang xai phien ban",
                "xai ban gi", "dung ban gi", "xai ban nao", "dung ban nao",
                "dang xai ban", "dang dung ban", "kiem tra phien ban", "xem phien ban",
                "ban free hay pro", "ban pro hay free", "xai free hay pro", "dung free hay pro",
                "free hay ban pro", "pro hay ban free"
            ) || (
                containsAny(full, "phien ban") &&
                    containsAny(full, "dang xai", "dang dung", "dang su dung", "toi dang", "minh dang", "hien tai", "cua toi")
                )
            )
        if (!asksPlanBenefitComparisonOnly && (asksLicenseDaysRemaining || asksCurrentVersionUsed)) {
            return@withContext buildCurrentLicenseAndVersionStatusResponse()
        }

        // 5c. Nhóm Intent Động: QUYỀN LỢI TÀI KHOẢN & CAM KẾT KHÔNG QUẢNG CÁO
        val asksLicenseBenefits = containsAny(
            full,
            "quyen loi tai khoan", "che do co ban", "co quang cao", "chua quang cao",
            "mua goi pro", "goi pro", "ban tra tien", "tra tien", "ban pro",
            "xai free", "xai mien phi", "ban free", "ban mien phi",
            "dung free", "dung mien phi", "xai thi duoc gi", "pro duoc gi",
            "free duoc gi", "mien phi duoc gi", "so sanh pro", "so sanh free",
            "nang cap pro", "quyen loi pro"
        ) || (containsAny(full, "duoc gi") && containsAny(full, "pro", "free", "mien phi", "xai", "tra tien", "tra phi", "ban quyen", "goi", "tai khoan"))
        if (asksLicenseBenefits) {
            return@withContext buildLicenseComparisonResponse()
        }

        // 6. Tra cứu Kho Tri Thức Hướng Dẫn Sử Dụng (FAQ Offline < 5ms)
        val ranked = PosAiKnowledgeCatalog.entries
            .map { entry -> entry to PosNlpProcessor.scoreMatch(qNorm, entry) }
            .sortedByDescending { it.second }

        val best = ranked.firstOrNull()
        if (best != null && best.second >= 2.8) {
            val related = ranked.drop(1)
                .filter { it.second >= 1.5 }
                .take(2)
                .mapNotNull { it.first.sampleQuestions.firstOrNull() }
            return@withContext AiChatResponse(
                answerMarkdown = best.first.answerMarkdown,
                quickActions = best.first.allQuickActions,
                suggestedFollowUps = (related + listOf("🛒 Hôm nay cần đi chợ mua gì?", "🚨 Kiểm tra bất thường hôm nay")).distinct().take(4)
            )
        }

        // 7. Nếu bật AI Local Ollama (http://localhost:11434) thì chuyển câu hỏi tự do kèm Hồ sơ tri thức sang Ollama
        if (ollamaEnabled) {
            val ollamaReply = queryLocalOllama(question, repository)
            if (!ollamaReply.isNullOrBlank()) {
                return@withContext AiChatResponse(
                    answerMarkdown = "🤖 **AI Local ($ollamaModel):**\n$ollamaReply",
                    suggestedFollowUps = defaultSuggestedPrompts.take(4)
                )
            }
        }

        // 8. Gợi ý thông minh khi câu hỏi quá ngắn hoặc ngoài phạm vi
        AiChatResponse(
            answerMarkdown = buildString {
                appendLine("Mình chưa nhận diện chắc chắn câu hỏi *\"${question.trim()}\"*.")
                appendLine("Bạn có thể hỏi cụ thể hơn hoặc chạm chọn nhanh các chủ đề phổ biến sau:")
                appendLine("• **Bán hàng:** *\"Tính tiền như thế nào?\"*, *\"Hủy món sai/dư làm sao?\"*")
                appendLine("• **Thực đơn:** *\"Thêm món mới thế nào?\"*, *\"Món giá động mua dùm làm sao?\"*")
                appendLine("• **Nhân sự & Lợi nhuận:** *\"Thêm nhân viên sao?\"*, *\"Nhập lương, điện nước, mặt bằng ở đâu?\"*")
                append("• **AI Phân tích tự động:** *\"Hôm nay cần đi chợ mua gì?\"*, *\"Kiểm tra bất thường hôm nay\"*")
            },
            suggestedFollowUps = defaultSuggestedPrompts
        )
    }

    // =========================================================================
    // 1. TỔNG HỢP DANH SÁCH ĐI CHỢ / NHẬP HÀNG THÔNG MINH
    // =========================================================================

    suspend fun buildSmartMarketListResponse(): AiChatResponse {
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            KhoRepository.refreshAll()
        }
        val isShop = AppConfig.isShopMode
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val windowDays = 14
        val since14dMs = nowMs - windowDays * 86_400_000L

        val needs = mutableListOf<MarketNeedItem>()

        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            LocalSqliteService.dbMutex.withLock {
                val conn = LocalSqliteService.getOrOpenConnection()
                if (isShop) {
                    // Chế độ Shop: tính tiêu hao mặt hàng 14 ngày qua từ chi_tiet_mon đã thanh toán
                    val soldMap = mutableMapOf<Long, Double>()
                    conn.prepare(
                        """
                        SELECT c.id_food, COALESCE(SUM(c.so_luong), 0)
                        FROM chi_tiet_mon c
                        INNER JOIN hoa_don h ON c.id_hdon = h.id_hdon
                        WHERE h.tinh_trang = 'DA_THANH_TOAN'
                          AND COALESCE(h.paid_at, h.created_at) >= ?
                          AND COALESCE(c.is_kmai, 0) = 0 AND COALESCE(c.id_nvien_huy, 0) = 0
                        GROUP BY c.id_food
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, since14dMs)
                        while (st.step()) soldMap[st.getLong(0)] = st.getDouble(1)
                    }

                    conn.prepare(
                        "SELECT id_food, ten_food, dvi_tinh, COALESCE(sl_ton, 0), COALESCE(sl_toi_thieu, 0), COALESCE(gia_von, 0), COALESCE(ten_ncc, ''), COALESCE(quan_ly_ton, 1) FROM mon_dich_vu WHERE COALESCE(quan_ly_ton, 1) != 0"
                    ).use { st ->
                        while (st.step()) {
                            val fid = st.getLong(0)
                            val ten = st.getText(1)
                            val dvt = st.getText(2).ifBlank { "cái" }
                            val ton = st.getDouble(3)
                            val minTon = st.getDouble(4)
                            val giaVon = st.getLong(5)
                            val ncc = st.getText(6).ifBlank { "Chưa gán NCC" }
                            val avgDay = (soldMap[fid] ?: 0.0) / windowDays.toDouble()
                            val target7d = max(minTon * 1.5, avgDay * 7.0)
                            if (ton <= minTon || (avgDay > 0.0 && ton < avgDay * 3.0)) {
                                val suggestQty = ceil(max(1.0, target7d - max(0.0, ton)))
                                needs.add(
                                    MarketNeedItem(
                                        ten = ten,
                                        dviTinh = dvt,
                                        slTonHienTai = ton,
                                        slToiThieu = minTon,
                                        tieuHaoTbNgay = avgDay,
                                        slDeXuatMua = suggestQty,
                                        donGiaDuKien = giaVon,
                                        thanhTienDuKien = (suggestQty * giaVon).roundToLong(),
                                        nhaCungCap = ncc,
                                        isUrgent = ton <= 0.0
                                    )
                                )
                            }
                        }
                    }
                } else {
                    // Chế độ Cafe / Quán ăn / Sân bãi: tính tiêu hao nguyên vật liệu từ phieu_kho loại XUAT / XUAT_BAN
                    val usedVtuMap = mutableMapOf<Long, Double>()
                    conn.prepare(
                        """
                        SELECT id_vtu, COALESCE(SUM(ABS(so_luong)), 0)
                        FROM phieu_kho
                        WHERE loai IN ('XUAT', 'XUAT_BAN') AND created_at >= ?
                        GROUP BY id_vtu
                        """.trimIndent()
                    ).use { st ->
                        st.bindLong(1, since14dMs)
                        while (st.step()) usedVtuMap[st.getLong(0)] = st.getDouble(1)
                    }

                    conn.prepare(
                        "SELECT id_vtu, ten_vtu, dvi_tinh, COALESCE(sl_ton, 0), COALESCE(sl_toi_thieu, 0), COALESCE(don_gia, 0), COALESCE(ten_ncc, '') FROM vat_tu WHERE COALESCE(ko_sdung, 0) = 0"
                    ).use { st ->
                        while (st.step()) {
                            val vid = st.getLong(0)
                            val ten = st.getText(1)
                            val dvt = st.getText(2).ifBlank { "đv" }
                            val ton = st.getDouble(3)
                            val minTon = st.getDouble(4)
                            val gia = st.getDouble(5).roundToLong()
                            val ncc = st.getText(6).ifBlank { "Mua lẻ ngoài chợ" }
                            val avgDay = (usedVtuMap[vid] ?: 0.0) / windowDays.toDouble()
                            val target7d = max(minTon * 1.5, avgDay * 7.0)
                            if (ton <= minTon || (avgDay > 0.0 && ton < avgDay * 3.0)) {
                                val rawNeed = max(minTon.coerceAtLeast(1.0), target7d - max(0.0, ton))
                                val suggestQty = ceil(rawNeed)
                                needs.add(
                                    MarketNeedItem(
                                        ten = ten,
                                        dviTinh = dvt,
                                        slTonHienTai = ton,
                                        slToiThieu = minTon,
                                        tieuHaoTbNgay = avgDay,
                                        slDeXuatMua = suggestQty,
                                        donGiaDuKien = gia,
                                        thanhTienDuKien = (suggestQty * gia).roundToLong(),
                                        nhaCungCap = ncc,
                                        isUrgent = ton <= 0.0
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Fallback trên Máy con kết nối Máy quầy: đọc trực tiếp từ KhoRepository.vatTuList
            KhoRepository.vatTuList.value.filter { it.dangDung && (it.hetHang || it.sapHet) }.forEach { vt ->
                val suggest = ceil(max(1.0, vt.slToiThieu * 1.5 - max(0.0, vt.slTon)))
                needs.add(
                    MarketNeedItem(
                        ten = vt.tenVtu,
                        dviTinh = vt.dviTinh,
                        slTonHienTai = vt.slTon,
                        slToiThieu = vt.slToiThieu,
                        tieuHaoTbNgay = 0.0,
                        slDeXuatMua = suggest,
                        donGiaDuKien = vt.donGia.roundToLong(),
                        thanhTienDuKien = (suggest * vt.donGia).roundToLong(),
                        nhaCungCap = vt.tenNcc.ifBlank { "Mua lẻ ngoài chợ" },
                        isUrgent = vt.slTon <= 0.0
                    )
                )
            }
        }

        if (needs.isEmpty()) {
            return AiChatResponse(
                answerMarkdown = """
                    ✅ **Kho nguyên liệu / hàng hóa hiện tại đang ĐỦ DÙNG!**
                    • Chưa có mặt hàng nào chạm ngưỡng tồn tối thiểu hoặc có nguy cơ đứt hàng trong 3 ngày tới.
                    • Bạn có thể mở **📦 Tồn kho** nếu muốn nhập dự trữ sớm hoặc xem lịch sử đi chợ.
                """.trimIndent(),
                quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Mở Tồn Kho", "KHO_VAT_LIEU")),
                suggestedFollowUps = listOf("🛒 Tuần này đi chợ hết bao nhiêu?", "🚨 Kiểm tra bất thường hôm nay")
            )
        }

        val sorted = needs.sortedWith(compareByDescending<MarketNeedItem> { it.isUrgent }.thenByDescending { it.thanhTienDuKien })
        val totalBudget = sorted.sumOf { it.thanhTienDuKien }
        val bySupplier = sorted.groupBy { it.nhaCungCap }

        val copySheet = buildString {
            appendLine("🛒 PHIẾU ĐI CHỢ / ĐẶT HÀNG HÔM NAY")
            appendLine("Tổng số mặt hàng cần mua: ${sorted.size} • Dự toán: ${formatMoney(totalBudget)}")
            appendLine("----------------------------------------")
            bySupplier.forEach { (ncc, list) ->
                appendLine("📌 Nguồn / NCC: $ncc")
                list.forEach { m ->
                    appendLine("  - ${m.ten}: Mua ${formatSo(m.slDeXuatMua)} ${m.dviTinh} (Tồn còn: ${formatSo(m.slTonHienTai)} ${m.dviTinh}) ~ ${formatMoney(m.thanhTienDuKien)}")
                }
            }
        }

        val answer = buildString {
            appendLine("🛒 **AI Tổng hợp Danh sách Đi chợ / Nhập hàng hôm nay (${sorted.size} mặt hàng):**")
            appendLine("• Dự toán kinh phí cần chuẩn bị: **${formatMoney(totalBudget)}**")
            appendLine("• Trong đó hết sạch/âm kho cần mua gấp: **${sorted.count { it.isUrgent }} món**")
            appendLine("")
            bySupplier.forEach { (ncc, list) ->
                appendLine("📦 **$ncc (${list.size} món — ${formatMoney(list.sumOf { it.thanhTienDuKien })}):**")
                list.take(8).forEach { m ->
                    val flag = if (m.isUrgent) "🔴" else "🟡"
                    val avgNote = if (m.tieuHaoTbNgay > 0.01) " • dùng TB ${formatSo(m.tieuHaoTbNgay)}/${m.dviTinh}/ngày" else ""
                    appendLine("$flag **${m.ten}**: cần mua **${formatSo(m.slDeXuatMua)} ${m.dviTinh}** *(tồn: ${formatSo(m.slTonHienTai)}$avgNote)* — dự kiến **${formatMoney(m.thanhTienDuKien)}**")
                }
                if (list.size > 8) {
                    appendLine("  *(...và ${list.size - 8} mặt hàng khác — bấm Sao chép Phiếu đi chợ để lấy đầy đủ)*")
                }
            }
            append("\n💡 *Số lượng gợi ý được tính đủ dự trữ cho ~7 ngày bán tiếp theo (đã trừ phần còn tồn trong kho).*")
        }

        return AiChatResponse(
            answerMarkdown = answer,
            quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Mở Kho Nhập hàng ngay", "KHO_VAT_LIEU")),
            copyableSummary = copySheet,
            suggestedFollowUps = listOf("🛒 Tuần này đi chợ hết bao nhiêu?", "📊 Các món biến động giá nhiều?", "🚨 Kiểm tra bất thường hôm nay")
        )
    }

    // =========================================================================
    // 2. THỐNG KÊ CHI PHÍ ĐI CHỢ (TRUNG BÌNH NGÀY / TUẦN NÀY / THÁNG NÀY)
    // =========================================================================

    private suspend fun buildMarketSpendStatsResponse(): AiChatResponse {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO) && !SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG)) {
            return AiChatResponse(
                answerMarkdown = "🔒 Tài khoản hiện tại chưa được cấp quyền xem chi phí nhập hàng / báo cáo."
            )
        }
        if (AppConfig.serverType != ServerType.SQLITE_LOCAL) {
            return AiChatResponse(
                answerMarkdown = "📊 Vui lòng xem chi tiết thống kê phiếu nhập đi chợ trực tiếp trên **Máy tính chủ** hoặc mở menu **📦 Tồn kho**!",
                quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Mở Tồn Kho", "KHO_VAT_LIEU"))
            )
        }
        val tz = TimeZone.currentSystemDefault()
        val nowDate = Clock.System.now().toLocalDateTime(tz).date
        val weekStartMs = nowDate.minus(DatePeriod(days = nowDate.dayOfWeek.ordinal)).atStartOfDayIn(tz).toEpochMilliseconds()
        val monthStartMs = kotlinx.datetime.LocalDate(nowDate.year, nowDate.monthNumber, 1).atStartOfDayIn(tz).toEpochMilliseconds()

        var totalAll = 0L
        val distinctDaysAll = mutableSetOf<String>()
        var weekTotal = 0L
        var weekItems = 0
        var monthTotal = 0L
        var monthItems = 0

        LocalSqliteService.dbMutex.withLock {
            val conn = LocalSqliteService.getOrOpenConnection()
            conn.prepare(
                "SELECT thanh_tien, so_luong, don_gia, ngay, created_at FROM phieu_kho WHERE loai = 'NHAP'"
            ).use { st ->
                while (st.step()) {
                    val ttDb = st.getLong(0)
                    val sl = st.getDouble(1)
                    val dg = st.getDouble(2)
                    val ngayRaw = st.getText(3)
                    val created = st.getLong(4)
                    val money = if (ttDb > 0L) ttDb else (sl * dg).roundToLong()
                    if (money > 0L) {
                        totalAll += money
                        val dayPart = ngayRaw.substringAfterLast("-").trim().ifBlank { ngayRaw.take(10) }
                        if (dayPart.isNotBlank()) distinctDaysAll.add(dayPart)
                        if (created >= weekStartMs) {
                            weekTotal += money
                            weekItems++
                        }
                        if (created >= monthStartMs) {
                            monthTotal += money
                            monthItems++
                        }
                    }
                }
            }
        }

        val dayCount = distinctDaysAll.size.coerceAtLeast(1)
        val avgPerMarketDay = if (distinctDaysAll.isEmpty()) 0L else totalAll / dayCount

        val md = """
            🛒 **Báo cáo Thống kê Chi phí Đi chợ / Nhập hàng:**
            • **Tuần này (từ Thứ Hai):** **${formatMoney(weekTotal)}** *($weekItems lượt mặt hàng đã nhập)*
            • **Tháng ${nowDate.monthNumber}/${nowDate.year}:** **${formatMoney(monthTotal)}** *($monthItems lượt mặt hàng đã nhập)*
            • **Trung bình mỗi lần/ngày đi chợ:** **${formatMoney(avgPerMarketDay)} / ngày** *(trên tổng ${distinctDaysAll.size} ngày có đi chợ)*
            • **Tổng lũy kế nhập hàng:** **${formatMoney(totalAll)}**

            💡 *Mẹo: Hỏi thêm "Các món biến động giá nhiều" để AI dò các nguyên liệu tăng giá ≥ 10%!*
        """.trimIndent()

        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Xem Lịch sử Phiếu Nhập Kho", "KHO_VAT_LIEU")),
            suggestedFollowUps = listOf("📊 Các món biến động giá nhiều?", "🛒 Hôm nay cần đi chợ mua gì?")
        )
    }

    private suspend fun buildPriceFluctuationResponse(): AiChatResponse {
        if (!SessionManager.hasPermission(StaffPermission.NHAP_KHO) && !SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG)) {
            return AiChatResponse(
                answerMarkdown = "🔒 Tài khoản hiện tại chưa được cấp quyền xem giá nhập / biến động giá."
            )
        }
        if (AppConfig.serverType != ServerType.SQLITE_LOCAL) {
            return AiChatResponse(
                answerMarkdown = "Vui lòng thực hiện đối soát lịch sử biến động đơn giá trên Máy chủ hoặc trong menu **📦 Tồn kho**.",
                quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Mở Tồn Kho", "KHO_VAT_LIEU"))
            )
        }

        data class PriceDiff(val ten: String, val oldGia: Long, val newGia: Long, val pct: Double)
        val diffs = mutableListOf<PriceDiff>()

        LocalSqliteService.dbMutex.withLock {
            val conn = LocalSqliteService.getOrOpenConnection()
            val historyByTarget = mutableMapOf<String, MutableList<Pair<String, Long>>>()
            conn.prepare(
                """
                SELECT CASE WHEN id_vtu > 0 THEN 'V_' || id_vtu ELSE 'F_' || id_food END AS k,
                       ten_vtu, don_gia
                FROM phieu_kho
                WHERE loai = 'NHAP' AND don_gia > 0
                ORDER BY created_at DESC, id_phieu DESC
                """.trimIndent()
            ).use { st ->
                while (st.step()) {
                    val key = st.getText(0)
                    val name = st.getText(1)
                    val gia = st.getDouble(2).roundToLong()
                    val list = historyByTarget.getOrPut(key) { mutableListOf() }
                    if (list.size < 2) list.add(name to gia)
                }
            }
            historyByTarget.values.forEach { pairs ->
                if (pairs.size >= 2) {
                    val (name, latest) = pairs[0]
                    val (_, prev) = pairs[1]
                    if (prev > 0L) {
                        val pct = ((latest - prev) * 1000.0 / prev.toDouble()).roundToLong() / 10.0
                        if (abs(pct) >= NGUONG_BIEN_DONG_GIA_WARN) {
                            diffs.add(PriceDiff(name, prev, latest, pct))
                        }
                    }
                }
            }
        }

        if (diffs.isEmpty()) {
            return AiChatResponse(
                answerMarkdown = "✅ **Đơn giá đi chợ / nhập kho đang ổn định!** Chưa phát hiện nguyên liệu nào biến động đơn giá $\\ge 10\\%$ giữa 2 lần nhập gần nhất.",
                suggestedFollowUps = listOf("🛒 Hôm nay cần đi chợ mua gì?", "🚨 Kiểm tra bất thường hôm nay")
            )
        }

        val sorted = diffs.sortedByDescending { abs(it.pct) }.take(8)
        val md = buildString {
            appendLine("📊 **Danh sách các mặt hàng / nguyên liệu biến động đơn giá mạnh (≥ 10%):**")
            sorted.forEach { d ->
                val sign = if (d.pct > 0) "+" else ""
                val icon = if (abs(d.pct) >= NGUONG_BIEN_DONG_GIA_CRITICAL) "🔴" else "🟡"
                appendLine("$icon **${d.ten}**: **${formatMoney(d.newGia)}** *(lần trước: ${formatMoney(d.oldGia)}, biến động **$sign${d.pct}%**)*")
            }
            append("\n💡 *Khuyến nghị: Rà soát lại đơn giá nhà cung cấp hoặc kiểm tra xem có nhập nhầm đơn vị tính (thùng vs lốc, kg vs gram) không.*")
        }
        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOf(AiQuickAction("NAV_KHO", "👉 Kiểm tra Phiếu Nhập Kho", "KHO_VAT_LIEU")),
            suggestedFollowUps = listOf("🚨 Kiểm tra bất thường hôm nay", "🛒 Hôm nay cần đi chợ mua gì?")
        )
    }

    // =========================================================================
    // 3. AI PHÂN TÍCH BẤT THƯỜNG TOÀN DIỆN (ĐI CHỢ • KHO • THU NGÂN • VẬN HÀNH)
    // =========================================================================

    suspend fun buildAnomalyAnalysisResponse(repository: SanRepository?): AiChatResponse {
        val anomalies = mutableListOf<AiAnomalyItem>()
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val tz = TimeZone.currentSystemDefault()
        val todayStartMs = Clock.System.now().toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()

        // 1. Kiểm tra Bàn / Sân mở quá lâu (> 5 tiếng = 300 phút) quên thu tiền
        val sans = repository?.sanList?.value.orEmpty()
        sans.filter { it.tinhTrang == TinhTrangSan.DANG_THUE }.forEach { san ->
            if (san.thoiGianDaChoi.contains("h")) {
                val hours = san.thoiGianDaChoi.substringBefore("h").trim().toIntOrNull() ?: 0
                if (hours >= 5) {
                    anomalies.add(
                        AiAnomalyItem(
                            code = "BAN_MO_QUA_LAU",
                            category = "Vận hành bàn/sân",
                            severity = AiSeverity.WARNING,
                            title = "${san.tenBan} đang mở liên tục ${san.thoiGianDaChoi} chưa thu tiền",
                            detail = "Tạm tính hiện tại: ${formatMoney(san.tongTienTamTinh)}",
                            recommendation = "Kiểm tra xem khách đã về nhưng nhân viên quên chốt Thu tiền đóng bàn hay chưa.",
                            targetTabCode = "SAN_BAI"
                        )
                    )
                }
            }
        }

        // 2. Kiểm tra Tiền mặt nhân viên thu chưa bàn giao (> 2.000.000 đ)
        NhanSuRepository.staffSummaries.value.filter { it.tienMatChuaNop >= 2_000_000L }.forEach { st ->
            anomalies.add(
                AiAnomalyItem(
                    code = "TIEN_CA_CHUA_NOP",
                    category = "Quỹ tiền mặt",
                    severity = AiSeverity.WARNING,
                    title = "NV ${st.tenNhanVien} đang giữ ${formatMoney(st.tienMatChuaNop)} tiền mặt chưa bàn giao",
                    detail = "${st.soPhieuChuaBanGiao} phiếu thu tiền mặt chưa nộp về quỹ chính.",
                    recommendation = "Thực hiện Nhận bàn giao ca trong mục Nhân viên & Thu để đảm bảo an toàn tiền mặt.",
                    targetTabCode = "NHAN_SU"
                )
            )
        }

        // 3. Phân tích sâu từ SQLite: Đi chợ bất thường + Hủy món sau Tính tiền + Âm kho + Bán dưới giá vốn
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            LocalSqliteService.dbMutex.withLock {
                val conn = LocalSqliteService.getOrOpenConnection()

                // 3A. Hủy món sau khi Tính tiền nhiều bất thường trong ngày (ID_NVIEN_HUY)
                conn.prepare(
                    """
                    SELECT COALESCE(ten_nvien_huy, 'Nhân viên'), COUNT(*), COALESCE(SUM(thanh_tien), 0)
                    FROM chi_tiet_mon
                    WHERE COALESCE(id_nvien_huy, 0) > 0 AND huy_luc_ms >= ?
                    GROUP BY id_nvien_huy, ten_nvien_huy
                    """.trimIndent()
                ).use { st ->
                    st.bindLong(1, todayStartMs)
                    while (st.step()) {
                        val nvName = st.getText(0)
                        val count = st.getLong(1).toInt()
                        val money = st.getLong(2)
                        if (count >= 3) {
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "HUY_MON_NHIEU",
                                    category = "Kiểm soát Thu ngân",
                                    severity = if (count >= 5) AiSeverity.CRITICAL else AiSeverity.WARNING,
                                    title = "$nvName đã hủy món $count lần hôm nay sau khi Tính tiền (${formatMoney(money)})",
                                    detail = "Các lượt hủy phát sinh ở giai đoạn khách kiểm hóa đơn trước khi thu tiền.",
                                    recommendation = "Mở Báo cáo -> Thống kê Hủy món để kiểm tra lý do hủy từng đơn.",
                                    targetTabCode = "BAO_CAO"
                                )
                            )
                        }
                    }
                }

                // 3B. Món bán dưới giá vốn hoặc quên nhập giá bán (0 đ trên món thường)
                conn.prepare(
                    "SELECT ten_food, don_gia, COALESCE(gia_von, 0), COALESCE(gia_dong, 0) FROM mon_dich_vu"
                ).use { st ->
                    while (st.step()) {
                        val ten = st.getText(0)
                        val giaBan = st.getLong(1)
                        val giaVon = st.getLong(2)
                        val giaDong = st.getLong(3).toInt()
                        if (giaDong == 0 && giaBan <= 0L) {
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "CHUA_CO_GIA_BAN",
                                    category = "Thực đơn & Giá",
                                    severity = AiSeverity.CRITICAL,
                                    title = "Món '$ten' đang có giá bán 0 đ (nhưng chưa bật Giá động)",
                                    detail = "Bán món này sẽ không ghi nhận doanh thu.",
                                    recommendation = "Cập nhật đơn giá bán hoặc tích chọn 'Món giá động' trong Thực đơn.",
                                    targetTabCode = "THUC_DON"
                                )
                            )
                        } else if (giaVon > 0L && giaBan in 1 until giaVon) {
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "BAN_DUOI_GIA_VON",
                                    category = "Thực đơn & Lợi nhuận",
                                    severity = AiSeverity.CRITICAL,
                                    title = "Món '$ten' có giá bán (${formatMoney(giaBan)}) thấp hơn giá vốn (${formatMoney(giaVon)})!",
                                    detail = "Mỗi phần bán ra đang lỗ ${formatMoney(giaVon - giaBan)}.",
                                    recommendation = "Kiểm tra lại giá bán hoặc kiểm tra công thức định lượng nguyên liệu.",
                                    targetTabCode = "THUC_DON"
                                )
                            )
                        }
                    }
                }

                // 3C. Âm tồn kho vật tư / mặt hàng
                if (AppConfig.isShopMode) {
                    conn.prepare("SELECT COUNT(*) FROM mon_dich_vu WHERE COALESCE(quan_ly_ton, 1) != 0 AND sl_ton < -0.001").use { st ->
                        if (st.step() && st.getLong(0) > 0) {
                            val cnt = st.getLong(0)
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "AM_TON_KHO",
                                    category = "Kho Xuất-Nhập-Tồn",
                                    severity = AiSeverity.CRITICAL,
                                    title = "Có $cnt mặt hàng đang bị ÂM tồn kho!",
                                    detail = "Do bán vượt tồn khi chưa kịp lập phiếu nhập hàng.",
                                    recommendation = "Vào Kho XNT lập phiếu nhập bổ sung hoặc kiểm kê lại tồn thực tế.",
                                    targetTabCode = "KHO_VAT_LIEU"
                                )
                            )
                        }
                    }
                } else {
                    conn.prepare("SELECT COUNT(*) FROM vat_tu WHERE COALESCE(ko_sdung, 0) = 0 AND sl_ton < -0.001").use { st ->
                        if (st.step() && st.getLong(0) > 0) {
                            val cnt = st.getLong(0)
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "AM_TON_KHO",
                                    category = "Kho Vật Liệu",
                                    severity = AiSeverity.CRITICAL,
                                    title = "Có $cnt nguyên vật liệu đang bị ÂM tồn kho!",
                                    detail = "Nguyên liệu đã trừ định lượng vượt số lượng nhập trên sổ.",
                                    recommendation = "Nhập bổ sung phiếu đi chợ hoặc kiểm kê lại tồn thực tế trong kho.",
                                    targetTabCode = "KHO_VAT_LIEU"
                                )
                            )
                        }
                    }
                }

                // 3D. Đối soát lịch sử Đi chợ / Nhập kho (theo chuẩn AiPhanTichDiCho: KL >= 1.75x AVG_15, Giá lệch >= 10%, Đổi NCC)
                data class NhapRow(val ten: String, val sl: Double, val dg: Double, val tt: Long, val ncc: String)
                val nhapHistory = mutableMapOf<String, MutableList<NhapRow>>()
                conn.prepare(
                    """
                    SELECT CASE WHEN id_vtu > 0 THEN 'V_' || id_vtu ELSE 'F_' || id_food END AS k,
                           ten_vtu, so_luong, don_gia, thanh_tien, COALESCE(ten_ncc, '')
                    FROM phieu_kho
                    WHERE loai = 'NHAP'
                    ORDER BY created_at DESC, id_phieu DESC
                    """.trimIndent()
                ).use { st ->
                    while (st.step()) {
                        val k = st.getText(0)
                        val list = nhapHistory.getOrPut(k) { mutableListOf() }
                        if (list.size < 16) {
                            val sl = st.getDouble(2)
                            val dg = st.getDouble(3)
                            val tt = st.getLong(4).let { if (it > 0L) it else (sl * dg).roundToLong() }
                            list.add(NhapRow(st.getText(1), sl, dg, tt, st.getText(5).trim()))
                        }
                    }
                }

                nhapHistory.values.forEach { rows ->
                    val latest = rows.firstOrNull() ?: return@forEach
                    val prevList = rows.drop(1)

                    if (latest.dg <= 0.0) {
                        anomalies.add(
                            AiAnomalyItem(
                                code = "NHAP_CHUA_CO_GIA",
                                category = "Đi chợ / Nhập kho",
                                severity = AiSeverity.WARNING,
                                title = "Phiếu nhập '${latest.ten}' gần nhất có đơn giá 0 đ",
                                detail = "Làm sai lệch giá vốn hàng bán và lợi nhuận ròng.",
                                recommendation = "Cập nhật đơn giá vốn cho mặt hàng / nguyên liệu trong Kho.",
                                targetTabCode = "KHO_VAT_LIEU"
                            )
                        )
                    }

                    if (prevList.isNotEmpty()) {
                        val prev = prevList.first()
                        if (prev.dg > 0.0 && latest.dg > 0.0) {
                            val pct = ((latest.dg - prev.dg) * 100.0) / prev.dg
                            if (abs(pct) >= NGUONG_BIEN_DONG_GIA_WARN) {
                                val pctRound = (pct * 10.0).roundToLong() / 10.0
                                anomalies.add(
                                    AiAnomalyItem(
                                        code = "BIEN_DONG_DON_GIA",
                                        category = "Đi chợ / Nhập kho",
                                        severity = if (abs(pct) >= NGUONG_BIEN_DONG_GIA_CRITICAL) AiSeverity.CRITICAL else AiSeverity.WARNING,
                                        title = "Đơn giá nhập '${latest.ten}' biến động ${if (pctRound > 0) "+$pctRound%" else "$pctRound%"}",
                                        detail = "Mới: ${formatMoney(latest.dg.roundToLong())} vs Lần trước: ${formatMoney(prev.dg.roundToLong())}",
                                        recommendation = "Kiểm tra xem nhà cung cấp tăng giá hay nhân viên gõ nhầm quy cách đơn vị tính.",
                                        targetTabCode = "KHO_VAT_LIEU"
                                    )
                                )
                            }
                        }

                        if (prev.ncc.isNotBlank() && latest.ncc.isNotBlank() && !prev.ncc.equals(latest.ncc, ignoreCase = true)) {
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "DOI_NHA_CUNG_CAP",
                                    category = "Đi chợ / NCC",
                                    severity = AiSeverity.INFO,
                                    title = "'${latest.ten}' đổi nguồn nhập từ '${prev.ncc}' sang '${latest.ncc}'",
                                    detail = "Phát hiện thay đổi nhà cung cấp so với lần nhập trước.",
                                    recommendation = "Lưu ý kiểm tra chất lượng nguyên liệu và đơn giá thỏa thuận của NCC mới.",
                                    targetTabCode = "KHO_VAT_LIEU"
                                )
                            )
                        }
                    }

                    if (prevList.size >= 3) {
                        val avgKl = prevList.map { it.sl }.average()
                        val avgTt = prevList.map { it.tt.toDouble() }.average()
                        if (avgKl > 0.0 && latest.sl >= TY_LE_KLUONG_WARN * avgKl) {
                            val ratio = ((latest.sl / avgKl) * 10.0).roundToLong() / 10.0
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "KLUONG_QUA_LON",
                                    category = "Đi chợ / Nhập kho",
                                    severity = if (latest.sl >= TY_LE_KLUONG_CRITICAL * avgKl) AiSeverity.CRITICAL else AiSeverity.WARNING,
                                    title = "Khối lượng nhập '${latest.ten}' tăng vọt gấp ${ratio}x bình quân",
                                    detail = "Lần mới: ${formatSo(latest.sl)} (Trung bình ${prevList.size} lần trước: ${formatSo(avgKl)})",
                                    recommendation = "Kiểm tra xem có gõ thừa số 0 khi lập phiếu nhập kho hay không.",
                                    targetTabCode = "KHO_VAT_LIEU"
                                )
                            )
                        } else if (avgTt > 0.0 && latest.tt >= TY_LE_TIEN_CRITICAL * avgTt) {
                            anomalies.add(
                                AiAnomalyItem(
                                    code = "THANH_TIEN_QUA_LON",
                                    category = "Đi chợ / Nhập kho",
                                    severity = AiSeverity.CRITICAL,
                                    title = "Thành tiền nhập '${latest.ten}' vượt đỉnh (${formatMoney(latest.tt)})",
                                    detail = "Cao hơn 2.2 lần mức trung bình lịch sử (${formatMoney(avgTt.roundToLong())}).",
                                    recommendation = "Đối soát lại hóa đơn mua hàng thực tế với thủ kho.",
                                    targetTabCode = "KHO_VAT_LIEU"
                                )
                            )
                        }
                    }
                }
            }
        }

        if (anomalies.isEmpty()) {
            return AiChatResponse(
                answerMarkdown = """
                    🛡️ **Kết quả AI Kiểm soát Bất thường: AN TOÀN TUYỆT ĐỐI (0 cảnh báo)!**
                    • **Đi chợ & Giá nhập:** Không có mặt hàng nào biến động giá $\ge 10\%$ hay tăng vọt khối lượng bất thường.
                    • **Kho vận & Giá bán:** Không có món bán dưới giá vốn, không bị âm kho.
                    • **Thu ngân & Quỹ ca:** Không phát sinh hủy món bất thường sau Tính tiền, không tồn đọng bàn mở quên đóng.
                """.trimIndent(),
                suggestedFollowUps = listOf("🛒 Hôm nay cần đi chợ mua gì?", "📊 Doanh thu & Lợi nhuận hôm nay?")
            )
        }

        val critCount = anomalies.count { it.severity == AiSeverity.CRITICAL }
        val warnCount = anomalies.count { it.severity == AiSeverity.WARNING }
        val sorted = anomalies.sortedBy { it.severity.ordinal }

        val md = buildString {
            appendLine("🚨 **AI Phát hiện ${anomalies.size} dấu hiệu cần kiểm tra** *(🔴 Nghiêm trọng: $critCount • 🟡 Lưu ý: $warnCount)*:")
            appendLine("")
            sorted.take(10).forEach { a ->
                appendLine("${a.severity.icon} **[${a.category}] ${a.title}**")
                appendLine("   • *Chi tiết:* ${a.detail}")
                appendLine("   • *Khuyến nghị:* ${a.recommendation}")
            }
            if (sorted.size > 10) {
                appendLine("\n*(...và ${sorted.size - 10} lưu ý nhỏ khác)*")
            }
        }

        val topActionTab = sorted.firstOrNull { it.targetTabCode.isNotBlank() }?.targetTabCode
        val quickBtn = when (topActionTab) {
            "BAO_CAO" -> AiQuickAction("NAV_BAO_CAO", "👉 Mở Báo cáo Kiểm tra ngay", "BAO_CAO")
            "KHO_VAT_LIEU" -> AiQuickAction("NAV_KHO", "👉 Mở Tồn Kho kiểm tra", "KHO_VAT_LIEU")
            "NHAN_SU" -> AiQuickAction("NAV_NHAN_SU", "👉 Mở Sổ thu & Bàn giao ca", "NHAN_SU")
            "THUC_DON" -> AiQuickAction("NAV_MENU", "👉 Mở Thực đơn sửa giá", "THUC_DON")
            else -> null
        }

        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOfNotNull(quickBtn),
            anomalies = sorted,
            suggestedFollowUps = listOf("🛒 Hôm nay cần đi chợ mua gì?", "💰 Ghi lương, mặt bằng, điện nước ở đâu?")
        )
    }

    // =========================================================================
    // 4. TRA CỨU NHANH DOANH THU & LỢI NHUẬN HÔM NAY
    // =========================================================================

    private suspend fun buildLiveRevenueSummaryResponse(
        repository: SanRepository?,
        fullQuery: String = ""
    ): AiChatResponse {
        if (!SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG) && !SessionManager.isManagerOrAdmin) {
            return AiChatResponse(
                answerMarkdown = "🔒 Tài khoản hiện tại chưa được cấp quyền xem báo cáo doanh thu / lợi nhuận."
            )
        }
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val is7Days = containsAny(fullQuery, "tuan nay", "7 ngay", "bay ngay")
        val is30Days = containsAny(fullQuery, "thang nay", "30 ngay", "ba muoi ngay")
        val periodLabel = when {
            is7Days -> "7 ngày gần nhất"
            is30Days -> "30 ngày gần nhất"
            else -> "Hôm nay"
        }
        val fromDate = when {
            is7Days -> today.minus(DatePeriod(days = 6))
            is30Days -> today.minus(DatePeriod(days = 29))
            else -> today
        }
        val fromMs = fromDate.atStartOfDayIn(tz).toEpochMilliseconds()

        val kpi = repository?.getKpiReport()
        val detail = repository?.getDoanhThuVaKhuyenMaiReport(fromMs, Long.MAX_VALUE)?.getOrNull()
        val pnl = repository?.getBaoCaoLoiNhuanRong(fromMs, Long.MAX_VALUE)?.getOrNull()

        val paidCount = detail?.soHoaDonDaThu ?: kpi?.soDonDaThu ?: 0
        val paidRevenue = detail?.tongDoanhThuThucThu ?: kpi?.daThuHomNay ?: 0L
        val unpaidCalcCount = detail?.soHoaDonTinhTienChuaThu ?: kpi?.soDonTinhTienChuaThu ?: 0
        val unpaidCalcAmount = detail?.tongTienTinhTienChuaThu ?: kpi?.daTinhTienChuaThu ?: 0L
        val unpaidList = detail?.danhSachHoaDonChuaThu.orEmpty()

        val md = buildString {
            appendLine("📊 **Tra cứu Bán hàng & Doanh thu ($periodLabel):**")
            appendLine("• **Số hóa đơn ĐÃ THU TIỀN:** **$paidCount hóa đơn**")
            appendLine("• **Tổng doanh thu ĐÃ THU TIỀN:** **${formatMoney(paidRevenue)}**")
            if (detail != null && (detail.tienMatThucThu > 0L || detail.chuyenKhoanThucThu > 0L || detail.tongTienDaKhuyenMai > 0L)) {
                appendLine(
                    "   *(Tiền mặt: ${formatMoney(detail.tienMatThucThu)} • Chuyển khoản: ${formatMoney(detail.chuyenKhoanThucThu)}" +
                        (if (detail.tongTienDaKhuyenMai > 0L) " • Đã khuyến mãi: -${formatMoney(detail.tongTienDaKhuyenMai)}" else "") +
                        ")*"
                )
            }
            if (unpaidCalcCount > 0) {
                appendLine("• ⏳ **Hóa đơn ĐÃ TÍNH TIỀN nhưng CHƯA THU TIỀN** *(tách riêng, KHÔNG cộng vào doanh thu)*: **$unpaidCalcCount hóa đơn** = **${formatMoney(unpaidCalcAmount)}**")
                val sampleNames = unpaidList.take(4).joinToString(", ") { "${it.tenBan} (${formatMoney(it.tongTien)})" }
                if (sampleNames.isNotBlank()) {
                    appendLine("   ↳ *Đang chờ thu:* $sampleNames")
                }
            } else {
                appendLine("• ⏳ **Hóa đơn đã Tính tiền chưa thu:** **0 đơn**")
            }
            if (!is7Days && !is30Days && kpi != null && kpi.soDonDangPhucVu > 0) {
                appendLine("• **Bàn/Sân đang mở phục vụ (chưa tính tiền):** **${kpi.soDonDangPhucVu}** *(tạm tính: ${formatMoney(kpi.dangPhucVuChuaTinhTien)})*")
            }
            if (pnl != null) {
                appendLine("• **Giá vốn hàng bán:** **-${formatMoney(pnl.giaVonHangBan)}**")
                appendLine("• **Chi phí vận hành phân bổ (Lương/MB/ĐN):** **-${formatMoney(pnl.tongChiPhiTinhLoiNhuan)}**")
                val sign = if (pnl.loiNhuanRong >= 0L) "+" else ""
                appendLine("• **Lợi nhuận ròng $periodLabel:** **$sign${formatMoney(pnl.loiNhuanRong)}**")
            }
        }
        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOf(AiQuickAction("NAV_BAO_CAO", "👉 Xem Báo cáo Doanh thu & Đơn chưa thu", "BAO_CAO")),
            suggestedFollowUps = listOf("🚨 Kiểm tra bất thường hôm nay", "🛒 Hôm nay cần đi chợ mua gì?")
        )
    }

    // =========================================================================
    // 4b. TRANG WEB TẢI PHẦN MỀM & HƯỚNG DẪN SỬ DỤNG TRÊN ĐIỆN THOẠI (URL THỰC TẾ)
    // =========================================================================

    private fun buildAppDownloadResponse(
        fullNorm: String,
        prefersMobile: Boolean
    ): AiChatResponse {
        AppUpdateService.ensureLoaded()
        val activePlat = AppUpdateService.activePlatform
        val isIosRuntime = activePlat == com.kitsoft.quanlysan.AppDistributionPlatform.IOS
        val winUrl = AppUpdateService.getDownloadWebUrl(com.kitsoft.quanlysan.AppDistributionPlatform.WINDOWS)
        val androidUrl = AppUpdateService.getDownloadWebUrl(com.kitsoft.quanlysan.AppDistributionPlatform.ANDROID)
        val iosUrl = AppUpdateService.getDownloadWebUrl(com.kitsoft.quanlysan.AppDistributionPlatform.IOS)
        val currentUrl = AppUpdateService.getDownloadWebUrl(activePlat)

        if (isIosRuntime) {
            val iosMd = buildString {
                appendLine("🍎 **Sử dụng & Cập nhật Bán Lẹ POS trên iPhone / iPad:**")
                appendLine("• Thiết bị hiện tại: **iOS • v${AppUpdateService.currentVersion}**")
                appendLine("• Bạn luôn có thể kiểm tra và cập nhật phiên bản mới nhất trực tiếp trên **Apple App Store**.")
                append("💡 *Kết nối với Máy tính thu ngân tại quầy:* Bắt cùng mạng Wi-Fi nội bộ tại cửa hàng -> chọn **`Kết nối Máy quầy (Wi-Fi)`** -> nhập IP & Mã PIN từ máy quầy để đồng bộ bán hàng và gọi món theo thời gian thực.")
            }
            return AiChatResponse(
                answerMarkdown = iosMd,
                quickActions = listOf(
                    AiQuickAction("OPEN_DOWNLOAD_IOS", "🍎 Mở trên App Store", ""),
                    AiQuickAction("DIALOG_APP_UPDATE", "🔄 Kiểm tra phiên bản", "")
                ),
                suggestedFollowUps = listOf(
                    "📡 Kết nối với Máy quầy Wi-Fi như thế nào?",
                    "🖨️ Cài máy in hóa đơn Bluetooth như thế nào?",
                    "🧾 Hôm nay bán được bao nhiêu hóa đơn?"
                )
            )
        }

        val asksAndroid = containsAny(fullNorm, "android", "dien thoai android", "may tinh bang", "apk", "ch play", "google play")
        val asksIos = containsAny(fullNorm, "ios", "iphone", "ipad", "apple")
        val asksWindows = containsAny(fullNorm, "windows", "may tinh", "laptop", "pc", "microsoft")

        val md = buildString {
            if (prefersMobile) {
                appendLine("📱 **Sử dụng KitSoft POS trên Điện thoại (Android / iOS):**")
                appendLine("Bạn chọn đúng đường dẫn trang web tương ứng với dòng điện thoại để tải và cài đặt:")
                appendLine("• **Điện thoại Android:** `$androidUrl`")
                appendLine("• **iPhone / iPad (iOS):** `$iosUrl`")
                appendLine()
                append("💡 *Sau khi cài xong trên điện thoại:* Bắt cùng Wi-Fi với Máy tính Quầy -> chọn **`Kết nối Máy quầy (Wi-Fi)`** -> bấm **Quét mã QR** (mở bằng nút **`📱 Bật QR kết nối Điện thoại`** bên dưới) để đồng bộ bán hàng & gọi món ngay!")
            } else {
                appendLine("⬇️ **Trang Web tải phần mềm KitSoft POS theo từng phiên bản:**")
                appendLine("Thiết bị hiện tại: **${activePlat.displayName} • v${AppUpdateService.currentVersion}** (`$currentUrl`)")
                appendLine("• **Phiên bản Windows (Microsoft Store):** `$winUrl`")
                appendLine("• **Phiên bản Android:** `$androidUrl`")
                appendLine("• **Phiên bản iOS (iPhone / iPad):** `$iosUrl`")
                append("👇 Chạm nút tương ứng bên dưới (hoặc bấm trực tiếp vào link màu xanh) để mở đúng trang web tải về!")
            }
        }

        val actions = buildList {
            when {
                asksAndroid -> {
                    add(AiQuickAction("OPEN_DOWNLOAD_ANDROID", "🤖 Mở trang web tải Android", ""))
                    add(AiQuickAction("DIALOG_QR_KET_NOI", "📲 Bật QR kết nối Điện thoại", ""))
                }
                asksIos -> {
                    add(AiQuickAction("OPEN_DOWNLOAD_IOS", "🍎 Mở trang web tải iPhone/iOS", ""))
                    add(AiQuickAction("DIALOG_QR_KET_NOI", "📲 Bật QR kết nối Điện thoại", ""))
                }
                asksWindows -> {
                    add(AiQuickAction("OPEN_DOWNLOAD_WINDOWS", "🪟 Mở trang web tải Windows", ""))
                    add(AiQuickAction("DIALOG_APP_UPDATE", "⚙️ Kiểm tra / Gắn link Store", ""))
                }
                prefersMobile -> {
                    add(AiQuickAction("OPEN_DOWNLOAD_ANDROID", "🤖 Mở trang web tải Android", ""))
                    add(AiQuickAction("OPEN_DOWNLOAD_IOS", "🍎 Mở trang web tải iOS", ""))
                    add(AiQuickAction("DIALOG_QR_KET_NOI", "📲 Bật QR kết nối Điện thoại", ""))
                }
                else -> {
                    add(AiQuickAction("OPEN_DOWNLOAD_CURRENT", "🌐 Mở trang web tải (${activePlat.shortBadge})", ""))
                    if (activePlat != com.kitsoft.quanlysan.AppDistributionPlatform.WINDOWS) {
                        add(AiQuickAction("OPEN_DOWNLOAD_WINDOWS", "🪟 Tải Windows", ""))
                    }
                    if (activePlat != com.kitsoft.quanlysan.AppDistributionPlatform.ANDROID) {
                        add(AiQuickAction("OPEN_DOWNLOAD_ANDROID", "🤖 Tải Android", ""))
                    }
                    if (activePlat != com.kitsoft.quanlysan.AppDistributionPlatform.IOS) {
                        add(AiQuickAction("OPEN_DOWNLOAD_IOS", "🍎 Tải iOS", ""))
                    }
                    add(AiQuickAction("DIALOG_APP_UPDATE", "⚙️ Cấu hình link Store", ""))
                }
            }
        }

        return AiChatResponse(
            answerMarkdown = md,
            quickActions = actions,
            suggestedFollowUps = listOf(
                "📱 Kết nối với điện thoại như thế nào?",
                "⬇️ Tôi muốn tải phần mềm",
                "📱 Tôi muốn sử dụng trên điện thoại",
                "🍽️ Thêm món như thế nào?"
            ).distinct().take(4)
        )
    }

    private fun formatEpochDateDdMmYyyy(epochMs: Long): String {
        val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
        val dd = dt.dayOfMonth.toString().padStart(2, '0')
        val mm = dt.monthNumber.toString().padStart(2, '0')
        return "$dd/$mm/${dt.year}"
    }

    private fun buildCurrentLicenseAndVersionStatusResponse(): AiChatResponse {
        AppUpdateService.ensureLoaded()
        val st = LicenseManager.refreshStatus()
        val appVer = AppUpdateService.currentVersion
        val buildCode = AppUpdateService.currentBuildCode
        val platformName = AppUpdateService.activePlatform.displayName
        val account = LicenseCloudService.currentAccount
        val payload = st.activePayload

        val editionTitle = when {
            st.isPaidActive && st.effectivePlan == LicensePlan.LIFETIME ->
                "👑 **Tài khoản Vĩnh Viễn** *(đã đồng bộ)*"
            st.isPaidActive ->
                "${st.effectivePlan.emoji} **${st.effectivePlan.title}** *(đã đồng bộ)*"
            st.isTrialActive ->
                "🚀 **Gói Trải nghiệm (${LicenseManager.TRIAL_DURATION_DAYS} ngày)**"
            st.isExpiredPaid ->
                "🌱 **Chế độ Cơ bản** *(gói sử dụng trước đây đã hết thời hạn)*"
            else ->
                "🌱 **Chế độ Cơ bản** *(chưa đồng bộ gói mở rộng)*"
        }

        val remainingDaysDetail = when {
            st.isPaidActive && st.effectivePlan == LicensePlan.LIFETIME ->
                "♾️ **Vĩnh viễn (không giới hạn số ngày)** — bán hàng không giới hạn hóa đơn/ngày."
            st.isPaidActive && st.isInGracePeriod -> {
                val expText = payload?.expiresAt?.takeIf { it > 0L }?.let { " *(đã quá hạn ngày ${formatEpochDateDdMmYyyy(it)})*" }.orEmpty()
                "⚠️ **0 ngày chính thức — đang còn ${st.graceDaysRemaining} ngày ân hạn**$expText. Vui lòng đồng bộ tài khoản để không bị giới hạn ${LicenseManager.FREE_MAX_INVOICES_PER_DAY} hóa đơn/ngày."
            }
            st.isPaidActive -> {
                val expText = payload?.expiresAt?.takeIf { it > 0L }?.let { " *(đến ngày **${formatEpochDateDdMmYyyy(it)}**)*" }.orEmpty()
                "⏳ **Còn ${st.daysRemaining} ngày**$expText — bán hàng không giới hạn hóa đơn/ngày."
            }
            st.isTrialActive ->
                "⏳ **Còn ${st.trialDaysRemaining} ngày trải nghiệm** *(trên tổng ${LicenseManager.TRIAL_DURATION_DAYS} ngày)*."
            st.isExpiredPaid -> {
                val oldPlanName = payload?.plan?.let { LicensePlan.fromCode(it).shortTitle } ?: "Mở rộng"
                val expText = payload?.expiresAt?.takeIf { it > 0L }?.let { " từ ngày ${formatEpochDateDdMmYyyy(it)}" }.orEmpty()
                "**0 ngày gói $oldPlanName** *(đã hết hạn$expText)*. Chế độ Cơ bản hiện tại dùng cục bộ **không quảng cáo** với hạn mức **${st.maxPaidInvoicesPerDay} hóa đơn/ngày** *(hôm nay đã lập **${st.todayPaidInvoices}/${st.maxPaidInvoicesPerDay}**, còn **${st.remainingFreeInvoicesToday}** hóa đơn)*."
            }
            else ->
                "**Chưa đồng bộ gói mở rộng** — Chế độ Cơ bản dùng cục bộ **không quảng cáo** với hạn mức **${st.maxPaidInvoicesPerDay} hóa đơn/ngày** *(hôm nay đã lập **${st.todayPaidInvoices}/${st.maxPaidInvoicesPerDay}**, còn **${st.remainingFreeInvoicesToday}** hóa đơn)*."
        }

        val md = buildString {
            appendLine("🔑 **Thông tin Phiên bản & Trạng thái Tài khoản của bạn:**")
            appendLine("• **Phiên bản phần mềm đang dùng:** **Bán Lẹ POS v$appVer** *(Build $buildCode • $platformName)*")
            appendLine("• **Trạng thái gói:** $editionTitle")
            appendLine("• **Thời hạn sử dụng còn lại:** $remainingDaysDetail")
            if (account != null && account.displayIdentifier.isNotBlank()) {
                appendLine("• **Tài khoản đăng nhập:** **${account.displayIdentifier}**")
            }
            if (st.isPaidActive && !payload?.licId.isNullOrBlank()) {
                appendLine("• **Mã chứng chỉ:** `${payload!!.licId}`")
            }
            if (st.isClockTampered) {
                appendLine("• ⛔ **Cảnh báo giờ hệ thống:** ${st.clockTamperReason}")
            }
        }.trim()

        val primaryLicenseLabel = "🔑 Mở Tài khoản & Thiết bị"

        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOf(
                AiQuickAction("DIALOG_LICENSE", primaryLicenseLabel, ""),
                AiQuickAction("DIALOG_APP_UPDATE", "🔄 Kiểm tra cập nhật phiên bản", "")
            ),
            suggestedFollowUps = listOf(
                "🔑 Quyền lợi tài khoản & Kết nối máy con",
                "🧾 Hôm nay bán được bao nhiêu hóa đơn?",
                "💵 Hôm nay bán được bao nhiêu tiền?"
            )
        )
    }

    private fun buildLicenseComparisonResponse(): AiChatResponse {
        val status = LicenseManager.refreshStatus()
        val md = buildString {
            appendLine("📌 **Trạng thái hiện tại của thiết bị:** ${status.summaryBadgeText}")
            appendLine()
            appendLine("✅ **Ứng dụng cam kết 100% không chứa quảng cáo** ở mọi chế độ vận hành.")
            appendLine()
            appendLine("👑 **Tài khoản Cửa hàng đã đồng bộ đầy đủ quyền hạn:**")
            appendLine("• **Không giới hạn hóa đơn/ngày**, vận hành ổn định suốt ca bán hàng đông khách.")
            appendLine("• **Kết nối nhiều thiết bị trong mạng LAN:** Hỗ trợ **Máy tính chủ + các Điện thoại máy con** gọi món & đồng bộ tức thời qua Wi-Fi nội bộ.")
            appendLine("• **Đầy đủ phân hệ nghiệp vụ:** 6 mô hình kinh doanh (*Cafe/Quán ăn, Sân thể thao/Bida, Shop Thời trang, Vựa Trái cây, Máy tính/Linh kiện, Bán lẻ*), Kho Xuất - Nhập - Tồn & định lượng (`KHO_XNT`), Giá vốn & Báo cáo Lợi nhuận ròng (`CHI_PHI_LOI_NHUAN`).")
            appendLine("• Hỗ trợ **3 ngày ân hạn** và **chuyển phiên sử dụng sang thiết bị mới** ngay trong mục *Tài khoản & Thiết bị*.")
            appendLine()
            appendLine("🌱 **Chế độ Cơ bản (khi chưa đồng bộ gói mở rộng):**")
            appendLine("• Hoạt động Offline cục bộ trên 1 thiết bị độc lập, hoàn toàn không quảng cáo.")
            appendLine("• Hạn mức tối đa **${LicenseManager.FREE_MAX_INVOICES_PER_DAY} hóa đơn thanh toán/ngày**.")
        }
        return AiChatResponse(
            answerMarkdown = md,
            quickActions = listOf(
                AiQuickAction("DIALOG_LICENSE", "🔑 Mở Tài khoản & Thiết bị", ""),
                AiQuickAction("NAV_CAI_DAT", "⚙️ Mở Cài đặt Hệ thống", "CAI_DAT")
            ),
            suggestedFollowUps = listOf(
                "🔑 Tài khoản còn bao nhiêu ngày sử dụng?",
                "📱 Tôi đang xài phiên bản gì?",
                "🧾 Hôm nay bán được bao nhiêu hóa đơn?"
            )
        )
    }

    // =========================================================================
    // 5. KẾT NỐI TÙY CHỌN TỚI OLLAMA / AI LOCAL TRÊN MÁY TÍNH CHỦ
    // =========================================================================

    private suspend fun queryLocalOllama(userQuestion: String, repository: SanRepository?): String? {
        AppUpdateService.ensureLoaded()
        val licSt = LicenseManager.refreshStatus()
        val licDaysText = when {
            licSt.isPaidActive && licSt.effectivePlan == LicensePlan.LIFETIME -> "Bản Pro Vĩnh Viễn (không giới hạn ngày)"
            licSt.isPaidActive && licSt.isInGracePeriod -> "${licSt.effectivePlan.title} (đang ân hạn còn ${licSt.graceDaysRemaining} ngày)"
            licSt.isPaidActive -> "${licSt.effectivePlan.title} (còn ${licSt.daysRemaining} ngày)"
            licSt.isTrialActive -> "Dùng thử Pro (còn ${licSt.trialDaysRemaining} ngày)"
            else -> "Phiên bản Miễn phí Free (không giới hạn ngày, hôm nay đã dùng ${licSt.todayPaidInvoices}/${licSt.maxPaidInvoicesPerDay} hóa đơn)"
        }
        val verAndLicCtx = "Phiên bản phần mềm đang dùng: KitSoft POS v${AppUpdateService.currentVersion} (Build ${AppUpdateService.currentBuildCode} - ${AppUpdateService.activePlatform.displayName}), Bản quyền hiện tại: $licDaysText."
        val kpi = repository?.getKpiReport()
        val liveCtx = if (kpi != null) {
            "$verAndLicCtx Doanh thu đã thu hôm nay: ${formatMoney(kpi.daThuHomNay)} (${kpi.soDonDaThu} hóa đơn đã thu)" +
                (if (kpi.soDonTinhTienChuaThu > 0) ", tách riêng ${kpi.soDonTinhTienChuaThu} hóa đơn đã tính tiền nhưng chưa thu tiền (${formatMoney(kpi.daTinhTienChuaThu)}, KHÔNG cộng vào doanh thu)" else "") +
                ", đang phục vụ ${kpi.soDonDangPhucVu} bàn/sân."
        } else verAndLicCtx
        val sysPrompt = PosAiKnowledgeCatalog.buildCompactSystemPrompt(liveCtx)

        val client = HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 2_500
                requestTimeoutMillis = 18_000
                socketTimeoutMillis = 18_000
            }
            expectSuccess = false
        }
        return try {
            val reqJson = buildJsonObject {
                put("model", ollamaModel.ifBlank { "qwen2.5:3b" })
                put("system", sysPrompt)
                put("prompt", userQuestion)
                put("stream", false)
            }
            val resp = client.post("${ollamaBaseUrl.ifBlank { "http://127.0.0.1:11434" }}/api/generate") {
                contentType(ContentType.Application.Json)
                setBody(reqJson.toString())
            }
            if (!resp.status.isSuccess()) return null
            val parsed = json.parseToJsonElement(resp.bodyAsText()).jsonObject
            parsed["response"]?.jsonPrimitive?.content?.trim()
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { client.close() }
        }
    }

    // =========================================================================
    // 0. LỆNH HÀNH ĐỘNG THÔNG MINH: THÊM MÓN TỪ CHATBOT / GIỌNG NÓI
    //    (VD: "thêm món sinh tố mãng cầu", "thêm món sinh tố sabo")
    // =========================================================================

    private data class ParsedAddDishCommand(
        val dishName: String,
        val explicitPrice: Long?
    )

    private data class InferredDishMeta(
        val dviTinh: String,
        val loai: String,
        val matchedExamples: List<String>,
        val fromMenuData: Boolean,
        val duplicateItem: D_FOOD_MON?
    )

    private val addDishQuestionFragments = listOf(
        "nhu the nao", "the nao", "lam sao", "o dau", "ra sao",
        "cach them", "huong dan", "duoc khong", "gia dong", "mon gia dong",
        "mua dum", "thoi gia", "bang giong noi", "qua chatbot"
    )

    private val addDishNonNameExact = setOf(
        "sao", "moi", "nhanh", "khong", "dau", "nao", "gi", "day", "nhi",
        "thuc don", "menu", "vao menu", "vao thuc don", "trong menu", "trong thuc don",
        "gia dong", "tu dong", "bang giong noi", "giong noi", "ban chay"
    )

    private fun normalizePlainVi(text: String): String =
        text.lowercase()
            .removeVietnameseAccents()
            .replace("đ", "d")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun parseAddDishCommand(rawInput: String): ParsedAddDishCommand? {
        val cleanedRaw = rawInput
            .replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("^[^\\p{L}\\p{N}]+"), "")
            .trim()
        if (cleanedRaw.length < 6) return null

        val normWhole = normalizePlainVi(cleanedRaw)
        if (addDishQuestionFragments.any { normWhole.contains(it) }) return null
        if (cleanedRaw.endsWith("?") && containsAny(normWhole, "sao", "dau", "nao", "cach", "gi")) return null

        // Tách theo từng từ giữ nguyên dấu tiếng Việt để cắt chuẩn phần đầu lệnh
        val rawWords = cleanedRaw.split(Regex("\\s+")).filter { it.isNotBlank() }
        val normWords = rawWords.map { normalizePlainVi(it) }
        if (rawWords.size < 3) return null

        // Các tiền tố lịch sự trước lệnh (VD: "cho mình", "hãy", "tôi muốn", "bạn ơi")
        val leadFillers = setOf(
            "cho", "minh", "toi", "em", "anh", "chi", "muon", "can", "hay",
            "giup", "gium", "dum", "vui", "long", "lam", "on", "ban", "oi", "nho", "xin", "hay"
        )
        var idx = 0
        while (idx < normWords.size && normWords[idx] in leadFillers) {
            idx++
        }
        if (idx >= normWords.size) return null

        val verb = normWords[idx]
        if (verb != "them" && verb != "tao" && verb != "nhap") return null
        idx++
        if (idx >= normWords.size) return null

        // Bỏ số đếm "1" / "một" nếu người dùng nói "thêm 1 món sinh tố mãng cầu"
        if (normWords[idx] == "1" || normWords[idx] == "mot") {
            idx++
            if (idx >= normWords.size) return null
        }

        // Xác nhận danh từ chỉ món/sản phẩm sau động từ
        var consumedNoun = false
        val w1 = normWords[idx]
        val w2 = normWords.getOrNull(idx + 1).orEmpty()
        when {
            w1 == "mon" && (w2 == "an" || w2 == "moi") -> {
                idx += 2; consumedNoun = true
            }
            w1 == "mon" -> {
                idx += 1; consumedNoun = true
            }
            (w1 == "do" || w1 == "thuc") && (w2 == "uong" || w2 == "an") -> {
                idx += 2; consumedNoun = true
            }
            (w1 == "san" && w2 == "pham") || (w1 == "mat" && w2 == "hang") || (w1 == "hang" && w2 == "hoa") || (w1 == "dich" && w2 == "vu") -> {
                idx += 2; consumedNoun = true
            }
            w1 == "hang" -> {
                idx += 1; consumedNoun = true
            }
            w1 == "nuoc" && idx + 1 < normWords.size -> {
                // VD: "thêm nước ép cam" -> giữ chữ "nước" làm một phần tên món ("Nước ép cam")
                consumedNoun = true
            }
        }
        if (!consumedNoun || idx >= rawWords.size) return null

        // Bỏ từ "mới" / "tên" / "là" nếu nằm ngay sau "thêm món" (VD: "thêm món mới sinh tố bơ")
        while (idx < normWords.size && normWords[idx] in setOf("moi", "ten", "la", "vao", "thuc", "don", "menu")) {
            // Chỉ bỏ "thuc don" / "menu" nếu đứng sau "vao"
            if (normWords[idx] in setOf("thuc", "don", "menu") && (idx == 0 || normWords[idx - 1] !in setOf("vao", "thuc"))) break
            idx++
        }
        if (idx >= rawWords.size) return null

        var remaining = rawWords.drop(idx).joinToString(" ").trim()
        remaining = remaining.trimEnd('.', ',', '!', '?', ';', ':').trim()

        // Lọc hậu tố giao tiếp ở cuối câu
        val trailingSuffixRegex = Regex(
            "(?i)\\s+(?:vào\\s+(?:thực\\s+đơn|menu|danh\\s+sách)|giúp\\s+mình|giùm\\s+mình|dùm\\s+mình|cho\\s+mình|cho\\s+tôi|nhé|nha|nhá|đi|luôn|ngay|với\\s+ạ|với|ạ|giúp|giùm|dùm)$"
        )
        repeat(3) {
            val next = remaining.replace(trailingSuffixRegex, "").trim()
            if (next != remaining) remaining = next
        }

        // Bắt giá tùy chọn ở cuối câu nếu người dùng đọc luôn giá (VD: "sinh tố mãng cầu 30k", "trà đào giá 25 nghìn", "cà phê 20.000")
        var explicitPrice: Long? = null
        val priceMatch = Regex(
            "(?i)(?:\\s+(?:giá|gia))?\\s+(\\d{1,3}(?:[.,]\\d{3})+|\\d+)\\s*(k|ngàn|nghìn|ngan|nghin|đồng|dong|đ|d)?$"
        ).find(remaining)
        if (priceMatch != null) {
            val rawNum = priceMatch.groupValues[1]
            val unitSuffix = normalizePlainVi(priceMatch.groupValues[2])
            val hasGiaKeyword = normalizePlainVi(priceMatch.value).trimStart().startsWith("gia ")
            val digitsOnly = rawNum.replace(".", "").replace(",", "").toLongOrNull()
            if (digitsOnly != null && digitsOnly > 0L) {
                val resolvedPrice = when {
                    unitSuffix in setOf("k", "ngan", "nghin") -> if (digitsOnly < 1000L) digitsOnly * 1000L else digitsOnly
                    unitSuffix in setOf("d", "dong") -> if (digitsOnly in 1L..999L) digitsOnly * 1000L else digitsOnly
                    hasGiaKeyword -> if (digitsOnly in 1L..999L) digitsOnly * 1000L else digitsOnly
                    digitsOnly >= 1000L -> digitsOnly
                    else -> null // Tránh nhầm tên món có số thứ tự ở cuối
                }
                if (resolvedPrice != null) {
                    val beforePrice = remaining.substring(0, priceMatch.range.first).trim()
                    if (beforePrice.length >= 2) {
                        explicitPrice = resolvedPrice
                        remaining = beforePrice
                    }
                }
            }
        }

        val finalNorm = normalizePlainVi(remaining)
        if (finalNorm.length < 2) return null
        if (finalNorm in addDishNonNameExact) return null
        if (addDishQuestionFragments.any { finalNorm.contains(it) }) return null
        // Tránh kích hoạt nhầm với lệnh hỏi "thêm món ... ở đâu / làm sao"
        val finalTokens = finalNorm.split(" ")
        if (finalTokens.all { it in setOf("moi", "nhanh", "sao", "dau", "nao", "gi", "khong", "duoc", "cach") }) return null

        val prettyName = remaining
            .replace(Regex("\\s+"), " ")
            .trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        return ParsedAddDishCommand(
            dishName = prettyName,
            explicitPrice = explicitPrice
        )
    }

    private fun inferDishMetadataFromMenu(
        dishName: String,
        menuList: List<D_FOOD_MON>,
        isShopMode: Boolean
    ): InferredDishMeta {
        val qNorm = normalizePlainVi(dishName)
        val duplicate = menuList.firstOrNull { normalizePlainVi(it.tenFood) == qNorm }

        val genericAdjectives = setOf(
            "da", "nong", "it", "nhieu", "duong", "sua", "nho", "lon", "vua",
            "size", "dac", "biet", "them", "khong", "co", "tuoi", "lanh", "s", "m", "l", "xl"
        )
        val qRawTokens = qNorm.split(" ").filter { it.isNotBlank() }
        val qMeaningful = qRawTokens.filter { it.length >= 2 && it !in genericAdjectives }
        val qBigrams = (0 until (qRawTokens.size - 1)).map { "${qRawTokens[it]} ${qRawTokens[it + 1]}" }.toSet()
        val qPrefix2 = if (qRawTokens.size >= 2) "${qRawTokens[0]} ${qRawTokens[1]}" else ""
        val qPrefix1 = qRawTokens.firstOrNull().orEmpty()

        val unitScoreByKey = mutableMapOf<String, Double>()
        val unitDisplayByKey = mutableMapOf<String, String>()
        val loaiScoreByKey = mutableMapOf<String, Double>()
        val loaiDisplayByKey = mutableMapOf<String, String>()
        val matchedEvidence = mutableListOf<Pair<String, Double>>()

        val genericSingleHeads = setOf("nuoc", "mon", "do", "banh", "thuc", "hang")

        menuList.forEach { item ->
            val mNorm = normalizePlainVi(item.tenFood)
            if (mNorm.isBlank()) return@forEach
            val mRawTokens = mNorm.split(" ").filter { it.isNotBlank() }
            val mBigrams = (0 until (mRawTokens.size - 1)).map { "${mRawTokens[it]} ${mRawTokens[it + 1]}" }.toSet()
            val mPrefix2 = if (mRawTokens.size >= 2) "${mRawTokens[0]} ${mRawTokens[1]}" else ""
            val mPrefix1 = mRawTokens.firstOrNull().orEmpty()
            val loaiNorm = normalizePlainVi(item.loai)

            var score = 0.0
            if (qPrefix2.isNotEmpty() && qPrefix2 == mPrefix2) {
                // Khớp chính xác 2 từ đầu (VD: "sinh to" == "sinh to", "ca phe" == "ca phe", "tra sua" == "tra sua")
                score += 14.0
            } else if (qPrefix1.length >= 2 && qPrefix1 == mPrefix1 && qPrefix1 !in genericSingleHeads) {
                score += 6.5
            }

            val sharedBigrams = qBigrams.intersect(mBigrams)
            if (sharedBigrams.isNotEmpty()) {
                score += sharedBigrams.size * 9.0
            }

            if (loaiNorm.length >= 3 && qNorm.contains(loaiNorm)) {
                score += 9.0
            }

            val mTokenSet = mRawTokens.toSet()
            val sharedMeaningful = qMeaningful.count { tok -> tok in mTokenSet && tok !in genericSingleHeads }
            score += sharedMeaningful * 2.5

            if (score >= 5.0) {
                val dvt = item.dviTinh.trim()
                if (dvt.isNotBlank()) {
                    val dvtKey = normalizePlainVi(dvt)
                    unitScoreByKey[dvtKey] = (unitScoreByKey[dvtKey] ?: 0.0) + score
                    if (!unitDisplayByKey.containsKey(dvtKey)) {
                        unitDisplayByKey[dvtKey] = dvt.replaceFirstChar { it.uppercase() }
                    }
                }
                val loai = item.loai.trim()
                if (loai.isNotBlank()) {
                    val loaiKey = normalizePlainVi(loai)
                    loaiScoreByKey[loaiKey] = (loaiScoreByKey[loaiKey] ?: 0.0) + score
                    if (!loaiDisplayByKey.containsKey(loaiKey)) {
                        loaiDisplayByKey[loaiKey] = loai
                    }
                }
                matchedEvidence.add(item.tenFood to score)
            }
        }

        val fallback = inferFallbackUnitAndCategory(qNorm, isShopMode)
        val bestUnitKey = unitScoreByKey.maxByOrNull { it.value }?.key
        val bestLoaiKey = loaiScoreByKey.maxByOrNull { it.value }?.key

        val resolvedUnit = bestUnitKey?.let { unitDisplayByKey[it] } ?: fallback.first
        val resolvedLoai = bestLoaiKey?.let { loaiDisplayByKey[it] } ?: fallback.second
        val topExamples = matchedEvidence
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(3)

        return InferredDishMeta(
            dviTinh = resolvedUnit,
            loai = resolvedLoai,
            matchedExamples = topExamples,
            fromMenuData = bestUnitKey != null,
            duplicateItem = duplicate
        )
    }

    private fun inferFallbackUnitAndCategory(qNorm: String, isShopMode: Boolean): Pair<String, String> {
        if (isShopMode) {
            return when {
                containsAny(qNorm, "nuoc suoi", "nuoc khoang", "nuoc tinh khiet", "nuoc dien giai", "chai ") -> "Chai" to "Đồ uống đóng gói"
                containsAny(qNorm, "nuoc ngot", "nuoc tang luc", "nuoc co ga", "tra dong chai", "lon ") -> "Lon" to "Đồ uống đóng gói"
                containsAny(qNorm, "ong cau", "cau long") -> "Ống" to "Phụ kiện tiêu hao"
                containsAny(qNorm, "giay", "tat", "vo ", "dep") -> "Đôi" to "Giày & Trang phục"
                containsAny(qNorm, "ao ", "quan ", "vay ") -> "Áo" to "Giày & Trang phục"
                containsAny(qNorm, "vot ", "cay ") -> "Cây" to "Vợt & Dụng cụ"
                containsAny(qNorm, "tui ", "balo") -> "Cái" to "Túi & Balo"
                containsAny(qNorm, "thue ", "dan luoi", "cang vot") -> "Lần" to "Dịch vụ kỹ thuật"
                else -> "Cái" to "Hàng hóa bán lẻ"
            }
        }
        return when {
            containsAny(
                qNorm,
                "sinh to", "sabo", "sapoche", "mang cau", "tra ", "tra sua", "ca phe", "cafe",
                "bac xiu", "nuoc ep", "ep ", "soda", "yaourt", "sua chua", "matcha", "cacao",
                "socola", "chocolate", "da xay", "smoothie", "chanh", "tac ", "cam vat",
                "dua hau", "rau ma", "sam ", "sua tuoi", "latte", "americano", "espresso",
                "cappuccino", "kem ", "che ", "nuoc mia", "nuoc dua", "ly "
            ) -> "Ly" to "Nước uống / Giải khát"

            containsAny(
                qNorm,
                "nuoc suoi", "nuoc khoang", "nuoc tinh khiet", "nuoc dien giai", "chanh muoi", "chai "
            ) -> "Chai" to "Nước uống / Giải khát"

            containsAny(
                qNorm,
                "nuoc ngot", "nuoc tang luc", "nuoc co ga", "tra dong chai", "o long", "tra xanh", "lon "
            ) -> "Lon" to "Nước uống / Giải khát"

            containsAny(
                qNorm,
                "pho", "bun ", "hu tieu", "mi quang", "banh canh", "chao ", "sup ", "mi cay", "mi tom"
            ) -> "Tô" to "Thức ăn / Đồ ăn nhanh"

            containsAny(qNorm, "banh mi") -> "Ổ" to "Thức ăn / Đồ ăn nhanh"

            containsAny(qNorm, "xao", "chien", "salad", "goi ", "trai cay") -> "Đĩa" to "Thức ăn / Đồ ăn nhanh"

            containsAny(
                qNorm,
                "com ", "xoi ", "ga ran", "khoai tay", "xuc xich", "ca vien", "bo vien",
                "ha cao", "dimsum", "hamburger", "pizza", "sandwich", "banh "
            ) -> "Phần" to "Thức ăn / Đồ ăn nhanh"

            containsAny(
                qNorm,
                "mi goi", "snack", "bim bim", "khan lanh", "khan giay", "hat huong duong", "dau phong"
            ) -> "Gói" to "Thức ăn / Đồ ăn nhanh"

            containsAny(qNorm, "thue vot", "thue giay", "thue san") -> "Lần" to "Dịch vụ thuê sân / Thiết bị"
            containsAny(qNorm, "ong cau", "cau long") -> "Ống" to "Phụ kiện thể thao"

            else -> "Ly" to "Nước uống / Giải khát"
        }
    }

    private fun buildQuickAddDishResponse(
        cmd: ParsedAddDishCommand,
        repository: SanRepository?
    ): AiChatResponse {
        val isShop = AppConfig.isShopMode
        val menuList = repository?.menuList?.value.orEmpty()
        val inferred = inferDishMetadataFromMenu(cmd.dishName, menuList, isShop)

        val openDialogAction = AiQuickAction(
            actionId = "DIALOG_THEM_MON",
            label = "➕ Mở Thêm \"${cmd.dishName}\"",
            targetTabCode = "",
            payload = mapOf(
                "tenFood" to cmd.dishName,
                "dviTinh" to inferred.dviTinh,
                "loai" to inferred.loai,
                "donGia" to (cmd.explicitPrice?.toString() ?: ""),
                "focusPrice" to "true",
                "dvtHint" to if (inferred.fromMenuData && inferred.matchedExamples.isNotEmpty()) {
                    "Gợi ý từ ${inferred.matchedExamples.take(2).joinToString(", ")}"
                } else {
                    "AI gợi ý ĐVT phù hợp"
                }
            )
        )

        val md = buildString {
            appendLine("✨ **Đã chuẩn bị hộp thoại Thêm món mới:**")
            appendLine("• **Tên món:** **${cmd.dishName}**")
            appendLine("• **ĐVT đề xuất:** **${inferred.dviTinh}** • **Nhóm:** ${inferred.loai}")
            if (inferred.fromMenuData && inferred.matchedExamples.isNotEmpty()) {
                appendLine("• **Cơ sở dữ liệu thực đơn:** Khớp nhóm tương tự (*${inferred.matchedExamples.joinToString(", ")}*) đang dùng ĐVT **${inferred.dviTinh}**.")
            }
            if (cmd.explicitPrice != null) {
                appendLine("• **Đơn giá đã điền:** **${formatMoney(cmd.explicitPrice)}**")
            } else {
                appendLine("• 🎯 Đã tự động **đưa con trỏ vào ô Đơn giá** để bạn nhập giá và bấm Lưu ngay!")
            }
            inferred.duplicateItem?.let { dup ->
                append("\n⚠️ *Lưu ý: Thực đơn hiện đã có món **${dup.tenFood}** (${formatMoney(dup.donGia)} / ${dup.dviTinh}). Bạn vẫn có thể lưu nếu muốn thêm biến thể khác.*")
            }
        }

        return AiChatResponse(
            answerMarkdown = md.trim(),
            quickActions = listOf(openDialogAction),
            autoAction = openDialogAction,
            suggestedFollowUps = listOf(
                "🎙️ Thêm món sinh tố sabo",
                "🎙️ Thêm món trà đào cam sả",
                "🧾 Hôm nay bán được bao nhiêu hóa đơn?"
            )
        )
    }

    private fun containsAny(text: String, vararg phrases: String): Boolean =
        phrases.any { text.contains(it) }
}
