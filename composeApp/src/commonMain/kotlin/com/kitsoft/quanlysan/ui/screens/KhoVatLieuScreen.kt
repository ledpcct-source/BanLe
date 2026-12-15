package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.components.*
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

/**
 * Màn hình Quản lý Kho Vật Liệu (nâng cấp theo QuanlyhocsinhMobile):
 *  - QUY TẮC 1: Tên vật liệu (vt.tenVtu) hiển thị to, đậm, có Avatar màu sắc dễ nhận diện
 *  - Bố cục thích ứng: 4 thẻ KPI ngang trên Máy tính / Lưới 2x2 trên Điện thoại; nút thao tác nhanh trên dòng PC
 */
@Composable
fun KhoVatLieuScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    // Ở chế độ Shop: chuyển sang giao diện Xuất - Nhập - Tồn trực tiếp theo mặt hàng đã bán (không định lượng)
    if (AppConfig.isShopMode || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) {
        ShopXntScreenContent(
            repository = repository,
            onShowFlash = onShowFlash,
            modifier = modifier
        )
        return
    }

    val canNhapKho = SessionManager.hasPermission(StaffPermission.NHAP_KHO)
    val canSuaKho = SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)

    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val vatTuList by KhoRepository.vatTuList.collectAsState()
    val phieuList by KhoRepository.phieuKho.collectAsState()

    var tab by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var filterTrangThai by remember { mutableStateOf(0) } // 0 tất cả, 1 sắp hết, 2 hết hàng, 3 ngưng
    var filterNhom by remember { mutableStateOf<String?>(null) }
    var filterLoaiPhieu by remember { mutableStateOf<LoaiPhieuKho?>(null) }
    var phieuVatTuId by remember { mutableStateOf<Long?>(null) }

    var showThem by remember { mutableStateOf(false) }
    var vatTuSua by remember { mutableStateOf<D_VATTU?>(null) }
    var vatTuXoa by remember { mutableStateOf<D_VATTU?>(null) }
    var khoAction by remember { mutableStateOf<Pair<LoaiPhieuKho, D_VATTU?>?>(null) }
    var phieuCanHuy by remember { mutableStateOf<D_PHIEU_KHO?>(null) }
    var lyDoHuyPhieu by remember { mutableStateOf("") }
    var dangHuyPhieu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { KhoRepository.refreshAll() }

    val dangDung = vatTuList.filter { it.dangDung }
    val countSapHet = dangDung.count { it.sapHet }
    val countHet = dangDung.count { it.hetHang }
    val giaTriTon = dangDung.sumOf { it.giaTriTon }
    val nhomList = remember(vatTuList) { vatTuList.map { it.tenNhom }.filter { it.isNotBlank() }.distinct().sorted() }

    val filtered = remember(vatTuList, search, filterTrangThai, filterNhom) {
        vatTuList.filter { v ->
            val okSearch = search.isBlank() || v.tenVtu.containsVietnamese(search) || v.maVtu.containsVietnamese(search) ||
                v.tenNcc.containsVietnamese(search) || v.tenNhom.containsVietnamese(search)
            val okTrangThai = when (filterTrangThai) {
                1 -> v.dangDung && v.sapHet
                2 -> v.dangDung && v.hetHang
                3 -> !v.dangDung
                else -> true
            }
            val okNhom = filterNhom == null || v.tenNhom == filterNhom
            okSearch && okTrangThai && okNhom
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. KPI Thích ứng (1 hàng 4 thẻ trên PC/Tablet, 2x2 rõ nét trên Điện thoại)
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Vật liệu đang dùng",
                    value = "${dangDung.size} mặt hàng",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Inventory2,
                    onClick = { filterTrangThai = 0; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Sắp hết hàng",
                    value = "$countSapHet mặt hàng",
                    accentColor = PosColors.Amber,
                    icon = Icons.Default.WarningAmber,
                    onClick = { filterTrangThai = 1; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Đã hết hàng",
                    value = "$countHet mặt hàng",
                    accentColor = PosColors.Rose,
                    icon = Icons.Default.ErrorOutline,
                    onClick = { filterTrangThai = 2; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tổng giá trị tồn",
                    value = formatTien(giaTriTon),
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier.weight(1.25f)
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMetricCard(
                        title = "Đang dùng",
                        value = "${dangDung.size} NVL",
                        accentColor = MaterialTheme.colorScheme.primary,
                        icon = Icons.Default.Inventory2,
                        onClick = { filterTrangThai = 0; tab = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "Giá trị tồn kho",
                        value = formatTien(giaTriTon),
                        accentColor = PosColors.Emerald,
                        icon = Icons.Default.AccountBalanceWallet,
                        modifier = Modifier.weight(1.2f)
                    )
                }
                if (countSapHet > 0 || countHet > 0) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        KpiMetricCard(
                            title = "Sắp hết hàng",
                            value = "$countSapHet NVL",
                            accentColor = PosColors.Amber,
                            icon = Icons.Default.WarningAmber,
                            onClick = { filterTrangThai = 1; tab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        KpiMetricCard(
                            title = "Hết hàng",
                            value = "$countHet NVL",
                            accentColor = PosColors.Rose,
                            icon = Icons.Default.ErrorOutline,
                            onClick = { filterTrangThai = 2; tab = 0 },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // 2. Thanh Chuyển Tab + Nút Nhập kho & Thêm vật liệu (tách 2 hàng gọn gàng trên Điện thoại / Màn hình gập)
        val khoTabStrip: @Composable (Modifier) -> Unit = { mod ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = mod
            ) {
                Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    val tabs = listOf(
                        "📋 Vật liệu (${vatTuList.size})",
                        "🧾 Lịch sử (${phieuList.size})"
                    )
                    tabs.forEachIndexed { idx, label ->
                        val sel = tab == idx
                        Surface(
                            onClick = { tab = idx },
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else PosColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        if (windowInfo.isCompactScreen) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                khoTabStrip(Modifier.fillMaxWidth())
                if (canNhapKho || canSuaKho) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (canNhapKho) {
                            OutlinedButton(
                                onClick = { khoAction = LoaiPhieuKho.NHAP to null },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, PosColors.Emerald),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.MoveToInbox, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nhập", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                        if (canSuaKho) {
                            OutlinedButton(
                                onClick = { khoAction = LoaiPhieuKho.XUAT_HUY to null },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, PosColors.Rose),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.Outbox, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Xuất", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                            Button(
                                onClick = { showThem = true },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Thêm", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                khoTabStrip(Modifier.weight(1f))

                if (canNhapKho) {
                    OutlinedButton(
                        onClick = { khoAction = LoaiPhieuKho.NHAP to null },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, PosColors.Emerald),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.MoveToInbox, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Nhập kho", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                if (canSuaKho) {
                    OutlinedButton(
                        onClick = { khoAction = LoaiPhieuKho.XUAT_HUY to null },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, PosColors.Rose),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Outbox, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Xuất kho", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = { showThem = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thêm vật liệu", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        // 3. Nội dung Tab
        if (tab == 0) {
            PosSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Tìm tên vật liệu, mã vật tư, nhóm hoặc nhà cung cấp...",
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterPill("Tất cả", filterTrangThai == 0) { filterTrangThai = 0 }
                FilterPill("⚠️ Sắp hết ($countSapHet)", filterTrangThai == 1, PosColors.Amber) { filterTrangThai = 1 }
                FilterPill("⛔ Hết hàng ($countHet)", filterTrangThai == 2, PosColors.Rose) { filterTrangThai = 2 }
                FilterPill("Ngưng dùng", filterTrangThai == 3, PosColors.Slate) { filterTrangThai = 3 }

                if (nhomList.isNotEmpty()) {
                    VerticalDivider(modifier = Modifier.height(20.dp).padding(horizontal = 2.dp))
                    nhomList.forEach { n ->
                        FilterPill(
                            label = "📁 $n",
                            selected = filterNhom == n,
                            color = PosColors.Blue,
                            onClick = { filterNhom = if (filterNhom == n) null else n }
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                if (canSuaKho) {
                    EmptyStateView(
                        title = if (search.isBlank()) "Chưa có vật liệu phù hợp" else "Không tìm thấy \"$search\"",
                        subtitle = "Thêm nguyên vật liệu vào kho để quản lý tồn kho và định lượng món ăn.",
                        emoji = "📦",
                        actionLabel = "+ Thêm vật liệu mới",
                        onActionClick = { showThem = true }
                    )
                } else {
                    EmptyStateView(
                        title = if (search.isBlank()) "Chưa có vật liệu phù hợp" else "Không tìm thấy \"$search\"",
                        subtitle = "Chưa có nguyên vật liệu nào khớp bộ lọc tìm kiếm.",
                        emoji = "📦"
                    )
                }
            } else {
                val vatTuListState = rememberLazyListState()
                LazyColumn(
                    state = vatTuListState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .smartphoneVerticalDrag(vatTuListState)
                ) {
                    items(filtered, key = { it.idVtu }) { vt ->
                        VatTuRow(
                            vt = vt,
                            isDesktop = windowInfo.isDesktop,
                            canNhapKho = canNhapKho,
                            canSuaKho = canSuaKho,
                            onNhap = { khoAction = LoaiPhieuKho.NHAP to vt },
                            onXuat = { khoAction = LoaiPhieuKho.XUAT_HUY to vt },
                            onKiemKe = { khoAction = LoaiPhieuKho.KIEM_KE to vt },
                            onLichSu = {
                                phieuVatTuId = vt.idVtu
                                filterLoaiPhieu = null
                                tab = 1
                            },
                            onSua = { if (canSuaKho) vatTuSua = vt },
                            onXoa = { if (canSuaKho) vatTuXoa = vt }
                        )
                    }
                }
            }
        } else {
            val tenVtLoc = phieuVatTuId?.let { id -> vatTuList.firstOrNull { it.idVtu == id }?.tenVtu }
            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterPill("Tất cả", filterLoaiPhieu == null) { filterLoaiPhieu = null }
                LoaiPhieuKho.entries.forEach { lp ->
                    FilterPill(
                        label = "${lp.icon} ${lp.label}",
                        selected = filterLoaiPhieu == lp,
                        color = Color(lp.colorHex),
                        onClick = { filterLoaiPhieu = if (filterLoaiPhieu == lp) null else lp }
                    )
                }
                if (tenVtLoc != null) {
                    FilterPill(
                        label = "✕ Lọc: $tenVtLoc",
                        selected = true,
                        color = PosColors.Blue,
                        onClick = { phieuVatTuId = null }
                    )
                }
            }

            val phieuFiltered = phieuList.filter {
                (filterLoaiPhieu == null || it.loai == filterLoaiPhieu!!.code) &&
                    (phieuVatTuId == null || it.idVtu == phieuVatTuId)
            }

            if (phieuFiltered.isEmpty()) {
                EmptyStateView(
                    title = "Chưa có phiếu nhập / xuất kho",
                    subtitle = "Khi nhập kho, kiểm kê hoặc bán món có định lượng, lịch sử sẽ tự động ghi nhận tại đây.",
                    emoji = "🧾"
                )
            } else {
                val phieuListState = rememberLazyListState()
                LazyColumn(
                    state = phieuListState,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .smartphoneVerticalDrag(phieuListState)
                ) {
                    items(phieuFiltered, key = { it.idPhieu }) { p ->
                        val allowCancel = p.loaiPhieu.canCancelManually &&
                            ((p.loai == LoaiPhieuKho.NHAP.code && canNhapKho) || (p.loai != LoaiPhieuKho.NHAP.code && canSuaKho))
                        PhieuKhoRow(
                            p = p,
                            onCancel = if (allowCancel) {
                                {
                                    phieuCanHuy = p
                                    lyDoHuyPhieu = ""
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }

    // ================= DIALOGS =================
    if (showThem || vatTuSua != null) {
        DialogThemSuaVatTu(
            vatTu = vatTuSua,
            nhomGoiY = nhomList,
            onDismissRequest = { showThem = false; vatTuSua = null },
            onSaved = { vt ->
                val isEdit = vatTuSua != null
                showThem = false
                vatTuSua = null
                onShowFlash(if (isEdit) "ĐÃ CẬP NHẬT VẬT LIỆU" else "ĐÃ THÊM VẬT LIỆU", vt.tenVtu)
                scope.launch { repository.refreshMenu() }
            }
        )
    }

    khoAction?.let { (mode, vt) ->
        DialogNhapXuatKho(
            mode = mode,
            preSelected = vt,
            vatTuList = vatTuList,
            onDismissRequest = { khoAction = null },
            onDone = { msg ->
                khoAction = null
                onShowFlash(
                    when (mode) {
                        LoaiPhieuKho.XUAT_HUY -> "ĐÃ XUẤT KHO"
                        LoaiPhieuKho.KIEM_KE -> "ĐÃ KIỂM KÊ"
                        else -> "NHẬP KHO THÀNH CÔNG"
                    },
                    msg
                )
                scope.launch { repository.refreshMenu() }
            }
        )
    }

    vatTuXoa?.let { vt ->
        AlertDialog(
            onDismissRequest = { vatTuXoa = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = PosColors.Rose) },
            title = { Text("Xác nhận xóa vật liệu", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    if (vt.soMonDung > 0)
                        "Vật liệu [${vt.tenVtu}] đang dùng trong ${vt.soMonDung} món nên sẽ chuyển sang trạng thái Ngưng sử dụng."
                    else "Bạn có chắc chắn muốn xóa vật liệu [${vt.tenVtu}] khỏi kho?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vatTuXoa = null
                        scope.launch {
                            KhoRepository.deleteVatTu(vt.idVtu)
                                .onSuccess { r ->
                                    onShowFlash(
                                        if (r == "NGUNG") "ĐÃ NGƯNG SỬ DỤNG" else "ĐÃ XÓA VẬT LIỆU",
                                        vt.tenVtu
                                    )
                                }
                                .onFailure { onShowFlash("LỖI", it.message ?: "Không thể xóa vật liệu") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text(if (vt.soMonDung > 0) "Ngưng sử dụng" else "Xóa", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { OutlinedButton(onClick = { vatTuXoa = null }) { Text("Hủy") } }
        )
    }

    phieuCanHuy?.let { p ->
        AlertDialog(
            onDismissRequest = { if (!dangHuyPhieu) phieuCanHuy = null },
            icon = { Icon(Icons.Default.Undo, contentDescription = null, tint = PosColors.Rose) },
            title = { Text("Hủy phiếu kho #${p.idPhieu}?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Hệ thống sẽ hoàn tác ${formatSo(kotlin.math.abs(p.soLuong))} ${p.dviTinh} của [${p.tenVtu}] và tính lại đơn giá vốn bình quân.",
                        fontSize = 13.sp
                    )
                    OutlinedTextField(
                        value = lyDoHuyPhieu,
                        onValueChange = { lyDoHuyPhieu = it },
                        label = { Text("Lý do hủy phiếu (tùy chọn)") },
                        placeholder = { Text("VD: Nhập nhầm số lượng / đơn giá") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !dangHuyPhieu,
                    onClick = {
                        dangHuyPhieu = true
                        scope.launch {
                            KhoRepository.huyPhieuKho(p.idPhieu, lyDoHuyPhieu)
                                .onSuccess { msg ->
                                    dangHuyPhieu = false
                                    phieuCanHuy = null
                                    onShowFlash("ĐÃ HỦY PHIẾU KHO", msg)
                                    repository.refreshMenu()
                                }
                                .onFailure { err ->
                                    dangHuyPhieu = false
                                    phieuCanHuy = null
                                    onShowFlash("KHÔNG THỂ HỦY PHIẾU", err.message ?: "Lỗi hoàn tác phiếu kho")
                                }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text(if (dangHuyPhieu) "Đang hủy..." else "Xác nhận hủy phiếu", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                OutlinedButton(enabled = !dangHuyPhieu, onClick = { phieuCanHuy = null }) { Text("Đóng") }
            }
        )
    }
}

@Composable
private fun VatTuRow(
    vt: D_VATTU,
    isDesktop: Boolean,
    canNhapKho: Boolean,
    canSuaKho: Boolean,
    onNhap: () -> Unit,
    onXuat: () -> Unit,
    onKiemKe: () -> Unit,
    onLichSu: () -> Unit,
    onSua: () -> Unit,
    onXoa: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val tonColor = when {
        vt.hetHang -> PosColors.Rose
        vt.sapHet -> PosColors.Amber
        else -> PosColors.Emerald
    }

    PosCard(
        onClick = { if (canSuaKho) onSua() else onLichSu() },
        containerColor = if (vt.dangDung) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        borderColor = if (vt.dangDung && (vt.hetHang || vt.sapHet)) tonColor.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (vt.hinhAnh.isNotBlank()) {
                com.kitsoft.quanlysan.ui.components.PosEntityThumbnail(
                    imagePath = vt.hinhAnh,
                    fallbackEmoji = if (!vt.dangDung) "🚫" else "📦",
                    size = 44.dp,
                    cornerRadius = 12.dp
                )
            } else {
                EntityAvatar(
                    name = vt.tenVtu,
                    seed = vt.idVtu,
                    size = 44.dp,
                    emoji = if (!vt.dangDung) "🚫" else null,
                    shapeRadius = 12.dp
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // QUY TẮC 1: TÊN VẬT LIỆU HIỂN THỊ TO ĐẬM RÕ RÀNG
                EntityNameText(
                    text = vt.tenVtu,
                    maxLines = 2,
                    color = if (vt.dangDung) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted
                )

                Row(
                    modifier = Modifier.smartphoneHorizontalScroll(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (vt.tenNhom.isNotBlank()) StatusPill(vt.tenNhom, MaterialTheme.colorScheme.primary)
                    if (vt.soMonDung > 0) StatusPill("🧪 ${vt.soMonDung} món", PosColors.Blue)
                    if (vt.maVtu.isNotBlank()) Text("#${vt.maVtu}", fontSize = 11.sp, color = PosColors.TextMuted)
                    if (vt.tenNcc.isNotBlank()) Text("• ${vt.tenNcc}", fontSize = 11.sp, color = PosColors.TextMuted)
                    if (!vt.dangDung) StatusPill("Ngưng dùng", PosColors.Slate)
                }
            }

            Spacer(Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                StatusPill(
                    text = if (vt.hetHang) "Hết (${formatSo(vt.slTon)} ${vt.dviTinh})"
                    else "${if (vt.sapHet) "⚠️ " else ""}${formatSo(vt.slTon)} ${vt.dviTinh}",
                    color = tonColor,
                    filled = vt.hetHang,
                    fontSize = 12f
                )
                Text(
                    text = "${formatDonGiaVt(vt.donGia)} / ${vt.dviTinh}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PosColors.TextSecondary
                )
            }

            Spacer(Modifier.width(6.dp))

            if (isDesktop) {
                if (canNhapKho) {
                    OutlinedButton(
                        onClick = onNhap,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("+ Nhập", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark)
                    }
                    Spacer(Modifier.width(4.dp))
                }
                if (canSuaKho) {
                    OutlinedButton(
                        onClick = onXuat,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("- Xuất", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                    }
                    Spacer(Modifier.width(4.dp))
                    OutlinedButton(
                        onClick = onKiemKe,
                        shape = RoundedCornerShape(9.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Kiểm kê", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = PosColors.TextSecondary)
                    }
                }
            } else if (canNhapKho) {
                IconButton(onClick = onNhap, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.MoveToInbox, contentDescription = "Nhập kho", tint = PosColors.Emerald)
                }
            }

            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Thêm thao tác", tint = PosColors.TextSecondary)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (canNhapKho) {
                        DropdownMenuItem(text = { Text("📥 Nhập kho thêm hàng") }, onClick = { menuOpen = false; onNhap() })
                    }
                    if (canSuaKho) {
                        DropdownMenuItem(text = { Text("📤 Xuất kho (hư hỏng / nội bộ)") }, onClick = { menuOpen = false; onXuat() })
                        DropdownMenuItem(text = { Text("📋 Kiểm kê tồn thực tế") }, onClick = { menuOpen = false; onKiemKe() })
                    }
                    DropdownMenuItem(text = { Text("🧾 Xem lịch sử nhập / xuất") }, onClick = { menuOpen = false; onLichSu() })
                    if (canSuaKho) {
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("✏️ Sửa thông tin vật liệu") }, onClick = { menuOpen = false; onSua() })
                        DropdownMenuItem(
                            text = { Text("❌ Xóa / Ngưng sử dụng", color = PosColors.Rose) },
                            onClick = { menuOpen = false; onXoa() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhieuKhoRow(
    p: D_PHIEU_KHO,
    onCancel: (() -> Unit)? = null
) {
    val lp = p.loaiPhieu
    val color = Color(lp.colorHex)
    PosCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(color.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(lp.icon, fontSize = 18.sp)
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    EntityNameText(
                        text = p.tenVtu,
                        compact = true,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    StatusPill(lp.label, color, fontSize = 10.5f)
                }
                Text(
                    text = listOfNotNull(
                        p.ngay,
                        p.soChungTu.takeIf { it.isNotBlank() },
                        p.ghiChu.takeIf { it.isNotBlank() },
                        p.nguoiTao.takeIf { it.isNotBlank() }?.let { "👤 $it" }
                    ).joinToString(" • "),
                    fontSize = 11.5.sp,
                    color = PosColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = (if (p.soLuong > 0) "+" else "") + formatSo(p.soLuong) + " " + p.dviTinh,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    color = if (p.soLuong >= 0) PosColors.EmeraldDark else PosColors.Rose
                )
                Text(
                    text = "Tồn sau: ${formatSo(p.tonSau)} • ${formatTien(p.thanhTien.toDouble())}",
                    fontSize = 11.sp,
                    color = PosColors.TextMuted
                )
                if (onCancel != null) {
                    TextButton(
                        onClick = onCancel,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.height(24.dp)
                    ) {
                        Text("↩️ Hủy phiếu", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose)
                    }
                }
            }
        }
    }
}
