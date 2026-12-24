package com.kitsoft.quanlysan.printer

import android.graphics.*
import java.io.ByteArrayOutputStream
import java.text.DecimalFormat

/**
 * Bộ tạo hóa đơn Canvas Bitmap độ rộng chuẩn K58 (384 dots/pixels)
 * Đảm bảo 100% tiếng Việt có dấu sắc nét, căn lề chuẩn mực, không bao giờ bị lỗi font trên máy POS 58.
 */
object ReceiptCanvasRenderer {

    const val WIDTH_K58 = 384 // 48mm vùng in ở độ phân giải 203 DPI (8 dots/mm)
    const val WIDTH_K80 = 576 // 72mm vùng in khổ POS 80mm (8 dots/mm)
    private val moneyFormatter = DecimalFormat("#,###")

    private fun formatMoney(amount: Long): String {
        return ReceiptFormatHelper.formatComma(amount)
    }

    fun decodeLogoSafely(path: String, maxPx: Int = 240): Bitmap? {
        if (path.isBlank()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > maxPx * 2 || bounds.outHeight / sample > maxPx * 2) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(path, opts)
        }.getOrNull()
    }

    private fun wrapTextLines(text: String, paint: Paint, maxWidth: Float): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        val out = mutableListOf<String>()
        for (para in cleaned.split('\n')) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var cur = words.first()
            if (paint.measureText(cur) > maxWidth) {
                var buf = ""
                for (ch in cur) {
                    val next = buf + ch
                    if (buf.isNotEmpty() && paint.measureText(next) > maxWidth) {
                        out.add(buf)
                        buf = ch.toString()
                    } else {
                        buf = next
                    }
                }
                cur = buf
            }
            for (i in 1 until words.size) {
                val w = words[i]
                val cand = "$cur $w"
                if (paint.measureText(cand) <= maxWidth) {
                    cur = cand
                } else {
                    if (cur.isNotEmpty()) out.add(cur)
                    cur = w
                }
            }
            if (cur.isNotEmpty()) out.add(cur)
        }
        return out
    }

    fun estimateReceiptHeight(receipt: ReceiptData, widthPx: Int = WIDTH_K58): Int {
        return (layoutThermalReceipt(canvas = null, receipt = receipt, canvasWidth = widthPx) + 20f).toInt().coerceAtLeast(180)
    }

    /**
     * Render toàn bộ hóa đơn ra Bitmap đen trắng với bố cục gốc cho K58 (384px) hoặc K80 (576px)
     */
    fun renderReceiptBitmap(receipt: ReceiptData, widthPx: Int = WIDTH_K58): Bitmap {
        val targetWidth = widthPx.coerceIn(WIDTH_K58, WIDTH_K80)
        val exactHeight = estimateReceiptHeight(receipt, widthPx = targetWidth)
        val bitmap = Bitmap.createBitmap(targetWidth, exactHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        drawReceiptOnCanvas(canvas, receipt, widthPx = targetWidth)
        return bitmap
    }

    /**
     * Vẽ hóa đơn dạng bảng 5 cột gọn khít chuẩn máy POS 58 (384px) hoặc POS 80 (576px)
     */
    fun drawReceiptOnCanvas(canvas: Canvas, receipt: ReceiptData, widthPx: Int = WIDTH_K58): Float {
        return layoutThermalReceipt(canvas = canvas, receipt = receipt, canvasWidth = widthPx)
    }

    private fun layoutThermalReceipt(canvas: Canvas?, receipt: ReceiptData, canvasWidth: Int = WIDTH_K58): Float {
        val isPos80 = canvasWidth >= 500
        val effectiveW = if (isPos80) WIDTH_K80.toFloat() else WIDTH_K58.toFloat()
        val textDelta = if (isPos80) 6.5f else 0f
        val tfBold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        val tfNormal = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)

        fun makeTextPaint(size: Float, bold: Boolean, align: Paint.Align = Paint.Align.LEFT): Paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.BLACK
                textSize = size
                typeface = if (bold) tfBold else tfNormal
                textAlign = align
            }

        val solidRulePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 1.3f
            isAntiAlias = false
        }
        val rowHairlinePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 1f
            isAntiAlias = false
        }
        val shortDashPaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 1.4f
            pathEffect = DashPathEffect(floatArrayOf(5f, 3.5f), 0f)
            isAntiAlias = false
        }

        val leftX = if (isPos80) 10f else 6f
        val rightX = effectiveW - leftX
        val contentW = rightX - leftX // 556px (K80) hoặc 372px (K58)
        val centerX = effectiveW / 2f
        var y = if (isPos80) 18f else 16f

        fun drawCenteredLines(text: String, size: Float, bold: Boolean, lineGap: Float = 3f): Float {
            if (text.isBlank()) return 0f
            val p = makeTextPaint(size, bold, Paint.Align.CENTER)
            val lines = wrapTextLines(text, p, contentW)
            if (lines.isEmpty()) return 0f
            val fm = p.fontMetrics
            val lh = (fm.descent - fm.ascent) + lineGap
            for (ln in lines) {
                canvas?.drawText(ln, centerX, y - fm.ascent, p)
                y += lh
            }
            return lines.size * lh
        }

        fun drawShortCenteredDash(padTop: Float = 5f, padBottom: Float = 6f) {
            y += padTop
            val dashHalfW = if (isPos80) 128f else 86f
            canvas?.drawLine(centerX - dashHalfW, y, centerX + dashHalfW, y, shortDashPaint)
            y += padBottom
        }

        fun drawInlineBoldLabel(label: String, value: String, size: Float = 13.8f + textDelta) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val pBold = makeTextPaint(size, bold = true, align = Paint.Align.LEFT)
            val pNorm = makeTextPaint(size, bold = false, align = Paint.Align.LEFT)
            val fm = pNorm.fontMetrics
            val lh = (fm.descent - fm.ascent) + 3f
            val prefix = "$label "
            val prefixW = pBold.measureText(prefix)
            val firstLineAvail = (contentW - prefixW).coerceAtLeast(60f)
            val wrapped = wrapTextLines(cleanVal, pNorm, firstLineAvail)
            if (wrapped.isEmpty()) return
            val base0 = y - fm.ascent
            canvas?.drawText(prefix, leftX, base0, pBold)
            canvas?.drawText(wrapped.first(), leftX + prefixW, base0, pNorm)
            y += lh
            if (wrapped.size > 1) {
                val restText = wrapped.drop(1).joinToString(" ")
                val restLines = wrapTextLines(restText, pNorm, contentW)
                for (rl in restLines) {
                    canvas?.drawText(rl, leftX, y - fm.ascent, pNorm)
                    y += lh
                }
            }
        }

        // 1. Header Quán (căn giữa, gọn khít)
        drawCenteredLines(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), size = 19.5f + textDelta, bold = true, lineGap = 2f)
        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) {
            drawCenteredLines(addrLine, size = 14f + textDelta, bold = true, lineGap = 2f)
        }
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) {
            drawCenteredLines(phoneLine, size = 14f + textDelta, bold = true, lineGap = 2f)
        }

        drawShortCenteredDash(padTop = 5f, padBottom = 6f)

        // 2. Tiêu đề Hóa đơn, Số HĐ, Liên & Ngày
        drawCenteredLines(ReceiptFormatHelper.resolvedTitle(receipt), size = 18.5f + textDelta, bold = true, lineGap = 3f)
        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) {
            drawCenteredLines("Số : $invNo", size = 14.2f + textDelta, bold = true, lineGap = 2f)
        }
        val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
        if (lienText.isNotBlank()) {
            drawCenteredLines(lienText, size = 14.2f + textDelta, bold = true, lineGap = 2f)
        }
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) {
            drawCenteredLines("Ngày: $dateOnly", size = 14.2f + textDelta, bold = true, lineGap = 2f)
        }

        y += 5f

        // 3. Thông tin Giờ vào/ra, Bàn, Khách hàng, Thu ngân (nhãn đậm + giá trị thường liền dòng)
        val gVao = receipt.gioVao.trim()
        val gRa = receipt.gioRa.trim()
        if (gVao.isNotEmpty() && gRa.isNotEmpty()) {
            val pBold = makeTextPaint(13.2f + textDelta, bold = true)
            val pNorm = makeTextPaint(13.2f + textDelta, bold = false)
            val l1 = "Giờ vào: "
            val l2 = " Giờ ra: "
            val totalW = pBold.measureText(l1) + pNorm.measureText(gVao) + pBold.measureText(l2) + pNorm.measureText(gRa)
            if (totalW <= contentW) {
                val fm = pNorm.fontMetrics
                val base = y - fm.ascent
                var cx = leftX
                canvas?.drawText(l1, cx, base, pBold); cx += pBold.measureText(l1)
                canvas?.drawText(gVao, cx, base, pNorm); cx += pNorm.measureText(gVao)
                canvas?.drawText(l2, cx, base, pBold); cx += pBold.measureText(l2)
                canvas?.drawText(gRa, cx, base, pNorm)
                y += (fm.descent - fm.ascent) + 3f
            } else {
                drawInlineBoldLabel("Giờ vào:", gVao, size = 13.5f + textDelta)
                drawInlineBoldLabel("Giờ ra:", gRa, size = 13.5f + textDelta)
            }
        } else if (gVao.isNotEmpty()) {
            val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${receipt.thoiLuongChoi.trim()})" else ""
            drawInlineBoldLabel("Giờ vào:", gVao + extra)
        } else if (receipt.thoiLuongChoi.isNotBlank()) {
            drawInlineBoldLabel("Thời lượng:", receipt.thoiLuongChoi)
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val unitLabel = if (com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO) "Sân:" else "Bàn:"
            drawInlineBoldLabel(unitLabel, tableName)
        }
        drawInlineBoldLabel("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) {
            drawInlineBoldLabel("ĐC khách:", receipt.diaChiKhach)
        }
        if (receipt.thuNgan.isNotBlank()) {
            drawInlineBoldLabel("Thu ngân:", receipt.thuNgan)
        }
        if (receipt.maThietBi.isNotBlank()) {
            drawInlineBoldLabel("Mã TB:", receipt.maThietBi)
        }

        y += 5f

        // 4. Bảng mặt hàng: tự ẩn cột CK nếu tất cả món đều 0% (nhường chiều rộng cho Tên hàng)
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val slCenterX = if (isPos80) (rightX - 112f) else 280f
        val ckCenterX = if (hasItemCk) (if (isPos80) (rightX - 160f) else 242f) else 0f
        val priceRightX = if (hasItemCk) {
            if (isPos80) (rightX - 192f) else 222f
        } else {
            if (isPos80) (rightX - 152f) else 248f
        }
        val nameColW = (priceRightX - leftX - (if (isPos80) 100f else 66f)).coerceAtLeast(if (isPos80) 240f else 146f)
        val ttRightX = rightX

        canvas?.drawLine(leftX, y, rightX, y, solidRulePaint)
        y += 4f

        val pHeadL = makeTextPaint(13.5f + textDelta, bold = true, align = Paint.Align.LEFT)
        val pHeadC = makeTextPaint(13.5f + textDelta, bold = true, align = Paint.Align.CENTER)
        val pHeadR = makeTextPaint(13.5f + textDelta, bold = true, align = Paint.Align.RIGHT)
        val headFm = pHeadL.fontMetrics
        val headBase = y - headFm.ascent
        canvas?.drawText("Tên hàng", leftX, headBase, pHeadL)
        canvas?.drawText("Đ.giá", priceRightX, headBase, pHeadR)
        if (hasItemCk) {
            canvas?.drawText("CK", ckCenterX, headBase, pHeadC)
        }
        canvas?.drawText("SL", slCenterX, headBase, pHeadC)
        canvas?.drawText("TT", ttRightX, headBase, pHeadR)
        y += (headFm.descent - headFm.ascent) + 5f

        canvas?.drawLine(leftX, y, rightX, y, solidRulePaint)

        val pItemName = makeTextPaint(13.8f + textDelta, bold = isPos80, align = Paint.Align.LEFT)
        val pItemNumR = makeTextPaint(13.5f + textDelta, bold = isPos80, align = Paint.Align.RIGHT)
        val pItemCk = makeTextPaint(13.2f + textDelta, bold = isPos80, align = Paint.Align.CENTER)
        val pItemSl = makeTextPaint(13.8f + textDelta, bold = true, align = Paint.Align.CENTER)
        val itemFm = pItemName.fontMetrics
        val itemLineH = (itemFm.descent - itemFm.ascent) + 2f

        if (receipt.items.isEmpty()) {
            y += 6f
            drawCenteredLines("(Không có mặt hàng)", size = 13.5f, bold = false)
            y += 4f
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val rowPadV = 5.5f
                val nameLines = wrapTextLines(item.tenFood.ifBlank { "Hàng hóa" }, pItemName, nameColW)
                    .ifEmpty { listOf("Hàng hóa") }
                val textBlockH = nameLines.size * itemLineH
                val rowH = textBlockH + rowPadV * 2f
                val rowTop = y

                // Vẽ Tên hàng (tự xuống dòng gọn gàng nếu tên món dài nhiều từ)
                var lineY = rowTop + rowPadV - itemFm.ascent
                for (nl in nameLines) {
                    canvas?.drawText(nl, leftX, lineY, pItemName)
                    lineY += itemLineH
                }

                // Các cột số căn giữa theo chiều dọc của ô
                val numCenterBase = rowTop + rowH / 2f - (itemFm.ascent + itemFm.descent) / 2f
                val unitPriceStr = formatMoney(ReceiptFormatHelper.itemUnitPrice(item))
                val slStr = ReceiptFormatHelper.itemQuantityText(item)
                val ttStr = formatMoney(item.thanhTien)

                canvas?.drawText(unitPriceStr, priceRightX, numCenterBase, pItemNumR)
                if (hasItemCk) {
                    val ckStr = "${item.chietKhauPercent}%"
                    canvas?.drawText(ckStr, ckCenterX, numCenterBase, pItemCk)
                }
                canvas?.drawText(slStr, slCenterX, numCenterBase, pItemSl)
                canvas?.drawText(ttStr, ttRightX, numCenterBase, pItemNumR)

                y += rowH
                if (idx < receipt.items.lastIndex) {
                    canvas?.drawLine(leftX, y, rightX, y, rowHairlinePaint)
                }
            }
        }

        canvas?.drawLine(leftX, y, rightX, y, solidRulePaint)
        y += 6f

        // 5. Khối tổng kết thanh toán (nhãn đậm trái, số đậm phải, thẳng hàng tuyệt đối)
        fun drawSummaryRow(label: String, value: String, size: Float = 14.5f + textDelta) {
            val pL = makeTextPaint(size, bold = true, align = Paint.Align.LEFT)
            val pR = makeTextPaint(size, bold = true, align = Paint.Align.RIGHT)
            val fm = pL.fontMetrics
            val base = y - fm.ascent
            canvas?.drawText(label, leftX, base, pL)
            canvas?.drawText(value, rightX, base, pR)
            y += (fm.descent - fm.ascent) + 4.5f
        }

        val subtotal = ReceiptFormatHelper.resolvedSubtotal(receipt)
        if (receipt.tienGio > 0L) {
            drawSummaryRow("Tiền giờ", formatMoney(receipt.tienGio))
        }
        drawSummaryRow("Tổng thành tiền", formatMoney(subtotal))
        if (receipt.giamGia > 0L) {
            drawSummaryRow("Chiết khấu", "-${formatMoney(receipt.giamGia)}")
            val promoName = receipt.tenKhuyenMai.trim()
            if (promoName.isNotEmpty()) {
                var pSize = 11.2f + (textDelta * 0.5f)
                val minPSize = 8.5f
                var pTxt = "($promoName)"
                var pPaint = makeTextPaint(pSize, bold = false, align = Paint.Align.LEFT)
                while (pSize > minPSize && pPaint.measureText(pTxt) > contentW) {
                    pSize -= 0.7f
                    pPaint = makeTextPaint(pSize, bold = false, align = Paint.Align.LEFT)
                }
                while (pTxt.length > 3 && pPaint.measureText(pTxt) > contentW) {
                    pTxt = pTxt.dropLast(2) + "…"
                }
                val pFm = pPaint.fontMetrics
                canvas?.drawText(pTxt, leftX, y - pFm.ascent - 1.5f, pPaint)
                y += (pFm.descent - pFm.ascent) + 3.5f
            }
        }
        drawSummaryRow("Tổng cộng", formatMoney(receipt.tongCong), size = 15.8f + textDelta)

        if (receipt.daThuTien) {
            drawSummaryRow("Tiền khách trả", formatMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
            drawSummaryRow("Tiền thừa", formatMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
        } else if (receipt.daTamThu > 0L) {
            drawSummaryRow("Đã tạm thu", "-${formatMoney(receipt.daTamThu)}")
            drawSummaryRow("Còn phải thu", formatMoney(receipt.conPhaiThu), size = 15.5f + textDelta)
        }

        // 6. Chân trang căn giữa với đường đứt nét ngắn
        drawShortCenteredDash(padTop = 7f, padBottom = 7f)
        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            drawCenteredLines(line, size = 14.5f + textDelta, bold = true, lineGap = 2.5f)
        }
        val cleanNote = receipt.ghiChu.trim()
        if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
            drawCenteredLines(cleanNote, size = 13f + textDelta, bold = false, lineGap = 2f)
        }

        return y + 8f
    }

    /**
     * Chuyển đổi Bitmap Canvas sang chuỗi các lệnh ESC/POS Raster bit image (GS v 0)
     * Chia thành các dải (stripes) cao 24 dots (1152 bytes) để chống tràn RAM đệm và không gây sụt nguồn máy in nhiệt mini.
     */
    fun convertBitmapToEscPosBytes(bitmap: Bitmap, stripeHeight: Int = 24): List<ByteArray> {
        val width = bitmap.width // 384
        val height = bitmap.height
        val widthBytes = width / 8 // 48 bytes cho 384 dots

        val stripes = mutableListOf<ByteArray>()
        var yOffset = 0

        while (yOffset < height) {
            val currentStripeHeight = minOf(stripeHeight, height - yOffset)
            val stream = ByteArrayOutputStream()

            // Header lệnh ESC/POS Raster: GS v 0 0 xL xH yL yH
            stream.write(0x1D) // GS
            stream.write(0x76) // v
            stream.write(0x30) // 0
            stream.write(0x00) // m = 0 (Normal mode)

            // xL, xH (Số bytes ngang = 48)
            stream.write(widthBytes and 0xFF)
            stream.write((widthBytes shr 8) and 0xFF)

            // yL, yH (Chiều cao dải hiện tại)
            stream.write(currentStripeHeight and 0xFF)
            stream.write((currentStripeHeight shr 8) and 0xFF)

            // Quét từng pixel và đóng gói thành 1-Bit Monochrome
            for (y in yOffset until (yOffset + currentStripeHeight)) {
                for (b in 0 until widthBytes) {
                    var byteVal = 0
                    for (bit in 0 until 8) {
                        val x = b * 8 + bit
                        val pixel = bitmap.getPixel(x, y)
                        val r = (pixel shr 16) and 0xFF
                        val g = (pixel shr 8) and 0xFF
                        val blue = pixel and 0xFF
                        val luminance = (r * 299 + g * 587 + blue * 114) / 1000

                        // Điểm đen (Luminance < 165) -> bit = 1
                        if (luminance < 165) {
                            byteVal = byteVal or (1 shl (7 - bit))
                        }
                    }
                    stream.write(byteVal)
                }
            }

            stripes.add(stream.toByteArray())
            yOffset += currentStripeHeight
        }

        return stripes
    }

    /**
     * Vẽ mẫu Hóa đơn bán hàng dạng bảng 15+ dòng (A4/A5) trực tiếp lên Canvas PDF hệ thống Android.
     */
    fun drawTabularInvoiceA4OnCanvas(
        canvas: Canvas,
        pageWidth: Float,
        pageHeight: Float,
        receipt: ReceiptData,
        preloadedLogo: Bitmap? = null,
        isCompactA5: Boolean = false,
        isCompactRoll: Boolean = false
    ) {
        val marginX = when {
            isCompactRoll -> 12f
            isCompactA5 -> 18f
            else -> 28f
        }
        val marginY = when {
            isCompactRoll -> 12f
            isCompactA5 -> 18f
            else -> 26f
        }
        val w = (pageWidth - marginX * 2f).coerceAtLeast(if (isCompactRoll) 200f else 320f)
        val x0 = marginX
        var y = marginY

        val inkDark = Color.rgb(0x11, 0x18, 0x27)
        val inkMuted = Color.rgb(0x4B, 0x55, 0x63)
        val borderColor = Color.rgb(0x47, 0x55, 0x69)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkDark
        }
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = borderColor
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(0xF1, 0xF5, 0xF9)
            style = Paint.Style.FILL
        }
        val dottedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkMuted
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
            pathEffect = DashPathEffect(floatArrayOf(2.5f, 2.5f), 0f)
        }

        // 1. Header cửa hàng + Logo
        var textStartX = x0
        val bmp = preloadedLogo ?: decodeLogoSafely(receipt.logoPath)
        if (bmp != null) {
            val dst = RectF(x0, y, x0 + 68f, y + 46f)
            canvas.drawBitmap(bmp, null, dst, null)
            textStartX = x0 + 80f
        }
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 12.5f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = inkDark
        canvas.drawText(receipt.tenQuan.ifBlank { "TÊN CỬA HÀNG / CÔNG TY" }.uppercase(), textStartX, y + 14f, textPaint)

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 9.5f
        textPaint.color = inkMuted
        canvas.drawText("Địa chỉ: ${receipt.diaChi.ifBlank { "..." }}", textStartX, y + 28f, textPaint)
        canvas.drawText("Điện thoại: ${receipt.sdtHotline.ifBlank { "..." }}", textStartX, y + 41f, textPaint)
        y += 52f

        val dividerPaint = Paint().apply {
            color = Color.rgb(0xCB, 0xD5, 0xE1)
            strokeWidth = 0.8f
        }
        canvas.drawLine(x0, y, x0 + w, y, dividerPaint)
        y += 22f

        // 2. Tiêu đề HÓA ĐƠN BÁN HÀNG
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 16.5f
        textPaint.color = inkDark
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(receipt.tieuDe.ifBlank { "HÓA ĐƠN BÁN HÀNG" }.uppercase(), x0 + w / 2f, y, textPaint)
        y += 17f

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 10f
        val soHd = receipt.soHoaDonText.ifBlank { if (receipt.idHdon > 0L) receipt.idHdon.toString().padStart(4, '0') else "0001" }
        val tabLien = ReceiptFormatHelper.resolvedLienText(receipt)
        val tabSubMeta = buildString {
            append("Số HĐ:  $soHd          Ngày:  ${receipt.ngayIn}")
            if (tabLien.isNotBlank()) append("          $tabLien")
        }
        canvas.drawText(tabSubMeta, x0 + w / 2f, y, textPaint)
        y += 20f

        // 3. Thông tin khách hàng
        val splitX = x0 + w * 0.63f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.color = inkDark
        canvas.drawText("Khách hàng:", x0, y, textPaint)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(receipt.tenKhach, x0 + 66f, y, textPaint)
        canvas.drawLine(x0 + 64f, y + 3f, splitX - 10f, y + 3f, dottedPaint)

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("SĐT:", splitX, y, textPaint)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(receipt.sdtKhach, splitX + 28f, y, textPaint)
        canvas.drawLine(splitX + 26f, y + 3f, x0 + w, y + 3f, dottedPaint)
        y += 18f

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("Địa chỉ:", x0, y, textPaint)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        canvas.drawText(receipt.diaChiKhach, x0 + 46f, y, textPaint)
        canvas.drawLine(x0 + 44f, y + 3f, x0 + w, y + 3f, dottedPaint)
        y += 14f

        // 4. Bảng chi tiết hàng hóa
        val minDefaultRows = when {
            isCompactRoll -> maxOf(1, receipt.items.size)
            isCompactA5 -> 10
            else -> 15
        }
        val totalRows = maxOf(minDefaultRows, receipt.items.size)
        val availTableH = (pageHeight - y - 78f).coerceAtLeast(if (isCompactRoll) 60f else 180f)
        val headerH = if (isCompactRoll) 18f else 22f
        val rowH = if (isCompactRoll) 17f else ((availTableH - headerH) / totalRows.toFloat()).coerceIn(13.5f, 20f)

        val colStt = 32f
        val colDvt = 48f
        val colQty = 54f
        val colPrice = 76f
        val colAmount = 86f
        val colName = (w - colStt - colDvt - colQty - colPrice - colAmount).coerceAtLeast(100f)
        val colWidths = floatArrayOf(colStt, colName, colDvt, colQty, colPrice, colAmount)
        val headers = arrayOf("STT", "Tên hàng hóa / Dịch vụ", "ĐVT", "Số lượng", "Đơn giá", "Thành tiền")

        canvas.drawRect(x0, y, x0 + w, y + headerH, fillPaint)
        canvas.drawRect(x0, y, x0 + w, y + headerH, borderPaint)

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 9.2f
        textPaint.color = inkDark
        var cx = x0
        for (c in headers.indices) {
            val cw = colWidths[c]
            if (c > 0) canvas.drawLine(cx, y, cx, y + headerH, borderPaint)
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText(headers[c], cx + cw / 2f, y + 14.5f, textPaint)
            cx += cw
        }
        y += headerH

        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 9f
        for (r in 0 until totalRows) {
            canvas.drawRect(x0, y, x0 + w, y + rowH, borderPaint)
            val item = receipt.items.getOrNull(r)
            var rx = x0
            val baselineY = y + rowH * 0.72f
            for (c in colWidths.indices) {
                val cw = colWidths[c]
                if (c > 0) canvas.drawLine(rx, y, rx, y + rowH, borderPaint)
                val text = when (c) {
                    0 -> (r + 1).toString()
                    1 -> item?.tenFood.orEmpty()
                    2 -> item?.dviTinh.orEmpty()
                    3 -> if (item != null) item.soLuongDisplay.ifBlank { item.soLuong.toString() } else ""
                    4 -> if (item != null && item.donGia > 0L) formatMoney(item.donGia) else ""
                    5 -> if (item != null && (item.thanhTien > 0L || item.tenFood.isNotBlank())) formatMoney(item.thanhTien) else ""
                    else -> ""
                }
                if (text.isNotEmpty()) {
                    when (c) {
                        0, 2, 3 -> {
                            textPaint.textAlign = Paint.Align.CENTER
                            canvas.drawText(text, rx + cw / 2f, baselineY, textPaint)
                        }
                        4, 5 -> {
                            textPaint.textAlign = Paint.Align.RIGHT
                            canvas.drawText(text, rx + cw - 5f, baselineY, textPaint)
                        }
                        else -> {
                            textPaint.textAlign = Paint.Align.LEFT
                            var clipped = text
                            while (clipped.length > 3 && textPaint.measureText(clipped) > cw - 10f) {
                                clipped = clipped.dropLast(2) + "…"
                            }
                            canvas.drawText(clipped, rx + 5f, baselineY, textPaint)
                        }
                    }
                }
                rx += cw
            }
            y += rowH
        }

        // 5. Tổng cộng & Số tiền bằng chữ
        y += 20f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        textPaint.textSize = 11f
        textPaint.color = inkDark
        val totalBoxW = 135f
        val totalBoxX = x0 + w - totalBoxW
        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("TỔNG CỘNG THANH TOÁN:", totalBoxX - 12f, y, textPaint)
        canvas.drawText("${formatMoney(receipt.tongCong)} đ", x0 + w - 2f, y, textPaint)
        val totalLinePaint = Paint().apply {
            color = inkDark
            strokeWidth = 1.4f
        }
        canvas.drawLine(totalBoxX, y + 4f, x0 + w, y + 4f, totalLinePaint)

        y += 19f
        val bangChu = receipt.soTienBangChu.ifBlank {
            com.kitsoft.quanlysan.utils.docSoTienBangChu(receipt.tongCong)
        }
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        textPaint.textSize = 9.5f
        val prefix = "Số tiền viết bằng chữ: "
        val pw = textPaint.measureText(prefix)
        canvas.drawText(prefix, x0, y, textPaint)
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText(bangChu, x0 + pw, y, textPaint)
    }

    /**
     * Kết xuất ảnh Hóa đơn độ phân giải cao (1080px ngang, giấy hóa đơn POS trắng sắc nét 5 cột liền mạch)
     * chuyên dùng để gửi cho khách qua Zalo, Messenger, Facebook, Telegram...
     */
    fun renderSocialShareBitmap(receipt: ReceiptData): Bitmap {
        val canvasW = 1080
        val outerPad = 32f
        val cardX = outerPad
        val cardW = canvasW - outerPad * 2f
        val innerPad = 28f
        val contentW = cardW - innerPad * 2f
        val scale = contentW / WIDTH_K58.toFloat()

        val logoBmp = decodeLogoSafely(receipt.logoPath, maxPx = 220)
        var logoDrawW = 0f
        var logoDrawH = 0f
        var logoBlockH = 0f
        if (logoBmp != null && logoBmp.width > 0 && logoBmp.height > 0) {
            val maxLogoPx = 128f
            val sc = minOf(maxLogoPx / logoBmp.width.toFloat(), maxLogoPx / logoBmp.height.toFloat())
            logoDrawW = logoBmp.width * sc
            logoDrawH = logoBmp.height * sc
            logoBlockH = logoDrawH + 14f
        }

        val thermalBaseH = layoutThermalReceipt(canvas = null, receipt = receipt, canvasWidth = WIDTH_K58)
        val scaledBodyH = thermalBaseH * scale
        val cardH = innerPad + logoBlockH + scaledBodyH + innerPad
        val finalH = (outerPad * 2f + cardH).toInt().coerceAtLeast(480)

        val outBmp = Bitmap.createBitmap(canvasW, finalH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)
        canvas.drawColor(Color.rgb(241, 245, 249))

        val cardRect = RectF(cardX, outerPad, cardX + cardW, outerPad + cardH)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.rgb(252, 252, 250)
        }
        canvas.drawRoundRect(cardRect, 20f, 20f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = Color.rgb(203, 213, 225)
        canvas.drawRoundRect(cardRect, 20f, 20f, p)

        var bodyTopY = outerPad + innerPad
        if (logoBmp != null && logoDrawW > 0f && logoDrawH > 0f) {
            val lx = cardX + (cardW - logoDrawW) / 2f
            canvas.drawBitmap(
                logoBmp,
                null,
                RectF(lx, bodyTopY, lx + logoDrawW, bodyTopY + logoDrawH),
                Paint(Paint.FILTER_BITMAP_FLAG)
            )
            bodyTopY += logoBlockH
        }

        canvas.save()
        canvas.translate(cardX + innerPad, bodyTopY)
        canvas.scale(scale, scale)
        layoutThermalReceipt(canvas = canvas, receipt = receipt, canvasWidth = WIDTH_K58)
        canvas.restore()

        runCatching { logoBmp?.recycle() }
        return outBmp
    }
}
