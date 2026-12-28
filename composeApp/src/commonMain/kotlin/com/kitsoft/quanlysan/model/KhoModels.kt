package com.kitsoft.quanlysan.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

/**
 * Nguyên vật liệu / Hàng hóa trong kho (mô hình vật tư POS)
 * - donGia: Đơn giá vốn theo ĐVT nhỏ nhất dùng trong công thức (gram, ml, cái, quả...)
 * - slTon: Số lượng tồn kho hiện tại
 * - slToiThieu: Ngưỡng cảnh báo sắp hết hàng
 */
@Serializable
data class D_VATTU(
    val idVtu: Long = 0,
    val maVtu: String = "",
    val tenVtu: String = "",
    val dviTinh: String = "",
    val donGia: Double = 0.0,
    val slTon: Double = 0.0,
    val slToiThieu: Double = 0.0,
    val tenNhom: String = "",
    val tenNcc: String = "",
    val ghiChu: String = "",
    val koSdung: Int = 0,
    val soMonDung: Int = 0,
    val hinhAnh: String = ""
) {
    val dangDung: Boolean get() = koSdung == 0
    val hetHang: Boolean get() = slTon <= 0.0
    val sapHet: Boolean get() = !hetHang && slToiThieu > 0.0 && slTon <= slToiThieu
    val giaTriTon: Double get() = if (slTon > 0) slTon * donGia else 0.0
}

/**
 * Thành phần định lượng của món (tham khảo D_FOOD_THANHPHAN_MON - chỉ dùng 1 định lượng chính DLUONG_C3)
 */
@Serializable
data class D_FOOD_THANHPHAN_MON(
    val idTpm: Long = 0,
    val idFood: Long = 0,
    val idVtu: Long = 0,
    val tenVtu: String = "",
    val dviTinh: String = "",
    val donGia: Double = 0.0,
    val dinhLuong: Double = 0.0,
    val slTon: Double = 0.0
) {
    val thanhTien: Double get() = donGia * dinhLuong
}

/**
 * Phiếu nhập / xuất / kiểm kê / trừ kho bán hàng
 */
@Serializable
data class D_PHIEU_KHO(
    val idPhieu: Long = 0,
    val idVtu: Long = 0,
    val tenVtu: String = "",
    val dviTinh: String = "",
    val loai: String = "NHAP",
    val soLuong: Double = 0.0,
    val donGia: Double = 0.0,
    val thanhTien: Long = 0,
    val tonSau: Double = 0.0,
    val soChungTu: String = "",
    val ghiChu: String = "",
    val nguoiTao: String = "",
    val ngay: String = "",
    val createdAt: Long = 0,
    val idHdon: Long = 0,
    val idFood: Long = 0,
    val giaBanMoi: Long = 0,
    val idNcc: Long = 0,
    val tenNcc: String = "",
    val hanSuDung: String = "",
    val soLo: String = "",
    val slConLai: Double = 0.0
) {
    val loaiPhieu: LoaiPhieuKho get() = LoaiPhieuKho.fromCode(loai)
}

/**
 * Dòng thống kê Xuất - Nhập - Tồn trực tiếp theo mặt hàng dành cho mô hình Shop (không dùng định lượng)
 */
@Serializable
data class ShopXntRow(
    val idFood: Long = 0,
    val maFood: String = "",
    val tenFood: String = "",
    val dviTinh: String = "",
    val loai: String = "",
    val tenNcc: String = "",
    val giaNhap: Long = 0,
    val giaBan: Long = 0,
    val tonDauKy: Double = 0.0,
    val slNhap: Double = 0.0,
    val tienNhap: Long = 0,
    val slXuatBan: Double = 0.0,
    val slBanHoaDon: Double = 0.0,
    val isTheoDoiDinhLuong: Boolean = false,
    val doanhThuBan: Long = 0,
    val giaVonHangBan: Long = 0,
    val slDieuChinhHuy: Double = 0.0,
    val slXuatKhac: Double = 0.0,
    val slKiemKe: Double = 0.0,
    val tonCuoiKy: Double = 0.0,
    val slToiThieu: Double = 0.0,
    val quanLyTon: Int = 1
) {
    val laiGop: Long get() = doanhThuBan - giaVonHangBan
    val giaTriTonCuoi: Long get() = if (tonCuoiKy > 0.0) round(tonCuoiKy * giaNhap).toLong() else 0L
    val hetHang: Boolean get() = quanLyTon != 0 && tonCuoiKy <= 0.0
    val sapHet: Boolean get() = quanLyTon != 0 && tonCuoiKy > 0.0 && slToiThieu > 0.0 && tonCuoiKy <= slToiThieu
}

