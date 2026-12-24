package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.utils.docSoTienBangChu
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import javax.imageio.ImageIO

/**
 * Bộ vẽ hóa đơn đồ họa Bitmap chuẩn K58 (384 dots) & K80 (576 dots) trên Windows / Desktop,
 * và đóng gói thành các dải lệnh ESC/POS Raster Bit Image (`GS v 0`).
 *
 * Đảm bảo khi in qua Bluetooth từ máy tính ra các dòng máy in nhiệt K58 / K80:
 * - 100% tiếng Việt có dấu sắc nét, không phụ thuộc bảng mã font Trung Quốc trong ROM máy in.
 * - Bố cục bảng 5 cột (`Tên hàng | Đ.giá | CK | SL | TT`) có đường kẻ ngang mảnh 1px liền mạch từng dòng,
 *   khớp 1:1 với bản xem trước trên màn hình và mẫu phiếu POS thương mại.
 */
internal object DesktopThermalRasterRenderer {

    const val WIDTH_K58 = 384
    const val WIDTH_K80 = 576

    private fun fmtMoney(amount: Long): String = ReceiptFormatHelper.formatComma(amount)

    private fun fitSingleLineWithEllipsis(g: Graphics2D, text: String, fontFamily: String, startSize: Int, minSize: Int, maxWidth: Int): Pair<Font, String> {
        var sz = startSize
        while (sz >= minSize) {
            val f = Font(fontFamily, Font.PLAIN, sz)
            if (g.getFontMetrics(f).stringWidth(text) <= maxWidth) {
                return f to text
            }
            sz--
        }
        val f = Font(fontFamily, Font.PLAIN, minSize)
        val fm = g.getFontMetrics(f)
        var clipped = text
        while (clipped.length > 3 && fm.stringWidth(clipped) > maxWidth) {
            clipped = clipped.dropLast(2) + "…"
        }
        return f to clipped
    }

    private fun loadLogoSafe(logoPath: String): BufferedImage? {
        val raw = logoPath.trim()
        if (raw.isEmpty()) return null
        return runCatching {
            val direct = File(raw)
            if (direct.exists() && direct.isFile) ImageIO.read(direct) else null
        }.getOrNull()
    }

