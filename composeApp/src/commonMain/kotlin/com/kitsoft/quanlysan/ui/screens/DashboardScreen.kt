package com.kitsoft.quanlysan.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.ai.AiQuickAction
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanConnectionState
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.data.lan.PosOutbox
import com.kitsoft.quanlysan.model.D_NHANVIEN
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.StaffRole
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.DisplayMode
import com.kitsoft.quanlysan.theme.EntityNameSize
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.theme.headerGradientBrush
import com.kitsoft.quanlysan.ui.components.AppUpdateDialog
import com.kitsoft.quanlysan.ui.components.BackupSyncDialog
import com.kitsoft.quanlysan.ui.components.ConnectionLoadingDialog
import com.kitsoft.quanlysan.ui.components.DialogThemMonDichVu
import com.kitsoft.quanlysan.ui.components.DialogThemSuaVatTu
import com.kitsoft.quanlysan.ui.components.FlashLoadingOverlay
import com.kitsoft.quanlysan.ui.components.KhuyenMaiTabContent
import com.kitsoft.quanlysan.ui.components.LanHostQrDialog
import com.kitsoft.quanlysan.ui.components.LicenseActivationDialog
import com.kitsoft.quanlysan.ui.components.LicenseStatusAndAdBanner
import com.kitsoft.quanlysan.ui.components.PosChatbotPanel
import com.kitsoft.quanlysan.ui.components.ServerConfigDialog
import com.kitsoft.quanlysan.ui.components.rememberPosChatbotState
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.license.LicensePlan
import com.kitsoft.quanlysan.ui.design.AppHeader
import com.kitsoft.quanlysan.ui.design.DeviceProfile
import com.kitsoft.quanlysan.ui.design.EntityAvatar
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.HeaderIconButton
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.ui.design.leftEdgeSwipeBack
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalDrag
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalScroll
import com.kitsoft.quanlysan.ui.design.swipeRightToDismiss
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class DashboardTab(val label: String, val shortLabel: String, val icon: ImageVector, val emoji: String) {
    SAN_BAI("Sân bãi", "Sơ đồ", Icons.Default.GridView, "🪑"),
    DAT_TRUOC("Đặt trước", "Đặt trước", Icons.Default.CalendarToday, "📅"),
    THUC_DON("Thực đơn", "Thực đơn", Icons.Default.Coffee, "☕"),
    KHUYEN_MAI("Khuyến mãi", "Khuyến mãi", Icons.Default.LocalOffer, "🎁"),
    KHO_VAT_LIEU("Tồn kho", "Tồn kho", Icons.Default.Inventory2, "📦"),
    CHI_PHI("Chi phí", "Chi phí", Icons.Default.AccountBalanceWallet, "💸"),
    NHAN_SU("Quản lý nhân viên", "Nhân viên", Icons.Default.Groups, "👥"),
    BAO_CAO("Báo cáo", "Báo cáo", Icons.Default.BarChart, "📊"),
    CAI_DAT("Cài đặt", "Cài đặt", Icons.Default.Settings, "⚙️")
}

internal fun defaultTabDisplayLabel(
    tab: DashboardTab,
    compact: Boolean = false,
    isBanHangDon: Boolean = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON,
    isChiBanHang: Boolean = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHI_BAN_HANG,
    isShopMode: Boolean = AppConfig.isShopMode,
    isBanMode: Boolean = ThemePreferences.tenDonVi.equals("Bàn", ignoreCase = true),
    canManageStaffOrThu: Boolean = SessionManager.hasPermission(StaffPermission.QUAN_LY_THU_NHAN_VIEN) ||
        SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
): String {
    return when (tab) {
        DashboardTab.SAN_BAI -> when {
            isBanHangDon -> if (compact) "Hóa đơn" else "Bán hàng đơn"
            isChiBanHang -> if (compact) "Bán hàng" else "Chỉ bán hàng"
            isShopMode -> if (compact) "Bán hàng" else "Đơn bán hàng"
            isBanMode -> "Sơ đồ bàn"
            compact -> "Sân bãi"
            else -> "Sơ đồ sân"
        }
        DashboardTab.THUC_DON -> if (isShopMode) "Hàng hóa" else tab.label
        DashboardTab.KHO_VAT_LIEU -> "Tồn kho"
        DashboardTab.NHAN_SU -> when {
            SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU) ->
                if (compact) "Nhân viên" else "Quản lý nhân viên"
            canManageStaffOrThu ->
                if (compact) "Thu NV" else "Quản lý thu NV"
            else ->
                if (compact) "Sổ thu tôi" else "Sổ thu cá nhân"
        }
        else -> if (compact) tab.shortLabel else tab.label
    }
}

