@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.data.local.LocalImagePlatform
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGContextAddLineToPoint
import platform.CoreGraphics.CGContextMoveToPoint
import platform.CoreGraphics.CGContextSetLineWidth
import platform.CoreGraphics.CGContextSetStrokeColorWithColor
import platform.CoreGraphics.CGContextStrokePath
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.create
import platform.UIKit.NSFontAttributeName
import platform.UIKit.NSForegroundColorAttributeName
import platform.UIKit.NSLineBreakByWordWrapping
import platform.UIKit.NSMutableParagraphStyle
import platform.UIKit.NSParagraphStyleAttributeName
import platform.UIKit.NSStringDrawingUsesFontLeading
import platform.UIKit.NSStringDrawingUsesLineFragmentOrigin
import platform.UIKit.NSTextAlignmentCenter
import platform.UIKit.NSTextAlignmentLeft
import platform.UIKit.NSTextAlignmentRight
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIFont
import platform.UIKit.UIGraphicsBeginImageContextWithOptions
import platform.UIKit.UIGraphicsEndImageContext
import platform.UIKit.UIGraphicsGetCurrentContext
import platform.UIKit.UIGraphicsGetImageFromCurrentImageContext
import platform.UIKit.UIImage
import platform.UIKit.boundingRectWithSize
import platform.UIKit.drawInRect
import kotlin.math.ceil
import kotlin.math.min

/**
 * Kết xuất hóa đơn thành thẻ ảnh `UIImage` độ phân giải Retina (@2x = 1080px ngang) sắc nét,
 * hỗ trợ đầy đủ 100% tiếng Việt có dấu, Logo cửa hàng và dấu trạng thái màu để chia sẻ qua Zalo / Messenger / Facebook / AirDrop.
 */
internal object IosReceiptShareRenderer {

    private const val CANVAS_W = 540.0
    private const val OUTER_PAD = 16.0
    private const val CARD_X = OUTER_PAD
    private const val CARD_W = CANVAS_W - OUTER_PAD * 2.0
    private const val INNER_PAD = 18.0
    private const val CONTENT_X = CARD_X + INNER_PAD
    private const val CONTENT_W = CARD_W - INNER_PAD * 2.0 // 472pt (@2x = 944px)

    // Bố cục 5 cột chuẩn POS: Tên hàng | Đ.giá | CK | SL | TT
    private const val COL_PRICE_W = 86.0
    private const val COL_CK_W = 46.0
    private const val COL_SL_W = 44.0
    private const val COL_TT_W = 98.0
    private const val COL_NAME_W = CONTENT_W - COL_PRICE_W - COL_CK_W - COL_SL_W - COL_TT_W - 12.0

    private fun formatMoney(amount: Long): String = ReceiptFormatHelper.formatComma(amount)

    private fun rgb(r: Int, g: Int, b: Int, a: Double = 1.0): UIColor =
        UIColor.colorWithRed(r / 255.0, green = g / 255.0, blue = b / 255.0, alpha = a)

    private fun nsString(text: String): NSString = NSString.create(string = text)

    private fun makeAttrs(
        font: UIFont,
        color: UIColor,
        alignment: Long = NSTextAlignmentLeft,
        lineSpacing: Double = 2.0
    ): Map<Any?, *> {
        val style = NSMutableParagraphStyle()
        style.setAlignment(alignment)
        style.setLineBreakMode(NSLineBreakByWordWrapping)
        style.setLineSpacing(lineSpacing)
        return mapOf(
            NSFontAttributeName to font,
            NSForegroundColorAttributeName to color,
            NSParagraphStyleAttributeName to style
        )
    }

    private fun measureHeight(text: String, maxWidth: Double, attrs: Map<Any?, *>): Double {
        if (text.isBlank()) return 0.0
        val opts = NSStringDrawingUsesLineFragmentOrigin or NSStringDrawingUsesFontLeading
        val h = nsString(text).boundingRectWithSize(
            size = CGSizeMake(maxWidth, 4000.0),
            options = opts,
            attributes = attrs,
            context = null
        ).useContents { size.height }
        return ceil(h)
    }

