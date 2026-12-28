package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.smartphoneHorizontalScroll

/**
 * Đề xuất các mệnh giá "Khách đưa" hợp lý (mặc định 100k, 200k, 300k, 400k, 500k),
 * luôn bắt đầu từ bội số 100.000đ lớn hơn số tiền cần thanh toán để thu ngân chọn nhanh.
 *
 * Ví dụ:
 * - Cần thu 20.000đ  -> [100k, 200k, 300k, 400k, 500k]
 * - Cần thu 100.000đ -> [200k, 300k, 400k, 500k, 600k] (kèm chip "Đủ" cho đúng 100.000đ)
 * - Cần thu 220.000đ -> [300k, 400k, 500k, 600k, 700k]
 * - Cần thu 450.000đ -> [500k, 600k, 700k, 800k, 1tr]
 */
fun buildCashTenderChips(amountDue: Long, count: Int = 5): List<Long> {
    val defaultPresets = listOf(100_000L, 200_000L, 300_000L, 400_000L, 500_000L)
    if (amountDue <= 0L) return defaultPresets.take(count)

    val step = 100_000L
    val firstHigher = ((amountDue / step) + 1L) * step
    val base = (0 until count).map { firstHigher + it * step }

    // Đổi mốc đuôi 900k (vd: 900k, 1.9tr) lên tròn 1tr / 2tr cho khớp thực tế mệnh giá tiền VN
    val last = base.last()
    val normalized = if (last % 1_000_000L == 900_000L && amountDue < (last + step)) {
        base.dropLast(1) + (last + step)
    } else {
        base
    }
    return normalized.filter { it > amountDue }.distinct()
}

/**
 * Nhãn gọn 1 dòng cho chip mệnh giá khách đưa (VD: 100_000 -> "100k", 1_000_000 -> "1tr", 1_200_000 -> "1.2tr").
 */
fun formatCashChipLabel(amount: Long): String {
    if (amount >= 1_000_000L) {
        val millions = amount / 1_000_000L
        val remainder = amount % 1_000_000L
        return when {
            remainder == 0L -> "${millions}tr"
            remainder % 100_000L == 0L -> "${millions}.${remainder / 100_000L}tr"
            else -> formatPriceChipLabel(amount)
        }
    }
    return formatPriceChipLabel(amount)
}

/**
 * Khối hỗ trợ nhập "Khách đưa", chọn nhanh mệnh giá cao hơn tổng tiền và tự tính tiền thối lại.
 * Dùng chung cho mọi màn hình Thu tiền (`ThanhToanScreen`, `ChiBanHangScreen`, `BanHangDonScreen`).
 */
@Composable
fun CashTenderPanel(
    amountDue: Long,
    khachDuaRaw: String,
    onKhachDuaChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val khachDua = khachDuaRaw.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val tienThoi = (khachDua - amountDue).coerceAtLeast(0L)
    val conThieu = (amountDue - khachDua).coerceAtLeast(0L)

    val presetChips = remember(amountDue) { buildCashTenderChips(amountDue) }
    val typedCompletions = remember(khachDuaRaw, amountDue) {
        buildSmartPriceCompletions(khachDuaRaw)
            .filter { it >= amountDue }
            .distinct()
    }
    val displayChips = remember(presetChips, typedCompletions, amountDue) {
        if (typedCompletions.isNotEmpty()) {
            (typedCompletions + presetChips).filter { it > amountDue }.distinct().take(6)
        } else {
            presetChips
        }
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 1. Ô nhập "Khách đưa" (định dạng dấu chấm nghìn + nút xóa nhanh)
            OutlinedTextField(
                value = khachDuaRaw,
                onValueChange = { onKhachDuaChange(it.filter { ch -> ch.isDigit() }.take(11)) },
                visualTransformation = MoneyThousandVisualTransformation,
                label = {
                    Text(
                        text = "Khách đưa",
                        fontSize = 12.sp,
                        maxLines = 1,
                        softWrap = false
                    )
                },
                placeholder = {
                    Text(
                        text = "Nhập hoặc chọn mệnh giá",
                        fontSize = 12.5.sp,
                        color = PosColors.TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Payments,
                        contentDescription = null,
                        tint = PosColors.EmeraldDark,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(end = 6.dp)
                    ) {
                        if (khachDuaRaw.isNotEmpty()) {
                            IconButton(
                                onClick = { onKhachDuaChange("") },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = "Xóa số tiền khách đưa",
                                    tint = PosColors.TextMuted,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Text(
                            text = "đ",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(9.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = PosColors.Emerald,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // 2. Hàng chip chọn nhanh: "Đủ" + các mệnh giá lớn hơn số tiền cần thanh toán
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .smartphoneHorizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (amountDue > 0L) {
                    val isExactSelected = khachDua == amountDue
                    Surface(
                        onClick = { onKhachDuaChange(amountDue.toString()) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isExactSelected) PosColors.Navy else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isExactSelected) PosColors.Navy else MaterialTheme.colorScheme.outlineVariant
                        )
                    ) {
                        Text(
                            text = "Đủ",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isExactSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }

                displayChips.forEach { suggested ->
                    val isSelected = khachDua == suggested
                    Surface(
                        onClick = { onKhachDuaChange(suggested.toString()) },
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) PosColors.Emerald else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) PosColors.Emerald else PosColors.Emerald.copy(alpha = 0.45f)
                        )
                    ) {
                        Text(
                            text = formatCashChipLabel(suggested),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) Color.White else PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 3. Kết quả tự trừ tiền thối lại (hoặc báo còn thiếu)
            if (khachDua > 0L) {
                val enough = khachDua >= amountDue
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (enough) PosColors.EmeraldBg else PosColors.Rose.copy(alpha = 0.08f),
                    border = BorderStroke(
                        1.dp,
                        if (enough) PosColors.Emerald.copy(alpha = 0.45f) else PosColors.Rose.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (enough) "Tiền thối lại" else "Còn thiếu",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (enough) PosColors.EmeraldDark else PosColors.Rose,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = formatMoney(if (enough) tienThoi else conThieu),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Black,
                            color = if (enough) PosColors.EmeraldDark else PosColors.Rose,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
