package com.kitsoft.quanlysan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.printer.BluetoothPrinter
import com.kitsoft.quanlysan.printer.PosPrinterService
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    onDismissRequest: () -> Unit,
    onPrintSuccess: () -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val fontScale = ThemePreferences.fontScale
    val supportsPdf = remember { PosPrinterService.supportsSystemPdfPrint() }
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    var pairedPrinters by remember { mutableStateOf<List<BluetoothPrinter>>(emptyList()) }
    var selectedMac by remember { mutableStateOf<String?>(null) }
    var selectedPrintMode by remember { mutableStateOf(PrintMode.TEXT_NO_ACCENTS) }
    var isPrinting by remember { mutableStateOf(false) }
    var isExportingPdf by remember { mutableStateOf(false) }
    var isSharingImage by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var hasPermission by remember { mutableStateOf(PosPrinterService.hasBluetoothPermission()) }
    var isBtEnabled by remember { mutableStateOf(PosPrinterService.isBluetoothEnabled()) }
    var showPos58Section by remember { mutableStateOf(true) }

    val debugLogs = remember { mutableStateListOf<String>() }

    fun reloadPrinters() {
        coroutineScope.launch {
            val perm = PosPrinterService.hasBluetoothPermission()
            val btOn = PosPrinterService.isBluetoothEnabled()
            val list = withContext(Dispatchers.Default) { PosPrinterService.getPairedPrinters() }
            val lastMac = PosPrinterService.getLastConnectedPrinterAddress()
            hasPermission = perm
            isBtEnabled = btOn
            pairedPrinters = list
            selectedMac = if (list.any { it.address == lastMac }) {
                lastMac
            } else {
                list.firstOrNull()?.address
            }
        }
    }

    LaunchedEffect(showPos58Section) {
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

    fun handlePrint(receiptToPrint: ReceiptData, mode: PrintMode = selectedPrintMode) {
        val mac = selectedMac
        if (mac.isNullOrBlank()) {
            showPos58Section = true
            statusMessage = false to "Vui lòng kết nối & chọn máy in POS 58 bên dưới (hoặc dùng nút Xem / Xuất PDF)!"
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
                onLog = { logLine ->
                    coroutineScope.launch(Dispatchers.Main) {
                        debugLogs.add(logLine)
                    }
                }
            )
            isPrinting = false
            if (res.isSuccess) {
                statusMessage = true to "In phiếu thành công!"
                onPrintSuccess()
            } else {
                val err = res.exceptionOrNull()?.message ?: "Lỗi in phiếu không xác định!"
                statusMessage = false to err
            }
        }
    }

    fun handleExportPdf() {
        // Đóng hộp thoại Compose trước khi mở hộp thoại In/PDF gốc của hệ điều hành để tránh xung đột modal
        onDismissRequest()
        coroutineScope.launch {
            PosPrinterService.printOrExportPdf(receipt)
        }
    }

    fun handleShareImage() {
        if (isSharingImage) return
        isSharingImage = true
        statusMessage = null
        coroutineScope.launch {
            val res = PosPrinterService.shareReceiptAsImage(receipt)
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

    val accentColor = if (receipt.daThuTien) EmeraldPrimary else AmberPrimary
    val accentBg = if (receipt.daThuTien) EmeraldLight else AmberLight
    val selectedPrinterName = pairedPrinters.firstOrNull { it.address == selectedMac }?.name

    Dialog(
        onDismissRequest = { if (!isPrinting && !isExportingPdf) onDismissRequest() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = 520.dp)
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
                            text = if (receipt.daThuTien) "PHIẾU IN • ĐÃ THU TIỀN" else "XEM & IN PHIẾU TẠM TÍNH",
                            fontSize = (14.5 * fontScale).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        enabled = !isPrinting && !isExportingPdf,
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
                    // 1. BẢN XEM TRƯỚC HÓA ĐƠN (PREVIEW KHỔ K58)
                    ReceiptPaperPreviewCard(
                        receipt = receipt,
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

                    // 2. KẾT NỐI MÁY IN NHIỆT POS 58 (CÓ THỂ THU GỌN)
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
                                        text = if (selectedPrinterName != null) "POS 58: $selectedPrinterName" else "Kết nối máy in nhiệt POS 58",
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

                                    // Kiểu in POS 58
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        PrintMode.entries.forEach { mode ->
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
                                                    .clickable { selectedPrintMode = mode }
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

                                    // Log truyền Bluetooth chỉ hiển thị ngoài chế độ Production
                                    if (!AppConfig.IS_PRODUCTION_MODE && debugLogs.isNotEmpty()) {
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
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Thanh nút thao tác ghim cố định ở chân Dialog
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { handleShareImage() },
                            enabled = !isPrinting && !isExportingPdf && !isSharingImage,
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
                            onClick = { handlePrint(receipt) },
                            enabled = !isPrinting && !isExportingPdf && !isSharingImage,
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = EmeraldPrimary,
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
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "In POS 58",
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (supportsPdf) {
                            OutlinedButton(
                                onClick = { handleExportPdf() },
                                enabled = !isPrinting && !isExportingPdf && !isSharingImage,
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

                        if (!selectedMac.isNullOrBlank()) {
                            OutlinedButton(
                                onClick = { handleQuickTest() },
                                enabled = !isPrinting && !isExportingPdf && !isSharingImage,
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

                        OutlinedButton(
                            onClick = onDismissRequest,
                            enabled = !isPrinting && !isExportingPdf && !isSharingImage,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                            modifier = Modifier.weight(0.85f).height(40.dp)
                        ) {
                            Text(
                                text = "Đóng",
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

@Composable
private fun ReceiptPaperPreviewCard(
    receipt: ReceiptData,
    fontScale: Float
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Color(0xFFD1D5DB)),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Tên quán & địa chỉ
            Text(
                text = receipt.tenQuan.ifBlank { "QUẢN LÝ QUÁN POS" }.uppercase(),
                fontSize = (14.5 * fontScale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = PaperInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (receipt.diaChi.isNotBlank()) {
                Text(
                    text = receipt.diaChi,
                    fontSize = (11 * fontScale).sp,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (receipt.sdtHotline.isNotBlank()) {
                Text(
                    text = "Hotline: ${receipt.sdtHotline}",
                    fontSize = (11 * fontScale).sp,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                thickness = 1.dp,
                color = Color(0xFFD1D5DB)
            )

            // Tiêu đề phiếu & dấu ĐÃ THU / TẠM TÍNH
            Text(
                text = receipt.tieuDe.uppercase(),
                fontSize = (14 * fontScale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = PaperInk,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Box(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (receipt.daThuTien) EmeraldLight else AmberLight,
                    border = BorderStroke(
                        1.4.dp,
                        if (receipt.daThuTien) EmeraldPrimary else AmberPrimary
                    )
                ) {
                    Text(
                        text = if (receipt.daThuTien) "✓ ĐÃ THU TIỀN" else "TẠM TÍNH • CHƯA THU",
                        fontSize = (11.5 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (receipt.daThuTien) EmeraldPrimary else AmberPrimary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            if (receipt.ngayIn.isNotBlank()) {
                Text(
                    text = receipt.ngayIn,
                    fontSize = (11 * fontScale).sp,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(2.dp))

            // Thông tin bàn / khách / thu ngân
            if (receipt.tenSan.isNotBlank()) {
                ReceiptPreviewMetaRow("Vị trí:", receipt.tenSan, fontScale, boldValue = true)
            }
            if (receipt.tenKhach.isNotBlank()) {
                val khach = receipt.tenKhach + if (receipt.sdtKhach.isNotBlank()) " (${receipt.sdtKhach})" else ""
                ReceiptPreviewMetaRow("Khách:", khach, fontScale)
            }
            if (receipt.thuNgan.isNotBlank()) {
                ReceiptPreviewMetaRow("Thu ngân:", receipt.thuNgan, fontScale)
            }
            if (receipt.thoiLuongChoi.isNotBlank()) {
                ReceiptPreviewMetaRow("Thời lượng:", receipt.thoiLuongChoi, fontScale)
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                thickness = 1.dp,
                color = Color(0xFFE5E7EB)
            )

            // Header bảng món
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "MÓN / DỊCH VỤ",
                    fontSize = (11 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperMuted,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "SL",
                    fontSize = (11 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(34.dp)
                )
                Text(
                    text = "T.TIỀN",
                    fontSize = (11 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperMuted,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(86.dp)
                )
            }

            HorizontalDivider(thickness = 0.8.dp, color = Color(0xFFE5E7EB))

            if (receipt.items.isEmpty()) {
                Text(
                    text = "(Không có món kèm theo)",
                    fontSize = (11.5 * fontScale).sp,
                    color = PaperMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    receipt.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.tenFood,
                                    fontSize = (12 * fontScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PaperInk
                                )
                                if (item.donGia > 0L) {
                                    Text(
                                        text = "${formatMoney(item.donGia)} đ",
                                        fontSize = (10.5 * fontScale).sp,
                                        color = PaperMuted
                                    )
                                }
                            }
                            Text(
                                text = "${item.soLuong}",
                                fontSize = (12 * fontScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = PaperInk,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.width(34.dp)
                            )
                            Text(
                                text = formatMoney(item.thanhTien),
                                fontSize = (12 * fontScale).sp,
                                fontWeight = FontWeight.Bold,
                                color = PaperInk,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(86.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 4.dp),
                thickness = 1.dp,
                color = Color(0xFFD1D5DB)
            )

            // Tổng hợp tiền
            if (receipt.tienGio > 0L) {
                ReceiptPreviewMetaRow("Tiền giờ:", "${formatMoney(receipt.tienGio)} đ", fontScale)
            }
            if (receipt.giamGia > 0L) {
                val kmLabel = if (receipt.tenKhuyenMai.isNotBlank()) "Khuyến mãi (${receipt.tenKhuyenMai}):" else "Khuyến mãi:"
                ReceiptPreviewMetaRow(kmLabel, "-${formatMoney(receipt.giamGia)} đ", fontScale, valueColor = AmberPrimary)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "TỔNG CỘNG:",
                    fontSize = (14 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PaperInk
                )
                Text(
                    text = "${formatMoney(receipt.tongCong)} đ",
                    fontSize = (15.5 * fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (receipt.daThuTien) EmeraldPrimary else Color(0xFFDC2626)
                )
            }

            if (receipt.daTamThu > 0L && !receipt.daThuTien) {
                ReceiptPreviewMetaRow("Đã tạm thu:", "-${formatMoney(receipt.daTamThu)} đ", fontScale, valueColor = EmeraldPrimary)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CÒN PHẢI THU:",
                        fontSize = (13.5 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PaperInk
                    )
                    Text(
                        text = "${formatMoney(receipt.conPhaiThu)} đ",
                        fontSize = (14.5 * fontScale).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFDC2626)
                    )
                }
            }

            if (receipt.daThuTien) {
                ReceiptPreviewMetaRow(
                    label = "Trạng thái:",
                    value = "ĐÃ THU TIỀN (${receipt.hinhThucThanhToan})",
                    fontScale = fontScale,
                    boldValue = true,
                    valueColor = EmeraldPrimary
                )
            } else if (receipt.hinhThucThanhToan.isNotBlank()) {
                ReceiptPreviewMetaRow("Hình thức dự kiến:", receipt.hinhThucThanhToan, fontScale)
            }

            if (receipt.loiChao.isNotBlank() || receipt.ghiChu.isNotBlank()) {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 4.dp),
                    thickness = 0.8.dp,
                    color = Color(0xFFE5E7EB)
                )
                if (receipt.ghiChu.isNotBlank()) {
                    Text(
                        text = receipt.ghiChu,
                        fontSize = (11 * fontScale).sp,
                        color = PaperMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (receipt.loiChao.isNotBlank()) {
                    Text(
                        text = receipt.loiChao,
                        fontSize = (11.5 * fontScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PaperInk,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ReceiptPreviewMetaRow(
    label: String,
    value: String,
    fontScale: Float,
    boldValue: Boolean = false,
    valueColor: Color = PaperInk
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = (11.5 * fontScale).sp,
            color = PaperMuted
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            fontSize = (12 * fontScale).sp,
            fontWeight = if (boldValue) FontWeight.Bold else FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
