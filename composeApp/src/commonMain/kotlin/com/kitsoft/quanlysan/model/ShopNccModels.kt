package com.kitsoft.quanlysan.model

import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable

/**
 * ===================================================================================
 *  MÔ HÌNH SHOP BÁN LẺ MỞ RỘNG: NHÀ CUNG CẤP (NCC) & CÔNG NỢ, PHIẾU NHẬP NHIỀU DÒNG,
 *  BẢO HÀNH & HẠN SỬ DỤNG (Tham khảo TabNhaCungCap / ThemNhaCungCapDialog /
 *  QuanLyCongNoDiChoView của QuanLyHocSinh_Vaadin, đơn giản hóa cho SQLite POS)
 * ===================================================================================
 */

/** Hình thức thanh toán với nhà cung cấp (giống Vaadin: CHUYỂN KHOẢN / TIỀN MẶT / CÔNG NỢ GỐI ĐẦU) */
enum class HinhThucTtNcc(val code: String, val label: String, val icon: String, val colorHex: Long) {
    CHUYEN_KHOAN("CHUYEN_KHOAN", "Chuyển khoản", "🏦", 0xFF047857),
    TIEN_MAT("TIEN_MAT", "Tiền mặt", "💵", 0xFFB45309),
    CONG_NO("CONG_NO", "Công nợ gối đầu", "📒", 0xFF4338CA);

    companion object {
        fun fromCode(code: String): HinhThucTtNcc =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: CHUYEN_KHOAN
    }
}

/**
 * Danh bạ Nhà cung cấp / Đối tác cung ứng (D_VTU_NCC bên Vaadin)
 * Các trường tongNhap / daTra / soPhieuNhap / soMatHang được tính động từ phiếu nhập & phiếu chi.
 */
@Serializable
data class D_NHA_CUNG_CAP(
    val idNcc: Long = 0,
    val maNcc: String = "",
    val tenNcc: String = "",
    val dienThoai: String = "",
    val nguoiLienHe: String = "",
    val diaChi: String = "",
    val hinhThucTt: String = HinhThucTtNcc.CHUYEN_KHOAN.code,
    val hanThanhToan: String = "Cuối tháng",
    val ghiChu: String = "",
    val isPin: Int = 0,
    val koSdung: Int = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    // ----- Tổng hợp động -----
    val soPhieuNhap: Int = 0,
    val soMatHang: Int = 0,
    val tongNhap: Long = 0,
    val daTra: Long = 0,
    val lanNhapCuoi: String = ""
) {
    val conNo: Long get() = (tongNhap - daTra).coerceAtLeast(0L)
    val traDu: Boolean get() = tongNhap > 0L && conNo <= 0L
    val hinhThuc: HinhThucTtNcc get() = HinhThucTtNcc.fromCode(hinhThucTt)
    val dangDung: Boolean get() = koSdung == 0
}

/** Phiếu chi trả nợ / thanh toán cho nhà cung cấp (KT_THANHTOAN bên Vaadin, cho phép trả một phần) */
@Serializable
data class D_PHIEU_CHI_NCC(
    val idPhieuChi: Long = 0,
    val soPhieu: String = "",
    val idNcc: Long = 0,
    val tenNcc: String = "",
    val soTien: Long = 0,
    val hinhThuc: String = "TIEN_MAT", // TIEN_MAT | CHUYEN_KHOAN
    val soChungTuNhap: String = "",
    val noiDung: String = "",
    val nguoiTao: String = "",
    val ngay: String = "",
    val createdAt: Long = 0
)

/** Một dòng hàng trong Phiếu nhập Shop (idFood = 0 nghĩa là tạo mới mặt hàng ngay khi nhập) */
@Serializable
data class PhieuNhapShopLine(
    val idFood: Long = 0,
    val monMoi: D_FOOD_MON? = null,
    val soLuong: Double = 0.0,
    val donGiaNhap: Long = 0,
    val giaBanMoi: Long = 0,
    val hanSuDung: String = "", // yyyy-MM-dd, rỗng nếu không quản lý hạn
    val soLo: String = ""
) {
    val thanhTien: Long get() = kotlin.math.round(soLuong * donGiaNhap).toLong()
}

@Serializable
data class PhieuNhapShopRequest(
    val lines: List<PhieuNhapShopLine> = emptyList(),
    val idNcc: Long = 0,
    val soChungTu: String = "",
    val ghiChu: String = "",
    val soTienTraNgay: Long = 0,
    val hinhThucTra: String = "TIEN_MAT",
    val actorUsername: String = "",
    val actorName: String = ""
)

