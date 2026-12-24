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
        simpleMode && isCompact -> 100.dp
        simpleMode && windowInfo.isPhone -> 106.dp
        simpleMode -> 102.dp
        isCompact -> 124.dp
        windowInfo.isPhone -> 136.dp
        else -> 130.dp
    }
    return base + nameExtra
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

    val borderColor = when {
        isDragging -> MaterialTheme.colorScheme.primary
        isReorderMode -> PosColors.Blue.copy(alpha = 0.65f)
        isDangThue || isDatTruoc -> statusColor.copy(alpha = 0.52f)
        ThemePreferences.effectiveTableColorScheme == com.kitsoft.quanlysan.theme.TableStatusColorScheme.VIVID -> statusColor.copy(alpha = 0.42f)
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    val borderWidth = when {
        isDragging -> 2.dp
        isReorderMode -> 1.5.dp
        isDangThue || isDatTruoc -> 1.2.dp
        else -> 1.dp
    }

    val avatarGradient = when {
        san.isMangVe == 1 -> listOf(PosColors.Amber, PosColors.Amber)
        isDangThue || isDatTruoc -> listOf(statusColor, statusColor)
        ThemePreferences.effectiveTableColorScheme == com.kitsoft.quanlysan.theme.TableStatusColorScheme.VIVID -> listOf(statusColor, statusColor)
        else -> listOf(PosColors.Blue, PosColors.Blue)
    }

    val statusLabel = when {
        isDangThue && san.daChotTinhTien == 1 -> "CHỜ THU TIỀN"
        isDangThue && AppConfig.isShopMode -> "ĐANG LÊN ĐƠN"
        isDangThue -> if (isBanMode) "ĐANG PHỤC VỤ" else "ĐANG CHƠI"
        isDatTruoc -> "ĐẶT TRƯỚC"
        else -> "TRỐNG"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .height(cardHeight),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(borderWidth, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDragging) 3.dp else 0.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isNarrowCard = isCompact || maxWidth < 215.dp
        val customGuestText = san.meaningfulGuestNote()
        val cornerBadgeText = when {
            isDangThue -> {
                val start = san.tgBatDau.trim()
                val shortElapsed = compactElapsedText(san.thoiGianDaChoi)
                val timePart = when {
                    !simpleMode && maxWidth >= 235.dp && start.isNotEmpty() && shortElapsed.isNotEmpty() -> "$start • $shortElapsed"
                    !simpleMode && maxWidth >= 205.dp && start.isNotEmpty() && shortElapsed.isNotEmpty() -> "$start•$shortElapsed"
                    isBanTinhGio -> shortElapsed.ifBlank { start }.ifBlank { "Đang mở" }
                    else -> shortElapsed.ifBlank { start }.ifBlank { "Đang mở" }
                }
                "⏱ $timePart"
            }
            isDatTruoc -> "📅 ${san.tgBatDau.ifBlank { "Đặt" }}"
            else -> "Trống"
        }
        val handleBodyClick: () -> Unit = {
            when {
                onCardClick != null -> onCardClick(san)
                isDangThue && com.kitsoft.quanlysan.config.OperatingMode.cheDo == com.kitsoft.quanlysan.config.CheDoVanHanh.CHUYEN_NGHIEP -> onOrderClick(san)
                isDangThue -> onThanhToanClick(san)
                else -> onMoSanClick(san)
            }
        }
        Column(modifier = Modifier.fillMaxSize()) {
            // Dải màu nhận diện trạng thái mỏng nhẹ trên đỉnh thẻ
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .background(
                        when {
                            isReorderMode -> PosColors.Blue.copy(alpha = 0.72f)
                            isDangThue && san.daChotTinhTien == 1 -> PosColors.Orange.copy(alpha = 0.72f)
                            isDangThue -> PosColors.Emerald.copy(alpha = 0.72f)
                            isDatTruoc -> PosColors.Amber.copy(alpha = 0.72f)
                            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)
                        }
                    )
            )

            // Vùng Đầu + Thân thẻ bấm được trực tiếp (Chế độ chuyên nghiệp: click vào bàn là vào thẳng Gọi món)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (!isReorderMode) {
                            Modifier.combinedClickable(
                                onClick = handleBodyClick,
                                onLongClick = if (onEditSanClick != null) ({ onEditSanClick(san) }) else null
                            )
                        } else Modifier
                    )
            ) {
            // Phần Đầu Thẻ: Avatar số bàn + TÊN BÀN TO RÕ + Thời gian / Trạng thái ở góc trên phải
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (simpleMode || isNarrowCard) 8.dp else 10.dp,
                        vertical = if (simpleMode) 5.dp else if (isNarrowCard) 5.dp else 6.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (simpleMode || isNarrowCard) 6.dp else 8.dp)
            ) {
                if (!simpleMode || !isNarrowCard) {
                    EntityAvatar(
                        name = san.tenBan,
                        seed = san.idBan,
                        size = if (simpleMode) 26.dp else if (isNarrowCard) 28.dp else 32.dp,
                        emoji = if (san.isMangVe == 1) "🥡" else null,
                        gradient = avatarGradient,
                        shapeRadius = 9.dp
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isReorderMode) {
                            StatusPill(text = "#$positionNumber", color = PosColors.Blue, filled = true, fontSize = 9.5f)
                        }
                        EntityNameText(
                            text = san.tenBan,
                            compact = simpleMode || isNarrowCard,
                            maxLines = 1,
                            color = when {
                                isDangThue && san.daChotTinhTien == 1 -> PosColors.Orange
                                isDangThue -> PosColors.EmeraldDark
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    if (!simpleMode) {
                        val subMeta = when {
                            isDangThue && customGuestText != null -> "👤 $customGuestText"
                            san.isMangVe == 1 -> "Mang đi • ${san.tenKvuc.ifBlank { san.loaiSan.tenHienThi }}"
                            else -> san.tenKvuc.ifBlank { san.loaiSan.tenHienThi }
                        }
                        Text(
                            text = subMeta,
                            fontSize = 10.5.sp,
                            color = if (isDangThue && customGuestText != null) PosColors.TextSecondary else PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                StatusPill(
                    text = cornerBadgeText,
                    color = statusColor,
                    filled = isDangThue || isDatTruoc,
                    fontSize = if (simpleMode || isNarrowCard) 9.5f else 10.5f
                )
            }

            // Phần Thân Thẻ gọn 1 dòng thông tin trọng tâm (số món + tạm tính hoặc đơn giá giờ)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (simpleMode || isCompact) 8.dp else 10.dp)
                    .padding(bottom = 4.dp),
                verticalArrangement = Arrangement.Center
            ) {
                if (simpleMode) {
                    when {
                        isDangThue -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (san.soLuongMon > 0) {
                                        if (AppConfig.isShopMode) "${san.soLuongMon} SP" else "${san.soLuongMon} món"
                                    } else {
                                        "Đang mở"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = PosColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = formatMoney(san.tongTienTamTinh),
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (san.daChotTinhTien == 1) PosColors.Orange else PosColors.EmeraldDark,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        isDatTruoc -> {
                            Text(
                                text = "👤 ${customGuestText ?: "Khách đặt trước"}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFB45309),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        isBanTinhGio && effDonGiaGio > 0L -> {
                            Text(
                                text = "${formatMoney(effDonGiaGio)}/h",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                        else -> Unit
                    }
                } else if (isDangThue) {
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
                            val itemUnit = if (AppConfig.isShopMode) "SP" else "món"
                            val itemBadgeText = when {
                                san.daChotTinhTien == 1 && san.soLuongMon > 0 -> "Chờ thu • ${san.soLuongMon} $itemUnit"
                                san.daChotTinhTien == 1 -> "Chờ thu tiền"
                                san.soLuongMon > 0 -> "${san.soLuongMon} $itemUnit"
                                AppConfig.isShopMode -> "Chưa chọn"
                                else -> "Chưa gọi"
                            }
                            StatusPill(
                                text = itemBadgeText,
                                color = when {
                                    san.daChotTinhTien == 1 -> PosColors.Orange
                                    san.soLuongMon > 0 -> PosColors.Blue
                                    else -> PosColors.Slate
                                },
                                fontSize = 10.5f
                            )
                            if (san.daTamThu > 0L) {
                                Text(
                                    text = "Cọc ${formatMoney(san.daTamThu)}",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = PosColors.Orange,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = formatMoney(san.tongTienTamTinh),
                            fontSize = if (isNarrowCard) 14.sp else 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (san.daChotTinhTien == 1) PosColors.Orange else PosColors.EmeraldDark,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                } else if (isDatTruoc) {
                    Text(
                        text = "👤 ${customGuestText ?: "Khách đặt trước"}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF92400E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val emptyHint = when {
                            isHourlyDefault && defaultMon != null -> "⏱ ${defaultMon.tenFood}"
                            san.monMacDinh.isNotBlank() -> "🥤 ${san.monMacDinh}"
                            san.soCho > 1 && !isBanTinhGio && san.isMangVe != 1 -> "🪑 ${san.soCho} chỗ"
                            else -> ""
                        }
                        if (emptyHint.isNotEmpty()) {
                            Text(
                                text = emptyHint,
                                fontSize = 11.5.sp,
                                color = if (isHourlyDefault) PosColors.EmeraldDark else PosColors.TextMuted,
                                fontWeight = if (isHourlyDefault) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        } else {
                            Spacer(Modifier.width(1.dp))
                        }
                        if (isBanTinhGio && effDonGiaGio > 0L) {
                            Text(
                                text = "${formatMoney(effDonGiaGio)}/h",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f), thickness = 0.7.dp)

            // Phần Chân Thẻ gọn nhẹ
            val btnHeight = when {
                simpleMode -> 28.dp
                isCompact -> 30.dp
                windowInfo.isPhone -> 34.dp
                else -> 32.dp
            }

            val flatBtnElevation = ButtonDefaults.buttonElevation(
                defaultElevation = 0.dp,
                pressedElevation = 0.dp,
                focusedElevation = 0.dp,
                hoveredElevation = 0.dp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(bottomStart = 14.dp, bottomEnd = 14.dp))
                    .background(if (isDangThue) PosColors.EmeraldBg.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface)
                    .padding(horizontal = if (isNarrowCard) 6.dp else 8.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.spacedBy(if (isNarrowCard) 4.dp else 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val btnTextSize = if (isNarrowCard) 11.sp else 12.sp
                val btnPad = if (isNarrowCard) PaddingValues(horizontal = 4.dp, vertical = 2.dp) else PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                if (isReorderMode) {
                    Button(
                        onClick = { onEditSanClick?.invoke(san) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PosColors.Blue.copy(alpha = 0.14f),
                            contentColor = PosColors.Blue
                        ),
                        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.35f)),
                        elevation = flatBtnElevation,
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f).height(btnHeight)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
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
                } else if (isDangThue) {
                    Button(
                        onClick = { onOrderClick(san) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PosColors.Blue.copy(alpha = 0.13f),
                            contentColor = PosColors.Blue
                        ),
                        border = BorderStroke(1.dp, PosColors.Blue.copy(alpha = 0.30f)),
                        elevation = flatBtnElevation,
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f).height(btnHeight)
                    ) {
                        Text(
                            text = when {
                                isNarrowCard -> if (AppConfig.isShopMode) "+ Hàng" else "+ Món"
                                AppConfig.isShopMode -> "+ Chọn hàng"
                                !isBanTinhGio -> "+ Gọi món"
                                else -> "+ Nước/DV"
                            },
                            fontSize = btnTextSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = { onThanhToanClick(san) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (san.daChotTinhTien == 1) PosColors.Emerald else PosColors.Orange,
                            contentColor = Color.White
                        ),
                        elevation = flatBtnElevation,
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f).height(btnHeight)
                    ) {
                        Text(
                            text = if (isNarrowCard) {
                                if (san.daChotTinhTien == 1) "Thu" else "Tính tiền"
                            } else {
                                if (san.daChotTinhTien == 1) "💵 Thu tiền" else "🧾 Tính tiền"
                            },
                            fontSize = btnTextSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (isDatTruoc) {
                    Button(
                        onClick = { onMoSanClick(san) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PosColors.Emerald.copy(alpha = 0.15f),
                            contentColor = PosColors.EmeraldDark
                        ),
                        border = BorderStroke(1.dp, PosColors.Emerald.copy(alpha = 0.38f)),
                        elevation = flatBtnElevation,
                        contentPadding = btnPad,
                        modifier = Modifier.fillMaxWidth().height(btnHeight)
                    ) {
                        Text(
                            text = "Nhận ${ThemePreferences.tenDonViThuong}",
                            fontSize = btnTextSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Button(
                        onClick = { onMoSanClick(san) },
                        shape = RoundedCornerShape(9.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.primary
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)),
                        elevation = flatBtnElevation,
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f).height(btnHeight)
                    ) {
                        Text(
                            text = "Mở ${ThemePreferences.tenDonViThuong}",
                            fontSize = btnTextSize,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (san.isMangVe != 1 && com.kitsoft.quanlysan.config.OperatingMode.datTruoc) {
                        OutlinedButton(
                            onClick = { onDatSanClick(san) },
                            shape = RoundedCornerShape(9.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            contentPadding = PaddingValues(horizontal = if (isNarrowCard) 7.dp else 9.dp, vertical = 2.dp),
                            modifier = Modifier.height(btnHeight)
                        ) {
                            Text(
                                text = "Đặt",
                                fontSize = if (isNarrowCard) 11.sp else 11.5.sp,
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
