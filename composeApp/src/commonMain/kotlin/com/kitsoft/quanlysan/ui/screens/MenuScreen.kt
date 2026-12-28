package com.kitsoft.quanlysan.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.DinhLuongSummary
import com.kitsoft.quanlysan.model.StaffPermission
import com.kitsoft.quanlysan.model.formatSo
import com.kitsoft.quanlysan.model.formatTien
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.components.DialogThemMonDichVu
import com.kitsoft.quanlysan.ui.components.DinhLuongPanel
import com.kitsoft.quanlysan.ui.components.ShopHangHoaKhoPanel
import com.kitsoft.quanlysan.ui.components.formatMoney
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.round

/**
 * Màn hình Quản lý Món & Định lượng BanLe POS:
 *  - Máy tính / Tablet ngang: Chia 2 cột cân đối (Bên trái: Danh sách món to rõ | Bên phải: Định lượng món)
 *  - Điện thoại: Danh sách món 1 cột rộng rãi, chạm vào món để mở màn hình Định lượng toàn màn hình
 */
@Composable
fun MenuScreen(
    repository: SanRepository,
    onShowFlash: (title: String, sub: String) -> Unit,
    onNavigateToKho: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val menuList by repository.menuList.collectAsState()
    val summary by KhoRepository.dinhLuongSummary.collectAsState()
    val phieuAll by KhoRepository.phieuKho.collectAsState()
    val scope = rememberCoroutineScope()
    val foodIdsWithPhieu = remember(phieuAll) {
        phieuAll.filter { it.idFood > 0L }.map { it.idFood }.toSet()
    }

    var searchKey by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("TAT_CA") } // TAT_CA | FAVOURITE | CHUA_DL | SAP_HET | <loai>
    var showDialogThemMon by remember { mutableStateOf(false) }
    var monDangSua by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var monDangXoa by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var isDeleting by remember { mutableStateOf(false) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var showPanelDialog by remember { mutableStateOf(false) }
    var forceShowDinhLuongInCatalog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        KhoRepository.refreshAll()
    }

    val hasKho = com.kitsoft.quanlysan.config.OperatingMode.hienKho
    val isRetailShop = AppConfig.isShopMode
    val isDirectStockMode = isRetailShop || !com.kitsoft.quanlysan.config.OperatingMode.dinhLuong
    val canConfigureRecipe = !isRetailShop
    val showDetailPanelAvailable = hasKho || canConfigureRecipe
    val canManageCatalog = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)

    val dynamicCategories = remember(menuList, hasKho, isDirectStockMode, canConfigureRecipe) {
        buildList {
            add("TAT_CA" to "Tất cả (${menuList.size})")
            add("FAVOURITE" to "⭐ Bán chạy")
            if (canConfigureRecipe && com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) {
                add("CHUA_DL" to "Chưa định lượng")
                if (com.kitsoft.quanlysan.config.OperatingMode.demTon) {
                    add("BAN_SAN" to "📦 Bán sẵn (1-1)")
                }
            } else if (hasKho && isDirectStockMode) {
                add("SAP_HET" to "Sắp hết / Hết")
            }
            menuList.mapNotNull { it.loai.trim().takeIf { l -> l.isNotBlank() } }
                .distinct()
                .forEach { cat -> add(cat to cat) }
        }
    }

    val filteredMenu = remember(menuList, searchKey, selectedCategory, summary, foodIdsWithPhieu, isDirectStockMode, hasKho) {
        menuList
            .filter {
                searchKey.isBlank() ||
                    it.tenFood.containsVietnamese(searchKey) ||
                    it.maFood.containsVietnamese(searchKey) ||
                    it.maVach.contains(searchKey.trim()) ||
                    it.loai.containsVietnamese(searchKey) ||
                    it.dviTinh.containsVietnamese(searchKey) ||
                    it.tagNhom.containsVietnamese(searchKey)
            }
            .filter {
                val soTp = summary[it.idFood]?.soThanhPhan ?: 0
                val isDirectResale = soTp == 0 && !it.isTinhGio &&
                    (it.isMuaBanTrucTiep || (it.coQuanLyTon && (it.slTon != 0.0 || it.idFood in foodIdsWithPhieu)))
                when (selectedCategory) {
                    "TAT_CA" -> true
                    "FAVOURITE" -> it.favourite == 1
                    "CHUA_DL" -> soTp == 0 && !isDirectResale && !it.isTinhGio
                    "BAN_SAN" -> isDirectResale
                    "SAP_HET" -> it.hetHangShop || it.sapHetShop
                    else -> it.loai.trim().equals(selectedCategory, ignoreCase = true)
                }
            }
            .sortedWith(compareByDescending<D_FOOD_MON> { it.favourite }.thenBy { it.tenFood })
    }

    val selectedMon = menuList.firstOrNull { it.idFood == selectedId }
    val isWideSplit = showDetailPanelAvailable && !windowInfo.isPhone && windowInfo.widthDp >= 860.dp

    LaunchedEffect(isWideSplit, filteredMenu) {
        if (isWideSplit && (selectedId == null || menuList.none { it.idFood == selectedId })) {
            selectedId = filteredMenu.firstOrNull()?.idFood
        }
    }

    val listPane: @Composable (Modifier) -> Unit = { m ->
        MonListPane(
            repository = repository,
            menuList = menuList,
            filteredMenu = filteredMenu,
            summary = summary,
            foodIdsWithPhieu = foodIdsWithPhieu,
            isShopMode = isDirectStockMode,
            isRetailShop = isRetailShop,
            showDetailPanelAvailable = showDetailPanelAvailable,
            canManageCatalog = canManageCatalog,
            searchKey = searchKey,
            onSearch = { searchKey = it },
            categories = dynamicCategories,
            selectedCategory = selectedCategory,
            onSelectCategory = { selectedCategory = it },
            selectedId = if (isWideSplit) selectedId else null,
            isWide = isWideSplit,
            onSelect = { mon ->
                if (!showDetailPanelAvailable) {
                    if (canManageCatalog) monDangSua = mon
                } else {
                    selectedId = mon.idFood
                    if (!isWideSplit) showPanelDialog = true
                }
            },
            onThemMon = {
                if (canManageCatalog) showDialogThemMon = true
                else onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền thêm/sửa danh mục!")
            },
            onSua = {
                if (canManageCatalog) monDangSua = it
                else onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền sửa danh mục!")
            },
            onXoa = {
                if (canManageCatalog) monDangXoa = it
                else onShowFlash("KHÔNG ĐỦ QUYỀN", "Tài khoản của bạn không có quyền xóa danh mục!")
            },
            onRefresh = {
                scope.launch {
                    repository.refreshData()
                    KhoRepository.refreshAll()
                }
            },
            modifier = m
        )
    }

    @Composable
    fun RenderMonDetailPanel(mon: D_FOOD_MON, panelModifier: Modifier = Modifier, onCloseDialogIfPhone: () -> Unit = {}) {
        val showRecipeView = canConfigureRecipe &&
            (com.kitsoft.quanlysan.config.OperatingMode.dinhLuong || forceShowDinhLuongInCatalog)
        if (showRecipeView) {
            Column(modifier = panelModifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "🧪 Đang cấu hình sẵn định lượng món (sẽ tự động trừ kho khi bật Trừ kho theo định lượng)",
                            fontSize = 11.5.sp,
                            color = PosColors.Blue,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { forceShowDinhLuongInCatalog = false }) {
                            Text("← Về thông tin món", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                DinhLuongPanel(
                    mon = mon,
                    menuList = menuList,
                    repository = repository,
                    onEditMon = {
                        onCloseDialogIfPhone()
                        monDangSua = it
                    },
                    onNavigateToKho = if (hasKho && onNavigateToKho != null) {
                        {
                            onCloseDialogIfPhone()
                            onNavigateToKho()
                        }
                    } else null,
                    onShowFlash = onShowFlash,
                    onChanged = { scope.launch { repository.refreshMenu() } },
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            ShopHangHoaKhoPanel(
                mon = mon,
                repository = repository,
                onShowFlash = onShowFlash,
                onEditMon = {
                    onCloseDialogIfPhone()
                    monDangSua = it
                },
                onOpenKhoTab = if (hasKho && onNavigateToKho != null) {
                    {
                        onCloseDialogIfPhone()
                        onNavigateToKho()
                    }
                } else null,
                onOpenDinhLuong = if (canConfigureRecipe) {
                    { forceShowDinhLuongInCatalog = true }
                } else null,
                soThanhPhanDinhLuong = summary[mon.idFood]?.soThanhPhan ?: 0,
                modifier = panelModifier
            )
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (isWideSplit) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                listPane(Modifier.weight(0.42f).fillMaxHeight())
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                    if (selectedMon != null) {
                        RenderMonDetailPanel(mon = selectedMon)
                    } else {
                        EmptyStateView(
                            title = if (isRetailShop) "Chọn một mặt hàng ở cột bên trái" else "Chọn một món ở cột bên trái",
                            subtitle = "",
                            emoji = if (isRetailShop) "🛍️" else "🥗"
                        )
                    }
                }
            }
        } else {
            listPane(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp)
            )
        }
    }

    // Màn hình Định lượng / Cấu hình món toàn màn hình cho Điện thoại
    if (showDetailPanelAvailable && showPanelDialog && selectedMon != null) {
        Dialog(
            onDismissRequest = { showPanelDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AppTheme {
                ProvideWindowSizeInfo {
                    Surface(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding(), color = MaterialTheme.colorScheme.background) {
                        Column(modifier = Modifier.fillMaxSize()) {
                            AppHeader(
                                title = if (isRetailShop) "Chi tiết mặt hàng • ${selectedMon.tenFood}" else "Cấu hình & Định lượng • ${selectedMon.tenFood}",
                                subtitle = "Giá bán: ${formatMoney(selectedMon.donGia)} / ${selectedMon.dviTinh.ifBlank { "Phần" }}" +
                                    if (selectedMon.isGiaDong) " • 🏷️ Giá động" else "",
                                onBack = { showPanelDialog = false }
                            )
                            RenderMonDetailPanel(
                                mon = selectedMon,
                                panelModifier = Modifier.weight(1f).padding(12.dp),
                                onCloseDialogIfPhone = { showPanelDialog = false }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDialogThemMon) {
        DialogThemMonDichVu(
            repository = repository,
            onDismissRequest = { showDialogThemMon = false },
            onMonCreated = { tenMon ->
                onShowFlash(
                    "ĐÃ THÊM MÓN MỚI",
                    if (canConfigureRecipe && com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) "Món '$tenMon' đã được tạo, hãy thiết lập định lượng!"
                    else "Mặt hàng '$tenMon' đã sẵn sàng để bán!"
                )
                scope.launch {
                    repository.refreshData()
                    repository.menuList.value.firstOrNull { it.tenFood == tenMon }?.let { selectedId = it.idFood }
                }
            }
        )
    }

    if (monDangSua != null) {
        DialogThemMonDichVu(
            repository = repository,
            monToEdit = monDangSua,
            onDismissRequest = { monDangSua = null },
            onMonCreated = { tenMon ->
                onShowFlash("CẬP NHẬT MÓN", "Món '$tenMon' đã được lưu thành công!")
                monDangSua = null
                scope.launch { repository.refreshData() }
            }
        )
    }

    if (monDangXoa != null) {
        val targetMon = monDangXoa!!
        AlertDialog(
            onDismissRequest = { if (!isDeleting) monDangXoa = null },
            icon = {
                Icon(Icons.Default.Warning, contentDescription = null, tint = PosColors.Rose, modifier = Modifier.size(28.dp))
            },
            title = { Text("Xác nhận xóa món", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Bạn có chắc chắn muốn xóa món '${targetMon.tenFood}' khỏi danh mục không?\n\n" +
                        "⛔ Ràng buộc an toàn: Món đã từng phát sinh trong hóa đơn, lịch sử bán hàng, phiếu kho hoặc đang gán làm món mặc định của bàn sẽ tuyệt đối không được phép xóa."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            val res = repository.xoaMonDichVu(targetMon.idFood)
                            isDeleting = false
                            monDangXoa = null
                            if (res.isSuccess) {
                                if (selectedId == targetMon.idFood) selectedId = null
                                onShowFlash("ĐÃ XÓA MÓN", "Món '${targetMon.tenFood}' đã được xóa!")
                            } else {
                                onShowFlash("KHÔNG THỂ XÓA", res.exceptionOrNull()?.message ?: "Không thể xóa món!")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                    enabled = !isDeleting
                ) {
                    Text(if (isDeleting) "Đang xóa..." else "Xác nhận xóa", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { monDangXoa = null }, enabled = !isDeleting) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun MonListPane(
    repository: SanRepository,
    menuList: List<D_FOOD_MON>,
    filteredMenu: List<D_FOOD_MON>,
    summary: Map<Long, DinhLuongSummary>,
    foodIdsWithPhieu: Set<Long>,
    isShopMode: Boolean,
    isRetailShop: Boolean,
    showDetailPanelAvailable: Boolean,
    canManageCatalog: Boolean,
    searchKey: String,
    onSearch: (String) -> Unit,
    categories: List<Pair<String, String>>,
    selectedCategory: String,
    onSelectCategory: (String) -> Unit,
    selectedId: Long?,
    isWide: Boolean,
    onSelect: (D_FOOD_MON) -> Unit,
    onThemMon: () -> Unit,
    onSua: (D_FOOD_MON) -> Unit,
    onXoa: (D_FOOD_MON) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val menuPriceColWidth = when {
        windowInfo.isFoldableCover -> 72.dp
        windowInfo.isNarrowPhone -> 86.dp
        else -> 105.dp
    }
    val hasKho = com.kitsoft.quanlysan.config.OperatingMode.hienKho
    val daDinhLuong = menuList.count { (summary[it.idFood]?.soThanhPhan ?: 0) > 0 }
    val banSanCount = menuList.count { item ->
        val soTp = summary[item.idFood]?.soThanhPhan ?: 0
        soTp == 0 && !item.isTinhGio &&
            (item.isMuaBanTrucTiep || (item.coQuanLyTon && (item.slTon != 0.0 || item.idFood in foodIdsWithPhieu)))
    }
    val tinhGioCount = menuList.count { it.isTinhGio && (summary[it.idFood]?.soThanhPhan ?: 0) == 0 }
    val chuaDinhLuong = (menuList.size - daDinhLuong - banSanCount - tinhGioCount).coerceAtLeast(0)
    val shopConHang = menuList.count { !it.coQuanLyTon || it.slTon > 0.0 }
    val shopHetSapHet = menuList.count { it.hetHangShop || it.sapHetShop }
    val menuListState = rememberLazyListState()
    val refreshScope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }

    PosCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Dòng tiêu đề gọn 1 hàng
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isRetailShop) "🛍️ Bảng hàng hóa (${filteredMenu.size})" else "🍽️ Bảng thực đơn (${filteredMenu.size})",
                    style = PosText.sectionTitle,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasKho) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isShopMode) "$shopConHang còn hàng • $shopHetSapHet sắp hết / hết hàng"
                        else buildString {
                            append("$daDinhLuong định lượng")
                            if (banSanCount > 0) append(" • $banSanCount bán sẵn")
                            append(" • $chuaDinhLuong chưa thiết lập")
                        },
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Ô tìm kiếm nằm cùng hàng ngang với nút Tải lại & + Thêm món (Quy tắc 4 AGENTS.md)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PosSearchField(
                    value = searchKey,
                    onValueChange = onSearch,
                    placeholder = if (isRetailShop) "Tìm tên hàng, mã hàng, nhóm..." else "Tìm nhanh tên món (không dấu)...",
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(38.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Tải lại",
                            tint = PosColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (canManageCatalog) {
                    Button(
                        onClick = onThemMon,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(9.dp),
                        contentPadding = PaddingValues(horizontal = if (windowInfo.isFoldableCover) 8.dp else 12.dp, vertical = 0.dp),
                        modifier = Modifier.height(38.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(3.dp))
                        Text(
                            text = if (windowInfo.isFoldableCover) "Thêm" else if (isRetailShop) "Thêm SP" else "Thêm món",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                categories.forEach { (code, label) ->
                    FilterPill(
                        label = label,
                        selected = selectedCategory == code,
                        onClick = { onSelectCategory(code) }
                    )
                }
            }

            val debugSql = repository.lastDebugSql
            if (AppConfig.isDebugMode && debugSql.isNotBlank()) {
                Text(
                    text = "🛠 ${repository.lastMenuCount} món • $debugSql",
                    color = Color(0xFF38BDF8),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0F172A), RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }

            // Tiêu đề cột bảng tối giản (tương tự bên Bán hàng)
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isRetailShop) "TÊN HÀNG HÓA" else "TÊN MÓN / DỊCH VỤ",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.TextMuted,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "ĐƠN GIÁ",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.TextMuted,
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier.width(menuPriceColWidth)
                    )
                    if (canManageCatalog || (showDetailPanelAvailable && !isWide)) {
                        Text(
                            text = "SỬA",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.TextMuted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.width(42.dp)
                        )
                    }
                }
            }

            if (filteredMenu.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        title = if (searchKey.isBlank() && selectedCategory == "TAT_CA") "Thực đơn đang trống" else "Không tìm thấy món phù hợp",
                        subtitle = "Nhấn nút \"+ Thêm món\" trên thanh công cụ để tạo món mới.",
                        emoji = "☕"
                    )
                }
            } else {
                SmartphonePullToRefreshContainer(
                    isRefreshing = isRefreshing,
                    onRefresh = {
                        isRefreshing = true
                        onRefresh()
                        refreshScope.launch {
                            delay(450)
                            isRefreshing = false
                        }
                    },
                    canPull = { menuListState.firstVisibleItemIndex == 0 && menuListState.firstVisibleItemScrollOffset == 0 },
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    LazyColumn(
                        state = menuListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .smartphoneVerticalDrag(menuListState),
                        contentPadding = PaddingValues(bottom = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(
                            filteredMenu,
                            key = { index, item -> if (item.idFood > 0) "${item.idFood}_$index" else "item_idx_$index" }
                        ) { _, item ->
                            MonRow(
                                item = item,
                                summary = summary[item.idFood],
                                hasDirectPhieu = item.idFood in foodIdsWithPhieu,
                                isShopMode = isShopMode,
                                canManageCatalog = canManageCatalog,
                                selected = item.idFood == selectedId,
                                isWide = isWide,
                                onSelect = { onSelect(item) },
                                onToggleFav = { repository.toggleFavourite(item.idFood, item.favourite) },
                                onSua = { onSua(item) },
                                onXoa = { onXoa(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonRow(
    item: D_FOOD_MON,
    summary: DinhLuongSummary?,
    hasDirectPhieu: Boolean,
    isShopMode: Boolean,
    canManageCatalog: Boolean,
    selected: Boolean,
    isWide: Boolean,
    onSelect: () -> Unit,
    onToggleFav: () -> Unit,
    onSua: () -> Unit,
    onXoa: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val hasKho = com.kitsoft.quanlysan.config.OperatingMode.hienKho
    val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
    val showVonLai = com.kitsoft.quanlysan.config.OperatingMode.baoCaoNangCao || hasKho
    val isFav = item.favourite == 1
    val soTp = summary?.soThanhPhan ?: 0
    val isDirectResale = !isShopMode && soTp == 0 && !item.isTinhGio &&
        (item.isMuaBanTrucTiep || (item.coQuanLyTon && (item.slTon != 0.0 || hasDirectPhieu)))
    val giaVon = if (isShopMode || isDirectResale) item.giaVon else (summary?.giaVon ?: item.giaVon)
    val lai = item.donGia - giaVon
    val tyLeLai = if (item.donGia > 0) round(lai.toDouble() / item.donGia * 100).toLong() else 0L

    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()

    val rowBg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
        isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
        else -> MaterialTheme.colorScheme.surface
    }
    val rowBorder = when {
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val subLineText = buildString {
        append(item.dviTinh.ifBlank { "Phần" })
        val loaiLabel = item.loai.ifBlank { if (isShopMode) "Hàng bán" else "Thực đơn" }
        append(" • ")
        append(loaiLabel)
        if (hasKho) {
            if (isShopMode) {
                if (!item.coQuanLyTon) {
                    append(" • Dịch vụ")
                } else if (item.hetHangShop && chanBan) {
                    append(" • Hết hàng")
                } else {
                    append(" • Tồn: ${formatSo(item.slTon)}")
                }
            } else {
                when {
                    soTp > 0 -> append(" • ĐL: $soTp NVL")
                    isDirectResale -> append(" • Bán sẵn • Tồn: ${formatSo(item.slTon)}")
                    item.isTinhGio -> Unit
                    else -> append(" • Chưa ĐL")
                }
            }
        }
        if (item.isTinhGio) {
            append(if (item.danhSachCa.isNotEmpty()) " • ⏱️ ${item.danhSachCa.size} ca" else " • ⏱️ Tính giờ")
        }
        if (item.isGiaDong) append(" • Giá động")
    }

    val subLineColor = when {
        hasKho && (isShopMode || isDirectResale) && item.hetHangShop && (chanBan || isDirectResale) -> PosColors.Rose
        hasKho && (isShopMode || isDirectResale) && item.sapHetShop -> PosColors.Amber
        item.isGiaDong -> PosColors.Amber
        isDirectResale -> PosColors.EmeraldDark
        else -> PosColors.TextMuted
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = rowBg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, rowBorder),
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null) { onSelect() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Tên & mô tả ngắn gọn 1 dòng giống ChiBanHangMenuTablePane
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (item.hinhAnh.isNotBlank()) {
                    com.kitsoft.quanlysan.ui.components.PosEntityThumbnail(
                        imagePath = item.hinhAnh,
                        fallbackEmoji = item.icon,
                        size = 32.dp,
                        cornerRadius = 8.dp,
                        fallbackFontSize = 16.sp
                    )
                } else {
                    Text(item.icon, fontSize = 18.sp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (isFav) "⭐ ${item.tenFood}" else item.tenFood,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subLineText,
                        fontSize = 11.sp,
                        color = subLineColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Cột Đơn giá
            val rowWin = LocalWindowSizeInfo.current
            val rowPriceWidth = when {
                rowWin.isFoldableCover -> 72.dp
                rowWin.isNarrowPhone -> 86.dp
                else -> 105.dp
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp),
                modifier = Modifier.width(rowPriceWidth).padding(end = 4.dp)
            ) {
                Text(
                    text = formatMoney(item.donGia),
                    fontSize = if (rowWin.isFoldableCover) 12.sp else 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = PosColors.EmeraldDark,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (showVonLai && giaVon > 0) {
                    Text(
                        text = "Vốn ${formatTien(giaVon.toDouble())} • $tyLeLai%",
                        fontSize = 10.5.sp,
                        color = if (lai < 0) PosColors.Rose else PosColors.TextMuted,
                        maxLines = 1
                    )
                }
            }

            // Cột Thao tác gọn
            if (canManageCatalog || ((hasKho || !AppConfig.isShopMode) && !isWide)) {
                Box(modifier = Modifier.width(42.dp), contentAlignment = Alignment.Center) {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Tùy chọn",
                            tint = PosColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        if (canManageCatalog) {
                            DropdownMenuItem(
                                text = { Text(if (isFav) "⭐ Bỏ ghim bán chạy" else "⭐ Ghim bán chạy") },
                                onClick = { menuExpanded = false; onToggleFav() }
                            )
                        }
                        if ((hasKho || !AppConfig.isShopMode) && !isWide) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (!AppConfig.isShopMode && com.kitsoft.quanlysan.config.OperatingMode.dinhLuong) {
                                            "🧪 Thiết lập định lượng"
                                        } else if (!AppConfig.isShopMode) {
                                            "📋 Cấu hình món & Định lượng"
                                        } else {
                                            "📋 Xem chi tiết cấu hình"
                                        }
                                    )
                                },
                                onClick = { menuExpanded = false; onSelect() }
                            )
                        }
                        if (canManageCatalog) {
                            DropdownMenuItem(
                                text = { Text(if (AppConfig.isShopMode) "✏️ Sửa mặt hàng & Giá bán" else "✏️ Sửa tên & giá món") },
                                onClick = { menuExpanded = false; onSua() }
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("🗑️ Xóa", color = PosColors.Rose) },
                                onClick = { menuExpanded = false; onXoa() }
                            )
                        }
                    }
                }
            }
        }
    }
}
