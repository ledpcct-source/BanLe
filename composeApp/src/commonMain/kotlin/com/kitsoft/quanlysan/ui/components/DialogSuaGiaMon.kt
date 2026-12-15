package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachMoney
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.model.formatQuantity
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/**
 * Dialog nhập / thay đổi đơn giá cho món có bật "Giá động" sau khi đã chọn vào đơn (VD: mua dùm, món tạo từ giọng nói).
 * - Hiển thị số tiền phân tách dấu chấm (VD: 13.000) ngay khi gõ.
 * - Gõ số ngắn (VD: 13) tự đề xuất ngay chip 13.000 / 130.000 bên dưới để chạm chọn 1 phát.
 * - Ghi nhớ và ưu tiên hiển thị đầu tiên các mức giá người dùng vừa nhập gần đây.
 */
@Composable
fun DialogSuaGiaMon(
    tenFood: String,
    dviTinh: String,
    soLuong: Double,
    currentDonGia: Long,
    defaultDonGia: Long = currentDonGia,
    isFixedCatalogPrice: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (newDonGia: Long) -> Unit
) {
    val windowInfo = LocalWindowSizeInfo.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val priceFocusRequester = remember { FocusRequester() }
    var giaField by remember(tenFood, currentDonGia) {
        val init = if (currentDonGia > 0L) currentDonGia.toString() else ""
        mutableStateOf(TextFieldValue(text = init, selection = TextRange(init.length)))
    }
    val giaStr = giaField.text
    val parsedGia = giaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val thanhTienMoi = (parsedGia * soLuong).roundToLong()
    val unitLabel = dviTinh.ifBlank { "Phần" }

    fun setGiaDigits(digits: String) {
        val clean = digits.filter { it.isDigit() }.take(10)
        giaField = TextFieldValue(text = clean, selection = TextRange(clean.length))
    }

    fun submitPrice() {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        if (parsedGia > 0L) {
            RecentPriceHistory.recordPrice(parsedGia)
        }
        onConfirm(parsedGia)
    }

    LaunchedEffect(tenFood) {
        delay(85L)
        runCatching { priceFocusRequester.requestFocus() }
        keyboardController?.show()
    }

    val recentSet = RecentPriceHistory.recentPrices.toSet()
    val quickValues = remember(RecentPriceHistory.recentPrices) {
        RecentPriceHistory.mergedQuickPrices()
    }
    val smartCompletions = remember(giaStr) { buildSmartPriceCompletions(giaStr) }

    AlertDialog(
        onDismissRequest = {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
            onDismiss()
        },
        modifier = Modifier
            .systemBarsPadding()
            .imePadding()
            .heightIn(max = (windowInfo.heightDp * 0.92f).coerceAtLeast(320.dp))
            .dismissKeyboardOnUnhandledTap(),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (isFixedCatalogPrice) "💰 Đặt giá cố định cho món" else "🏷️ Nhập / Đổi giá món",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 17.sp
                )
                Text(
                    text = tenFood,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = PosColors.EmeraldDark,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = giaField,
                    onValueChange = { nextVal ->
                        val digits = nextVal.text.filter { it.isDigit() }.take(10)
                        val clampedCursor = nextVal.selection.end.coerceIn(0, digits.length)
                        giaField = if (digits != giaField.text && digits.length != nextVal.text.length) {
                            TextFieldValue(text = digits, selection = TextRange(digits.length))
                        } else {
                            nextVal.copy(text = digits, selection = TextRange(clampedCursor))
                        }
                    },
                    visualTransformation = MoneyThousandVisualTransformation,
                    label = { Text("Đơn giá bán mới (đ / $unitLabel)", fontSize = 12.5.sp) },
                    placeholder = { Text("VD: 13.000") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Default.AttachMoney,
                            contentDescription = null,
                            tint = PosColors.Emerald
                        )
                    },
                    trailingIcon = if (giaStr.isNotEmpty()) {
                        {
                            IconButton(onClick = { setGiaDigits("") }) {
                                Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(18.dp))
                            }
                        }
                    } else null,
                    suffix = { Text("đ", fontWeight = FontWeight.Bold, color = PosColors.EmeraldDark) },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { submitPrice() }),
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(priceFocusRequester)
                )

                // Đề xuất nhanh khi gõ số ngắn (VD: gõ "13" -> đề xuất 13.000, 130.000)
                if (smartCompletions.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chọn nhanh:",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = PosColors.EmeraldDark
                        )
                        smartCompletions.forEach { suggested ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = PosColors.EmeraldBg,
                                border = BorderStroke(1.2.dp, PosColors.Emerald),
                                modifier = Modifier.clickable { setGiaDigits(suggested.toString()) }
                            ) {
                                Text(
                                    text = formatMoneyDots(suggested),
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = PosColors.EmeraldDark,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }

                // Chip mức giá đề xuất (ưu tiên các mức giá vừa nhập gần đây lên đầu)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (defaultDonGia > 0L && defaultDonGia != parsedGia) {
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = PosColors.BlueBg,
                            border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                            modifier = Modifier.clickable { setGiaDigits(defaultDonGia.toString()) }
                        ) {
                            Text(
                                text = "Mặc định (${formatPriceChipLabel(defaultDonGia)})",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Blue,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                    quickValues.forEach { v ->
                        val isSel = parsedGia == v
                        val isRecent = v in recentSet
                        Surface(
                            shape = RoundedCornerShape(7.dp),
                            color = when {
                                isSel -> PosColors.Emerald
                                isRecent -> PosColors.Amber.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = when {
                                isSel -> null
                                isRecent -> BorderStroke(1.dp, PosColors.Amber.copy(alpha = 0.55f))
                                else -> BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
                            },
                            modifier = Modifier.clickable { setGiaDigits(v.toString()) }
                        ) {
                            Text(
                                text = formatPriceChipLabel(v),
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel || isRecent) FontWeight.Bold else FontWeight.SemiBold,
                                color = when {
                                    isSel -> Color.White
                                    isRecent -> PosColors.Amber
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                // Tóm tắt thành tiền
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Thành tiền (${formatQuantity(soLuong)} $unitLabel × ${formatMoney(parsedGia)}):",
                            fontSize = 12.sp,
                            color = PosColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = formatMoney(thanhTienMoi),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = PosColors.Rose
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { submitPrice() },
                colors = ButtonDefaults.buttonColors(containerColor = PosColors.Emerald)
            ) {
                Text("Áp dụng giá", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = {
                    focusManager.clearFocus(force = true)
                    keyboardController?.hide()
                    onDismiss()
                }
            ) {
                Text("Hủy", maxLines = 1, softWrap = false)
            }
        }
    )
}
