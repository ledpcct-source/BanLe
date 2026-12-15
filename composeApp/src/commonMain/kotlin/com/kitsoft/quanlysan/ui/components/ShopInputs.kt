package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.StatusPill

/**
 * Bộ chọn nhanh thời hạn Bảo hành: Không BH • 1 • 3 • 6 tháng • 1 năm • 18 tháng • 2 năm • 3 năm • hoặc nhập tùy ý (tháng)
 */
@Composable
fun BaoHanhSelector(
    thang: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var customStr by remember(thang) {
        mutableStateOf(if (thang > 0 && thang !in BAO_HANH_PRESETS) thang.toString() else "")
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = PosColors.BlueBg.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.3f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("🛡️ Bảo hành sản phẩm", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = PosColors.Blue)
                StatusPill(
                    text = labelBaoHanh(thang),
                    color = if (thang > 0) PosColors.Blue else PosColors.Slate,
                    filled = thang > 0
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                BAO_HANH_PRESETS.forEach { m ->
                    val sel = thang == m
                    Surface(
                        onClick = {
                            customStr = ""
                            onChange(m)
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = if (sel) PosColors.Blue else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (sel) PosColors.Blue else MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Text(
                            text = labelBaoHanh(m),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color.White else PosColors.Blue,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            OutlinedTextField(
                value = customStr,
                onValueChange = { raw ->
                    val clean = raw.filter { it.isDigit() }.take(3)
                    customStr = clean
                    onChange(clean.toIntOrNull() ?: 0)
                },
                label = { Text("Hoặc nhập số tháng bảo hành tùy ý", fontSize = 12.sp) },
                suffix = { Text("tháng") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Ô nhập Hạn sử dụng (dd/MM/yyyy) + chọn nhanh +1, +3, +6 tháng, +1, +2 năm tính từ hôm nay.
 * isoValue: yyyy-MM-dd hoặc rỗng.
 */
@Composable
fun HanSuDungField(
    isoValue: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    var text by remember { mutableStateOf(if (isoValue.isNotBlank()) formatNgayVn(isoValue) else "") }
    LaunchedEffect(isoValue) {
        val current = parseNgayVnToIso(text)
        if (current != isoValue) text = if (isoValue.isNotBlank()) formatNgayVn(isoValue) else ""
    }
    val parsed = parseNgayVnToIso(text)
    val invalid = text.isNotBlank() && parsed == null
    val days = parsed?.let { soNgayDenHan(it) }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { raw ->
                val clean = raw.filter { it.isDigit() || it == '/' || it == '-' || it == '.' }.take(10)
                text = clean
                val iso = parseNgayVnToIso(clean)
                onChange(iso ?: "")
            },
            label = { Text("Hạn sử dụng (dd/MM/yyyy)", fontSize = 12.sp) },
            placeholder = { Text("VD: 31/12/2027") },
            isError = invalid,
            supportingText = when {
                invalid -> { { Text("Ngày không hợp lệ", color = PosColors.Rose, fontSize = 11.sp) } }
                days != null && days < 0 -> { { Text("⚠️ Đã quá hạn ${-days} ngày!", color = PosColors.Rose, fontSize = 11.sp) } }
                days != null -> { { Text("Còn $days ngày", color = if (days <= 30) PosColors.Amber else PosColors.EmeraldDark, fontSize = 11.sp) } }
                else -> null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            trailingIcon = if (text.isNotBlank()) {
                {
                    IconButton(onClick = {
                        text = ""
                        onChange("")
                    }) { Icon(Icons.Default.Clear, contentDescription = "Xóa hạn dùng", modifier = Modifier.size(16.dp)) }
                }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!compact) Text("Nhanh:", fontSize = 11.sp, color = PosColors.TextMuted)
            HSD_QUICK_MONTHS.forEach { m ->
                Surface(
                    onClick = {
                        val iso = congThangIso(todayIsoDate(), m)
                        text = formatNgayVn(iso)
                        onChange(iso)
                    },
                    shape = RoundedCornerShape(7.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                ) {
                    Text(
                        text = "+" + if (m % 12 == 0) "${m / 12} năm" else "$m th",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

/** Ô nhập Mã vạch kèm nút quét bằng Camera (Android) */
@Composable
fun MaVachField(
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Mã vạch (Barcode)",
    onScanError: (String) -> Unit = {}
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.trim().take(64)) },
        label = { Text(label, fontSize = 12.sp) },
        placeholder = { Text("Quét hoặc gõ mã vạch in trên sản phẩm") },
        leadingIcon = { Icon(Icons.Default.QrCode, contentDescription = null, modifier = Modifier.size(18.dp)) },
        trailingIcon = {
            IconButton(onClick = {
                LanHostPlatform.startBarcodeScan(
                    onResult = { code -> onChange(code.trim()) },
                    onError = onScanError
                )
            }) {
                Icon(Icons.Default.QrCodeScanner, contentDescription = "Quét mã vạch", tint = MaterialTheme.colorScheme.primary)
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Ô chọn Nhà cung cấp (dropdown) + nút thêm nhanh NCC mới ngay tại chỗ
 */
@Composable
fun NccPickerField(
    nccList: List<D_NHA_CUNG_CAP>,
    selectedId: Long,
    onSelect: (D_NHA_CUNG_CAP?) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "Nhà cung cấp",
    allowNone: Boolean = true,
    onShowMessage: (String) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    var showAdd by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val active = remember(nccList) { nccList.filter { it.dangDung || it.idNcc == selectedId } }
    val selected = active.firstOrNull { it.idNcc == selectedId }
    val shown = remember(active, filter) {
        if (filter.isBlank()) active else active.filter {
            com.kitsoft.quanlysan.utils.StringUtils.removeVietnameseAccents(it.tenNcc).lowercase()
                .contains(com.kitsoft.quanlysan.utils.StringUtils.removeVietnameseAccents(filter).lowercase()) ||
                it.dienThoai.contains(filter)
        }
    }

    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected?.let { n -> n.tenNcc + if (n.conNo > 0L) "  (Nợ: ${formatMoney(n.conNo)})" else "" } ?: "",
            onValueChange = {},
            readOnly = true,
            label = { Text(label, fontSize = 12.sp) },
            placeholder = { Text(if (active.isEmpty()) "Chưa có NCC - bấm + để thêm" else "Chọn nhà cung cấp") },
            leadingIcon = { Text("🏭", fontSize = 16.sp) },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Default.AddBusiness, contentDescription = "Thêm NCC mới", tint = PosColors.Emerald)
                    }
                    IconButton(onClick = { expanded = !expanded }) {
                        Icon(Icons.Default.ArrowDropDown, contentDescription = "Chọn NCC")
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth()
        )
        // Lớp phủ trong suốt để bấm vào ô là mở danh sách
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = 96.dp)
                .clickable { expanded = true }
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 260.dp, max = 420.dp).heightIn(max = 420.dp)
        ) {
            if (active.size > 6) {
                OutlinedTextField(
                    value = filter,
                    onValueChange = { filter = it },
                    placeholder = { Text("Tìm NCC...", fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            if (allowNone) {
                DropdownMenuItem(
                    text = { Text("— Không chọn NCC (nhập lẻ, không ghi công nợ)", fontSize = 12.5.sp, color = PosColors.TextMuted) },
                    onClick = {
                        onSelect(null)
                        expanded = false
                    }
                )
            }
            shown.forEach { n ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = (if (n.isPin == 1) "📌 " else "") + n.tenNcc,
                                fontWeight = if (n.idNcc == selectedId) FontWeight.ExtraBold else FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = buildString {
                                    if (n.dienThoai.isNotBlank()) append("📞 ${n.dienThoai} • ")
                                    append(n.hinhThuc.label)
                                    if (n.conNo > 0L) append(" • Còn nợ ${formatMoney(n.conNo)}")
                                },
                                fontSize = 11.sp,
                                color = if (n.conNo > 0L) PosColors.Rose else PosColors.TextMuted,
                                maxLines = 1
                            )
                        }
                    },
                    onClick = {
                        onSelect(n)
                        expanded = false
                    }
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("➕ Thêm nhà cung cấp mới", fontWeight = FontWeight.Bold, color = PosColors.Emerald) },
                onClick = {
                    expanded = false
                    showAdd = true
                }
            )
        }
    }

    if (showAdd) {
        DialogThemSuaNcc(
            ncc = null,
            onDismiss = { showAdd = false },
            onSaved = { saved ->
                showAdd = false
                onSelect(saved)
                onShowMessage("Đã thêm nhà cung cấp '${saved.tenNcc}'")
            }
        )
    }
}

/** Dòng chip nhỏ chọn nhanh % lãi để tính giá bán từ giá nhập */
@Composable
fun QuickMarkupChips(
    giaNhap: Long,
    giaBan: Long,
    onPick: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Giá bán =", fontSize = 11.sp, color = PosColors.TextMuted)
        SHOP_MARKUP_PRESETS.forEach { pct ->
            val target = calcGiaBanTuGiaNhap(giaNhap.toDouble(), pct)
            val sel = giaNhap > 0L && giaBan == target
            Surface(
                onClick = { if (giaNhap > 0L) onPick(target) },
                shape = RoundedCornerShape(7.dp),
                color = if (sel) PosColors.Emerald else MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, if (sel) PosColors.Emerald else MaterialTheme.colorScheme.outlineVariant)
            ) {
                Text(
                    text = "+$pct%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sel) Color.White else PosColors.EmeraldDark,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
