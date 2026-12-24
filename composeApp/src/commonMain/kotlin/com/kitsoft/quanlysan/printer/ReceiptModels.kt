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
        private val POS80_NAME_REGEX = Regex("""(^|[^0-9])(k?80|pos[-_ ]?80|xp[-_ ]?80|rp[-_ ]?80|tp[-_ ]?80|tm[-_ ]?t?8[128]|t82|t88|m80|80mm)([^0-9]|$)""")
        private val POS58_NAME_REGEX = Regex("""(^|[^0-9])(k?58|pos[-_ ]?58|xp[-_ ]?58|pt[-_ ]?210|mtp[-_ ]?2|58mm)([^0-9]|$)""")

        fun fromCode(raw: String?): InvoicePaperFormat {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.code == upper } ?: A4
        }

        /**
         * Nhận diện khổ giấy phù hợp từ tên máy in (VD: XP-80C, POS-80, TM-T82 -> POS_80; POS-58, PT-210 -> POS_58)
         */
        fun suggestFromPrinterName(printerName: String?): InvoicePaperFormat? {
            val lower = printerName?.trim()?.lowercase().orEmpty()
            if (lower.isEmpty()) return null
            val has80 = POS80_NAME_REGEX.containsMatchIn(lower)
            val has58 = POS58_NAME_REGEX.containsMatchIn(lower)
            return when {
                has80 && !has58 -> POS_80
                has58 && !has80 -> POS_58
                else -> null
            }
        }
    }
}

/**
 * Mẫu bố cục phiếu in hóa đơn mà người dùng có thể chọn trong Cấu hình máy in & Hộp thoại In:
 * - POS_BILL: Mẫu phiếu nhiệt POS gọn (Tên hàng, Đ.giá, [CK nếu >0%], SL, TT)
 * - INVOICE_TABLE: Mẫu Hóa đơn bảng có khung viền (Logo, STT, Tên hàng, ĐVT, SL, Đơn giá, Thành tiền, Bằng chữ) — tự thu gọn khi in POS 80 / POS 58
 */
enum class ReceiptTemplateStyle(
    val code: String,
    val shortLabel: String,
    val subtitle: String
) {
    POS_BILL(
        code = "POS_BILL",
        shortLabel = "Mẫu POS (Phiếu nhiệt)",
        subtitle = "Gọn nhẹ cho cuộn nhiệt 80mm / 58mm, canh 2 bên rõ ràng"
    ),
    INVOICE_TABLE(
        code = "INVOICE_TABLE",
        shortLabel = "Mẫu Hóa đơn (Bảng)",
        subtitle = "Khung bảng STT/ĐVT/Đ.giá/Thành tiền + Tiền bằng chữ (tự thu gọn vừa POS 80)"
    );

    companion object {
        fun fromCode(raw: String?): ReceiptTemplateStyle {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.code == upper } ?: POS_BILL
        }
    }
}

/**
 * Đích nhận lệnh in khi thao tác trên Máy con (ServerType.MAY_QUAY):
 * - HOST_SERVER: Gửi dữ liệu phiếu qua Wi-Fi để Máy chủ quầy tự động in ra máy in của quầy
 * - LOCAL_BLUETOOTH: Chủ động in trực tiếp trên điện thoại / máy con qua máy in nhiệt Bluetooth
 */
