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
 * Màn hình Quản lý Kho Vật Liệu BanLe POS:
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
    val xntRows by KhoRepository.shopXntRows.collectAsState()
    val dlSummary by KhoRepository.dinhLuongSummary.collectAsState()
    val menuList by repository.menuList.collectAsState()
    val showDirectTab = com.kitsoft.quanlysan.config.OperatingMode.demTon

    var tab by remember { mutableStateOf(0) } // 0: Nguyên liệu, 1: Món bán sẵn (1-1), 2: Phiếu kho
    var search by remember { mutableStateOf("") }
    var filterTrangThai by remember { mutableStateOf(0) } // 0 tất cả, 1 sắp hết, 2 hết hàng, 3 ngưng
    var filterNhom by remember { mutableStateOf<String?>(null) }
    var filterDirectStatus by remember { mutableStateOf(0) } // 0 tất cả, 1 sắp hết, 2 hết hàng
    var filterDirectNhom by remember { mutableStateOf<String?>(null) }
    var showNhomDropdown by remember { mutableStateOf(false) }
    var showDirectNhomDropdown by remember { mutableStateOf(false) }
    var filterLoaiPhieu by remember { mutableStateOf<LoaiPhieuKho?>(null) }
    var filterPhieuScope by remember { mutableStateOf(0) } // 0 tất cả, 1 NVL, 2 món bán sẵn
    var phieuVatTuId by remember { mutableStateOf<Long?>(null) }
    var phieuFoodId by remember { mutableStateOf<Long?>(null) }

    var showThem by remember { mutableStateOf(false) }
    var vatTuSua by remember { mutableStateOf<D_VATTU?>(null) }
    var vatTuXoa by remember { mutableStateOf<D_VATTU?>(null) }
    var khoAction by remember { mutableStateOf<Pair<LoaiPhieuKho, D_VATTU?>?>(null) }
    var showDirectNhapDialog by remember { mutableStateOf(false) }
    var directNhapTargetMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var directDieuChinhTarget by remember { mutableStateOf<Pair<D_FOOD_MON?, LoaiPhieuKho>?>(null) }
    var showThemMonBanSan by remember { mutableStateOf(false) }
    var phieuCanHuy by remember { mutableStateOf<D_PHIEU_KHO?>(null) }
    var lyDoHuyPhieu by remember { mutableStateOf("") }
    var dangHuyPhieu by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { KhoRepository.refreshAll() }

    val menuById = remember(menuList) { menuList.associateBy { it.idFood } }
    val foodIdsWithPhieu = remember(phieuList) {
        phieuList.filter { it.idFood > 0L }.map { it.idFood }.toSet()
    }
    val directResaleRows = remember(xntRows, dlSummary, menuById, foodIdsWithPhieu, showDirectTab) {
        if (!showDirectTab) emptyList()
        else xntRows.filter { r ->
            val mon = menuById[r.idFood]
            val hasRecipe = (dlSummary[r.idFood]?.soThanhPhan ?: 0) > 0
            !hasRecipe && mon?.isTinhGio != true && (
                r.quanLyTon == D_FOOD_MON.QUAN_LY_TON_MUA_BAN_TRUC_TIEP ||
                    (r.quanLyTon != 0 && (r.tonCuoiKy != 0.0 || r.idFood in foodIdsWithPhieu))
                )
        }
    }
    val eligibleDirectMenu = remember(directResaleRows, menuById) {
        directResaleRows.mapNotNull { menuById[it.idFood] }
    }
    val directNhomList = remember(directResaleRows) {
        directResaleRows.map { it.loai.trim() }.filter { it.isNotBlank() }.distinct().sorted()
    }
    val directNhomCounts = remember(directResaleRows) {
        directResaleRows.map { it.loai.trim() }.filter { it.isNotBlank() }.groupingBy { it }.eachCount()
    }
    LaunchedEffect(directNhomList) {
        if (filterDirectNhom != null && filterDirectNhom !in directNhomList) {
            filterDirectNhom = null
        }
    }
    val directFiltered = remember(directResaleRows, search, filterDirectStatus, filterDirectNhom) {
        directResaleRows.filter { r ->
            val okSearch = search.isBlank() ||
                r.tenFood.containsVietnamese(search) ||
                r.maFood.containsVietnamese(search) ||
                r.loai.containsVietnamese(search) ||
                r.tenNcc.containsVietnamese(search)
            val okStatus = when (filterDirectStatus) {
                1 -> r.sapHet
                2 -> r.hetHang
                else -> true
            }
            val okNhom = filterDirectNhom == null || r.loai.trim() == filterDirectNhom
            okSearch && okStatus && okNhom
        }
    }
    val directSapHetCount = directResaleRows.count { it.sapHet }
    val directHetCount = directResaleRows.count { it.hetHang }
    val directGiaTriTon = directResaleRows.sumOf { it.giaTriTonCuoi.toDouble() }

    val dangDung = vatTuList.filter { it.dangDung }
    val countSapHet = dangDung.count { it.sapHet }
    val countHet = dangDung.count { it.hetHang }
    val giaTriTon = dangDung.sumOf { it.giaTriTon }
    val totalSkuCount = dangDung.size + directResaleRows.size
    val totalSapHet = countSapHet + directSapHetCount
    val totalHet = countHet + directHetCount
    val totalGiaTriTon = giaTriTon + directGiaTriTon
    val nhomList = remember(vatTuList) { vatTuList.map { it.tenNhom }.filter { it.isNotBlank() }.distinct().sorted() }
    val nhomCounts = remember(vatTuList) {
        vatTuList.filter { it.tenNhom.isNotBlank() }.groupingBy { it.tenNhom }.eachCount()
    }
    LaunchedEffect(nhomList) {
        if (filterNhom != null && filterNhom !in nhomList) {
            filterNhom = null
        }
    }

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
            .padding(horizontal = windowInfo.screenPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Dải Card tổng quan (KPI) nhỏ gọn trên 1 hàng duy nhất theo quy chuẩn Bán Lẹ
        if (windowInfo.isCompactScreen) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricCard(
                    title = "Đang dùng",
                    value = "$totalSkuCount mã",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Inventory2,
                    onClick = { filterTrangThai = 0; tab = 0 },
                    modifier = Modifier.width(136.dp)
                )
                KpiMetricCard(
                    title = "Giá trị tồn",
                    value = formatTien(totalGiaTriTon),
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier.width(158.dp)
                )
                KpiMetricCard(
                    title = "Sắp hết",
                    value = "$totalSapHet mã",
                    accentColor = PosColors.Amber,
                    icon = Icons.Default.WarningAmber,
                    onClick = { filterTrangThai = 1; tab = 0 },
                    modifier = Modifier.width(128.dp)
                )
                KpiMetricCard(
                    title = "Hết hàng",
                    value = "$totalHet mã",
                    accentColor = PosColors.Rose,
                    icon = Icons.Default.ErrorOutline,
                    onClick = { filterTrangThai = 2; tab = 0 },
                    modifier = Modifier.width(128.dp)
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiMetricCard(
                    title = if (directResaleRows.isNotEmpty()) "Tổng mã tồn (${dangDung.size} NVL • ${directResaleRows.size} bán sẵn)" else "Đang dùng",
                    value = "$totalSkuCount mặt hàng",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Inventory2,
                    onClick = { filterTrangThai = 0; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Sắp hết hàng",
                    value = "$totalSapHet mặt hàng",
                    accentColor = PosColors.Amber,
                    icon = Icons.Default.WarningAmber,
                    onClick = { filterTrangThai = 1; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Đã hết hàng",
                    value = "$totalHet mặt hàng",
                    accentColor = PosColors.Rose,
                    icon = Icons.Default.ErrorOutline,
                    onClick = { filterTrangThai = 2; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tổng giá trị tồn",
                    value = formatTien(totalGiaTriTon),
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.AccountBalanceWallet,
                    modifier = Modifier.weight(1.2f)
                )
            }
        }

        // 2. Thanh công cụ trắng nổi thống nhất 38dp chuẩn Demo Mới: Tìm kiếm CÙNG HÀNG với Nhập kho (Navy) & Thêm mới (Crimson)
        PosCard(elevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PosSearchField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = when (tab) {
                        0 -> "Tìm mã NL, tên nguyên liệu..."
                        1 -> "Tìm món bán sẵn, mã hàng, nhóm..."
                        else -> "Tìm phiếu theo vật liệu, món, mã phiếu..."
                    },
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )

                if (canNhapKho) {
                    Button(
                        onClick = {
                            if (tab == 1) {
                                directNhapTargetMon = null
                                showDirectNhapDialog = true
                            } else {
                                khoAction = LoaiPhieuKho.NHAP to null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Navy, contentColor = Color.White),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = if (windowInfo.isCompactScreen) 9.dp else 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (windowInfo.isCompactScreen) "Nhập" else if (tab == 1) "Nhập hàng" else "Nhập kho",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                if (canSuaKho) {
                    OutlinedButton(
                        onClick = {
                            if (tab == 1) {
                                directDieuChinhTarget = null to LoaiPhieuKho.XUAT_HUY
                            } else {
                                khoAction = LoaiPhieuKho.XUAT_HUY to null
                            }
                        },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
                        contentPadding = PaddingValues(horizontal = if (windowInfo.isCompactScreen) 9.dp else 11.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Outbox, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (windowInfo.isCompactScreen) "Xuất" else "Xuất kho",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Button(
                        onClick = {
                            if (tab == 1) showThemMonBanSan = true else showThem = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Crimson, contentColor = Color.White),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = if (windowInfo.isCompactScreen) 9.dp else 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (windowInfo.isCompactScreen) "Thêm" else "Thêm mới",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 3. Dải Chuyển Tab + Bộ lọc nhanh gọn trên 1 hàng cuộn ngang
        val tenVtLoc = phieuVatTuId?.let { id -> vatTuList.firstOrNull { it.idVtu == id }?.tenVtu }
        val tenMonLoc = phieuFoodId?.let { id -> menuById[id]?.tenFood ?: "Món #$id" }
        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Row(modifier = Modifier.padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    val tabItems = buildList {
                        add(0 to "📋 Nguyên liệu (${vatTuList.size})")
                        if (showDirectTab) add(1 to "📦 Món bán sẵn (${directResaleRows.size})")
                        add(2 to "🧾 Phiếu kho (${phieuList.size})")
                    }
                    tabItems.forEach { (tabId, label) ->
                        val sel = tab == tabId
                        Surface(
                            onClick = { tab = tabId },
                            shape = RoundedCornerShape(7.dp),
                            color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else PosColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            VerticalDivider(modifier = Modifier.height(18.dp))

            if (tab == 0) {
                FilterPill("Tất cả", filterTrangThai == 0) { filterTrangThai = 0 }
                FilterPill("⚠️ Sắp hết ($countSapHet)", filterTrangThai == 1, PosColors.Amber) { filterTrangThai = 1 }
                FilterPill("⛔ Hết ($countHet)", filterTrangThai == 2, PosColors.Rose) { filterTrangThai = 2 }
                FilterPill("Ngưng", filterTrangThai == 3, PosColors.Slate) { filterTrangThai = 3 }

                if (nhomList.isNotEmpty()) {
                    VerticalDivider(modifier = Modifier.height(18.dp))
                    val hasNhomFilter = filterNhom != null
                    Box {
                        Surface(
                            onClick = { showNhomDropdown = true },
                            shape = RoundedCornerShape(18.dp),
                            color = if (hasNhomFilter) PosColors.Blue.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (hasNhomFilter) PosColors.Blue.copy(alpha = 0.50f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(
                                    start = 10.dp,
                                    end = 6.dp,
                                    top = 5.dp,
                                    bottom = 5.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (hasNhomFilter) {
                                        "📁 $filterNhom (${nhomCounts[filterNhom] ?: 0})"
                                    } else {
                                        "📁 Nhóm: Tất cả"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = if (hasNhomFilter) FontWeight.Bold else FontWeight.Medium,
                                    color = if (hasNhomFilter) PosColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                                if (hasNhomFilter) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Bỏ lọc nhóm",
                                        tint = PosColors.Blue,
                                        modifier = Modifier
                                            .size(15.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { filterNhom = null }
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Chọn nhóm vật liệu",
                                        tint = PosColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        DropdownMenu(
                            expanded = showNhomDropdown,
                            onDismissRequest = { showNhomDropdown = false },
                            modifier = Modifier.widthIn(min = 200.dp, max = 280.dp)
                        ) {
                            val isAllSelected = filterNhom == null
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Tất cả nhóm",
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isAllSelected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${vatTuList.size}",
                                            fontSize = 11.5.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (isAllSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = PosColors.Blue,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    filterNhom = null
                                    showNhomDropdown = false
                                },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp))
                            nhomList.forEach { n ->
                                val selected = filterNhom == n
                                val count = nhomCounts[n] ?: 0
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "📁 $n",
                                                fontSize = 12.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "$count",
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            if (selected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = null,
                                                    tint = PosColors.Blue,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    },
                                    onClick = {
                                        filterNhom = n
                                        showNhomDropdown = false
                                    },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            } else if (tab == 1) {
                FilterPill("Tất cả", filterDirectStatus == 0) { filterDirectStatus = 0 }
                FilterPill("⚠️ Sắp hết ($directSapHetCount)", filterDirectStatus == 1, PosColors.Amber) { filterDirectStatus = 1 }
                FilterPill("⛔ Hết ($directHetCount)", filterDirectStatus == 2, PosColors.Rose) { filterDirectStatus = 2 }

                if (directNhomList.isNotEmpty()) {
                    VerticalDivider(modifier = Modifier.height(18.dp))
                    val hasDirectNhom = filterDirectNhom != null
                    Box {
                        Surface(
                            onClick = { showDirectNhomDropdown = true },
                            shape = RoundedCornerShape(18.dp),
                            color = if (hasDirectNhom) PosColors.Blue.copy(alpha = 0.13f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (hasDirectNhom) PosColors.Blue.copy(alpha = 0.50f) else MaterialTheme.colorScheme.outlineVariant
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (hasDirectNhom) "📁 $filterDirectNhom (${directNhomCounts[filterDirectNhom] ?: 0})" else "📁 Nhóm: Tất cả",
                                    fontSize = 12.sp,
                                    fontWeight = if (hasDirectNhom) FontWeight.Bold else FontWeight.Medium,
                                    color = if (hasDirectNhom) PosColors.Blue else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 180.dp)
                                )
                                if (hasDirectNhom) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Bỏ lọc nhóm",
                                        tint = PosColors.Blue,
                                        modifier = Modifier.size(15.dp).clip(RoundedCornerShape(8.dp)).clickable { filterDirectNhom = null }
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.ArrowDropDown,
                                        contentDescription = "Chọn nhóm món bán sẵn",
                                        tint = PosColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                        DropdownMenu(
                            expanded = showDirectNhomDropdown,
                            onDismissRequest = { showDirectNhomDropdown = false },
                            modifier = Modifier.widthIn(min = 200.dp, max = 280.dp)
                        ) {
                            val isAllSelected = filterDirectNhom == null
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = "Tất cả nhóm",
                                            fontSize = 12.5.sp,
                                            fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isAllSelected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text("${directResaleRows.size}", fontSize = 11.5.sp, color = PosColors.TextMuted)
                                        if (isAllSelected) Icon(Icons.Default.Check, contentDescription = null, tint = PosColors.Blue, modifier = Modifier.size(16.dp))
                                    }
                                },
                                onClick = { filterDirectNhom = null; showDirectNhomDropdown = false },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                            )
                            HorizontalDivider(modifier = Modifier.padding(vertical = 3.dp))
                            directNhomList.forEach { n ->
                                val selected = filterDirectNhom == n
                                DropdownMenuItem(
                                    text = {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = "📁 $n",
                                                fontSize = 12.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (selected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text("${directNhomCounts[n] ?: 0}", fontSize = 11.5.sp, color = PosColors.TextMuted)
                                            if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = PosColors.Blue, modifier = Modifier.size(16.dp))
                                        }
                                    },
                                    onClick = { filterDirectNhom = n; showDirectNhomDropdown = false },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            } else {
                if (showDirectTab) {
                    FilterPill("Tất cả", filterPhieuScope == 0) { filterPhieuScope = 0 }
                    FilterPill("📋 NVL", filterPhieuScope == 1, PosColors.Blue) { filterPhieuScope = 1 }
                    FilterPill("📦 Bán sẵn", filterPhieuScope == 2, PosColors.EmeraldDark) { filterPhieuScope = 2 }
                    VerticalDivider(modifier = Modifier.height(18.dp))
                }
                FilterPill("Tất cả loại", filterLoaiPhieu == null) { filterLoaiPhieu = null }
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
                        label = "✕ $tenVtLoc",
                        selected = true,
                        color = PosColors.Blue,
                        onClick = { phieuVatTuId = null }
                    )
                }
                if (tenMonLoc != null) {
                    FilterPill(
                        label = "✕ $tenMonLoc",
                        selected = true,
                        color = PosColors.EmeraldDark,
                        onClick = { phieuFoodId = null }
                    )
                }
            }
        }

        // 4. Bảng dữ liệu quản lý gọn (PosDataTableCard)
        if (tab == 0) {
            if (filtered.isEmpty()) {
                if (canSuaKho) {
                    EmptyStateView(
                        title = if (search.isBlank()) "Chưa có vật liệu phù hợp" else "Không tìm thấy \"$search\"",
                        subtitle = "",
                        emoji = "📦",
                        actionLabel = "+ Thêm vật liệu mới",
                        onActionClick = { showThem = true }
                    )
                } else {
                    EmptyStateView(
                        title = if (search.isBlank()) "Chưa có vật liệu phù hợp" else "Không tìm thấy \"$search\"",
                        subtitle = "",
                        emoji = "📦"
                    )
                }
            } else {
                val vatTuListState = rememberLazyListState()
                val isCompact = windowInfo.isCompactScreen
                PosDataTableCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerContent = {
                        if (isCompact) {
                            PosTableHeaderCell("Vật liệu / Nhóm", Modifier.weight(1.45f))
                            PosTableHeaderCell("Giá vốn", Modifier.weight(0.75f), TextAlign.End)
                            PosTableHeaderCell("Tồn kho", Modifier.weight(0.85f), TextAlign.End)
                            PosTableHeaderCell("", Modifier.width(64.dp), TextAlign.End)
                        } else {
                            PosTableHeaderCell("#", Modifier.width(32.dp))
                            PosTableHeaderCell("Mã", Modifier.width(74.dp))
                            PosTableHeaderCell("Tên vật liệu", Modifier.weight(1.45f))
                            PosTableHeaderCell("Nhóm / NCC", Modifier.weight(1.05f))
                            PosTableHeaderCell("ĐVT", Modifier.width(52.dp))
                            PosTableHeaderCell("Giá vốn", Modifier.width(92.dp), TextAlign.End)
                            PosTableHeaderCell("ĐL món", Modifier.width(68.dp), TextAlign.Center)
                            PosTableHeaderCell("Tồn hiện tại", Modifier.width(102.dp), TextAlign.End)
                            PosTableHeaderCell("Giá trị tồn", Modifier.width(106.dp), TextAlign.End)
                            PosTableHeaderCell("Thao tác", Modifier.width(172.dp), TextAlign.End)
                        }
                    }
                ) {
                    LazyColumn(
                        state = vatTuListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .smartphoneVerticalDrag(vatTuListState)
                    ) {
                        items(filtered.size, key = { filtered[it].idVtu }) { idx ->
                            val vt = filtered[idx]
                            VatTuTableRow(
                                index = idx + 1,
                                vt = vt,
                                isCompact = isCompact,
                                canNhapKho = canNhapKho,
                                canSuaKho = canSuaKho,
                                onNhap = { khoAction = LoaiPhieuKho.NHAP to vt },
                                onXuat = { khoAction = LoaiPhieuKho.XUAT_HUY to vt },
                                onKiemKe = { khoAction = LoaiPhieuKho.KIEM_KE to vt },
                                onLichSu = {
                                    phieuVatTuId = vt.idVtu
                                    phieuFoodId = null
                                    filterPhieuScope = 1
                                    filterLoaiPhieu = null
                                    tab = 2
                                },
                                onSua = { if (canSuaKho) vatTuSua = vt },
                                onXoa = { if (canSuaKho) vatTuXoa = vt }
                            )
                            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        } else if (tab == 1) {
            if (directFiltered.isEmpty()) {
                EmptyStateView(
                    title = if (search.isBlank()) "Chưa có món bán sẵn (trừ 1-1)" else "Không tìm thấy \"$search\"",
                    subtitle = "Vào Thực đơn → chọn món mua về bán luôn (bánh bao, bánh tráng bịch, nước đóng chai...) → bật 'Mua bán luôn (1-1)'.",
                    emoji = "📦",
                    actionLabel = if (canSuaKho) "+ Thêm món bán sẵn" else null,
                    onActionClick = if (canSuaKho) ({ showThemMonBanSan = true }) else null
                )
            } else {
                val directListState = rememberLazyListState()
                val isCompact = windowInfo.isCompactScreen
                PosDataTableCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerContent = {
                        if (isCompact) {
                            PosTableHeaderCell("Món bán sẵn / Nhóm", Modifier.weight(1.45f))
                            PosTableHeaderCell("Giá vốn", Modifier.weight(0.75f), TextAlign.End)
                            PosTableHeaderCell("Tồn kho", Modifier.weight(0.85f), TextAlign.End)
                            PosTableHeaderCell("", Modifier.width(64.dp), TextAlign.End)
                        } else {
                            PosTableHeaderCell("#", Modifier.width(32.dp))
                            PosTableHeaderCell("Mã", Modifier.width(74.dp))
                            PosTableHeaderCell("Tên món bán sẵn", Modifier.weight(1.45f))
                            PosTableHeaderCell("Nhóm / NCC", Modifier.weight(1.05f))
                            PosTableHeaderCell("ĐVT", Modifier.width(56.dp))
                            PosTableHeaderCell("Giá vốn", Modifier.width(92.dp), TextAlign.End)
                            PosTableHeaderCell("Giá bán", Modifier.width(92.dp), TextAlign.End)
                            PosTableHeaderCell("Tồn hiện tại", Modifier.width(102.dp), TextAlign.End)
                            PosTableHeaderCell("Giá trị tồn", Modifier.width(106.dp), TextAlign.End)
                            PosTableHeaderCell("Thao tác", Modifier.width(172.dp), TextAlign.End)
                        }
                    }
                ) {
                    LazyColumn(
                        state = directListState,
                        modifier = Modifier.fillMaxSize().smartphoneVerticalDrag(directListState)
                    ) {
                        items(directFiltered.size, key = { directFiltered[it].idFood }) { idx ->
                            val row = directFiltered[idx]
                            val monObj = menuById[row.idFood]
                            MonBanSanTableRow(
                                index = idx + 1,
                                row = row,
                                isCompact = isCompact,
                                canNhapKho = canNhapKho,
                                canSuaKho = canSuaKho,
                                onNhap = {
                                    directNhapTargetMon = monObj
                                    showDirectNhapDialog = true
                                },
                                onXuat = {
                                    if (monObj != null) directDieuChinhTarget = monObj to LoaiPhieuKho.XUAT_HUY
                                },
                                onKiemKe = {
                                    if (monObj != null) directDieuChinhTarget = monObj to LoaiPhieuKho.KIEM_KE
                                },
                                onLichSu = {
                                    phieuFoodId = row.idFood
                                    phieuVatTuId = null
                                    filterPhieuScope = 2
                                    filterLoaiPhieu = null
                                    tab = 2
                                }
                            )
                            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        } else {
            val phieuFiltered = remember(phieuList, filterLoaiPhieu, filterPhieuScope, phieuVatTuId, phieuFoodId, search) {
                phieuList.filter { p ->
                    val okScope = when (filterPhieuScope) {
                        1 -> p.idVtu > 0L
                        2 -> p.idFood > 0L
                        else -> true
                    }
                    val okLoai = filterLoaiPhieu == null || p.loai == filterLoaiPhieu!!.code
                    val okVt = phieuVatTuId == null || p.idVtu == phieuVatTuId
                    val okFood = phieuFoodId == null || p.idFood == phieuFoodId
                    val okSearch = search.isBlank() ||
                        p.tenVtu.containsVietnamese(search) ||
                        p.soChungTu.containsVietnamese(search) ||
                        p.ghiChu.containsVietnamese(search) ||
                        p.nguoiTao.containsVietnamese(search)
                    okScope && okLoai && okVt && okFood && okSearch
                }
            }

            if (phieuFiltered.isEmpty()) {
                EmptyStateView(
                    title = "Chưa có phiếu nhập / xuất kho",
                    subtitle = "",
                    emoji = "🧾"
                )
            } else {
                val phieuListState = rememberLazyListState()
                val isCompact = windowInfo.isCompactScreen
                PosDataTableCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerContent = {
                        if (isCompact) {
                            PosTableHeaderCell("Vật liệu / Thời gian", Modifier.weight(1.4f))
                            PosTableHeaderCell("Loại", Modifier.width(68.dp), TextAlign.Center)
                            PosTableHeaderCell("SL / Tồn", Modifier.weight(0.9f), TextAlign.End)
                            PosTableHeaderCell("", Modifier.width(42.dp), TextAlign.End)
                        } else {
                            PosTableHeaderCell("#", Modifier.width(32.dp))
                            PosTableHeaderCell("Thời gian", Modifier.width(126.dp))
                            PosTableHeaderCell("Loại phiếu", Modifier.width(110.dp))
                            PosTableHeaderCell("Vật liệu", Modifier.weight(1.3f))
                            PosTableHeaderCell("Biến động", Modifier.width(96.dp), TextAlign.End)
                            PosTableHeaderCell("Tồn sau", Modifier.width(86.dp), TextAlign.End)
                            PosTableHeaderCell("Thành tiền", Modifier.width(102.dp), TextAlign.End)
                            PosTableHeaderCell("Chứng từ / Ghi chú", Modifier.weight(1.1f))
                            PosTableHeaderCell("", Modifier.width(56.dp), TextAlign.End)
                        }
                    }
                ) {
                    LazyColumn(
                        state = phieuListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .smartphoneVerticalDrag(phieuListState)
                    ) {
                        items(phieuFiltered.size, key = { phieuFiltered[it].idPhieu }) { idx ->
                            val p = phieuFiltered[idx]
                            val allowCancel = p.loaiPhieu.canCancelManually &&
                                ((p.loai == LoaiPhieuKho.NHAP.code && canNhapKho) || (p.loai != LoaiPhieuKho.NHAP.code && canSuaKho))
                            PhieuKhoTableRow(
                                index = idx + 1,
                                p = p,
                                isCompact = isCompact,
                                onCancel = if (allowCancel) {
                                    {
                                        phieuCanHuy = p
                                        lyDoHuyPhieu = ""
                                    }
                                } else null
                            )
                            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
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

    if (showDirectNhapDialog) {
        DialogPhieuNhapShop(
            menuList = eligibleDirectMenu,
            preselectedMon = directNhapTargetMon,
            onDismiss = { showDirectNhapDialog = false },
            onSuccess = { msg ->
                showDirectNhapDialog = false
                onShowFlash("NHẬP HÀNG BÁN SẴN", msg)
                scope.launch {
                    KhoRepository.refreshAll()
                    repository.refreshMenu()
                }
            }
        )
    }

    directDieuChinhTarget?.let { (monObj, loai) ->
        DialogDieuChinhHangShop(
            mon = monObj,
            loai = loai,
            menuList = eligibleDirectMenu,
            onDismiss = { directDieuChinhTarget = null },
            onSuccess = { msg ->
                directDieuChinhTarget = null
                onShowFlash("ĐÃ CẬP NHẬT TỒN KHO", msg)
                scope.launch {
                    KhoRepository.refreshAll()
                    repository.refreshMenu()
                }
            }
        )
    }

    if (showThemMonBanSan) {
        DialogThemMonDichVu(
            repository = repository,
            onDismissRequest = { showThemMonBanSan = false },
            onMonCreated = { tenMon ->
                showThemMonBanSan = false
                onShowFlash("ĐÃ THÊM MÓN", "Đã thêm '$tenMon' — nhớ chọn chế độ 'Mua bán luôn (1-1)' nếu trừ tồn trực tiếp.")
                scope.launch {
                    KhoRepository.refreshAll()
                    repository.refreshMenu()
                }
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
private fun VatTuTableRow(
    index: Int,
    vt: D_VATTU,
    isCompact: Boolean,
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
        !vt.dangDung -> PosColors.TextMuted
        vt.hetHang -> PosColors.Rose
        vt.sapHet -> PosColors.Amber
        else -> PosColors.EmeraldDark
    }
    val rowBg = when {
        !vt.dangDung -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        index % 2 == 0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
        else -> Color.Transparent
    }
    val tonDisplay = when {
        vt.hetHang -> "Hết (${formatSo(vt.slTon)})"
        vt.sapHet -> "⚠️ ${formatSo(vt.slTon)}"
        else -> formatSo(vt.slTon)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable { if (canSuaKho) onSua() else onLichSu() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isCompact) {
            Column(modifier = Modifier.weight(1.45f).padding(end = 6.dp)) {
                Text(
                    text = vt.tenVtu,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (vt.dangDung) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    vt.maVtu.takeIf { it.isNotBlank() },
                    vt.tenNhom.takeIf { it.isNotBlank() },
                    if (!vt.dangDung) "Ngưng" else null
                ).joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(sub, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PosTableBodyCell(
                text = formatDonGiaVt(vt.donGia),
                modifier = Modifier.weight(0.75f),
                align = TextAlign.End,
                color = PosColors.TextSecondary
            )
            PosTableBodyCell(
                text = "$tonDisplay ${vt.dviTinh}",
                modifier = Modifier.weight(0.85f),
                align = TextAlign.End,
                bold = true,
                color = tonColor
            )
            Row(
                modifier = Modifier.width(64.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canNhapKho) {
                    IconButton(onClick = onNhap, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Nhập", tint = PosColors.Emerald, modifier = Modifier.size(17.dp))
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Thao tác", tint = PosColors.TextSecondary, modifier = Modifier.size(17.dp))
                    }
                    VatTuActionDropdown(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        canNhapKho = canNhapKho,
                        canSuaKho = canSuaKho,
                        onNhap = onNhap,
                        onXuat = onXuat,
                        onKiemKe = onKiemKe,
                        onLichSu = onLichSu,
                        onSua = onSua,
                        onXoa = onXoa
                    )
                }
            }
        } else {
            PosTableBodyCell("$index", Modifier.width(32.dp), color = PosColors.TextMuted)
            PosTableBodyCell(vt.maVtu.ifBlank { "—" }, Modifier.width(74.dp), color = PosColors.TextSecondary)
            PosTableBodyCell(
                text = if (vt.dangDung) vt.tenVtu else "${vt.tenVtu} (Ngưng)",
                modifier = Modifier.weight(1.45f),
                bold = true,
                color = if (vt.dangDung) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted
            )
            PosTableBodyCell(
                text = listOfNotNull(vt.tenNhom.takeIf { it.isNotBlank() }, vt.tenNcc.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "—" },
                modifier = Modifier.weight(1.05f),
                color = PosColors.TextSecondary
            )
            PosTableBodyCell(vt.dviTinh, Modifier.width(52.dp))
            PosTableBodyCell(formatDonGiaVt(vt.donGia), Modifier.width(92.dp), TextAlign.End)
            PosTableBodyCell(
                text = if (vt.soMonDung > 0) "${vt.soMonDung} món" else "—",
                modifier = Modifier.width(68.dp),
                align = TextAlign.Center,
                color = if (vt.soMonDung > 0) PosColors.Blue else PosColors.TextMuted
            )
            PosTableBodyCell(
                text = tonDisplay,
                modifier = Modifier.width(102.dp),
                align = TextAlign.End,
                bold = true,
                color = tonColor
            )
            PosTableBodyCell(
                text = formatTien(vt.giaTriTon),
                modifier = Modifier.width(106.dp),
                align = TextAlign.End,
                bold = vt.giaTriTon > 0.0
            )
            Row(
                modifier = Modifier.width(172.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canNhapKho) {
                    Surface(
                        onClick = onNhap,
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Emerald.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, PosColors.Emerald.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "+Nhập",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
                if (canSuaKho) {
                    Surface(
                        onClick = onXuat,
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Rose.copy(alpha = 0.10f),
                        border = BorderStroke(0.8.dp, PosColors.Rose.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "-Xuất",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        onClick = onKiemKe,
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "Kiểm",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Thêm thao tác", tint = PosColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    VatTuActionDropdown(
                        expanded = menuOpen,
                        onDismiss = { menuOpen = false },
                        canNhapKho = canNhapKho,
                        canSuaKho = canSuaKho,
                        showStockActions = false,
                        onNhap = onNhap,
                        onXuat = onXuat,
                        onKiemKe = onKiemKe,
                        onLichSu = onLichSu,
                        onSua = onSua,
                        onXoa = onXoa
                    )
                }
            }
        }
    }
}

@Composable
private fun VatTuActionDropdown(
    expanded: Boolean,
    onDismiss: () -> Unit,
    canNhapKho: Boolean,
    canSuaKho: Boolean,
    showStockActions: Boolean = true,
    onNhap: () -> Unit,
    onXuat: () -> Unit,
    onKiemKe: () -> Unit,
    onLichSu: () -> Unit,
    onSua: () -> Unit,
    onXoa: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (showStockActions && canNhapKho) {
            DropdownMenuItem(text = { Text("📥 Nhập kho thêm hàng") }, onClick = { onDismiss(); onNhap() })
        }
        if (showStockActions && canSuaKho) {
            DropdownMenuItem(text = { Text("📤 Xuất kho (hư hỏng / nội bộ)") }, onClick = { onDismiss(); onXuat() })
            DropdownMenuItem(text = { Text("📋 Kiểm kê tồn thực tế") }, onClick = { onDismiss(); onKiemKe() })
        }
        DropdownMenuItem(text = { Text("🧾 Xem lịch sử nhập / xuất") }, onClick = { onDismiss(); onLichSu() })
        if (canSuaKho) {
            HorizontalDivider()
            DropdownMenuItem(text = { Text("✏️ Sửa thông tin vật liệu") }, onClick = { onDismiss(); onSua() })
            DropdownMenuItem(
                text = { Text("❌ Xóa / Ngưng sử dụng", color = PosColors.Rose) },
                onClick = { onDismiss(); onXoa() }
            )
        }
    }
}

@Composable
private fun PhieuKhoTableRow(
    index: Int,
    p: D_PHIEU_KHO,
    isCompact: Boolean,
    onCancel: (() -> Unit)? = null
) {
    val lp = p.loaiPhieu
    val lpColor = Color(lp.colorHex)
    val qtyText = (if (p.soLuong > 0) "+" else "") + formatSo(p.soLuong) + " " + p.dviTinh
    val qtyColor = if (p.soLuong >= 0) PosColors.EmeraldDark else PosColors.Rose
    val rowBg = if (index % 2 == 0) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f) else Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isCompact) {
            Column(modifier = Modifier.weight(1.4f).padding(end = 6.dp)) {
                Text(p.tenVtu, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(p.ngay, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(modifier = Modifier.width(68.dp), contentAlignment = Alignment.Center) {
                StatusPill(lp.label, lpColor, fontSize = 10f)
            }
            Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.End) {
                Text(qtyText, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = qtyColor, maxLines = 1, softWrap = false)
                Text("Tồn: ${formatSo(p.tonSau)}", fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
            }
            Box(modifier = Modifier.width(42.dp), contentAlignment = Alignment.CenterEnd) {
                if (onCancel != null) {
                    IconButton(onClick = onCancel, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Undo, contentDescription = "Hủy phiếu", tint = PosColors.Rose, modifier = Modifier.size(16.dp))
                    }
                }
            }
        } else {
            PosTableBodyCell("$index", Modifier.width(32.dp), color = PosColors.TextMuted)
            PosTableBodyCell(p.ngay, Modifier.width(126.dp), color = PosColors.TextSecondary)
            Box(modifier = Modifier.width(110.dp).padding(end = 6.dp)) {
                StatusPill("${lp.icon} ${lp.label}", lpColor, fontSize = 10.5f)
            }
            PosTableBodyCell(
                text = if (p.idFood > 0L) "📦 ${p.tenVtu}" else p.tenVtu,
                modifier = Modifier.weight(1.3f),
                bold = true
            )
            PosTableBodyCell(qtyText, Modifier.width(96.dp), TextAlign.End, bold = true, color = qtyColor)
            PosTableBodyCell(formatSo(p.tonSau), Modifier.width(86.dp), TextAlign.End)
            PosTableBodyCell(formatTien(p.thanhTien.toDouble()), Modifier.width(102.dp), TextAlign.End)
            PosTableBodyCell(
                text = listOfNotNull(
                    p.soChungTu.takeIf { it.isNotBlank() },
                    p.ghiChu.takeIf { it.isNotBlank() },
                    p.nguoiTao.takeIf { it.isNotBlank() }
                ).joinToString(" • ").ifBlank { "—" },
                modifier = Modifier.weight(1.1f),
                color = PosColors.TextSecondary
            )
            Box(modifier = Modifier.width(56.dp), contentAlignment = Alignment.CenterEnd) {
                if (onCancel != null) {
                    Surface(
                        onClick = onCancel,
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Rose.copy(alpha = 0.10f)
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonBanSanTableRow(
    index: Int,
    row: ShopXntRow,
    isCompact: Boolean,
    canNhapKho: Boolean,
    canSuaKho: Boolean,
    onNhap: () -> Unit,
    onXuat: () -> Unit,
    onKiemKe: () -> Unit,
    onLichSu: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val tonColor = when {
        row.hetHang -> PosColors.Rose
        row.sapHet -> PosColors.Amber
        else -> PosColors.EmeraldDark
    }
    val rowBg = if (index % 2 == 0) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f) else Color.Transparent
    val tonDisplay = when {
        row.hetHang -> "Hết (${formatSo(row.tonCuoiKy)})"
        row.sapHet -> "⚠️ ${formatSo(row.tonCuoiKy)}"
        else -> formatSo(row.tonCuoiKy)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable { onLichSu() }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isCompact) {
            Column(modifier = Modifier.weight(1.45f).padding(end = 6.dp)) {
                Text(
                    text = row.tenFood,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val sub = listOfNotNull(
                    row.maFood.takeIf { it.isNotBlank() },
                    row.loai.takeIf { it.isNotBlank() }
                ).joinToString(" • ")
                if (sub.isNotEmpty()) {
                    Text(sub, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            PosTableBodyCell(
                text = formatTien(row.giaNhap.toDouble()),
                modifier = Modifier.weight(0.75f),
                align = TextAlign.End,
                color = PosColors.TextSecondary
            )
            PosTableBodyCell(
                text = "$tonDisplay ${row.dviTinh}",
                modifier = Modifier.weight(0.85f),
                align = TextAlign.End,
                bold = true,
                color = tonColor
            )
            Row(
                modifier = Modifier.width(64.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canNhapKho) {
                    IconButton(onClick = onNhap, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.AddCircleOutline, contentDescription = "Nhập hàng", tint = PosColors.Emerald, modifier = Modifier.size(17.dp))
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Thao tác", tint = PosColors.TextSecondary, modifier = Modifier.size(17.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (canNhapKho) {
                            DropdownMenuItem(text = { Text("📥 Nhập hàng thêm") }, onClick = { menuOpen = false; onNhap() })
                        }
                        if (canSuaKho) {
                            DropdownMenuItem(text = { Text("📤 Xuất kho (hư hỏng / nội bộ)") }, onClick = { menuOpen = false; onXuat() })
                            DropdownMenuItem(text = { Text("📋 Kiểm kê tồn thực tế") }, onClick = { menuOpen = false; onKiemKe() })
                        }
                        DropdownMenuItem(text = { Text("🧾 Xem lịch sử nhập / xuất") }, onClick = { menuOpen = false; onLichSu() })
                    }
                }
            }
        } else {
            PosTableBodyCell("$index", Modifier.width(32.dp), color = PosColors.TextMuted)
            PosTableBodyCell(row.maFood.ifBlank { "—" }, Modifier.width(74.dp), color = PosColors.TextSecondary)
            PosTableBodyCell(row.tenFood, Modifier.weight(1.45f), bold = true)
            PosTableBodyCell(
                text = listOfNotNull(row.loai.takeIf { it.isNotBlank() }, row.tenNcc.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "—" },
                modifier = Modifier.weight(1.05f),
                color = PosColors.TextSecondary
            )
            PosTableBodyCell(row.dviTinh, Modifier.width(56.dp))
            PosTableBodyCell(formatTien(row.giaNhap.toDouble()), Modifier.width(92.dp), TextAlign.End)
            PosTableBodyCell(formatTien(row.giaBan.toDouble()), Modifier.width(92.dp), TextAlign.End, color = PosColors.EmeraldDark)
            PosTableBodyCell(tonDisplay, Modifier.width(102.dp), TextAlign.End, bold = true, color = tonColor)
            PosTableBodyCell(formatTien(row.giaTriTonCuoi.toDouble()), Modifier.width(106.dp), TextAlign.End, bold = row.giaTriTonCuoi > 0L)
            Row(
                modifier = Modifier.width(172.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (canNhapKho) {
                    Surface(
                        onClick = onNhap,
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Emerald.copy(alpha = 0.12f),
                        border = BorderStroke(0.8.dp, PosColors.Emerald.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "+Nhập",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }
                if (canSuaKho) {
                    Surface(
                        onClick = onXuat,
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Rose.copy(alpha = 0.10f),
                        border = BorderStroke(0.8.dp, PosColors.Rose.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "-Xuất",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Rose,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        onClick = onKiemKe,
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                    ) {
                        Text(
                            text = "Kiểm",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(26.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Lịch sử", tint = PosColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("🧾 Xem lịch sử nhập / xuất") }, onClick = { menuOpen = false; onLichSu() })
                    }
                }
            }
        }
    }
}
