package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.DeviceIdentity
import com.kitsoft.quanlysan.data.NhanSuRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

/**
 * Tab Quản lý Mã thiết bị & Gắn tài khoản nhân viên (chống dùng chung user khi tính tiền/thu tiền).
 * Tuân thủ chuẩn "Bán Lẹ": Bảng dữ liệu gọn (PosDataTableCard), thanh tìm kiếm + nút cùng hàng 38.dp, KPI mỏng gọn.
 */
@Composable
fun StaffDeviceManagementTab(
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val clipboard = LocalClipboardManager.current

    val registry by NhanSuRepository.deviceRegistry.collectAsState()
    val staffList by NhanSuRepository.nhanVienList.collectAsState()

    val myCode = remember { DeviceIdentity.code }
    val devices = registry.devices
    val isStrictPolicy = registry.policy == DeviceBindingPolicy.CHAN_NGHIEM

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("TAT_CA") } // TAT_CA | CHO_DUYET | DA_DUYET | LECH | DA_KHOA
    var editingDevice by remember { mutableStateOf<StaffDeviceRecord?>(null) }
    var isCreatingNew by remember { mutableStateOf(false) }
    var deletingDevice by remember { mutableStateOf<StaffDeviceRecord?>(null) }
    var isBusy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        NhanSuRepository.refreshDevices()
    }

    val boundCount = remember(devices) { devices.count { it.isApproved && it.taiKhoanGan.isNotBlank() } }
    val pendingCount = remember(devices) { devices.count { it.isPending } }
    val mismatchCount = remember(devices) { devices.count { it.soLanLech > 0 } }
    val myRecord = remember(devices, myCode) { devices.firstOrNull { it.maThietBi.equals(myCode, ignoreCase = true) } }

    val filteredDevices = remember(devices, searchQuery, statusFilter) {
        devices.filter { dev ->
            val matchFilter = when (statusFilter) {
                "CHO_DUYET" -> dev.isPending
                "DA_DUYET" -> dev.isApproved
                "LECH" -> dev.soLanLech > 0
                "DA_KHOA" -> dev.isLocked
                else -> true
            }
            val matchSearch = searchQuery.isBlank() ||
                dev.maThietBi.contains(searchQuery.trim(), ignoreCase = true) ||
                dev.tenThietBi.containsVietnamese(searchQuery) ||
                dev.tenNvienGan.containsVietnamese(searchQuery) ||
                dev.taiKhoanGan.containsVietnamese(searchQuery) ||
                dev.lastUser.containsVietnamese(searchQuery) ||
                dev.lastIp.contains(searchQuery.trim(), ignoreCase = true)
            matchFilter && matchSearch
        }
    }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // 1. Dải KPI mỏng gọn
        Row(
            modifier = Modifier.fillMaxWidth().smartphoneHorizontalScroll(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val kpiMod = if (windowInfo.widthDp >= 700.dp) Modifier.weight(1f) else Modifier.width(142.dp)
            KpiMetricCard(
                title = "Tổng thiết bị",
                value = "${devices.size}",
                accentColor = MaterialTheme.colorScheme.primary,
                icon = Icons.Default.Devices,
                onClick = { statusFilter = "TAT_CA" },
                modifier = kpiMod
            )
            KpiMetricCard(
                title = "Đã gắn NV",
                value = "$boundCount",
                accentColor = PosColors.Emerald,
                icon = Icons.Default.VerifiedUser,
                onClick = { statusFilter = if (statusFilter == "DA_DUYET") "TAT_CA" else "DA_DUYET" },
                modifier = kpiMod
            )
            KpiMetricCard(
                title = "Chờ duyệt",
                value = "$pendingCount",
                accentColor = PosColors.Amber,
                icon = Icons.Default.PendingActions,
                onClick = { statusFilter = if (statusFilter == "CHO_DUYET") "TAT_CA" else "CHO_DUYET" },
                modifier = kpiMod
            )
            KpiMetricCard(
                title = "Cảnh báo lệch",
                value = "$mismatchCount",
                accentColor = PosColors.Rose,
                icon = Icons.Default.Warning,
                onClick = { statusFilter = if (statusFilter == "LECH") "TAT_CA" else "LECH" },
                modifier = kpiMod
            )
        }

        // 2. Dải thông tin ngắn gọn mã của máy đang mở + nút tự xin/đồng bộ mã
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Máy này: $myCode",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false
                )
                StatusPill(
                    text = when {
                        myRecord == null -> "Chưa đăng ký"
                        myRecord.isMayChu -> "Máy chủ"
                        myRecord.isLocked -> "Đã khóa"
                        myRecord.isApproved && myRecord.tenNvienGan.isNotBlank() -> myRecord.tenNvienGan
                        myRecord.isApproved -> "Đã duyệt"
                        else -> "Chờ duyệt"
                    },
                    color = when {
                        myRecord?.isLocked == true -> PosColors.Rose
                        myRecord?.isMayChu == true || myRecord?.isApproved == true -> PosColors.Emerald
                        else -> PosColors.Amber
                    },
                    fontSize = 10.5f
                )
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(myCode))
                        onShowFlash("ĐÃ SAO CHÉP", "Mã thiết bị: $myCode")
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Chép mã", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
                OutlinedButton(
                    onClick = {
                        isBusy = true
                        scope.launch {
                            NhanSuRepository.registerMyDevice()
                                .onSuccess { onShowFlash("ĐÃ GỬI MÃ TB", "Đã cập nhật thiết bị ${it.maThietBi}") }
                                .onFailure { onShowFlash("LỖI GỬI MÃ TB", it.message ?: "Không thể gửi yêu cầu!") }
                            isBusy = false
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(8.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                    modifier = Modifier.height(30.dp)
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Xin mã / Cập nhật", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        // 3. Thanh công cụ thống nhất 38.dp: Tìm kiếm + Chính sách chặn/cảnh báo + Thêm mã + Làm mới
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            PosSearchField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "Tìm mã TB, tên máy, nhân viên hoặc IP...",
                height = 38.dp,
                modifier = Modifier.weight(1f)
            )
            Surface(
                onClick = {
                    val nextPolicy = if (isStrictPolicy) DeviceBindingPolicy.CANH_BAO else DeviceBindingPolicy.CHAN_NGHIEM
                    scope.launch {
                        NhanSuRepository.setDeviceBindingPolicy(nextPolicy)
                            .onSuccess { updated ->
                                val label = if (updated == DeviceBindingPolicy.CHAN_NGHIEM) {
                                    "Đã bật Chặn nghiêm ngặt khi lệch thiết bị!"
                                } else {
                                    "Đã chuyển sang chế độ Cảnh báo & Ghi vết!"
                                }
                                onShowFlash("CHÍNH SÁCH THIẾT BỊ", label)
                            }
                            .onFailure { onShowFlash("LỖI CẬP NHẬT", it.message ?: "Không đổi được chính sách!") }
                    }
                },
                shape = RoundedCornerShape(9.dp),
                color = if (isStrictPolicy) PosColors.RoseBg else PosColors.AmberBg,
                border = BorderStroke(1.dp, (if (isStrictPolicy) PosColors.Rose else PosColors.Amber).copy(alpha = 0.45f)),
                modifier = Modifier.height(38.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = if (isStrictPolicy) Icons.Default.Lock else Icons.Default.Visibility,
                        contentDescription = null,
                        tint = if (isStrictPolicy) PosColors.Rose else PosColors.Amber,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isStrictPolicy) "Chặn nghiêm" else "Cảnh báo",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isStrictPolicy) PosColors.Rose else Color(0xFFB45309),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            Button(
                onClick = {
                    isCreatingNew = true
                    editingDevice = StaffDeviceRecord(trangThai = StaffDeviceStatus.DA_DUYET)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                shape = RoundedCornerShape(9.dp),
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                modifier = Modifier.height(38.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                if (!windowInfo.isFoldableCover) {
                    Spacer(Modifier.width(4.dp))
                    Text("Thêm mã", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        // 4. Bảng dữ liệu quản lý thiết bị chuẩn "Bán Lẹ"
        val hScroll = rememberScrollState()
        val useScrollTable = windowInfo.widthDp < 840.dp
        val tableWidthModifier = if (useScrollTable) Modifier.width(840.dp) else Modifier.fillMaxWidth()

        if (filteredDevices.isEmpty()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                EmptyStateView(
                    title = "Chưa có thiết bị phù hợp",
                    subtitle = "Khi nhân viên đăng nhập trên điện thoại, mã thiết bị sẽ tự gửi về đây để bạn duyệt và gắn đúng người.",
                    emoji = "📱"
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(if (useScrollTable) Modifier.horizontalScroll(hScroll) else Modifier)
            ) {
                PosDataTableCard(
                    modifier = tableWidthModifier.fillMaxHeight(),
                    headerContent = {
                        PosTableHeaderCell("Mã TB", Modifier.width(124.dp))
                        PosTableHeaderCell("Tên thiết bị", Modifier.weight(1.1f))
                        PosTableHeaderCell("NV gắn cố định", Modifier.weight(1.15f))
                        PosTableHeaderCell("Dùng gần nhất", Modifier.width(136.dp))
                        PosTableHeaderCell("Lệch", Modifier.width(62.dp), TextAlign.Center)
                        PosTableHeaderCell("Trạng thái", Modifier.width(96.dp), TextAlign.Center)
                        PosTableHeaderCell("Thao tác", Modifier.width(142.dp), TextAlign.End)
                    }
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        itemsIndexed(filteredDevices, key = { _, d -> d.maThietBi }) { idx, dev ->
                            val rowBg = if (idx % 2 == 1) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = dev.maThietBi,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (dev.isMayChu) PosColors.Blue else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.width(124.dp).padding(end = 6.dp)
                                )
                                PosTableBodyCell(
                                    text = dev.tenThietBi.ifBlank { "Thiết bị ${dev.maThietBi}" },
                                    bold = true,
                                    modifier = Modifier.weight(1.1f)
                                )
                                val boundLabel = when {
                                    dev.taiKhoanGan.isNotBlank() -> "${dev.tenNvienGan.ifBlank { dev.taiKhoanGan }} (@${dev.taiKhoanGan})"
                                    dev.isMayChu -> "Máy quầy dùng chung"
                                    else -> "Chưa gắn NV"
                                }
                                PosTableBodyCell(
                                    text = boundLabel,
                                    color = if (dev.taiKhoanGan.isNotBlank()) PosColors.EmeraldDark else PosColors.TextMuted,
                                    bold = dev.taiKhoanGan.isNotBlank(),
                                    modifier = Modifier.weight(1.15f)
                                )
                                PosTableBodyCell(
                                    text = listOf(dev.lastUser, dev.lastIp).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "—" },
                                    color = PosColors.TextSecondary,
                                    modifier = Modifier.width(136.dp)
                                )
                                Box(modifier = Modifier.width(62.dp), contentAlignment = Alignment.Center) {
                                    if (dev.soLanLech > 0) {
                                        StatusPill(text = "${dev.soLanLech}", color = PosColors.Rose, filled = true, fontSize = 10f)
                                    } else {
                                        Text("0", fontSize = 11.5.sp, color = PosColors.TextMuted, maxLines = 1)
                                    }
                                }
                                Box(modifier = Modifier.width(96.dp), contentAlignment = Alignment.Center) {
                                    val (stLabel, stColor) = when {
                                        dev.isLocked -> "Đã khóa" to PosColors.Rose
                                        dev.isMayChu -> "Máy chủ" to PosColors.Blue
                                        dev.isApproved -> "Đã duyệt" to PosColors.Emerald
                                        else -> "Chờ duyệt" to PosColors.Amber
                                    }
                                    StatusPill(text = stLabel, color = stColor, filled = dev.isPending || dev.isLocked, fontSize = 10f)
                                }
                                Row(
                                    modifier = Modifier.width(142.dp),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            isCreatingNew = false
                                            editingDevice = dev
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                        modifier = Modifier.height(28.dp)
                                    ) {
                                        Text(
                                            text = if (dev.isPending) "Duyệt" else "Gắn NV",
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (!dev.isMayChu) {
                                        IconButton(
                                            onClick = {
                                                val nextStatus = if (dev.isLocked) StaffDeviceStatus.DA_DUYET else StaffDeviceStatus.DA_KHOA
                                                scope.launch {
                                                    NhanSuRepository.approveOrBindDevice(
                                                        maThietBi = dev.maThietBi,
                                                        tenThietBi = dev.tenThietBi,
                                                        idNhanVienGan = dev.idNhanVienGan,
                                                        trangThai = nextStatus,
                                                        ghiChu = dev.ghiChu
                                                    ).onSuccess {
                                                        val msg = if (nextStatus == StaffDeviceStatus.DA_KHOA) "Đã khóa ${dev.maThietBi}" else "Đã mở khóa ${dev.maThietBi}"
                                                        onShowFlash("CẬP NHẬT THIẾT BỊ", msg)
                                                    }.onFailure {
                                                        onShowFlash("LỖI", it.message ?: "Không thể cập nhật trạng thái!")
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (dev.isLocked) Icons.Default.CheckCircle else Icons.Default.Lock,
                                                contentDescription = if (dev.isLocked) "Mở khóa" else "Khóa",
                                                tint = if (dev.isLocked) PosColors.Emerald else PosColors.Amber,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { deletingDevice = dev },
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Xóa",
                                                tint = PosColors.Rose,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                        }
                    }
                }
            }
        }
    }

    if (editingDevice != null) {
        DeviceEditBindDialog(
            device = editingDevice!!,
            isNew = isCreatingNew,
            staffList = staffList,
            onDismiss = { editingDevice = null },
            onSave = { code, name, staffId, status, note ->
                scope.launch {
                    NhanSuRepository.approveOrBindDevice(
                        maThietBi = code,
                        tenThietBi = name,
                        idNhanVienGan = staffId,
                        trangThai = status,
                        ghiChu = note
                    ).onSuccess { saved ->
                        editingDevice = null
                        onShowFlash("ĐÃ LƯU THIẾT BỊ", "${saved.maThietBi} • ${saved.tenNvienGan.ifBlank { "Chưa gắn NV" }}")
                    }.onFailure { err ->
                        onShowFlash("LỖI LƯU THIẾT BỊ", err.message ?: "Không thể lưu thiết bị!")
                    }
                }
            }
        )
    }

    if (deletingDevice != null) {
        val target = deletingDevice!!
        AlertDialog(
            onDismissRequest = { deletingDevice = null },
            title = { Text("Xóa mã thiết bị?", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = { Text("Gỡ ${target.tenThietBi} (${target.maThietBi}) khỏi danh sách đã đăng ký?") },
            confirmButton = {
                Button(
                    onClick = {
                        deletingDevice = null
                        scope.launch {
                            NhanSuRepository.deleteDevice(target.maThietBi)
                                .onSuccess { onShowFlash("ĐÃ XÓA THIẾT BỊ", "Đã gỡ ${target.maThietBi}") }
                                .onFailure { onShowFlash("LỖI XÓA", it.message ?: "Không thể xóa!") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text("Xóa", maxLines = 1, softWrap = false)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingDevice = null }) {
                    Text("Hủy", maxLines = 1, softWrap = false)
                }
            }
        )
    }
}

@Composable
private fun DeviceEditBindDialog(
    device: StaffDeviceRecord,
    isNew: Boolean,
    staffList: List<D_NHANVIEN>,
    onDismiss: () -> Unit,
    onSave: (code: String, name: String, staffId: Long, status: String, note: String) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    var codeInput by remember(device.maThietBi) { mutableStateOf(device.maThietBi) }
    var nameInput by remember(device.maThietBi) { mutableStateOf(device.tenThietBi) }
    var selectedStaffId by remember(device.maThietBi) { mutableStateOf(device.idNhanVienGan) }
    var selectedStatus by remember(device.maThietBi) { mutableStateOf(device.trangThai) }
    var noteInput by remember(device.maThietBi) { mutableStateOf(device.ghiChu) }
    var showStaffMenu by remember { mutableStateOf(false) }
    var errText by remember { mutableStateOf<String?>(null) }

    val selectedStaff = remember(selectedStaffId, staffList) {
        staffList.firstOrNull { it.idNhanVien == selectedStaffId }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = com.kitsoft.quanlysan.ui.design.PosDialogSize.COMPACT.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .heightIn(max = windowInfo.heightDp * 0.95f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 6.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primary)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (isNew) "Thêm mã thiết bị" else "Duyệt & gắn thiết bị",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Đóng", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.uppercase(); errText = null },
                        enabled = isNew,
                        label = { Text("Mã thiết bị (VD: TB-A3F8-2C9E)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = nameInput,
                        onValueChange = { nameInput = it },
                        label = { Text("Tên gợi nhớ (VD: Máy phục vụ 01 - Lan)") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = selectedStaff?.let { "${it.tenNhanVien} (@${it.tenDangNhap})" } ?: "Chưa gắn nhân viên",
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Nhân viên gắn cố định") },
                            trailingIcon = {
                                IconButton(onClick = { showStaffMenu = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Surface(
                            color = Color.Transparent,
                            onClick = { showStaffMenu = true },
                            modifier = Modifier.matchParentSize()
                        ) {}
                        DropdownMenu(
                            expanded = showStaffMenu,
                            onDismissRequest = { showStaffMenu = false },
                            modifier = Modifier.widthIn(min = 260.dp, max = 380.dp).heightIn(max = 300.dp)
                        ) {
                            DropdownMenuItem(
                                text = { Text("— Chưa gắn (dùng chung) —", fontSize = 13.sp, color = PosColors.TextMuted) },
                                onClick = {
                                    selectedStaffId = 0L
                                    showStaffMenu = false
                                }
                            )
                            staffList.forEach { nv ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${nv.tenNhanVien} (@${nv.tenDangNhap})",
                                            fontSize = 13.sp,
                                            fontWeight = if (nv.idNhanVien == selectedStaffId) FontWeight.Bold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    onClick = {
                                        selectedStaffId = nv.idNhanVien
                                        showStaffMenu = false
                                    }
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        listOf(
                            StaffDeviceStatus.DA_DUYET to ("Đã duyệt" to PosColors.Emerald),
                            StaffDeviceStatus.CHO_DUYET to ("Chờ duyệt" to PosColors.Amber),
                            StaffDeviceStatus.DA_KHOA to ("Đã khóa" to PosColors.Rose)
                        ).forEach { (stCode, meta) ->
                            FilterPill(
                                label = meta.first,
                                selected = selectedStatus == stCode,
                                color = meta.second,
                                onClick = { selectedStatus = stCode }
                            )
                        }
                    }

                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        label = { Text("Ghi chú") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (errText != null) {
                        Text(errText!!, fontSize = 12.sp, color = PosColors.Rose, fontWeight = FontWeight.SemiBold)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Hủy", maxLines = 1, softWrap = false)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val normalized = DeviceIdentity.normalizeCode(codeInput)
                                if (normalized.isBlank()) {
                                    errText = "Vui lòng nhập mã thiết bị hợp lệ!"
                                    return@Button
                                }
                                onSave(normalized, nameInput, selectedStaffId, selectedStatus, noteInput)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Lưu", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                }
            }
        }
    }
}
