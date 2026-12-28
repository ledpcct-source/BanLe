package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

/** Dòng nháp trong phiếu nhập (giữ chuỗi nhập liệu thô để gõ thoải mái) */
private class DraftNhapLine(
    val key: Long,
    val mon: D_FOOD_MON?,          // Mặt hàng có sẵn
    val monMoi: D_FOOD_MON?,       // Mặt hàng tạo mới ngay khi nhập
    soLuong: String,
    giaNhap: String,
    giaBan: String,
    hsdIso: String,
    soLo: String,
    showHsd: Boolean
) {
    var soLuongStr by mutableStateOf(soLuong)
    var giaNhapStr by mutableStateOf(giaNhap)
    var giaBanStr by mutableStateOf(giaBan)
    var hsdIso by mutableStateOf(hsdIso)
    var soLoStr by mutableStateOf(soLo)
    var showHsd by mutableStateOf(showHsd)

    val ref: D_FOOD_MON get() = mon ?: monMoi!!
    val isNew: Boolean get() = mon == null
    val soLuong: Double get() = soLuongStr.toSoDouble() ?: 0.0
    val giaNhap: Long get() = giaNhapStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val giaBan: Long get() = giaBanStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val thanhTien: Long get() = kotlin.math.round(soLuong * giaNhap).toLong()
}

/**
 * PHIẾU NHẬP HÀNG SHOP NHIỀU DÒNG:
 *  - Quét mã vạch / gõ tên để thêm mặt hàng vào phiếu (quét trùng tự +1 số lượng)
 *  - Không tìm thấy -> "Tạo mặt hàng mới" ngay tại chỗ (mã vạch, ĐVT, bảo hành, HSD)
 *  - Mỗi dòng: SL, giá nhập, giá bán (+5%, +10%... hoặc tùy ý), hạn sử dụng & số lô
 *  - Chọn NCC, trả ngay / ghi nợ một phần -> tự cập nhật công nợ NCC
 *  - Giá vốn tính bình quân gia quyền
 */
