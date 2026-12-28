package com.kitsoft.quanlysan.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.model.MonDichVu
import com.kitsoft.quanlysan.model.SanModel
import com.kitsoft.quanlysan.model.TinhTrangSan
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.design.EntityAvatar
import com.kitsoft.quanlysan.ui.design.EntityNameText
import com.kitsoft.quanlysan.ui.design.LocalWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.PosText
import com.kitsoft.quanlysan.ui.design.StatusPill

/**
 * Chiều cao đồng nhất cho tất cả các thẻ trong "Sơ đồ bàn" (cả thẻ bàn trống, đang mở,
 * tạm thu, chờ thu tiền, đặt trước và khối hành lang) giúp các hàng thẳng tắp, dễ quan sát.
 */
@Composable
fun floorPlanCardHeight(isCompact: Boolean = false): Dp {
    val windowInfo = LocalWindowSizeInfo.current
    val simpleMode = ThemePreferences.simpleTableCardMode
    val nameExtra = (ThemePreferences.entityNameSize.deltaSp * if (simpleMode) 0.7f else 1.0f).dp
    val base = when {
        simpleMode && isCompact -> 106.dp
        simpleMode && windowInfo.isPhone -> 112.dp
        simpleMode -> 108.dp
        isCompact -> 120.dp
        windowInfo.isPhone -> 130.dp
        else -> 126.dp
    }
    return base + nameExtra
}

/**
 * Tự động tính cỡ chữ tối ưu để tên bàn/sân luôn hiển thị đầy đủ (1 dòng nếu đủ rộng,
 * tự co chữ và xuống tối đa 2 dòng nếu tên dài hoặc thẻ hẹp ở mọi chế độ).
 */
private fun computeAutoFitTableNameSp(
    name: String,
    availableWidthDp: Float,
    preferredSp: Float,
    minSp: Float = 11.5f
): Float {
    val clean = name.trim()
    if (clean.isEmpty() || availableWidthDp <= 0f) return preferredSp
    val charWidthRatio = 0.56f
    // Ưu tiên hiển thị trọn vẹn trên 1 dòng từ cỡ chữ chuẩn xuống tới 13sp
    val singleLineMin = minOf(preferredSp, 13f)
    var candidate = preferredSp
    while (candidate >= singleLineMin) {
        val estWidth = clean.length * candidate * charWidthRatio
        if (estWidth <= availableWidthDp - 2f) return candidate
        candidate -= 0.5f
    }
    // Tên dài hơn 1 dòng -> cho phép 2 dòng, đảm bảo vừa cả từ dài nhất lẫn tổng chiều dài trong 2 dòng
    val longestWordLen = clean.split(Regex("""\s+""")).maxOfOrNull { it.length } ?: clean.length
    val twoLineCandidates = listOf(
        minOf(preferredSp, 14.5f),
        14f, 13.5f, 13f, 12.5f, 12f, minSp
    ).distinct().sortedDescending()
    return twoLineCandidates.firstOrNull { sp ->
        val charsPerLine = (availableWidthDp / (sp * charWidthRatio)).coerceAtLeast(1f)
        val fitsLongestWord = longestWordLen <= charsPerLine + 0.3f
        val fitsTwoLines = clean.length <= charsPerLine * 1.92f
        fitsLongestWord && fitsTwoLines
    } ?: minSp
}

fun isGenericTableGuestName(rawGuest: String, tenBan: String = ""): Boolean {
    val raw = rawGuest.trim()
    if (raw.isEmpty()) return true
    val normalized = raw.lowercase()
    val tableLower = tenBan.trim().lowercase()
    return normalized in setOf(
        "khách tại bàn", "khách lẻ", "khách mang về", "khách mua lẻ",
        "khách vãng lai", "khách chơi", "khách hàng", "khách"
    ) ||
        (tableLower.isNotEmpty() && (
            normalized == tableLower ||
                normalized == "khách $tableLower" ||
                normalized == "khách hàng $tableLower" ||
                (normalized.startsWith("khách ") && normalized.removePrefix("khách ").trim() == tableLower)
            )) ||
        normalized.startsWith("khách bàn ") ||
        normalized.startsWith("khách sân ") ||
        normalized.startsWith("khách phòng ") ||
        normalized.startsWith("khách quầy ") ||
        normalized.startsWith("khách ghế ") ||
        normalized.startsWith("khách đơn ")
}

