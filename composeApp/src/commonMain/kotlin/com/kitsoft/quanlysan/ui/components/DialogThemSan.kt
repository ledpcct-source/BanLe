package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.model.LoaiSan
import com.kitsoft.quanlysan.model.MonDichVu
import com.kitsoft.quanlysan.theme.ThemePreferences
import kotlinx.coroutines.launch

// Bảng màu xanh ngọc lục bảo đồng bộ với Web Vaadin (#059669)
private val EmeraldPrimary = Color(0xFF059669)
private val EmeraldDark = Color(0xFF065F46)
private val EmeraldLight = Color(0xFFECFDF5)
private val EmeraldBorder = Color(0xFFA7F3D0)

/**
 * Dialog thêm mới sân / bàn thể thao từ thiết bị di động
 * Thiết kế giao diện và các trường dữ liệu đồng bộ chuẩn theo Web Vaadin (DialogThemSuaSan.java).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DialogThemSan(
    repository: SanRepository,
    onDismissRequest: () -> Unit,
    onSanCreated: (tenSan: String) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val fontScale = ThemePreferences.fontScale

    // Các trường dữ liệu chuẩn theo Web Vaadin / Mô hình quán
    val isCafeDefault = AppConfig.businessModel == BusinessModel.CAFE_QUAN_AN
    var tenBan by remember { mutableStateOf("") }
    var selectedLoaiSan by remember { mutableStateOf(if (isCafeDefault) LoaiSan.CAFE else LoaiSan.PICKLEBALL) }
    var kichThuoc by remember { mutableStateOf("") }
    var soChoStr by remember { mutableStateOf("4") }
    var donGiaGioStr by remember { mutableStateOf(if (isCafeDefault) "0" else "150000") }
    var tenKvuc by remember { mutableStateOf("") }
    var viTri by remember { mutableStateOf("") }
    var sttStr by remember { mutableStateOf("0") }
    var isMangVe by remember { mutableStateOf(false) }
    var ghiChu by remember { mutableStateOf("") }

    // Món dịch vụ mặc định khi mở sân
    val menuList by repository.menuList.collectAsState()
    var selectedMonMacDinh by remember { mutableStateOf<MonDichVu?>(null) }
    var showMonDropdown by remember { mutableStateOf(false) }

    // Trạng thái dropdown & lỗi
    var showLoaiDropdown by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    // Danh sách loại sân có thể chọn (bỏ TAT_CA)
    val availableLoaiSans = remember {
        LoaiSan.entries.filter { it != LoaiSan.TAT_CA }
    }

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
        Surface(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.88f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 10.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                // Header đồng bộ Web Vaadin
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
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = EmeraldPrimary.copy(alpha = 0.15f),
                                modifier = Modifier.size(36.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.AddBusiness,
                                        contentDescription = null,
                                        tint = EmeraldPrimary,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "THÊM MỚI SÂN / BÀN",
                                    fontSize = (15.5 * fontScale).sp,
                                    fontWeight = FontWeight.Bold,
                                    color = EmeraldDark
                                )
                                Text(
                                    text = "Cấu hình chuẩn hệ thống máy chủ",
                                    fontSize = (11.5 * fontScale).sp,
                                    color = EmeraldDark.copy(alpha = 0.8f)
                                )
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

                // Body cuộn dọc nhập thông tin
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Thông báo lỗi nếu có
                    if (errorMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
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
                        label = { Text("Tên sân / Số bàn (*)") },
                        placeholder = { Text("Ví dụ: Sân Pickleball 01, Sân Bóng Đá A1, Bàn 01...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        leadingIcon = {
                            Icon(Icons.Default.SportsTennis, contentDescription = null, tint = EmeraldPrimary)
                        }
                    )

                    // 2. Phân loại sân (*)
                    ExposedDropdownMenuBox(
                        expanded = showLoaiDropdown,
                        onExpandedChange = { showLoaiDropdown = !showLoaiDropdown && !isSubmitting }
                    ) {
                        OutlinedTextField(
                            value = "${selectedLoaiSan.icon} ${selectedLoaiSan.tenHienThi}",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Loại sân / Bộ môn (*)") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showLoaiDropdown) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            shape = RoundedCornerShape(8.dp)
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
                                        // Gợi ý đơn giá mặc định theo loại sân nếu chưa nhập hoặc bằng 0
                                        if (donGiaGioStr == "0" || donGiaGioStr == "150000") {
                                            donGiaGioStr = item.donGiaDefault.toString()
                                        }
                                        showLoaiDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    // 3. Đơn giá giờ & Số chỗ tối đa
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = donGiaGioStr,
                            onValueChange = { donGiaGioStr = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Đơn giá giờ (VNĐ) (*)") },
                            placeholder = { Text("0") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                            shape = RoundedCornerShape(8.dp),
                            trailingIcon = { Text("đ/h", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        )

                        OutlinedTextField(
                            value = soChoStr,
                            onValueChange = { soChoStr = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Số người (chỗ)") },
                            placeholder = { Text("4") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(0.9f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    // 4. Checkbox BÀN MANG VỀ (Take-away)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isMangVe) Color(0xFFFEF3C7) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(
                            width = if (isMangVe) 1.5.dp else 1.dp,
                            color = if (isMangVe) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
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
                                onCheckedChange = { checked ->
                                    isMangVe = checked
                                    if (isMangVe && donGiaGioStr == "150000") {
                                        donGiaGioStr = "0"
                                    }
                                },
                                colors = CheckboxDefaults.colors(checkedColor = Color(0xFFD97706))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Bàn mang về (Take-away)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = (13.5 * fontScale).sp,
                                        color = if (isMangVe) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        color = Color(0xFFF59E0B),
                                        shape = RoundedCornerShape(4.dp)
                                    ) {
                                        Text(
                                            text = "🥡 MANG VỀ",
                                            color = Color.White,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Khi nhấn mở bàn mang về, hệ thống sẽ tự động khởi tạo đơn và chuyển sang chọn món ngay lập tức",
                                    fontSize = (11 * fontScale).sp,
                                    color = if (isMangVe) Color(0xFFB45309) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // 5. Kích thước sân
                    OutlinedTextField(
                        value = kichThuoc,
                        onValueChange = { kichThuoc = it },
                        label = { Text("Kích thước sân") },
                        placeholder = { Text("Ví dụ: 6.1m x 13.4m, Sân 5 người 20x40m...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    // 6. Dịch vụ / Món mặc định tự thêm khi mở sân
                    ExposedDropdownMenuBox(
                        expanded = showMonDropdown,
                        onExpandedChange = { showMonDropdown = !showMonDropdown && !isSubmitting }
                    ) {
                        OutlinedTextField(
                            value = selectedMonMacDinh?.let { "${it.tenFood} (${it.donGia} đ / ${it.dviTinh})" } ?: "Không có món mặc định",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Món / Dịch vụ mặc định khi mở sân") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = showMonDropdown) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .menuAnchor(),
                            shape = RoundedCornerShape(8.dp)
                        )
                        ExposedDropdownMenu(
                            expanded = showMonDropdown,
                            onDismissRequest = { showMonDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Không có món mặc định", fontSize = (13 * fontScale).sp) },
                                onClick = {
                                    selectedMonMacDinh = null
                                    showMonDropdown = false
                                }
                            )
                            menuList.forEach { mon ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${mon.tenFood} (${mon.donGia} đ / ${mon.dviTinh})",
                                            fontSize = (13 * fontScale).sp,
                                            fontWeight = if (mon.idFood == selectedMonMacDinh?.idFood) FontWeight.Bold else FontWeight.Normal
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

                    // 7. Khu vực & Vị trí chi tiết
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = tenKvuc,
                            onValueChange = { tenKvuc = it },
                            label = { Text("Khu vực / Phân khu") },
                            placeholder = { Text("Khu A, Khu B...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )

                        OutlinedTextField(
                            value = viTri,
                            onValueChange = { viTri = it },
                            label = { Text("Vị trí chi tiết") },
                            placeholder = { Text("Tầng 1, Cổng 2...") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(8.dp)
                        )
                    }

                    // 8. STT & Ghi chú
                    OutlinedTextField(
                        value = sttStr,
                        onValueChange = { sttStr = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Thứ tự hiển thị (STT)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )

                    OutlinedTextField(
                        value = ghiChu,
                        onValueChange = { ghiChu = it },
                        label = { Text("Ghi chú") },
                        placeholder = { Text("Đèn chiếu sáng, mặt sân, trang thiết bị...") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp)
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = onDismissRequest,
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text("Hủy bỏ", fontSize = (13.5 * fontScale).sp)
                    }

                    Button(
                        onClick = {
                            val trimmedTen = tenBan.trim()
                            if (trimmedTen.isEmpty()) {
                                errorMessage = "Vui lòng nhập tên sân / số bàn (*)"
                                return@Button
                            }
                            val donGia = donGiaGioStr.toLongOrNull() ?: 0L
                            val soCho = soChoStr.toIntOrNull() ?: 4
                            val stt = sttStr.toIntOrNull() ?: 0

                            isSubmitting = true
                            errorMessage = null

                            coroutineScope.launch {
                                val result = repository.themSan(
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

                                isSubmitting = false
                                if (result.isSuccess && result.getOrNull() == true) {
                                    onSanCreated(trimmedTen)
                                    onDismissRequest()
                                } else {
                                    errorMessage = result.exceptionOrNull()?.message ?: "Lỗi khi lưu thông tin sân lên máy chủ"
                                }
                            }
                        },
                        enabled = !isSubmitting,
                        modifier = Modifier.weight(1.3f),
                        colors = ButtonDefaults.buttonColors(containerColor = EmeraldPrimary),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Đang lưu...", fontSize = (13.5 * fontScale).sp)
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Hoàn tất lưu", fontSize = (13.5 * fontScale).sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
