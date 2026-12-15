package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.TinhNang
import com.kitsoft.quanlysan.data.SanRepository
import com.kitsoft.quanlysan.data.ServerConfigSync
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.StatusPill

private val ModeTeal = Color(0xFF0D9488)
private val ModeGold = Color(0xFFD97706)
private val ModeGreen = Color(0xFF059669)
private val ModeBlue = Color(0xFF2563EB)

internal fun modeColor(mode: CheDoVanHanh): Color = when (mode) {
    CheDoVanHanh.BAN_HANG_DON -> ModeTeal
    CheDoVanHanh.CHI_BAN_HANG -> ModeGold
    CheDoVanHanh.DON_GIAN -> ModeGreen
    CheDoVanHanh.CHUYEN_NGHIEP -> ModeBlue
}

private fun modeHighlights(mode: CheDoVanHanh): List<String> = when (mode) {
    CheDoVanHanh.BAN_HANG_DON -> listOf(
        "🧾 Bảng nhập liệu Hóa đơn thực tế (không khung món bên trái)",
        "🎙️ Micro giọng nói nhập liệu tên hàng, ĐVT, số lượng & đơn giá",
        "➕ Bảng 15 dòng chuẩn • Tự động thêm dòng khi nhập quá 15 dòng",
        "🖨️ In Hóa đơn bảng thực tế (PDF/A4 & K58) • Đọc số tiền bằng chữ",
        "📊 Lưu đơn & Tổng hợp doanh thu, mặt hàng, lịch sử hóa đơn"
    )
    CheDoVanHanh.CHI_BAN_HANG -> listOf(
        "💰 Chỉ bán hàng để tính tổng doanh thu",
        "🚫 Không quan tâm kho • Không trừ tồn, không khóa bán",
        "🧾 Quy trình chuẩn: Mở bán -> Tính tiền (khách kiểm đơn) -> Thu tiền",
        "⚡ Thêm món cực nhanh: chỉ cần Tên & Giá bán",
        "📊 Báo cáo gọn: Đã thu, Tiền mặt, Chuyển khoản & Thống kê hủy món"
    )
    CheDoVanHanh.DON_GIAN -> listOf(
        "🧾 Luôn có bước Tính tiền (báo khách kiểm đơn) trước khi Thu tiền",
        "📦 Có đếm tồn cơ bản 1-1 (hết hàng vẫn cho bán)",
        "🙈 Không cần định lượng công thức nguyên liệu",
        "🛡️ Không ràng buộc bảo hành / hạn dùng / NCC",
        "🔖 Hỗ trợ mã vạch • Giao diện gọn dễ dùng"
    )
    CheDoVanHanh.CHUYEN_NGHIEP -> listOf(
        "💵 Tạm thu, chốt tính tiền & xác nhận thu",
        "⚖️ Định lượng công thức NVL & khóa bán hết hàng",
        "🏭 Nhà cung cấp, công nợ, lô & hạn sử dụng",
        "🛡️ Quản lý bảo hành & quét mã vạch",
        "🤝 Sổ thu nhân viên & bàn giao ca"
    )
}

