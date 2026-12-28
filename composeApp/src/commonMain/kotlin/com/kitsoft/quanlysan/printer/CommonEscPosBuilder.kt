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

    /**
     * Ngắt dòng thông minh cho cột Tên hàng: dòng đầu giới hạn `firstLineMax` ký tự (để nhường chỗ cho 4 cột số bên phải),
     * các dòng tiếp theo được mở rộng tới `nextLinesMax` ký tự ngay bên dưới cột Tên hàng.
     */
    private fun wrapItemNameColumn(text: String, firstLineMax: Int, nextLinesMax: Int): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return listOf("Hang hoa")
        val words = cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf("Hang hoa")

        val lines = mutableListOf<String>()
        var current = StringBuilder()
        var currentLimit = firstLineMax.coerceAtLeast(5)

        fun pushCurrent() {
            if (current.isNotEmpty()) {
                lines.add(current.toString())
                current = StringBuilder()
                currentLimit = nextLinesMax.coerceAtLeast(8)
            }
        }

        for (word in words) {
            if (current.isEmpty()) {
                if (word.length <= currentLimit) {
                    current.append(word)
                } else {
                    var idx = 0
                    while (idx < word.length) {
                        val end = (idx + currentLimit).coerceAtMost(word.length)
                        lines.add(word.substring(idx, end))
                        idx = end
                        currentLimit = nextLinesMax.coerceAtLeast(8)
                    }
                }
            } else if (current.length + 1 + word.length <= currentLimit) {
                current.append(' ').append(word)
            } else {
                pushCurrent()
                if (word.length <= currentLimit) {
                    current.append(word)
                } else {
                    var idx = 0
                    while (idx < word.length) {
                        val end = (idx + currentLimit).coerceAtMost(word.length)
                        lines.add(word.substring(idx, end))
                        idx = end
                        currentLimit = nextLinesMax.coerceAtLeast(8)
                    }
                }
            }
        }
        pushCurrent()
        return if (lines.isEmpty()) listOf("Hang hoa") else lines
    }

    private fun compactTimeForSingleLine(raw: String, receiptDateOnly: String): String {
        val t = raw.trim()
        if (t.isEmpty()) return ""
        if (receiptDateOnly.isNotEmpty() && t.startsWith(receiptDateOnly)) {
            val rest = t.removePrefix(receiptDateOnly).trim()
            if (rest.isNotEmpty()) return rest
        }
        // Rút gọn năm 4 chữ số "/2026 " -> " " để vừa khít 1 dòng 32 cột
        return t.replace(Regex("""/20\d{2}\b"""), "")
    }

    fun buildReceiptTextBytes(
        receipt: ReceiptData,
        withAccents: Boolean = false,
        columns: Int = COLUMNS_K58
    ): ByteArray {
        val colCount = columns.coerceIn(32, 48)
        val out = ByteBuffer()

        // 1. ESC @ (Khởi tạo máy in)
        out.write(0x1B, 0x40)

        if (colCount >= COLUMNS_K80) {
            // Khổ POS 80mm (72mm vùng in = 576 dots): ép Font A (12x24 dots -> 48 cột vừa khít 576 dots),
            // đặt lề trái = 0 (GS L) và mở rộng vùng in 576 dots (GS W 64 2) tránh máy in 80mm bị khóa ở chế độ 58mm hoặc Font B.
            out.write(0x1B, 0x4D, 0x00)
            out.write(0x1D, 0x4C, 0x00, 0x00)
            out.write(0x1D, 0x57, 0x40, 0x02)
        }

        if (withAccents) {
            // Tắt chế độ ký tự 2-byte GBK/Kanji (FS .) để tránh loạn mã UTF-8 trên máy in nhiệt hỗ trợ UTF-8
            out.write(0x1C, 0x2E)
            out.write(0x1B, 0x74, 0x00)
        } else {
            // FS . (0x1C 0x2E): Tắt chế độ ký tự 2-byte GBK trên các máy in nhiệt K58 / K80 phổ thông
            // giúp không bao giờ bị nuốt ký tự hoặc in nhầm chữ Hoa, kết hợp ESC t 0 (CP437 ASCII chuẩn).
            out.write(0x1C, 0x2E)
            out.write(0x1B, 0x74, 0x00)
        }

        // Đặt khoảng cách dòng khít gọn (Font A cao 24 dots -> 25 dots là sát đẹp, 15 dots cho đường kẻ ngang mảnh)
        fun setLineSpacing(dots: Int) {
            out.write(0x1B, 0x33, dots.coerceIn(10, 40))
        }
        setLineSpacing(25)

        fun formatText(raw: String): String = if (withAccents) raw.trim() else cleanAscii(raw)

        fun writeRawText(text: String) {
            val processed = if (withAccents) text else cleanAscii(text)
            val bytes = if (withAccents) processed.encodeToByteArray() else encodeAscii(processed)
            out.write(bytes)
        }

        // QUAN TRỌNG: Chỉ gửi 0x0A (LF), TUYỆT ĐỐI KHÔNG gửi 0x0D + 0x0A vì nhiều dòng máy in nhiệt 58mm tự xuống dòng ở cả CR lẫn LF gây giãn gấp đôi hàng!
        fun writeLine(text: String = "") {
            writeRawText(text)
            out.write(0x0A)
        }

        // In dòng thông tin "Nhãn: Giá trị" liền mạch (không chèn ESC E giữa dòng vì một số firmware máy in 58mm sẽ xóa khoảng trắng tại vị trí đổi lệnh)
        fun writeMetaLine(label: String, value: String) {
            val cleanVal = formatText(value)
            if (cleanVal.isEmpty()) return
            val full = "${formatText(label)} $cleanVal"
            for (ln in wrapText(full, colCount)) {
                writeLine(ln)
            }
        }

        fun writeTableRule() {
            setLineSpacing(15)
            writeLine("-".repeat(colCount))
            setLineSpacing(25)
        }

        fun writeItemRowSeparator() {
            setLineSpacing(14)
            writeLine("-".repeat(colCount))
            setLineSpacing(24)
        }

        fun writeShortCenteredDashes() {
            out.write(0x1B, 0x61, 0x01)
            setLineSpacing(15)
            writeLine("-".repeat((colCount * 46 / 100).coerceAtLeast(14)))
            setLineSpacing(25)
            out.write(0x1B, 0x61, 0x00)
        }

        val isSan = com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO
        val labelBan = if (isSan) (if (withAccents) "Sân:" else "San:") else (if (withAccents) "Bàn:" else "Ban:")
        val labelKhach = if (withAccents) "Khách hàng:" else "Khach hang:"
        val labelThuNgan = if (withAccents) "Thu ngân:" else "Thu ngan:"
        val labelGioVao = if (withAccents) "Giờ vào:" else "Gio vao:"
        val labelGioRa = if (withAccents) "Giờ ra:" else "Gio ra:"
        val labelThoiLuong = if (withAccents) "Thời lượng:" else "Thoi luong:"

        // 1. HEADER CỬA HÀNG (Căn giữa, khít dòng)
        out.write(0x1B, 0x61, 0x01) // Center
        out.write(0x1B, 0x45, 0x01) // Bold ON
        for (line in wrapText(formatText(receipt.tenQuan.ifBlank { "CUA HANG POS" }.uppercase()), colCount)) {
            writeLine(line)
        }
        out.write(0x1B, 0x45, 0x00) // Bold OFF

        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) {
            for (line in wrapText(formatText(addrLine), colCount)) {
                writeLine(line)
            }
        }
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) {
            writeLine(formatText(phoneLine))
        }

        setLineSpacing(15)
        writeLine("-".repeat((colCount * 46 / 100).coerceAtLeast(14)))
        setLineSpacing(25)

        // 2. TIÊU ĐỀ HOÁ ĐƠN, SỐ HĐ & NGÀY (Căn giữa)
        out.write(0x1B, 0x45, 0x01)
        for (line in wrapText(formatText(ReceiptFormatHelper.resolvedTitle(receipt)), colCount)) {
            writeLine(line)
        }
        out.write(0x1B, 0x45, 0x00)

        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) {
            writeLine((if (withAccents) "Số : " else "So : ") + cleanAscii(invNo))
        }
        val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
        if (lienText.isNotBlank()) {
            out.write(0x1B, 0x45, 0x01)
            writeLine(formatText(lienText))
            out.write(0x1B, 0x45, 0x00)
        }
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) {
            writeLine((if (withAccents) "Ngày: " else "Ngay: ") + cleanAscii(dateOnly))
        }

        // 3. THÔNG TIN ĐƠN HÀNG LIỀN MẠCH (Căn trái, giữ nguyên khoảng trắng chuẩn sau dấu ':')
        out.write(0x1B, 0x61, 0x00) // Left
        if (receipt.gioVao.isNotBlank() && receipt.gioRa.isNotBlank()) {
            val fullVao = cleanAscii(receipt.gioVao.trim())
            val fullRa = cleanAscii(receipt.gioRa.trim())
            val fullCombined = "$labelGioVao $fullVao $labelGioRa $fullRa"
            val shortVao = compactTimeForSingleLine(fullVao, cleanAscii(dateOnly))
            val shortRa = compactTimeForSingleLine(fullRa, cleanAscii(dateOnly))
            val shortCombined = "$labelGioVao $shortVao  $labelGioRa $shortRa"

            when {
                fullCombined.length <= colCount -> writeLine(fullCombined)
                shortCombined.length <= colCount -> writeLine(shortCombined)
                "$labelGioVao $shortVao $labelGioRa $shortRa".length <= colCount ->
                    writeLine("$labelGioVao $shortVao $labelGioRa $shortRa")
                else -> {
                    writeMetaLine(labelGioVao, fullVao)
                    writeMetaLine(labelGioRa, fullRa)
                }
            }
        } else if (receipt.gioVao.isNotBlank()) {
            val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${cleanAscii(receipt.thoiLuongChoi)})" else ""
            writeMetaLine(labelGioVao, cleanAscii(receipt.gioVao) + extra)
        } else if (receipt.thoiLuongChoi.isNotBlank()) {
            writeMetaLine(labelThoiLuong, cleanAscii(receipt.thoiLuongChoi))
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            writeMetaLine(labelBan, tableName)
        }
        writeMetaLine(labelKhach, ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) {
            writeMetaLine(if (withAccents) "ĐC khách:" else "DC khach:", receipt.diaChiKhach)
        }
        if (receipt.thuNgan.isNotBlank()) {
            writeMetaLine(labelThuNgan, receipt.thuNgan)
        }
        if (receipt.maThietBi.isNotBlank()) {
            writeMetaLine(if (withAccents) "Mã TB:" else "Ma TB:", receipt.maThietBi)
        }

        // 4. BẢNG MẶT HÀNG: Tự ẩn cột CK nếu toàn bộ món = 0% (nhường chiều rộng cho Tên hàng)
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val isWide = colCount >= 44
        val defPriceW = if (isWide) 9 else 7
        val maxCkPct = receipt.items.maxOfOrNull { it.chietKhauPercent } ?: 0
        val defCkW = if (hasItemCk) (if (isWide) 4 else if (maxCkPct >= 10) 4 else 3) else 0
        val defSlW = if (isWide) 4 else 2
        val defTtW = if (isWide) 9 else 7
        val defRightTotal = defPriceW + (if (hasItemCk) 1 + defCkW else 0) + 1 + defSlW + 1 + defTtW
        val defNameW = (colCount - defRightTotal - 1).coerceAtLeast(8)

        writeTableRule()
        out.write(0x1B, 0x45, 0x01)
        val hName = (if (withAccents) "Tên hàng" else "Ten hang").take(defNameW).padEnd(defNameW)
        val hPrice = (if (withAccents) "Đ.giá" else "D.gia").padStart(defPriceW)
        val hCkPart = if (hasItemCk) " " + "CK".padStart(defCkW) else ""
        val hSl = "SL".padStart(defSlW)
        val hTt = "TT".padStart(defTtW)
        writeLine("$hName $hPrice$hCkPart $hSl $hTt")
        out.write(0x1B, 0x45, 0x00)
        writeTableRule()

        if (receipt.items.isEmpty()) {
            out.write(0x1B, 0x61, 0x01)
            writeLine(if (withAccents) "(Không có mặt hàng)" else "(Khong co mat hang)")
            out.write(0x1B, 0x61, 0x00)
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val ten = formatText(item.tenFood).ifBlank { "Hang hoa" }
                val dgCol = ReceiptFormatHelper.formatComma(ReceiptFormatHelper.itemUnitPrice(item)).padStart(defPriceW)
                val ckPart = if (hasItemCk) " " + "${item.chietKhauPercent}%".padStart(defCkW) else ""
                val rawSl = ReceiptFormatHelper.itemQuantityText(item)
                val slDisplay = if (!isWide && rawSl.startsWith("0.") && rawSl.length == 3) rawSl.substring(1) else rawSl
                val slCol = slDisplay.padStart(defSlW)
                val ttCol = ReceiptFormatHelper.formatComma(item.thanhTien).padStart(defTtW)

                val rightTotalLen = dgCol.length + ckPart.length + 1 + slCol.length + 1 + ttCol.length
                val line1NameW = (colCount - rightTotalLen - 1).coerceAtLeast(6)
                val wrapNextW = (defNameW + 4).coerceAtMost(colCount - 4)
                val wrappedName = wrapItemNameColumn(ten, line1NameW, wrapNextW)

                // Dòng 1 của món: In liền mạch không chèn ESC E giữa dòng để các cột thẳng hàng tuyệt đối với tiêu đề
                setLineSpacing(24)
                writeLine(wrappedName.first().padEnd(line1NameW) + " " + dgCol + ckPart + " " + slCol + " " + ttCol)

                // Các dòng phụ của Tên hàng
                for (i in 1 until wrappedName.size) {
                    writeLine(wrappedName[i])
                }

                if (idx < receipt.items.lastIndex) {
                    writeItemRowSeparator()
                }
            }
        }
        writeTableRule()

        // 5. KHỐI TỔNG KẾT THANH TOÁN (5 dòng đậm, sát bảng, thẳng hàng phải)
        setLineSpacing(25)
        out.write(0x1B, 0x45, 0x01)
        if (receipt.tienGio > 0L) {
            writeLine(twoColumn(if (withAccents) "Tiền giờ" else "Tien gio", ReceiptFormatHelper.formatComma(receipt.tienGio), colCount))
        }
        writeLine(
            twoColumn(
                if (withAccents) "Tổng thành tiền" else "Tong thanh tien",
                ReceiptFormatHelper.formatComma(ReceiptFormatHelper.resolvedSubtotal(receipt)),
                colCount
            )
        )
        if (receipt.giamGia > 0L) {
            writeLine(
                twoColumn(
                    if (withAccents) "Chiết khấu" else "Chiet khau",
                    "-${ReceiptFormatHelper.formatComma(receipt.giamGia)}",
                    colCount
                )
            )
            val promoName = formatText(receipt.tenKhuyenMai)
            if (promoName.isNotEmpty()) {
                out.write(0x1B, 0x45, 0x00)
                val promoText = "($promoName)"
                val fitted = if (promoText.length > colCount) promoText.take(colCount - 1) + "." else promoText
                writeLine(fitted)
                out.write(0x1B, 0x45, 0x01)
            }
        }
        writeLine(
            twoColumn(
                if (withAccents) "Tổng cộng" else "Tong cong",
                ReceiptFormatHelper.formatComma(receipt.tongCong),
                colCount
            )
        )
        if (receipt.daThuTien) {
            writeLine(
                twoColumn(
                    if (withAccents) "Tiền khách trả" else "Tien khach tra",
                    ReceiptFormatHelper.formatComma(ReceiptFormatHelper.resolvedCustomerPaid(receipt)),
                    colCount
                )
            )
            writeLine(
                twoColumn(
                    if (withAccents) "Tiền thừa" else "Tien thua",
                    ReceiptFormatHelper.formatComma(ReceiptFormatHelper.resolvedChangeAmount(receipt)),
                    colCount
                )
            )
        } else if (receipt.daTamThu > 0L) {
            writeLine(
                twoColumn(
                    if (withAccents) "Đã cọc / tạm thu" else "Da coc / tam thu",
                    "-${ReceiptFormatHelper.formatComma(receipt.daTamThu)}",
                    colCount
                )
            )
            val overpaidDeposit = (receipt.daTamThu - receipt.tongCong).coerceAtLeast(0L)
            if (overpaidDeposit > 0L) {
                writeLine(
                    twoColumn(
                        if (withAccents) "Trả lại (dư cọc)" else "Tra lai (du coc)",
                        ReceiptFormatHelper.formatComma(overpaidDeposit),
                        colCount
                    )
                )
            } else {
                writeLine(
                    twoColumn(
                        if (withAccents) "Còn phải thu" else "Con phai thu",
                        ReceiptFormatHelper.formatComma(receipt.conPhaiThu),
                        colCount
                    )
                )
            }
        }
        out.write(0x1B, 0x45, 0x00)

        // 6. CHÂN TRANG CĂN GIỮA VỚI ĐƯỜNG GẠCH ĐỨT NGẮN
        writeShortCenteredDashes()
        out.write(0x1B, 0x61, 0x01)
        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        out.write(0x1B, 0x45, 0x01)
        for (line in wrapText(formatText(greeting), colCount)) {
            writeLine(line)
        }
        out.write(0x1B, 0x45, 0x00)

        val cleanNote = receipt.ghiChu.trim()
        if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
            for (line in wrapText(formatText(cleanNote), colCount)) {
                writeLine(line)
            }
        }

        // Khôi phục khoảng cách dòng mặc định + đẩy giấy 4 dòng dễ xé
        out.write(0x1B, 0x32)
        out.write(0x1B, 0x64, 0x04)
        if (colCount >= COLUMNS_K80) {
            out.write(0x1D, 0x56, 0x42, 0x00)
        }

        return out.toByteArray()
    }

    fun buildQuickTestBytes(
        deviceName: String,
        address: String,
        withAccents: Boolean = false,
        columns: Int = COLUMNS_K58
    ): ByteArray {
        val colCount = columns.coerceIn(COLUMNS_K58, COLUMNS_K80)
        val out = ByteBuffer()
        out.write(0x1B, 0x40)
        if (colCount >= COLUMNS_K80) {
            out.write(0x1B, 0x4D, 0x00)
            out.write(0x1D, 0x4C, 0x00, 0x00)
            out.write(0x1D, 0x57, 0x40, 0x02)
        }
        out.write(0x1B, 0x32)
        if (withAccents) {
            // Tắt chế độ ký tự 2-byte GBK/Kanji (FS .) để tránh loạn mã UTF-8 trên máy in nhiệt hỗ trợ UTF-8
            out.write(0x1C, 0x2E)
            out.write(0x1B, 0x74, 0x00)
        } else {
            out.write(0x1C, 0x2E)
            out.write(0x1B, 0x74, 0x00)
        }

        fun writeLine(text: String = "") {
            val processed = if (withAccents) text else cleanAscii(text)
            val bytes = if (withAccents) processed.encodeToByteArray() else encodeAscii(processed)
            out.write(bytes)
            out.write(0x0A)
        }

        out.write(0x1B, 0x61, 0x01)
        out.write(0x1D, 0x21, 0x01)
        out.write(0x1B, 0x45, 0x01)
        writeLine(if (withAccents) "KIỂM TRA MÁY IN POS" else "KIEM TRA MAY IN POS")
        out.write(0x1D, 0x21, 0x00)
        out.write(0x1B, 0x45, 0x00)
        writeLine("=".repeat(colCount))

        out.write(0x1B, 0x61, 0x00)
        writeLine(if (withAccents) "Máy in: $deviceName" else "May in: ${cleanAscii(deviceName)}")
        writeLine("Khổ giấy: ${if (colCount >= COLUMNS_K80) "POS 80mm ($colCount cot)" else "POS 58mm ($colCount cot)"}")
        writeLine("ID: ${cleanAscii(address.takeLast(12))}")
        writeLine(if (withAccents) "Trạng thái: KẾT NỐI TỐT!" else "Trang thai: KET NOI TOT!")
        writeLine("-".repeat(colCount))

        out.write(0x1B, 0x61, 0x01)
        writeLine(if (withAccents) "Đã lưu làm máy in mặc định!" else "Da luu lam may in mac dinh!")
        writeLine("=".repeat(colCount))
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
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        if (format.isThermalRoll && !receipt.isTabularInvoiceLayout) {
            val isPos80 = format == InvoicePaperFormat.POS_80
            val maxWidthCss = if (isPos80) "480px" else "255px"
            val baseFontCss = if (isPos80) "12px" else "11px"
            val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
            val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
            val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
            val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
            val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
            val isSan = com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO
            val unitLabel = if (isSan) "Sân:" else "Bàn:"
            val subtotal = ReceiptFormatHelper.resolvedSubtotal(receipt)
            val paid = ReceiptFormatHelper.resolvedCustomerPaid(receipt)
            val change = ReceiptFormatHelper.resolvedChangeAmount(receipt)

            val rowsHtml = buildString {
                receipt.items.forEachIndexed { idx, item ->
                    val bdr = if (idx < receipt.items.lastIndex) "border-bottom:0.7px solid #9CA3AF;" else ""
                    val dg = ReceiptFormatHelper.formatComma(ReceiptFormatHelper.itemUnitPrice(item))
                    val ck = "${item.chietKhauPercent}%"
                    val sl = escapeHtml(ReceiptFormatHelper.itemQuantityText(item))
                    val tt = ReceiptFormatHelper.formatComma(item.thanhTien)
                    append("<tr style='$bdr'>")
                    append("<td style='padding:4px 3px 4px 0;vertical-align:middle;'>${escapeHtml(item.tenFood)}</td>")
                    append("<td style='text-align:right;padding:4px 2px;vertical-align:middle;white-space:nowrap;'>$dg</td>")
                    if (hasItemCk) {
                        append("<td style='text-align:center;padding:4px 2px;vertical-align:middle;white-space:nowrap;'>$ck</td>")
                    }
                    append("<td style='text-align:center;padding:4px 2px;vertical-align:middle;font-weight:700;white-space:nowrap;'>$sl</td>")
                    append("<td style='text-align:right;padding:4px 0 4px 2px;vertical-align:middle;white-space:nowrap;'>$tt</td>")
                    append("</tr>")
                }
            }

            fun sumRow(label: String, value: String, big: Boolean = false): String {
                val fs = if (big) "12.5px" else "11.5px"
                return "<div style='display:flex;justify-content:space-between;font-weight:700;font-size:$fs;margin:2px 0;'>" +
                    "<span>${escapeHtml(label)}</span><span>${escapeHtml(value)}</span></div>"
            }

            return buildString {
                append("<html><head><meta charset='utf-8'/></head>")
                append("<body style='font-family:-apple-system,Helvetica,Arial,sans-serif;color:#111827;font-size:$baseFontCss;line-height:1.34;'>")
                append("<div style='max-width:$maxWidthCss;margin:0 auto;'>")
                append("<div style='text-align:center;'>")
                append("<div style='font-size:14.5px;font-weight:800;'>${escapeHtml(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase())}</div>")
                if (addrLine.isNotBlank()) append("<div style='font-weight:600;'>${escapeHtml(addrLine)}</div>")
                if (phoneLine.isNotBlank()) append("<div style='font-weight:600;'>${escapeHtml(phoneLine)}</div>")
                append("<div style='width:46%;border-top:1.2px dashed #111827;margin:6px auto;'></div>")
                append("<div style='font-size:14px;font-weight:800;'>${escapeHtml(ReceiptFormatHelper.resolvedTitle(receipt))}</div>")
                val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
                if (invNo.isNotBlank()) append("<div style='font-weight:700;'>Số : ${escapeHtml(invNo)}</div>")
                if (lienText.isNotBlank()) append("<div style='font-weight:800;'>${escapeHtml(lienText)}</div>")
                if (dateOnly.isNotBlank()) append("<div style='font-weight:700;'>Ngày: ${escapeHtml(dateOnly)}</div>")
                append("</div>")

                append("<div style='margin:6px 0 5px 0;'>")
                if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank() || receipt.thoiLuongChoi.isNotBlank()) {
                    append("<div>")
                    if (receipt.gioVao.isNotBlank()) append("<b>Giờ vào:</b> ${escapeHtml(receipt.gioVao)} ")
                    if (receipt.gioRa.isNotBlank()) append("<b>Giờ ra:</b> ${escapeHtml(receipt.gioRa)} ")
                    if (receipt.thoiLuongChoi.isNotBlank()) append("(${escapeHtml(receipt.thoiLuongChoi)})")
                    append("</div>")
                }
                if (tableName.isNotBlank()) append("<div><b>$unitLabel</b> ${escapeHtml(tableName)}</div>")
                append("<div><b>Khách hàng:</b> ${escapeHtml(ReceiptFormatHelper.resolvedCustomerDisplay(receipt))}</div>")
                if (receipt.diaChiKhach.isNotBlank()) append("<div><b>ĐC khách:</b> ${escapeHtml(receipt.diaChiKhach)}</div>")
                if (receipt.thuNgan.isNotBlank()) append("<div><b>Thu ngân:</b> ${escapeHtml(receipt.thuNgan)}</div>")
                if (receipt.maThietBi.isNotBlank()) append("<div><b>Mã TB:</b> ${escapeHtml(receipt.maThietBi)}</div>")
                append("</div>")

                append("<table style='width:100%;border-collapse:collapse;font-size:11px;border-top:1.2px solid #111827;border-bottom:1.2px solid #111827;'>")
                append("<thead><tr style='border-bottom:1.1px solid #111827;font-weight:800;'>")
                append("<th style='text-align:left;padding:3px 3px 3px 0;'>Tên hàng</th>")
                append("<th style='text-align:right;padding:3px 2px;'>Đ.giá</th>")
                if (hasItemCk) {
                    append("<th style='text-align:center;padding:3px 2px;'>CK</th>")
                }
                append("<th style='text-align:center;padding:3px 2px;'>SL</th>")
                append("<th style='text-align:right;padding:3px 0 3px 2px;'>TT</th>")
                append("</tr></thead>")
                append("<tbody>$rowsHtml</tbody>")
                append("</table>")

                append("<div style='margin-top:5px;'>")
                if (receipt.tienGio > 0L) append(sumRow("Tiền giờ", ReceiptFormatHelper.formatComma(receipt.tienGio)))
                append(sumRow("Tổng thành tiền", ReceiptFormatHelper.formatComma(subtotal)))
                if (receipt.giamGia > 0L) {
                    append(sumRow("Chiết khấu", "-${ReceiptFormatHelper.formatComma(receipt.giamGia)}"))
                    if (receipt.tenKhuyenMai.isNotBlank()) {
                        append("<div style='font-size:10px;color:#4B5563;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;margin-bottom:2px;'>(${escapeHtml(receipt.tenKhuyenMai.trim())})</div>")
                    }
                }
                append(sumRow("Tổng cộng", ReceiptFormatHelper.formatComma(receipt.tongCong), big = true))
                if (receipt.daThuTien) {
                    append(sumRow("Tiền khách trả", ReceiptFormatHelper.formatComma(paid)))
                    append(sumRow("Tiền thừa", ReceiptFormatHelper.formatComma(change)))
                    if (receipt.hinhThucThanhToan.isNotBlank()) {
                        append("<div style='font-size:10.5px;color:#374151;margin-top:2px;'>Hình thức: <b>${escapeHtml(receipt.hinhThucThanhToan)}</b></div>")
                    }
                } else if (receipt.daTamThu > 0L) {
                    append(sumRow("Đã đặt cọc / tạm thu", "-${ReceiptFormatHelper.formatComma(receipt.daTamThu)}"))
                    val overpaidDeposit = (receipt.daTamThu - receipt.tongCong).coerceAtLeast(0L)
                    if (overpaidDeposit > 0L) {
                        append(sumRow("Trả lại khách (dư cọc)", ReceiptFormatHelper.formatComma(overpaidDeposit), big = true))
                    } else {
                        append(sumRow("Còn phải thu", ReceiptFormatHelper.formatComma(receipt.conPhaiThu), big = true))
                    }
                }
                append("</div>")

                val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
                append("<div style='width:46%;border-top:1.2px dashed #111827;margin:8px auto 5px auto;'></div>")
                append("<div style='text-align:center;font-weight:700;'>")
                greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
                    append("<div>${escapeHtml(ln)}</div>")
                }
                val cleanNote = receipt.ghiChu.trim()
                if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
                    append("<div style='font-weight:500;font-size:10.5px;color:#374151;'>${escapeHtml(cleanNote)}</div>")
                }
                append("</div></div></body></html>")
            }
        }

        val isCompactRoll = format.isThermalRoll
        val maxWidthCss = when (format) {
            InvoicePaperFormat.POS_58 -> "255px"
            InvoicePaperFormat.POS_80 -> "460px"
            InvoicePaperFormat.A5 -> "520px"
            InvoicePaperFormat.A4 -> "700px"
        }
        val tblFontCss = when (format) {
            InvoicePaperFormat.POS_58 -> "10px"
            InvoicePaperFormat.POS_80 -> "11px"
            else -> "11.5px"
        }
        val showDvtCol = format != InvoicePaperFormat.POS_58
        val rowsHtml = buildString {
            receipt.items.forEachIndexed { idx, item ->
                val sl = escapeHtml(item.soLuongDisplay.ifBlank { item.soLuong.toString() })
                val dvt = escapeHtml(item.dviTinh)
                val dg = formatMoneyDots(ReceiptFormatHelper.itemUnitPrice(item))
                val ck = "${item.chietKhauPercent}%"
                val tt = formatMoneyDots(item.thanhTien)
                append("<tr>")
                append("<td style='text-align:center;padding:4px 3px;border:1px solid #334155;'>${idx + 1}</td>")
                append("<td style='padding:4px 5px;border:1px solid #334155;'>${escapeHtml(item.tenFood)}</td>")
                if (showDvtCol) {
                    append("<td style='text-align:center;padding:4px 3px;border:1px solid #334155;'>$dvt</td>")
                }
                append("<td style='text-align:center;padding:4px 3px;border:1px solid #334155;'>$sl</td>")
                append("<td style='text-align:right;padding:4px 5px;border:1px solid #334155;'>$dg</td>")
                if (hasItemCk) {
                    append("<td style='text-align:center;padding:4px 3px;border:1px solid #334155;'>$ck</td>")
                }
                append("<td style='text-align:right;padding:4px 5px;border:1px solid #334155;font-weight:bold;'>$tt</td>")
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
            val tabLien = ReceiptFormatHelper.resolvedLienText(receipt)
            if (receipt.soHoaDonText.isNotBlank() || receipt.ngayIn.isNotBlank() || tabLien.isNotBlank()) {
                append("<div style='font-size:11px;margin-top:2px;'>")
                if (receipt.soHoaDonText.isNotBlank()) append("Số HĐ: <b>${escapeHtml(receipt.soHoaDonText)}</b> ")
                if (receipt.ngayIn.isNotBlank()) append("• Ngày: ${escapeHtml(receipt.ngayIn)}")
                if (tabLien.isNotBlank()) append(" • <b>${escapeHtml(tabLien)}</b>")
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

            append("<table style='width:100%;border-collapse:collapse;font-size:$tblFontCss;'>")
            append("<thead><tr style='background:#F1F5F9;'>")
            append("<th style='padding:5px 3px;border:1px solid #334155;'>TT</th>")
            append("<th style='text-align:left;padding:5px;border:1px solid #334155;'>Tên hàng</th>")
            if (showDvtCol) {
                append("<th style='padding:5px 3px;border:1px solid #334155;'>ĐVT</th>")
            }
            append("<th style='padding:5px 3px;border:1px solid #334155;'>SL</th>")
            append("<th style='text-align:right;padding:5px;border:1px solid #334155;'>Đơn giá</th>")
            if (hasItemCk) {
                append("<th style='padding:5px 3px;border:1px solid #334155;'>CK</th>")
            }
            append("<th style='text-align:right;padding:5px;border:1px solid #334155;'>Thành tiền</th>")
            append("</tr></thead>")
            append("<tbody>$rowsHtml</tbody>")
            append("</table>")

            val tabSubtotal = if (receipt.tongTienMon > 0L) receipt.tongTienMon else receipt.items.sumOf { it.thanhTien }
            val tabPaid = if (receipt.tienKhachDua > 0L) receipt.tienKhachDua else receipt.tongCong
            val tabChange = (tabPaid - receipt.tongCong).coerceAtLeast(0L)
            if (receipt.tienGio > 0L) {
                append("<div style='margin-top:6px;display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "12px"};'>")
                append("<span>Tiền giờ:</span><span>${ReceiptFormatHelper.formatComma(receipt.tienGio)} đ</span>")
                append("</div>")
            }
            if (receipt.tienGio > 0L || receipt.giamGia > 0L) {
                append("<div style='margin-top:4px;display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "12px"};'>")
                append("<span>Tổng thành tiền:</span><span>${ReceiptFormatHelper.formatComma(tabSubtotal)} đ</span>")
                append("</div>")
            }
            if (receipt.giamGia > 0L) {
                append("<div style='margin-top:4px;display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "12px"};color:#334155;'>")
                append("<span>Chiết khấu:</span><span>-${ReceiptFormatHelper.formatComma(receipt.giamGia)} đ</span>")
                append("</div>")
                if (receipt.tenKhuyenMai.isNotBlank()) {
                    append("<div style='font-size:10px;color:#4B5563;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;'>(${escapeHtml(receipt.tenKhuyenMai.trim())})</div>")
                }
            }
            append("<div style='margin-top:${if (isCompactRoll) "6px" else "10px"};text-align:right;font-size:${if (isCompactRoll) "12.5px" else "13.5px"};font-weight:800;'>")
            append("TỔNG CỘNG: ${ReceiptFormatHelper.formatComma(receipt.tongCong)} đ")
            append("</div>")
            if (receipt.daThuTien) {
                append("<div style='margin-top:4px;display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "11.5px"};color:#334155;'>")
                append("<span>Tiền khách trả (${escapeHtml(receipt.hinhThucThanhToan.ifBlank { "Tiền mặt" })}):</span><span>${ReceiptFormatHelper.formatComma(tabPaid)} đ</span></div>")
                if (tabChange > 0L) {
                    append("<div style='display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "11.5px"};color:#334155;'><span>Tiền thừa:</span><span>${ReceiptFormatHelper.formatComma(tabChange)} đ</span></div>")
                }
            } else if (receipt.daTamThu > 0L) {
                append("<div style='margin-top:4px;display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11px" else "11.5px"};color:#334155;'><span>Đã đặt cọc / tạm thu:</span><span>-${ReceiptFormatHelper.formatComma(receipt.daTamThu)} đ</span></div>")
                val overpaidDeposit = (receipt.daTamThu - receipt.tongCong).coerceAtLeast(0L)
                if (overpaidDeposit > 0L) {
                    append("<div style='display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11.5px" else "12.5px"};font-weight:800;'><span>Trả lại khách (dư cọc):</span><span>${ReceiptFormatHelper.formatComma(overpaidDeposit)} đ</span></div>")
                } else {
                    append("<div style='display:flex;justify-content:space-between;font-size:${if (isCompactRoll) "11.5px" else "12.5px"};font-weight:800;'><span>Còn phải thu:</span><span>${ReceiptFormatHelper.formatComma(receipt.conPhaiThu)} đ</span></div>")
                }
            }
            if (receipt.soTienBangChu.isNotBlank()) {
                append("<div style='margin-top:4px;font-size:11px;font-style:italic;'>Số tiền bằng chữ: ${escapeHtml(receipt.soTienBangChu)}</div>")
            }
            val cleanTabNote = receipt.ghiChu.trim().takeUnless { it.startsWith("ĐC khách:", ignoreCase = true) }.orEmpty()
            if (receipt.loiChao.isNotBlank() || cleanTabNote.isNotBlank()) {
                append("<hr style='border:0;border-top:1px dashed #94A3B8;margin:10px 0;'/>")
                append("<div style='text-align:center;font-size:11px;color:#475569;'>")
                if (receipt.loiChao.isNotBlank()) append("<div>${escapeHtml(receipt.loiChao)}</div>")
                if (cleanTabNote.isNotBlank()) append("<div>${escapeHtml(cleanTabNote)}</div>")
                append("</div>")
            }
            append("</div></body></html>")
        }
    }
}
