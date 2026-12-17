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
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.DecimalFormat
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO
import javax.print.DocFlavor
import javax.print.PrintService
import javax.print.PrintServiceLookup
import javax.print.SimpleDoc
import javax.print.attribute.HashPrintRequestAttributeSet
import javax.print.attribute.standard.DialogOwner
import javax.print.attribute.standard.Media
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

    private fun fmtMoney(amount: Long): String = ReceiptFormatHelper.formatComma(amount)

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

    private fun isVirtualDocPrinterName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        return lower.contains("pdf") || lower.contains("onenote") || lower.contains("xps") || lower.contains("fax")
    }

    private fun isThermalSpoolerPrinterName(name: String?): Boolean {
        if (name.isNullOrBlank()) return false
        val lower = name.lowercase()
        if (isVirtualDocPrinterName(lower)) return false
        val thermalHints = listOf(
            "xp-", "xp80", "xp58", "xprinter", "pos", "58", "80", "rongta", "zywell",
            "hprt", "tm-", "gprinter", "bixolon", "star", "sunphor", "mpt", "mtp", "thermal", "receipt", "bill"
        )
        return thermalHints.any { lower.contains(it) }
    }

    private fun sendRawEscPosToWindowsService(service: PrintService, rawBytes: ByteArray) {
        val pj = service.createPrintJob()
        val doc = SimpleDoc(rawBytes, DocFlavor.BYTE_ARRAY.AUTOSENSE, null)
        pj.print(doc, null)
    }

    private fun resolveLongestRollMedia(service: PrintService?, isPos80: Boolean): Media? {
        if (service == null) return null
        val supported = runCatching {
            service.getSupportedAttributeValues(Media::class.java, null, null) as? Array<*>
        }.getOrNull() ?: return null
        val targetTag = if (isPos80) "80" else "58"
        val rollMedia = supported.filterIsInstance<Media>().filter { m ->
            val s = m.toString().lowercase()
            s.contains(targetTag) && (s.contains("3276") || s.contains("297") || s.contains("210"))
        }
        return rollMedia.firstOrNull { it.toString().contains("3276") }
            ?: rollMedia.firstOrNull { it.toString().contains("297") }
            ?: rollMedia.firstOrNull()
    }

    actual fun getPairedPrinters(): List<BluetoothPrinter> {
        return try {
            val saved = getLastConnectedPrinterAddress()
            val btDevices = WindowsBluetoothPosPrinter.listPairedPrinters().map { bt ->
                BluetoothPrinter(
                    name = bt.displayTitle,
                    address = bt.addressToken,
                    isConnected = bt.addressToken.equals(saved, ignoreCase = true) || bt.isConnectedNow
                )
            }
            val services = lookupServicesWithTimeout(3L)
            val systemPrinters = services.map { svc ->
                BluetoothPrinter(
                    name = svc.name,
                    address = svc.name,
                    isConnected = svc.name == saved
                )
            }
            (btDevices + systemPrinters).sortedWith(
                compareByDescending<BluetoothPrinter> { it.address.equals(saved, ignoreCase = true) && (!isVirtualDocPrinterName(it.name) || btDevices.isEmpty()) }
                    .thenByDescending { WindowsBluetoothPosPrinter.isBluetoothToken(it.address) }
                    .thenBy { isVirtualDocPrinterName(it.name) }
            )
        } catch (_: Exception) {
            emptyList()
        }
    }

    actual fun hasBluetoothPermission(): Boolean = true

    actual fun isBluetoothEnabled(): Boolean = WindowsBluetoothPosPrinter.isBluetoothReadyOrNotPresent()

    actual fun requestBluetoothPermission() {}

    actual fun openBluetoothSettings() {
        runCatching {
            val target = if (WindowsBluetoothPosPrinter.isWindows) "ms-settings:bluetooth" else "ms-settings:printers"
            ProcessBuilder("cmd", "/c", "start", target).start()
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
        val dash = "-".repeat(cols)
        val shortDash = "-".repeat((cols * 46 / 100).coerceAtLeast(14)).let { sd ->
            " ".repeat(((cols - sd.length) / 2).coerceAtLeast(0)) + sd
        }
        fun centerLine(s: String): String {
            val t = s.trim()
            return if (t.length >= cols) t else " ".repeat((cols - t.length) / 2) + t
        }
        add(centerLine(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase()))
        val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
        if (addrLine.isNotBlank()) add(centerLine(addrLine))
        val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
        if (phoneLine.isNotBlank()) add(centerLine(phoneLine))
        add(shortDash)
        add(centerLine(ReceiptFormatHelper.resolvedTitle(receipt)))
        val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
        if (invNo.isNotBlank()) add(centerLine("Số : $invNo"))
        val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
        if (dateOnly.isNotBlank()) add(centerLine("Ngày: $dateOnly"))

        if (receipt.gioVao.isNotBlank() && receipt.gioRa.isNotBlank()) {
            add("Giờ vào: ${receipt.gioVao}  Giờ ra: ${receipt.gioRa}")
        } else if (receipt.gioVao.isNotBlank()) {
            add("Giờ vào: ${receipt.gioVao}")
        }
        val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
        if (tableName.isNotBlank()) {
            val isSan = com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO
            add("${if (isSan) "Sân:" else "Bàn:"} $tableName")
        }
        add("Khách hàng: ${ReceiptFormatHelper.resolvedCustomerDisplay(receipt)}")
        if (receipt.thuNgan.isNotBlank()) add("Thu ngân: ${receipt.thuNgan}")
        add(dash)
        val hasItemCk = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
        if (cols >= 44) {
            val ckW = if (hasItemCk) 5 else 0 // " " + 4 chars
            val nw = cols - 24 - ckW
            val headCk = if (hasItemCk) " " + "CK".padStart(4) else ""
            add("Tên hàng".padEnd(nw) + "Đ.giá".padStart(8) + headCk + " " + "SL".padStart(4) + " " + "TT".padStart(9))
            add(dash)
            receipt.items.forEach { item ->
                val dg = fmtMoney(ReceiptFormatHelper.itemUnitPrice(item)).padStart(8)
                val ckPart = if (hasItemCk) " " + "${item.chietKhauPercent}%".padStart(4) else ""
                val sl = ReceiptFormatHelper.itemQuantityText(item).padStart(4)
                val tt = fmtMoney(item.thanhTien).padStart(9)
                val right = "$dg$ckPart $sl $tt"
                if (item.tenFood.length <= nw - 1) {
                    add(item.tenFood.padEnd(nw) + right)
                } else {
                    add(item.tenFood.take(nw - 1).padEnd(nw) + right)
                    add(item.tenFood.substring(nw - 1))
                }
            }
        } else {
            val ckW = if (hasItemCk) 3 else 0
            val nw = (cols - 20 - ckW).coerceAtLeast(8)
            val headCk = if (hasItemCk) " " + "CK".padStart(2) else ""
            add("Tên hàng".take(nw).padEnd(nw) + "Đ.giá".padStart(7) + headCk + " " + "SL".padStart(3) + " " + "TT".padStart(8))
            add(dash)
            receipt.items.forEach { item ->
                val dg = fmtMoney(ReceiptFormatHelper.itemUnitPrice(item)).padStart(7)
                val ckPart = if (hasItemCk) " " + "${item.chietKhauPercent}%".padStart(2) else ""
                val sl = ReceiptFormatHelper.itemQuantityText(item).padStart(3)
                val tt = fmtMoney(item.thanhTien).padStart(8)
                val right = "$dg$ckPart $sl $tt"
                if (item.tenFood.length <= nw - 1) {
                    add(item.tenFood.padEnd(nw) + right)
                } else {
                    add(item.tenFood.take(nw - 1).padEnd(nw) + right)
                    add(item.tenFood.substring(nw - 1))
                }
            }
        }
        add(dash)
        if (receipt.tienGio > 0L) add(twoColLine("Tiền giờ", fmtMoney(receipt.tienGio), cols))
        add(twoColLine("Tổng thành tiền", fmtMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)), cols))
        if (receipt.giamGia > 0L) {
            add(twoColLine("Chiết khấu", "-${fmtMoney(receipt.giamGia)}", cols))
            if (receipt.tenKhuyenMai.isNotBlank()) {
                add("(${receipt.tenKhuyenMai.trim()})".take(cols))
            }
        }
        add(twoColLine("Tổng cộng", fmtMoney(receipt.tongCong), cols))
        if (receipt.daThuTien) {
            add(twoColLine("Tiền khách trả", fmtMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)), cols))
            add(twoColLine("Tiền thừa", fmtMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)), cols))
        } else if (receipt.daTamThu > 0L) {
            add(twoColLine("Đã tạm thu", "-${fmtMoney(receipt.daTamThu)}", cols))
            add(twoColLine("Còn phải thu", fmtMoney(receipt.conPhaiThu), cols))
        }
        add(shortDash)
        receipt.loiChao.ifBlank { "Cám Ơn Quý Khách!" }.split("\n").filter { it.isNotBlank() }.forEach { add(centerLine(it)) }
        if (receipt.ghiChu.isNotBlank() && !receipt.ghiChu.startsWith("ĐC khách:", ignoreCase = true)) {
            add(centerLine(receipt.ghiChu))
        }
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

    private suspend fun sendReceiptOverWindowsBluetooth(
        btToken: String,
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode,
        copies: Int = 1,
        onLog: ((String) -> Unit)?
    ) {
        val safeCopies = copies.coerceIn(1, 10)
        val btAddr = WindowsBluetoothPosPrinter.parseBtMacToLong(btToken)
            ?: throw IllegalArgumentException("Địa chỉ Bluetooth không hợp lệ: $btToken")
        val matchedBt = WindowsBluetoothPosPrinter.listPairedPrinters().firstOrNull { it.btAddrLong == btAddr }
        val displayName = matchedBt?.name ?: WindowsBluetoothPosPrinter.formatMac(btAddr)
        val isPos80 = paperFormat == InvoicePaperFormat.POS_80
        val cols = if (isPos80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58

        val copyReceipts = ReceiptPrintTracker.prepareCopiesAndLog(
            receipt = receipt,
            copies = safeCopies,
            hinhThucIn = "${paperFormat.code}_BT",
            targetLabel = displayName
        )

        // Chỉ truyền lệnh ESC/POS văn bản (không truyền ảnh đồ họa tránh máy in nhiệt mini bỏ qua dữ liệu)
        val withAccents = printMode == PrintMode.TEXT_WITH_ACCENTS
        val copySuffix = if (copyReceipts.size > 1) " (${copyReceipts.size} phiếu)" else ""
        onLog?.invoke("📄 Đang tạo lệnh in ${paperFormat.shortLabel}$copySuffix bảng 5 cột (${if (withAccents) "có dấu" else "không dấu chuẩn"}) cho $displayName...")
        val out = ByteArrayOutputStream(2048 * copyReceipts.size)
        for (copyReceipt in copyReceipts) {
            val bytes = CommonEscPosBuilder.buildReceiptTextBytes(
                receipt = copyReceipt,
                withAccents = withAccents,
                columns = cols
            )
            out.write(bytes)
        }
        val rawBytes = out.toByteArray()
        val chunks = rawBytes.toList().chunked(512).map { it.toByteArray() }
        WindowsBluetoothPosPrinter.sendEscPosPackets(
            btAddrLong = btAddr,
            printerDisplayName = displayName,
            packets = chunks,
            interPacketDelayMs = 15L,
            onLog = onLog
        )
    }

    actual suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode,
        copies: Int,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            if (copies <= 0) return@runCatching true
            val safeCopies = copies.coerceIn(1, 10)
            val explicitFmt = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
            val resolvedThermal = when {
                explicitFmt.isThermalRoll -> explicitFmt
                com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat.isThermalRoll ->
                    com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat
                else -> InvoicePaperFormat.POS_58
            }
            if (WindowsBluetoothPosPrinter.isBluetoothToken(deviceAddress)) {
                val btAddr = WindowsBluetoothPosPrinter.parseBtMacToLong(deviceAddress)
                val btName = btAddr?.let { addr ->
                    WindowsBluetoothPosPrinter.listPairedPrinters().firstOrNull { it.btAddrLong == addr }?.name
                }
                val finalBtFmt = if (!explicitFmt.isThermalRoll) {
                    InvoicePaperFormat.suggestFromPrinterName(btName) ?: resolvedThermal
                } else resolvedThermal
                sendReceiptOverWindowsBluetooth(
                    btToken = deviceAddress,
                    receipt = receipt,
                    paperFormat = finalBtFmt,
                    printMode = printMode,
                    copies = safeCopies,
                    onLog = onLog
                )
                saveLastConnectedPrinterAddress(deviceAddress)
                return@runCatching true
            }

            val finalWinFmt = if (!explicitFmt.isThermalRoll) {
                InvoicePaperFormat.suggestFromPrinterName(deviceAddress) ?: resolvedThermal
            } else resolvedThermal
            val cols = if (finalWinFmt == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
            onLog?.invoke("Đang chuẩn bị in hóa đơn (${finalWinFmt.badgeLabel} • $cols cột • $safeCopies phiếu) tới máy in '$deviceAddress'...")
            printThermalOnDesktop(
                printerName = deviceAddress,
                lines = buildThermalLinesDesktop(receipt, cols),
                receiptForGraphic = receipt,
                paperFormat = finalWinFmt,
                interactiveFallback = isVirtualDocPrinterName(deviceAddress),
                copies = safeCopies
            )
            saveLastConnectedPrinterAddress(deviceAddress)
            onLog?.invoke("Đã gửi lệnh in thành công tới '$deviceAddress'!")
            true
        }
    }

    actual fun supportsSystemPdfPrint(): Boolean = true

    actual suspend fun printOrExportPdf(receipt: ReceiptData, copies: Int): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (copies <= 0) return@runCatching "Không in (số lượng phiếu = 0)"
            val format = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
            printByFormatInternal(receipt, format, PrintMode.TEXT_NO_ACCENTS, copies.coerceIn(1, 10))
        }
    }

    actual suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode,
        copies: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (copies <= 0) return@runCatching "Không in (số lượng phiếu = 0)"
            val tagged = receipt.copy(
                paperFormatCode = paperFormat.code,
                isTabularInvoiceLayout = receipt.isTabularInvoiceLayout || com.kitsoft.quanlysan.config.ShopPreferences.isTabularLayoutPreferred()
            )
            printByFormatInternal(tagged, paperFormat, printMode, copies.coerceIn(1, 10))
        }
    }

    private suspend fun printByFormatInternal(
        receipt: ReceiptData,
        format: InvoicePaperFormat,
        printMode: PrintMode = PrintMode.TEXT_NO_ACCENTS,
        copies: Int = 1
    ): String {
        val safeCopies = copies.coerceIn(1, 10)
        if (format.isThermalRoll) {
            val savedPrinter = getLastConnectedPrinterAddress().orEmpty()
            val btTarget = when {
                WindowsBluetoothPosPrinter.isBluetoothToken(savedPrinter) -> savedPrinter
                savedPrinter.isBlank() || isVirtualDocPrinterName(savedPrinter) ->
                    WindowsBluetoothPosPrinter.listPairedPrinters().firstOrNull()?.addressToken.orEmpty()
                else -> ""
            }
            if (btTarget.isNotBlank()) {
                sendReceiptOverWindowsBluetooth(
                    btToken = btTarget,
                    receipt = receipt,
                    paperFormat = format,
                    printMode = printMode,
                    copies = safeCopies,
                    onLog = null
                )
                saveLastConnectedPrinterAddress(btTarget)
                val copyText = if (safeCopies > 1) " ($safeCopies phiếu)" else ""
                return "Đã in hóa đơn ${format.badgeLabel}$copyText qua Bluetooth thành công!"
            }

            val cols = if (format == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
            return printThermalOnDesktop(
                printerName = savedPrinter,
                lines = buildThermalLinesDesktop(receipt, cols),
                receiptForGraphic = receipt,
                paperFormat = format,
                interactiveFallback = true,
                copies = safeCopies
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
        var stampedCopies: List<ReceiptData> = (1..safeCopies).map { idx ->
            if (safeCopies > 1) receipt.copy(sttIn = idx, lienText = "Liên $idx") else receipt
        }
        if (receipt.isTabularInvoiceLayout) {
            job.setPrintable { graphics, pageFormat, pageIndex ->
                drawTabularInvoiceDesktop(
                    g2 = graphics as Graphics2D,
                    pageFormat = pageFormat,
                    rawPageIndex = pageIndex,
                    copyReceipts = stampedCopies,
                    preloadedLogo = preloadedLogo,
                    isCompactA5 = isCompactA5
                )
            }
        } else {
            job.setPrintable { graphics, pageFormat, pageIndex ->
                if (pageIndex >= stampedCopies.size) return@setPrintable Printable.NO_SUCH_PAGE
                val copyLines = buildThermalLinesDesktop(stampedCopies[pageIndex], 46)
                graphics.font = Font("Monospaced", Font.PLAIN, 10)
                var y = pageFormat.imageableY.toInt() + 18
                val x = pageFormat.imageableX.toInt() + 14
                for (line in copyLines) {
                    graphics.drawString(line, x, y)
                    y += 14
                }
                Printable.PAGE_EXISTS
            }
        }

        val confirmed = withTopMostPrintOwner { ownerFrame ->
            val attrs = HashPrintRequestAttributeSet().apply {
                add(if (isCompactA5) MediaSizeName.ISO_A5 else MediaSizeName.ISO_A4)
                add(OrientationRequested.PORTRAIT)
                if (ownerFrame != null) {
                    runCatching { add(DialogOwner(ownerFrame)) }
                }
            }
            val accepted = try {
                job.printDialog(attrs)
            } catch (_: Exception) {
                job.printDialog()
            }
            if (accepted) attrs else null
        }
        return if (confirmed != null) {
            val svcName = job.printService?.name.orEmpty()
            if (svcName.isNotBlank()) runCatching { saveLastConnectedPrinterAddress(svcName) }
            stampedCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                receipt = receipt,
                copies = safeCopies,
                hinhThucIn = format.code,
                targetLabel = svcName
            )
            job.print(confirmed)
            "Đã gửi lệnh in ${format.badgeLabel} thành công!"
        } else {
            "Đã đóng hộp thoại in (hóa đơn vẫn được lưu doanh thu)."
        }
    }

    private fun drawTabularInvoiceDesktop(
        g2: Graphics2D,
        pageFormat: PageFormat,
        rawPageIndex: Int,
        copyReceipts: List<ReceiptData>,
        preloadedLogo: BufferedImage?,
        isCompactA5: Boolean
    ): Int {
        val safeCopies = copyReceipts.size.coerceAtLeast(1)
        val baseReceipt = copyReceipts.first()
        val minDefaultRows = if (isCompactA5) 10 else 15
        val totalRows = maxOf(minDefaultRows, baseReceipt.items.size)
        val firstPageCapacity = if (isCompactA5) 14 else 22
        val nextPageCapacity = if (isCompactA5) 20 else 30
        val totalPages = if (totalRows <= firstPageCapacity) {
            1
        } else {
            1 + ((totalRows - firstPageCapacity + nextPageCapacity - 1) / nextPageCapacity)
        }
        if (rawPageIndex >= totalPages * safeCopies) return Printable.NO_SUCH_PAGE
        val copyIdx = (rawPageIndex / totalPages).coerceIn(0, copyReceipts.lastIndex)
        val receipt = copyReceipts[copyIdx]
        val pageIndex = rawPageIndex % totalPages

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
            val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
            val subMeta = buildString {
                append("Số HĐ:  $soHd          Ngày:  ${receipt.ngayIn}")
                if (lienText.isNotBlank()) append("          $lienText")
            }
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
            y += if (isCompactA5) 14 else 18
            if (receipt.giamGia > 0L) {
                g2.color = inkMuted
                g2.font = Font(fontFamily, Font.PLAIN, if (isCompactA5) 9 else 10)
                val subBoxW = if (isCompactA5) 115 else 135
                val subBoxX = x0 + w - subBoxW
                val ckLbl = "Chiết khấu:"
                val ckLw = g2.fontMetrics.stringWidth(ckLbl)
                g2.drawString(ckLbl, subBoxX - ckLw - 10, y)
                val ckVal = "-${fmtMoney(receipt.giamGia)} đ"
                g2.drawString(ckVal, x0 + w - g2.fontMetrics.stringWidth(ckVal) - 2, y)
                if (receipt.tenKhuyenMai.isNotBlank()) {
                    y += if (isCompactA5) 11 else 13
                    g2.font = Font(fontFamily, Font.ITALIC, if (isCompactA5) 8 else 8)
                    val promoTxt = "(${receipt.tenKhuyenMai.trim()})"
                    var clipped = promoTxt
                    while (clipped.length > 3 && g2.fontMetrics.stringWidth(clipped) > w) {
                        clipped = clipped.dropLast(2) + "…"
                    }
                    g2.drawString(clipped, x0 + w - g2.fontMetrics.stringWidth(clipped) - 2, y)
                }
                y += if (isCompactA5) 14 else 16
            }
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
        paperFormat: InvoicePaperFormat,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val activeFmt = if (paperFormat.isThermalRoll) {
                paperFormat
            } else {
                com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat.let {
                    if (it.isThermalRoll) it else InvoicePaperFormat.POS_58
                }
            }
            if (WindowsBluetoothPosPrinter.isBluetoothToken(deviceAddress)) {
                val btAddr = WindowsBluetoothPosPrinter.parseBtMacToLong(deviceAddress)
                    ?: throw IllegalArgumentException("Địa chỉ Bluetooth không hợp lệ: $deviceAddress")
                val matched = WindowsBluetoothPosPrinter.listPairedPrinters().firstOrNull { it.btAddrLong == btAddr }
                val devName = matched?.name ?: "${activeFmt.shortLabel} Bluetooth"
                val finalFmt = if (!paperFormat.isThermalRoll) {
                    InvoicePaperFormat.suggestFromPrinterName(devName) ?: activeFmt
                } else paperFormat
                val testCols = if (finalFmt == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
                val sampleReceipt = ReceiptData(
                    tieuDe = "HOA DON THANH TOAN",
                    tenQuan = "MAN HO PC",
                    diaChi = "30 Xom Con, Bo Ke",
                    sdtHotline = "0909888999",
                    soHoaDonText = "0001",
                    ngayIn = "16/12/2026",
                    gioVao = "16/12/2026 21:30",
                    gioRa = "16/12/2026 22:18",
                    tenSan = "B01",
                    tenKhach = "Khách lẻ",
                    thuNgan = "Quan ly Offline",
                    items = listOf(
                        ReceiptItem(tenFood = "Bún bò Huế đặc biệt", soLuong = 1, donGia = 45000L, thanhTien = 45000L),
                        ReceiptItem(tenFood = "Bạc xỉu đá", soLuong = 2, donGia = 25000L, thanhTien = 50000L)
                    ),
                    tongTienMon = 95000L,
                    tongCong = 95000L,
                    tienKhachDua = 100000L,
                    tienThua = 5000L,
                    daThuTien = true,
                    loiChao = "Cám Ơn Quý Khách!",
                    paperFormatCode = finalFmt.code
                )
                val bytes = CommonEscPosBuilder.buildReceiptTextBytes(
                    receipt = sampleReceipt,
                    withAccents = (printMode == PrintMode.TEXT_WITH_ACCENTS),
                    columns = testCols
                )
                WindowsBluetoothPosPrinter.sendEscPosPackets(
                    btAddrLong = btAddr,
                    printerDisplayName = devName,
                    packets = bytes.toList().chunked(512).map { it.toByteArray() },
                    interPacketDelayMs = 15L,
                    onLog = onLog
                )
                saveLastConnectedPrinterAddress(deviceAddress)
                return@runCatching true
            }

            val finalWinFmt = if (!paperFormat.isThermalRoll) {
                InvoicePaperFormat.suggestFromPrinterName(deviceAddress) ?: activeFmt
            } else paperFormat
            val testCols = if (finalWinFmt == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
            onLog?.invoke("Đang gửi phiếu in thử (${finalWinFmt.badgeLabel}) tới máy in '$deviceAddress'...")
            val rule = "=".repeat(testCols)
            val lines = listOf(
                rule,
                "IN THỬ HỆ THỐNG KITSOFT POS (${finalWinFmt.shortLabel})",
                "Máy in: $deviceAddress",
                "Khổ in: ${finalWinFmt.badgeLabel} ($testCols cột)",
                "Tiếng Việt có dấu: Cà phê sữa đá - 22,000",
                rule
            )
            val testSampleReceipt = ReceiptData(
                tieuDe = "PHIẾU IN THỬ (${finalWinFmt.badgeLabel})",
                tenQuan = com.kitsoft.quanlysan.config.ShopPreferences.shopName.ifBlank { "CỬA HÀNG KITSOFT POS" },
                diaChi = com.kitsoft.quanlysan.config.ShopPreferences.shopAddress,
                sdtHotline = com.kitsoft.quanlysan.config.ShopPreferences.shopHotline,
                soHoaDonText = "TEST-01",
                ngayIn = "17/12/2026 08:25",
                tenSan = "Quầy thu ngân",
                tenKhach = "Khách kiểm tra",
                thuNgan = deviceAddress,
                items = listOf(
                    ReceiptItem(tenFood = "Cà phê sữa đá", dviTinh = "Ly", soLuong = 2, donGia = 22000L, thanhTien = 44000L),
                    ReceiptItem(tenFood = "Bún bò Huế đặc biệt", dviTinh = "Tô", soLuong = 1, donGia = 45000L, thanhTien = 45000L)
                ),
                tongTienMon = 89000L,
                tongCong = 89000L,
                tienKhachDua = 100000L,
                tienThua = 11000L,
                daThuTien = true,
                loiChao = "Kết nối máy in ổn định & Sắc nét!",
                isTabularInvoiceLayout = com.kitsoft.quanlysan.config.ShopPreferences.isTabularLayoutPreferred(),
                paperFormatCode = finalWinFmt.code
            )
            printThermalOnDesktop(
                printerName = deviceAddress,
                lines = lines,
                receiptForGraphic = testSampleReceipt,
                paperFormat = finalWinFmt,
                interactiveFallback = isVirtualDocPrinterName(deviceAddress)
            )
            saveLastConnectedPrinterAddress(deviceAddress)
            onLog?.invoke("In thử thành công!")
            true
        }
    }

    private suspend fun printThermalOnDesktop(
        printerName: String,
        lines: List<String>,
        receiptForGraphic: ReceiptData? = null,
        paperFormat: InvoicePaperFormat,
        interactiveFallback: Boolean,
        copies: Int = 1
    ): String {
        val safeCopies = copies.coerceIn(1, 10)
        val services = lookupServicesWithTimeout(4L)
        val matchedService = if (printerName.isNotBlank()) {
            services.firstOrNull { it.name.equals(printerName, ignoreCase = true) }
        } else null

        val job = PrinterJob.getPrinterJob()
        val effectiveService = matchedService ?: lookupDefaultServiceWithTimeout(2L)
        if (effectiveService != null) {
            runCatching { job.printService = effectiveService }
        }

        val isPos80 = (paperFormat == InvoicePaperFormat.POS_80)
        val effectiveSvcName = effectiveService?.name ?: printerName
        val requiresDialog = interactiveFallback || isVirtualDocPrinterName(effectiveSvcName)

        // Khi in trực tiếp ra máy in nhiệt USB/LAN trên Windows (VD: XP-80C), ưu tiên gửi dải ảnh Raster ESC/POS (GS v 0)
        // qua Print Spooler RAW để độ dài tự động vô hạn theo bill (bill dài không bao giờ bị cắt) và chữ nét 1:1 203 DPI!
        if (receiptForGraphic != null &&
            !requiresDialog &&
            effectiveService != null &&
            isThermalSpoolerPrinterName(effectiveService.name) &&
            effectiveService.isDocFlavorSupported(DocFlavor.BYTE_ARRAY.AUTOSENSE)
        ) {
            val stampedCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                receipt = receiptForGraphic,
                copies = safeCopies,
                hinhThucIn = paperFormat.code,
                targetLabel = effectiveService.name
            )
            val rawOutcome = runCatching {
                val widthPx = if (isPos80) DesktopThermalRasterRenderer.WIDTH_K80 else DesktopThermalRasterRenderer.WIDTH_K58
                val buffer = ByteArrayOutputStream(8192 * stampedCopies.size)
                for (copyReceipt in stampedCopies) {
                    val rasterImg = DesktopThermalRasterRenderer.renderThermalReceiptImage(copyReceipt, widthPx)
                    val singlePackets = DesktopThermalRasterRenderer.convertImageToEscPosPackets(
                        image = rasterImg,
                        stripeHeight = 24,
                        cutPaper = isPos80
                    )
                    singlePackets.forEach { buffer.write(it) }
                }
                sendRawEscPosToWindowsService(effectiveService, buffer.toByteArray())
                val copyText = if (stampedCopies.size > 1) " (${stampedCopies.size} phiếu)" else ""
                "Đã in ảnh hóa đơn ${paperFormat.badgeLabel}$copyText sắc nét ra máy '${effectiveService.name}'!"
            }
            if (rawOutcome.isSuccess) {
                return rawOutcome.getOrThrow()
            }
        }

        val defPf = job.defaultPage()
        val drvW = defPf.width

        // Nếu driver đã khai báo đúng vùng đầu in thực (VD XP-80C: 80(72.1)mm = 204.26pt) -> giữ nguyên width của driver và chừa lề an toàn 2pt mỗi bên!
        val paperWidthPt: Double
        val marginPt: Double
        val usableWidthPt: Double
        if (isPos80) {
            if (drvW in 185.0..215.0) {
                paperWidthPt = drvW
                marginPt = 2.0
                usableWidthPt = drvW - 4.0
            } else {
                paperWidthPt = 226.77
                usableWidthPt = 202.0
                marginPt = (paperWidthPt - usableWidthPt) / 2.0
            }
        } else {
            if (drvW in 120.0..152.0) {
                paperWidthPt = drvW
                marginPt = 2.0
                usableWidthPt = drvW - 4.0
            } else {
                paperWidthPt = 164.41
                usableWidthPt = 140.0
                marginPt = (paperWidthPt - usableWidthPt) / 2.0
            }
        }

        val lineHeightPt = if (isPos80) 14 else 11
        val baseFontSizePt = if (isPos80) 10f else 8f
        val paperHeightPt = if (receiptForGraphic != null) {
            val probeReceipt = if (safeCopies > 1 && receiptForGraphic.lienText.isBlank()) {
                receiptForGraphic.copy(lienText = "Liên $safeCopies")
            } else {
                receiptForGraphic
            }
            val probeImg = BufferedImage(16, 16, BufferedImage.TYPE_INT_RGB)
            val probeG = probeImg.createGraphics()
            val measuredH = try {
                DesktopThermalRasterRenderer.drawVectorThermalReceipt(
                    g = probeG,
                    leftX = marginPt,
                    topY = marginPt + 4.0,
                    contentWidth = usableWidthPt,
                    receipt = probeReceipt,
                    isPos80 = isPos80,
                    draw = false
                )
            } finally {
                probeG.dispose()
            }
            (measuredH + marginPt * 2 + 16.0).coerceAtLeast(180.0)
        } else {
            (lines.size * lineHeightPt + 48).toDouble().coerceAtLeast(220.0)
        }

        val pfCandidate = job.defaultPage()
        val paper = Paper().apply {
            setSize(paperWidthPt, paperHeightPt)
            setImageableArea(marginPt, marginPt, usableWidthPt, paperHeightPt - marginPt * 2)
        }
        pfCandidate.paper = paper
        val pf = runCatching { job.validatePage(pfCandidate) }.getOrDefault(pfCandidate)

        var stampedGraphicCopies: List<ReceiptData> = if (receiptForGraphic != null) {
            (1..safeCopies).map { idx ->
                if (safeCopies > 1) receiptForGraphic.copy(sttIn = idx, lienText = "Liên $idx") else receiptForGraphic
            }
        } else emptyList()

        job.setPrintable({ graphics, pageFormat, pageIndex ->
            if (pageIndex >= safeCopies) return@setPrintable Printable.NO_SUCH_PAGE
            val g2 = graphics as Graphics2D
            if (receiptForGraphic != null) {
                val activeCopy = stampedGraphicCopies.getOrElse(pageIndex) { receiptForGraphic }
                val drawW = pageFormat.imageableWidth.coerceAtLeast(120.0)
                DesktopThermalRasterRenderer.drawVectorThermalReceipt(
                    g = g2,
                    leftX = pageFormat.imageableX,
                    topY = pageFormat.imageableY + 4.0,
                    contentWidth = drawW,
                    receipt = activeCopy,
                    isPos80 = isPos80,
                    draw = true
                )
            } else {
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF)
                g2.color = Color.BLACK
                val maxLineChars = (lines.maxOfOrNull { it.length } ?: 32).coerceAtLeast(24)
                val probeFont = Font(Font.MONOSPACED, Font.BOLD, 10)
                val probeCharW = g2.getFontMetrics(probeFont).charWidth('M').coerceAtLeast(5)
                val availW = (pageFormat.imageableWidth - 2.0).coerceAtLeast(120.0)
                val fitSize = ((10.0 * availW) / (maxLineChars * probeCharW)).toFloat().coerceIn(baseFontSizePt, 12f)
                val chosenFont = Font(Font.MONOSPACED, Font.BOLD, kotlin.math.round(fitSize).toInt())
                g2.font = chosenFont
                val lh = g2.fontMetrics.height.coerceAtLeast(lineHeightPt)
                var y = pageFormat.imageableY.toInt() + g2.fontMetrics.ascent + 4
                val x = pageFormat.imageableX.toInt() + 1
                for (line in lines) {
                    g2.drawString(line, x, y)
                    y += lh
                }
            }
            Printable.PAGE_EXISTS
        }, pf)

        val effectiveSvcName2 = job.printService?.name.orEmpty()
        val requiresDialog2 = interactiveFallback || isVirtualDocPrinterName(effectiveSvcName2)
        val gdiRollMedia = resolveLongestRollMedia(job.printService, isPos80)
        val gdiAttrs = HashPrintRequestAttributeSet().apply {
            if (gdiRollMedia != null) {
                runCatching { add(gdiRollMedia) }
            }
        }

        if (matchedService != null && !requiresDialog2) {
            if (receiptForGraphic != null) {
                stampedGraphicCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                    receipt = receiptForGraphic,
                    copies = safeCopies,
                    hinhThucIn = paperFormat.code,
                    targetLabel = matchedService.name
                )
            }
            if (gdiAttrs.size() > 0) job.print(gdiAttrs) else job.print()
            return "Đã in bill ${paperFormat.badgeLabel} ra máy '${matchedService.name}'!"
        }

        if (!requiresDialog2) {
            if (job.printService == null) {
                throw Exception("Không tìm thấy máy in '$printerName' trên Windows!")
            }
            if (receiptForGraphic != null) {
                stampedGraphicCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                    receipt = receiptForGraphic,
                    copies = safeCopies,
                    hinhThucIn = paperFormat.code,
                    targetLabel = job.printService?.name.orEmpty()
                )
            }
            if (gdiAttrs.size() > 0) job.print(gdiAttrs) else job.print()
            return "Đã gửi lệnh in ${paperFormat.badgeLabel}!"
        }

        val confirmedAttrs = withTopMostPrintOwner { ownerFrame ->
            val attrs = HashPrintRequestAttributeSet().apply {
                if (gdiRollMedia != null) {
                    runCatching { add(gdiRollMedia) }
                }
                if (ownerFrame != null) {
                    runCatching { add(DialogOwner(ownerFrame)) }
                }
            }
            val accepted = try {
                job.printDialog(attrs)
            } catch (_: Exception) {
                job.printDialog()
            }
            if (accepted) attrs else null
        }
        return if (confirmedAttrs != null) {
            val svcName = job.printService?.name.orEmpty()
            if (svcName.isNotBlank()) runCatching { saveLastConnectedPrinterAddress(svcName) }
            if (receiptForGraphic != null) {
                stampedGraphicCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                    receipt = receiptForGraphic,
                    copies = safeCopies,
                    hinhThucIn = paperFormat.code,
                    targetLabel = svcName
                )
            }
            job.print(confirmedAttrs)
            "Đã gửi in ${paperFormat.badgeLabel} thành công!"
        } else {
            "Đã đóng hộp thoại chọn máy in."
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
        val outerPad = 32
        val cardX = outerPad
        val cardW = canvasW - outerPad * 2
        val innerPad = 36
        val contentX = cardX + innerPad
        val contentW = cardW - innerPad * 2
        val colPriceW = 180
        val colCkW = 92
        val colSlW = 90
        val colTtW = 205
        val colNameW = contentW - colPriceW - colCkW - colSlW - colTtW - 24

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
            val muted = Color(55, 65, 81)
            val solidRule = Color(31, 41, 55)
            val rowHairline = Color(156, 163, 175)

            if (draw) {
                g.color = Color(241, 245, 249)
                g.fillRect(0, 0, canvasW, totalH)
                val ch = (totalH - outerPad * 2).coerceAtLeast(200)
                g.color = Color(252, 252, 250)
                g.fillRoundRect(cardX, outerPad, cardW, ch, 22, 22)
                g.color = Color(203, 213, 225)
                g.stroke = BasicStroke(2f)
                g.drawRoundRect(cardX, outerPad, cardW, ch, 22, 22)
            }

            fun drawBlock(text: String, x: Int, topY: Int, width: Int, size: Int, color: Color, style: Int = Font.PLAIN, align: Int = 0): Int {
                if (text.isBlank()) return 0
                val font = Font(Font.SANS_SERIF, style, size)
                val lines = wrapText(g, text, font, width)
                if (lines.isEmpty()) return 0
                val fm = g.getFontMetrics(font)
                val lh = fm.height + 3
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

            fun drawShortDash(yPos: Int) {
                if (!draw) return
                val dashW = (contentW * 0.46f).toInt()
                val startX = contentX + (contentW - dashW) / 2
                g.color = solidRule
                g.stroke = BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 4f, floatArrayOf(11f, 7f), 0f)
                g.drawLine(startX, yPos, startX + dashW, yPos)
            }

            var y = outerPad + innerPad
            fun inlineMetaAtY(label: String, value: String) {
                val cleanVal = value.trim()
                if (cleanVal.isEmpty()) return
                val fBold = Font(Font.SANS_SERIF, Font.BOLD, 25)
                val prefix = "$label "
                val pw = g.getFontMetrics(fBold).stringWidth(prefix) + 4
                val h1 = drawBlock(prefix, contentX, y, pw + 10, 25, ink, Font.BOLD, 0)
                val h2 = drawBlock(cleanVal, contentX + pw, y, (contentW - pw).coerceAtLeast(120), 25, ink, Font.PLAIN, 0)
                y += maxOf(h1, h2) + 5
            }

            if (logoImg != null && logoImg.width > 0 && logoImg.height > 0) {
                val maxBox = 124.0
                val sc = minOf(maxBox / logoImg.width, maxBox / logoImg.height)
                val dw = (logoImg.width * sc).toInt().coerceAtLeast(1)
                val dh = (logoImg.height * sc).toInt().coerceAtLeast(1)
                if (draw) g.drawImage(logoImg, contentX + (contentW - dw) / 2, y, dw, dh, null)
                y += dh + 14
            }

            y += drawBlock(receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(), contentX, y, contentW, 36, ink, Font.BOLD, 1) + 4
            val addrLine = ReceiptFormatHelper.shopAddressLine(receipt.diaChi)
            if (addrLine.isNotBlank()) y += drawBlock(addrLine, contentX, y, contentW, 25, ink, Font.BOLD, 1) + 3
            val phoneLine = ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline)
            if (phoneLine.isNotBlank()) y += drawBlock(phoneLine, contentX, y, contentW, 25, ink, Font.BOLD, 1) + 4

            y += 10; drawShortDash(y); y += 14

            y += drawBlock(ReceiptFormatHelper.resolvedTitle(receipt), contentX, y, contentW, 34, ink, Font.BOLD, 1) + 5
            val invNo = ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
            if (invNo.isNotBlank()) y += drawBlock("Số : $invNo", contentX, y, contentW, 26, ink, Font.BOLD, 1) + 3
            val dateOnly = ReceiptFormatHelper.extractDateOnly(receipt.ngayIn)
            if (dateOnly.isNotBlank()) y += drawBlock("Ngày: $dateOnly", contentX, y, contentW, 26, ink, Font.BOLD, 1) + 3

            y += 10
            if (receipt.gioVao.isNotBlank() && receipt.gioRa.isNotBlank()) {
                inlineMetaAtY("Giờ vào:", "${receipt.gioVao.trim()}   Giờ ra: ${receipt.gioRa.trim()}")
            } else if (receipt.gioVao.isNotBlank()) {
                val extra = if (receipt.thoiLuongChoi.isNotBlank()) " (${receipt.thoiLuongChoi.trim()})" else ""
                inlineMetaAtY("Giờ vào:", receipt.gioVao.trim() + extra)
            } else if (receipt.thoiLuongChoi.isNotBlank()) {
                inlineMetaAtY("Thời lượng:", receipt.thoiLuongChoi)
            }
            val tableName = ReceiptFormatHelper.resolvedTableName(receipt)
            if (tableName.isNotBlank()) {
                val isSan = com.kitsoft.quanlysan.config.AppConfig.businessModel == com.kitsoft.quanlysan.config.BusinessModel.SAN_THE_THAO
                inlineMetaAtY(if (isSan) "Sân:" else "Bàn:", tableName)
            }
            inlineMetaAtY("Khách hàng:", ReceiptFormatHelper.resolvedCustomerDisplay(receipt))
            if (receipt.diaChiKhach.isNotBlank()) inlineMetaAtY("ĐC khách:", receipt.diaChiKhach)
            if (receipt.thuNgan.isNotBlank()) inlineMetaAtY("Thu ngân:", receipt.thuNgan)

            y += 10
            val hasItemCkShare = ReceiptFormatHelper.hasItemDiscountColumn(receipt)
            val effectiveColCkW = if (hasItemCkShare) colCkW else 0
            val effectiveColNameW = contentW - colPriceW - effectiveColCkW - colSlW - colTtW - (if (hasItemCkShare) 24 else 18)
            val xName = contentX
            val xPrice = xName + effectiveColNameW + 6
            val xCk = if (hasItemCkShare) xPrice + colPriceW + 6 else 0
            val xSl = if (hasItemCkShare) xCk + effectiveColCkW + 6 else xPrice + colPriceW + 6
            val xTt = xSl + colSlW + 6

            drawLine(y, solidRule, 2.2f); y += 8
            val hh = drawBlock("Tên hàng", xName, y, effectiveColNameW, 25, ink, Font.BOLD, 0)
            drawBlock("Đ.giá", xPrice, y, colPriceW, 25, ink, Font.BOLD, 2)
            if (hasItemCkShare) {
                drawBlock("CK", xCk, y, effectiveColCkW, 25, ink, Font.BOLD, 1)
            }
            drawBlock("SL", xSl, y, colSlW, 25, ink, Font.BOLD, 1)
            drawBlock("TT", xTt, y, colTtW, 25, ink, Font.BOLD, 2)
            y += hh + 8
            drawLine(y, solidRule, 2.0f)

            if (receipt.items.isEmpty()) {
                y += 10
                y += drawBlock("(Không có mặt hàng)", contentX, y, contentW, 24, muted, Font.PLAIN, 1) + 10
            } else {
                val singleNumH = g.getFontMetrics(Font(Font.SANS_SERIF, Font.BOLD, 25)).height + 3
                receipt.items.forEachIndexed { idx, item ->
                    val padV = 11
                    val nameText = item.tenFood.ifBlank { "Hàng hóa" }
                    val nameH = drawBlock(nameText, xName, y + padV, effectiveColNameW, 25, ink, Font.PLAIN, 0)
                    val rowH = nameH + padV * 2
                    val numY = y + (rowH - singleNumH) / 2
                    drawBlock(fmtMoney(ReceiptFormatHelper.itemUnitPrice(item)), xPrice, numY, colPriceW, 25, ink, Font.PLAIN, 2)
                    if (hasItemCkShare) {
                        drawBlock("${item.chietKhauPercent}%", xCk, numY, effectiveColCkW, 24, ink, Font.PLAIN, 1)
                    }
                    drawBlock(ReceiptFormatHelper.itemQuantityText(item), xSl, numY, colSlW, 25, ink, Font.BOLD, 1)
                    drawBlock(fmtMoney(item.thanhTien), xTt, numY, colTtW, 25, ink, Font.PLAIN, 2)
                    y += rowH
                    if (idx < receipt.items.lastIndex) drawLine(y, rowHairline, 1.3f)
                }
            }

            drawLine(y, solidRule, 2.2f); y += 12

            fun sumRow(label: String, value: String, big: Boolean = false) {
                val sz = if (big) 30 else 27
                val lw = (contentW * 0.58f).toInt()
                val h1 = drawBlock(label, contentX, y, lw, sz, ink, Font.BOLD, 0)
                val h2 = drawBlock(value, contentX + lw, y, contentW - lw, sz, ink, Font.BOLD, 2)
                y += maxOf(h1, h2) + 7
            }

            if (receipt.tienGio > 0L) sumRow("Tiền giờ", fmtMoney(receipt.tienGio))
            sumRow("Tổng thành tiền", fmtMoney(ReceiptFormatHelper.resolvedSubtotal(receipt)))
            if (receipt.giamGia > 0L) {
                sumRow("Chiết khấu", "-${fmtMoney(receipt.giamGia)}")
                val promoName = receipt.tenKhuyenMai.trim()
                if (promoName.isNotEmpty()) {
                    var sz = 20
                    while (sz > 15 && g.getFontMetrics(Font(Font.SANS_SERIF, Font.PLAIN, sz)).stringWidth("($promoName)") > contentW) {
                        sz--
                    }
                    val fPromo = Font(Font.SANS_SERIF, Font.PLAIN, sz)
                    val fmPromo = g.getFontMetrics(fPromo)
                    var pTxt = "($promoName)"
                    while (pTxt.length > 3 && fmPromo.stringWidth(pTxt) > contentW) {
                        pTxt = pTxt.dropLast(2) + "…"
                    }
                    if (draw) {
                        g.color = muted
                        g.font = fPromo
                        g.drawString(pTxt, contentX, y + fmPromo.ascent)
                    }
                    y += fmPromo.height + 5
                }
            }
            sumRow("Tổng cộng", fmtMoney(receipt.tongCong), big = true)

            if (receipt.daThuTien) {
                sumRow("Tiền khách trả", fmtMoney(ReceiptFormatHelper.resolvedCustomerPaid(receipt)))
                sumRow("Tiền thừa", fmtMoney(ReceiptFormatHelper.resolvedChangeAmount(receipt)))
            } else if (receipt.daTamThu > 0L) {
                sumRow("Đã tạm thu", "-${fmtMoney(receipt.daTamThu)}")
                sumRow("Còn phải thu", fmtMoney(receipt.conPhaiThu), big = true)
            }

            y += 12; drawShortDash(y); y += 14
            val greeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
            greeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { ln ->
                y += drawBlock(ln, contentX, y, contentW, 26, ink, Font.BOLD, 1) + 5
            }
            val cleanNote = receipt.ghiChu.trim()
            if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
                y += drawBlock(cleanNote, contentX, y, contentW, 23, muted, Font.PLAIN, 1) + 5
            }
            return y + innerPad
        }

        val probe = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
        val probeG = probe.createGraphics()
        val measuredH = try { layoutOrDraw(probeG, false, 0) } finally { probeG.dispose() }
        val finalH = (measuredH + outerPad).coerceAtLeast(620)
        val outImg = BufferedImage(canvasW, finalH, BufferedImage.TYPE_INT_RGB)
        val g2 = outImg.createGraphics()
        try {
            layoutOrDraw(g2, true, finalH)
        } finally {
            g2.dispose()
        }
        return outImg
    }

    actual suspend fun printSilentlyOnLocalHost(
        receipt: ReceiptData,
        clientPaperFormatCode: String,
        copies: Int
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val safeCopies = copies.coerceIn(1, 5)
            val savedPrinter = getLastConnectedPrinterAddress().orEmpty().trim()
            val services = lookupServicesWithTimeout(4L)

            val savedPhysicalSvc = if (savedPrinter.isNotBlank() && !WindowsBluetoothPosPrinter.isBluetoothToken(savedPrinter)) {
                services.firstOrNull { it.name.equals(savedPrinter, ignoreCase = true) && !isVirtualDocPrinterName(it.name) }
            } else null
            val detectedThermalSvc = services.firstOrNull { !isVirtualDocPrinterName(it.name) && isThermalSpoolerPrinterName(it.name) }
            val defaultPhysicalSvc = lookupDefaultServiceWithTimeout(2L)?.takeIf { !isVirtualDocPrinterName(it.name) }
            val anyPhysicalSvc = services.firstOrNull { !isVirtualDocPrinterName(it.name) }

            val hostPrefs = com.kitsoft.quanlysan.config.ShopPreferences
            val candidatePrinterLabel = when {
                WindowsBluetoothPosPrinter.isBluetoothToken(savedPrinter) -> savedPrinter
                savedPhysicalSvc != null -> savedPhysicalSvc.name
                detectedThermalSvc != null -> detectedThermalSvc.name
                defaultPhysicalSvc != null -> defaultPhysicalSvc.name
                else -> ""
            }
            val effectiveFormat = when {
                hostPrefs.hasChosenPaperFormatOnce -> hostPrefs.invoicePaperFormat
                InvoicePaperFormat.suggestFromPrinterName(candidatePrinterLabel) != null ->
                    InvoicePaperFormat.suggestFromPrinterName(candidatePrinterLabel)!!
                clientPaperFormatCode.isNotBlank() -> InvoicePaperFormat.fromCode(clientPaperFormatCode)
                else -> hostPrefs.invoicePaperFormat
            }
            val taggedReceipt = receipt.copy(
                paperFormatCode = effectiveFormat.code,
                isTabularInvoiceLayout = hostPrefs.isTabularLayoutPreferred()
            )
            val copyText = if (safeCopies > 1) " ($safeCopies phiếu)" else ""

            if (effectiveFormat.isThermalRoll) {
                if (WindowsBluetoothPosPrinter.isBluetoothToken(savedPrinter)) {
                    sendReceiptOverWindowsBluetooth(
                        btToken = savedPrinter,
                        receipt = taggedReceipt,
                        paperFormat = effectiveFormat,
                        printMode = hostPrefs.thermalPrintMode,
                        copies = safeCopies,
                        onLog = null
                    )
                    return@runCatching "Đã in trên Máy chủ (${effectiveFormat.badgeLabel}$copyText qua Bluetooth)!"
                }

                val targetSpoolerSvc = savedPhysicalSvc ?: detectedThermalSvc ?: defaultPhysicalSvc ?: anyPhysicalSvc
                if (targetSpoolerSvc != null) {
                    val cols = if (effectiveFormat == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
                    printThermalOnDesktop(
                        printerName = targetSpoolerSvc.name,
                        lines = buildThermalLinesDesktop(taggedReceipt, cols),
                        receiptForGraphic = taggedReceipt,
                        paperFormat = effectiveFormat,
                        interactiveFallback = false,
                        copies = safeCopies
                    )
                    return@runCatching "Đã in trên Máy chủ: ${targetSpoolerSvc.name} (${effectiveFormat.badgeLabel}$copyText)!"
                }

                val fallbackBt = WindowsBluetoothPosPrinter.listPairedPrinters().firstOrNull()
                if (fallbackBt != null) {
                    sendReceiptOverWindowsBluetooth(
                        btToken = fallbackBt.addressToken,
                        receipt = taggedReceipt,
                        paperFormat = effectiveFormat,
                        printMode = hostPrefs.thermalPrintMode,
                        copies = safeCopies,
                        onLog = null
                    )
                    saveLastConnectedPrinterAddress(fallbackBt.addressToken)
                    return@runCatching "Đã in trên Máy chủ: ${fallbackBt.displayTitle} (${effectiveFormat.badgeLabel}$copyText)!"
                }

                throw IllegalStateException("Máy chủ chưa kết nối máy in vật lý (USB / LAN / Bluetooth). Vui lòng cắm hoặc chọn máy in trên Máy chủ!")
            }

            // Khổ A4 / A5: In im lặng ra máy in vật lý đã chọn trên Máy chủ (không bật hộp thoại chặn màn hình)
            val a4Service = savedPhysicalSvc ?: defaultPhysicalSvc ?: anyPhysicalSvc
                ?: throw IllegalStateException("Máy chủ chưa cấu hình máy in vật lý cho ${effectiveFormat.badgeLabel}!")

            val preloadedLogo: BufferedImage? = if (taggedReceipt.logoPath.isNotBlank()) {
                runCatching {
                    val f = File(taggedReceipt.logoPath)
                    if (f.exists()) ImageIO.read(f) else null
                }.getOrNull()
            } else null

            val stampedCopies = ReceiptPrintTracker.prepareCopiesAndLog(
                receipt = taggedReceipt,
                copies = safeCopies,
                hinhThucIn = effectiveFormat.code,
                targetLabel = a4Service.name
            )
            val job = PrinterJob.getPrinterJob()
            job.printService = a4Service
            val safeCode = taggedReceipt.soHoaDonText.ifBlank { taggedReceipt.tenSan.ifBlank { "0001" } }
            job.jobName = "HoaDon_LAN_${effectiveFormat.code}_$safeCode"
            val isCompactA5 = (effectiveFormat == InvoicePaperFormat.A5)
            job.setPrintable { graphics, pageFormat, pageIndex ->
                drawTabularInvoiceDesktop(
                    g2 = graphics as Graphics2D,
                    pageFormat = pageFormat,
                    rawPageIndex = pageIndex,
                    copyReceipts = stampedCopies,
                    preloadedLogo = preloadedLogo,
                    isCompactA5 = isCompactA5
                )
            }
            val attrs = HashPrintRequestAttributeSet().apply {
                add(if (isCompactA5) MediaSizeName.ISO_A5 else MediaSizeName.ISO_A4)
                add(OrientationRequested.PORTRAIT)
            }
            job.print(attrs)
            "Đã in trên Máy chủ: ${a4Service.name} (${effectiveFormat.badgeLabel}$copyText)!"
        }
    }
}