internal fun resolveTabDisplayLabel(
    tab: DashboardTab,
    compact: Boolean = false,
    isBanHangDon: Boolean = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON,
    isChiBanHang: Boolean = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHI_BAN_HANG,
    isShopMode: Boolean = AppConfig.isShopMode,
    isBanMode: Boolean = ThemePreferences.tenDonVi.equals("Bàn", ignoreCase = true),
    canManageStaffOrThu: Boolean = SessionManager.hasPermission(StaffPermission.QUAN_LY_THU_NHAN_VIEN) ||
        SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
): String {
    val custom = ThemePreferences.getCustomMenuLabel(tab.name)
    if (!custom.isNullOrBlank()) return custom
    return defaultTabDisplayLabel(
        tab = tab,
        compact = compact,
        isBanHangDon = isBanHangDon,
        isChiBanHang = isChiBanHang,
        isShopMode = isShopMode,
        isBanMode = isBanMode,
        canManageStaffOrThu = canManageStaffOrThu
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    repository: SanRepository = remember { SanRepository() }
) {
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var currentTab by remember { mutableStateOf(DashboardTab.SAN_BAI) }
    val snackbarHostState = remember { SnackbarHostState() }

    val sans by repository.sanList.collectAsState()
    val datSanList by repository.datSanList.collectAsState()
    val khuyenMaiList by repository.khuyenMaiList.collectAsState()
    val staffSummaries by NhanSuRepository.staffSummaries.collectAsState()
    val activeCount = remember(sans) { sans.count { it.tinhTrang == TinhTrangSan.DANG_THUE } }
    val activePromoCount = remember(khuyenMaiList) { khuyenMaiList.count { it.dangBat } }
    val unpaidStaffCount = remember(staffSummaries) { staffSummaries.count { it.tienMatChuaNop > 0L } }

    var isSideDrawerExpanded by remember { mutableStateOf(true) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showPhoneMoreSheet by remember { mutableStateOf(false) }
    var showStaffPermissionsDialog by remember { mutableStateOf(false) }
    var showModePickerDialog by remember { mutableStateOf(false) }
    var showHostQrDialog by remember { mutableStateOf(false) }
    var showClientConnectDialog by remember { mutableStateOf(false) }
    var showQuickAddMonDialog by remember { mutableStateOf(false) }
    var quickAddMonTen by remember { mutableStateOf("") }
    var quickAddMonDvt by remember { mutableStateOf("") }
    var quickAddMonLoai by remember { mutableStateOf("") }
    var quickAddMonGia by remember { mutableStateOf<String?>(null) }
    var quickAddMonFocusPrice by remember { mutableStateOf(false) }
    var quickAddMonDvtHint by remember { mutableStateOf("") }
    var showQuickAddVatTuDialog by remember { mutableStateOf(false) }
    var openStaffCreateSignal by remember { mutableStateOf(0) }
    var showLicenseDialog by remember { mutableStateOf(false) }
    var showAppUpdateDialog by remember { mutableStateOf(false) }
    var showAiChatbotPanel by remember { mutableStateOf(false) }
    var isFloorReorderActive by remember { mutableStateOf(false) }
    val chatbotState = rememberPosChatbotState()
    var overlayOrderSan by remember { mutableStateOf<SanModel?>(null) }
    var overlayThanhToanSan by remember { mutableStateOf<SanModel?>(null) }
    val currentOrdersMap by repository.currentOrders.collectAsState()

    val isShopMode = AppConfig.isShopMode
    val isBanHangDon = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON
    val isChiBanHang = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHI_BAN_HANG
    val isBanMode = ThemePreferences.tenDonVi.equals("Bàn", ignoreCase = true)
    val canManageSystem = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
    val canManageThuNv = SessionManager.hasPermission(StaffPermission.QUAN_LY_THU_NHAN_VIEN)
    val canViewGeneralReport = SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG)

    val activeMode = OperatingMode.cheDo
    val visibleNavTabs = remember(isShopMode, canManageSystem, activeMode, OperatingMode.flags, ThemePreferences.hiddenMenuTabsByMode) {
        DashboardTab.entries.filter { t ->
            val okShop = !(isShopMode && t == DashboardTab.DAT_TRUOC)
            val okSys = !(t == DashboardTab.CAI_DAT && !canManageSystem)
            okShop && okSys && isTabEnabledByMode(t, canManageSystem) && ThemePreferences.isMenuTabVisible(t.name, activeMode)
        }
    }

    LaunchedEffect(Unit) {
        com.kitsoft.quanlysan.update.AppUpdateService.ensureLoaded()
        repository.refreshKhuyenMai()
    }

    LaunchedEffect(SessionManager.currentUser?.tenDangNhap) {
        NhanSuRepository.refreshAll()
    }

    // Phân hệ đang mở bị ẩn (do Chế độ vận hành hoặc người dùng tắt ẩn trong Cài đặt) -> tự chuyển sang phân hệ đang hiển thị đầu tiên
    LaunchedEffect(visibleNavTabs) {
        if (currentTab !in visibleNavTabs) {
            currentTab = visibleNavTabs.firstOrNull() ?: DashboardTab.CAI_DAT
        }
    }

    // Lần đầu sử dụng trên Máy quầy / máy dùng SQLite: hỏi chọn Chế độ Đơn giản hay Chuyên nghiệp
    val showChonCheDoLanDau = !OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE &&
        !OperatingMode.daChonCheDo &&
        com.kitsoft.quanlysan.data.ServerConfigSync.canChangeModeOnThisDevice &&
        canManageSystem

    LaunchedEffect(Unit) {
        repository.realtimeNotification.collect { msg ->
            snackbarHostState.showSnackbar(
                message = msg,
                duration = SnackbarDuration.Short
            )
        }
    }

    var flashVisible by remember { mutableStateOf(false) }
    var flashTitle by remember { mutableStateOf("ĐANG TẢI DỮ LIỆU") }
    var flashSub by remember { mutableStateOf("Vui lòng chờ trong giây lát...") }
    var flashIcon by remember { mutableStateOf("⚡") }

    fun triggerFlash(title: String, sub: String, icon: String = "⚡") {
        if (!ThemePreferences.showFlashOverlay) return
        flashTitle = title
        flashSub = sub
        flashIcon = icon
        flashVisible = true
        coroutineScope.launch {
            delay(320)
            flashVisible = false
        }
    }

    fun tabDisplayLabel(tab: DashboardTab, compact: Boolean = false): String {
        return resolveTabDisplayLabel(
            tab = tab,
            compact = compact,
            isBanHangDon = isBanHangDon,
            isChiBanHang = isChiBanHang,
            isShopMode = isShopMode,
            isBanMode = isBanMode,
            canManageStaffOrThu = canManageThuNv || canManageSystem
        )
    }

    fun selectTab(tab: DashboardTab) {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (tab == DashboardTab.CAI_DAT && !canManageSystem) {
            triggerFlash("KHÔNG ĐỦ QUYỀN", "Chỉ Quản lý mới được thay đổi cài đặt hệ thống!", "🔒")
            return
        }
        if (currentTab != tab) {
            currentTab = tab
            val label = tabDisplayLabel(tab)
            val icon = when (tab) {
                DashboardTab.SAN_BAI -> when {
                    isBanHangDon -> "🧾"
                    isChiBanHang -> "💰"
                    isShopMode -> "🛍️"
                    isBanMode -> "☕"
                    else -> "🏟️"
                }
                else -> tab.emoji
            }
            triggerFlash("CHUYỂN PHÂN HỆ", "Đang mở $label...", icon)
        }
    }

    val openModePickerAction: () -> Unit = {
        if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
            if (com.kitsoft.quanlysan.data.ServerConfigSync.canChangeModeOnThisDevice && canManageSystem) {
                showModePickerDialog = true
            } else if (canManageSystem) {
                selectTab(DashboardTab.CAI_DAT)
            }
        }
    }

    fun handleAiQuickAction(act: AiQuickAction, closePanelOnPhone: Boolean = false) {
        when (act.actionId) {
            "DIALOG_QR_KET_NOI" -> {
                if (!LicenseManager.currentStatus.canSelectServer) {
                    if (canManageSystem) selectTab(DashboardTab.CAI_DAT)
                    triggerFlash("TÍNH NĂNG BẢN PRO", "Chọn & kết nối Máy chủ nằm trong Cài đặt và chỉ mở cho Phiên bản Pro!", "🔒")
                } else if (LanHostPlatform.canHostServer) {
                    showHostQrDialog = true
                } else if (canManageSystem) {
                    selectTab(DashboardTab.CAI_DAT)
                } else {
                    showClientConnectDialog = true
                }
            }
            "DIALOG_THEM_MON" -> {
                if (SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)) {
                    val presetTen = act.payload["tenFood"].orEmpty()
                    val presetDvt = act.payload["dviTinh"].orEmpty()
                    val presetLoai = act.payload["loai"].orEmpty()
                    val hasPreset = presetTen.isNotBlank()
                    quickAddMonTen = presetTen
                    quickAddMonDvt = presetDvt
                    quickAddMonLoai = presetLoai
                    quickAddMonGia = if (hasPreset) act.payload["donGia"] ?: "" else null
                    quickAddMonFocusPrice = act.payload["focusPrice"].equals("true", ignoreCase = true)
                    quickAddMonDvtHint = act.payload["dvtHint"].orEmpty()
                    if (!hasPreset && act.targetTabCode.equals("THUC_DON", ignoreCase = true)) {
                        selectTab(DashboardTab.THUC_DON)
                    }
                    showQuickAddMonDialog = true
                } else {
                    triggerFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền thêm món/hàng!", "🔒")
                }
            }
            "DIALOG_THEM_VAT_LIEU" -> {
                if (SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO) || SessionManager.hasPermission(StaffPermission.NHAP_KHO)) {
                    selectTab(DashboardTab.KHO_VAT_LIEU)
                    coroutineScope.launch { KhoRepository.refreshAll() }
                    showQuickAddVatTuDialog = true
                } else {
                    triggerFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền thêm vật liệu kho!", "🔒")
                }
            }
            "DIALOG_THEM_NHAN_VIEN" -> {
                if (canManageSystem) {
                    selectTab(DashboardTab.NHAN_SU)
                    openStaffCreateSignal++
                } else {
                    triggerFlash("KHÔNG ĐỦ QUYỀN", "Chỉ Quản lý mới được thêm nhân viên mới!", "🔒")
                }
            }
            "DIALOG_APP_UPDATE" -> {
                showAppUpdateDialog = true
            }
            "DIALOG_LICENSE" -> {
                showLicenseDialog = true
            }
            "OPEN_DOWNLOAD_CURRENT", "OPEN_DOWNLOAD_WINDOWS", "OPEN_DOWNLOAD_ANDROID", "OPEN_DOWNLOAD_IOS" -> {
                val targetPlat = when (act.actionId) {
                    "OPEN_DOWNLOAD_WINDOWS" -> com.kitsoft.quanlysan.AppDistributionPlatform.WINDOWS
                    "OPEN_DOWNLOAD_ANDROID" -> com.kitsoft.quanlysan.AppDistributionPlatform.ANDROID
                    "OPEN_DOWNLOAD_IOS" -> com.kitsoft.quanlysan.AppDistributionPlatform.IOS
                    else -> com.kitsoft.quanlysan.update.AppUpdateService.activePlatform
                }
                val url = com.kitsoft.quanlysan.update.AppUpdateService.getDownloadWebUrl(targetPlat)
                val opened = com.kitsoft.quanlysan.update.AppUpdatePlatform.openExternalUrl(url)
                if (opened) {
                    triggerFlash("MỞ TRANG TẢI ${targetPlat.shortBadge.uppercase()}", url, "🌐")
                } else {
                    showAppUpdateDialog = true
                    triggerFlash("CHƯA MỞ ĐƯỢC TRÌNH DUYỆT", url, "⚠️")
                }
            }
            else -> {
                if (act.targetTabCode.isNotBlank()) {
                    val target = DashboardTab.entries.firstOrNull { it.name.equals(act.targetTabCode, ignoreCase = true) }
                    if (target != null) selectTab(target)
                }
            }
        }
        if (closePanelOnPhone) {
            showAiChatbotPanel = false
        }
    }

    Row(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
        when (windowInfo.profile) {
            // =====================================================================
            // 1. MÁY TÍNH (DESKTOP): SIDEBAR TRÁI ĐÓNG/MỞ + HEADER GRADIENT NAVY
            // =====================================================================
            DeviceProfile.DESKTOP -> {
                val drawerWidth by animateDpAsState(
                    targetValue = if (isSideDrawerExpanded) 244.dp else 74.dp,
                    animationSpec = tween(durationMillis = 220)
                )
                Row(modifier = Modifier.fillMaxSize()) {
                    if (!isBanHangDon) {
                        Surface(
                            modifier = Modifier.width(drawerWidth).fillMaxHeight(),
                            color = MaterialTheme.colorScheme.surface,
                            shadowElevation = 0.dp
                        ) {
                            DesktopLeftSidebar(
                                isExpanded = isSideDrawerExpanded,
                                currentTab = currentTab,
                                isBanMode = isBanMode,
                                isShopMode = isShopMode,
                                canManageSystem = canManageSystem,
                                unpaidStaffCount = if (canManageThuNv) unpaidStaffCount else 0,
                                tabLabelProvider = { t -> tabDisplayLabel(t, compact = false) },
                                activeCount = activeCount,
                                totalCount = sans.size,
                                bookingCount = datSanList.size,
                                activePromoCount = activePromoCount,
                                onToggleExpand = { isSideDrawerExpanded = !isSideDrawerExpanded },
                                onSelectTab = { selectTab(it) },
                                onOpenBackup = { if (canManageSystem) showBackupDialog = true },
                                onLogout = { SessionManager.logout() }
                            )
                        }
                        VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        DashboardMainBody(
                            profile = DeviceProfile.DESKTOP,
                            currentTab = currentTab,
                            headerTitle = tabDisplayLabel(currentTab),
                            headerSubtitle = "",
                            isDrawerExpanded = isSideDrawerExpanded,
                            isBanMode = isBanMode,
                            bookingCount = datSanList.size,
                            repository = repository,
                            snackbarHostState = snackbarHostState,
                            onToggleSidebar = if (isBanHangDon) null else ({ isSideDrawerExpanded = !isSideDrawerExpanded }),
                            onSelectTab = { selectTab(it) },
                            onOpenBackup = { showBackupDialog = true },
                            onOpenHostQr = { showHostQrDialog = true },
                            onOpenStaffPermissions = { showStaffPermissionsDialog = true },
                            onOpenModePicker = openModePickerAction,
                            onOpenLicense = { showLicenseDialog = true },
                            onOpenAppUpdate = { showAppUpdateDialog = true },
                            isAiChatbotOpen = showAiChatbotPanel,
                            onToggleAiChatbot = { showAiChatbotPanel = !showAiChatbotPanel },
                            onOpenMoreSheet = { showPhoneMoreSheet = true },
                            onOpenQuickOrder = { overlayOrderSan = it },
                            onOpenThanhToan = { overlayThanhToanSan = it },
                            onShowFlash = { t, s, i -> triggerFlash(t, s, i) },
                            isFloorReorderActive = isFloorReorderActive,
                            onFloorReorderChanged = { isFloorReorderActive = it },
                            openStaffCreateSignal = openStaffCreateSignal
                        )
                    }
                }
            }

            // =====================================================================
            // 2. MÁY TÍNH BẢNG (TABLET): NAVIGATION RAIL DỌC TRÁI (CHUẨN MOBILE PRO)
            // =====================================================================
            DeviceProfile.TABLET -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    if (!isBanHangDon) {
                        TabletNavigationRail(
                            currentTab = currentTab,
                            isBanMode = isBanMode,
                            isShopMode = isShopMode,
                            canManageSystem = canManageSystem,
                            unpaidStaffCount = if (canManageThuNv) unpaidStaffCount else 0,
                            tabLabelProvider = { t -> tabDisplayLabel(t, compact = true) },
                            activeCount = activeCount,
                            bookingCount = datSanList.size,
                            onSelectTab = { selectTab(it) },
                            onOpenBackup = { if (canManageSystem) showBackupDialog = true },
                            onLogout = { SessionManager.logout() }
                        )
                        VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        DashboardMainBody(
                            profile = DeviceProfile.TABLET,
                            currentTab = currentTab,
                            headerTitle = tabDisplayLabel(currentTab),
                            headerSubtitle = "",
                            isDrawerExpanded = false,
                            isBanMode = isBanMode,
                            bookingCount = datSanList.size,
                            repository = repository,
                            snackbarHostState = snackbarHostState,
                            onToggleSidebar = null,
                            onSelectTab = { selectTab(it) },
                            onOpenBackup = { showBackupDialog = true },
                            onOpenHostQr = { showHostQrDialog = true },
                            onOpenStaffPermissions = { showStaffPermissionsDialog = true },
                            onOpenModePicker = openModePickerAction,
                            onOpenLicense = { showLicenseDialog = true },
                            onOpenAppUpdate = { showAppUpdateDialog = true },
                            isAiChatbotOpen = showAiChatbotPanel,
                            onToggleAiChatbot = { showAiChatbotPanel = !showAiChatbotPanel },
                            onOpenMoreSheet = { showPhoneMoreSheet = true },
                            onOpenQuickOrder = { overlayOrderSan = it },
                            onOpenThanhToan = { overlayThanhToanSan = it },
                            onShowFlash = { t, s, i -> triggerFlash(t, s, i) },
                            isFloorReorderActive = isFloorReorderActive,
                            onFloorReorderChanged = { isFloorReorderActive = it },
                            openStaffCreateSignal = openStaffCreateSignal
                        )
                    }
                }
            }

            // =====================================================================
            // 3. ĐIỆN THOẠI (PHONE): HEADER GRADIENT NAVY + THANH ĐÁY 5 NÚT RỘNG RÃI
            // =====================================================================
            DeviceProfile.PHONE -> {
                DashboardMainBody(
                    profile = DeviceProfile.PHONE,
                    currentTab = currentTab,
                    headerTitle = tabDisplayLabel(currentTab),
                    headerSubtitle = "",
                    isDrawerExpanded = false,
                    isBanMode = isBanMode,
                    bookingCount = datSanList.size,
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onToggleSidebar = null,
                    onSelectTab = { selectTab(it) },
                    onOpenBackup = { showBackupDialog = true },
                    onOpenHostQr = { showHostQrDialog = true },
                    onOpenStaffPermissions = { showStaffPermissionsDialog = true },
                    onOpenModePicker = openModePickerAction,
                    onOpenLicense = { showLicenseDialog = true },
                    onOpenAppUpdate = { showAppUpdateDialog = true },
                    isAiChatbotOpen = showAiChatbotPanel,
                    onToggleAiChatbot = { showAiChatbotPanel = !showAiChatbotPanel },
                    onOpenMoreSheet = { showPhoneMoreSheet = true },
                    onOpenQuickOrder = { overlayOrderSan = it },
                    onOpenThanhToan = { overlayThanhToanSan = it },
                    onShowFlash = { t, s, i -> triggerFlash(t, s, i) },
                    phoneActiveCount = activeCount,
                    isFloorReorderActive = isFloorReorderActive,
                    onFloorReorderChanged = { isFloorReorderActive = it },
                    openStaffCreateSignal = openStaffCreateSignal
                )
            }
        }

        // Màn hình Gọi món nhanh & Thanh toán hiển thị trực tiếp trong Window chính của Activity
        // để nhận đủ statusBarsPadding & navigationBarsPadding trên Android (kèm vuốt từ mép trái để quay lại như smartphone)
        if (overlayOrderSan != null) {
            val canAccessCheckout = SessionManager.hasPermission(StaffPermission.TINH_TIEN) ||
                SessionManager.hasPermission(StaffPermission.TAM_THU) ||
                SessionManager.hasPermission(StaffPermission.THU_TIEN)
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .leftEdgeSwipeBack(onBack = { overlayOrderSan = null }),
                color = MaterialTheme.colorScheme.background
            ) {
                MenuQuickSelectScreen(
                    repository = repository,
                    targetSan = overlayOrderSan,
                    onShowFlash = { t, s -> triggerFlash(t, s, "🛒") },
                    onDismiss = { overlayOrderSan = null },
                    onOpenThanhToan = if (canAccessCheckout) {
                        { target ->
                            val latestSan = sans.firstOrNull { it.idBan == target.idBan } ?: target
                            overlayOrderSan = null
                            overlayThanhToanSan = latestSan
                        }
                    } else null,
                    onOrderConfirmed = { _, _ -> overlayOrderSan = null }
                )
            }
        }

        if (overlayThanhToanSan != null) {
            val targetSan = sans.firstOrNull { it.idBan == overlayThanhToanSan!!.idBan } ?: overlayThanhToanSan!!
            val orders = currentOrdersMap[targetSan.idBan] ?: emptyList()
            val canOrder = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .leftEdgeSwipeBack(onBack = { overlayThanhToanSan = null }),
                color = MaterialTheme.colorScheme.background
            ) {
                ThanhToanScreen(
                    san = targetSan,
                    orders = orders,
                    repository = repository,
                    onDismiss = { overlayThanhToanSan = null },
                    onConfirmThanhToan = { _ ->
                        overlayThanhToanSan = null
                        triggerFlash("THANH TOÁN HOÀN TẤT", "Đã thu tiền và chuyển ${ThemePreferences.tenDonViThuong} về trạng thái Trống", "✅")
                    },
                    onInTamTinh = {
                        if (ShopPreferences.usePrinter) {
                            triggerFlash("PHIẾU TẠM TÍNH", "Đang xuất phiếu tạm tính ${targetSan.tenBan}...", "🖨️")
                        } else {
                            triggerFlash("ĐÃ CHỐT TÍNH TIỀN", "Đã chốt tạm tính ${targetSan.tenBan}", "🧾")
                        }
                    },
                    onOpenQuickOrder = if (canOrder) {
                        { s ->
                            val latestSan = sans.firstOrNull { it.idBan == s.idBan } ?: s
                            overlayThanhToanSan = null
                            overlayOrderSan = latestSan
                        }
                    } else null
                )
            }
        }

        FlashLoadingOverlay(
            visible = flashVisible,
            title = flashTitle,
            subtitle = flashSub,
            icon = flashIcon
        )

            // Trên Điện thoại: mở Panel AI trượt gắn sát mép phải (không dùng Dialog giữa màn hình)
            if (windowInfo.profile == DeviceProfile.PHONE) {
                Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = showAiChatbotPanel,
                        enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                        exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth(0.90f)
                                .widthIn(max = 380.dp)
                                .fillMaxHeight()
                                .swipeRightToDismiss(thresholdDp = 64.dp, onDismiss = { showAiChatbotPanel = false })
                        ) {
                            VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            PosChatbotPanel(
                                state = chatbotState,
                                repository = repository,
                                showExpandToggle = false,
                                onClose = { showAiChatbotPanel = false },
                                onQuickAction = { act -> handleAiQuickAction(act, closePanelOnPhone = true) },
                                onShowFlash = { t, s -> triggerFlash(t, s, "🤖") },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                        }
                    }
                }
            }
        }

        // Trên Máy tính & Tablet: Ghim cố định Panel Chatbot bên phải để thao tác song song toàn bộ màn hình chính
        if (windowInfo.profile != DeviceProfile.PHONE) {
            AnimatedVisibility(
                visible = showAiChatbotPanel,
                enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut()
            ) {
                val panelWidth by animateDpAsState(
                    targetValue = when {
                        chatbotState.isWideExpanded -> 500.dp
                        windowInfo.profile == DeviceProfile.DESKTOP -> 390.dp
                        else -> 340.dp
                    },
                    animationSpec = tween(durationMillis = 200)
                )
                Row(modifier = Modifier.fillMaxHeight()) {
                    VerticalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    PosChatbotPanel(
                        state = chatbotState,
                        repository = repository,
                        showExpandToggle = true,
                        onClose = { showAiChatbotPanel = false },
                        onQuickAction = { act -> handleAiQuickAction(act, closePanelOnPhone = false) },
                        onShowFlash = { t, s -> triggerFlash(t, s, "🤖") },
                        modifier = Modifier
                            .width(panelWidth)
                            .fillMaxHeight()
                    )
                }
            }
        }
    }

    if (showPhoneMoreSheet) {
        PhoneMoreMenuSheet(
            currentTab = currentTab,
            isBanHangDon = isBanHangDon,
            bookingCount = datSanList.size,
            activePromoCount = activePromoCount,
            unpaidStaffCount = if (canManageThuNv) unpaidStaffCount else 0,
            canManageSystem = canManageSystem,
            canManageThuNv = canManageThuNv,
            canViewGeneralReport = canViewGeneralReport,
            onDismiss = { showPhoneMoreSheet = false },
            onSelectTab = { tab ->
                showPhoneMoreSheet = false
                selectTab(tab)
            },
            onOpenStaffPermissions = {
                showPhoneMoreSheet = false
                showStaffPermissionsDialog = true
            },
            onOpenLicense = {
                showPhoneMoreSheet = false
                showLicenseDialog = true
            },
            onOpenAppUpdate = {
                showPhoneMoreSheet = false
                showAppUpdateDialog = true
            },
            onOpenBackup = {
                showPhoneMoreSheet = false
                if (canManageSystem) showBackupDialog = true
            },
            onOpenModePicker = {
                showPhoneMoreSheet = false
                if (com.kitsoft.quanlysan.data.ServerConfigSync.canChangeModeOnThisDevice && canManageSystem) {
                    showModePickerDialog = true
                } else if (canManageSystem) {
                    selectTab(DashboardTab.CAI_DAT)
                }
            },
            onLogout = {
                showPhoneMoreSheet = false
                SessionManager.logout()
            }
        )
    }

    if (showBackupDialog) {
        BackupSyncDialog(
            onDismissRequest = { showBackupDialog = false },
            onDataChanged = {
                coroutineScope.launch {
                    repository.refreshData()
                }
            }
        )
    }

    val isRepoConnecting by repository.isConnectingAction.collectAsState()
    val repoConnectingMsg by repository.connectingActionMessage.collectAsState()

    ConnectionLoadingDialog(
        visible = isRepoConnecting,
        title = "Đang kết nối Máy quầy",
        message = repoConnectingMsg.ifBlank { "Đang kiểm tra kết nối Wi-Fi và đồng bộ dữ liệu với Máy chủ..." }
    )

    if (showHostQrDialog) {
        LanHostQrDialog(
            onDismissRequest = { showHostQrDialog = false },
            onOpenSettings = {
                showHostQrDialog = false
                selectTab(DashboardTab.CAI_DAT)
            }
        )
    }

    if (showClientConnectDialog) {
        ServerConfigDialog(
            onDismissRequest = { showClientConnectDialog = false },
            onConfigApplied = {
                showClientConnectDialog = false
                coroutineScope.launch { repository.refreshData() }
                triggerFlash("ĐÃ CẬP NHẬT KẾT NỐI", "Đã lưu cấu hình kết nối Máy chủ Quầy!", "📡")
            }
        )
    }

    if (showQuickAddMonDialog) {
        DialogThemMonDichVu(
            repository = repository,
            initialTenMon = quickAddMonTen,
            initialDviTinh = quickAddMonDvt,
            initialLoai = quickAddMonLoai,
            initialDonGia = quickAddMonGia,
            autoFocusPrice = quickAddMonFocusPrice,
            dvtHint = quickAddMonDvtHint,
            onDismissRequest = {
                showQuickAddMonDialog = false
                quickAddMonTen = ""
                quickAddMonDvt = ""
                quickAddMonLoai = ""
                quickAddMonGia = null
                quickAddMonFocusPrice = false
                quickAddMonDvtHint = ""
            },
            onMonCreated = { tenMon ->
                showQuickAddMonDialog = false
                quickAddMonTen = ""
                quickAddMonDvt = ""
                quickAddMonLoai = ""
                quickAddMonGia = null
                quickAddMonFocusPrice = false
                quickAddMonDvtHint = ""
                triggerFlash("ĐÃ THÊM MÓN MỚI", "Món '$tenMon' đã được lưu vào thực đơn!", "☕")
                coroutineScope.launch { repository.refreshData() }
            }
        )
    }

    if (showQuickAddVatTuDialog) {
        val vtList by KhoRepository.vatTuList.collectAsState()
        val nhomGoiY = remember(vtList) {
            vtList.map { it.tenNhom.trim() }.filter { it.isNotBlank() }.distinct().sorted()
        }
        DialogThemSuaVatTu(
            vatTu = null,
            nhomGoiY = nhomGoiY,
            onDismissRequest = { showQuickAddVatTuDialog = false },
            onSaved = { saved ->
                showQuickAddVatTuDialog = false
                triggerFlash("ĐÃ THÊM VẬT LIỆU", "Đã thêm '${saved.tenVtu}' vào kho!", "📦")
                coroutineScope.launch { KhoRepository.refreshAll() }
            }
        )
    }

    if (showLicenseDialog) {
        LicenseActivationDialog(
            onDismiss = { showLicenseDialog = false },
            onShowFlash = { t, s -> triggerFlash(t, s, "🔑") }
        )
    }

    if (showAppUpdateDialog) {
        AppUpdateDialog(
            onDismissRequest = { showAppUpdateDialog = false },
            onShowFlash = { t, s -> triggerFlash(t, s, "🔄") }
        )
    }

    if (showStaffPermissionsDialog) {
        val currentStaff = SessionManager.currentUser
        if (currentStaff != null) {
            StaffCurrentPermissionsDialog(
                user = currentStaff,
                onDismiss = { showStaffPermissionsDialog = false }
            )
        }
    }

    if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE && (showChonCheDoLanDau || showModePickerDialog)) {
        com.kitsoft.quanlysan.ui.components.DialogChonCheDoVanHanh(
            isFirstRun = showChonCheDoLanDau && !showModePickerDialog,
            repository = repository,
            onDismiss = {
                if (showChonCheDoLanDau) OperatingMode.markChosen()
                showModePickerDialog = false
            },
            onChosen = { mode ->
                showModePickerDialog = false
                triggerFlash("ĐÃ ÁP DỤNG ${mode.shortTitle.uppercase()}", mode.description, mode.icon)
            }
        )
    }
}

