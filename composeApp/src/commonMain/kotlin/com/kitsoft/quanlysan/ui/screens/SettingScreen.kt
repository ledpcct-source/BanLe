package com.kitsoft.quanlysan.ui.screens

import kotlinx.coroutines.IO
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.config.TinhNang
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.ServerConfigSync
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.data.local.SqliteBackupManager
import com.kitsoft.quanlysan.data.local.SqliteDbStats
import com.kitsoft.quanlysan.getPlatform
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.printer.BluetoothPrinter
import com.kitsoft.quanlysan.printer.ClientPrintTarget
import com.kitsoft.quanlysan.printer.InvoicePaperFormat
import com.kitsoft.quanlysan.printer.PosPrinterService
import com.kitsoft.quanlysan.printer.PrintMode
import com.kitsoft.quanlysan.printer.ReceiptTemplateStyle
import com.kitsoft.quanlysan.theme.*
import com.kitsoft.quanlysan.theme.DisplayMode
import com.kitsoft.quanlysan.ui.components.AppUpdateManagementContent
import com.kitsoft.quanlysan.ui.components.BackupDialogTab
import com.kitsoft.quanlysan.ui.components.BackupSyncDialog
import com.kitsoft.quanlysan.ui.components.CheDoVanHanhSettingsSection
import com.kitsoft.quanlysan.ui.components.ConnectionLoadingDialog
import com.kitsoft.quanlysan.ui.components.DialogChonMayInBluetooth
import com.kitsoft.quanlysan.ui.components.LanHostQrDialog
import com.kitsoft.quanlysan.ui.components.LicenseManagementSection
import com.kitsoft.quanlysan.ui.components.MayQuayConnectFields
import com.kitsoft.quanlysan.ui.components.ServerConfigDialog
import com.kitsoft.quanlysan.ui.components.SystemLogViewerDialog
import com.kitsoft.quanlysan.ui.components.UpgradeModelAndKhoQuickCard
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.update.AppUpdateService
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.LogFilePlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * 5 nhóm Cài đặt được gom gọn, phân tầng rõ ràng theo chuẩn Android Material Design Settings.
 */
enum class SettingGroupTab(
    val title: String,
    val shortTitle: String,
    val icon: String,
    val subtitle: String,
    val categoryHeader: String
) {
    CUA_HANG(
        title = "Cửa hàng & Máy in",
        shortTitle = "Cửa hàng",
        icon = "🏢",
        subtitle = "Tên quán, khổ giấy (A4/A5/POS 80/58) & máy in",
        categoryHeader = "QUÁN & GIAO DIỆN"
    ),
    VAN_HANH(
        title = "Vận hành & Sơ đồ",
        shortTitle = "Vận hành",
        icon = "⚙️",
        subtitle = "Chế độ bán, tính năng & sơ đồ bàn",
        categoryHeader = "QUÁN & GIAO DIỆN"
    ),
    GIAO_DIEN(
        title = "Giao diện & Hiển thị",
        shortTitle = "Giao diện & Menu",
        icon = "🎨",
        subtitle = "Menu bên trái (ẩn/hiện, đặt nhãn), bảng màu & cỡ chữ",
        categoryHeader = "QUÁN & GIAO DIỆN"
    ),
    KET_NOI_DU_LIEU(
        title = "Chọn Máy chủ & Sao lưu",
        shortTitle = "Máy chủ & Sao lưu",
        icon = "📡",
        subtitle = "Máy quầy LAN, đồng bộ & sao lưu dữ liệu",
        categoryHeader = "DỮ LIỆU & HỆ THỐNG"
    ),
    HE_THONG(
        title = "Tài khoản & Hệ thống",
        shortTitle = "Tài khoản",
        icon = "👤",
        subtitle = "Tài khoản, thiết bị & cập nhật",
        categoryHeader = "DỮ LIỆU & HỆ THỐNG"
    )
}

