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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch
import kotlin.math.round

private val ColorGiaBan = Color(0xFF047857)
private val ColorGiaVon = Color(0xFFC2410C)
private val ColorLai = Color(0xFF1D4ED8)
private val ColorCopy = Color(0xFFDB2777)

/**
 * Panel Định Lượng Món (tham khảo QuanLyHocSinh_Vaadin, nâng cấp giao diện theo QuanlyhocsinhMobile):
 *  - Banner Tên Món to đậm (Quy tắc 1) + Giá bán / Giá vốn / Lãi gộp
 *  - Bảng định lượng tự co giãn: Trên Máy tính là bảng cột sắc nét; trên Điện thoại là thẻ 2 dòng để Tên Nguyên Liệu luôn to rõ
 */
@Composable
fun DinhLuongPanel(
    mon: D_FOOD_MON,
    menuList: List<D_FOOD_MON>,
    onShowFlash: (title: String, sub: String) -> Unit,
    modifier: Modifier = Modifier,
    onChanged: () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    val vatTuAll by KhoRepository.vatTuList.collectAsState()
    val summary by KhoRepository.dinhLuongSummary.collectAsState()
    val version by KhoRepository.version.collectAsState()

    var thanhPhan by remember(mon.idFood) { mutableStateOf<List<D_FOOD_THANHPHAN_MON>>(emptyList()) }
    var loading by remember(mon.idFood) { mutableStateOf(true) }

    var addVatTu by remember(mon.idFood) { mutableStateOf<D_VATTU?>(null) }
    var editTp by remember(mon.idFood) { mutableStateOf<D_FOOD_THANHPHAN_MON?>(null) }
    var dlText by remember(mon.idFood) { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }

    var searchNvl by remember(mon.idFood) { mutableStateOf("") }
    var narrowTab by remember(mon.idFood) { mutableStateOf(0) }

    var tpDangXoa by remember { mutableStateOf<D_FOOD_THANHPHAN_MON?>(null) }
    var showThemNvl by remember { mutableStateOf(false) }
    var vatTuDangSuaGia by remember { mutableStateOf<D_VATTU?>(null) }
    var showCopy by remember { mutableStateOf(false) }

    LaunchedEffect(mon.idFood, version) {
        thanhPhan = KhoRepository.getThanhPhanMon(mon.idFood)
        loading = false
    }
    LaunchedEffect(Unit) {
        if (vatTuAll.isEmpty()) KhoRepository.refreshAll()
    }

    fun resetForm() {
        addVatTu = null
        editTp = null
        dlText = ""
    }

    fun chonThem(vt: D_VATTU) {
        val existed = thanhPhan.firstOrNull { it.idVtu == vt.idVtu }
        if (existed != null) {
            editTp = existed
            addVatTu = null
            dlText = formatSo(existed.dinhLuong).replace(",", "")
        } else {
            addVatTu = vt
            editTp = null
            dlText = ""
        }
        narrowTab = 0
    }

    fun chonSua(tp: D_FOOD_THANHPHAN_MON) {
        editTp = tp
        addVatTu = null
        dlText = formatSo(tp.dinhLuong).replace(",", "")
    }

    val tongVon = thanhPhan.sumOf { it.thanhTien }
    val giaBan = mon.donGia.toDouble()
    val laiGop = giaBan - tongVon
    val tyLeVon = if (giaBan > 0) tongVon / giaBan * 100 else 0.0
    val tyLeLai = if (giaBan > 0) laiGop / giaBan * 100 else 0.0

    val formActive = addVatTu != null || editTp != null
    val formDonGia = addVatTu?.donGia ?: editTp?.donGia ?: 0.0
    val formDvt = addVatTu?.dviTinh ?: editTp?.dviTinh ?: ""
    val formTen = addVatTu?.tenVtu ?: editTp?.tenVtu ?: ""
    val formIdVtu = addVatTu?.idVtu ?: editTp?.idVtu ?: 0L
    val dlValue = dlText.toSoDouble() ?: 0.0
    val thanhTienItem = dlValue * formDonGia
    val tongKhac = thanhPhan.filter { it.idVtu != formIdVtu }.sumOf { it.thanhTien }
    val tongMoi = tongKhac + thanhTienItem
    val laiMoi = giaBan - tongMoi

    fun onHoanTat() {
        if (!formActive) {
            onShowFlash("CHƯA CHỌN NGUYÊN LIỆU", "Vui lòng chọn thêm hoặc sửa nguyên liệu trước!")
            return
        }
        if (dlText.isBlank() || dlValue < 0.0) {
            onShowFlash("ĐỊNH LƯỢNG KHÔNG HỢP LỆ", "Vui lòng nhập định lượng hợp lệ!")
            return
        }
        val isAdd = addVatTu != null
        saving = true
        scope.launch {
            val res = KhoRepository.saveDinhLuong(mon.idFood, formIdVtu, dlValue)
            saving = false
            res.onSuccess { giaVon ->
                onShowFlash(
                    if (isAdd) "THÊM ĐỊNH LƯỢNG" else "CẬP NHẬT ĐỊNH LƯỢNG",
                    "$formTen: ${formatSo(dlValue)} $formDvt • Giá vốn: ${formatTien(giaVon.toDouble())}"
                )
                resetForm()
                onChanged()
            }.onFailure {
                onShowFlash("LỖI LƯU ĐỊNH LƯỢNG", it.message ?: "Không thể lưu định lượng!")
            }
        }
    }

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ================= HEADER BANNER (QUY TẮC 1: TÊN MÓN NỔI BẬT) =================
        PosCard {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                EntityNameBanner(
                    entityName = mon.tenFood,
                    subtitle = "${mon.loai} • ĐVT bán: ${mon.dviTinh.ifBlank { "Phần" }} • ${thanhPhan.size} nguyên liệu",
                    emoji = mon.icon
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatusPill("Giá bán: ${formatTien(giaBan)}", ColorGiaBan, fontSize = 12f)
                    StatusPill("Giá vốn: ${formatTien(tongVon)} (${round(tyLeVon).toLong()}%)", ColorGiaVon, fontSize = 12f)
                    StatusPill(
                        text = if (giaBan > 0) "Lãi gộp: ${formatTien(laiGop)} (${round(tyLeLai).toLong()}%)" else "Chưa đặt giá bán",
                        color = if (laiGop < 0) PosColors.Rose else ColorLai,
                        fontSize = 12f
                    )
                }
            }
        }

        // ================= BODY THÍCH ỨNG =================
        BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
            val wide = maxWidth >= 640.dp

            val recipeList: @Composable (Modifier) -> Unit = { m ->
                RecipeCard(
                    thanhPhan = thanhPhan,
                    loading = loading,
                    isWideTable = wide,
                    selectedIdTpm = editTp?.idTpm,
                    onSelect = { chonSua(it) },
                    onDelete = { tpDangXoa = it },
                    onSuaGia = { tp ->
                        vatTuDangSuaGia = vatTuAll.firstOrNull { it.idVtu == tp.idVtu }
                            ?: D_VATTU(idVtu = tp.idVtu, tenVtu = tp.tenVtu, dviTinh = tp.dviTinh, donGia = tp.donGia)
                    },
                    onCopy = { showCopy = true },
                    modifier = m
                )
            }
            val formCard: @Composable () -> Unit = {
                FormDinhLuongCard(
                    active = formActive,
                    isAdd = addVatTu != null,
                    tenNvl = formTen,
                    dvt = formDvt,
                    donGia = formDonGia,
                    dlText = dlText,
                    onDlChange = { dlText = it },
                    thanhTienItem = thanhTienItem,
                    tongMoi = tongMoi,
                    laiMoi = laiMoi,
                    giaBan = giaBan,
                    saving = saving,
                    onHoanTat = { onHoanTat() },
                    onHuy = { resetForm() }
                )
            }
            val picker: @Composable (Modifier) -> Unit = { m ->
                NvlPickerCard(
                    vatTuList = vatTuAll.filter { it.dangDung },
                    usedIds = thanhPhan.map { it.idVtu }.toSet(),
                    search = searchNvl,
                    onSearch = { searchNvl = it },
                    onPick = { chonThem(it) },
                    onThemMoi = { showThemNvl = true },
                    modifier = m
                )
            }

            if (wide) {
                Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    recipeList(Modifier.weight(1.25f).fillMaxHeight())
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        formCard()
                        picker(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (formActive) formCard()
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            listOf("🧪 Công thức (${thanhPhan.size})", "📦 Chọn nguyên liệu").forEachIndexed { idx, label ->
                                val sel = narrowTab == idx
                                Surface(
                                    onClick = { narrowTab = idx },
                                    shape = RoundedCornerShape(9.dp),
                                    color = if (sel) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(
                                        text = label,
                                        fontSize = 12.5.sp,
                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                        color = if (sel) Color.White else PosColors.TextSecondary,
                                        modifier = Modifier.padding(vertical = 8.dp),
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                    if (narrowTab == 0) recipeList(Modifier.weight(1f).fillMaxWidth())
                    else picker(Modifier.weight(1f).fillMaxWidth())
                }
            }
        }

        // ================= FOOTER TỔNG KẾT =================
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ColorGiaVon.copy(alpha = 0.08f),
            border = BorderStroke(1.dp, ColorGiaVon.copy(alpha = 0.25f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "💰 Tổng vốn định lượng: ${formatTien(tongVon)}" +
                    if (giaBan > 0) "  •  Giá bán: ${formatTien(giaBan)}  •  Lãi gộp: ${formatTien(laiGop)} (${round(tyLeLai).toLong()}%)" else "",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = ColorGiaVon,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
            )
        }
    }

    // ================= DIALOGS =================
    if (tpDangXoa != null) {
        val tp = tpDangXoa!!
        AlertDialog(
            onDismissRequest = { tpDangXoa = null },
            icon = { Icon(Icons.Default.Warning, contentDescription = null, tint = PosColors.Rose) },
            title = { Text("Xóa nguyên liệu khỏi món", fontWeight = FontWeight.Bold) },
            text = { Text("Bạn muốn xóa [${tp.tenVtu}] khỏi công thức món ${mon.tenFood}?") },
            confirmButton = {
                Button(
                    onClick = {
                        tpDangXoa = null
                        scope.launch {
                            KhoRepository.deleteThanhPhan(tp.idTpm, mon.idFood)
                                .onSuccess {
                                    onShowFlash("ĐÃ XÓA NGUYÊN LIỆU", "Đã xóa ${tp.tenVtu} khỏi định lượng")
                                    if (editTp?.idTpm == tp.idTpm) resetForm()
                                    onChanged()
                                }
                                .onFailure { onShowFlash("LỖI XÓA", it.message ?: "Không thể xóa!") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xóa", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { OutlinedButton(onClick = { tpDangXoa = null }) { Text("Hủy") } }
        )
    }

    if (showThemNvl) {
        DialogThemSuaVatTu(
            vatTu = null,
            nhomGoiY = vatTuAll.map { it.tenNhom }.filter { it.isNotBlank() }.distinct(),
            onDismissRequest = { showThemNvl = false },
            onSaved = { vt ->
                showThemNvl = false
                onShowFlash("ĐÃ THÊM NGUYÊN LIỆU", "${vt.tenVtu} đã sẵn sàng để định lượng")
                chonThem(vt)
            }
        )
    }

    if (vatTuDangSuaGia != null) {
        DialogThemSuaVatTu(
            vatTu = vatTuDangSuaGia,
            nhomGoiY = vatTuAll.map { it.tenNhom }.filter { it.isNotBlank() }.distinct(),
            onDismissRequest = { vatTuDangSuaGia = null },
            onSaved = { vt ->
                vatTuDangSuaGia = null
                onShowFlash("ĐÃ CẬP NHẬT GIÁ NVL", "Giá vốn các món dùng ${vt.tenVtu} đã được tính lại")
                onChanged()
            }
        )
    }

    if (showCopy) {
        DialogCopyDinhLuong(
            targetMon = mon,
            menuList = menuList,
            summary = summary,
            onDismissRequest = { showCopy = false },
            onPick = { src ->
                showCopy = false
                scope.launch {
                    KhoRepository.copyDinhLuong(mon.idFood, src.idFood)
                        .onSuccess { n ->
                            onShowFlash("ĐÃ SAO CHÉP CÔNG THỨC", "Đã copy $n nguyên liệu từ món ${src.tenFood}")
                            onChanged()
                        }
                        .onFailure { onShowFlash("KHÔNG THỂ COPY", it.message ?: "Lỗi sao chép định lượng") }
                }
            }
        )
    }
}

@Composable
private fun RecipeCard(
    thanhPhan: List<D_FOOD_THANHPHAN_MON>,
    loading: Boolean,
    isWideTable: Boolean,
    selectedIdTpm: Long?,
    onSelect: (D_FOOD_THANHPHAN_MON) -> Unit,
    onDelete: (D_FOOD_THANHPHAN_MON) -> Unit,
    onSuaGia: (D_FOOD_THANHPHAN_MON) -> Unit,
    onCopy: () -> Unit,
    modifier: Modifier
) {
    PosCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "🧪 Công thức món (${thanhPhan.size})",
                    style = PosText.sectionTitle,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    onClick = onCopy,
                    enabled = thanhPhan.isEmpty(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (thanhPhan.isEmpty()) ColorCopy else ColorCopy.copy(alpha = 0.25f)
                ) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Copy món khác", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            if (isWideTable && thanhPhan.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("TÊN NGUYÊN LIỆU", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.weight(1f))
                    Text("ĐƠN GIÁ", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.width(96.dp))
                    Text("ĐỊNH LƯỢNG", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.width(92.dp))
                    Text("THÀNH TIỀN", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.TextSecondary, modifier = Modifier.width(86.dp))
                    Spacer(Modifier.width(30.dp))
                }
            }

            if (loading) {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(26.dp))
                }
            } else if (thanhPhan.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("🧪", fontSize = 36.sp)
                        Text("Món này chưa có nguyên liệu", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "Chạm chọn nguyên liệu ở khung Kho hoặc bấm \"Copy món khác\" để sao chép nhanh.",
                            fontSize = 12.sp,
                            color = PosColors.TextMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(thanhPhan, key = { it.idTpm }) { tp ->
                        val selected = tp.idTpm == selectedIdTpm
                        Surface(
                            onClick = { onSelect(tp) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (selected) 1.6.dp else 1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isWideTable) {
                                // Bảng cột trên Máy tính
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        // QUY TẮC 1: Tên nguyên liệu to đậm
                                        EntityNameText(text = tp.tenVtu, compact = true, maxLines = 1)
                                        Text(
                                            text = "Tồn kho: ${formatSo(tp.slTon)} ${tp.dviTinh}",
                                            fontSize = 11.sp,
                                            color = if (tp.slTon <= 0) PosColors.Rose else PosColors.TextMuted
                                        )
                                    }
                                    Box(Modifier.width(96.dp)) {
                                        KhoChip(
                                            text = "${formatDonGiaVt(tp.donGia)}/${tp.dviTinh}",
                                            color = if (tp.donGia <= 0) PosColors.Slate else PosColors.Emerald,
                                            filled = true,
                                            fontSize = 10.5f,
                                            onClick = { onSuaGia(tp) }
                                        )
                                    }
                                    Box(Modifier.width(92.dp)) {
                                        StatusPill("${formatSo(tp.dinhLuong)} ${tp.dviTinh}", ColorLai, fontSize = 11.5f)
                                    }
                                    Text(
                                        text = formatTien(tp.thanhTien),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = ColorGiaVon,
                                        modifier = Modifier.width(86.dp)
                                    )
                                    IconButton(onClick = { onDelete(tp) }, modifier = Modifier.size(30.dp)) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa", tint = PosColors.Rose, modifier = Modifier.size(18.dp))
                                    }
                                }
                            } else {
                                // Thẻ 2 dòng trên Điện thoại để Tên Nguyên Liệu hiển thị trọn vẹn, to rõ
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        EntityNameText(
                                            text = tp.tenVtu,
                                            maxLines = 2,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = formatTien(tp.thanhTien),
                                            style = PosText.moneyValue,
                                            color = ColorGiaVon
                                        )
                                        IconButton(onClick = { onDelete(tp) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.DeleteOutline, contentDescription = "Xóa", tint = PosColors.Rose, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            StatusPill("ĐL: ${formatSo(tp.dinhLuong)} ${tp.dviTinh}", ColorLai, fontSize = 11.5f)
                                            KhoChip(
                                                text = "Giá: ${formatDonGiaVt(tp.donGia)}/${tp.dviTinh}",
                                                color = PosColors.Emerald,
                                                fontSize = 11f,
                                                onClick = { onSuaGia(tp) }
                                            )
                                        }
                                        Text(
                                            text = "Tồn: ${formatSo(tp.slTon)}",
                                            fontSize = 11.5.sp,
                                            color = if (tp.slTon <= 0) PosColors.Rose else PosColors.TextMuted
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
}

@Composable
private fun FormDinhLuongCard(
    active: Boolean,
    isAdd: Boolean,
    tenNvl: String,
    dvt: String,
    donGia: Double,
    dlText: String,
    onDlChange: (String) -> Unit,
    thanhTienItem: Double,
    tongMoi: Double,
    laiMoi: Double,
    giaBan: Double,
    saving: Boolean,
    onHoanTat: () -> Unit,
    onHuy: () -> Unit
) {
    PosCard(
        borderColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        borderWidth = if (active) 1.5.dp else 1.dp
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!active) {
                Text(
                    text = "Chọn nguyên liệu để định lượng",
                    style = PosText.sectionTitle,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Chạm vào nguyên liệu bên dưới để thêm mới, hoặc chạm dòng công thức để chỉnh sửa.",
                    fontSize = 12.sp,
                    color = PosColors.TextMuted
                )
            } else {
                Text(
                    text = if (isAdd) "➕ THÊM NGUYÊN LIỆU VÀO MÓN" else "✏️ CẬP NHẬT ĐỊNH LƯỢNG",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                // QUY TẮC 1: Tên nguyên liệu đang chỉnh to rõ
                EntityNameText(text = tenNvl, maxLines = 2)
                Text(
                    text = "Đơn giá vốn: ${formatDonGiaVt(donGia)} / ${dvt.ifBlank { "đơn vị" }}",
                    fontSize = 12.sp,
                    color = PosColors.TextSecondary
                )
            }

            val step = if (isDonViDem(dvt)) 1.0 else if (dvt.lowercase() in setOf("kg", "lít", "lit")) 0.1 else 5.0
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilledTonalIconButton(
                    onClick = {
                        val v = ((dlText.toSoDouble() ?: 0.0) - step).coerceAtLeast(0.0)
                        onDlChange(formatSo(v).replace(",", ""))
                    },
                    enabled = active,
                    modifier = Modifier.size(42.dp)
                ) { Icon(Icons.Default.Remove, contentDescription = "Giảm") }

                DecimalInputField(
                    value = dlText,
                    onValueChange = onDlChange,
                    label = "Định lượng",
                    suffix = dvt.ifBlank { null },
                    modifier = Modifier.weight(1f)
                )

                FilledTonalIconButton(
                    onClick = {
                        val v = (dlText.toSoDouble() ?: 0.0) + step
                        onDlChange(formatSo(v).replace(",", ""))
                    },
                    enabled = active,
                    modifier = Modifier.size(42.dp)
                ) { Icon(Icons.Default.Add, contentDescription = "Tăng") }
            }

            if (active) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Thành tiền NVL này: ${formatTien(thanhTienItem)}", fontSize = 12.sp)
                        Text("Tổng vốn món dự kiến: ${formatTien(tongMoi)}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = ColorGiaVon)
                        if (giaBan > 0) {
                            Text(
                                text = "Lãi gộp sau cập nhật: ${formatTien(laiMoi)} (${round(laiMoi / giaBan * 100).toLong()}%)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (laiMoi < 0) PosColors.Rose else ColorLai
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = onHuy,
                    enabled = active && !saving,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Bỏ chọn", fontSize = 12.5.sp)
                }
                Button(
                    onClick = onHoanTat,
                    enabled = active && !saving,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1.4f)
                ) {
                    if (saving) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.White, strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Lưu định lượng", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun NvlPickerCard(
    vatTuList: List<D_VATTU>,
    usedIds: Set<Long>,
    search: String,
    onSearch: (String) -> Unit,
    onPick: (D_VATTU) -> Unit,
    onThemMoi: () -> Unit,
    modifier: Modifier
) {
    val filtered = remember(vatTuList, search) {
        vatTuList.filter {
            search.isBlank() || it.tenVtu.containsVietnamese(search) || it.maVtu.containsVietnamese(search) || it.tenNhom.containsVietnamese(search)
        }
    }
    PosCard(modifier = modifier) {
        Column(modifier = Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "📦 Nguyên liệu trong kho (${filtered.size})",
                    style = PosText.sectionTitle,
                    modifier = Modifier.weight(1f)
                )
                Surface(onClick = onThemMoi, shape = RoundedCornerShape(16.dp), color = PosColors.Emerald) {
                    Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("NVL mới", fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }
            }

            PosSearchField(
                value = search,
                onValueChange = onSearch,
                placeholder = "Tìm tên vật liệu trong kho...",
                modifier = Modifier.fillMaxWidth()
            )

            if (filtered.isEmpty()) {
                Text(
                    text = "Không có nguyên liệu phù hợp. Nhấn \"NVL mới\" để tạo.",
                    fontSize = 12.sp,
                    color = PosColors.TextMuted,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth()
                ) {
                    items(filtered, key = { it.idVtu }) { vt ->
                        val used = vt.idVtu in usedIds
                        Surface(
                            onClick = { onPick(vt) },
                            shape = RoundedCornerShape(10.dp),
                            color = if (used) PosColors.EmeraldBg.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    // QUY TẮC 1: Tên vật liệu rõ nét khi chọn định lượng
                                    EntityNameText(text = vt.tenVtu, compact = true, maxLines = 1)
                                    Text(
                                        text = "${formatDonGiaVt(vt.donGia)}/${vt.dviTinh} • Tồn ${formatSo(vt.slTon)}",
                                        fontSize = 11.5.sp,
                                        color = if (vt.hetHang) PosColors.Rose else if (vt.sapHet) PosColors.Amber else PosColors.TextMuted
                                    )
                                }
                                if (used) {
                                    StatusPill("✓ Đã có", PosColors.Emerald, fontSize = 10.5f)
                                } else {
                                    Icon(Icons.Default.AddCircle, contentDescription = "Thêm", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