/** Các mức chọn nhanh % lợi nhuận để tính Giá bán từ Giá nhập */
val SHOP_MARKUP_PRESETS = listOf(5, 10, 15, 20, 25, 30, 50, 100)

/** Tính giá bán từ giá nhập và % cộng thêm (làm tròn chẵn 100đ khi >= 1,000đ) */
fun calcGiaBanTuGiaNhap(giaNhap: Double, phanTramCongThem: Int): Long {
    if (giaNhap <= 0.0) return 0L
    val raw = giaNhap * (1.0 + phanTramCongThem / 100.0)
    return if (raw >= 1000.0) {
        (round(raw / 100.0) * 100.0).toLong()
    } else {
        round(raw).toLong()
    }
}

@Serializable
data class DinhLuongSummary(
    val idFood: Long = 0,
    val soThanhPhan: Int = 0,
    val giaVon: Long = 0
)

enum class LoaiPhieuKho(val code: String, val label: String, val icon: String, val colorHex: Long) {
    DAU_KY("DAU_KY", "Tồn đầu kỳ", "🗂️", 0xFF64748B),
    NHAP("NHAP", "Nhập kho", "📥", 0xFF059669),
    XUAT_HUY("XUAT_HUY", "Xuất hủy / hao hụt", "🗑️", 0xFFDC2626),
    XUAT_NOI_BO("XUAT_NOI_BO", "Xuất dùng nội bộ", "🏠", 0xFF0284C7),
    XUAT_TRA_NCC("XUAT_TRA_NCC", "Xuất trả NCC", "↩️", 0xFFD97706),
    KIEM_KE("KIEM_KE", "Kiểm kê điều chỉnh", "📋", 0xFF7C3AED),
    BAN_HANG("BAN_HANG", "Trừ kho bán hàng", "🧾", 0xFF2563EB),
    HOAN_DON("HOAN_DON", "Hoàn kho hủy đơn", "🔄", 0xFF0D9488);

    val canCancelManually: Boolean
        get() = this != BAN_HANG && this != HOAN_DON

    companion object {
        fun fromCode(code: String): LoaiPhieuKho = entries.firstOrNull { it.code == code } ?: NHAP
    }
}

/** Nhóm các ĐVT đếm theo đơn vị nguyên (bước tăng 1) */
fun isDonViDem(dvt: String): Boolean {
    val d = dvt.trim().lowercase()
    return d in setOf("cái", "chai", "lon", "gói", "quả", "trái", "hộp", "ống", "túi", "phần", "lốc", "thùng", "bịch", "cây", "con")
}

fun groupThousands(n: Long): String {
    val neg = n < 0
    val s = abs(n).toString()
    val sb = StringBuilder()
    var count = 0
    for (i in s.length - 1 downTo 0) {
        sb.append(s[i])
        count++
        if (count % 3 == 0 && i > 0) sb.append(',')
    }
    return (if (neg) "-" else "") + sb.reverse().toString()
}

/** Định dạng số lượng / định lượng: tối đa 2 chữ số thập phân, bỏ số 0 thừa */
fun formatSo(v: Double): String {
    val r = round(v * 100.0) / 100.0
    if (r == floor(r)) return groupThousands(r.toLong())
    val absR = abs(r)
    val whole = floor(absR).toLong()
    val frac = round((absR - whole) * 100.0).toInt().coerceIn(0, 99)
    val fracStr = frac.toString().padStart(2, '0').trimEnd('0')
    return (if (r < 0) "-" else "") + groupThousands(whole) + "." + fracStr
}

fun formatTien(v: Double): String = groupThousands(round(v).toLong()) + " đ"

/** Đơn giá nhỏ lẻ (vd 2.5 đ/gram) hiển thị cả phần thập phân */
fun formatDonGiaVt(v: Double): String =
    if (v != floor(v) && abs(v) < 1000.0) formatSo(v) + " đ" else formatTien(v)

/** Chuyển chuỗi nhập (cho phép dấu phẩy thập phân) sang Double */
fun String.toSoDouble(): Double? = trim().replace(",", ".").toDoubleOrNull()

/** Lọc ký tự nhập số thập phân dương */
fun filterDecimalInput(raw: String): String {
    val sb = StringBuilder()
    var hasDot = false
    raw.forEach { ch ->
        when {
            ch.isDigit() -> sb.append(ch)
            (ch == '.' || ch == ',') && !hasDot -> {
                hasDot = true
                sb.append('.')
            }
        }
    }
    return sb.toString()
}