    private fun drawTextBlock(
        text: String,
        x: Double,
        y: Double,
        width: Double,
        attrs: Map<Any?, *>,
        draw: Boolean
    ): Double {
        if (text.isBlank()) return 0.0
        val h = measureHeight(text, width, attrs)
        if (draw) {
            nsString(text).drawInRect(CGRectMake(x, y, width, h + 2.0), withAttributes = attrs)
        }
        return h
    }

    private fun drawLine(x1: Double, y: Double, x2: Double, color: UIColor, thickness: Double, draw: Boolean) {
        if (!draw) return
        val ctx = UIGraphicsGetCurrentContext() ?: return
        CGContextSetStrokeColorWithColor(ctx, color.CGColor)
        CGContextSetLineWidth(ctx, thickness)
        CGContextMoveToPoint(ctx, x1, y)
        CGContextAddLineToPoint(ctx, x2, y)
        CGContextStrokePath(ctx)
    }

    private fun loadLogoUiImage(logoPath: String): UIImage? {
        val clean = logoPath.trim()
        if (clean.isBlank()) return null
        val fm = NSFileManager.defaultManager
        val target = when {
            fm.fileExistsAtPath(clean) -> clean
            else -> {
                val fallback = "${LocalImagePlatform.getImagesDirectoryPath()}/${clean.substringAfterLast('/')}"
                if (fm.fileExistsAtPath(fallback)) fallback else return null
            }
        }
        return UIImage.imageWithContentsOfFile(target)
    }

    fun renderReceiptImage(receipt: ReceiptData): UIImage? {
        val logo = loadLogoUiImage(receipt.logoPath)
        val measuredHeight = layoutOrDraw(receipt, logo, draw = false, totalCanvasHeight = 0.0)
        val totalHeight = (measuredHeight + OUTER_PAD).coerceAtLeast(360.0)

        UIGraphicsBeginImageContextWithOptions(CGSizeMake(CANVAS_W, totalHeight), true, 2.0)
        return try {
            layoutOrDraw(receipt, logo, draw = true, totalCanvasHeight = totalHeight)
            UIGraphicsGetImageFromCurrentImageContext()
        } finally {
            UIGraphicsEndImageContext()
        }
    }

