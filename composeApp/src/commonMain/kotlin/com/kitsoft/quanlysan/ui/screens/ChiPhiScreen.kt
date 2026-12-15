package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.components.*
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

/**
 * Tab Chi Phí thiết kế tối giản:
 *  - Chỉ hiển thị 1 danh sách các khoản chi phí đã nhập (tìm kiếm, lọc nhóm, sửa, xóa).
 *  - Không hiển thị doanh thu hay lợi nhuận tại đây.
 *  - Bấm nút "+ Thêm chi phí" mở Dialog nhập chi phí mới.
 */
@Composable
fun ChiPhiScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val scope = rememberCoroutineScope()
    val nhanVienList by NhanSuRepository.nhanVienList.collectAsState()

    val todayEpochDay = remember {
        Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date.toEpochDays()
    }

    var allExpenses by remember { mutableStateOf<List<D_CHI_PHI_VAN_HANH>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }

    var showExpenseDialog by remember { mutableStateOf(false) }
    var presetCreateLoai by remember { mutableStateOf<LoaiChiPhiVanHanh?>(null) }
    var editingExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }
    var deletingExpense by remember { mutableStateOf<D_CHI_PHI_VAN_HANH?>(null) }

    var scopeFilter by remember { mutableStateOf("ALL") } // ALL | ACTIVE_TODAY | <LoaiChiPhiVanHanh.code>
    var searchKey by remember { mutableStateOf("") }

    suspend fun reloadExpenses() {
        isLoading = true
        repository.getDanhSachChiPhiVanHanh().onSuccess { list ->
            allExpenses = list
        }
        isLoading = false
    }

    LaunchedEffect(Unit) {
        NhanSuRepository.refreshAll()
        reloadExpenses()
    }

    fun openCreateDialog(loai: LoaiChiPhiVanHanh? = null) {
        editingExpense = null
        presetCreateLoai = loai
        showExpenseDialog = true
    }

    fun openEditDialog(item: D_CHI_PHI_VAN_HANH) {
        editingExpense = item
        showExpenseDialog = true
    }

    fun handleFormSubmit(form: ExpenseFormSubmission) {
        scope.launch {
            isSubmitting = true
            val chuKy = if (form.soNgayPhanBo > 1) "PHAN_BO_NGAY" else "MOT_LAN"
            val targetEdit = editingExpense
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
            isSubmitting = false
            result.onSuccess { saved ->
                showExpenseDialog = false
                editingExpense = null
                onShowFlash(
                    if (targetEdit != null) "ĐÃ CẬP NHẬT CHI PHÍ" else "ĐÃ THÊM CHI PHÍ",
                    "${form.loai.icon} ${saved.tenKhoanChi}: ${formatMoney(saved.soTien)} (${saved.nhanKhoangThoiGian})"
                )
                reloadExpenses()
            }.onFailure { err ->
                onShowFlash("KHÔNG LƯU ĐƯỢC CHI PHÍ", err.message ?: "Vui lòng kiểm tra lại thông tin!")
            }
        }
    }

    val activeTodayExpenses = remember(allExpenses, todayEpochDay) {
        allExpenses.filter { cp ->
            val s = cp.tuNgayEpochDay
            val e = if (cp.denNgayEpochDay >= s) cp.denNgayEpochDay else (s + cp.effectiveDays - 1)
            todayEpochDay in s..e
        }
    }

    val filteredExpenses = remember(allExpenses, scopeFilter, searchKey, todayEpochDay) {
        allExpenses
            .filter { cp ->
                when (scopeFilter) {
                    "ALL" -> true
                    "ACTIVE_TODAY" -> {
                        val s = cp.tuNgayEpochDay
                        val e = if (cp.denNgayEpochDay >= s) cp.denNgayEpochDay else (s + cp.effectiveDays - 1)
                        todayEpochDay in s..e
                    }
                    else -> cp.loaiChiPhi.equals(scopeFilter, ignoreCase = true)
                }
            }
            .filter { cp ->
                searchKey.isBlank() ||
                    cp.tenKhoanChi.containsVietnamese(searchKey) ||
                    cp.nhanKhoangThoiGian.containsVietnamese(searchKey) ||
                    cp.ghiChu.containsVietnamese(searchKey) ||
                    cp.tenNhanVienNhan.containsVietnamese(searchKey)
            }
    }

    val activeDailySum = remember(activeTodayExpenses) {
        activeTodayExpenses.sumOf { it.chiPhiMoiNgay }
    }
    val filteredTotalSum = remember(filteredExpenses) {
        filteredExpenses.sumOf { it.soTien }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Thanh công cụ: Tiêu đề + Nút Thêm chi phí + Tìm kiếm & Lọc nhóm
        PosCard(borderWidth = 0.dp, elevation = 3.dp) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (windowInfo.isCompactScreen) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Danh sách chi phí (${filteredExpenses.size})",
                                fontSize = if (windowInfo.isFoldableCover) 14.5.sp else 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (allExpenses.isEmpty()) {
                                    "Chưa có khoản chi phí nào"
                                } else {
                                    "Hôm nay: ${formatMoney(activeDailySum)}/ngày • Tổng: ${formatMoney(filteredTotalSum)}"
                                },
                                fontSize = 11.5.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { scope.launch { reloadExpenses() } },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Làm mới",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { openCreateDialog(LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.6f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Blue),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "+ Chi phí NV",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Button(
                            onClick = { openCreateDialog() },
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f).height(42.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Thêm chi phí",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Danh sách chi phí (${filteredExpenses.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (allExpenses.isEmpty()) {
                                    "Chưa có khoản chi phí nào được nhập"
                                } else {
                                    "Đang áp dụng hôm nay: ${activeTodayExpenses.size} khoản (${formatMoney(activeDailySum)}/ngày) • Tổng tiền: ${formatMoney(filteredTotalSum)}"
                                },
                                fontSize = 12.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            IconButton(
                                onClick = { scope.launch { reloadExpenses() } },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Làm mới",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }

                            OutlinedButton(
                                onClick = { openCreateDialog(LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.6f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Blue),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Icon(Icons.Default.Groups, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "+ Chi phí NV",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            Button(
                                onClick = { openCreateDialog() },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 9.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Thêm chi phí", fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }

                PosSearchField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    placeholder = "Tìm tên nhân viên, khoản chi (lương, thưởng, mặt bằng, điện, bọc...), ghi chú...",
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterPill(
                        label = "Tất cả (${allExpenses.size})",
                        selected = scopeFilter == "ALL",
                        onClick = { scopeFilter = "ALL" }
                    )
                    FilterPill(
                        label = "Đang áp dụng (${activeTodayExpenses.size})",
                        selected = scopeFilter == "ACTIVE_TODAY",
                        color = PosColors.Emerald,
                        onClick = { scopeFilter = "ACTIVE_TODAY" }
                    )
                    LoaiChiPhiVanHanh.entries.forEach { l ->
                        val countByType = allExpenses.count { it.loaiChiPhi.equals(l.code, ignoreCase = true) }
                        FilterPill(
                            label = "${l.icon} ${l.shortTitle} ($countByType)",
                            selected = scopeFilter == l.code,
                            color = if (l == LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) PosColors.Blue else MaterialTheme.colorScheme.primary,
                            onClick = { scopeFilter = l.code }
                        )
                    }
                }
            }
        }

        // Danh sách các khoản chi phí đã nhập
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading && allExpenses.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(30.dp))
                    }
                }

                filteredExpenses.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (allExpenses.isEmpty()) {
                            EmptyStateView(
                                title = "Chưa có khoản chi phí nào",
                                subtitle = "Bấm '+ Chi phí NV' để ghi lương/thưởng/phụ cấp nhân viên, hoặc '+ Thêm chi phí' để nhập tiền mặt bằng, điện nước, mua vật tư...",
                                emoji = "💸",
                                actionLabel = "+ Thêm chi phí nhân viên",
                                onActionClick = { openCreateDialog(LoaiChiPhiVanHanh.LUONG_NHAN_VIEN) }
                            )
                        } else {
                            EmptyStateView(
                                title = "Không tìm thấy chi phí phù hợp",
                                subtitle = "Không có khoản chi nào khớp với từ khóa hoặc bộ lọc hiện tại.",
                                emoji = "🔍",
                                actionLabel = "Xem tất cả chi phí",
                                onActionClick = {
                                    searchKey = ""
                                    scopeFilter = "ALL"
                                }
                            )
                        }
                    }
                }

                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredExpenses, key = { it.idChiPhi }) { cp ->
                            SimpleExpenseItemCard(
                                cp = cp,
                                todayEpochDay = todayEpochDay,
                                onEdit = { openEditDialog(cp) },
                                onDelete = { deletingExpense = cp }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showExpenseDialog) {
        val defaultLoai = editingExpense
            ?.let { LoaiChiPhiVanHanh.fromCode(it.loaiChiPhi) }
            ?: presetCreateLoai
            ?: scopeFilter
                .takeIf { it != "ALL" && it != "ACTIVE_TODAY" }
                ?.let { LoaiChiPhiVanHanh.fromCode(it) }
            ?: LoaiChiPhiVanHanh.LUONG_NHAN_VIEN

        DialogThemSuaChiPhiVanHanh(
            initialLoai = defaultLoai,
            editingItem = editingExpense,
            nhanVienList = nhanVienList,
            isSubmitting = isSubmitting,
            onDismiss = {
                if (!isSubmitting) {
                    showExpenseDialog = false
                    editingExpense = null
                    presetCreateLoai = null
                }
            },
            onSubmit = { handleFormSubmit(it) }
        )
    }

    if (deletingExpense != null) {
        val target = deletingExpense!!
        AlertDialog(
            onDismissRequest = { deletingExpense = null },
            title = { Text("Xóa khoản chi phí?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text("Bạn có chắc muốn xóa '${target.tenKhoanChi}' (${formatMoney(target.soTien)} • ${target.nhanKhoangThoiGian}) khỏi danh sách chi phí?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        val id = target.idChiPhi
                        deletingExpense = null
                        scope.launch {
                            repository.xoaChiPhiVanHanh(id).onSuccess {
                                if (editingExpense?.idChiPhi == id) {
                                    editingExpense = null
                                    showExpenseDialog = false
                                }
                                onShowFlash("ĐÃ XÓA CHI PHÍ", "Đã xóa '${target.tenKhoanChi}' khỏi danh sách!")
                                reloadExpenses()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xóa", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(onClick = { deletingExpense = null }) { Text("Hủy") }
            }
        )
    }
}

@Composable
private fun SimpleExpenseItemCard(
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
        if (cp.effectiveDays <= 1) "Trong ngày" else "${cp.effectiveDays} ngày"
    }

    PosCard(
        onClick = onEdit,
        borderWidth = 0.dp,
        elevation = 2.5.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(badgeColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(loai.icon, fontSize = 19.sp)
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = cp.tenKhoanChi,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusPill(
                            text = when {
                                isActiveToday && cp.effectiveDays > 1 -> "Đang tính • $periodDisplay"
                                isActiveToday -> "Hôm nay"
                                isFuture -> "Sắp tính • $periodDisplay"
                                else -> "Đã qua • $periodDisplay"
                            },
                            color = badgeColor,
                            fontSize = 10f
                        )
                    }

                    Text(
                        text = buildString {
                            append("${formatMoney(cp.chiPhiMoiNgay)}/ngày")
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
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 6.dp)) {
                    Text(
                        text = formatMoney(cp.soTien),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.Rose
                    )
                    if (cp.effectiveDays > 1) {
                        Text(
                            text = "÷ ${cp.effectiveDays} ngày",
                            fontSize = 11.sp,
                            color = PosColors.TextMuted
                        )
                    }
                }
                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.Edit,
                        contentDescription = "Sửa",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(17.dp)
                    )
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Xóa",
                        tint = PosColors.TextMuted,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}
