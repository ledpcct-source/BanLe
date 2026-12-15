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
        return moneyFormatter.format(amount).replace(',', '.')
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

    fun estimateReceiptHeight(receipt: ReceiptData): Int {
        var estimatedHeight = 120 // Padding trên dưới

        // Header (Tên quán, Địa chỉ, SĐT)
        estimatedHeight += 48
        if (receipt.diaChi.isNotBlank()) estimatedHeight += 28
        if (receipt.sdtHotline.isNotBlank()) estimatedHeight += 28
        estimatedHeight += 22

        // Tiêu đề phiếu + Dấu ĐÃ THU / TẠM TÍNH & Ngày giờ
        estimatedHeight += 40
        estimatedHeight += 36 // Status stamp box
        if (receipt.ngayIn.isNotBlank()) estimatedHeight += 24
        estimatedHeight += 20

        // Thông tin Sân/Bàn & Giờ chơi
        estimatedHeight += 32
        if (receipt.tenKhach.isNotBlank()) estimatedHeight += 26
        if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank()) estimatedHeight += 26
        if (receipt.thoiLuongChoi.isNotBlank()) estimatedHeight += 26
        if (receipt.thuNgan.isNotBlank()) estimatedHeight += 26
        estimatedHeight += 22

        // Bảng món
        estimatedHeight += 38
        if (receipt.items.isEmpty()) {
            estimatedHeight += 30
        } else {
            receipt.items.forEach { item ->
                estimatedHeight += if (item.tenFood.length > 18) 54 else 30
            }
        }
        estimatedHeight += 24

        // Tổng tiền & Thanh toán
        if (receipt.tienGio > 0) estimatedHeight += 28
        if (receipt.tongTienMon > 0) estimatedHeight += 28
        if (receipt.giamGia > 0) estimatedHeight += 28
        estimatedHeight += 42 // Tổng cộng
        if (receipt.daTamThu > 0 && !receipt.daThuTien) estimatedHeight += 56
        if (receipt.daThuTien) estimatedHeight += 32
        estimatedHeight += 30 // Hình thức thanh toán
        estimatedHeight += 22

        // Lời chào & Ghi chú chân trang
        if (receipt.loiChao.isNotBlank()) estimatedHeight += 56
        if (receipt.ghiChu.isNotBlank()) estimatedHeight += 30
        estimatedHeight += 70
        return estimatedHeight
    }

    /**
     * Render toàn bộ hóa đơn ra Bitmap đen trắng (hỗ trợ cả K58 = 384px và K80 = 576px)
     */
    fun renderReceiptBitmap(receipt: ReceiptData, widthPx: Int = WIDTH_K58): Bitmap {
        val targetWidth = widthPx.coerceIn(WIDTH_K58, WIDTH_K80)
        val scale = targetWidth.toFloat() / WIDTH_K58.toFloat()
        val estimatedHeight = (estimateReceiptHeight(receipt) * scale).toInt().coerceAtLeast(160)
        val bitmap = Bitmap.createBitmap(targetWidth, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.scale(scale, scale)
        drawReceiptOnCanvas(canvas, receipt)
        canvas.restore()
        return bitmap
    }

    /**
     * Vẽ hóa đơn dạng vector trực tiếp lên Canvas (dùng chung cho cả Bitmap POS 58 và PDF hệ thống)
     */
    fun drawReceiptOnCanvas(canvas: Canvas, receipt: ReceiptData): Float {
        val textPaint = Paint().apply {
            color = Color.BLACK
            isAntiAlias = true
        }

        val linePaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 2f
            isAntiAlias = false
        }

        val dashPaint = Paint().apply {
            color = Color.BLACK
            strokeWidth = 1.5f
            pathEffect = DashPathEffect(floatArrayOf(6f, 4f), 0f)
            isAntiAlias = false
        }

        var currentY = 32f
        val leftX = 10f
        val rightX = 374f
        val centerX = WIDTH_K58 / 2f

        // --- VẼ HEADER QUÁN ---
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.textSize = 23f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(receipt.tenQuan.uppercase(), centerX, currentY, textPaint)
        currentY += 26f

        textPaint.textSize = 15.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        if (receipt.diaChi.isNotBlank()) {
            canvas.drawText(receipt.diaChi, centerX, currentY, textPaint)
            currentY += 24f
        }
        if (receipt.sdtHotline.isNotBlank()) {
            canvas.drawText("Hotline: ${receipt.sdtHotline}", centerX, currentY, textPaint)
            currentY += 24f
        }

        currentY += 6f
        canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)
        currentY += 28f

        // --- TIÊU ĐỀ PHIẾU ---
        textPaint.textSize = 21f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(receipt.tieuDe.uppercase(), centerX, currentY, textPaint)
        currentY += 10f

        // Dấu trạng thái ĐÃ THU TIỀN / PHIẾU TẠM TÍNH
        val stampText = if (receipt.daThuTien) "✓ ĐÃ THU TIỀN" else "TẠM TÍNH • CHƯA THU"
        val stampBoxPaint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeWidth = 2f
            isAntiAlias = true
        }
        val boxTop = currentY + 4f
        val boxBottom = boxTop + 28f
        canvas.drawRect(56f, boxTop, WIDTH_K58 - 56f, boxBottom, stampBoxPaint)
        textPaint.textSize = 15.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(stampText, centerX, boxTop + 20f, textPaint)
        currentY = boxBottom + 20f

        textPaint.textSize = 14f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        if (receipt.ngayIn.isNotBlank()) {
            canvas.drawText("Thời gian: ${receipt.ngayIn}", centerX, currentY, textPaint)
            currentY += 20f
        }

        currentY += 6f
        canvas.drawLine(leftX, currentY, rightX, currentY, dashPaint)
        currentY += 26f

        // --- THÔNG TIN BÀN/SÂN & GIỜ CHƠI ---
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.textSize = 18.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText(receipt.tenSan.uppercase(), leftX, currentY, textPaint)
        currentY += 24f

        textPaint.textSize = 15.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        if (receipt.tenKhach.isNotBlank()) {
            val khachText = "Khách: ${receipt.tenKhach}" + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else ""
            canvas.drawText(khachText, leftX, currentY, textPaint)
            currentY += 22f
        }

        if (receipt.thuNgan.isNotBlank()) {
            canvas.drawText("Thu ngân: ${receipt.thuNgan}", leftX, currentY, textPaint)
            currentY += 22f
        }

        if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank()) {
            val gioText = "Vào: ${receipt.gioVao.ifBlank { "--:--" }}  -  Ra: ${receipt.gioRa.ifBlank { "--:--" }}"
            canvas.drawText(gioText, leftX, currentY, textPaint)
            currentY += 22f
        }

        if (receipt.thoiLuongChoi.isNotBlank()) {
            canvas.drawText("Thời lượng: ${receipt.thoiLuongChoi}", leftX, currentY, textPaint)
            currentY += 22f
        }

        currentY += 6f
        canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)
        currentY += 22f

        // --- BẢNG DANH SÁCH MÓN DỊCH VỤ ---
        textPaint.textSize = 14.5f
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)

        // Cột tiêu đề: TÊN MÓN (trái), SL (giữa), THÀNH TIỀN (phải)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("TÊN MÓN / DỊCH VỤ", leftX, currentY, textPaint)

        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText("SL", 240f, currentY, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("THÀNH TIỀN", rightX, currentY, textPaint)
        currentY += 12f

        canvas.drawLine(leftX, currentY, rightX, currentY, dashPaint)
        currentY += 22f

        // Danh sách từng món
        textPaint.textSize = 15f
        if (receipt.items.isEmpty()) {
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
            canvas.drawText("(Không có món phụ kèm)", centerX, currentY, textPaint)
            currentY += 24f
        } else {
            receipt.items.forEach { item ->
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
                val ten = item.tenFood
                val slStr = "${item.soLuong}"
                val tienStr = formatMoney(item.thanhTien)

                // Cột Tên món
                textPaint.textAlign = Paint.Align.LEFT
                if (ten.length <= 18) {
                    canvas.drawText(ten, leftX, currentY, textPaint)
                } else {
                    val line1 = ten.take(18)
                    val line2 = ten.substring(18)
                    canvas.drawText(line1, leftX, currentY, textPaint)
                    canvas.drawText(line2, leftX + 8f, currentY + 20f, textPaint)
                }

                // Cột Số lượng
                textPaint.textAlign = Paint.Align.CENTER
                canvas.drawText(slStr, 240f, currentY, textPaint)

                // Cột Thành tiền
                textPaint.textAlign = Paint.Align.RIGHT
                textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                canvas.drawText(tienStr, rightX, currentY, textPaint)

                currentY += if (ten.length > 18) 44f else 26f
            }
        }

        currentY += 6f
        canvas.drawLine(leftX, currentY, rightX, currentY, linePaint)
        currentY += 24f

        // --- KHỐI TỔNG HỢP TIỀN ---
        textPaint.textSize = 15.5f
        if (receipt.tienGio > 0) {
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Tiền giờ sân:", leftX, currentY, textPaint)

            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${formatMoney(receipt.tienGio)} đ", rightX, currentY, textPaint)
            currentY += 24f
        }

        if (receipt.tongTienMon > 0) {
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Tiền dịch vụ / món:", leftX, currentY, textPaint)

            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${formatMoney(receipt.tongTienMon)} đ", rightX, currentY, textPaint)
            currentY += 24f
        }

        if (receipt.giamGia > 0) {
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Khuyến mãi:", leftX, currentY, textPaint)

            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("-${formatMoney(receipt.giamGia)} đ", rightX, currentY, textPaint)
            currentY += 24f
        }

        currentY += 4f
        // TỔNG CỘNG
        textPaint.textSize = 19.5f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        canvas.drawText("TỔNG CỘNG:", leftX, currentY, textPaint)

        textPaint.textAlign = Paint.Align.RIGHT
        canvas.drawText("${formatMoney(receipt.tongCong)} đ", rightX, currentY, textPaint)
        currentY += 26f

        if (receipt.daTamThu > 0L && !receipt.daThuTien) {
            textPaint.textSize = 15.5f
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText("Đã tạm thu:", leftX, currentY, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("-${formatMoney(receipt.daTamThu)} đ", rightX, currentY, textPaint)
            currentY += 24f

            textPaint.textSize = 17.5f
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("CÒN PHẢI THU:", leftX, currentY, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("${formatMoney(receipt.conPhaiThu)} đ", rightX, currentY, textPaint)
            currentY += 26f
        }

        if (receipt.daThuTien) {
            textPaint.textSize = 16.5f
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            canvas.drawText("TRẠNG THÁI:", leftX, currentY, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            canvas.drawText("ĐÃ THU TIỀN", rightX, currentY, textPaint)
            currentY += 26f
        }

        // Hình thức thanh toán
        textPaint.textSize = 14f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        canvas.drawText("Hình thức: ${receipt.hinhThucThanhToan}", leftX, currentY, textPaint)
        currentY += 24f

        currentY += 6f
        canvas.drawLine(leftX, currentY, rightX, currentY, dashPaint)
        currentY += 24f

        // --- FOOTER CHÂN TRANG ---
        textPaint.textAlign = Paint.Align.CENTER
        if (receipt.loiChao.isNotBlank()) {
            textPaint.textSize = 15f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            receipt.loiChao.split("\n").filter { it.isNotBlank() }.forEach { line ->
                canvas.drawText(line, centerX, currentY, textPaint)
                currentY += 22f
            }
        }

        if (receipt.ghiChu.isNotBlank()) {
            textPaint.textSize = 13.5f
            textPaint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
            canvas.drawText(receipt.ghiChu, centerX, currentY, textPaint)
            currentY += 20f
        }

        return currentY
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
        isCompactA5: Boolean = false
    ) {
        val marginX = if (isCompactA5) 18f else 28f
        val marginY = if (isCompactA5) 18f else 26f
        val w = (pageWidth - marginX * 2f).coerceAtLeast(320f)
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
        canvas.drawText("Số HĐ:  $soHd          Ngày:  ${receipt.ngayIn}", x0 + w / 2f, y, textPaint)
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
        val minDefaultRows = if (isCompactA5) 10 else 15
        val totalRows = maxOf(minDefaultRows, receipt.items.size)
        val availTableH = (pageHeight - y - 78f).coerceAtLeast(180f)
        val headerH = 22f
        val rowH = ((availTableH - headerH) / totalRows.toFloat()).coerceIn(13.5f, 20f)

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
     * Kết xuất ảnh Hóa đơn độ phân giải cao (1080px ngang, thẻ trắng bo góc sắc nét, có Logo & dấu màu trạng thái)
     * chuyên dùng để gửi cho khách qua Zalo, Messenger, Facebook, Telegram...
     */
    fun renderSocialShareBitmap(receipt: ReceiptData): Bitmap {
        val canvasW = 1080
        val outerPad = 36f
        val cardX = outerPad
        val cardW = canvasW - outerPad * 2f
        val innerPad = 44f
        val contentX = cardX + innerPad
        val contentW = cardW - innerPad * 2f
        val colQtyW = 112f
        val colAmtW = 256f
        val colNameW = contentW - colQtyW - colAmtW - 24f

        val logoBmp = decodeLogoSafely(receipt.logoPath, maxPx = 220)

        fun wrapLines(text: String, paint: Paint, maxW: Float): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            val result = mutableListOf<String>()
            for (para in trimmed.split('\n')) {
                val words = para.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.isEmpty()) continue
                var cur = words.first()
                for (i in 1 until words.size) {
                    val cand = "$cur ${words[i]}"
                    if (paint.measureText(cand) <= maxW) {
                        cur = cand
                    } else {
                        result.add(cur)
                        cur = words[i]
                    }
                }
                result.add(cur)
            }
            return result
        }

        fun layoutOrDraw(canvas: Canvas?, totalHeight: Float): Float {
            val ink = Color.rgb(17, 24, 39)
            val muted = Color.rgb(75, 85, 99)
            val divider = Color.rgb(226, 232, 240)
            val strongDiv = Color.rgb(148, 163, 184)
            val emerald = Color.rgb(5, 150, 105)
            val emeraldBg = Color.rgb(236, 253, 245)
            val amber = Color.rgb(217, 119, 6)
            val amberBg = Color.rgb(255, 251, 235)
            val redAccent = Color.rgb(220, 38, 38)

            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            if (canvas != null) {
                canvas.drawColor(Color.rgb(241, 245, 249))
                val cardRect = RectF(cardX, outerPad, cardX + cardW, (totalHeight - outerPad).coerceAtLeast(outerPad + 200f))
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                canvas.drawRoundRect(cardRect, 34f, 34f, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f
                p.color = Color.rgb(203, 213, 225)
                canvas.drawRoundRect(cardRect, 34f, 34f, p)
                p.style = Paint.Style.FILL
            }

            fun drawWrapped(
                text: String,
                x: Float,
                topY: Float,
                width: Float,
                sizePx: Float,
                color: Int,
                bold: Boolean = false,
                italic: Boolean = false,
                align: Paint.Align = Paint.Align.LEFT
            ): Float {
                if (text.isBlank()) return 0f
                val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = sizePx
                    this.color = color
                    textAlign = align
                    val style = when {
                        bold && italic -> Typeface.BOLD_ITALIC
                        bold -> Typeface.BOLD
                        italic -> Typeface.ITALIC
                        else -> Typeface.NORMAL
                    }
                    typeface = Typeface.create(Typeface.DEFAULT, style)
                }
                val lines = wrapLines(text, tp, width)
                if (lines.isEmpty()) return 0f
                val fm = tp.fontMetrics
                val lineH = (fm.descent - fm.ascent) + 6f
                var cy = topY - fm.ascent
                val anchorX = when (align) {
                    Paint.Align.CENTER -> x + width / 2f
                    Paint.Align.RIGHT -> x + width
                    else -> x
                }
                for (ln in lines) {
                    canvas?.drawText(ln, anchorX, cy, tp)
                    cy += lineH
                }
                return lines.size * lineH
            }

            fun drawHLine(yPos: Float, color: Int, stroke: Float) {
                if (canvas == null) return
                val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    this.color = color
                    strokeWidth = stroke
                }
                canvas.drawLine(contentX, yPos, contentX + contentW, yPos, lp)
            }

            var y = outerPad + innerPad

            if (logoBmp != null && logoBmp.width > 0 && logoBmp.height > 0) {
                val maxBox = 144f
                val sc = minOf(maxBox / logoBmp.width.toFloat(), maxBox / logoBmp.height.toFloat())
                val dw = logoBmp.width * sc
                val dh = logoBmp.height * sc
                if (canvas != null) {
                    val lx = contentX + (contentW - dw) / 2f
                    canvas.drawBitmap(logoBmp, null, RectF(lx, y, lx + dw, y + dh), Paint(Paint.FILTER_BITMAP_FLAG))
                }
                y += dh + 20f
            }

            y += drawWrapped(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), contentX, y, contentW, 42f, ink, bold = true, align = Paint.Align.CENTER) + 8f
            if (receipt.diaChi.isNotBlank()) {
                y += drawWrapped(receipt.diaChi, contentX, y, contentW, 27f, muted, align = Paint.Align.CENTER) + 6f
            }
            if (receipt.sdtHotline.isNotBlank()) {
                y += drawWrapped("Hotline: ${receipt.sdtHotline}", contentX, y, contentW, 27f, muted, align = Paint.Align.CENTER) + 8f
            }

            y += 14f
            drawHLine(y, strongDiv, 2.4f)
            y += 24f

            y += drawWrapped(receipt.tieuDe.ifBlank { "PHIẾU THANH TOÁN" }.uppercase(), contentX, y, contentW, 38f, ink, bold = true, align = Paint.Align.CENTER) + 16f

            val badgeText = if (receipt.daThuTien) "✓ ĐÃ THU TIỀN" else "TẠM TÍNH • CHƯA THU"
            val bColor = if (receipt.daThuTien) emerald else amber
            val bFill = if (receipt.daThuTien) emeraldBg else amberBg
            val badgeW = 420f
            val badgeH = 56f
            if (canvas != null) {
                val bx = contentX + (contentW - badgeW) / 2f
                val br = RectF(bx, y, bx + badgeW, y + badgeH)
                val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = bFill }
                canvas.drawRoundRect(br, 16f, 16f, bp)
                bp.style = Paint.Style.STROKE
                bp.strokeWidth = 2.8f
                bp.color = bColor
                canvas.drawRoundRect(br, 16f, 16f, bp)
                drawWrapped(badgeText, bx, y + 11f, badgeW, 26f, bColor, bold = true, align = Paint.Align.CENTER)
            }
            y += badgeH + 16f

            if (receipt.ngayIn.isNotBlank()) {
                y += drawWrapped(receipt.ngayIn, contentX, y, contentW, 26f, muted, align = Paint.Align.CENTER) + 8f
            }
            y += 12f

            fun drawMeta(label: String, value: String, boldVal: Boolean = false, valColor: Int = ink) {
                if (value.isBlank()) return
                val lw = 270f
                val vw = contentW - lw - 16f
                val h1 = drawWrapped(label, contentX, y, lw, 28f, muted, align = Paint.Align.LEFT)
                val h2 = drawWrapped(value, contentX + lw + 16f, y, vw, if (boldVal) 29f else 28f, valColor, bold = boldVal, align = Paint.Align.RIGHT)
                y += maxOf(h1, h2) + 12f
            }

            if (receipt.soHoaDonText.isNotBlank()) drawMeta("Số hóa đơn:", receipt.soHoaDonText, boldVal = true)
            if (receipt.tenSan.isNotBlank() && receipt.tenSan != "HĐ ${receipt.soHoaDonText}") drawMeta("Vị trí / Bàn:", receipt.tenSan, boldVal = true)
            if (receipt.tenKhach.isNotBlank()) {
                val kh = receipt.tenKhach + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else ""
                drawMeta("Khách hàng:", kh)
            } else if (receipt.sdtKhach.isNotBlank()) {
                drawMeta("SĐT khách:", receipt.sdtKhach)
            }
            if (receipt.diaChiKhach.isNotBlank()) drawMeta("Địa chỉ:", receipt.diaChiKhach)
            if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank()) {
                drawMeta("Giờ vào - ra:", "${receipt.gioVao.ifBlank { "--:--" }} - ${receipt.gioRa.ifBlank { "--:--" }}")
            }
            if (receipt.thoiLuongChoi.isNotBlank()) drawMeta("Thời lượng:", receipt.thoiLuongChoi)
            if (receipt.thuNgan.isNotBlank()) drawMeta("Thu ngân:", receipt.thuNgan)

            y += 8f
            drawHLine(y, divider, 2f)
            y += 16f

            val thH = 60f
            if (canvas != null) {
                val hp = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.rgb(248, 250, 252) }
                canvas.drawRoundRect(RectF(contentX, y, contentX + contentW, y + thH), 12f, 12f, hp)
            }
            drawWrapped("MÓN / DỊCH VỤ", contentX + 12f, y + 14f, colNameW - 12f, 26f, muted, bold = true, align = Paint.Align.LEFT)
            drawWrapped("SL", contentX + colNameW + 12f, y + 14f, colQtyW, 26f, muted, bold = true, align = Paint.Align.CENTER)
            drawWrapped("T.TIỀN", contentX + colNameW + colQtyW + 24f, y + 14f, colAmtW - 12f, 26f, muted, bold = true, align = Paint.Align.RIGHT)
            y += thH + 16f

            if (receipt.items.isEmpty()) {
                y += drawWrapped("(Không có món kèm theo)", contentX, y, contentW, 26f, muted, italic = true, align = Paint.Align.CENTER) + 16f
            } else {
                receipt.items.forEachIndexed { idx, item ->
                    val nameH = drawWrapped(item.tenFood, contentX, y, colNameW, 29f, ink, bold = true, align = Paint.Align.LEFT)
                    var leftH = nameH
                    if (item.donGia > 0L) {
                        val unitSuffix = if (item.dviTinh.isNotBlank()) " / ${item.dviTinh}" else ""
                        leftH += 4f + drawWrapped("${formatMoney(item.donGia)} đ$unitSuffix", contentX, y + nameH + 4f, colNameW, 25f, muted, align = Paint.Align.LEFT)
                    }
                    val qtyStr = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
                    val qH = drawWrapped(qtyStr, contentX + colNameW + 12f, y, colQtyW, 29f, ink, bold = true, align = Paint.Align.CENTER)
                    val aH = drawWrapped("${formatMoney(item.thanhTien)} đ", contentX + colNameW + colQtyW + 24f, y, colAmtW, 29f, ink, bold = true, align = Paint.Align.RIGHT)
                    y += maxOf(leftH, maxOf(qH, aH)) + 16f
                    if (idx < receipt.items.lastIndex) {
                        drawHLine(y - 6f, divider, 1.4f)
                    }
                }
            }

            y += 8f
            drawHLine(y, strongDiv, 2.4f)
            y += 24f

            if (receipt.tienGio > 0L) drawMeta("Tiền giờ:", "${formatMoney(receipt.tienGio)} đ")
            if (receipt.tongTienMon > 0L && (receipt.tienGio > 0L || receipt.giamGia > 0L)) {
                drawMeta("Cộng tiền hàng:", "${formatMoney(receipt.tongTienMon)} đ")
            }
            if (receipt.giamGia > 0L) {
                val kmLabel = if (receipt.tenKhuyenMai.isNotBlank()) "Khuyến mãi (${receipt.tenKhuyenMai}):" else "Khuyến mãi:"
                drawMeta(kmLabel, "-${formatMoney(receipt.giamGia)} đ", boldVal = true, valColor = amber)
            }

            val totalColor = if (receipt.daThuTien) emerald else redAccent
            val tlH = drawWrapped("TỔNG CỘNG:", contentX, y + 4f, 340f, 35f, ink, bold = true, align = Paint.Align.LEFT)
            val tvH = drawWrapped("${formatMoney(receipt.tongCong)} đ", contentX + 340f, y, contentW - 340f, 40f, totalColor, bold = true, align = Paint.Align.RIGHT)
            y += maxOf(tlH, tvH) + 16f

            if (receipt.soTienBangChu.isNotBlank()) {
                y += drawWrapped("Bằng chữ: ${receipt.soTienBangChu}", contentX, y, contentW, 25f, muted, italic = true, align = Paint.Align.RIGHT) + 12f
            }
            if (receipt.daTamThu > 0L && !receipt.daThuTien) {
                drawMeta("Đã tạm thu:", "-${formatMoney(receipt.daTamThu)} đ", boldVal = true, valColor = emerald)
                drawMeta("CÒN PHẢI THU:", "${formatMoney(receipt.conPhaiThu)} đ", boldVal = true, valColor = redAccent)
            }
            if (receipt.hinhThucThanhToan.isNotBlank()) {
                drawMeta(if (receipt.daThuTien) "Thanh toán:" else "Hình thức dự kiến:", receipt.hinhThucThanhToan, boldVal = receipt.daThuTien)
            }

            if (receipt.ghiChu.isNotBlank() || receipt.loiChao.isNotBlank()) {
                y += 12f
                drawHLine(y, divider, 2f)
                y += 20f
                if (receipt.ghiChu.isNotBlank()) {
                    y += drawWrapped(receipt.ghiChu, contentX, y, contentW, 26f, muted, align = Paint.Align.CENTER) + 10f
                }
                if (receipt.loiChao.isNotBlank()) {
                    y += drawWrapped(receipt.loiChao, contentX, y, contentW, 27f, ink, bold = true, align = Paint.Align.CENTER) + 8f
                }
            }

            y += innerPad
            return y
        }

        val measuredH = layoutOrDraw(null, 0f)
        val finalH = (measuredH + outerPad).toInt().coerceAtLeast(720)
        val outBmp = Bitmap.createBitmap(canvasW, finalH, Bitmap.Config.ARGB_8888)
        layoutOrDraw(Canvas(outBmp), finalH.toFloat())
        runCatching { logoBmp?.recycle() }
        return outBmp
    }
}