// =============================================================================
// KHUNG NỘI DUNG CHÍNH + TOP HEADER GRADIENT + BOTTOM BAR ĐIỆN THOẠI (5 MỤC)
// =============================================================================

@Composable
private fun DashboardMainBody(
    profile: DeviceProfile,
    currentTab: DashboardTab,
    headerTitle: String,
    headerSubtitle: String,
    isDrawerExpanded: Boolean,
    isBanMode: Boolean,
    bookingCount: Int,
    repository: SanRepository,
    snackbarHostState: SnackbarHostState,
    onToggleSidebar: (() -> Unit)?,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenBackup: () -> Unit,
    onOpenHostQr: () -> Unit,
    onOpenStaffPermissions: () -> Unit,
    onOpenModePicker: () -> Unit,
    onOpenLicense: () -> Unit,
    onOpenAppUpdate: () -> Unit,
    isAiChatbotOpen: Boolean,
    onToggleAiChatbot: () -> Unit,
    onOpenMoreSheet: () -> Unit,
    onOpenQuickOrder: (SanModel) -> Unit,
    onOpenThanhToan: (SanModel) -> Unit,
    onShowFlash: (title: String, sub: String, icon: String) -> Unit,
    phoneActiveCount: Int = 0,
    isFloorReorderActive: Boolean = false,
    onFloorReorderChanged: (Boolean) -> Unit = {},
    openStaffCreateSignal: Int = 0
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isCompactHeader = profile == DeviceProfile.PHONE
    val isMediumFoldableHeader = profile == DeviceProfile.TABLET && windowInfo.widthDp < 960.dp
    val isFullDesktopHeader = !isCompactHeader && !isMediumFoldableHeader

    val canViewGeneralReport = SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG)
    val isShopMode = AppConfig.isShopMode
    val isBanHangDon = OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON
    val isBanHangDonSheet = isBanHangDon && currentTab == DashboardTab.SAN_BAI
    val banHangDonHeaderController = remember { BanHangDonHeaderController() }
    val canManageSystemLocal = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
    val canManageCatalogLocal = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val menuList by repository.menuList.collectAsState()
    val activeMode = OperatingMode.cheDo
    val primaryPhoneTabs = remember(
        canViewGeneralReport,
        canManageSystemLocal,
        isShopMode,
        activeMode,
        OperatingMode.flags,
        ThemePreferences.hiddenMenuTabsByMode,
        ThemePreferences.hiddenBottomBarTabsByMode
    ) {
        val candidateOrder = listOf(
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
        candidateOrder.filter { t ->
            val okShop = !(isShopMode && t == DashboardTab.DAT_TRUOC)
            val okRep = !(t == DashboardTab.BAO_CAO && !canViewGeneralReport)
            val okSys = !(t == DashboardTab.CAI_DAT && !canManageSystemLocal)
            okShop && okRep && okSys &&
                isTabEnabledByMode(t, canManageSystemLocal) &&
                ThemePreferences.isMenuTabVisible(t.name, activeMode) &&
                ThemePreferences.isBottomBarTabVisible(t.name, activeMode)
        }.take(4)
    }
    val isMoreTabActive = currentTab !in primaryPhoneTabs

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            AppHeader(
                title = when {
                    isBanHangDonSheet && windowInfo.isFoldableCover -> ""
                    isBanHangDonSheet && isCompactHeader -> "Hóa đơn"
                    else -> headerTitle
                },
                subtitle = headerSubtitle.takeIf { it.isNotBlank() },
                onBack = if (isBanHangDon && currentTab != DashboardTab.SAN_BAI) {
                    { onSelectTab(DashboardTab.SAN_BAI) }
                } else null,
                leadingEmoji = if (profile != DeviceProfile.DESKTOP || isBanHangDon) {
                    if (currentTab == DashboardTab.SAN_BAI) {
                        when (OperatingMode.cheDo) {
                            com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON -> "🧾"
                            com.kitsoft.quanlysan.config.CheDoVanHanh.CHI_BAN_HANG -> "💰"
                            else -> if (isBanMode) "☕" else "🏟️"
                        }
                    } else currentTab.emoji
                } else null,
                navigationIcon = if (onToggleSidebar != null && !isBanHangDon) {
                    {
                        IconButton(
                            onClick = onToggleSidebar,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = if (isDrawerExpanded) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                                contentDescription = "Đóng / Mở thanh bên",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                } else null,
                actions = {
                    // 1. DẢI IP MÁY CHỦ NỘI BỘ TRÊN MÁY TÍNH (ẩn ở chế độ Bán hàng đơn để top bar gọn)
                    val headerLicSt by LicenseManager.statusFlow.collectAsState()
                    if (!isBanHangDon && isFullDesktopHeader && headerLicSt.canSelectServer && LanHostPlatform.canHostServer && (AppConfig.serverType == ServerType.SQLITE_LOCAL || LanServerConfig.enabled)) {
                        val isHostRunning by LanHostPlatform.isRunningFlow.collectAsState()
                        val hostPort by LanHostPlatform.runningPortFlow.collectAsState()
                        val hostIps by LanHostPlatform.localIpsFlow.collectAsState()
                        val hostClients by LanHostPlatform.connectedClientsFlow.collectAsState()
                        val primaryIp = hostIps.firstOrNull().orEmpty().ifBlank { "127.0.0.1" }

                        Surface(
                            onClick = onOpenHostQr,
                            shape = RoundedCornerShape(20.dp),
                            color = if (isHostRunning) PosColors.Emerald.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (isHostRunning) PosColors.Emerald.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (isHostRunning) Icons.Default.QrCode2 else Icons.Default.Dns,
                                    contentDescription = "IP Máy chủ & Mã QR",
                                    tint = if (isHostRunning) PosColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isHostRunning) {
                                        "IP: $primaryIp:$hostPort • PIN ${LanServerConfig.pin} (${hostClients.size} ĐT)"
                                    } else {
                                        "IP: $primaryIp • Bật Máy chủ"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isHostRunning) PosColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    // 2. CHỈ BÁO TRẠNG THÁI SSE & MÓN LƯU TẠM TRÊN ĐIỆN THOẠI NỐI MÁY QUẦY
                    if (AppConfig.serverType == ServerType.MAY_QUAY) {
                        val st = LanConnectionState.status
                        val outboxCount = PosOutbox.items.size
                        val pillColor = when (st) {
                            LanConnectionState.Status.DA_KET_NOI -> PosColors.Emerald
                            LanConnectionState.Status.MAT_KET_NOI -> PosColors.Rose
                            else -> PosColors.Amber
                        }
                        Surface(
                            onClick = { repository.reconnectMayQuayNow() },
                            shape = RoundedCornerShape(20.dp),
                            color = pillColor.copy(alpha = 0.13f),
                            border = BorderStroke(1.dp, pillColor.copy(alpha = 0.40f)),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = if (windowInfo.isFoldableCover) 6.dp else 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(st.icon, fontSize = 11.sp)
                                if (!windowInfo.isFoldableCover) {
                                    Text(
                                        text = buildString {
                                            append(
                                                when (st) {
                                                    LanConnectionState.Status.DA_KET_NOI -> if (isCompactHeader) "Quầy" else "Đã nối Quầy"
                                                    LanConnectionState.Status.MAT_KET_NOI -> "Mất nối"
                                                    else -> "Đang nối"
                                                }
                                            )
                                            if (outboxCount > 0) append(" ($outboxCount)")
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = pillColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    if (!isBanHangDon && AppConfig.serverType == ServerType.SQLITE_LOCAL && !isCompactHeader) {
                        if (!isBanHangDon && isFullDesktopHeader) {
                            Surface(
                                onClick = onOpenBackup,
                                shape = RoundedCornerShape(20.dp),
                                color = PosColors.Emerald.copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.32f)),
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Backup, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Sao lưu", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Emerald)
                                }
                            }
                        } else {
                            HeaderIconButton(
                                icon = Icons.Default.Backup,
                                contentDescription = "Sao lưu / Máy chủ",
                                onClick = onOpenBackup
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                    }

                    if (!isBanHangDon && isFullDesktopHeader && AppConfig.serverType != ServerType.MAY_QUAY) {
                        val licSt by LicenseManager.statusFlow.collectAsState()
                        val cloudAcc by com.kitsoft.quanlysan.license.LicenseCloudService.accountStateFlow.collectAsState()
                        val licAccent = when {
                            licSt.isClockTampered -> PosColors.Rose
                            licSt.isPaidActive -> PosColors.Emerald
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            onClick = onOpenLicense,
                            shape = RoundedCornerShape(20.dp),
                            color = licAccent.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, licAccent.copy(alpha = 0.36f)),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = when {
                                    licSt.isClockTampered -> "⛔ Lùi giờ"
                                    !cloudAcc?.displayIdentifier.isNullOrBlank() -> "👤 ${cloudAcc!!.displayIdentifier}"
                                    licSt.effectivePlan == LicensePlan.LIFETIME -> "✅ Đang hoạt động"
                                    licSt.isPaidActive -> "✅ Còn ${licSt.daysRemaining}N"
                                    else -> "👤 Tài khoản"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = licAccent,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE && (isFullDesktopHeader || (isMediumFoldableHeader && windowInfo.widthDp >= 720.dp))) {
                        val canOpenSetting = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
                        Surface(
                            onClick = { if (canOpenSetting) onOpenModePicker() },
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Text(
                                text = "${OperatingMode.cheDo.icon} ${OperatingMode.cheDo.shortTitle}" +
                                    if (OperatingMode.soTuyChinh > 0) " •" else "",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }

                    if (!isBanHangDon && isFullDesktopHeader) {
                        val updateRes = com.kitsoft.quanlysan.update.AppUpdateService.lastResult
                        val hasNewUpdate = updateRes.status == com.kitsoft.quanlysan.update.UpdateCheckStatus.UPDATE_AVAILABLE
                        Surface(
                            onClick = onOpenAppUpdate,
                            shape = RoundedCornerShape(20.dp),
                            color = if (hasNewUpdate) PosColors.Emerald.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (hasNewUpdate) PosColors.Emerald.copy(alpha = 0.38f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (hasNewUpdate) "⬆️" else "v",
                                    fontSize = if (hasNewUpdate) 10.5.sp else 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasNewUpdate) PosColors.Emerald else PosColors.TextMuted
                                )
                                Text(
                                    text = "${com.kitsoft.quanlysan.update.AppUpdateService.currentVersion} • ${updateRes.platform.shortBadge}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (hasNewUpdate) PosColors.Emerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    if (!isBanHangDonSheet || !isCompactHeader) {
                        Surface(
                            onClick = onToggleAiChatbot,
                            shape = RoundedCornerShape(20.dp),
                            color = if (isAiChatbotOpen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                            border = BorderStroke(
                                1.dp,
                                if (isAiChatbotOpen) MaterialTheme.colorScheme.primary.copy(alpha = 0.42f) else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.padding(end = if (isCompactHeader) 4.dp else 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    horizontal = if (windowInfo.isFoldableCover || isBanHangDonSheet) 7.dp else if (isCompactHeader) 8.dp else 10.dp,
                                    vertical = 5.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text("🤖", fontSize = 12.sp)
                                if (!windowInfo.isFoldableCover && !isBanHangDonSheet) {
                                    Text(
                                        text = if (isFullDesktopHeader) "Trợ lý AI" else "AI",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isAiChatbotOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    val user = SessionManager.currentUser
                    if (!isBanHangDon && isFullDesktopHeader && user != null) {
                        val roleBadgeColor = Color(user.role.badgeColorHex)
                        val shortRole = user.role.shortTitle()
                        Surface(
                            onClick = onOpenStaffPermissions,
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = roleBadgeColor.copy(alpha = 0.14f),
                                    border = BorderStroke(0.8.dp, roleBadgeColor.copy(alpha = 0.35f))
                                ) {
                                    Text(
                                        text = "${user.role.icon} $shortRole",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = roleBadgeColor,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = user.tenNhanVien,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 140.dp)
                                )
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Xem quyền hạn",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    } else if (!isFullDesktopHeader || isBanHangDon) {
                        HeaderIconButton(
                            icon = Icons.Default.Tune,
                            contentDescription = "Tiện ích & Cài đặt",
                            onClick = onOpenMoreSheet
                        )
                    }

                    // Góc riêng các nút thao tác Hóa đơn trên thanh Top Bar (Bán hàng đơn)
                    if (isBanHangDonSheet) {
                        Spacer(Modifier.width(if (isCompactHeader) 4.dp else 8.dp))
                        BanHangDonTopBarCorner(
                            controller = banHangDonHeaderController,
                            compact = isCompactHeader || windowInfo.widthDp < 900.dp
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (profile == DeviceProfile.PHONE) {
                Surface(
                    shadowElevation = 0.dp,
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets(0, 0, 0, 0)
                        ) {
                        primaryPhoneTabs.forEach { tab ->
                            val isSelected = currentTab == tab
                            val label = resolveTabDisplayLabel(tab = tab, compact = true, isShopMode = isShopMode, isBanMode = isBanMode)
                            NavigationBarItem(
                                selected = isSelected,
                                onClick = { onSelectTab(tab) },
                                icon = {
                                    if (tab == DashboardTab.SAN_BAI && phoneActiveCount > 0) {
                                        BadgedBox(
                                            badge = {
                                                Badge(containerColor = PosColors.Emerald, contentColor = Color.White) {
                                                    Text("$phoneActiveCount", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                        ) {
                                            Icon(tab.icon, contentDescription = label)
                                        }
                                    } else {
                                        Icon(tab.icon, contentDescription = label)
                                    }
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = if (windowInfo.isFoldableCover) 9.5.sp else 11.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = PosColors.TextSecondary,
                                    unselectedTextColor = PosColors.TextSecondary
                                )
                            )
                        }

                        // Nút thứ 5: Thêm (mở Đặt trước, Cài đặt, Sao lưu, Cỡ chữ, Đăng xuất)
                        NavigationBarItem(
                            selected = isMoreTabActive,
                            onClick = onOpenMoreSheet,
                            icon = {
                                if (bookingCount > 0) {
                                    BadgedBox(
                                        badge = {
                                            Badge(containerColor = PosColors.Amber, contentColor = Color.White) {
                                                Text("$bookingCount", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Apps, contentDescription = "Thêm")
                                    }
                                } else {
                                    Icon(Icons.Default.Apps, contentDescription = "Thêm")
                                }
                            },
                            label = {
                                Text(
                                    text = if (isMoreTabActive) resolveTabDisplayLabel(currentTab, compact = true, isShopMode = isShopMode, isBanMode = isBanMode) else "Thêm",
                                    fontSize = if (windowInfo.isFoldableCover) 9.5.sp else 11.sp,
                                    fontWeight = if (isMoreTabActive) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = PosColors.TextSecondary,
                                unselectedTextColor = PosColors.TextSecondary
                            )
                        )
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .consumeWindowInsets(paddingValues)
        ) {
            LicenseStatusAndAdBanner(onOpenLicenseDialog = onOpenLicense)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                @Composable
                fun renderDashboardTab(tab: DashboardTab) {
                    when (tab) {
                        DashboardTab.SAN_BAI -> when (OperatingMode.cheDo) {
                            com.kitsoft.quanlysan.config.CheDoVanHanh.BAN_HANG_DON -> {
                                BanHangDonScreen(
                                    repository = repository,
                                    onShowFlash = { title, sub -> onShowFlash(title, sub, "🧾") },
                                    headerController = banHangDonHeaderController
                                )
                            }
                            com.kitsoft.quanlysan.config.CheDoVanHanh.CHI_BAN_HANG -> {
                                ChiBanHangScreen(
                                    repository = repository,
                                    onShowFlash = { title, sub -> onShowFlash(title, sub, "💰") }
                                )
                            }
                            else -> {
                                SanBaiScreen(
                                    repository = repository,
                                    onShowFlash = { title, sub -> onShowFlash(title, sub, if (isBanMode) "☕" else "🏟️") },
                                    onOpenQuickOrder = onOpenQuickOrder,
                                    onOpenThanhToan = onOpenThanhToan,
                                    onReorderModeChanged = onFloorReorderChanged
                                )
                            }
                        }
                        DashboardTab.DAT_TRUOC -> DatSanScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "📅") }
                        )
                        DashboardTab.THUC_DON -> MenuScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "☕") },
                            onNavigateToKho = if (OperatingMode.hienKho && ThemePreferences.isMenuTabVisible(DashboardTab.KHO_VAT_LIEU.name)) {
                                { onSelectTab(DashboardTab.KHO_VAT_LIEU) }
                            } else null
                        )
                        DashboardTab.KHUYEN_MAI -> KhuyenMaiTabContent(
                            repository = repository,
                            menuList = menuList,
                            canManageCatalog = canManageCatalogLocal,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "🎁") },
                            modifier = Modifier.fillMaxSize()
                        )
                        DashboardTab.KHO_VAT_LIEU -> KhoVatLieuScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "📦") }
                        )
                        DashboardTab.CHI_PHI -> ChiPhiScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "💸") }
                        )
                        DashboardTab.NHAN_SU -> NhanSuThuScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "👥") },
                            openStaffCreateSignal = openStaffCreateSignal
                        )
                        DashboardTab.BAO_CAO -> BaoCaoScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "📊") }
                        )
                        DashboardTab.CAI_DAT -> SettingScreen(
                            repository = repository,
                            onShowFlash = { title, sub -> onShowFlash(title, sub, "⚙️") }
                        )
                    }
                }

                if (profile == DeviceProfile.PHONE) {
                    val swipeTabs = remember(isShopMode, canManageSystemLocal, canViewGeneralReport, activeMode, OperatingMode.flags, ThemePreferences.hiddenMenuTabsByMode) {
                        DashboardTab.entries.filter { t ->
                            val okShop = !(isShopMode && t == DashboardTab.DAT_TRUOC)
                            val okSys = !(t == DashboardTab.CAI_DAT && !canManageSystemLocal)
                            val okRep = !(t == DashboardTab.BAO_CAO && !canViewGeneralReport)
                            okShop && okSys && okRep && isTabEnabledByMode(t, canManageSystemLocal) && ThemePreferences.isMenuTabVisible(t.name, activeMode)
                        }
                    }
                    val targetIdx = swipeTabs.indexOf(currentTab).coerceAtLeast(0)
                    val pagerState = rememberPagerState(
                        initialPage = targetIdx,
                        pageCount = { swipeTabs.size.coerceAtLeast(1) }
                    )

                    LaunchedEffect(targetIdx, swipeTabs.size) {
                        if (pagerState.currentPage != targetIdx && targetIdx in swipeTabs.indices) {
                            pagerState.animateScrollToPage(targetIdx)
                        }
                    }
                    LaunchedEffect(pagerState.settledPage, swipeTabs) {
                        val settledTab = swipeTabs.getOrNull(pagerState.settledPage)
                        if (settledTab != null && settledTab != currentTab) {
                            onSelectTab(settledTab)
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        beyondViewportPageCount = 0,
                        userScrollEnabled = !isFloorReorderActive,
                        key = { swipeTabs.getOrNull(it)?.name ?: "tab_$it" },
                        modifier = Modifier
                            .fillMaxSize()
                            .smartphoneHorizontalDrag(
                                state = pagerState,
                                enabled = !isFloorReorderActive,
                                deferWhenChildHorizontalActive = true
                            )
                    ) { page ->
                        val tab = swipeTabs.getOrNull(page) ?: DashboardTab.SAN_BAI
                        Box(modifier = Modifier.fillMaxSize()) {
                            renderDashboardTab(tab)
                        }
                    }
                } else {
                    renderDashboardTab(currentTab)
                }
            }
        }
    }
}

// =============================================================================
// DESKTOP LEFT SIDEBAR (ĐÓNG / MỞ MƯỢT MÀ + PHONG CÁCH NAVY POS)
// =============================================================================

@Composable
private fun DesktopLeftSidebar(
    isExpanded: Boolean,
    currentTab: DashboardTab,
    isBanMode: Boolean,
    isShopMode: Boolean,
    canManageSystem: Boolean,
    unpaidStaffCount: Int,
    tabLabelProvider: (DashboardTab) -> String,
    activeCount: Int,
    totalCount: Int,
    bookingCount: Int,
    activePromoCount: Int = 0,
    onToggleExpand: () -> Unit,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenBackup: () -> Unit,
    onLogout: () -> Unit
) {
    val activeMode = OperatingMode.cheDo
    val visibleTabs = remember(isShopMode, canManageSystem, activeMode, OperatingMode.flags, ThemePreferences.hiddenMenuTabsByMode) {
        DashboardTab.entries.filter { t ->
            val okShop = !(isShopMode && t == DashboardTab.DAT_TRUOC)
            val okSys = !(t == DashboardTab.CAI_DAT && !canManageSystem)
            okShop && okSys && isTabEnabledByMode(t, canManageSystem) && ThemePreferences.isMenuTabVisible(t.name, activeMode)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f).smartphoneVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Khối Thương hiệu phẳng nhẹ nhàng đồng bộ thanh tiêu đề
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = if (isExpanded) 14.dp else 10.dp, vertical = 12.dp)
                ) {
                    if (isExpanded) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(11.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (isShopMode) "🛍️" else if (isBanMode) "☕" else "🏟️", fontSize = 19.sp)
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = ShopPreferences.shopName.ifBlank { "QUẢN LÝ POS" },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${AppConfig.serverType.icon} ${AppConfig.serverType.shortLabel}",
                                    color = PosColors.TextMuted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Surface(
                                onClick = onToggleExpand,
                                shape = RoundedCornerShape(11.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(if (isShopMode) "🛍️" else if (isBanMode) "☕" else "🏟️", fontSize = 19.sp)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            }

            Spacer(Modifier.height(4.dp))

            AnimatedVisibility(visible = isExpanded) {
                Text(
                    text = "PHÂN HỆ QUẢN LÝ",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color = PosColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp)
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = if (isExpanded) 10.dp else 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                visibleTabs.forEach { tab ->
                    val isSelected = currentTab == tab
                    val displayLabel = tabLabelProvider(tab)
                    val badgeText = when (tab) {
                        DashboardTab.SAN_BAI -> if (totalCount > 0) "$activeCount/$totalCount" else null
                        DashboardTab.DAT_TRUOC -> if (bookingCount > 0) "$bookingCount" else null
                        DashboardTab.KHUYEN_MAI -> if (activePromoCount > 0) "$activePromoCount" else null
                        DashboardTab.NHAN_SU -> if (unpaidStaffCount > 0) "$unpaidStaffCount chưa nộp" else null
                        else -> null
                    }
                    val badgeAccent = when {
                        tab == DashboardTab.SAN_BAI && activeCount > 0 -> PosColors.Emerald
                        tab == DashboardTab.KHUYEN_MAI && activePromoCount > 0 -> PosColors.Rose
                        tab == DashboardTab.NHAN_SU && unpaidStaffCount > 0 -> PosColors.Amber
                        else -> MaterialTheme.colorScheme.primary
                    }

                    Surface(
                        onClick = { onSelectTab(tab) },
                        shape = RoundedCornerShape(11.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)) else null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isExpanded) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = displayLabel,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = displayLabel,
                                    fontSize = 13.5.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (badgeText != null) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                        } else {
                                            badgeAccent.copy(alpha = 0.14f)
                                        },
                                        border = BorderStroke(0.8.dp, badgeAccent.copy(alpha = 0.28f))
                                    ) {
                                        Text(
                                            text = badgeText,
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = badgeAccent,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = displayLabel,
                                    tint = if (isSelected) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Phần chân Sidebar: Sao lưu & Tài khoản
        Column(
            modifier = Modifier.padding(horizontal = if (isExpanded) 10.dp else 8.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (canManageSystem) {
                Surface(
                    onClick = onOpenBackup,
                    shape = RoundedCornerShape(10.dp),
                    color = PosColors.EmeraldBg,
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.30f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isExpanded) 10.dp else 0.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (isExpanded) Arrangement.Start else Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Backup,
                            contentDescription = "Sao lưu dữ liệu",
                            tint = PosColors.EmeraldDark,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isExpanded) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Sao lưu dữ liệu",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.EmeraldDark,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            val user = SessionManager.currentUser
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isExpanded) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        EntityAvatar(
                            name = user?.tenNhanVien ?: "QL",
                            size = 32.dp
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user?.tenNhanVien ?: "Quản lý",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Cơ sở: ${user?.maQuan ?: "QUAN01"}",
                                fontSize = 10.5.sp,
                                color = PosColors.TextMuted
                            )
                        }
                        IconButton(onClick = onLogout, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Logout,
                                contentDescription = "Đăng xuất",
                                tint = PosColors.Rose,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onLogout() }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Đăng xuất",
                            tint = PosColors.Rose,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// TABLET NAVIGATION RAIL (GỌN GÀNG CHO MÁY TÍNH BẢNG / MÀN HÌNH GẬP)
// =============================================================================

@Composable
private fun TabletNavigationRail(
    currentTab: DashboardTab,
    isBanMode: Boolean,
    isShopMode: Boolean,
    canManageSystem: Boolean,
    unpaidStaffCount: Int,
    tabLabelProvider: (DashboardTab) -> String,
    activeCount: Int,
    bookingCount: Int,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenBackup: () -> Unit,
    onLogout: () -> Unit
) {
    val activeMode = OperatingMode.cheDo
    val visibleTabs = remember(isShopMode, canManageSystem, activeMode, OperatingMode.flags, ThemePreferences.hiddenMenuTabsByMode) {
        DashboardTab.entries.filter { t ->
            val okShop = !(isShopMode && t == DashboardTab.DAT_TRUOC)
            val okSys = !(t == DashboardTab.CAI_DAT && !canManageSystem)
            okShop && okSys && isTabEnabledByMode(t, canManageSystem) && ThemePreferences.isMenuTabVisible(t.name, activeMode)
        }
    }
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        header = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(if (isShopMode) "🛍️" else if (isBanMode) "☕" else "🏟️", fontSize = 21.sp)
                }
            }
        }
    ) {
        Column(
            modifier = Modifier.weight(1f).smartphoneVerticalScroll(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            visibleTabs.forEach { tab ->
                val isSelected = currentTab == tab
                val label = tabLabelProvider(tab)
                NavigationRailItem(
                    selected = isSelected,
                    onClick = { onSelectTab(tab) },
                    icon = {
                        when {
                            tab == DashboardTab.SAN_BAI && activeCount > 0 -> BadgedBox(
                                badge = {
                                    Badge(containerColor = PosColors.Emerald, contentColor = Color.White) {
                                        Text("$activeCount", fontSize = 9.sp)
                                    }
                                }
                            ) { Icon(tab.icon, contentDescription = label) }

                            tab == DashboardTab.DAT_TRUOC && bookingCount > 0 -> BadgedBox(
                                badge = {
                                    Badge(containerColor = PosColors.Amber, contentColor = Color.White) {
                                        Text("$bookingCount", fontSize = 9.sp)
                                    }
                                }
                            ) { Icon(tab.icon, contentDescription = label) }

                            tab == DashboardTab.NHAN_SU && unpaidStaffCount > 0 -> BadgedBox(
                                badge = {
                                    Badge(containerColor = PosColors.Rose, contentColor = Color.White) {
                                        Text("$unpaidStaffCount", fontSize = 9.sp)
                                    }
                                }
                            ) { Icon(tab.icon, contentDescription = label) }

                            else -> Icon(tab.icon, contentDescription = label)
                        }
                    },
                    label = {
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    colors = NavigationRailItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.primary,
                        selectedTextColor = MaterialTheme.colorScheme.primary,
                        indicatorColor = MaterialTheme.colorScheme.primaryContainer
                    )
                )
            }
        }

        IconButton(onClick = onOpenBackup) {
            Icon(Icons.Default.Backup, contentDescription = "Sao lưu", tint = PosColors.Emerald)
        }
        IconButton(onClick = onLogout, modifier = Modifier.padding(bottom = 8.dp)) {
            Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Đăng xuất", tint = PosColors.Rose)
        }
    }
}

// =============================================================================
// MENU SHEET MỞ RỘNG TRÊN ĐIỆN THOẠI (ĐẶT TRƯỚC, CÀI ĐẶT, CỠ CHỮ NHANH, SAO LƯU)
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PhoneMoreMenuSheet(
    currentTab: DashboardTab,
    isBanHangDon: Boolean = false,
    bookingCount: Int,
    activePromoCount: Int = 0,
    unpaidStaffCount: Int,
    canManageSystem: Boolean,
    canManageThuNv: Boolean,
    canViewGeneralReport: Boolean,
    onDismiss: () -> Unit,
    onSelectTab: (DashboardTab) -> Unit,
    onOpenStaffPermissions: () -> Unit,
    onOpenLicense: () -> Unit,
    onOpenAppUpdate: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenModePicker: () -> Unit,
    onLogout: () -> Unit
) {
    val user = SessionManager.currentUser
    val licSt by LicenseManager.statusFlow.collectAsState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Thẻ thông tin nhân viên & cơ sở (chạm để xem quyền hạn tài khoản)
            PosCard(
                onClick = if (user != null) onOpenStaffPermissions else null,
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EntityAvatar(name = user?.tenNhanVien ?: "QL", size = 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = user?.tenNhanVien ?: "Quản lý ca",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${ShopPreferences.shopName} • ${user?.role?.shortTitle() ?: "NV"}",
                            fontSize = 12.sp,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    StatusPill(
                        text = AppConfig.serverType.shortLabel,
                        color = PosColors.Blue
                    )
                }
            }

            // Khi ẩn thanh menu trái (Bán hàng đơn), hiển thị thêm lối vào nhanh Hóa đơn & Hàng hóa
            if (isBanHangDon) {
                MoreSheetActionRow(
                    emoji = "🧾",
                    title = resolveTabDisplayLabel(DashboardTab.SAN_BAI),
                    selected = currentTab == DashboardTab.SAN_BAI,
                    onClick = { onSelectTab(DashboardTab.SAN_BAI) }
                )
                if (ThemePreferences.isMenuTabVisible(DashboardTab.THUC_DON.name)) {
                    MoreSheetActionRow(
                        emoji = "☕",
                        title = resolveTabDisplayLabel(DashboardTab.THUC_DON),
                        selected = currentTab == DashboardTab.THUC_DON,
                        onClick = { onSelectTab(DashboardTab.THUC_DON) }
                    )
                }
            }

            // Các phân hệ bổ sung trên Điện thoại (tự tôn trọng cấu hình Ẩn/Hiện Menu theo chế độ & Nhãn tùy chỉnh)
            if (ThemePreferences.isMenuTabVisible(DashboardTab.KHUYEN_MAI.name)) {
                MoreSheetActionRow(
                    emoji = "🎁",
                    title = resolveTabDisplayLabel(DashboardTab.KHUYEN_MAI),
                    subtitle = "",
                    badge = if (activePromoCount > 0) "$activePromoCount đang bật" else null,
                    selected = currentTab == DashboardTab.KHUYEN_MAI,
                    onClick = { onSelectTab(DashboardTab.KHUYEN_MAI) }
                )
            }

            if (OperatingMode.hienKho && ThemePreferences.isMenuTabVisible(DashboardTab.KHO_VAT_LIEU.name)) {
                MoreSheetActionRow(
                    emoji = "📦",
                    title = resolveTabDisplayLabel(DashboardTab.KHO_VAT_LIEU),
                    selected = currentTab == DashboardTab.KHO_VAT_LIEU,
                    onClick = { onSelectTab(DashboardTab.KHO_VAT_LIEU) }
                )
            }

            if (ThemePreferences.isMenuTabVisible(DashboardTab.CHI_PHI.name)) {
                MoreSheetActionRow(
                    emoji = "💸",
                    title = resolveTabDisplayLabel(DashboardTab.CHI_PHI),
                    selected = currentTab == DashboardTab.CHI_PHI,
                    onClick = { onSelectTab(DashboardTab.CHI_PHI) }
                )
            }

            if (ThemePreferences.isMenuTabVisible(DashboardTab.NHAN_SU.name) && isTabEnabledByMode(DashboardTab.NHAN_SU, canManageSystem)) {
                MoreSheetActionRow(
                    emoji = "👥",
                    title = resolveTabDisplayLabel(DashboardTab.NHAN_SU),
                    badge = if (unpaidStaffCount > 0) "$unpaidStaffCount chưa nộp" else null,
                    selected = currentTab == DashboardTab.NHAN_SU,
                    onClick = { onSelectTab(DashboardTab.NHAN_SU) }
                )
            }

            if (ThemePreferences.isMenuTabVisible(DashboardTab.BAO_CAO.name) && canViewGeneralReport) {
                MoreSheetActionRow(
                    emoji = "📊",
                    title = ThemePreferences.getCustomMenuLabel(DashboardTab.BAO_CAO.name) ?: "Báo cáo doanh thu",
                    selected = currentTab == DashboardTab.BAO_CAO,
                    onClick = { onSelectTab(DashboardTab.BAO_CAO) }
                )
            }

            if (ThemePreferences.isMenuTabVisible(DashboardTab.DAT_TRUOC.name) && !AppConfig.isShopMode && OperatingMode.datTruoc) {
                MoreSheetActionRow(
                    emoji = "📅",
                    title = ThemePreferences.getCustomMenuLabel(DashboardTab.DAT_TRUOC.name) ?: "Lịch đặt trước",
                    badge = if (bookingCount > 0) "$bookingCount lịch" else null,
                    selected = currentTab == DashboardTab.DAT_TRUOC,
                    onClick = { onSelectTab(DashboardTab.DAT_TRUOC) }
                )
            }

            if (canManageSystem) {
                if (!OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
                    MoreSheetActionRow(
                        emoji = OperatingMode.cheDo.icon,
                        title = "Chế độ: ${OperatingMode.cheDo.shortTitle}",
                        onClick = onOpenModePicker
                    )
                }

                if (!isBanHangDon) {
                    MoreSheetActionRow(
                        emoji = "💾",
                        title = "Sao lưu & Khôi phục dữ liệu",
                        onClick = onOpenBackup
                    )
                }

                MoreSheetActionRow(
                    emoji = "⚙️",
                    title = ThemePreferences.getCustomMenuLabel(DashboardTab.CAI_DAT.name) ?: "Cài đặt",
                    selected = currentTab == DashboardTab.CAI_DAT,
                    onClick = { onSelectTab(DashboardTab.CAI_DAT) }
                )
            }

            if (AppConfig.serverType != ServerType.MAY_QUAY) {
                val cloudAcc by com.kitsoft.quanlysan.license.LicenseCloudService.accountStateFlow.collectAsState()
                MoreSheetActionRow(
                    emoji = "👤",
                    title = cloudAcc?.displayIdentifier?.takeIf { it.isNotBlank() }?.let { "Tài khoản: $it" }
                        ?: "Tài khoản & Thiết bị",
                    onClick = onOpenLicense
                )
            }

            MoreSheetActionRow(
                emoji = "🔄",
                title = "Phiên bản v${com.kitsoft.quanlysan.update.AppUpdateService.currentVersion}",
                onClick = onOpenAppUpdate
            )

            // Chỉnh nhanh Kích thước tên Bàn / Món / Vật liệu ngay tại đây
            PosCard {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "🔍 Kích thước tên Bàn / Món / Vật liệu",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        EntityNameSize.entries.forEach { sizeOpt ->
                            FilterPill(
                                label = sizeOpt.label,
                                selected = ThemePreferences.entityNameSize == sizeOpt,
                                onClick = {
                                    ThemePreferences.saveDisplayOptions(ThemePreferences.displayMode, sizeOpt)
                                }
                            )
                        }
                    }

                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "📱 Chế độ bố cục hiển thị",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DisplayMode.entries.forEach { modeOpt ->
                            FilterPill(
                                label = "${modeOpt.icon} ${modeOpt.label}",
                                selected = ThemePreferences.displayMode == modeOpt,
                                onClick = {
                                    onDismiss()
                                    ThemePreferences.saveDisplayOptions(modeOpt, ThemePreferences.entityNameSize)
                                }
                            )
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onLogout,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Đăng xuất tài khoản", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MoreSheetActionRow(
    emoji: String,
    title: String,
    subtitle: String = "",
    badge: String? = null,
    selected: Boolean = false,
    onClick: () -> Unit
) {
    PosCard(
        onClick = onClick,
        borderColor = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        borderWidth = if (selected) 1.5.dp else 0.dp,
        containerColor = MaterialTheme.colorScheme.surface,
        elevation = if (selected) 3.5.dp else 2.5.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Text(emoji, fontSize = 20.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                if (subtitle.isNotBlank()) {
                    Text(subtitle, fontSize = 12.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (badge != null) {
                StatusPill(text = badge, color = PosColors.Amber, filled = true)
                Spacer(Modifier.width(6.dp))
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = PosColors.TextMuted)
        }
    }
}

private fun StaffRole.shortTitle(): String = when (this) {
    StaffRole.ADMIN -> "Admin"
    StaffRole.QUAN_LY -> "Quản lý"
    StaffRole.THU_NGAN -> "Thu ngân"
    StaffRole.NHAN_VIEN -> "Phục vụ"
    StaffRole.THU_KHO -> "Thủ kho"
}

/** Ẩn / hiện phân hệ theo Chế độ vận hành (Chỉ bán hàng / Đơn giản / Chuyên nghiệp / Tùy chỉnh) */
internal fun isTabEnabledByMode(tab: DashboardTab, canManageSystem: Boolean): Boolean = when (tab) {
    DashboardTab.DAT_TRUOC -> OperatingMode.datTruoc
    DashboardTab.KHO_VAT_LIEU -> OperatingMode.hienKho
    else -> true
}

/**
 * Hộp thoại xem hồ sơ & toàn bộ quyền hạn của nhân viên đang đăng nhập
 * (Mở khi nhấn vào thẻ chức danh trên thanh tiêu đề)
 */
@Composable
private fun StaffCurrentPermissionsDialog(
    user: D_NHANVIEN,
    onDismiss: () -> Unit
) {
    val role = user.role
    val roleColor = Color(role.badgeColorHex)
    val grantedPerms = user.permissionSet
    val groupedPerms = remember {
        StaffPermission.entries.groupBy { it.group }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
                .widthIn(max = 560.dp)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header phẳng nhẹ nhàng theo chức danh nhân viên
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(roleColor.copy(alpha = 0.11f))
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(roleColor.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(role.icon, fontSize = 24.sp)
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = user.tenNhanVien.ifBlank { user.tenDangNhap },
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Chức danh: ${role.label}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = roleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    append("Tài khoản: @${user.tenDangNhap}")
                                    if (user.phone.isNotBlank()) append(" • ${user.phone}")
                                    if (user.maQuan.isNotBlank()) append(" • ${user.maQuan}")
                                },
                                fontSize = 11.5.sp,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                // Tóm tắt số lượng quyền được cấp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(roleColor.copy(alpha = 0.08f))
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Danh sách quyền hạn chi tiết",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    StatusPill(
                        text = "Đã cấp ${grantedPerms.size}/${StaffPermission.entries.size} quyền",
                        color = if (grantedPerms.size == StaffPermission.entries.size) PosColors.Emerald else roleColor,
                        filled = true
                    )
                }

                // Danh sách 11 quyền phân theo nhóm
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    groupedPerms.forEach { (groupName, perms) ->
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = groupName.uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.TextMuted
                            )
                            perms.forEach { perm ->
                                val hasPerm = perm in grantedPerms
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (hasPerm) PosColors.EmeraldBg.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (hasPerm) PosColors.Emerald.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(perm.icon, fontSize = 18.sp)
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                            Text(
                                                text = perm.title,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (hasPerm) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted
                                            )
                                            Text(
                                                text = perm.subtitle,
                                                fontSize = 11.sp,
                                                color = PosColors.TextSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        StatusPill(
                                            text = if (hasPerm) "✅ Được cấp" else "🔒 Không có",
                                            color = if (hasPerm) PosColors.Emerald else PosColors.Slate,
                                            filled = hasPerm,
                                            fontSize = 10f
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = onDismiss,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = roleColor)
                    ) {
                        Text("Đóng", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
