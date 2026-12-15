package com.kitsoft.quanlysan.printer

import kotlinx.serialization.Serializable

/**
 * Các khổ hóa đơn thương mại phổ biến nhất tại cửa hàng, quán ăn, cafe, shop & đại lý
 */
enum class InvoicePaperFormat(
    val code: String,
    val shortLabel: String,
    val badgeLabel: String,
    val fullTitle: String,
    val subtitle: String,
    val isThermalRoll: Boolean,
    val thermalColumns: Int,
    val thermalDotsWidth: Int
) {
    A4(
        code = "A4",
        shortLabel = "A4",
        badgeLabel = "Khổ A4",
        fullTitle = "Hóa đơn A4 (210 × 297mm)",
        subtitle = "Mẫu bảng chuẩn cho công ty, đại lý, cửa hàng",
        isThermalRoll = false,
        thermalColumns = 0,
        thermalDotsWidth = 0
    ),
    A5(
        code = "A5",
        shortLabel = "A5",
        badgeLabel = "Khổ A5",
        fullTitle = "Hóa đơn A5 (148 × 210mm)",
        subtitle = "Nửa trang A4 gọn đẹp cho shop & bán lẻ",
        isThermalRoll = false,
        thermalColumns = 0,
        thermalDotsWidth = 0
    ),
    POS_80(
        code = "POS_80",
        shortLabel = "POS 80",
        badgeLabel = "POS 80mm",
        fullTitle = "Máy in nhiệt POS 80mm (K80)",
        subtitle = "Bill cuộn nhiệt quầy thu ngân 80mm (48 ký tự)",
        isThermalRoll = true,
        thermalColumns = 48,
        thermalDotsWidth = 576
    ),
    POS_58(
        code = "POS_58",
        shortLabel = "POS 58",
        badgeLabel = "POS 58mm",
        fullTitle = "Máy in nhiệt POS 58mm (K58)",
        subtitle = "Bill cuộn nhiệt mini / cầm tay 58mm (32 ký tự)",
        isThermalRoll = true,
        thermalColumns = 32,
        thermalDotsWidth = 384
    );

    companion object {
        fun fromCode(raw: String?): InvoicePaperFormat {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.code == upper } ?: A4
        }
    }
}

/**
 * Mục món / dịch vụ trong phiếu in hóa đơn
 */
@Serializable
data class ReceiptItem(
    val tenFood: String,
    val dviTinh: String = "",
    val soLuong: Int = 1,
    val donGia: Long = 0L,
    val thanhTien: Long = 0L,
    val soLuongDisplay: String = ""
)

/**
 * Toàn bộ dữ liệu phiếu in hóa đơn / phiếu tạm tính cho máy in nhiệt POS 58, POS 80 và mẫu Hóa đơn bảng A4/A5
 */
@Serializable
data class ReceiptData(
    val tieuDe: String = "PHIẾU THANH TOÁN",
    val tenQuan: String = "CLB SÂN THỂ THAO",
    val diaChi: String = "",
    val sdtHotline: String = "",
    val tenSan: String = "",
    val tenKhach: String = "Khách chơi",
    val sdtKhach: String = "",
    val diaChiKhach: String = "",
    val idHdon: Long = 0L,
    val soHoaDonText: String = "",
    val ngayIn: String = "",
    val gioVao: String = "",
    val gioRa: String = "",
    val thoiLuongChoi: String = "",
    val tienGio: Long = 0L,
    val items: List<ReceiptItem> = emptyList(),
    val tongTienMon: Long = 0L,
    val giamGia: Long = 0L,
    val tenKhuyenMai: String = "",
    val tongCong: Long = 0L,
    val soTienBangChu: String = "",
    val daTamThu: Long = 0L,
    val conPhaiThu: Long = 0L,
    val thuNgan: String = "",
    val hinhThucThanhToan: String = "Tiền mặt",
    val daThuTien: Boolean = false,
    val ghiChu: String = "Wifi: SanTheThao - Pass: 88888888",
    val loiChao: String = "Cảm ơn Quý khách & Hẹn gặp lại!",
    val logoPath: String = "",
    val isTabularInvoiceLayout: Boolean = false,
    val paperFormatCode: String = "A4"
)

/**
 * Thông tin thiết bị máy in Bluetooth / hệ thống
 */
data class BluetoothPrinter(
    val name: String,
    val address: String,
    val isConnected: Boolean = false
)
