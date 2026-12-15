package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.data.local.LocalImagePlatform
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.docSoTienBangChu
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.awt.BasicStroke
import java.awt.Color
import java.awt.Font
import java.awt.Frame
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.awt.image.BufferedImage
import java.awt.print.PageFormat
import java.awt.print.Paper
import java.awt.print.Printable
import java.awt.print.PrinterJob
import java.io.File
import java.text.DecimalFormat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.print.PrintService
import javax.print.PrintServiceLookup
import javax.print.attribute.HashPrintRequestAttributeSet
import javax.print.attribute.standard.DialogOwner
import javax.print.attribute.standard.MediaSizeName
import javax.print.attribute.standard.OrientationRequested

/**
 * Triển khai in ấn trên Windows / Desktop:
 * - Tuyệt đối KHÔNG chạy PrintServiceLookup, printDialog() hoặc job.print() trên luồng Swing EDT để chống treo cứng giao diện.
 * - Dùng DialogOwner(alwaysOnTopFrame) để hộp thoại In / Lưu PDF của Windows luôn nổi lên trên cùng, không bao giờ bị kẹt dưới cửa sổ Compose.
 * - Hỗ trợ đầy đủ 4 khổ thương mại: Khổ A4, Khổ A5, POS 80mm, POS 58mm.
 */
