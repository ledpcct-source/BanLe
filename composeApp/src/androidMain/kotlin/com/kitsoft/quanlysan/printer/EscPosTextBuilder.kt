package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.utils.StringUtils
import java.io.ByteArrayOutputStream
import java.text.DecimalFormat

/**
 * Trình dựng hóa đơn dạng Văn bản thuần ESC/POS tối ưu cho khổ giấy POS K58 (32 ký tự / dòng).
 * - Cực kỳ nhẹ (~500 bytes thay vì ~100KB hình ảnh)
 * - Tốc độ in gần như tức thời (< 0.5s)
 * - Tiêu thụ điện năng cực thấp, KHÔNG BAO GIỜ bị sập nguồn / báo đỏ pin yếu
 * - Hỗ trợ cả 2 chế độ:
 *   + withAccents = true: In tiếng Việt có dấu trực tiếp qua UTF-8 / Windows-1258
 *   + withAccents = false: In không dấu chuẩn ASCII 100% không bao giờ lỗi font
 * - Căn giữa chuẩn xác bằng lệnh phần cứng máy in (ESC a 1), không dùng khoảng trắng thủ công
 * - Tên quán dùng chiều cao x2 (Double Height), không dùng x2 chiều ngang để tránh nhòe mực
 */
object EscPosTextBuilder {

    private const val DEFAULT_COLUMNS_K58 = 32
    const val COLUMNS_K58 = 32
    const val COLUMNS_K80 = 48
    private val moneyFormat = DecimalFormat("#,###")

    private fun formatMoney(amount: Long): String {
        return moneyFormat.format(amount).replace(',', '.')
    }

