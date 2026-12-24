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
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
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
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.formatQuantity
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import com.kitsoft.quanlysan.utils.containsVietnamese
import com.kitsoft.quanlysan.voice.PosVoiceOrderParser
import com.kitsoft.quanlysan.voice.VoiceSuggestedDishCandidate
import kotlinx.coroutines.delay
import kotlin.math.roundToLong

/**
 * Dialog nhập / thay đổi đơn giá hoặc GÁN MÓN GIỌNG NÓI PHÁT ÂM GẦN ĐÚNG:
 * - Khi sửa món 0đ tạo từ giọng nói (VD: "Thầy tự chiền", "Rất đẹp"), hiển thị ngay danh sách Chip món có sẵn
 *   trong Thực đơn có phát âm / nhịp âm tiết gần đúng nhất (VD: "Khoai tây chiên", "Nước ép").
 * - Khi chạm chọn 1 Chip món đề xuất: tự động thay món 0đ bằng món thật trong đơn và GHI NHỚ VÀO TỪ ĐIỂN `voice_dictionary.json`
 *   (ở chế độ Dev Desktop ghi thẳng vào file nguồn project để lần build sau tự có sẵn).
 */
@Composable
fun DialogSuaGiaMon(
    tenFood: String,
    dviTinh: String,
    soLuong: Double,
    currentDonGia: Long,
    defaultDonGia: Long = currentDonGia,
    isFixedCatalogPrice: Boolean = false,
    editingFoodId: Long = 0L,
    catalogCandidates: List<D_FOOD_MON> = emptyList(),
    onMapToCatalogMon: ((selectedMon: D_FOOD_MON) -> Unit)? = null,
    onReportWrongRecognition: (() -> Unit)? = null,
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
    var dishFilterQuery by remember(tenFood) { mutableStateOf("") }

    val giaStr = giaField.text
    val parsedGia = giaStr.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val thanhTienMoi = (parsedGia * soLuong).roundToLong()
    val unitLabel = dviTinh.ifBlank { "Phần" }

    val showVoiceDishMappingSection = onMapToCatalogMon != null &&
        catalogCandidates.any { it.idFood != editingFoodId && (it.donGia > 0L || it.isGiaDong) }

    val phoneticSuggestions: List<VoiceSuggestedDishCandidate> = remember(tenFood, editingFoodId, catalogCandidates, dishFilterQuery) {
        if (!showVoiceDishMappingSection) {
            emptyList()
        } else {
            val q = dishFilterQuery.trim()
            if (q.isNotEmpty()) {
                catalogCandidates
                    .filter { it.idFood != editingFoodId && (it.donGia > 0L || it.isGiaDong) && it.tenFood.containsVietnamese(q) }
                    .sortedByDescending { it.favourite }
                    .take(10)
                    .map { VoiceSuggestedDishCandidate(mon = it, similarityPercent = 95) }
            } else {
                PosVoiceOrderParser.suggestPhoneticCandidates(
                    spokenPhrase = tenFood,
                    catalog = catalogCandidates,
                    excludeFoodId = editingFoodId,
                    limit = 8
                )
            }
        }
    }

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
        // Nếu không phải món 0đ cần chọn chip gán món trên điện thoại thì tự focus thẳng vào ô giá
        if (!windowInfo.isPhone || !showVoiceDishMappingSection || currentDonGia > 0L) {
            delay(85L)
            runCatching { priceFocusRequester.requestFocus() }
            keyboardController?.show()
        }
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
            .widthIn(max = 560.dp)
            .heightIn(max = (windowInfo.heightDp * 0.94f).coerceAtLeast(320.dp))
            .dismissKeyboardOnUnhandledTap(),
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = if (showVoiceDishMappingSection && currentDonGia == 0L) {
                        "🎙️ Gán món Thực đơn hoặc Đặt giá"
                    } else if (isFixedCatalogPrice) {
                        "💰 Đặt giá cố định cho món"
                    } else {
                        "🏷️ Nhập / Đổi giá món"
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 16.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                // =============================================================
                // NÚT 1 CHẠM: BÁO NHẬN DIỆN SAI -> ĐƯA VÀO NHÓM JSON SAI + XÓA ĐƠN + XÓA THỰC ĐƠN
                // =============================================================
                if (onReportWrongRecognition != null) {
                    Surface(
                        onClick = {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                            onReportWrongRecognition()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.RoseBg,
                        border = BorderStroke(1.2.dp, PosColors.Rose.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Báo nhận diện sai",
                                tint = PosColors.Rose,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Báo nhận diện sai • Chặn từ này & Xóa khỏi Thực đơn",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = PosColors.Rose,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // =============================================================
                // KHỐI CHIP ĐỀ XUẤT MÓN PHÁT ÂM GẦN ĐÚNG (HỌC VÀO TỪ ĐIỂN JSON)
                // =============================================================
                if (showVoiceDishMappingSection) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = PosColors.BlueBg.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = null,
                                    tint = PosColors.Blue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Món phát âm gần giống (chọn để tự nhớ lần sau):",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Blue,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (phoneticSuggestions.isNotEmpty()) {
                                // Chia thành 2 hàng cuộn ngang gọn gàng để nhìn thấy ngay 6-8 món đề xuất mà không chiếm chiều dọc
                                val topRow = phoneticSuggestions.filterIndexed { idx, _ -> idx % 2 == 0 }
                                val bottomRow = phoneticSuggestions.filterIndexed { idx, _ -> idx % 2 == 1 }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        topRow.forEachIndexed { rIdx, cand ->
                                            val isTopHit = rIdx == 0 && dishFilterQuery.isBlank()
                                            PhoneticDishChip(
                                                candidate = cand,
                                                highlighted = isTopHit,
                                                onClick = {
                                                    focusManager.clearFocus(force = true)
                                                    keyboardController?.hide()
                                                    onMapToCatalogMon?.invoke(cand.mon)
                                                }
                                            )
                                        }
                                    }
                                    if (bottomRow.isNotEmpty()) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            bottomRow.forEach { cand ->
                                                PhoneticDishChip(
                                                    candidate = cand,
                                                    highlighted = false,
                                                    onClick = {
                                                        focusManager.clearFocus(force = true)
                                                        keyboardController?.hide()
                                                        onMapToCatalogMon?.invoke(cand.mon)
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Ô lọc nhanh nếu muốn gán sang món bất kỳ khác trong menu
                            OutlinedTextField(
                                value = dishFilterQuery,
                                onValueChange = { dishFilterQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Hoặc gõ tìm món khác trong menu để gán...",
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                trailingIcon = if (dishFilterQuery.isNotEmpty()) {
                                    {
                                        IconButton(onClick = { dishFilterQuery = "" }, modifier = Modifier.size(24.dp)) {
                                            Icon(Icons.Default.Clear, contentDescription = "Xóa", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                } else null,
                                singleLine = true,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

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
                    placeholder = { Text("VD: 25.000") },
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
                            color = PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false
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
                                    maxLines = 1,
                                    softWrap = false,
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
                                maxLines = 1,
                                softWrap = false,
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
                                maxLines = 1,
                                softWrap = false,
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

@Composable
private fun PhoneticDishChip(
    candidate: VoiceSuggestedDishCandidate,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    val mon = candidate.mon
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (highlighted) PosColors.EmeraldBg else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (highlighted) 1.4.dp else 1.dp,
            color = if (highlighted) PosColors.Emerald else PosColors.Blue.copy(alpha = 0.35f)
        ),
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = mon.tenFood,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) PosColors.EmeraldDark else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            if (mon.donGia > 0L) {
                Text(
                    text = "• ${formatPriceChipLabel(mon.donGia)}",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (highlighted) PosColors.Emerald else PosColors.Blue,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
