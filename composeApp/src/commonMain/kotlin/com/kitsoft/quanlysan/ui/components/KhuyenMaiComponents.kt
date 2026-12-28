package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

private val QUICK_PERCENTS = listOf(5.0, 10.0, 15.0, 20.0, 25.0, 30.0, 50.0)
private val QUICK_CASH_VOUCHERS = listOf(20_000L, 50_000L, 100_000L, 200_000L, 500_000L)
private val THU_OPTIONS = listOf(
    "2" to "T2",
    "3" to "T3",
    "4" to "T4",
    "5" to "T5",
    "6" to "T6",
    "7" to "T7",
    "CN" to "CN"
)

/**
 * Tab Quản lý Chương trình Khuyến mãi dạng Master-Detail:
 *  - Cột trái: Danh sách Chương trình Khuyến mãi (lịch Thứ áp dụng, thời hạn, số lượt đã dùng / còn lại).
 *  - Cột phải: Danh sách Món áp dụng của CTKM đang chọn, cho phép gán % giảm riêng từng món / nhóm món
 *    (VD: Đồ uống 5%, Món ăn 10% ngay trong cùng 1 chương trình khuyến mãi).
 */
@Composable
fun KhuyenMaiTabContent(
    repository: SanRepository,
    menuList: List<D_FOOD_MON>,
    canManageCatalog: Boolean,
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isSplitLayout = windowInfo.isLarge || (!windowInfo.isPhone && windowInfo.widthDp >= 780.dp)
    val scope = rememberCoroutineScope()
    val kmList by repository.khuyenMaiList.collectAsState()

    LaunchedEffect(Unit) {
        repository.refreshKhuyenMai()
    }

    var searchKey by remember { mutableStateOf("") }
    var filterStatus by remember { mutableStateOf(0) } // 0: Tất cả, 1: Hôm nay, 2: Đang bật, 3: Tắt / Hết lượt
    var selectedKmId by remember { mutableStateOf(0L) }
    var showMobileDetailSheet by remember { mutableStateOf(false) }

    var showEditDialog by remember { mutableStateOf(false) }
    var editingKm by remember { mutableStateOf<D_KHUYEN_MAI?>(null) }
    var deletingKm by remember { mutableStateOf<D_KHUYEN_MAI?>(null) }
    var isDeleting by remember { mutableStateOf(false) }

    var showAssignDishesDialog by remember { mutableStateOf(false) }
    var editingSingleDishKm by remember { mutableStateOf<D_KHUYEN_MAI_CTIET?>(null) }
    var showBatchPercentDialog by remember { mutableStateOf(false) }

    LaunchedEffect(kmList) {
        if (kmList.isEmpty()) {
            selectedKmId = 0L
        } else if (kmList.none { it.idKm == selectedKmId }) {
            selectedKmId = kmList.first().idKm
        }
    }

    val selectedKm = remember(kmList, selectedKmId) {
        kmList.firstOrNull { it.idKm == selectedKmId }
    }

    val todayCount = remember(kmList) { kmList.count { it.isApDungHomNay() } }
    val activeCount = remember(kmList) { kmList.count { it.dangBat && it.conLuotApDung } }
    val inactiveOrOutCount = remember(kmList) { kmList.count { !it.dangBat || !it.conLuotApDung } }

    val filteredKm = remember(kmList, searchKey, filterStatus) {
        kmList
            .filter {
                when (filterStatus) {
                    1 -> it.isApDungHomNay()
                    2 -> it.dangBat && it.conLuotApDung
                    3 -> !it.dangBat || !it.conLuotApDung
                    else -> true
                }
            }
            .filter {
                searchKey.isBlank() ||
                    it.tenKm.containsVietnamese(searchKey) ||
                    it.maKm.containsVietnamese(searchKey) ||
                    it.ghiChu.containsVietnamese(searchKey)
            }
    }

    val masterPane: @Composable (Modifier) -> Unit = { paneMod ->
        Surface(
            modifier = paneMod,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            if (windowInfo.isCompactScreen) "🎁 Khuyến mãi (${kmList.size})" else "🎁 Chương trình Khuyến mãi (${kmList.size})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "$todayCount áp dụng hôm nay",
                            fontSize = 11.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { scope.launch { repository.refreshKhuyenMai() } },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Tải lại", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        if (canManageCatalog) {
                            Button(
                                onClick = {
                                    editingKm = null
                                    showEditDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = if (windowInfo.isFoldableCover) 8.dp else 10.dp, vertical = 6.dp),
                                modifier = Modifier.height(34.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = if (windowInfo.isFoldableCover) "Thêm" else "Thêm KM",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterPill(
                        label = "Tất cả (${kmList.size})",
                        selected = filterStatus == 0,
                        onClick = { filterStatus = 0 }
                    )
                    FilterPill(
                        label = "🔥 Hôm nay ($todayCount)",
                        selected = filterStatus == 1,
                        color = PosColors.Amber,
                        onClick = { filterStatus = if (filterStatus == 1) 0 else 1 }
                    )
                    FilterPill(
                        label = "✅ Còn hiệu lực ($activeCount)",
                        selected = filterStatus == 2,
                        color = PosColors.Emerald,
                        onClick = { filterStatus = if (filterStatus == 2) 0 else 2 }
                    )
                    FilterPill(
                        label = "⏸️ Tắt / Hết lượt ($inactiveOrOutCount)",
                        selected = filterStatus == 3,
                        color = PosColors.Slate,
                        onClick = { filterStatus = if (filterStatus == 3) 0 else 3 }
                    )
                }

                PosSearchField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    placeholder = "Tìm tên hoặc mã khuyến mãi...",
                    modifier = Modifier.fillMaxWidth()
                )

                if (filteredKm.isEmpty()) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateView(
                            emoji = "🎁",
                            title = if (kmList.isEmpty()) "Chưa có chương trình khuyến mãi" else "Không tìm thấy CTKM phù hợp",
                            subtitle = "Bấm '+ Thêm KM' để tạo chương trình rồi gán % giảm riêng cho từng món (VD: Đồ uống 5%, Món ăn 10%)."
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 8.dp)
                    ) {
                        items(filteredKm, key = { it.idKm }) { km ->
                            KhuyenMaiMasterCard(
                                km = km,
                                isSelected = km.idKm == selectedKmId,
                                canManage = canManageCatalog,
                                showOpenDishesBtn = !isSplitLayout,
                                onSelect = {
                                    selectedKmId = km.idKm
                                    if (!isSplitLayout) showMobileDetailSheet = true
                                },
                                onToggle = { active ->
                                    scope.launch {
                                        repository.toggleKhuyenMai(km.idKm, active).onSuccess {
                                            onShowFlash(
                                                if (active) "ĐÃ BẬT KHUYẾN MÃI" else "ĐÃ TẠM TẮT",
                                                "${km.tenKm}: ${if (active) "Đang áp dụng" else "Đã tạm ngưng"}"
                                            )
                                        }.onFailure { err ->
                                            onShowFlash("LỖI", err.message ?: "Không đổi được trạng thái")
                                        }
                                    }
                                },
                                onEdit = {
                                    editingKm = km
                                    showEditDialog = true
                                },
                                onDelete = { deletingKm = km }
                            )
                        }
                    }
                }
            }
        }
    }

    val detailPane: @Composable (Modifier) -> Unit = { paneMod ->
        KhuyenMaiDishDetailPane(
            selectedKm = selectedKm,
            canManage = canManageCatalog,
            showEditHeader = !isSplitLayout,
            onOpenAssignDishes = { showAssignDishesDialog = true },
            onOpenBatchPercent = { showBatchPercentDialog = true },
            onEditSingleDish = { ct -> editingSingleDishKm = ct },
            onRemoveDish = { ct ->
                val cur = selectedKm ?: return@KhuyenMaiDishDetailPane
                scope.launch {
                    repository.xoaMonKhoiKhuyenMai(cur.idKm, listOf(ct.idFood)).onSuccess {
                        onShowFlash("ĐÃ GỠ MÓN", "Đã gỡ '${ct.tenFood}' khỏi '${cur.tenKm}'")
                    }.onFailure { err ->
                        onShowFlash("LỖI", err.message ?: "Không gỡ được món")
                    }
                }
            },
            onEditHeader = {
                if (selectedKm != null) {
                    editingKm = selectedKm
                    showEditDialog = true
                }
            },
            modifier = paneMod
        )
    }

    if (isSplitLayout) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            masterPane(Modifier.weight(0.40f).fillMaxHeight())
            detailPane(Modifier.weight(0.60f).fillMaxHeight())
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = windowInfo.screenPadding, vertical = 8.dp)
        ) {
            masterPane(Modifier.fillMaxSize())
        }
    }

    // Màn hình nhỏ: mở danh sách món KM trong Dialog gọn 95% chiều cao màn hình
    if (!isSplitLayout && showMobileDetailSheet && selectedKm != null) {
        val maxDetailHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(380.dp)
        Dialog(
            onDismissRequest = { showMobileDetailSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .systemBarsPadding()
                    .imePadding()
                    .fillMaxWidth(0.96f)
                    .heightIn(max = maxDetailHeight)
                    .fillMaxHeight(0.94f),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "🍽️ ${selectedKm.tenKm}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { showMobileDetailSheet = false }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Đóng")
                        }
                    }
                    HorizontalDivider()
                    detailPane(Modifier.weight(1f).fillMaxWidth().padding(8.dp))
                }
            }
        }
    }

    if (showEditDialog) {
        DialogThemSuaKhuyenMai(
            editing = editingKm,
            onDismiss = { showEditDialog = false },
            onSave = { km, openAssignAfterSave ->
                val isNew = editingKm == null
                val res = repository.saveKhuyenMai(km)
                res.onSuccess { saved ->
                    selectedKmId = saved.idKm
                    showEditDialog = false
                    onShowFlash(
                        if (isNew) "ĐÃ THÊM KHUYẾN MÃI" else "ĐÃ CẬP NHẬT",
                        "Đã lưu '${saved.tenKm}'"
                    )
                    if (openAssignAfterSave) {
                        showAssignDishesDialog = true
                    }
                }.onFailure { err ->
                    onShowFlash("LỖI LƯU KHUYẾN MÃI", err.message ?: "Không thể lưu")
                }
            }
        )
    }

    if (showAssignDishesDialog && selectedKm != null) {
        DialogChonMonKhuyenMai(
            km = selectedKm,
            menuList = menuList,
            onDismiss = { showAssignDishesDialog = false },
            onApplyDishes = { foodIds, pt, closeAfterApply ->
                val res = repository.ganMonVaoKhuyenMai(selectedKm.idKm, foodIds, pt)
                res.onSuccess {
                    onShowFlash(
                        "ĐÃ GÁN MÓN KHUYẾN MÃI",
                        "Đã áp -${formatPhanTramKm(pt)}% cho ${foodIds.size} món trong '${selectedKm.tenKm}'"
                    )
                    if (closeAfterApply) {
                        showAssignDishesDialog = false
                    }
                }.onFailure { err ->
                    onShowFlash("LỖI GÁN MÓN", err.message ?: "Không thể gán món")
                }
            }
        )
    }

    editingSingleDishKm?.let { targetCt ->
        val curKm = selectedKm
        if (curKm != null) {
            DialogSuaPhanTramMotMon(
                kmName = curKm.tenKm,
                ct = targetCt,
                onDismiss = { editingSingleDishKm = null },
                onConfirm = { newPt ->
                    scope.launch {
                        repository.capNhatPhanTramMonKm(curKm.idKm, targetCt.idFood, newPt).onSuccess {
                            editingSingleDishKm = null
                            onShowFlash(
                                "ĐÃ CẬP NHẬT % MÓN",
                                if (newPt <= 0.0) "Đã gỡ '${targetCt.tenFood}' khỏi KM"
                                else "${targetCt.tenFood}: giảm -${formatPhanTramKm(newPt)}%"
                            )
                        }.onFailure { err ->
                            onShowFlash("LỖI", err.message ?: "Không cập nhật được %")
                        }
                    }
                }
            )
        } else {
            editingSingleDishKm = null
        }
    }

    if (showBatchPercentDialog && selectedKm != null) {
        DialogDatNhanhPhanTramTatCa(
            km = selectedKm,
            onDismiss = { showBatchPercentDialog = false },
            onConfirm = { pt ->
                scope.launch {
                    repository.capNhatPhanTramTatCaMonKm(selectedKm.idKm, pt).onSuccess {
                        showBatchPercentDialog = false
                        onShowFlash("ĐÃ ĐẶT % ĐỒNG LOẠT", "Tất cả ${selectedKm.chiTietMon.size} món trong '${selectedKm.tenKm}' -> -${formatPhanTramKm(pt)}%")
                    }.onFailure { err ->
                        onShowFlash("LỖI", err.message ?: "Không cập nhật được")
                    }
                }
            }
        )
    }

    deletingKm?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!isDeleting) deletingKm = null },
            modifier = Modifier.systemBarsPadding().imePadding(),
            title = { Text("🗑️ Xóa chương trình khuyến mãi?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Bạn có chắc chắn muốn xóa chương trình \"${target.tenKm}\" (${target.maKm}) cùng ${target.soMonHieuLuc} món đã gán không?"
                )
            },
            confirmButton = {
                Button(
                    enabled = !isDeleting,
                    onClick = {
                        isDeleting = true
                        scope.launch {
                            val res = repository.deleteKhuyenMai(target.idKm)
                            isDeleting = false
                            deletingKm = null
                            res.onSuccess {
                                onShowFlash("ĐÃ XÓA", "Đã xóa khuyến mãi '${target.tenKm}'")
                            }.onFailure { err ->
                                onShowFlash("LỖI XÓA", err.message ?: "Không thể xóa")
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text(if (isDeleting) "Đang xóa..." else "Xóa")
                }
            },
            dismissButton = {
                OutlinedButton(enabled = !isDeleting, onClick = { deletingKm = null }) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun KhuyenMaiMasterCard(
    km: D_KHUYEN_MAI,
    isSelected: Boolean,
    canManage: Boolean,
    showOpenDishesBtn: Boolean,
    onSelect: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val apDungHomNay = km.isApDungHomNay()

    val baseBg = when {
        isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
        isHovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.05f)
        km.dangBat -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.12f)
    }
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .hoverable(interactionSource)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onSelect),
        shape = RoundedCornerShape(12.dp),
        color = baseBg,
        border = BorderStroke(if (isSelected) 1.6.dp else 1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = km.tenKm,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = if (km.dangBat) MaterialTheme.colorScheme.onSurface else PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = PosColors.Amber.copy(alpha = 0.14f)
                    ) {
                        Text(
                            text = km.maKm,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.Amber,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (canManage) {
                    Switch(
                        checked = km.dangBat,
                        onCheckedChange = onToggle,
                        modifier = Modifier.height(24.dp)
                    )
                }
            }

            // Hàng huy hiệu: Áp dụng hôm nay + Mức giảm + Lượt còn lại
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (apDungHomNay) {
                    MiniBadge("🔥 Hôm nay", PosColors.Amber)
                } else if (!km.dangBat) {
                    MiniBadge("Đã tắt", PosColors.Slate)
                } else if (!km.conLuotApDung) {
                    MiniBadge("⛔ Hết lượt", PosColors.Rose)
                }

                MiniBadge(
                    text = if (km.soMonHieuLuc > 0) "🍽️ ${km.nhanMucGiam}" else "🌐 ${km.nhanMucGiam}",
                    color = PosColors.Emerald
                )

                MiniBadge(
                    text = km.nhanTangKhuyenMai,
                    color = if (km.isTangMon) PosColors.Blue else PosColors.Navy
                )

                if (km.isChoPhepCongDon) {
                    MiniBadge(
                        text = "🔗 Cộng dồn",
                        color = PosColors.Amber
                    )
                }

                val quotaColor = when {
                    !km.conLuotApDung -> PosColors.Rose
                    km.isGioiHanLuot && km.soLuotConLai <= 5 -> PosColors.Amber
                    else -> MaterialTheme.colorScheme.primary
                }
                MiniBadge(
                    text = if (km.isGioiHanLuot) "🎟️ Còn ${km.soLuotConLai}/${km.soLuotToiDa} lượt" else "♾️ Đã dùng ${km.soLuotDaDung} lượt",
                    color = quotaColor
                )
            }

            Text(
                text = "📅 ${km.moTaThuApDung}  •  ⏳ ${km.moTaThoiHan}",
                fontSize = 11.sp,
                color = PosColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (canManage || showOpenDishesBtn) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (showOpenDishesBtn) {
                        TextButton(
                            onClick = onSelect,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(
                                "🍽️ Gán món (${km.soMonHieuLuc})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    if (canManage) {
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            TextButton(
                                onClick = onEdit,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Icon(Icons.Default.Edit, contentDescription = "Sửa", modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Sửa", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                            TextButton(
                                onClick = onDelete,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp),
                                colors = ButtonDefaults.textButtonColors(contentColor = PosColors.Rose)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Xóa", modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text("Xóa", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.13f)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/**
 * Cột phải: Bảng chi tiết các món được áp khuyến mãi & % riêng từng món (CTRINH_KMAI_CTIET).
 */
@Composable
private fun KhuyenMaiDishDetailPane(
    selectedKm: D_KHUYEN_MAI?,
    canManage: Boolean,
    showEditHeader: Boolean = true,
    onOpenAssignDishes: () -> Unit,
    onOpenBatchPercent: () -> Unit,
    onEditSingleDish: (D_KHUYEN_MAI_CTIET) -> Unit,
    onRemoveDish: (D_KHUYEN_MAI_CTIET) -> Unit,
    onEditHeader: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        if (selectedKm == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    emoji = "👈",
                    title = "Chọn một chương trình khuyến mãi bên trái",
                    subtitle = "Hoặc tạo mới để cấu hình % giảm riêng cho từng món (VD: Đồ uống 5%, Món ăn 10%)."
                )
            }
            return@Surface
        }

        var dishSearch by remember(selectedKm.idKm) { mutableStateOf("") }
        var dishCategory by remember(selectedKm.idKm) { mutableStateOf("TAT_CA") }

        val categories = remember(selectedKm.chiTietMon) {
            selectedKm.chiTietMon.map { it.loaiFood.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
        }

        val filteredDishes = remember(selectedKm.chiTietMon, dishSearch, dishCategory) {
            selectedKm.chiTietMon
                .filter { dishCategory == "TAT_CA" || it.loaiFood.equals(dishCategory, ignoreCase = true) }
                .filter {
                    dishSearch.isBlank() ||
                        it.tenFood.containsVietnamese(dishSearch) ||
                        it.loaiFood.containsVietnamese(dishSearch) ||
                        it.maFood.containsVietnamese(dishSearch)
                }
        }

        val windowInfo = LocalWindowSizeInfo.current
        val isCompactDetail = windowInfo.isCompactScreen || windowInfo.widthDp < 700.dp

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(if (isCompactDetail) 10.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header thông tin CTKM đang chọn + Nút gán món (tự xếp 2 hàng gọn trên điện thoại để không nhảy chữ)
            if (isCompactDetail) {
                Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📅 ${selectedKm.moTaThuApDung} • ⏳ ${selectedKm.moTaThoiHan}",
                            fontSize = 11.5.sp,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (canManage && showEditHeader) {
                            TextButton(
                                onClick = onEditHeader,
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("⚙️ Sửa lịch", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    if (canManage) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (selectedKm.chiTietMon.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onOpenBatchPercent,
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f).height(38.dp)
                                ) {
                                    Text(
                                        "🎚️ Đặt % tất cả",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Button(
                                onClick = onOpenAssignDishes,
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1.1f).height(38.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "Gán món KM",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🍽️ ${selectedKm.tenKm}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (canManage && showEditHeader) {
                                TextButton(
                                    onClick = onEditHeader,
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                    modifier = Modifier.height(24.dp)
                                ) {
                                    Text("⚙️ Sửa lịch & lượt", fontSize = 11.sp, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        Text(
                            text = "📅 ${selectedKm.moTaThuApDung}  •  ⏳ ${selectedKm.moTaThoiHan}  •  🎟️ ${selectedKm.moTaLuotApDung}",
                            fontSize = 11.sp,
                            color = PosColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (canManage) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (selectedKm.chiTietMon.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = onOpenBatchPercent,
                                    shape = RoundedCornerShape(9.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text("🎚️ Đặt % tất cả", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                }
                            }
                            Button(
                                onClick = onOpenAssignDishes,
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(9.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Gán món KM", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Dải trạng thái ngắn gọn 1 dòng thay cho đoạn giải thích dài
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (selectedKm.chiTietMon.isEmpty()) PosColors.Amber.copy(alpha = 0.10f) else PosColors.Emerald.copy(alpha = 0.09f),
                border = BorderStroke(
                    1.dp,
                    if (selectedKm.chiTietMon.isEmpty()) PosColors.Amber.copy(alpha = 0.3f) else PosColors.Emerald.copy(alpha = 0.25f)
                )
            ) {
                Text(
                    text = if (selectedKm.chiTietMon.isEmpty()) {
                        "🌐 Đang áp mặc định -${formatPhanTramKm(selectedKm.effectiveDefaultPercent)}% cho tất cả món"
                    } else {
                        "✅ Đã gán ${selectedKm.chiTietMon.size} món • Chạm vào ô '-X% ✏️' để đổi %"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (selectedKm.chiTietMon.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PosSearchField(
                        value = dishSearch,
                        onValueChange = { dishSearch = it },
                        placeholder = "Lọc tên món trong CTKM...",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (categories.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterPill(
                            label = "Tất cả (${selectedKm.chiTietMon.size})",
                            selected = dishCategory == "TAT_CA",
                            onClick = { dishCategory = "TAT_CA" }
                        )
                        categories.forEach { cat ->
                            val cnt = selectedKm.chiTietMon.count { it.loaiFood.equals(cat, ignoreCase = true) }
                            FilterPill(
                                label = "$cat ($cnt)",
                                selected = dishCategory.equals(cat, ignoreCase = true),
                                onClick = { dishCategory = if (dishCategory.equals(cat, ignoreCase = true)) "TAT_CA" else cat }
                            )
                        }
                    }
                }

                // Header bảng chỉ hiển thị trên màn hình rộng (màn hình di động dùng thẻ 2 dòng gọn gàng không bị bóp cột)
                if (!isCompactDetail) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("#", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted, modifier = Modifier.width(26.dp))
                            Text("Tên món & Nhóm", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted, modifier = Modifier.weight(1f))
                            Text("Giá gốc", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted, textAlign = TextAlign.End, modifier = Modifier.width(82.dp))
                            Text("% KM", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Emerald, textAlign = TextAlign.Center, modifier = Modifier.width(78.dp))
                            Text("Sau giảm", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextMuted, textAlign = TextAlign.End, modifier = Modifier.width(88.dp))
                            if (canManage) {
                                Spacer(modifier = Modifier.width(34.dp))
                            }
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(if (isCompactDetail) 6.dp else 4.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    itemsIndexed(filteredDishes, key = { _, item -> item.idFood }) { idx, ct ->
                        val rowHover = remember { MutableInteractionSource() }
                        val hovered by rowHover.collectIsHoveredAsState()
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .hoverable(rowHover),
                            shape = RoundedCornerShape(9.dp),
                            color = if (hovered) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.20f)
                            }
                        ) {
                            if (isCompactDetail) {
                                // Bố cục thẻ 2 dòng rộng thoáng cho Điện thoại / Màn hình gập
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "${idx + 1}. ${ct.tenFood}",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${groupThousands(ct.giaSauGiam)} đ",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = PosColors.Emerald,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (canManage) {
                                            IconButton(
                                                onClick = { onRemoveDish(ct) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Delete,
                                                    contentDescription = "Gỡ món",
                                                    tint = PosColors.Rose.copy(alpha = 0.85f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = "${groupThousands(ct.donGiaGoc)} đ",
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextMuted,
                                                textDecoration = TextDecoration.LineThrough,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            if (ct.loaiFood.isNotBlank()) {
                                                Text(
                                                    text = "• ${ct.loaiFood}",
                                                    fontSize = 11.sp,
                                                    color = PosColors.TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        Surface(
                                            modifier = if (canManage) {
                                                Modifier.clickable { onEditSingleDish(ct) }
                                            } else Modifier,
                                            shape = RoundedCornerShape(7.dp),
                                            color = PosColors.Rose.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.3f))
                                        ) {
                                            Text(
                                                text = if (canManage) "${ct.nhanPhanTram} ✏️" else ct.nhanPhanTram,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PosColors.Rose,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "${idx + 1}",
                                        fontSize = 12.sp,
                                        color = PosColors.TextMuted,
                                        modifier = Modifier.width(26.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = ct.tenFood,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = listOfNotNull(
                                                ct.loaiFood.takeIf { it.isNotBlank() },
                                                ct.dviTinh.takeIf { it.isNotBlank() },
                                                "Giảm ${groupThousands(ct.tienGiamMotDonVi)} đ/${ct.dviTinh.ifBlank { "phần" }}"
                                            ).joinToString(" • "),
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = "${groupThousands(ct.donGiaGoc)} đ",
                                        fontSize = 12.sp,
                                        color = PosColors.TextSecondary,
                                        textDecoration = TextDecoration.LineThrough,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.width(82.dp)
                                    )
                                    Box(
                                        modifier = Modifier.width(78.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            modifier = if (canManage) {
                                                Modifier.clickable { onEditSingleDish(ct) }
                                            } else Modifier,
                                            shape = RoundedCornerShape(7.dp),
                                            color = PosColors.Rose.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.3f))
                                        ) {
                                            Text(
                                                text = if (canManage) "${ct.nhanPhanTram} ✏️" else ct.nhanPhanTram,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PosColors.Rose,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${groupThousands(ct.giaSauGiam)} đ",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = PosColors.Emerald,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.width(88.dp)
                                    )
                                    if (canManage) {
                                        IconButton(
                                            onClick = { onRemoveDish(ct) },
                                            modifier = Modifier.size(30.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Gỡ món",
                                                tint = PosColors.Rose.copy(alpha = 0.8f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedKm.isGiamTienHoaDon) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("🎟️", fontSize = 30.sp)
                        Text(
                            text = "Phiếu giảm ${formatTien(selectedKm.giaTri)} / hóa đơn",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp,
                            color = PosColors.Emerald,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Áp trực tiếp lên tổng hóa đơn (tiền giờ + món), không cần gán món lẻ.",
                            fontSize = 12.5.sp,
                            color = PosColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("🍻  🍖  🥤", fontSize = 26.sp)
                        Text(
                            "Chưa gán món riêng",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center
                        )
                        if (canManage) {
                            Button(
                                onClick = onOpenAssignDishes,
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Gán món vào khuyến mãi", fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog Tạo / Sửa thông tin Chương trình Khuyến mãi (Lịch Thứ, Thời hạn, Giới hạn số lượt).
 */
@Composable
private fun DialogThemSuaKhuyenMai(
    editing: D_KHUYEN_MAI?,
    onDismiss: () -> Unit,
    onSave: suspend (D_KHUYEN_MAI, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var tenKm by remember { mutableStateOf(editing?.tenKm ?: "") }
    var maKm by remember { mutableStateOf(editing?.maKm ?: "") }
    var loaiGiam by remember { mutableStateOf(if (editing?.isGiamTienHoaDon == true) "SO_TIEN" else "PHAN_TRAM") }
    val isCashVoucher = loaiGiam == "SO_TIEN"
    var soTienGiamText by remember {
        mutableStateOf(
            if (editing?.isGiamTienHoaDon == true && editing.giaTri > 0.0) editing.giaTri.roundToLong().toString()
            else "50000"
        )
    }
    var ptMacDinhText by remember {
        mutableStateOf(
            editing?.effectiveDefaultPercent?.let { if (it > 0.0) formatPhanTramKm(it) else "10" } ?: "10"
        )
    }

    var khongThoiHan by remember { mutableStateOf(editing?.isKhongThoiHan ?: true) }
    var ngayBatDau by remember {
        mutableStateOf(
            editing?.ngayBatDau?.let { parseNgayVnToIso(it)?.let(::formatNgayVn) ?: it }.orEmpty()
                .ifBlank { formatNgayVn(todayIsoDate()) }
        )
    }
    var ngayKetThuc by remember {
        mutableStateOf(
            editing?.ngayKetThuc?.let { parseNgayVnToIso(it)?.let(::formatNgayVn) ?: it }.orEmpty()
                .ifBlank { formatNgayVn(congThangIso(todayIsoDate(), 1)) }
        )
    }

    var selectedThu by remember {
        val raw = editing?.thuApDung?.trim()?.uppercase().orEmpty()
        val initSet = if (raw.isEmpty() || raw == "ALL") {
            THU_OPTIONS.map { it.first }.toSet()
        } else {
            raw.split(",").map {
                val t = it.trim()
                if (t == "8" || t == "1") "CN" else t
            }.filter { it.isNotEmpty() }.toSet()
        }
        mutableStateOf(initSet)
    }

    var gioiHanLuot by remember { mutableStateOf((editing?.soLuotToiDa ?: 0) > 0) }
    var soLuotToiDaText by remember {
        mutableStateOf(if ((editing?.soLuotToiDa ?: 0) > 0) editing!!.soLuotToiDa.toString() else "50")
    }
    var donToiThieuText by remember {
        mutableStateOf(if ((editing?.donToiThieu ?: 0L) > 0L) editing!!.donToiThieu.toString() else "")
    }
    var ghiChu by remember { mutableStateOf(editing?.ghiChu ?: "") }
    var choPhepCongDon by remember { mutableStateOf(editing?.isChoPhepCongDon ?: false) }
    var trangThaiBat by remember { mutableStateOf(editing?.dangBat ?: true) }
    var isSaving by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    fun submitSave(openAssignAfter: Boolean) {
        val cleanName = tenKm.trim()
        if (cleanName.isBlank()) {
            localError = "Vui lòng nhập tên chương trình khuyến mãi!"
            return
        }
        val cashVal = soTienGiamText.filter { it.isDigit() }.take(10).toLongOrNull() ?: 0L
        val ptVal = ptMacDinhText.toSoDouble() ?: 0.0
        if (isCashVoucher) {
            if (cashVal <= 0L) {
                localError = "Vui lòng nhập số tiền giảm lớn hơn 0 đ (VD: 50000, 100000)!"
                return
            }
        } else {
            if (ptVal <= 0.0 || ptVal > 100.0) {
                localError = "Phần trăm mặc định phải từ 0.5% đến 100%!"
                return
            }
        }
        if (selectedThu.isEmpty()) {
            localError = "Vui lòng chọn ít nhất 1 ngày trong tuần!"
            return
        }
        val bdIso = if (khongThoiHan) "" else (parseNgayVnToIso(ngayBatDau) ?: "")
        val ktIso = if (khongThoiHan) "" else (parseNgayVnToIso(ngayKetThuc) ?: "")
        if (!khongThoiHan && (bdIso.isBlank() || ktIso.isBlank())) {
            localError = "Ngày bắt đầu / kết thúc không hợp lệ (nhập dạng dd/MM/yyyy)!"
            return
        }
        if (!khongThoiHan && ktIso < bdIso) {
            localError = "Ngày kết thúc không được nhỏ hơn ngày bắt đầu!"
            return
        }
        val maxLuot = if (gioiHanLuot) (soLuotToiDaText.filter { it.isDigit() }.take(7).toIntOrNull() ?: 0) else 0
        if (gioiHanLuot && maxLuot <= 0) {
            localError = "Vui lòng nhập số lượt tối đa lớn hơn 0 (hoặc tắt giới hạn lượt)!"
            return
        }

        val thuStr = if (selectedThu.size >= THU_OPTIONS.size) {
            "ALL"
        } else {
            THU_OPTIONS.map { it.first }.filter { it in selectedThu }.joinToString(",")
        }

        localError = null
        isSaving = true
        val effectiveOpenAssign = openAssignAfter && !isCashVoucher
        scope.launch {
            val kmObj = D_KHUYEN_MAI(
                idKm = editing?.idKm ?: 0L,
                maKm = maKm.trim(),
                tenKm = cleanName,
                ngayBatDau = bdIso,
                ngayKetThuc = ktIso,
                khongThoiHan = if (khongThoiHan) 1 else 0,
                thuApDung = thuStr,
                phanTramMacDinh = if (isCashVoucher) 0.0 else ptVal,
                soLuotToiDa = maxLuot,
                soLuotDaDung = editing?.soLuotDaDung ?: 0,
                donToiThieu = donToiThieuText.filter { it.isDigit() }.take(12).toLongOrNull() ?: 0L,
                trangThai = if (trangThaiBat) 1 else 0,
                ghiChu = ghiChu.trim(),
                soMonApDung = if (isCashVoucher) 0 else (editing?.soMonApDung ?: 0),
                chiTietMon = if (isCashVoucher) emptyList() else (editing?.chiTietMon ?: emptyList()),
                loaiGiam = loaiGiam,
                giaTri = if (isCashVoucher) cashVal.toDouble() else ptVal,
                phamVi = if (isCashVoucher) "TOAN_DON" else "THEO_MON",
                choPhepCongDon = if (choPhepCongDon) 1 else 0
            )
            onSave(kmObj, effectiveOpenAssign)
            isSaving = false
        }
    }

    val windowInfo = LocalWindowSizeInfo.current
    val isCompact = windowInfo.isCompactScreen

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(if (isCompact) 0.96f else 0.95f)
                .heightIn(max = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp))
                .systemBarsPadding()
                .imePadding(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isCompact) 14.dp else 18.dp,
                            vertical = if (isCompact) 10.dp else 14.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            editing == null && isCompact -> "🎁 Tạo khuyến mãi"
                            editing == null -> "🎁 Tạo Chương Trình Khuyến Mãi"
                            isCompact -> "✏️ Sửa khuyến mãi"
                            else -> "✏️ Sửa Chương Trình Khuyến Mãi"
                        },
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = if (isCompact) 15.5.sp else 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 6.dp)
                    )
                    IconButton(enabled = !isSaving, onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = if (isCompact) 14.dp else 18.dp,
                            vertical = if (isCompact) 10.dp else 14.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 12.dp)
                ) {
                    OutlinedTextField(
                        value = tenKm,
                        onValueChange = { tenKm = it },
                        label = { Text("Tên chương trình khuyến mãi *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        placeholder = {
                            Text(
                                if (isCashVoucher) "VD: Phiếu giảm 50k khách quen" else "VD: Khuyến mãi Đồ uống 5% - Món ăn 10%",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            onClick = { loaiGiam = "PHAN_TRAM" },
                            shape = RoundedCornerShape(10.dp),
                            color = if (!isCashVoucher) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(
                                if (!isCashVoucher) 1.5.dp else 1.dp,
                                if (!isCashVoucher) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "🏷️ Giảm % theo món",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (!isCashVoucher) MaterialTheme.colorScheme.primary else PosColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                        Surface(
                            onClick = { loaiGiam = "SO_TIEN" },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCashVoucher) PosColors.Emerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            border = BorderStroke(
                                if (isCashVoucher) 1.5.dp else 1.dp,
                                if (isCashVoucher) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "🎟️ Phiếu giảm tiền (HĐ)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isCashVoucher) PosColors.Emerald else PosColors.TextSecondary,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                            )
                        }
                    }

                    if (isCompact) {
                        OutlinedTextField(
                            value = maKm,
                            onValueChange = { maKm = it.uppercase() },
                            label = { Text("Mã KM (tự sinh nếu trống)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            placeholder = { Text(if (isCashVoucher) "VD: GIAM50K" else "VD: KMCUOI_TUAN") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (isCashVoucher) {
                            OutlinedTextField(
                                value = soTienGiamText,
                                onValueChange = { soTienGiamText = it.filter { c -> c.isDigit() }.take(10) },
                                label = { Text("Số tiền giảm / hóa đơn (đ) *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            OutlinedTextField(
                                value = ptMacDinhText,
                                onValueChange = { ptMacDinhText = filterDecimalInput(it) },
                                label = { Text("% Mặc định gợi ý *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = maKm,
                                onValueChange = { maKm = it.uppercase() },
                                label = { Text("Mã KM (tự sinh nếu trống)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text(if (isCashVoucher) "VD: GIAM50K" else "VD: KMCUOI_TUAN") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (isCashVoucher) {
                                OutlinedTextField(
                                    value = soTienGiamText,
                                    onValueChange = { soTienGiamText = it.filter { c -> c.isDigit() }.take(10) },
                                    label = { Text("Số tiền giảm / hóa đơn (đ) *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                OutlinedTextField(
                                    value = ptMacDinhText,
                                    onValueChange = { ptMacDinhText = filterDecimalInput(it) },
                                    label = { Text("% Mặc định gợi ý *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isCashVoucher) {
                            Text("Chọn nhanh:", fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                            QUICK_CASH_VOUCHERS.forEach { amt ->
                                val raw = amt.toString()
                                FilterPill(
                                    label = "-${amt / 1000L}k",
                                    selected = soTienGiamText == raw,
                                    color = PosColors.Emerald,
                                    onClick = { soTienGiamText = raw }
                                )
                            }
                        } else {
                            Text("Chọn nhanh %:", fontSize = 11.sp, color = PosColors.TextMuted, maxLines = 1, softWrap = false)
                            QUICK_PERCENTS.forEach { p ->
                                val lbl = formatPhanTramKm(p)
                                FilterPill(
                                    label = "-$lbl%",
                                    selected = ptMacDinhText == lbl,
                                    color = PosColors.Emerald,
                                    onClick = { ptMacDinhText = lbl }
                                )
                            }
                        }
                    }

                    // Lịch Thứ áp dụng trong tuần (giống Vaadin)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(if (isCompact) 10.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "📅 Ngày áp dụng trong tuần",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                THU_OPTIONS.forEach { (code, label) ->
                                    val checked = code in selectedThu
                                    FilterPill(
                                        label = if (checked) "✓ $label" else label,
                                        selected = checked,
                                        onClick = {
                                            selectedThu = if (checked) selectedThu - code else selectedThu + code
                                        }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { selectedThu = THU_OPTIONS.map { it.first }.toSet() },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("Tất cả", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                                OutlinedButton(
                                    onClick = { selectedThu = setOf("4", "6") },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("⭐ Thứ 4 & Thứ 6", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                                OutlinedButton(
                                    onClick = { selectedThu = setOf("2", "3", "4", "5", "6") },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("Thứ 2 - Thứ 6", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                                OutlinedButton(
                                    onClick = { selectedThu = setOf("7", "CN") },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) { Text("Cuối tuần (T7, CN)", fontSize = 11.sp, maxLines = 1, softWrap = false) }
                            }
                        }
                    }

                    // Thời hạn áp dụng
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(if (isCompact) 10.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCompact) {
                                    Text(
                                        text = if (khongThoiHan) "⏳ Không thời hạn" else "⏳ Theo khoảng ngày",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                                    )
                                    Switch(checked = khongThoiHan, onCheckedChange = { khongThoiHan = it })
                                } else {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text("⏳ Thời hạn chương trình", fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                                        Text(
                                            if (khongThoiHan) "Áp dụng vô thời hạn cho đến khi tắt" else "Chỉ áp dụng trong khoảng ngày bên dưới",
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Vô thời hạn", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                        Switch(checked = khongThoiHan, onCheckedChange = { khongThoiHan = it })
                                    }
                                }
                            }
                            if (!khongThoiHan) {
                                if (isCompact) {
                                    OutlinedTextField(
                                        value = ngayBatDau,
                                        onValueChange = { ngayBatDau = it },
                                        label = { Text("Từ ngày (dd/MM/yyyy)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = ngayKetThuc,
                                        onValueChange = { ngayKetThuc = it },
                                        label = { Text("Đến ngày (dd/MM/yyyy)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                        OutlinedTextField(
                                            value = ngayBatDau,
                                            onValueChange = { ngayBatDau = it },
                                            label = { Text("Từ ngày (dd/MM/yyyy)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = ngayKetThuc,
                                            onValueChange = { ngayKetThuc = it },
                                            label = { Text("Đến ngày (dd/MM/yyyy)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Giới hạn số lượt khuyến mãi (theo dõi còn bao nhiêu lượt)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(if (isCompact) 10.dp else 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        "🎟️ Giới hạn số lượt",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (!gioiHanLuot) {
                                            "Không giới hạn • Đã dùng: ${editing?.soLuotDaDung ?: 0}"
                                        } else {
                                            val maxL = soLuotToiDaText.toIntOrNull() ?: 0
                                            val used = editing?.soLuotDaDung ?: 0
                                            "Đã dùng: $used • Còn: ${(maxL - used).coerceAtLeast(0)} lượt"
                                        },
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Switch(checked = gioiHanLuot, onCheckedChange = { gioiHanLuot = it })
                            }
                            if (gioiHanLuot) {
                                OutlinedTextField(
                                    value = soLuotToiDaText,
                                    onValueChange = { soLuotToiDaText = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Số lượt tối đa *", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(10, 20, 50, 100, 200, 500).forEach { quota ->
                                        FilterPill(
                                            label = "$quota lượt",
                                            selected = soLuotToiDaText == quota.toString(),
                                            color = PosColors.Amber,
                                            onClick = { soLuotToiDaText = quota.toString() }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isCompact) {
                        OutlinedTextField(
                            value = donToiThieuText,
                            onValueChange = { donToiThieuText = it.filter { c -> c.isDigit() } },
                            label = { Text("Đơn tối thiểu (đ, 0 = mọi đơn)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            visualTransformation = MoneyThousandVisualTransformation,
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = ghiChu,
                            onValueChange = { ghiChu = it },
                            label = { Text("Ghi chú", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = donToiThieuText,
                                onValueChange = { donToiThieuText = it.filter { c -> c.isDigit() } },
                                label = { Text("Đơn tối thiểu (đ, 0 = mọi đơn)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                visualTransformation = MoneyThousandVisualTransformation,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ghiChu,
                                onValueChange = { ghiChu = it },
                                label = { Text("Ghi chú", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (choPhepCongDon) PosColors.AmberBg.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        border = BorderStroke(
                            1.dp,
                            if (choPhepCongDon) PosColors.Amber.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "🔗 Cho phép cộng dồn 2 tầng",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = if (choPhepCongDon) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Áp cùng 1 mã khác tầng (Tầng 1 Theo món + Tầng 2 Toàn đơn/Voucher tính trên phần còn lại).",
                                    fontSize = 11.sp,
                                    color = PosColors.TextMuted
                                )
                            }
                            Switch(checked = choPhepCongDon, onCheckedChange = { choPhepCongDon = it })
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Kích hoạt chương trình",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp)
                        )
                        Switch(checked = trangThaiBat, onCheckedChange = { trangThaiBat = it })
                    }

                    localError?.let { err ->
                        Text(err, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                if (isCompact) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (editing == null && !isCashVoucher) {
                            Button(
                                enabled = !isSaving,
                                onClick = { submitSave(openAssignAfter = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(42.dp)
                            ) {
                                Text(
                                    text = if (isSaving) "Đang lưu..." else "💾 Lưu & Gán món →",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = !isSaving,
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(0.85f).height(38.dp)
                                ) {
                                    Text("Hủy", maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    enabled = !isSaving,
                                    onClick = { submitSave(openAssignAfter = false) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1.15f).height(38.dp)
                                ) {
                                    Text("Chỉ lưu CTKM", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = !isSaving,
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(0.85f).height(40.dp)
                                ) {
                                    Text("Hủy", maxLines = 1, softWrap = false)
                                }
                                Button(
                                    enabled = !isSaving,
                                    onClick = { submitSave(openAssignAfter = false) },
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1.15f).height(40.dp)
                                ) {
                                    Text(
                                        text = if (isSaving) "Đang lưu..." else if (editing == null) "💾 Lưu phiếu giảm" else "💾 Lưu thay đổi",
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(enabled = !isSaving, onClick = onDismiss) {
                            Text("Hủy", maxLines = 1, softWrap = false)
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        if (editing == null && !isCashVoucher) {
                            OutlinedButton(
                                enabled = !isSaving,
                                onClick = { submitSave(openAssignAfter = false) }
                            ) {
                                Text("Lưu CTKM", maxLines = 1, softWrap = false)
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                enabled = !isSaving,
                                onClick = { submitSave(openAssignAfter = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
                            ) {
                                Text(
                                    if (isSaving) "Đang lưu..." else "💾 Lưu & Chọn Món Áp KM →",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            Button(
                                enabled = !isSaving,
                                onClick = { submitSave(openAssignAfter = false) },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text(
                                    if (isSaving) "Đang lưu..." else if (editing == null) "💾 Lưu phiếu giảm" else "💾 Lưu thay đổi",
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dialog Dò & Gán Món Vào Khuyến Mãi.
 * Hỗ trợ lọc nhóm (VD: Đồ uống -> áp 5% -> Chọn tiếp nhóm Món ăn -> áp 10%).
 */
@Composable
private fun DialogChonMonKhuyenMai(
    km: D_KHUYEN_MAI,
    menuList: List<D_FOOD_MON>,
    onDismiss: () -> Unit,
    onApplyDishes: suspend (List<Long>, Double, Boolean) -> Unit
) {
    val scope = rememberCoroutineScope()
    var searchKey by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("TAT_CA") }
    var onlyUnassigned by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var ptInput by remember {
        mutableStateOf(formatPhanTramKm(km.effectiveDefaultPercent.let { if (it > 0.0) it else 10.0 }))
    }
    var isApplying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val existingPtMap = remember(km.chiTietMon) {
        km.chiTietMon.associate { it.idFood to it.phanTram }
    }

    val categories = remember(menuList) {
        menuList.map { it.loai.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    val filteredDishes = remember(menuList, searchKey, selectedCategory, onlyUnassigned, existingPtMap) {
        menuList
            .filter { !onlyUnassigned || it.idFood !in existingPtMap }
            .filter { selectedCategory == "TAT_CA" || it.loai.equals(selectedCategory, ignoreCase = true) }
            .filter {
                searchKey.isBlank() ||
                    it.tenFood.containsVietnamese(searchKey) ||
                    it.loai.containsVietnamese(searchKey) ||
                    it.maFood.containsVietnamese(searchKey)
            }
    }

    val previewPt = (ptInput.toSoDouble() ?: 0.0).coerceIn(0.0, 100.0)

    fun applySelected(closeAfter: Boolean) {
        if (selectedIds.isEmpty()) {
            errorMsg = "Vui lòng tích chọn ít nhất 1 món trong danh sách!"
            return
        }
        val pt = ptInput.toSoDouble() ?: 0.0
        if (pt <= 0.0 || pt > 100.0) {
            errorMsg = "Mức % giảm phải nằm trong khoảng 0.5% - 100%!"
            return
        }
        errorMsg = null
        isApplying = true
        val idsToApply = selectedIds.toList()
        scope.launch {
            onApplyDishes(idsToApply, pt, closeAfter)
            if (!closeAfter) {
                selectedIds = emptySet()
            }
            isApplying = false
        }
    }

    val windowInfo = LocalWindowSizeInfo.current
    val isCompact = windowInfo.isCompactScreen

    Dialog(
        onDismissRequest = { if (!isApplying) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(0.96f)
                .fillMaxHeight(if (isCompact) 0.94f else 0.90f)
                .heightIn(max = (windowInfo.heightDp * 0.95f).coerceAtLeast(380.dp))
                .systemBarsPadding()
                .imePadding(),
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isCompact) 14.dp else 18.dp,
                            vertical = if (isCompact) 10.dp else 12.dp
                        ),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            if (isCompact) "🔍 Gán món: ${km.tenKm}" else "🔍 Dò & Gán Món Vào: ${km.tenKm}",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = if (isCompact) 15.sp else 16.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!isCompact) {
                            Text(
                                "Chọn nhóm món (VD: Đồ uống -> đặt 5% -> Áp & Chọn tiếp -> Món ăn -> đặt 10%)",
                                fontSize = 11.sp,
                                color = PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(enabled = !isApplying, onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Thanh lọc & tìm kiếm
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            horizontal = if (isCompact) 12.dp else 16.dp,
                            vertical = if (isCompact) 8.dp else 10.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PosSearchField(
                            value = searchKey,
                            onValueChange = { searchKey = it },
                            placeholder = if (isCompact) "Tìm tên món, nhóm..." else "Tìm tên món, mã món, nhóm...",
                            modifier = Modifier.weight(1f)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { onlyUnassigned = !onlyUnassigned }
                        ) {
                            Checkbox(
                                checked = onlyUnassigned,
                                onCheckedChange = { onlyUnassigned = it },
                                modifier = if (isCompact) Modifier.size(32.dp) else Modifier
                            )
                            Text(
                                "Chưa gán",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Các chip nhóm thực đơn
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterPill(
                            label = "Tất cả (${menuList.size})",
                            selected = selectedCategory == "TAT_CA",
                            onClick = { selectedCategory = "TAT_CA" }
                        )
                        categories.forEach { cat ->
                            val cnt = menuList.count { it.loai.equals(cat, ignoreCase = true) }
                            FilterPill(
                                label = "$cat ($cnt)",
                                selected = selectedCategory.equals(cat, ignoreCase = true),
                                onClick = {
                                    selectedCategory = if (selectedCategory.equals(cat, ignoreCase = true)) "TAT_CA" else cat
                                }
                            )
                        }
                    }

                    // Thanh chọn nhanh tất cả đang lọc
                    if (isCompact) {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        selectedIds = selectedIds + filteredDishes.map { it.idFood }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text(
                                        "☑️ Chọn tất cả (${filteredDishes.size})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (selectedIds.isNotEmpty()) {
                                    TextButton(
                                        onClick = { selectedIds = emptySet() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text(
                                            "Bỏ chọn (${selectedIds.size})",
                                            fontSize = 11.sp,
                                            color = PosColors.Rose,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Text(
                                "Đang chọn: ${selectedIds.size} món • Đã gán: ${existingPtMap.size} món",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        selectedIds = selectedIds + filteredDishes.map { it.idFood }
                                    },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text(
                                        "☑️ Chọn tất cả đang lọc (${filteredDishes.size})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                if (selectedIds.isNotEmpty()) {
                                    TextButton(
                                        onClick = { selectedIds = emptySet() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(30.dp)
                                    ) {
                                        Text(
                                            "Bỏ chọn (${selectedIds.size})",
                                            fontSize = 11.sp,
                                            color = PosColors.Rose,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Text(
                                "Đang chọn: ${selectedIds.size} món  •  Đã có trong KM: ${existingPtMap.size} món",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                // Danh sách món (card 2 dòng gọn trên di động, 1 hàng trên màn rộng)
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = if (isCompact) 12.dp else 16.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    items(filteredDishes, key = { it.idFood }) { m ->
                        val checked = m.idFood in selectedIds
                        val curPt = existingPtMap[m.idFood]
                        val rowHover = remember { MutableInteractionSource() }
                        val hovered by rowHover.collectIsHoveredAsState()
                        val giamPreview = ((m.donGia * previewPt) / 100.0).roundToLong()
                        val giaSauPreview = (m.donGia - giamPreview).coerceAtLeast(0L)

                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .hoverable(rowHover)
                                .clickable(interactionSource = rowHover, indication = null) {
                                    selectedIds = if (checked) selectedIds - m.idFood else selectedIds + m.idFood
                                },
                            shape = RoundedCornerShape(9.dp),
                            color = when {
                                checked -> PosColors.Emerald.copy(alpha = 0.11f)
                                hovered -> MaterialTheme.colorScheme.primary.copy(alpha = 0.06f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f)
                            }
                        ) {
                            if (isCompact) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { c ->
                                            selectedIds = if (c) selectedIds + m.idFood else selectedIds - m.idFood
                                        },
                                        modifier = Modifier.size(30.dp)
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = m.tenFood,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                                            )
                                            Text(
                                                text = if (previewPt > 0.0 && m.donGia > 0L) {
                                                    "${groupThousands(giaSauPreview)} đ"
                                                } else {
                                                    "${groupThousands(m.donGia)} đ"
                                                },
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (previewPt > 0.0 && m.donGia > 0L) PosColors.Emerald else PosColors.TextSecondary,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${m.loai} • ${groupThousands(m.donGia)} đ",
                                                fontSize = 11.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 6.dp)
                                            )
                                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                                if (curPt != null) {
                                                    MiniBadge("Đang -${formatPhanTramKm(curPt)}%", PosColors.Amber)
                                                } else if (previewPt > 0.0 && m.donGia > 0L) {
                                                    MiniBadge("-${formatPhanTramKm(previewPt)}%", PosColors.Emerald)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { c ->
                                            selectedIds = if (c) selectedIds + m.idFood else selectedIds - m.idFood
                                        }
                                    )
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = m.tenFood,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (curPt != null) {
                                                MiniBadge("Đang giảm -${formatPhanTramKm(curPt)}%", PosColors.Amber)
                                            }
                                        }
                                        Text(
                                            text = "${m.loai} • ${m.dviTinh}",
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "${groupThousands(m.donGia)} đ",
                                            fontSize = 12.sp,
                                            color = PosColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                        if (previewPt > 0.0 && m.donGia > 0L) {
                                            Text(
                                                text = "→ ${groupThousands(giaSauPreview)} đ (-${formatPhanTramKm(previewPt)}%)",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.Emerald,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Footer chọn % và nút Áp dụng
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f))
                        .padding(
                            horizontal = if (isCompact) 12.dp else 16.dp,
                            vertical = if (isCompact) 8.dp else 10.dp
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = ptInput,
                            onValueChange = { ptInput = filterDecimalInput(it) },
                            label = {
                                Text(
                                    if (isCompact) "% giảm" else "% giảm cho món đang chọn",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier.width(if (isCompact) 110.dp else 190.dp)
                        )
                        Row(
                            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            QUICK_PERCENTS.forEach { p ->
                                val lbl = formatPhanTramKm(p)
                                FilterPill(
                                    label = "-$lbl%",
                                    selected = ptInput == lbl,
                                    color = PosColors.Rose,
                                    onClick = { ptInput = lbl }
                                )
                            }
                        }
                    }

                    errorMsg?.let { err ->
                        Text(err, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    if (isCompact) {
                        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Button(
                                enabled = !isApplying && selectedIds.isNotEmpty(),
                                onClick = { applySelected(closeAfter = true) },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(40.dp)
                            ) {
                                Text(
                                    if (isApplying) "Đang lưu..." else "✅ Áp dụng (${selectedIds.size} món) & Xong",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 12.5.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    enabled = !isApplying,
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(0.75f).height(36.dp)
                                ) {
                                    Text("Đóng", fontSize = 12.sp, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    enabled = !isApplying && selectedIds.isNotEmpty(),
                                    onClick = { applySelected(closeAfter = false) },
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1.25f).height(36.dp)
                                ) {
                                    Text(
                                        "➕ Áp -${ptInput.ifBlank { "0" }}% & Chọn tiếp",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(enabled = !isApplying, onClick = onDismiss) {
                                Text("Đóng", maxLines = 1, softWrap = false)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    enabled = !isApplying && selectedIds.isNotEmpty(),
                                    onClick = { applySelected(closeAfter = false) }
                                ) {
                                    Text(
                                        "➕ Áp -${ptInput.ifBlank { "0" }}% & Chọn tiếp nhóm khác",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Button(
                                    enabled = !isApplying && selectedIds.isNotEmpty(),
                                    onClick = { applySelected(closeAfter = true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
                                ) {
                                    Text(
                                        if (isApplying) "Đang lưu..." else "✅ Áp dụng (${selectedIds.size} món) & Xong",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        softWrap = false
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
private fun DialogSuaPhanTramMotMon(
    kmName: String,
    ct: D_KHUYEN_MAI_CTIET,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var ptText by remember { mutableStateOf(formatPhanTramKm(ct.phanTram)) }
    val ptVal = (ptText.toSoDouble() ?: 0.0).coerceIn(0.0, 100.0)
    val giamMoi = ((ct.donGiaGoc * ptVal) / 100.0).roundToLong()
    val giaMoi = (ct.donGiaGoc - giamMoi).coerceAtLeast(0L)

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.systemBarsPadding().imePadding(),
        title = { Text("✏️ Chỉnh % khuyến mãi riêng cho món", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${ct.tenFood}  •  CTKM: $kmName", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Giá gốc: ${groupThousands(ct.donGiaGoc)} đ / ${ct.dviTinh.ifBlank { "phần" }}", fontSize = 12.sp, color = PosColors.TextMuted)
                OutlinedTextField(
                    value = ptText,
                    onValueChange = { ptText = filterDecimalInput(it) },
                    label = { Text("Mức % giảm (nhập 0 để gỡ khỏi KM)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(3.0, 5.0, 8.0, 10.0, 15.0, 20.0, 25.0, 30.0, 50.0).forEach { p ->
                        val lbl = formatPhanTramKm(p)
                        FilterPill(
                            label = "-$lbl%",
                            selected = ptText == lbl,
                            color = PosColors.Rose,
                            onClick = { ptText = lbl }
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = PosColors.Emerald.copy(alpha = 0.10f)
                ) {
                    Text(
                        text = "Giá sau giảm: ${groupThousands(giaMoi)} đ (giảm ${groupThousands(giamMoi)} đ)",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        color = PosColors.Emerald,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm((ptText.toSoDouble() ?: 0.0).coerceIn(0.0, 100.0)) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Lưu %", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Hủy", maxLines = 1, softWrap = false) }
        }
    )
}
@Composable
private fun DialogDatNhanhPhanTramTatCa(
    km: D_KHUYEN_MAI,
    onDismiss: () -> Unit,
    onConfirm: (Double) -> Unit
) {
    var ptText by remember { mutableStateOf(formatPhanTramKm(km.effectiveDefaultPercent.let { if (it > 0.0) it else 10.0 })) }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.systemBarsPadding().imePadding(),
        title = {
            Text(
                "🎚️ Đặt % đồng loạt",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Áp dụng cùng một mức % cho toàn bộ ${km.chiTietMon.size} món đã gán trong \"${km.tenKm}\":",
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = ptText,
                    onValueChange = { ptText = filterDecimalInput(it) },
                    label = { Text("Phần trăm giảm (%)", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QUICK_PERCENTS.forEach { p ->
                        val lbl = formatPhanTramKm(p)
                        FilterPill(
                            label = "-$lbl%",
                            selected = ptText == lbl,
                            color = PosColors.Rose,
                            onClick = { ptText = lbl }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = (ptText.toSoDouble() ?: 0.0) in 0.5..100.0,
                onClick = { onConfirm(ptText.toSoDouble() ?: 10.0) }
            ) {
                Text("Áp (${km.chiTietMon.size} món)", maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) { Text("Hủy", maxLines = 1, softWrap = false) }
        }
    )
}

/**
 * Nút gọn mở danh sách Chương trình Khuyến mãi (thay cho dãy chip khi có nhiều CTKM),
 * kèm xem trước chính xác số tiền sẽ được giảm cho từng CTKM trước khi bấm chọn.
 */
@Composable
fun KhuyenMaiPickerButton(
    activePromos: List<D_KHUYEN_MAI>,
    selectedKmId: Long = 0L,
    selectedKmIds: List<Long> = if (selectedKmId > 0L) listOf(selectedKmId) else emptyList(),
    subtotalBeforePromo: Long,
    currentDiscountMoney: Long,
    appliedKmLabel: String = "",
    enabled: Boolean = true,
    repository: SanRepository? = null,
    menuList: List<D_FOOD_MON> = emptyList(),
    previewDiscountForPromo: (D_KHUYEN_MAI) -> Long,
    previewStacked: ((List<D_KHUYEN_MAI>) -> StackedPromoCalculation)? = null,
    onSelectPromo: (Long) -> Unit = {},
    onSelectPromos: ((List<Long>) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var showPickerDialog by remember { mutableStateOf(false) }
    val effectiveSelectedIds = remember(selectedKmId, selectedKmIds) {
        selectedKmIds.filter { it > 0L }.distinct().ifEmpty {
            if (selectedKmId > 0L) listOf(selectedKmId) else emptyList()
        }
    }
    val selectedKms = remember(activePromos, effectiveSelectedIds) {
        effectiveSelectedIds.mapNotNull { id -> activePromos.firstOrNull { it.idKm == id } }
    }
    val hasApplied = effectiveSelectedIds.isNotEmpty() || currentDiscountMoney > 0L
    val resolvedLabel = appliedKmLabel.ifBlank {
        selectedKms.joinToString(" + ") { it.tenKm }
    }.ifBlank { "Khuyến mãi" }

    Surface(
        onClick = { if (enabled) showPickerDialog = true },
        enabled = enabled,
        shape = RoundedCornerShape(10.dp),
        color = if (hasApplied) PosColors.AmberBg.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            width = 1.dp,
            color = if (hasApplied) PosColors.Amber.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (hasApplied) PosColors.Amber.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
            ) {
                Icon(
                    imageVector = Icons.Default.CardGiftcard,
                    contentDescription = "Áp khuyến mãi",
                    tint = if (hasApplied) PosColors.Amber else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(6.dp).size(16.dp)
                )
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = if (hasApplied) "Đang áp: $resolvedLabel" else "Áp dụng khuyến mãi",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasApplied) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (hasApplied) {
                        val stackTag = if (effectiveSelectedIds.size >= 2) " (Cộng dồn 2 tầng)" else ""
                        "Giảm: -${formatMoney(currentDiscountMoney)}$stackTag • Bấm để đổi"
                    } else {
                        "Hiện có ${activePromos.size} chương trình khả dụng • Bấm để chọn"
                    },
                    fontSize = 11.sp,
                    color = if (hasApplied) PosColors.Amber else PosColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (hasApplied && enabled) {
                IconButton(
                    onClick = {
                        if (onSelectPromos != null) onSelectPromos(emptyList()) else onSelectPromo(0L)
                    },
                    modifier = Modifier.size(26.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Bỏ khuyến mãi",
                        tint = PosColors.Rose,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                    tint = PosColors.TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }

    if (showPickerDialog) {
        KhuyenMaiPickerDialog(
            activePromos = activePromos,
            selectedKmIds = effectiveSelectedIds,
            subtotalBeforePromo = subtotalBeforePromo,
            repository = repository,
            menuList = menuList,
            previewDiscountForPromo = previewDiscountForPromo,
            previewStacked = previewStacked,
            onSelectPromos = { ids ->
                showPickerDialog = false
                if (onSelectPromos != null) onSelectPromos(ids) else onSelectPromo(ids.firstOrNull() ?: 0L)
            },
            onDismiss = { showPickerDialog = false }
        )
    }
}

@Composable
fun KhuyenMaiPickerDialog(
    activePromos: List<D_KHUYEN_MAI>,
    selectedKmId: Long = 0L,
    selectedKmIds: List<Long> = if (selectedKmId > 0L) listOf(selectedKmId) else emptyList(),
    subtotalBeforePromo: Long,
    repository: SanRepository? = null,
    menuList: List<D_FOOD_MON> = emptyList(),
    previewDiscountForPromo: (D_KHUYEN_MAI) -> Long,
    previewStacked: ((List<D_KHUYEN_MAI>) -> StackedPromoCalculation)? = null,
    onSelectPromo: (Long) -> Unit = {},
    onSelectPromos: ((List<Long>) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isCompact = windowInfo.isCompactScreen
    var search by remember { mutableStateOf("") }
    var showQuickAddKmDialog by remember { mutableStateOf(false) }
    var quickAssignKm by remember { mutableStateOf<D_KHUYEN_MAI?>(null) }
    var quickAddNotice by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val promoById = remember(activePromos) { activePromos.associateBy { it.idKm } }

    // Chỉ hiện nút Thêm mới trên Desktop và khi user là Quản trị / được phân quyền Quản lý danh mục
    val canQuickAddPromo = windowInfo.isDesktopPlatform &&
        repository != null &&
        com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val resolvedMenuList = remember(menuList, repository) {
        menuList.ifEmpty { repository?.menuList?.value.orEmpty() }
    }

    val initialIds = remember(selectedKmId, selectedKmIds) {
        selectedKmIds.filter { it > 0L }.distinct().ifEmpty {
            if (selectedKmId > 0L) listOf(selectedKmId) else emptyList()
        }
    }
    var draftSelectedIds by remember(initialIds) { mutableStateOf(initialIds) }

    val supportsMultiStack = remember(activePromos, onSelectPromos) {
        onSelectPromos != null &&
            activePromos.any { it.isTangMon && it.isChoPhepCongDon } &&
            activePromos.any { it.isTangHoaDon && it.isChoPhepCongDon }
    }

    val filteredPromos = remember(activePromos, search) {
        val q = search.trim()
        val base = if (q.isBlank()) activePromos
        else activePromos.filter { it.tenKm.containsVietnamese(q) || it.maKm.containsVietnamese(q) }
        base.sortedWith(compareBy<D_KHUYEN_MAI> { it.tangKhuyenMai }.thenByDescending { it.isChoPhepCongDon })
    }

    val draftSelectedPromos = remember(draftSelectedIds, promoById) {
        draftSelectedIds.mapNotNull { promoById[it] }
    }
    val draftCalc = remember(draftSelectedPromos, subtotalBeforePromo) {
        if (previewStacked != null) {
            previewStacked(draftSelectedPromos)
        } else {
            val t1 = draftSelectedPromos.firstOrNull { it.isTangMon }
            val t2 = draftSelectedPromos.firstOrNull { it.isTangHoaDon }
            val g1 = t1?.let { previewDiscountForPromo(it).coerceIn(0L, subtotalBeforePromo) } ?: 0L
            val conSau1 = (subtotalBeforePromo - g1).coerceAtLeast(0L)
            val g2 = t2?.let {
                if (g1 > 0L) it.tinhTienGiamTang2TrenNen(conSau1)
                else previewDiscountForPromo(it).coerceIn(0L, subtotalBeforePromo)
            } ?: 0L
            StackedPromoCalculation(tier1Km = t1, tier2Km = t2, giamTang1 = g1, giamTang2 = g2)
        }
    }

    fun applySelection(ids: List<Long>) {
        if (onSelectPromos != null) onSelectPromos(ids) else onSelectPromo(ids.firstOrNull() ?: 0L)
    }

    fun handlePromoTap(km: D_KHUYEN_MAI) {
        if (!supportsMultiStack) {
            val next = if (km.idKm in draftSelectedIds) emptyList() else listOf(km.idKm)
            applySelection(next)
            return
        }
        val current = draftSelectedIds.mapNotNull { promoById[it] }
        if (current.any { it.idKm == km.idKm }) {
            draftSelectedIds = current.filterNot { it.idKm == km.idKm }.map { it.idKm }
            return
        }
        val otherTierSelected = current.firstOrNull { it.tangKhuyenMai != km.tangKhuyenMai }
        draftSelectedIds = if (otherTierSelected != null && canStackTwoPromos(otherTierSelected, km)) {
            listOf(otherTierSelected, km).sortedBy { it.tangKhuyenMai }.map { it.idKm }
        } else {
            listOf(km.idKm)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(if (isCompact) 0.96f else 0.94f)
                .heightIn(max = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp))
                .padding(vertical = 8.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(if (isCompact) 14.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.CardGiftcard,
                        contentDescription = null,
                        tint = PosColors.Amber,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                        Text(
                            text = if (isCompact) "Chọn Khuyến mãi" else "Chọn Chương trình Khuyến mãi",
                            fontSize = if (isCompact) 15.sp else 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("Tạm tính trước giảm: ${formatMoney(subtotalBeforePromo)}")
                                if (supportsMultiStack) append(" • Hỗ trợ cộng dồn 2 tầng")
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                // Thanh tìm kiếm gọn 38.dp cùng hàng nút "+ Thêm mới" (chỉ hiện trên Desktop với user quản trị / được phân quyền)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PosSearchField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = "Tìm tên hoặc mã khuyến mãi...",
                        modifier = Modifier.weight(1f)
                    )
                    if (canQuickAddPromo) {
                        Button(
                            onClick = {
                                quickAddNotice = null
                                showQuickAddKmDialog = true
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.height(38.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Thêm mới",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                quickAddNotice?.let { (isOk, msg) ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = (if (isOk) PosColors.Emerald else PosColors.Rose).copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, (if (isOk) PosColors.Emerald else PosColors.Rose).copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isOk) PosColors.EmeraldDark else PosColors.Rose,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(max = (windowInfo.heightDp * 0.56f).coerceAtLeast(200.dp))
                        .smartphoneVerticalDrag(listState),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Tùy chọn Bỏ áp dụng
                    item(key = "km_none") {
                        val isNone = draftSelectedIds.isEmpty()
                        Surface(
                            onClick = {
                                if (supportsMultiStack) draftSelectedIds = emptyList()
                                else applySelection(emptyList())
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isNone) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                width = if (isNone) 1.5.dp else 1.dp,
                                color = if (isNone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        "Không áp dụng khuyến mãi",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "Giữ nguyên đơn giá bán hiện tại",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatMoney(subtotalBeforePromo),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.TextMuted,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    if (filteredPromos.isEmpty()) {
                        item(key = "km_empty") {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "Không tìm thấy chương trình khuyến mãi phù hợp.",
                                    fontSize = 12.5.sp,
                                    color = PosColors.TextMuted
                                )
                            }
                        }
                    } else {
                        items(filteredPromos, key = { it.idKm }) { km ->
                            val isSelected = km.idKm in draftSelectedIds
                            // Nếu đang chọn KM Tầng 1 cộng dồn và xét KM Tầng 2 cộng dồn -> xem trước chính xác trên phần còn lại sau Tầng 1!
                            val selectedTier1 = draftSelectedPromos.firstOrNull { it.isTangMon }
                            val isWaterfallTier2 = km.isTangHoaDon &&
                                selectedTier1 != null &&
                                canStackTwoPromos(selectedTier1, km) &&
                                draftCalc.giamTang1 > 0L
                            val baseForThisKm = if (isWaterfallTier2) {
                                (subtotalBeforePromo - draftCalc.giamTang1).coerceAtLeast(0L)
                            } else {
                                subtotalBeforePromo
                            }
                            val previewDiscount = remember(km, baseForThisKm, isWaterfallTier2) {
                                if (isWaterfallTier2) {
                                    km.tinhTienGiamTang2TrenNen(baseForThisKm)
                                } else {
                                    previewDiscountForPromo(km).coerceIn(0L, subtotalBeforePromo)
                                }
                            }
                            val afterMoney = (baseForThisKm - previewDiscount).coerceAtLeast(0L)
                            val canReduce = previewDiscount > 0L

                            Surface(
                                onClick = { handlePromoTap(km) },
                                shape = RoundedCornerShape(12.dp),
                                color = when {
                                    isSelected -> PosColors.AmberBg.copy(alpha = 0.72f)
                                    canReduce -> MaterialTheme.colorScheme.surface
                                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.8.dp else 1.dp,
                                    color = if (isSelected) PosColors.Amber else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = km.tenKm,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            StatusPill(
                                                text = km.nhanMucGiam,
                                                color = PosColors.Amber,
                                                filled = isSelected,
                                                fontSize = 10f
                                            )
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            StatusPill(
                                                text = if (km.isTangMon) "Tầng 1" else "Tầng 2",
                                                color = if (km.isTangMon) PosColors.Blue else PosColors.Navy,
                                                filled = false,
                                                fontSize = 9.5f
                                            )
                                            if (km.isChoPhepCongDon) {
                                                StatusPill(
                                                    text = "Cộng dồn",
                                                    color = PosColors.Emerald,
                                                    filled = false,
                                                    fontSize = 9.5f
                                                )
                                            }
                                            val detailNote = buildString {
                                                if (km.donToiThieu > 0L) append("Min ${formatMoney(km.donToiThieu)}")
                                                if (km.isGioiHanLuot) {
                                                    if (isNotEmpty()) append(" • ")
                                                    append("Còn ${km.soLuotConLai}")
                                                }
                                            }
                                            if (detailNote.isNotBlank()) {
                                                Text(
                                                    text = detailNote,
                                                    fontSize = 10.5.sp,
                                                    color = PosColors.TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        if (canReduce) {
                                            Text(
                                                text = "-${formatMoney(previewDiscount)}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = PosColors.EmeraldDark,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = if (isWaterfallTier2) "Sau T1 → ${formatMoney(afterMoney)}" else "Còn ${formatMoney(afterMoney)}",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        } else {
                                            Text(
                                                text = "Giảm 0 đ",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = if (km.donToiThieu > baseForThisKm) "Chưa đủ tối thiểu" else "Chưa khớp món",
                                                fontSize = 10.5.sp,
                                                color = PosColors.TextMuted,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Thanh xem trước cộng dồn 2 tầng & nút Áp dụng (khi có CTKM hỗ trợ cộng dồn 2 tầng)
                if (supportsMultiStack) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val totalReduced = draftCalc.tongGiam.coerceIn(0L, subtotalBeforePromo)
                    val finalAfterAll = (subtotalBeforePromo - totalReduced).coerceAtLeast(0L)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when {
                                    draftCalc.giamTang1 > 0L && draftCalc.giamTang2 > 0L ->
                                        "T1 (-${formatMoney(draftCalc.giamTang1)}) + T2 (-${formatMoney(draftCalc.giamTang2)}) = -${formatMoney(totalReduced)}"
                                    totalReduced > 0L ->
                                        "Tổng giảm: -${formatMoney(totalReduced)}"
                                    else -> "Chưa chọn khuyến mãi"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (totalReduced > 0L) PosColors.Amber else PosColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Thực thu tạm tính: ${formatMoney(finalAfterAll)}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Button(
                            onClick = { applySelection(draftSelectedIds) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (draftSelectedIds.isEmpty()) PosColors.Slate else PosColors.Navy
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            modifier = Modifier.height(40.dp)
                        ) {
                            Text(
                                text = if (draftSelectedIds.isEmpty()) "Bỏ KM" else "Áp dụng (${draftSelectedIds.size})",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQuickAddKmDialog && canQuickAddPromo && repository != null) {
        DialogThemSuaKhuyenMai(
            editing = null,
            onDismiss = { showQuickAddKmDialog = false },
            onSave = { km, openAssignAfterSave ->
                val res = repository.saveKhuyenMai(km)
                res.onSuccess { saved ->
                    showQuickAddKmDialog = false
                    quickAddNotice = true to "✅ Đã thêm khuyến mãi '${saved.tenKm}'."
                    if (openAssignAfterSave && !saved.isGiamTienHoaDon) {
                        quickAssignKm = saved
                    }
                }.onFailure { err ->
                    quickAddNotice = false to (err.message ?: "Không thể lưu chương trình khuyến mãi!")
                }
            }
        )
    }

    val targetAssign = quickAssignKm
    if (targetAssign != null && canQuickAddPromo && repository != null) {
        DialogChonMonKhuyenMai(
            km = targetAssign,
            menuList = resolvedMenuList,
            onDismiss = { quickAssignKm = null },
            onApplyDishes = { foodIds, pt, closeAfterApply ->
                val res = repository.ganMonVaoKhuyenMai(targetAssign.idKm, foodIds, pt)
                res.onSuccess { updated ->
                    quickAddNotice = true to "✅ Đã gán ${foodIds.size} món (-${formatPhanTramKm(pt)}%) cho '${updated.tenKm}'."
                    if (closeAfterApply) quickAssignKm = null else quickAssignKm = updated
                }.onFailure { err ->
                    quickAddNotice = false to (err.message ?: "Không thể gán món khuyến mãi!")
                }
            }
        )
    }
}