fun SanModel.meaningfulGuestNote(): String? {
    val raw = khachDangThue.trim()
    val phone = sdtKhach.trim()
    val isGeneric = isGenericTableGuestName(raw, tenBan)
    return when {
        !isGeneric && phone.isNotEmpty() -> "$raw ($phone)"
        !isGeneric -> raw
        phone.isNotEmpty() -> phone
        else -> null
    }
}

internal fun resolveCustomGuestText(san: SanModel): String? = san.meaningfulGuestNote()

private fun compactElapsedText(rawElapsed: String): String {
    val s = rawElapsed.trim()
    if (s.isEmpty()) return ""
    return s
        .replace(" phút", "p", ignoreCase = true)
        .replace(" giờ ", "h", ignoreCase = true)
        .replace(" giờ", "h", ignoreCase = true)
        .let { cleaned ->
            when {
                cleaned.startsWith("0h ") -> {
                    val mins = cleaned.removePrefix("0h ").trim().removeSuffix("m").removeSuffix("p").trimStart('0').ifEmpty { "0" }
                    "${mins}p"
                }
                Regex("""^\d+h\s+\d+m$""").matches(cleaned) -> {
                    val parts = cleaned.split(Regex("""\s+"""))
                    val hPart = parts[0]
                    val mDigits = parts[1].removeSuffix("m")
                    if (mDigits == "00" || mDigits == "0") hPart else "$hPart${mDigits}p"
                }
                else -> cleaned
            }
        }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CourtCard(
    san: SanModel,
    onMoSanClick: (SanModel) -> Unit,
    onDatSanClick: (SanModel) -> Unit,
    onOrderClick: (SanModel) -> Unit,
    onThanhToanClick: (SanModel) -> Unit,
    onCardClick: ((SanModel) -> Unit)? = null,
    menuList: List<MonDichVu> = emptyList(),
    onEditSanClick: ((SanModel) -> Unit)? = null,
    isCompact: Boolean = false,
    isReorderMode: Boolean = false,
    isDragging: Boolean = false,
    positionNumber: Int = 0,
    modifier: Modifier = Modifier
) {
    val windowInfo = LocalWindowSizeInfo.current
    val simpleMode = ThemePreferences.simpleTableCardMode
    val cardHeight = floorPlanCardHeight(isCompact)
    val isDangThue = san.tinhTrang == TinhTrangSan.DANG_THUE
    val isDatTruoc = san.tinhTrang == TinhTrangSan.DAT_TRUOC
    val defaultMon = san.resolveMonMacDinh(menuList)
    val isHourlyDefault = defaultMon?.isTinhGio == true
    val isBanTinhGio = isHourlyDefault || san.donGiaGio > 0L
    val effDonGiaGio = if (isHourlyDefault) defaultMon!!.donGiaGioHienTai() else san.donGiaGio
    val isBanMode = !isBanTinhGio && ThemePreferences.tenDonVi.equals("Bàn", ignoreCase = true)

    val statusColor = ThemePreferences.tableStatusColor(isDangThue, san.daChotTinhTien, isDatTruoc)

    val isWaitingPay = isDangThue && san.daChotTinhTien == 1
    val borderColor = when {
        isDragging -> PosColors.Navy
        isReorderMode -> PosColors.Blue.copy(alpha = 0.65f)
        isWaitingPay -> PosColors.Crimson.copy(alpha = 0.35f)
        isDangThue -> PosColors.Emerald.copy(alpha = 0.35f)
        isDatTruoc -> PosColors.Amber.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
    }

    val borderWidth = when {
        isDragging -> 2.dp
        isReorderMode -> 1.5.dp
        else -> 1.dp
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 5.dp else 2.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val cardMaxWidth = maxWidth
            val isNarrowCard = isCompact || cardMaxWidth < 200.dp
            val customGuestText = san.meaningfulGuestNote()
            val badgeText = when {
                isWaitingPay -> if (isNarrowCard) "Chờ thu" else "Chờ thu tiền"
                isDangThue -> when {
                    isNarrowCard -> "Đang mở"
                    AppConfig.isShopMode -> "Đang lên đơn"
                    isBanTinhGio -> "Đang chơi"
                    else -> "Đang phục vụ"
                }
                isDatTruoc -> "Đặt trước"
                else -> "Trống"
            }
            val badgeTextColor = when {
                isWaitingPay -> PosColors.Crimson
                isDangThue -> PosColors.Emerald
                isDatTruoc -> PosColors.Amber
                else -> PosColors.TextMuted
            }
            val badgeBgColor = when {
                isWaitingPay -> PosColors.Crimson.copy(alpha = 0.11f)
                isDangThue -> PosColors.Emerald.copy(alpha = 0.12f)
                isDatTruoc -> PosColors.Amber.copy(alpha = 0.13f)
                else -> PosColors.Slate.copy(alpha = 0.12f)
            }
            val topAccentColor = when {
                isReorderMode -> PosColors.Blue
                isWaitingPay -> PosColors.Crimson
                isDangThue -> PosColors.Emerald
                isDatTruoc -> PosColors.Amber
                else -> Color.Transparent
            }
            val handleBodyClick: () -> Unit = {
                if (onCardClick != null) {
                    onCardClick(san)
                } else {
                    onOrderClick(san)
                }
            }

            val zoneLabel = san.tenKvuc.trim().ifBlank { san.loaiSan.tenHienThi }
            val subtitleMeta = buildString {
                if (san.isMangVe == 1) {
                    append("Mang về")
                    if (zoneLabel.isNotBlank()) append(" • $zoneLabel")
                } else {
                    append(zoneLabel)
                }
                when {
                    isDatTruoc -> {
                        val bookClock = san.tgBatDau.trim().ifBlank { "Hẹn giờ" }
                        append(" • $bookClock")
                        if (customGuestText != null) append(" • $customGuestText")
                    }
                    isDangThue && customGuestText != null -> {
                        append(" • $customGuestText")
                    }
                    !isDangThue && isBanTinhGio && effDonGiaGio > 0L -> {
                        append(" • ${formatMoney(effDonGiaGio)}/h")
                    }
                    !isDangThue && san.soCho > 1 && san.isMangVe != 1 -> {
                        append(" • ${san.soCho} chỗ")
                    }
                }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Dải màu nhận diện trạng thái trên đỉnh thẻ chuẩn VinschoolOne Demo
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.5.dp)
                        .background(topAccentColor)
                )

                val cardPadH = if (simpleMode || isNarrowCard) 10.dp else 12.dp
                val cardPadV = if (simpleMode) 6.dp else 7.dp
                val availNameWidthDp = (cardMaxWidth - cardPadH * 2).value.coerceAtLeast(72f)
                val baseNameSp = ((if (simpleMode || isNarrowCard) 15f else 16.5f) + ThemePreferences.entityNameSize.deltaSp * 0.6f)
                    .coerceIn(13.5f, 19f)
                val fittedNameSp = computeAutoFitTableNameSp(
                    name = san.tenBan,
                    availableWidthDp = availNameWidthDp,
                    preferredSp = baseNameSp,
                    minSp = 11.5f
                )

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (!isReorderMode) {
                                Modifier.combinedClickable(
                                    onClick = handleBodyClick,
                                    onLongClick = if (onEditSanClick != null) ({ onEditSanClick(san) }) else null
                                )
                            } else Modifier
                        )
                        .padding(horizontal = cardPadH, vertical = cardPadV),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Hàng 1: Dải meta gọn trên đỉnh (#STT + Khu vực/Ghi chú bên trái | Badge trạng thái bên phải)
                    // Tách hẳn khỏi Tên bàn để Tên bàn luôn chiếm trọn 100% bề ngang thẻ và không bao giờ bị cắt chữ!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            if (isReorderMode) {
                                StatusPill(text = "#$positionNumber", color = PosColors.Blue, filled = true, fontSize = 9.5f)
                            }
                            if (!simpleMode) {
                                Text(
                                    text = subtitleMeta,
                                    fontSize = 11.sp,
                                    color = if (isDatTruoc) PosColors.Amber else PosColors.TextMuted,
                                    fontWeight = if (isDatTruoc) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeBgColor
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = if (simpleMode || isNarrowCard) 9.5.sp else 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = badgeTextColor,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }

                    // Hàng 2: TÊN BÀN / SÂN chiếm trọn 100% bề rộng thẻ, tự co giãn cỡ chữ & xuống tối đa 2 dòng để hiển thị đầy đủ
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = san.tenBan,
                            fontSize = fittedNameSp.sp,
                            lineHeight = (fittedNameSp * 1.18f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // Phần chân thẻ phân tách mảnh chuẩn Demo Mới:
                    // - Bàn đang mở: Đồng hồ thời gian + Số món (trái) | Tổng tiền nổi bật (phải)
                    // - Bàn trống / Đặt trước: Nút "▶ Mở bàn" Vinschool Navy / Emerald (mới tính bắt đầu)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                            thickness = 0.8.dp
                        )

                        val btnHeight = when {
                            simpleMode -> 27.dp
                            isCompact -> 29.dp
                            else -> 30.dp
                        }
                        val flatBtnElevation = ButtonDefaults.buttonElevation(
                            defaultElevation = 0.dp,
                            pressedElevation = 0.dp,
                            focusedElevation = 0.dp,
                            hoveredElevation = 0.dp
                        )
                        val btnTextSize = if (isNarrowCard) 11.sp else 11.5.sp
                        val btnPad = PaddingValues(horizontal = if (isNarrowCard) 6.dp else 10.dp, vertical = 0.dp)

                        if (isReorderMode) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onEditSanClick?.invoke(san) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = PosColors.Blue.copy(alpha = 0.14f),
                                        contentColor = PosColors.Blue
                                    ),
                                    border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                                    elevation = flatBtnElevation,
                                    contentPadding = btnPad,
                                    modifier = Modifier.weight(1f).height(btnHeight)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = if (isNarrowCard) "Sửa" else "Sửa thông tin",
                                        fontSize = btnTextSize,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Kéo thả đổi vị trí",
                                    tint = PosColors.Blue.copy(alpha = 0.75f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else if (isDangThue) {
                            val shortElapsed = compactElapsedText(san.thoiGianDaChoi).ifBlank { san.tgBatDau.trim() }.ifBlank { "1p" }
                            val itemUnit = if (AppConfig.isShopMode) "SP" else "món"
                            val leftMetaText = buildString {
                                append(shortElapsed)
                                append(" • ${san.soLuongMon} $itemUnit")
                                if (san.daTamThu > 0L && !isNarrowCard) append(" • Cọc")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(btnHeight),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f).padding(end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Schedule,
                                        contentDescription = null,
                                        tint = PosColors.TextMuted,
                                        modifier = Modifier.size(13.5.dp)
                                    )
                                    Text(
                                        text = leftMetaText,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PosColors.TextMuted,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Text(
                                    text = formatMoney(san.tongTienTamTinh),
                                    fontSize = if (isNarrowCard) 12.5.sp else 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (isWaitingPay) PosColors.Crimson else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = { onMoSanClick(san) },
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isDatTruoc) PosColors.Emerald else PosColors.Navy,
                                        contentColor = Color.White
                                    ),
                                    elevation = flatBtnElevation,
                                    contentPadding = btnPad,
                                    modifier = Modifier.weight(1f).height(btnHeight)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(3.dp))
                                    Text(
                                        text = "Mở ${ThemePreferences.tenDonViThuong}",
                                        fontSize = btnTextSize,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                if (!isDatTruoc && san.isMangVe != 1 && com.kitsoft.quanlysan.config.OperatingMode.datTruoc) {
                                    OutlinedButton(
                                        onClick = { onDatSanClick(san) },
                                        shape = RoundedCornerShape(8.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        contentPadding = PaddingValues(horizontal = if (isNarrowCard) 7.dp else 9.dp, vertical = 0.dp),
                                        modifier = Modifier.height(btnHeight)
                                    ) {
                                        Text(
                                            text = "Đặt",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = PosColors.TextSecondary,
                                            maxLines = 1,
                                            softWrap = false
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

fun formatMoney(amount: Long): String {
    val negative = amount < 0
    val str = kotlin.math.abs(amount).toString()
    val builder = StringBuilder()
    var count = 0
    for (i in str.length - 1 downTo 0) {
        builder.append(str[i])
        count++
        if (count % 3 == 0 && i > 0) {
            builder.append(",")
        }
    }
    val formatted = builder.reverse().toString()
    return if (negative) "-$formatted đ" else "$formatted đ"
}
