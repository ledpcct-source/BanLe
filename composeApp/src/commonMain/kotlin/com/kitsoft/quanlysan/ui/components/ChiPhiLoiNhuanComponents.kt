package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.AdaptiveSheet
import com.kitsoft.quanlysan.ui.design.FilterPill
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.ui.design.SectionCard
import com.kitsoft.quanlysan.ui.design.StatusPill
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll
import com.kitsoft.quanlysan.ui.design.smartphoneVerticalScroll
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class DonViKhoangThoiGian(val label: String) {
    NGAY("Ngày"),
    THANG("Tháng (×30 ngày)")
}

data class ExpenseFormSubmission(
    val loai: LoaiChiPhiVanHanh,
    val tenKhoanChi: String,
    val soTien: Long,
    val soNgayPhanBo: Int,
    val tuNgayEpochDay: Int,
    val nhanKhoangThoiGian: String,
    val idNhanVien: Long,
    val tenNhanVien: String,
    val hinhThucChi: String,
    val ghiChu: String
)

fun formatEpochDayDdMmYyyy(epochDay: Int): String {
    if (epochDay <= 0) return ""
    return runCatching {
        val dt = LocalDate.fromEpochDays(epochDay)
        "${dt.dayOfMonth.toString().padStart(2, '0')}/${dt.monthNumber.toString().padStart(2, '0')}/${dt.year}"
    }.getOrDefault("")
}

fun parseDdMmYyyyToEpochDay(raw: String): Int? {
    val clean = raw.trim()
    if (clean.isEmpty()) return null
    val parts = clean.split("/", "-", ".")
    if (parts.size != 3) return null
    return runCatching {
        val d = parts[0].trim().toInt()
        val m = parts[1].trim().toInt()
        val y = parts[2].trim().toInt()
        if (y !in 2000..2100) return null
        LocalDate(y, m, d).toEpochDays()
    }.getOrNull()
}

/**
 * Tab Báo cáo Chi phí Vận hành & Lợi Nhuận Ròng (P&L) nằm trong Màn hình Báo cáo.
 */
