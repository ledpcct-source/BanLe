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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.math.abs
import kotlin.math.round

/**
 * Bộ nhập Giá nhập (Giá vốn) & Thiết lập Giá bán thông minh cho Shop:
 *  - Nhập Giá nhập (tự làm giá vốn của mặt hàng)
 *  - Chọn nhanh mức cộng % lãi (+5%, +10%, +15%, +20%, +25%, +30%, +50%, +100%)
 *  - Hoặc nhập Giá bán tùy ý, hiển thị trực tiếp Lãi gộp / sản phẩm
 */
@Composable
fun GiaNhapVaGiaBanSelector(
    giaNhapStr: String,
    onGiaNhapChange: (String) -> Unit,
    giaBanStr: String,
    onGiaBanChange: (String) -> Unit,
    giaBanFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val giaNhap = giaNhapStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val giaBan = giaBanStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val laiDonVi = giaBan - giaNhap
    val phanTramLai = if (giaNhap > 0L) round((laiDonVi.toDouble() / giaNhap.toDouble()) * 100.0).toInt() else 0

    var selectedMarkup by remember { mutableStateOf<Int?>(null) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PosColors.EmeraldBg.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.35f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "💰 Thiết lập Giá nhập (Vốn) & Giá bán ra:",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = PosColors.EmeraldDark
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = giaNhapStr,
                    onValueChange = { raw ->
                        val clean = raw.filter { it.isDigit() }
                        onGiaNhapChange(clean)
                        val newNhap = clean.toDoubleOrNull() ?: 0.0
                        if (selectedMarkup != null && newNhap > 0.0) {
                            onGiaBanChange(calcGiaBanTuGiaNhap(newNhap, selectedMarkup!!).toString())
                        }
                    },
                    label = { Text("Giá nhập / Giá vốn", fontSize = 12.sp) },
                    suffix = { Text("đ", fontWeight = FontWeight.Bold) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )

                OutlinedTextField(
                    value = giaBanStr,
                    onValueChange = { raw ->
                        selectedMarkup = null
                        onGiaBanChange(raw.filter { it.isDigit() })
                    },
                    visualTransformation = MoneyThousandVisualTransformation,
                    label = { Text("Giá bán ra (*)", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                    suffix = { Text("đ", fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .then(if (giaBanFocusRequester != null) Modifier.focusRequester(giaBanFocusRequester) else Modifier)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = "Chọn nhanh Giá bán theo % cộng thêm từ Giá nhập (hoặc gõ Giá bán tùy ý ở trên):",
                    fontSize = 11.5.sp,
                    color = PosColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SHOP_MARKUP_PRESETS.forEach { pct ->
                        val targetPrice = calcGiaBanTuGiaNhap(giaNhap.toDouble(), pct)
                        val isSel = selectedMarkup == pct || (giaNhap > 0L && giaBan == targetPrice)
                        Surface(
                            onClick = {
                                selectedMarkup = pct
                                if (giaNhap > 0L) {
                                    onGiaBanChange(targetPrice.toString())
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, if (isSel) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Text(
                                text = "+$pct%",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSel) Color.White else PosColors.EmeraldDark,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            if (giaBan > 0L || giaNhap > 0L) {
                val warnLoss = giaNhap > 0L && giaBan < giaNhap
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (warnLoss) "⚠️ Giá bán đang thấp hơn Giá nhập!" else "Lợi nhuận dự kiến / 1 ĐVT:",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (warnLoss) PosColors.Rose else PosColors.TextSecondary
                    )
                    Text(
                        text = "${if (laiDonVi >= 0) "+" else ""}${formatMoney(laiDonVi)} (${if (phanTramLai >= 0) "+" else ""}$phanTramLai%)",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (warnLoss) PosColors.Rose else PosColors.EmeraldDark
                    )
                }
            }
        }
    }
}

/**
 * Hộp thoại Kiểm kê thực tế hoặc Xuất kho hàng hóa (Hủy / Nội bộ / Trả NCC) - chỉ thực hiện trong menu Tồn kho.
 */
@Composable
fun DialogDieuChinhHangShop(
    mon: D_FOOD_MON?,
    loai: LoaiPhieuKho, // KIEM_KE hoặc XUAT_HUY (Xuất kho)
    menuList: List<D_FOOD_MON> = emptyList(),
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val isKiemKe = loai == LoaiPhieuKho.KIEM_KE
    val nccList by KhoRepository.nccList.collectAsState()
    var selectedMon by remember(mon?.idFood) { mutableStateOf(mon) }
    var itemSearch by remember { mutableStateOf("") }
    var xuatLoai by remember(loai) {
        mutableStateOf(
            if (loai in listOf(LoaiPhieuKho.XUAT_HUY, LoaiPhieuKho.XUAT_NOI_BO, LoaiPhieuKho.XUAT_TRA_NCC)) loai
            else LoaiPhieuKho.XUAT_HUY
        )
    }
    var selectedNccId by remember(selectedMon?.idFood) { mutableStateOf(selectedMon?.idNcc ?: 0L) }
    var soLuongStr by remember(selectedMon?.idFood, isKiemKe) {
        mutableStateOf(
            if (isKiemKe) formatSo(selectedMon?.slTon ?: 0.0).replace(",", "") else "1"
        )
    }
    var ghiChu by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!isKiemKe && nccList.isEmpty()) {
            KhoRepository.refreshNcc()
        }
    }

    val stockCandidates = remember(menuList, itemSearch) {
        menuList.filter { it.coQuanLyTon }.filter {
            itemSearch.isBlank() ||
                it.tenFood.containsVietnamese(itemSearch) ||
                it.maFood.containsVietnamese(itemSearch) ||
                it.maVach.contains(itemSearch.trim())
        }
    }

    val activeMon = selectedMon
    val slInput = soLuongStr.toSoDouble() ?: 0.0

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        title = {
            Text(
                text = if (isKiemKe) "📋 Kiểm kê tồn thực tế" else "📤 Xuất kho mặt hàng",
                fontWeight = FontWeight.ExtraBold
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (activeMon == null) {
                    OutlinedTextField(
                        value = itemSearch,
                        onValueChange = { itemSearch = it; errorMsg = null },
                        label = { Text("Tìm & chọn mặt hàng cần xuất (*)") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)
                    ) {
                        if (stockCandidates.isEmpty()) {
                            Text(
                                "Không có mặt hàng quản lý tồn phù hợp.",
                                fontSize = 12.sp,
                                color = PosColors.TextMuted,
                                modifier = Modifier.padding(12.dp)
                            )
                        } else {
                            LazyColumn {
                                items(stockCandidates, key = { it.idFood }) { item ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedMon = item
                                                selectedNccId = item.idNcc
                                                errorMsg = null
                                            }
                                            .padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(item.icon, fontSize = 16.sp)
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.tenFood, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("Vốn: ${formatMoney(item.giaVon)}", fontSize = 11.sp, color = PosColors.TextMuted)
                                        }
                                        StatusPill(
                                            text = "Tồn: ${formatSo(item.slTon)} ${item.dviTinh}",
                                            color = if (item.slTon <= 0.0) PosColors.Rose else PosColors.Emerald,
                                            fontSize = 10.5f
                                        )
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                }
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(activeMon.tenFood, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                                Text(
                                    text = "Tồn hiện tại: ${formatSo(activeMon.slTon)} ${activeMon.dviTinh} • Vốn: ${formatMoney(activeMon.giaVon)}",
                                    fontSize = 12.sp,
                                    color = PosColors.TextSecondary
                                )
                            }
                            if (mon == null) {
                                IconButton(onClick = { selectedMon = null }, modifier = Modifier.size(30.dp)) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = "Đổi mặt hàng", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }

                if (!isKiemKe) {
                    Text("Mục đích xuất kho:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterPill("🗑️ Xuất hủy / Hư hỏng", xuatLoai == LoaiPhieuKho.XUAT_HUY, PosColors.Rose) {
                            xuatLoai = LoaiPhieuKho.XUAT_HUY
                        }
                        FilterPill("🏠 Xuất nội bộ", xuatLoai == LoaiPhieuKho.XUAT_NOI_BO, PosColors.Blue) {
                            xuatLoai = LoaiPhieuKho.XUAT_NOI_BO
                        }
                        FilterPill("↩️ Xuất trả NCC", xuatLoai == LoaiPhieuKho.XUAT_TRA_NCC, PosColors.Amber) {
                            xuatLoai = LoaiPhieuKho.XUAT_TRA_NCC
                        }
                    }
                    if (xuatLoai == LoaiPhieuKho.XUAT_TRA_NCC && nccList.isNotEmpty()) {
                        NccPickerField(
                            nccList = nccList,
                            selectedId = selectedNccId,
                            onSelect = { selectedNccId = it?.idNcc ?: 0L },
                            label = "Nhà cung cấp nhận hàng trả (tự giảm công nợ)"
                        )
                    }
                }

                if (errorMsg != null) {
                    Text(errorMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }

                if (activeMon != null) {
                    OutlinedTextField(
                        value = soLuongStr,
                        onValueChange = { soLuongStr = filterDecimalInput(it); errorMsg = null },
                        label = { Text(if (isKiemKe) "Số tồn đếm thực tế (*)" else "Số lượng xuất kho (*)") },
                        suffix = { Text(activeMon.dviTinh) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ghiChu,
                        onValueChange = { ghiChu = it },
                        label = { Text("Lý do / Ghi chú") },
                        placeholder = {
                            Text(
                                when {
                                    isKiemKe -> "VD: Kiểm kê cuối ngày..."
                                    xuatLoai == LoaiPhieuKho.XUAT_NOI_BO -> "VD: Pha mời khách / Dùng nội bộ quán..."
                                    xuatLoai == LoaiPhieuKho.XUAT_TRA_NCC -> "VD: Trả hàng lỗi / cận date cho NCC..."
                                    else -> "VD: Bể vỡ / hết hạn sử dụng..."
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    val tonSauPreview = if (isKiemKe) slInput else (activeMon.slTon - slInput)
                    val giaTriVonXuat = round(slInput * activeMon.giaVon).toLong()
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Tồn kho sau thực hiện:", fontSize = 12.sp)
                                Text(
                                    "${formatSo(tonSauPreview)} ${activeMon.dviTinh}",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (tonSauPreview < 0.0) PosColors.Rose else PosColors.EmeraldDark
                                )
                            }
                            if (!isKiemKe && activeMon.giaVon > 0L && slInput > 0.0) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        if (xuatLoai == LoaiPhieuKho.XUAT_TRA_NCC) "Giá trị giảm trừ công nợ / vốn:"
                                        else "Giá trị vốn ghi nhận hao hụt:",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                    Text(formatMoney(giaTriVonXuat), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = PosColors.Orange)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val targetMon = selectedMon
                    if (targetMon == null) {
                        errorMsg = "Vui lòng chọn mặt hàng!"
                        return@Button
                    }
                    val v = soLuongStr.toSoDouble()
                    if (v == null || v < 0.0 || (!isKiemKe && v <= 0.0)) {
                        errorMsg = "Vui lòng nhập số lượng hợp lệ!"
                        return@Button
                    }
                    isSaving = true
                    scope.launch {
                        val res = if (isKiemKe) {
                            KhoRepository.kiemKeHangShop(targetMon.idFood, v, ghiChu)
                        } else {
                            KhoRepository.xuatHuyHangShop(
                                idFood = targetMon.idFood,
                                soLuong = v,
                                ghiChu = ghiChu,
                                loaiXuat = xuatLoai.code,
                                idNcc = if (xuatLoai == LoaiPhieuKho.XUAT_TRA_NCC) selectedNccId else 0L
                            )
                        }
                        isSaving = false
                        res.onSuccess { tonSau ->
                            onSuccess("Đã cập nhật tồn '${targetMon.tenFood}' → ${formatSo(tonSau)} ${targetMon.dviTinh}")
                        }.onFailure { err ->
                            errorMsg = err.message ?: "Không thể điều chỉnh tồn kho!"
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isKiemKe) MaterialTheme.colorScheme.primary else PosColors.Rose
                ),
                enabled = !isSaving && selectedMon != null
            ) {
                Text(if (isKiemKe) "Lưu kiểm kê" else "Xác nhận xuất kho", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, enabled = !isSaving) { Text("Hủy") }
        }
    )
}

/**
 * Panel bên phải của MenuScreen (Phân hệ Dịch vụ / Thực đơn / Hàng hóa):
 * Chỉ hiển thị thông tin cấu hình món, giá bán, giá vốn, tỷ suất lợi nhuận dự kiến (Read-only tồn kho)
 * và nút sửa thông tin / mở cấu hình định lượng. Tuyệt đối KHÔNG thực hiện Nhập kho / Xuất kho / Kiểm kê tại đây.
 */
@Composable
fun ShopHangHoaKhoPanel(
    mon: D_FOOD_MON,
    repository: SanRepository,
    onShowFlash: (String, String) -> Unit,
    onEditMon: (D_FOOD_MON) -> Unit,
    onOpenKhoTab: (() -> Unit)? = null,
    onOpenDinhLuong: (() -> Unit)? = null,
    soThanhPhanDinhLuong: Int = 0,
    modifier: Modifier = Modifier
) {
    val canSuaDanhMuc = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)
    val hasKho = com.kitsoft.quanlysan.config.OperatingMode.hienKho
    val demTonOn = com.kitsoft.quanlysan.config.OperatingMode.demTon
    val chanBan = com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
    val lai = mon.laiGopDonVi
    val tyLeLai = if (mon.donGia > 0L) round(lai.toDouble() / mon.donGia.toDouble() * 100.0).toLong() else 0L

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        EntityNameBanner(
            entityName = mon.tenFood,
            subtitle = buildString {
                if (mon.maFood.isNotBlank()) append("Mã: ${mon.maFood} • ")
                if (mon.maVach.isNotBlank()) append("🔖 ${mon.maVach} • ")
                append("Nhóm: ${mon.loai.ifBlank { "Mặc định" }}")
                if (mon.tenNcc.isNotBlank()) append(" • NCC: ${mon.tenNcc}")
                if (mon.coBaoHanh) append(" • 🛡️ BH ${labelBaoHanh(mon.baoHanhThang)}")
                if (mon.quanLyHsd) append(" • ⏳ Theo dõi HSD")
            },
            emoji = mon.icon,
            trailing = {
                when {
                    !demTonOn -> StatusPill("🏷️ Cấu hình danh mục", PosColors.Blue, filled = false)
                    !mon.coQuanLyTon -> StatusPill("Dịch vụ (Không trừ tồn)", PosColors.Blue, filled = true)
                    mon.hetHangShop && chanBan -> StatusPill("HẾT HÀNG • KHÓA BÁN", PosColors.Rose, filled = true)
                    mon.hetHangShop -> StatusPill("TỒN: ${formatSo(mon.slTon)} ${mon.dviTinh}", PosColors.Rose, filled = false)
                    mon.sapHetShop -> StatusPill("SẮP HẾT (${formatSo(mon.slTon)})", PosColors.Amber, filled = true)
                    else -> StatusPill("TỒN: ${formatSo(mon.slTon)} ${mon.dviTinh}", PosColors.Emerald, filled = true)
                }
            }
        )

        // 4 ô thông số cấu hình Giá bán - Giá vốn - Lãi dự kiến - Tỷ suất / Định lượng
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PosCard(modifier = Modifier.weight(1f)) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Đơn giá bán", fontSize = 11.sp, color = PosColors.TextMuted)
                    Text(
                        text = if (mon.isGiaDong && mon.donGia == 0L) "Giá động" else formatMoney(mon.donGia),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = PosColors.EmeraldDark
                    )
                }
            }
            if (hasKho || com.kitsoft.quanlysan.config.OperatingMode.baoCaoNangCao || mon.giaVon > 0L) {
                PosCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Giá vốn hiện tại", fontSize = 11.sp, color = PosColors.TextMuted)
                        Text(formatMoney(mon.giaVon), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.TextPrimary)
                    }
                }
                PosCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Lãi / ${mon.dviTinh.ifBlank { "ĐVT" }}", fontSize = 11.sp, color = PosColors.TextMuted)
                        Text(
                            text = "${if (lai >= 0) "+" else ""}${formatMoney(lai)} ($tyLeLai%)",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (lai >= 0) PosColors.Blue else PosColors.Rose
                        )
                    }
                }
            }
            if (onOpenDinhLuong != null) {
                PosCard(modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Định lượng món", fontSize = 11.sp, color = PosColors.TextMuted)
                        Text(
                            text = if (soThanhPhanDinhLuong > 0) "$soThanhPhanDinhLuong nguyên liệu" else "Chưa thiết lập",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (soThanhPhanDinhLuong > 0) PosColors.EmeraldDark else PosColors.TextSecondary
                        )
                    }
                }
            }
        }

        // Thanh nút cấu hình danh mục & điều hướng sang Tồn kho (Không cho Nhập/Xuất kho tại đây)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (canSuaDanhMuc) {
                Button(
                    onClick = { onEditMon(mon) },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Sửa thông tin & Giá bán", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
            if (onOpenDinhLuong != null) {
                OutlinedButton(
                    onClick = onOpenDinhLuong,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Blue)
                ) {
                    Icon(Icons.Default.Science, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (soThanhPhanDinhLuong > 0) "Sửa định lượng ($soThanhPhanDinhLuong NVL)" else "Thiết lập định lượng (nếu có)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }
            if (onOpenKhoTab != null && hasKho) {
                OutlinedButton(
                    onClick = onOpenKhoTab,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.55f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.EmeraldDark)
                ) {
                    Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("Mở menu Tồn kho", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                }
            }
        }

        // Bảng chi tiết thuộc tính cấu hình của món / mặt hàng
        SectionCard(
            title = "Chi tiết cấu hình danh mục",
            icon = "⚙️"
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CatalogInfoRow("Đơn vị tính bán:", mon.dviTinh.ifBlank { "Phần" })
                CatalogInfoRow("Phân loại nhóm:", mon.loai.ifBlank { "Mặc định" })
                CatalogInfoRow(
                    "Chế độ định giá:",
                    if (mon.isGiaDong) "🏷️ Món giá động (cho phép nhập/đổi giá trực tiếp lúc bán)" else "Giá niêm yết cố định (${formatMoney(mon.donGia)})"
                )
                if (demTonOn) {
                    CatalogInfoRow(
                        "Chế độ quản lý tồn:",
                        if (!mon.coQuanLyTon) "Dịch vụ thuần (không đếm tồn, không trừ kho khi bán)"
                        else "Tự động trừ tồn khi thu tiền • Tồn hiện tại: ${formatSo(mon.slTon)} ${mon.dviTinh}" +
                            if (mon.slToiThieu > 0.0) " (Cảnh báo khi ≤ ${formatSo(mon.slToiThieu)})" else ""
                    )
                }
                if (mon.maVach.isNotBlank()) {
                    CatalogInfoRow("Mã vạch (Barcode):", mon.maVach)
                }
                if (mon.coBaoHanh) {
                    CatalogInfoRow("Chế độ bảo hành:", "🛡️ Bảo hành ${labelBaoHanh(mon.baoHanhThang)} kể từ ngày thanh toán")
                }
                if (mon.quanLyHsd) {
                    CatalogInfoRow("Quản lý lô & hạn dùng:", "⏳ Tự động xuất bán lô hết hạn trước (FEFO)")
                }
                if (mon.ghiChu.isNotBlank()) {
                    CatalogInfoRow("Ghi chú:", mon.ghiChu)
                }
            }
        }
    }
}

@Composable
private fun CatalogInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = PosColors.TextMuted,
            modifier = Modifier.widthIn(min = 130.dp, max = 165.dp)
        )
        Text(
            text = value,
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * Nội dung màn Quản lý Xuất - Nhập - Tồn trực tiếp theo mặt hàng (không định lượng) dành cho chế độ Shop
 */
@Composable
fun ShopXntScreenContent(
    repository: SanRepository,
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val menuList by repository.menuList.collectAsState()
    val xntRows by KhoRepository.shopXntRows.collectAsState()
    val phieuList by KhoRepository.phieuKho.collectAsState()

    val canNhapKho = SessionManager.hasPermission(StaffPermission.NHAP_KHO)
    val canKiemKe = SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)
    val canSuaDanhMuc = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)

    var tab by remember { mutableStateOf(0) } // 0: XNT, 1: Phiếu kho, 2: Nhà cung cấp, 3: Hạn sử dụng, 4: Bảo hành
    var rangeMode by remember { mutableStateOf(0) } // 0: Hôm nay, 1: 7 ngày, 2: 30 ngày, 3: Toàn bộ
    var filterStatus by remember { mutableStateOf(0) } // 0: Tất cả, 1: Hết hàng, 2: Sắp hết, 3: Có bán trong kỳ
    var search by remember { mutableStateOf("") }

    var nhapTargetMon by remember { mutableStateOf<D_FOOD_MON?>(null) }
    var showNhapDialog by remember { mutableStateOf(false) }
    var showXuatKhoTopDialog by remember { mutableStateOf(false) }
    var showThemMatHang by remember { mutableStateOf(false) }
    var dieuChinhTarget by remember { mutableStateOf<Pair<D_FOOD_MON, LoaiPhieuKho>?>(null) }
    var phieuDangHuy by remember { mutableStateOf<D_PHIEU_KHO?>(null) }
    var isCancellingPhieu by remember { mutableStateOf(false) }

    fun computeRangeEpoch(mode: Int): Pair<Long, Long> {
        val now = Clock.System.now()
        val tz = TimeZone.currentSystemDefault()
        val todayStart = now.toLocalDateTime(tz).date.atStartOfDayIn(tz).toEpochMilliseconds()
        val endMs = Long.MAX_VALUE
        return when (mode) {
            0 -> todayStart to endMs
            1 -> (todayStart - 6L * 86_400_000L) to endMs
            2 -> (todayStart - 29L * 86_400_000L) to endMs
            else -> 0L to endMs
        }
    }

    fun reloadXnt() {
        scope.launch {
            val (fromMs, toMs) = computeRangeEpoch(rangeMode)
            KhoRepository.loadShopXntReport(fromMs, toMs)
            KhoRepository.refreshAll()
            repository.refreshMenu()
        }
    }

    LaunchedEffect(rangeMode) {
        val (fromMs, toMs) = computeRangeEpoch(rangeMode)
        KhoRepository.loadShopXntReport(fromMs, toMs)
        KhoRepository.refreshAll()
    }

    val stockManaged = xntRows.filter { it.quanLyTon != 0 }
    val hetHangCount = stockManaged.count { it.hetHang }
    val sapHetCount = stockManaged.count { it.sapHet }
    val tongTienNhap = xntRows.sumOf { it.tienNhap }
    val tongLaiGop = xntRows.sumOf { it.laiGop }
    val tongGiaTriTon = stockManaged.sumOf { it.giaTriTonCuoi }

    val filteredRows = remember(xntRows, search, filterStatus) {
        xntRows.filter { r ->
            val okSearch = search.isBlank() ||
                r.tenFood.containsVietnamese(search) ||
                r.maFood.containsVietnamese(search) ||
                r.loai.containsVietnamese(search) ||
                r.tenNcc.containsVietnamese(search)
            val okStatus = when (filterStatus) {
                1 -> r.hetHang
                2 -> r.sapHet
                3 -> r.slXuatBan > 0.0
                else -> true
            }
            okSearch && okStatus
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = windowInfo.screenPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Dải KPI thích ứng
        if (windowInfo.isLarge) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                KpiMetricCard(
                    title = "Giá trị tồn kho Shop",
                    value = formatMoney(tongGiaTriTon),
                    subtitle = "${stockManaged.size} mặt hàng quản lý tồn",
                    accentColor = MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Storefront,
                    onClick = { filterStatus = 0; tab = 0 },
                    modifier = Modifier.weight(1.1f)
                )
                KpiMetricCard(
                    title = "Cảnh báo hết / sắp hết",
                    value = "$hetHangCount hết • $sapHetCount sắp hết",
                    subtitle = "Hết hàng tự động khóa bán",
                    accentColor = if (hetHangCount > 0) PosColors.Rose else PosColors.Amber,
                    icon = Icons.Default.Block,
                    onClick = { filterStatus = if (hetHangCount > 0) 1 else 2; tab = 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Tiền nhập hàng (Kỳ)",
                    value = formatMoney(tongTienNhap),
                    subtitle = "Tổng vốn nhập thêm trong kỳ",
                    accentColor = PosColors.Blue,
                    icon = Icons.Default.MoveToInbox,
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Lãi gộp hàng đã bán",
                    value = formatMoney(tongLaiGop),
                    subtitle = "Doanh thu trừ giá vốn xuất bán",
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.TrendingUp,
                    onClick = { filterStatus = 3; tab = 0 },
                    modifier = Modifier.weight(1.1f)
                )
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KpiMetricCard(
                    title = "Giá trị tồn",
                    value = formatMoney(tongGiaTriTon),
                    subtitle = if (hetHangCount > 0) "⛔ $hetHangCount hết hàng" else "Kho ổn định",
                    accentColor = if (hetHangCount > 0) PosColors.Rose else MaterialTheme.colorScheme.primary,
                    icon = Icons.Default.Storefront,
                    onClick = { filterStatus = if (hetHangCount > 0) 1 else 0 },
                    modifier = Modifier.weight(1f)
                )
                KpiMetricCard(
                    title = "Lãi gộp bán ra",
                    value = formatMoney(tongLaiGop),
                    subtitle = "Nhập kỳ: ${formatMoney(tongTienNhap)}",
                    accentColor = PosColors.Emerald,
                    icon = Icons.Default.TrendingUp,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Thanh Tab + Nút Nhập hàng & Thêm mặt hàng (tách 2 hàng gọn gàng trên Điện thoại / Gập)
        val xntTabsStrip: @Composable (Modifier) -> Unit = { mod ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = mod
            ) {
                Row(
                    modifier = Modifier.padding(4.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val nccNo = KhoRepository.nccList.collectAsState().value.count { it.dangDung && it.conNo > 0L }
                    val tabs = buildList {
                        add(0 to "📊 XNT (${xntRows.size})")
                        add(1 to "🧾 Phiếu kho")
                        if (com.kitsoft.quanlysan.config.OperatingMode.khoNangCao) {
                            add(2 to ("🏭 Nhà cung cấp" + if (nccNo > 0) " ($nccNo nợ)" else ""))
                            add(3 to "⏳ Hạn dùng")
                        }
                        if (com.kitsoft.quanlysan.config.OperatingMode.baoHanh) add(4 to "🛡️ Bảo hành")
                    }
                    if (tabs.none { it.first == tab }) tab = 0
                    tabs.forEach { (idx, label) ->
                        val sel = tab == idx
                        Surface(
                            onClick = { tab = idx },
                            shape = RoundedCornerShape(9.dp),
                            color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.5.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color = if (sel) Color.White else PosColors.TextSecondary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        if (windowInfo.isCompactScreen || windowInfo.widthDp < 720.dp) {
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                xntTabsStrip(Modifier.fillMaxWidth())
                if (canNhapKho || canKiemKe || canSuaDanhMuc) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (canNhapKho) {
                            Button(
                                onClick = {
                                    nhapTargetMon = null
                                    showNhapDialog = true
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.MoveToInbox, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Nhập kho", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                        if (canKiemKe) {
                            OutlinedButton(
                                onClick = { showXuatKhoTopDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) {
                                Icon(Icons.Default.Outbox, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Xuất kho", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                        if (canSuaDanhMuc) {
                            OutlinedButton(
                                onClick = { showThemMatHang = true },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp),
                                modifier = Modifier.weight(0.9f).height(40.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(3.dp))
                                Text("Thêm SP", fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                xntTabsStrip(Modifier.weight(1f))

                if (canNhapKho) {
                    Button(
                        onClick = {
                            nhapTargetMon = null
                            showNhapDialog = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.MoveToInbox, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nhập kho", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                if (canKiemKe) {
                    OutlinedButton(
                        onClick = { showXuatKhoTopDialog = true },
                        shape = RoundedCornerShape(11.dp),
                        border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.65f)),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Outbox, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Xuất kho", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }

                if (canSuaDanhMuc) {
                    OutlinedButton(
                        onClick = { showThemMatHang = true },
                        shape = RoundedCornerShape(11.dp),
                        contentPadding = PaddingValues(horizontal = 11.dp, vertical = 8.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thêm SP", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                    }
                }
            }
        }

        if (tab == 2) {
            NccTabContent(onShowFlash = onShowFlash, modifier = Modifier.weight(1f))
        } else if (tab == 3) {
            HsdTabContent(onShowFlash = onShowFlash, modifier = Modifier.weight(1f))
        } else if (tab == 4) {
            BaoHanhTabContent(modifier = Modifier.weight(1f))
        } else if (tab == 0) {
            // Tìm kiếm + Bộ lọc Kỳ & Trạng thái
            PosSearchField(
                value = search,
                onValueChange = { search = it },
                placeholder = "Tìm tên mặt hàng, mã hàng, nhóm hoặc nhà cung cấp...",
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val ranges = listOf("📅 Hôm nay", "7 ngày", "30 ngày", "Toàn bộ")
                ranges.forEachIndexed { idx, label ->
                    FilterPill(label = label, selected = rangeMode == idx, color = PosColors.Blue) { rangeMode = idx }
                }
                VerticalDivider(modifier = Modifier.height(20.dp))
                FilterPill("Tất cả", filterStatus == 0) { filterStatus = 0 }
                FilterPill("⛔ Hết hàng ($hetHangCount)", filterStatus == 1, PosColors.Rose) { filterStatus = 1 }
                FilterPill("⚠️ Sắp hết ($sapHetCount)", filterStatus == 2, PosColors.Amber) { filterStatus = 2 }
                FilterPill("🔥 Đã bán kỳ này", filterStatus == 3, PosColors.Emerald) { filterStatus = 3 }
            }

            if (filteredRows.isEmpty()) {
                EmptyStateView(
                    title = "Không có mặt hàng phù hợp",
                    subtitle = "Hãy thêm mặt hàng mới hoặc đổi bộ lọc tìm kiếm.",
                    emoji = "🛍️"
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(filteredRows, key = { it.idFood }) { row ->
                        val monObj = menuList.firstOrNull { it.idFood == row.idFood }
                        PosCard(
                            borderColor = when {
                                row.hetHang -> PosColors.Rose.copy(alpha = 0.7f)
                                row.sapHet -> PosColors.Amber.copy(alpha = 0.7f)
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    EntityAvatar(
                                        name = row.tenFood,
                                        seed = row.idFood,
                                        size = 42.dp,
                                        emoji = monObj?.icon ?: "🛍️",
                                        shapeRadius = 11.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        EntityNameText(text = row.tenFood, maxLines = 2)
                                        Text(
                                            text = "${row.maFood} • Vốn: ${formatMoney(row.giaNhap)} • Bán: ${formatMoney(row.giaBan)} / ${row.dviTinh}",
                                            fontSize = 11.5.sp,
                                            color = PosColors.TextSecondary
                                        )
                                    }
                                    if (row.quanLyTon == 0) {
                                        StatusPill("Dịch vụ", PosColors.Slate)
                                    } else if (row.hetHang) {
                                        StatusPill("HẾT HÀNG • KHÓA BÁN", PosColors.Rose, filled = true)
                                    } else if (row.sapHet) {
                                        StatusPill("SẮP HẾT: ${formatSo(row.tonCuoiKy)}", PosColors.Amber, filled = true)
                                    } else {
                                        StatusPill("TỒN: ${formatSo(row.tonCuoiKy)} ${row.dviTinh}", PosColors.Emerald, filled = true)
                                    }
                                }

                                if (row.quanLyTon != 0) {
                                    // Dải công thức Cân đối Xuất - Nhập - Tồn trực quan (luôn cân đối toán học)
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            XntMetricCell("Tồn đầu", formatSo(row.tonDauKy), PosColors.TextSecondary)
                                            XntMetricCell("+ Nhập", "+${formatSo(row.slNhap)}", PosColors.EmeraldDark)
                                            XntMetricCell("- Xuất bán", "-${formatSo(row.slXuatBan)}", PosColors.Blue)
                                            if (row.slXuatKhac > 1e-6) {
                                                XntMetricCell("- Xuất kho", "-${formatSo(row.slXuatKhac)}", PosColors.Rose)
                                            }
                                            if (abs(row.slKiemKe) > 1e-6) {
                                                XntMetricCell(
                                                    "± Kiểm kê",
                                                    (if (row.slKiemKe > 0) "+" else "") + formatSo(row.slKiemKe),
                                                    PosColors.Amber
                                                )
                                            }
                                            XntMetricCell("= Tồn cuối", "${formatSo(row.tonCuoiKy)} ${row.dviTinh}", if (row.hetHang) PosColors.Rose else PosColors.TextPrimary, bold = true)
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (row.doanhThuBan > 0L || row.slXuatBan > 0) {
                                            "Đã bán: ${formatMoney(row.doanhThuBan)} • Lãi gộp: ${if (row.laiGop >= 0) "+" else ""}${formatMoney(row.laiGop)}"
                                        } else {
                                            "Chưa phát sinh xuất bán trong kỳ"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = if (row.doanhThuBan > 0L || row.slXuatBan > 0) FontWeight.Bold else FontWeight.Normal,
                                        color = if (row.doanhThuBan > 0L || row.slXuatBan > 0) PosColors.EmeraldDark else PosColors.TextMuted,
                                        modifier = Modifier.weight(1f)
                                    )

                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (canKiemKe && monObj != null && row.quanLyTon != 0) {
                                            OutlinedButton(
                                                onClick = { dieuChinhTarget = monObj to LoaiPhieuKho.XUAT_HUY },
                                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                border = BorderStroke(1.dp, PosColors.Rose.copy(alpha = 0.55f)),
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("- Xuất kho", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                            OutlinedButton(
                                                onClick = { dieuChinhTarget = monObj to LoaiPhieuKho.KIEM_KE },
                                                contentPadding = PaddingValues(horizontal = 9.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("Kiểm kê", fontSize = 11.5.sp)
                                            }
                                        }
                                        if (canNhapKho && monObj != null && row.quanLyTon != 0) {
                                            Button(
                                                onClick = {
                                                    nhapTargetMon = monObj
                                                    showNhapDialog = true
                                                },
                                                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.height(32.dp)
                                            ) {
                                                Text("+ Nhập thêm", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Lịch sử phiếu nhập / xuất bán hàng Shop
            if (phieuList.isEmpty()) {
                EmptyStateView(
                    title = "Chưa có phiếu xuất nhập nào",
                    subtitle = "Toàn bộ phiếu nhập hàng, xuất bán theo đơn và kiểm kê sẽ hiển thị tại đây.",
                    emoji = "🧾"
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(phieuList, key = { it.idPhieu }) { p ->
                        val isPlus = p.soLuong >= 0.0
                        PosCard {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                StatusPill("${p.loaiPhieu.icon} ${p.loaiPhieu.label}", Color(p.loaiPhieu.colorHex))
                                Column(modifier = Modifier.weight(1f)) {
                                    EntityNameText(text = p.tenVtu, compact = true, maxLines = 1)
                                    Text(
                                        text = "${p.ngay} • NV: ${p.nguoiTao.ifBlank { "Hệ thống" }}${if (p.soChungTu.isNotBlank()) " • ${p.soChungTu}" else ""}",
                                        fontSize = 11.5.sp,
                                        color = PosColors.TextMuted
                                    )
                                    if (p.tenNcc.isNotBlank() || p.hanSuDung.isNotBlank()) {
                                        Text(
                                            text = listOfNotNull(
                                                p.tenNcc.takeIf { it.isNotBlank() }?.let { "🏭 $it" },
                                                p.hanSuDung.takeIf { it.isNotBlank() }?.let { "⏳ HSD ${formatNgayVn(it)}" + if (p.soLo.isNotBlank()) " • Lô ${p.soLo}" else "" }
                                            ).joinToString(" • "),
                                            fontSize = 11.5.sp,
                                            color = PosColors.Blue
                                        )
                                    }
                                    if (p.ghiChu.isNotBlank()) {
                                        Text(p.ghiChu, fontSize = 11.5.sp, color = PosColors.TextSecondary)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "${if (isPlus) "+" else ""}${formatSo(p.soLuong)} ${p.dviTinh}",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isPlus) PosColors.EmeraldDark else PosColors.Rose
                                    )
                                    Text(
                                        text = "Tồn sau: ${formatSo(p.tonSau)}",
                                        fontSize = 11.sp,
                                        color = PosColors.TextMuted
                                    )
                                    val canCancelThis = p.loaiPhieu.canCancelManually &&
                                        ((p.loaiPhieu == LoaiPhieuKho.NHAP && canNhapKho) ||
                                            (p.loaiPhieu != LoaiPhieuKho.NHAP && canKiemKe))
                                    if (canCancelThis) {
                                        TextButton(
                                            onClick = { phieuDangHuy = p },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                            modifier = Modifier.height(26.dp)
                                        ) {
                                            Text("↩️ Hủy phiếu", fontSize = 11.sp, color = PosColors.Rose, fontWeight = FontWeight.Bold)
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

    if (showNhapDialog) {
        DialogPhieuNhapShop(
            menuList = menuList,
            preselectedMon = nhapTargetMon,
            onDismiss = { showNhapDialog = false },
            onSuccess = { msg ->
                showNhapDialog = false
                onShowFlash("NHẬP HÀNG THÀNH CÔNG", msg)
                reloadXnt()
            }
        )
    }

    if (showXuatKhoTopDialog) {
        DialogDieuChinhHangShop(
            mon = null,
            loai = LoaiPhieuKho.XUAT_HUY,
            menuList = menuList,
            onDismiss = { showXuatKhoTopDialog = false },
            onSuccess = { msg ->
                showXuatKhoTopDialog = false
                onShowFlash("ĐÃ XUẤT KHO", msg)
                reloadXnt()
            }
        )
    }

    if (showThemMatHang) {
        DialogThemMonDichVu(
            repository = repository,
            onDismissRequest = { showThemMatHang = false },
            onMonCreated = { ten ->
                onShowFlash("ĐÃ THÊM MẶT HÀNG", "Mặt hàng '$ten' đã được thêm vào danh mục!")
                reloadXnt()
            }
        )
    }

    if (dieuChinhTarget != null) {
        val (mon, loai) = dieuChinhTarget!!
        DialogDieuChinhHangShop(
            mon = mon,
            loai = loai,
            menuList = menuList,
            onDismiss = { dieuChinhTarget = null },
            onSuccess = { msg ->
                dieuChinhTarget = null
                onShowFlash("ĐÃ CẬP NHẬT KHO", msg)
                reloadXnt()
            }
        )
    }

    phieuDangHuy?.let { targetPhieu ->
        AlertDialog(
            onDismissRequest = { if (!isCancellingPhieu) phieuDangHuy = null },
            icon = { Icon(Icons.Default.Undo, contentDescription = null, tint = PosColors.Rose) },
            title = { Text("Hủy phiếu ${targetPhieu.loaiPhieu.label}?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Text(
                    "Mặt hàng: ${targetPhieu.tenVtu}\n" +
                        "Số lượng phiếu: ${if (targetPhieu.soLuong >= 0) "+" else ""}${formatSo(targetPhieu.soLuong)} ${targetPhieu.dviTinh}\n\n" +
                        "Hệ thống sẽ hoàn lại số lượng tồn kho, tự động tính lại Giá vốn bình quân và cập nhật lại công nợ NCC (nếu có)."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        isCancellingPhieu = true
                        scope.launch {
                            val res = KhoRepository.huyPhieuKho(targetPhieu.idPhieu, "Hủy phiếu kho gõ nhầm")
                            isCancellingPhieu = false
                            phieuDangHuy = null
                            res.onSuccess { msg ->
                                onShowFlash("ĐÃ HỦY PHIẾU KHO", msg)
                                reloadXnt()
                            }.onFailure { err ->
                                onShowFlash("KHÔNG THỂ HỦY PHIẾU", err.message ?: "Lỗi khi hủy phiếu kho!")
                            }
                        }
                    },
                    enabled = !isCancellingPhieu,
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) {
                    Text(if (isCancellingPhieu) "Đang hủy..." else "Xác nhận hủy phiếu", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                OutlinedButton(onClick = { phieuDangHuy = null }, enabled = !isCancellingPhieu) { Text("Đóng") }
            }
        )
    }
}

@Composable
private fun XntMetricCell(label: String, value: String, color: Color, bold: Boolean = false) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.5.sp, color = PosColors.TextMuted)
        Text(
            text = value,
            fontSize = if (bold) 13.5.sp else 12.5.sp,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.Bold,
            color = color
        )
    }
}