enum class ClientPrintTarget(
    val code: String,
    val shortLabel: String
) {
    HOST_SERVER(
        code = "HOST_SERVER",
        shortLabel = "🖥️ In trên Máy chủ"
    ),
    LOCAL_BLUETOOTH(
        code = "LOCAL_BLUETOOTH",
        shortLabel = "📱 In Bluetooth máy này"
    );

    companion object {
        fun fromCode(raw: String?): ClientPrintTarget {
            val upper = raw?.trim()?.uppercase().orEmpty()
            return entries.firstOrNull { it.code == upper } ?: HOST_SERVER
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
    val soLuongDisplay: String = "",
    val chietKhauPercent: Int = 0
)

/**
 * Toàn bộ dữ liệu phiếu in hóa đơn / phiếu tạm tính cho máy in nhiệt POS 58, POS 80 và mẫu Hóa đơn bảng A4/A5
 */
@Serializable
data class ReceiptData(
    val tieuDe: String = "HOÁ ĐƠN THANH TOÁN",
    val tenQuan: String = "CLB SÂN THỂ THAO",
    val diaChi: String = "",
    val sdtHotline: String = "",
    val tenSan: String = "",
    val tenKhach: String = "Khách lẻ",
    val sdtKhach: String = "",
    val diaChiKhach: String = "",
    val idBan: Long = 0L,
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
    val tienKhachDua: Long = 0L,
    val tienThua: Long = 0L,
    val soTienBangChu: String = "",
    val daTamThu: Long = 0L,
    val conPhaiThu: Long = 0L,
    val thuNgan: String = "",
    val hinhThucThanhToan: String = "Tiền mặt",
    val daThuTien: Boolean = false,
    val ghiChu: String = "",
    val loiChao: String = "Cám Ơn Quý Khách!",
    val logoPath: String = "",
    val isTabularInvoiceLayout: Boolean = false,
    val paperFormatCode: String = "A4",
    val lienText: String = "",
    val sttIn: Int = 0,
    val maThietBi: String = ""
)

/**
 * Bộ hàm chuẩn hóa định dạng hóa đơn POS 58 / POS 80 dạng bảng gọn gàng, liền mạch
 * (dùng chung cho Preview UI, in nhiệt Canvas Bitmap, ESC/POS văn bản, PDF và Chia sẻ ảnh Bill).
 */
object ReceiptFormatHelper {

    fun formatComma(amount: Long): String {
        val negative = amount < 0L
        val digits = kotlin.math.abs(amount).toString()
        val sb = StringBuilder(digits.length + digits.length / 3 + 1)
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            sb.append(digits[i])
            count++
            if (count == 3 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        if (negative) sb.append('-')
        return sb.reverse().toString()
    }

    fun shopAddressLine(diaChi: String): String {
        val raw = diaChi.trim()
        if (raw.isEmpty()) return ""
        val lower = raw.lowercase()
        return if (lower.startsWith("đc:") || lower.startsWith("dc:") || lower.startsWith("địa chỉ:")) {
            raw
        } else {
            "ĐC: $raw"
        }
    }

    fun shopPhoneLine(sdt: String): String {
        val raw = sdt.trim()
        if (raw.isEmpty()) return ""
        val lower = raw.lowercase()
        return if (lower.startsWith("sđt:") || lower.startsWith("sdt:") || lower.startsWith("đt:") || lower.startsWith("hotline:")) {
            raw
        } else {
            "SĐT: $raw"
        }
    }

    fun resolvedTitle(receipt: ReceiptData): String {
        val raw = receipt.tieuDe.trim()
        return when {
            !receipt.daThuTien -> if (raw.contains("TẠM TÍNH", ignoreCase = true)) raw.uppercase() else "PHIẾU TẠM TÍNH"
            raw.isBlank() || raw.equals("PHIẾU THANH TOÁN", ignoreCase = true) -> "HOÁ ĐƠN THANH TOÁN"
            else -> raw.uppercase()
        }
    }

    fun resolvedLienText(receipt: ReceiptData): String {
        val raw = receipt.lienText.trim()
        if (raw.isNotEmpty()) return raw
        return if (receipt.sttIn > 1) "Liên ${receipt.sttIn}" else ""
    }

    fun extractDateOnly(ngayIn: String): String {
        val trimmed = ngayIn.trim()
        if (trimmed.isEmpty()) return ""
        val dateMatch = Regex("""\b(\d{1,2}[/-]\d{1,2}[/-]\d{2,4})\b""").find(trimmed)
        return dateMatch?.groupValues?.get(1) ?: trimmed
    }

    private fun extractCompactDateTag(ngayIn: String): String {
        val dateOnly = extractDateOnly(ngayIn)
        val parts = dateOnly.split('/', '-')
        if (parts.size != 3) return ""
        val dd = parts[0].padStart(2, '0').takeLast(2)
        val mm = parts[1].padStart(2, '0').takeLast(2)
        val yy = parts[2].takeLast(2).padStart(2, '0')
        return if (dd.all { it.isDigit() } && mm.all { it.isDigit() } && yy.all { it.isDigit() }) {
            "$dd$mm$yy"
        } else ""
    }

    fun resolvedInvoiceNumber(receipt: ReceiptData): String {
        val dateTag = extractCompactDateTag(receipt.ngayIn)
        val custom = receipt.soHoaDonText.trim()
        if (custom.isNotEmpty()) {
            return if (custom.all { it.isDigit() }) {
                val seq = custom.padStart(4, '0')
                if (dateTag.isNotEmpty()) "HD$dateTag-$seq" else "HD$seq"
            } else {
                custom
            }
        }
        if (receipt.idHdon > 0L) {
            val seq = (receipt.idHdon % 10000L).toString().padStart(4, '0')
            return if (dateTag.isNotEmpty()) "HD$dateTag-$seq" else "HD$seq"
        }
        return ""
    }

    /**
     * Trả về tên Bàn / Sân nếu thực sự là vị trí bàn/sân (loại bỏ các nhãn trùng lặp như "Khách vãng lai", "Khách lẻ", "HĐ 0001").
     */
    fun resolvedTableName(receipt: ReceiptData): String {
        val raw = receipt.tenSan.trim()
        if (raw.isEmpty()) return ""
        if (raw.startsWith("HĐ ", ignoreCase = true) || raw.startsWith("HD ", ignoreCase = true)) return ""
        val ignoredWalkIn = setOf("khách vãng lai", "khach vang lai", "khách lẻ", "khach le", "khách chơi", "mang về", "đơn lẻ")
        if (raw.lowercase() in ignoredWalkIn) return ""
        return raw
    }

    fun resolvedCustomerDisplay(receipt: ReceiptData): String {
        val rawName = receipt.tenKhach.trim()
        val table = resolvedTableName(receipt)
        val normalizedName = when {
            rawName.isEmpty() -> "Khách lẻ"
            rawName.equals("Khách chơi", ignoreCase = true) || rawName.equals("Khách vãng lai", ignoreCase = true) -> "Khách lẻ"
            table.isNotEmpty() && rawName.equals(table, ignoreCase = true) -> "Khách lẻ"
            else -> rawName
        }
        val phone = receipt.sdtKhach.trim()
        return if (phone.isNotEmpty() && !normalizedName.contains(phone)) {
            "$normalizedName ($phone)"
        } else {
            normalizedName
        }
    }

    fun itemUnitPrice(item: ReceiptItem): Long {
        if (item.donGia > 0L) return item.donGia
        return if (item.soLuong > 0) item.thanhTien / item.soLuong else item.thanhTien
    }

    fun itemQuantityText(item: ReceiptItem): String {
        return item.soLuongDisplay.trim().ifBlank { item.soLuong.toString() }
    }

    /** Chỉ hiển thị cột CK trên hóa đơn khi có ít nhất 1 món có chiết khấu > 0% */
    fun hasItemDiscountColumn(receipt: ReceiptData): Boolean {
        return receipt.items.any { it.chietKhauPercent > 0 }
    }

    fun resolvedSubtotal(receipt: ReceiptData): Long {
        val itemsSum = if (receipt.tongTienMon > 0L) receipt.tongTienMon else receipt.items.sumOf { it.thanhTien }
        return itemsSum + receipt.tienGio.coerceAtLeast(0L)
    }

    fun resolvedCustomerPaid(receipt: ReceiptData): Long {
        if (!receipt.daThuTien) return receipt.daTamThu.coerceAtLeast(0L)
        return if (receipt.tienKhachDua > 0L) receipt.tienKhachDua else receipt.tongCong
    }

    fun resolvedChangeAmount(receipt: ReceiptData): Long {
        if (!receipt.daThuTien) return 0L
        return when {
            receipt.tienKhachDua > receipt.tongCong -> receipt.tienKhachDua - receipt.tongCong
            receipt.tienThua > 0L -> receipt.tienThua
            else -> 0L
        }
    }
}

/**
 * Thông tin thiết bị máy in Bluetooth / hệ thống
 */
data class BluetoothPrinter(
    val name: String,
    val address: String,
    val isConnected: Boolean = false
)