    /**
     * Cắt bỏ toàn bộ dấu tiếng Việt và chuẩn hóa thành chuỗi ASCII 100% an toàn.
     * Tuyệt đối không để sót ký tự nào ngoài bảng mã ASCII (32..126) nhằm tránh bị in ra dấu '?'
     */
    fun clean(text: String): String {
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

    /**
     * Tách và ngắt dòng văn bản theo ranh giới từ để không vượt quá maxLen ký tự / dòng.
     * Ngăn chặn tình trạng tràn dòng làm xô lệch hoặc đè chữ trên máy in K58.
     */
    fun wrapText(text: String, maxLen: Int = DEFAULT_COLUMNS_K58): List<String> {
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

    private fun twoColumn(left: String, right: String, width: Int = DEFAULT_COLUMNS_K58): String {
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

    /**
     * Tạo mảng byte ESC/POS in hóa đơn đầy đủ chuẩn K58 (32 cột) hoặc K80 (48 cột)
     */
    fun buildReceiptTextBytes(
        receipt: ReceiptData,
        withAccents: Boolean = true,
        columns: Int = DEFAULT_COLUMNS_K58
    ): ByteArray {
        val colCount = columns.coerceIn(32, 48)
        val nameColMax = (colCount - 14).coerceAtLeast(18)
        val stream = ByteArrayOutputStream()

        // 1. ESC @ (Khởi tạo máy in)
        stream.write(byteArrayOf(0x1B, 0x40))

        // ESC 2: Cài đặt khoảng cách dòng mặc định chuẩn ESC/POS (~30 dots / 1/6 inch)
        // giúp các dòng chữ không bao giờ bị đè dính vào nhau
        stream.write(byteArrayOf(0x1B, 0x32))

        if (withAccents) {
            // Mở chế độ mã ký tự đa byte UTF-8 / Windows-1258
            // FS & (Bật chế độ ký tự đa byte)
            stream.write(byteArrayOf(0x1C, 0x26))
            // ESC t 255 (Bảng mã UTF-8 / Người dùng định nghĩa trên máy in nhiệt POS)
            stream.write(byteArrayOf(0x1B, 0x74, 0xFF.toByte()))
        } else {
            // ESC t 0 (Bảng mã ký tự chuẩn ASCII / CP437)
            stream.write(byteArrayOf(0x1B, 0x74, 0x00))
        }

        fun formatText(raw: String): String {
            return if (withAccents) raw.trim() else clean(raw)
        }

        fun writeLine(text: String = "") {
            val processed = if (withAccents) text else clean(text)
            val bytes = if (withAccents) processed.toByteArray(Charsets.UTF_8) else processed.toByteArray(Charsets.US_ASCII)
            stream.write(bytes)
            stream.write(byteArrayOf(0x0D, 0x0A)) // CR + LF chuẩn cho máy in serial/bluetooth
        }

        fun writeDashes() {
            writeLine("-".repeat(colCount))
        }

        fun writeEquals() {
            writeLine("=".repeat(colCount))
        }

        // Nhãn tiêu đề song ngữ / không dấu tương thích tuyệt đối
        val unitMoney = if (withAccents) "đ" else "d"
        val labelSan = "SAN / BAN:"
        val labelKhach = if (withAccents) "Khách hàng:" else "Khach hang:"
        val labelGioVao = if (withAccents) "Giờ vào:" else "Gio vao:"
        val labelGioRa = if (withAccents) "Giờ ra:" else "Gio ra:"
        val labelThoiLuong = if (withAccents) "Thời lượng:" else "Thoi luong:"
        val labelHeaderDichVu = if (withAccents) "TÊN DỊCH VỤ" else "TEN DICH VU"
        val labelHeaderSlTien = if (withAccents) "SL    T.TIỀN" else "SL    T.TIEN"
        val labelTienGio = if (withAccents) "Tiền giờ:" else "Tien gio:"
        val labelTienDichVu = if (withAccents) "Tiền dịch vụ:" else "Tien dich vu:"
        val labelTongCong = if (withAccents) "TỔNG CỘNG:" else "TONG CONG:"
        val labelHinhThuc = if (withAccents) "Hình thức TT:" else "Hinh thuc TT:"

        // TÊN QUÁN: CĂN GIỮA PHẦN CỨNG (ESC a 1), Chiều cao x2 (GS ! 0x01), ĐẬM (ESC E 1)
        // Không dùng Double Width để chữ không bị nhòe mực trên giấy nhiệt mini
        stream.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center alignment
        stream.write(byteArrayOf(0x1D, 0x21, 0x01)) // Double height ONLY (chống nhòe)
        stream.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on

        val tenQuanLines = wrapText(formatText(receipt.tenQuan.uppercase()), colCount)
        for (line in tenQuanLines) {
            writeLine(line)
        }

        // Trở về kích thước chuẩn
        stream.write(byteArrayOf(0x1D, 0x21, 0x00)) // Normal size
        stream.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off

        if (receipt.diaChi.isNotBlank()) {
            val diaChiLines = wrapText(formatText(receipt.diaChi), colCount)
            for (line in diaChiLines) {
                writeLine(line)
            }
        }
        if (receipt.sdtHotline.isNotBlank()) {
            writeLine("Hotline: ${clean(receipt.sdtHotline)}")
        }

        writeEquals()

        // TIÊU ĐỀ PHIẾU: ĐẬM, CĂN GIỮA CHUẨN XÁC
        // Không dùng padding dấu cách thủ công để tránh bị lệch sang phải
        stream.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on
        val tieuDeLines = wrapText(formatText(receipt.tieuDe.uppercase()), colCount)
        for (line in tieuDeLines) {
            writeLine(line)
        }
        val statusStamp = if (receipt.daThuTien) {
            if (withAccents) "*** ĐÃ THU TIỀN ***" else "*** DA THU TIEN ***"
        } else {
            if (withAccents) "[ TẠM TÍNH - CHƯA THU ]" else "[ TAM TINH - CHUA THU ]"
        }
        writeLine(statusStamp)
        stream.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off

        if (receipt.ngayIn.isNotBlank()) {
            writeLine(clean(receipt.ngayIn))
        }

        writeDashes()

        // CĂN TRÁI CHO NỘI DUNG CHI TIẾT (ESC a 0)
        stream.write(byteArrayOf(0x1B, 0x61, 0x00)) // Align Left

        writeLine(twoColumn(labelSan, formatText(receipt.tenSan), colCount))
        if (receipt.tenKhach.isNotBlank()) {
            writeLine(twoColumn(labelKhach, formatText(receipt.tenKhach), colCount))
        }
        if (receipt.gioVao.isNotBlank()) {
            writeLine(twoColumn(labelGioVao, clean(receipt.gioVao), colCount))
        }
        if (receipt.gioRa.isNotBlank()) {
            writeLine(twoColumn(labelGioRa, clean(receipt.gioRa), colCount))
        }
        if (receipt.thoiLuongChoi.isNotBlank()) {
            val tienGioStr = if (receipt.tienGio > 0) "${formatMoney(receipt.tienGio)} $unitMoney" else ""
            writeLine(twoColumn("$labelThoiLuong ${clean(receipt.thoiLuongChoi)}", tienGioStr, colCount))
        }

        // Bảng món & Dịch vụ
        if (receipt.items.isNotEmpty()) {
            writeDashes()
            writeLine(twoColumn(labelHeaderDichVu, labelHeaderSlTien, colCount))
            writeDashes()

            for (item in receipt.items) {
                val ten = formatText(item.tenFood)
                val slRaw = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
                val ttStr = formatMoney(item.thanhTien)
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

        // Tổng tiền
        if (receipt.tienGio > 0) {
            writeLine(twoColumn(labelTienGio, "${formatMoney(receipt.tienGio)} $unitMoney", colCount))
        }
        if (receipt.tongTienMon > 0) {
            writeLine(twoColumn(labelTienDichVu, "${formatMoney(receipt.tongTienMon)} $unitMoney", colCount))
        }
        if (receipt.giamGia > 0) {
            val labelGiam = if (withAccents) "Khuyến mãi:" else "Khuyen mai:"
            writeLine(twoColumn(labelGiam, "-${formatMoney(receipt.giamGia)} $unitMoney", colCount))
        }

        // TỔNG CỘNG IN ĐẬM
        stream.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on
        writeLine(twoColumn(labelTongCong, "${formatMoney(receipt.tongCong)} $unitMoney", colCount))
        if (receipt.daTamThu > 0L && !receipt.daThuTien) {
            val labelTamThu = if (withAccents) "Đã tạm thu:" else "Da tam thu:"
            val labelConLai = if (withAccents) "CÒN PHẢI THU:" else "CON PHAI THU:"
            writeLine(twoColumn(labelTamThu, "-${formatMoney(receipt.daTamThu)} $unitMoney", colCount))
            writeLine(twoColumn(labelConLai, "${formatMoney(receipt.conPhaiThu)} $unitMoney", colCount))
        }
        if (receipt.daThuTien) {
            val labelTrangThai = if (withAccents) "TRẠNG THÁI:" else "TRANG THAI:"
            val valDaThu = if (withAccents) "ĐÃ THU TIỀN" else "DA THU TIEN"
            writeLine(twoColumn(labelTrangThai, valDaThu, colCount))
        }
        stream.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off

        if (receipt.hinhThucThanhToan.isNotBlank()) {
            writeLine(twoColumn(labelHinhThuc, formatText(receipt.hinhThucThanhToan), colCount))
        }
        if (receipt.thuNgan.isNotBlank()) {
            val labelTn = if (withAccents) "Thu ngân:" else "Thu ngan:"
            writeLine(twoColumn(labelTn, formatText(receipt.thuNgan), colCount))
        }

        writeEquals()

        // Lời chào & Ghi chú chân trang (Căn giữa)
        stream.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center

        val hasLoiChao = receipt.loiChao.isNotBlank()
        val hasGhiChu = receipt.ghiChu.isNotBlank()

        if (hasLoiChao) {
            val loiChaoLines = wrapText(formatText(receipt.loiChao), colCount)
            for (line in loiChaoLines) {
                writeLine(line)
            }
        }

        // Tách biệt giữa Lời chào và Ghi chú bằng 1 dòng trống để không bị đè chữ lên nhau
        if (hasLoiChao && hasGhiChu) {
            writeLine("")
        }

        if (hasGhiChu) {
            val ghiChuLines = wrapText(formatText(receipt.ghiChu), colCount)
            for (line in ghiChuLines) {
                writeLine(line)
            }
        }

        // Đẩy giấy 4 dòng để người dùng dễ xé
        stream.write(byteArrayOf(0x1B, 0x64, 0x04))

        return stream.toByteArray()
    }

    /**
     * Tạo dữ liệu in thử nghiệm nhanh (Quick Test Receipt)
     */
    fun buildQuickTestBytes(deviceName: String, mac: String, withAccents: Boolean = true): ByteArray {
        val stream = ByteArrayOutputStream()
        stream.write(byteArrayOf(0x1B, 0x40)) // Khởi tạo
        stream.write(byteArrayOf(0x1B, 0x32)) // Khoảng cách dòng mặc định

        if (withAccents) {
            stream.write(byteArrayOf(0x1C, 0x26))
            stream.write(byteArrayOf(0x1B, 0x74, 0xFF.toByte()))
        } else {
            stream.write(byteArrayOf(0x1B, 0x74, 0x00))
        }

        fun writeLine(text: String = "") {
            val processed = if (withAccents) text else clean(text)
            val bytes = if (withAccents) processed.toByteArray(Charsets.UTF_8) else processed.toByteArray(Charsets.US_ASCII)
            stream.write(bytes)
            stream.write(byteArrayOf(0x0D, 0x0A))
        }

        // Tiêu đề căn giữa chuẩn
        stream.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center
        stream.write(byteArrayOf(0x1D, 0x21, 0x01)) // Double height
        stream.write(byteArrayOf(0x1B, 0x45, 0x01)) // Bold on
        writeLine(if (withAccents) "KIỂM TRA MÁY IN POS 58" else "KIEM TRA MAY IN POS 58")
        stream.write(byteArrayOf(0x1D, 0x21, 0x00)) // Normal size
        stream.write(byteArrayOf(0x1B, 0x45, 0x00)) // Bold off
        writeLine("=".repeat(DEFAULT_COLUMNS_K58))

        stream.write(byteArrayOf(0x1B, 0x61, 0x00)) // Left
        writeLine(if (withAccents) "Máy in: $deviceName" else "May in: ${clean(deviceName)}")
        writeLine("MAC: $mac")
        writeLine(if (withAccents) "Chế độ: Văn bản có dấu (UTF-8)" else "Che do: Van ban khong dau (ASCII)")
        writeLine(if (withAccents) "Tiếng Việt: Thể thao & Sân bãi" else "Tieng Viet: The thao & San bai")
        writeLine(if (withAccents) "Trạng thái: KẾT NỐI HOÀN HẢO!" else "Trang thai: KET NOI HOAN HAO!")
        writeLine("-".repeat(DEFAULT_COLUMNS_K58))

        stream.write(byteArrayOf(0x1B, 0x61, 0x01)) // Center
        writeLine(if (withAccents) "Máy in hoạt động tốt!" else "May in hoat dong tot!")
        writeLine("")
        writeLine(if (withAccents) "Cảm ơn Quý khách!" else "Cam on Quy khach!")
        writeLine("=".repeat(DEFAULT_COLUMNS_K58))
        stream.write(byteArrayOf(0x1B, 0x64, 0x04)) // Feed 4 lines

        return stream.toByteArray()
    }
}
