package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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

    var reportSubTab by remember { mutableStateOf(0) } // 0: Tổng quan, 1: Chi tiết Doanh thu & KM, 2: Thống kê Hủy món, 3: Chi phí & Lợi nhuận ròng, 4: Theo dõi in hóa đơn
    var rangeIndex by remember { mutableStateOf(0) }   // 0: Hôm nay, 1: 7 ngày, 2: 30 ngày, 3: Tất cả
    var detailReport by remember { mutableStateOf(DoanhThuKhuyenMaiReport()) }
    var huyReport by remember { mutableStateOf(ThongKeHuyMonReport()) }
    var loiNhuanReport by remember { mutableStateOf(LoiNhuanRongReport()) }
    var printLogs by remember { mutableStateOf<List<HoaDonPrintLogRow>>(emptyList()) }
    var huyReportError by remember { mutableStateOf<String?>(null) }
    var isLoadingDetail by remember { mutableStateOf(false) }
    var viewingInvoice by remember { mutableStateOf<PaidInvoiceReportRow?>(null) }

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
        val tz = TimeZone.currentSystemDefault()
        val todayStart = Clock.System.now().toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
        KhoRepository.refreshAll()
        NhanSuRepository.refreshAll(todayStart, Long.MAX_VALUE)
        repository.refreshKhuyenMai()
    }

    LaunchedEffect(rangeIndex, sans, khuyenMaiList, reportSubTab) {
        loadDetailReport(rangeIndex)
    }

    val kpi = remember(sans) { repository.getKpiReport() }
    val unitLower = ThemePreferences.tenDonViThuong
    val hasKho = OperatingMode.hienKho
    val isChiBanHang = OperatingMode.isSingleOrderMode
    val hasHourly = !AppConfig.isShopMode && !isChiBanHang && kpi.tienGio > 0L

    val totalSans = sans.size.coerceAtLeast(1)
    val occupancyPct = (kpi.soSanDangChoi * 100) / totalSans

    val slices = remember(kpi, hasHourly, unitLower, detailReport, rangeIndex) {
        if (hasHourly) {
            listOf(
                ChartSlice(
                    label = "Tiền món đã thu",
                    value = kpi.tienDichVu.toDouble(),
                    formattedValue = formatMoney(kpi.tienDichVu),
                    color = PosColors.Blue
                ),
                ChartSlice(
                    label = "Tiền giờ $unitLower đã thu",
                    value = kpi.tienGio.toDouble(),
                    formattedValue = formatMoney(kpi.tienGio),
                    color = PosColors.Emerald
                )
            )
        } else {
            val tm = if (rangeIndex == 0 && detailReport.tienMatThucThu == 0L && detailReport.chuyenKhoanThucThu == 0L) {
                kpi.daThuHomNay
            } else {
                detailReport.tienMatThucThu
            }
            val ck = detailReport.chuyenKhoanThucThu
            listOf(
                ChartSlice(
                    label = "Tiền mặt đã thu",
                    value = tm.toDouble(),
                    formattedValue = formatMoney(tm),
                    color = PosColors.Emerald
                ),
                ChartSlice(
                    label = "Chuyển khoản đã thu",
                    value = ck.toDouble(),
                    formattedValue = formatMoney(ck),
                    color = PosColors.Blue
                )
            )
        }
    }

    val topTables = remember(sans) {
        sans.sortedByDescending { it.tongTienTamTinh }
            .take(6)
            .map { san ->
                val elapsedMins = if (san.tinhTrang == TinhTrangSan.DANG_THUE) {
                    val hMatch = Regex("(\\d+)\\s*h").find(san.thoiGianDaChoi)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    val mMatch = Regex("(\\d+)\\s*[mp]").find(san.thoiGianDaChoi)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
                    (hMatch * 60L + mMatch).coerceAtLeast(1L)
                } else 0L
                val rawGio = if (san.tinhTrang == TinhTrangSan.DANG_THUE && san.donGiaGio > 0L) {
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
    val giaTriKho = remember(vatTuList, menuList, isDirectStockReport) {
        if (isDirectStockReport) {
            menuList.filter { it.coQuanLyTon && it.slTon > 0.0 }.sumOf { it.slTon * it.giaVon }
        } else {
            vatTuList.filter { it.dangDung }.sumOf { it.giaTriTon }
        }
    }
    val sapHetCount = remember(vatTuList, menuList, isDirectStockReport) {
        if (isDirectStockReport) {
            menuList.count { it.hetHangShop || it.sapHetShop }
        } else {
            vatTuList.count { it.dangDung && (it.sapHet || it.hetHang) }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .smartphoneVerticalScroll()
            .padding(horizontal = windowInfo.screenPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. HERO CARD DOANH THU PHẲNG TÔNG MÀU DỊU MẮT
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.50f))
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (reportSubTab) {
                                0 -> "TỔNG DOANH THU ĐÃ THU HÔM NAY"
                                1 -> "DOANH THU ĐÃ THU & KHUYẾN MÃI"
                                3 -> "LỢI NHUẬN RÒNG (SAU GIÁ VỐN & CHI PHÍ)"
                                4 -> "THEO DÕI LỊCH SỬ IN HÓA ĐƠN"
                                else -> "THỐNG KÊ MÓN ĐÃ HỦY"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            color = PosColors.TextSecondary
                        )
                        Text(
                            text = when (reportSubTab) {
                                0 -> formatMoney(kpi.daThuHomNay)
                                1 -> formatMoney(detailReport.tongDoanhThuThucThu)
                                3 -> (if (loiNhuanReport.loiNhuanRong >= 0L) "+" else "") + formatMoney(loiNhuanReport.loiNhuanRong)
                                4 -> "${printLogs.size} lượt in"
                                else -> formatMoney(huyReport.tongTienHuy)
                            },
                            fontSize = if (windowInfo.isDesktop) 30.sp else 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = when {
                                reportSubTab == 3 && loiNhuanReport.loiNhuanRong < 0L -> PosColors.Rose
                                reportSubTab == 2 -> PosColors.Rose
                                else -> MaterialTheme.colorScheme.primary
                            }
                        )
                        Text(
                            text = when (reportSubTab) {
                                0 -> buildString {
                                    append("Đã thu thực tế: ${kpi.soDonDaThu} hóa đơn")
                                    if (kpi.soDonTinhTienChuaThu > 0) {
                                        append(" • ⏳ Tính tiền chưa thu: ${formatMoney(kpi.daTinhTienChuaThu)} (${kpi.soDonTinhTienChuaThu} đơn - chưa cộng DT)")
                                    }
                                    if (rangeIndex == 0 && detailReport.tongTienDaKhuyenMai > 0L) {
                                        append(" • 🎁 Đã KM: -${formatMoney(detailReport.tongTienDaKhuyenMai)}")
                                    }
                                    append(" • Đang mở: ${kpi.soSanDangChoi}/${sans.size} $unitLower ($occupancyPct%)")
                                }
                                1 -> buildString {
                                    append("Doanh thu gốc: ${formatMoney(detailReport.tongDoanhThuGoc)} • 🎁 Đã KM: -${formatMoney(detailReport.tongTienDaKhuyenMai)} (${detailReport.soHoaDonDaThu} đơn đã thu)")
                                    if (detailReport.soHoaDonTinhTienChuaThu > 0) {
                                        append(" • ⏳ Tách riêng chưa thu: ${formatMoney(detailReport.tongTienTinhTienChuaThu)} (${detailReport.soHoaDonTinhTienChuaThu} đơn)")
                                    }
                                }
                                3 -> "Doanh thu thuần: ${formatMoney(loiNhuanReport.doanhThuThuan)} • Giá vốn: -${formatMoney(loiNhuanReport.giaVonHangBan)} • Chi phí (Lương/MB/ĐN): -${formatMoney(loiNhuanReport.tongChiPhiTinhLoiNhuan)}"
                                4 -> "Tổng ${printLogs.size} lượt in • ${printLogs.map { it.idHdon }.filter { it > 0L }.distinct().size} hóa đơn đã in"
                                else -> "${huyReport.tongSoLanHuy} lượt hủy  •  Tổng SL: ${formatSo(huyReport.tongSoLuongHuy)}  •  ${huyReport.theoNhanVien.size} nhân viên thao tác"
                            },
                            fontSize = 12.5.sp,
                            color = PosColors.TextSecondary
                        )
                    }

                    Surface(
                        onClick = {
                            scope.launch {
                                val tz = TimeZone.currentSystemDefault()
                                val todayStart = Clock.System.now().toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
                                KhoRepository.refreshAll()
                                NhanSuRepository.refreshAll(todayStart, Long.MAX_VALUE)
                                repository.refreshKhuyenMai()
                                loadDetailReport(rangeIndex)
                                onShowFlash("CẬP NHẬT BÁO CÁO", "Đã làm mới số liệu doanh thu và khuyến mãi!")
                            }
                        },
                        shape = RoundedCornerShape(11.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Refresh, contentDescription = "Làm mới", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // THANH CHUYỂN TAB BÁO CÁO: TỔNG QUAN vs CHI TIẾT DOANH THU & KHUYẾN MÃI
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterPill(
                label = "📊 Tổng quan hôm nay",
                selected = reportSubTab == 0,
                onClick = { reportSubTab = 0 }
            )
            FilterPill(
                label = if (detailReport.tongTienDaKhuyenMai > 0L) {
                    "🎁 Chi tiết Doanh thu & Khuyến mãi (-${formatMoney(detailReport.tongTienDaKhuyenMai)})"
                } else {
                    "🎁 Chi tiết Doanh thu & Khuyến mãi (${khuyenMaiList.size} CTKM)"
                },
                selected = reportSubTab == 1,
                color = PosColors.Amber,
                onClick = { reportSubTab = 1 }
            )
            FilterPill(
                label = if (huyReport.tongSoLanHuy > 0) {
                    "🗑️ Thống kê Hủy món (${huyReport.tongSoLanHuy})"
                } else {
                    "🗑️ Thống kê Hủy món"
                },
                selected = reportSubTab == 2,
                color = PosColors.Rose,
                onClick = { reportSubTab = 2 }
            )
            FilterPill(
                label = "💰 Chi phí & Lợi nhuận ròng (${(if (loiNhuanReport.loiNhuanRong >= 0L) "+" else "") + formatMoney(loiNhuanReport.loiNhuanRong)})",
                selected = reportSubTab == 3,
                color = PosColors.Emerald,
                onClick = { reportSubTab = 3 }
            )
            FilterPill(
                label = "🖨️ Theo dõi in (${printLogs.size})",
                selected = reportSubTab == 4,
                color = PosColors.Blue,
                onClick = { reportSubTab = 4 }
            )
        }

        if (reportSubTab == 4) {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    0 to "📅 Hôm nay",
                    1 to "🗓️ 7 ngày qua",
                    2 to "📆 30 ngày qua",
                    3 to "♾️ Toàn bộ lịch sử"
                ).forEach { (idx, label) ->
                    FilterPill(
                        label = label,
                        selected = rangeIndex == idx,
                        onClick = { rangeIndex = idx }
                    )
                }
            }
            HoaDonPrintTrackingTableCard(printLogs = printLogs)
        } else if (reportSubTab == 3) {
            ChiPhiVaLoiNhuanTabContent(
                report = loiNhuanReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                repository = repository,
                onSelectRange = { rangeIndex = it },
                onReload = { scope.launch { loadDetailReport(rangeIndex) } },
                onShowFlash = onShowFlash
            )
        } else if (reportSubTab == 2) {
            ThongKeHuyMonContent(
                report = huyReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                errorMessage = huyReportError,
                onSelectRange = { rangeIndex = it }
            )
        } else if (reportSubTab == 1) {
            DoanhThuKhuyenMaiDetailContent(
                report = detailReport,
                rangeIndex = rangeIndex,
                isLoading = isLoadingDetail,
                onSelectRange = { rangeIndex = it },
                onViewInvoice = { viewingInvoice = it }
            )
        } else {
            // 2. DẢI THẺ CHỈ SỐ KPI (4 cột trên PC/Tablet, 2x2 trên Điện thoại)
            if (windowInfo.isLarge) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiMetricCard(
                        title = "Đã thu thực tế",
                        value = formatMoney(kpi.daThuHomNay),
                        accentColor = PosColors.Emerald,
                        icon = Icons.Default.AccountBalanceWallet,
                        subtitle = "${kpi.soDonDaThu} hóa đơn hoàn tất",
                        modifier = Modifier.weight(1f)
                    )
                    if (hasHourly) {
                        KpiMetricCard(
                            title = "Doanh thu giờ $unitLower",
                            value = formatMoney(kpi.tienGio),
                            accentColor = PosColors.Blue,
                            icon = Icons.Default.Schedule,
                            subtitle = "Tiền thuê giờ phục vụ",
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        KpiMetricCard(
                            title = if (kpi.soDonTinhTienChuaThu > 0) "⏳ Tính tiền • Chưa thu" else "Đang phục vụ chưa thu",
                            value = formatMoney(if (kpi.soDonTinhTienChuaThu > 0) kpi.daTinhTienChuaThu else kpi.dangMoTamTinh),
                            accentColor = PosColors.Orange,
                            icon = Icons.Default.PendingActions,
                            subtitle = if (kpi.soDonTinhTienChuaThu > 0) {
                                "${kpi.soDonTinhTienChuaThu} đơn chờ thu (không cộng DT)"
                            } else {
                                "${kpi.soSanDangChoi} $unitLower đang mở"
                            },
                            onClick = { reportSubTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    KpiMetricCard(
                        title = "Đã khuyến mãi (kỳ lọc)",
                        value = "-${formatMoney(detailReport.tongTienDaKhuyenMai)}",
                        accentColor = PosColors.Amber,
                        icon = Icons.Default.CardGiftcard,
                        subtitle = "${detailReport.soHoaDonCoKhuyenMai} đơn KM • Bấm xem chi tiết",
                        onClick = { reportSubTab = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    if (hasKho) KpiMetricCard(
                        title = if (isDirectStockReport) "Giá trị hàng tồn kho" else "Giá trị tồn kho NVL",
                        value = formatTien(giaTriKho),
                        accentColor = if (sapHetCount > 0) PosColors.Amber else PosColors.Emerald,
                        icon = Icons.Default.Inventory2,
                        subtitle = if (sapHetCount > 0) "⚠️ $sapHetCount mặt hàng cần nhập" else "Kho ổn định",
                        modifier = Modifier.weight(1f)
                    ) else KpiMetricCard(
                        title = "Tổng số lượt đơn",
                        value = "${kpi.soLuotChoi} đơn",
                        accentColor = PosColors.Orange,
                        icon = Icons.Default.ReceiptLong,
                        subtitle = "Còn trống ${kpi.soSanTrong} $unitLower",
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiMetricCard(
                            title = "Đã thu thực tế",
                            value = formatMoney(kpi.daThuHomNay),
                            accentColor = PosColors.Emerald,
                            icon = Icons.Default.AccountBalanceWallet,
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "Đã khuyến mãi",
                            value = "-${formatMoney(detailReport.tongTienDaKhuyenMai)}",
                            accentColor = PosColors.Amber,
                            icon = Icons.Default.CardGiftcard,
                            onClick = { reportSubTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiMetricCard(
                            title = "Tổng lượt đơn",
                            value = "${kpi.soLuotChoi} đơn",
                            accentColor = PosColors.Orange,
                            icon = Icons.Default.ReceiptLong,
                            modifier = Modifier.weight(1f)
                        )
                        if (hasKho) KpiMetricCard(
                            title = "Giá trị tồn kho",
                            value = formatTien(giaTriKho),
                            accentColor = PosColors.Amber,
                            icon = Icons.Default.Inventory2,
                            modifier = Modifier.weight(1f)
                        ) else KpiMetricCard(
                            title = if (kpi.soDonTinhTienChuaThu > 0) "⏳ Tính tiền chưa thu" else "Đang mở chưa thu",
                            value = formatMoney(if (kpi.soDonTinhTienChuaThu > 0) kpi.daTinhTienChuaThu else kpi.dangMoTamTinh),
                            accentColor = PosColors.Orange,
                            icon = Icons.Default.PendingActions,
                            onClick = { reportSubTab = 1 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Thông báo tách riêng Hóa đơn đã Tính tiền nhưng Chưa thu tiền (KHÔNG cộng vào tổng doanh thu)
            if (kpi.soDonTinhTienChuaThu > 0 || detailReport.soHoaDonTinhTienChuaThu > 0) {
                val useDetailSource = detailReport.soHoaDonTinhTienChuaThu > 0 && kpi.soDonTinhTienChuaThu == 0
                val unpaidCountDisplay = if (useDetailSource) detailReport.soHoaDonTinhTienChuaThu else kpi.soDonTinhTienChuaThu
                val unpaidAmtDisplay = if (useDetailSource) detailReport.tongTienTinhTienChuaThu else kpi.daTinhTienChuaThu
                PosCard(
                    onClick = { reportSubTab = 1 },
                    containerColor = MaterialTheme.colorScheme.surface,
                    borderWidth = 0.dp,
                    elevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(PosColors.Orange.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.PendingActions,
                                contentDescription = null,
                                tint = PosColors.Orange,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Có $unpaidCountDisplay hóa đơn đã tính tiền nhưng chưa thu tiền",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Tách riêng khỏi Tổng doanh thu (${formatMoney(unpaidAmtDisplay)}). Chỉ cộng vào doanh thu khi bấm Thu tiền.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = PosColors.Orange.copy(alpha = 0.10f)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = formatMoney(unpaidAmtDisplay),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.Orange,
                                    maxLines = 1
                                )
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Xem chi tiết",
                                    tint = PosColors.Orange,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 3. BIỂU ĐỒ TRỰC QUAN & DOANH THU THEO NGƯỜI THU TIỀN
            if (windowInfo.isLarge && windowInfo.widthDp >= 900.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DonutBreakdownCard(
                        title = "Cơ cấu nguồn doanh thu đã thu",
                        centerTitle = "Đã thu",
                        centerValue = formatMoney(kpi.daThuHomNay),
                        slices = slices,
                        modifier = Modifier.weight(1f)
                    )

                    if (isChiBanHang) {
                        StaffRevenueBreakdownCard(
                            summaries = staffSummaries,
                            modifier = Modifier.weight(1.15f)
                        )
                    } else {
                        GroupedBarChartCard(
                            title = "Tạm tính hiện tại theo $unitLower",
                            items = topTables,
                            primaryLabel = "Tiền món",
                            primaryColor = PosColors.Blue,
                            secondaryLabel = "Tiền giờ",
                            secondaryColor = PosColors.Emerald,
                            modifier = Modifier.weight(1.15f)
                        )
                    }
                }
                if (!isChiBanHang) {
                    StaffRevenueBreakdownCard(
                        summaries = staffSummaries,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                DonutBreakdownCard(
                    title = "Cơ cấu nguồn doanh thu đã thu",
                    centerTitle = "Đã thu",
                    centerValue = formatMoney(kpi.daThuHomNay),
                    slices = slices,
                    modifier = Modifier.fillMaxWidth()
                )

                StaffRevenueBreakdownCard(
                    summaries = staffSummaries,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!isChiBanHang) {
                    GroupedBarChartCard(
                        title = "Tạm tính hiện tại theo $unitLower",
                        items = topTables,
                        primaryLabel = "Tiền món",
                        primaryColor = PosColors.Blue,
                        secondaryLabel = "Tiền giờ",
                        secondaryColor = PosColors.Emerald,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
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
    onViewInvoice: (PaidInvoiceReportRow) -> Unit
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Thanh chọn kỳ thời gian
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

        // BẢNG 2: DANH SÁCH HÓA ĐƠN CHI TIẾT (BẤM XEM CÁC DÒNG TÁCH KHUYẾN MÃI TỪNG MÓN)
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
                            "🧾 Lịch sử Hóa đơn chi tiết (${filteredInvoices.size}/${report.danhSachHoaDon.size})",
                            style = PosText.sectionTitle,
                            fontSize = 15.sp
                        )
                        Text(
                            "Bấm vào hóa đơn bất kỳ để xem chi tiết từng món và các dòng 🎁 KM tách theo từng món.",
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PosSearchField(
                        value = billSearch,
                        onValueChange = { billSearch = it },
                        placeholder = "Tìm bàn, người thu, tên KM, mã hóa đơn...",
                        modifier = Modifier.weight(1f)
                    )
                    FilterPill(
                        label = "🎁 Chỉ đơn có KM (${report.soHoaDonCoKhuyenMai})",
                        selected = onlyDiscountedBills,
                        color = PosColors.Amber,
                        onClick = { onlyDiscountedBills = !onlyDiscountedBills }
                    )
                }

                if (filteredInvoices.isEmpty()) {
                    Text(
                        "Không có hóa đơn nào trong khoảng thời gian / bộ lọc đang chọn.",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                } else {
                    filteredInvoices.take(100).forEach { inv ->
                        val hoverSrc = remember { MutableInteractionSource() }
                        val hovered by hoverSrc.collectIsHoveredAsState()
                        val kmLineCount = inv.items.count { it.isKhuyenMaiLine }
                        val dishLineCount = inv.items.size - kmLineCount

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .hoverable(hoverSrc)
                                .clickable(interactionSource = hoverSrc, indication = null) { onViewInvoice(inv) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (hovered) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                            },
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = inv.tenBan.ifBlank { "Đơn #${inv.idHdon % 10000}" },
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 13.5.sp
                                        )
                                        StatusPill(
                                            text = if (inv.hinhThucTt == "CHUYEN_KHOAN") "📲 CK" else "💵 TM",
                                            color = if (inv.hinhThucTt == "CHUYEN_KHOAN") PosColors.Blue else PosColors.Emerald,
                                            fontSize = 9.5f
                                        )
                                        if (inv.giamGia > 0L) {
                                            StatusPill(
                                                text = "🎁 -${formatMoney(inv.giamGia)} (${inv.tenKhuyenMai.ifBlank { "KM" }})",
                                                color = PosColors.Amber,
                                                fontSize = 9.5f
                                            )
                                        }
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
                                            append("${inv.gioKetThuc} (${inv.ngayDat})")
                                            append(" • $dishLineCount món")
                                            if (kmLineCount > 0) append(" + $kmLineCount dòng KM")
                                            if (inv.nguoiThuTien.isNotBlank()) append(" • Thu bởi: ${inv.nguoiThuTien}")
                                            if (inv.maThietBi.isNotBlank()) append(" • TB: ${inv.maThietBi}")
                                        },
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        if (inv.giamGia > 0L) {
                                            Text(
                                                text = "Gốc: ${formatMoney(inv.tienTruocKm)}",
                                                fontSize = 11.sp,
                                                color = PosColors.TextMuted
                                            )
                                        }
                                        Text(
                                            text = formatMoney(inv.tongTien),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.EmeraldDark
                                        )
                                    }
                                    Icon(
                                        Icons.Default.ChevronRight,
                                        contentDescription = "Xem chi tiết",
                                        tint = PosColors.TextMuted,
                                        modifier = Modifier.size(18.dp)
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

@Composable
private fun StaffRevenueBreakdownCard(
    summaries: List<StaffCollectionSummary>,
    modifier: Modifier = Modifier
) {
    val activeCollectors = remember(summaries) {
        summaries.filter { it.tongDaThu > 0L || it.soPhieuThanhToan > 0 || it.soPhieuTamThu > 0 }
    }
    PosCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("🏆 Doanh thu theo người thu tiền hôm nay", style = PosText.sectionTitle, fontSize = 14.5.sp)
                    Text(
                        "Quy tắc: Ai bấm Thu tiền sẽ tính doanh thu vào sổ của người đó (mọi chế độ).",
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted
                    )
                }
                StatusPill(text = "${activeCollectors.size} người", color = PosColors.Blue)
            }
            if (activeCollectors.isEmpty()) {
                Text(
                    "Chưa có hóa đơn nào thu tiền trong hôm nay.",
                    fontSize = 12.5.sp,
                    color = PosColors.TextMuted,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                activeCollectors.forEach { s ->
                    val role = StaffRole.fromCode(s.vaiTro)
                    val tm = (s.tongDaThu - s.tienChuyenKhoan).coerceAtLeast(0L)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(role.icon, fontSize = 14.sp)
                                    Text(s.tenNhanVien, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                    StatusPill(text = role.label, color = Color(role.badgeColorHex), fontSize = 10f)
                                }
                                Text(
                                    text = "${s.soPhieuThanhToan + s.soPhieuTamThu} lượt thu • TM ${formatMoney(tm)} • CK ${formatMoney(s.tienChuyenKhoan)}",
                                    fontSize = 11.5.sp,
                                    color = PosColors.TextMuted
                                )
                            }
                            Text(
                                text = formatMoney(s.tongDaThu),
                                fontSize = 15.sp,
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

@Composable
private fun ThongKeHuyMonContent(
    report: ThongKeHuyMonReport,
    rangeIndex: Int,
    isLoading: Boolean,
    errorMessage: String? = null,
    onSelectRange: (Int) -> Unit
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

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Thanh chọn kỳ thời gian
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
