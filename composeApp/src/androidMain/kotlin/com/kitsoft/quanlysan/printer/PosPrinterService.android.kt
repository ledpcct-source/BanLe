package com.kitsoft.quanlysan.printer

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.FileProvider
import java.io.File
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.print.pdf.PrintedPdfDocument
import com.kitsoft.quanlysan.MainActivity
import com.kitsoft.quanlysan.utils.KitLog
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Triển khai dịch vụ in Bluetooth POS 58 / POS 80 & In hệ thống A4 / A5 trên Android.
 * Có cơ chế Watchdog chống treo BluetoothSocket.connect() (tối đa 8 giây) và ghi PDF trên luồng nền chống đơ UI.
 */
actual object PosPrinterService {

    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val KEY_LAST_PRINTER_MAC = "last_pos58_printer_mac"
    private const val BT_CONNECT_TIMEOUT_MS = 8_000L

    private val pdfWriteExecutor = Executors.newSingleThreadExecutor()
    private val btWatchdogScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()

    private fun getBluetoothAdapter(): BluetoothAdapter? {
        val context = KitStorage.appContext
        return if (context != null) {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            manager?.adapter ?: BluetoothAdapter.getDefaultAdapter()
        } else {
            BluetoothAdapter.getDefaultAdapter()
        }
    }

    private fun logTimestamp(): String {
        return SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
    }

    actual fun hasBluetoothPermission(): Boolean {
        return MainActivity.hasBluetoothPermission()
    }

    actual fun isBluetoothEnabled(): Boolean {
        return try {
            val adapter = getBluetoothAdapter() ?: return false
            adapter.isEnabled
        } catch (_: Exception) {
            false
        }
    }

    actual fun requestBluetoothPermission() {
        MainActivity.requestBluetoothPermissions()
    }

    actual fun openBluetoothSettings() {
        MainActivity.openBluetoothSettings()
    }

    actual fun openAppSettings() {
        MainActivity.openAppSettings()
    }

    @SuppressLint("MissingPermission")
    actual fun getPairedPrinters(): List<BluetoothPrinter> {
        return try {
            if (!hasBluetoothPermission()) {
                return emptyList()
            }
            val adapter = getBluetoothAdapter() ?: return emptyList()
            if (!adapter.isEnabled) {
                return emptyList()
            }
            val bonded = adapter.bondedDevices ?: return emptyList()
            val lastMac = getLastConnectedPrinterAddress()

            val resultList = mutableListOf<BluetoothPrinter>()
            for (device in bonded) {
                try {
                    val name = device.name?.ifBlank { null } ?: "Máy in POS (${device.address})"
                    resultList.add(
                        BluetoothPrinter(
                            name = name,
                            address = device.address,
                            isConnected = (device.address == lastMac)
                        )
                    )
                } catch (_: Exception) {
                    resultList.add(
                        BluetoothPrinter(
                            name = "Máy in (${device.address})",
                            address = device.address,
                            isConnected = (device.address == lastMac)
                        )
                    )
                }
            }
            resultList.sortedByDescending { it.isConnected }
        } catch (ex: Exception) {
            KitLog.e("PosPrinterService", "Lỗi lấy danh sách máy in Bluetooth: ${ex.message}", ex)
            emptyList()
        }
    }

    actual fun getLastConnectedPrinterAddress(): String? {
        val mac = KitStorage.getString(KEY_LAST_PRINTER_MAC, "")
        return mac.ifBlank { null }
    }

    actual fun saveLastConnectedPrinterAddress(address: String) {
        KitStorage.putString(KEY_LAST_PRINTER_MAC, address.trim())
    }

    @SuppressLint("MissingPermission")
    actual suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode,
        copies: Int,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (copies <= 0) {
            return@withContext Result.success(true)
        }
        val safeCopies = copies.coerceIn(1, 10)
        var socket: BluetoothSocket? = null
        val timedOut = AtomicBoolean(false)
        fun log(msg: String) {
            val formatted = "[${logTimestamp()}] $msg"
            KitLog.i("PosPrinterService", formatted)
            onLog?.invoke(formatted)
        }

        val explicitFormat = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
        val rawFormat = when {
            explicitFormat.isThermalRoll -> explicitFormat
            com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat.isThermalRoll ->
                com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat
            else -> InvoicePaperFormat.POS_58
        }

        var watchdogFuture: java.util.concurrent.ScheduledFuture<*>? = null
        try {
            if (!hasBluetoothPermission()) {
                requestBluetoothPermission()
                return@withContext Result.failure(IllegalStateException("Vui lòng cho phép quyền Bluetooth để kết nối máy in nhiệt!"))
            }

            val adapter = getBluetoothAdapter()
                ?: return@withContext Result.failure(IllegalStateException("Thiết bị không hỗ trợ Bluetooth"))

            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth đang TẮT. Vui lòng bật Bluetooth trên thiết bị!"))
            }

            try { adapter.cancelDiscovery() } catch (_: Exception) {}

            val device: BluetoothDevice = adapter.getRemoteDevice(deviceAddress)
            val devName = try { device.name ?: rawFormat.badgeLabel } catch (_: Exception) { rawFormat.badgeLabel }
            val suggestedByPrinter = InvoicePaperFormat.suggestFromPrinterName(devName)
            val effectiveFormat = when {
                suggestedByPrinter == InvoicePaperFormat.POS_80 && rawFormat == InvoicePaperFormat.POS_80 -> InvoicePaperFormat.POS_80
                suggestedByPrinter == InvoicePaperFormat.POS_80 && !explicitFormat.isThermalRoll -> InvoicePaperFormat.POS_80
                else -> rawFormat
            }
            val thermalCols = if (effectiveFormat == InvoicePaperFormat.POS_80) EscPosTextBuilder.COLUMNS_K80 else EscPosTextBuilder.COLUMNS_K58
            log("Bắt đầu xử lý in tới máy in MAC: $deviceAddress (${effectiveFormat.badgeLabel} • $thermalCols cột • ${printMode.shortLabel})")
            val createdSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket = createdSocket

            // Watchdog chống treo cứng socket.connect() khi máy in tắt nguồn hoặc ngoài vùng phủ sóng
            watchdogFuture = btWatchdogScheduler.schedule({
                timedOut.set(true)
                runCatching { createdSocket.close() }
            }, BT_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)

            createdSocket.connect()
            watchdogFuture.cancel(false)

            log("✅ Kết nối Bluetooth thành công tới $devName!")
            val outputStream: OutputStream = createdSocket.outputStream

            // Giới hạn tối đa 15 giây mỗi bản cho bước truyền dữ liệu tránh kẹt buffer vô hạn
            watchdogFuture = btWatchdogScheduler.schedule({
                timedOut.set(true)
                runCatching { createdSocket.close() }
            }, 15_000L * safeCopies, TimeUnit.MILLISECONDS)

            // Truyền lệnh ESC/POS văn bản trực tiếp (in liên tiếp safeCopies phiếu trên cùng 1 phiên Bluetooth RFCOMM)
            val copyReceipts = ReceiptPrintTracker.prepareCopiesAndLog(
                receipt = receipt,
                copies = safeCopies,
                hinhThucIn = "${effectiveFormat.code}_BT",
                targetLabel = devName
            )
            val withAccents = (printMode == PrintMode.TEXT_WITH_ACCENTS)
            val chunkSize = 256
            for (copyIdx in copyReceipts.indices) {
                if (copyReceipts.size > 1) {
                    log("🖨️ Đang in phiếu ${copyIdx + 1}/${copyReceipts.size}...")
                }
                val textBytes = EscPosTextBuilder.buildReceiptTextBytes(
                    receipt = copyReceipts[copyIdx],
                    withAccents = withAccents,
                    columns = thermalCols
                )
                var offset = 0
                while (offset < textBytes.size) {
                    val count = minOf(chunkSize, textBytes.size - offset)
                    outputStream.write(textBytes, offset, count)
                    outputStream.flush()
                    offset += count
                    Thread.sleep(10)
                }
                if (copyIdx < copyReceipts.lastIndex) {
                    Thread.sleep(320)
                }
            }

            watchdogFuture?.cancel(false)
            Thread.sleep(120)
            saveLastConnectedPrinterAddress(deviceAddress)
            log("🎉 Hoàn tất in phiếu thành công!")
            Result.success(true)
        } catch (ex: Exception) {
            val errMsg = if (timedOut.get()) {
                "Quá thời gian kết nối máy in nhiệt (8s). Vui lòng kiểm tra máy in đã bật nguồn & có giấy chưa!"
            } else {
                "Không thể in qua Bluetooth: ${ex.message ?: "Kiểm tra lại nguồn máy in"}"
            }
            log("❌ $errMsg")
            KitLog.e("PosPrinterService", errMsg, ex)
            Result.failure(Exception(errMsg))
        } finally {
            runCatching { watchdogFuture?.cancel(false) }
            runCatching { socket?.close() }
        }
    }

    @SuppressLint("MissingPermission")
    actual suspend fun printQuickTest(
        deviceAddress: String,
        printMode: PrintMode,
        paperFormat: InvoicePaperFormat,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        var socket: BluetoothSocket? = null
        val timedOut = AtomicBoolean(false)
        var watchdogFuture: java.util.concurrent.ScheduledFuture<*>? = null
        fun log(msg: String) {
            val formatted = "[${logTimestamp()}] $msg"
            KitLog.i("PosPrinterService", formatted)
            onLog?.invoke(formatted)
        }

        try {
            if (!hasBluetoothPermission()) {
                requestBluetoothPermission()
                return@withContext Result.failure(IllegalStateException("Chưa cấp quyền Bluetooth"))
            }
            val adapter = getBluetoothAdapter()
                ?: return@withContext Result.failure(IllegalStateException("Thiết bị không hỗ trợ Bluetooth"))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth đang tắt. Vui lòng bật Bluetooth!"))
            }
            try { adapter.cancelDiscovery() } catch (_: Exception) {}

            val device: BluetoothDevice = adapter.getRemoteDevice(deviceAddress)
            val devName = try { device.name ?: "POS" } catch (_: Exception) { "POS" }
            val createdSocket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket = createdSocket

            watchdogFuture = btWatchdogScheduler.schedule({
                timedOut.set(true)
                runCatching { createdSocket.close() }
            }, BT_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)

            createdSocket.connect()
            watchdogFuture.cancel(false)

            val outputStream: OutputStream = createdSocket.outputStream
            val withAccents = (printMode != PrintMode.TEXT_NO_ACCENTS)
            val effectiveFormat = when {
                paperFormat.isThermalRoll -> paperFormat
                else -> InvoicePaperFormat.suggestFromPrinterName(devName) ?: InvoicePaperFormat.POS_58
            }
            val testCols = if (effectiveFormat == InvoicePaperFormat.POS_80) EscPosTextBuilder.COLUMNS_K80 else EscPosTextBuilder.COLUMNS_K58
            val testBytes = EscPosTextBuilder.buildQuickTestBytes(devName, deviceAddress, withAccents = withAccents, columns = testCols)

            outputStream.write(testBytes)
            outputStream.flush()
            Thread.sleep(150)

            saveLastConnectedPrinterAddress(deviceAddress)
            log("🎉 In phiếu test thành công!")
            Result.success(true)
        } catch (ex: Exception) {
            val errMsg = if (timedOut.get()) {
                "Quá 8 giây không phản hồi. Hãy kiểm tra máy in đã bật nguồn chưa!"
            } else {
                "Lỗi in test: ${ex.message}"
            }
            log("❌ $errMsg")
            Result.failure(Exception(errMsg))
        } finally {
            runCatching { watchdogFuture?.cancel(false) }
            runCatching { socket?.close() }
        }
    }

    actual fun supportsSystemPdfPrint(): Boolean = true

    actual suspend fun printOrExportPdf(receipt: ReceiptData, copies: Int): Result<String> {
        if (copies <= 0) {
            return Result.success("Không in (số lượng phiếu = 0)")
        }
        val safeCopies = copies.coerceIn(1, 10)
        // Giải mã trước ảnh Logo ở luồng IO để tuyệt đối không đọc ổ cứng trên Main Thread
        val preloadedLogo = withContext(Dispatchers.IO) {
            ReceiptCanvasRenderer.decodeLogoSafely(receipt.logoPath)
        }
        val format = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
        val stampedCopies = ReceiptPrintTracker.prepareCopiesAndLog(
            receipt = receipt,
            copies = safeCopies,
            hinhThucIn = format.code,
            targetLabel = "Android Print/PDF"
        )

        return withContext(Dispatchers.Main) {
            val act = MainActivity.currentActivity?.get()
                ?: return@withContext Result.failure(IllegalStateException("Không tìm thấy cửa sổ ứng dụng để mở trình in."))
            val printManager = act.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return@withContext Result.failure(IllegalStateException("Thiết bị không hỗ trợ dịch vụ In / PDF hệ thống."))

            runCatching {
                val safeName = receipt.soHoaDonText.ifBlank { receipt.tenSan }
                    .replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    .ifBlank { "HoaDon" }
                val jobName = "KitSoft_${format.code}_$safeName"
                val nowFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date())
                val effectiveCopies = stampedCopies.map { cp ->
                    if (cp.ngayIn.isBlank()) cp.copy(ngayIn = nowFmt) else cp
                }

                val adapter = object : PrintDocumentAdapter() {
                    private var currentAttrs: PrintAttributes? = null

                    override fun onLayout(
                        oldAttributes: PrintAttributes?,
                        newAttributes: PrintAttributes,
                        cancellationSignal: CancellationSignal?,
                        callback: LayoutResultCallback,
                        extras: Bundle?
                    ) {
                        currentAttrs = newAttributes
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onLayoutCancelled()
                            return
                        }
                        val info = PrintDocumentInfo.Builder("$jobName.pdf")
                            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                            .setPageCount(effectiveCopies.size)
                            .build()
                        callback.onLayoutFinished(info, newAttributes != oldAttributes)
                    }

                    override fun onWrite(
                        pages: Array<out PageRange>?,
                        destination: ParcelFileDescriptor,
                        cancellationSignal: CancellationSignal?,
                        callback: WriteResultCallback
                    ) {
                        val attrs = currentAttrs
                        if (attrs == null) {
                            callback.onWriteFailed("Chưa có thuộc tính trang in.")
                            return
                        }
                        // Chạy toàn bộ dựng PDF và ghi luồng file trên Executor nền để chống ANR / treo Main Thread
                        val mainHandler = Handler(Looper.getMainLooper())
                        pdfWriteExecutor.execute {
                            var doc: PrintedPdfDocument? = null
                            try {
                                if (cancellationSignal?.isCanceled == true) {
                                    mainHandler.post { callback.onWriteCancelled() }
                                    return@execute
                                }
                                doc = PrintedPdfDocument(act, attrs)
                                for (copyIdx in effectiveCopies.indices) {
                                    val copyReceipt = effectiveCopies[copyIdx]
                                    val page = doc.startPage(copyIdx)
                                    val canvas = page.canvas
                                    val pageW = page.info.pageWidth.toFloat()
                                    val pageH = page.info.pageHeight.toFloat()

                                    if (copyReceipt.isTabularInvoiceLayout) {
                                        ReceiptCanvasRenderer.drawTabularInvoiceA4OnCanvas(
                                            canvas = canvas,
                                            pageWidth = pageW,
                                            pageHeight = pageH,
                                            receipt = copyReceipt,
                                            preloadedLogo = preloadedLogo,
                                            isCompactA5 = (format == InvoicePaperFormat.A5),
                                            isCompactRoll = format.isThermalRoll
                                        )
                                    } else {
                                        val isPos80 = (format == InvoicePaperFormat.POS_80)
                                        val margin = if (isPos80) 10f else 18f
                                        val thermalBaseW = if (isPos80) ReceiptCanvasRenderer.WIDTH_K80 else ReceiptCanvasRenderer.WIDTH_K58
                                        val receiptW = thermalBaseW.toFloat()
                                        val receiptH = ReceiptCanvasRenderer.estimateReceiptHeight(copyReceipt, widthPx = thermalBaseW).toFloat()
                                        val targetCap = if (isPos80) 560f else 225f

                                        val maxTargetW = (pageW - margin * 2f).coerceAtMost(targetCap)
                                        val maxTargetH = (pageH - margin * 2f).coerceAtLeast(100f)
                                        val scale = minOf(maxTargetW / receiptW, maxTargetH / receiptH)
                                        val offsetX = (pageW - receiptW * scale) / 2f

                                        canvas.save()
                                        canvas.translate(offsetX, margin)
                                        canvas.scale(scale, scale)
                                        ReceiptCanvasRenderer.drawReceiptOnCanvas(canvas, copyReceipt, widthPx = thermalBaseW)
                                        canvas.restore()
                                    }

                                    doc.finishPage(page)
                                }
                                FileOutputStream(destination.fileDescriptor).use { out ->
                                    doc.writeTo(out)
                                }
                                mainHandler.post { callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES)) }
                            } catch (e: Exception) {
                                mainHandler.post { callback.onWriteFailed(e.message ?: "Lỗi xuất PDF") }
                            } finally {
                                runCatching { doc?.close() }
                            }
                        }
                    }

                    override fun onFinish() {
                        super.onFinish()
                        runCatching { preloadedLogo?.recycle() }
                    }
                }

                val mediaSize = when (format) {
                    InvoicePaperFormat.A5 -> PrintAttributes.MediaSize.ISO_A5
                    InvoicePaperFormat.A4 -> PrintAttributes.MediaSize.ISO_A4
                    InvoicePaperFormat.POS_80, InvoicePaperFormat.POS_58 -> PrintAttributes.MediaSize.ISO_A6
                }
                val attrs = PrintAttributes.Builder()
                    .setMediaSize(mediaSize)
                    .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
                    .build()

                printManager.print(jobName, adapter, attrs)
                "Đã mở trình in ${format.badgeLabel}!"
            }
        }
    }

    actual suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode,
        copies: Int
    ): Result<String> {
        if (copies <= 0) {
            return Result.success("Không in (số lượng phiếu = 0)")
        }
        val safeCopies = copies.coerceIn(1, 10)
        val taggedReceipt = receipt.copy(
            paperFormatCode = paperFormat.code,
            isTabularInvoiceLayout = receipt.isTabularInvoiceLayout || com.kitsoft.quanlysan.config.ShopPreferences.isTabularLayoutPreferred()
        )
        if (!paperFormat.isThermalRoll) {
            return printOrExportPdf(taggedReceipt, copies = safeCopies)
        }

        // Khổ nhiệt POS 58mm / POS 80mm: ưu tiên máy in Bluetooth đã ghép đôi; nếu chưa có thì chuyển sang dịch vụ In hệ thống (Wi-Fi / USB / PDF)
        val paired = withContext(Dispatchers.IO) { getPairedPrinters() }
        val lastMac = getLastConnectedPrinterAddress()
        val targetMac = paired.firstOrNull { it.address == lastMac }?.address ?: paired.firstOrNull()?.address

        return if (!targetMac.isNullOrBlank() && hasBluetoothPermission() && isBluetoothEnabled()) {
            val btRes = printReceipt(targetMac, taggedReceipt, printMode, copies = safeCopies)
            if (btRes.isSuccess) {
                val copyLabel = if (safeCopies > 1) " ($safeCopies phiếu)" else ""
                Result.success("Đã in hóa đơn ${paperFormat.badgeLabel}$copyLabel thành công!")
            } else {
                Result.failure(btRes.exceptionOrNull() ?: Exception("Không kết nối được máy in ${paperFormat.badgeLabel}"))
            }
        } else {
            // Mở trình in hệ thống Android (hỗ trợ máy in LAN/Wi-Fi/USB OTG hoặc lưu PDF khổ bill nhiệt) mà không làm kẹt đơn
            printOrExportPdf(taggedReceipt, copies = safeCopies)
        }
    }

    actual suspend fun shareReceiptAsImage(receipt: ReceiptData): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val act = MainActivity.currentActivity?.get()
            val ctx = act ?: KitStorage.appContext
                ?: throw IllegalStateException("Chưa khởi tạo ngữ cảnh Android để chia sẻ hóa đơn.")

            val shareDir = File(ctx.cacheDir, "shared_bills").apply { mkdirs() }
            // Dọn các ảnh tạm cũ quá 12 giờ để tiết kiệm bộ nhớ máy
            val cutoff = System.currentTimeMillis() - 12L * 3600_000L
            runCatching {
                shareDir.listFiles()?.forEach { f ->
                    if (f.isFile && f.lastModified() < cutoff) f.delete()
                }
            }

            val rawTag = receipt.soHoaDonText.ifBlank { receipt.tenSan }.ifBlank { "Bill" }
            val safeTag = rawTag.replace(Regex("[^A-Za-z0-9_-]"), "_").take(24).ifBlank { "Bill" }
            val outFile = File(shareDir, "BanLe_HoaDon_${safeTag}_${System.currentTimeMillis()}.png")

            val bmp = ReceiptCanvasRenderer.renderSocialShareBitmap(receipt)
            try {
                FileOutputStream(outFile).use { out ->
                    check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) {
                        "Không thể ghi tệp ảnh hóa đơn PNG."
                    }
                }
            } finally {
                runCatching { bmp.recycle() }
            }

            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", outFile)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("Hóa đơn ${receipt.tenQuan}", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Chia sẻ ảnh Hóa đơn").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (act == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            withContext(Dispatchers.Main) {
                (act ?: ctx).startActivity(chooser)
            }
            "Đã mở bảng chia sẻ ảnh hóa đơn!"
        }
    }

    actual suspend fun printSilentlyOnLocalHost(
        receipt: ReceiptData,
        clientPaperFormatCode: String,
        copies: Int
    ): Result<String> {
        val fmt = if (clientPaperFormatCode.isNotBlank()) InvoicePaperFormat.fromCode(clientPaperFormatCode)
        else com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat
        val addr = getLastConnectedPrinterAddress().orEmpty()
        if (addr.isBlank() || !hasBluetoothPermission() || !isBluetoothEnabled()) {
            return Result.failure(IllegalStateException("Thiết bị chưa kết nối máy in Bluetooth!"))
        }
        return printReceipt(
            deviceAddress = addr,
            receipt = receipt.copy(paperFormatCode = fmt.code),
            printMode = com.kitsoft.quanlysan.config.ShopPreferences.thermalPrintMode,
            copies = copies.coerceIn(1, 5)
        ).map { "Đã in hóa đơn ${fmt.badgeLabel} thành công!" }
    }
}