actual object PosPrinterService {
    private const val KEY_LAST_PRINTER = "DESKTOP_LAST_PRINTER_NAME"
    private val moneyFormatter = DecimalFormat("#,###")
    private val spoolerLookupExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "kitpos-print-lookup").apply { isDaemon = true }
    }

    private fun fmtMoney(amount: Long): String = moneyFormatter.format(amount).replace(',', '.')

    private fun lookupServicesWithTimeout(timeoutSeconds: Long = 4L): Array<PrintService> {
        return try {
            val future = spoolerLookupExecutor.submit<Array<PrintService>> {
                PrintServiceLookup.lookupPrintServices(null, null) ?: emptyArray()
            }
            future.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: Exception) {
            emptyArray()
        }
    }

    private fun lookupDefaultServiceWithTimeout(timeoutSeconds: Long = 3L): PrintService? {
        return try {
            val future = spoolerLookupExecutor.submit<PrintService?> {
                PrintServiceLookup.lookupDefaultPrintService()
            }
            future.get(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: Exception) {
            null
        }
    }

    actual fun getPairedPrinters(): List<BluetoothPrinter> {
        return try {
            val services = lookupServicesWithTimeout(3L)
            val saved = getLastConnectedPrinterAddress()
            services.map { svc ->
                BluetoothPrinter(
                    name = svc.name,
                    address = svc.name,
                    isConnected = svc.name == saved
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    actual fun hasBluetoothPermission(): Boolean = true

    actual fun isBluetoothEnabled(): Boolean = true

    actual fun requestBluetoothPermission() {}

    actual fun openBluetoothSettings() {
        runCatching {
            ProcessBuilder("cmd", "/c", "start", "ms-settings:printers").start()
        }
    }

    actual fun openAppSettings() {
        openBluetoothSettings()
    }

    actual fun getLastConnectedPrinterAddress(): String? {
        return KitStorage.getString(KEY_LAST_PRINTER, "").ifBlank { null }
    }

    actual fun saveLastConnectedPrinterAddress(address: String) {
        KitStorage.putString(KEY_LAST_PRINTER, address)
    }

    private fun twoColLine(left: String, right: String, cols: Int): String {
        val l = left.trim()
        val r = right.trim()
        val spaces = cols - l.length - r.length
        return if (spaces >= 1) {
            l + " ".repeat(spaces) + r
        } else {
            val maxL = (cols - r.length - 1).coerceAtLeast(4)
            l.take(maxL) + " " + r
        }
    }

    private fun buildThermalLinesDesktop(receipt: ReceiptData, cols: Int): List<String> = buildList {
        val eq = "=".repeat(cols)
        val dash = "-".repeat(cols)
        add(receipt.tenQuan.ifBlank { "CỬA HÀNG" }.uppercase())
        if (receipt.diaChi.isNotBlank()) add("ĐC: ${receipt.diaChi}")
        if (receipt.sdtHotline.isNotBlank()) add("ĐT: ${receipt.sdtHotline}")
        add(eq)
        add(receipt.tieuDe.ifBlank { "HÓA ĐƠN BÁN HÀNG" }.uppercase())
        val soHd = receipt.soHoaDonText.ifBlank { receipt.tenSan }
        if (soHd.isNotBlank()) add(twoColLine("Số HĐ: $soHd", receipt.ngayIn, cols))
        else if (receipt.ngayIn.isNotBlank()) add("Ngày: ${receipt.ngayIn}")
        if (receipt.tenKhach.isNotBlank()) {
            val kh = receipt.tenKhach + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else ""
            add("Khách: $kh")
        }
        if (receipt.thuNgan.isNotBlank()) add("Thu ngân: ${receipt.thuNgan}")
        add(dash)
        add(twoColLine("HÀNG HÓA", "SL   THÀNH TIỀN", cols))
        add(dash)
        receipt.items.forEach { item ->
            val qtyStr = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
            val right = "${qtyStr.padStart(3)} ${fmtMoney(item.thanhTien).padStart(11)}"
            val maxName = (cols - right.length - 1).coerceAtLeast(12)
            if (item.tenFood.length <= maxName) {
                add(item.tenFood.padEnd(cols - right.length) + right)
            } else {
                add(item.tenFood)
                add(" ".repeat((cols - right.length).coerceAtLeast(1)) + right)
            }
        }
        if (receipt.tienGio > 0L) add(twoColLine("Tiền giờ:", "${fmtMoney(receipt.tienGio)} đ", cols))
        if (receipt.giamGia > 0L) add(twoColLine("Khuyến mãi:", "-${fmtMoney(receipt.giamGia)} đ", cols))
        add(dash)
        add(twoColLine("TỔNG CỘNG:", "${fmtMoney(receipt.tongCong)} đ", cols))
        add(twoColLine("Thanh toán:", receipt.hinhThucThanhToan, cols))
        if (receipt.daThuTien) add("TRẠNG THÁI: ĐÃ THU TIỀN")
        add(eq)
        if (receipt.ghiChu.isNotBlank()) add(receipt.ghiChu)
        receipt.loiChao.split("\n").filter { it.isNotBlank() }.forEach { add(it) }
    }

    /**
     * Tạo một Frame ẩn alwaysOnTop làm chủ sở hữu cho hộp thoại In của Windows
     * giúp hộp thoại Print / Save PDF luôn nổi lên trên cùng, không bao giờ bị chìm sau cửa sổ ứng dụng.
     */
    private fun <T> withTopMostPrintOwner(block: (Frame?) -> T): T {
        var owner: Frame? = null
        return try {
            owner = runCatching {
                Frame().apply {
                    isUndecorated = true
                    isAlwaysOnTop = true
                    setSize(1, 1)
                    setLocationRelativeTo(null)
                }
            }.getOrNull()
            block(owner)
        } finally {
            runCatching { owner?.dispose() }
        }
    }

    actual suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val format = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
            val cols = if (format == InvoicePaperFormat.POS_80) 46 else 32
            onLog?.invoke("Đang chuẩn bị in hóa đơn (${format.badgeLabel}) tới máy in '$deviceAddress'...")
            printThermalOnDesktop(
                printerName = deviceAddress,
                lines = buildThermalLinesDesktop(receipt, cols),
                paperFormat = format,
                interactiveFallback = false
            )
            saveLastConnectedPrinterAddress(deviceAddress)
            onLog?.invoke("Đã gửi lệnh in thành công tới '$deviceAddress'!")
            true
        }
    }

    actual fun supportsSystemPdfPrint(): Boolean = true

    actual suspend fun printOrExportPdf(receipt: ReceiptData): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val format = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
            printByFormatInternal(receipt, format)
        }
    }

    actual suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val tagged = receipt.copy(
                paperFormatCode = paperFormat.code,
                isTabularInvoiceLayout = !paperFormat.isThermalRoll && receipt.isTabularInvoiceLayout
            )
            printByFormatInternal(tagged, paperFormat)
        }
    }

    private fun printByFormatInternal(receipt: ReceiptData, format: InvoicePaperFormat): String {
        if (format.isThermalRoll) {
            val cols = if (format == InvoicePaperFormat.POS_80) 46 else 32
            val savedPrinter = getLastConnectedPrinterAddress().orEmpty()
            return printThermalOnDesktop(
                printerName = savedPrinter,
                lines = buildThermalLinesDesktop(receipt, cols),
                paperFormat = format,
                interactiveFallback = true
            )
        }

        // Giải mã ảnh Logo trước trên luồng IO để không đọc đĩa bên trong callback Printable.print()
        val preloadedLogo: BufferedImage? = if (receipt.logoPath.isNotBlank()) {
            runCatching {
                val f = File(receipt.logoPath)
                if (f.exists()) ImageIO.read(f) else null
            }.getOrNull()
        } else null

        val services = lookupServicesWithTimeout(4L)
        val savedName = getLastConnectedPrinterAddress()
        val preferredService = services.firstOrNull { !savedName.isNullOrBlank() && it.name.equals(savedName, ignoreCase = true) }
            ?: lookupDefaultServiceWithTimeout(2L)
            ?: services.firstOrNull { it.name.contains("PDF", ignoreCase = true) }

        val job = PrinterJob.getPrinterJob()
        if (preferredService != null) {
            runCatching { job.printService = preferredService }
        }
        val safeCode = receipt.soHoaDonText.ifBlank { receipt.tenSan.ifBlank { "0001" } }
        job.jobName = "HoaDon_${format.code}_$safeCode"

        val isCompactA5 = (format == InvoicePaperFormat.A5)
        if (receipt.isTabularInvoiceLayout) {
            job.setPrintable { graphics, pageFormat, pageIndex ->
                drawTabularInvoiceDesktop(
                    g2 = graphics as Graphics2D,
                    pageFormat = pageFormat,
                    pageIndex = pageIndex,
                    receipt = receipt,
                    preloadedLogo = preloadedLogo,
                    isCompactA5 = isCompactA5
                )
            }
        } else {
            val lines = buildThermalLinesDesktop(receipt, 46)
            job.setPrintable { graphics, pageFormat, pageIndex ->
                if (pageIndex > 0) return@setPrintable Printable.NO_SUCH_PAGE
                graphics.font = Font("Monospaced", Font.PLAIN, 10)
                var y = pageFormat.imageableY.toInt() + 18
                val x = pageFormat.imageableX.toInt() + 14
                for (line in lines) {
                    graphics.drawString(line, x, y)
                    y += 14
                }
                Printable.PAGE_EXISTS
            }
        }

        return withTopMostPrintOwner { ownerFrame ->
            val attrs = HashPrintRequestAttributeSet().apply {
                add(if (isCompactA5) MediaSizeName.ISO_A5 else MediaSizeName.ISO_A4)
                add(OrientationRequested.PORTRAIT)
                if (ownerFrame != null) {
                    runCatching { add(DialogOwner(ownerFrame)) }
                }
            }
            val confirmed = try {
                job.printDialog(attrs)
            } catch (_: Exception) {
                job.printDialog()
            }
            if (confirmed) {
                runCatching { job.printService?.name?.let { saveLastConnectedPrinterAddress(it) } }
                job.print(attrs)
                "Đã gửi lệnh in ${format.badgeLabel} thành công!"
            } else {
                "Đã đóng hộp thoại in (hóa đơn vẫn được lưu doanh thu)."
            }
        }
    }

    private fun drawTabularInvoiceDesktop(
        g2: Graphics2D,
        pageFormat: PageFormat,
        pageIndex: Int,
        receipt: ReceiptData,
        preloadedLogo: BufferedImage?,
        isCompactA5: Boolean
    ): Int {
        val minDefaultRows = if (isCompactA5) 10 else 15
        val totalRows = maxOf(minDefaultRows, receipt.items.size)
        val firstPageCapacity = if (isCompactA5) 14 else 22
        val nextPageCapacity = if (isCompactA5) 20 else 30
        val totalPages = if (totalRows <= firstPageCapacity) {
            1
        } else {
            1 + ((totalRows - firstPageCapacity + nextPageCapacity - 1) / nextPageCapacity)
        }
        if (pageIndex >= totalPages) return Printable.NO_SUCH_PAGE

        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        val padX = if (isCompactA5) 10 else 16
        val padY = if (isCompactA5) 10 else 14
        val x0 = pageFormat.imageableX.toInt() + padX
        val y0 = pageFormat.imageableY.toInt() + padY
        val w = (pageFormat.imageableWidth.toInt() - padX * 2).coerceAtLeast(260)
        var y = y0

        val fontFamily = "SansSerif"
        val inkDark = Color(0x11, 0x18, 0x27)
        val inkMuted = Color(0x4B, 0x55, 0x63)
        val borderGray = Color(0x47, 0x55, 0x69)
        val lightHeaderBg = Color(0xF1, 0xF5, 0xF9)
        val dottedStroke = BasicStroke(0.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, floatArrayOf(2f, 2.5f), 0f)
        val solidThin = BasicStroke(0.85f)

        if (pageIndex == 0) {
            val logoW = if (isCompactA5) 52 else 68
            val logoH = if (isCompactA5) 38 else 46
            var textStartX = x0
            if (preloadedLogo != null) {
                g2.drawImage(preloadedLogo, x0, y, logoW, logoH, null)
                textStartX = x0 + logoW + 10
            }
            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, if (isCompactA5) 11 else 12)
            g2.drawString(receipt.tenQuan.ifBlank { "TÊN CỬA HÀNG / CÔNG TY" }.uppercase(), textStartX, y + 13)

            g2.color = inkMuted
            g2.font = Font(fontFamily, Font.PLAIN, if (isCompactA5) 8 else 9)
            g2.drawString("Địa chỉ: ${receipt.diaChi.ifBlank { "..." }}", textStartX, y + 26)
            g2.drawString("Điện thoại: ${receipt.sdtHotline.ifBlank { "..." }}", textStartX, y + 38)
            y += if (isCompactA5) 46 else 52

            g2.color = Color(0xCB, 0xD5, 0xE1)
            g2.stroke = solidThin
            g2.drawLine(x0, y, x0 + w, y)
            y += if (isCompactA5) 18 else 22

            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, if (isCompactA5) 14 else 16)
            val title = receipt.tieuDe.ifBlank { "HÓA ĐƠN BÁN HÀNG" }.uppercase()
            val titleW = g2.fontMetrics.stringWidth(title)
            g2.drawString(title, x0 + (w - titleW) / 2, y)
            y += if (isCompactA5) 14 else 17

            g2.font = Font(fontFamily, Font.PLAIN, if (isCompactA5) 9 else 10)
            val soHd = receipt.soHoaDonText.ifBlank { if (receipt.idHdon > 0L) receipt.idHdon.toString().padStart(4, '0') else "0001" }
            val subMeta = "Số HĐ:  $soHd          Ngày:  ${receipt.ngayIn}"
            val subW = g2.fontMetrics.stringWidth(subMeta)
            g2.drawString(subMeta, x0 + (w - subW) / 2, y)
            y += if (isCompactA5) 16 else 20

            val splitX = x0 + (w * 0.62f).toInt()
            val metaFontSize = if (isCompactA5) 9 else 10
            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, metaFontSize)
            g2.drawString("Khách hàng:", x0, y)
            g2.font = Font(fontFamily, Font.PLAIN, metaFontSize)
            g2.drawString(receipt.tenKhach, x0 + 64, y)
            g2.color = inkMuted
            g2.stroke = dottedStroke
            g2.drawLine(x0 + 62, y + 3, splitX - 10, y + 3)

            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, metaFontSize)
            g2.drawString("SĐT:", splitX, y)
            g2.font = Font(fontFamily, Font.PLAIN, metaFontSize)
            g2.drawString(receipt.sdtKhach, splitX + 28, y)
            g2.color = inkMuted
            g2.drawLine(splitX + 26, y + 3, x0 + w, y + 3)
            y += if (isCompactA5) 15 else 18

            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, metaFontSize)
            g2.drawString("Địa chỉ:", x0, y)
            g2.font = Font(fontFamily, Font.PLAIN, metaFontSize)
            g2.drawString(receipt.diaChiKhach, x0 + 46, y)
            g2.color = inkMuted
            g2.drawLine(x0 + 44, y + 3, x0 + w, y + 3)
            g2.stroke = solidThin
            y += 12
        }

        val colStt = if (isCompactA5) 24 else 32
        val colDvt = if (isCompactA5) 38 else 48
        val colQty = if (isCompactA5) 42 else 54
        val colPrice = if (isCompactA5) 62 else 76
        val colAmount = if (isCompactA5) 72 else 86
        val colName = (w - colStt - colDvt - colQty - colPrice - colAmount).coerceAtLeast(80)
        val colWidths = intArrayOf(colStt, colName, colDvt, colQty, colPrice, colAmount)
        val headers = arrayOf("STT", "Tên hàng hóa / Dịch vụ", "ĐVT", "SL", "Đơn giá", "Thành tiền")
        val headerH = if (isCompactA5) 19 else 22
        val rowH = if (isCompactA5) 17 else 20
        val tableFontSize = if (isCompactA5) 8 else 9

        g2.color = lightHeaderBg
        g2.fillRect(x0, y, w, headerH)
        g2.color = borderGray
        g2.stroke = solidThin
        g2.drawRect(x0, y, w, headerH)

        g2.font = Font(fontFamily, Font.BOLD, tableFontSize)
        var cx = x0
        for (c in headers.indices) {
            val cw = colWidths[c]
            if (c > 0) {
                g2.color = borderGray
                g2.drawLine(cx, y, cx, y + headerH)
            }
            g2.color = inkDark
            val hw = g2.fontMetrics.stringWidth(headers[c])
            g2.drawString(headers[c], cx + (cw - hw) / 2, y + (headerH * 0.68f).toInt())
            cx += cw
        }
        y += headerH

        val startRow = if (pageIndex == 0) 0 else firstPageCapacity + (pageIndex - 1) * nextPageCapacity
        val endRow = if (pageIndex == 0) minOf(totalRows, firstPageCapacity) else minOf(totalRows, startRow + nextPageCapacity)

        g2.font = Font(fontFamily, Font.PLAIN, tableFontSize)
        for (r in startRow until endRow) {
            g2.color = borderGray
            g2.drawRect(x0, y, w, rowH)
            val item = receipt.items.getOrNull(r)
            var rx = x0
            val textY = y + (rowH * 0.72f).toInt()
            for (c in colWidths.indices) {
                val cw = colWidths[c]
                if (c > 0) {
                    g2.color = borderGray
                    g2.drawLine(rx, y, rx, y + rowH)
                }
                g2.color = inkDark
                val text = when (c) {
                    0 -> (r + 1).toString()
                    1 -> item?.tenFood.orEmpty()
                    2 -> item?.dviTinh.orEmpty()
                    3 -> if (item != null) item.soLuongDisplay.ifBlank { item.soLuong.toString() } else ""
                    4 -> if (item != null && item.donGia > 0L) fmtMoney(item.donGia) else ""
                    5 -> if (item != null && (item.thanhTien > 0L || item.tenFood.isNotBlank())) fmtMoney(item.thanhTien) else ""
                    else -> ""
                }
                if (text.isNotEmpty()) {
                    val fm = g2.fontMetrics
                    when (c) {
                        0, 2, 3 -> {
                            val tw = fm.stringWidth(text)
                            g2.drawString(text, rx + (cw - tw) / 2, textY)
                        }
                        4, 5 -> {
                            val tw = fm.stringWidth(text)
                            g2.drawString(text, rx + cw - tw - 5, textY)
                        }
                        else -> {
                            var clipped = text
                            while (clipped.length > 3 && fm.stringWidth(clipped) > cw - 8) {
                                clipped = clipped.dropLast(2) + "…"
                            }
                            g2.drawString(clipped, rx + 5, textY)
                        }
                    }
                }
                rx += cw
            }
            y += rowH
        }

        if (pageIndex == totalPages - 1) {
            y += if (isCompactA5) 16 else 20
            g2.color = inkDark
            g2.font = Font(fontFamily, Font.BOLD, if (isCompactA5) 10 else 11)
            val totalStr = "${fmtMoney(receipt.tongCong)} đ"
            val totalBoxW = if (isCompactA5) 115 else 135
            val totalBoxX = x0 + w - totalBoxW
            val label = "TỔNG CỘNG THANH TOÁN:"
            val lw = g2.fontMetrics.stringWidth(label)
            g2.drawString(label, totalBoxX - lw - 10, y)

            val tw = g2.fontMetrics.stringWidth(totalStr)
            g2.drawString(totalStr, x0 + w - tw - 2, y)
            g2.stroke = BasicStroke(1.3f)
            g2.drawLine(totalBoxX, y + 4, x0 + w, y + 4)

            y += if (isCompactA5) 16 else 20
            val bangChu = receipt.soTienBangChu.ifBlank { docSoTienBangChu(receipt.tongCong) }
            g2.font = Font(fontFamily, Font.PLAIN, tableFontSize)
            val prefix = "Số tiền viết bằng chữ: "
            val pw = g2.fontMetrics.stringWidth(prefix)
            g2.drawString(prefix, x0, y)
            g2.font = Font(fontFamily, Font.ITALIC, tableFontSize)
            val bw = g2.fontMetrics.stringWidth(bangChu)
            g2.drawString(bangChu, x0 + pw, y)
            g2.stroke = BasicStroke(0.6f)
            g2.color = inkMuted
            g2.drawLine(x0 + pw, y + 2, x0 + pw + bw, y + 2)
        }

        return Printable.PAGE_EXISTS
    }

    actual suspend fun printQuickTest(
        deviceAddress: String,
        printMode: PrintMode,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            onLog?.invoke("Đang gửi phiếu in thử tới máy in '$deviceAddress'...")
            val lines = listOf(
                "=== IN THỬ HỆ THỐNG KITSOFT POS ===",
                "Máy in: $deviceAddress",
                "Trạng thái: Kết nối ổn định 100%",
                "Tiếng Việt có dấu: Cà phê sữa đá - 22.000 đ",
                "==================================="
            )
            printThermalOnDesktop(
                printerName = deviceAddress,
                lines = lines,
                paperFormat = InvoicePaperFormat.POS_80,
                interactiveFallback = false
            )
            saveLastConnectedPrinterAddress(deviceAddress)
            onLog?.invoke("In thử thành công!")
            true
        }
    }

    private fun printThermalOnDesktop(
        printerName: String,
        lines: List<String>,
        paperFormat: InvoicePaperFormat,
        interactiveFallback: Boolean
    ): String {
        val services = lookupServicesWithTimeout(4L)
        val matchedService = if (printerName.isNotBlank()) {
            services.firstOrNull { it.name.equals(printerName, ignoreCase = true) }
        } else null

        val job = PrinterJob.getPrinterJob()
        if (matchedService != null) {
            runCatching { job.printService = matchedService }
        } else {
            val def = lookupDefaultServiceWithTimeout(2L)
            if (def != null) runCatching { job.printService = def }
        }

        val isPos80 = (paperFormat == InvoicePaperFormat.POS_80)
        val paperWidthPt = if (isPos80) 226.0 else 164.0
        val marginPt = 6.0
        val lineHeightPt = if (isPos80) 12 else 11
        val fontSizePt = if (isPos80) 8 else 7
        val paperHeightPt = (lines.size * lineHeightPt + 48).toDouble().coerceAtLeast(220.0)

        val pf = job.defaultPage()
        val paper = Paper().apply {
            setSize(paperWidthPt, paperHeightPt)
            setImageableArea(marginPt, marginPt, paperWidthPt - marginPt * 2, paperHeightPt - marginPt * 2)
        }
        pf.paper = paper

        job.setPrintable({ graphics, pageFormat, pageIndex ->
            if (pageIndex > 0) return@setPrintable Printable.NO_SUCH_PAGE
            val g2 = graphics as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g2.color = Color.BLACK
            g2.font = Font("Monospaced", Font.PLAIN, fontSizePt)
            var y = pageFormat.imageableY.toInt() + 12
            val x = pageFormat.imageableX.toInt() + 2
            for (line in lines) {
                g2.drawString(line, x, y)
                y += lineHeightPt
            }
            Printable.PAGE_EXISTS
        }, pf)

        if (matchedService != null && !matchedService.name.contains("PDF", ignoreCase = true)) {
            job.print()
            return "Đã in bill ${paperFormat.badgeLabel} ra máy '${matchedService.name}'!"
        }

        if (!interactiveFallback) {
            if (job.printService == null) {
                throw Exception("Không tìm thấy máy in '$printerName' trên Windows!")
            }
            job.print()
            return "Đã gửi lệnh in ${paperFormat.badgeLabel}!"
        }

        return withTopMostPrintOwner { ownerFrame ->
            val attrs = HashPrintRequestAttributeSet().apply {
                if (ownerFrame != null) {
                    runCatching { add(DialogOwner(ownerFrame)) }
                }
            }
            val confirmed = try {
                job.printDialog(attrs)
            } catch (_: Exception) {
                job.printDialog()
            }
            if (confirmed) {
                runCatching { job.printService?.name?.let { saveLastConnectedPrinterAddress(it) } }
                job.print()
                "Đã gửi in ${paperFormat.badgeLabel} thành công!"
            } else {
                "Đã đóng hộp thoại chọn máy in."
            }
        }
    }

    actual suspend fun shareReceiptAsImage(receipt: ReceiptData): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val img = renderDesktopShareImage(receipt)
            val shareDir = File(LocalImagePlatform.getImagesDirectoryPath(), "shared_bills").apply { mkdirs() }
            val rawTag = receipt.soHoaDonText.ifBlank { receipt.tenSan }.ifBlank { "Bill" }
            val safeTag = rawTag.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Bill" }
            val outFile = File(shareDir, "BanLe_HoaDon_${safeTag}_${System.currentTimeMillis()}.png")
            ImageIO.write(img, "png", outFile)

            // Tự động đưa ảnh Bill vào Clipboard hệ thống để thu ngân bấm Ctrl+V dán thẳng vào Zalo PC / Messenger / Facebook
            runCatching {
                val transferable = object : Transferable {
                    override fun getTransferDataFlavors(): Array<DataFlavor> = arrayOf(DataFlavor.imageFlavor)
                    override fun isDataFlavorSupported(flavor: DataFlavor): Boolean = DataFlavor.imageFlavor.equals(flavor)
                    override fun getTransferData(flavor: DataFlavor): Any {
                        if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                        return img
                    }
                }
                Toolkit.getDefaultToolkit().systemClipboard.setContents(transferable, null)
            }

            // Mở Explorer trỏ sẵn tới file ảnh PNG vừa xuất để tiện kéo thả nếu cần
            runCatching {
                val os = System.getProperty("os.name").orEmpty().lowercase()
                if (os.contains("win")) {
                    ProcessBuilder("explorer.exe", "/select,${outFile.absolutePath}").start()
                }
            }
            "Đã chép ảnh Bill vào bộ nhớ tạm (bấm Ctrl+V dán vào Zalo / Messenger) & lưu PNG!"
        }
    }

    private fun renderDesktopShareImage(receipt: ReceiptData): BufferedImage {
        val canvasW = 1080
        val outerPad = 36
        val cardX = outerPad
        val cardW = canvasW - outerPad * 2
        val innerPad = 44
        val contentX = cardX + innerPad
        val contentW = cardW - innerPad * 2
        val colQtyW = 112
        val colAmtW = 256
        val colNameW = contentW - colQtyW - colAmtW - 24

        val logoImg: BufferedImage? = receipt.logoPath.trim().takeIf { it.isNotEmpty() }?.let { raw ->
            val direct = File(raw)
            val resolved = if (direct.exists() && direct.isFile) direct else File(LocalImagePlatform.getImagesDirectoryPath(), direct.name)
            if (resolved.exists() && resolved.isFile) runCatching { ImageIO.read(resolved) }.getOrNull() else null
        }

        fun wrapText(g: Graphics2D, text: String, font: Font, maxW: Int): List<String> {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return emptyList()
            val fm = g.getFontMetrics(font)
            val out = mutableListOf<String>()
            for (para in trimmed.split('\n')) {
                val words = para.split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (words.isEmpty()) continue
                var cur = words.first()
                for (i in 1 until words.size) {
                    val cand = "$cur ${words[i]}"
                    if (fm.stringWidth(cand) <= maxW) cur = cand else { out.add(cur); cur = words[i] }
                }
                out.add(cur)
            }
            return out
        }

        fun layoutOrDraw(g: Graphics2D, draw: Boolean, totalH: Int): Int {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)

            val ink = Color(17, 24, 39)
            val muted = Color(75, 85, 99)
            val divider = Color(226, 232, 240)
            val strongDiv = Color(148, 163, 184)
            val emerald = Color(5, 150, 105)
            val emeraldBg = Color(236, 253, 245)
            val amber = Color(217, 119, 6)
            val amberBg = Color(255, 251, 235)
            val redAccent = Color(220, 38, 38)

            if (draw) {
                g.color = Color(241, 245, 249)
                g.fillRect(0, 0, canvasW, totalH)
                val ch = (totalH - outerPad * 2).coerceAtLeast(200)
                g.color = Color.WHITE
                g.fillRoundRect(cardX, outerPad, cardW, ch, 34, 34)
                g.color = Color(203, 213, 225)
                g.stroke = BasicStroke(2.2f)
                g.drawRoundRect(cardX, outerPad, cardW, ch, 34, 34)
            }

            fun drawBlock(text: String, x: Int, topY: Int, width: Int, size: Int, color: Color, style: Int = Font.PLAIN, align: Int = 0): Int {
                if (text.isBlank()) return 0
                val font = Font(Font.SANS_SERIF, style, size)
                val lines = wrapText(g, text, font, width)
                if (lines.isEmpty()) return 0
                val fm = g.getFontMetrics(font)
                val lh = fm.height + 4
                if (draw) {
                    g.font = font
                    g.color = color
                    var cy = topY + fm.ascent
                    for (ln in lines) {
                        val sw = fm.stringWidth(ln)
                        val dx = when (align) {
                            1 -> x + (width - sw) / 2
                            2 -> x + width - sw
                            else -> x
                        }
                        g.drawString(ln, dx, cy)
                        cy += lh
                    }
                }
                return lines.size * lh
            }

            fun drawLine(yPos: Int, color: Color, stroke: Float) {
                if (!draw) return
                g.color = color
                g.stroke = BasicStroke(stroke)
                g.drawLine(contentX, yPos, contentX + contentW, yPos)
            }

            var y = outerPad + innerPad
            if (logoImg != null && logoImg.width > 0 && logoImg.height > 0) {
                val maxBox = 140.0
                val sc = minOf(maxBox / logoImg.width, maxBox / logoImg.height)
                val dw = (logoImg.width * sc).toInt().coerceAtLeast(1)
                val dh = (logoImg.height * sc).toInt().coerceAtLeast(1)
                if (draw) g.drawImage(logoImg, contentX + (contentW - dw) / 2, y, dw, dh, null)
                y += dh + 18
            }

            y += drawBlock(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), contentX, y, contentW, 38, ink, Font.BOLD, 1) + 6
            if (receipt.diaChi.isNotBlank()) y += drawBlock(receipt.diaChi, contentX, y, contentW, 24, muted, Font.PLAIN, 1) + 4
            if (receipt.sdtHotline.isNotBlank()) y += drawBlock("Hotline: ${receipt.sdtHotline}", contentX, y, contentW, 24, muted, Font.PLAIN, 1) + 6
            y += 12; drawLine(y, strongDiv, 2f); y += 20

            y += drawBlock(receipt.tieuDe.ifBlank { "PHIẾU THANH TOÁN" }.uppercase(), contentX, y, contentW, 34, ink, Font.BOLD, 1) + 14
            val badgeText = if (receipt.daThuTien) "✓ ĐÃ THU TIỀN" else "TẠM TÍNH • CHƯA THU"
            val bColor = if (receipt.daThuTien) emerald else amber
            val bFill = if (receipt.daThuTien) emeraldBg else amberBg
            val bw = 400; val bh = 52
            if (draw) {
                val bx = contentX + (contentW - bw) / 2
                g.color = bFill; g.fillRoundRect(bx, y, bw, bh, 16, 16)
                g.color = bColor; g.stroke = BasicStroke(2.4f); g.drawRoundRect(bx, y, bw, bh, 16, 16)
                drawBlock(badgeText, bx, y + 10, bw, 23, bColor, Font.BOLD, 1)
            }
            y += bh + 14
            if (receipt.ngayIn.isNotBlank()) y += drawBlock(receipt.ngayIn, contentX, y, contentW, 23, muted, Font.PLAIN, 1) + 10

            fun meta(label: String, value: String, boldVal: Boolean = false, col: Color = ink) {
                if (value.isBlank()) return
                val lw = 260; val vw = contentW - lw - 14
                val h1 = drawBlock(label, contentX, y, lw, 25, muted, Font.PLAIN, 0)
                val h2 = drawBlock(value, contentX + lw + 14, y, vw, 25, col, if (boldVal) Font.BOLD else Font.PLAIN, 2)
                y += maxOf(h1, h2) + 10
            }

            if (receipt.soHoaDonText.isNotBlank()) meta("Số hóa đơn:", receipt.soHoaDonText, true)
            if (receipt.tenSan.isNotBlank() && receipt.tenSan != "HĐ ${receipt.soHoaDonText}") meta("Vị trí / Bàn:", receipt.tenSan, true)
            if (receipt.tenKhach.isNotBlank()) {
                meta("Khách hàng:", receipt.tenKhach + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else "")
            }
            if (receipt.diaChiKhach.isNotBlank()) meta("Địa chỉ:", receipt.diaChiKhach)
            if (receipt.thoiLuongChoi.isNotBlank()) meta("Thời lượng:", receipt.thoiLuongChoi)
            if (receipt.thuNgan.isNotBlank()) meta("Thu ngân:", receipt.thuNgan)

            y += 8; drawLine(y, divider, 1.5f); y += 14
            if (draw) { g.color = Color(248, 250, 252); g.fillRoundRect(contentX, y, contentW, 54, 10, 10) }
            drawBlock("MÓN / DỊCH VỤ", contentX + 10, y + 12, colNameW - 10, 23, muted, Font.BOLD, 0)
            drawBlock("SL", contentX + colNameW + 10, y + 12, colQtyW, 23, muted, Font.BOLD, 1)
            drawBlock("T.TIỀN", contentX + colNameW + colQtyW + 24, y + 12, colAmtW - 10, 23, muted, Font.BOLD, 2)
            y += 68

            receipt.items.forEachIndexed { idx, item ->
                val nh = drawBlock(item.tenFood, contentX, y, colNameW, 26, ink, Font.BOLD, 0)
                var lh = nh
                if (item.donGia > 0L) {
                    val unitSuf = if (item.dviTinh.isNotBlank()) " / ${item.dviTinh}" else ""
                    lh += 3 + drawBlock("${fmtMoney(item.donGia)} đ$unitSuf", contentX, y + nh + 3, colNameW, 22, muted, Font.PLAIN, 0)
                }
                val qStr = item.soLuongDisplay.ifBlank { item.soLuong.toString() }
                val qh = drawBlock(qStr, contentX + colNameW + 10, y, colQtyW, 26, ink, Font.BOLD, 1)
                val ah = drawBlock("${fmtMoney(item.thanhTien)} đ", contentX + colNameW + colQtyW + 24, y, colAmtW, 26, ink, Font.BOLD, 2)
                y += maxOf(lh, maxOf(qh, ah)) + 14
                if (idx < receipt.items.lastIndex) drawLine(y - 5, divider, 1.2f)
            }

            y += 8; drawLine(y, strongDiv, 2f); y += 20
            if (receipt.tienGio > 0L) meta("Tiền giờ:", "${fmtMoney(receipt.tienGio)} đ")
            if (receipt.giamGia > 0L) meta("Khuyến mãi:", "-${fmtMoney(receipt.giamGia)} đ", true, amber)

            val tCol = if (receipt.daThuTien) emerald else redAccent
            val tl = drawBlock("TỔNG CỘNG:", contentX, y + 4, 340, 32, ink, Font.BOLD, 0)
            val tv = drawBlock("${fmtMoney(receipt.tongCong)} đ", contentX + 340, y, contentW - 340, 36, tCol, Font.BOLD, 2)
            y += maxOf(tl, tv) + 14

            if (receipt.hinhThucThanhToan.isNotBlank()) meta("Thanh toán:", receipt.hinhThucThanhToan, receipt.daThuTien)
            if (receipt.ghiChu.isNotBlank() || receipt.loiChao.isNotBlank()) {
                y += 10; drawLine(y, divider, 1.5f); y += 16
                if (receipt.ghiChu.isNotBlank()) y += drawBlock(receipt.ghiChu, contentX, y, contentW, 23, muted, Font.PLAIN, 1) + 8
                if (receipt.loiChao.isNotBlank()) y += drawBlock(receipt.loiChao, contentX, y, contentW, 24, ink, Font.BOLD, 1) + 6
            }
            return y + innerPad
        }

        val probe = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val probeG = probe.createGraphics()
        val measuredH = try { layoutOrDraw(probeG, false, 0) } finally { probeG.dispose() }
        val finalH = (measuredH + outerPad).coerceAtLeast(680)
        val outImg = BufferedImage(canvasW, finalH, BufferedImage.TYPE_INT_RGB)
        val g2 = outImg.createGraphics()
        try {
            layoutOrDraw(g2, true, finalH)
        } finally {
            g2.dispose()
        }
        return outImg
    }
}