@Composable
fun ChiPhiVaLoiNhuanTabContent(
    report: LoiNhuanRongReport,
    rangeIndex: Int,
    isLoading: Boolean,
    repository: SanRepository,
    onSelectRange: (Int) -> Unit,
    onReload: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()
    val nhanVienList by NhanSuRepository.nhanVienList.collectAsState()
    val todayEpochDay = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays()
    }

    LaunchedEffect(Unit) {
        NhanSuRepository.refreshAll()
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var editingExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }
    var presetLoai by remember { mutableStateOf(LoaiChiPhiVanHanh.THUE_MAT_BANG) }
    var deletingExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }
    var isSyncingCogs by remember { mutableStateOf(false) }
    var filterCategory by remember { mutableStateOf("ALL") }

    val rangeLabels = listOf(
        0 to "Hôm nay",
        1 to "7 ngày qua",
        2 to "30 ngày qua",
        3 to "Tất cả"
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Thanh chọn Kỳ báo cáo + Nút ghi nhanh
        PosCard(borderWidth = 0.dp, elevation = 3.dp) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f).smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rangeLabels.forEach { (idx, label) ->
                            FilterPill(
                                label = label,
                                selected = rangeIndex == idx,
                                onClick = { onSelectRange(idx) }
                            )
                        }
                    }

                    Button(
                        onClick = {
                            editingExpense = null
                            presetLoai = LoaiChiPhiVanHanh.THUE_MAT_BANG
                            showCreateDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.AddCard, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("+ Nhập chi phí", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Ghi nhanh:", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted)
                    listOf(
                        LoaiChiPhiVanHanh.THUE_MAT_BANG,
                        LoaiChiPhiVanHanh.DIEN_NUOC_NET,
                        LoaiChiPhiVanHanh.MUA_VAT_TU_LE,
                        LoaiChiPhiVanHanh.LUONG_NHAN_VIEN
                    ).forEach { loai ->
                        Surface(
                            onClick = {
                                editingExpense = null
                                presetLoai = loai
                                showCreateDialog = true
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "${loai.icon} + ${loai.shortTitle}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // 2. Cảnh báo đồng bộ Giá vốn nếu có dòng bán chưa có giá vốn (ẩn ở chế độ Chỉ bán hàng không theo dõi kho/giá vốn)
        if (report.soDongChuaCoGiaVon > 0 &&
            (com.kitsoft.quanlysan.config.OperatingMode.hienKho || com.kitsoft.quanlysan.config.OperatingMode.baoCaoNangCao)
        ) {
            PosCard(
                containerColor = MaterialTheme.colorScheme.surface,
                borderWidth = 0.dp,
                elevation = 3.5.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PosColors.Amber.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Lightbulb, contentDescription = null, tint = PosColors.Amber, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Có ${report.soDongChuaCoGiaVon} dòng món bán trước đây chưa ghi nhận giá vốn lúc bán",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Bấm nút bên phải để áp dụng giá vốn hiện tại của món / công thức định lượng vào các hóa đơn cũ giúp tính Lãi gộp chính xác hơn.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (!isSyncingCogs) {
                                isSyncingCogs = true
                                scope.launch {
                                    repository.dongBoGiaVonHoiTo().onSuccess { cnt ->
                                        onShowFlash("ĐÃ ĐỒNG BỘ GIÁ VỐN", "Đã cập nhật giá vốn cho $cnt dòng hóa đơn lịch sử!")
                                        onReload()
                                    }
                                    isSyncingCogs = false
                                }
                            }
                        },
                        border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.55f)),
                        shape = RoundedCornerShape(9.dp)
                    ) {
                        Text(if (isSyncingCogs) "Đang tính..." else "Đồng bộ giá vốn", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Amber)
                    }
                }
            }
        }

        // 3. Bảng Kết quả Kinh doanh P&L
        val isProfitPositive = report.loiNhuanRong >= 0L
        PosCard(
            containerColor = MaterialTheme.colorScheme.surface,
            borderWidth = 0.dp,
            elevation = 3.5.dp
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "BẢNG TÍNH LỢI NHUẬN RÒNG (${report.soNgayTrongKy} NGÀY • ${report.soHoaDonDaThu} ĐƠN)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.TextSecondary
                        )
                        Text(
                            text = (if (report.loiNhuanRong >= 0L) "+" else "") + formatMoney(report.loiNhuanRong),
                            fontSize = if (windowInfo.isDesktop) 28.sp else 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isProfitPositive) PosColors.EmeraldDark else PosColors.Rose
                        )
                    }
                    StatusPill(
                        text = if (report.doanhThuThuan > 0L) {
                            "Tỷ suất lãi ròng: ${report.tySuatLoiNhuanRongPct}%"
                        } else {
                            if (isProfitPositive) "Hòa vốn / Có lãi" else "Đang âm chi phí"
                        },
                        color = if (isProfitPositive) PosColors.Emerald else PosColors.Rose,
                        filled = false
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                PnlLineRow("1. Tổng doanh thu gộp (Tiền giờ + Tiền món):", formatMoney(report.doanhThuGop), PosColors.TextPrimary, bold = true)
                if (report.tongKhuyenMai > 0L) {
                    PnlLineRow("   − Khuyến mãi / Giảm giá hóa đơn:", "-${formatMoney(report.tongKhuyenMai)}", PosColors.Amber)
                }
                PnlLineRow("2. Doanh thu thuần thực thu:", formatMoney(report.doanhThuThuan), PosColors.Blue, bold = true)
                PnlLineRow("3. − Giá vốn hàng bán / nguyên liệu (COGS):", "-${formatMoney(report.giaVonHangBan)}", PosColors.Orange)
                PnlLineRow("4. = Lãi gộp bán hàng (2 − 3):", formatMoney(report.laiGop), PosColors.EmeraldDark, bold = true)

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                PnlLineRow("5. − Chi phí vận hành & Hao hụt kho (${report.soNgayTrongKy} ngày):", "-${formatMoney(report.tongChiPhiTinhLoiNhuan)}", PosColors.Rose, bold = true)
                PnlLineRow("   • 👥 Trả lương & Thưởng nhân viên:", "-${formatMoney(report.chiPhiLuongNhanVien)}", PosColors.TextSecondary)
                if (report.chiPhiLuongDinhMucChuaChi > 0L) {
                    Text(
                        text = "      ↳ Gồm ${formatMoney(report.chiPhiLuongDinhMucChuaChi)} tự phân bổ từ lương định mức cấu hình ở Tab Nhân viên",
                        fontSize = 11.sp,
                        color = PosColors.Blue
                    )
                }
                PnlLineRow("   • 🏠 Tiền thuê mặt bằng:", "-${formatMoney(report.chiPhiMatBang)}", PosColors.TextSecondary)
                PnlLineRow("   • ⚡ Điện • Nước • Internet / Gas:", "-${formatMoney(report.chiPhiDienNuocNet)}", PosColors.TextSecondary)
                PnlLineRow("   • 🧊 Mua vặt • Vật tư tiêu hao • Bảo trì • Khác:", "-${formatMoney(report.chiPhiKhac)}", PosColors.TextSecondary)
                PnlLineRow(
                    "   • 📦 Hao hụt / Xuất hủy & Xuất nội bộ kho:",
                    "-${formatMoney(report.chiPhiHaoHutKho)}",
                    if (report.chiPhiHaoHutKho > 0L) PosColors.Orange else PosColors.TextSecondary
                )
                if (report.tongTienNhapKhoTrongKy > 0L) {
                    Text(
                        text = "      💡 Tham khảo: Nhập kho thuần trong kỳ là ${formatMoney(report.tongTienNhapKhoTrongKy)} (đã tự tính vào Giá vốn mục 3 khi bán & mục 5 khi xuất hủy — không nhập trùng vào Chi phí Mua vặt).",
                        fontSize = 11.sp,
                        color = PosColors.TextMuted
                    )
                }

                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "6. LỢI NHUẬN RÒNG BỎ TÚI (4 − 5):",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Mức chi phí chia ngày hôm nay: -${formatMoney(report.chiPhiMoiNgayHomNay)}/ngày • Thực xuất chi trong kỳ: ${formatMoney(report.tongThucChiTrongKy)}",
                            fontSize = 11.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    Text(
                        text = (if (report.loiNhuanRong >= 0L) "+" else "") + formatMoney(report.loiNhuanRong),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isProfitPositive) PosColors.EmeraldDark else PosColors.Rose
                    )
                }
            }
        }

        // 4. Thẻ 4 nhóm chi phí trực quan
        val cards = listOf(
            Triple("👥 Lương nhân viên", report.chiPhiLuongNhanVien, PosColors.Blue),
            Triple("🏠 Thuê mặt bằng", report.chiPhiMatBang, PosColors.Orange),
            Triple("⚡ Điện • Nước • Net", report.chiPhiDienNuocNet, PosColors.Amber),
            Triple("🧊 Mua vặt & Bảo trì", report.chiPhiKhac, PosColors.Slate)
        )
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                cards.forEach { (title, amt, col) ->
                    ExpenseSummaryMiniCard(title = title, amount = amt, accent = col, modifier = Modifier.weight(1f))
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpenseSummaryMiniCard(cards[0].first, cards[0].second, cards[0].third, Modifier.weight(1f))
                    ExpenseSummaryMiniCard(cards[1].first, cards[1].second, cards[1].third, Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpenseSummaryMiniCard(cards[2].first, cards[2].second, cards[2].third, Modifier.weight(1f))
                    ExpenseSummaryMiniCard(cards[3].first, cards[3].second, cards[3].third, Modifier.weight(1f))
                }
            }
        }

        // 5. Bảng lợi nhuận từng ngày
        if (report.theoTungNgay.isNotEmpty()) {
            DailyProfitBreakdownCard(rows = report.theoTungNgay)
        }

        // 6. Sổ danh sách các khoản chi vận hành
        SectionCard(
            title = "Sổ chi tiết các khoản chi phí (${report.danhSachChiPhi.size})",
            icon = "📒"
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterPill(label = "Tất cả", selected = filterCategory == "ALL", onClick = { filterCategory = "ALL" })
                LoaiChiPhiVanHanh.entries.forEach { l ->
                    FilterPill(
                        label = "${l.icon} ${l.shortTitle}",
                        selected = filterCategory == l.code,
                        onClick = { filterCategory = l.code }
                    )
                }
            }

            val filteredList = remember(report.danhSachChiPhi, filterCategory) {
                if (filterCategory == "ALL") report.danhSachChiPhi
                else report.danhSachChiPhi.filter { it.loaiChiPhi.equals(filterCategory, ignoreCase = true) }
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            } else if (filteredList.isEmpty()) {
                Text(
                    text = "Chưa có khoản chi phí vận hành nào trong kỳ này. Hãy bấm '+ Nhập chi phí' hoặc mở mục 'Chi phí' bên thanh trái để nhập.",
                    fontSize = 12.5.sp,
                    color = PosColors.TextMuted,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    filteredList.forEach { cp ->
                        ExpenseLedgerItemRow(
                            cp = cp,
                            todayEpochDay = todayEpochDay,
                            onEdit = {
                                editingExpense = cp
                                showCreateDialog = true
                            },
                            onDelete = { deletingExpense = cp }
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        DialogThemSuaChiPhiVanHanh(
            initialLoai = editingExpense?.let { LoaiChiPhiVanHanh.fromCode(it.loaiChiPhi) } ?: presetLoai,
            editingItem = editingExpense,
            nhanVienList = nhanVienList,
            onDismiss = {
                showCreateDialog = false
                editingExpense = null
            },
            onSubmit = { form ->
                scope.launch {
                    val chuKy = if (form.soNgayPhanBo > 1) "PHAN_BO_NGAY" else "MOT_LAN"
                    val res = if (editingExpense != null) {
                        repository.capNhatChiPhiVanHanh(
                            idChiPhi = editingExpense!!.idChiPhi,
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
                    res.onSuccess { saved ->
                        showCreateDialog = false
                        editingExpense = null
                        onShowFlash(
                            "ĐÃ LƯU CHI PHÍ",
                            "${form.loai.icon} ${saved.tenKhoanChi}: -${formatMoney(saved.chiPhiMoiNgay)}/ngày (${saved.nhanKhoangThoiGian})"
                        )
                        onReload()
                    }.onFailure { err ->
                        onShowFlash("LỖI GHI CHI PHÍ", err.message ?: "Không thể lưu phiếu chi!")
                    }
                }
            }
        )
    }

    if (deletingExpense != null) {
        val target = deletingExpense!!
        AlertDialog(
            onDismissRequest = { deletingExpense = null },
            title = { Text("Xóa khoản chi này?", fontWeight = FontWeight.ExtraBold) },
            text = { Text("Bạn có chắc muốn xóa '${target.tenKhoanChi}' (${formatMoney(target.soTien)} • ${target.nhanKhoangThoiGian}) khỏi sổ chi phí?") },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idChiPhi
                        deletingExpense = null
                        scope.launch {
                            repository.xoaChiPhiVanHanh(id).onSuccess {
                                onShowFlash("ĐÃ XÓA KHOẢN CHI", "Đã cập nhật lại lợi nhuận ngày!")
                                onReload()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xóa phiếu", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingExpense = null }) { Text("Hủy") }
            }
        )
    }
}

/**
 * Thẻ hiển thị Bảng Lợi Nhuận Theo Từng Ngày (Doanh thu - Giá vốn - Chi phí tự chia ngày = Lợi nhuận ngày).
 */
@Composable
fun DailyProfitBreakdownCard(
    rows: List<LoiNhuanNgayRow>,
    modifier: Modifier = Modifier
) {
    var showAllDays by remember { mutableStateOf(false) }
    val displayedRows = remember(rows, showAllDays) {
        if (showAllDays || rows.size <= 7) rows else rows.take(7)
    }

    SectionCard(
        title = "Lợi nhuận theo từng ngày (Tự động chia ngày)",
        icon = "📈",
        trailing = "${rows.size} ngày",
        modifier = modifier
    ) {
        Text(
            text = "Mỗi ngày tự động lấy Doanh thu đã thu trừ Giá vốn và trừ tổng mức chi phí/ngày của các khoản đang trong thời hạn sử dụng:",
            fontSize = 11.5.sp,
            color = PosColors.TextMuted
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            displayedRows.forEach { r ->
                val isPositive = r.loiNhuanRongNgay >= 0L
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = r.ngayDisplay,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                StatusPill(
                                    text = "${r.soHoaDon} đơn",
                                    color = if (r.soHoaDon > 0) PosColors.Blue else PosColors.Slate,
                                    fontSize = 9.5f
                                )
                            }
                            Text(
                                text = buildString {
                                    append("Thu: ${formatMoney(r.doanhThuThuan)}")
                                    if (r.giaVon > 0L) append(" • Vốn: -${formatMoney(r.giaVon)}")
                                    append(" • Chi phí/ngày: -${formatMoney(r.chiPhiPhanBoNgay)}")
                                    if (r.haoHutKhoNgay > 0L) append(" • Hao hụt kho: -${formatMoney(r.haoHutKhoNgay)}")
                                },
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted
                            )
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Lợi nhuận ngày",
                                fontSize = 10.sp,
                                color = PosColors.TextMuted
                            )
                            Text(
                                text = (if (isPositive) "+" else "") + formatMoney(r.loiNhuanRongNgay),
                                fontSize = 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isPositive) PosColors.EmeraldDark else PosColors.Rose
                            )
                        }
                    }
                }
            }
        }

        if (rows.size > 7) {
            TextButton(
                onClick = { showAllDays = !showAllDays },
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Icon(
                    imageVector = if (showAllDays) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (showAllDays) "Thu gọn danh sách ngày" else "Xem đầy đủ ${rows.size} ngày",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Một dòng hiển thị khoản chi phí chuẩn Material kèm mức tiền chia theo ngày và khoảng ngày áp dụng.
 */
@Composable
fun ExpenseLedgerItemRow(
    cp: D_CHI_PHI_VAN_HANH,
    todayEpochDay: Int,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val loai = LoaiChiPhiVanHanh.fromCode(cp.loaiChiPhi)
    val sDay = cp.tuNgayEpochDay
    val eDay = if (cp.denNgayEpochDay >= sDay) cp.denNgayEpochDay else (sDay + cp.effectiveDays - 1)
    val isActiveToday = todayEpochDay in sDay..eDay
    val isFuture = sDay > todayEpochDay
    val remainDays = (eDay - todayEpochDay + 1).coerceAtLeast(0)

    val badgeColor = when {
        isActiveToday -> PosColors.Emerald
        isFuture -> PosColors.Amber
        else -> PosColors.Slate
    }
    val periodDisplay = cp.nhanKhoangThoiGian.ifBlank {
        if (cp.effectiveDays <= 1) "Trong ngày (1 ngày)" else "${cp.effectiveDays} ngày"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(badgeColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(loai.icon, fontSize = 18.sp)
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = cp.tenKhoanChi,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            text = when {
                                isActiveToday && cp.effectiveDays > 1 -> "Đang tính • $periodDisplay"
                                isActiveToday -> "Hôm nay"
                                isFuture -> "Sắp tính • $periodDisplay"
                                else -> "Đã hết hạn • $periodDisplay"
                            },
                            color = badgeColor,
                            fontSize = 10f
                        )
                    }

                    Text(
                        text = buildString {
                            append("📊 ${formatMoney(cp.chiPhiMoiNgay)}/ngày")
                            if (sDay > 0) {
                                if (cp.effectiveDays > 1) {
                                    append(" • ${formatEpochDayDdMmYyyy(sDay)} → ${formatEpochDayDdMmYyyy(eDay)}")
                                    if (isActiveToday) append(" (còn $remainDays/${cp.effectiveDays} ngày)")
                                } else {
                                    append(" • Ngày ${formatEpochDayDdMmYyyy(sDay)}")
                                }
                            }
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isActiveToday) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = buildString {
                            append(loai.shortTitle)
                            if (cp.idNhanVienNhan > 0L || cp.tenNhanVienNhan.isNotBlank()) {
                                val nvTag = if (cp.idNhanVienNhan > 0L) "${cp.tenNhanVienNhan} (#${cp.idNhanVienNhan})" else cp.tenNhanVienNhan
                                append(" • 👤 $nvTag")
                            }
                            append(" • ${if (cp.hinhThucChi == "CHUYEN_KHOAN") "Chuyển khoản" else "Tiền mặt"}")
                            if (cp.ghiChu.isNotBlank()) append(" • ${cp.ghiChu}")
                        },
                        fontSize = 11.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 4.dp)) {
                    Text(
                        text = "-${formatMoney(cp.soTien)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Rose
                    )
                    if (cp.effectiveDays > 1) {
                        Text(
                            text = "÷ ${cp.effectiveDays} ngày",
                            fontSize = 10.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Edit, contentDescription = "Sửa", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa", tint = PosColors.TextMuted, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Form nhập / sửa chi phí linh hoạt theo khoảng thời gian (1 ngày, N ngày, 1 tháng, 1.5 tháng = 45 ngày, 6 tháng = 180 ngày...).
 * Dùng chung cho Cột trái trên PC của ChiPhiScreen và Hộp thoại trên Điện thoại / Báo cáo.
 */
@Composable
fun ChiPhiEntryFormContent(
    initialLoai: LoaiChiPhiVanHanh = LoaiChiPhiVanHanh.THUE_MAT_BANG,
    initialNhanVien: D_NHANVIEN? = null,
    editingItem: D_CHI_PHI_VAN_HANH? = null,
    nhanVienList: List<D_NHANVIEN>,
    isSubmitting: Boolean = false,
    onCancelEdit: (() -> Unit)? = null,
    onSubmit: (ExpenseFormSubmission) -> Unit
) {
    val nowDt = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
    }
    val todayEpochDay = remember(nowDt) { nowDt.date.toEpochDays() }
    val firstDayOfMonthEpoch = remember(nowDt) { LocalDate(nowDt.year, nowDt.monthNumber, 1).toEpochDays() }
    val defaultKy = remember(nowDt) { "${nowDt.monthNumber.toString().padStart(2, '0')}/${nowDt.year}" }

    LaunchedEffect(nhanVienList.size) {
        if (nhanVienList.isEmpty()) {
            NhanSuRepository.refreshAll()
        }
    }

    val formKey = "${editingItem?.idChiPhi ?: -1L}_${initialNhanVien?.idNhanVien ?: 0L}"

    var selectedLoai by remember(formKey, initialLoai) {
        mutableStateOf(
            editingItem?.let { LoaiChiPhiVanHanh.fromCode(it.loaiChiPhi) }
                ?: if (initialNhanVien != null) LoaiChiPhiVanHanh.LUONG_NHAN_VIEN else initialLoai
        )
    }
    var selectedNv by remember(formKey, nhanVienList, initialLoai, initialNhanVien) {
        val initNv = when {
            editingItem != null && editingItem.idNhanVienNhan > 0L ->
                nhanVienList.firstOrNull { it.idNhanVien == editingItem.idNhanVienNhan }
            initialNhanVien != null ->
                nhanVienList.firstOrNull { it.idNhanVien == initialNhanVien.idNhanVien } ?: initialNhanVien
            initialLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN && editingItem == null ->
                nhanVienList.firstOrNull { it.dangHoatDong } ?: nhanVienList.firstOrNull()
            else -> null
        }
        mutableStateOf(initNv)
    }
    var manualTenNhanVien by remember(formKey) {
        mutableStateOf(
            if (editingItem != null && editingItem.idNhanVienNhan <= 0L) editingItem.tenNhanVienNhan else ""
        )
    }
    var tenInput by remember(formKey, initialLoai, initialNhanVien) {
        val effLoai = editingItem?.let { LoaiChiPhiVanHanh.fromCode(it.loaiChiPhi) }
            ?: if (initialNhanVien != null) LoaiChiPhiVanHanh.LUONG_NHAN_VIEN else initialLoai
        val defaultStaff = initialNhanVien
            ?: nhanVienList.firstOrNull { it.dangHoatDong }
            ?: nhanVienList.firstOrNull()
        mutableStateOf(
            editingItem?.tenKhoanChi ?: when (effLoai) {
                LoaiChiPhiVanHanh.LUONG_NHAN_VIEN -> {
                    val nv = defaultStaff?.tenNhanVien.orEmpty()
                    if (nv.isNotBlank()) "Lương T.$defaultKy - $nv" else "Lương nhân viên T.$defaultKy"
                }
                LoaiChiPhiVanHanh.THUE_MAT_BANG -> "Tiền thuê mặt bằng"
                LoaiChiPhiVanHanh.DIEN_NUOC_NET -> "Tiền điện, nước & Internet"
                else -> ""
            }
        )
    }
    var soTienStr by remember(formKey, initialLoai, initialNhanVien) {
        val effLoai = if (initialNhanVien != null) LoaiChiPhiVanHanh.LUONG_NHAN_VIEN else initialLoai
        val defaultStaff = initialNhanVien
            ?: nhanVienList.firstOrNull { it.dangHoatDong }
            ?: nhanVienList.firstOrNull()
        val initAmt = editingItem?.soTien ?: if (effLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) {
            defaultStaff?.luongThang ?: 0L
        } else 0L
        mutableStateOf(if (initAmt > 0L) initAmt.toString() else "")
    }

    // Khởi tạo Thời gian sử dụng & Đơn vị (Tháng / Ngày)
    val initialDurationPair = remember(formKey, initialLoai) {
        if (editingItem != null) {
            val d = editingItem.effectiveDays
            when {
                d >= 30 && d % 30 == 0 -> (d / 30).toString() to DonViKhoangThoiGian.THANG
                d >= 15 && d % 15 == 0 -> (d / 30.0).toString() to DonViKhoangThoiGian.THANG
                else -> d.toString() to DonViKhoangThoiGian.NGAY
            }
        } else if (initialLoai.macDinhPhanBoThang) {
            "1" to DonViKhoangThoiGian.THANG
        } else {
            "1" to DonViKhoangThoiGian.NGAY
        }
    }
    var thoiGianValStr by remember(formKey, initialLoai) { mutableStateOf(initialDurationPair.first) }
    var donViTg by remember(formKey, initialLoai) { mutableStateOf(initialDurationPair.second) }
    var tuNgayStr by remember(formKey) {
        val initStart = editingItem?.tuNgayEpochDay?.takeIf { it > 0 } ?: todayEpochDay
        mutableStateOf(formatEpochDayDdMmYyyy(initStart))
    }
    var hinhThuc by remember(formKey) { mutableStateOf(editingItem?.hinhThucChi ?: "TIEN_MAT") }
    var ghiChu by remember(formKey) { mutableStateOf(editingItem?.ghiChu ?: "") }
    var errText by remember(formKey) { mutableStateOf<String?>(null) }

    val parsedMoney = soTienStr.toLongOrNull() ?: 0L
    val parsedQty = thoiGianValStr.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 } ?: 1.0
    val computedDays = remember(parsedQty, donViTg) {
        when (donViTg) {
            DonViKhoangThoiGian.THANG -> (parsedQty * 30.0).roundToInt().coerceIn(1, 3650)
            DonViKhoangThoiGian.NGAY -> parsedQty.roundToInt().coerceIn(1, 3650)
        }
    }
    val computedPeriodLabel = remember(parsedQty, donViTg, computedDays) {
        when {
            computedDays == 1 -> "Trong ngày (1 ngày)"
            donViTg == DonViKhoangThoiGian.THANG -> {
                val cleanQ = if (parsedQty == parsedQty.toLong().toDouble()) parsedQty.toLong().toString() else parsedQty.toString()
                "$cleanQ tháng ($computedDays ngày)"
            }
            computedDays % 30 == 0 && computedDays >= 30 -> "${computedDays / 30} tháng ($computedDays ngày)"
            computedDays == 45 -> "1.5 tháng (45 ngày)"
            else -> "$computedDays ngày"
        }
    }
    val parsedStartEpoch = parseDdMmYyyyToEpochDay(tuNgayStr)
    val effectiveStartEpoch = parsedStartEpoch ?: todayEpochDay
    val effectiveEndEpoch = effectiveStartEpoch + computedDays - 1
    val dailyMoney = if (parsedMoney > 0L) (parsedMoney.toDouble() / computedDays.toDouble()).roundToLong() else 0L

    val quickAmounts = listOf(50_000L, 100_000L, 500_000L, 700_000L, 1_500_000L, 3_000_000L, 5_000_000L, 10_000_000L)

    data class DurationPreset(val label: String, val qtyStr: String, val unit: DonViKhoangThoiGian, val days: Int)
    val durationPresets = remember {
        listOf(
            DurationPreset("Trong ngày (1N)", "1", DonViKhoangThoiGian.NGAY, 1),
            DurationPreset("7 ngày", "7", DonViKhoangThoiGian.NGAY, 7),
            DurationPreset("15 ngày", "15", DonViKhoangThoiGian.NGAY, 15),
            DurationPreset("1 tháng (30N)", "1", DonViKhoangThoiGian.THANG, 30),
            DurationPreset("1.5 tháng (45N)", "1.5", DonViKhoangThoiGian.THANG, 45),
            DurationPreset("3 tháng (90N)", "3", DonViKhoangThoiGian.THANG, 90),
            DurationPreset("6 tháng (180N)", "6", DonViKhoangThoiGian.THANG, 180),
            DurationPreset("1 năm (365N)", "365", DonViKhoangThoiGian.NGAY, 365)
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 1. Nhóm chi phí
        Text("1. Nhóm chi phí:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LoaiChiPhiVanHanh.entries.forEach { l ->
                val sel = selectedLoai == l
                FilterPill(
                    label = "${l.icon} ${l.shortTitle}",
                    selected = sel,
                    color = MaterialTheme.colorScheme.primary,
                    onClick = {
                        val prevDefaultTitles = setOf(
                            "",
                            "Tiền thuê mặt bằng",
                            "Tiền điện, nước & Internet",
                            "Lương nhân viên T.$defaultKy"
                        )
                        selectedLoai = l
                        if (editingItem == null) {
                            if (l.macDinhPhanBoThang) {
                                thoiGianValStr = "1"
                                donViTg = DonViKhoangThoiGian.THANG
                            } else {
                                thoiGianValStr = "1"
                                donViTg = DonViKhoangThoiGian.NGAY
                            }
                            if (l == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) {
                                if (selectedNv == null) {
                                    selectedNv = initialNhanVien
                                        ?: nhanVienList.firstOrNull { it.dangHoatDong }
                                        ?: nhanVienList.firstOrNull()
                                }
                                if ((selectedNv?.luongThang ?: 0L) > 0L) {
                                    soTienStr = selectedNv!!.luongThang.toString()
                                }
                            } else if (initialNhanVien == null) {
                                selectedNv = null
                            }
                            if (tenInput.trim() in prevDefaultTitles ||
                                tenInput.startsWith("Lương T.") ||
                                tenInput.startsWith("Tạm ứng lương") ||
                                tenInput.startsWith("Thưởng nhân viên") ||
                                tenInput.startsWith("Phụ cấp ăn ca") ||
                                tenInput.startsWith("Chi phí nhân viên")
                            ) {
                                tenInput = when (l) {
                                    LoaiChiPhiVanHanh.LUONG_NHAN_VIEN -> {
                                        val nvName = selectedNv?.tenNhanVien.orEmpty()
                                        if (nvName.isNotBlank()) "Lương T.$defaultKy - $nvName" else "Lương nhân viên T.$defaultKy"
                                    }
                                    LoaiChiPhiVanHanh.THUE_MAT_BANG -> "Tiền thuê mặt bằng"
                                    LoaiChiPhiVanHanh.DIEN_NUOC_NET -> "Tiền điện, nước & Internet"
                                    else -> ""
                                }
                            }
                        }
                    }
                )
            }
        }

        if (selectedLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) {
            if (nhanVienList.isNotEmpty()) {
                Text("Chọn nhân viên nhận chi phí / lương:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    nhanVienList.forEach { nv ->
                        val isSel = selectedNv?.idNhanVien == nv.idNhanVien
                        val nvLabel = buildString {
                            append("👤 ${nv.tenNhanVien}")
                            if (nv.luongThang > 0L) append(" (${formatMoney(nv.luongThang)})")
                        }
                        FilterPill(
                            label = nvLabel,
                            selected = isSel,
                            color = PosColors.Blue,
                            onClick = {
                                val oldSuffix = selectedNv?.tenNhanVien?.takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
                                selectedNv = nv
                                manualTenNhanVien = ""
                                val currentTrim = tenInput.trim()
                                tenInput = when {
                                    currentTrim.isEmpty() || currentTrim == "Lương nhân viên T.$defaultKy" ->
                                        "Lương T.$defaultKy - ${nv.tenNhanVien}"
                                    oldSuffix.isNotEmpty() && currentTrim.endsWith(oldSuffix) ->
                                        currentTrim.removeSuffix(oldSuffix) + " - ${nv.tenNhanVien}"
                                    currentTrim.startsWith("Lương T.") ->
                                        "Lương T.$defaultKy - ${nv.tenNhanVien}"
                                    else -> "$currentTrim - ${nv.tenNhanVien}"
                                }
                                if (nv.luongThang > 0L && editingItem == null && currentTrim.startsWith("Lương")) {
                                    soTienStr = nv.luongThang.toString()
                                }
                            }
                        )
                    }
                    FilterPill(
                        label = "👥 Chi chung / Khác",
                        selected = selectedNv == null,
                        color = PosColors.Slate,
                        onClick = {
                            val oldSuffix = selectedNv?.tenNhanVien?.takeIf { it.isNotBlank() }?.let { " - $it" }.orEmpty()
                            selectedNv = null
                            if (oldSuffix.isNotEmpty() && tenInput.trim().endsWith(oldSuffix)) {
                                tenInput = tenInput.trim().removeSuffix(oldSuffix)
                            }
                        }
                    )
                }
            }
            if (selectedNv == null) {
                OutlinedTextField(
                    value = manualTenNhanVien,
                    onValueChange = { manualTenNhanVien = it },
                    label = { Text("Tên nhân viên nhận (tùy chọn)") },
                    placeholder = { Text("VD: Nguyễn Văn A hoặc để trống nếu chi chung...") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else if (nhanVienList.isNotEmpty()) {
            // Cho phép gắn nhân viên vào bất kỳ khoản chi phí nào (VD: mua đồ dùng / hỗ trợ công tác cho nhân viên)
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Gắn nhân viên:", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextMuted)
                FilterPill(
                    label = "Không gắn",
                    selected = selectedNv == null,
                    color = PosColors.Slate,
                    onClick = { selectedNv = null }
                )
                nhanVienList.forEach { nv ->
                    FilterPill(
                        label = "👤 ${nv.tenNhanVien}",
                        selected = selectedNv?.idNhanVien == nv.idNhanVien,
                        color = PosColors.Blue,
                        onClick = { selectedNv = nv }
                    )
                }
            }
        }

        // Gợi ý nhanh tên khoản chi cho từng nhóm (bao gồm Lương, Tạm ứng, Thưởng, Phụ cấp cho nhân viên)
        val activeStaffName = selectedNv?.tenNhanVien?.takeIf { it.isNotBlank() } ?: manualTenNhanVien.trim()
        val quickNameSuggestions = remember(selectedLoai, activeStaffName, defaultKy) {
            val nvSuffix = if (activeStaffName.isNotBlank()) " - $activeStaffName" else ""
            when (selectedLoai) {
                LoaiChiPhiVanHanh.LUONG_NHAN_VIEN -> listOf(
                    if (nvSuffix.isNotBlank()) "Lương T.$defaultKy$nvSuffix" else "Lương nhân viên T.$defaultKy",
                    "Tạm ứng lương$nvSuffix",
                    "Thưởng nhân viên$nvSuffix",
                    "Phụ cấp ăn ca / xăng xe$nvSuffix",
                    "Chi phí nhân viên$nvSuffix"
                )
                LoaiChiPhiVanHanh.MUA_VAT_TU_LE -> listOf("Mua bọc đựng mang về", "Mua ly nhựa & ống hút", "Mua đá bi", "Giấy in bill & vệ sinh")
                LoaiChiPhiVanHanh.DIEN_NUOC_NET -> listOf("Tiền điện", "Tiền nước", "Cước Wifi / Internet", "Tiền Gas")
                LoaiChiPhiVanHanh.THUE_MAT_BANG -> listOf("Tiền thuê mặt bằng", "Phí vệ sinh / bảo vệ mặt bằng")
                LoaiChiPhiVanHanh.HAO_HUT_BAO_TRI -> listOf("Sửa chữa thiết bị", "Bảo trì máy pha / tủ lạnh", "Thay bóng đèn / quạt")
                else -> emptyList()
            }
        }
        if (quickNameSuggestions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickNameSuggestions.forEach { sug ->
                    Surface(
                        onClick = {
                            tenInput = sug
                            if (editingItem == null && selectedLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) {
                                if (sug.startsWith("Lương")) {
                                    thoiGianValStr = "1"
                                    donViTg = DonViKhoangThoiGian.THANG
                                    if ((selectedNv?.luongThang ?: 0L) > 0L && soTienStr.isBlank()) {
                                        soTienStr = selectedNv!!.luongThang.toString()
                                    }
                                } else {
                                    thoiGianValStr = "1"
                                    donViTg = DonViKhoangThoiGian.NGAY
                                }
                            }
                        },
                        shape = RoundedCornerShape(7.dp),
                        color = if (tenInput == sug) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f)
                    ) {
                        Text(
                            text = sug,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (tenInput == sug) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        // 2. Tên khoản chi
        OutlinedTextField(
            value = tenInput,
            onValueChange = { tenInput = it },
            label = { Text("Tên khoản chi (*)") },
            placeholder = { Text("VD: Thuê mặt bằng, Tiền điện 6 tháng, Mua bọc đựng...") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        // 3. Số tiền chi
        OutlinedTextField(
            value = soTienStr,
            onValueChange = {
                soTienStr = it.filter { ch -> ch.isDigit() }
                errText = null
            },
            label = { Text("Tổng số tiền chi (*)") },
            trailingIcon = {
                if (parsedMoney > 0L) {
                    Text(
                        text = formatMoney(parsedMoney),
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.EmeraldDark,
                        modifier = Modifier.padding(end = 12.dp)
                    )
                } else {
                    Text("đ", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp))
                }
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickAmounts.forEach { amt ->
                val label = when {
                    amt >= 1_000_000L && amt % 1_000_000L != 0L -> "${amt / 1_000_000.0}tr"
                    amt >= 1_000_000L -> "${amt / 1_000_000L}tr"
                    else -> "${amt / 1000L}k"
                }
                val isAmtSel = soTienStr == amt.toString()
                Surface(
                    onClick = { soTienStr = amt.toString(); errText = null },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isAmtSel) PosColors.Emerald else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Text(
                        text = label,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isAmtSel) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        // 4. Khoảng thời gian sử dụng / phân bổ (Tự động chia ngày)
        Text(
            text = "2. Khoảng thời gian sử dụng (hệ thống tự chia đều theo ngày):",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )

        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            durationPresets.forEach { preset ->
                val isPresetSel = computedDays == preset.days
                FilterPill(
                    label = preset.label,
                    selected = isPresetSel,
                    color = PosColors.Blue,
                    onClick = {
                        thoiGianValStr = preset.qtyStr
                        donViTg = preset.unit
                    }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = thoiGianValStr,
                onValueChange = { raw ->
                    val filtered = raw.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }
                    thoiGianValStr = filtered
                },
                label = { Text("Thời lượng") },
                placeholder = { Text("VD: 1, 1.5, 6, 45") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            )

            DonViKhoangThoiGian.entries.forEach { unitOpt ->
                val isUnitSel = donViTg == unitOpt
                Surface(
                    onClick = { donViTg = unitOpt },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isUnitSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f),
                    border = BorderStroke(
                        1.dp,
                        if (isUnitSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    )
                ) {
                    Text(
                        text = if (unitOpt == DonViKhoangThoiGian.THANG) "Tháng" else "Ngày",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isUnitSel) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 13.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = tuNgayStr,
                onValueChange = {
                    tuNgayStr = it
                    errText = null
                },
                label = { Text("Tính từ ngày (dd/MM/yyyy)") },
                placeholder = { Text(formatEpochDayDdMmYyyy(todayEpochDay)) },
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = { tuNgayStr = formatEpochDayDdMmYyyy(todayEpochDay) },
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
            ) {
                Text("Hôm nay", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp))
            }
            Surface(
                onClick = { tuNgayStr = formatEpochDayDdMmYyyy(firstDayOfMonthEpoch) },
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
            ) {
                Text("Đầu tháng", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 11.dp))
            }
        }

        // Khung xem trước trực tiếp kết quả tự động chia ngày
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.07f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "📊 Mức chi phí chia theo ngày:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (parsedMoney > 0L) "-${formatMoney(dailyMoney)} / ngày" else "0 đ / ngày",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = if (computedDays > 1) {
                        "${formatMoney(parsedMoney)} ÷ $computedDays ngày ($computedPeriodLabel) • Áp dụng: ${formatEpochDayDdMmYyyy(effectiveStartEpoch)} → ${formatEpochDayDdMmYyyy(effectiveEndEpoch)}"
                    } else {
                        "Tính trọn ${formatMoney(parsedMoney)} vào 1 ngày (${formatEpochDayDdMmYyyy(effectiveStartEpoch)})"
                    },
                    fontSize = 11.5.sp,
                    color = PosColors.TextSecondary
                )
            }
        }

        // 5. Hình thức chi & Ghi chú
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            FilterPill(
                label = "💵 Tiền mặt",
                selected = hinhThuc == "TIEN_MAT",
                color = PosColors.Emerald,
                onClick = { hinhThuc = "TIEN_MAT" }
            )
            FilterPill(
                label = "📲 Chuyển khoản",
                selected = hinhThuc == "CHUYEN_KHOAN",
                color = PosColors.Blue,
                onClick = { hinhThuc = "CHUYEN_KHOAN" }
            )
        }

        OutlinedTextField(
            value = ghiChu,
            onValueChange = { ghiChu = it },
            label = { Text("Ghi chú thêm (tùy chọn)") },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )

        if (errText != null) {
            Text(errText!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onCancelEdit != null) {
                OutlinedButton(
                    onClick = onCancelEdit,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(0.75f).height(46.dp)
                ) {
                    Text(if (editingItem != null) "Hủy sửa" else "Đóng", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
                    if (parsedMoney <= 0L) {
                        errText = "Vui lòng nhập số tiền chi lớn hơn 0 đ!"
                        return@Button
                    }
                    val validStart = parseDdMmYyyyToEpochDay(tuNgayStr)
                    if (validStart == null) {
                        errText = "Ngày bắt đầu không hợp lệ (định dạng chuẩn dd/MM/yyyy, VD: ${formatEpochDayDdMmYyyy(todayEpochDay)})!"
                        return@Button
                    }
                    onSubmit(
                        ExpenseFormSubmission(
                            loai = selectedLoai,
                            tenKhoanChi = tenInput.trim().ifBlank { selectedLoai.title },
                            soTien = parsedMoney,
                            soNgayPhanBo = computedDays,
                            tuNgayEpochDay = validStart,
                            nhanKhoangThoiGian = computedPeriodLabel,
                            idNhanVien = selectedNv?.idNhanVien ?: 0L,
                            tenNhanVien = selectedNv?.tenNhanVien?.takeIf { it.isNotBlank() } ?: manualTenNhanVien.trim(),
                            hinhThucChi = hinhThuc,
                            ghiChu = ghiChu.trim()
                        )
                    )
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.weight(1.35f).height(46.dp)
            ) {
                Icon(
                    imageVector = if (editingItem != null) Icons.Default.Save else Icons.Default.AddCard,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (editingItem != null) {
                        "Cập nhật (-${formatMoney(dailyMoney)}/ngày)"
                    } else {
                        "Lưu chi phí (-${formatMoney(dailyMoney)}/ngày)"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun DialogThemSuaChiPhiVanHanh(
    initialLoai: LoaiChiPhiVanHanh,
    initialNhanVien: D_NHANVIEN? = null,
    editingItem: D_CHI_PHI_VAN_HANH? = null,
    nhanVienList: List<D_NHANVIEN>,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (ExpenseFormSubmission) -> Unit
) {
    val dialogTitle = when {
        editingItem != null -> "Chỉnh sửa chi phí"
        initialNhanVien != null -> "Thêm chi phí • ${initialNhanVien.tenNhanVien}"
        initialLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN -> "Thêm chi phí cho nhân viên"
        else -> "Thêm chi phí"
    }
    AdaptiveSheet(
        title = dialogTitle,
        subtitle = "Nhập lương, thưởng, phụ cấp nhân viên hoặc chi phí vận hành (tự động chia theo ngày)",
        emoji = if (initialNhanVien != null || initialLoai == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) "👥" else "💸",
        maxWidth = 580.dp,
        onDismissRequest = onDismiss
    ) {
        ChiPhiEntryFormContent(
            initialLoai = initialLoai,
            initialNhanVien = initialNhanVien,
            editingItem = editingItem,
            nhanVienList = nhanVienList,
            isSubmitting = isSubmitting,
            onCancelEdit = onDismiss,
            onSubmit = onSubmit
        )
    }
}

@Composable
private fun PnlLineRow(
    label: String,
    value: String,
    valueColor: Color,
    bold: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = if (bold) 13.sp else 12.5.sp,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (bold) MaterialTheme.colorScheme.onSurface else PosColors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = if (bold) 14.sp else 13.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = valueColor,
            textAlign = TextAlign.End
        )
    }
}

@Composable
private fun ExpenseSummaryMiniCard(
    title: String,
    amount: Long,
    accent: Color,
    modifier: Modifier = Modifier
) {
    PosCard(modifier = modifier, borderWidth = 0.dp, elevation = 3.dp) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatMoney(amount), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = accent)
        }
    }
}
