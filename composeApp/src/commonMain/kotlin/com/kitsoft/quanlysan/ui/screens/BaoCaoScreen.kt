package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.theme.headerGradientBrush
import com.kitsoft.quanlysan.ui.components.ChiPhiVaLoiNhuanTabContent
import com.kitsoft.quanlysan.ui.components.HoaDonPrintTrackingTableCard
import com.kitsoft.quanlysan.ui.components.InvoicePrintLogInlineSection
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/**
 * Màn hình Báo cáo Doanh thu & Kinh doanh:
 *  - Tab 0: Tổng quan hôm nay (KPIs, Biểu đồ Donut/Cột, Doanh thu theo người thu tiền).
 *  - Tab 1: Báo cáo chi tiết Doanh thu & Khuyến mãi (Đã khuyến mãi bao nhiêu, mỗi CTKM còn bao nhiêu lượt,
 *           và lịch sử hóa đơn kèm popup xem chi tiết từng dòng món & dòng tách 🎁 KM).
 */
@Composable
fun BaoCaoScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (!SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG)) {
        NhanSuThuScreen(repository = repository, onShowFlash = onShowFlash, modifier = modifier)
        return
    }
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()
    val sans by repository.sanList.collectAsState()
    val menuList by repository.menuList.collectAsState()
    val khuyenMaiList by repository.khuyenMaiList.collectAsState()
    val vatTuList by KhoRepository.vatTuList.collectAsState()
    val staffSummaries by NhanSuRepository.staffSummaries.collectAsState()

    var reportSubTab by remember { mutableStateOf(0) } // 0: Tổng quan, 1: Doanh thu & KM, 2: Hủy món, 3: Lợi nhuận, 4: Lịch sử in
    var rangeIndex by remember { mutableStateOf(0) }   // 0: Hôm nay, 1: 7 ngày, 2: 30 ngày, 3: Tất cả
    var detailReport by remember { mutableStateOf(DoanhThuKhuyenMaiReport()) }
    var huyReport by remember { mutableStateOf(ThongKeHuyMonReport()) }
    var loiNhuanReport by remember { mutableStateOf(LoiNhuanRongReport()) }
    var printLogs by remember { mutableStateOf<List<HoaDonPrintLogRow>>(emptyList()) }
    var huyReportError by remember { mutableStateOf<String?>(null) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var viewingInvoice by remember { mutableStateOf<PaidInvoiceReportRow?>(null) }
    var overviewDonutMode by remember { mutableStateOf(0) } // 0: Nguồn thu (nếu có giờ) / Phương thức, 1: TM vs CK
    var overviewRightMode by remember { mutableStateOf(0) } // 0: Top bán chạy, 1: Đang mở
    var overviewTableMode by remember { mutableStateOf(0) } // 0: Thu ngân, 1: Hóa đơn mới nhất

    fun computeRangeEpochs(idx: Int): Pair<Long, Long> {
        val tz = TimeZone.currentSystemDefault()
        val today = Clock.System.now().toLocalDateTime(tz).date
        val startMs = when (idx) {
            0 -> today.atStartOfDayIn(tz).toEpochMilliseconds()
            1 -> today.minus(DatePeriod(days = 6)).atStartOfDayIn(tz).toEpochMilliseconds()
            2 -> today.minus(DatePeriod(days = 29)).atStartOfDayIn(tz).toEpochMilliseconds()
            else -> 0L
        }
        return startMs to Long.MAX_VALUE
    }

    suspend fun loadDetailReport(idx: Int = rangeIndex) {
        isLoadingDetail = true
        huyReportError = null
        val (fromMs, toMs) = computeRangeEpochs(idx)
        NhanSuRepository.refreshAll(fromMs, toMs)
        repository.getDoanhThuVaKhuyenMaiReport(fromMs, toMs).onSuccess { rep ->
            detailReport = rep
        }
        repository.getThongKeHuyMonReport(fromMs, toMs).onSuccess { rep ->
            huyReport = rep
        }.onFailure { err ->
            huyReportError = err.message ?: "Không tải được dữ liệu hủy món"
        }
        repository.getBaoCaoLoiNhuanRong(fromMs, toMs).onSuccess { rep ->
            loiNhuanReport = rep
        }
        repository.getLichSuInHoaDon(idHdon = 0L, fromEpochMs = fromMs, toEpochMs = toMs, limit = 300).onSuccess { logs ->
            printLogs = logs
        }
        isLoadingDetail = false
    }

    LaunchedEffect(Unit) {
        KhoRepository.refreshAll()
        repository.refreshKhuyenMai()
    }

    LaunchedEffect(rangeIndex, sans, khuyenMaiList, reportSubTab) {
        loadDetailReport(rangeIndex)
    }

    val kpi = remember(sans) { repository.getKpiReport() }
    val unitLower = ThemePreferences.tenDonViThuong
    val hasKho = OperatingMode.hienKho
    val isChiBanHang = OperatingMode.isSingleOrderMode
    val rangeTitle = when (rangeIndex) {
        0 -> "Hôm nay"
        1 -> "7 ngày qua"
        2 -> "30 ngày qua"
        else -> "Tất cả"
    }

    // Số liệu thống nhất theo kỳ lọc (Hôm nay đồng bộ ưu tiên giữa detailReport & kpi thực tế)
    val overviewRevenue = if (rangeIndex == 0 && detailReport.soHoaDonDaThu == 0 && kpi.daThuHomNay > 0L) {
        kpi.daThuHomNay
    } else {
        detailReport.tongDoanhThuThucThu
    }
    val overviewOrderCount = if (rangeIndex == 0 && detailReport.soHoaDonDaThu == 0 && kpi.soDonDaThu > 0) {
        kpi.soDonDaThu
    } else {
        detailReport.soHoaDonDaThu
    }
    val avgOrderValue = if (overviewOrderCount > 0) overviewRevenue / overviewOrderCount else 0L
    val overviewCash = if (rangeIndex == 0 && detailReport.tienMatThucThu == 0L && detailReport.chuyenKhoanThucThu == 0L) {
        overviewRevenue
    } else {
        detailReport.tienMatThucThu
    }
    val overviewBank = detailReport.chuyenKhoanThucThu
    val overviewTienGio = if (rangeIndex == 0 && detailReport.danhSachHoaDon.isEmpty()) {
        kpi.tienGio
    } else {
        detailReport.danhSachHoaDon.sumOf { it.tienGio }
    }
    val overviewTienMon = (overviewRevenue - overviewTienGio).coerceAtLeast(0L)
    val hasHourly = !AppConfig.isShopMode && !isChiBanHang && overviewTienGio > 0L

    val slices = remember(overviewTienMon, overviewTienGio, overviewCash, overviewBank, hasHourly, overviewDonutMode, unitLower) {
        if (hasHourly && overviewDonutMode == 0) {
            listOf(
                ChartSlice(
                    label = "Tiền món / dịch vụ",
                    value = overviewTienMon.toDouble(),
                    formattedValue = formatMoney(overviewTienMon),
                    color = PosColors.Blue
                ),
                ChartSlice(
                    label = "Tiền giờ $unitLower",
                    value = overviewTienGio.toDouble(),
                    formattedValue = formatMoney(overviewTienGio),
                    color = PosColors.Emerald
                )
            )
        } else {
            listOf(
                ChartSlice(
                    label = "Tiền mặt",
                    value = overviewCash.toDouble(),
                    formattedValue = formatMoney(overviewCash),
                    color = PosColors.Emerald
                ),
                ChartSlice(
                    label = "Chuyển khoản",
                    value = overviewBank.toDouble(),
                    formattedValue = formatMoney(overviewBank),
                    color = PosColors.Blue
                )
            )
        }
    }

    // Top 5 mặt hàng bán chạy nhất trong kỳ lọc (tính từ chi tiết hóa đơn đã thu)
    val topSellingBars = remember(detailReport.danhSachHoaDon) {
        val grouped = linkedMapOf<String, Pair<Double, Long>>()
        detailReport.danhSachHoaDon.forEach { inv ->
            inv.items.filter { !it.isKhuyenMaiLine && it.thanhTien > 0L }.forEach { item ->
                val name = item.tenFood.trim().ifBlank { "Món khác" }
                val prev = grouped[name] ?: (0.0 to 0L)
                grouped[name] = (prev.first + item.soLuong) to (prev.second + item.thanhTien)
            }
        }
        grouped.entries
            .sortedByDescending { it.value.second }
            .take(5)
            .map { (name, pair) ->
                BarGroupItem(
                    label = "$name (${formatSo(pair.first)})",
                    primaryValue = pair.second.toDouble(),
                    secondaryValue = 0.0,
                    formattedTotal = formatMoney(pair.second)
                )
            }
    }

    // Chỉ lấy các bàn/sân thực sự đang mở & có phát sinh > 0 (không hiển thị hàng loạt dòng 0 đ vô nghĩa)
    val activeTablesBars = remember(sans) {
        sans.filter { it.tinhTrang == TinhTrangSan.DANG_THUE && it.tongTienTamTinh > 0L }
            .sortedByDescending { it.tongTienTamTinh }
            .take(5)
            .map { san ->
                val elapsedMins = run {
                    val hMatch = Regex("(\\d+)\\s*h").find(san.thoiGianDaChoi)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val mMatch = Regex("(\\d+)\\s*[mp]").find(san.thoiGianDaChoi)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    (hMatch * 60L + mMatch).coerceAtLeast(1L)
                }
                val rawGio = if (san.donGiaGio > 0L) {
                    com.kitsoft.quanlysan.model.computeHourlyFeeByMinutes(san.donGiaGio, elapsedMins)
                        .coerceAtMost(san.tongTienTamTinh)
                } else 0L
                val gio = rawGio.toDouble()
                val dv = (san.tongTienTamTinh.toDouble() - gio).coerceAtLeast(0.0)
                BarGroupItem(
                    label = san.tenBan,
                    primaryValue = dv,
                    secondaryValue = gio,
                    formattedTotal = formatMoney(san.tongTienTamTinh)
                )
            }
    }

    val isDirectStockReport = AppConfig.isShopMode || !OperatingMode.dinhLuong
    val showAdvancedProfit = OperatingMode.baoCaoNangCao
    LaunchedEffect(showAdvancedProfit) {
        if (!showAdvancedProfit && reportSubTab == 3) {
            reportSubTab = 0
        }
    }
    val giaTriKho = remember(vatTuList, menuList, isDirectStockReport) {
        if (isDirectStockReport) {
            menuList.filter { it.coQuanLyTon && it.slTon > 0.0 }.sumOf { it.slTon * it.giaVon }
        } else {
            val vtuVal = vatTuList.filter { it.dangDung }.sumOf { it.giaTriTon }
            val directVal = menuList
                .filter { it.quanLyTon == D_FOOD_MON.QUAN_LY_TON_MUA_BAN_TRUC_TIEP && it.slTon > 0.0 }
                .sumOf { it.slTon * it.giaVon }
            vtuVal + directVal
        }
    }
    val sapHetCount = remember(vatTuList, menuList, isDirectStockReport) {
        if (isDirectStockReport) {
            menuList.count { it.hetHangShop || it.sapHetShop }
        } else {
            val vtuLow = vatTuList.count { it.dangDung && (it.sapHet || it.hetHang) }
            val directLow = menuList.count {
                it.quanLyTon == D_FOOD_MON.QUAN_LY_TON_MUA_BAN_TRUC_TIEP && (it.hetHangShop || it.sapHetShop)
            }
            vtuLow + directLow
        }
    }

    val unpaidCountDisplay = if (detailReport.soHoaDonTinhTienChuaThu > 0) detailReport.soHoaDonTinhTienChuaThu else kpi.soDonTinhTienChuaThu
    val unpaidAmtDisplay = if (detailReport.soHoaDonTinhTienChuaThu > 0) detailReport.tongTienTinhTienChuaThu else kpi.daTinhTienChuaThu

    fun refreshAllReports() {
        scope.launch {
            KhoRepository.refreshAll()
            repository.refreshKhuyenMai()
            loadDetailReport(rangeIndex)
            onShowFlash("ĐÃ CẬP NHẬT BÁO CÁO", "Đã làm mới toàn bộ số liệu kỳ $rangeTitle.")
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .smartphoneVerticalScroll()
            .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. THANH ĐIỀU HƯỚNG & BỘ LỌC KỲ THỐNG NHẤT (1 THANH GỌN DUY NHẤT — KHÔNG LẶP LẠI BỘ LỌC Ở TỪNG TAB)
        ReportUnifiedTopBar(
            selectedTab = reportSubTab,
            onSelectTab = { reportSubTab = it },
            rangeIndex = rangeIndex,
            onSelectRange = { rangeIndex = it },
            huyCount = huyReport.tongSoLanHuy,
            printCount = printLogs.size,
            isLoading = isLoadingDetail,
            onRefresh = { refreshAllReports() }
        )

        if (reportSubTab == 4) {
            HoaDonPrintTrackingTableCard(printLogs = printLogs)
        } else if (reportSubTab == 3 && showAdvancedProfit) {
            ChiPhiVaLoiNhuanTabContent(
                report = loiNhuanReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                repository = repository,
                onSelectRange = { rangeIndex = it },
                onReload = { scope.launch { loadDetailReport(rangeIndex) } },
                onShowFlash = onShowFlash,
                showRangeFilter = false
            )
        } else if (reportSubTab == 2) {
            ThongKeHuyMonContent(
                report = huyReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                errorMessage = huyReportError,
                onSelectRange = { rangeIndex = it },
                showRangeFilter = false
            )
        } else if (reportSubTab == 1) {
            DoanhThuKhuyenMaiDetailContent(
                report = detailReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                onSelectRange = { rangeIndex = it },
                onViewInvoice = { viewingInvoice = it },
                showRangeFilter = false
            )
        } else {
            // 2. THẺ TỔNG HỢP ĐIỀU HÀNH PHẲNG KIỂU MISA (1 CARD DUY NHẤT, KHÔNG LẶP SỐ LIỆU)
            ExecutiveSummaryCard(
                rangeTitle = rangeTitle,
                revenue = overviewRevenue,
                orderCount = overviewOrderCount,
                avgOrderValue = avgOrderValue,
                unpaidCount = unpaidCountDisplay,
                unpaidAmount = unpaidAmtDisplay,
                netProfit = loiNhuanReport.loiNhuanRong,
                showProfit = showAdvancedProfit,
                cashAmount = overviewCash,
                bankAmount = overviewBank,
                discountAmount = detailReport.tongTienDaKhuyenMai,
                discountOrderCount = detailReport.soHoaDonCoKhuyenMai,
                hasKho = hasKho,
                stockValue = giaTriKho,
                lowStockCount = sapHetCount,
                activeTablesCount = kpi.soSanDangChoi,
                totalTablesCount = sans.size,
                unitLower = unitLower,
                onClickUnpaid = { reportSubTab = 1 },
                onClickProfit = { reportSubTab = 3 },
                onClickDiscount = { reportSubTab = 1 }
            )

            // 3. HÀNG BIỂU ĐỒ CÂN ĐỐI 2 CỘT: TRÁI (CƠ CẤU DOANH THU) | PHẢI (TOP BÁN CHẠY / ĐANG PHỤC VỤ)
            val showRightActiveTables = !isChiBanHang && activeTablesBars.isNotEmpty() && overviewRightMode == 1
            val rightChartTitle = if (showRightActiveTables) "Đang phục vụ (${activeTablesBars.size} $unitLower)" else "Top bán chạy (giá gốc) • $rangeTitle"
            val rightChartItems = if (showRightActiveTables) activeTablesBars else topSellingBars

            @Composable
            fun LeftRevenueChartCard(cardModifier: Modifier) {
                PosCard(elevation = 2.dp, modifier = cardModifier) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Cơ cấu doanh thu",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasHourly) {
                                CompactSegmentToggle(
                                    options = listOf("Nguồn thu", "TM / CK"),
                                    selectedIndex = overviewDonutMode,
                                    onSelect = { overviewDonutMode = it }
                                )
                            } else {
                                Text(
                                    text = "Tiền mặt / Chuyển khoản",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        ExecutiveDonutVisual(
                            centerTitle = "Thực thu",
                            centerValue = formatMoney(overviewRevenue),
                            slices = slices
                        )
                    }
                }
            }

            @Composable
            fun RightTopItemsOrActiveCard(cardModifier: Modifier) {
                PosCard(elevation = 2.dp, modifier = cardModifier) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = rightChartTitle,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            if (!isChiBanHang && activeTablesBars.isNotEmpty()) {
                                CompactSegmentToggle(
                                    options = listOf("Bán chạy", "Đang mở (${activeTablesBars.size})"),
                                    selectedIndex = overviewRightMode,
                                    onSelect = { overviewRightMode = it }
                                )
                            }
                        }

                        if (rightChartItems.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(126.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (showRightActiveTables) "Hiện không có $unitLower nào đang phục vụ" else "Chưa có mặt hàng phát sinh trong kỳ $rangeTitle",
                                    fontSize = 12.5.sp,
                                    color = PosColors.TextMuted,
                                    textAlign = TextAlign.Center
                                )
                            }
                        } else {
                            val maxVal = rightChartItems.maxOfOrNull { it.primaryValue + it.secondaryValue }?.coerceAtLeast(1.0) ?: 1.0
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                rightChartItems.forEachIndexed { idx, item ->
                                    val primaryFrac = (item.primaryValue / maxVal).toFloat().coerceIn(0f, 1f)
                                    val secondaryFrac = (item.secondaryValue / maxVal).toFloat().coerceIn(0f, 1f)
                                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${idx + 1}. ${item.label}",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            Text(
                                                text = item.formattedTotal,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(7.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                        ) {
                                            if (primaryFrac > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(primaryFrac)
                                                        .background(MaterialTheme.colorScheme.primary)
                                                )
                                            }
                                            if (secondaryFrac > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(secondaryFrac.coerceAtMost(1f - primaryFrac))
                                                        .background(PosColors.Emerald)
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

            if (windowInfo.isLarge && windowInfo.widthDp >= 860.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    LeftRevenueChartCard(Modifier.weight(1f))
                    RightTopItemsOrActiveCard(Modifier.weight(1.1f))
                }
            } else {
                LeftRevenueChartCard(Modifier.fillMaxWidth())
                RightTopItemsOrActiveCard(Modifier.fillMaxWidth())
            }

            // 4. BẢNG DỮ LIỆU GỌN: DOANH THU THEO THU NGÂN / HÓA ĐƠN MỚI NHẤT (CHUẨN AGENTS.MD RULE 4)
            ExecutiveOverviewBottomTableCard(
                selectedMode = overviewTableMode,
                onSelectMode = { overviewTableMode = it },
                rangeTitle = rangeTitle,
                staffSummaries = staffSummaries,
                recentInvoices = detailReport.danhSachHoaDon,
                onViewInvoice = { viewingInvoice = it },
                onViewAllInvoices = { reportSubTab = 1 }
            )
        }
    }

    viewingInvoice?.let { inv ->
        DialogChiTietHoaDonDaThu(
            invoice = inv,
            repository = repository,
            onShowFlash = onShowFlash,
            onChanged = {
                viewingInvoice = null
                scope.launch {
                    val tz = TimeZone.currentSystemDefault()
                    val todayStart = Clock.System.now().toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
                    KhoRepository.refreshAll()
                    NhanSuRepository.refreshAll(todayStart, Long.MAX_VALUE)
                    repository.refreshKhuyenMai()
                    loadDetailReport(rangeIndex)
                }
            },
            onDismiss = { viewingInvoice = null }
        )
    }
}

/**
 * Nội dung Tab Báo cáo chi tiết Doanh thu & Khuyến mãi:
 *  1. Chọn kỳ thời gian (Hôm nay, 7 ngày, 30 ngày, Toàn bộ)
 *  2. 4 KPI: Doanh thu gốc (trước KM), Tổng tiền đã khuyến mãi, Thực thu (sau KM), Lượt KM còn lại
 *  3. Bảng thống kê từng Chương trình Khuyến mãi (Đã dùng bao nhiêu lượt, Còn lại bao nhiêu lượt, Đã giảm bao nhiêu tiền)
 *  4. Bảng danh sách Hóa đơn chi tiết (chạm mở popup xem các dòng món + dòng tách 🎁 KM từng món)
 */
@Composable
private fun DoanhThuKhuyenMaiDetailContent(
    report: DoanhThuKhuyenMaiReport,
    rangeIndex: Int,
    isLoading: Boolean,
    onSelectRange: (Int) -> Unit,
    onViewInvoice: (PaidInvoiceReportRow) -> Unit,
    showRangeFilter: Boolean = true
) {
    val windowInfo = LocalWindowSizeInfo.current
    var onlyDiscountedBills by remember { mutableStateOf(false) }
    var billSearch by remember { mutableStateOf("") }

    val rangeLabels = listOf(
        0 to "📅 Hôm nay",
        1 to "🗓️ 7 ngày qua",
        2 to "📆 30 ngày qua",
        3 to "♾️ Toàn bộ lịch sử"
    )

    val limitedPrograms = remember(report.theoChuongTrinhKm) {
        report.theoChuongTrinhKm.filter { it.soLuotToiDa > 0 }
    }
    val totalRemainLuot = remember(limitedPrograms) {
        limitedPrograms.sumOf { it.soLuotConLai.coerceAtLeast(0) }
    }
    val totalUsedLuot = remember(report.theoChuongTrinhKm) {
        report.theoChuongTrinhKm.sumOf { it.soLuotDaDung }
    }

    val filteredInvoices = remember(report.danhSachHoaDon, onlyDiscountedBills, billSearch) {
        report.danhSachHoaDon
            .filter { !onlyDiscountedBills || it.giamGia > 0L || it.idKmai > 0L }
            .filter {
                billSearch.isBlank() ||
                    it.tenBan.containsVietnamese(billSearch) ||
                    it.tenKhach.containsVietnamese(billSearch) ||
                    it.nguoiThuTien.containsVietnamese(billSearch) ||
                    it.tenKhuyenMai.containsVietnamese(billSearch) ||
                    it.idHdon.toString().contains(billSearch.trim())
            }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showRangeFilter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Kỳ báo cáo:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted)
                rangeLabels.forEach { (idx, label) ->
                    FilterPill(
                        label = label,
                        selected = rangeIndex == idx,
                        color = MaterialTheme.colorScheme.primary,
                        onClick = { onSelectRange(idx) }
                    )
                }
                if (isLoading) {
                    Spacer(Modifier.width(6.dp))
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
        }

        // 4 KPI Doanh thu gốc / Đã khuyến mãi / Thực thu / Lượt KM còn lại
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Doanh thu gốc (Trước KM)",
                    value = formatMoney(report.tongDoanhThuGoc),
                    accentColor = PosColors.Blue,
                    icon = Icons.Default.Receipt,
                    subtitle = "${report.soHoaDonDaThu} hóa đơn đã thu",
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "🎁 Tổng đã khuyến mãi",
                    value = "-${formatMoney(report.tongTienDaKhuyenMai)}",
                    accentColor = PosColors.Amber,
                    icon = Icons.Default.CardGiftcard,
                    subtitle = "${report.soHoaDonCoKhuyenMai} đơn có áp dụng KM",
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Doanh thu thực thu (Sau KM)",
                    value = formatMoney(report.tongDoanhThuThucThu),
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.Payments,
                    subtitle = "TM ${formatMoney(report.tienMatThucThu)} • CK ${formatMoney(report.chuyenKhoanThucThu)}",
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "🎟️ Lượt khuyến mãi",
                    value = if (limitedPrograms.isNotEmpty()) "Còn $totalRemainLuot lượt" else "Không giới hạn",
                    accentColor = PosColors.Orange,
                    icon = Icons.Default.ConfirmationNumber,
                    subtitle = "Đã dùng tổng cộng $totalUsedLuot lượt (${report.theoChuongTrinhKm.size} CTKM)",
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMetricCard(
                        title = "Doanh thu gốc",
                        value = formatMoney(report.tongDoanhThuGoc),
                        accentColor = PosColors.Blue,
                        icon = Icons.Default.Receipt,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "🎁 Đã khuyến mãi",
                        value = "-${formatMoney(report.tongTienDaKhuyenMai)}",
                        accentColor = PosColors.Amber,
                        icon = Icons.Default.CardGiftcard,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMetricCard(
                        title = "Thực thu sau KM",
                        value = formatMoney(report.tongDoanhThuThucThu),
                        accentColor = PosColors.Emerald,
                        icon = Icons.Default.Payments,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "🎟️ Lượt KM còn lại",
                        value = if (limitedPrograms.isNotEmpty()) "Còn $totalRemainLuot lượt" else "Đã dùng $totalUsedLuot lượt",
                        accentColor = PosColors.Orange,
                        icon = Icons.Default.ConfirmationNumber,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // BẢNG 1: THỐNG KÊ THEO TỪNG CHƯƠNG TRÌNH KHUYẾN MÃI (ĐÃ GIẢM BAO NHIÊU • CÒN BAO NHIÊU LƯỢT)
        PosCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "🎁 Báo cáo theo Chương trình Khuyến mãi (${report.theoChuongTrinhKm.size})",
                            style = PosText.sectionTitle,
                            fontSize = 15.sp
                        )
                        Text(
                            "Theo dõi chính xác mỗi chương trình đã giảm bao nhiêu tiền, đã dùng bao nhiêu lượt và còn bao nhiêu lượt.",
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                }

                if (report.theoChuongTrinhKm.isEmpty()) {
                    Text(
                        "Chưa có chương trình khuyến mãi nào được tạo. Bạn có thể tạo tại mục Thực đơn -> Khuyến mãi.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    report.theoChuongTrinhKm.forEach { row ->
                        val isOut = row.soLuotToiDa > 0 && row.soLuotConLai <= 0
                        val quotaBadgeColor = when {
                            isOut -> PosColors.Rose
                            row.soLuotToiDa > 0 && row.soLuotConLai <= 5 -> PosColors.Amber
                            row.trangThai != 0 -> PosColors.Emerald
                            else -> PosColors.Slate
                        }
                        val quotaText = when {
                            row.soLuotToiDa <= 0 -> "♾️ Không giới hạn • Đã dùng ${row.soLuotDaDung} lượt"
                            isOut -> "⛔ Đã hết lượt (${row.soLuotDaDung}/${row.soLuotToiDa} lượt)"
                            else -> "🎟️ Còn ${row.soLuotConLai}/${row.soLuotToiDa} lượt (đã dùng ${row.soLuotDaDung})"
                        }

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = row.tenKm,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        StatusPill(text = row.maKm, color = PosColors.Amber, fontSize = 10f)
                                        StatusPill(
                                            text = if (row.trangThai != 0) "Đang bật" else "Tạm tắt",
                                            color = if (row.trangThai != 0) PosColors.Emerald else PosColors.Slate,
                                            fontSize = 10f
                                        )
                                    }
                                    StatusPill(
                                        text = quotaText,
                                        color = quotaBadgeColor,
                                        filled = isOut,
                                        fontSize = 10.5f
                                    )
                                }

                                if (row.soLuotToiDa > 0) {
                                    val usedRatio = (row.soLuotDaDung.toFloat() / row.soLuotToiDa.toFloat()).coerceIn(0f, 1f)
                                    LinearProgressIndicator(
                                        progress = { usedRatio },
                                        color = quotaBadgeColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "🍽️ ${row.nhanMucGiam}  •  📅 ${row.moTaThuApDung}  •  ⏳ ${row.moTaThoiHan}",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextSecondary,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text("Đơn áp dụng trong kỳ", fontSize = 11.sp, color = PosColors.TextMuted)
                                        Text("${row.soDonTrongKy} đơn", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Doanh thu gốc", fontSize = 11.sp, color = PosColors.TextMuted)
                                        Text(formatMoney(row.doanhThuGocTrongKy), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("🎁 Đã khuyến mãi (kỳ)", fontSize = 11.sp, color = PosColors.Amber)
                                        Text(
                                            text = "-${formatMoney(row.tienDaKhuyenMaiTrongKy)}",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.Amber
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text("Thực thu sau KM", fontSize = 11.sp, color = PosColors.TextMuted)
                                        Text(
                                            text = formatMoney(row.doanhThuThucThuTrongKy),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.EmeraldDark
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // BẢNG 1B: TÁCH RIÊNG HÓA ĐƠN ĐÃ TÍNH TIỀN NHƯNG CHƯA THU TIỀN (KHÔNG CỘNG VÀO TỔNG DOANH THU)
        if (report.soHoaDonTinhTienChuaThu > 0) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.5.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(PosColors.Orange.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PendingActions,
                                contentDescription = null,
                                tint = PosColors.Orange,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Hóa đơn đã tính tiền — Chưa thu tiền (${report.soHoaDonTinhTienChuaThu} đơn)",
                                style = PosText.sectionTitle,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Các hóa đơn này đã báo bill cho khách nhưng chưa bấm Thu tiền -> KHÔNG cộng vào Tổng doanh thu thực thu.",
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted
                            )
                        }
                        StatusPill(
                            text = "Chờ thu: ${formatMoney(report.tongTienTinhTienChuaThu)}",
                            color = PosColors.Orange,
                            filled = false,
                            fontSize = 11.5f
                        )
                    }

                    report.danhSachHoaDonChuaThu.forEach { inv ->
                        val dishCount = inv.items.count { !it.isKhuyenMaiLine }
                        Surface(
                            onClick = { onViewInvoice(inv) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = inv.tenBan.ifBlank { "Đơn #${inv.idHdon % 10000}" },
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.5.sp
                                        )
                                        StatusPill(text = "Chờ thu tiền", color = PosColors.Orange, filled = false, fontSize = 10f)
                                        if (inv.soLanIn > 0) {
                                            StatusPill(
                                                text = "🖨️ ${inv.soLanIn} lần",
                                                color = if (inv.soLanIn > 1) PosColors.Amber else PosColors.Blue,
                                                filled = false,
                                                fontSize = 9.5f
                                            )
                                        }
                                        if (inv.canhBaoTb.isNotBlank() && inv.canhBaoTb != "TB chưa duyệt") {
                                            StatusPill(
                                                text = "⚠ Lệch TB",
                                                color = PosColors.Rose,
                                                filled = false,
                                                fontSize = 9.5f
                                            )
                                        }
                                    }
                                    Text(
                                        text = buildString {
                                            append("${inv.gioBatDau} (${inv.ngayDat})")
                                            append(" • $dishCount món")
                                            if (inv.nguoiTinhTien.isNotBlank()) append(" • Tính tiền bởi: ${inv.nguoiTinhTien}")
                                            if (inv.maThietBi.isNotBlank()) append(" • TB: ${inv.maThietBi}")
                                        },
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = formatMoney(inv.tongTien),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Orange
                                    )
                                    Icon(Icons.Default.ChevronRight, contentDescription = "Xem chi tiết", tint = PosColors.TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // BẢNG 2: LỊCH SỬ HÓA ĐƠN CHI TIẾT DẠNG BẢNG DỮ LIỆU GỌN (CHUẨN AGENTS.MD RULE 4)
        PosCard(elevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Hóa đơn đã thu (${filteredInvoices.size}/${report.danhSachHoaDon.size})",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false
                    )
                    PosSearchField(
                        value = billSearch,
                        onValueChange = { billSearch = it },
                        placeholder = "Tìm bàn, thu ngân, KM, mã HĐ...",
                        modifier = Modifier.weight(1f)
                    )
                    FilterPill(
                        label = "Có KM (${report.soHoaDonCoKhuyenMai})",
                        selected = onlyDiscountedBills,
                        color = PosColors.Amber,
                        onClick = { onlyDiscountedBills = !onlyDiscountedBills }
                    )
                }

                if (filteredInvoices.isEmpty()) {
                    Text(
                        "Không có hóa đơn nào phù hợp trong kỳ đang chọn.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    CompactInvoicesDataTable(
                        invoices = filteredInvoices.take(100),
                        isWide = windowInfo.isLarge,
                        onViewInvoice = onViewInvoice
                    )
                }
            }
        }
    }
}

@Composable
private fun DialogChiTietHoaDonDaThu(
    invoice: PaidInvoiceReportRow,
    repository: SanRepository,
    onShowFlash: (String, String) -> Unit,
    onChanged: () -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val canSwitchPayment = SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val canVoidInvoice = SessionManager.hasPermission(StaffPermission.QUAN_LY_NHAN_SU)
    var isSaving by remember { mutableStateOf(false) }
    var showVoidConfirm by remember { mutableStateOf(false) }
    var voidReason by remember { mutableStateOf("") }
    var actionError by remember { mutableStateOf<String?>(null) }
    var invoicePrintLogs by remember(invoice.idHdon) { mutableStateOf<List<HoaDonPrintLogRow>>(emptyList()) }

    LaunchedEffect(invoice.idHdon) {
        if (invoice.idHdon > 0L) {
            repository.getLichSuInHoaDon(idHdon = invoice.idHdon, limit = 100).onSuccess { logs ->
                invoicePrintLogs = logs
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = 720.dp)
                .systemBarsPadding()
                .imePadding(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (invoice.daThuTien) "🧾 Chi tiết Hóa đơn Đã thu • ${invoice.tenBan}"
                            else "⏳ Chi tiết Hóa đơn Tính tiền (Chưa thu) • ${invoice.tenBan}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = if (invoice.daThuTien) MaterialTheme.colorScheme.onSurface else PosColors.Orange
                        )
                        Text(
                            if (invoice.daThuTien) {
                                "Mã #${invoice.idHdon} • ${invoice.gioKetThuc} (${invoice.ngayDat}) • Thu bởi: ${invoice.nguoiThuTien.ifBlank { "Quản lý" }}"
                            } else {
                                "Mã #${invoice.idHdon} • Tính tiền lúc ${invoice.gioBatDau} (${invoice.ngayDat}) • Chưa cộng vào Tổng doanh thu"
                            },
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .smartphoneVerticalScroll()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (invoice.items.isEmpty()) {
                        Text("Hóa đơn không có dòng chi tiết món.", fontSize = 13.sp, color = PosColors.TextMuted)
                    } else {
                        invoice.items.forEach { it ->
                            val isKm = it.isKhuyenMaiLine
                            Surface(
                                shape = RoundedCornerShape(9.dp),
                                color = if (isKm) PosColors.Amber.copy(alpha = 0.11f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                border = if (isKm) BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.30f)) else null,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = it.tenFood,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isKm) PosColors.Amber else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${formatSo(it.soLuong)} ${it.dviTinh.ifBlank { "phần" }} × ${formatMoney(it.donGia)}",
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted
                                        )
                                    }
                                    Text(
                                        text = formatMoney(it.thanhTien),
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isKm) PosColors.Amber else PosColors.EmeraldDark
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)

                    if (invoice.tienGio > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Tiền giờ:", fontSize = 13.sp, color = PosColors.TextSecondary)
                            Text(formatMoney(invoice.tienGio), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Tổng trước khuyến mãi:", fontSize = 13.sp, color = PosColors.TextSecondary)
                        Text(formatMoney(invoice.tienTruocKm), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (invoice.giamGia > 0L) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "🎁 Đã khuyến mãi (${invoice.tenKhuyenMai.ifBlank { "Khuyến mãi" }}):",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Amber
                            )
                            Text(
                                "-${formatMoney(invoice.giamGia)}",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Amber
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (invoice.daThuTien) {
                                "THỰC THU (${if (invoice.hinhThucTt == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"}):"
                            } else {
                                "CHỜ THU TIỀN (Chưa cộng doanh thu):"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (invoice.daThuTien) MaterialTheme.colorScheme.onSurface else PosColors.Orange
                        )
                        Text(
                            formatMoney(invoice.tongTien),
                            fontSize = 19.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (invoice.daThuTien) PosColors.EmeraldDark else PosColors.Orange
                        )
                    }

                    if (invoice.idHdon > 0L) {
                        InvoicePrintLogInlineSection(logs = invoicePrintLogs)
                    }

                    if (actionError != null) {
                        Text(
                            text = actionError!!,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.Rose
                        )
                    }

                    if (showVoidConfirm && invoice.daThuTien) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.Rose.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "⚠️ Hoàn / Hủy hóa đơn đã thu #${invoice.idHdon}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.Rose
                                )
                                Text(
                                    "Hệ thống sẽ trừ doanh thu đơn này, hoàn lại tồn kho đã xuất bán (phiếu Hoàn đơn), hoàn lượt khuyến mãi và ghi nhận vào Thống kê Hủy món.",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextSecondary
                                )
                                OutlinedTextField(
                                    value = voidReason,
                                    onValueChange = { voidReason = it; actionError = null },
                                    label = { Text("Lý do hủy / hoàn đơn (*)", fontSize = 12.sp) },
                                    placeholder = { Text("VD: Thu ngân bấm nhầm đơn, khách đổi trả...") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                                ) {
                                    OutlinedButton(
                                        enabled = !isSaving,
                                        onClick = { showVoidConfirm = false; actionError = null }
                                    ) { Text("Không hủy") }
                                    Button(
                                        enabled = !isSaving,
                                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                                        onClick = {
                                            val clean = voidReason.trim()
                                            if (clean.isBlank()) {
                                                actionError = "Vui lòng nhập lý do hủy / hoàn hóa đơn!"
                                                return@Button
                                            }
                                            isSaving = true
                                            actionError = null
                                            scope.launch {
                                                repository.huyHoaDonDaThu(invoice.idHdon, clean)
                                                    .onSuccess {
                                                        isSaving = false
                                                        onShowFlash(
                                                            "ĐÃ HOÀN / HỦY HÓA ĐƠN #${invoice.idHdon}",
                                                            "Đã trừ doanh thu và hoàn lại tồn kho tự động (Lý do: $clean)"
                                                        )
                                                        onChanged()
                                                    }
                                                    .onFailure { err ->
                                                        isSaving = false
                                                        actionError = err.message ?: "Không thể hủy hóa đơn!"
                                                    }
                                            }
                                        }
                                    ) {
                                        Text(if (isSaving) "Đang xử lý..." else "Xác nhận hủy HĐ", fontWeight = FontWeight.Bold)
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
                        .smartphoneHorizontalScroll()
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (invoice.daThuTien && canVoidInvoice && !showVoidConfirm) {
                        OutlinedButton(
                            enabled = !isSaving,
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                            onClick = { showVoidConfirm = true; actionError = null }
                        ) {
                            Text("↩️ Hoàn / Hủy HĐ", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (invoice.daThuTien && canSwitchPayment) {
                        val nextMethod = if (invoice.hinhThucTt == "CHUYEN_KHOAN") "TIEN_MAT" else "CHUYEN_KHOAN"
                        val nextLabel = if (nextMethod == "CHUYEN_KHOAN") "📲 Đổi sang CK" else "💵 Đổi sang Tiền mặt"
                        OutlinedButton(
                            enabled = !isSaving,
                            onClick = {
                                isSaving = true
                                actionError = null
                                scope.launch {
                                    repository.doiHinhThucThanhToanHoaDon(invoice.idHdon, nextMethod)
                                        .onSuccess {
                                            isSaving = false
                                            onShowFlash(
                                                "ĐÃ ĐỔI HÌNH THỨC THU",
                                                "Hóa đơn #${invoice.idHdon} đã chuyển sang ${if (nextMethod == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"}"
                                            )
                                            onChanged()
                                        }
                                        .onFailure { err ->
                                            isSaving = false
                                            actionError = err.message ?: "Không thể đổi hình thức thanh toán!"
                                        }
                                }
                            }
                        ) {
                            Text(nextLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Button(enabled = !isSaving, onClick = onDismiss) { Text("Đóng") }
                }
            }
        }
    }
}

// =============================================================================
// CÁC THÀNH PHẦN GIAO DIỆN BÁO CÁO ĐIỀU HÀNH GỌN SẠCH (PHONG CÁCH MISA iGOV / POS)
// =============================================================================

@Composable
private fun ReportUnifiedTopBar(
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    rangeIndex: Int,
    onSelectRange: (Int) -> Unit,
    huyCount: Int,
    printCount: Int,
    isLoading: Boolean,
    onRefresh: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val showProfitTab = OperatingMode.baoCaoNangCao
    val tabs = remember(huyCount, printCount, showProfitTab) {
        buildList {
            add(Triple(0, "Tổng quan", 0))
            add(Triple(1, "Doanh thu & KM", 0))
            if (showProfitTab) add(Triple(3, "Lợi nhuận", 0))
            add(Triple(2, "Hủy món", huyCount))
            add(Triple(4, "Lịch sử in", printCount))
        }
    }
    val ranges = remember {
        listOf(0 to "Hôm nay", 1 to "7 ngày", 2 to "30 ngày", 3 to "Tất cả")
    }

    @Composable
    fun TabStrip(modifier: Modifier = Modifier) {
        Row(
            modifier = modifier.smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEach { (id, label, badgeCount) ->
                val isSelected = selectedTab == id
                val activeColor = when (id) {
                    2 -> PosColors.Rose
                    3 -> PosColors.Emerald
                    else -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    onClick = { onSelectTab(id) },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isSelected) activeColor else Color.Transparent,
                    border = if (isSelected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false
                        )
                        if (badgeCount > 0) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (isSelected) Color.White.copy(alpha = 0.24f) else activeColor.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = "$badgeCount",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isSelected) Color.White else activeColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 5.5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    fun PeriodAndRefreshControls(fullWidth: Boolean) {
        Row(
            modifier = if (fullWidth) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = if (fullWidth) Modifier.weight(1f) else Modifier
            ) {
                Row(
                    modifier = Modifier.padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    ranges.forEach { (idx, label) ->
                        val sel = rangeIndex == idx
                        Surface(
                            onClick = { onSelectRange(idx) },
                            shape = RoundedCornerShape(7.dp),
                            color = if (sel) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shadowElevation = if (sel) 1.dp else 0.dp,
                            modifier = if (fullWidth) Modifier.weight(1f) else Modifier
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.5.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                onClick = onRefresh,
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Làm mới",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }

    PosCard(elevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        if (windowInfo.isLarge && windowInfo.widthDp >= 980.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TabStrip(modifier = Modifier.weight(1f).padding(end = 10.dp))
                PeriodAndRefreshControls(fullWidth = false)
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TabStrip(modifier = Modifier.fillMaxWidth())
                PeriodAndRefreshControls(fullWidth = true)
            }
        }
    }
}

@Composable
private fun ExecutiveSummaryCard(
    rangeTitle: String,
    revenue: Long,
    orderCount: Int,
    avgOrderValue: Long,
    unpaidCount: Int,
    unpaidAmount: Long,
    netProfit: Long,
    showProfit: Boolean = true,
    cashAmount: Long,
    bankAmount: Long,
    discountAmount: Long,
    discountOrderCount: Int,
    hasKho: Boolean,
    stockValue: Double,
    lowStockCount: Int,
    activeTablesCount: Int,
    totalTablesCount: Int,
    unitLower: String,
    onClickUnpaid: () -> Unit,
    onClickProfit: () -> Unit,
    onClickDiscount: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val profitMarginPct = if (revenue > 0L) ((netProfit * 100L) / revenue).toInt() else 0

    @Composable
    fun SubMetricCell(
        label: String,
        value: String,
        valueColor: Color,
        subText: String,
        onClick: (() -> Unit)? = null,
        modifier: Modifier = Modifier
    ) {
        val clickMod = if (onClick != null) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else Modifier
        Column(
            modifier = modifier
                .then(clickMod)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                color = PosColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                fontSize = 15.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = valueColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subText,
                fontSize = 11.sp,
                color = PosColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    PosCard(elevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Phần đầu: 1 chỉ số Doanh thu trung tâm + Số đơn + TB/đơn + Chip đơn chờ thu (nếu có)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "DOANH THU THỰC THU • ${rangeTitle.uppercase()}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                        color = PosColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatMoney(revenue),
                            fontSize = if (windowInfo.isLarge) 26.sp else 22.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = buildString {
                                    append("$orderCount hóa đơn")
                                    if (avgOrderValue > 0L && windowInfo.widthDp >= 480.dp) {
                                        append(" • TB ${formatMoney(avgOrderValue)}")
                                    }
                                },
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                if (unpaidCount > 0) {
                    Surface(
                        onClick = onClickUnpaid,
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.AmberBg,
                        border = BorderStroke(1.dp, PosColors.Orange.copy(alpha = 0.45f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PendingActions,
                                contentDescription = null,
                                tint = PosColors.Orange,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "$unpaidCount chờ thu • ${formatMoney(unpaidAmount)}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Orange,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Default.ChevronRight,
                                contentDescription = null,
                                tint = PosColors.Orange,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))

            // Phần dưới: 4 chỉ số bổ trợ KHÔNG lặp lại Doanh thu chính
            val profitLabel = (if (netProfit >= 0L) "+" else "") + formatMoney(netProfit)
            val profitSub = if (revenue > 0L) "Biên lợi nhuận $profitMarginPct%" else "Sau giá vốn & chi phí"
            val cashBankSub = "CK ${formatMoney(bankAmount)}"
            val discountSub = if (discountOrderCount > 0) "$discountOrderCount đơn áp dụng" else "Chưa phát sinh"
            val fourthLabel = if (hasKho) "Giá trị tồn kho" else "Đang phục vụ"
            val fourthValue = if (hasKho) formatTien(stockValue) else "$activeTablesCount/$totalTablesCount $unitLower"
            val fourthColor = if (hasKho) {
                if (lowStockCount > 0) PosColors.Amber else PosColors.EmeraldDark
            } else {
                MaterialTheme.colorScheme.primary
            }
            val fourthSub = if (hasKho) {
                if (lowStockCount > 0) "$lowStockCount mặt hàng sắp hết" else "Kho ổn định"
            } else {
                "Còn trống ${(totalTablesCount - activeTablesCount).coerceAtLeast(0)} $unitLower"
            }

            val firstLabel = if (showProfit) "Lợi nhuận ròng" else "TB mỗi hóa đơn"
            val firstValue = if (showProfit) profitLabel else formatMoney(avgOrderValue)
            val firstColor = if (showProfit) {
                if (netProfit >= 0L) PosColors.EmeraldDark else PosColors.Rose
            } else {
                PosColors.Blue
            }
            val firstSub = if (showProfit) profitSub else "$orderCount hóa đơn đã thu"
            val firstClick: (() -> Unit)? = if (showProfit) onClickProfit else null

            if (showProfit) {
                if (windowInfo.isLarge) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SubMetricCell(
                            label = firstLabel,
                            value = firstValue,
                            valueColor = firstColor,
                            subText = firstSub,
                            onClick = firstClick,
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(modifier = Modifier.height(42.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        SubMetricCell(
                            label = "Tiền mặt thực thu",
                            value = formatMoney(cashAmount),
                            valueColor = MaterialTheme.colorScheme.onSurface,
                            subText = cashBankSub,
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(modifier = Modifier.height(42.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        SubMetricCell(
                            label = "Khuyến mãi đã giảm",
                            value = if (discountAmount > 0L) "-${formatMoney(discountAmount)}" else "0 đ",
                            valueColor = PosColors.Amber,
                            subText = discountSub,
                            onClick = onClickDiscount,
                            modifier = Modifier.weight(1f)
                        )
                        VerticalDivider(modifier = Modifier.height(42.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        SubMetricCell(
                            label = fourthLabel,
                            value = fourthValue,
                            valueColor = fourthColor,
                            subText = fourthSub,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            SubMetricCell(
                                label = firstLabel,
                                value = firstValue,
                                valueColor = firstColor,
                                subText = firstSub,
                                onClick = firstClick,
                                modifier = Modifier.weight(1f)
                            )
                            SubMetricCell(
                                label = "Tiền mặt thực thu",
                                value = formatMoney(cashAmount),
                                valueColor = MaterialTheme.colorScheme.onSurface,
                                subText = cashBankSub,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            SubMetricCell(
                                label = "Khuyến mãi",
                                value = if (discountAmount > 0L) "-${formatMoney(discountAmount)}" else "0 đ",
                                valueColor = PosColors.Amber,
                                subText = discountSub,
                                onClick = onClickDiscount,
                                modifier = Modifier.weight(1f)
                            )
                            SubMetricCell(
                                label = fourthLabel,
                                value = fourthValue,
                                valueColor = fourthColor,
                                subText = fourthSub,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            } else {
                // Chế độ gọn (!baoCaoNangCao): 3 ô cân đối không lặp lại TB/đơn ở phần đầu thẻ
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SubMetricCell(
                        label = "Tiền mặt thực thu",
                        value = formatMoney(cashAmount),
                        valueColor = MaterialTheme.colorScheme.onSurface,
                        subText = cashBankSub,
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(modifier = Modifier.height(42.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    SubMetricCell(
                        label = "Khuyến mãi",
                        value = if (discountAmount > 0L) "-${formatMoney(discountAmount)}" else "0 đ",
                        valueColor = PosColors.Amber,
                        subText = discountSub,
                        onClick = onClickDiscount,
                        modifier = Modifier.weight(1f)
                    )
                    VerticalDivider(modifier = Modifier.height(42.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    SubMetricCell(
                        label = fourthLabel,
                        value = fourthValue,
                        valueColor = fourthColor,
                        subText = fourthSub,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactSegmentToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { idx, label ->
                val sel = idx == selectedIndex
                Surface(
                    onClick = { onSelect(idx) },
                    shape = RoundedCornerShape(6.dp),
                    color = if (sel) MaterialTheme.colorScheme.surface else Color.Transparent,
                    shadowElevation = if (sel) 1.dp else 0.dp
                ) {
                    Text(
                        text = label,
                        fontSize = 11.sp,
                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                        color = if (sel) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExecutiveDonutVisual(
    centerTitle: String,
    centerValue: String,
    slices: List<ChartSlice>,
    ringSize: Dp = 122.dp,
    strokeWidth: Dp = 16.dp
) {
    val total = slices.sumOf { it.value }.coerceAtLeast(0.0)
    val percentages = remember(slices, total) {
        if (total > 0.0) {
            val rounded = slices.map { ((it.value / total) * 100.0).roundToInt() }.toMutableList()
            val diff = 100 - rounded.sum()
            if (diff != 0 && rounded.isNotEmpty()) {
                val maxIdx = slices.indices.maxByOrNull { slices[it].value } ?: 0
                rounded[maxIdx] = (rounded[maxIdx] + diff).coerceAtLeast(0)
            }
            rounded
        } else {
            List(slices.size) { 0 }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        Box(modifier = Modifier.size(ringSize), contentAlignment = Alignment.Center) {
            val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
            Canvas(modifier = Modifier.fillMaxSize().padding(strokeWidth / 2)) {
                val strokePx = strokeWidth.toPx()
                if (total <= 0.0) {
                    drawArc(
                        color = trackColor,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = Stroke(width = strokePx)
                    )
                } else {
                    var startAngle = -90f
                    slices.filter { it.value > 0 }.forEach { slice ->
                        val sweep = ((slice.value / total) * 360.0).toFloat()
                        drawArc(
                            color = slice.color,
                            startAngle = startAngle,
                            sweepAngle = (sweep - 1.5f).coerceAtLeast(1f),
                            useCenter = false,
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                }
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                Text(centerTitle, fontSize = 10.sp, color = PosColors.TextMuted, maxLines = 1)
                Text(
                    text = centerValue,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            slices.forEachIndexed { idx, slice ->
                val pct = percentages.getOrElse(idx) { 0 }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(slice.color))
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = slice.label,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                            )
                            Text(
                                text = "$pct%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = slice.color,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Text(
                            text = slice.formattedValue,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExecutiveOverviewBottomTableCard(
    selectedMode: Int,
    onSelectMode: (Int) -> Unit,
    rangeTitle: String,
    staffSummaries: List<StaffCollectionSummary>,
    recentInvoices: List<PaidInvoiceReportRow>,
    onViewInvoice: (PaidInvoiceReportRow) -> Unit,
    onViewAllInvoices: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val activeCollectors = remember(staffSummaries) {
        staffSummaries.filter { it.tongDaThu > 0L || it.soPhieuThanhToan > 0 || it.soPhieuTamThu > 0 }
    }

    PosCard(elevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CompactSegmentToggle(
                    options = listOf(
                        "Thu ngân (${activeCollectors.size})",
                        "Hóa đơn gần đây (${recentInvoices.size})"
                    ),
                    selectedIndex = selectedMode,
                    onSelect = onSelectMode
                )
                if (selectedMode == 1 && recentInvoices.size > 8) {
                    TextButton(
                        onClick = onViewAllInvoices,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(30.dp)
                    ) {
                        Text("Xem tất cả", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(
                        text = rangeTitle,
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (selectedMode == 0) {
                if (activeCollectors.isEmpty()) {
                    Text(
                        text = "Chưa phát sinh lượt thu tiền trong kỳ $rangeTitle.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("THU NGÂN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.weight(1.4f), maxLines = 1)
                            Text("LƯỢT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.width(54.dp), maxLines = 1)
                            if (windowInfo.isLarge) {
                                Text("TIỀN MẶT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(0.85f), maxLines = 1)
                                Text("CHUYỂN KHOẢN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(0.85f), maxLines = 1)
                            }
                            Text("TỔNG THU", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(0.95f), maxLines = 1)
                        }
                        activeCollectors.forEachIndexed { idx, s ->
                            val role = StaffRole.fromCode(s.vaiTro)
                            val tm = (s.tongDaThu - s.tienChuyenKhoan).coerceAtLeast(0L)
                            val zebra = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f) else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(zebra)
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1.4f).padding(end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = s.tenNhanVien,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    StatusPill(text = role.label, color = Color(role.badgeColorHex), fontSize = 9.5f)
                                }
                                Text(
                                    text = "${s.soPhieuThanhToan + s.soPhieuTamThu}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.width(54.dp),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (windowInfo.isLarge) {
                                    Text(
                                        text = formatMoney(tm),
                                        fontSize = 12.5.sp,
                                        color = PosColors.TextSecondary,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.85f),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Text(
                                        text = formatMoney(s.tienChuyenKhoan),
                                        fontSize = 12.5.sp,
                                        color = PosColors.Blue,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.weight(0.85f),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Text(
                                    text = formatMoney(s.tongDaThu),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.95f),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            if (idx < activeCollectors.lastIndex) {
                                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                            }
                        }
                    }
                }
            } else {
                if (recentInvoices.isEmpty()) {
                    Text(
                        text = "Chưa có hóa đơn đã thu nào trong kỳ $rangeTitle.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    CompactInvoicesDataTable(
                        invoices = recentInvoices.take(8),
                        isWide = windowInfo.isLarge,
                        onViewInvoice = onViewInvoice
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactInvoicesDataTable(
    invoices: List<PaidInvoiceReportRow>,
    isWide: Boolean,
    onViewInvoice: (PaidInvoiceReportRow) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("BÀN / MÃ ĐƠN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.weight(1.35f), maxLines = 1)
            Text("THỜI GIAN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.weight(0.9f), maxLines = 1)
            if (isWide) {
                Text("THU NGÂN", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.weight(0.9f), maxLines = 1)
                Text("HTTT", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.Center, modifier = Modifier.width(66.dp), maxLines = 1)
                Text("GIẢM KM", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(0.75f), maxLines = 1)
            }
            Text("THỰC THU", fontSize = 10.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, textAlign = TextAlign.End, modifier = Modifier.weight(0.9f), maxLines = 1)
            Spacer(Modifier.width(18.dp))
        }

        invoices.forEachIndexed { idx, inv ->
            val hoverSrc = remember { MutableInteractionSource() }
            val hovered by hoverSrc.collectIsHoveredAsState()
            val rowBg = when {
                hovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                idx % 2 == 1 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                else -> Color.Transparent
            }
            val dishCount = inv.items.count { !it.isKhuyenMaiLine }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(rowBg)
                    .hoverable(hoverSrc)
                    .clickable(interactionSource = hoverSrc, indication = null) { onViewInvoice(inv) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1.35f).padding(end = 6.dp)) {
                    Text(
                        text = inv.tenBan.ifBlank { "Đơn #${inv.idHdon % 10000}" },
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "#${inv.idHdon % 100000} • $dishCount món${if (!isWide && inv.giamGia > 0L) " • KM -${formatMoney(inv.giamGia)}" else ""}",
                        fontSize = 10.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "${inv.gioKetThuc} ${inv.ngayDat.take(5)}".trim(),
                    fontSize = 11.5.sp,
                    color = PosColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(0.9f)
                )
                if (isWide) {
                    Text(
                        text = inv.nguoiThuTien.ifBlank { "—" },
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(0.9f).padding(end = 4.dp)
                    )
                    Box(modifier = Modifier.width(66.dp), contentAlignment = Alignment.Center) {
                        StatusPill(
                            text = if (inv.hinhThucTt == "CHUYEN_KHOAN") "CK" else "Tiền mặt",
                            color = if (inv.hinhThucTt == "CHUYEN_KHOAN") PosColors.Blue else PosColors.Emerald,
                            fontSize = 9.5f
                        )
                    }
                    Text(
                        text = if (inv.giamGia > 0L) "-${formatMoney(inv.giamGia)}" else "—",
                        fontSize = 12.sp,
                        fontWeight = if (inv.giamGia > 0L) FontWeight.Bold else FontWeight.Normal,
                        color = if (inv.giamGia > 0L) PosColors.Amber else PosColors.TextMuted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(0.75f)
                    )
                }
                Text(
                    text = formatMoney(inv.tongTien),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PosColors.EmeraldDark,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(0.9f)
                )
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = "Xem chi tiết",
                    tint = PosColors.TextMuted,
                    modifier = Modifier.padding(start = 2.dp).size(16.dp)
                )
            }
            if (idx < invoices.lastIndex) {
                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
            }
        }
    }
}

@Composable
private fun ThongKeHuyMonContent(
    report: ThongKeHuyMonReport,
    rangeIndex: Int,
    isLoading: Boolean,
    errorMessage: String? = null,
    onSelectRange: (Int) -> Unit,
    showRangeFilter: Boolean = true
) {
    val windowInfo = LocalWindowSizeInfo.current
    val rangeLabels = remember {
        listOf(0 to "Hôm nay", 1 to "7 ngày", 2 to "30 ngày", 3 to "Tất cả")
    }
    var searchKey by remember { mutableStateOf("") }
    var selectedStaffId by remember { mutableStateOf<Long?>(null) }

    val filteredList = remember(report.danhSachHuy, searchKey, selectedStaffId) {
        report.danhSachHuy
            .filter { selectedStaffId == null || it.idNvienHuy == selectedStaffId }
            .filter {
                searchKey.isBlank() ||
                    it.tenFood.containsVietnamese(searchKey) ||
                    it.tenBan.containsVietnamese(searchKey) ||
                    it.tenNvienHuy.containsVietnamese(searchKey) ||
                    it.lyDoHuy.containsVietnamese(searchKey) ||
                    it.idHdon.toString().contains(searchKey.trim())
            }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (showRangeFilter) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Kỳ thống kê:", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted)
                rangeLabels.forEach { (idx, label) ->
                    FilterPill(
                        label = label,
                        selected = rangeIndex == idx,
                        color = PosColors.Rose,
                        onClick = { onSelectRange(idx) }
                    )
                }
                if (isLoading) {
                    Spacer(Modifier.width(6.dp))
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            PosCard(containerColor = PosColors.RoseBg, borderColor = PosColors.Rose) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(18.dp))
                    Text(errorMessage, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.Rose)
                }
            }
        }

        // KPI tổng hợp hủy món
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Tổng số lượt hủy món",
                    value = "${report.tongSoLanHuy} lượt",
                    accentColor = PosColors.Rose,
                    icon = Icons.Default.Cancel,
                    subtitle = "Các món bị hủy trước khi thu tiền",
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tổng số lượng đã hủy",
                    value = formatSo(report.tongSoLuongHuy),
                    accentColor = PosColors.Amber,
                    icon = Icons.Default.RemoveShoppingCart,
                    subtitle = "${report.theoNhanVien.size} nhân viên thao tác hủy",
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tổng giá trị món đã hủy",
                    value = formatMoney(report.tongTienHuy),
                    accentColor = PosColors.Orange,
                    icon = Icons.Default.MoneyOff,
                    subtitle = "Không tính vào doanh thu hóa đơn",
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMetricCard(
                        title = "Số lượt hủy",
                        value = "${report.tongSoLanHuy}",
                        accentColor = PosColors.Rose,
                        icon = Icons.Default.Cancel,
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "Tổng SL hủy",
                        value = formatSo(report.tongSoLuongHuy),
                        accentColor = PosColors.Amber,
                        icon = Icons.Default.RemoveShoppingCart,
                        modifier = Modifier.weight(1f)
                    )
                }
                KpiMetricCard(
                    title = "Tổng giá trị món đã hủy",
                    value = formatMoney(report.tongTienHuy),
                    accentColor = PosColors.Orange,
                    icon = Icons.Default.MoneyOff,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Bảng 1: Thống kê theo nhân viên hủy (ID_NVIEN_HUY)
        PosCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("👤 Thống kê hủy theo Nhân viên", style = PosText.sectionTitle, fontSize = 15.sp)
                        Text(
                            "Ghi nhận theo ID_NVIEN_HUY khi nhân viên bấm Hủy món trên hóa đơn chưa thu tiền. Chạm để lọc.",
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    if (selectedStaffId != null) {
                        FilterPill(
                            label = "Xem tất cả",
                            selected = false,
                            color = PosColors.Blue,
                            onClick = { selectedStaffId = null }
                        )
                    }
                }

                if (report.theoNhanVien.isEmpty()) {
                    Text(
                        "Chưa có dữ liệu hủy món trong kỳ đã chọn.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                } else {
                    report.theoNhanVien.forEach { st ->
                        val isSel = selectedStaffId == st.idNvienHuy
                        val role = StaffRole.fromCode(st.vaiTro.ifBlank { "NHAN_VIEN" })
                        Surface(
                            onClick = { selectedStaffId = if (isSel) null else st.idNvienHuy },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSel) PosColors.RoseBg.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            border = BorderStroke(
                                width = if (isSel) 1.5.dp else 1.dp,
                                color = if (isSel) PosColors.Rose else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(role.icon, fontSize = 14.sp)
                                        Text(st.tenNvienHuy, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                        StatusPill(text = "ID: ${st.idNvienHuy}", color = PosColors.Slate, fontSize = 10f)
                                    }
                                    Text(
                                        text = "${st.soLanHuy} lượt hủy • Tổng SL: ${formatSo(st.tongSoLuongHuy)}",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }
                                Text(
                                    text = formatMoney(st.tongTienHuy),
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.Rose
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bảng 2: Danh sách chi tiết từng món đã hủy
        PosCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "📋 Chi tiết các món đã hủy (${filteredList.size}/${report.danhSachHuy.size})",
                    style = PosText.sectionTitle,
                    fontSize = 15.sp
                )
                PosSearchField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    placeholder = "Tìm tên món, bàn/đơn, nhân viên hủy, lý do...",
                    modifier = Modifier.fillMaxWidth()
                )

                if (filteredList.isEmpty()) {
                    Text(
                        "Không có món hủy nào phù hợp với bộ lọc.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    filteredList.take(200).forEach { row ->
                        val statusLabel = when (row.tinhTrangHdon) {
                            "DA_THANH_TOAN" -> "HĐ đã thu"
                            "DANG_PHUC_VU" -> "Đang mở"
                            else -> "Đã đóng/hủy bàn"
                        }
                        val statusColor = when (row.tinhTrangHdon) {
                            "DA_THANH_TOAN" -> PosColors.Emerald
                            "DANG_PHUC_VU" -> PosColors.Blue
                            else -> PosColors.Slate
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.RoseBg.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.25f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = row.tenFood,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            StatusPill(text = statusLabel, color = statusColor, fontSize = 9.5f)
                                        }
                                        Text(
                                            text = "${row.tenBan} • ${formatSo(row.soLuong)} ${row.dviTinh.ifBlank { "phần" }} × ${formatMoney(row.donGia)}",
                                            fontSize = 11.5.sp,
                                            color = PosColors.TextSecondary
                                        )
                                    }
                                    Text(
                                        text = formatMoney(row.thanhTien),
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Rose
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = buildString {
                                            append("Người hủy: ${row.tenNvienHuy} (ID: ${row.idNvienHuy})")
                                            if (row.lyDoHuy.isNotBlank()) append(" • Lý do: ${row.lyDoHuy}")
                                        },
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (row.tgHuy.isNotBlank()) {
                                        Text(
                                            text = row.tgHuy,
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted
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