    private fun layoutOrDraw(
        receipt: ReceiptData,
        logo: UIImage?,
        draw: Boolean,
        totalCanvasHeight: Double
    ): Double {
        val bgOuter = rgb(241, 245, 249)
        val cardBg = rgb(252, 252, 250)
        val cardBorder = rgb(203, 213, 225)
        val ink = rgb(17, 24, 39)
        val muted = rgb(55, 65, 81)
        val solidRule = rgb(31, 41, 55)
        val rowHairline = rgb(156, 163, 175)

        if (draw) {
            bgOuter.setFill()
            UIBezierPath.bezierPathWithRect(CGRectMake(0.0, 0.0, CANVAS_W, totalCanvasHeight)).fill()

            val cardH = (totalCanvasHeight - OUTER_PAD * 2.0).coerceAtLeast(200.0)
            val cardRect = CGRectMake(CARD_X, OUTER_PAD, CARD_W, cardH)
            val cardPath = UIBezierPath.bezierPathWithRoundedRect(cardRect, cornerRadius = 12.0)
            cardBg.setFill()
            cardPath.fill()
            cardBorder.setStroke()
            cardPath.lineWidth = 1.1
            cardPath.stroke()
        }

        val fShop = UIFont.boldSystemFontOfSize(20.0)
        val fShopSub = UIFont.boldSystemFontOfSize(14.0)
        val fTitle = UIFont.boldSystemFontOfSize(19.0)
        val fCodeDate = UIFont.boldSystemFontOfSize(14.5)
        val fMetaBold = UIFont.boldSystemFontOfSize(14.0)
        val fMetaNorm = UIFont.systemFontOfSize(14.0)
        val fTblHead = UIFont.boldSystemFontOfSize(13.8)
        val fItemName = UIFont.systemFontOfSize(14.2)
        val fItemNum = UIFont.systemFontOfSize(13.8)
        val fItemSl = UIFont.boldSystemFontOfSize(14.2)
        val fSum = UIFont.boldSystemFontOfSize(15.0)
        val fSumBig = UIFont.boldSystemFontOfSize(16.5)
        val fFooterBold = UIFont.boldSystemFontOfSize(14.8)
        val fFooterSub = UIFont.systemFontOfSize(13.2)

        fun drawShortCenteredDash(yPos: Double) {
            if (!draw) return
            val halfW = CONTENT_W * 0.23
            val cx = CONTENT_X + CONTENT_W / 2.0
            var x = cx - halfW
            val endX = cx + halfW
            while (x < endX) {
                val segEnd = min(x + 6.0, endX)
                drawLine(x, yPos, segEnd, solidRule, 1.3, draw = true)
                x += 10.0
            }
        }

        var y = OUTER_PAD + INNER_PAD

        // 1. Logo cửa hàng (nếu có)
        if (logo != null) {
            val (lw, lh) = logo.size.useContents { width to height }
            if (lw > 0.0 && lh > 0.0) {
                val maxBox = 64.0
                val sc = min(maxBox / lw, maxBox / lh)
                val dw = lw * sc
                val dh = lh * sc
                if (draw) {
                    val lx = CONTENT_X + (CONTENT_W - dw) / 2.0
                    logo.drawInRect(CGRectMake(lx, y, dw, dh))
                }
                y += dh + 8.0
            }
        }

        // 2. Tên quán, ĐC, SĐT
        val shopTitle = receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase()
        y += drawTextBlock(shopTitle, CONTENT_X, y, CONTENT_W, makeAttrs(fShop, ink, NSTextAlignmentCenter, 1.5), draw) + 3.0
        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) {
            y += drawTextBlock(addrLine, CONTENT_X, y, CONTENT_W, makeAttrs(fShopSub, ink, NSTextAlignmentCenter, 1.5), draw) + 2.0
        }
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) {
            y += drawTextBlock(phoneLine, CONTENT_X, y, CONTENT_W, makeAttrs(fShopSub, ink, NSTextAlignmentCenter, 1.5), draw) + 2.0
        }

        y += 6.0
        drawShortCenteredDash(y)
        y += 8.0

        // 3. Tiêu đề Hóa đơn, Số HĐ & Ngày
        y += drawTextBlock(ReceiptFormatHelper.resolvedTitle(receipt), CONTENT_X, y, CONTENT_W, makeAttrs(fTitle, ink, NSTextAlignmentCenter, 1.5), draw) + 3.0
        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) {
            y += drawTextBlock("Số : $invNo", CONTENT_X, y, CONTENT_W, makeAttrs(fCodeDate, ink, NSTextAlignmentCenter, 1.5), draw) + 2.0
        }
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) {
            y += drawTextBlock("Ngày: $dateOnly", CONTENT_X, y, CONTENT_W, makeAttrs(fCodeDate, ink, NSTextAlignmentCenter, 1.5), draw) + 2.0
        }

        y += 6.0

        // 4. Thông tin Giờ vào/ra, Bàn, Khách hàng, Thu ngân (căn trái liền mạch)
        fun drawInlineMeta(label: String, value: String) {
            val cleanVal = value.trim()
            if (cleanVal.isEmpty()) return
            val prefix = "$label "
            val boldAttrs = makeAttrs(fMetaBold, ink, NSTextAlignmentLeft, 1.5)
            val normAttrs = makeAttrs(fMetaNorm, ink, NSTextAlignmentLeft, 1.5)
            val pw = ceil(nsString(prefix).boundingRectWithSize(CGSizeMake(220.0, 50.0), 0L, boldAttrs, null).useContents { size.width }) + 2.0
            val lh = drawTextBlock(prefix, CONTENT_X, y, pw + 4.0, boldAttrs, draw)
            val vh = drawTextBlock(cleanVal, CONTENT_X + pw, y, (CONTENT_W - pw).coerceAtLeast(80.0), normAttrs, draw)
            y += maxOf(lh, vh) + 3.5
        }

        if (receipt.gioVao.isNotBlank() && receipt.gioRa.isNotBlank()) {
            drawInlineMeta("Giờ vào:", "${receipt.gioVao.trim()}   Giờ ra: ${receipt.gioRa.trim()}")
        } else if (receipt.gioVao.isNotBlank()) {
            val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${receipt.thoiLuongChoi.trim()})" else ""
            drawInlineMeta("Giờ vào:", receipt.gioVao.trim() + extra)
        } else if (receipt.thoiLuongChoi.isNotBlank()) {
            drawInlineMeta("Thời lượng:", receipt.thoiLuongChoi)
        }

        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val isSan = com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO
            drawInlineMeta(if (isSan) "Sân:" else "Bàn:", tableName)
        }
        drawInlineMeta("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
        if (receipt.diaChiKhach.isNotBlank()) {
            drawInlineMeta("ĐC khách:", receipt.diaChiKhach)
        }
        if (receipt.thuNgan.isNotBlank()) {
            drawInlineMeta("Thu ngân:", receipt.thuNgan)
        }
        if (receipt.maThietBi.isNotBlank()) {
            drawInlineMeta("Mã TB:", receipt.maThietBi)
        }

        y += 5.0

        // 5. Bảng mặt hàng: ẩn cột CK khi toàn bộ món = 0% (nhường chiều rộng cho Tên hàng)
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        val effColCkW = if (hasItemCk) COL_CK_W else 0.0
        val effColNameW = if (hasItemCk) COL_NAME_W else (COL_NAME_W + COL_CK_W + 3.0)
        val xName = CONTENT_X
        val xPrice = xName + effColNameW + 3.0
        val xCk = if (hasItemCk) xPrice + COL_PRICE_W + 3.0 else 0.0
        val xSl = if (hasItemCk) xCk + effColCkW + 3.0 else xPrice + COL_PRICE_W + 3.0
        val xTt = xSl + COL_SL_W + 3.0

        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, solidRule, 1.3, draw)
        y += 5.0
        val hHead = drawTextBlock("Tên hàng", xName, y, effColNameW, makeAttrs(fTblHead, ink, NSTextAlignmentLeft), draw)
        drawTextBlock("Đ.giá", xPrice, y, COL_PRICE_W, makeAttrs(fTblHead, ink, NSTextAlignmentRight), draw)
        if (hasItemCk) {
            drawTextBlock("CK", xCk, y, effColCkW, makeAttrs(fTblHead, ink, NSTextAlignmentCenter), draw)
        }
        drawTextBlock("SL", xSl, y, COL_SL_W, makeAttrs(fTblHead, ink, NSTextAlignmentCenter), draw)
        drawTextBlock("TT", xTt, y, COL_TT_W, makeAttrs(fTblHead, ink, NSTextAlignmentRight), draw)
        y += hHead + 5.0
        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, solidRule, 1.2, draw)

        if (receipt.items.isEmpty()) {
            y += 6.0
            y += drawTextBlock("(Không có mặt hàng)", CONTENT_X, y, CONTENT_W, makeAttrs(fMetaNorm, muted, NSTextAlignmentCenter), draw) + 6.0
        } else {
            val nameAttrs = makeAttrs(fItemName, ink, NSTextAlignmentLeft, 1.5)
            val numRightAttrs = makeAttrs(fItemNum, ink, NSTextAlignmentRight)
            val numCenterAttrs = makeAttrs(fItemNum, ink, NSTextAlignmentCenter)
            val slBoldAttrs = makeAttrs(fItemSl, ink, NSTextAlignmentCenter)

            receipt.items.forEachIndexed { idx, item ->
                val padV = 6.0
                val nameText = item.tenFood.ifBlank { "Hàng hóa" }
                val nameH = measureHeight(nameText, effColNameW, nameAttrs).coerceAtLeast(18.0)
                val rowH = nameH + padV * 2.0
                val singleNumH = measureHeight("1", 40.0, slBoldAttrs).coerceAtLeast(17.0)
                val numY = y + (rowH - singleNumH) / 2.0

                drawTextBlock(nameText, xName, y + padV, effColNameW, nameAttrs, draw)
                drawTextBlock(formatMoney(ReceiptFormatHelper.itemUnitPrice(item)), xPrice, numY, COL_PRICE_W, numRightAttrs, draw)
                if (hasItemCk) {
                    drawTextBlock("${item.chietKhauPercent}%", xCk, numY, effColCkW, numCenterAttrs, draw)
                }
                drawTextBlock(ReceiptFormatHelper.itemQuantityText(item), xSl, numY, COL_SL_W, slBoldAttrs, draw)
                drawTextBlock(formatMoney(item.thanhTien), xTt, numY, COL_TT_W, numRightAttrs, draw)

                y += rowH
                if (idx < receipt.items.lastIndex) {
                    drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, rowHairline, 0.75, draw)
                }
            }
        }

        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, solidRule, 1.3, draw)
        y += 7.0

        // 6. Khối tổng kết thanh toán
        fun drawSumRow(label: String, value: String, big: Boolean = false) {
            val font = if (big) fSumBig else fSum
            val lw = CONTENT_W * 0.56
            val h1 = drawTextBlock(label, CONTENT_X, y, lw, makeAttrs(font, ink, NSTextAlignmentLeft), draw)
            val h2 = drawTextBlock(value, CONTENT_X + lw, y, CONTENT_W - lw, makeAttrs(font, ink, NSTextAlignmentRight), draw)
            y += maxOf(h1, h2) + 4.5
        }

        if (receipt.tienGio > 0L) {
            drawSumRow("Tiền giờ", formatMoney(receipt.tienGio))
        }
        drawSumRow("Tổng thành tiền", formatMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)))
        if (receipt.giamGia > 0L) {
            drawSumRow("Chiết khấu", "-${formatMoney(receipt.giamGia)}")
            val promoName = receipt.tenKhuyenMai.trim()
            if (promoName.isNotEmpty()) {
                val promoAttrs = makeAttrs(UIFont.systemFontOfSize(11.5), muted, NSTextAlignmentLeft)
                val hPromo = drawTextBlock("($promoName)", CONTENT_X, y, CONTENT_W, promoAttrs, draw)
                y += hPromo + 3.5
            }
        }
        drawSumRow("Tổng cộng", formatMoney(receipt.tongCong), big = true)

        if (receipt.daThuTien) {
            drawSumRow("Tiền khách trả", formatMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
            drawSumRow("Tiền thừa", formatMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
        } else if (receipt.daTamThu > 0L) {
            drawSumRow("Đã tạm thu", "-${formatMoney(receipt.daTamThu)}")
            drawSumRow("Còn phải thu", formatMoney(receipt.conPhaiThu), big = true)
        }

        // 7. Chân trang căn giữa với đường đứt nét ngắn
        y += 7.0
        drawShortCenteredDash(y)
        y += 8.0
        val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
        greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            y += drawTextBlock(line, CONTENT_X, y, CONTENT_W, makeAttrs(fFooterBold, ink, NSTextAlignmentCenter, 1.5), draw) + 3.0
        }
        val cleanNote = receipt.ghiChu.trim()
        if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
            y += drawTextBlock(cleanNote, CONTENT_X, y, CONTENT_W, makeAttrs(fFooterSub, muted, NSTextAlignmentCenter, 1.5), draw) + 3.0
        }

        y += INNER_PAD
        return y
    }
}
