package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.utils.StringUtils
import kotlin.math.abs

/**
 * Trình dựng dữ liệu hóa đơn ESC/POS (K58 - 32 cột & K80 - 48 cột) và HTML in hệ thống thuần Kotlin Multiplatform.
 * Dùng chung cho iOS (CoreBluetooth BLE & AirPrint/PDF) và các nền tảng KMP không phụ thuộc thư viện JVM.
 */
object CommonEscPosBuilder {

    const val COLUMNS_K58 = 32
    const val COLUMNS_K80 = 48

    fun formatMoneyDots(amount: Long): String {
        val negative = amount < 0L
        val digits = abs(amount).toString()
        val sb = StringBuilder()
        var count = 0
        for (i in digits.length - 1 downTo 0) {
            sb.append(digits[i])
            count++
            if (count == 3 && i > 0) {
                sb.append('.')
                count = 0
            }
        }
        if (negative) sb.append('-')
        return sb.reverse().toString()
    }

    /**
     * Chuẩn hóa văn bản về ASCII an toàn (32..126) để máy in nhiệt mini không bao giờ bị lỗi font '?'
     */
    fun cleanAscii(text: String): String {
        val noAccents = StringUtils.removeVietnameseAccents(text.trim())
            .replace("₫", "d")
            .replace("đ", "d")
            .replace("Đ", "D")
            .replace('–', '-')
            .replace('—', '-')
            .replace('“', '"')
            .replace('”', '"')
            .replace('‘', '\'')
            .replace('’', '\'')
            .replace("…", "...")
            .replace("•", "-")

        val sb = StringBuilder(noAccents.length)
        for (c in noAccents) {
            val code = c.code
            if (code in 32..126 || c == '\n' || c == '\r' || c == '\t') {
                sb.append(c)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString()
    }

    fun wrapText(text: String, maxLen: Int = COLUMNS_K58): List<String> {
        val lines = mutableListOf<String>()
        val paragraphs = text.split("\n")
        for (paragraph in paragraphs) {
            val trimmed = paragraph.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.length <= maxLen) {
                lines.add(trimmed)
                continue
            }
            val words = trimmed.split(Regex("\\s+"))
            var currentLine = StringBuilder()
            for (word in words) {
                if (word.length > maxLen) {
                    if (currentLine.isNotEmpty()) {
                        lines.add(currentLine.toString())
                        currentLine = StringBuilder()
                    }
                    var start = 0
                    while (start < word.length) {
                        val end = (start + maxLen).coerceAtMost(word.length)
                        lines.add(word.substring(start, end))
                        start = end
                    }
                    continue
                }
                if (currentLine.isEmpty()) {
                    currentLine.append(word)
                } else if (currentLine.length + 1 + word.length <= maxLen) {
                    currentLine.append(" ").append(word)
                } else {
                    lines.add(currentLine.toString())
                    currentLine = StringBuilder(word)
                }
            }
            if (currentLine.isNotEmpty()) {
                lines.add(currentLine.toString())
            }
        }
        return lines
    }

    private fun twoColumn(left: String, right: String, width: Int): String {
        val l = left.trim()
        val r = right.trim()
        val spaceNeeded = width - l.length - r.length
        return if (spaceNeeded >= 1) {
            l + " ".repeat(spaceNeeded) + r
        } else {
            val maxL = width - r.length - 1
            if (maxL > 4) {
                l.take(maxL) + " " + r
            } else {
                l + "\r\n" + " ".repeat((width - r.length).coerceAtLeast(0)) + r
            }
        }
    }

    private class ByteBuffer {
        private var buf = ByteArray(1024)
        var size: Int = 0
            private set

        fun write(bytes: ByteArray) {
            ensureCapacity(size + bytes.size)
            bytes.copyInto(buf, destinationOffset = size)
            size += bytes.size
        }

        fun write(vararg bytes: Int) {
            ensureCapacity(size + bytes.size)
            for (b in bytes) {
                buf[size++] = b.toByte()
            }
        }

        private fun ensureCapacity(minCap: Int) {
            if (minCap <= buf.size) return
            var nextCap = buf.size * 2
            if (nextCap < minCap) nextCap = minCap + 256
            buf = buf.copyOf(nextCap)
        }

        fun toByteArray(): ByteArray = buf.copyOf(size)
    }

    private fun encodeAscii(text: String): ByteArray {
        val out = ByteArray(text.length)
        for (i in text.indices) {
            val code = text[i].code
            out[i] = if (code in 0..127) code.toByte() else '?'.code.toByte()
        }
        return out
    }

    fun buildReceiptTextBytes(
        receipt: ReceiptData,
        withAccents: Boolean = false,
        columns: Int = COLUMNS_K58
    ): ByteArray {
        val colCount = columns.coerceIn(32, 48)
        val nameColMax = (colCount - 14).coerceAtLeast(18)
        val out = ByteBuffer()

        // 1. ESC @ (Khởi tạo máy in) + ESC 2 (Khoảng cách dòng chuẩn)
        out.write(0x1B, 0x40)
        out.write(0x1B, 0x32)

        if (withAccents) {
            out.write(0x1C, 0x26)
            out.write(0x1B, 0x74, 0xFF)
        } else {
            out.write(0x1B, 0x74, 0x00)
        }

        fun formatText(raw: String): String = if (withAccents) raw.trim() else cleanAscii(raw)

        fun writeLine(text: String = "") {
            val processed = if (withAccents) text else cleanAscii(text)
            val bytes = if (withAccents) processed.encodeToByteArray() else encodeAscii(processed)
            out.write(bytes)
            out.write(0x0D, 0x0A)
        }

        fun writeDashes() = writeLine("-".repeat(colCount))
        fun writeEquals() = writeLine("=".repeat(colCount))

        val unitMoney = if (withAccents) "đ" else "d"
        val labelSoHd = if (withAccents) "Số HĐ:" else "So HD:"
        val labelSan = if (withAccents) "Đơn / Bàn:" else "Don / Ban:"
        val labelKhach = if (withAccents) "Khách hàng:" else "Khach hang:"
        val labelSdt = if (withAccents) "SĐT khách:" else "SDT khach:"
        val labelGioVao = if (withAccents) "Giờ vào:" else "Gio vao:"
        val labelGioRa = if (withAccents) "Giờ ra:" else "Gio ra:"
        val labelThoiLuong = if (withAccents) "Thời lượng:" else "Thoi luong:"
        val labelHeaderDichVu = if (withAccents) "TÊN HÀNG / MÓN" else "TEN HANG / MON"
        val labelHeaderSlTien = if (withAccents) "SL    T.TIỀN" else "SL    T.TIEN"
        val labelTienGio = if (withAccents) "Tiền giờ:" else "Tien gio:"
        val labelTienDichVu = if (withAccents) "Cộng tiền hàng:" else "Cong tien hang:"
        val labelTongCong = if (withAccents) "TỔNG CỘNG:" else "TONG CONG:"
        val labelHinhThuc = if (withAccents) "Hình thức TT:" else "Hinh thuc TT:"

        // Header cửa hàng: Căn giữa, cao x2, in đậm
        out.write(0x1B, 0x61, 0x01)
        out.write(0x1D, 0x21, 0x01)
        out.write(0x1B, 0x45, 0x01)
        for (line in wrapText(formatText(receipt.tenQuan.uppercase()), colCount)) {
            writeLine(line)
        }
        out.write(0x1D, 0x21, 0x00)
        out.write(0x1B, 0x45, 0x00)

        if (receipt.diaChi.isNotBlank()) {
            for (line in wrapText(formatText(receipt.diaChi), colCount)) {
                writeLine(line)
            }
        }
        if (receipt.sdtHotline.isNotBlank()) {
            writeLine("Hotline: ${cleanAscii(receipt.sdtHotline)}")
        }

        writeEquals()

        // Tiêu đề phiếu
        out.write(0x1B, 0x45, 0x01)
        for (line in wrapText(formatText(receipt.tieuDe.uppercase()), colCount)) {
            writeLine(line)
        }
        val statusStamp = if (receipt.daThuTien) {
            if (withAccents) "*** ĐÃ THU TIỀN ***" else "*** DA THU TIEN ***"
        } else {
            if (withAccents) "[ TẠM TÍNH - CHƯA THU ]" else "[ TAM TINH - CHUA THU ]"
        }
        writeLine(statusStamp)
        out.write(0x1B, 0x45, 0x00)

        if (receipt.ngayIn.isNotBlank()) {
            writeLine(cleanAscii(receipt.ngayIn))
        }

        writeDashes()

        // Thông tin đơn / khách hàng (căn trái)
        out.write(0x1B, 0x61, 0x00)
        if (receipt.soHoaDonText.isNotBlank()) {
            writeLine(twoColumn(labelSoHd, cleanAscii(receipt.soHoaDonText), colCount))
        } else if (receipt.tenSan.isNotBlank()) {
            writeLine(twoColumn(labelSan, formatText(receipt.tenSan), colCount))
        }
        if (receipt.tenKhach.isNotBlank()) {
            writeLine(twoColumn(labelKhach, formatText(receipt.tenKhach), colCount))
        }
        if (receipt.sdtKhach.isNotBlank()) {
            writeLine(twoColumn(labelSdt, cleanAscii(receipt.sdtKhach), colCount))
        }
        if (receipt.diaChiKhach.isNotBlank()) {
            val addrPrefix = if (withAccents) "Đ/c: " else "D/c: "
            for (line in wrapText(addrPrefix + formatText(receipt.diaChiKhach), colCount)) {
                writeLine(line)
            }
        }
        if (receipt.gioVao.isNotBlank()) {
            writeLine(twoColumn(labelGioVao, cleanAscii(receipt.gioVao), colCount))
        }
        if (receipt.gioRa.isNotBlank()) {
            writeLine(twoColumn(labelGioRa, cleanAscii(receipt.gioRa), colCount))
        }
        if (receipt.thoiLuongChoi.isNotBlank()) {
            val tienGioStr = if (receipt.tienGio > 0) "${formatMoneyDots(receipt.tienGio)} $unitMoney" else ""
            writeLine(twoColumn("$labelThoiLuong ${cleanAscii(receipt.thoiLuongChoi)}", tienGioStr, colCount))
        }

        // Bảng mặt hàng
        if (receipt.items.isNotEmpty()) {
            writeDashes()
            writeLine(twoColumn(labelHeaderDichVu, labelHeaderSlTien, colCount))
            writeDashes()

            for (item in receipt.items) {
                val ten = formatText(item.tenFood)
                val slRaw = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
                val ttStr = formatMoneyDots(item.thanhTien)
                val rightPart = slRaw.padStart(4) + " " + ttStr.padStart(9)

                if (ten.length <= nameColMax) {
                    writeLine(ten.padEnd(colCount - rightPart.length) + rightPart)
                } else {
                    val wrappedNames = wrapText(ten, colCount)
                    for (i in 0 until wrappedNames.size - 1) {
                        writeLine(wrappedNames[i])
                    }
                    val lastName = wrappedNames.last()
                    if (lastName.length <= nameColMax) {
                        writeLine(lastName.padEnd(colCount - rightPart.length) + rightPart)
                    } else {
                        writeLine(lastName)
                        writeLine(" ".repeat((colCount - rightPart.length).coerceAtLeast(1)) + rightPart)
                    }
                }
            }
        }

        writeDashes()

        if (receipt.tienGio > 0) {
            writeLine(twoColumn(labelTienGio, "${formatMoneyDots(receipt.tienGio)} $unitMoney", colCount))
        }
        if (receipt.tongTienMon > 0 && (receipt.tienGio > 0 || receipt.giamGia > 0)) {
            writeLine(twoColumn(labelTienDichVu, "${formatMoneyDots(receipt.tongTienMon)} $unitMoney", colCount))
        }
        if (receipt.giamGia > 0) {
            val labelGiam = if (withAccents) "Khuyến mãi:" else "Khuyen mai:"
            writeLine(twoColumn(labelGiam, "-${formatMoneyDots(receipt.giamGia)} $unitMoney", colCount))
        }

        // Tổng cộng in đậm
        out.write(0x1B, 0x45, 0x01)
        writeLine(twoColumn(labelTongCong, "${formatMoneyDots(receipt.tongCong)} $unitMoney", colCount))
        if (receipt.daTamThu > 0L && !receipt.daThuTien) {
            val labelTamThu = if (withAccents) "Đã tạm thu:" else "Da tam thu:"
            val labelConLai = if (withAccents) "CÒN PHẢI THU:" else "CON PHAI THU:"
            writeLine(twoColumn(labelTamThu, "-${formatMoneyDots(receipt.daTamThu)} $unitMoney", colCount))
            writeLine(twoColumn(labelConLai, "${formatMoneyDots(receipt.conPhaiThu)} $unitMoney", colCount))
        }
        out.write(0x1B, 0x45, 0x00)

        if (receipt.hinhThucThanhToan.isNotBlank()) {
            writeLine(twoColumn(labelHinhThuc, formatText(receipt.hinhThucThanhToan), colCount))
        }
        if (receipt.thuNgan.isNotBlank()) {
            val labelTn = if (withAccents) "Thu ngân:" else "Thu ngan:"
            writeLine(twoColumn(labelTn, formatText(receipt.thuNgan), colCount))
        }

        writeEquals()

        // Chân trang căn giữa
        out.write(0x1B, 0x61, 0x01)
        val hasLoiChao = receipt.loiChao.isNotBlank()
        val hasGhiChu = receipt.ghiChu.isNotBlank()
        if (hasLoiChao) {
            for (line in wrapText(formatText(receipt.loiChao), colCount)) {
                writeLine(line)
            }
        }
        if (hasLoiChao && hasGhiChu) {
            writeLine("")
        }
        if (hasGhiChu) {
            for (line in wrapText(formatText(receipt.ghiChu), colCount)) {
                writeLine(line)
            }
        }

        // Đẩy giấy 4 dòng + lệnh cắt giấy tự động (nếu máy in K80 có dao cắt, máy K58 sẽ bỏ qua an toàn)
        out.write(0x1B, 0x64, 0x04)
        if (colCount >= COLUMNS_K80) {
            out.write(0x1D, 0x56, 0x42, 0x00)
        }

        return out.toByteArray()
    }

    fun buildQuickTestBytes(deviceName: String, address: String, withAccents: Boolean = false): ByteArray {
        val out = ByteBuffer()
        out.write(0x1B, 0x40)
        out.write(0x1B, 0x32)
        if (withAccents) {
            out.write(0x1C, 0x26)
            out.write(0x1B, 0x74, 0xFF)
        } else {
            out.write(0x1B, 0x74, 0x00)
        }

        fun writeLine(text: String = "") {
            val processed = if (withAccents) text else cleanAscii(text)
            val bytes = if (withAccents) processed.encodeToByteArray() else encodeAscii(processed)
            out.write(bytes)
            out.write(0x0D, 0x0A)
        }

        out.write(0x1B, 0x61, 0x01)
        out.write(0x1D, 0x21, 0x01)
        out.write(0x1B, 0x45, 0x01)
        writeLine(if (withAccents) "KIỂM TRA MÁY IN POS" else "KIEM TRA MAY IN POS")
        out.write(0x1D, 0x21, 0x00)
        out.write(0x1B, 0x45, 0x00)
        writeLine("=".repeat(COLUMNS_K58))

        out.write(0x1B, 0x61, 0x00)
        writeLine(if (withAccents) "Máy in: $deviceName" else "May in: ${cleanAscii(deviceName)}")
        writeLine("ID: ${cleanAscii(address.takeLast(12))}")
        writeLine(if (withAccents) "Trạng thái: KẾT NỐI TỐT!" else "Trang thai: KET NOI TOT!")
        writeLine("-".repeat(COLUMNS_K58))

        out.write(0x1B, 0x61, 0x01)
        writeLine(if (withAccents) "Đã lưu làm máy in mặc định!" else "Da luu lam may in mac dinh!")
        writeLine("=".repeat(COLUMNS_K58))
        out.write(0x1B, 0x64, 0x04)

        return out.toByteArray()
    }

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    /**
     * Dựng trang in HTML chuẩn xác cho trình in AirPrint / Xuất PDF gốc của iOS (`UIMarkupTextPrintFormatter`).
     */
    fun buildReceiptHtml(receipt: ReceiptData, format: InvoicePaperFormat): String {
        val maxWidthCss = when (format) {
            InvoicePaperFormat.POS_58 -> "260px"
            InvoicePaperFormat.POS_80 -> "340px"
            InvoicePaperFormat.A5 -> "520px"
            InvoicePaperFormat.A4 -> "700px"
        }
        val rowsHtml = buildString {
            receipt.items.forEachIndexed { idx, item ->
                val sl = escapeHtml(item.soLuongDisplay.ifBlank { item.soLuong.toString() })
                val dvt = escapeHtml(item.dviTinh)
                val dg = formatMoneyDots(item.donGia)
                val tt = formatMoneyDots(item.thanhTien)
                append("<tr>")
                if (!format.isThermalRoll) {
                    append("<td style='text-align:center;padding:5px 4px;border:1px solid #334155;'>${idx + 1}</td>")
                }
                append("<td style='padding:5px 6px;border:1px solid #334155;'>${escapeHtml(item.tenFood)}</td>")
                if (!format.isThermalRoll) {
                    append("<td style='text-align:center;padding:5px 4px;border:1px solid #334155;'>$dvt</td>")
                }
                append("<td style='text-align:center;padding:5px 4px;border:1px solid #334155;'>$sl</td>")
                if (!format.isThermalRoll) {
                    append("<td style='text-align:right;padding:5px 6px;border:1px solid #334155;'>$dg</td>")
                }
                append("<td style='text-align:right;padding:5px 6px;border:1px solid #334155;font-weight:bold;'>$tt</td>")
                append("</tr>")
            }
        }

        return buildString {
            append("<html><head><meta charset='utf-8'/></head>")
            append("<body style='font-family:-apple-system,Helvetica,Arial,sans-serif;color:#111827;font-size:12px;'>")
            append("<div style='max-width:$maxWidthCss;margin:0 auto;'>")
            append("<div style='text-align:center;'>")
            append("<div style='font-size:16px;font-weight:800;'>${escapeHtml(receipt.tenQuan)}</div>")
            if (receipt.diaChi.isNotBlank()) {
                append("<div style='font-size:11px;color:#334155;'>${escapeHtml(receipt.diaChi)}</div>")
            }
            if (receipt.sdtHotline.isNotBlank()) {
                append("<div style='font-size:11px;color:#334155;'>ĐT: ${escapeHtml(receipt.sdtHotline)}</div>")
            }
            append("<hr style='border:0;border-top:1px solid #334155;margin:8px 0;'/>")
            append("<div style='font-size:15px;font-weight:800;'>${escapeHtml(receipt.tieuDe)}</div>")
            if (receipt.soHoaDonText.isNotBlank() || receipt.ngayIn.isNotBlank()) {
                append("<div style='font-size:11px;margin-top:2px;'>")
                if (receipt.soHoaDonText.isNotBlank()) append("Số HĐ: <b>${escapeHtml(receipt.soHoaDonText)}</b> ")
                if (receipt.ngayIn.isNotBlank()) append("• Ngày: ${escapeHtml(receipt.ngayIn)}")
                append("</div>")
            }
            append("</div>")

            append("<div style='margin:8px 0;font-size:11.5px;'>")
            if (receipt.tenKhach.isNotBlank()) {
                append("<div>Khách hàng: <b>${escapeHtml(receipt.tenKhach)}</b></div>")
            }
            if (receipt.sdtKhach.isNotBlank()) {
                append("<div>SĐT: ${escapeHtml(receipt.sdtKhach)}</div>")
            }
            if (receipt.diaChiKhach.isNotBlank()) {
                append("<div>Địa chỉ: ${escapeHtml(receipt.diaChiKhach)}</div>")
            }
            append("</div>")

            append("<table style='width:100%;border-collapse:collapse;font-size:11.5px;'>")
            append("<thead><tr style='background:#F1F5F9;'>")
            if (!format.isThermalRoll) {
                append("<th style='padding:6px 4px;border:1px solid #334155;'>TT</th>")
            }
            append("<th style='text-align:left;padding:6px;border:1px solid #334155;'>Tên hàng</th>")
            if (!format.isThermalRoll) {
                append("<th style='padding:6px 4px;border:1px solid #334155;'>ĐVT</th>")
            }
            append("<th style='padding:6px 4px;border:1px solid #334155;'>SL</th>")
            if (!format.isThermalRoll) {
                append("<th style='text-align:right;padding:6px;border:1px solid #334155;'>Đơn giá</th>")
            }
            append("<th style='text-align:right;padding:6px;border:1px solid #334155;'>Thành tiền</th>")
            append("</tr></thead>")
            append("<tbody>$rowsHtml</tbody>")
            append("</table>")

            append("<div style='margin-top:10px;text-align:right;font-size:13.5px;font-weight:800;'>")
            append("TỔNG CỘNG: ${formatMoneyDots(receipt.tongCong)} đ")
            append("</div>")
            if (receipt.soTienBangChu.isNotBlank()) {
                append("<div style='margin-top:4px;font-size:11px;font-style:italic;'>Số tiền bằng chữ: ${escapeHtml(receipt.soTienBangChu)}</div>")
            }
            if (receipt.loiChao.isNotBlank() || receipt.ghiChu.isNotBlank()) {
                append("<hr style='border:0;border-top:1px dashed #94A3B8;margin:10px 0;'/>")
                append("<div style='text-align:center;font-size:11px;color:#475569;'>")
                if (receipt.loiChao.isNotBlank()) append("<div>${escapeHtml(receipt.loiChao)}</div>")
                if (receipt.ghiChu.isNotBlank()) append("<div>${escapeHtml(receipt.ghiChu)}</div>")
                append("</div>")
            }
            append("</div></body></html>")
        }
    }
}
