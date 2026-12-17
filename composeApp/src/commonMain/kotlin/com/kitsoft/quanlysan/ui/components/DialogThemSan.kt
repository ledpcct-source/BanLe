package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.LoaiSan
import com.kitsoft.quanlysan.model.MonDichVu
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import kotlinx.coroutines.launch

private val EmeraldPrimary = Color(0xFF059669)
private val EmeraldDark = Color(0xFF065F46)
private val EmeraldLight = Color(0xFFECFDF5)
private val EmeraldBorder = Color(0xFFA7F3D0)

/**
 * Hộp thoại Thêm mới & Hiệu chỉnh thông tin Bàn / Sân (chuẩn Material Design, giới hạn 95% chiều cao màn hình).
 * Hỗ trợ:
 *  - Thêm bàn mới hoặc sửa đầy đủ nội dung bàn/sân hiện có (`sanToEdit`).
 *  - Tự động ưu tiên tính giờ theo Món mặc định nếu món mặc định là món tính giờ theo ca (`isTinhGio == true`).
 *  - Xóa bàn an toàn (chặn xóa tuyệt đối khi bàn đang mở, đang có khách đặt trước hoặc đã phát sinh lịch sử hóa đơn).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogThemSan(
    repository: SanRepository,
    sanToEdit: SanModel? = null,
    onDismissRequest: () -> Unit,
    onSanCreated: (tenSan: String) -> Unit = {},
    onSanUpdated: (tenSan: String) -> Unit = {},
    onSanDeleted: (tenSan: String) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val fontScale = ThemePreferences.fontScale
    val isEditMode = sanToEdit != null
    val isActiveOrBooked = sanToEdit != null &&
        (sanToEdit.tinhTrang == TinhTrangSan.DANG_THUE || sanToEdit.tinhTrang == TinhTrangSan.DAT_TRUOC)

    val isCafeDefault = AppConfig.businessModel == BusinessModel.CAFE_QUAN_AN
    val isRetailDefault = AppConfig.businessModel.isRetailShop
    var tenBan by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.tenBan ?: "") }
    var selectedLoaiSan by remember(sanToEdit?.idBan) {
        mutableStateOf(
            sanToEdit?.loaiSan ?: when {
                isRetailDefault -> LoaiSan.SHOP_BAN_LE
                isCafeDefault -> LoaiSan.CAFE
                else -> LoaiSan.PICKLEBALL
            }
        )
    }
    var kichThuoc by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.kichThuoc ?: "") }
    var soChoStr by remember(sanToEdit?.idBan) { mutableStateOf((sanToEdit?.soCho ?: if (isRetailDefault) 1 else 4).toString()) }
    var donGiaGioStr by remember(sanToEdit?.idBan) {
        mutableStateOf(
            sanToEdit?.donGiaGio?.toString() ?: if (isCafeDefault || isRetailDefault) "0" else "150000"
        )
    }
    var tenKvuc by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.tenKvuc ?: "") }
    var viTri by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.viTri ?: "") }
    var sttStr by remember(sanToEdit?.idBan) { mutableStateOf((sanToEdit?.stt ?: 0).toString()) }
    var isMangVe by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.isMangVe == 1) }
    var ghiChu by remember(sanToEdit?.idBan) { mutableStateOf(sanToEdit?.ghiChu ?: "") }

    val menuList by repository.menuList.collectAsState()
    var selectedMonMacDinh by remember(sanToEdit?.idBan) {
        mutableStateOf(sanToEdit?.resolveMonMacDinh(menuList))
    }
    var didSyncInitialMon by remember(sanToEdit?.idBan) { mutableStateOf(selectedMonMacDinh != null) }
    LaunchedEffect(sanToEdit?.idBan, menuList) {
        if (sanToEdit != null && !didSyncInitialMon && menuList.isNotEmpty()) {
            val resolved = sanToEdit.resolveMonMacDinh(menuList)
            if (resolved != null) {
                selectedMonMacDinh = resolved
            }
            didSyncInitialMon = true
        }
    }

    var showMonDropdown by remember { mutableStateOf(false) }
    var showLoaiDropdown by remember { mutableStateOf(false) }
    var showConfirmDelete by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val availableLoaiSans = remember {
        LoaiSan.entries.filter { it != LoaiSan.TAT_CA }
    }
    val unitTitle = ThemePreferences.tenDonVi
    val unitLower = ThemePreferences.tenDonViThuong
    val isHourlyDefaultMon = selectedMonMacDinh?.isTinhGio == true
    val currentDonGiaGio = donGiaGioStr.toLongOrNull() ?: 0L
    val stackVertical = windowInfo.isNarrowPhone || windowInfo.isFoldableCover
    val maxDialogHeight = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp)

    Dialog(
        onDismissRequest = {
            if (!isSubmitting) onDismissRequest()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isSubmitting,
            dismissOnClickOutside = false
        )
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.95f)
                .heightIn(max = maxDialogHeight),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header gọn gàng chuẩn Material Design
                Surface(
                    color = EmeraldLight,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldPrimary.copy(alpha = 0.15f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isEditMode) Icons.Default.Edit else Icons.Default.AddBusiness,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isEditMode) "SỬA THÔNG TIN ${unitTitle.uppercase()}" else "THÊM MỚI ${unitTitle.uppercase()}",
                                    fontSize = (15.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (isEditMode && sanToEdit != null && isActiveOrBooked) {
                                    Text(
                                        text = if (sanToEdit.tinhTrang == TinhTrangSan.DANG_THUE) "Đang mở phục vụ • Không thể xóa bàn" else "Đang có lịch đặt trước",
                                        fontSize = (11.5 * fontScale).sp,
                                        color = PosColors.Amber,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = onDismissRequest,
                            enabled = !isSubmitting
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Đóng",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                HorizontalDivider(color = EmeraldBorder.copy(alpha = 0.6f), thickness = 1.dp)

                // Body cuộn dọc
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warning,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = errorMessage ?: "",
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // 1. Tên sân / bàn (*)
                    OutlinedTextField(
                        value = tenBan,
                        onValueChange = {
                            tenBan = it
                            errorMessage = null
                        },
                        label = { Text("Tên $unitLower / Số bàn (*)") },
                        placeholder = { Text("VD: Bàn 01, Sân Pickleball 01, Phòng VIP 1...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        leadingIcon = {
                            Icon(Icons.Default.SportsTennis, contentDescription = null, tint = EmeraldPrimary)
                        }
                    )

                    // 2. Phân loại sân / bàn (*)
                    ExposedDropdownMenuBox(
                        expanded = showLoaiDropdown,
                        onExpandedChange = { showLoaiDropdown = !showLoaiDropdown && !isSubmitting }
                    ) {
                        OutlinedTextField(
                            value = "${selectedLoaiSan.icon} ${selectedLoaiSan.tenHienThi}",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Loại hình / Bộ môn (*)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showLoaiDropdown) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = showLoaiDropdown,
                            onDismissRequest = { showLoaiDropdown = false }
                        ) {
                            availableLoaiSans.forEach { item ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${item.icon} ${item.tenHienThi}",
                                            fontSize = (13.5 * fontScale).sp,
                                            fontWeight = if (item == selectedLoaiSan) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        selectedLoaiSan = item
                                        if (!isEditMode && (donGiaGioStr == "0" || donGiaGioStr == "150000")) {
                                            donGiaGioStr = item.donGiaDefault.toString()
                                        }
                                        showLoaiDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // 3. Món / Dịch vụ mặc định khi mở bàn (hỗ trợ cả món tính giờ theo ca & món thường)
                    ExposedDropdownMenuBox(
                        expanded = showMonDropdown,
                        onExpandedChange = { showMonDropdown = !showMonDropdown && !isSubmitting }
                    ) {
                        val displayMonText = selectedMonMacDinh?.let { m ->
                            if (m.isTinhGio) {
                                val caInfo = if (m.danhSachCa.isNotEmpty()) "${m.danhSachCa.size} ca" else "${formatMoney(m.donGia)}/h"
                                "⏱️ ${m.tenFood} ($caInfo)"
                            } else {
                                "${m.tenFood} (${formatMoney(m.donGia)} / ${m.dviTinh.ifBlank { "Phần" }})"
                            }
                        } ?: "Không chọn món mặc định"

                        OutlinedTextField(
                            value = displayMonText,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Món mặc định / Món tính giờ theo ca") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showMonDropdown) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            shape = RoundedCornerShape(10.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = showMonDropdown,
                            onDismissRequest = { showMonDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Không chọn món mặc định", fontSize = (13 * fontScale).sp) },
                                onClick = {
                                    selectedMonMacDinh = null
                                    showMonDropdown = false
                                }
                            )
                            val sortedMenus = remember(menuList) {
                                menuList.sortedWith(compareByDescending<MonDichVu> { it.isTinhGio }.thenBy { it.tenFood })
                            }
                            sortedMenus.forEach { mon ->
                                val itemLabel = if (mon.isTinhGio) {
                                    val caNote = if (mon.danhSachCa.isNotEmpty()) "${mon.danhSachCa.size} ca • hiện ${formatMoney(mon.donGiaGioHienTai())}/h"
                                    else "${formatMoney(mon.donGia)}/h"
                                    "⏱️ ${mon.tenFood} ($caNote)"
                                } else {
                                    "${mon.tenFood} (${formatMoney(mon.donGia)} / ${mon.dviTinh.ifBlank { "Phần" }})"
                                }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = itemLabel,
                                            fontSize = (13 * fontScale).sp,
                                            fontWeight = if (mon.idFood == selectedMonMacDinh?.idFood) FontWeight.Bold else FontWeight.Normal,
                                            color = if (mon.isTinhGio) EmeraldDark else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    onClick = {
                                        selectedMonMacDinh = mon
                                        showMonDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // Thông báo ưu tiên Món mặc định tính giờ theo ca khi cả bàn và món mặc định đều tính giờ
                    if (isHourlyDefaultMon && selectedMonMacDinh != null) {
                        val mon = selectedMonMacDinh!!
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = EmeraldLight,
                            border = BorderStroke(1.dp, EmeraldBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "⚡ Đang ưu tiên tính tiền giờ theo món [${mon.tenFood}]",
                                    fontSize = (12.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark
                                )
                                Text(
                                    text = if (currentDonGiaGio > 0L) {
                                        "Đơn giá giờ cố định của bàn (${formatMoney(currentDonGiaGio)}/h) sẽ tự động bỏ qua để không tính trùng 2 lần."
                                    } else if (mon.danhSachCa.isNotEmpty()) {
                                        "Áp dụng linh hoạt ${mon.danhSachCa.size} ca: " + mon.danhSachCa.joinToString(", ") { "${it.moTaKhungGio}: ${formatMoney(it.donGiaGio)}/h" }
                                    } else {
                                        "Áp dụng đơn giá ${formatMoney(mon.donGia)}/giờ theo cấu hình món."
                                    },
                                    fontSize = (11.5 * fontScale).sp,
                                    color = EmeraldDark.copy(alpha = 0.88f)
                                )
                            }
                        }
                    }

                    // 4. Đơn giá giờ cố định của bàn & Số chỗ
                    val donGiaField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = donGiaGioStr,
                            onValueChange = { donGiaGioStr = it.filter { ch -> ch.isDigit() }.take(10) },
                            visualTransformation = MoneyThousandVisualTransformation,
                            label = {
                                Text(
                                    if (isHourlyDefaultMon) "Giá giờ cố định (đang ưu tiên món ca)"
                                    else "Đơn giá giờ cố định (0 = không tính giờ)"
                                )
                            },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp),
                            suffix = { Text("đ/h", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        )
                    }
                    val soChoField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = soChoStr,
                            onValueChange = { soChoStr = it.filter { ch -> ch.isDigit() }.take(4) },
                            label = { Text("Số người (chỗ)") },
                            placeholder = { Text("4") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    if (stackVertical) {
                        donGiaField(Modifier.fillMaxWidth())
                        soChoField(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            donGiaField(Modifier.weight(1.35f))
                            soChoField(Modifier.weight(0.85f))
                        }
                    }

                    // 5. Khu vực & Vị trí chi tiết
                    val kvucField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = tenKvuc,
                            onValueChange = { tenKvuc = it },
                            label = { Text("Khu vực / Phân khu") },
                            placeholder = { Text("Tầng 1, Khu A, Sân vườn...") },
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    val viTriField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = viTri,
                            onValueChange = { viTri = it },
                            label = { Text("Vị trí chi tiết") },
                            placeholder = { Text("Gần cửa sổ, Cổng 2...") },
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    if (stackVertical) {
                        kvucField(Modifier.fillMaxWidth())
                        viTriField(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            kvucField(Modifier.weight(1f))
                            viTriField(Modifier.weight(1f))
                        }
                    }

                    // 6. Checkbox Bàn mang về (khóa đổi nếu bàn đang mở)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMangVe) Color(0xFFFEF3C7) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        border = BorderStroke(
                            width = if (isMangVe) 1.5.dp else 1.dp,
                            color = if (isMangVe) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isActiveOrBooked) {
                                isMangVe = !isMangVe
                                if (isMangVe && donGiaGioStr == "150000") {
                                    donGiaGioStr = "0"
                                }
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Checkbox(
                                checked = isMangVe,
                                enabled = !isActiveOrBooked,
                                onCheckedChange = { checked ->
                                    isMangVe = checked
                                    if (isMangVe && donGiaGioStr == "150000") {
                                        donGiaGioStr = "0"
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFFD97706))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "🥡 Bàn / Quầy mang về (Take-away)",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = (13 * fontScale).sp,
                                    color = if (isMangVe) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Mở nhanh vào thẳng màn hình chọn món không hỏi giờ vào",
                                    fontSize = (11 * fontScale).sp,
                                    color = if (isMangVe) Color(0xFFB45309) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // 7. Kích thước & Thứ tự hiển thị (STT)
                    val kichThuocField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = kichThuoc,
                            onValueChange = { kichThuoc = it },
                            label = { Text("Kích thước") },
                            placeholder = { Text("VD: 6.1m x 13.4m...") },
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }
                    val sttField: @Composable (Modifier) -> Unit = { mod ->
                        OutlinedTextField(
                            value = sttStr,
                            onValueChange = { sttStr = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("Thứ tự (STT)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = mod,
                            shape = RoundedCornerShape(10.dp)
                        )
                    }

                    if (stackVertical) {
                        kichThuocField(Modifier.fillMaxWidth())
                        sttField(Modifier.fillMaxWidth())
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            kichThuocField(Modifier.weight(1.3f))
                            sttField(Modifier.weight(0.7f))
                        }
                    }

                    // 8. Ghi chú
                    OutlinedTextField(
                        value = ghiChu,
                        onValueChange = { ghiChu = it },
                        label = { Text("Ghi chú") },
                        placeholder = { Text("Đèn chiếu sáng, máy lạnh, thiết bị đi kèm...") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isEditMode && sanToEdit != null && sanToEdit.idBan != 900L) {
                        OutlinedButton(
                            onClick = {
                                if (isActiveOrBooked) {
                                    errorMessage = "Bàn đang mở hoặc có lịch đặt trước nên không thể xóa!"
                                } else {
                                    showConfirmDelete = true
                                }
                            },
                            enabled = !isSubmitting && !isActiveOrBooked,
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                            border = BorderStroke(1.dp, if (isActiveOrBooked) MaterialTheme.colorScheme.outlineVariant else PosColors.Rose.copy(alpha = 0.6f)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa", modifier = Modifier.size(18.dp))
                            if (!stackVertical) {
                                Spacer(Modifier.width(4.dp))
                                Text("Xóa", fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onDismissRequest,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(0.9f).height(44.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Hủy", fontSize = (13.5 * fontScale).sp, maxLines = 1, softWrap = false)
                    }

                    Button(
                        onClick = {
                            val trimmedTen = tenBan.trim()
                            if (trimmedTen.isEmpty()) {
                                errorMessage = "Vui lòng nhập tên $unitLower / số bàn (*)"
                                return@Button
                            }
                            val donGia = donGiaGioStr.toLongOrNull() ?: 0L
                            val soCho = (soChoStr.toIntOrNull() ?: 4).coerceAtLeast(1)
                            val stt = sttStr.toIntOrNull() ?: 0

                            isSubmitting = true
                            errorMessage = null

                            coroutineScope.launch {
                                val result = if (isEditMode && sanToEdit != null) {
                                    repository.suaSan(
                                        idBan = sanToEdit.idBan,
                                        tenBan = trimmedTen,
                                        loaiSan = selectedLoaiSan.code,
                                        kichThuoc = kichThuoc.trim(),
                                        soCho = soCho,
                                        donGiaGio = donGia,
                                        idMonMdinh = selectedMonMacDinh?.idFood ?: 0L,
                                        tenMonMdinh = selectedMonMacDinh?.tenFood ?: "",
                                        tenKvuc = tenKvuc.trim(),
                                        viTri = viTri.trim(),
                                        stt = stt,
                                        isMangVe = if (isMangVe) 1 else 0,
                                        ghiChu = ghiChu.trim()
                                    )
                                } else {
                                    repository.themSan(
                                        tenBan = trimmedTen,
                                        loaiSan = selectedLoaiSan.code,
                                        kichThuoc = kichThuoc.trim(),
                                        soCho = soCho,
                                        donGiaGio = donGia,
                                        idMonMdinh = selectedMonMacDinh?.idFood ?: 0L,
                                        tenMonMdinh = selectedMonMacDinh?.tenFood ?: "",
                                        tenKvuc = tenKvuc.trim(),
                                        viTri = viTri.trim(),
                                        stt = stt,
                                        isMangVe = if (isMangVe) 1 else 0,
                                        ghiChu = ghiChu.trim()
                                    )
                                }

                                isSubmitting = false
                                if (result.isSuccess && result.getOrNull() == true) {
                                    if (isEditMode) onSanUpdated(trimmedTen) else onSanCreated(trimmedTen)
                                    onDismissRequest()
                                } else {
                                    errorMessage = result.exceptionOrNull()?.message ?: "Không thể lưu thông tin $unitLower!"
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1.3f).height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Đang lưu...", fontSize = (13 * fontScale).sp, maxLines = 1, softWrap = false)
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isEditMode) "Lưu thay đổi" else "Tạo $unitLower",
                                fontSize = (13.5 * fontScale).sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConfirmDelete && sanToEdit != null) {
        AlertDialog(
            onDismissRequest = { if (!isSubmitting) showConfirmDelete = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = PosColors.Rose) },
            title = { Text("Xác nhận xóa ${sanToEdit.tenBan}", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Bạn có chắc chắn muốn xóa '${sanToEdit.tenBan}' khỏi sơ đồ không?\n\n" +
                        "Lưu ý: Bàn/sân đã từng phát sinh hóa đơn lịch sử sẽ được khóa không cho xóa để bảo toàn báo cáo doanh thu."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isSubmitting = true
                        coroutineScope.launch {
                            val res = repository.xoaSan(sanToEdit.idBan)
                            isSubmitting = false
                            showConfirmDelete = false
                            if (res.isSuccess) {
                                onSanDeleted(sanToEdit.tenBan)
                                onDismissRequest()
                            } else {
                                errorMessage = res.exceptionOrNull()?.message ?: "Không thể xóa $unitLower!"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose),
                    enabled = !isSubmitting
                ) {
                    Text("Xác nhận xóa", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { showConfirmDelete = false }, enabled = !isSubmitting) {
                    Text("Giữ lại", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}
