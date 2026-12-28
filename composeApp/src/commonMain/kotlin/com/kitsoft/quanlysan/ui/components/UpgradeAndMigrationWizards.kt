package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.*
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.data.local.SqliteBackupManager
import com.kitsoft.quanlysan.model.InitialStockInputItem
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.PosCard
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

/**
 * Thẻ Nâng cấp Chuyển đổi Mô hình Kinh doanh (Shop <-> Cà phê / Sân bãi) & Bật Quản lý Kho XNT (Chốt tồn đầu kỳ).
 */
@Composable
fun UpgradeModelAndKhoQuickCard(
    repository: SanRepository?,
    onOpenMigrationDialog: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    var showModelWizard by remember { mutableStateOf(false) }
    var showInitialStockWizard by remember { mutableStateOf(false) }

    PosCard(
        containerColor = MaterialTheme.colorScheme.surface,
        borderWidth = 0.dp,
        elevation = 3.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PosColors.Blue.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🚀", fontSize = 17.sp)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Nâng cấp Mô hình • Chốt tồn Kho XNT • Chuyển sang máy mới",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Giữ nguyên 100% lịch sử doanh thu, hóa đơn & sổ chi phí khi mở rộng quy mô hoặc đổi máy tính thu ngân.",
                        fontSize = 11.5.sp,
                        color = PosColors.TextMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { showModelWizard = true },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Blue),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(42.dp)
                ) {
                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Đổi Loại hình & Dữ liệu mẫu", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }

                OutlinedButton(
                    onClick = { showInitialStockWizard = true },
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.6f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f).height(42.dp)
                ) {
                    Icon(Icons.Default.Inventory, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Chốt Tồn Đầu Kỳ Kho XNT", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }

            OutlinedButton(
                onClick = onOpenMigrationDialog,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth().height(42.dp)
            ) {
                Icon(Icons.Default.Devices, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Chuyển toàn bộ Dữ liệu sang Máy tính mới (Wi-Fi LAN / File)", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (showModelWizard) {
        DialogChuyenDoiMoHinhKinhDoanh(
            repository = repository,
            onDismiss = { showModelWizard = false },
            onCompleted = { msg ->
                showModelWizard = false
                onShowFlash("ĐÃ CHUYỂN ĐỔI MÔ HÌNH", msg)
            }
        )
    }

    if (showInitialStockWizard) {
        DialogChotTonDauKyKho(
            repository = repository,
            onDismiss = { showInitialStockWizard = false },
            onCompleted = { msg ->
                showInitialStockWizard = false
                onShowFlash("ĐÃ CHỐT TỒN ĐẦU KỲ", msg)
            }
        )
    }
}

@Composable
fun DialogChuyenDoiMoHinhKinhDoanh(
    repository: SanRepository?,
    onDismiss: () -> Unit,
    onCompleted: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val currentModel = AppConfig.businessModel
    var targetModel by remember {
        mutableStateOf(
            if (currentModel.isRetailShop) BusinessModel.CAFE_QUAN_AN else BusinessModel.SHOP_QUAN_AO
        )
    }
    var loadSamplePresetJson by remember { mutableStateOf(true) }
    var mapShopStock by remember { mutableStateOf(true) }
    var tablesCountStr by remember { mutableStateOf("10") }
    var hourlyPriceStr by remember { mutableStateOf("60000") }
    var switchToProMode by remember { mutableStateOf(true) }
    var isRunning by remember { mutableStateOf(false) }
    var errMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isRunning) onDismiss() },
        modifier = Modifier.systemBarsPadding().imePadding(),
        title = {
            Text("🔄 Nâng cấp / Chuyển đổi Mô hình Kinh doanh", fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = PosColors.EmeraldBg,
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "✅ An toàn dữ liệu: Hệ thống tự tạo 1 bản sao lưu trước khi chuyển và GIỮ NGUYÊN 100% hóa đơn cũ, doanh thu, nhân viên & sổ chi phí!",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = PosColors.EmeraldDark,
                        modifier = Modifier.padding(10.dp)
                    )
                }

                Text("Mô hình hiện tại: ${currentModel.icon} ${currentModel.title}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text("Chọn mô hình muốn chuyển sang:", fontSize = 12.sp, color = PosColors.TextSecondary)

                BusinessModel.entries.forEach { bm ->
                    val sel = targetModel == bm
                    Surface(
                        onClick = { targetModel = bm },
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                        border = BorderStroke(if (sel) 1.6.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            RadioButton(selected = sel, onClick = { targetModel = bm })
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${bm.icon} ${bm.title}", fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
                                Text(bm.description, fontSize = 11.5.sp, color = PosColors.TextMuted)
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { loadSamplePresetJson = !loadSamplePresetJson },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = loadSamplePresetJson, onCheckedChange = { loadSamplePresetJson = it })
                    Text(
                        text = "Nạp danh sách ${targetModel.unitLower}, mặt hàng & giá mẫu từ file JSON (${targetModel.presetJsonFile})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (!targetModel.isRetailShop) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { mapShopStock = !mapShopStock },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = mapShopStock, onCheckedChange = { mapShopStock = it })
                        Text(
                            text = "Tự động chuyển tồn kho hàng sẵn có sang Vật tư & Định lượng 1-1",
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (!loadSamplePresetJson) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedTextField(
                                value = tablesCountStr,
                                onValueChange = { tablesCountStr = it.filter { ch -> ch.isDigit() } },
                                label = { Text("Số ${targetModel.unitLower} khởi tạo (nếu chưa có)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (targetModel == BusinessModel.SAN_THE_THAO) {
                                OutlinedTextField(
                                    value = hourlyPriceStr,
                                    onValueChange = { hourlyPriceStr = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Giá giờ mặc định (đ/h)") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().clickable { switchToProMode = !switchToProMode },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(checked = switchToProMode, onCheckedChange = { switchToProMode = it })
                    Text(
                        text = "Bật luôn Chế độ Chuyên nghiệp (có Quản lý Kho XNT, Tạm thu & Báo cáo nâng cao)",
                        fontSize = 12.sp
                    )
                }

                if (errMsg != null) {
                    Text(errMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isRunning = true
                    errMsg = null
                    scope.launch {
                        try {
                            // 1. Tự động sao lưu trước khi chuyển đổi
                            runCatching { SqliteBackupManager.backupToLocalDevice() }
                            // 2. Chuyển đổi dữ liệu giữ nguyên lịch sử
                            val stats = LocalSqliteService.chuyenDoiMoHinhNangCao(
                                targetModel = targetModel,
                                mapShopStockToVatTu = mapShopStock,
                                createTablesCount = tablesCountStr.toIntOrNull() ?: 8,
                                defaultHourlyPrice = hourlyPriceStr.toLongOrNull() ?: 60_000L,
                                loadSamplePresetFromJson = loadSamplePresetJson
                            )
                            AppConfig.updateBusinessModel(targetModel)
                            ThemePreferences.saveLayoutAndUnit(
                                ThemePreferences.gridColumns,
                                targetModel.unitTitle,
                                targetModel.unitLower
                            )
                            if (switchToProMode) {
                                OperatingMode.applyPreset(CheDoVanHanh.CHUYEN_NGHIEP)
                            }
                            repository?.refreshData()
                            KhoRepository.refreshAll()
                            onCompleted("Đã chuyển sang ${targetModel.title} (${stats.sanCount} ${targetModel.unitLower}, bảo toàn ${stats.paidInvoiceCount} HĐ lịch sử)!")
                        } catch (e: Exception) {
                            errMsg = e.message ?: "Lỗi khi chuyển đổi mô hình!"
                        } finally {
                            isRunning = false
                        }
                    }
                },
                enabled = !isRunning,
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
            ) {
                Text(if (isRunning) "Đang chuyển..." else "Xác nhận Chuyển đổi", fontWeight = FontWeight.ExtraBold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isRunning) { Text("Hủy") }
        }
    )
}

@Composable
fun DialogChotTonDauKyKho(
    repository: SanRepository?,
    onDismiss: () -> Unit,
    onCompleted: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isShop = AppConfig.isShopMode
    val menuList by (repository?.menuList ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())).collectAsState()
    val vatTuList by KhoRepository.vatTuList.collectAsState()

    LaunchedEffect(Unit) {
        KhoRepository.refreshAll()
        repository?.refreshMenu()
    }

    val tonEdits = remember { mutableStateMapOf<Long, String>() }
    val giaEdits = remember { mutableStateMapOf<Long, String>() }
    var searchKey by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    data class StockRow(val id: Long, val ten: String, val dvt: String, val currentTon: Double, val currentGiaVon: Long)

    val rows = remember(isShop, menuList, vatTuList, searchKey) {
        val raw = if (isShop) {
            menuList.map { StockRow(it.idFood, it.tenFood, it.dviTinh.ifBlank { "cái" }, it.slTon.coerceAtLeast(0.0), it.giaVon) }
        } else {
            vatTuList.filter { it.dangDung }.map { StockRow(it.idVtu, it.tenVtu, it.dviTinh, it.slTon.coerceAtLeast(0.0), it.donGia.toLong()) }
        }
        if (searchKey.isBlank()) raw else raw.filter { it.ten.containsVietnamese(searchKey) }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.WIDE.desktopMaxWidth).fillMaxWidth(0.95f).heightIn(max = 680.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "📦 Khai báo Tồn Đầu Kỳ & Giá Vốn (Kích hoạt Kho Xuất-Nhập-Tồn)",
                            fontSize = 15.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (isShop) "Nhập số lượng tồn thực tế và giá vốn nhập của từng mặt hàng:"
                            else "Nhập số lượng tồn thực tế và đơn giá vốn của từng nguyên vật liệu trong kho:",
                            fontSize = 12.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    IconButton(onClick = { if (!isSaving) onDismiss() }) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng")
                    }
                }

                OutlinedTextField(
                    value = searchKey,
                    onValueChange = { searchKey = it },
                    placeholder = { Text("Tìm nhanh mặt hàng / nguyên vật liệu...") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(rows, key = { it.id }) { r ->
                        val tonVal = tonEdits[r.id] ?: if (r.currentTon == r.currentTon.toLong().toDouble()) r.currentTon.toLong().toString() else r.currentTon.toString()
                        val giaVal = giaEdits[r.id] ?: r.currentGiaVon.toString()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(r.ten, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("ĐVT: ${r.dvt}", fontSize = 11.sp, color = PosColors.TextMuted)
                                }
                                OutlinedTextField(
                                    value = tonVal,
                                    onValueChange = { tonEdits[r.id] = it.filter { ch -> ch.isDigit() || ch == '.' } },
                                    label = { Text("SL Tồn", fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(115.dp)
                                )
                                OutlinedTextField(
                                    value = giaVal,
                                    onValueChange = { giaEdits[r.id] = it.filter { ch -> ch.isDigit() } },
                                    label = { Text("Giá vốn (đ)", fontSize = 11.sp) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.width(135.dp)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(onClick = onDismiss, enabled = !isSaving) { Text("Đóng") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            isSaving = true
                            scope.launch {
                                val changedItems = rows.mapNotNull { r ->
                                    val newTon = tonEdits[r.id]?.toDoubleOrNull()
                                    val newGia = giaEdits[r.id]?.toLongOrNull()
                                    if (newTon != null || newGia != null) {
                                        InitialStockInputItem(
                                            idTarget = r.id,
                                            ten = r.ten,
                                            dviTinh = r.dvt,
                                            slTonMoi = newTon ?: r.currentTon,
                                            giaVonMoi = newGia ?: r.currentGiaVon
                                        )
                                    } else null
                                }
                                val count = if (changedItems.isNotEmpty()) {
                                    LocalSqliteService.chotTonDauKyNhanh(changedItems, isShopMode = isShop)
                                } else 0
                                // Tự động bật cờ Quản lý kho tương ứng
                                OperatingMode.setFlag(TinhNang.DEM_TON, true)
                                if (!isShop) OperatingMode.setFlag(TinhNang.DINH_LUONG, true)
                                OperatingMode.setFlag(TinhNang.BAO_CAO_NANG_CAO, true)
                                KhoRepository.refreshAll()
                                repository?.refreshData()
                                isSaving = false
                                onCompleted("Đã chốt tồn đầu kỳ cho $count mục & kích hoạt Quản lý Kho XNT!")
                            }
                        },
                        enabled = !isSaving,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
                    ) {
                        Text(if (isSaving) "Đang lưu..." else "✅ Chốt Tồn Đầu Kỳ & Bật Kho XNT", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
    }
}
