package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.model.HoaDonPrintLogRow
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.*
import com.kitsoft.quanlysan.utils.containsVietnamese

/**
 * Bảng Material Design theo dõi số lần in, STT/Liên và thời gian in theo ID_HDON
 * (dùng chung cho màn hình Báo cáo & hộp thoại Tổng hợp Bán hàng đơn).
 */
@Composable
fun HoaDonPrintTrackingTableCard(
    printLogs: List<HoaDonPrintLogRow>,
    modifier: Modifier = Modifier
) {
    var searchText by remember { mutableStateOf("") }
    var onlyMultiPrint by remember { mutableStateOf(false) }

    val countByHdon = remember(printLogs) {
        printLogs.groupingBy { it.idHdon }.eachCount()
    }
    val multiPrintHdonCount = remember(countByHdon) {
        countByHdon.count { it.value > 1 }
    }

    val filteredLogs = remember(printLogs, countByHdon, searchText, onlyMultiPrint) {
        printLogs
            .filter { row -> !onlyMultiPrint || (countByHdon[row.idHdon] ?: 1) > 1 }
            .filter { row ->
                searchText.isBlank() ||
                    row.idHdon.toString().contains(searchText.trim()) ||
                    row.nguoiIn.containsVietnamese(searchText) ||
                    row.soBanMayIn.containsVietnamese(searchText) ||
                    row.lienLabel.containsVietnamese(searchText) ||
                    row.hinhThucIn.containsVietnamese(searchText)
            }
    }

    PosCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🖨️ Theo dõi in theo ID_HDON (${printLogs.size} lượt)",
                    style = PosText.sectionTitle,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill(
                        text = "${countByHdon.size} HĐ",
                        color = PosColors.Blue,
                        fontSize = 10.5f
                    )
                    if (multiPrintHdonCount > 0) {
                        StatusPill(
                            text = "$multiPrintHdonCount HĐ in ≥ 2 lần",
                            color = PosColors.Amber,
                            fontSize = 10.5f
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PosSearchField(
                    value = searchText,
                    onValueChange = { searchText = it },
                    placeholder = "Tìm ID_HDON, người in, bàn/máy in...",
                    modifier = Modifier.weight(1f)
                )
                FilterPill(
                    label = "Chỉ in ≥ 2 lần ($multiPrintHdonCount)",
                    selected = onlyMultiPrint,
                    color = PosColors.Amber,
                    onClick = { onlyMultiPrint = !onlyMultiPrint }
                )
            }

            if (filteredLogs.isEmpty()) {
                Text(
                    text = "Chưa có lượt in hóa đơn nào trong khoảng thời gian đã chọn.",
                    fontSize = 12.5.sp,
                    color = PosColors.TextMuted,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                val hScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .horizontalScroll(hScroll)
                ) {
                    // Header bảng
                    Row(
                        modifier = Modifier
                            .widthIn(min = 790.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ID_HDON", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(125.dp))
                        Text("STT / Liên", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(96.dp))
                        Text("Loại phiếu", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(92.dp))
                        Text("Thời gian in", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(126.dp))
                        Text("Bàn / Máy in", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(130.dp))
                        Text("Mã thiết bị", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false, modifier = Modifier.width(124.dp))
                        Text("Người in", fontSize = 11.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.End, maxLines = 1, softWrap = false, modifier = Modifier.width(110.dp))
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    filteredLogs.take(200).forEachIndexed { idx, row ->
                        val totalForHdon = countByHdon[row.idHdon] ?: 1
                        val isMultiple = totalForHdon > 1 || row.sttIn > 1
                        val rowBg = if (idx % 2 == 1) {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                        val loaiText = when (row.loaiPhieu.uppercase()) {
                            "THANH_TOAN" -> "Thu tiền"
                            "TAM_TINH" -> "Tạm tính"
                            else -> row.loaiPhieu
                        }
                        Row(
                            modifier = Modifier
                                .widthIn(min = 790.dp)
                                .background(rowBg)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "#${row.idHdon}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Blue,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(125.dp)
                            )
                            Box(modifier = Modifier.width(96.dp), contentAlignment = Alignment.CenterStart) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = (if (isMultiple) PosColors.Amber else PosColors.Emerald).copy(alpha = 0.14f),
                                    border = BorderStroke(
                                        1.dp,
                                        (if (isMultiple) PosColors.Amber else PosColors.Emerald).copy(alpha = 0.35f)
                                    )
                                ) {
                                    Text(
                                        text = "${row.lienLabel.ifBlank { "Lần ${row.sttIn}" }} ($totalForHdon)",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isMultiple) PosColors.Amber else PosColors.EmeraldDark,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = loaiText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (row.loaiPhieu == "THANH_TOAN") PosColors.EmeraldDark else PosColors.Orange,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(92.dp)
                            )
                            Text(
                                text = row.thoiGianIn.ifBlank { "—" },
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.width(126.dp)
                            )
                            Text(
                                text = listOf(row.soBanMayIn, row.hinhThucIn)
                                    .filter { it.isNotBlank() }
                                    .joinToString(" • ")
                                    .ifBlank { "—" },
                                fontSize = 11.5.sp,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(130.dp)
                            )
                            Text(
                                text = if (row.canhBaoTb.isNotBlank()) "⚠ ${row.maThietBi.ifBlank { "TB" }}" else row.maThietBi.ifBlank { "—" },
                                fontSize = 11.sp,
                                fontWeight = if (row.canhBaoTb.isNotBlank()) FontWeight.Bold else FontWeight.Medium,
                                color = if (row.canhBaoTb.isNotBlank()) PosColors.Rose else PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(124.dp)
                            )
                            Text(
                                text = row.nguoiIn.ifBlank { row.taiKhoanIn.ifBlank { "Hệ thống" } },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(110.dp)
                            )
                        }
                        if (idx < filteredLogs.lastIndex && idx < 199) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Danh sách rút gọn các lượt in của 1 hóa đơn cụ thể (hiển thị bên trong popup Chi tiết Hóa đơn).
 */
@Composable
fun InvoicePrintLogInlineSection(
    logs: List<HoaDonPrintLogRow>,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🖨️ Lịch sử in hóa đơn",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1,
                    softWrap = false
                )
                StatusPill(
                    text = "${logs.size} lần in",
                    color = if (logs.size > 1) PosColors.Amber else PosColors.Blue,
                    fontSize = 10f
                )
            }
            if (logs.isEmpty()) {
                Text(
                    text = "Chưa ghi nhận lượt in nào cho hóa đơn này.",
                    fontSize = 11.5.sp,
                    color = PosColors.TextMuted
                )
            } else {
                logs.forEach { log ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildString {
                                append(log.lienLabel.ifBlank { "Lần ${log.sttIn}" })
                                append(" • ")
                                append(if (log.loaiPhieu == "THANH_TOAN") "Thu tiền" else "Tạm tính")
                                if (log.hinhThucIn.isNotBlank()) append(" (${log.hinhThucIn})")
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = buildString {
                                append(log.thoiGianIn)
                                if (log.nguoiIn.isNotBlank()) append(" • ${log.nguoiIn}")
                            },
                            fontSize = 11.sp,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