@Composable
fun DialogPhieuNhapShop(
    menuList: List<D_FOOD_MON>,
    preselectedMon: D_FOOD_MON? = null,
    onDismiss: () -> Unit,
    onSuccess: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val windowInfo = LocalWindowSizeInfo.current
    val nccList by KhoRepository.nccList.collectAsState()
    val canTaoMatHang = SessionManager.hasPermission(StaffPermission.QUAN_LY_DANH_MUC)

    val lines = remember { mutableStateListOf<DraftNhapLine>() }
    var keySeed by remember { mutableStateOf(1L) }
    var search by remember { mutableStateOf("") }
    var selectedNccId by remember { mutableStateOf(preselectedMon?.idNcc ?: 0L) }
    var soChungTu by remember { mutableStateOf("") }
    var ghiChu by remember { mutableStateOf("") }
    var payMode by remember { mutableStateOf(0) } // 0 trả đủ, 1 ghi nợ toàn bộ, 2 trả một phần
    var traTruocStr by remember { mutableStateOf("") }
    var hinhThucTra by remember { mutableStateOf("TIEN_MAT") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var infoMsg by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var createDraftName by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { KhoRepository.refreshNcc() }

    val stockItems = remember(menuList) { menuList.filter { it.coQuanLyTon } }
    val suggestions = remember(search, stockItems) {
        val q = search.trim()
        if (q.isBlank()) emptyList()
        else stockItems.filter {
            it.tenFood.containsVietnamese(q) || it.maFood.contains(q, ignoreCase = true) || it.maVach.contains(q)
        }.take(8)
    }

    fun addLine(mon: D_FOOD_MON?, monMoi: D_FOOD_MON? = null, qty: Double = 1.0) {
        val target = mon ?: monMoi ?: return
        if (mon != null) {
            val existing = lines.firstOrNull { it.mon?.idFood == mon.idFood }
            if (existing != null) {
                existing.soLuongStr = formatSo(existing.soLuong + qty).replace(",", "")
                infoMsg = "+${formatSo(qty)} ${mon.dviTinh} '${mon.tenFood}' (đang có ${existing.soLuongStr})"
                return
            }
        }
        lines.add(
            0,
            DraftNhapLine(
                key = keySeed++,
                mon = mon,
                monMoi = monMoi,
                soLuong = formatSo(qty).replace(",", ""),
                giaNhap = if (target.giaVon > 0L) target.giaVon.toString() else "",
                giaBan = if (target.donGia > 0L) target.donGia.toString() else "",
                hsdIso = "",
                soLo = "",
                showHsd = target.quanLyHsd
            )
        )
        infoMsg = "Đã thêm '${target.tenFood}' vào phiếu nhập"
    }

    LaunchedEffect(preselectedMon?.idFood) {
        if (preselectedMon != null && lines.isEmpty()) addLine(preselectedMon, qty = 10.0)
    }

    fun handleCode(raw: String) {
        val code = raw.trim()
        if (code.isBlank()) return
        scope.launch {
            val found = KhoRepository.timMatHangTheoMa(code, menuList)
            if (found != null) {
                addLine(found)
                search = ""
            } else {
                val byName = suggestions
                if (byName.size == 1) {
                    addLine(byName.first())
                    search = ""
                } else if (byName.isEmpty()) {
                    if (canTaoMatHang) createDraftName = code
                    else errorMsg = "Không tìm thấy mặt hàng '$code' và bạn không có quyền tạo mặt hàng mới."
                }
            }
        }
    }

    val tongTien = lines.sumOf { it.thanhTien }
    val selectedNcc = nccList.firstOrNull { it.idNcc == selectedNccId }
    val traTruoc = when {
        selectedNcc == null -> tongTien
        payMode == 0 -> tongTien
        payMode == 1 -> 0L
        else -> (traTruocStr.filter { it.isDigit() }.toLongOrNull() ?: 0L).coerceAtMost(tongTien)
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(
            modifier = Modifier
                .then(if (windowInfo.isPhone) Modifier.fillMaxSize() else Modifier.widthIn(max = PosDialogSize.WIDE.desktopMaxWidth).fillMaxWidth(0.95f).fillMaxHeight(0.94f))
                .systemBarsPadding()
                .imePadding(),
            shape = if (windowInfo.isPhone) RoundedCornerShape(0.dp) else RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // ---------- HEADER ----------
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(shape = RoundedCornerShape(10.dp), color = PosColors.EmeraldBg, modifier = Modifier.size(38.dp)) {
                        Box(contentAlignment = Alignment.Center) { Text("📥", fontSize = 18.sp) }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("PHIẾU NHẬP HÀNG", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp, color = PosColors.EmeraldDark)
                        Text(
                            "Quét mã / gõ tên để thêm • Chưa có hàng thì tạo mới ngay",
                            fontSize = 11.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onDismiss, enabled = !saving) { Icon(Icons.Default.Close, contentDescription = "Đóng") }
                }
                HorizontalDivider()

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // ---------- NCC ----------
                    if (OperatingMode.khoNangCao) item(key = "ncc") {
                        NccPickerField(
                            nccList = nccList,
                            selectedId = selectedNccId,
                            onSelect = { selectedNccId = it?.idNcc ?: 0L },
                            onShowMessage = { infoMsg = it }
                        )
                    }

                    // ---------- Ô QUÉT / TÌM ----------
                    item(key = "search") {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = search,
                                onValueChange = {
                                    search = it
                                    errorMsg = null
                                },
                                label = { Text("Quét mã vạch hoặc gõ tên / mã hàng rồi Enter") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = {
                                        LanHostPlatform.startBarcodeScan(
                                            onResult = { code -> handleCode(code) },
                                            onError = { msg -> infoMsg = msg }
                                        )
                                    }) {
                                        Icon(Icons.Default.QrCodeScanner, contentDescription = "Quét mã vạch", tint = MaterialTheme.colorScheme.primary)
                                    }
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { handleCode(search) }, onDone = { handleCode(search) }),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onPreviewKeyEvent { ev ->
                                        // Súng quét mã vạch USB trên máy tính gõ mã + phím Enter
                                        if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                                            handleCode(search)
                                            true
                                        } else false
                                    }
                            )
                            if (infoMsg != null) {
                                Text(infoMsg!!, fontSize = 11.5.sp, color = PosColors.Blue, fontWeight = FontWeight.SemiBold)
                            }
                            if (search.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        suggestions.forEach { m ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(m.icon, fontSize = 18.sp)
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(m.tenFood, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(
                                                        "${m.maFood}${if (m.maVach.isNotBlank()) " • ${m.maVach}" else ""} • Tồn ${formatSo(m.slTon)} ${m.dviTinh} • Vốn ${formatMoney(m.giaVon)}",
                                                        fontSize = 11.sp,
                                                        color = PosColors.TextMuted,
                                                        maxLines = 1
                                                    )
                                                }
                                                FilledTonalButton(
                                                    onClick = {
                                                        addLine(m)
                                                        search = ""
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                                    modifier = Modifier.height(32.dp)
                                                ) { Text("+ Thêm", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                                            }
                                        }
                                        if (canTaoMatHang) {
                                            HorizontalDivider()
                                            TextButton(
                                                onClick = { createDraftName = search.trim() },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Icon(Icons.Default.AddCircle, contentDescription = null, tint = PosColors.Emerald, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    text = "Tạo mặt hàng mới \"${search.trim()}\" & nhập luôn",
                                                    color = PosColors.Emerald,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // ---------- DÒNG HÀNG ----------
                    if (lines.isEmpty()) {
                        item(key = "empty") {
                            EmptyStateView(
                                title = "Phiếu nhập chưa có hàng",
                                subtitle = "Quét mã vạch hoặc gõ tên mặt hàng ở trên. Hàng chưa có trong danh mục có thể tạo mới ngay.",
                                emoji = "📦",
                                actionLabel = if (canTaoMatHang) "+ Tạo mặt hàng mới" else null,
                                onActionClick = if (canTaoMatHang) ({ createDraftName = "" }) else null
                            )
                        }
                    } else {
                        item(key = "lines_header") {
                            Text("Danh sách hàng nhập (${lines.size} dòng)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        items(lines, key = { it.key }) { line ->
                            NhapLineCard(
                                line = line,
                                onRemove = { lines.remove(line) }
                            )
                        }
                    }

                    // ---------- CHỨNG TỪ ----------
                    item(key = "chungtu") {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = soChungTu,
                                onValueChange = { soChungTu = it },
                                label = { Text("Số HĐ / chứng từ", fontSize = 12.sp) },
                                placeholder = { Text("Tự sinh nếu trống") },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ghiChu,
                                onValueChange = { ghiChu = it },
                                label = { Text("Ghi chú", fontSize = 12.sp) },
                                singleLine = true,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1.2f)
                            )
                        }
                    }

                    // ---------- THANH TOÁN NCC ----------
                    if (selectedNcc != null && lines.isNotEmpty() && OperatingMode.khoNangCao) {
                        item(key = "payment") {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = PosColors.AmberBg.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.4f))
                            ) {
                                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("💳 Thanh toán cho ${selectedNcc.tenNcc}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        FilterPill("✅ Trả đủ ngay", payMode == 0, PosColors.Emerald) { payMode = 0 }
                                        FilterPill("📒 Ghi nợ toàn bộ", payMode == 1, PosColors.Rose) { payMode = 1 }
                                        FilterPill("✂️ Trả một phần", payMode == 2, PosColors.Amber) { payMode = 2 }
                                    }
                                    if (payMode == 2) {
                                        OutlinedTextField(
                                            value = traTruocStr,
                                            onValueChange = { traTruocStr = it.filter { c -> c.isDigit() } },
                                            label = { Text("Số tiền trả ngay") },
                                            suffix = { Text("đ") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (payMode != 1) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            FilterPill("💵 Tiền mặt", hinhThucTra == "TIEN_MAT", PosColors.Amber) { hinhThucTra = "TIEN_MAT" }
                                            FilterPill("🏦 Chuyển khoản", hinhThucTra == "CHUYEN_KHOAN", PosColors.Emerald) { hinhThucTra = "CHUYEN_KHOAN" }
                                        }
                                    }
                                    Text(
                                        text = "Trả ngay: ${formatMoney(traTruoc)} • Ghi nợ thêm: ${formatMoney((tongTien - traTruoc).coerceAtLeast(0L))}" +
                                            if (selectedNcc.conNo > 0) " • Nợ cũ: ${formatMoney(selectedNcc.conNo)}" else "",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PosColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // ---------- FOOTER ----------
                HorizontalDivider()
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (errorMsg != null) {
                        Text(errorMsg!!, color = PosColors.Rose, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Tổng tiền phiếu nhập (${lines.size} dòng)", fontSize = 11.5.sp, color = PosColors.TextMuted)
                            Text(formatMoney(tongTien), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = PosColors.Blue)
                        }
                        Button(
                            onClick = {
                                if (lines.isEmpty()) {
                                    errorMsg = "Phiếu nhập chưa có mặt hàng nào!"
                                    return@Button
                                }
                                val bad = lines.firstOrNull { it.soLuong <= 0.0 }
                                if (bad != null) {
                                    errorMsg = "Số lượng của '${bad.ref.tenFood}' phải lớn hơn 0!"
                                    return@Button
                                }
                                val badHsd = lines.firstOrNull { it.showHsd && it.ref.quanLyHsd && it.hsdIso.isBlank() }
                                if (badHsd != null) {
                                    errorMsg = "Vui lòng nhập hạn sử dụng cho '${badHsd.ref.tenFood}'!"
                                    return@Button
                                }
                                errorMsg = null
                                saving = true
                                val req = PhieuNhapShopRequest(
                                    lines = lines.reversed().map { l ->
                                        PhieuNhapShopLine(
                                            idFood = l.mon?.idFood ?: 0L,
                                            monMoi = l.monMoi,
                                            soLuong = l.soLuong,
                                            donGiaNhap = l.giaNhap,
                                            giaBanMoi = l.giaBan,
                                            hanSuDung = if (l.showHsd) l.hsdIso else "",
                                            soLo = if (l.showHsd) l.soLoStr else ""
                                        )
                                    },
                                    idNcc = selectedNccId,
                                    soChungTu = soChungTu,
                                    ghiChu = ghiChu,
                                    soTienTraNgay = traTruoc,
                                    hinhThucTra = hinhThucTra
                                )
                                scope.launch {
                                    val res = KhoRepository.luuPhieuNhapShop(req)
                                    saving = false
                                    res.onSuccess { r ->
                                        onSuccess(
                                            buildString {
                                                append("Phiếu ${r.soChungTu}: ${r.soDong} dòng • ${formatMoney(r.tongTien)}")
                                                if (r.soMatHangMoi > 0) append(" • Tạo mới ${r.soMatHangMoi} mặt hàng")
                                                if (r.tenNcc.isNotBlank() && r.conNo > 0) append(" • Ghi nợ ${r.tenNcc}: ${formatMoney(r.conNo)}")
                                            }
                                        )
                                    }.onFailure { errorMsg = it.message ?: "Không thể lưu phiếu nhập!" }
                                }
                            },
                            enabled = !saving && lines.isNotEmpty(),
                            colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.height(50.dp)
                        ) {
                            Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (saving) "Đang lưu..." else "Lưu phiếu nhập", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }

    createDraftName?.let { initial ->
        DialogTaoNhanhMatHangShop(
            initialText = initial,
            existing = menuList,
            onDismiss = { createDraftName = null },
            onCreate = { draft ->
                createDraftName = null
                search = ""
                addLine(mon = null, monMoi = draft)
            }
        )
    }
}

@Composable
private fun NhapLineCard(line: DraftNhapLine, onRemove: () -> Unit) {
    val ref = line.ref
    PosCard(borderColor = if (line.isNew) PosColors.Emerald.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant) {
        Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(ref.icon, fontSize = 20.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (line.isNew) StatusPill("MỚI", PosColors.Emerald, filled = true, fontSize = 9.5f)
                        Text(ref.tenFood, fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(
                        text = buildString {
                            if (ref.maVach.isNotBlank()) append("🔖 ${ref.maVach} • ")
                            if (!line.isNew) append("Tồn ${formatSo(ref.slTon)} ${ref.dviTinh} • Vốn ${formatMoney(ref.giaVon)}")
                            else append("ĐVT: ${ref.dviTinh}")
                            if (ref.coBaoHanh) append(" • BH ${labelBaoHanh(ref.baoHanhThang)}")
                        },
                        fontSize = 11.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRemove, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Bỏ dòng", tint = PosColors.Rose, modifier = Modifier.size(18.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(10.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { line.soLuongStr = formatSo((line.soLuong - 1.0).coerceAtLeast(0.0)).replace(",", "") },
                            modifier = Modifier.size(36.dp)
                        ) { Icon(Icons.Default.Remove, contentDescription = "Giảm", modifier = Modifier.size(16.dp)) }
                        androidx.compose.foundation.text.BasicTextField(
                            value = line.soLuongStr,
                            onValueChange = { line.soLuongStr = filterDecimalInput(it) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier.width(54.dp)
                        )
                        IconButton(
                            onClick = { line.soLuongStr = formatSo(line.soLuong + 1.0).replace(",", "") },
                            modifier = Modifier.size(36.dp)
                        ) { Icon(Icons.Default.Add, contentDescription = "Tăng", modifier = Modifier.size(16.dp)) }
                    }
                }
                OutlinedTextField(
                    value = line.giaNhapStr,
                    onValueChange = { line.giaNhapStr = it.filter { c -> c.isDigit() } },
                    label = { Text("Giá nhập", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = line.giaBanStr,
                    onValueChange = { line.giaBanStr = it.filter { c -> c.isDigit() } },
                    label = { Text("Giá bán", fontSize = 11.sp) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                )
            }
            QuickMarkupChips(giaNhap = line.giaNhap, giaBan = line.giaBan, onPick = { line.giaBanStr = it.toString() })
            if (line.showHsd) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    HanSuDungField(
                        isoValue = line.hsdIso,
                        onChange = { line.hsdIso = it },
                        compact = true,
                        modifier = Modifier.weight(1.5f)
                    )
                    OutlinedTextField(
                        value = line.soLoStr,
                        onValueChange = { line.soLoStr = it.take(30) },
                        label = { Text("Số lô", fontSize = 11.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!line.showHsd && OperatingMode.khoNangCao) {
                    TextButton(onClick = { line.showHsd = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                        Text("+ Nhập hạn sử dụng / số lô", fontSize = 11.5.sp)
                    }
                }
                Spacer(Modifier.weight(1f))
                val lai = line.giaBan - line.giaNhap
                if (line.giaNhap > 0L && line.giaBan > 0L) {
                    Text(
                        text = "Lãi/SP: ${if (lai >= 0) "+" else ""}${formatMoney(lai)}  ",
                        fontSize = 11.5.sp,
                        color = if (lai >= 0) PosColors.EmeraldDark else PosColors.Rose
                    )
                }
                Text("= ${formatMoney(line.thanhTien)}", fontWeight = FontWeight.ExtraBold, color = PosColors.Blue, fontSize = 13.5.sp)
            }
        }
    }
}

/**
 * Hộp thoại tạo nhanh mặt hàng Shop ngay trong lúc nhập hàng (chưa lưu DB - lưu cùng phiếu nhập)
 */
@Composable
fun DialogTaoNhanhMatHangShop(
    initialText: String,
    existing: List<D_FOOD_MON>,
    onDismiss: () -> Unit,
    onCreate: (D_FOOD_MON) -> Unit
) {
    val looksLikeCode = initialText.isNotBlank() && initialText.all { it.isDigit() } && initialText.length >= 6
    var ten by remember { mutableStateOf(if (looksLikeCode) "" else initialText) }
    var maVach by remember { mutableStateOf(if (looksLikeCode) initialText else "") }
    var dvt by remember { mutableStateOf("Cái") }
    var loai by remember { mutableStateOf("Hàng hóa bán lẻ") }
    var baoHanh by remember { mutableStateOf(0) }
    var coHsd by remember { mutableStateOf(false) }
    var slToiThieuStr by remember { mutableStateOf("2") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val dvtList = listOf("Cái", "Chiếc", "Hộp", "Gói", "Bộ", "Đôi", "Chai", "Lon", "Kg", "Túi", "Thùng")
    val nhomList = remember(existing) {
        (listOf("Hàng hóa bán lẻ", "Điện thoại", "Camera", "Phụ kiện", "Bánh kẹo / Mứt", "Đồ uống đóng gói") +
            existing.map { it.loai }.filter { it.isNotBlank() }).distinct()
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = PosDialogSize.STANDARD.desktopMaxWidth)
                .fillMaxWidth(0.95f)
                .padding(vertical = 10.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("✨ Tạo mặt hàng mới khi nhập", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("Hàng Shop không cần định lượng: mỗi mặt hàng tự quản lý tồn kho", fontSize = 11.sp, color = PosColors.TextMuted)
                    }
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Đóng") }
                }
                if (errorMsg != null) Text(errorMsg!!, color = PosColors.Rose, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = ten,
                    onValueChange = { ten = it },
                    label = { Text("Tên mặt hàng (*)") },
                    placeholder = { Text("VD: Camera Wi-Fi Trong Nhà 4MP") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (OperatingMode.maVach) MaVachField(value = maVach, onChange = { maVach = it }, onScanError = { errorMsg = it })
                Text("Đơn vị tính", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    dvtList.forEach { d -> FilterPill(d, dvt == d, PosColors.Blue) { dvt = d } }
                }
                Text("Nhóm hàng", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    nhomList.forEach { n -> FilterPill(n, loai == n, PosColors.Emerald) { loai = n } }
                }
                OutlinedTextField(
                    value = loai,
                    onValueChange = { loai = it },
                    label = { Text("Hoặc gõ nhóm hàng khác") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (OperatingMode.baoHanh) BaoHanhSelector(thang = baoHanh, onChange = { baoHanh = it })
                if (OperatingMode.khoNangCao) Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("⏳ Quản lý hạn sử dụng (bánh, mứt, thực phẩm...)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text("Mỗi lần nhập phải ghi HSD • Bán theo lô hết hạn trước", fontSize = 11.sp, color = PosColors.TextMuted)
                        }
                        Switch(checked = coHsd, onCheckedChange = { coHsd = it })
                    }
                }
                OutlinedTextField(
                    value = slToiThieuStr,
                    onValueChange = { slToiThieuStr = filterDecimalInput(it) },
                    label = { Text("Cảnh báo sắp hết khi tồn ≤") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    "💡 Giá nhập & giá bán nhập ở dòng hàng trong phiếu nhập (có nút +5%, +10%...).",
                    fontSize = 11.sp,
                    color = PosColors.TextMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onDismiss, shape = RoundedCornerShape(10.dp), modifier = Modifier.weight(1f).height(46.dp)) { Text("Hủy") }
                    Button(
                        onClick = {
                            val t = ten.trim()
                            if (t.isBlank()) {
                                errorMsg = "Vui lòng nhập tên mặt hàng!"
                                return@Button
                            }
                            val code = maVach.trim()
                            val dup = existing.firstOrNull { code.isNotBlank() && it.maVach == code }
                            if (dup != null) {
                                errorMsg = "Mã vạch này đã gán cho '${dup.tenFood}'!"
                                return@Button
                            }
                            onCreate(
                                D_FOOD_MON(
                                    idFood = 0L,
                                    tenFood = t,
                                    maVach = code,
                                    dviTinh = dvt,
                                    loai = loai.trim().ifBlank { "Hàng hóa bán lẻ" },
                                    tagNhom = "SHOP",
                                    quanLyTon = 1,
                                    baoHanhThang = baoHanh,
                                    coHsd = if (coHsd) 1 else 0,
                                    slToiThieu = slToiThieuStr.toSoDouble() ?: 0.0
                                )
                            )
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1.4f).height(46.dp)
                    ) { Text("Thêm vào phiếu nhập", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}
