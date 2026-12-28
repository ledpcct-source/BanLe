package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.ui.design.PosDialogSize
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

private val KhoPurple = Color(0xFF7C3AED)
private val KhoGreen = Color(0xFF059669)

/** Chip nhỏ có màu dùng chung cho màn hình kho & định lượng */
@Composable
fun KhoChip(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    fontSize: Float = 10.5f,
    onClick: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (filled) color else color.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, color.copy(alpha = if (filled) 1f else 0.32f)),
        modifier = modifier.then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
    ) {
        Text(
            text = text,
            fontSize = fontSize.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (filled) Color.White else color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
        )
    }
}

/** Ô nhập số thập phân (cho phép dấu phẩy hoặc dấu chấm) */
@Composable
fun DecimalInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    suffix: String? = null,
    supportingText: String? = null,
    isError: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(filterDecimalInput(it)) },
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        isError = isError,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        trailingIcon = if (suffix != null) {
            { Text(suffix, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(end = 6.dp)) }
        } else null,
        supportingText = if (supportingText != null) {
            { Text(supportingText, fontSize = 11.sp) }
        } else null,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    )
}

@Composable
private fun DialogHeader(icon: String, title: String, subtitle: String, color: Color, onClose: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Text(icon, fontSize = 19.sp) }
            Column {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
            }
        }
        IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Đóng") }
    }
}

