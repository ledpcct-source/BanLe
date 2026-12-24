package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanConnectionState
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.components.DialogThemSuaChiPhiVanHanh
import com.kitsoft.quanlysan.ui.components.ExpenseFormSubmission
import com.kitsoft.quanlysan.ui.components.ExpenseLedgerItemRow
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime

/**
 * Màn hình Quản lý Thu Nhân viên, Bàn giao quỹ & Phân quyền Nhân sự chi tiết:
 *  - Dành cho Quản lý / Chủ quán:
 *      + Tab 1: Quản lý Thu Nhân viên (Tạm thu, Thu thanh toán, tách Tiền mặt NV giữ vs Chuyển khoản, Bàn giao ca)
 *      + Tab 2: Tài khoản Nhân viên & Bảng gạt 11 Quyền thao tác chi tiết cho từng cá nhân
 *  - Dành cho Nhân viên thường:
 *      + Hiển thị "Sổ thu cá nhân của tôi" (các phiếu mình đã tạm thu / thu tiền & số tiền mặt cần bàn giao) + Đổi mật khẩu
 */
@Composable
fun NhanSuThuScreen(
    repository: SanRepository = remember { SanRepository() },
    onShowFlash: (title: String, sub: String) -> Unit,
    openStaffCreateSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val currentUser = SessionManager.currentUser

    val canManageThuNv = SessionManager.hasPermission(StaffPermission.QUAN_LY_THU_NHAN_VIEN)
    val canManageNhanSu = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)

    var topTab by remember(canManageThuNv, canManageNhanSu) {
        mutableStateOf(
            if (canManageNhanSu) 1 else 0
        )
    }
    LaunchedEffect(openStaffCreateSignal) {
        if (openStaffCreateSignal > 0 && canManageNhanSu) {
            topTab = 1
        }
    }
    var rangeMode by remember { mutableStateOf(0) } // 0: Hôm nay, 1: 7 ngày, 2: 30 ngày, 3: Toàn bộ
    var showChangePassDialog by remember { mutableStateOf(false) }
    var refreshSignal by remember { mutableStateOf(0) }

    fun computeRange(mode: Int): Pair<Long, Long> {
        val now = Clock.System.now()
        val tz = TimeZone.currentSystemDefault()
        val todayStart = now.toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
        return when (mode) {
            0 -> todayStart to Long.MAX_VALUE
            1 -> (todayStart - 6L * 86_400_000L) to Long.MAX_VALUE
            2 -> (todayStart - 29L * 86_400_000L) to Long.MAX_VALUE
            else -> 0L to Long.MAX_VALUE
        }
    }

    fun reloadAll() {
        scope.launch {
            val (f, t) = computeRange(rangeMode)
            NhanSuRepository.refreshAll(f, t)
            refreshSignal++
        }
    }

    LaunchedEffect(rangeMode) {
        val (f, t) = computeRange(rangeMode)
        NhanSuRepository.refreshAll(f, t)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Thanh chuyển Tab đầu trang (nếu có quyền Quản lý) hoặc Thanh Sổ thu cá nhân
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (canManageThuNv || canManageNhanSu) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val tabs = buildList {
                            if (canManageNhanSu) add(1 to if (windowInfo.isCompactScreen) "👥 Nhân viên" else "👥 Nhân viên & Phân quyền")
                            if (canManageThuNv || canManageNhanSu) add(0 to if (windowInfo.isCompactScreen) "💰 Sổ thu" else "💰 Sổ thu & Bàn giao")
                            if (canManageNhanSu) add(2 to if (windowInfo.isCompactScreen) "📱 Thiết bị" else "📱 Quản lý Thiết bị")
                        }
                        tabs.forEach { (idx, title) ->
                            val sel = topTab == idx
                            Surface(
                                onClick = { topTab = idx },
                                shape = RoundedCornerShape(9.dp),
                                color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = title,
                                    fontSize = 13.sp,
                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                    color = if (sel) Color.White else PosColors.TextSecondary,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                val myDevCode = remember { com.kitsoft.quanlysan.data.DeviceIdentity.code }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📋 Sổ thu cá nhân • ${currentUser?.tenNhanVien ?: "Nhân viên"}",
                            style = PosText.sectionTitle,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Mã thiết bị máy này: $myDevCode",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                NhanSuRepository.registerMyDevice()
                                    .onSuccess { onShowFlash("ĐÃ GỬI MÃ TB", "Đã gửi mã ${it.maThietBi} lên Quản lý duyệt!") }
                                    .onFailure { onShowFlash("LỖI", it.message ?: "Không thể gửi mã thiết bị!") }
                            }
                        },
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Xin mã TB", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }

            OutlinedButton(
                onClick = { showChangePassDialog = true },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                if (!windowInfo.isPhone) {
                    Spacer(Modifier.width(5.dp))
                    Text("Đổi mật khẩu", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            IconButton(
                onClick = {
                    reloadAll()
                    onShowFlash("ĐÃ LÀM MỚI", "Đã cập nhật số liệu nhân sự & sổ thu mới nhất!")
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(Icons.Default.Refresh, contentDescription = "Làm mới", tint = MaterialTheme.colorScheme.primary)
            }
        }

        if (topTab == 2 && canManageNhanSu) {
            com.kitsoft.quanlysan.ui.components.StaffDeviceManagementTab(
                onShowFlash = onShowFlash,
                modifier = Modifier.weight(1f)
            )
        } else if (topTab == 1 && canManageNhanSu) {
            StaffManagementAndPermissionsTab(
                repository = repository,
                onShowFlash = onShowFlash,
                openCreateSignal = openStaffCreateSignal,
                refreshSignal = refreshSignal,
                modifier = Modifier.weight(1f)
            )
        } else {
            StaffCollectionAndHandoverTab(
                canManageAll = canManageThuNv,
                rangeMode = rangeMode,
                onRangeChange = { rangeMode = it },
                onShowFlash = onShowFlash,
                onReload = { reloadAll() },
                modifier = Modifier.weight(1f)
            )
        }
    }

    if (showChangePassDialog) {
        DialogDoiMatKhauCaNhan(
            onDismiss = { showChangePassDialog = false },
            onSuccess = {
                showChangePassDialog = false
                onShowFlash("ĐÃ ĐỔI MẬT KHẨU", "Mật khẩu cá nhân đã được cập nhật thành công!")
            }
        )
    }
}

// =================================================================================
// TAB 1: QUẢN LÝ THU NHÂN VIÊN, TẠM THU / THU TIỀN & BÀN GIAO CA
// =================================================================================

@Composable
private fun StaffCollectionAndHandoverTab(
    canManageAll: Boolean,
    rangeMode: Int,
    onRangeChange: (Int) -> Unit,
    onShowFlash: (String, String) -> Unit,
    onReload: () -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val currentUser = SessionManager.currentUser
    val allSummaries by NhanSuRepository.staffSummaries.collectAsState()
    val allPhieuThu by NhanSuRepository.phieuThuList.collectAsState()
    val banGiaoList by NhanSuRepository.banGiaoList.collectAsState()

    val summaries = remember(allSummaries, canManageAll, currentUser) {
        if (canManageAll) allSummaries
        else allSummaries.filter { it.taiKhoanNv.equals(currentUser?.tenDangNhap.orEmpty(), ignoreCase = true) }
    }

    var selectedTk by remember { mutableStateOf<String?>(null) }
    var rightSubTab by remember { mutableStateOf(0) } // 0: Phiếu thu chi tiết, 1: Lịch sử bàn giao
    var banGiaoTarget by remember { mutableStateOf<StaffCollectionSummary?>(null) }
    var showDetailSheetPhone by remember { mutableStateOf(false) }

    val isWideSplit = !windowInfo.isPhone && windowInfo.widthDp >= 880.dp && canManageAll

    val tongThuKy = summaries.sumOf { it.tongDaThu }
    val tongTienMatChuaNop = summaries.sumOf { it.tienMatChuaNop }
    val tongChuyenKhoan = summaries.sumOf { it.tienChuyenKhoan }
    val tongDaBanGiao = summaries.sumOf { it.tienMatDaBanGiao }

    val filteredReceipts = remember(allPhieuThu, canManageAll, currentUser, selectedTk) {
        allPhieuThu.filter { pt ->
            if (!canManageAll) {
                pt.taiKhoanNv.equals(currentUser?.tenDangNhap.orEmpty(), ignoreCase = true)
            } else if (!selectedTk.isNullOrBlank()) {
                pt.taiKhoanNv.equals(selectedTk, ignoreCase = true)
            } else {
                true
            }
        }
    }

    val isMayQuayOnline = AppConfig.serverType != ServerType.MAY_QUAY || LanConnectionState.isOnline

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Dải KPI Đối soát tiền thu
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = if (canManageAll) "Tổng nhân viên đã thu" else "Tổng bạn đã thu",
                    value = formatMoney(tongThuKy),
                    subtitle = "Gồm cả Tạm thu & Thanh toán",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = if (canManageAll) "💵 Tiền mặt NV giữ (Chưa nộp)" else "💵 Tiền mặt cần bàn giao",
                    value = formatMoney(tongTienMatChuaNop),
                    subtitle = if (tongTienMatChuaNop > 0) "Cần thu lại về quỹ chính" else "Đã nộp đủ 100%",
                    accentColor = if (tongTienMatChuaNop > 0) PosColors.Rose else PosColors.Emerald,
                    icon = Icons.Default.Payments,
                    modifier = Modifier.weight(1.15f)
                )
                KpiMetricCard(
                    title = "📲 Thu Chuyển khoản",
                    value = formatMoney(tongChuyenKhoan),
                    subtitle = "Vào thẳng tài khoản ngân hàng",
                    accentColor = PosColors.Blue,
                    icon = Icons.Default.QrCode2,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "✅ Đã bàn giao về quỹ",
                    value = formatMoney(tongDaBanGiao),
                    subtitle = "${banGiaoList.size} lượt bàn giao ca",
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.Verified,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiMetricCard(
                    title = if (canManageAll) "💵 NV chưa nộp" else "💵 Cần bàn giao",
                    value = formatMoney(tongTienMatChuaNop),
                    subtitle = "Tổng thu: ${formatMoney(tongThuKy)}",
                    accentColor = if (tongTienMatChuaNop > 0) PosColors.Rose else PosColors.Emerald,
                    icon = Icons.Default.Payments,
                    modifier = Modifier.weight(1.1f)
                )
                KpiMetricCard(
                    title = "📲 Chuyển khoản",
                    value = formatMoney(tongChuyenKhoan),
                    subtitle = "Đã nộp: ${formatMoney(tongDaBanGiao)}",
                    accentColor = PosColors.Blue,
                    icon = Icons.Default.QrCode2,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Bộ lọc thời gian
        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val ranges = listOf("📅 Hôm nay", "7 ngày qua", "30 ngày qua", "Toàn bộ")
            ranges.forEachIndexed { idx, label ->
                FilterPill(label = label, selected = rangeMode == idx, color = PosColors.Blue) { onRangeChange(idx) }
            }
            if (canManageAll && selectedTk != null) {
                FilterPill(
                    label = "✕ Bỏ lọc @$selectedTk",
                    selected = true,
                    color = PosColors.Orange
                ) { selectedTk = null }
            }
        }

        // 3. Nội dung chính
        if (!canManageAll) {
            // Chế độ Nhân viên thường: xem danh sách phiếu thu của chính mình
            ReceiptHistoryPane(
                title = "Chi tiết các khoản bạn đã thu (${filteredReceipts.size} phiếu)",
                receipts = filteredReceipts,
                banGiaoList = emptyList(),
                subTab = 0,
                onSubTabChange = null,
                modifier = Modifier.weight(1f)
            )
        } else if (isWideSplit) {
            // Máy tính / Tablet cho Quản lý: Trái = Danh sách nhân viên & nút Bàn giao | Phải = Chi tiết phiếu thu & Lịch sử bàn giao
            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                StaffSummaryListColumn(
                    summaries = summaries,
                    selectedTk = selectedTk,
                    isOnline = isMayQuayOnline,
                    onSelectStaff = { sum ->
                        selectedTk = if (selectedTk == sum.taiKhoanNv) null else sum.taiKhoanNv
                        rightSubTab = 0
                    },
                    onClickBanGiao = { banGiaoTarget = it },
                    modifier = Modifier.weight(0.95f).fillMaxHeight()
                )

                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                ReceiptHistoryPane(
                    title = if (selectedTk != null) "Phiếu thu của @$selectedTk (${filteredReceipts.size})"
                    else "Tất cả phiếu thu (${filteredReceipts.size})",
                    receipts = filteredReceipts,
                    banGiaoList = banGiaoList,
                    subTab = rightSubTab,
                    onSubTabChange = { rightSubTab = it },
                    modifier = Modifier.weight(1.05f).fillMaxHeight()
                )
            }
        } else {
            // Điện thoại cho Quản lý: Danh sách nhân viên, chạm vào nhân viên mở xem chi tiết phiếu thu
            StaffSummaryListColumn(
                summaries = summaries,
                selectedTk = selectedTk,
                isOnline = isMayQuayOnline,
                onSelectStaff = { sum ->
                    selectedTk = sum.taiKhoanNv
                    showDetailSheetPhone = true
                },
                onClickBanGiao = { banGiaoTarget = it },
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        }
    }

    if (showDetailSheetPhone && selectedTk != null) {
        Dialog(
            onDismissRequest = { showDetailSheetPhone = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppTheme {
                ProvideWindowSizeInfo {
                    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(), color = MaterialTheme.colorScheme.background) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            AppHeader(
                                title = "Chi tiết thu • @$selectedTk",
                                subtitle = "${filteredReceipts.size} phiếu thu trong kỳ",
                                onBack = { showDetailSheetPhone = false }
                            )
                            ReceiptHistoryPane(
                                title = "Danh sách phiếu thu",
                                receipts = filteredReceipts,
                                banGiaoList = banGiaoList.filter { it.taiKhoanNv.equals(selectedTk, ignoreCase = true) },
                                subTab = rightSubTab,
                                onSubTabChange = { rightSubTab = it },
                                modifier = Modifier.weight(1f).padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (banGiaoTarget != null) {
        DialogXacNhanBanGiaoThu(
            summary = banGiaoTarget!!,
            onDismiss = { banGiaoTarget = null },
            onSuccess = { bg ->
                banGiaoTarget = null
                onShowFlash(
                    "ĐÃ THU LẠI TIỀN CA TRỰC",
                    "Đã xác nhận bàn giao ${formatMoney(bg.tienThucNop)} từ ${bg.tenNhanVien} (${bg.soPhieu} phiếu)!"
                )
                onReload()
            }
        )
    }
}

@Composable
private fun StaffSummaryListColumn(
    summaries: List<StaffCollectionSummary>,
    selectedTk: String?,
    isOnline: Boolean,
    onSelectStaff: (StaffCollectionSummary) -> Unit,
    onClickBanGiao: (StaffCollectionSummary) -> Unit,
    modifier: Modifier = Modifier
) {
    if (summaries.isEmpty()) {
        Box(modifier = modifier) {
            EmptyStateView(
                title = "Chưa có dữ liệu thu nhân viên",
                subtitle = "Khi nhân viên bấm Tạm thu hoặc Thu tiền hóa đơn, số tiền sẽ tổng hợp theo từng người tại đây.",
                emoji = "🤝"
            )
        }
        return
    }

    val summaryListState = rememberLazyListState()
    LazyColumn(
        state = summaryListState,
        modifier = modifier.smartphoneVerticalDrag(summaryListState),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        items(summaries, key = { it.taiKhoanNv }) { sum ->
            val role = StaffRole.fromCode(sum.vaiTro)
            val isSel = sum.taiKhoanNv.equals(selectedTk, ignoreCase = true)
            val hasUnpaidCash = sum.tienMatChuaNop > 0L

            PosCard(
                onClick = { onSelectStaff(sum) },
                containerColor = MaterialTheme.colorScheme.surface,
                borderColor = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent,
                borderWidth = if (isSel) 1.5.dp else 0.dp,
                elevation = if (isSel) 4.dp else 3.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        EntityAvatar(
                            name = sum.tenNhanVien,
                            seed = sum.idNhanVien,
                            size = 44.dp,
                            emoji = role.icon,
                            shapeRadius = 12.dp
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            EntityNameText(text = sum.tenNhanVien, maxLines = 1)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(text = role.label, color = Color(role.badgeColorHex))
                                Text("@${sum.taiKhoanNv}", fontSize = 11.5.sp, color = PosColors.TextMuted)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Tổng thu kỳ", fontSize = 10.5.sp, color = PosColors.TextMuted)
                            Text(
                                text = formatMoney(sum.tongDaThu),
                                style = PosText.moneyValue,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // Bóc tách Tạm thu | Thanh toán | Chuyển khoản | Tiền mặt giữ
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            MiniMoneyStat("Tạm thu (${sum.soPhieuTamThu})", formatMoney(sum.tienTamThu), PosColors.Amber)
                            MiniMoneyStat("Thanh toán (${sum.soPhieuThanhToan})", formatMoney(sum.tienThanhToan), PosColors.EmeraldDark)
                            MiniMoneyStat("📲 Chuyển khoản", formatMoney(sum.tienChuyenKhoan), PosColors.Blue)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("💵 Tiền mặt chưa bàn giao:", fontSize = 11.sp, color = PosColors.TextSecondary)
                            Text(
                                text = formatMoney(sum.tienMatChuaNop),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (hasUnpaidCash) PosColors.Rose else PosColors.EmeraldDark
                            )
                        }

                        if (sum.soPhieuChuaBanGiao > 0) {
                            Button(
                                onClick = { onClickBanGiao(sum) },
                                enabled = isOnline,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (hasUnpaidCash) PosColors.Orange else PosColors.Emerald
                                ),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(Icons.Default.Handshake, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (hasUnpaidCash) "Thu lại tiền (${sum.soPhieuChuaBanGiao})" else "Chốt ca (${sum.soPhieuChuaBanGiao})",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else {
                            StatusPill("✅ Đã bàn giao đủ", PosColors.Emerald)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniMoneyStat(label: String, value: String, color: Color) {
    Column {
        Text(label, fontSize = 10.5.sp, color = PosColors.TextMuted)
        Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = color)
    }
}

@Composable
private fun ReceiptHistoryPane(
    title: String,
    receipts: List<D_PHIEU_THU>,
    banGiaoList: List<D_BAN_GIAO_THU>,
    subTab: Int,
    onSubTabChange: ((Int) -> Unit)?,
    modifier: Modifier = Modifier
) {
    SectionCard(
        title = title,
        icon = "🧾",
        modifier = modifier,
        trailingContent = if (onSubTabChange != null) {
            {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterPill("Phiếu thu (${receipts.size})", subTab == 0) { onSubTabChange(0) }
                    FilterPill("Bàn giao (${banGiaoList.size})", subTab == 1, PosColors.Emerald) { onSubTabChange(1) }
                }
            }
        } else null
    ) {
        if (subTab == 0) {
            if (receipts.isEmpty()) {
                EmptyStateView(
                    title = "Chưa có phiếu thu nào trong kỳ",
                    subtitle = "Mỗi lần Tạm thu hoặc Thu tiền hoàn tất sẽ ghi 1 dòng chi tiết tại đây.",
                    emoji = "💵"
                )
            } else {
                val receiptListState = rememberLazyListState()
                LazyColumn(
                    state = receiptListState,
                    modifier = Modifier.fillMaxSize().smartphoneVerticalDrag(receiptListState),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(receipts, key = { it.idPhieuThu }) { pt ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusPill(
                                text = if (pt.isTamThu) "TẠM THU" else "THANH TOÁN",
                                color = if (pt.isTamThu) PosColors.Amber else PosColors.Emerald,
                                filled = pt.isTamThu
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Text(
                                        text = "${pt.tenBan} • NV: ${pt.tenNhanVien}",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (pt.canhBaoTb.isNotBlank() && pt.canhBaoTb != "TB chưa duyệt") {
                                        StatusPill(
                                            text = "⚠ ${pt.canhBaoTb}",
                                            color = PosColors.Rose,
                                            filled = false,
                                            fontSize = 9.5f
                                        )
                                    }
                                }
                                Text(
                                    text = buildString {
                                        append("${pt.ngay} • ")
                                        append(if (pt.isTienMat) "💵 Tiền mặt" else "📲 Chuyển khoản")
                                        append(if (pt.daBanGiao != 0) " • ✅ Đã nộp" else " • ⏳ Chưa nộp")
                                        if (pt.maThietBi.isNotBlank()) append(" • TB: ${pt.maThietBi}")
                                    },
                                    fontSize = 11.sp,
                                    color = PosColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = formatMoney(pt.soTien),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (pt.isTienMat) PosColors.EmeraldDark else PosColors.Blue
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
            }
        } else {
            if (banGiaoList.isEmpty()) {
                EmptyStateView(
                    title = "Chưa có lịch sử bàn giao quỹ",
                    subtitle = "Khi Quản lý bấm \"Thu lại tiền\" từ nhân viên, biên bản đối soát sẽ lưu tại đây.",
                    emoji = "🤝"
                )
            } else {
                val banGiaoListState = rememberLazyListState()
                LazyColumn(
                    state = banGiaoListState,
                    modifier = Modifier.fillMaxSize().smartphoneVerticalDrag(banGiaoListState),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(banGiaoList, key = { it.idBanGiao }) { bg ->
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "${bg.tenNhanVien} ➜ ${bg.nguoiNhanTen}",
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatMoney(bg.tienThucNop),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark
                                )
                            }
                            Text(
                                text = "${bg.ngay} • ${bg.soPhieu} phiếu • Tiền mặt HT: ${formatMoney(bg.tienMatHeThong)} • CK: ${formatMoney(bg.tienChuyenKhoan)}",
                                fontSize = 11.5.sp,
                                color = PosColors.TextSecondary
                            )
                            if (bg.chenhLech != 0L) {
                                Text(
                                    text = "Chênh lệch: ${if (bg.chenhLech > 0) "+" else ""}${formatMoney(bg.chenhLech)}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (bg.chenhLech < 0) PosColors.Rose else PosColors.Blue
                                )
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DialogXacNhanBanGiaoThu(
    summary: StaffCollectionSummary,
    onDismiss: () -> Unit,
    onSuccess: (D_BAN_GIAO_THU) -> Unit
) {
    val scope = rememberCoroutineScope()
    var tienThucNopStr by remember(summary) { mutableStateOf(summary.tienMatChuaNop.toString()) }
    var ghiChu by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    val thucNop = tienThucNopStr.toLongOrNull() ?: 0L
    val chenhLech = thucNop - summary.tienMatChuaNop

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        title = {
            Text("🤝 Nhận bàn giao tiền • ${summary.tenNhanVien}", fontWeight = FontWeight.ExtraBold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(10.dp), color = PosColors.EmeraldBg) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Số phiếu chốt đợt này: ${summary.soPhieuChuaBanGiao} phiếu", fontSize = 12.sp)
                        Text(
                            text = "💵 Tiền mặt hệ thống tính phải nộp: ${formatMoney(summary.tienMatChuaNop)}",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.EmeraldDark
                        )
                        Text(
                            text = "📲 Chuyển khoản trong kỳ (đối chiếu): ${formatMoney(summary.tienChuyenKhoan)}",
                            fontSize = 12.sp,
                            color = PosColors.Blue
                        )
                    }
                }
                if (errMsg != null) {
                    Text(errMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = tienThucNopStr,
                    onValueChange = { tienThucNopStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Số tiền mặt thực tế nhân viên nộp (*)") },
                    suffix = { Text("đ", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (chenhLech != 0L) {
                    Text(
                        text = if (chenhLech < 0) "⚠️ Thiếu so với sổ thu: ${formatMoney(chenhLech)}"
                        else "ℹ️ Thừa so với sổ thu: +${formatMoney(chenhLech)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (chenhLech < 0) PosColors.Rose else PosColors.Blue
                    )
                }
                OutlinedTextField(
                    value = ghiChu,
                    onValueChange = { ghiChu = it },
                    label = { Text("Ghi chú bàn giao ca") },
                    placeholder = { Text("VD: Chốt ca sáng, nộp đủ tiền mặt...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSubmitting = true
                    errMsg = null
                    scope.launch {
                        val res = NhanSuRepository.xacNhanBanGiaoThu(
                            taiKhoanNv = summary.taiKhoanNv,
                            tienThucNop = thucNop,
                            ghiChu = ghiChu
                        )
                        isSubmitting = false
                        res.onSuccess(onSuccess).onFailure { e ->
                            errMsg = e.message ?: "Không thể lưu bàn giao!"
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                enabled = !isSubmitting
            ) {
                Text(if (isSubmitting) "Đang chốt..." else "Xác nhận Đã thu tiền", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSubmitting) { Text("Hủy") }
        }
    )
}

// =================================================================================
// TAB 2: QUẢN LÝ TÀI KHOẢN NHÂN VIÊN & PHÂN QUYỀN TỪNG NGƯỜI (11 QUYỀN CHI TIẾT)
// =================================================================================

@Composable
private fun StaffManagementAndPermissionsTab(
    repository: SanRepository,
    onShowFlash: (String, String) -> Unit,
    openCreateSignal: Int = 0,
    refreshSignal: Int = 0,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val staffList by NhanSuRepository.nhanVienList.collectAsState()
    val todayEpochDay = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays()
    }

    var search by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var isCreatingNew by remember { mutableStateOf(openCreateSignal > 0) }
    var showPhoneEditorDialog by remember { mutableStateOf(false) }

    var allExpenses by remember { mutableStateOf<List<D_CHI_PHI_VAN_HANH>>(emptyList()) }
    var showStaffExpenseDialog by remember { mutableStateOf(false) }
    var expenseTargetStaff by remember { mutableStateOf<D_NHANVIEN?>(null) }
    var editingStaffExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }
    var deletingStaffExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }
    var isSubmittingExpense by remember { mutableStateOf(false) }

    suspend fun reloadStaffExpenses() {
        repository.getDanhSachChiPhiVanHanh().onSuccess { list ->
            allExpenses = list
        }
    }

    LaunchedEffect(refreshSignal) {
        reloadStaffExpenses()
    }

    fun openAddExpenseForStaff(nv: D_NHANVIEN?) {
        editingStaffExpense = null
        expenseTargetStaff = nv?.takeIf { it.idNhanVien > 0L }
        showStaffExpenseDialog = true
    }

    fun openEditStaffExpense(cp: D_CHI_PHI_VAN_HANH) {
        editingStaffExpense = cp
        expenseTargetStaff = staffList.firstOrNull { it.idNhanVien == cp.idNhanVienNhan }
        showStaffExpenseDialog = true
    }

    fun handleStaffExpenseSubmit(form: ExpenseFormSubmission) {
        scope.launch {
            isSubmittingExpense = true
            val chuKy = if (form.soNgayPhanBo > 1) "PHAN_BO_NGAY" else "MOT_LAN"
            val targetEdit = editingStaffExpense
            val result = if (targetEdit != null) {
                repository.capNhatChiPhiVanHanh(
                    idChiPhi = targetEdit.idChiPhi,
                    loaiChiPhi = form.loai.code,
                    tenKhoanChi = form.tenKhoanChi,
                    soTien = form.soTien,
                    chuKyPhanBo = chuKy,
                    idNhanVienNhan = form.idNhanVien,
                    tenNhanVienNhan = form.tenNhanVien,
                    hinhThucChi = form.hinhThucChi,
                    ghiChu = form.ghiChu,
                    soNgayPhanBo = form.soNgayPhanBo,
                    tuNgayEpochDay = form.tuNgayEpochDay,
                    nhanKhoangThoiGian = form.nhanKhoangThoiGian
                )
            } else {
                repository.themChiPhiVanHanh(
                    loaiChiPhi = form.loai.code,
                    tenKhoanChi = form.tenKhoanChi,
                    soTien = form.soTien,
                    chuKyPhanBo = chuKy,
                    idNhanVienNhan = form.idNhanVien,
                    tenNhanVienNhan = form.tenNhanVien,
                    hinhThucChi = form.hinhThucChi,
                    ghiChu = form.ghiChu,
                    soNgayPhanBo = form.soNgayPhanBo,
                    tuNgayEpochDay = form.tuNgayEpochDay,
                    nhanKhoangThoiGian = form.nhanKhoangThoiGian
                )
            }
            isSubmittingExpense = false
            result.onSuccess { saved ->
                showStaffExpenseDialog = false
                editingStaffExpense = null
                onShowFlash(
                    if (targetEdit != null) "ĐÃ CẬP NHẬT CHI PHÍ NV" else "ĐÃ THÊM CHI PHÍ NHÂN VIÊN",
                    "${form.loai.icon} ${saved.tenKhoanChi}: ${formatMoney(saved.soTien)} (${saved.nhanKhoangThoiGian})"
                )
                reloadStaffExpenses()
            }.onFailure { err ->
                onShowFlash("KHÔNG LƯU ĐƯỢC CHI PHÍ", err.message ?: "Vui lòng kiểm tra lại thông tin!")
            }
        }
    }

    val isWideSplit = !windowInfo.isPhone && windowInfo.widthDp >= 860.dp

    LaunchedEffect(openCreateSignal, isWideSplit) {
        if (openCreateSignal > 0) {
            isCreatingNew = true
            selectedId = null
            if (!isWideSplit) showPhoneEditorDialog = true
        }
    }

    val filteredStaff = remember(staffList, search) {
        staffList.filter {
            search.isBlank() ||
                it.tenNhanVien.containsVietnamese(search) ||
                it.tenDangNhap.containsVietnamese(search) ||
                it.phone.containsVietnamese(search)
        }
    }

    LaunchedEffect(isWideSplit, filteredStaff) {
        if (isWideSplit && !isCreatingNew && (selectedId == null || staffList.none { it.idNhanVien == selectedId })) {
            selectedId = filteredStaff.firstOrNull()?.idNhanVien
        }
    }

    val editingStaff: D_NHANVIEN? = when {
        isCreatingNew -> D_NHANVIEN(
            idNhanVien = 0L,
            tenDangNhap = "",
            tenNhanVien = "",
            loaiNhanVien = StaffRole.NHAN_VIEN.code,
            quyenHan = StaffPermission.encodeSet(StaffRole.NHAN_VIEN.defaultPermissions),
            trangThai = 1
        )
        else -> staffList.firstOrNull { it.idNhanVien == selectedId }
    }

    @Composable
    fun LeftStaffListPane(paneModifier: Modifier) {
        Column(modifier = paneModifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Danh sách nhân viên (${staffList.size})", style = PosText.sectionTitle, fontSize = 15.5.sp)
                    Text("Quản lý hồ sơ, phân quyền & thêm chi phí cho nhân viên", fontSize = 12.sp, color = PosColors.TextMuted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            val currentSel = staffList.firstOrNull { it.idNhanVien == selectedId }
                                ?: staffList.firstOrNull { it.dangHoatDong }
                                ?: staffList.firstOrNull()
                            openAddExpenseForStaff(currentSel)
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.6f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Blue),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("+ Chi phí NV", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = {
                            isCreatingNew = true
                            selectedId = null
                            if (!isWideSplit) showPhoneEditorDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Thêm NV", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            PosSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Tìm họ tên, tài khoản hoặc SĐT nhân viên...",
                modifier = Modifier.fillMaxWidth()
            )

            val staffListState = rememberLazyListState()
            LazyColumn(
                state = staffListState,
                modifier = Modifier.fillMaxSize().smartphoneVerticalDrag(staffListState),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filteredStaff, key = { it.idNhanVien }) { nv ->
                    val role = nv.role
                    val isSel = !isCreatingNew && nv.idNhanVien == selectedId
                    val permCount = nv.permissionSet.size
                    val nvExpenses = remember(allExpenses, nv.idNhanVien, nv.tenNhanVien) {
                        allExpenses.filter { cp ->
                            cp.idNhanVienNhan == nv.idNhanVien ||
                                (cp.idNhanVienNhan <= 0L && nv.tenNhanVien.isNotBlank() && cp.tenNhanVienNhan.equals(nv.tenNhanVien, ignoreCase = true))
                        }
                    }
                    val nvExpenseSum = remember(nvExpenses) { nvExpenses.sumOf { it.soTien } }

                    PosCard(
                        onClick = {
                            isCreatingNew = false
                            selectedId = nv.idNhanVien
                            if (!isWideSplit) showPhoneEditorDialog = true
                        },
                        containerColor = MaterialTheme.colorScheme.surface,
                        borderColor = if (isSel) MaterialTheme.colorScheme.primary else Color.Transparent,
                        borderWidth = if (isSel) 1.5.dp else 0.dp,
                        elevation = if (isSel) 4.dp else 3.dp
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                EntityAvatar(
                                    name = nv.tenNhanVien,
                                    seed = nv.idNhanVien,
                                    size = 44.dp,
                                    emoji = role.icon,
                                    shapeRadius = 12.dp
                                )
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    EntityNameText(
                                        text = nv.tenNhanVien,
                                        color = if (nv.dangHoatDong) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusPill(text = role.label, color = Color(role.badgeColorHex))
                                        Text("@${nv.tenDangNhap} • #${nv.idNhanVien}", fontSize = 11.5.sp, color = PosColors.TextMuted)
                                    }
                                    if (nv.luongThang > 0L) {
                                        Text(
                                            text = "💰 Lương định mức: ${formatMoney(nv.luongThang)} / tháng",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.EmeraldDark
                                        )
                                    }
                                    if (nvExpenses.isNotEmpty()) {
                                        Text(
                                            text = "💸 Chi phí đã ghi (${nvExpenses.size} khoản): ${formatMoney(nvExpenseSum)}",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PosColors.Blue
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                    StatusPill(
                                        text = if (nv.dangHoatDong) "$permCount/${StaffPermission.entries.size} quyền" else "ĐÃ KHÓA",
                                        color = if (nv.dangHoatDong) PosColors.Emerald else PosColors.Rose,
                                        filled = !nv.dangHoatDong
                                    )
                                    Surface(
                                        onClick = { openAddExpenseForStaff(nv) },
                                        shape = RoundedCornerShape(8.dp),
                                        color = PosColors.Blue.copy(alpha = 0.10f),
                                        border = BorderStroke(0.8.dp, PosColors.Blue.copy(alpha = 0.45f))
                                    ) {
                                        Text(
                                            text = "💸 + Thêm chi phí",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = PosColors.Blue,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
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

    val selectedStaffExpenses = remember(allExpenses, editingStaff?.idNhanVien, editingStaff?.tenNhanVien) {
        val target = editingStaff
        if (target == null || target.idNhanVien <= 0L) emptyList()
        else allExpenses.filter { cp ->
            cp.idNhanVienNhan == target.idNhanVien ||
                (cp.idNhanVienNhan <= 0L && target.tenNhanVien.isNotBlank() && cp.tenNhanVienNhan.equals(target.tenNhanVien, ignoreCase = true))
        }
    }

    if (isWideSplit) {
        Row(modifier = modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LeftStaffListPane(Modifier.weight(0.42f).fillMaxHeight())
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                if (editingStaff != null) {
                    StaffPermissionEditorPanel(
                        staff = editingStaff,
                        staffExpenses = selectedStaffExpenses,
                        todayEpochDay = todayEpochDay,
                        onAddExpenseForStaff = { openAddExpenseForStaff(editingStaff) },
                        onEditExpense = { openEditStaffExpense(it) },
                        onDeleteExpense = { deletingStaffExpense = it },
                        onSaved = { saved ->
                            isCreatingNew = false
                            selectedId = saved.idNhanVien
                            onShowFlash("ĐÃ LƯU PHÂN QUYỀN", "Cập nhật tài khoản & quyền của '${saved.tenNhanVien}' thành công!")
                        },
                        onDeletedOrLocked = { msg ->
                            isCreatingNew = false
                            onShowFlash("CẬP NHẬT TÀI KHOẢN", msg)
                        }
                    )
                }
            }
        }
    } else {
        LeftStaffListPane(modifier.fillMaxSize())
    }

    if (showPhoneEditorDialog && editingStaff != null) {
        Dialog(
            onDismissRequest = { showPhoneEditorDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppTheme {
                ProvideWindowSizeInfo {
                    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(), color = MaterialTheme.colorScheme.background) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            AppHeader(
                                title = if (editingStaff.idNhanVien == 0L) "Thêm nhân viên mới" else "Nhân viên • ${editingStaff.tenNhanVien}",
                                subtitle = if (editingStaff.idNhanVien == 0L) "Cấp tài khoản & quyền thao tác" else "Tài khoản: @${editingStaff.tenDangNhap}",
                                onBack = { showPhoneEditorDialog = false }
                            )
                            StaffPermissionEditorPanel(
                                staff = editingStaff,
                                staffExpenses = selectedStaffExpenses,
                                todayEpochDay = todayEpochDay,
                                onAddExpenseForStaff = { openAddExpenseForStaff(editingStaff) },
                                onEditExpense = { openEditStaffExpense(it) },
                                onDeleteExpense = { deletingStaffExpense = it },
                                onSaved = { saved ->
                                    isCreatingNew = false
                                    selectedId = saved.idNhanVien
                                    showPhoneEditorDialog = false
                                    onShowFlash("ĐÃ LƯU PHÂN QUYỀN", "Đã lưu quyền cho '${saved.tenNhanVien}'!")
                                },
                                onDeletedOrLocked = { msg ->
                                    isCreatingNew = false
                                    showPhoneEditorDialog = false
                                    onShowFlash("CẬP NHẬT TÀI KHOẢN", msg)
                                },
                                modifier = Modifier.weight(1f).padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showStaffExpenseDialog) {
        DialogThemSuaChiPhiVanHanh(
            initialLoai = editingStaffExpense?.let { LoaiChiPhiVanHanh.fromCode(it.loaiChiPhi) }
                ?: LoaiChiPhiVanHanh.LUONG_NHAN_VIEN,
            initialNhanVien = expenseTargetStaff,
            editingItem = editingStaffExpense,
            nhanVienList = staffList,
            isSubmitting = isSubmittingExpense,
            onDismiss = {
                if (!isSubmittingExpense) {
                    showStaffExpenseDialog = false
                    editingStaffExpense = null
                    expenseTargetStaff = null
                }
            },
            onSubmit = { handleStaffExpenseSubmit(it) }
        )
    }

    if (deletingStaffExpense != null) {
        val target = deletingStaffExpense!!
        AlertDialog(
            onDismissRequest = { deletingStaffExpense = null },
            title = { Text("Xóa khoản chi nhân viên?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text("Bạn có chắc muốn xóa '${target.tenKhoanChi}' (${formatMoney(target.soTien)} • ${target.nhanKhoangThoiGian})?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idChiPhi
                        deletingStaffExpense = null
                        scope.launch {
                            repository.xoaChiPhiVanHanh(id).onSuccess {
                                onShowFlash("ĐÃ XÓA CHI PHÍ", "Đã xóa '${target.tenKhoanChi}' khỏi sổ chi phí!")
                                reloadStaffExpenses()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xóa", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingStaffExpense = null }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun StaffPermissionEditorPanel(
    staff: D_NHANVIEN,
    staffExpenses: List<D_CHI_PHI_VAN_HANH> = emptyList(),
    todayEpochDay: Int = 0,
    onAddExpenseForStaff: () -> Unit = {},
    onEditExpense: (D_CHI_PHI_VAN_HANH) -> Unit = {},
    onDeleteExpense: (D_CHI_PHI_VAN_HANH) -> Unit = {},
    onSaved: (D_NHANVIEN) -> Unit,
    onDeletedOrLocked: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val isNew = staff.idNhanVien == 0L

    var taiKhoan by remember(staff.idNhanVien) { mutableStateOf(staff.tenDangNhap) }
    var hoTen by remember(staff.idNhanVien) { mutableStateOf(staff.tenNhanVien) }
    var sdt by remember(staff.idNhanVien) { mutableStateOf(staff.phone) }
    var luongThangStr by remember(staff.idNhanVien) {
        mutableStateOf(if (staff.luongThang > 0L) staff.luongThang.toString() else "")
    }
    var matKhauMoi by remember(staff.idNhanVien) { mutableStateOf(if (isNew) "123456" else "") }
    var selectedRole by remember(staff.idNhanVien) { mutableStateOf(staff.role) }
    var selectedPerms by remember(staff.idNhanVien) { mutableStateOf(staff.permissionSet) }
    var dangHoatDong by remember(staff.idNhanVien) { mutableStateOf(staff.dangHoatDong) }

    var isSaving by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    val groupedPermissions = remember { StaffPermission.entries.groupBy { it.group } }
    val isAdminRole = selectedRole == StaffRole.ADMIN

    Column(
        modifier = modifier
            .fillMaxSize()
            .smartphoneVerticalScroll(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionCard(
            title = if (isNew) "Thông tin tài khoản nhân viên mới" else "Hồ sơ & Mật khẩu nhân viên",
            icon = "👤",
            trailingContent = {
                if (!isNew) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (dangHoatDong) "Đang làm" else "Đã khóa", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (dangHoatDong) PosColors.EmeraldDark else PosColors.Rose)
                        Switch(checked = dangHoatDong, onCheckedChange = { dangHoatDong = it })
                    }
                }
            }
        ) {
            if (errMsg != null) {
                Surface(shape = RoundedCornerShape(8.dp), color = PosColors.RoseBg, border = BorderStroke(1.dp, PosColors.Rose)) {
                    Text(errMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(10.dp))
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = hoTen,
                    onValueChange = { hoTen = it },
                    label = { Text("Họ tên nhân viên (*)") },
                    placeholder = { Text("VD: Nguyễn Văn Minh") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.2f)
                )
                OutlinedTextField(
                    value = sdt,
                    onValueChange = { sdt = it },
                    label = { Text("Số điện thoại") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.9f)
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = taiKhoan,
                    onValueChange = { if (isNew) taiKhoan = it.trim().lowercase() },
                    readOnly = !isNew,
                    label = { Text("Tên đăng nhập (*)") },
                    placeholder = { Text("VD: nv_minh, thungan01") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = matKhauMoi,
                    onValueChange = { matKhauMoi = it },
                    label = { Text(if (isNew) "Mật khẩu ban đầu (*)" else "Đổi mật khẩu mới (để trống = giữ nguyên)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.2f)
                )
            }

            // Cấu hình Lương định mức tháng gắn trực tiếp ID_NHANVIEN
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isNew) "💰 Lương định mức / tháng (tự động tính vào Lợi nhuận ròng):" else "💰 Lương định mức / tháng (gắn ID nhân viên #${staff.idNhanVien}):",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = luongThangStr,
                    onValueChange = { luongThangStr = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Lương tháng cố định (đ / tháng)") },
                    placeholder = { Text("VD: 6000000 (để trống nếu không đặt lương tháng)") },
                    suffix = { Text("đ/tháng", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0L to "Không đặt", 4_000_000L to "4tr", 5_000_000L to "5tr", 6_000_000L to "6tr", 7_000_000L to "7tr", 8_000_000L to "8tr", 10_000_000L to "10tr").forEach { (amt, lbl) ->
                        val amtStr = if (amt == 0L) "" else amt.toString()
                        FilterPill(
                            label = lbl,
                            selected = luongThangStr == amtStr,
                            color = PosColors.Emerald,
                            onClick = { luongThangStr = amtStr }
                        )
                    }
                }
                val luongPreview = luongThangStr.toLongOrNull() ?: 0L
                Text(
                    text = if (luongPreview > 0L) {
                        "✓ Tự động phân bổ ~${formatMoney(luongPreview / 30L)}/ngày vào Lợi nhuận ròng nếu chưa lập phiếu chi lương riêng cho nhân viên này trong tháng."
                    } else {
                        "Khi chưa đặt lương định mức, bạn có thể bấm '+ Thêm chi phí' ngay bên dưới để ghi lương, thưởng, phụ cấp hoặc tạm ứng cho nhân viên này."
                    },
                    fontSize = 11.sp,
                    color = if (luongPreview > 0L) PosColors.EmeraldDark else PosColors.TextMuted
                )
            }
        }

        // Sổ chi phí, lương, thưởng & tạm ứng gắn trực tiếp cho nhân viên này
        if (!isNew) {
            SectionCard(
                title = "Chi phí, Lương & Thưởng của ${staff.tenNhanVien} (${staffExpenses.size})",
                icon = "💸",
                trailingContent = {
                    Button(
                        onClick = onAddExpenseForStaff,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Blue),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thêm chi phí NV", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            ) {
                if (staffExpenses.isEmpty()) {
                    Text(
                        text = "Chưa có phiếu chi lương, thưởng hay phụ cấp nào gắn cho '${staff.tenNhanVien}'. Bấm '+ Thêm chi phí NV' để ghi nhận nhanh (tự động đồng bộ sang mục Chi phí & Báo cáo lợi nhuận).",
                        fontSize = 12.sp,
                        color = PosColors.TextMuted
                    )
                } else {
                    val totalEmpSpent = remember(staffExpenses) { staffExpenses.sumOf { it.soTien } }
                    Text(
                        text = "Tổng đã ghi nhận cho nhân viên này: ${formatMoney(totalEmpSpent)} (${staffExpenses.size} khoản)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.Blue
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        staffExpenses.take(8).forEach { cp ->
                            ExpenseLedgerItemRow(
                                cp = cp,
                                todayEpochDay = todayEpochDay,
                                onEdit = { onEditExpense(cp) },
                                onDelete = { onDeleteExpense(cp) }
                            )
                        }
                    }
                }
            }
        }

        // Chọn nhanh Vai trò mẫu
        SectionCard(title = "1. Chọn nhanh Vai trò mẫu (tự gán bộ quyền gợi ý)", icon = "🎖️") {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StaffRole.entries.forEach { roleOpt ->
                    val sel = selectedRole == roleOpt
                    Surface(
                        onClick = {
                            selectedRole = roleOpt
                            selectedPerms = roleOpt.defaultPermissions
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) Color(roleOpt.badgeColorHex) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (sel) Color(roleOpt.badgeColorHex) else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(roleOpt.icon, fontSize = 15.sp)
                            Text(
                                text = roleOpt.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        // Bảng gạt 11 Quyền thao tác chi tiết
        SectionCard(
            title = "2. Phân quyền chi tiết cho riêng nhân viên này (${if (isAdminRole) StaffPermission.entries.size else selectedPerms.size}/${StaffPermission.entries.size})",
            icon = "🔐",
            trailingContent = {
                if (!isAdminRole) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = { selectedPerms = StaffPermission.entries.toSet() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Bật hết", fontSize = 11.5.sp) }
                        TextButton(
                            onClick = { selectedPerms = emptySet() },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                        ) { Text("Tắt hết", fontSize = 11.5.sp, color = PosColors.Rose) }
                    }
                }
            }
        ) {
            if (isAdminRole) {
                Text(
                    text = "👑 Vai trò Chủ cửa hàng / Admin luôn có toàn bộ quyền hệ thống. Chọn vai trò Quản lý / Thu ngân / Nhân viên / Thủ kho nếu muốn giới hạn từng quyền cụ thể.",
                    fontSize = 12.sp,
                    color = PosColors.EmeraldDark,
                    fontWeight = FontWeight.Medium
                )
            }

            groupedPermissions.forEach { (groupName, perms) ->
                Text(
                    text = groupName.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
                perms.forEach { perm ->
                    val checked = isAdminRole || (perm in selectedPerms)
                    Surface(
                        onClick = {
                            if (!isAdminRole) {
                                selectedPerms = if (checked) selectedPerms - perm else selectedPerms + perm
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (checked) PosColors.EmeraldBg.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(
                            1.dp,
                            if (checked) PosColors.Emerald.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(perm.icon, fontSize = 18.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(perm.title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                Text(perm.subtitle, fontSize = 11.sp, color = PosColors.TextMuted)
                            }
                            Switch(
                                checked = checked,
                                enabled = !isAdminRole,
                                onCheckedChange = { on ->
                                    if (!isAdminRole) {
                                        selectedPerms = if (on) selectedPerms + perm else selectedPerms - perm
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        // Thanh Lưu & Xóa/Khóa
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!isNew) {
                OutlinedButton(
                    onClick = {
                        isSaving = true
                        errMsg = null
                        scope.launch {
                            val res = NhanSuRepository.deleteOrToggleNhanVien(staff.idNhanVien)
                            isSaving = false
                            res.onSuccess { mode ->
                                val msg = when (mode) {
                                    "XOA" -> "Đã xóa nhân viên '${staff.tenNhanVien}'!"
                                    "KHOA" -> "Nhân viên '${staff.tenNhanVien}' đã có lịch sử thu tiền -> đã chuyển sang ĐÃ KHÓA!"
                                    else -> "Đã mở khóa lại tài khoản '${staff.tenNhanVien}'!"
                                }
                                onDeletedOrLocked(msg)
                            }.onFailure { e ->
                                errMsg = e.message ?: "Không thể thao tác!"
                            }
                        }
                    },
                    enabled = !isSaving,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                    border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Xóa / Khóa", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
                    if (taiKhoan.isBlank()) {
                        errMsg = "Vui lòng nhập tên đăng nhập!"
                        return@Button
                    }
                    if (hoTen.isBlank()) {
                        errMsg = "Vui lòng nhập họ tên nhân viên!"
                        return@Button
                    }
                    isSaving = true
                    errMsg = null
                    val payload = staff.copy(
                        tenDangNhap = taiKhoan.trim(),
                        tenNhanVien = hoTen.trim(),
                        phone = sdt.trim(),
                        loaiNhanVien = selectedRole.code,
                        quyenHan = if (isAdminRole) "ALL" else StaffPermission.encodeSet(selectedPerms),
                        trangThai = if (dangHoatDong) 1 else 0,
                        luongThang = luongThangStr.toLongOrNull() ?: 0L
                    )
                    scope.launch {
                        val res = NhanSuRepository.saveNhanVien(payload, matKhauMoi = matKhauMoi)
                        isSaving = false
                        res.onSuccess(onSaved).onFailure { e ->
                            errMsg = e.message ?: "Không thể lưu nhân viên!"
                        }
                    }
                },
                enabled = !isSaving,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (isSaving) "Đang lưu..." else if (isNew) "Tạo nhân viên & Lưu quyền" else "Lưu thay đổi & Phân quyền",
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DialogDoiMatKhauCaNhan(
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var oldPass by remember { mutableStateOf("") }
    var newPass by remember { mutableStateOf("") }
    var errMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = { Text("🔑 Đổi mật khẩu cá nhân", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tài khoản: @${SessionManager.currentUser?.tenDangNhap ?: "admin"}", fontSize = 12.5.sp, color = PosColors.TextSecondary)
                if (errMsg != null) {
                    Text(errMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedTextField(
                    value = oldPass,
                    onValueChange = { oldPass = it },
                    label = { Text("Mật khẩu hiện tại (*)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = newPass,
                    onValueChange = { newPass = it },
                    label = { Text("Mật khẩu mới (*)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSaving = true
                    errMsg = null
                    scope.launch {
                        val res = NhanSuRepository.doiMatKhauCaNhan(oldPass, newPass)
                        isSaving = false
                        res.onSuccess { onSuccess() }.onFailure { e ->
                            errMsg = e.message ?: "Không đổi được mật khẩu!"
                        }
                    }
                },
                enabled = !isSaving
            ) {
                Text(if (isSubmittingLabel(isSaving)) "Đang lưu..." else "Cập nhật mật khẩu", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSaving) { Text("Hủy") }
        }
    )
}

private fun isSubmittingLabel(v: Boolean): Boolean = v