@Composable
fun SettingScreen(
    repository: SanRepository? = null,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val isDesktopTwoCol = !windowInfo.isPhone && windowInfo.widthDp >= 900.dp

    var selectedTab by remember { mutableStateOf(SettingGroupTab.CUA_HANG) }
    val isChiBanHangMode = OperatingMode.isSingleOrderMode

    var showServerDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupInitialTab by remember { mutableStateOf(BackupDialogTab.LOCAL_FILE) }
    var sqliteStats by remember { mutableStateOf(SqliteDbStats()) }
    var selectedBusinessModel by remember { mutableStateOf(AppConfig.businessModel) }
    var showSampleDataSection by remember { mutableStateOf(false) }

    // Nhóm 1: Thông tin quán & Máy in
    var shopNameInput by remember { mutableStateOf(ShopPreferences.shopName) }
    var shopAddressInput by remember { mutableStateOf(ShopPreferences.shopAddress) }
    var shopHotlineInput by remember { mutableStateOf(ShopPreferences.shopHotline) }
    var wifiNameInput by remember { mutableStateOf(ShopPreferences.wifiName) }
    var wifiPassInput by remember { mutableStateOf(ShopPreferences.wifiPass) }
    var greetingInput by remember { mutableStateOf(ShopPreferences.greeting) }
    var usePrinterInput by remember { mutableStateOf(ShopPreferences.usePrinter) }

    // Nhóm 2: Bố cục & Vị trí
    var selectedColumns by remember { mutableStateOf(ThemePreferences.gridColumns) }
    var selectedTableLayoutMode by remember { mutableStateOf(ThemePreferences.tableLayoutMode) }
    var selectedUnitTitle by remember { mutableStateOf(ThemePreferences.tenDonVi) }
    var selectedUnitLower by remember { mutableStateOf(ThemePreferences.tenDonViThuong) }

    // Nhóm 4: Máy chủ & Máy quầy
    var currentServerType by remember { mutableStateOf(AppConfig.serverType) }
    var lanProtocolInput by remember { mutableStateOf(AppConfig.lanProtocol) }
    var lanHostInput by remember { mutableStateOf(AppConfig.lanHost) }
    var lanPortInput by remember { mutableStateOf(if (AppConfig.lanPort > 0) AppConfig.lanPort.toString() else "") }
    var mayQuayHostInput by remember { mutableStateOf(AppConfig.mayQuayHost) }
    var mayQuayPortInput by remember { mutableStateOf(AppConfig.mayQuayPort.toString()) }
    var mayQuayPinInput by remember { mutableStateOf(AppConfig.mayQuayPin) }
    var mayQuayNameInput by remember { mutableStateOf(AppConfig.mayQuayName) }

    var hostEnabledInput by remember { mutableStateOf(LanServerConfig.enabled) }
    var hostPortInput by remember { mutableStateOf(LanServerConfig.port.toString()) }
    var hostPinInput by remember { mutableStateOf(LanServerConfig.pin) }
    var hostNameInput by remember { mutableStateOf(LanServerConfig.serverName) }
    var showHostQrDialog by remember { mutableStateOf(false) }

    var maQuanInput by remember { mutableStateOf(AppConfig.maQuan) }
    var firebaseUrlInput by remember { mutableStateOf(AppConfig.firebaseUrl) }
    var isDebugModeInput by remember { mutableStateOf(AppConfig.isDebugMode) }
    var showLogViewerDialog by remember { mutableStateOf(false) }
    var isSavingConnection by remember { mutableStateOf(false) }
    var savingConnectionMsg by remember { mutableStateOf("") }
    var connectionSaveError by remember { mutableStateOf<String?>(null) }

    val recentDiagnosticLogs by AppDiagnosticLogger.recentLogsFlow.collectAsState()
    val isModeSwitching by ServerConfigSync.isSwitchingFlow.collectAsState()
    val licStatus by LicenseManager.statusFlow.collectAsState()
    val canSelectProServer = licStatus.canSelectServer

    LaunchedEffect(canSelectProServer) {
        if (!canSelectProServer) {
            currentServerType = ServerType.SQLITE_LOCAL
            hostEnabledInput = false
        }
    }

    LaunchedEffect(currentServerType, showBackupDialog) {
        sqliteStats = LocalSqliteService.getDatabaseStats()
    }

    fun saveShopAndPrinter() {
        ShopPreferences.save(
            name = shopNameInput,
            address = shopAddressInput,
            hotline = shopHotlineInput,
            wifi = wifiNameInput,
            pass = wifiPassInput,
            greet = greetingInput,
            printerEnabled = usePrinterInput
        )
        onShowFlash(
            "ĐÃ LƯU THÔNG TIN QUÁN",
            if (usePrinterInput) "Thông tin quán & cấu hình phiếu in đã được cập nhật!"
            else "Thông tin quán đã được cập nhật (không dùng máy in)!"
        )
    }

    @Composable
    fun GroupHeaderCard(tab: SettingGroupTab) {
        PosCard(
            borderWidth = 0.dp,
            elevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(tab.icon, fontSize = 20.sp)
                }
                Text(
                    text = tab.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                val badgeText = when (tab) {
                    SettingGroupTab.CUA_HANG -> if (usePrinterInput) "Có máy in" else "Chốt trực tiếp"
                    SettingGroupTab.VAN_HANH -> OperatingMode.cheDo.shortTitle
                    SettingGroupTab.GIAO_DIEN -> ThemePreferences.currentPreset.displayName
                    SettingGroupTab.KET_NOI_DU_LIEU -> currentServerType.shortLabel
                    SettingGroupTab.HE_THONG -> licStatus.effectivePlan.shortTitle
                }
                StatusPill(
                    text = badgeText,
                    color = MaterialTheme.colorScheme.primary,
                    filled = false
                )
            }
        }
    }

    @Composable
    fun SettingsContentSections() {
        GroupHeaderCard(selectedTab)

        when (selectedTab) {
            // =================================================================
            // NHÓM 1: CỬA HÀNG & MÁY IN HÓA ĐƠN
            // =================================================================
            SettingGroupTab.CUA_HANG -> {
                SectionCard(
                    title = "Thông tin cơ sở kinh doanh",
                    icon = "🏢"
                ) {
                    OutlinedTextField(
                        value = shopNameInput,
                        onValueChange = { shopNameInput = it },
                        label = { Text("Tên quán / Cơ sở kinh doanh") },
                        leadingIcon = { Icon(Icons.Default.Storefront, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (windowInfo.isPhone) {
                        OutlinedTextField(
                            value = shopHotlineInput,
                            onValueChange = { shopHotlineInput = it },
                            label = { Text("Số điện thoại / Hotline") },
                            leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = shopAddressInput,
                            onValueChange = { shopAddressInput = it },
                            label = { Text("Địa chỉ in trên hóa đơn") },
                            leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = shopHotlineInput,
                                onValueChange = { shopHotlineInput = it },
                                label = { Text("Hotline") },
                                leadingIcon = { Icon(Icons.Default.Phone, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = shopAddressInput,
                                onValueChange = { shopAddressInput = it },
                                label = { Text("Địa chỉ") },
                                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                    }

                    var showSettingLogoDialog by remember { mutableStateOf(false) }
                    OutlinedButton(
                        onClick = { showSettingLogoDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (ShopPreferences.shopLogoPath.isNotBlank()) "Đổi / Xoay & Cắt Logo hóa đơn" else "Chọn mẫu / Chèn Logo hóa đơn",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    if (showSettingLogoDialog) {
                        com.kitsoft.quanlysan.ui.components.LogoEditorAndPresetDialog(
                            currentLogoPath = ShopPreferences.shopLogoPath,
                            storeNamePreview = shopNameInput,
                            onDismiss = { showSettingLogoDialog = false },
                            onLogoSaved = { savedPath ->
                                showSettingLogoDialog = false
                                ShopPreferences.updateShopLogoPath(savedPath)
                                onShowFlash("ĐÃ CẬP NHẬT LOGO", "Logo mới đã được áp dụng cho Hóa đơn.")
                            },
                            onLogoRemoved = {
                                ShopPreferences.updateShopLogoPath("")
                                onShowFlash("ĐÃ GỠ LOGO", "Đã xóa Logo khỏi Hóa đơn.")
                            }
                        )
                    }

                    Button(
                        onClick = { saveShopAndPrinter() },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Lưu thông tin cửa hàng", fontWeight = FontWeight.Bold)
                    }
                }

                SectionCard(
                    title = "Khổ hóa đơn & Máy in",
                    icon = "🖨️",
                    trailingContent = {
                        StatusPill(
                            text = ShopPreferences.invoicePaperFormat.badgeLabel,
                            color = if (usePrinterInput) PosColors.Emerald else PosColors.Slate
                        )
                    }
                ) {
                    var selectedPaperFmt by remember { mutableStateOf(ShopPreferences.invoicePaperFormat) }
                    var selectedTemplateStyle by remember { mutableStateOf(ShopPreferences.receiptTemplateStyle) }
                    var selectedThermalMode by remember { mutableStateOf(ShopPreferences.thermalPrintMode) }
                    var selectedClientTarget by remember { mutableStateOf(ShopPreferences.clientPrintTarget) }
                    val isClientModeInSettings = AppConfig.serverType == ServerType.MAY_QUAY
                    var pairedPrinters by remember { mutableStateOf<List<BluetoothPrinter>>(emptyList()) }
                    var selectedPrinterAddr by remember { mutableStateOf(PosPrinterService.getLastConnectedPrinterAddress().orEmpty()) }
                    var isTestingPrinter by remember { mutableStateOf(false) }
                    var showBtPickerInSettings by remember { mutableStateOf(false) }

                    fun refreshPrintersAsync(requestPerm: Boolean = false) {
                        if (requestPerm && !LanHostPlatform.canHostServer) {
                            PosPrinterService.requestBluetoothPermission()
                        }
                        coroutineScope.launch {
                            if (requestPerm && !LanHostPlatform.canHostServer) {
                                kotlinx.coroutines.delay(500L)
                            }
                            val list = withContext(Dispatchers.IO) { PosPrinterService.getPairedPrinters() }
                            pairedPrinters = list
                            val last = PosPrinterService.getLastConnectedPrinterAddress()
                            if (!last.isNullOrBlank()) {
                                selectedPrinterAddr = last
                            } else if (selectedPrinterAddr.isBlank() && list.isNotEmpty()) {
                                selectedPrinterAddr = list.first().address
                            }
                        }
                    }

                    LaunchedEffect(selectedPaperFmt, usePrinterInput) {
                        if (usePrinterInput && selectedPaperFmt.isThermalRoll) {
                            refreshPrintersAsync()
                        }
                    }

                    Text(
                        text = "Khổ hóa đơn mặc định khi Tính Tiền:",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        InvoicePaperFormat.entries.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                pair.forEach { fmt ->
                                    val isSelected = selectedPaperFmt == fmt
                                    Surface(
                                        onClick = {
                                            selectedPaperFmt = fmt
                                            ShopPreferences.saveInvoicePaperFormat(fmt, markChosenOnce = true)
                                            onShowFlash(
                                                "ĐÃ CHỌN ${fmt.badgeLabel.uppercase()}",
                                                "Từ nay khi Tính Tiền sẽ mặc định in theo ${fmt.fullTitle}"
                                            )
                                        },
                                        shape = RoundedCornerShape(11.dp),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                        border = BorderStroke(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = fmt.badgeLabel,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                                    else MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = fmt.subtitle,
                                                fontSize = 11.sp,
                                                color = PosColors.TextSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text(
                        text = "Mẫu bố cục phiếu in (Mẫu POS / Mẫu Hóa đơn):",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReceiptTemplateStyle.entries.forEach { tpl ->
                            val isTplSelected = selectedTemplateStyle == tpl
                            Surface(
                                onClick = {
                                    selectedTemplateStyle = tpl
                                    ShopPreferences.saveReceiptTemplateStyle(tpl)
                                    onShowFlash(
                                        "ĐÃ CHỌN ${tpl.shortLabel.uppercase()}",
                                        tpl.subtitle
                                    )
                                },
                                shape = RoundedCornerShape(11.dp),
                                color = if (isTplSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                border = BorderStroke(
                                    width = if (isTplSelected) 1.5.dp else 1.dp,
                                    color = if (isTplSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = if (tpl == ReceiptTemplateStyle.POS_BILL) "🧾 Mẫu POS" else "📄 Mẫu Hóa đơn",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isTplSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (isTplSelected) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = tpl.subtitle,
                                        fontSize = 11.sp,
                                        color = PosColors.TextSecondary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    // Cấu hình số lượng phiếu in tự động sau khi bấm Tính tiền và Thu tiền (0 = Không in)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Số lượng phiếu in tự động (đặt 0 = Không in):",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            @Composable
                            fun CopyStepperSettingRow(
                                title: String,
                                copies: Int,
                                onChange: (Int) -> Unit
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            onClick = { if (copies > 0) onChange(copies - 1) },
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("−", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (copies > 0) PosColors.Emerald.copy(alpha = 0.14f)
                                            else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (copies > 0) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier.widthIn(min = 86.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = if (copies <= 0) "0 (Không in)" else "$copies phiếu",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = if (copies > 0) PosColors.EmeraldDark else PosColors.TextSecondary,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                        Surface(
                                            onClick = { if (copies < 5) onChange(copies + 1) },
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Text("+", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                                            }
                                        }
                                    }
                                }
                            }

                            CopyStepperSettingRow(
                                title = "🧾 Khi bấm Tính tiền",
                                copies = ShopPreferences.printCopiesTinhTien,
                                onChange = { next ->
                                    ShopPreferences.savePrintCopiesTinhTien(next)
                                    onShowFlash(
                                        "PHIẾU IN KHI TÍNH TIỀN",
                                        if (next <= 0) "Đã đặt 0 phiếu — bấm Tính tiền sẽ không tự động in."
                                        else "Bấm Tính tiền sẽ in $next phiếu tạm tính."
                                    )
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                            CopyStepperSettingRow(
                                title = "💵 Khi bấm Thu tiền",
                                copies = ShopPreferences.printCopiesThuTien,
                                onChange = { next ->
                                    ShopPreferences.savePrintCopiesThuTien(next)
                                    onShowFlash(
                                        "PHIẾU IN KHI THU TIỀN",
                                        if (next <= 0) "Đã đặt 0 phiếu — bấm Thu tiền sẽ không tự động in."
                                        else "Bấm Thu tiền sẽ in $next hóa đơn thanh toán."
                                    )
                                }
                            )
                        }
                    }

                    if (isClientModeInSettings) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Nơi in phiếu khi thao tác trên Máy con (đã ghi nhớ):",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ClientPrintTarget.entries.forEach { target ->
                                        val isSel = selectedClientTarget == target
                                        Surface(
                                            onClick = {
                                                selectedClientTarget = target
                                                ShopPreferences.saveClientPrintTarget(target, markChosen = true)
                                                onShowFlash("ĐÃ LƯU NƠI IN MẶC ĐỊNH", target.shortLabel)
                                                if (target == ClientPrintTarget.LOCAL_BLUETOOTH && selectedPaperFmt.isThermalRoll) {
                                                    refreshPrintersAsync(requestPerm = true)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.surface,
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
                                if (selectedClientTarget == ClientPrintTarget.HOST_SERVER) {
                                    val hostLabel = AppConfig.mayQuayName.ifBlank { AppConfig.mayQuayHost }
                                    Text(
                                        text = "Khi bấm Tính tiền / Thu tiền, lệnh được truyền về Máy chủ ($hostLabel) và Máy chủ sẽ tự in nếu số lượng phiếu cài đặt > 0.",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = selectedPaperFmt.isThermalRoll &&
                            (!isClientModeInSettings || selectedClientTarget == ClientPrintTarget.LOCAL_BLUETOOTH)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Thiết bị máy in nhiệt (${selectedPaperFmt.badgeLabel})",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!LanHostPlatform.canHostServer) {
                                            Button(
                                                onClick = { showBtPickerInSettings = true },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("Quét Bluetooth", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                            }
                                        } else {
                                            OutlinedButton(
                                                onClick = { refreshPrintersAsync(requestPerm = true) },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("Tải lại", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { PosPrinterService.openBluetoothSettings() },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("Cài đặt BT", fontSize = 11.5.sp, maxLines = 1, softWrap = false)
                                        }
                                    }
                                }

                                if (showBtPickerInSettings) {
                                    DialogChonMayInBluetooth(
                                        paperFormat = selectedPaperFmt,
                                        pendingReceipt = null,
                                        onDismiss = {
                                            showBtPickerInSettings = false
                                            refreshPrintersAsync()
                                        },
                                        onPrinterSelected = { p ->
                                            selectedPrinterAddr = p.address
                                            refreshPrintersAsync()
                                            onShowFlash("ĐÃ ĐẶT MÁY IN MẶC ĐỊNH", p.name)
                                        }
                                    )
                                }

                                if (pairedPrinters.isEmpty()) {
                                    Text(
                                        text = if (!LanHostPlatform.canHostServer)
                                            "Chưa chọn máy in Bluetooth mặc định. Bấm \"Quét Bluetooth\" (hoặc sẽ tự hỏi khi bấm In lần đầu)."
                                        else
                                            "Chưa chọn máy in ghép đôi (sẽ tự mở hộp thoại In hệ thống khi in).",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                } else {
                                    pairedPrinters.forEach { p ->
                                        val active = selectedPrinterAddr == p.address
                                        Surface(
                                            onClick = {
                                                selectedPrinterAddr = p.address
                                                PosPrinterService.saveLastConnectedPrinterAddress(p.address)
                                                val suggested = InvoicePaperFormat.suggestFromPrinterName(p.name)
                                                if (suggested != null && suggested != selectedPaperFmt && selectedPaperFmt.isThermalRoll) {
                                                    selectedPaperFmt = suggested
                                                    ShopPreferences.saveInvoicePaperFormat(suggested, markChosenOnce = true)
                                                    onShowFlash("ĐÃ CHỌN MÁY IN ${suggested.shortLabel}", "${p.name} • Tự động chuyển khổ ${suggested.badgeLabel}")
                                                } else {
                                                    onShowFlash("ĐÃ CHỌN MÁY IN", p.name)
                                                }
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            color = if (active) PosColors.Emerald.copy(alpha = 0.12f) else Color.Transparent,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                RadioButton(
                                                    selected = active,
                                                    onClick = {
                                                        selectedPrinterAddr = p.address
                                                        PosPrinterService.saveLastConnectedPrinterAddress(p.address)
                                                    },
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = p.name,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        listOf(PrintMode.TEXT_NO_ACCENTS, PrintMode.TEXT_WITH_ACCENTS).forEach { pm ->
                                            FilterPill(
                                                label = pm.shortLabel,
                                                selected = selectedThermalMode == pm,
                                                onClick = {
                                                    selectedThermalMode = pm
                                                    ShopPreferences.saveThermalPrintMode(pm)
                                                }
                                            )
                                        }
                                    }

                                    if (selectedPrinterAddr.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                isTestingPrinter = true
                                                coroutineScope.launch {
                                                    try {
                                                        val res = PosPrinterService.printQuickTest(selectedPrinterAddr, selectedThermalMode, selectedPaperFmt)
                                                        res.onSuccess {
                                                            onShowFlash("IN THỬ THÀNH CÔNG", "Máy in phản hồi tốt!")
                                                        }.onFailure { err ->
                                                            onShowFlash("LỖI IN THỬ", err.message ?: "Không kết nối được máy in")
                                                        }
                                                    } finally {
                                                        isTestingPrinter = false
                                                    }
                                                }
                                            },
                                            enabled = !isTestingPrinter,
                                            shape = RoundedCornerShape(9.dp),
                                            modifier = Modifier.fillMaxWidth().height(38.dp)
                                        ) {
                                            Text(
                                                text = if (isTestingPrinter) "Đang gửi phiếu in thử..." else "🖨️ In thử kiểm tra kết nối",
                                                fontSize = 12.5.sp,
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

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (usePrinterInput) PosColors.Emerald.copy(alpha = 0.12f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Print,
                                    contentDescription = null,
                                    tint = if (usePrinterInput) PosColors.Emerald else PosColors.Slate,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "Chân trang Wifi & Lời cảm ơn trên phiếu in",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = usePrinterInput,
                                onCheckedChange = { enabled ->
                                    usePrinterInput = enabled
                                    ShopPreferences.updateUsePrinter(enabled)
                                }
                            )
                        }
                    }

                    AnimatedVisibility(visible = usePrinterInput) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = wifiNameInput,
                                    onValueChange = { wifiNameInput = it },
                                    label = { Text("Tên Wifi in trên phiếu") },
                                    leadingIcon = { Icon(Icons.Default.Wifi, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedTextField(
                                    value = wifiPassInput,
                                    onValueChange = { wifiPassInput = it },
                                    label = { Text("Mật khẩu Wifi") },
                                    leadingIcon = { Icon(Icons.Default.Key, contentDescription = null) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedTextField(
                                value = greetingInput,
                                onValueChange = { greetingInput = it },
                                label = { Text("Lời cảm ơn cuối phiếu in") },
                                leadingIcon = { Icon(Icons.Default.FavoriteBorder, contentDescription = null) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(
                                        text = "🧾 Xem trước chân trang phiếu in:",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = shopNameInput.ifBlank { "QUÁN CÀ PHÊ & SÂN POS" },
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (wifiNameInput.isNotBlank()) {
                                        Text(
                                            text = "Wifi: $wifiNameInput • Pass: $wifiPassInput",
                                            fontSize = 11.5.sp,
                                            color = PosColors.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = greetingInput.ifBlank { "Cảm ơn Quý khách & Hẹn gặp lại!" },
                                        fontSize = 11.5.sp,
                                        fontStyle = FontStyle.Italic,
                                        color = PosColors.TextMuted
                                    )
                                }
                            }

                            Button(
                                onClick = { saveShopAndPrinter() },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(44.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lưu cấu hình phiếu in", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // =================================================================
            // NHÓM 2: VẬN HÀNH, SƠ ĐỒ BÀN/SÂN & MỞ RỘNG MÔ HÌNH
            // =================================================================
            SettingGroupTab.VAN_HANH -> {
                SectionCard(
                    title = "Chế độ vận hành & Tính năng",
                    icon = "⚙️",
                    trailing = OperatingMode.cheDo.shortTitle
                ) {
                    CheDoVanHanhSettingsSection(
                        canEdit = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU),
                        repository = repository,
                        onShowFlash = onShowFlash
                    )
                }

                // Chọn Loại hình kinh doanh & Nạp dữ liệu mẫu trực tiếp từ file JSON trong source
                SectionCard(
                    title = "Loại hình kinh doanh & Dữ liệu mẫu",
                    icon = "🏪",
                    trailing = "${AppConfig.businessModel.icon} ${AppConfig.businessModel.title}"
                ) {
                    if (windowInfo.isPhone) {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            BusinessModel.entries.forEach { bm ->
                                val isBmSelected = selectedBusinessModel == bm
                                Surface(
                                    onClick = {
                                        selectedBusinessModel = bm
                                        selectedUnitTitle = bm.unitTitle
                                        selectedUnitLower = bm.unitLower
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (isBmSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                    border = BorderStroke(
                                        if (isBmSelected) 1.5.dp else 1.dp,
                                        if (isBmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(bm.icon, fontSize = 20.sp)
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = bm.title,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = bm.description,
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (isBmSelected) {
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            BusinessModel.entries.chunked(2).forEach { pair ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { bm ->
                                        val isBmSelected = selectedBusinessModel == bm
                                        Surface(
                                            onClick = {
                                                selectedBusinessModel = bm
                                                selectedUnitTitle = bm.unitTitle
                                                selectedUnitLower = bm.unitLower
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (isBmSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                            border = BorderStroke(
                                                if (isBmSelected) 1.5.dp else 1.dp,
                                                if (isBmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                            ),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(bm.icon, fontSize = 20.sp)
                                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(
                                                        text = bm.title,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = bm.description,
                                                        fontSize = 11.sp,
                                                        color = PosColors.TextMuted,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                if (isBmSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = {
                            val targetBm = selectedBusinessModel
                            ServerConfigSync.doiMoHinhKinhDoanhAsync(
                                model = targetBm,
                                columns = selectedColumns,
                                resetExistingData = true,
                                repository = repository,
                                onSuccess = { st ->
                                    if (st != null) sqliteStats = st
                                    onShowFlash(
                                        "ĐÃ NẠP MẪU ${targetBm.title.uppercase()}",
                                        "Đã nạp ${st?.sanCount ?: 0} ${targetBm.unitLower} & ${st?.menuCount ?: 0} mặt hàng từ ${targetBm.presetJsonFile}!"
                                    )
                                }
                            )
                        },
                        enabled = !isModeSwitching,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(44.dp)
                    ) {
                        Icon(Icons.Default.RestaurantMenu, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Chọn & Nạp dữ liệu mẫu (${selectedBusinessModel.presetJsonFile})",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Nhóm bật/tắt các cách nhập món (mặc định bật Giọng nói, tắt Mã vạch)
                SectionCard(
                    title = "Cách nhập món",
                    icon = "🎙️",
                    trailing = buildList {
                        if (ThemePreferences.enableVoiceOrderInput) add("Giọng nói")
                        if (ThemePreferences.enableBarcodeOrderInput) add("Mã vạch")
                    }.ifEmpty { listOf("Thủ công") }.joinToString(" + ")
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = if (ThemePreferences.enableVoiceOrderInput) PosColors.Emerald else PosColors.Slate,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "🎙️ Nhập món bằng giọng nói (Micro)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = ThemePreferences.enableVoiceOrderInput,
                                onCheckedChange = { enabled ->
                                    ThemePreferences.saveVoiceOrderInput(enabled)
                                    onShowFlash(
                                        if (enabled) "ĐÃ BẬT NHẬP GIỌNG NÓI" else "ĐÃ TẮT NHẬP GIỌNG NÓI",
                                        if (enabled) "Hiển thị nút Micro gọi món khi bán hàng" else "Đã ẩn nút Micro gọi món"
                                    )
                                }
                            )
                        }
                    }

                    if (ThemePreferences.enableVoiceOrderInput) {
                        val settingMenuCatalog = if (repository != null) {
                            val list by repository.menuList.collectAsState()
                            list
                        } else {
                            emptyList()
                        }
                        LaunchedEffect(repository) {
                            if (repository != null && repository.menuList.value.isEmpty()) {
                                runCatching { repository.refreshMenu() }
                            }
                        }
                        com.kitsoft.quanlysan.ui.components.VoiceAiSettingsSubPanel(
                            catalog = settingMenuCatalog,
                            onShowFlash = { t, s -> onShowFlash(t, s) }
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.QrCodeScanner,
                                contentDescription = null,
                                tint = if (ThemePreferences.enableBarcodeOrderInput) PosColors.Blue else PosColors.Slate,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "🔖 Nhập món bằng mã vạch (Camera / Súng quét)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = ThemePreferences.enableBarcodeOrderInput,
                                onCheckedChange = { enabled ->
                                    ThemePreferences.saveBarcodeOrderInput(enabled)
                                    OperatingMode.setFlag(com.kitsoft.quanlysan.config.TinhNang.MA_VACH, enabled)
                                    onShowFlash(
                                        if (enabled) "ĐÃ BẬT NHẬP MÃ VẠCH" else "ĐÃ TẮT NHẬP MÃ VẠCH",
                                        if (enabled) "Hiển thị nút quét mã vạch & ô gán mã vạch" else "Đã ẩn nút quét mã vạch"
                                    )
                                }
                            )
                        }
                    }
                }

                PosCard(
                    onClick = { selectedTab = SettingGroupTab.GIAO_DIEN },
                    borderWidth = 0.dp,
                    elevation = 3.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
                                "Tùy chỉnh BottomBar & Menu điều hướng"
                            } else {
                                "Tùy chỉnh BottomBar & Menu riêng theo chế độ"
                            },
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (!isChiBanHangMode) {
                    SectionCard(
                        title = "Sơ đồ bàn/sân & Tên gọi đơn vị",
                        icon = "🪑",
                        trailing = selectedUnitTitle
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "🪑 Chế độ bàn đơn giản (Gọn, hiện nhiều bàn hơn)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = ThemePreferences.simpleTableCardMode,
                                    onCheckedChange = { enabled ->
                                        ThemePreferences.saveSimpleTableCardMode(enabled)
                                        onShowFlash(
                                            if (enabled) "ĐÃ BẬT BÀN ĐƠN GIẢN" else "ĐÃ TẮT BÀN ĐƠN GIẢN",
                                            if (enabled) "Ẩn sức chứa & dòng sẵn sàng để hiện nhiều bàn hơn" else "Hiển thị thẻ bàn đầy đủ thông tin"
                                        )
                                    }
                                )
                            }
                        }

                        Text("1. Kiểu sắp xếp sơ đồ quán:", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TableLayoutMode.entries.forEach { mode ->
                                FilterPill(
                                    label = mode.shortLabel,
                                    selected = selectedTableLayoutMode == mode,
                                    onClick = { selectedTableLayoutMode = mode }
                                )
                            }
                        }

                        if (selectedTableLayoutMode == TableLayoutMode.GRID_COLUMN) {
                            Text("2. Số cột hiển thị trên lưới:", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Row(
                                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GridColumnCount.entries.forEach { option ->
                                    FilterPill(
                                        label = option.label,
                                        selected = selectedColumns == option,
                                        onClick = { selectedColumns = option }
                                    )
                                }
                            }
                        }

                        Text(
                            text = if (selectedTableLayoutMode == TableLayoutMode.GRID_COLUMN) "3. Danh xưng khu vực phục vụ:" else "2. Danh xưng khu vực phục vụ:",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val units = listOf("Bàn" to "bàn", "Sân" to "sân", "Phòng" to "phòng", "Kiot" to "kiot")
                            units.forEach { (title, lower) ->
                                FilterPill(
                                    label = title,
                                    selected = selectedUnitTitle == title,
                                    onClick = {
                                        selectedUnitTitle = title
                                        selectedUnitLower = lower
                                    }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                ThemePreferences.saveTableLayoutMode(selectedTableLayoutMode)
                                ThemePreferences.saveLayoutAndUnit(selectedColumns, selectedUnitTitle, selectedUnitLower)
                                onShowFlash("ĐÃ LƯU BỐ CỤC", "Đã áp dụng ${selectedTableLayoutMode.label} và đơn vị '$selectedUnitTitle'!")
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lưu bố cục & Tên đơn vị", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
                    // Thẻ nâng cấp Mô hình & Kho đứng độc lập thành 1 Material Card sạch sẽ (không lồng thẻ trong thẻ)
                    UpgradeModelAndKhoQuickCard(
                        repository = repository,
                        onOpenMigrationDialog = {
                            backupInitialTab = BackupDialogTab.PC_MIGRATION
                            showBackupDialog = true
                        },
                        onShowFlash = onShowFlash
                    )
                }
            }

            // =================================================================
            // NHÓM 3: GIAO DIỆN, MENU BÊN TRÁI, MÀU SẮC, CỠ CHỮ & HIỂN THỊ
            // =================================================================
            SettingGroupTab.GIAO_DIEN -> {
                LeftSidebarMenuCustomizationCard(
                    onShowFlash = onShowFlash
                )

                SectionCard(
                    title = "Bảng màu chủ đạo & Chế độ tối",
                    icon = "🎨",
                    trailing = "Áp dụng ngay"
                ) {
                    Text("Chủ đề màu sắc (Theme Presets):", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ThemePreset.entries.forEach { preset ->
                            val isSelected = ThemePreferences.currentPreset == preset
                            Surface(
                                onClick = {
                                    ThemePreferences.saveThemeAndFont(preset, ThemePreferences.isDarkMode, ThemePreferences.appFontSize)
                                    onShowFlash("ĐỔI MÀU CHỦ ĐẠO", "Đã chuyển sang chủ đề ${preset.displayName}")
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) Color(preset.primaryColorHex).copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                border = BorderStroke(
                                    if (isSelected) 1.6.dp else 1.dp,
                                    if (isSelected) Color(preset.primaryColorHex) else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(16.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.primaryColorHex))
                                    )
                                    Text(
                                        text = preset.displayName,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🌙 Chế độ nền tối (Dark Mode)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = ThemePreferences.isDarkMode,
                                onCheckedChange = { dark ->
                                    ThemePreferences.saveThemeAndFont(ThemePreferences.currentPreset, dark, ThemePreferences.appFontSize)
                                }
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🪑 Chế độ bàn đơn giản (Gọn, hiện nhiều bàn hơn)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = ThemePreferences.simpleTableCardMode,
                                onCheckedChange = { enabled ->
                                    ThemePreferences.saveSimpleTableCardMode(enabled)
                                    onShowFlash(
                                        if (enabled) "ĐÃ BẬT BÀN ĐƠN GIẢN" else "ĐÃ TẮT BÀN ĐƠN GIẢN",
                                        if (enabled) "Ẩn sức chứa & dòng sẵn sàng để hiện nhiều bàn hơn" else "Hiển thị thẻ bàn đầy đủ thông tin"
                                    )
                                }
                            )
                        }
                    }
                }

                SectionCard(
                    title = "Cỡ chữ & Kích thước tên hiển thị",
                    icon = "🔤",
                    trailing = ThemePreferences.entityNameSize.label
                ) {
                    Text("1. Tỷ lệ thu phóng toàn bộ văn bản:", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppFontSize.entries.forEach { sizeOpt ->
                            FilterPill(
                                label = sizeOpt.label,
                                selected = ThemePreferences.appFontSize == sizeOpt,
                                onClick = {
                                    ThemePreferences.saveThemeAndFont(ThemePreferences.currentPreset, ThemePreferences.isDarkMode, sizeOpt)
                                }
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                    Text("2. Kích thước Tên Bàn / Tên Món / Tên Vật liệu:", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        EntityNameSize.entries.forEach { sizeOpt ->
                            val isSel = ThemePreferences.entityNameSize == sizeOpt
                            Surface(
                                onClick = {
                                    ThemePreferences.saveDisplayOptions(ThemePreferences.displayMode, sizeOpt)
                                },
                                shape = RoundedCornerShape(11.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = sizeOpt.label,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (sizeOpt.deltaSp == 0f) "Mặc định" else "+${sizeOpt.deltaSp.toInt()}sp",
                                        fontSize = 10.5.sp,
                                        color = if (isSel) Color.White.copy(alpha = 0.85f) else PosColors.TextMuted
                                    )
                                }
                            }
                        }
                    }

                    // Khung xem trước trực tiếp (dùng Surface nhẹ thay vì lồng thẻ PosCard bên trong SectionCard)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            EntityAvatar(name = "Bàn 05", size = 40.dp, shapeRadius = 10.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                EntityNameText(text = "Bàn 05 • Cà phê sữa đá")
                                Text("Xem trước kích thước tên hiển thị • Tồn: 12.5 kg", style = PosText.entitySub)
                            }
                            MoneyText(amount = "65,000 đ")
                        }
                    }
                }

                SectionCard(
                    title = "Chế độ bố cục theo thiết bị",
                    icon = "🖥️",
                    trailing = ThemePreferences.displayMode.label
                ) {
                    val currentMode = ThemePreferences.displayMode
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DisplayMode.entries.forEach { modeOpt ->
                            val isSel = currentMode == modeOpt
                            Surface(
                                onClick = {
                                    ThemePreferences.saveDisplayOptions(modeOpt, ThemePreferences.entityNameSize)
                                    onShowFlash("CHẾ ĐỘ HIỂN THỊ", "Đã chuyển sang bố cục: ${modeOpt.label}")
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                border = BorderStroke(
                                    if (isSel) 1.5.dp else 1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(modeOpt.icon, fontSize = 19.sp)
                                    Text(
                                        text = modeOpt.label,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    RadioButton(
                                        selected = isSel,
                                        onClick = {
                                            ThemePreferences.saveDisplayOptions(modeOpt, ThemePreferences.entityNameSize)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // =================================================================
            // NHÓM 4: CHỌN MÁY CHỦ (CHỈ BẢN PRO), MÁY QUẦY LAN & SAO LƯU
            // =================================================================
            SettingGroupTab.KET_NOI_DU_LIEU -> {
                if (!canSelectProServer) {
                    PosCard(
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderWidth = 0.dp,
                        elevation = 3.5.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PosColors.Amber.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = PosColors.Amber,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = "Đang sử dụng chế độ lưu trữ cục bộ trên thiết bị",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Đồng bộ lại trạng thái tài khoản trong mục Tài khoản & Hệ thống nếu cần kết nối nhiều máy con nội bộ.",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextMuted
                                )
                            }
                            OutlinedButton(
                                onClick = { selectedTab = SettingGroupTab.HE_THONG },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text("👤 Tài khoản", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                if (LanHostPlatform.canHostServer) {
                    val isHostRunning by LanHostPlatform.isRunningFlow.collectAsState()
                    val runningPort by LanHostPlatform.runningPortFlow.collectAsState()
                    val hostIps by LanHostPlatform.localIpsFlow.collectAsState()
                    val hostClients by LanHostPlatform.connectedClientsFlow.collectAsState()
                    val hostErr by LanHostPlatform.serverErrorFlow.collectAsState()
                    val isHostSwitching by LanHostPlatform.isSwitchingFlow.collectAsState()

                    SectionCard(
                        title = "Máy chủ nội bộ LAN (Máy quầy)",
                        icon = "📡",
                        trailingContent = {
                            StatusPill(
                                text = when {
                                    !canSelectProServer -> "🔒 Tạm khóa"
                                    isHostRunning -> "Đang chạy :$runningPort"
                                    else -> "Đang tắt"
                                },
                                color = when {
                                    !canSelectProServer -> PosColors.Amber
                                    isHostRunning -> PosColors.Emerald
                                    else -> PosColors.Slate
                                }
                            )
                        }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (hostEnabledInput && canSelectProServer) PosColors.Emerald.copy(alpha = 0.12f)
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (canSelectProServer) Icons.Default.Router else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (hostEnabledInput && canSelectProServer) PosColors.Emerald else PosColors.Slate,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Cho phép Điện thoại cùng Wi-Fi kết nối vào máy này",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (canSelectProServer) {
                                            "IP LAN: ${hostIps.joinToString(", ").ifBlank { "Chưa dò thấy mạng LAN" }}"
                                        } else {
                                            "Cần kích hoạt Phiên bản Pro để bật Máy chủ nội bộ cho điện thoại kết nối"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (hostEnabledInput && canSelectProServer) PosColors.EmeraldDark else PosColors.TextMuted
                                    )
                                }
                                Switch(
                                    checked = hostEnabledInput && canSelectProServer,
                                    enabled = canSelectProServer && !isHostSwitching,
                                    onCheckedChange = { enabled ->
                                        if (!canSelectProServer) {
                                            onShowFlash("CHỈ DÀNH CHO BẢN PRO", "Vui lòng kích hoạt Phiên bản Pro để bật Máy chủ nội bộ!")
                                            return@Switch
                                        }
                                        hostEnabledInput = enabled
                                        val portNum = hostPortInput.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                        if (enabled && currentServerType != ServerType.SQLITE_LOCAL) {
                                            currentServerType = ServerType.SQLITE_LOCAL
                                            AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
                                        }
                                        LanServerConfig.save(enabled, portNum, hostPinInput, hostNameInput)
                                        coroutineScope.launch {
                                            val res = LanHostPlatform.syncServerStateAwait()
                                            res.onSuccess { msg ->
                                                onShowFlash(
                                                    if (enabled) "ĐÃ BẬT MÁY CHỦ NỘI BỘ" else "ĐÃ TẮT MÁY CHỦ NỘI BỘ",
                                                    msg
                                                )
                                            }.onFailure { err ->
                                                hostEnabledInput = LanHostPlatform.isRunningFlow.value
                                                onShowFlash("KHÔNG MỞ ĐƯỢC CỔNG MÁY CHỦ", err.message ?: "Vui lòng kiểm tra lại cổng mạng")
                                            }
                                        }
                                    }
                                )
                            }
                        }

                        if (hostErr != null && canSelectProServer) {
                            Text("⚠️ $hostErr", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = hostPortInput,
                                onValueChange = { hostPortInput = it.filter { ch -> ch.isDigit() } },
                                enabled = canSelectProServer,
                                label = { Text("Cổng (Port)") },
                                placeholder = { Text("8686") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(0.95f)
                            )

                            OutlinedTextField(
                                value = hostPinInput,
                                onValueChange = { hostPinInput = it.trim() },
                                enabled = canSelectProServer,
                                label = { Text("Mã PIN ghép nối") },
                                placeholder = { Text("6 chữ số") },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { hostPinInput = LanServerConfig.generatePin() },
                                        enabled = canSelectProServer
                                    ) {
                                        Icon(Icons.Default.Autorenew, contentDescription = "Đổi PIN ngẫu nhiên")
                                    }
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.25f)
                            )

                            OutlinedTextField(
                                value = hostNameInput,
                                onValueChange = { hostNameInput = it },
                                enabled = canSelectProServer,
                                label = { Text("Tên hiển thị") },
                                placeholder = { Text(ShopPreferences.shopName.ifBlank { "Máy quầy POS" }) },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.35f)
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { showHostQrDialog = true },
                                enabled = canSelectProServer,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Icon(Icons.Default.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mã QR & Máy con (${hostClients.size})", fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = {
                                    val portNum = hostPortInput.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                    LanServerConfig.save(hostEnabledInput, portNum, hostPinInput, hostNameInput)
                                    hostPinInput = LanServerConfig.pin
                                    hostPortInput = LanServerConfig.port.toString()
                                    coroutineScope.launch {
                                        val res = LanHostPlatform.syncServerStateAwait()
                                        res.onSuccess {
                                            onShowFlash(
                                                "ĐÃ CẬP NHẬT MÁY CHỦ",
                                                "Cổng ${LanServerConfig.port} • Mã PIN: ${LanServerConfig.pin}"
                                            )
                                        }.onFailure { err ->
                                            onShowFlash("CẢNH BÁO CỔNG MÁY CHỦ", err.message ?: "Không mở được cổng $portNum")
                                        }
                                    }
                                },
                                enabled = canSelectProServer && !isHostSwitching,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.15f).height(44.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Lưu Cổng & Mã PIN", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                SectionCard(
                    title = "Chọn Máy chủ & Nguồn dữ liệu",
                    icon = "🔌",
                    trailingContent = {
                        StatusPill(
                            text = if (!canSelectProServer) "SQLite Máy (Khóa Pro)" else currentServerType.shortLabel,
                            color = when (currentServerType) {
                                ServerType.NOI_BO, ServerType.MAY_QUAY -> PosColors.Emerald
                                ServerType.FIREBASE -> PosColors.Amber
                                ServerType.SQLITE_LOCAL -> PosColors.Blue
                            }
                        )
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ServerType.entries.forEach { type ->
                            val isLockedByFree = !canSelectProServer && type != ServerType.SQLITE_LOCAL
                            FilterPill(
                                label = if (isLockedByFree) "🔒 ${type.shortLabel}" else "${type.icon} ${type.shortLabel}",
                                selected = currentServerType == type,
                                color = if (isLockedByFree) PosColors.Slate else MaterialTheme.colorScheme.primary,
                                onClick = {
                                    if (isLockedByFree) {
                                        currentServerType = ServerType.SQLITE_LOCAL
                                        onShowFlash(
                                            "TÍNH NĂNG PHIÊN BẢN PRO",
                                            "Chỉ Phiên bản Pro mới được chọn Máy chủ (${type.shortLabel}). Vui lòng kích hoạt Pro tại mục Bản quyền & Hệ thống!"
                                        )
                                    } else {
                                        currentServerType = type
                                    }
                                }
                            )
                        }
                    }

                    when (currentServerType) {
                        ServerType.MAY_QUAY -> {
                            MayQuayConnectFields(
                                host = mayQuayHostInput,
                                onHostChange = { mayQuayHostInput = it },
                                portStr = mayQuayPortInput,
                                onPortChange = { mayQuayPortInput = it },
                                pin = mayQuayPinInput,
                                onPinChange = { mayQuayPinInput = it },
                                onScannedAndApplied = { parsed ->
                                    mayQuayNameInput = parsed.name
                                }
                            )
                        }
                        ServerType.NOI_BO -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                var expandedProtocol by remember { mutableStateOf(false) }
                                Box {
                                    OutlinedCard(
                                        onClick = { expandedProtocol = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.height(56.dp).width(96.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(lanProtocolInput.uppercase(), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                        }
                                    }
                                    DropdownMenu(expanded = expandedProtocol, onDismissRequest = { expandedProtocol = false }) {
                                        DropdownMenuItem(
                                            text = { Text("HTTP (LAN)") },
                                            onClick = { lanProtocolInput = "http"; expandedProtocol = false }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("HTTPS (Bảo mật)") },
                                            onClick = { lanProtocolInput = "https"; expandedProtocol = false }
                                        )
                                    }
                                }

                                OutlinedTextField(
                                    value = lanHostInput,
                                    onValueChange = { lanHostInput = it },
                                    label = { Text("IP Máy chủ LAN") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(2f)
                                )
                                OutlinedTextField(
                                    value = lanPortInput,
                                    onValueChange = { lanPortInput = it },
                                    label = { Text("Cổng") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        ServerType.FIREBASE -> {
                            OutlinedTextField(
                                value = maQuanInput,
                                onValueChange = { maQuanInput = it.uppercase() },
                                label = { Text("Mã quán / Chi nhánh") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = firebaseUrlInput,
                                onValueChange = { firebaseUrlInput = it },
                                label = { Text("URL Firebase Realtime Database") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        ServerType.SQLITE_LOCAL -> {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(PosColors.Blue.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Storage, contentDescription = null, tint = PosColors.Blue, modifier = Modifier.size(20.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "SQLite Trong Máy — Ổn định không cần Internet",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "${sqliteStats.sanCount} bàn/sân • ${sqliteStats.menuCount} món • ${sqliteStats.paidInvoiceCount} hóa đơn (${(sqliteStats.sizeBytes / 1024L).coerceAtLeast(1L)} KB)",
                                            fontSize = 12.sp,
                                            color = PosColors.TextSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (connectionSaveError != null) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.Rose.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.3f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "⚠️ $connectionSaveError",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = PosColors.Rose,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (canSelectProServer) {
                                    showServerDialog = true
                                } else {
                                    onShowFlash("TÍNH NĂNG PHIÊN BẢN PRO", "Chỉ Phiên bản Pro mới mở được cấu hình Máy chủ nâng cao!")
                                }
                            },
                            enabled = canSelectProServer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(
                                imageVector = if (canSelectProServer) Icons.Default.Tune else Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Nâng cao")
                        }

                        Button(
                            onClick = {
                                if (!canSelectProServer && currentServerType != ServerType.SQLITE_LOCAL) {
                                    currentServerType = ServerType.SQLITE_LOCAL
                                    connectionSaveError = "Chỉ Phiên bản Pro mới được chọn kết nối Máy chủ!"
                                    return@Button
                                }
                                connectionSaveError = null
                                coroutineScope.launch {
                                    isSavingConnection = true
                                    savingConnectionMsg = "Đang kiểm tra & lưu cấu hình kết nối (${currentServerType.shortLabel})..."
                                    try {
                                        withTimeout(10_000L) {
                                            when (currentServerType) {
                                                ServerType.MAY_QUAY -> {
                                                    val cleanHost = mayQuayHostInput.trim()
                                                    val port = mayQuayPortInput.trim().toIntOrNull() ?: AppConfig.DEFAULT_MAY_QUAY_PORT
                                                    if (cleanHost.isBlank()) {
                                                        connectionSaveError = "Vui lòng nhập hoặc dò tìm địa chỉ IP Máy quầy trước khi lưu!"
                                                        return@withTimeout
                                                    }
                                                    savingConnectionMsg = "Đang kiểm tra kết nối tới Máy quầy $cleanHost:$port..."
                                                    val testRes = PosLanClient.testConnection(cleanHost, port, mayQuayPinInput.trim())
                                                    testRes.onSuccess { info ->
                                                        mayQuayNameInput = info.name
                                                    }.onFailure { err ->
                                                        connectionSaveError = err.message ?: "Không kết nối được Máy quầy $cleanHost:$port"
                                                    }
                                                    AppConfig.updateMayQuayConfig(cleanHost, port, mayQuayPinInput.trim(), mayQuayNameInput)
                                                    AppConfig.switchServerType(ServerType.MAY_QUAY)
                                                }
                                                ServerType.NOI_BO -> {
                                                    val port = lanPortInput.trim().toIntOrNull() ?: 0
                                                    AppConfig.updateLanConfig(lanHostInput.trim(), port, lanProtocolInput)
                                                    AppConfig.switchServerType(ServerType.NOI_BO)
                                                }
                                                ServerType.FIREBASE -> {
                                                    AppConfig.updateMaQuan(maQuanInput.trim())
                                                    AppConfig.updateFirebaseConfig(firebaseUrlInput.trim())
                                                    AppConfig.switchServerType(ServerType.FIREBASE)
                                                }
                                                ServerType.SQLITE_LOCAL -> {
                                                    AppConfig.updateBusinessModel(selectedBusinessModel)
                                                    AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
                                                    ThemePreferences.saveLayoutAndUnit(
                                                        selectedColumns,
                                                        selectedBusinessModel.unitTitle,
                                                        selectedBusinessModel.unitLower
                                                    )
                                                }
                                            }
                                            ThemePreferences.serverBaseUrl = AppConfig.baseUrl
                                            savingConnectionMsg = "Đang đồng bộ dữ liệu theo cấu hình mới..."
                                            repository?.startRealtimeListener()
                                            repository?.refreshData()
                                            sqliteStats = LocalSqliteService.getDatabaseStats()
                                            if (connectionSaveError == null) {
                                                onShowFlash("ĐÃ LƯU KẾT NỐI", "Đang sử dụng: ${AppConfig.serverType.title}")
                                            }
                                        }
                                    } catch (tce: TimeoutCancellationException) {
                                        val msg = "Quá thời gian chờ (10s) khi đồng bộ kết nối (${currentServerType.shortLabel}). Đã lưu cấu hình nhưng máy chủ phản hồi chậm."
                                        connectionSaveError = msg
                                        AppDiagnosticLogger.connection("Quá thời gian chờ khi lưu kết nối", msg, isError = true, tr = tce)
                                    } catch (ce: CancellationException) {
                                        throw ce
                                    } catch (t: Throwable) {
                                        val msg = AppDiagnosticLogger.rootCauseMessage(t)
                                        connectionSaveError = msg
                                        AppDiagnosticLogger.connection("Lỗi khi lưu cấu hình kết nối", msg, isError = true, tr = t)
                                    } finally {
                                        isSavingConnection = false
                                        savingConnectionMsg = ""
                                    }
                                }
                            },
                            enabled = !isSavingConnection,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.4f).height(44.dp)
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Lưu cấu hình kết nối", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Thẻ Sao lưu & Khôi phục tách riêng gọn gàng (kèm công cụ dữ liệu mẫu thu gọn)
                SectionCard(
                    title = "Sao lưu & Khôi phục dữ liệu",
                    icon = "💾",
                    trailing = sqliteStats.lastBackupTime
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                coroutineScope.launch {
                                    val res = SqliteBackupManager.backupToLocalDevice()
                                    sqliteStats = LocalSqliteService.getDatabaseStats()
                                    res.onSuccess { info ->
                                        onShowFlash("SAO LƯU THÀNH CÔNG", info.message)
                                    }.onFailure {
                                        backupInitialTab = BackupDialogTab.LOCAL_FILE
                                        showBackupDialog = true
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f).height(44.dp)
                        ) {
                            Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Sao lưu vào máy", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }

                        Button(
                            onClick = {
                                if (!canSelectProServer) {
                                    onShowFlash(
                                        "TÍNH NĂNG PHIÊN BẢN PRO",
                                        "Đồng bộ với Máy chủ dành riêng cho Phiên bản Pro. Bạn vẫn có thể Sao lưu vào máy miễn phí!"
                                    )
                                } else {
                                    backupInitialTab = BackupDialogTab.REMOTE_SERVER
                                    showBackupDialog = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (canSelectProServer) PosColors.Blue else PosColors.Slate
                            ),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.05f).height(44.dp)
                        ) {
                            Icon(
                                imageVector = if (canSelectProServer) Icons.Default.CloudUpload else Icons.Default.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text("Đồng bộ Máy chủ", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            backupInitialTab = BackupDialogTab.LOCAL_FILE
                            showBackupDialog = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth().height(42.dp)
                    ) {
                        Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Quản lý tệp sao lưu & Khôi phục dữ liệu", fontWeight = FontWeight.SemiBold)
                    }

                    if (currentServerType == ServerType.SQLITE_LOCAL) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                        TextButton(
                            onClick = { showSampleDataSection = !showSampleDataSection },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = if (showSampleDataSection) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Công cụ khởi tạo dữ liệu mẫu (${selectedBusinessModel.icon} ${selectedBusinessModel.title})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        AnimatedVisibility(visible = showSampleDataSection) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (windowInfo.isPhone) {
                                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        BusinessModel.entries.forEach { bm ->
                                            val isBmSelected = selectedBusinessModel == bm
                                            Surface(
                                                onClick = {
                                                    selectedBusinessModel = bm
                                                    selectedUnitTitle = bm.unitTitle
                                                    selectedUnitLower = bm.unitLower
                                                },
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (isBmSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                                border = BorderStroke(
                                                    if (isBmSelected) 1.5.dp else 1.dp,
                                                    if (isBmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                ),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text("${bm.icon} ${bm.title}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                                    Text(bm.description, fontSize = 11.5.sp, color = PosColors.TextMuted)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        BusinessModel.entries.chunked(2).forEach { pair ->
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                pair.forEach { bm ->
                                                    val isBmSelected = selectedBusinessModel == bm
                                                    Surface(
                                                        onClick = {
                                                            selectedBusinessModel = bm
                                                            selectedUnitTitle = bm.unitTitle
                                                            selectedUnitLower = bm.unitLower
                                                        },
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = if (isBmSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                                                        border = BorderStroke(
                                                            if (isBmSelected) 1.5.dp else 1.dp,
                                                            if (isBmSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                                        ),
                                                        modifier = Modifier.weight(1f)
                                                    ) {
                                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                            Text("${bm.icon} ${bm.title}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(bm.description, fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                }
                                                if (pair.size == 1) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        val targetBm = selectedBusinessModel
                                        ServerConfigSync.doiMoHinhKinhDoanhAsync(
                                            model = targetBm,
                                            columns = selectedColumns,
                                            resetExistingData = true,
                                            repository = repository,
                                            onSuccess = { st ->
                                                if (st != null) sqliteStats = st
                                                onShowFlash(
                                                    "ĐÃ NẠP DỮ LIỆU MẪU",
                                                    "Đã nạp ${st?.sanCount ?: 0} ${targetBm.unitLower} và ${st?.menuCount ?: 0} món từ ${targetBm.presetJsonFile}!"
                                                )
                                            }
                                        )
                                    },
                                    enabled = !isModeSwitching,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.RestaurantMenu, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Khởi tạo lại dữ liệu mẫu (${selectedBusinessModel.presetJsonFile})",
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

            // =================================================================
            // NHÓM 5: BẢN QUYỀN, CẬP NHẬT PHIÊN BẢN & CHẨN ĐOÁN HỆ THỐNG
            // =================================================================
            SettingGroupTab.HE_THONG -> {
                // Các thẻ Bản quyền được hiển thị trực tiếp theo chuẩn Material Card (không bọc chồng SectionCard)
                LicenseManagementSection(onShowFlash = onShowFlash)

                SectionCard(
                    title = "Phiên bản & Kiểm tra cập nhật",
                    icon = "🔄",
                    trailing = "v${AppUpdateService.currentVersion}"
                ) {
                    AppUpdateManagementContent(
                        compactMode = true,
                        onShowFlash = onShowFlash
                    )
                }

                if (!AppConfig.IS_PRODUCTION_MODE) {
                    val errorCount = recentDiagnosticLogs.count { it.mucDo in setOf("WARN", "ERROR", "FATAL") }
                    SectionCard(
                        title = "Thông tin thiết bị & Chẩn đoán kỹ thuật",
                        icon = "🛠️",
                        trailingContent = {
                            StatusPill(
                                text = if (errorCount > 0) "$errorCount cảnh báo" else "Hệ thống ổn định",
                                color = if (errorCount > 0) PosColors.Amber else PosColors.Emerald
                            )
                        }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                                    Text("Thiết bị: ${getPlatform().name}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Khung hiển thị: ${windowInfo.profile.name} (${windowInfo.widthDp.value.toInt()}×${windowInfo.heightDp.value.toInt()} dp) • Thư mục log: ${LogFilePlatform.getLogsDirPath()}",
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusPill("Navy POS UI", MaterialTheme.colorScheme.primary)
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showLogViewerDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.2f).height(40.dp)
                            ) {
                                Icon(Icons.Default.BugReport, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Xem Nhật ký hệ thống", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            if (LanHostPlatform.canHostServer) {
                                OutlinedButton(
                                    onClick = { LogFilePlatform.openLogsFolder() },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f).height(40.dp)
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Mở thư mục Log", fontSize = 12.sp)
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Hiển thị thông tin kiểm thử (Chế độ Debug)", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                            Switch(
                                checked = isDebugModeInput,
                                onCheckedChange = {
                                    isDebugModeInput = it
                                    AppConfig.isDebugMode = it
                                }
                            )
                        }
                    }
                } else {
                    SectionCard(
                        title = "Thông tin thiết bị",
                        icon = "📱",
                        trailing = "v${AppUpdateService.currentVersion}"
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Thiết bị: ${getPlatform().name}", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            StatusPill("${windowInfo.profile.name}", MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    if (isDesktopTwoCol) {
        // MÁY TÍNH / TABLET NGANG: CỘT DANH MỤC PHÂN NHÓM BÊN TRÁI | CÁC THẺ MATERIAL BÊN PHẢI
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            PosCard(
                borderWidth = 0.dp,
                elevation = 3.dp,
                modifier = Modifier.width(272.dp).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .smartphoneVerticalScroll()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val groupedTabs = remember { SettingGroupTab.entries.groupBy { it.categoryHeader } }
                    groupedTabs.entries.forEachIndexed { groupIdx, (headerTitle, tabs) ->
                        if (groupIdx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 6.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                        }
                        Text(
                            text = headerTitle,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            color = PosColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                        tabs.forEach { tab ->
                            val isSel = selectedTab == tab
                            Surface(
                                onClick = { selectedTab = tab },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(
                                                if (isSel) Color.White.copy(alpha = 0.18f)
                                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(tab.icon, fontSize = 16.sp)
                                    }
                                    Text(
                                        text = tab.title,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .smartphoneVerticalScroll(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SettingsContentSections()
                Spacer(Modifier.height(12.dp))
            }
        }
    } else {
        // ĐIỆN THOẠI / MÀN HÌNH HẸP: THANH NHÓM GỌN GÀNG + CÁC THẺ CUỘN DỌC THEO TỪNG NHÓM
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SettingGroupTab.entries.forEach { tab ->
                    FilterPill(
                        label = "${tab.icon} ${tab.shortTitle}",
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .smartphoneVerticalScroll(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingsContentSections()
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showServerDialog) {
        ServerConfigDialog(
            onDismissRequest = { showServerDialog = false },
            onConfigApplied = {
                lanProtocolInput = AppConfig.lanProtocol
                lanHostInput = AppConfig.lanHost
                lanPortInput = if (AppConfig.lanPort > 0) AppConfig.lanPort.toString() else ""
                mayQuayHostInput = AppConfig.mayQuayHost
                mayQuayPortInput = AppConfig.mayQuayPort.toString()
                mayQuayPinInput = AppConfig.mayQuayPin
                mayQuayNameInput = AppConfig.mayQuayName
                maQuanInput = AppConfig.maQuan
                firebaseUrlInput = AppConfig.firebaseUrl
                currentServerType = AppConfig.serverType
                selectedBusinessModel = AppConfig.businessModel
                selectedUnitTitle = ThemePreferences.tenDonVi
                selectedUnitLower = ThemePreferences.tenDonViThuong
                coroutineScope.launch {
                    repository?.startRealtimeListener()
                    repository?.refreshData()
                    sqliteStats = LocalSqliteService.getDatabaseStats()
                }
                onShowFlash("DỮ LIỆU ĐÃ CẬP NHẬT", "Đang sử dụng: ${AppConfig.serverType.title}")
            }
        )
    }

    if (showBackupDialog) {
        BackupSyncDialog(
            initialTab = backupInitialTab,
            onDismissRequest = { showBackupDialog = false },
            onDataChanged = {
                coroutineScope.launch {
                    repository?.refreshData()
                    sqliteStats = LocalSqliteService.getDatabaseStats()
                }
            }
        )
    }

    if (showHostQrDialog) {
        LanHostQrDialog(
            onDismissRequest = {
                showHostQrDialog = false
                hostEnabledInput = LanServerConfig.enabled
                hostPortInput = LanServerConfig.port.toString()
                hostPinInput = LanServerConfig.pin
            }
        )
    }

    if (!AppConfig.IS_PRODUCTION_MODE && showLogViewerDialog) {
        SystemLogViewerDialog(
            onDismissRequest = { showLogViewerDialog = false }
        )
    }

    ConnectionLoadingDialog(
        visible = isSavingConnection,
        title = "Đang kiểm tra & lưu kết nối",
        message = savingConnectionMsg.ifBlank { "Đang thiết lập kết nối mới..." },
        timeoutSeconds = 10
    )
}

@Composable
private fun LeftSidebarMenuCustomizationCard(
    onShowFlash: (title: String, sub: String) -> Unit
) {
    val isShopMode = AppConfig.isShopMode
    val canManageSystem = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
    var configMode by remember(OperatingMode.cheDo) { mutableStateOf(OperatingMode.cheDo) }
    var targetArea by remember { mutableStateOf(0) } // 0: BottomBar Điện thoại | 1: Menu điều hướng & Nhãn

    fun isTabSupportedInMode(tab: DashboardTab, mode: CheDoVanHanh): Boolean {
        if (isShopMode && tab == DashboardTab.DAT_TRUOC) return false
        return when (tab) {
            DashboardTab.DAT_TRUOC -> if (mode == OperatingMode.cheDo) OperatingMode.datTruoc else TinhNang.DAT_TRUOC.macDinh(mode)
            DashboardTab.KHO_VAT_LIEU -> if (mode == OperatingMode.cheDo) OperatingMode.hienKho else (
                TinhNang.DINH_LUONG.macDinh(mode) || TinhNang.DEM_TON.macDinh(mode) || TinhNang.KHO_NANG_CAO.macDinh(mode)
            )
            else -> true
        }
    }

    val editableTabs = remember(isShopMode) {
        DashboardTab.entries.filter { t ->
            !(isShopMode && t == DashboardTab.DAT_TRUOC)
        }
    }

    val draftLabels = remember {
        mutableStateMapOf<String, String>().apply {
            DashboardTab.entries.forEach { t ->
                put(t.name, ThemePreferences.getCustomMenuLabel(t.name).orEmpty())
            }
        }
    }

    fun saveAllLabels(showToast: Boolean) {
        ThemePreferences.saveAllCustomMenuLabels(draftLabels.toMap())
        if (showToast) {
            onShowFlash(
                "ĐÃ LƯU CẤU HÌNH ĐIỀU HƯỚNG",
                "Đã lưu nhãn hiển thị và cấu hình BottomBar / Menu!"
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val cleanedDraft = draftLabels.toMap()
                .mapValues { it.value.trim() }
                .filterValues { it.isNotEmpty() }
            if (cleanedDraft != ThemePreferences.customMenuLabels) {
                ThemePreferences.saveAllCustomMenuLabels(draftLabels.toMap())
            }
        }
    }

    fun modeTabDefaultLabel(tab: DashboardTab, compact: Boolean): String {
        return defaultTabDisplayLabel(
            tab = tab,
            compact = compact,
            isBanHangDon = configMode == CheDoVanHanh.BAN_HANG_DON,
            isChiBanHang = configMode == CheDoVanHanh.CHI_BAN_HANG,
            isShopMode = isShopMode
        )
    }

    fun isMenuShown(tab: DashboardTab): Boolean {
        if (tab == DashboardTab.CAI_DAT || tab == DashboardTab.SAN_BAI) return true
        return isTabSupportedInMode(tab, configMode) && ThemePreferences.isMenuTabVisible(tab.name, configMode)
    }

    fun isBottomBarShown(tab: DashboardTab): Boolean {
        if (tab == DashboardTab.SAN_BAI) return true
        return isTabSupportedInMode(tab, configMode) &&
            ThemePreferences.isMenuTabVisible(tab.name, configMode) &&
            ThemePreferences.isBottomBarTabVisible(tab.name, configMode)
    }

    val bottomCandidateOrder = remember {
        listOf(
            DashboardTab.SAN_BAI,
            DashboardTab.THUC_DON,
            DashboardTab.KHUYEN_MAI,
            DashboardTab.KHO_VAT_LIEU,
            DashboardTab.CHI_PHI,
            DashboardTab.NHAN_SU,
            DashboardTab.BAO_CAO,
            DashboardTab.DAT_TRUOC,
            DashboardTab.CAI_DAT
        )
    }
    val activeBottomBarTabs = remember(
        configMode,
        isShopMode,
        OperatingMode.flags,
        ThemePreferences.hiddenMenuTabsByMode,
        ThemePreferences.hiddenBottomBarTabsByMode
    ) {
        bottomCandidateOrder.filter { t ->
            !(isShopMode && t == DashboardTab.DAT_TRUOC) && isBottomBarShown(t)
        }.take(4)
    }

    val shownCount = if (targetArea == 0) activeBottomBarTabs.size else editableTabs.count { isMenuShown(it) }
    val modeHasCustomVisibility = configMode.code in ThemePreferences.hiddenMenuTabsByMode ||
        configMode.code in ThemePreferences.hiddenBottomBarTabsByMode
    val hasAnyLabelCustomization = ThemePreferences.customMenuLabels.isNotEmpty() ||
        draftLabels.values.any { it.isNotBlank() }

    val hasUnsavedLabelChanges = remember(ThemePreferences.customMenuLabels, draftLabels.toMap()) {
        val cleanedDraft = draftLabels.toMap()
            .mapValues { it.value.trim() }
            .filterValues { it.isNotEmpty() }
        cleanedDraft != ThemePreferences.customMenuLabels
    }

    SectionCard(
        title = if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) "BottomBar & Menu điều hướng" else "BottomBar & Menu theo chế độ",
        icon = "🧭",
        trailing = if (targetArea == 0) "Đáy: ${activeBottomBarTabs.size}/4 + Thêm" else "Menu: $shownCount mục"
    ) {
        // 1. Chọn chế độ vận hành cần cấu hình riêng (ẩn khi khóa chế độ Production đơn giản)
        if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CheDoVanHanh.entries.forEach { mode ->
                    val isCurrentActive = mode == OperatingMode.cheDo
                    FilterPill(
                        label = buildString {
                            append("${mode.icon} ${mode.shortTitle}")
                            if (isCurrentActive) append(" • Đang dùng")
                        },
                        selected = configMode == mode,
                        onClick = { configMode = mode }
                    )
                }
            }
        }

        // 2. Chọn vùng điều hướng riêng: Thanh đáy Điện thoại (BottomBar) vs Menu điều hướng & Nhãn
        Surface(
            shape = RoundedCornerShape(11.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val areas = listOf(
                    0 to "📱 BottomBar Điện thoại",
                    1 to "📋 Menu & Đặt nhãn"
                )
                areas.forEach { (idx, title) ->
                    val sel = targetArea == idx
                    Surface(
                        onClick = { targetArea = idx },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = title,
                            fontSize = 12.5.sp,
                            fontWeight = if (sel) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (sel) Color.White else PosColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp)
                        )
                    }
                }
            }
        }

        if (targetArea == 0) {
            // ================= TAB 0: BOTTOMBAR ĐIỆN THOẠI THEO CHẾ ĐỘ =================
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                bottomCandidateOrder.filter { !(isShopMode && it == DashboardTab.DAT_TRUOC) }.forEach { tab ->
                    val isLockedPrimary = tab == DashboardTab.SAN_BAI
                    val supportedByMode = isTabSupportedInMode(tab, configMode)
                    val checked = isBottomBarShown(tab)
                    val isInTop4 = tab in activeBottomBarTabs
                    val displayName = draftLabels[tab.name]?.trim()?.takeIf { it.isNotEmpty() }
                        ?: modeTabDefaultLabel(tab, compact = true)

                    Surface(
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(
                            alpha = if (checked) 0.30f else 0.14f
                        ),
                        border = BorderStroke(
                            0.7.dp,
                            if (isInTop4) MaterialTheme.colorScheme.primary.copy(alpha = 0.40f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        if (isInTop4) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = displayName,
                                    tint = if (isInTop4) MaterialTheme.colorScheme.primary else PosColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = displayName,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (checked) MaterialTheme.colorScheme.onSurface else PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = when {
                                        isInTop4 -> "Hiện trên thanh đáy (Vị trí ${activeBottomBarTabs.indexOf(tab) + 1})"
                                        checked && !isInTop4 -> "Đã đủ 4 nút chính • Tự nằm trong nút Thêm"
                                        !supportedByMode -> "Đang tắt theo tính năng ${configMode.shortTitle}"
                                        else -> "Ẩn khỏi thanh đáy (vẫn mở được trong nút Thêm)"
                                    },
                                    fontSize = 11.sp,
                                    color = if (isInTop4) PosColors.EmeraldDark else PosColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isLockedPrimary) {
                                StatusPill(
                                    text = "Chính",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontSize = 10.5f
                                )
                            } else {
                                Switch(
                                    checked = checked,
                                    enabled = canManageSystem && (supportedByMode || configMode == OperatingMode.cheDo),
                                    onCheckedChange = { turnOn ->
                                        if (turnOn && configMode == OperatingMode.cheDo && ServerConfigSync.canChangeModeOnThisDevice) {
                                            if (tab == DashboardTab.DAT_TRUOC && !OperatingMode.datTruoc) {
                                                OperatingMode.setFlag(TinhNang.DAT_TRUOC, true)
                                            } else if (tab == DashboardTab.KHO_VAT_LIEU && !OperatingMode.hienKho) {
                                                OperatingMode.setFlag(TinhNang.DEM_TON, true)
                                            }
                                        }
                                        ThemePreferences.setBottomBarTabVisible(tab.name, turnOn, configMode)
                                        onShowFlash(
                                            if (turnOn) "ĐÃ GHIM LÊN BOTTOMBAR" else "ĐÃ ẨN KHỎI BOTTOMBAR",
                                            "${configMode.shortTitle}: '$displayName'"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            if (modeHasCustomVisibility) {
                OutlinedButton(
                    onClick = {
                        ThemePreferences.resetModeNavigationCustomizations(configMode)
                        onShowFlash(
                            "ĐÃ KHÔI PHỤC MẶC ĐỊNH",
                            "Đã đặt lại BottomBar & Menu mặc định cho ${configMode.shortTitle}!"
                        )
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().height(42.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Về mặc định ${configMode.shortTitle}",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        } else {
            // ================= TAB 1: MENU ĐIỀU HƯỚNG & ĐẶT NHÃN THEO CHẾ ĐỘ =================
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                editableTabs.forEach { tab ->
                    val isLockedAlwaysOn = tab == DashboardTab.CAI_DAT || tab == DashboardTab.SAN_BAI
                    val supportedByMode = isTabSupportedInMode(tab, configMode)
                    val isShown = isMenuShown(tab)
                    val defaultLabel = modeTabDefaultLabel(tab, compact = false)
                    val currentDraft = draftLabels[tab.name].orEmpty()

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(
                            alpha = if (isShown) 0.28f else 0.14f
                        ),
                        border = BorderStroke(
                            0.5.dp,
                            if (isShown) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        if (isShown) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = defaultLabel,
                                    tint = if (isShown) MaterialTheme.colorScheme.primary else PosColors.TextMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            OutlinedTextField(
                                value = currentDraft,
                                onValueChange = { draftLabels[tab.name] = it },
                                label = {
                                    Text(
                                        text = "Mặc định: $defaultLabel",
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                placeholder = {
                                    Text(
                                        text = defaultLabel,
                                        fontSize = 13.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                trailingIcon = if (currentDraft.isNotBlank()) {
                                    {
                                        IconButton(
                                            onClick = {
                                                draftLabels[tab.name] = ""
                                                ThemePreferences.setCustomMenuLabel(tab.name, "")
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.RestartAlt,
                                                contentDescription = "Về tên mặc định",
                                                tint = PosColors.TextMuted,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                } else null,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { saveAllLabels(showToast = true) }),
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            )

                            if (isLockedAlwaysOn) {
                                StatusPill(
                                    text = "Luôn hiện",
                                    color = PosColors.Slate,
                                    fontSize = 10.5f
                                )
                            } else {
                                Switch(
                                    checked = isShown,
                                    enabled = canManageSystem && (supportedByMode || configMode == OperatingMode.cheDo),
                                    onCheckedChange = { turnOn ->
                                        if (turnOn && configMode == OperatingMode.cheDo && ServerConfigSync.canChangeModeOnThisDevice) {
                                            if (tab == DashboardTab.DAT_TRUOC && !OperatingMode.datTruoc) {
                                                OperatingMode.setFlag(TinhNang.DAT_TRUOC, true)
                                            } else if (tab == DashboardTab.KHO_VAT_LIEU && !OperatingMode.hienKho) {
                                                OperatingMode.setFlag(TinhNang.DEM_TON, true)
                                            }
                                        }
                                        ThemePreferences.setMenuTabVisible(tab.name, turnOn, configMode)
                                        val shownTitle = currentDraft.trim().ifBlank { defaultLabel }
                                        onShowFlash(
                                            if (turnOn) "ĐÃ HIỆN TRONG MENU" else "ĐÃ ẨN KHỎI MENU",
                                            "${configMode.shortTitle}: '$shownTitle'"
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (modeHasCustomVisibility || hasAnyLabelCustomization) {
                    OutlinedButton(
                        onClick = {
                            ThemePreferences.resetModeNavigationCustomizations(configMode)
                            if (hasAnyLabelCustomization) {
                                ThemePreferences.saveAllCustomMenuLabels(emptyMap())
                                DashboardTab.entries.forEach { t -> draftLabels[t.name] = "" }
                            }
                            onShowFlash(
                                "ĐÃ KHÔI PHỤC MẶC ĐỊNH",
                                "Đã đặt lại Menu & nhãn mặc định cho ${configMode.shortTitle}!"
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Về mặc định", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                Button(
                    onClick = { saveAllLabels(showToast = true) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (hasUnsavedLabelChanges) PosColors.Emerald else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1f).height(44.dp)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (hasUnsavedLabelChanges) "Lưu nhãn vừa đổi" else "Lưu nhãn Menu",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
