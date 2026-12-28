package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.printer.BluetoothPrinter
import com.kitsoft.quanlysan.printer.ClientPrintTarget
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PosPrinterService
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptData
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hộp thoại hỏi quyền Bluetooth, quét danh sách máy in nhiệt ở gần, kết nối và ghi nhớ mặc định cho các lần in sau.
 * - Khi `pendingReceipt != null`: chọn máy in -> lưu làm mặc định -> kết nối & in ngay hóa đơn đó.
 * - Khi `pendingReceipt == null` (mở từ Cài đặt): chọn máy in mặc định hoặc bấm In thử kiểm tra đầu in.
 */
@Composable
fun DialogChonMayInBluetooth(
    paperFormat: InvoicePaperFormat = ShopPreferences.invoicePaperFormat,
    pendingReceipt: ReceiptData? = null,
    copies: Int = 1,
    initialErrorMessage: String? = null,
    onDismiss: () -> Unit,
    onPrinterSelected: (BluetoothPrinter) -> Unit = {},
    onPrintCompleted: (String) -> Unit = {}
) {
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(320.dp)
    val supportsSystemPdf = remember { PosPrinterService.supportsSystemPdfPrint() }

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

    var hasPermission by remember { mutableStateOf(PosPrinterService.hasBluetoothPermission()) }
    var isBtEnabled by remember { mutableStateOf(PosPrinterService.isBluetoothEnabled()) }
    var printers by remember { mutableStateOf<List<BluetoothPrinter>>(emptyList()) }
    var selectedAddr by remember { mutableStateOf(PosPrinterService.getLastConnectedPrinterAddress().orEmpty()) }
    var selectedPrintMode by remember { mutableStateOf(ShopPreferences.thermalPrintMode) }
    var isScanning by remember { mutableStateOf(true) }
    var isPrinting by remember { mutableStateOf(false) }
    var statusBanner by remember(initialErrorMessage) {
        mutableStateOf<Pair<Boolean, String>?>(
            initialErrorMessage?.takeIf { it.isNotBlank() }?.let { false to it }
        )
    }

    suspend fun refreshBluetoothSnapshot() {
        val perm = PosPrinterService.hasBluetoothPermission()
        val btOn = PosPrinterService.isBluetoothEnabled()
        val list = withContext(Dispatchers.Default) { PosPrinterService.getPairedPrinters() }
        val saved = PosPrinterService.getLastConnectedPrinterAddress().orEmpty()
        hasPermission = perm
        isBtEnabled = btOn
        printers = list
        if (selectedAddr.isBlank() || list.none { it.address == selectedAddr }) {
            selectedAddr = when {
                saved.isNotBlank() && list.any { it.address == saved } -> saved
                list.isNotEmpty() -> list.first().address
                else -> saved
            }
        }
    }

    // Tự động hỏi quyền Bluetooth / nhắc bật Bluetooth và quét liên tục danh sách thiết bị ở gần khi chọn chế độ Bluetooth cục bộ
    LaunchedEffect(useRemoteHostPrint) {
        if (useRemoteHostPrint) {
            isScanning = false
            return@LaunchedEffect
        }
        PosPrinterService.requestBluetoothPermission()
        var ticks = 0
        while (true) {
            if (!isPrinting) {
                refreshBluetoothSnapshot()
                isScanning = hasPermission && isBtEnabled && ticks < 14
            }
            delay(900L)
            ticks++
        }
    }

    fun triggerRescan() {
        statusBanner = null
        isScanning = true
        PosPrinterService.requestBluetoothPermission()
        scope.launch {
            delay(250L)
            refreshBluetoothSnapshot()
        }
    }

    fun connectAndPrintOrSave(targetAddr: String = selectedAddr, testOnly: Boolean = false) {
        if (useRemoteHostPrint) {
            ShopPreferences.saveClientPrintTarget(ClientPrintTarget.HOST_SERVER, markChosen = true)
            if (pendingReceipt != null && !pendingReceipt.daThuTien && pendingReceipt.idBan > 0L) {
                isPrinting = true
                statusBanner = null
                scope.launch {
                    val res = PosLanClient.sendTinhTienCommandToHost(pendingReceipt.idBan)
                    isPrinting = false
                    res.onSuccess { msg ->
                        onPrintCompleted(msg)
                        onDismiss()
                    }.onFailure { err ->
                        statusBanner = false to (err.message ?: "Không gửi được lệnh Tính tiền về Máy chủ!")
                    }
                }
            } else {
                onPrintCompleted("Đã lưu chế độ để Máy chủ tự in khi nhận lệnh Tính tiền / Thu tiền!")
                onDismiss()
            }
            return
        }

        if (isClientMode) {
            ShopPreferences.saveClientPrintTarget(ClientPrintTarget.LOCAL_BLUETOOTH, markChosen = true)
        }
        val addr = targetAddr.trim()
        if (addr.isEmpty()) {
            statusBanner = false to "Vui lòng chạm chọn 1 máy in Bluetooth trong danh sách bên dưới!"
            return
        }
        val chosenPrinter = printers.firstOrNull { it.address == addr }
            ?: BluetoothPrinter(name = "Máy in Bluetooth", address = addr, isConnected = true)

        ShopPreferences.saveThermalPrintMode(selectedPrintMode)

        if (pendingReceipt == null && !testOnly) {
            PosPrinterService.saveLastConnectedPrinterAddress(addr)
            onPrinterSelected(chosenPrinter)
            onDismiss()
            return
        }

        isPrinting = true
        statusBanner = null
        scope.launch {
            val res = if (testOnly || pendingReceipt == null) {
                PosPrinterService.printQuickTest(
                    deviceAddress = addr,
                    printMode = selectedPrintMode,
                    paperFormat = paperFormat
                )
            } else {
                val safeCopies = copies.coerceIn(1, 10)
                val tagged = pendingReceipt.copy(
                    paperFormatCode = paperFormat.code,
                    isTabularInvoiceLayout = pendingReceipt.isTabularInvoiceLayout ||
                        com.kitsoft.quanlysan.config.ShopPreferences.isTabularLayoutPreferred()
                )
                PosPrinterService.printReceipt(
                    deviceAddress = addr,
                    receipt = tagged,
                    printMode = selectedPrintMode,
                    copies = safeCopies
                )
            }
            isPrinting = false
            res.onSuccess {
                PosPrinterService.saveLastConnectedPrinterAddress(addr)
                onPrinterSelected(chosenPrinter)
                if (testOnly && pendingReceipt == null) {
                    statusBanner = true to "Đã in thử thành công & ghi nhớ '${chosenPrinter.name}' làm mặc định!"
                } else {
                    val copyLabel = if (copies > 1) " ($copies phiếu)" else ""
                    onPrintCompleted("Đã kết nối '${chosenPrinter.name}' & in ${paperFormat.badgeLabel}$copyLabel!")
                    onDismiss()
                }
            }.onFailure { err ->
                statusBanner = false to (err.message ?: "Không kết nối được máy in Bluetooth. Hãy kiểm tra nguồn máy in!")
            }
        }
    }

    fun fallbackSystemPrint() {
        val rec = pendingReceipt ?: return
        onDismiss()
        scope.launch {
            PosPrinterService.printOrExportPdf(
                rec.copy(paperFormatCode = paperFormat.code),
                copies = copies.coerceIn(1, 10)
            )
        }
    }

    Dialog(
        onDismissRequest = { if (!isPrinting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = maxDialogHeight)
                .dismissKeyboardOnUnhandledTap(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.BluetoothSearching,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isClientMode) "Chọn nơi in trên Máy con" else "Chọn máy in Bluetooth (${paperFormat.shortLabel})",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Chọn 1 lần sẽ tự nhớ mặc định cho các lần in sau",
                                fontSize = 11.5.sp,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = { if (!isPrinting) onDismiss() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Nội dung cuộn dọc
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    statusBanner?.let { (ok, msg) ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ok) PosColors.EmeraldBg else PosColors.RoseBg,
                            border = BorderStroke(1.dp, if (ok) PosColors.Emerald.copy(alpha = 0.45f) else PosColors.Rose.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (ok) PosColors.EmeraldDark else PosColors.Rose,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = msg,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (ok) PosColors.EmeraldDark else PosColors.Rose
                                )
                            }
                        }
                    }

                    if (isClientMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ClientPrintTarget.entries.forEach { target ->
                                val isSel = clientPrintTarget == target
                                Surface(
                                    onClick = {
                                        clientPrintTarget = target
                                        ShopPreferences.saveClientPrintTarget(target, markChosen = true)
                                        statusBanner = null
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    border = BorderStroke(
                                        width = if (isSel) 1.4.dp else 1.dp,
                                        color = if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = target.shortLabel,
                                            fontSize = 12.sp,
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
                    }

                    if (useRemoteHostPrint) {
                        val hostLabel = AppConfig.mayQuayName.ifBlank { AppConfig.mayQuayHost }
                        Surface(
                            shape = RoundedCornerShape(11.dp),
                            color = PosColors.EmeraldBg.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = "🖥️ Đang chọn in qua Máy chủ: $hostLabel",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark
                                )
                                Text(
                                    text = "Lựa chọn này được tự động ghi nhớ cho các lần in sau. Nếu máy con có kết nối máy in Bluetooth riêng, chọn '📱 In Bluetooth máy này' ở trên.",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextSecondary
                                )
                            }
                        }
                    } else if (!hasPermission) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PosColors.RoseBg.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "🔒 Cần cấp quyền Bluetooth để tìm máy in",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Rose
                                )
                                Text(
                                    text = "Bấm \"Cấp quyền\" (hoặc mở Cài đặt ứng dụng -> bật Bluetooth) để kết nối máy in nhiệt.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = { PosPrinterService.requestBluetoothPermission() },
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                                        shape = RoundedCornerShape(9.dp),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Text("Cấp quyền", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                    OutlinedButton(
                                        onClick = { PosPrinterService.openAppSettings() },
                                        shape = RoundedCornerShape(9.dp),
                                        modifier = Modifier.height(38.dp)
                                    ) {
                                        Text("Mở Cài đặt", fontSize = 12.5.sp, maxLines = 1, softWrap = false)
                                    }
                                }
                            }
                        }
                    } else if (!isBtEnabled) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = PosColors.Amber.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "📡 Bluetooth đang tắt",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFB45309)
                                    )
                                    Text(
                                        text = "Vui lòng bật Bluetooth để tìm máy in POS ở gần.",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary
                                    )
                                }
                                Button(
                                    onClick = { PosPrinterService.openBluetoothSettings() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
                                    shape = RoundedCornerShape(9.dp),
                                    modifier = Modifier.height(38.dp)
                                ) {
                                    Text("Bật Bluetooth", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    } else {
                        // Tiêu đề danh sách thiết bị đang quét
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                if (isScanning) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp
                                    )
                                }
                                Text(
                                    text = if (isScanning) "Đang quét máy in ở gần (${printers.size})..."
                                    else "Thiết bị Bluetooth tìm thấy (${printers.size})",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = { triggerRescan() },
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Quét lại", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }

                        if (printers.isEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (isScanning) "⏳ Đang dò sóng máy in Bluetooth xung quanh..."
                                        else "Chưa tìm thấy máy in nhiệt Bluetooth nào.",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Hãy bật nguồn máy in POS (đèn xanh/đỏ sáng), đặt gần điện thoại và bấm \"Quét lại\".",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary
                                    )
                                }
                            }
                        } else {
                            val savedDefault = PosPrinterService.getLastConnectedPrinterAddress()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                printers.forEach { printer ->
                                    val isSelected = selectedAddr == printer.address
                                    val isDefault = printer.address == savedDefault
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) PosColors.EmeraldBg.copy(alpha = 0.7f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !isPrinting) {
                                                selectedAddr = printer.address
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { if (!isPrinting) selectedAddr = printer.address },
                                                colors = RadioButtonDefaults.colors(selectedColor = PosColors.Emerald),
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = printer.name,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "ID: ${printer.address.takeLast(12)}",
                                                    fontSize = 11.sp,
                                                    color = PosColors.TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (isDefault) {
                                                StatusPill(
                                                    text = "Mặc định",
                                                    color = PosColors.Emerald,
                                                    filled = true,
                                                    fontSize = 10f
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Chế độ bảng mã in nhiệt
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(PrintMode.TEXT_NO_ACCENTS, PrintMode.TEXT_WITH_ACCENTS).forEach { pm ->
                                FilterPill(
                                    label = pm.shortLabel,
                                    selected = selectedPrintMode == pm,
                                    onClick = {
                                        selectedPrintMode = pm
                                        ShopPreferences.saveThermalPrintMode(pm)
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer nút hành động
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (pendingReceipt == null && !useRemoteHostPrint) {
                            OutlinedButton(
                                onClick = { connectAndPrintOrSave(selectedAddr, testOnly = true) },
                                enabled = !isPrinting && selectedAddr.isNotBlank() && hasPermission && isBtEnabled,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Text(
                                    text = if (isPrinting) "Đang in..." else "🖨️ In thử",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else if (pendingReceipt != null && supportsSystemPdf && !useRemoteHostPrint) {
                            OutlinedButton(
                                onClick = { fallbackSystemPrint() },
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(0.95f).height(44.dp)
                            ) {
                                Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "AirPrint / PDF",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDismiss,
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(0.85f).height(44.dp)
                            ) {
                                Text("Đóng", maxLines = 1, softWrap = false)
                            }
                        }

                        Button(
                            onClick = { connectAndPrintOrSave(selectedAddr, testOnly = false) },
                            enabled = !isPrinting && (useRemoteHostPrint || (selectedAddr.isNotBlank() && hasPermission && isBtEnabled)),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.35f).height(44.dp)
                        ) {
                            if (isPrinting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(17.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Đang gửi in...", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            } else {
                                Icon(Icons.Default.Print, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = when {
                                        useRemoteHostPrint && pendingReceipt != null -> "In trên Máy chủ"
                                        pendingReceipt != null -> "Kết nối & In ngay"
                                        else -> "Lưu mặc định"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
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