@Serializable
data class PhieuNhapShopResult(
    val soChungTu: String = "",
    val soDong: Int = 0,
    val soMatHangMoi: Int = 0,
    val tongTien: Long = 0,
    val daTra: Long = 0,
    val tenNcc: String = ""
) {
    val conNo: Long get() = (tongTien - daTra).coerceAtLeast(0L)
}

/** Lô hàng có hạn sử dụng còn tồn (theo dõi FEFO: hết hạn trước - xuất trước) */
@Serializable
data class ShopLoHsdRow(
    val idPhieu: Long = 0,
    val idFood: Long = 0,
    val tenFood: String = "",
    val dviTinh: String = "",
    val soLo: String = "",
    val hanSuDung: String = "",
    val slNhap: Double = 0.0,
    val slConLai: Double = 0.0,
    val donGiaNhap: Double = 0.0,
    val ngayNhap: String = "",
    val tenNcc: String = "",
    val soChungTu: String = ""
) {
    val soNgayConLai: Int get() = soNgayDenHan(hanSuDung) ?: Int.MAX_VALUE
    val daHetHan: Boolean get() = soNgayConLai < 0
    val sapHetHan: Boolean get() = soNgayConLai in 0..30
    val giaTriConLai: Long get() = kotlin.math.round(slConLai * donGiaNhap).toLong()
}

/** Dòng tra cứu bảo hành từ hóa đơn đã bán */
@Serializable
data class ShopBaoHanhRow(
    val idHdct: Long = 0,
    val idHdon: Long = 0,
    val idFood: Long = 0,
    val tenFood: String = "",
    val soLuong: Double = 0.0,
    val donGia: Long = 0,
    val tenKhach: String = "",
    val sdt: String = "",
    val tenBan: String = "",
    val paidAt: Long = 0,
    val baoHanhThang: Int = 0,
    val ghiChu: String = ""
) {
    val ngayBan: String get() = formatNgayVn(epochToIsoDate(paidAt))
    val hetHanIso: String get() = congThangIso(epochToIsoDate(paidAt), baoHanhThang)
    val hetHanVn: String get() = formatNgayVn(hetHanIso)
    val soNgayConLai: Int get() = soNgayDenHan(hetHanIso) ?: -1
    val conBaoHanh: Boolean get() = soNgayConLai >= 0
}

/** Các mức chọn nhanh thời hạn bảo hành (tháng). 0 = Không bảo hành */
val BAO_HANH_PRESETS = listOf(0, 1, 3, 6, 12, 18, 24, 36)

fun labelBaoHanh(thang: Int): String = when {
    thang <= 0 -> "Không BH"
    thang % 12 == 0 -> "${thang / 12} năm"
    else -> "$thang tháng"
}

/** Các mức chọn nhanh hạn sử dụng tính từ hôm nay (tháng) */
val HSD_QUICK_MONTHS = listOf(1, 3, 6, 12, 24)

// ------------------------------ TIỆN ÍCH NGÀY THÁNG ------------------------------

fun todayIsoDate(): String =
    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()

fun epochToIsoDate(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault()).date.toString()
}

fun parseIsoDateOrNull(iso: String): LocalDate? = runCatching { LocalDate.parse(iso.trim()) }.getOrNull()

/** Cộng thêm số tháng vào ngày ISO (yyyy-MM-dd) */
fun congThangIso(iso: String, months: Int): String {
    val d = parseIsoDateOrNull(iso) ?: return ""
    if (months <= 0) return d.toString()
    return d.plus(DatePeriod(months = months)).toString()
}

/** Số ngày từ hôm nay tới ngày ISO (âm nếu đã qua). null nếu ngày không hợp lệ/rỗng */
fun soNgayDenHan(iso: String): Int? {
    val target = parseIsoDateOrNull(iso) ?: return null
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    return today.daysUntil(target)
}

/** yyyy-MM-dd -> dd/MM/yyyy */
fun formatNgayVn(iso: String): String {
    val d = parseIsoDateOrNull(iso) ?: return iso
    return "${d.dayOfMonth.toString().padStart(2, '0')}/${d.monthNumber.toString().padStart(2, '0')}/${d.year}"
}

/** Chấp nhận dd/MM/yyyy, d/M/yyyy, dd-MM-yyyy hoặc yyyy-MM-dd -> yyyy-MM-dd (null nếu sai) */
fun parseNgayVnToIso(input: String): String? {
    val s = input.trim()
    if (s.isBlank()) return null
    parseIsoDateOrNull(s)?.let { return it.toString() }
    val parts = s.split('/', '-', '.').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts.size != 3) return null
    val d = parts[0].toIntOrNull() ?: return null
    val m = parts[1].toIntOrNull() ?: return null
    var y = parts[2].toIntOrNull() ?: return null
    if (y < 100) y += 2000
    return runCatching { LocalDate(y, m, d).toString() }.getOrNull()
}