/** Thẻ lựa chọn 1 chế độ (dùng chung cho hộp thoại lần đầu & Cài đặt) */
@Composable
private fun ModeChoiceCard(
    mode: CheDoVanHanh,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val c = modeColor(mode)
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) c.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) c else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(mode.icon, fontSize = 20.sp)
                Text(mode.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = c, modifier = Modifier.weight(1f))
                if (selected) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = c, modifier = Modifier.size(20.dp))
            }
            modeHighlights(mode).forEach { line ->
                Text(line, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * Hộp thoại chọn Chế độ vận hành (hiện ở lần đầu sử dụng hoặc khi bấm đổi chế độ)
 */
@Composable
fun DialogChonCheDoVanHanh(
    isFirstRun: Boolean,
    repository: SanRepository? = null,
    onDismiss: () -> Unit,
    onChosen: (CheDoVanHanh) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isSwitching by ServerConfigSync.isSwitchingFlow.collectAsState()
    var selected by remember { mutableStateOf(if (isFirstRun) CheDoVanHanh.DON_GIAN else OperatingMode.cheDo) }

    Dialog(
        onDismissRequest = { if (!isSwitching) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = !isFirstRun && !isSwitching)
    ) {
        Card(
            modifier = Modifier
                .systemBarsPadding()
                .imePadding()
                .widthIn(max = 960.dp)
                .fillMaxWidth(0.96f)
                .heightIn(max = (windowInfo.heightDp * 0.95f).coerceAtLeast(360.dp))
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = if (isFirstRun) "👋 Chào mừng! Bạn muốn dùng chế độ nào?" else "⚙️ Đổi chế độ vận hành",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Text(
                    text = "Có thể đổi lại bất cứ lúc nào trong Cài đặt • Dữ liệu dùng chung, đổi chế độ không mất dữ liệu • " +
                        "Điện thoại kết nối Máy quầy tự đi theo chế độ này (${AppConfig.businessModel.icon} ${AppConfig.businessModel.title}).",
                    fontSize = 12.sp,
                    color = PosColors.TextMuted
                )
                ModeChoicesAdaptiveGrid(
                    selectedMode = selected,
                    enabled = !isSwitching,
                    twoColumns = windowInfo.widthDp >= 640.dp,
                    onSelect = { selected = it }
                )
                if (windowInfo.isFoldableCover) {
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (isSwitching) return@Button
                                val chosenMode = selected
                                onDismiss()
                                ServerConfigSync.doiCheDoAsync(
                                    mode = chosenMode,
                                    repository = repository,
                                    onSuccess = { applied -> onChosen(applied) }
                                )
                            },
                            enabled = !isSwitching,
                            colors = ButtonDefaults.buttonColors(containerColor = modeColor(selected)),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(46.dp)
                        ) {
                            Text("Dùng ${selected.shortTitle}", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isSwitching,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().height(44.dp)
                        ) {
                            Text(if (isFirstRun) "Để sau" else "Hủy", maxLines = 1, softWrap = false)
                        }
                    }
                } else {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = onDismiss,
                            enabled = !isSwitching,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Text(
                                text = if (isFirstRun) {
                                    if (windowInfo.isPhone) "Để sau" else "Để sau (giữ Chuyên nghiệp)"
                                } else "Hủy",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Button(
                            onClick = {
                                if (isSwitching) return@Button
                                val chosenMode = selected
                                // Đóng hộp thoại trước, sau đó chạy chuyển chế độ bất đồng bộ kèm Dialog Loading & Timeout
                                onDismiss()
                                ServerConfigSync.doiCheDoAsync(
                                    mode = chosenMode,
                                    repository = repository,
                                    onSuccess = { applied -> onChosen(applied) }
                                )
                            },
                            enabled = !isSwitching,
                            colors = ButtonDefaults.buttonColors(containerColor = modeColor(selected)),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1.3f).height(48.dp)
                        ) {
                            Text("Dùng ${selected.shortTitle}", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Khối Cài đặt "Chế độ vận hành": chọn Đơn giản / Chuyên nghiệp + tùy chỉnh từng tính năng
 */
@Composable
fun CheDoVanHanhSettingsSection(
    canEdit: Boolean,
    repository: SanRepository? = null,
    onShowFlash: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val isSwitching by ServerConfigSync.isSwitchingFlow.collectAsState()
    val canChangeHere = ServerConfigSync.canChangeModeOnThisDevice && canEdit && !isSwitching
    var confirmMode by remember { mutableStateOf<CheDoVanHanh?>(null) }
    var showFeatures by remember { mutableStateOf(OperatingMode.soTuyChinh > 0) }

    if (OperatingMode.LOCK_PUBLIC_SINGLE_INVOICE_MODE) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ModeTeal.copy(alpha = 0.08f),
            border = BorderStroke(1.2.dp, ModeTeal.copy(alpha = 0.45f)),
            modifier = modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(CheDoVanHanh.BAN_HANG_DON.icon, fontSize = 20.sp)
                    Text(
                        text = CheDoVanHanh.BAN_HANG_DON.title,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = ModeTeal,
                        modifier = Modifier.weight(1f)
                    )
                    StatusPill(text = "MẶC ĐỊNH", color = ModeTeal, filled = true)
                }
                Text(
                    text = CheDoVanHanh.BAN_HANG_DON.description,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Đang dùng:", fontSize = 13.sp, color = PosColors.TextSecondary)
            StatusPill(
                text = "${OperatingMode.cheDo.icon} ${OperatingMode.cheDo.title}",
                color = modeColor(OperatingMode.cheDo),
                filled = true
            )
            if (OperatingMode.soTuyChinh > 0) {
                StatusPill(text = "Tùy chỉnh ${OperatingMode.soTuyChinh} tính năng", color = PosColors.Amber)
            }
        }
        if (!ServerConfigSync.canChangeModeOnThisDevice) {
            Surface(shape = RoundedCornerShape(10.dp), color = PosColors.BlueBg) {
                Text(
                    "📡 Điện thoại đang đi theo cấu hình của Máy quầy. Muốn đổi chế độ, hãy vào Cài đặt trên Máy quầy (máy tính thu ngân).",
                    fontSize = 12.sp,
                    color = PosColors.Blue,
                    modifier = Modifier.padding(10.dp)
                )
            }
        } else if (!canEdit) {
            Text("🔒 Chỉ Chủ cửa hàng / Quản lý mới được đổi chế độ vận hành.", fontSize = 12.sp, color = PosColors.TextMuted)
        }

        ModeChoicesAdaptiveGrid(
            selectedMode = OperatingMode.cheDo,
            enabled = canChangeHere,
            twoColumns = windowInfo.widthDp >= 680.dp,
            onSelect = { m ->
                if (OperatingMode.cheDo != m || OperatingMode.soTuyChinh > 0) confirmMode = m
            }
        )

        TextButton(onClick = { showFeatures = !showFeatures }) {
            Icon(if (showFeatures) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Tùy chỉnh từng tính năng (${TinhNang.entries.count { OperatingMode.isOn(it) }}/${TinhNang.entries.size} đang bật)", fontWeight = FontWeight.Bold)
        }
        if (showFeatures) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                    TinhNang.entries.forEachIndexed { idx, f ->
                        val on = OperatingMode.isOn(f)
                        val khacMacDinh = on != f.macDinh(OperatingMode.cheDo)
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(f.icon, fontSize = 18.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(f.title, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    if (khacMacDinh) StatusPill("Tùy chỉnh", PosColors.Amber, fontSize = 9.5f)
                                }
                                Text(f.description, fontSize = 11.5.sp, color = PosColors.TextMuted)
                            }
                            Switch(
                                checked = on,
                                enabled = canChangeHere,
                                onCheckedChange = { v ->
                                    ServerConfigSync.doiTinhNangAsync(
                                        f = f,
                                        on = v,
                                        onSuccess = {
                                            onShowFlash(if (v) "ĐÃ BẬT TÍNH NĂNG" else "ĐÃ TẮT TÍNH NĂNG", f.title)
                                        }
                                    )
                                }
                            )
                        }
                        if (idx < TinhNang.entries.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    }
                }
            }
        }
    }

    confirmMode?.let { m ->
        val sapAn = TinhNang.entries.filter { OperatingMode.isOn(it) && !it.macDinh(m) }
        val sapHien = TinhNang.entries.filter { !OperatingMode.isOn(it) && it.macDinh(m) }
        AlertDialog(
            onDismissRequest = { confirmMode = null },
            modifier = Modifier.systemBarsPadding(),
            title = { Text("Chuyển sang ${m.title}?", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (sapAn.isNotEmpty()) {
                        Text("Sẽ tắt / ẩn:", fontWeight = FontWeight.Bold, color = PosColors.Rose, fontSize = 13.sp)
                        sapAn.forEach { Text("• ${it.icon} ${it.title}", fontSize = 12.5.sp) }
                    }
                    if (sapHien.isNotEmpty()) {
                        Text("Sẽ bật / hiện:", fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark, fontSize = 13.sp)
                        sapHien.forEach { Text("• ${it.icon} ${it.title}", fontSize = 12.5.sp) }
                    }
                    Text(
                        "Dữ liệu không bị xóa. Các bàn đang mở (kể cả đã tạm thu) vẫn thu tiền bình thường. Điện thoại kết nối Máy quầy sẽ tự cập nhật.",
                        fontSize = 12.sp,
                        color = PosColors.TextMuted
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isSwitching) return@Button
                        val targetMode = m
                        confirmMode = null
                        ServerConfigSync.doiCheDoAsync(
                            mode = targetMode,
                            repository = repository,
                            onSuccess = { applied ->
                                onShowFlash("ĐÃ CHUYỂN ${applied.shortTitle.uppercase()}", applied.description)
                            }
                        )
                    },
                    enabled = !isSwitching,
                    colors = ButtonDefaults.buttonColors(containerColor = modeColor(m))
                ) { Text("Chuyển chế độ", fontWeight = FontWeight.Bold) }
            },
            dismissButton = { OutlinedButton(onClick = { confirmMode = null }, enabled = !isSwitching) { Text("Hủy") } }
        )
    }
}

@Composable
private fun ModeChoicesAdaptiveGrid(
    selectedMode: CheDoVanHanh,
    enabled: Boolean,
    twoColumns: Boolean,
    onSelect: (CheDoVanHanh) -> Unit
) {
    val allModes = CheDoVanHanh.entries
    if (!twoColumns) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            allModes.forEach { m ->
                ModeChoiceCard(
                    mode = m,
                    selected = selectedMode == m,
                    enabled = enabled,
                    onClick = { onSelect(m) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            allModes.chunked(2).forEach { rowModes ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    rowModes.forEach { m ->
                        ModeChoiceCard(
                            mode = m,
                            selected = selectedMode == m,
                            enabled = enabled,
                            onClick = { onSelect(m) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowModes.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}
