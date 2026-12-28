package com.kitsoft.quanlysan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.printer.BluetoothPrinter
import com.kitsoft.quanlysan.printer.ClientPrintTarget
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PosPrinterService
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.printer.ReceiptFormatHelper
import com.kitsoft.quanlysan.printer.ReceiptTemplateStyle
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import com.kitsoft.quanlysan.utils.KitStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val osPrintExportScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private val EmeraldPrimary = Color(0xFF059669)
private val EmeraldLight = Color(0xFFECFDF5)
private val EmeraldBorder = Color(0xFFA7F3D0)
private val AmberPrimary = Color(0xFFD97706)
private val AmberLight = Color(0xFFFFFBEB)
private val AmberBorder = Color(0xFFFDE68A)
private val PaperInk = Color(0xFF111827)
private val PaperMuted = Color(0xFF4B5563)

/**
 * Hộp thoại Xem trước hóa đơn (Preview), Xuất / In PDF hệ thống và In nhiệt POS 58 (Bluetooth / Windows).
 * - Hiển thị trực tiếp mẫu hóa đơn chi tiết từng món giống khổ giấy K58.
 * - Phân biệt rõ phiếu Tạm tính (chưa thu) và Hóa đơn ĐÃ THU TIỀN.
 * - Hỗ trợ 1 chạm Xem / Lưu PDF (Android PrintManager / Windows Print to PDF) và kết nối máy in nhiệt POS 58.
 */
