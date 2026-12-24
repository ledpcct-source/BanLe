package com.kitsoft.quanlysan.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.LoaiSan
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.GridColumnCount
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.TableLayoutMode
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.*
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock

@Composable
fun SanBaiScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    onOpenQuickOrder: ((SanModel) -> Unit)? = null,
    onOpenThanhToan: ((SanModel) -> Unit)? = null,
    onReorderModeChanged: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val sans by repository.sanList.collectAsState()
    val menuList by repository.menuList.collectAsState()
    val currentOrders by repository.currentOrders.collectAsState()
    val isLoading by repository.isLoading.collectAsState()
    val lastError by repository.lastError.collectAsState()
    var isDebugExpanded by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()

    val isAdmin = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val canOpenAndOrder = SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)
    val canAccessBill = SessionManager.hasPermission(StaffPermission.TINH_TIEN) ||
        SessionManager.hasPermission(StaffPermission.TAM_THU) ||
        SessionManager.hasPermission(StaffPermission.THU_TIEN)

    var searchQuery by remember { mutableStateOf("") }
    var selectedLoaiSan by remember { mutableStateOf(LoaiSan.TAT_CA) }
    var selectedTinhTrang by remember { mutableStateOf("TAT_CA") }
    var selectedKhuVuc by remember { mutableStateOf(FloorPlanStorage.getLastSelectedZone()) }
    var floorLayoutVersion by remember { mutableStateOf(0) }

    var showDialogThemSan by remember { mutableStateOf(false) }
    var sanDangSua by remember { mutableStateOf<SanModel?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showZoneDropdown by remember { mutableStateOf(false) }
    var showLayoutDropdown by remember { mutableStateOf(false) }
    var showZonePickerDialog by remember { mutableStateOf(false) }
    var showAddHallwayDialog by remember { mutableStateOf(false) }
    var selectedSanForMoSan by remember { mutableStateOf<SanModel?>(null) }
    var selectedSanForOrder by remember { mutableStateOf<SanModel?>(null) }
    var selectedSanForThanhToan by remember { mutableStateOf<SanModel?>(null) }

    val zoneSummaries = remember(sans, floorLayoutVersion) {
        val grouped = linkedMapOf<String, MutableList<SanModel>>()
        sans.forEach { san ->
            val z = san.tenKvuc.trim().ifBlank { "Khu vực chung" }
            grouped.getOrPut(z) { mutableListOf() }.add(san)
        }
        buildList {
            add(
                ZoneSummaryItem(
                    zoneKey = "TAT_CA",
                    displayName = "Tất cả khu vực",
                    totalCount = sans.size,
                    activeCount = sans.count { it.tinhTrang == TinhTrangSan.DANG_THUE },
                    emptyCount = sans.count { it.tinhTrang == TinhTrangSan.TRONG },
                    bookingCount = sans.count { it.tinhTrang == TinhTrangSan.DAT_TRUOC },
                    hallwayCount = FloorPlanStorage.countHallways("TAT_CA")
                )
            )
            grouped.forEach { (zoneName, list) ->
                add(
                    ZoneSummaryItem(
                        zoneKey = zoneName,
                        displayName = zoneName,
                        totalCount = list.size,
                        activeCount = list.count { it.tinhTrang == TinhTrangSan.DANG_THUE },
                        emptyCount = list.count { it.tinhTrang == TinhTrangSan.TRONG },
                        bookingCount = list.count { it.tinhTrang == TinhTrangSan.DAT_TRUOC },
                        hallwayCount = FloorPlanStorage.countHallways(zoneName)
                    )
                )
            }
        }
    }

    LaunchedEffect(zoneSummaries) {
        if (selectedKhuVuc != "TAT_CA" && sans.isNotEmpty() && zoneSummaries.none { it.zoneKey == selectedKhuVuc }) {
            selectedKhuVuc = "TAT_CA"
            FloorPlanStorage.saveLastSelectedZone("TAT_CA")
        }
    }

    val zoneSans = remember(sans, selectedKhuVuc) {
        if (selectedKhuVuc == "TAT_CA") sans
        else sans.filter { it.tenKvuc.trim().ifBlank { "Khu vực chung" } == selectedKhuVuc }
    }

    val filteredSans = remember(zoneSans, searchQuery, selectedLoaiSan, selectedTinhTrang) {
        zoneSans.filter { san ->
            val matchLoai = (selectedLoaiSan == LoaiSan.TAT_CA) || (san.loaiSan == selectedLoaiSan)
            val matchStatus = (selectedTinhTrang == "TAT_CA") || (san.tinhTrang.code.equals(selectedTinhTrang, ignoreCase = true))
            val matchSearch = searchQuery.isBlank() ||
                san.tenBan.containsVietnamese(searchQuery) ||
                san.khachDangThue.containsVietnamese(searchQuery) ||
                san.tenKvuc.containsVietnamese(searchQuery)
            matchLoai && matchStatus && matchSearch
        }.sortedWith(
            compareBy<SanModel> { it.stt }
                .thenByDescending { it.isMangVe == 1 }
                .thenBy { it.idBan }
        )
    }

    val tableMapById = remember(zoneSans) { zoneSans.associateBy { it.idBan } }

    var isReorderMode by remember { mutableStateOf(false) }
    LaunchedEffect(isReorderMode) { onReorderModeChanged?.invoke(isReorderMode) }
    val effectiveLayoutMode = ThemePreferences.effectiveTableLayoutMode(windowInfo.isPhone)
    val effectiveGridColsOpt = ThemePreferences.effectiveGridColumns(windowInfo.isPhone)
    val isFreeformMode = effectiveLayoutMode == TableLayoutMode.FREEFORM_MAP

    var freeformPlan by remember(selectedKhuVuc) {
        mutableStateOf(
            com.kitsoft.quanlysan.model.ZoneFloorPlan2D.mergeWithTables(
                zoneKey = selectedKhuVuc,
                currentTables = filteredSans,
                saved = null
            )
        )
    }
    var savedFreeformSnapshot by remember(selectedKhuVuc) {
        mutableStateOf<com.kitsoft.quanlysan.model.ZoneFloorPlan2D?>(null)
    }

    LaunchedEffect(selectedKhuVuc, isFreeformMode, floorLayoutVersion, filteredSans) {
        if (isFreeformMode) {
            val loaded = if (isReorderMode && savedFreeformSnapshot != null) {
                savedFreeformSnapshot
            } else {
                repository.getFloorPlan2D(selectedKhuVuc).getOrNull().also {
                    savedFreeformSnapshot = it
                }
            }
            if (!isReorderMode) {
                freeformPlan = com.kitsoft.quanlysan.model.ZoneFloorPlan2D.mergeWithTables(
                    zoneKey = selectedKhuVuc,
                    currentTables = filteredSans,
                    saved = loaded
                )
            }
        }
    }

    val showHallwaysInView = isReorderMode || (searchQuery.isBlank() && selectedTinhTrang == "TAT_CA" && selectedLoaiSan == LoaiSan.TAT_CA)
    var orderedSlots by remember {
        mutableStateOf(FloorPlanStorage.mergeWithTables(selectedKhuVuc, filteredSans, includeHallways = showHallwaysInView))
    }
    var draggedSlotKey by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableStateOf(Offset.Zero) }
    var lastSwapMs by remember { mutableStateOf(0L) }
    val slotBoundsMap = remember { mutableMapOf<String, Rect>() }

    LaunchedEffect(selectedKhuVuc) {
        slotBoundsMap.clear()
        draggedSlotKey = null
        dragOffset = Offset.Zero
    }

    LaunchedEffect(filteredSans, selectedKhuVuc, showHallwaysInView, floorLayoutVersion, draggedSlotKey) {
        if (draggedSlotKey == null) {
            orderedSlots = FloorPlanStorage.mergeWithTables(selectedKhuVuc, filteredSans, includeHallways = showHallwaysInView)
        }
    }

    fun persistFloorSlots(slots: List<FloorPlanSlot>) {
        orderedSlots = slots
        FloorPlanStorage.saveSlots(selectedKhuVuc, slots)
        floorLayoutVersion++
        val zoneTableIds = slots.filter { !it.isHallway }.map { it.idBan }
        if (zoneTableIds.isNotEmpty()) {
            val zoneSet = zoneTableIds.toSet()
            val iter = zoneTableIds.iterator()
            val globalOrder = mutableListOf<Long>()
            for (s in sans) {
                if (s.idBan in zoneSet) {
                    if (iter.hasNext()) globalOrder.add(iter.next())
                } else {
                    globalOrder.add(s.idBan)
                }
            }
            while (iter.hasNext()) globalOrder.add(iter.next())
            repository.updateSanOrder(globalOrder)
        }
    }

    fun insertHallwayBlock(type: HallwayType, customLabel: String = "") {
        val newSlot = FloorPlanSlot.forHallway(type, customLabel)
        val updated = orderedSlots + newSlot
        persistFloorSlots(updated)
        onShowFlash("ĐÃ THÊM HÀNH LANG", "Đã chèn \"${newSlot.displayLabel}\" vào sơ đồ. Kéo thả để đặt vị trí!")
    }

    fun removeHallwayBlock(slotKey: String) {
        val updated = orderedSlots.filterNot { it.slotKey == slotKey }
        slotBoundsMap.remove(slotKey)
        persistFloorSlots(updated)
    }

    fun nudgeSlot(slotKey: String, delta: Int) {
        val idx = orderedSlots.indexOfFirst { it.slotKey == slotKey }
        val targetIdx = (idx + delta).coerceIn(0, orderedSlots.lastIndex.coerceAtLeast(0))
        if (idx >= 0 && targetIdx != idx) {
            val updated = orderedSlots.toMutableList()
            val item = updated.removeAt(idx)
            updated.add(targetIdx, item)
            persistFloorSlots(updated)
        }
    }

    val activeCount = remember(zoneSans) { zoneSans.count { it.tinhTrang == TinhTrangSan.DANG_THUE } }
    val emptyCount = remember(zoneSans) { zoneSans.count { it.tinhTrang == TinhTrangSan.TRONG } }
    val bookingCount = remember(zoneSans) { zoneSans.count { it.tinhTrang == TinhTrangSan.DAT_TRUOC } }
    val liveRevenue = remember(zoneSans) {
        zoneSans.filter { it.tinhTrang == TinhTrangSan.DANG_THUE }.sumOf { it.tongTienTamTinh }
    }
    val kpiToday = remember(sans) { repository.getKpiReport() }
    val canSeeRevenue = SessionManager.hasPermission(StaffPermission.XEM_BAO_CAO_CHUNG) ||
        SessionManager.hasPermission(StaffPermission.THU_TIEN)
    val currentZoneDisplayName = remember(selectedKhuVuc, zoneSummaries) {
        zoneSummaries.firstOrNull { it.zoneKey == selectedKhuVuc }?.displayName ?: "Tất cả khu vực"
    }
    val currentHallwayCount = remember(orderedSlots) { orderedSlots.count { it.isHallway } }

    val unitTitle = ThemePreferences.tenDonVi
    val unitLower = ThemePreferences.tenDonViThuong

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Dải thẻ KPI mỏng gọn chuẩn "Bán Lẹ" (không lặp thông tin, không subtitle rườm rà)
        if (windowInfo.widthDp >= 900.dp) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KpiMetricCard(
                    title = if (selectedKhuVuc == "TAT_CA") "Tổng số $unitLower" else currentZoneDisplayName,
                    value = "${zoneSans.size} $unitLower",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.GridView,
                    onClick = { selectedTinhTrang = "TAT_CA" },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Đang phục vụ",
                    value = "$activeCount/${zoneSans.size} $unitLower",
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.PlayCircle,
                    onClick = { selectedTinhTrang = if (selectedTinhTrang == "DANG_THUE") "TAT_CA" else "DANG_THUE" },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tạm tính đang mở",
                    value = formatMoney(liveRevenue),
                    accentColor = PosColors.Orange,
                    icon = Icons.Default.Payments,
                    modifier = Modifier.weight(1.15f)
                )
                if (com.kitsoft.quanlysan.config.OperatingMode.datTruoc) {
                    KpiMetricCard(
                        title = "Khách đặt trước",
                        value = "$bookingCount lịch",
                        accentColor = PosColors.Amber,
                        icon = Icons.Default.EventAvailable,
                        onClick = { selectedTinhTrang = if (selectedTinhTrang == "DAT_TRUOC") "TAT_CA" else "DAT_TRUOC" },
                        modifier = Modifier.weight(1f)
                    )
                } else if (canSeeRevenue) {
                    KpiMetricCard(
                        title = "Đã thu hôm nay (${kpiToday.soDonDaThu} đơn)",
                        value = formatMoney(kpiToday.daThuHomNay),
                        accentColor = PosColors.EmeraldDark,
                        icon = Icons.Default.AccountBalanceWallet,
                        modifier = Modifier.weight(1.15f)
                    )
                }
            }
        } else if (windowInfo.isLarge) {
            // Điện thoại gập mở (600..899dp) / Tablet dọc: Lưới 2x2 cân đối, không bị chèn chữ
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KpiMetricCard(
                        title = "Đang phục vụ",
                        value = "$activeCount/${zoneSans.size} $unitLower",
                        accentColor = PosColors.Emerald,
                        icon = Icons.Default.PlayCircle,
                        onClick = { selectedTinhTrang = if (selectedTinhTrang == "DANG_THUE") "TAT_CA" else "DANG_THUE" },
                        modifier = Modifier.weight(1f)
                    )
                    KpiMetricCard(
                        title = "Tạm tính",
                        value = formatMoney(liveRevenue),
                        accentColor = PosColors.Orange,
                        icon = Icons.Default.Payments,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            // Trên điện thoại & màn hình gập ngoài: Thẻ tóm tắt siêu gọn, không che nút Refresh / Thêm
            PosCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = if (windowInfo.isFoldableCover) 9.dp else 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(if (windowInfo.isFoldableCover) 8.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f, fill = false)) {
                            Text("Đang mở", fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1)
                            Text(
                                text = "$activeCount/${zoneSans.size}",
                                fontSize = if (windowInfo.isFoldableCover) 13.5.sp else 14.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Emerald,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        VerticalDivider(modifier = Modifier.height(24.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tạm tính", fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1)
                            Text(
                                text = formatMoney(liveRevenue),
                                fontSize = if (windowInfo.isFoldableCover) 13.sp else 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Orange,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!windowInfo.isFoldableCover && canSeeRevenue && !com.kitsoft.quanlysan.config.OperatingMode.datTruoc) {
                            VerticalDivider(modifier = Modifier.height(24.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Đã thu", fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1)
                                Text(
                                    text = formatMoney(kpiToday.daThuHomNay),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                onShowFlash("LÀM MỚI", "Đang tải lại danh sách $unitLower...")
                                coroutineScope.launch { repository.refreshData() }
                            },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Làm mới", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                        }
                        if (isAdmin) {
                            FilledIconButton(
                                onClick = { showDialogThemSan = true },
                                shape = RoundedCornerShape(10.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(containerColor = PosColors.Emerald),
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = "Thêm $unitLower", tint = Color.White, modifier = Modifier.size(19.dp))
                            }
                        }
                    }
                }
            }
        }

        // 2. Combo Khu vực (đặt trước ô tìm kiếm) + Ô tìm kiếm + Nút Thêm bàn & Làm mới (trên cùng 1 hàng)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box {
                val isFilteredZone = selectedKhuVuc != "TAT_CA"
                Surface(
                    onClick = { showZoneDropdown = true },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isFilteredZone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isFilteredZone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.height(38.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Map,
                            contentDescription = "Chọn khu vực",
                            tint = if (isFilteredZone) Color.White else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (!isFilteredZone) "Tất cả khu vực" else currentZoneDisplayName,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isFilteredZone) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (windowInfo.isPhone) 128.dp else 190.dp)
                        )
                        Icon(
                            imageVector = if (showZoneDropdown) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = if (isFilteredZone) Color.White else PosColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showZoneDropdown,
                    onDismissRequest = { showZoneDropdown = false },
                    modifier = Modifier
                        .widthIn(min = 240.dp, max = 340.dp)
                        .heightIn(max = 360.dp)
                ) {
                    zoneSummaries.forEach { zoneItem ->
                        val isZoneSelected = selectedKhuVuc == zoneItem.zoneKey
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (zoneItem.zoneKey == "TAT_CA") "🗺️ Tất cả khu vực" else "📍 ${zoneItem.displayName}",
                                        fontSize = 12.5.sp,
                                        fontWeight = if (isZoneSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (isZoneSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    StatusPill(
                                        text = buildString {
                                            append("${zoneItem.totalCount}")
                                            if (zoneItem.activeCount > 0) append(" • ${zoneItem.activeCount} mở")
                                        },
                                        color = if (zoneItem.activeCount > 0) PosColors.Emerald else PosColors.Slate,
                                        filled = isZoneSelected,
                                        fontSize = 10.5f
                                    )
                                }
                            },
                            onClick = {
                                showZoneDropdown = false
                                selectedKhuVuc = zoneItem.zoneKey
                                FloorPlanStorage.saveLastSelectedZone(zoneItem.zoneKey)
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                    if (zoneSummaries.size > 8) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = "🔍 Tìm nhanh khu vực...",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            },
                            onClick = {
                                showZoneDropdown = false
                                showZonePickerDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            PosSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Tìm tên $unitLower, khu vực hoặc tên khách...",
                height = 38.dp,
                modifier = Modifier.weight(1f)
            )

            if (windowInfo.isLarge) {
                OutlinedButton(
                    onClick = {
                        onShowFlash("LÀM MỚI DỮ LIỆU", "Đang nạp lại trạng thái $unitLower...")
                        coroutineScope.launch { repository.refreshData() }
                    },
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (isLoading) "Đang tải..." else "Làm mới",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (isAdmin) {
                    Button(
                        onClick = { showDialogThemSan = true },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Thêm $unitLower",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 3. Hàng Chip lọc trạng thái + ComboBox Bố cục + Nút Sửa sơ đồ
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.weight(1f).smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterPill(
                    label = "Tất cả (${zoneSans.size})",
                    selected = selectedTinhTrang == "TAT_CA",
                    color = MaterialTheme.colorScheme.primary,
                    onClick = { selectedTinhTrang = "TAT_CA" }
                )
                FilterPill(
                    label = "🟢 Đang mở ($activeCount)",
                    selected = selectedTinhTrang == "DANG_THUE",
                    color = PosColors.Emerald,
                    onClick = { selectedTinhTrang = if (selectedTinhTrang == "DANG_THUE") "TAT_CA" else "DANG_THUE" }
                )
                FilterPill(
                    label = "⚪ Trống ($emptyCount)",
                    selected = selectedTinhTrang == "TRONG",
                    color = PosColors.Slate,
                    onClick = { selectedTinhTrang = if (selectedTinhTrang == "TRONG") "TAT_CA" else "TRONG" }
                )
                if (bookingCount > 0 || windowInfo.isLarge) {
                    FilterPill(
                        label = "🟠 Đặt trước ($bookingCount)",
                        selected = selectedTinhTrang == "DAT_TRUOC",
                        color = PosColors.Amber,
                        onClick = { selectedTinhTrang = if (selectedTinhTrang == "DAT_TRUOC") "TAT_CA" else "DAT_TRUOC" }
                    )
                }
            }

            // ComboBox "Bố cục" gọn gàng (tương tự nút "Khu vực", lưu riêng theo từng user)
            Box {
                val activeMode = effectiveLayoutMode
                val activeCols = effectiveGridColsOpt
                val activeScheme = ThemePreferences.effectiveTableColorScheme
                val layoutLabel = when {
                    windowInfo.isPhone -> when (activeMode) {
                        TableLayoutMode.GRID_COLUMN -> "${activeCols.count}C"
                        TableLayoutMode.FREEFORM_MAP -> "2D"
                        else -> activeMode.shortLabel
                    }
                    activeMode == TableLayoutMode.GRID_COLUMN -> "Bố cục: Lưới ${activeCols.count}C"
                    else -> "Bố cục: ${activeMode.shortLabel}"
                }
                Surface(
                    onClick = { showLayoutDropdown = true },
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.height(34.dp)
                ) {
                    Row(
                        modifier = Modifier.height(34.dp).padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = if (activeMode == TableLayoutMode.FREEFORM_MAP) Icons.Default.Map else Icons.Default.GridView,
                            contentDescription = "Chọn bố cục",
                            tint = PosColors.Blue,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = layoutLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = if (showLayoutDropdown) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = PosColors.TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showLayoutDropdown,
                    onDismissRequest = { showLayoutDropdown = false },
                    modifier = Modifier.widthIn(min = 215.dp, max = 280.dp)
                ) {
                    TableLayoutMode.entries.forEach { mode ->
                        val selected = activeMode == mode
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (mode == TableLayoutMode.FREEFORM_MAP) "🗺️ ${mode.shortLabel}" else mode.shortLabel,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (selected) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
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
                                ThemePreferences.saveTableLayoutMode(mode)
                                showLayoutDropdown = false
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Số cột (Danh sách / Lưới)",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                    GridColumnCount.entries.forEach { colOpt ->
                        val colSelected = activeMode == TableLayoutMode.GRID_COLUMN && activeCols == colOpt
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (colOpt == GridColumnCount.ONE) "1 cột (Danh sách)" else "${colOpt.count} cột (${colOpt.count}C)",
                                        fontSize = 12.5.sp,
                                        fontWeight = if (colSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (colSelected) PosColors.EmeraldDark else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    if (colSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = PosColors.Emerald,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                ThemePreferences.saveTableLayoutMode(TableLayoutMode.GRID_COLUMN)
                                ThemePreferences.saveUserGridColumns(colOpt)
                                showLayoutDropdown = false
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Text(
                        text = "Bảng màu trạng thái",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                    )
                    com.kitsoft.quanlysan.theme.TableStatusColorScheme.entries.forEach { sc ->
                        val scSelected = activeScheme == sc
                        DropdownMenuItem(
                            text = {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (sc == com.kitsoft.quanlysan.theme.TableStatusColorScheme.VIVID) {
                                            "Trực quan (Trống xanh • Khách đỏ)"
                                        } else {
                                            sc.label
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = if (scSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                        color = if (scSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                                    )
                                    if (scSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            },
                            onClick = {
                                ThemePreferences.saveTableColorScheme(sc)
                                showLayoutDropdown = false
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Nút Chế độ "Sửa sơ đồ" chuẩn POS công nghiệp (Sửa thông tin bàn, kéo thả vị trí & thiết kế hành lang — chỉ dành cho Quản lý)
            if (isAdmin) {
                Surface(
                    onClick = {
                        val nextMode = !isReorderMode
                        if (nextMode) {
                            selectedLoaiSan = LoaiSan.TAT_CA
                            selectedTinhTrang = "TAT_CA"
                            searchQuery = ""
                        } else {
                            draggedSlotKey = null
                            dragOffset = Offset.Zero
                            if (isFreeformMode) {
                                val toSave = freeformPlan
                                coroutineScope.launch {
                                    repository.saveFloorPlan2D(toSave)
                                        .onSuccess {
                                            savedFreeformSnapshot = it
                                            floorLayoutVersion++
                                            onShowFlash("ĐÃ LƯU SƠ ĐỒ 2D", "Đã lưu & đồng bộ sơ đồ khu vực \"$currentZoneDisplayName\"!")
                                        }
                                        .onFailure { err ->
                                            onShowFlash("LỖI LƯU SƠ ĐỒ", err.message ?: "Không lưu được sơ đồ mặt bằng!")
                                        }
                                }
                            } else {
                                persistFloorSlots(orderedSlots)
                                onShowFlash("ĐÃ LƯU SƠ ĐỒ", "Sơ đồ $unitLower & hành lang khu vực \"$currentZoneDisplayName\" đã được lưu!")
                            }
                        }
                        isReorderMode = nextMode
                    },
                    shape = RoundedCornerShape(9.dp),
                    color = if (isReorderMode) PosColors.Blue else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (isReorderMode) PosColors.Blue else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.height(34.dp)
                ) {
                    Row(
                        modifier = Modifier.height(34.dp).padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isReorderMode) Icons.Default.Check else Icons.Default.Edit,
                            contentDescription = null,
                            tint = if (isReorderMode) Color.White else PosColors.Blue,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = if (isReorderMode) "Lưu sơ đồ" else "Sửa sơ đồ",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isReorderMode) Color.White else PosColors.Blue,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (isReorderMode && !isFreeformMode) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = PosColors.BlueBg,
                border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Text(
                        text = "✏️ Chế độ Sửa sơ đồ ($currentZoneDisplayName): Chạm vào thẻ $unitLower để sửa thông tin/giá/món mặc định, hoặc kéo thả để đổi vị trí & hành lang.",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Blue
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val quickTypes = listOf(
                            HallwayType.HANH_LANG_NGANG,
                            HallwayType.LOI_DI_DOC,
                            HallwayType.QUAY_THU_NGAN,
                            HallwayType.CUA_RA_VAO,
                            HallwayType.VACH_NGAN
                        )
                        quickTypes.forEach { hwType ->
                            Surface(
                                onClick = { insertHallwayBlock(hwType) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.4f))
                            ) {
                                Text(
                                    text = "+ ${hwType.icon} ${hwType.defaultLabel}",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Blue,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                        Surface(
                            onClick = { showAddHallwayDialog = true },
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF7C3AED).copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, Color(0xFF7C3AED).copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = "+ 🏷️ Nhãn khác...",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF7C3AED),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (currentHallwayCount > 0) {
                            Surface(
                                onClick = {
                                    val clean = FloorPlanStorage.clearHallways(selectedKhuVuc, filteredSans)
                                    orderedSlots = clean
                                    floorLayoutVersion++
                                    onShowFlash("ĐÃ XÓA HÀNH LANG", "Đã gỡ toàn bộ $currentHallwayCount khối hành lang của khu vực \"$currentZoneDisplayName\".")
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = PosColors.RoseBg,
                                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.45f))
                            ) {
                                Text(
                                    text = "🗑️ Xóa hành lang ($currentHallwayCount)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Rose,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (lastError != null && AppConfig.isDebugMode) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = PosColors.RoseBg,
                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth().clickable { isDebugExpanded = !isDebugExpanded }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "⚠️ Cảnh báo kết nối: $lastError (Chạm xem chi tiết)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.Rose,
                        maxLines = if (isDebugExpanded) 6 else 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isDebugExpanded && repository.lastSanDebugResponse.isNotBlank()) {
                        Text(
                            text = repository.lastSanDebugResponse,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = PosColors.TextSecondary
                        )
                    }
                }
            }
        }

        // 4. Sơ đồ danh sách Bàn / Sân + Khối hành lang kéo thả
        val currentSlotsState = rememberUpdatedState(orderedSlots)
        val layoutMode = effectiveLayoutMode

        val isChuyenNghiepMode = com.kitsoft.quanlysan.config.OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHUYEN_NGHIEP

        fun openQuickOrderForTable(target: SanModel) {
            if (!canOpenAndOrder) {
                if (canAccessBill && target.tinhTrang == TinhTrangSan.DANG_THUE) {
                    if (onOpenThanhToan != null) onOpenThanhToan(target) else selectedSanForThanhToan = target
                } else {
                    onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền gọi món / chọn hàng!")
                }
                return
            }
            if (onOpenQuickOrder != null) {
                onOpenQuickOrder(target)
            } else {
                selectedSanForOrder = target
            }
        }

        fun handleOpenTableAction(target: SanModel) {
            if (!canOpenAndOrder) {
                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền mở ${unitLower}!")
                return
            }
            val shouldInstantOpenToOrder = target.tinhTrang == TinhTrangSan.TRONG &&
                (isChuyenNghiepMode || target.isMangVe == 1 || !target.isBanTinhGio(menuList))
            if (shouldInstantOpenToOrder) {
                coroutineScope.launch {
                    val guestLabel = if (target.isMangVe == 1) {
                        if (AppConfig.isShopMode) "Khách mua lẻ" else "Khách mang về"
                    } else "Khách lẻ"
                    val startTime = LocalSqliteService.currentTimeHHmm()
                    val resMo = repository.moSanSync(
                        idBan = target.idBan,
                        tenKhach = guestLabel,
                        sdt = "",
                        tgVao = startTime
                    )
                    resMo.onSuccess { realHdonId ->
                        val openedTarget = target.copy(
                            tinhTrangStr = "DANG_THUE",
                            idHdonHienTai = realHdonId,
                            khachDangThue = guestLabel,
                            tgBatDau = startTime
                        )
                        openQuickOrderForTable(openedTarget)
                    }.onFailure { err ->
                        onShowFlash(
                            "KHÔNG THỂ MỞ ${target.tenBan.uppercase()}",
                            err.message ?: "Vui lòng kiểm tra kết nối hoặc quyền mở bàn!"
                        )
                    }
                }
            } else {
                selectedSanForMoSan = target
            }
        }

        @Composable
        fun RenderDraggableFloorSlot(
            slot: FloorPlanSlot,
            positionIndex: Int,
            isCompactCard: Boolean,
            cardModifier: Modifier
        ) {
            val isBeingDragged = draggedSlotKey == slot.slotKey
            val scale by animateFloatAsState(if (isBeingDragged) 1.04f else 1f)
            val san = if (!slot.isHallway) tableMapById[slot.idBan] else null
            if (!slot.isHallway && san == null) return

            Box(
                modifier = cardModifier
                    .zIndex(if (isBeingDragged) 50f else 0f)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached && !isBeingDragged) {
                            slotBoundsMap[slot.slotKey] = coords.boundsInRoot()
                        }
                    }
                    .graphicsLayer {
                        if (isBeingDragged) {
                            translationX = dragOffset.x
                            translationY = dragOffset.y
                            scaleX = scale
                            scaleY = scale
                            alpha = 0.94f
                        }
                    }
            ) {
                if (slot.isHallway) {
                    HallwayCard(
                        slot = slot,
                        isCompact = isCompactCard,
                        isDesignMode = isReorderMode,
                        isDragging = isBeingDragged,
                        positionNumber = positionIndex + 1,
                        onDelete = if (isReorderMode) {
                            { removeHallwayBlock(slot.slotKey) }
                        } else null,
                        onMovePrev = if (isReorderMode) {
                            { nudgeSlot(slot.slotKey, -1) }
                        } else null,
                        onMoveNext = if (isReorderMode) {
                            { nudgeSlot(slot.slotKey, +1) }
                        } else null
                    )
                } else if (san != null) {
                    CourtCard(
                        san = san,
                        menuList = menuList,
                        onEditSanClick = if (isAdmin) ({ sanDangSua = it }) else null,
                        isCompact = isCompactCard,
                        isReorderMode = isReorderMode,
                        isDragging = isBeingDragged,
                        positionNumber = positionIndex + 1,
                        onMoSanClick = { target -> handleOpenTableAction(target) },
                        onDatSanClick = {
                            if (!canOpenAndOrder) {
                                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền đặt trước!")
                            } else {
                                selectedSanForMoSan = it
                            }
                        },
                        onOrderClick = { target -> openQuickOrderForTable(target) },
                        onCardClick = { target ->
                            if (target.tinhTrang == TinhTrangSan.DANG_THUE) {
                                if (isChuyenNghiepMode) {
                                    openQuickOrderForTable(target)
                                } else if (!canAccessBill) {
                                    onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Tính tiền / Tạm thu / Thu tiền!")
                                } else if (onOpenThanhToan != null) {
                                    onOpenThanhToan(target)
                                } else {
                                    selectedSanForThanhToan = target
                                }
                            } else {
                                handleOpenTableAction(target)
                            }
                        },
                        onThanhToanClick = {
                            if (!canAccessBill) {
                                onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Tính tiền / Tạm thu / Thu tiền!")
                            } else if (onOpenThanhToan != null) {
                                onOpenThanhToan(it)
                            } else {
                                selectedSanForThanhToan = it
                            }
                        }
                    )
                }

                if (isReorderMode && !isFreeformMode) {
                    // Với khối hành lang, chừa phần viền nút Xóa (trên) & nút Dịch trái/phải (dưới) để bấm được
                    val dragOverlayModifier = if (slot.isHallway) {
                        Modifier
                            .matchParentSize()
                            .padding(vertical = 28.dp)
                    } else {
                        Modifier.matchParentSize()
                    }
                    Box(
                        modifier = dragOverlayModifier
                            .pointerInput(slot.slotKey, isReorderMode) {
                                detectTapGestures(
                                    onTap = {
                                        if (!slot.isHallway && isAdmin) {
                                            tableMapById[slot.idBan]?.let { sanDangSua = it }
                                        }
                                    }
                                )
                            }
                            .pointerInput(slot.slotKey, isReorderMode) {
                                detectDragGestures(
                                    onDragStart = {
                                        draggedSlotKey = slot.slotKey
                                        dragOffset = Offset.Zero
                                    },
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        if (draggedSlotKey != slot.slotKey) return@detectDragGestures
                                        dragOffset += dragAmount

                                        val nowMs = Clock.System.now().toEpochMilliseconds()
                                        if (nowMs - lastSwapMs < 90L) return@detectDragGestures

                                        val myBounds = slotBoundsMap[slot.slotKey] ?: return@detectDragGestures
                                        val visualCenter = Offset(
                                            x = myBounds.center.x + dragOffset.x,
                                            y = myBounds.center.y + dragOffset.y
                                        )
                                        val listNow = currentSlotsState.value
                                        val fromIdx = listNow.indexOfFirst { it.slotKey == slot.slotKey }
                                        if (fromIdx < 0) return@detectDragGestures

                                        val hitEntry = slotBoundsMap.entries.firstOrNull { (otherKey, rect) ->
                                            otherKey != slot.slotKey && rect.contains(visualCenter)
                                        }
                                        if (hitEntry != null) {
                                            val targetKey = hitEntry.key
                                            val targetRect = hitEntry.value
                                            val toIdx = listNow.indexOfFirst { it.slotKey == targetKey }
                                            if (toIdx >= 0 && toIdx != fromIdx) {
                                                val updated = listNow.toMutableList()
                                                val movedItem = updated.removeAt(fromIdx)
                                                updated.add(toIdx, movedItem)
                                                orderedSlots = updated
                                                lastSwapMs = nowMs

                                                dragOffset -= (targetRect.topLeft - myBounds.topLeft)
                                                slotBoundsMap[slot.slotKey] = targetRect
                                                slotBoundsMap[targetKey] = myBounds
                                            }
                                        }
                                    },
                                    onDragEnd = {
                                        if (draggedSlotKey == slot.slotKey) {
                                            val finalSlots = currentSlotsState.value
                                            draggedSlotKey = null
                                            dragOffset = Offset.Zero
                                            persistFloorSlots(finalSlots)
                                        }
                                    },
                                    onDragCancel = {
                                        if (draggedSlotKey == slot.slotKey) {
                                            draggedSlotKey = null
                                            dragOffset = Offset.Zero
                                        }
                                    }
                                )
                            }
                    )
                }
            }
        }

        if (orderedSlots.isEmpty()) {
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = if (searchQuery.isNotBlank()) "Không tìm thấy \"$searchQuery\"" else "Chưa có $unitLower nào phù hợp",
                    subtitle = "Hãy đổi khu vực, bộ lọc trạng thái hoặc thêm $unitLower mới để bắt đầu bán hàng.",
                    emoji = "🪑",
                    actionLabel = if (isAdmin && sans.isEmpty()) "+ Thêm $unitLower mới" else "Xem tất cả khu vực",
                    onActionClick = {
                        if (isAdmin && sans.isEmpty()) showDialogThemSan = true
                        else {
                            searchQuery = ""
                            selectedTinhTrang = "TAT_CA"
                            selectedKhuVuc = "TAT_CA"
                            FloorPlanStorage.saveLastSelectedZone("TAT_CA")
                        }
                    }
                )
            }
        } else if (isFreeformMode) {
            FreeformFloorPlanCanvas(
                tables = filteredSans,
                plan = freeformPlan,
                isDesignMode = isReorderMode,
                onPlanChange = { freeformPlan = it },
                onTableClick = { san ->
                    if (san.tinhTrang == TinhTrangSan.DANG_THUE) {
                        if (isChuyenNghiepMode) {
                            openQuickOrderForTable(san)
                        } else if (!canAccessBill) {
                            onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không được cấp quyền Tính tiền / Tạm thu / Thu tiền!")
                        } else if (onOpenThanhToan != null) {
                            onOpenThanhToan(san)
                        } else {
                            selectedSanForThanhToan = san
                        }
                    } else {
                        handleOpenTableAction(san)
                    }
                },
                onTableEdit = if (isAdmin) ({ sanDangSua = it }) else null,
                onShowFlash = onShowFlash,
                modifier = Modifier.weight(1f).fillMaxWidth()
            )
        } else if (layoutMode.isHorizontalRows) {
            BoxWithConstraints(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(bottom = 4.dp)
            ) {
                val rows = layoutMode.rowCount.coerceIn(1, 3)
                val totalItems = orderedSlots.size
                val colsPerRow = if (totalItems == 0) 1 else ((totalItems + rows - 1) / rows).coerceAtLeast(1)
                val spacing = 8.dp
                val naturalCardWidth = (maxWidth - spacing * (colsPerRow - 1)) / colsPerRow
                val useEvenFill = naturalCardWidth >= 185.dp && colsPerRow <= 7
                val fixedCardWidth = if (layoutMode == TableLayoutMode.ROW_1) 226.dp else 212.dp
                val isCompactCard = layoutMode == TableLayoutMode.ROW_3

                val rowChunks = remember(orderedSlots, colsPerRow) {
                    orderedSlots.chunked(colsPerRow)
                }

                val rowVertScroll = rememberScrollState()
                val rowHorizScroll = rememberScrollState()
                SmartphonePullToRefreshContainer(
                    isRefreshing = isLoading,
                    onRefresh = { coroutineScope.launch { repository.refreshData() } },
                    canPull = { !isReorderMode && rowVertScroll.value == 0 },
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (!useEvenFill) Modifier.smartphoneHorizontalScroll(rowHorizScroll, enabled = !isReorderMode) else Modifier)
                            .smartphoneVerticalScroll(rowVertScroll, enabled = !isReorderMode),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                    rowChunks.forEachIndexed { rowIdx, rowItems ->
                        Row(
                            modifier = if (useEvenFill) Modifier.fillMaxWidth() else Modifier.wrapContentWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEachIndexed { colIdx, slot ->
                                val globalIdx = rowIdx * colsPerRow + colIdx
                                key(slot.slotKey) {
                                    RenderDraggableFloorSlot(
                                        slot = slot,
                                        positionIndex = globalIdx,
                                        isCompactCard = isCompactCard,
                                        cardModifier = if (useEvenFill) Modifier.weight(1f) else Modifier.width(fixedCardWidth)
                                    )
                                }
                            }
                            if (useEvenFill && rowItems.size < colsPerRow) {
                                repeat(colsPerRow - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    }
                }
            }
        } else {
            // Chế độ lưới cột thích ứng theo thiết bị (Màn hình gập ngoài < 360dp: 1 cột rộng rãi; ĐT: tối đa 2 cột; Gập mở: 2-3 cột; PC tự mở rộng)
            val effectiveCols = when {
                windowInfo.isFoldableCover -> if (ThemePreferences.simpleTableCardMode) 2 else 1
                windowInfo.isPhone -> effectiveGridColsOpt.count.coerceAtMost(if (ThemePreferences.simpleTableCardMode) 3 else 2)
                windowInfo.isFoldableUnfolded -> effectiveGridColsOpt.count.coerceIn(2, if (ThemePreferences.simpleTableCardMode) 4 else 3)
                windowInfo.isDesktop && effectiveGridColsOpt == GridColumnCount.TWO && windowInfo.widthDp >= 1050.dp -> 3
                else -> effectiveGridColsOpt.count
            }
            val gridState = rememberLazyGridState()
            SmartphonePullToRefreshContainer(
                isRefreshing = isLoading,
                onRefresh = { coroutineScope.launch { repository.refreshData() } },
                canPull = { !isReorderMode && gridState.firstVisibleItemIndex == 0 && gridState.firstVisibleItemScrollOffset == 0 },
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(effectiveCols),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .smartphoneVerticalDrag(gridState, enabled = !isReorderMode)
                ) {
                    itemsIndexed(orderedSlots, key = { _, it -> it.slotKey }) { index, slot ->
                        RenderDraggableFloorSlot(
                            slot = slot,
                            positionIndex = index,
                            isCompactCard = windowInfo.isPhone && effectiveCols >= 2,
                            cardModifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }

    if (showZonePickerDialog) {
        ZonePickerDialog(
            zones = zoneSummaries,
            selectedZone = selectedKhuVuc,
            unitLower = unitLower,
            onSelectZone = { zoneKey ->
                selectedKhuVuc = zoneKey
                FloorPlanStorage.saveLastSelectedZone(zoneKey)
            },
            onDismiss = { showZonePickerDialog = false }
        )
    }

    if (showAddHallwayDialog) {
        AddCustomHallwayDialog(
            onAdd = { hwType, customLabel ->
                insertHallwayBlock(hwType, customLabel)
            },
            onDismiss = { showAddHallwayDialog = false }
        )
    }

    if (showBackupDialog) {
        BackupSyncDialog(
            onDismissRequest = { showBackupDialog = false },
            onDataChanged = {
                coroutineScope.launch { repository.refreshData() }
            }
        )
    }

    if (showDialogThemSan) {
        DialogThemSan(
            repository = repository,
            onDismissRequest = { showDialogThemSan = false },
            onSanCreated = { tenSan ->
                onShowFlash("THÀNH CÔNG", "Đã tạo mới $unitLower $tenSan!")
            }
        )
    }

    if (sanDangSua != null) {
        DialogThemSan(
            repository = repository,
            sanToEdit = sanDangSua,
            onDismissRequest = { sanDangSua = null },
            onSanUpdated = { tenSan ->
                sanDangSua = null
                onShowFlash("ĐÃ CẬP NHẬT", "Đã lưu thay đổi thông tin $tenSan!")
            },
            onSanDeleted = { tenSan ->
                sanDangSua = null
                onShowFlash("ĐÃ XÓA ${unitTitle.uppercase()}", "Đã xóa $tenSan khỏi sơ đồ!")
            }
        )
    }

    if (selectedSanForMoSan != null) {
        val targetMo = selectedSanForMoSan!!
        BottomSheetMoSan(
            san = targetMo,
            menuList = menuList,
            onDismiss = { selectedSanForMoSan = null },
            onConfirmMoSan = { idBan, tenKhach, sdt, gioVao ->
                if (com.kitsoft.quanlysan.config.OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHUYEN_NGHIEP && canOpenAndOrder) {
                    coroutineScope.launch {
                        val resMo = repository.moSanSync(idBan, tenKhach, sdt, gioVao)
                        resMo.onSuccess { realHdonId ->
                            val openedTarget = targetMo.copy(
                                tinhTrangStr = "DANG_THUE",
                                idHdonHienTai = realHdonId,
                                khachDangThue = tenKhach,
                                sdtKhach = sdt,
                                tgBatDau = gioVao
                            )
                            if (onOpenQuickOrder != null) {
                                onOpenQuickOrder(openedTarget)
                            } else {
                                selectedSanForOrder = openedTarget
                            }
                        }.onFailure { err ->
                            onShowFlash("KHÔNG THỂ MỞ ${targetMo.tenBan.uppercase()}", err.message ?: "Lỗi mở bàn!")
                        }
                    }
                } else {
                    repository.moSan(idBan, tenKhach, sdt, gioVao)
                    onShowFlash("MỞ ${unitTitle.uppercase()} THÀNH CÔNG", "Đã bắt đầu phục vụ khách...")
                }
            }
        )
    }

    if (selectedSanForOrder != null) {
        Dialog(
            onDismissRequest = { selectedSanForOrder = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppTheme {
                ProvideWindowSizeInfo {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MenuQuickSelectScreen(
                            repository = repository,
                            targetSan = selectedSanForOrder,
                            onShowFlash = onShowFlash,
                            onDismiss = { selectedSanForOrder = null },
                            onOpenThanhToan = if (canAccessBill) {
                                { san ->
                                    selectedSanForOrder = null
                                    if (onOpenThanhToan != null) onOpenThanhToan(san) else selectedSanForThanhToan = san
                                }
                            } else null,
                            onOrderConfirmed = { _, _ ->
                                selectedSanForOrder = null
                            }
                        )
                    }
                }
            }
        }
    }

    if (selectedSanForThanhToan != null) {
        val orders = currentOrders[selectedSanForThanhToan!!.idBan] ?: emptyList()
        Dialog(
            onDismissRequest = { selectedSanForThanhToan = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppTheme {
                ProvideWindowSizeInfo {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        ThanhToanScreen(
                            san = selectedSanForThanhToan!!,
                            orders = orders,
                            repository = repository,
                            onDismiss = { selectedSanForThanhToan = null },
                            onConfirmThanhToan = { _ ->
                                selectedSanForThanhToan = null
                                onShowFlash("THANH TOÁN HOÀN TẤT", "Đã thu tiền và chuyển $unitLower về trạng thái Trống")
                            },
                            onInTamTinh = {
                                if (ShopPreferences.usePrinter) {
                                    onShowFlash("PHIẾU TẠM TÍNH", "Đang xuất phiếu tạm tính ${selectedSanForThanhToan?.tenBan}...")
                                } else {
                                    onShowFlash("ĐÃ CHỐT TÍNH TIỀN", "Đã chốt tạm tính ${selectedSanForThanhToan?.tenBan} (không dùng máy in)")
                                }
                            },
                            onOpenQuickOrder = if (canOpenAndOrder) {
                                { san ->
                                    selectedSanForThanhToan = null
                                    if (onOpenQuickOrder != null) onOpenQuickOrder(san) else selectedSanForOrder = san
                                }
                            } else null
                        )
                    }
                }
            }
        }
    }
}