    private fun wrapTextLines(g: Graphics2D, text: String, font: Font, maxWidth: Int): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        val fm = g.getFontMetrics(font)
        val out = mutableListOf<String>()
        for (para in cleaned.split('\n')) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var cur = words.first()
            if (fm.stringWidth(cur) > maxWidth) {
                var buf = ""
                for (ch in cur) {
                    val next = buf + ch
                    if (buf.isNotEmpty() && fm.stringWidth(next) > maxWidth) {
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
                if (fm.stringWidth(cand) <= maxWidth) {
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

    private fun wrapTextLinesDouble(g: Graphics2D, text: String, font: Font, maxWidth: Double): List<String> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return emptyList()
        val fm = g.getFontMetrics(font)
        val out = mutableListOf<String>()
        for (para in cleaned.split('\n')) {
            val trimmed = para.trim()
            if (trimmed.isEmpty()) continue
            val words = trimmed.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (words.isEmpty()) continue
            var cur = words.first()
            if (fm.stringWidth(cur) > maxWidth) {
                var buf = ""
                for (ch in cur) {
                    val next = buf + ch
                    if (buf.isNotEmpty() && fm.stringWidth(next) > maxWidth) {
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
                if (fm.stringWidth(cand) <= maxWidth) {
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

    /**
     * Vẽ hóa đơn dạng vector trực tiếp lên `Graphics2D` của Windows `PrinterJob` ở độ phân giải gốc máy in (203 DPI),
     * KHÔNG qua trung gian ảnh Bitmap thu nhỏ và TẮT khử răng cưa xám (`TEXT_ANTIALIAS_OFF`),
     * giúp chữ to rõ, đen đậm tuyệt đối trên mọi máy in nhiệt POS 58mm / 80mm.
     */
    fun drawVectorThermalReceipt(
        g: Graphics2D,
        leftX: Double,
        topY: Double,
        contentWidth: Double,
        receipt: ReceiptData,
        isPos80: Boolean,
        draw: Boolean
    ): Double {
        // Bắt buộc TEXT_ANTIALIAS_OFF + Stroke đen đặc để đầu in nhiệt 1-bit không bị đứt nét hay mờ xám
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF)

        val fontFamily = Font.SANS_SERIF
        val rightX = leftX + contentWidth
        val centerX = leftX + contentWidth / 2.0
        var y = topY

        val szStore = if (isPos80) 13 else 10
        val szSubHeader = if (isPos80) 9 else 7
        val szTitle = if (isPos80) 12 else 9
        val szMeta = if (isPos80) 9 else 7
        val szTableHead = if (isPos80) 9 else 7
        val szItemName = if (isPos80) 9 else 7
        val szItemNum = if (isPos80) 9 else 7
        val szSummary = if (isPos80) 10 else 8
        val szTotal = if (isPos80) 11 else 9
        val szFooter = if (isPos80) 9 else 7

        fun drawCentered(text: String, size: Int, style: Int, lineGap: Double = 1.5) {
            if (text.isBlank()) return
            val font = Font(fontFamily, style, size)
            val lines = wrapTextLinesDouble(g, text, font, contentWidth)
            if (lines.isEmpty()) return
            val fm = g.getFontMetrics(font)
            val lh = fm.ascent + fm.descent + lineGap
            if (draw) {
                g.font = font
                g.color = Color.BLACK
            }
            for (ln in lines) {
                if (draw) {
                    val sw = fm.stringWidth(ln)
                    g.drawString(ln, (centerX - sw / 2.0).toFloat(), (y + fm.ascent).toFloat())
                }
                y += lh
            }
        }

        fun drawRule(thickness: Float = 0.85f) {
            if (draw) {
                g.color = Color.BLACK
                g.stroke = BasicStroke(thickness)
                g.drawLine(leftX.toInt(), y.toInt(), rightX.toInt(), y.toInt())
            }
        }

        fun drawShortDash(padTop: Double = 4.0, padBottom: Double = 5.0) {
            y += padTop
            if (draw) {
                g.color = Color.BLACK
                g.stroke = BasicStroke(0.9f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, floatArrayOf(3.5f, 2.5f), 0f)
                val halfW = contentWidth * 0.24
                g.drawLine((centerX - halfW).toInt(), y.toInt(), (centerX + halfW).toInt(), y.toInt())
            }
            y += padBottom
        }

        fun drawInlineBoldMeta(label: String, value: String) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val fBold = Font(fontFamily, Font.BOLD, szMeta)
            val fVal = Font(fontFamily, Font.BOLD, szMeta)
            val fmB = g.getFontMetrics(fBold)
            val fmV = g.getFontMetrics(fVal)
            val lh = fmV.ascent + fmV.descent + 1.5
            val prefix = "$label "
            val pw = fmB.stringWidth(prefix).toDouble()
            val firstAvail = (contentWidth - pw).coerceAtLeast(35.0)
            val lines = wrapTextLinesDouble(g, cleanVal, fVal, firstAvail)
            if (lines.isEmpty()) return

            if (draw) {
                g.color = Color.BLACK
                g.font = fBold
                g.drawString(prefix, leftX.toFloat(), (y + fmV.ascent).toFloat())
                g.font = fVal
                g.drawString(lines.first(), (leftX + pw).toFloat(), (y + fmV.ascent).toFloat())
            }
            y += lh
            if (lines.size > 1) {
                val rest = wrapTextLinesDouble(g, lines.drop(1).joinToString(" "), fVal, contentWidth)
                for (rl in rest) {
                    if (draw) {
                        g.font = fVal
                        g.drawString(rl, leftX.toFloat(), (y + fmV.ascent).toFloat())
                    }
                    y += lh
                }
            }
        }

        // 1. Header quán
        drawCentered(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), szStore, Font.BOLD, 1.5)
        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) drawCentered(addrLine, szSubHeader, Font.BOLD, 1.2)
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) drawCentered(phoneLine, szSubHeader, Font.BOLD, 1.2)

        drawShortDash(4.0, 5.0)

        // 2. Tiêu đề Hóa đơn, Số HĐ, Liên & Ngày
        drawCentered(ReceiptFormatHelper.resolvedTitle(receipt), szTitle, Font.BOLD, 1.5)
        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) drawCentered("Số : $invNo", szSubHeader, Font.BOLD, 1.2)
        val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
        if (lienText.isNotBlank()) drawCentered(lienText, szSubHeader, Font.BOLD, 1.2)
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) drawCentered("Ngày: $dateOnly", szSubHeader, Font.BOLD, 1.2)

        y += 4.0

        // 3. Thông tin Giờ vào/ra, Bàn, Khách hàng, Thu ngân (canh đều 2 bên: nhãn trái - giá trị phải)
        fun drawJustifiedMeta(label: String, value: String) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val fLabel = Font(fontFamily, Font.BOLD, szMeta)
            val fVal = Font(fontFamily, Font.BOLD, szMeta)
            val fmL = g.getFontMetrics(fLabel)
            val fmV = g.getFontMetrics(fVal)
            val lh = fmV.ascent + fmV.descent + 1.5
            val labelW = fmL.stringWidth(label).toDouble()
            val gap = 6.0
            val maxRightW = (contentWidth - labelW - gap).coerceAtLeast(35.0)
            val valLines = wrapTextLinesDouble(g, cleanVal, fVal, maxRightW)
            if (valLines.isEmpty()) return

            if (draw) {
                g.color = Color.BLACK
                g.font = fLabel
                g.drawString(label, leftX.toFloat(), (y + fmL.ascent).toFloat())
                g.font = fVal
                val firstW = fmV.stringWidth(valLines.first())
                g.drawString(valLines.first(), (rightX - firstW).toFloat(), (y + fmV.ascent).toFloat())
            }
            y += lh
            for (i in 1 until valLines.size) {
                if (draw) {
                    g.color = Color.BLACK
                    g.font = fVal
                    val w = fmV.stringWidth(valLines[i])
                    g.drawString(valLines[i], (rightX - w).toFloat(), (y + fmV.ascent).toFloat())
                }
                y += lh
            }
        }

        val gVao = receipt.gioVao.trim()
        val gRa = receipt.gioRa.trim()
        if (gVao.isNotEmpty() && gRa.isNotEmpty()) {
            drawJustifiedMeta("Giờ vào:", gVao)
            drawJustifiedMeta("Giờ ra:", gRa)
        } else if (gVao.isNotEmpty()) {
            val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${receipt.thoiLuongChoi.trim()})" else ""
            drawJustifiedMeta("Giờ vào:", gVao + extra)
        } else if (receipt.thoiLuongChoi.isNotBlank()) {
            drawJustifiedMeta("Thời lượng:", receipt.thoiLuongChoi)
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val unitLabel = if (AppConfig.businessModel == BusinessModel.SAN_THE_THAO) "Sân:" else "Bàn:"
            drawJustifiedMeta(unitLabel, tableName)
        }
        drawJustifiedMeta("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) drawJustifiedMeta("ĐC khách:", receipt.diaChiKhach)
        if (receipt.thuNgan.isNotBlank()) drawJustifiedMeta("Thu ngân:", receipt.thuNgan)
        if (receipt.maThietBi.isNotBlank()) drawJustifiedMeta("Mã TB:", receipt.maThietBi)

        y += 4.0

        // 4. Bảng mặt hàng: tự ẩn cột CK nếu tất cả món đều 0%
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val fHead = Font(fontFamily, Font.BOLD, szTableHead)
        val fItemName = Font(fontFamily, Font.BOLD, szItemName)
        val fItemNum = Font(fontFamily, Font.BOLD, szItemNum)
        val fmHead = g.getFontMetrics(fHead)
        val fmItem = g.getFontMetrics(fItemName)
        val fmNum = g.getFontMetrics(fItemNum)

        val maxTtW = maxOf(
            fmHead.stringWidth("TT"),
            receipt.items.maxOfOrNull { fmNum.stringWidth(fmtMoney(it.thanhTien)) } ?: 0
        )
        val maxSlW = maxOf(
            fmHead.stringWidth("SL"),
            receipt.items.maxOfOrNull { fmNum.stringWidth(ReceiptFormatHelper.itemQuantityText(it)) } ?: 0
        )
        val maxCkW = if (hasItemCk) {
            maxOf(
                fmHead.stringWidth("CK"),
                receipt.items.maxOfOrNull { fmNum.stringWidth("${it.chietKhauPercent}%") } ?: 0
            )
        } else 0
        val maxDgW = maxOf(
            fmHead.stringWidth("Đ.giá"),
            receipt.items.maxOfOrNull { fmNum.stringWidth(fmtMoney(ReceiptFormatHelper.itemUnitPrice(it))) } ?: 0
        )
        val colGap = if (isPos80) 5.5 else 3.5
        val ttColW = (maxTtW + 2.0).coerceAtLeast(if (isPos80) 36.0 else 28.0)
        val slColW = (maxSlW + 4.0).coerceAtLeast(if (isPos80) 16.0 else 13.0)
        val ckColW = if (hasItemCk) (maxCkW + 4.0).coerceAtLeast(if (isPos80) 18.0 else 14.0) else 0.0
        val dgColW = (maxDgW + 2.0).coerceAtLeast(if (isPos80) 32.0 else 26.0)

        val ttRightX = rightX
        val slCenterX = ttRightX - ttColW - colGap - slColW / 2.0
        val ckCenterX = if (hasItemCk) slCenterX - slColW / 2.0 - colGap - ckColW / 2.0 else 0.0
        val priceRightX = if (hasItemCk) {
            ckCenterX - ckColW / 2.0 - colGap
        } else {
            slCenterX - slColW / 2.0 - colGap
        }
        val nameColW = (priceRightX - dgColW - colGap - leftX).coerceAtLeast(if (isPos80) 64.0 else 44.0)

        drawRule(1.0f)
        y += 2.5

        if (draw) {
            g.color = Color.BLACK
            g.font = fHead
            val hb = (y + fmHead.ascent).toFloat()
            g.drawString("Tên hàng", leftX.toFloat(), hb)
            g.drawString("Đ.giá", (priceRightX - fmHead.stringWidth("Đ.giá")).toFloat(), hb)
            if (hasItemCk) {
                g.drawString("CK", (ckCenterX - fmHead.stringWidth("CK") / 2.0).toFloat(), hb)
            }
            g.drawString("SL", (slCenterX - fmHead.stringWidth("SL") / 2.0).toFloat(), hb)
            g.drawString("TT", (ttRightX - fmHead.stringWidth("TT")).toFloat(), hb)
        }
        y += fmHead.ascent + fmHead.descent + 3.0
        drawRule(0.95f)

        val itemLineH = fmItem.ascent + fmItem.descent + 1.5

        if (receipt.items.isEmpty()) {
            y += 4.0
            drawCentered("(Không có mặt hàng)", szItemName, Font.BOLD)
            y += 3.0
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val padV = 3.5
                val nameLines = wrapTextLinesDouble(g, item.tenFood.ifBlank { "Hàng hóa" }, fItemName, nameColW)
                    .ifEmpty { listOf("Hàng hóa") }
                val rowH = nameLines.size * itemLineH + padV * 2.0
                val rowTop = y

                if (draw) {
                    g.color = Color.BLACK
                    g.font = fItemName
                    var ly = rowTop + padV + fmItem.ascent
                    for (nl in nameLines) {
                        g.drawString(nl, leftX.toFloat(), ly.toFloat())
                        ly += itemLineH
                    }

                    val numBase = (rowTop + (rowH - (fmNum.ascent + fmNum.descent)) / 2.0 + fmNum.ascent).toFloat()
                    val dgStr = fmtMoney(ReceiptFormatHelper.itemUnitPrice(item))
                    val ckStr = "${item.chietKhauPercent}%"
                    val slStr = ReceiptFormatHelper.itemQuantityText(item)
                    val ttStr = fmtMoney(item.thanhTien)

                    g.font = fItemNum
                    g.drawString(dgStr, (priceRightX - fmNum.stringWidth(dgStr)).toFloat(), numBase)
                    if (hasItemCk) {
                        val ckStr = "${item.chietKhauPercent}%"
                        g.drawString(ckStr, (ckCenterX - fmNum.stringWidth(ckStr) / 2.0).toFloat(), numBase)
                    }
                    g.drawString(slStr, (slCenterX - fmNum.stringWidth(slStr) / 2.0).toFloat(), numBase)
                    g.drawString(ttStr, (ttRightX - fmNum.stringWidth(ttStr)).toFloat(), numBase)
                }

                y += rowH
                if (idx < receipt.items.lastIndex) {
                    drawRule(0.6f)
                }
            }
        }

        drawRule(1.0f)
        y += 4.0

        // 5. Tổng kết thanh toán
        fun drawSumRow(label: String, value: String, size: Int = szSummary) {
            val fSum = Font(fontFamily, Font.BOLD, size)
            val fmS = g.getFontMetrics(fSum)
            if (draw) {
                g.color = Color.BLACK
                g.font = fSum
                val sb = (y + fmS.ascent).toFloat()
                g.drawString(label, leftX.toFloat(), sb)
                g.drawString(value, (rightX - fmS.stringWidth(value)).toFloat(), sb)
            }
            y += fmS.ascent + fmS.descent + 2.5
        }

        if (receipt.tienGio > 0L) drawSumRow("Tiền giờ", fmtMoney(receipt.tienGio))
        drawSumRow("Tổng thành tiền", fmtMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)))
        if (receipt.giamGia > 0L) {
            drawSumRow("Chiết khấu", "-${fmtMoney(receipt.giamGia)}")
            val promoName = receipt.tenKhuyenMai.trim()
            if (promoName.isNotEmpty()) {
                val (pFont, pText) = fitSingleLineWithEllipsis(
                    g, "($promoName)", fontFamily,
                    startSize = if (isPos80) 7 else 6,
                    minSize = 5,
                    maxWidth = contentWidth.toInt().coerceAtLeast(60)
                )
                val fmP = g.getFontMetrics(pFont)
                if (draw) {
                    g.color = Color.BLACK
                    g.font = pFont
                    g.drawString(pText, leftX.toFloat(), (y + fmP.ascent - 1.5).toFloat())
                }
                y += fmP.ascent + fmP.descent + 1.5
            }
        }
        drawSumRow("Tổng cộng", fmtMoney(receipt.tongCong), szTotal)

        if (receipt.daThuTien) {
            drawSumRow("Tiền khách trả", fmtMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
            drawSumRow("Tiền thừa", fmtMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
        } else if (receipt.daTamThu > 0L) {
            drawSumRow("Đã tạm thu", "-${fmtMoney(receipt.daTamThu)}")
            drawSumRow("Còn phải thu", fmtMoney(receipt.conPhaiThu), szTotal)
        }

        // 6. Chân trang
        drawShortDash(5.0, 5.0)
        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
            drawCentered(ln, szFooter, Font.BOLD, 1.2)
        }
        val cleanNote = receipt.ghiChu.trim()
        if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
            drawCentered(cleanNote, szFooter, Font.BOLD, 1.2)
        }

        return (y - topY) + 6.0
    }

    /**
     * Kết xuất phiếu POS 58 (384px) hoặc POS 80 (576px) thành ảnh đen trắng 1-bit độ tương phản tối đa cho đầu in nhiệt 203 DPI.
     * Độ dài ảnh co giãn tự động theo số dòng món (không bao giờ bị cắt ngang bill dài).
     * Bố cục: Header & Chân trang canh giữa; Thông tin đơn, bảng 5 cột & Tổng kết canh đều 2 bên.
     */
    fun renderThermalReceiptImage(receipt: ReceiptData, widthPx: Int = WIDTH_K58): BufferedImage {
        val targetWidth = widthPx.coerceIn(WIDTH_K58, WIDTH_K80)
        val preloadedLogo = if (receipt.isTabularInvoiceLayout) loadLogoSafe(receipt.logoPath) else null
        val probe = BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB)
        val probeG = probe.createGraphics()
        val baseHeight = try {
            if (receipt.isTabularInvoiceLayout) {
                layoutOrDrawTabularThermal(probeG, receipt, preloadedLogo, draw = false, canvasWidth = targetWidth)
            } else {
                layoutOrDraw(probeG, receipt, draw = false, canvasWidth = targetWidth)
            }
        } finally {
            probeG.dispose()
        }

        val finalHeight = (baseHeight + 16).coerceAtLeast(180)
        val outImg = BufferedImage(targetWidth, finalHeight, BufferedImage.TYPE_INT_RGB)
        val g2 = outImg.createGraphics()
        try {
            g2.color = Color.WHITE
            g2.fillRect(0, 0, targetWidth, finalHeight)
            if (receipt.isTabularInvoiceLayout) {
                layoutOrDrawTabularThermal(g2, receipt, preloadedLogo, draw = true, canvasWidth = targetWidth)
            } else {
                layoutOrDraw(g2, receipt, draw = true, canvasWidth = targetWidth)
            }
        } finally {
            g2.dispose()
        }
        return outImg
    }

    /**
     * Mẫu Hóa đơn bán hàng (Bảng có khung viền) thu gọn chuẩn xác theo khổ POS 80 (`576px`) hoặc POS 58 (`384px`).
     */
    private fun layoutOrDrawTabularThermal(
        g: Graphics2D,
        receipt: ReceiptData,
        preloadedLogo: BufferedImage?,
        draw: Boolean,
        canvasWidth: Int = WIDTH_K80
    ): Int {
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF)

        val isPos80 = canvasWidth >= 500
        val fontFamily = Font.SANS_SERIF
        val leftX = if (isPos80) 6 else 4
        val rightX = canvasWidth - leftX
        val contentW = rightX - leftX
        val centerX = canvasWidth / 2
        var y = if (isPos80) 12 else 8

        val szStore = if (isPos80) 30 else 19
        val szStoreSub = if (isPos80) 21 else 14
        val szTitle = if (isPos80) 30 else 19
        val szMeta = if (isPos80) 22 else 14
        val szHead = if (isPos80) 20 else 13
        val szCell = if (isPos80) 21 else 13
        val szTotal = if (isPos80) 26 else 16
        val szWords = if (isPos80) 20 else 13

        val fStore = Font(fontFamily, Font.BOLD, szStore)
        val fSub = Font(fontFamily, Font.BOLD, szStoreSub)
        val fmStore = g.getFontMetrics(fStore)
        val fmSub = g.getFontMetrics(fSub)
        val shopTitle = receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase()
        val addrStr = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        val phoneStr = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)

        if (preloadedLogo != null && preloadedLogo.width > 0 && preloadedLogo.height > 0) {
            val maxLogo = if (isPos80) 88 else 56
            val sc = minOf(maxLogo.toDouble() / preloadedLogo.width, maxLogo.toDouble() / preloadedLogo.height)
            val lw = (preloadedLogo.width * sc).toInt().coerceAtLeast(1)
            val lh = (preloadedLogo.height * sc).toInt().coerceAtLeast(1)
            val textX = leftX + lw + (if (isPos80) 12 else 8)
            val textW = (rightX - textX).coerceAtLeast(120)
            val titleLines = wrapTextLines(g, shopTitle, fStore, textW)
            val addrLines = if (addrStr.isNotBlank()) wrapTextLines(g, addrStr, fSub, textW) else emptyList()
            val phoneLines = if (phoneStr.isNotBlank()) wrapTextLines(g, phoneStr, fSub, textW) else emptyList()
            val storeLh = fmStore.ascent + fmStore.descent + 2
            val subLh = fmSub.ascent + fmSub.descent + 2
            val textBlockH = titleLines.size * storeLh + (addrLines.size + phoneLines.size) * subLh
            val blockH = maxOf(lh, textBlockH)

            if (draw) {
                g.drawImage(preloadedLogo, leftX, y + (blockH - lh) / 2, lw, lh, null)
                g.color = Color.BLACK
                var ty = y
                g.font = fStore
                titleLines.forEach { ln -> g.drawString(ln, textX, ty + fmStore.ascent); ty += storeLh }
                g.font = fSub
                addrLines.forEach { ln -> g.drawString(ln, textX, ty + fmSub.ascent); ty += subLh }
                phoneLines.forEach { ln -> g.drawString(ln, textX, ty + fmSub.ascent); ty += subLh }
            }
            y += blockH + 8
        } else {
            val titleLines = wrapTextLines(g, shopTitle, fStore, contentW)
            val addrLines = if (addrStr.isNotBlank()) wrapTextLines(g, addrStr, fSub, contentW) else emptyList()
            val phoneLines = if (phoneStr.isNotBlank()) wrapTextLines(g, phoneStr, fSub, contentW) else emptyList()
            val storeLh = fmStore.ascent + fmStore.descent + 2
            val subLh = fmSub.ascent + fmSub.descent + 2
            g.color = Color.BLACK
            titleLines.forEach { ln ->
                if (draw) { g.font = fStore; g.drawString(ln, centerX - fmStore.stringWidth(ln) / 2, y + fmStore.ascent) }
                y += storeLh
            }
            addrLines.forEach { ln ->
                if (draw) { g.font = fSub; g.drawString(ln, centerX - fmSub.stringWidth(ln) / 2, y + fmSub.ascent) }
                y += subLh
            }
            phoneLines.forEach { ln ->
                if (draw) { g.font = fSub; g.drawString(ln, centerX - fmSub.stringWidth(ln) / 2, y + fmSub.ascent) }
                y += subLh
            }
            y += 6
        }

        if (draw) {
            g.color = Color.BLACK
            g.stroke = BasicStroke(if (isPos80) 2.2f else 1.5f)
            g.drawLine(leftX, y, rightX, y)
        }
        y += if (isPos80) 10 else 6

        val fTitle = Font(fontFamily, Font.BOLD, szTitle)
        val fmTitle = g.getFontMetrics(fTitle)
        val titleText = ReceiptFormatHelper.resolvedTitle(receipt)
        wrapTextLines(g, titleText, fTitle, contentW).forEach { ln ->
            if (draw) {
                g.color = Color.BLACK
                g.font = fTitle
                g.drawString(ln, centerX - fmTitle.stringWidth(ln) / 2, y + fmTitle.ascent)
            }
            y += fmTitle.ascent + fmTitle.descent + 3
        }

        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        val subLine = listOfNotNull(
            invNo.takeIf { it.isNotBlank() }?.let { "Số HĐ: $it" },
            lienText.takeIf { it.isNotBlank() },
            dateOnly.takeIf { it.isNotBlank() }?.let { "Ngày: $it" }
        ).joinToString("   ")
        val fMeta = Font(fontFamily, Font.BOLD, szMeta)
        val fmMeta = g.getFontMetrics(fMeta)
        val metaLh = fmMeta.ascent + fmMeta.descent + (if (isPos80) 4 else 2)
        if (subLine.isNotBlank()) {
            wrapTextLines(g, subLine, fMeta, contentW).forEach { ln ->
                if (draw) {
                    g.color = Color.BLACK
                    g.font = fMeta
                    g.drawString(ln, centerX - fmMeta.stringWidth(ln) / 2, y + fmMeta.ascent)
                }
                y += metaLh
            }
        }
        y += if (isPos80) 8 else 5

        fun drawTabMeta(label: String, value: String) {
            val clean = value.trim()
            if (clean.isEmpty()) return
            val pw = fmMeta.stringWidth(label)
            val avail = (contentW - pw - 10).coerceAtLeast(80)
            val lines = wrapTextLines(g, clean, fMeta, avail)
            if (draw) {
                g.color = Color.BLACK
                g.font = fMeta
                g.drawString(label, leftX, y + fmMeta.ascent)
                g.drawString(lines.first(), rightX - fmMeta.stringWidth(lines.first()), y + fmMeta.ascent)
            }
            y += metaLh
            for (i in 1 until lines.size) {
                if (draw) {
                    g.color = Color.BLACK
                    g.font = fMeta
                    g.drawString(lines[i], rightX - fmMeta.stringWidth(lines[i]), y + fmMeta.ascent)
                }
                y += metaLh
            }
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val unitLabel = if (AppConfig.businessModel == BusinessModel.SAN_THE_THAO) "Sân:" else "Bàn:"
            drawTabMeta(unitLabel, tableName)
        }
        drawTabMeta("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) drawTabMeta("Địa chỉ:", receipt.diaChiKhach)
        if (receipt.thuNgan.isNotBlank()) drawTabMeta("Thu ngân:", receipt.thuNgan)
        if (receipt.maThietBi.isNotBlank()) drawTabMeta("Mã TB:", receipt.maThietBi)
        y += if (isPos80) 8 else 5

        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val showDvt = isPos80
        val fHead = Font(fontFamily, Font.BOLD, szHead)
        val fCell = Font(fontFamily, Font.BOLD, szCell)
        val fmHead = g.getFontMetrics(fHead)
        val fmCell = g.getFontMetrics(fCell)

        val colSttW = (fmHead.stringWidth("STT") + (if (isPos80) 12 else 8)).coerceAtLeast(if (isPos80) 44 else 30)
        val colDvtW = if (showDvt) 46 else 0
        val colSlW = (maxOf(fmHead.stringWidth("SL"), receipt.items.maxOfOrNull { fmCell.stringWidth(ReceiptFormatHelper.itemQuantityText(it)) } ?: 0) + 10)
            .coerceAtLeast(if (isPos80) 36 else 26)
        val colCkW = if (hasItemCk) {
            (maxOf(fmHead.stringWidth("CK"), receipt.items.maxOfOrNull { fmCell.stringWidth("${it.chietKhauPercent}%") } ?: 0) + 8)
                .coerceAtLeast(if (isPos80) 40 else 28)
        } else 0
        val colDgW = (maxOf(fmHead.stringWidth("Đ.giá"), receipt.items.maxOfOrNull { fmCell.stringWidth(fmtMoney(ReceiptFormatHelper.itemUnitPrice(it))) } ?: 0) + 10)
            .coerceAtLeast(if (isPos80) 76 else 52)
        val colTtW = (maxOf(fmHead.stringWidth("TT"), receipt.items.maxOfOrNull { fmCell.stringWidth(fmtMoney(it.thanhTien)) } ?: 0) + 10)
            .coerceAtLeast(if (isPos80) 88 else 58)
        val colNameW = (contentW - colSttW - colDvtW - colSlW - colCkW - colDgW - colTtW).coerceAtLeast(if (isPos80) 150 else 92)

        val colTitles = buildList {
            add("STT" to colSttW)
            add("Tên hàng" to colNameW)
            if (showDvt) add("ĐVT" to colDvtW)
            add("SL" to colSlW)
            add("Đ.giá" to colDgW)
            if (hasItemCk) add("CK" to colCkW)
            add("TT" to colTtW)
        }

        val headPadV = if (isPos80) 7 else 5
        val headH = fmHead.ascent + fmHead.descent + headPadV * 2
        if (draw) {
            g.color = Color.BLACK
            g.stroke = BasicStroke(if (isPos80) 2.2f else 1.5f)
            g.drawRect(leftX, y, contentW, headH)
            var cx = leftX
            g.font = fHead
            colTitles.forEachIndexed { idx, (label, cw) ->
                if (idx > 0) g.drawLine(cx, y, cx, y + headH)
                val sw = fmHead.stringWidth(label)
                val tx = if (idx == 1) cx + 4 else cx + (cw - sw) / 2
                g.drawString(label, tx, y + headPadV + fmHead.ascent)
                cx += cw
            }
        }
        y += headH

        val cellLh = fmCell.ascent + fmCell.descent + (if (isPos80) 3 else 2)
        val cellPadV = if (isPos80) 7 else 4
        if (receipt.items.isEmpty()) {
            val emptyH = cellLh + cellPadV * 2
            if (draw) {
                g.color = Color.BLACK
                g.stroke = BasicStroke(if (isPos80) 1.6f else 1.2f)
                g.drawRect(leftX, y, contentW, emptyH)
                g.font = fCell
                val msg = "(Chưa có mặt hàng)"
                g.drawString(msg, centerX - fmCell.stringWidth(msg) / 2, y + cellPadV + fmCell.ascent)
            }
            y += emptyH
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val nameLines = wrapTextLines(g, item.tenFood.ifBlank { "Hàng hóa" }, fCell, colNameW - 8)
                    .ifEmpty { listOf("Hàng hóa") }
                val rowH = nameLines.size * cellLh + cellPadV * 2
                if (draw) {
                    g.color = Color.BLACK
                    g.stroke = BasicStroke(if (isPos80) 1.8f else 1.2f)
                    g.drawRect(leftX, y, contentW, rowH)

                    val midBase = y + (rowH - (fmCell.ascent + fmCell.descent)) / 2 + fmCell.ascent
                    var cx = leftX
                    g.font = fCell
                    colTitles.forEachIndexed { colIdx, (title, cw) ->
                        if (colIdx > 0) g.drawLine(cx, y, cx, y + rowH)
                        when (title) {
                            "STT" -> {
                                val s = "${idx + 1}"
                                g.drawString(s, cx + (cw - fmCell.stringWidth(s)) / 2, midBase)
                            }
                            "Tên hàng" -> {
                                var ly = y + cellPadV + fmCell.ascent
                                nameLines.forEach { nl ->
                                    g.drawString(nl, cx + 5, ly)
                                    ly += cellLh
                                }
                            }
                            "ĐVT" -> {
                                val s = item.dviTinh.trim().ifBlank { "-" }
                                val (_, clipped) = fitSingleLineWithEllipsis(g, s, fontFamily, szCell, szCell - 4, cw - 6)
                                g.drawString(clipped, cx + (cw - fmCell.stringWidth(clipped)) / 2, midBase)
                            }
                            "SL" -> {
                                val s = ReceiptFormatHelper.itemQuantityText(item)
                                g.drawString(s, cx + (cw - fmCell.stringWidth(s)) / 2, midBase)
                            }
                            "Đ.giá" -> {
                                val s = fmtMoney(ReceiptFormatHelper.itemUnitPrice(item))
                                g.drawString(s, cx + cw - fmCell.stringWidth(s) - 4, midBase)
                            }
                            "CK" -> {
                                val s = "${item.chietKhauPercent}%"
                                g.drawString(s, cx + (cw - fmCell.stringWidth(s)) / 2, midBase)
                            }
                            "TT" -> {
                                val s = fmtMoney(item.thanhTien)
                                g.drawString(s, cx + cw - fmCell.stringWidth(s) - 4, midBase)
                            }
                        }
                        cx += cw
                    }
                }
                y += rowH
            }
        }
        y += if (isPos80) 10 else 6

        fun drawTabSum(label: String, value: String, sz: Int = szMeta) {
            val fS = Font(fontFamily, Font.BOLD, sz)
            val fmS = g.getFontMetrics(fS)
            if (draw) {
                g.color = Color.BLACK
                g.font = fS
                g.drawString(label, leftX, y + fmS.ascent)
                g.drawString(value, rightX - fmS.stringWidth(value), y + fmS.ascent)
            }
            y += fmS.ascent + fmS.descent + (if (isPos80) 6 else 4)
        }

        if (receipt.tienGio > 0L) drawTabSum("Tiền giờ", fmtMoney(receipt.tienGio))
        if (receipt.giamGia > 0L || receipt.tienGio > 0L) {
            drawTabSum("Tổng tiền hàng", fmtMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)))
        }
        if (receipt.giamGia > 0L) {
            drawTabSum("Chiết khấu", "-${fmtMoney(receipt.giamGia)}")
            val promoName = receipt.tenKhuyenMai.trim()
            if (promoName.isNotEmpty()) {
                val (pFont, pText) = fitSingleLineWithEllipsis(
                    g, "($promoName)", fontFamily,
                    startSize = if (isPos80) 18 else 12,
                    minSize = if (isPos80) 14 else 10,
                    maxWidth = contentW
                )
                val fmP = g.getFontMetrics(pFont)
                if (draw) {
                    g.color = Color.BLACK
                    g.font = pFont
                    g.drawString(pText, leftX, y + fmP.ascent)
                }
                y += fmP.ascent + fmP.descent + (if (isPos80) 5 else 3)
            }
        }
        drawTabSum("TỔNG CỘNG:", "${fmtMoney(receipt.tongCong)} đ", sz = szTotal)
        if (draw) {
            g.color = Color.BLACK
            g.stroke = BasicStroke(if (isPos80) 2.2f else 1.4f)
            g.drawLine(rightX - (contentW * 0.42f).toInt(), y - 2, rightX, y - 2)
        }
        y += 4

        val bangChu = receipt.soTienBangChu.ifBlank { docSoTienBangChu(receipt.tongCong) }
        val fWords = Font(fontFamily, Font.BOLD, szWords)
        val fmWords = g.getFontMetrics(fWords)
        val wordsLh = fmWords.ascent + fmWords.descent + 3
        wrapTextLines(g, "Bằng chữ: $bangChu", fWords, contentW).forEach { ln ->
            if (draw) {
                g.color = Color.BLACK
                g.font = fWords
                g.drawString(ln, leftX, y + fmWords.ascent)
            }
            y += wordsLh
        }

        if (receipt.daThuTien && receipt.tienKhachDua > receipt.tongCong) {
            y += 4
            drawTabSum("Tiền khách trả", fmtMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
            drawTabSum("Tiền thừa", fmtMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
        } else if (!receipt.daThuTien && receipt.daTamThu > 0L) {
            y += 4
            drawTabSum("Đã tạm thu", "-${fmtMoney(receipt.daTamThu)}")
            drawTabSum("Còn phải thu", fmtMoney(receipt.conPhaiThu), sz = szTotal)
        }

        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        y += 8
        greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
            wrapTextLines(g, ln, fWords, contentW).forEach { wln ->
                if (draw) {
                    g.color = Color.BLACK
                    g.font = fWords
                    g.drawString(wln, centerX - fmWords.stringWidth(wln) / 2, y + fmWords.ascent)
                }
                y += wordsLh
            }
        }
        return y + 10
    }

    private fun layoutOrDraw(g: Graphics2D, receipt: ReceiptData, draw: Boolean, canvasWidth: Int = WIDTH_K58): Int {
        // Tắt anti-alias xám để mọi điểm nhiệt trên đầu in 203 DPI đạt màu đen 100%, không bị rỗ/mờ
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF)
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF)

        val isPos80 = canvasWidth >= 500
        val fontFamily = Font.SANS_SERIF
        val leftX = if (isPos80) 6 else 4
        val rightX = canvasWidth - leftX
        val contentW = rightX - leftX // 564px trên POS 80 (576 dots = 72mm) hoặc 376px trên POS 58 (384 dots)
        val centerX = canvasWidth / 2
        var y = if (isPos80) 14 else 10

        val szStore = if (isPos80) 36 else 21
        val szSubHeader = if (isPos80) 25 else 15
        val szTitle = if (isPos80) 34 else 20
        val szInvoiceMeta = if (isPos80) 25 else 15
        val szMeta = if (isPos80) 25 else 15
        val szTableHead = if (isPos80) 25 else 15
        val szItem = if (isPos80) 25 else 15
        val szItemCk = if (isPos80) 23 else 14
        val szSummary = if (isPos80) 27 else 16
        val szTotal = if (isPos80) 32 else 18
        val szFooter = if (isPos80) 24 else 15

        fun drawCenteredLines(text: String, size: Int, style: Int, lineGap: Int = 4) {
            if (text.isBlank()) return
            val font = Font(fontFamily, style, size)
            val lines = wrapTextLines(g, text, font, contentW)
            if (lines.isEmpty()) return
            val fm = g.getFontMetrics(font)
            val lh = fm.ascent + fm.descent + lineGap
            if (draw) {
                g.font = font
                g.color = Color.BLACK
            }
            for (ln in lines) {
                if (draw) {
                    val sw = fm.stringWidth(ln)
                    g.drawString(ln, centerX - sw / 2, y + fm.ascent)
                }
                y += lh
            }
        }

        fun drawSolidRule(thickness: Float = 2.0f) {
            if (draw) {
                g.color = Color.BLACK
                g.stroke = BasicStroke(thickness)
                g.drawLine(leftX, y, rightX, y)
            }
        }

        fun drawShortCenteredDash(padTop: Int = 8, padBottom: Int = 10) {
            y += padTop
            if (draw) {
                g.color = Color.BLACK
                val dashLen = if (isPos80) 10f else 6f
                val gapLen = if (isPos80) 6f else 4f
                g.stroke = BasicStroke(if (isPos80) 2.4f else 1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, floatArrayOf(dashLen, gapLen), 0f)
                val halfW = if (isPos80) 145 else 90
                g.drawLine(centerX - halfW, y, centerX + halfW, y)
            }
            y += padBottom
        }

        // Canh đều 2 bên cho khối thông tin đầu phiếu (Nhãn sát trái, Giá trị sát phải)
        fun drawJustifiedMeta(label: String, value: String) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val fLabel = Font(fontFamily, Font.BOLD, szMeta)
            val fVal = Font(fontFamily, Font.BOLD, szMeta)
            val fmL = g.getFontMetrics(fLabel)
            val fmV = g.getFontMetrics(fVal)
            val lh = fmV.ascent + fmV.descent + (if (isPos80) 4 else 2)
            val pw = fmL.stringWidth(label)
            val availRight = (contentW - pw - (if (isPos80) 14 else 8)).coerceAtLeast(80)
            val lines = wrapTextLines(g, cleanVal, fVal, availRight)
            if (lines.isEmpty()) return

            if (draw) {
                g.color = Color.BLACK
                g.font = fLabel
                g.drawString(label, leftX, y + fmL.ascent)
                g.font = fVal
                val firstW = fmV.stringWidth(lines.first())
                g.drawString(lines.first(), rightX - firstW, y + fmV.ascent)
            }
            y += lh
            for (i in 1 until lines.size) {
                if (draw) {
                    g.color = Color.BLACK
                    g.font = fVal
                    val lw = fmV.stringWidth(lines[i])
                    g.drawString(lines[i], rightX - lw, y + fmV.ascent)
                }
                y += lh
            }
        }

        // 1. Header cửa hàng (Canh giữa)
        drawCenteredLines(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), size = szStore, style = Font.BOLD, lineGap = 4)
        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) {
            drawCenteredLines(addrLine, size = szSubHeader, style = Font.BOLD, lineGap = 3)
        }
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) {
            drawCenteredLines(phoneLine, size = szSubHeader, style = Font.BOLD, lineGap = 3)
        }

        drawShortCenteredDash(padTop = 8, padBottom = 10)

        // 2. Tiêu đề Hóa đơn, Số HĐ, Liên & Ngày (Canh giữa)
        drawCenteredLines(ReceiptFormatHelper.resolvedTitle(receipt), size = szTitle, style = Font.BOLD, lineGap = 4)
        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) {
            drawCenteredLines("Số : $invNo", size = szInvoiceMeta, style = Font.BOLD, lineGap = 3)
        }
        val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
        if (lienText.isNotBlank()) {
            drawCenteredLines(lienText, size = szInvoiceMeta, style = Font.BOLD, lineGap = 3)
        }
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) {
            drawCenteredLines("Ngày: $dateOnly", size = szInvoiceMeta, style = Font.BOLD, lineGap = 3)
        }

        y += if (isPos80) 10 else 6

        // 3. Thông tin Giờ vào/ra, Bàn, Khách hàng, Thu ngân (Canh đều 2 bên trái - phải)
        val gVao = receipt.gioVao.trim()
        val gRa = receipt.gioRa.trim()
        if (gVao.isNotEmpty() && gRa.isNotEmpty()) {
            drawJustifiedMeta("Giờ vào:", gVao)
            drawJustifiedMeta("Giờ ra:", gRa)
        } else if (gVao.isNotEmpty()) {
            val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${receipt.thoiLuongChoi.trim()})" else ""
            drawJustifiedMeta("Giờ vào:", gVao + extra)
        } else if (receipt.thoiLuongChoi.isNotBlank()) {
            drawJustifiedMeta("Thời lượng:", receipt.thoiLuongChoi)
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val unitLabel = if (AppConfig.businessModel == BusinessModel.SAN_THE_THAO) "Sân:" else "Bàn:"
            drawJustifiedMeta(unitLabel, tableName)
        }
        drawJustifiedMeta("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) {
            drawJustifiedMeta("ĐC khách:", receipt.diaChiKhach)
        }
        if (receipt.thuNgan.isNotBlank()) {
            drawJustifiedMeta("Thu ngân:", receipt.thuNgan)
        }
        if (receipt.maThietBi.isNotBlank()) {
            drawJustifiedMeta("Mã TB:", receipt.maThietBi)
        }

        y += if (isPos80) 10 else 6

        // 4. Bảng mặt hàng 5 cột tự cân chiều rộng theo số lớn nhất (chống đè chữ/số tuyệt đối)
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val fHead = Font(fontFamily, Font.BOLD, szTableHead)
        val fItemName = Font(fontFamily, Font.BOLD, szItem)
        val fItemNum = Font(fontFamily, Font.BOLD, szItem)
        val fItemCk = Font(fontFamily, Font.BOLD, szItemCk)
        val fItemSl = Font(fontFamily, Font.BOLD, szItem)

        val fmHead = g.getFontMetrics(fHead)
        val fmItem = g.getFontMetrics(fItemName)
        val fmNum = g.getFontMetrics(fItemNum)
        val fmCk = g.getFontMetrics(fItemCk)
        val fmSl = g.getFontMetrics(fItemSl)

        val maxTtW = maxOf(fmHead.stringWidth("TT"), receipt.items.maxOfOrNull { fmNum.stringWidth(fmtMoney(it.thanhTien)) } ?: 0)
        val maxSlW = maxOf(fmHead.stringWidth("SL"), receipt.items.maxOfOrNull { fmSl.stringWidth(ReceiptFormatHelper.itemQuantityText(it)) } ?: 0)
        val maxCkW = if (hasItemCk) {
            maxOf(fmHead.stringWidth("CK"), receipt.items.maxOfOrNull { fmCk.stringWidth("${it.chietKhauPercent}%") } ?: 0)
        } else 0
        val maxDgW = maxOf(fmHead.stringWidth("Đ.giá"), receipt.items.maxOfOrNull { fmNum.stringWidth(fmtMoney(ReceiptFormatHelper.itemUnitPrice(it))) } ?: 0)

        val colGap = if (isPos80) 14 else 7
        val ttColW = maxOf(maxTtW + 4, if (isPos80) 96 else 58)
        val slColW = maxOf(maxSlW + 6, if (isPos80) 38 else 26)
        val ckColW = if (hasItemCk) maxOf(maxCkW + 6, if (isPos80) 44 else 30) else 0
        val dgColW = maxOf(maxDgW + 4, if (isPos80) 86 else 54)

        val ttRightX = rightX
        val slCenterX = ttRightX - ttColW - colGap - slColW / 2
        val ckCenterX = if (hasItemCk) slCenterX - slColW / 2 - colGap - ckColW / 2 else 0
        val priceRightX = if (hasItemCk) {
            ckCenterX - ckColW / 2 - colGap
        } else {
            slCenterX - slColW / 2 - colGap
        }
        val nameColW = (priceRightX - dgColW - colGap - leftX).coerceAtLeast(if (isPos80) 160 else 108)

        drawSolidRule(if (isPos80) 2.5f else 1.5f)
        y += if (isPos80) 7 else 4

        if (draw) {
            g.color = Color.BLACK
            g.font = fHead
            val hb = y + fmHead.ascent
            g.drawString("Tên hàng", leftX, hb)
            g.drawString("Đ.giá", priceRightX - fmHead.stringWidth("Đ.giá"), hb)
            if (hasItemCk) {
                g.drawString("CK", ckCenterX - fmHead.stringWidth("CK") / 2, hb)
            }
            g.drawString("SL", slCenterX - fmHead.stringWidth("SL") / 2, hb)
            g.drawString("TT", ttRightX - fmHead.stringWidth("TT"), hb)
        }
        y += fmHead.ascent + fmHead.descent + (if (isPos80) 7 else 4)
        drawSolidRule(if (isPos80) 2.2f else 1.3f)

        val itemLineH = fmItem.ascent + fmItem.descent + (if (isPos80) 4 else 2)

        if (receipt.items.isEmpty()) {
            y += 10
            drawCenteredLines("(Không có mặt hàng)", size = szItem, style = Font.BOLD)
            y += 8
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val padV = if (isPos80) 8 else 5
                val nameLines = wrapTextLines(g, item.tenFood.ifBlank { "Hàng hóa" }, fItemName, nameColW)
                    .ifEmpty { listOf("Hàng hóa") }
                val rowH = nameLines.size * itemLineH + padV * 2
                val rowTop = y

                if (draw) {
                    g.color = Color.BLACK
                    g.font = fItemName
                    var ly = rowTop + padV + fmItem.ascent
                    for (nl in nameLines) {
                        g.drawString(nl, leftX, ly)
                        ly += itemLineH
                    }

                    val numBase = rowTop + (rowH - (fmNum.ascent + fmNum.descent)) / 2 + fmNum.ascent
                    val dgStr = fmtMoney(ReceiptFormatHelper.itemUnitPrice(item))
                    val ckStr = "${item.chietKhauPercent}%"
                    val slStr = ReceiptFormatHelper.itemQuantityText(item)
                    val ttStr = fmtMoney(item.thanhTien)

                    g.font = fItemNum
                    g.drawString(dgStr, priceRightX - fmNum.stringWidth(dgStr), numBase)
                    g.drawString(ttStr, ttRightX - fmNum.stringWidth(ttStr), numBase)

                    if (hasItemCk) {
                        val ckStr = "${item.chietKhauPercent}%"
                        g.font = fItemCk
                        g.drawString(ckStr, ckCenterX - fmCk.stringWidth(ckStr) / 2, numBase)
                    }

                    g.font = fItemSl
                    g.drawString(slStr, slCenterX - fmSl.stringWidth(slStr) / 2, numBase)
                }

                y += rowH
                if (idx < receipt.items.lastIndex) {
                    drawSolidRule(if (isPos80) 1.4f else 1.0f)
                }
            }
        }

        drawSolidRule(if (isPos80) 2.5f else 1.5f)
        y += if (isPos80) 10 else 6

        // 5. Khối tổng kết thanh toán (Canh đều 2 bên)
        fun drawSummaryRow(label: String, value: String, size: Int = szSummary) {
            val fSum = Font(fontFamily, Font.BOLD, size)
            val fmS = g.getFontMetrics(fSum)
            if (draw) {
                g.color = Color.BLACK
                g.font = fSum
                val sb = y + fmS.ascent
                g.drawString(label, leftX, sb)
                g.drawString(value, rightX - fmS.stringWidth(value), sb)
            }
            y += fmS.ascent + fmS.descent + (if (isPos80) 7 else 4)
        }

        if (receipt.tienGio > 0L) {
            drawSummaryRow("Tiền giờ", fmtMoney(receipt.tienGio))
        }
        drawSummaryRow("Tổng thành tiền", fmtMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)))
        if (receipt.giamGia > 0L) {
            drawSummaryRow("Chiết khấu", "-${fmtMoney(receipt.giamGia)}")
            val promoName = receipt.tenKhuyenMai.trim()
            if (promoName.isNotEmpty()) {
                val (pFont, pText) = fitSingleLineWithEllipsis(
                    g, "($promoName)", fontFamily,
                    startSize = if (isPos80) 19 else 12,
                    minSize = if (isPos80) 14 else 10,
                    maxWidth = contentW
                )
                val fmP = g.getFontMetrics(pFont)
                if (draw) {
                    g.color = Color.BLACK
                    g.font = pFont
                    g.drawString(pText, leftX, y + fmP.ascent - 2)
                }
                y += fmP.ascent + fmP.descent + (if (isPos80) 6 else 3)
            }
        }
        drawSummaryRow("Tổng cộng", fmtMoney(receipt.tongCong), size = szTotal)

        if (receipt.daThuTien) {
            drawSummaryRow("Tiền khách trả", fmtMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
            drawSummaryRow("Tiền thừa", fmtMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
        } else if (receipt.daTamThu > 0L) {
            drawSummaryRow("Đã tạm thu", "-${fmtMoney(receipt.daTamThu)}")
            drawSummaryRow("Còn phải thu", fmtMoney(receipt.conPhaiThu), size = szTotal)
        }

        // 6. Chân trang canh giữa
        drawShortCenteredDash(padTop = 10, padBottom = 10)
        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
            drawCenteredLines(ln, size = szFooter, style = Font.BOLD, lineGap = 3)
        }
        val cleanNote = receipt.ghiChu.trim()
        if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
            drawCenteredLines(cleanNote, size = szFooter, style = Font.BOLD, lineGap = 3)
        }

        return y + 10
    }

    /**
     * Chuyển đổi `BufferedImage` sang danh sách gói lệnh ESC/POS Raster Bit Image (`GS v 0`),
     * cắt thành từng dải cao 24 dots để bộ nhớ đệm mọi máy in nhiệt (POS 58mm / 80mm) hoạt động êm, không giới hạn độ dài bill.
     * @param cutPaper Gửi lệnh tự động cắt giấy (`GS V 66 0`) sau khi đẩy giấy 4 dòng (cho máy in POS 80mm).
     */
    fun convertImageToEscPosPackets(
        image: BufferedImage,
        stripeHeight: Int = 24,
        cutPaper: Boolean = false
    ): List<ByteArray> {
        val width = image.width
        val height = image.height
        val widthBytes = (width + 7) / 8

        val packets = mutableListOf<ByteArray>()
        // Gói khởi tạo máy in + căn giữa
        packets.add(byteArrayOf(0x1B, 0x40, 0x1B, 0x61, 0x01))

        var yOffset = 0
        while (yOffset < height) {
            val curH = minOf(stripeHeight, height - yOffset)
            val stream = ByteArrayOutputStream(8 + widthBytes * curH)

            // GS v 0 m xL xH yL yH
            stream.write(0x1D)
            stream.write(0x76)
            stream.write(0x30)
            stream.write(0x00)
            stream.write(widthBytes and 0xFF)
            stream.write((widthBytes shr 8) and 0xFF)
            stream.write(curH and 0xFF)
            stream.write((curH shr 8) and 0xFF)

            for (y in yOffset until (yOffset + curH)) {
                for (b in 0 until widthBytes) {
                    var byteVal = 0
                    for (bit in 0 until 8) {
                        val x = b * 8 + bit
                        if (x < width) {
                            val rgb = image.getRGB(x, y)
                            val r = (rgb shr 16) and 0xFF
                            val g = (rgb shr 8) and 0xFF
                            val bl = rgb and 0xFF
                            val luminance = (r * 299 + g * 587 + bl * 114) / 1000
                            if (luminance < 168) {
                                byteVal = byteVal or (1 shl (7 - bit))
                            }
                        }
                    }
                    stream.write(byteVal)
                }
            }
            packets.add(stream.toByteArray())
            yOffset += curH
        }

        // Đẩy giấy 4 dòng dễ xé + cắt giấy tự động nếu máy in hỗ trợ
        packets.add(byteArrayOf(0x1B, 0x64, 0x04))
        if (cutPaper) {
            packets.add(byteArrayOf(0x1D, 0x56, 0x42, 0x00))
        }
        return packets
    }
}