@Composable
fun DialogInPhieuPos58(
    receipt: ReceiptData,
    initialCopies: Int = if (receipt.daThuTien) ShopPreferences.printCopiesThuTien else ShopPreferences.printCopiesTinhTien,
    isTamTinhConfirmMode: Boolean = false,
    hostAutoPrintsOnConfirm: Boolean = true,
    onConfirmTamTinh: (suspend (selectedCopies: Int, printOnHost: Boolean) -> Result<ReceiptData?>)? = null,
    onDismissRequest: () -> Unit,
    onPrintSuccess: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val fontScale = ThemePreferences.fontScale
    val supportsPdf = remember { PosPrinterService.supportsSystemPdfPrint() }
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    val isClientMode = AppConfig.serverType == ServerType.MAY_QUAY
    var clientPrintTarget by remember(isClientMode) {
        val initialTarget = if (isClientMode) {
            if (ShopPreferences.hasChosenClientPrintTarget) {
                ShopPreferences.clientPrintTarget
            } else if (!PosPrinterService.getLastConnectedPrinterAddress().isNullOrBlank() &&
                PosPrinterService.hasBluetoothPermission() &&
                PosPrinterService.isBluetoothEnabled()
            ) {
                ClientPrintTarget.LOCAL_BLUETOOTH
            } else {
                ClientPrintTarget.HOST_SERVER
            }
        } else {
            ClientPrintTarget.LOCAL_BLUETOOTH
        }
        mutableStateOf(initialTarget)
    }
    val useRemoteHostPrint = isClientMode && clientPrintTarget == ClientPrintTarget.HOST_SERVER

    var selectedPaperFormat by remember { mutableStateOf(ShopPreferences.invoicePaperFormat) }
    var selectedTemplateStyle by remember { mutableStateOf(ShopPreferences.receiptTemplateStyle) }
    var selectedCopies by remember(receipt.idHdon, receipt.daThuTien, initialCopies) {
        mutableStateOf(initialCopies.coerceIn(0, 5))
    }
    val activeReceipt = remember(receipt, selectedPaperFormat, selectedTemplateStyle) {
        receipt.copy(
            paperFormatCode = selectedPaperFormat.code,
            isTabularInvoiceLayout = (selectedTemplateStyle == ReceiptTemplateStyle.INVOICE_TABLE)
        )
    }
    var pairedPrinters by remember { mutableStateOf<List<BluetoothPrinter>>(emptyList()) }
    var selectedMac by remember { mutableStateOf<String?>(null) }
    var selectedPrintMode by remember {
        val cur = ShopPreferences.thermalPrintMode
        mutableStateOf(if (cur == PrintMode.IMAGE_CANVAS) PrintMode.TEXT_NO_ACCENTS else cur)
    }
    var isPrinting by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var isSharingImage by remember { mutableStateOf(false) }
    var isConfirmingTamTinh by remember { mutableStateOf(false) }
    var hasConfirmedTamTinh by remember(receipt.idHdon, receipt.idBan, isTamTinhConfirmMode) {
        mutableStateOf(false)
    }
    var confirmedReceiptOverride by remember(receipt.idHdon, receipt.idBan, isTamTinhConfirmMode) {
        mutableStateOf<ReceiptData?>(null)
    }
    val isBusy = isPrinting || isExportingPdf || isConfirmingTamTinh
    val showTamTinhPrimary = isTamTinhConfirmMode && onConfirmTamTinh != null && !hasConfirmedTamTinh
    var statusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var hasPermission by remember { mutableStateOf(PosPrinterService.hasBluetoothPermission()) }
    var isBtEnabled by remember { mutableStateOf(PosPrinterService.isBluetoothEnabled()) }
    var showPos58Section by remember { mutableStateOf(true) }

    val debugLogs = remember { mutableStateListOf<String>() }

    fun resolveBestDefaultPrinter(list: List<BluetoothPrinter>, lastMac: String?): String? {
        val btFirst = list.firstOrNull { it.address.startsWith("BT:", ignoreCase = true) }
        if (!lastMac.isNullOrBlank() && list.any { it.address == lastMac }) {
            val lowerLast = lastMac.lowercase()
            val lastIsVirtualDoc = lowerLast.contains("pdf") || lowerLast.contains("onenote") || lowerLast.contains("xps")
            if (!lastIsVirtualDoc || btFirst == null) {
                return lastMac
            }
        }
        return btFirst?.address ?: list.firstOrNull()?.address
    }

    fun reloadPrinters() {
        coroutineScope.launch {
            val perm = PosPrinterService.hasBluetoothPermission()
            val btOn = PosPrinterService.isBluetoothEnabled()
            val list = withContext(Dispatchers.Default) { PosPrinterService.getPairedPrinters() }
            val lastMac = PosPrinterService.getLastConnectedPrinterAddress()
            hasPermission = perm
            isBtEnabled = btOn
            pairedPrinters = list
            selectedMac = resolveBestDefaultPrinter(list, lastMac)
        }
    }

    LaunchedEffect(showPos58Section, useRemoteHostPrint) {
        if (useRemoteHostPrint) return@LaunchedEffect
        if (!com.kitsoft.quanlysan.data.lan.LanHostPlatform.canHostServer && showPos58Section) {
            PosPrinterService.requestBluetoothPermission()
            while (showPos58Section) {
                if (!isPrinting && !isExportingPdf) {
                    val perm = PosPrinterService.hasBluetoothPermission()
                    val btOn = PosPrinterService.isBluetoothEnabled()
                    val list = withContext(Dispatchers.Default) { PosPrinterService.getPairedPrinters() }
                    val lastMac = PosPrinterService.getLastConnectedPrinterAddress()
                    hasPermission = perm
                    isBtEnabled = btOn
                    pairedPrinters = list
                    if (selectedMac.isNullOrBlank() || list.none { it.address == selectedMac }) {
                        selectedMac = if (!lastMac.isNullOrBlank() && list.any { it.address == lastMac }) {
                            lastMac
                        } else {
                            list.firstOrNull()?.address
                        }
                    }
                }
                delay(1000L)
            }
        } else {
            reloadPrinters()
        }
    }

    fun handleExportPdf(
        copiesToExport: Int = selectedCopies.coerceAtLeast(1),
        targetReceipt: ReceiptData = confirmedReceiptOverride ?: activeReceipt
    ) {
        // Đóng hộp thoại Compose trước khi mở hộp thoại In/PDF gốc của hệ điều hành để tránh xung đột modal
        val tagged = targetReceipt.copy(
            paperFormatCode = selectedPaperFormat.code,
            isTabularInvoiceLayout = (selectedTemplateStyle == ReceiptTemplateStyle.INVOICE_TABLE)
        )
        onDismissRequest()
        osPrintExportScope.launch {
            PosPrinterService.printOrExportPdf(tagged, copies = copiesToExport)
        }
    }

    fun handlePrint(
        receiptToPrint: ReceiptData = confirmedReceiptOverride ?: activeReceipt,
        mode: PrintMode = selectedPrintMode
    ) {
        if (selectedCopies <= 0) {
            onDismissRequest()
            return
        }
        val copiesToPrint = selectedCopies.coerceIn(1, 5)
        if (useRemoteHostPrint) {
            ShopPreferences.saveClientPrintTarget(ClientPrintTarget.HOST_SERVER, markChosen = true)
            if (!receiptToPrint.daThuTien && receiptToPrint.idBan > 0L) {
                isPrinting = true
                statusMessage = null
                coroutineScope.launch {
                    val res = PosLanClient.sendTinhTienCommandToHost(receiptToPrint.idBan, copies = copiesToPrint)
                    isPrinting = false
                    res.onSuccess {
                        onPrintSuccess()
                        onDismissRequest()
                    }.onFailure { err ->
                        statusMessage = false to (err.message ?: "Không gửi được lệnh Tính tiền về Máy chủ!")
                    }
                }
            } else {
                isPrinting = true
                statusMessage = null
                coroutineScope.launch {
                    val tagged = receiptToPrint.copy(
                        paperFormatCode = selectedPaperFormat.code,
                        isTabularInvoiceLayout = !selectedPaperFormat.isThermalRoll || ShopPreferences.isTabularLayoutPreferred()
                    )
                    val res = PosLanClient.reprintReceiptOnHost(
                        receipt = tagged,
                        copies = copiesToPrint,
                        paperFormatCode = selectedPaperFormat.code
                    )
                    isPrinting = false
                    res.onSuccess {
                        onPrintSuccess()
                        onDismissRequest()
                    }.onFailure { err ->
                        statusMessage = false to (err.message ?: "Không gửi được lệnh in lại hóa đơn về Máy chủ!")
                    }
                }
            }
            return
        }
        if (isClientMode) {
            ShopPreferences.saveClientPrintTarget(ClientPrintTarget.LOCAL_BLUETOOTH, markChosen = true)
        }
        if (!selectedPaperFormat.isThermalRoll) {
            handleExportPdf(selectedCopies)
            return
        }
        val mac = selectedMac
        if (mac.isNullOrBlank()) {
            showPos58Section = true
            statusMessage = false to "Vui lòng kết nối & chọn máy in ${selectedPaperFormat.shortLabel} bên dưới (hoặc chuyển sang In trên Máy chủ)!"
            return
        }

        isPrinting = true
        statusMessage = null
        debugLogs.clear()

        coroutineScope.launch {
            val res = PosPrinterService.printReceipt(
                deviceAddress = mac,
                receipt = receiptToPrint,
                printMode = mode,
                copies = copiesToPrint,
                onLog = { logLine ->
                    coroutineScope.launch(Dispatchers.Main) {
                        debugLogs.add(logLine)
                    }
                }
            )
            isPrinting = false
            if (res.isSuccess) {
                val copyLabel = if (copiesToPrint > 1) " ($copiesToPrint phiếu)" else ""
                statusMessage = true to "In phiếu ${selectedPaperFormat.badgeLabel}$copyLabel thành công!"
                onPrintSuccess()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Lỗi in phiếu không xác định!"
                statusMessage = false to err
            }
        }
    }

    fun handleShareImage() {
        if (isSharingImage) return
        isSharingImage = true
        statusMessage = null
        val targetReceipt = activeReceipt
        coroutineScope.launch {
            val res = PosPrinterService.shareReceiptAsImage(targetReceipt)
            isSharingImage = false
            res.onSuccess { msg ->
                statusMessage = true to msg
            }.onFailure { err ->
                statusMessage = false to (err.message ?: "Không thể chia sẻ ảnh hóa đơn!")
            }
        }
    }

    fun handleQuickTest() {
        val mac = selectedMac
        if (mac.isNullOrBlank()) {
            showPos58Section = true
            statusMessage = false to "Vui lòng chọn một máy in để in thử!"
            return
        }

        isPrinting = true
        statusMessage = null
        debugLogs.clear()

        coroutineScope.launch {
            val res = PosPrinterService.printQuickTest(
                deviceAddress = mac,
                printMode = selectedPrintMode,
                paperFormat = selectedPaperFormat,
                onLog = { logLine ->
                    coroutineScope.launch(Dispatchers.Main) {
                        debugLogs.add(logLine)
                    }
                }
            )
            isPrinting = false
            if (res.isSuccess) {
                statusMessage = true to "In test thành công! Máy in hoạt động tốt."
            } else {
                val err = res.exceptionOrNull()?.message ?: "Lỗi in test!"
                statusMessage = false to err
            }
        }
    }

    fun handleConfirmTamTinh() {
        val confirmAction = onConfirmTamTinh ?: return
        if (isBusy) return
        val copiesToUse = selectedCopies.coerceIn(0, 5)

        // Nếu chọn in nhiệt cục bộ nhưng chưa chọn máy in -> báo trước để tránh chốt tạm tính mà không in được
        if (copiesToUse > 0 && !useRemoteHostPrint && selectedPaperFormat.isThermalRoll && selectedMac.isNullOrBlank()) {
            showPos58Section = true
            statusMessage = false to "Vui lòng chọn máy in ${selectedPaperFormat.shortLabel} bên dưới, hoặc chỉnh số phiếu về 0 (Không in) để Tạm tính!"
            return
        }

        ShopPreferences.savePrintCopiesTinhTien(copiesToUse)
        if (isClientMode) {
            ShopPreferences.saveClientPrintTarget(clientPrintTarget, markChosen = true)
        }

        isConfirmingTamTinh = true
        statusMessage = null
        coroutineScope.launch {
            val res = confirmAction(copiesToUse, useRemoteHostPrint)
            if (res.isFailure) {
                isConfirmingTamTinh = false
                statusMessage = false to (res.exceptionOrNull()?.message ?: "Không thể tạm tính hóa đơn!")
                return@launch
            }
            hasConfirmedTamTinh = true
            val finalReceipt = (res.getOrNull() ?: activeReceipt).copy(
                paperFormatCode = selectedPaperFormat.code,
                isTabularInvoiceLayout = (selectedTemplateStyle == ReceiptTemplateStyle.INVOICE_TABLE)
            )
            confirmedReceiptOverride = finalReceipt
            isConfirmingTamTinh = false

            if (copiesToUse <= 0) {
                onPrintSuccess()
                onDismissRequest()
                return@launch
            }

            if (useRemoteHostPrint) {
                if (hostAutoPrintsOnConfirm) {
                    onPrintSuccess()
                    onDismissRequest()
                } else {
                    isPrinting = true
                    val tagged = finalReceipt.copy(
                        isTabularInvoiceLayout = !selectedPaperFormat.isThermalRoll || ShopPreferences.isTabularLayoutPreferred()
                    )
                    val printRes = PosLanClient.reprintReceiptOnHost(
                        receipt = tagged,
                        copies = copiesToUse,
                        paperFormatCode = selectedPaperFormat.code
                    )
                    isPrinting = false
                    printRes.onSuccess {
                        onPrintSuccess()
                        onDismissRequest()
                    }.onFailure { err ->
                        statusMessage = false to "Đã tạm tính xong, nhưng chưa gửi được lệnh in về Máy chủ: ${err.message ?: "Lỗi kết nối"}"
                    }
                }
                return@launch
            }

            if (!selectedPaperFormat.isThermalRoll) {
                onPrintSuccess()
                handleExportPdf(copiesToExport = copiesToUse, targetReceipt = finalReceipt)
                return@launch
            }

            val mac = selectedMac
            if (mac.isNullOrBlank()) {
                statusMessage = false to "Đã tạm tính xong! Vui lòng chọn máy in để in phiếu."
                return@launch
            }
            isPrinting = true
            debugLogs.clear()
            val printRes = PosPrinterService.printReceipt(
                deviceAddress = mac,
                receipt = finalReceipt,
                printMode = selectedPrintMode,
                copies = copiesToUse,
                onLog = { logLine ->
                    coroutineScope.launch(Dispatchers.Main) {
                        debugLogs.add(logLine)
                    }
                }
            )
            isPrinting = false
            if (printRes.isSuccess) {
                onPrintSuccess()
                onDismissRequest()
            } else {
                val err = printRes.exceptionOrNull()?.message ?: "Lỗi in phiếu không xác định!"
                statusMessage = false to "Đã tạm tính xong, nhưng lỗi in: $err"
            }
        }
    }

    val accentColor = if (receipt.daThuTien) EmeraldPrimary else AmberPrimary
    val accentBg = if (receipt.daThuTien) EmeraldLight else AmberLight
    val selectedPrinterName = pairedPrinters.firstOrNull { it.address == selectedMac }?.name

    Dialog(
        onDismissRequest = { if (!isBusy) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = if (selectedPaperFormat == InvoicePaperFormat.POS_80 || !selectedPaperFormat.isThermalRoll) 600.dp else 520.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight)
                .dismissKeyboardOnUnhandledTap(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header cố định trên cùng
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = accentBg,
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(if (receipt.daThuTien) "✅" else "🧾", fontSize = (16 * fontScale).sp)
                            }
                        }
                        Text(
                            text = when {
                                receipt.daThuTien -> "PHIẾU IN • ĐÃ THU TIỀN"
                                isTamTinhConfirmMode -> "XEM TRƯỚC & TẠM TÍNH"
                                else -> "XEM & IN PHIẾU TẠM TÍNH"
                            },
                            fontSize = (14.5 * fontScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        enabled = !isBusy,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Đóng",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Phần thân cuộn mượt bên trong giới hạn 95% chiều cao màn hình
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // 0. CHỌN & XÁC NHẬN KHỔ GIẤY + SỐ LƯỢNG PHIẾU TRƯỚC KHI BẤM IN
                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Khổ giấy & Số phiếu:",
                                    fontSize = (11.8 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f).padding(end = 6.dp)
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Surface(
                                        onClick = {
                                            if (selectedCopies > 0) {
                                                val next = selectedCopies - 1
                                                selectedCopies = next
                                                if (receipt.daThuTien) ShopPreferences.savePrintCopiesThuTien(next)
                                                else ShopPreferences.savePrintCopiesTinhTien(next)
                                            }
                                        },
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("−", fontWeight = FontWeight.ExtraBold, fontSize = (13.5 * fontScale).sp)
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = if (selectedCopies > 0) EmeraldLight else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selectedCopies > 0) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                        )
                                    ) {
                                        Text(
                                            text = if (selectedCopies <= 0) "0 (Không in)" else "$selectedCopies phiếu",
                                            fontSize = (11.2 * fontScale).sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (selectedCopies > 0) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            if (selectedCopies < 5) {
                                                val next = selectedCopies + 1
                                                selectedCopies = next
                                                if (receipt.daThuTien) ShopPreferences.savePrintCopiesThuTien(next)
                                                else ShopPreferences.savePrintCopiesTinhTien(next)
                                            }
                                        },
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier.size(26.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text("+", fontWeight = FontWeight.ExtraBold, fontSize = (13.5 * fontScale).sp)
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                InvoicePaperFormat.entries.forEach { fmt ->
                                    val isFmtSelected = selectedPaperFormat == fmt
                                    Surface(
                                        onClick = {
                                            selectedPaperFormat = fmt
                                            ShopPreferences.saveInvoicePaperFormat(fmt, markChosenOnce = true)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isFmtSelected) EmeraldPrimary else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (isFmtSelected) 1.4.dp else 1.dp,
                                            color = if (isFmtSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = fmt.shortLabel,
                                                fontSize = (11.5 * fontScale).sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isFmtSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ReceiptTemplateStyle.entries.forEach { tpl ->
                                    val isTplSelected = selectedTemplateStyle == tpl
                                    Surface(
                                        onClick = {
                                            selectedTemplateStyle = tpl
                                            ShopPreferences.saveReceiptTemplateStyle(tpl)
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (isTplSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (isTplSelected) 1.3.dp else 1.dp,
                                            color = if (isTplSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = if (tpl == ReceiptTemplateStyle.POS_BILL) "🧾 Mẫu POS" else "📄 Mẫu Hóa đơn",
                                                fontSize = (11.2 * fontScale).sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isTplSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1. BẢN XEM TRƯỚC HÓA ĐƠN THEO KHỔ GIẤY ĐÃ CHỌN
                    ReceiptPaperPreviewCard(
                        receipt = if (selectedCopies > 1 && activeReceipt.lienText.isBlank()) {
                            activeReceipt.copy(lienText = "Liên 1/$selectedCopies")
                        } else {
                            activeReceipt
                        },
                        paperFormat = selectedPaperFormat,
                        fontScale = fontScale
                    )

                    // Thông báo kết quả in / xuất PDF
                    statusMessage?.let { (isSuccess, msg) ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSuccess) EmeraldLight else MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, if (isSuccess) EmeraldBorder else MaterialTheme.colorScheme.error),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isSuccess) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (isSuccess) EmeraldPrimary else MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = msg,
                                    fontSize = (12 * fontScale).sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isSuccess) EmeraldPrimary else MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    // 2. NƠI NHẬN LỆNH IN (TRÊN MÁY CON: CHỌN IN TRÊN MÁY CHỦ HOẶC BLUETOOTH MÁY NÀY & TỰ GHI NHỚ)
                    if (isClientMode && (!showTamTinhPrimary || selectedCopies > 0)) {
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Nơi in phiếu (tự ghi nhớ cho lần sau):",
                                    fontSize = (11.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    ClientPrintTarget.entries.forEach { target ->
                                        val isSel = clientPrintTarget == target
                                        Surface(
                                            onClick = {
                                                clientPrintTarget = target
                                                ShopPreferences.saveClientPrintTarget(target, markChosen = true)
                                                statusMessage = null
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (isSel) EmeraldPrimary else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                width = if (isSel) 1.4.dp else 1.dp,
                                                color = if (isSel) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = target.shortLabel,
                                                    fontSize = (11.4 * fontScale).sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                                if (useRemoteHostPrint) {
                                    val hostLabel = AppConfig.mayQuayName.ifBlank { AppConfig.mayQuayHost }
                                    Text(
                                        text = "Khi bấm Tính tiền / Thu tiền, Máy chủ ($hostLabel) tự in nếu số lượng phiếu > 0.",
                                        fontSize = (11.0 * fontScale).sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // 3. KẾT NỐI MÁY IN TRỰC TIẾP THEO KHỔ GIẤY ĐANG CHỌN
                    if (!useRemoteHostPrint && selectedPaperFormat.isThermalRoll && (!showTamTinhPrimary || selectedCopies > 0)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(11.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { showPos58Section = !showPos58Section },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Print,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (selectedPrinterName != null) "Máy in nhiệt: $selectedPrinterName" else "Kết nối máy in nhiệt",
                                        fontSize = (12.5 * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            PosPrinterService.requestBluetoothPermission()
                                            reloadPrinters()
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Quét lại", modifier = Modifier.size(16.dp))
                                    }
                                    Icon(
                                        imageVector = if (showPos58Section) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showPos58Section) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (!hasPermission) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = Color(0xFFFEF2F2),
                                            border = BorderStroke(1.dp, Color(0xFFFECACA)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "🔒 Chưa cấp quyền Bluetooth (Thiết bị ở gần)",
                                                    fontSize = (12.5 * fontScale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFDC2626)
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = { PosPrinterService.requestBluetoothPermission() },
                                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626)),
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                                    ) {
                                                        Text("Cấp quyền", fontSize = (12 * fontScale).sp, fontWeight = FontWeight.Bold)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { PosPrinterService.openAppSettings() },
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                                    ) {
                                                        Text("Cài đặt app", fontSize = (12 * fontScale).sp)
                                                    }
                                                }
                                            }
                                        }
                                    } else if (!isBtEnabled) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = AmberLight,
                                            border = BorderStroke(1.dp, AmberBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "📡 Bluetooth đang tắt",
                                                    fontSize = (12.5 * fontScale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFB45309),
                                                    modifier = Modifier.weight(1f)
                                                )
                                                Button(
                                                    onClick = { PosPrinterService.openBluetoothSettings() },
                                                    colors = ButtonDefaults.buttonColors(containerColor = AmberPrimary),
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                                                ) {
                                                    Text("Bật Bluetooth", fontSize = (11.5 * fontScale).sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        }
                                    } else if (pairedPrinters.isEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = AmberLight,
                                            border = BorderStroke(1.dp, AmberBorder),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "🔍 Đang tìm máy in nhiệt Bluetooth ở gần...",
                                                    fontSize = (12.5 * fontScale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFB45309)
                                                )
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    Button(
                                                        onClick = {
                                                            PosPrinterService.requestBluetoothPermission()
                                                            reloadPrinters()
                                                        },
                                                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                                    ) {
                                                        Text("Quét máy in", fontSize = (12 * fontScale).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { PosPrinterService.openBluetoothSettings() },
                                                        shape = RoundedCornerShape(8.dp),
                                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                                    ) {
                                                        Text("Cài đặt BT", fontSize = (12 * fontScale).sp, maxLines = 1, softWrap = false)
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                            pairedPrinters.forEach { printer ->
                                                val isSelected = selectedMac == printer.address
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = if (isSelected) EmeraldLight else MaterialTheme.colorScheme.surface,
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                                    ),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            selectedMac = printer.address
                                                            PosPrinterService.saveLastConnectedPrinterAddress(printer.address)
                                                            InvoicePaperFormat.suggestFromPrinterName(printer.name)?.let { suggested ->
                                                                if (suggested != selectedPaperFormat && selectedPaperFormat.isThermalRoll) {
                                                                    selectedPaperFormat = suggested
                                                                    ShopPreferences.saveInvoicePaperFormat(suggested, markChosenOnce = true)
                                                                }
                                                            }
                                                        }
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        RadioButton(
                                                            selected = isSelected,
                                                            onClick = {
                                                                selectedMac = printer.address
                                                                PosPrinterService.saveLastConnectedPrinterAddress(printer.address)
                                                                InvoicePaperFormat.suggestFromPrinterName(printer.name)?.let { suggested ->
                                                                    if (suggested != selectedPaperFormat && selectedPaperFormat.isThermalRoll) {
                                                                        selectedPaperFormat = suggested
                                                                        ShopPreferences.saveInvoicePaperFormat(suggested, markChosenOnce = true)
                                                                    }
                                                                }
                                                            },
                                                            colors = RadioButtonDefaults.colors(selectedColor = EmeraldPrimary),
                                                            modifier = Modifier.size(22.dp)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = printer.name,
                                                                fontSize = (13 * fontScale).sp,
                                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            if (printer.address != printer.name) {
                                                                Text(
                                                                    text = printer.address,
                                                                    fontSize = (10.5 * fontScale).sp,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                                )
                                                            }
                                                        }
                                                        if (printer.isConnected) {
                                                            Surface(
                                                                shape = RoundedCornerShape(4.dp),
                                                                color = EmeraldPrimary
                                                            ) {
                                                                Text(
                                                                    text = "Đã dùng",
                                                                    fontSize = (9.5 * fontScale).sp,
                                                                    color = Color.White,
                                                                    fontWeight = FontWeight.Bold,
                                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    // Kiểu truyền lệnh POS 58 (chỉ truyền lệnh văn bản, không truyền đồ họa)
                                    val commandModes = remember {
                                        listOf(PrintMode.TEXT_NO_ACCENTS, PrintMode.TEXT_WITH_ACCENTS)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        commandModes.forEach { mode ->
                                            val isSelected = selectedPrintMode == mode
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isSelected) EmeraldLight else MaterialTheme.colorScheme.surface,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable {
                                                        selectedPrintMode = mode
                                                        ShopPreferences.saveThermalPrintMode(mode)
                                                    }
                                            ) {
                                                Box(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 7.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = mode.shortLabel,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = (11.5 * fontScale).sp,
                                                        color = if (isSelected) EmeraldPrimary else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Log truyền Bluetooth chỉ hiển thị ở môi trường Dev/Debug ngoài iOS & Production
                                    if (!AppConfig.HIDE_DEV_DIAGNOSTICS_UI && debugLogs.isNotEmpty()) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFF1E293B),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                debugLogs.forEach { logLine ->
                                                    Text(
                                                        text = logLine,
                                                        color = when {
                                                            logLine.contains("❌") -> Color(0xFFF87171)
                                                            logLine.contains("✅") || logLine.contains("🎉") -> Color(0xFF4ADE80)
                                                            else -> Color(0xFFE2E8F0)
                                                        },
                                                        fontSize = (10 * fontScale).sp,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    } else if (!useRemoteHostPrint && (!showTamTinhPrimary || selectedCopies > 0)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Print,
                                    contentDescription = null,
                                    tint = EmeraldPrimary,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = "In bảng chuẩn qua hộp thoại máy in hệ thống hoặc lưu PDF",
                                    fontSize = (11.8 * fontScale).sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Thanh nút thao tác ghim cố định ở chân Dialog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showTamTinhPrimary) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onDismissRequest,
                                enabled = !isBusy && !isSharingImage,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(0.56f).height(44.dp)
                            ) {
                                Text(
                                    text = "Hủy",
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Button(
                                onClick = { handleConfirmTamTinh() },
                                enabled = !isBusy && !isSharingImage,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1.44f).height(44.dp)
                            ) {
                                if (isConfirmingTamTinh || isPrinting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isConfirmingTamTinh) "Đang tạm tính..." else "Đang in...",
                                        fontSize = (12.8 * fontScale).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (selectedCopies > 0) Icons.Default.Print else Icons.Default.ReceiptLong,
                                        contentDescription = null,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = when {
                                            selectedCopies <= 0 -> "Tạm tính (Không in)"
                                            useRemoteHostPrint && selectedCopies == 1 -> "Tạm tính & In máy chủ"
                                            useRemoteHostPrint -> "Tạm tính & In máy chủ (${selectedCopies}p)"
                                            selectedCopies == 1 -> "Tạm tính & In (${selectedPaperFormat.shortLabel})"
                                            else -> "Tạm tính & In $selectedCopies phiếu"
                                        },
                                        fontSize = (12.8 * fontScale).sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { handleShareImage() },
                                enabled = !isBusy && !isSharingImage,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(38.dp)
                            ) {
                                if (isSharingImage) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "Chia sẻ ảnh",
                                    fontSize = (11.8 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (supportsPdf) {
                                OutlinedButton(
                                    onClick = { handleExportPdf() },
                                    enabled = !isBusy && !isSharingImage,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f).height(38.dp)
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Xuất PDF",
                                        fontSize = (11.8 * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { handleShareImage() },
                                enabled = !isBusy && !isSharingImage,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.2.dp, Color(0xFF2563EB)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF2563EB)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).height(42.dp)
                            ) {
                                if (isSharingImage) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color(0xFF2563EB),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Chia sẻ ảnh",
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Button(
                                onClick = { handlePrint() },
                                enabled = !isBusy && !isSharingImage,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (selectedCopies > 0) EmeraldPrimary else MaterialTheme.colorScheme.secondary,
                                    contentColor = Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1.08f).height(42.dp)
                            ) {
                                if (isPrinting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        color = Color.White,
                                        strokeWidth = 2.dp
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = "Đang in...",
                                        fontSize = (12.5 * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                } else {
                                    Icon(
                                        imageVector = if (selectedCopies > 0) Icons.Default.Print else Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        text = when {
                                            selectedCopies <= 0 -> "Không in (Đóng)"
                                            useRemoteHostPrint -> "Chuyển Máy chủ tự in"
                                            selectedCopies == 1 -> "In ${selectedPaperFormat.badgeLabel}"
                                            else -> "In $selectedCopies phiếu (${selectedPaperFormat.shortLabel})"
                                        },
                                        fontSize = (12.5 * fontScale).sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        val showSecondaryPdf = supportsPdf && (selectedPaperFormat.isThermalRoll || useRemoteHostPrint || selectedCopies <= 0)
                        val showQuickTest = selectedPaperFormat.isThermalRoll && !selectedMac.isNullOrBlank()
                        if (showSecondaryPdf || showQuickTest) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (showSecondaryPdf) {
                                    OutlinedButton(
                                        onClick = { handleExportPdf() },
                                        enabled = !isBusy && !isSharingImage,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1.05f).height(40.dp)
                                    ) {
                                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Xuất PDF",
                                            fontSize = (12 * fontScale).sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                if (showQuickTest) {
                                    OutlinedButton(
                                        onClick = { handleQuickTest() },
                                        enabled = !isBusy && !isSharingImage,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFF047857)),
                                        border = BorderStroke(1.dp, Color(0xFF10B981)),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(0.95f).height(40.dp)
                                    ) {
                                        Text(
                                            text = "⚡ In Test",
                                            fontSize = (12 * fontScale).sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReceiptPaperPreviewCard(
    receipt: ReceiptData,
    paperFormat: InvoicePaperFormat,
    fontScale: Float
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isNarrowK58 = paperFormat == InvoicePaperFormat.POS_58
    val isPos80 = paperFormat == InvoicePaperFormat.POS_80
    val compactCols = windowInfo.isFoldableCover || windowInfo.widthDp < 350.dp || isNarrowK58
    val hasItemCk = remember(receipt.items) { ReceiptFormatHelper.hasItemDiscountColumn(receipt) }
    val showUnitCol = receipt.isTabularInvoiceLayout && !isNarrowK58
    val priceColW = if (compactCols) 48.dp else if (isPos80) 72.dp else 72.dp
    val ckColW = if (compactCols) 26.dp else 36.dp
    val slColW = if (compactCols) 24.dp else 34.dp
    val dvtColW = if (isPos80) 36.dp else 44.dp
    val sttColW = if (compactCols) 22.dp else 28.dp
    val ttColW = if (compactCols) 54.dp else if (isPos80) 80.dp else 78.dp

    val addressLine = remember(receipt.diaChi) { ReceiptFormatHelper.shopAddressLine(receipt.diaChi) }
    val phoneLine = remember(receipt.sdtHotline) { ReceiptFormatHelper.shopPhoneLine(receipt.sdtHotline) }
    val billTitle = remember(receipt.tieuDe, receipt.daThuTien) { ReceiptFormatHelper.resolvedTitle(receipt) }
    val invoiceNo = remember(receipt.soHoaDonText, receipt.idHdon, receipt.ngayIn) {
        ReceiptFormatHelper.resolvedInvoiceNumber(receipt)
    }
    val dateOnly = remember(receipt.ngayIn) { ReceiptFormatHelper.extractDateOnly(receipt.ngayIn) }
    val tableName = remember(receipt.tenSan) { ReceiptFormatHelper.resolvedTableName(receipt) }
    val customerText = remember(receipt.tenKhach, receipt.sdtKhach, receipt.tenSan) {
        ReceiptFormatHelper.resolvedCustomerDisplay(receipt)
    }
    val subtotal = remember(receipt.tongTienMon, receipt.items, receipt.tienGio) {
        ReceiptFormatHelper.resolvedSubtotal(receipt)
    }
    val customerPaid = remember(receipt.daThuTien, receipt.tienKhachDua, receipt.tongCong, receipt.daTamThu) {
        ReceiptFormatHelper.resolvedCustomerPaid(receipt)
    }
    val changeAmount = remember(receipt.daThuTien, receipt.tienKhachDua, receipt.tongCong, receipt.tienThua) {
        ReceiptFormatHelper.resolvedChangeAmount(receipt)
    }
    val unitLabel = if (AppConfig.businessModel == BusinessModel.SAN_THE_THAO) "Sân:" else "Bàn:"
    val ruleSolidColor = Color(0xFF374151)
    val ruleRowColor = Color(0xFF9CA3AF)

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = Color(0xFFFCFCFA),
        border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
        shadowElevation = 2.dp,
        modifier = if (isNarrowK58) Modifier.widthIn(max = 310.dp).fillMaxWidth() else Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            // 1. Header cửa hàng (căn giữa, gọn khít)
            Text(
                text = receipt.tenQuan.ifBlank { "CỬA HÀNG POS" }.uppercase(),
                fontSize = (14 * fontScale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = PaperInk,
                textAlign = TextAlign.Center,
                lineHeight = (17 * fontScale).sp,
                modifier = Modifier.fillMaxWidth()
            )
            if (addressLine.isNotBlank()) {
                Text(
                    text = addressLine,
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (phoneLine.isNotBlank()) {
                Text(
                    text = phoneLine,
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ShortCenteredDashedDivider(modifier = Modifier.padding(vertical = 4.dp))

            // 2. Tiêu đề hóa đơn, Số HĐ & Ngày (căn giữa, không khung dấu rời rạc)
            Text(
                text = billTitle,
                fontSize = (13.8 * fontScale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = PaperInk,
                textAlign = TextAlign.Center,
                lineHeight = (17 * fontScale).sp,
                modifier = Modifier.fillMaxWidth()
            )
            val lienText = ReceiptFormatHelper.resolvedLienText(receipt)
            if (invoiceNo.isNotBlank()) {
                Text(
                    text = "Số : $invoiceNo",
                    fontSize = (11.4 * fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (lienText.isNotBlank()) {
                Text(
                    text = lienText,
                    fontSize = (11.4 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (dateOnly.isNotBlank()) {
                Text(
                    text = "Ngày: $dateOnly",
                    fontSize = (11.4 * fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(3.dp))

            // 3. Thông tin Giờ vào/ra, Bàn, Khách hàng, Thu ngân (căn trái liền mạch: Nhãn đậm + Giá trị thường)
            if (receipt.gioVao.isNotBlank() || receipt.gioRa.isNotBlank()) {
                Text(
                    text = buildAnnotatedString {
                        if (receipt.gioVao.isNotBlank()) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Giờ vào: ") }
                            append(receipt.gioVao.trim())
                        }
                        if (receipt.gioVao.isNotBlank() && receipt.gioRa.isNotBlank()) {
                            append("  ")
                        }
                        if (receipt.gioRa.isNotBlank()) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Giờ ra: ") }
                            append(receipt.gioRa.trim())
                        } else if (receipt.thoiLuongChoi.isNotBlank()) {
                            append(" (${receipt.thoiLuongChoi.trim()})")
                        }
                    },
                    fontSize = (11.2 * fontScale).sp,
                    color = PaperInk,
                    lineHeight = (14.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            } else if (receipt.thoiLuongChoi.isNotBlank()) {
                ReceiptInlineMetaLine("Thời lượng:", receipt.thoiLuongChoi, fontScale)
            }

            if (tableName.isNotBlank()) {
                ReceiptInlineMetaLine(unitLabel, tableName, fontScale)
            }
            ReceiptInlineMetaLine("Khách hàng:", customerText, fontScale)
            if (receipt.diaChiKhach.isNotBlank()) {
                ReceiptInlineMetaLine("ĐC khách:", receipt.diaChiKhach, fontScale)
            }
            if (receipt.thuNgan.isNotBlank()) {
                ReceiptInlineMetaLine("Thu ngân:", receipt.thuNgan, fontScale)
            }
            if (receipt.maThietBi.isNotBlank()) {
                ReceiptInlineMetaLine("Mã TB:", receipt.maThietBi, fontScale)
            }

            Spacer(Modifier.height(3.dp))

            // 4. Bảng chi tiết mặt hàng (ẩn cột CK nếu toàn bộ 0%)
            HorizontalDivider(thickness = 1.dp, color = ruleSolidColor)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(if (receipt.isTabularInvoiceLayout) Color(0xFFF1F5F9) else Color.Transparent)
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (receipt.isTabularInvoiceLayout) {
                    Text(
                        text = "STT",
                        fontSize = (10.8 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PaperInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(sttColW)
                    )
                }
                Text(
                    text = if (receipt.isTabularInvoiceLayout) "Tên hàng hóa" else "Tên hàng",
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (showUnitCol) {
                    Text(
                        text = "ĐVT",
                        fontSize = (10.8 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PaperInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(dvtColW)
                    )
                }
                Text(
                    text = "Đ.giá",
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(priceColW)
                )
                if (hasItemCk) {
                    Text(
                        text = "CK",
                        fontSize = (11.2 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PaperInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.width(ckColW)
                    )
                }
                Text(
                    text = "SL",
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(slColW)
                )
                Text(
                    text = "TT",
                    fontSize = (11.2 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(ttColW)
                )
            }

            HorizontalDivider(thickness = 0.9.dp, color = ruleSolidColor)

            if (receipt.items.isEmpty()) {
                Text(
                    text = "(Không có mặt hàng)",
                    fontSize = (11.2 * fontScale).sp,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)
                )
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    receipt.items.forEachIndexed { idx, item ->
                        val unitPrice = ReceiptFormatHelper.itemUnitPrice(item)
                        val qtyText = ReceiptFormatHelper.itemQuantityText(item)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (receipt.isTabularInvoiceLayout) {
                                Text(
                                    text = "${idx + 1}",
                                    fontSize = (10.8 * fontScale).sp,
                                    color = PaperInk,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.width(sttColW)
                                )
                            }
                            Text(
                                text = item.tenFood,
                                fontSize = (11.4 * fontScale).sp,
                                fontWeight = FontWeight.Medium,
                                color = PaperInk,
                                lineHeight = (14.2 * fontScale).sp,
                                modifier = Modifier.weight(1f).padding(end = 3.dp)
                            )
                            if (showUnitCol) {
                                Text(
                                    text = item.dviTinh.ifBlank { "-" },
                                    fontSize = (10.8 * fontScale).sp,
                                    color = PaperMuted,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.width(dvtColW)
                                )
                            }
                            Text(
                                text = ReceiptFormatHelper.formatComma(unitPrice),
                                fontSize = (11.2 * fontScale).sp,
                                color = PaperInk,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(priceColW)
                            )
                            if (hasItemCk) {
                                Text(
                                    text = "${item.chietKhauPercent}%",
                                    fontSize = (11 * fontScale).sp,
                                    color = PaperInk,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.width(ckColW)
                                )
                            }
                            Text(
                                text = qtyText,
                                fontSize = (11.2 * fontScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = PaperInk,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(slColW)
                            )
                            Text(
                                text = ReceiptFormatHelper.formatComma(item.thanhTien),
                                fontSize = (11.2 * fontScale).sp,
                                color = PaperInk,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(ttColW)
                            )
                        }
                        if (idx < receipt.items.lastIndex) {
                            HorizontalDivider(thickness = 0.6.dp, color = ruleRowColor)
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 1.dp, color = ruleSolidColor)

            Spacer(Modifier.height(2.dp))

            // 5. Khối tổng kết thanh toán gọn khít chuẩn hóa đơn POS (ẩn Chiết khấu khi = 0)
            if (receipt.tienGio > 0L) {
                ReceiptSummaryAmountRow("Tiền giờ", ReceiptFormatHelper.formatComma(receipt.tienGio), fontScale)
            }
            if (receipt.giamGia > 0L || receipt.tienGio > 0L) {
                ReceiptSummaryAmountRow(
                    label = "Tổng thành tiền",
                    value = ReceiptFormatHelper.formatComma(subtotal),
                    fontScale = fontScale
                )
            }
            if (receipt.giamGia > 0L) {
                ReceiptSummaryAmountRow(
                    label = "Chiết khấu",
                    value = "-${ReceiptFormatHelper.formatComma(receipt.giamGia)}",
                    fontScale = fontScale
                )
                if (receipt.tenKhuyenMai.isNotBlank()) {
                    Text(
                        text = "(${receipt.tenKhuyenMai.trim()})",
                        fontSize = (10.0 * fontScale).sp,
                        fontWeight = FontWeight.Medium,
                        color = PaperMuted,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)
                    )
                }
            }
            ReceiptSummaryAmountRow(
                label = if (receipt.isTabularInvoiceLayout) "TỔNG CỘNG THANH TOÁN" else "Tổng cộng",
                value = ReceiptFormatHelper.formatComma(receipt.tongCong),
                fontScale = fontScale,
                emphasize = true
            )
            if (receipt.isTabularInvoiceLayout) {
                val bangChu = receipt.soTienBangChu.ifBlank {
                    com.kitsoft.quanlysan.utils.docSoTienBangChu(receipt.tongCong)
                }
                Text(
                    text = "Bằng chữ: $bangChu",
                    fontSize = (10.4 * fontScale).sp,
                    color = PaperMuted,
                    lineHeight = (13.5 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                )
            }

            if (receipt.daThuTien) {
                ReceiptSummaryAmountRow(
                    label = "Tiền khách trả",
                    value = ReceiptFormatHelper.formatComma(customerPaid),
                    fontScale = fontScale
                )
                ReceiptSummaryAmountRow(
                    label = "Tiền thừa",
                    value = ReceiptFormatHelper.formatComma(changeAmount),
                    fontScale = fontScale
                )
            } else if (receipt.daTamThu > 0L) {
                ReceiptSummaryAmountRow(
                    label = "Đã đặt cọc / tạm thu",
                    value = "-${ReceiptFormatHelper.formatComma(receipt.daTamThu)}",
                    fontScale = fontScale
                )
                val overpaidDeposit = (receipt.daTamThu - receipt.tongCong).coerceAtLeast(0L)
                if (overpaidDeposit > 0L) {
                    ReceiptSummaryAmountRow(
                        label = "Trả lại khách (dư cọc)",
                        value = ReceiptFormatHelper.formatComma(overpaidDeposit),
                        fontScale = fontScale,
                        emphasize = true
                    )
                } else {
                    ReceiptSummaryAmountRow(
                        label = "Còn phải thu",
                        value = ReceiptFormatHelper.formatComma(receipt.conPhaiThu),
                        fontScale = fontScale,
                        emphasize = true
                    )
                }
            }

            // 6. Chân trang căn giữa với đường đứt nét ngắn
            val cleanGreeting = receipt.loiChao.trim().ifBlank { "Cám Ơn Quý Khách!" }
            val cleanNote = receipt.ghiChu.trim()
            ShortCenteredDashedDivider(modifier = Modifier.padding(top = 6.dp, bottom = 3.dp))
            cleanGreeting.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
                Text(
                    text = line,
                    fontSize = (11.6 * fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = PaperInk,
                    textAlign = TextAlign.Center,
                    lineHeight = (15 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (cleanNote.isNotBlank() && !cleanNote.startsWith("ĐC khách:", ignoreCase = true)) {
                Text(
                    text = cleanNote,
                    fontSize = (10.8 * fontScale).sp,
                    fontWeight = FontWeight.Medium,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    lineHeight = (14 * fontScale).sp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
    }
}

@Composable
private fun ShortCenteredDashedDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth(0.46f)
                .height(2.dp)
        ) {
            drawLine(
                color = Color(0xFF374151),
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 2.2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 4.5f), 0f)
            )
        }
    }
}

@Composable
private fun ReceiptInlineMetaLine(
    label: String,
    value: String,
    fontScale: Float
) {
    if (value.isBlank()) return
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(label)
                append(" ")
            }
            append(value.trim())
        },
        fontSize = (11.2 * fontScale).sp,
        color = PaperInk,
        lineHeight = (14.5 * fontScale).sp,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ReceiptSummaryAmountRow(
    label: String,
    value: String,
    fontScale: Float,
    emphasize: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = ((if (emphasize) 12.2 else 11.6) * fontScale).sp,
            fontWeight = if (emphasize) FontWeight.ExtraBold else FontWeight.Bold,
            color = PaperInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(
            text = value,
            fontSize = ((if (emphasize) 12.8 else 11.8) * fontScale).sp,
            fontWeight = if (emphasize) FontWeight.ExtraBold else FontWeight.Bold,
            color = PaperInk,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false
        )
    }
}
