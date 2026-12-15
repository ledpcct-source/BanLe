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
    private const val OUTER_PAD = 18.0
    private const val CARD_X = OUTER_PAD
    private const val CARD_W = CANVAS_W - OUTER_PAD * 2.0
    private const val INNER_PAD = 22.0
    private const val CONTENT_X = CARD_X + INNER_PAD
    private const val CONTENT_W = CARD_W - INNER_PAD * 2.0

    private const val COL_QTY_W = 56.0
    private const val COL_AMT_W = 128.0
    private const val COL_NAME_W = CONTENT_W - COL_QTY_W - COL_AMT_W - 12.0

    private fun formatMoney(amount: Long): String = CommonEscPosBuilder.formatMoneyDots(amount)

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
        val cardBg = rgb(255, 255, 255)
        val cardBorder = rgb(203, 213, 225)
        val ink = rgb(17, 24, 39)
        val muted = rgb(75, 85, 99)
        val dividerColor = rgb(226, 232, 240)
        val strongDivider = rgb(148, 163, 184)
        val emerald = rgb(5, 150, 105)
        val emeraldBg = rgb(236, 253, 245)
        val amber = rgb(217, 119, 6)
        val amberBg = rgb(255, 251, 235)
        val redAccent = rgb(220, 38, 38)
        val tableHeaderBg = rgb(248, 250, 252)

        if (draw) {
            bgOuter.setFill()
            UIBezierPath.bezierPathWithRect(CGRectMake(0.0, 0.0, CANVAS_W, totalCanvasHeight)).fill()

            val cardH = (totalCanvasHeight - OUTER_PAD * 2.0).coerceAtLeast(200.0)
            val cardRect = CGRectMake(CARD_X, OUTER_PAD, CARD_W, cardH)
            val cardPath = UIBezierPath.bezierPathWithRoundedRect(cardRect, cornerRadius = 18.0)
            cardBg.setFill()
            cardPath.fill()
            cardBorder.setStroke()
            cardPath.lineWidth = 1.2
            cardPath.stroke()
        }

        val fShop = UIFont.boldSystemFontOfSize(21.0)
        val fTitle = UIFont.boldSystemFontOfSize(19.0)
        val fSub = UIFont.systemFontOfSize(13.5)
        val fBadge = UIFont.boldSystemFontOfSize(13.0)
        val fMetaLabel = UIFont.systemFontOfSize(14.0)
        val fMetaVal = UIFont.systemFontOfSize(14.0)
        val fMetaBold = UIFont.boldSystemFontOfSize(14.5)
        val fTblHead = UIFont.boldSystemFontOfSize(13.0)
        val fItemName = UIFont.boldSystemFontOfSize(14.5)
        val fItemSub = UIFont.systemFontOfSize(12.5)
        val fItemNum = UIFont.boldSystemFontOfSize(14.5)
        val fTotalLabel = UIFont.boldSystemFontOfSize(17.5)
        val fTotalVal = UIFont.boldSystemFontOfSize(20.0)
        val fItalic = UIFont.italicSystemFontOfSize(12.5)
        val fFooterBold = UIFont.boldSystemFontOfSize(13.5)

        var y = OUTER_PAD + INNER_PAD

        // 1. Logo cửa hàng (nếu có)
        if (logo != null) {
            val (lw, lh) = logo.size.useContents { width to height }
            if (lw > 0.0 && lh > 0.0) {
                val maxBox = 72.0
                val sc = min(maxBox / lw, maxBox / lh)
                val dw = lw * sc
                val dh = lh * sc
                if (draw) {
                    val lx = CONTENT_X + (CONTENT_W - dw) / 2.0
                    logo.drawInRect(CGRectMake(lx, y, dw, dh))
                }
                y += dh + 10.0
            }
        }

        // 2. Tên quán, địa chỉ, hotline
        val shopTitle = receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase()
        y += drawTextBlock(shopTitle, CONTENT_X, y, CONTENT_W, makeAttrs(fShop, ink, NSTextAlignmentCenter), draw) + 4.0
        if (receipt.diaChi.isNotBlank()) {
            y += drawTextBlock(receipt.diaChi, CONTENT_X, y, CONTENT_W, makeAttrs(fSub, muted, NSTextAlignmentCenter), draw) + 3.0
        }
        if (receipt.sdtHotline.isNotBlank()) {
            y += drawTextBlock("Hotline: ${receipt.sdtHotline}", CONTENT_X, y, CONTENT_W, makeAttrs(fSub, muted, NSTextAlignmentCenter), draw) + 4.0
        }

        y += 8.0
        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, strongDivider, 1.2, draw)
        y += 12.0

        // 3. Tiêu đề phiếu & Huy hiệu trạng thái thanh toán
        val billTitle = receipt.tieuDe.ifBlank { "PHIẾU THANH TOÁN" }.uppercase()
        y += drawTextBlock(billTitle, CONTENT_X, y, CONTENT_W, makeAttrs(fTitle, ink, NSTextAlignmentCenter), draw) + 8.0

        val badgeLabel = if (receipt.daThuTien) "✓ ĐÃ THU TIỀN" else "TẠM TÍNH • CHƯA THU"
        val badgeColor = if (receipt.daThuTien) emerald else amber
        val badgeFill = if (receipt.daThuTien) emeraldBg else amberBg
        val badgeAttrs = makeAttrs(fBadge, badgeColor, NSTextAlignmentCenter)
        val badgeW = 210.0
        val badgeH = 28.0
        if (draw) {
            val bx = CONTENT_X + (CONTENT_W - badgeW) / 2.0
            val bPath = UIBezierPath.bezierPathWithRoundedRect(CGRectMake(bx, y, badgeW, badgeH), cornerRadius = 8.0)
            badgeFill.setFill()
            bPath.fill()
            badgeColor.setStroke()
            bPath.lineWidth = 1.4
            bPath.stroke()
            val th = measureHeight(badgeLabel, badgeW, badgeAttrs)
            nsString(badgeLabel).drawInRect(
                CGRectMake(bx, y + (badgeH - th) / 2.0, badgeW, th + 2.0),
                withAttributes = badgeAttrs
            )
        }
        y += badgeH + 8.0

        if (receipt.ngayIn.isNotBlank()) {
            y += drawTextBlock(receipt.ngayIn, CONTENT_X, y, CONTENT_W, makeAttrs(fSub, muted, NSTextAlignmentCenter), draw) + 4.0
        }

        y += 6.0

        fun drawMetaRow(
            label: String,
            value: String,
            boldValue: Boolean = false,
            valueColor: UIColor = ink
        ) {
            if (value.isBlank()) return
            val labelW = 135.0
            val valW = CONTENT_W - labelW - 8.0
            val lh = drawTextBlock(label, CONTENT_X, y, labelW, makeAttrs(fMetaLabel, muted, NSTextAlignmentLeft), draw)
            val vh = drawTextBlock(
                value,
                CONTENT_X + labelW + 8.0,
                y,
                valW,
                makeAttrs(if (boldValue) fMetaBold else fMetaVal, valueColor, NSTextAlignmentRight),
                draw
            )
            y += maxOf(lh, vh) + 6.0
        }

        // 4. Thông tin hóa đơn / bàn / khách hàng (không lặp thông tin trùng)
        if (receipt.soHoaDonText.isNotBlank()) {
            drawMetaRow("Số hóa đơn:", receipt.soHoaDonText, boldValue = true)
        }
        if (receipt.tenSan.isNotBlank() && receipt.tenSan != "HĐ ${receipt.soHoaDonText}") {
            drawMetaRow("Vị trí / Bàn:", receipt.tenSan, boldValue = true)
        }
        if (receipt.tenKhach.isNotBlank()) {
            val kh = receipt.tenKhach + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else ""
            drawMetaRow("Khách hàng:", kh)
        } else if (receipt.sdtKhach.isNotBlank()) {
            drawMetaRow("SĐT khách:", receipt.sdtKhach)
        }
        if (receipt.diaChiKhach.isNotBlank()) {
            drawMetaRow("Địa chỉ:", receipt.diaChiKhach)
        }
        if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank()) {
            drawMetaRow("Giờ vào - ra:", "${receipt.gioVao.ifBlank { "--:--" }} - ${receipt.gioRa.ifBlank { "--:--" }}")
        }
        if (receipt.thoiLuongChoi.isNotBlank()) {
            drawMetaRow("Thời lượng:", receipt.thoiLuongChoi)
        }
        if (receipt.thuNgan.isNotBlank()) {
            drawMetaRow("Thu ngân:", receipt.thuNgan)
        }

        y += 4.0
        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, dividerColor, 1.0, draw)
        y += 8.0

        // 5. Bảng chi tiết món / hàng hóa
        val thH = 30.0
        if (draw) {
            val thPath = UIBezierPath.bezierPathWithRoundedRect(
                CGRectMake(CONTENT_X, y, CONTENT_W, thH),
                cornerRadius = 6.0
            )
            tableHeaderBg.setFill()
            thPath.fill()
        }
        val headY = y + 7.0
        drawTextBlock("MÓN / DỊCH VỤ", CONTENT_X + 6.0, headY, COL_NAME_W - 6.0, makeAttrs(fTblHead, muted, NSTextAlignmentLeft), draw)
        drawTextBlock("SL", CONTENT_X + COL_NAME_W + 6.0, headY, COL_QTY_W, makeAttrs(fTblHead, muted, NSTextAlignmentCenter), draw)
        drawTextBlock("T.TIỀN", CONTENT_X + COL_NAME_W + COL_QTY_W + 12.0, headY, COL_AMT_W - 6.0, makeAttrs(fTblHead, muted, NSTextAlignmentRight), draw)
        y += thH + 8.0

        if (receipt.items.isEmpty()) {
            y += drawTextBlock("(Không có món kèm theo)", CONTENT_X, y, CONTENT_W, makeAttrs(fItalic, muted, NSTextAlignmentCenter), draw) + 8.0
        } else {
            receipt.items.forEachIndexed { idx, item ->
                val nameH = drawTextBlock(item.tenFood, CONTENT_X, y, COL_NAME_W, makeAttrs(fItemName, ink, NSTextAlignmentLeft), draw)
                var leftH = nameH
                if (item.donGia > 0L) {
                    val unitSuffix = if (item.dviTinh.isNotBlank()) " / ${item.dviTinh}" else ""
                    val priceLine = "${formatMoney(item.donGia)} đ$unitSuffix"
                    leftH += 2.0 + drawTextBlock(priceLine, CONTENT_X, y + nameH + 2.0, COL_NAME_W, makeAttrs(fItemSub, muted, NSTextAlignmentLeft), draw)
                }
                val qtyStr = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
                val qH = drawTextBlock(qtyStr, CONTENT_X + COL_NAME_W + 6.0, y, COL_QTY_W, makeAttrs(fItemNum, ink, NSTextAlignmentCenter), draw)
                val aH = drawTextBlock("${formatMoney(item.thanhTien)} đ", CONTENT_X + COL_NAME_W + COL_QTY_W + 12.0, y, COL_AMT_W, makeAttrs(fItemNum, ink, NSTextAlignmentRight), draw)
                y += maxOf(leftH, maxOf(qH, aH)) + 8.0
                if (idx < receipt.items.lastIndex) {
                    drawLine(CONTENT_X, y - 3.0, CONTENT_X + CONTENT_W, dividerColor, 0.7, draw)
                }
            }
        }

        y += 4.0
        drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, strongDivider, 1.2, draw)
        y += 12.0

        // 6. Khối tổng cộng tiền
        if (receipt.tienGio > 0L) {
            drawMetaRow("Tiền giờ:", "${formatMoney(receipt.tienGio)} đ")
        }
        if (receipt.tongTienMon > 0L && (receipt.tienGio > 0L || receipt.giamGia > 0L)) {
            drawMetaRow("Cộng tiền hàng:", "${formatMoney(receipt.tongTienMon)} đ")
        }
        if (receipt.giamGia > 0L) {
            val kmLabel = if (receipt.tenKhuyenMai.isNotBlank()) "Khuyến mãi (${receipt.tenKhuyenMai}):" else "Khuyến mãi:"
            drawMetaRow(kmLabel, "-${formatMoney(receipt.giamGia)} đ", boldValue = true, valueColor = amber)
        }

        y += 2.0
        val totalValColor = if (receipt.daThuTien) emerald else redAccent
        val tlH = drawTextBlock("TỔNG CỘNG:", CONTENT_X, y + 2.0, 170.0, makeAttrs(fTotalLabel, ink, NSTextAlignmentLeft), draw)
        val tvH = drawTextBlock(
            "${formatMoney(receipt.tongCong)} đ",
            CONTENT_X + 170.0,
            y,
            CONTENT_W - 170.0,
            makeAttrs(fTotalVal, totalValColor, NSTextAlignmentRight),
            draw
        )
        y += maxOf(tlH, tvH) + 8.0

        if (receipt.soTienBangChu.isNotBlank()) {
            y += drawTextBlock(
                "Bằng chữ: ${receipt.soTienBangChu}",
                CONTENT_X,
                y,
                CONTENT_W,
                makeAttrs(fItalic, muted, NSTextAlignmentRight),
                draw
            ) + 6.0
        }

        if (receipt.daTamThu > 0L && !receipt.daThuTien) {
            drawMetaRow("Đã tạm thu:", "-${formatMoney(receipt.daTamThu)} đ", boldValue = true, valueColor = emerald)
            drawMetaRow("CÒN PHẢI THU:", "${formatMoney(receipt.conPhaiThu)} đ", boldValue = true, valueColor = redAccent)
        }

        if (receipt.hinhThucThanhToan.isNotBlank()) {
            val labelTt = if (receipt.daThuTien) "Thanh toán:" else "Hình thức dự kiến:"
            drawMetaRow(labelTt, receipt.hinhThucThanhToan, boldValue = receipt.daThuTien)
        }

        // 7. Ghi chú & Lời chào chân phiếu
        if (receipt.ghiChu.isNotBlank() || receipt.loiChao.isNotBlank()) {
            y += 6.0
            drawLine(CONTENT_X, y, CONTENT_X + CONTENT_W, dividerColor, 1.0, draw)
            y += 10.0
            if (receipt.ghiChu.isNotBlank()) {
                y += drawTextBlock(receipt.ghiChu, CONTENT_X, y, CONTENT_W, makeAttrs(fSub, muted, NSTextAlignmentCenter), draw) + 5.0
            }
            if (receipt.loiChao.isNotBlank()) {
                y += drawTextBlock(receipt.loiChao, CONTENT_X, y, CONTENT_W, makeAttrs(fFooterBold, ink, NSTextAlignmentCenter), draw) + 4.0
            }
        }

        y += INNER_PAD
        return y
    }
}