@Composable
private fun ErrorBanner(msg: String?) {
    if (msg == null) return
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(msg, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

// =============================================================================
// DIALOG THÊM / SỬA VẬT LIỆU (tham khảo ThemVatTuDialog)
// =============================================================================

@Composable
fun DialogThemSuaVatTu(
    vatTu: D_VATTU?,
    nhomGoiY: List<String>,
    onDismissRequest: () -> Unit,
    onSaved: (D_VATTU) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isEdit = vatTu != null && vatTu.idVtu > 0

    var ten by remember { mutableStateOf(vatTu?.tenVtu ?: "") }
    var ma by remember { mutableStateOf(vatTu?.maVtu ?: "") }
    var dvt by remember { mutableStateOf(vatTu?.dviTinh?.ifBlank { "gram" } ?: "gram") }
    var donGia by remember { mutableStateOf(vatTu?.donGia?.takeIf { it > 0 }?.let { formatSo(it).replace(",", "") } ?: "") }
    var tonDauKy by remember { mutableStateOf("") }
    var toiThieu by remember { mutableStateOf(vatTu?.slToiThieu?.takeIf { it > 0 }?.let { formatSo(it).replace(",", "") } ?: "") }
    var nhom by remember { mutableStateOf(vatTu?.tenNhom ?: "") }
    var ncc by remember { mutableStateOf(vatTu?.tenNcc ?: "") }
    var ghiChu by remember { mutableStateOf(vatTu?.ghiChu ?: "") }
    var hinhAnh by remember { mutableStateOf(vatTu?.hinhAnh ?: "") }
    var ngungDung by remember { mutableStateOf((vatTu?.koSdung ?: 0) == 1) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val dvtChips = listOf("gram", "ml", "kg", "lít", "cái", "chai", "lon", "gói", "quả", "hộp", "ống")

    Dialog(onDismissRequest = { if (!saving) onDismissRequest() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier.systemBarsPadding().imePadding().widthIn(max = PosDialogSize.STANDARD.desktopMaxWidth).fillMaxWidth(0.94f).padding(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DialogHeader(
                    icon = "📦",
                    title = if (isEdit) "SỬA VẬT LIỆU" else "THÊM VẬT LIỆU MỚI",
                    subtitle = "Đơn giá tính theo ĐVT nhỏ nhất dùng trong công thức (gram, ml, cái...)",
                    color = KhoPurple,
                    onClose = { if (!saving) onDismissRequest() }
                )
                ErrorBanner(error)

                OutlinedTextField(
                    value = ten, onValueChange = { ten = it; error = null },
                    label = { Text("Tên vật liệu / nguyên liệu (*)") },
                    placeholder = { Text("VD: Cà phê bột, Sữa đặc, Ly nhựa...") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = ma, onValueChange = { ma = it },
                        label = { Text("Mã vật tư") }, placeholder = { Text("Tự sinh nếu bỏ trống") },
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = dvt, onValueChange = { dvt = it; error = null },
                        label = { Text("Đơn vị tính (*)") },
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                    )
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dvtChips.forEach { c ->
                        KhoChip(text = c, color = KhoPurple, filled = dvt.equals(c, ignoreCase = true), fontSize = 11f, onClick = { dvt = c })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DecimalInputField(
                        value = donGia, onValueChange = { donGia = it },
                        label = "Đơn giá vốn / $dvt", suffix = "đ", modifier = Modifier.weight(1f)
                    )
                    DecimalInputField(
                        value = toiThieu, onValueChange = { toiThieu = it },
                        label = "Tồn tối thiểu (cảnh báo)", suffix = dvt, modifier = Modifier.weight(1f)
                    )
                }
                if (!isEdit) {
                    DecimalInputField(
                        value = tonDauKy, onValueChange = { tonDauKy = it },
                        label = "Tồn kho đầu kỳ", suffix = dvt,
                        supportingText = "Số lượng hiện có khi bắt đầu quản lý (ghi phiếu tồn đầu kỳ)",
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Tồn kho hiện tại: ${formatSo(vatTu?.slTon ?: 0.0)} $dvt • Dùng nút Nhập kho / Kiểm kê để thay đổi tồn.",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }
                OutlinedTextField(
                    value = nhom, onValueChange = { nhom = it },
                    label = { Text("Nhóm vật tư") }, placeholder = { Text("VD: Cà phê, Sữa, Bao bì...") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                if (nhomGoiY.isNotEmpty()) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        nhomGoiY.forEach { n ->
                            KhoChip(text = "📁 $n", color = Color(0xFF0284C7), filled = nhom == n, fontSize = 11f, onClick = { nhom = n })
                        }
                    }
                }
                OutlinedTextField(
                    value = ncc, onValueChange = { ncc = it },
                    label = { Text("Nhà cung cấp") }, singleLine = true,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = ghiChu, onValueChange = { ghiChu = it },
                    label = { Text("Ghi chú") }, maxLines = 2,
                    shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                if (com.kitsoft.quanlysan.config.AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) {
                    LocalImageSelectorSection(
                        imagePath = hinhAnh,
                        fallbackEmoji = "📦",
                        prefix = "vtu",
                        entityIdHint = vatTu?.idVtu ?: 0L,
                        onImagePathChanged = { hinhAnh = it },
                        accentColor = KhoPurple
                    )
                }
                if (isEdit) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Ngưng sử dụng (ẩn khỏi danh sách chọn định lượng)",
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = ngungDung, onCheckedChange = { ngungDung = it })
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismissRequest, enabled = !saving, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                        Text("Hủy")
                    }
                    Button(
                        onClick = {
                            if (ten.isBlank()) { error = "Vui lòng nhập tên vật liệu!"; return@Button }
                            if (dvt.isBlank()) { error = "Vui lòng nhập đơn vị tính!"; return@Button }
                            saving = true
                            scope.launch {
                                val target = (vatTu ?: D_VATTU()).copy(
                                    tenVtu = ten.trim(),
                                    maVtu = ma.trim(),
                                    dviTinh = dvt.trim(),
                                    donGia = donGia.toSoDouble() ?: 0.0,
                                    slToiThieu = toiThieu.toSoDouble() ?: 0.0,
                                    tenNhom = nhom.trim(),
                                    tenNcc = ncc.trim(),
                                    ghiChu = ghiChu.trim(),
                                    hinhAnh = if (com.kitsoft.quanlysan.config.AppConfig.serverType == com.kitsoft.quanlysan.config.ServerType.SQLITE_LOCAL) hinhAnh.trim() else (vatTu?.hinhAnh ?: ""),
                                    koSdung = if (ngungDung) 1 else 0
                                )
                                val res = KhoRepository.saveVatTu(target, tonDauKy.toSoDouble() ?: 0.0)
                                saving = false
                                res.onSuccess { onSaved(it) }.onFailure { error = it.message ?: "Không thể lưu vật liệu!" }
                            }
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = KhoPurple),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.4f)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isEdit) "Lưu thay đổi" else "Thêm vật liệu", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// DIALOG NHẬP KHO / XUẤT HỦY / KIỂM KÊ (tham khảo DialogNhapKhoVatTu)
// =============================================================================

@Composable
fun DialogNhapXuatKho(
    mode: LoaiPhieuKho,
    preSelected: D_VATTU?,
    vatTuList: List<D_VATTU>,
    onDismissRequest: () -> Unit,
    onDone: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(preSelected) }
    var search by remember { mutableStateOf("") }
    var soLuong by remember { mutableStateOf(if (mode == LoaiPhieuKho.KIEM_KE) (preSelected?.slTon?.let { formatSo(it).replace(",", "") } ?: "") else "") }
    var donGia by remember { mutableStateOf(preSelected?.donGia?.takeIf { it > 0 }?.let { formatSo(it).replace(",", "") } ?: "") }
    var tongTienMua by remember { mutableStateOf("") }
    var lastPriceSource by remember { mutableStateOf("UNIT") } // "UNIT" | "TOTAL"
    var loaiXuat by remember { mutableStateOf("XUAT_HUY") } // "XUAT_HUY" | "XUAT_NOI_BO"
    var capNhatGia by remember { mutableStateOf(true) }
    var soChungTu by remember { mutableStateOf("") }
    var ghiChu by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    val (title, icon, color) = when (mode) {
        LoaiPhieuKho.XUAT_HUY -> if (loaiXuat == "XUAT_NOI_BO") {
            Triple("XUẤT DÙNG NỘI BỘ", "🏠", Color(0xFFEA580C))
        } else {
            Triple("XUẤT KHO / HAO HỤT", "📤", Color(0xFFDC2626))
        }
        LoaiPhieuKho.KIEM_KE -> Triple("KIỂM KÊ TỒN KHO", "📋", KhoPurple)
        else -> Triple("NHẬP KHO VẬT LIỆU", "📥", KhoGreen)
    }

    val sl = soLuong.toSoDouble() ?: 0.0
    val dg = donGia.toSoDouble() ?: 0.0
    val vt = selected

    Dialog(onDismissRequest = { if (!saving) onDismissRequest() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier.systemBarsPadding().imePadding().widthIn(max = PosDialogSize.STANDARD.desktopMaxWidth).fillMaxWidth(0.94f).padding(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DialogHeader(
                    icon = icon,
                    title = if (vt != null) "$title: ${vt.tenVtu}" else title,
                    subtitle = when (mode) {
                        LoaiPhieuKho.XUAT_HUY -> "Ghi nhận nguyên liệu hư hỏng, hết hạn hoặc xuất dùng nội bộ quán"
                        LoaiPhieuKho.KIEM_KE -> "Nhập số tồn thực tế, hệ thống tự ghi phiếu chênh lệch"
                        else -> "Cộng tồn kho và tự tính đơn giá vốn bình quân gia quyền"
                    },
                    color = color,
                    onClose = { if (!saving) onDismissRequest() }
                )
                ErrorBanner(error)

                if (mode == LoaiPhieuKho.XUAT_HUY) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        KhoChip(
                            text = "🗑️ Xuất hủy / hao hụt",
                            color = Color(0xFFDC2626),
                            filled = loaiXuat == "XUAT_HUY",
                            fontSize = 12f,
                            modifier = Modifier.weight(1f),
                            onClick = { loaiXuat = "XUAT_HUY" }
                        )
                        KhoChip(
                            text = "🏠 Xuất dùng nội bộ",
                            color = Color(0xFFEA580C),
                            filled = loaiXuat == "XUAT_NOI_BO",
                            fontSize = 12f,
                            modifier = Modifier.weight(1f),
                            onClick = { loaiXuat = "XUAT_NOI_BO" }
                        )
                    }
                }

                if (vt == null) {
                    OutlinedTextField(
                        value = search, onValueChange = { search = it },
                        label = { Text("Tìm & chọn vật liệu (*)") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                    )
                    val filtered = remember(search, vatTuList) {
                        vatTuList.filter { it.dangDung && (search.isBlank() || it.tenVtu.containsVietnamese(search) || it.maVtu.containsVietnamese(search)) }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp)
                    ) {
                        LazyColumn {
                            items(filtered, key = { it.idVtu }) { item ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        selected = item
                                        error = null
                                        if (mode == LoaiPhieuKho.KIEM_KE) soLuong = formatSo(item.slTon).replace(",", "")
                                        if (item.donGia > 0) donGia = formatSo(item.donGia).replace(",", "")
                                    }.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.tenVtu, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${item.maVtu} • ${formatDonGiaVt(item.donGia)}/${item.dviTinh}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    KhoChip("Tồn ${formatSo(item.slTon)} ${item.dviTinh}", if (item.hetHang) Color(0xFFDC2626) else if (item.sapHet) Color(0xFFD97706) else KhoGreen)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = color.copy(alpha = 0.08f),
                        border = BorderStroke(1.dp, color.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(vt.tenVtu, fontWeight = FontWeight.Bold, fontSize = 13.5.sp, color = color)
                                Text("Đơn giá vốn: ${formatDonGiaVt(vt.donGia)}/${vt.dviTinh}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            KhoChip("Tồn: ${formatSo(vt.slTon)} ${vt.dviTinh}", color, filled = true, fontSize = 11.5f)
                            if (preSelected == null) {
                                IconButton(onClick = { selected = null }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = "Đổi vật liệu", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                DecimalInputField(
                    value = soLuong,
                    onValueChange = { newVal ->
                        soLuong = newVal
                        error = null
                        if (mode == LoaiPhieuKho.NHAP) {
                            val newSl = newVal.toSoDouble() ?: 0.0
                            if (newSl > 0.0) {
                                if (lastPriceSource == "TOTAL") {
                                    val tt = tongTienMua.toSoDouble() ?: 0.0
                                    if (tt > 0.0) donGia = formatSo(tt / newSl).replace(",", "")
                                } else {
                                    val curDg = donGia.toSoDouble() ?: 0.0
                                    if (curDg > 0.0) tongTienMua = formatSo(newSl * curDg).replace(",", "")
                                }
                            }
                        }
                    },
                    label = when (mode) {
                        LoaiPhieuKho.KIEM_KE -> "Số lượng tồn thực tế (*)"
                        LoaiPhieuKho.XUAT_HUY -> if (loaiXuat == "XUAT_NOI_BO") "Số lượng xuất nội bộ (*)" else "Số lượng xuất hủy (*)"
                        else -> "Số lượng nhập (*)"
                    },
                    suffix = vt?.dviTinh,
                    modifier = Modifier.fillMaxWidth()
                )

                if (mode == LoaiPhieuKho.NHAP) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DecimalInputField(
                            value = donGia,
                            onValueChange = { newDgStr ->
                                donGia = newDgStr
                                lastPriceSource = "UNIT"
                                val curSl = soLuong.toSoDouble() ?: 0.0
                                val curDg = newDgStr.toSoDouble() ?: 0.0
                                if (curSl > 0.0 && curDg > 0.0) {
                                    tongTienMua = formatSo(curSl * curDg).replace(",", "")
                                }
                            },
                            label = "Đơn giá / ${vt?.dviTinh ?: "ĐVT"}",
                            suffix = "đ",
                            modifier = Modifier.weight(1f)
                        )
                        DecimalInputField(
                            value = tongTienMua,
                            onValueChange = { newTtStr ->
                                tongTienMua = newTtStr
                                lastPriceSource = "TOTAL"
                                val curSl = soLuong.toSoDouble() ?: 0.0
                                val curTt = newTtStr.toSoDouble() ?: 0.0
                                if (curSl > 0.0 && curTt > 0.0) {
                                    donGia = formatSo(curTt / curSl).replace(",", "")
                                }
                            },
                            label = "Hoặc Tổng tiền mua",
                            suffix = "đ",
                            supportingText = "Nhập tổng tiền để tự chia đơn giá",
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = soChungTu, onValueChange = { soChungTu = it },
                        label = { Text("Số HĐ / Phiếu nhập") }, placeholder = { Text("PNK-001") },
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { capNhatGia = !capNhatGia }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = capNhatGia, onCheckedChange = { capNhatGia = it })
                        Text("Cập nhật đơn giá vốn bình quân gia quyền (tự tính lại giá vốn các món dùng nguyên liệu này)", fontSize = 12.sp)
                    }
                }

                OutlinedTextField(
                    value = ghiChu, onValueChange = { ghiChu = it },
                    label = { Text(if (mode == LoaiPhieuKho.NHAP) "Ghi chú / Nhà cung cấp" else "Lý do / Ghi chú") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )

                // Box tổng kết
                if (vt != null) {
                    val tonSau = when (mode) {
                        LoaiPhieuKho.NHAP -> vt.slTon + sl
                        LoaiPhieuKho.XUAT_HUY -> vt.slTon - sl
                        else -> sl
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (mode == LoaiPhieuKho.NHAP) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("💰 Tổng tiền nhập hàng:", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                    Text(formatTien(sl * dg), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = KhoGreen)
                                }
                            }
                            if (mode == LoaiPhieuKho.KIEM_KE) {
                                val diff = sl - vt.slTon
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Chênh lệch so với sổ sách:", fontSize = 12.5.sp)
                                    Text(
                                        (if (diff > 0) "+" else "") + formatSo(diff) + " " + vt.dviTinh,
                                        fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                        color = if (diff < 0) Color(0xFFDC2626) else if (diff > 0) KhoGreen else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tồn kho sau giao dịch:", fontSize = 12.5.sp)
                                Text(
                                    "${formatSo(tonSau)} ${vt.dviTinh}",
                                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    color = if (tonSau < 0) Color(0xFFDC2626) else color
                                )
                            }
                            if (tonSau < 0) {
                                Text("⚠️ Tồn kho sẽ âm, vui lòng kiểm tra lại số lượng.", fontSize = 11.5.sp, color = Color(0xFFDC2626))
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onDismissRequest, enabled = !saving, modifier = Modifier.weight(1f), shape = RoundedCornerShape(10.dp)) {
                        Text("Hủy")
                    }
                    Button(
                        onClick = {
                            val target = selected
                            if (target == null) { error = "Vui lòng chọn vật liệu!"; return@Button }
                            if (mode != LoaiPhieuKho.KIEM_KE && sl <= 0.0) { error = "Số lượng phải lớn hơn 0!"; return@Button }
                            if (mode == LoaiPhieuKho.KIEM_KE && soLuong.isBlank()) { error = "Vui lòng nhập số tồn thực tế!"; return@Button }
                            if (mode == LoaiPhieuKho.XUAT_HUY && sl > target.slTon + 1e-6) {
                                error = "Không đủ tồn kho để xuất (hiện còn ${formatSo(target.slTon)} ${target.dviTinh})!"
                                return@Button
                            }
                            saving = true
                            scope.launch {
                                val res = when (mode) {
                                    LoaiPhieuKho.XUAT_HUY -> KhoRepository.xuatHuy(target.idVtu, sl, ghiChu.trim(), loaiXuat = loaiXuat)
                                    LoaiPhieuKho.KIEM_KE -> KhoRepository.kiemKe(target.idVtu, sl, ghiChu.trim())
                                    else -> KhoRepository.nhapKho(target.idVtu, sl, dg, capNhatGia, soChungTu.trim(), ghiChu.trim())
                                }
                                saving = false
                                res.onSuccess { ton ->
                                    val action = when (mode) {
                                        LoaiPhieuKho.XUAT_HUY -> if (loaiXuat == "XUAT_NOI_BO") {
                                            "Đã xuất nội bộ ${formatSo(sl)} ${target.dviTinh}"
                                        } else {
                                            "Đã xuất hủy ${formatSo(sl)} ${target.dviTinh}"
                                        }
                                        LoaiPhieuKho.KIEM_KE -> "Đã kiểm kê"
                                        else -> "Đã nhập ${formatSo(sl)} ${target.dviTinh}"
                                    }
                                    onDone("$action ${target.tenVtu}. Tồn mới: ${formatSo(ton)} ${target.dviTinh}")
                                }.onFailure { error = it.message ?: "Thao tác kho thất bại!" }
                            }
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = color),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.4f)
                    ) {
                        if (saving) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when (mode) {
                                    LoaiPhieuKho.XUAT_HUY -> "Xác nhận xuất"
                                    LoaiPhieuKho.KIEM_KE -> "Lưu kiểm kê"
                                    else -> "Lưu nhập kho"
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// DIALOG CHỌN MÓN ĐỂ COPY ĐỊNH LƯỢNG (tham khảo ChonMonCopyDialog)
// =============================================================================

@Composable
fun DialogCopyDinhLuong(
    targetMon: D_FOOD_MON,
    menuList: List<D_FOOD_MON>,
    summary: Map<Long, DinhLuongSummary>,
    onDismissRequest: () -> Unit,
    onPick: (D_FOOD_MON) -> Unit
) {
    var search by remember { mutableStateOf("") }
    val candidates = remember(menuList, summary, search) {
        menuList.filter {
            it.idFood != targetMon.idFood && (summary[it.idFood]?.soThanhPhan ?: 0) > 0 &&
                    (search.isBlank() || it.tenFood.containsVietnamese(search))
        }
    }
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier.systemBarsPadding().imePadding().widthIn(max = PosDialogSize.STANDARD.desktopMaxWidth).fillMaxWidth(0.94f).heightIn(max = 620.dp).padding(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                DialogHeader(
                    icon = "📋",
                    title = "COPY ĐỊNH LƯỢNG TỪ MÓN KHÁC",
                    subtitle = "Sao chép toàn bộ thành phần sang món: ${targetMon.tenFood}",
                    color = Color(0xFFE91E63),
                    onClose = onDismissRequest
                )
                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Tìm món nguồn...") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                if (candidates.isEmpty()) {
                    Text(
                        "Chưa có món nào khác đã thiết lập định lượng.",
                        fontSize = 12.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 20.dp)
                    )
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f, fill = false)) {
                        items(candidates, key = { it.idFood }) { mon ->
                            val s = summary[mon.idFood]
                            Surface(
                                onClick = { onPick(mon) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(mon.icon, fontSize = 20.sp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(mon.tenFood, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("${s?.soThanhPhan ?: 0} thành phần • Giá vốn ${formatTien((s?.giaVon ?: 0L).toDouble())}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color(0xFFE91E63), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Hộp thông số nhỏ dạng KPI */
@Composable
fun KhoKpiBox(title: String, value: String, color: Color, modifier: Modifier = Modifier, minHeight: Dp = 0.dp) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.25f)),
        modifier = modifier.heightIn(min = minHeight)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(title, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
