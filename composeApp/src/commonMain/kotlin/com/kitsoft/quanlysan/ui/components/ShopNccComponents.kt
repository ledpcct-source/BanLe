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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

/**
 * Hộp thoại Thêm / Sửa Nhà cung cấp (tham khảo ThemNhaCungCapDialog bên Vaadin)
 */
@Composable
fun DialogThemSuaNcc(
    ncc: D_NHA_CUNG_CAP?,
    onDismiss: () -> Unit,
    onSaved: (D_NHA_CUNG_CAP) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isEdit = ncc != null
    var ten by remember { mutableStateOf(ncc?.tenNcc ?: "") }
    var dienThoai by remember { mutableStateOf(ncc?.dienThoai ?: "") }
    var nguoiLienHe by remember { mutableStateOf(ncc?.nguoiLienHe ?: "") }
    var diaChi by remember { mutableStateOf(ncc?.diaChi ?: "") }
    var hinhThuc by remember { mutableStateOf(ncc?.hinhThuc ?: HinhThucTtNcc.CHUYEN_KHOAN) }
    var hanTt by remember { mutableStateOf(ncc?.hanThanhToan ?: "Cuối tháng") }
    var ghiChu by remember { mutableStateOf(ncc?.ghiChu ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val hanTtPresets = listOf("Trả ngay", "7 ngày", "15 ngày", "30 ngày", "Cuối tháng")

    Dialog(onDismissRequest = { if (!saving) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.94f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isEdit) "✏️ Cập nhật nhà cung cấp" else "➕ Thêm nhà cung cấp mới",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, enabled = !saving) { Icon(Icons.Default.Close, contentDescription = "Đóng") }
                }
                if (errorMsg != null) {
                    Surface(shape = RoundedCornerShape(10.dp), color = PosColors.RoseBg) {
                        Text(errorMsg!!, color = PosColors.Rose, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp))
                    }
                }
                OutlinedTextField(
                    value = ten, onValueChange = { ten = it },
                    label = { Text("Tên nhà cung cấp / đối tác (*)") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dienThoai, onValueChange = { dienThoai = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(20) },
                        label = { Text("Số điện thoại") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = nguoiLienHe, onValueChange = { nguoiLienHe = it },
                        label = { Text("Người liên hệ") },
                        singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = diaChi, onValueChange = { diaChi = it },
                    label = { Text("Địa chỉ") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                Text("Hình thức thanh toán", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HinhThucTtNcc.entries.forEach { ht ->
                        val sel = hinhThuc == ht
                        Surface(
                            onClick = { hinhThuc = ht },
                            shape = RoundedCornerShape(10.dp),
                            color = if (sel) Color(ht.colorHex) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (sel) Color(ht.colorHex) else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = "${ht.icon} ${ht.label}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (sel) Color.White else Color(ht.colorHex),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp)
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = hanTt, onValueChange = { hanTt = it },
                    label = { Text("Thời hạn thanh toán") },
                    placeholder = { Text("VD: 30 ngày, Cuối tháng...") },
                    singleLine = true, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    hanTtPresets.forEach { p ->
                        FilterPill(label = p, selected = hanTt == p, color = PosColors.Blue) { hanTt = p }
                    }
                }
                OutlinedTextField(
                    value = ghiChu, onValueChange = { ghiChu = it },
                    label = { Text("Ghi chú (STK ngân hàng, mặt hàng chuyên cung cấp...)") },
                    minLines = 2, maxLines = 3, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, enabled = !saving, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).height(46.dp)) {
                        Text("Đóng")
                    }
                    Button(
                        onClick = {
                            if (ten.isBlank()) {
                                errorMsg = "Vui lòng nhập tên nhà cung cấp!"
                                return@Button
                            }
                            saving = true
                            errorMsg = null
                            scope.launch {
                                val res = KhoRepository.saveNcc(
                                    (ncc ?: D_NHA_CUNG_CAP()).copy(
                                        tenNcc = ten.trim(),
                                        dienThoai = dienThoai.trim(),
                                        nguoiLienHe = nguoiLienHe.trim(),
                                        diaChi = diaChi.trim(),
                                        hinhThucTt = hinhThuc.code,
                                        hanThanhToan = hanTt.trim(),
                                        ghiChu = ghiChu.trim()
                                    )
                                )
                                saving = false
                                res.onSuccess { onSaved(it) }.onFailure { errorMsg = it.message ?: "Không thể lưu nhà cung cấp!" }
                            }
                        },
                        enabled = !saving,
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.4f).height(46.dp)
                    ) {
                        Text(if (saving) "Đang lưu..." else "Lưu nhà cung cấp", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Hộp thoại Trả nợ NCC (cho phép trả một phần, mặc định = số còn nợ)
 */
@Composable
fun DialogTraNoNcc(
    ncc: D_NHA_CUNG_CAP,
    onDismiss: () -> Unit,
    onDone: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var soTienStr by remember { mutableStateOf(ncc.conNo.toString()) }
    var hinhThuc by remember { mutableStateOf(if (ncc.hinhThuc == HinhThucTtNcc.TIEN_MAT) "TIEN_MAT" else "CHUYEN_KHOAN") }
    var noiDung by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val soTien = soTienStr.filter { it.isDigit() }.toLongOrNull() ?: 0L

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        modifier = Modifier.systemBarsPadding().imePadding(),
        title = { Text("💸 Trả nợ nhà cung cấp", fontWeight = FontWeight.ExtraBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(ncc.tenNcc, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Surface(shape = RoundedCornerShape(10.dp), color = PosColors.RoseBg) {
                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Tổng nhập: ${formatMoney(ncc.tongNhap)} • Đã trả: ${formatMoney(ncc.daTra)}", fontSize = 12.sp)
                        Text("Còn nợ: ${formatMoney(ncc.conNo)}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Rose)
                    }
                }
                if (errorMsg != null) Text(errorMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = soTienStr,
                    onValueChange = { soTienStr = it.filter { c -> c.isDigit() } },
                    label = { Text("Số tiền trả lần này (*)") },
                    suffix = { Text("đ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(25, 50, 100).forEach { pct ->
                        val v = ncc.conNo * pct / 100
                        FilterPill(label = if (pct == 100) "Trả hết" else "$pct%", selected = soTien == v && v > 0, color = PosColors.Emerald) {
                            soTienStr = v.toString()
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterPill("💵 Tiền mặt", hinhThuc == "TIEN_MAT", PosColors.Amber) { hinhThuc = "TIEN_MAT" }
                    FilterPill("🏦 Chuyển khoản", hinhThuc == "CHUYEN_KHOAN", PosColors.Emerald) { hinhThuc = "CHUYEN_KHOAN" }
                }
                OutlinedTextField(
                    value = noiDung,
                    onValueChange = { noiDung = it },
                    label = { Text("Nội dung / Ghi chú") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (soTien <= 0L) {
                        errorMsg = "Vui lòng nhập số tiền hợp lệ!"
                        return@Button
                    }
                    if (soTien > ncc.conNo) {
                        errorMsg = "Số tiền vượt quá số còn nợ!"
                        return@Button
                    }
                    saving = true
                    scope.launch {
                        val res = KhoRepository.traNoNcc(ncc.idNcc, soTien, hinhThuc, noiDung)
                        saving = false
                        res.onSuccess { pc -> onDone("Đã lập phiếu chi ${pc.soPhieu}: trả ${formatMoney(pc.soTien)} cho ${ncc.tenNcc}") }
                            .onFailure { errorMsg = it.message ?: "Không thể lưu phiếu chi!" }
                    }
                },
                enabled = !saving,
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
            ) { Text(if (saving) "Đang lưu..." else "Xác nhận trả", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss, enabled = !saving) { Text("Hủy") } }
    )
}

/**
 * Hộp thoại lịch sử giao dịch với 1 NCC: các phiếu nhập (gom theo số chứng từ) & các phiếu chi trả nợ
 */
@Composable
fun DialogLichSuNcc(
    ncc: D_NHA_CUNG_CAP,
    onDismiss: () -> Unit,
    onShowFlash: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val khoVersion by KhoRepository.version.collectAsState()
    var tab by remember { mutableStateOf(0) }
    var phieuNhap by remember { mutableStateOf<List<D_PHIEU_KHO>>(emptyList()) }
    var phieuChi by remember { mutableStateOf<List<D_PHIEU_CHI_NCC>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var confirmDeleteChi by remember { mutableStateOf<D_PHIEU_CHI_NCC?>(null) }
    val canNhapKho = SessionManager.hasPermission(StaffPermission.NHAP_KHO)

    LaunchedEffect(ncc.idNcc, khoVersion) {
        loading = true
        phieuNhap = KhoRepository.getPhieuNhapTheoNcc(ncc.idNcc).filter { it.loai == "NHAP" }
        phieuChi = KhoRepository.getPhieuChiNcc(ncc.idNcc)
        loading = false
    }
    val nhomPhieu = remember(phieuNhap) {
        phieuNhap.groupBy { it.soChungTu.ifBlank { "PN-${it.createdAt}" } }.entries.toList()
    }
    val current = KhoRepository.nccList.collectAsState().value.firstOrNull { it.idNcc == ncc.idNcc } ?: ncc

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.WIDE.desktopMaxWidth)
                .fillMaxWidth(0.96f)
                .fillMaxHeight(0.9f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("🏭 ${current.tenNcc}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = listOf(current.dienThoai, current.nguoiLienHe, current.hinhThuc.label).filter { it.isNotBlank() }.joinToString(" • "),
                            fontSize = 11.5.sp,
                            color = PosColors.TextMuted
                        )
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Đóng") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NccMoneyCell("Tổng nhập", formatMoney(current.tongNhap), PosColors.Blue, Modifier.weight(1f))
                    NccMoneyCell("Đã trả", formatMoney(current.daTra), PosColors.EmeraldDark, Modifier.weight(1f))
                    NccMoneyCell("Còn nợ", formatMoney(current.conNo), if (current.conNo > 0) PosColors.Rose else PosColors.Slate, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterPill("📥 Phiếu nhập (${nhomPhieu.size})", tab == 0, PosColors.Blue) { tab = 0 }
                    FilterPill("💸 Phiếu chi (${phieuChi.size})", tab == 1, PosColors.Emerald) { tab = 1 }
                }
                if (loading) {
                    Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (tab == 0) {
                    if (nhomPhieu.isEmpty()) {
                        Box(modifier = Modifier.weight(1f)) {
                            EmptyStateView(title = "Chưa có phiếu nhập", subtitle = "Các lần nhập hàng chọn NCC này sẽ hiển thị tại đây.", emoji = "📥")
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(nhomPhieu, key = { it.key }) { (soCt, lines) ->
                                PosCard {
                                    Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(soCt, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                            Text(formatMoney(lines.sumOf { it.thanhTien }), fontWeight = FontWeight.ExtraBold, color = PosColors.Blue)
                                        }
                                        Text(
                                            "${lines.first().ngay} • ${lines.size} mặt hàng • NV: ${lines.first().nguoiTao}",
                                            fontSize = 11.sp,
                                            color = PosColors.TextMuted
                                        )
                                        lines.forEach { l ->
                                            Text(
                                                text = "• ${l.tenVtu}: ${formatSo(l.soLuong)} ${l.dviTinh} × ${formatDonGiaVt(l.donGia)}" +
                                                    if (l.hanSuDung.isNotBlank()) " • HSD ${formatNgayVn(l.hanSuDung)}" else "",
                                                fontSize = 11.5.sp,
                                                color = PosColors.TextSecondary,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (phieuChi.isEmpty()) {
                        Box(modifier = Modifier.weight(1f)) {
                            EmptyStateView(title = "Chưa có phiếu chi", subtitle = "Khi trả nợ hoặc thanh toán ngay lúc nhập, phiếu chi sẽ lưu tại đây.", emoji = "💸")
                        }
                    } else {
                        LazyColumn(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(phieuChi, key = { it.idPhieuChi }) { pc ->
                                PosCard {
                                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${pc.soPhieu} • ${if (pc.hinhThuc == "CHUYEN_KHOAN") "🏦 CK" else "💵 TM"}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text("${pc.ngay} • ${pc.nguoiTao}", fontSize = 11.sp, color = PosColors.TextMuted)
                                            if (pc.noiDung.isNotBlank()) Text(pc.noiDung, fontSize = 11.5.sp, color = PosColors.TextSecondary)
                                        }
                                        Text(formatMoney(pc.soTien), fontWeight = FontWeight.ExtraBold, color = PosColors.EmeraldDark)
                                        if (canNhapKho) {
                                            IconButton(onClick = { confirmDeleteChi = pc }) {
                                                Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa phiếu chi", tint = PosColors.Rose)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDeleteChi?.let { pc ->
        AlertDialog(
            onDismissRequest = { confirmDeleteChi = null },
            title = { Text("Xóa phiếu chi ${pc.soPhieu}?") },
            text = { Text("Số tiền ${formatMoney(pc.soTien)} sẽ được cộng trả lại vào công nợ của ${pc.tenNcc}.") },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteChi = null
                        scope.launch {
                            KhoRepository.deletePhieuChi(pc.idPhieuChi)
                                .onSuccess { onShowFlash("ĐÃ XÓA PHIẾU CHI", "Đã hủy phiếu ${pc.soPhieu}") }
                                .onFailure { onShowFlash("LỖI", it.message ?: "Không thể xóa phiếu chi") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xóa") }
            },
            dismissButton = { OutlinedButton(onClick = { confirmDeleteChi = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun NccMoneyCell(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(shape = RoundedCornerShape(10.dp), color = color.copy(alpha = 0.08f), modifier = modifier) {
        Column(modifier = Modifier.padding(8.dp)) {
            Text(label, fontSize = 11.sp, color = PosColors.TextMuted)
            Text(value, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = color, maxLines = 1)
        }
    }
}

/**
 * Nội dung Tab "Nhà cung cấp" trong màn Kho Shop: danh bạ NCC + công nợ phải trả
 */
@Composable
fun NccTabContent(
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val nccList by KhoRepository.nccList.collectAsState()
    val canNhapKho = SessionManager.hasPermission(StaffPermission.NHAP_KHO)

    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(0) } // 0 tất cả, 1 đang nợ, 2 CK, 3 TM, 4 công nợ, 5 ngưng
    var editTarget by remember { mutableStateOf<D_NHA_CUNG_CAP?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var traNoTarget by remember { mutableStateOf<D_NHA_CUNG_CAP?>(null) }
    var lichSuTarget by remember { mutableStateOf<D_NHA_CUNG_CAP?>(null) }
    var deleteTarget by remember { mutableStateOf<D_NHA_CUNG_CAP?>(null) }

    LaunchedEffect(Unit) { KhoRepository.refreshNcc() }

    val active = nccList.filter { it.dangDung }
    val tongNo = active.sumOf { it.conNo }
    val soDangNo = active.count { it.conNo > 0L }
    val tongNhap = active.sumOf { it.tongNhap }

    val filtered = remember(nccList, search, filter) {
        nccList.filter { n ->
            val okSearch = search.isBlank() || n.tenNcc.containsVietnamese(search) || n.dienThoai.contains(search) ||
                n.nguoiLienHe.containsVietnamese(search) || n.diaChi.containsVietnamese(search) || n.maNcc.containsVietnamese(search)
            val okFilter = when (filter) {
                1 -> n.dangDung && n.conNo > 0L
                2 -> n.dangDung && n.hinhThuc == HinhThucTtNcc.CHUYEN_KHOAN
                3 -> n.dangDung && n.hinhThuc == HinhThucTtNcc.TIEN_MAT
                4 -> n.dangDung && n.hinhThuc == HinhThucTtNcc.CONG_NO
                5 -> !n.dangDung
                else -> n.dangDung
            }
            okSearch && okFilter
        }
    }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiMetricCard(
                title = "Nhà cung cấp",
                value = "${active.size} đối tác",
                subtitle = "Nhập: ${formatMoney(tongNhap)}",
                accentColor = PosColors.Blue,
                icon = Icons.Default.Business,
                onClick = { filter = 0 },
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "Công nợ phải trả",
                value = formatMoney(tongNo),
                subtitle = "$soDangNo đang nợ",
                accentColor = if (tongNo > 0) PosColors.Rose else PosColors.Emerald,
                icon = Icons.Default.AccountBalanceWallet,
                onClick = { filter = 1 },
                modifier = Modifier.weight(1f)
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PosSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Tìm tên NCC, SĐT, người liên hệ, địa chỉ...",
                height = 38.dp,
                modifier = Modifier.weight(1f)
            )
            if (canNhapKho) {
                Button(
                    onClick = { showAdd = true },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                    shape = RoundedCornerShape(9.dp),
                    contentPadding = PaddingValues(horizontal = 11.dp, vertical = 0.dp),
                    modifier = Modifier.height(38.dp)
                ) {
                    Icon(Icons.Default.AddBusiness, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = if (windowInfo.isCompactScreen) "Thêm" else "Thêm NCC",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterPill("Tất cả (${active.size})", filter == 0) { filter = 0 }
            FilterPill("🔴 Đang nợ ($soDangNo)", filter == 1, PosColors.Rose) { filter = 1 }
            FilterPill("🏦 Chuyển khoản", filter == 2, Color(HinhThucTtNcc.CHUYEN_KHOAN.colorHex)) { filter = 2 }
            FilterPill("💵 Tiền mặt", filter == 3, Color(HinhThucTtNcc.TIEN_MAT.colorHex)) { filter = 3 }
            FilterPill("📒 Công nợ gối đầu", filter == 4, Color(HinhThucTtNcc.CONG_NO.colorHex)) { filter = 4 }
            val ngung = nccList.count { !it.dangDung }
            if (ngung > 0) FilterPill("⏸ Ngưng ($ngung)", filter == 5, PosColors.Slate) { filter = 5 }
        }

        if (filtered.isEmpty()) {
            EmptyStateView(
                title = if (nccList.isEmpty()) "Chưa có nhà cung cấp" else "Không có NCC phù hợp",
                subtitle = "",
                emoji = "🏭",
                actionLabel = if (canNhapKho) "+ Thêm nhà cung cấp" else null,
                onActionClick = if (canNhapKho) ({ showAdd = true }) else null
            )
        } else {
            val isCompact = windowInfo.isCompactScreen
            PosDataTableCard(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                headerContent = {
                    if (isCompact) {
                        PosTableHeaderCell("Nhà cung cấp / SĐT", Modifier.weight(1.4f))
                        PosTableHeaderCell("Còn nợ", Modifier.weight(0.85f), TextAlign.End)
                        PosTableHeaderCell("", Modifier.width(86.dp), TextAlign.End)
                    } else {
                        PosTableHeaderCell("#", Modifier.width(34.dp))
                        PosTableHeaderCell("Nhà cung cấp", Modifier.weight(1.4f))
                        PosTableHeaderCell("Liên hệ / SĐT", Modifier.weight(1.05f))
                        PosTableHeaderCell("Hình thức", Modifier.width(108.dp), TextAlign.Center)
                        PosTableHeaderCell("Phiếu", Modifier.width(58.dp), TextAlign.End)
                        PosTableHeaderCell("Tổng nhập", Modifier.width(104.dp), TextAlign.End)
                        PosTableHeaderCell("Còn nợ", Modifier.width(104.dp), TextAlign.End)
                        PosTableHeaderCell("Thao tác", Modifier.width(142.dp), TextAlign.End)
                    }
                }
            ) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(filtered.size, key = { filtered[it].idNcc }) { idx ->
                        val n = filtered[idx]
                        val rowBg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f) else Color.Transparent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(rowBg)
                                .clickable { lichSuTarget = n }
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isCompact) {
                                Column(modifier = Modifier.weight(1.4f).padding(end = 6.dp)) {
                                    Text(n.tenNcc, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val sub = listOfNotNull(n.dienThoai.takeIf { it.isNotBlank() }, n.nguoiLienHe.takeIf { it.isNotBlank() }).joinToString(" • ")
                                    if (sub.isNotEmpty()) {
                                        Text(sub, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                PosTableBodyCell(
                                    text = formatMoney(n.conNo),
                                    modifier = Modifier.weight(0.85f),
                                    align = TextAlign.End,
                                    bold = true,
                                    color = if (n.conNo > 0L) PosColors.Rose else PosColors.EmeraldDark
                                )
                                Row(modifier = Modifier.width(86.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                                    if (canNhapKho && n.conNo > 0L) {
                                        Surface(
                                            onClick = { traNoTarget = n },
                                            shape = RoundedCornerShape(6.dp),
                                            color = PosColors.Emerald.copy(alpha = 0.14f)
                                        ) {
                                            Text("Trả", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                                        }
                                    }
                                    if (canNhapKho) {
                                        IconButton(onClick = { editTarget = n }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.Edit, contentDescription = "Sửa", tint = PosColors.Blue, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            } else {
                                IconButton(
                                    onClick = { scope.launch { KhoRepository.togglePinNcc(n.idNcc, n.isPin != 1) } },
                                    modifier = Modifier.width(34.dp).size(24.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PushPin,
                                        contentDescription = "Ghim",
                                        tint = if (n.isPin == 1) PosColors.Amber else PosColors.TextMuted.copy(alpha = 0.45f),
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1.4f).padding(end = 6.dp)) {
                                    Text(n.tenNcc, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (n.diaChi.isNotBlank()) {
                                        Text(n.diaChi, fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                PosTableBodyCell(
                                    text = listOfNotNull(n.dienThoai.takeIf { it.isNotBlank() }, n.nguoiLienHe.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "—" },
                                    modifier = Modifier.weight(1.05f),
                                    color = PosColors.TextSecondary
                                )
                                Box(modifier = Modifier.width(108.dp), contentAlignment = Alignment.Center) {
                                    StatusPill("${n.hinhThuc.icon} ${n.hinhThuc.label}", Color(n.hinhThuc.colorHex), fontSize = 10f)
                                }
                                PosTableBodyCell("${n.soPhieuNhap}", Modifier.width(58.dp), TextAlign.End)
                                PosTableBodyCell(formatMoney(n.tongNhap), Modifier.width(104.dp), TextAlign.End)
                                PosTableBodyCell(
                                    text = formatMoney(n.conNo),
                                    modifier = Modifier.width(104.dp),
                                    align = TextAlign.End,
                                    bold = true,
                                    color = if (n.conNo > 0L) PosColors.Rose else PosColors.EmeraldDark
                                )
                                Row(
                                    modifier = Modifier.width(142.dp),
                                    horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.End),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (canNhapKho && n.conNo > 0L) {
                                        Surface(
                                            onClick = { traNoTarget = n },
                                            shape = RoundedCornerShape(6.dp),
                                            color = PosColors.Emerald.copy(alpha = 0.14f),
                                            border = BorderStroke(0.8.dp, PosColors.Emerald.copy(alpha = 0.45f))
                                        ) {
                                            Text(
                                                text = "Trả nợ",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = PosColors.EmeraldDark,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    if (canNhapKho) {
                                        IconButton(onClick = { editTarget = n }, modifier = Modifier.size(26.dp)) {
                                            Icon(Icons.Default.Edit, contentDescription = "Sửa", tint = PosColors.Blue, modifier = Modifier.size(15.dp))
                                        }
                                        IconButton(onClick = { deleteTarget = n }, modifier = Modifier.size(26.dp)) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa", tint = PosColors.Rose, modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                    }
                }
            }
        }
    }

    if (showAdd || editTarget != null) {
        DialogThemSuaNcc(
            ncc = editTarget,
            onDismiss = {
                showAdd = false
                editTarget = null
            },
            onSaved = { saved ->
                val wasEdit = editTarget != null
                showAdd = false
                editTarget = null
                onShowFlash(if (wasEdit) "ĐÃ CẬP NHẬT NCC" else "ĐÃ THÊM NCC", saved.tenNcc)
            }
        )
    }
    traNoTarget?.let { n ->
        DialogTraNoNcc(
            ncc = n,
            onDismiss = { traNoTarget = null },
            onDone = { msg ->
                traNoTarget = null
                onShowFlash("ĐÃ TRẢ NỢ NCC", msg)
            }
        )
    }
    lichSuTarget?.let { n ->
        DialogLichSuNcc(ncc = n, onDismiss = { lichSuTarget = null }, onShowFlash = onShowFlash)
    }
    deleteTarget?.let { n ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Xóa nhà cung cấp?") },
            text = {
                Text(
                    if (n.soPhieuNhap > 0 || n.daTra > 0) "'${n.tenNcc}' đã có giao dịch nên sẽ được chuyển sang trạng thái Ngưng giao dịch (giữ lại lịch sử công nợ)."
                    else "Bạn có chắc muốn xóa '${n.tenNcc}'?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        deleteTarget = null
                        scope.launch {
                            KhoRepository.deleteNcc(n.idNcc)
                                .onSuccess { mode -> onShowFlash(if (mode == "XOA") "ĐÃ XÓA NCC" else "ĐÃ NGƯNG NCC", n.tenNcc) }
                                .onFailure { onShowFlash("LỖI", it.message ?: "Không thể xóa NCC") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Đồng ý") }
            },
            dismissButton = { OutlinedButton(onClick = { deleteTarget = null }) { Text("Hủy") } }
        )
    }
}

@Composable
private fun NccStat(label: String, value: String, color: Color = PosColors.TextPrimary) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.5.sp, color = PosColors.TextMuted)
        Text(value, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
    }
}
