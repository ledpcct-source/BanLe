package com.kitsoft.quanlysan.ui.components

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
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

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KpiMetricCard(
                title = "Lô quá hạn",
                value = "$quaHan lô",
                subtitle = "Giá trị: ${formatMoney(giaTriQuaHan)}",
                accentColor = if (quaHan > 0) PosColors.Rose else PosColors.Emerald,
                icon = Icons.Default.WarningAmber,
                onClick = { filter = 1 },
                modifier = Modifier.weight(1f)
            )
            KpiMetricCard(
                title = "Sắp hết hạn (30 ngày)",
                value = "$trong30 lô",
                subtitle = "Trong 7 ngày: $trong7 lô",
                accentColor = if (trong30 > 0) PosColors.Amber else PosColors.Emerald,
                icon = Icons.Default.HourglassBottom,
                onClick = { filter = 3 },
                modifier = Modifier.weight(1f)
            )
        }
        PosSearchField(value = search, onValueChange = { search = it }, placeholder = "Tìm tên hàng, số lô, nhà cung cấp...", modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterPill("Tất cả (${lots.size})", filter == 0) { filter = 0 }
            FilterPill("⛔ Quá hạn ($quaHan)", filter == 1, PosColors.Rose) { filter = 1 }
            FilterPill("🔥 ≤ 7 ngày ($trong7)", filter == 2, PosColors.Orange) { filter = 2 }
            FilterPill("⚠️ ≤ 30 ngày ($trong30)", filter == 3, PosColors.Amber) { filter = 3 }
        }
        when {
            loading -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            filtered.isEmpty() -> EmptyStateView(
                title = if (lots.isEmpty()) "Chưa có lô hàng nào có hạn sử dụng" else "Không có lô phù hợp",
                subtitle = "Khi nhập hàng (bánh, mứt, thực phẩm...) hãy ghi Hạn sử dụng để hệ thống tự cảnh báo và bán lô hết hạn trước.",
                emoji = "⏳"
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered, key = { it.idPhieu }) { l ->
                    val days = l.soNgayConLai
                    val c = hsdColor(days)
                    PosCard(borderColor = c.copy(alpha = 0.5f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                EntityNameText(text = l.tenFood, compact = true, maxLines = 1)
                                Text(
                                    text = buildString {
                                        append("HSD: ${formatNgayVn(l.hanSuDung)}")
                                        if (l.soLo.isNotBlank()) append(" • Lô ${l.soLo}")
                                        append(" • Còn ${formatSo(l.slConLai)}/${formatSo(l.slNhap)} ${l.dviTinh}")
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PosColors.TextSecondary
                                )
                                Text(
                                    text = "Nhập ${l.ngayNhap}${if (l.tenNcc.isNotBlank()) " • ${l.tenNcc}" else ""}${if (l.soChungTu.isNotBlank()) " • ${l.soChungTu}" else ""}",
                                    fontSize = 11.sp,
                                    color = PosColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill(hsdLabel(days), c, filled = days <= 7)
                                if (canKiemKe && (days <= 30)) {
                                    OutlinedButton(
                                        onClick = { huyTarget = l },
                                        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 2.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PosColors.Rose),
                                        modifier = Modifier.height(30.dp)
                                    ) { Text("Xuất hủy lô", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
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

    Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(shape = RoundedCornerShape(10.dp), color = PosColors.BlueBg.copy(alpha = 0.6f)) {
            Text(
                "🛡️ Thời hạn bảo hành được ghi nhận theo từng mặt hàng tại thời điểm bán. Nhập Tên / SĐT khách khi lên đơn để tra cứu bảo hành nhanh.",
                fontSize = 11.5.sp,
                color = PosColors.Blue,
                modifier = Modifier.padding(10.dp)
            )
        }
        PosSearchField(value = search, onValueChange = { search = it }, placeholder = "Tìm SĐT, tên khách, tên hàng, mã hóa đơn...", modifier = Modifier.fillMaxWidth())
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
                subtitle = "Thiết lập thời hạn bảo hành cho mặt hàng (1, 3, 6 tháng, 1 năm...) để tự tính hạn khi bán.",
                emoji = "🛡️"
            )
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(filtered, key = { it.idHdct }) { r ->
                    val days = r.soNgayConLai
                    val c = when {
                        days < 0 -> PosColors.Rose
                        days <= 30 -> PosColors.Amber
                        else -> PosColors.Emerald
                    }
                    PosCard(borderColor = c.copy(alpha = 0.45f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                EntityNameText(text = r.tenFood, compact = true, maxLines = 1)
                                Text(
                                    text = "👤 ${r.tenKhach.ifBlank { "Khách lẻ" }}${if (r.sdt.isNotBlank()) " • 📞 ${r.sdt}" else ""}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Bán ${r.ngayBan} • BH ${labelBaoHanh(r.baoHanhThang)} → đến ${r.hetHanVn} • HĐ #${r.idHdon % 1_000_000} • SL ${formatSo(r.soLuong)}",
                                    fontSize = 11.sp,
                                    color = PosColors.TextMuted,
                                    maxLines = 2
                                )
                            }
                            StatusPill(
                                text = if (days < 0) "Hết BH" else "Còn $days ngày",
                                color = c,
                                filled = days in 0..30 || days < 0
                            )
                        }
                    }
                }
            }
        }
    }
}
