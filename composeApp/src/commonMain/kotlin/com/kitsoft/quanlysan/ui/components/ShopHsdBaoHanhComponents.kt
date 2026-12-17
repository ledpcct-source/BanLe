package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.KhoRepository
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese
import kotlinx.coroutines.launch

private fun hsdColor(days: Int): Color = when {
    days < 0 -> PosColors.Rose
    days <= 7 -> PosColors.Orange
    days <= 30 -> PosColors.Amber
    else -> PosColors.Emerald
}

private fun hsdLabel(days: Int): String = when {
    days == Int.MAX_VALUE -> "Không rõ hạn"
    days < 0 -> "Quá hạn ${-days} ngày"
    days == 0 -> "Hết hạn hôm nay"
    else -> "Còn $days ngày"
}

/**
 * Tab "Hạn sử dụng": theo dõi các lô hàng còn tồn có HSD, cảnh báo sắp hết hạn / quá hạn, xuất hủy lô
 */
@Composable
fun HsdTabContent(
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val khoVersion by KhoRepository.version.collectAsState()
    val canKiemKe = SessionManager.hasPermission(StaffPermission.KIEM_KE_SUA_KHO)
    var lots by remember { mutableStateOf<List<ShopLoHsdRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var filter by remember { mutableStateOf(0) } // 0 tất cả, 1 quá hạn, 2 <=7 ngày, 3 <=30 ngày
    var search by remember { mutableStateOf("") }
    var huyTarget by remember { mutableStateOf<ShopLoHsdRow?>(null) }

    LaunchedEffect(khoVersion) {
        loading = true
        KhoRepository.loadLoHsd().onSuccess { lots = it }
        loading = false
    }

    val quaHan = lots.count { it.daHetHan }
    val trong7 = lots.count { it.soNgayConLai in 0..7 }
    val trong30 = lots.count { it.soNgayConLai in 0..30 }
    val giaTriQuaHan = lots.filter { it.daHetHan }.sumOf { it.giaTriConLai }
    val filtered = remember(lots, filter, search) {
        lots.filter { l ->
            val okF = when (filter) {
                1 -> l.daHetHan
                2 -> l.soNgayConLai in 0..7
                3 -> l.soNgayConLai in 0..30
                else -> true
            }
            okF && (search.isBlank() || l.tenFood.containsVietnamese(search) || l.soLo.containsVietnamese(search) || l.tenNcc.containsVietnamese(search))
        }
    }

    val windowInfo = LocalWindowSizeInfo.current
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiMetricCard(
                title = "Lô quá hạn",
                value = "$quaHan lô",
                subtitle = formatMoney(giaTriQuaHan),
                accentColor = if (quaHan > 0) PosColors.Rose else PosColors.Emerald,
                icon = Icons.Default.WarningAmber,
                onClick = { filter = 1 },
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "Sắp hết hạn (≤30N)",
                value = "$trong30 lô",
                subtitle = "≤7N: $trong7 lô",
                accentColor = if (trong30 > 0) PosColors.Amber else PosColors.Emerald,
                icon = Icons.Default.HourglassBottom,
                onClick = { filter = 3 },
                modifier = Modifier.weight(1f)
            )
        }
        PosSearchField(value = search, onValueChange = { search = it }, placeholder = "Tìm tên hàng, số lô, nhà cung cấp...", height = 38.dp, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterPill("Tất cả (${lots.size})", filter == 0) { filter = 0 }
            FilterPill("⛔ Quá hạn ($quaHan)", filter == 1, PosColors.Rose) { filter = 1 }
            FilterPill("🔥 ≤ 7 ngày ($trong7)", filter == 2, PosColors.Orange) { filter = 2 }
            FilterPill("⚠️ ≤ 30 ngày ($trong30)", filter == 3, PosColors.Amber) { filter = 3 }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            filtered.isEmpty() -> EmptyStateView(
                title = if (lots.isEmpty()) "Chưa có lô hàng có hạn sử dụng" else "Không có lô phù hợp",
                subtitle = "",
                emoji = "⏳"
            )
            else -> {
                val isCompact = windowInfo.isCompactScreen
                PosDataTableCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerContent = {
                        if (isCompact) {
                            PosTableHeaderCell("Mặt hàng / Lô", Modifier.weight(1.4f))
                            PosTableHeaderCell("Hạn dùng", Modifier.weight(0.95f), TextAlign.End)
                            PosTableHeaderCell("", Modifier.width(64.dp), TextAlign.End)
                        } else {
                            PosTableHeaderCell("#", Modifier.width(32.dp))
                            PosTableHeaderCell("Mặt hàng", Modifier.weight(1.4f))
                            PosTableHeaderCell("Số lô / NCC", Modifier.weight(1.05f))
                            PosTableHeaderCell("SL còn / Nhập", Modifier.width(106.dp), TextAlign.End)
                            PosTableHeaderCell("Hạn sử dụng", Modifier.width(100.dp), TextAlign.Center)
                            PosTableHeaderCell("Trạng thái", Modifier.width(114.dp), TextAlign.Center)
                            PosTableHeaderCell("Thao tác", Modifier.width(86.dp), TextAlign.End)
                        }
                    }
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered.size, key = { filtered[it].idPhieu }) { idx ->
                            val l = filtered[idx]
                            val days = l.soNgayConLai
                            val c = hsdColor(days)
                            val rowBg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f) else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCompact) {
                                    Column(modifier = Modifier.weight(1.4f).padding(end = 6.dp)) {
                                        Text(l.tenFood, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("Còn ${formatSo(l.slConLai)} ${l.dviTinh}${if (l.soLo.isNotBlank()) " • Lô ${l.soLo}" else ""}", fontSize = 10.5.sp, color = PosColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Column(modifier = Modifier.weight(0.95f), horizontalAlignment = Alignment.End) {
                                        Text(formatNgayVn(l.hanSuDung), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1, softWrap = false)
                                        Text(hsdLabel(days), fontSize = 10.5.sp, color = c, maxLines = 1, softWrap = false)
                                    }
                                    Box(modifier = Modifier.width(64.dp), contentAlignment = Alignment.CenterEnd) {
                                        if (canKiemKe && days <= 30) {
                                            Surface(
                                                onClick = { huyTarget = l },
                                                shape = RoundedCornerShape(6.dp),
                                                color = PosColors.Rose.copy(alpha = 0.12f)
                                            ) {
                                                Text("Hủy lô", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp))
                                            }
                                        }
                                    }
                                } else {
                                    PosTableBodyCell("${idx + 1}", Modifier.width(32.dp), color = PosColors.TextMuted)
                                    PosTableBodyCell(l.tenFood, Modifier.weight(1.4f), bold = true)
                                    PosTableBodyCell(
                                        text = listOfNotNull(l.soLo.takeIf { it.isNotBlank() }?.let { "Lô $it" }, l.tenNcc.takeIf { it.isNotBlank() }).joinToString(" • ").ifBlank { "—" },
                                        modifier = Modifier.weight(1.05f),
                                        color = PosColors.TextSecondary
                                    )
                                    PosTableBodyCell("${formatSo(l.slConLai)} / ${formatSo(l.slNhap)} ${l.dviTinh}", Modifier.width(106.dp), TextAlign.End)
                                    PosTableBodyCell(formatNgayVn(l.hanSuDung), Modifier.width(100.dp), TextAlign.Center, bold = true)
                                    Box(modifier = Modifier.width(114.dp), contentAlignment = Alignment.Center) {
                                        StatusPill(hsdLabel(days), c, filled = days <= 7, fontSize = 10.5f)
                                    }
                                    Box(modifier = Modifier.width(86.dp), contentAlignment = Alignment.CenterEnd) {
                                        if (canKiemKe && days <= 30) {
                                            Surface(
                                                onClick = { huyTarget = l },
                                                shape = RoundedCornerShape(6.dp),
                                                color = PosColors.Rose.copy(alpha = 0.10f),
                                                border = BorderStroke(0.8.dp, PosColors.Rose.copy(alpha = 0.4f))
                                            ) {
                                                Text("Xuất hủy", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = PosColors.Rose, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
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
    }

    huyTarget?.let { l ->
        AlertDialog(
            onDismissRequest = { huyTarget = null },
            modifier = Modifier.systemBarsPadding(),
            title = { Text("🗑️ Xuất hủy lô hàng?") },
            text = {
                Text("${l.tenFood}\nLô ${l.soLo.ifBlank { "—" }} • HSD ${formatNgayVn(l.hanSuDung)}\nSố lượng hủy: ${formatSo(l.slConLai)} ${l.dviTinh} (trừ tồn kho)")
            },
            confirmButton = {
                Button(
                    onClick = {
                        huyTarget = null
                        scope.launch {
                            KhoRepository.xuatHuyHangShop(
                                idFood = l.idFood,
                                soLuong = l.slConLai,
                                ghiChu = "Hủy lô ${l.soLo.ifBlank { "" }} hết hạn ${formatNgayVn(l.hanSuDung)}".replace("  ", " "),
                                idPhieuLo = l.idPhieu
                            ).onSuccess { ton -> onShowFlash("ĐÃ XUẤT HỦY LÔ", "${l.tenFood}: tồn còn ${formatSo(ton)} ${l.dviTinh}") }
                                .onFailure { onShowFlash("LỖI", it.message ?: "Không thể xuất hủy lô") }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PosColors.Rose)
                ) { Text("Xuất hủy") }
            },
            dismissButton = { OutlinedButton(onClick = { huyTarget = null }) { Text("Hủy") } }
        )
    }
}

/**
 * Tab "Bảo hành": tra cứu hàng đã bán còn / hết bảo hành theo khách, SĐT, tên hàng hoặc mã hóa đơn
 */
@Composable
fun BaoHanhTabContent(modifier: Modifier = Modifier) {
    val khoVersion by KhoRepository.version.collectAsState()
    var rows by remember { mutableStateOf<List<ShopBaoHanhRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(1) } // 0 tất cả, 1 còn BH, 2 sắp hết (<=30 ngày), 3 hết BH

    LaunchedEffect(khoVersion) {
        loading = true
        KhoRepository.loadBaoHanh().onSuccess { rows = it }
        loading = false
    }
    val conBh = rows.count { it.conBaoHanh }
    val sapHet = rows.count { it.soNgayConLai in 0..30 }
    val hetBh = rows.count { !it.conBaoHanh }
    val filtered = remember(rows, search, filter) {
        rows.filter { r ->
            val okF = when (filter) {
                1 -> r.conBaoHanh
                2 -> r.soNgayConLai in 0..30
                3 -> !r.conBaoHanh
                else -> true
            }
            okF && (search.isBlank() || r.tenFood.containsVietnamese(search) || r.tenKhach.containsVietnamese(search) ||
                r.sdt.contains(search) || r.idHdon.toString().contains(search) || r.ghiChu.containsVietnamese(search))
        }
    }

    val windowInfo = LocalWindowSizeInfo.current
    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PosSearchField(value = search, onValueChange = { search = it }, placeholder = "Tìm SĐT, tên khách, tên hàng, mã hóa đơn...", height = 38.dp, modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterPill("✅ Còn bảo hành ($conBh)", filter == 1, PosColors.Emerald) { filter = 1 }
            FilterPill("⚠️ Sắp hết ≤30 ngày ($sapHet)", filter == 2, PosColors.Amber) { filter = 2 }
            FilterPill("⛔ Hết bảo hành ($hetBh)", filter == 3, PosColors.Rose) { filter = 3 }
            FilterPill("Tất cả (${rows.size})", filter == 0) { filter = 0 }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            filtered.isEmpty() -> EmptyStateView(
                title = if (rows.isEmpty()) "Chưa có hàng bảo hành đã bán" else "Không tìm thấy",
                subtitle = "",
                emoji = "🛡️"
            )
            else -> {
                val isCompact = windowInfo.isCompactScreen
                PosDataTableCard(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    headerContent = {
                        if (isCompact) {
                            PosTableHeaderCell("Mặt hàng / Khách", Modifier.weight(1.45f))
                            PosTableHeaderCell("Hạn BH", Modifier.weight(0.9f), TextAlign.End)
                        } else {
                            PosTableHeaderCell("#", Modifier.width(32.dp))
                            PosTableHeaderCell("Mặt hàng", Modifier.weight(1.35f))
                            PosTableHeaderCell("Khách hàng / SĐT", Modifier.weight(1.1f))
                            PosTableHeaderCell("Mã HĐ", Modifier.width(82.dp))
                            PosTableHeaderCell("Ngày bán", Modifier.width(96.dp))
                            PosTableHeaderCell("Đến hạn", Modifier.width(96.dp))
                            PosTableHeaderCell("Trạng thái", Modifier.width(114.dp), TextAlign.End)
                        }
                    }
                ) {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(filtered.size, key = { filtered[it].idHdct }) { idx ->
                            val r = filtered[idx]
                            val days = r.soNgayConLai
                            val c = when {
                                days < 0 -> PosColors.Rose
                                days <= 30 -> PosColors.Amber
                                else -> PosColors.Emerald
                            }
                            val rowBg = if (idx % 2 == 1) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.18f) else Color.Transparent
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(rowBg)
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCompact) {
                                    Column(modifier = Modifier.weight(1.45f).padding(end = 6.dp)) {
                                        Text(r.tenFood, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            text = "${r.tenKhach.ifBlank { "Khách lẻ" }}${if (r.sdt.isNotBlank()) " • ${r.sdt}" else ""} • #${r.idHdon % 1_000_000}",
                                            fontSize = 10.5.sp,
                                            color = PosColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Column(modifier = Modifier.weight(0.9f), horizontalAlignment = Alignment.End) {
                                        Text(r.hetHanVn, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = c, maxLines = 1, softWrap = false)
                                        Text(if (days < 0) "Hết BH" else "Còn $days ngày", fontSize = 10.5.sp, color = c, maxLines = 1, softWrap = false)
                                    }
                                } else {
                                    PosTableBodyCell("${idx + 1}", Modifier.width(32.dp), color = PosColors.TextMuted)
                                    PosTableBodyCell("${r.tenFood} (×${formatSo(r.soLuong)})", Modifier.weight(1.35f), bold = true)
                                    PosTableBodyCell(
                                        text = "${r.tenKhach.ifBlank { "Khách lẻ" }}${if (r.sdt.isNotBlank()) " • ${r.sdt}" else ""}",
                                        modifier = Modifier.weight(1.1f),
                                        color = PosColors.TextSecondary
                                    )
                                    PosTableBodyCell("#${r.idHdon % 1_000_000}", Modifier.width(82.dp), color = PosColors.TextSecondary)
                                    PosTableBodyCell(r.ngayBan, Modifier.width(96.dp), color = PosColors.TextSecondary)
                                    PosTableBodyCell("${r.hetHanVn} (${labelBaoHanh(r.baoHanhThang)})", Modifier.width(96.dp), bold = true)
                                    Box(modifier = Modifier.width(114.dp), contentAlignment = Alignment.CenterEnd) {
                                        StatusPill(
                                            text = if (days < 0) "Hết BH" else "Còn $days ngày",
                                            color = c,
                                            filled = days in 0..30 || days < 0,
                                            fontSize = 10.5f
                                        )
                                    }
                                }
                            }
                            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                        }
                    }
                }
            }
        }
    }
}
