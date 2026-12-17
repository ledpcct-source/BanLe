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
    val nameExtra = (ThemePreferences.entityNameSize.deltaSp * if (simpleMode) 0.9f else 1.4f).dp
    val base = when {
        simpleMode && isCompact -> 110.dp
        simpleMode && windowInfo.isPhone -> 116.dp
        simpleMode -> 114.dp
        isCompact -> 196.dp
        windowInfo.isPhone -> 222.dp
        else -> 216.dp
    }
    return base + nameExtra
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CourtCard(
    san: SanModel,
    onMoSanClick: (SanModel) -> Unit,
    onDatSanClick: (SanModel) -> Unit,
    onOrderClick: (SanModel) -> Unit,
    onThanhToanClick: (SanModel) -> Unit,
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

    val borderColor = when {
        isDragging -> MaterialTheme.colorScheme.primary
        isReorderMode -> PosColors.Blue.copy(alpha = 0.65f)
        isDangThue && san.daChotTinhTien == 1 -> PosColors.Orange.copy(alpha = 0.48f)
        isDangThue -> PosColors.Emerald.copy(alpha = 0.48f)
        isDatTruoc -> PosColors.Amber.copy(alpha = 0.48f)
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
        isDangThue && san.daChotTinhTien == 1 -> listOf(PosColors.Orange, PosColors.Orange)
        isDangThue -> listOf(PosColors.Emerald, PosColors.Emerald)
        isDatTruoc -> listOf(PosColors.Amber, PosColors.Amber)
        else -> listOf(PosColors.Blue, PosColors.Blue)
    }

    val statusLabel = when {
        isDangThue && san.daChotTinhTien == 1 -> "CHỜ THU TIỀN"
        isDangThue && AppConfig.isShopMode -> "ĐANG LÊN ĐƠN"
        isDangThue -> if (isBanMode) "ĐANG PHỤC VỤ" else "ĐANG CHƠI"
        isDatTruoc -> "ĐẶT TRƯỚC"
        else -> "TRỐNG"
    }

    val statusColor = when {
        isDangThue && san.daChotTinhTien == 1 -> PosColors.Orange
        isDangThue -> PosColors.Emerald
        isDatTruoc -> PosColors.Amber
        else -> PosColors.Slate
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
        val effectiveStatusLabel = if (isNarrowCard) {
            when {
                isDangThue && san.daChotTinhTien == 1 -> "CHỜ THU"
                isDangThue -> "MỞ"
                isDatTruoc -> "ĐẶT"
                else -> "TRỐNG"
            }
        } else statusLabel
        Column(modifier = Modifier.fillMaxSize()) {
            // Dải màu nhận diện trạng thái mỏng nhẹ trên đỉnh thẻ
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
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

            // Phần Đầu Thẻ: Avatar số bàn + TÊN BÀN TO RÕ (Quy tắc 1) + Nhãn trạng thái (Nhấn giữ trên màn hình bán hàng để mở nhanh Sửa bàn cho Quản lý)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!isReorderMode && onEditSanClick != null) {
                            Modifier.combinedClickable(
                                onClick = {
                                    if (isDangThue) onThanhToanClick(san) else onMoSanClick(san)
                                },
                                onLongClick = { onEditSanClick(san) }
                            )
                        } else Modifier
                    )
                    .padding(
                        horizontal = if (simpleMode || isNarrowCard) 8.dp else 12.dp,
                        vertical = if (simpleMode) 6.dp else if (isNarrowCard) 6.dp else 9.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (simpleMode || isNarrowCard) 6.dp else 9.dp)
            ) {
                if (!simpleMode || !isNarrowCard) {
                    EntityAvatar(
                        name = san.tenBan,
                        seed = san.idBan,
                        size = if (simpleMode) 28.dp else if (isNarrowCard) 30.dp else 42.dp,
                        emoji = if (san.isMangVe == 1) "🥡" else null,
                        gradient = avatarGradient,
                        shapeRadius = if (simpleMode || isNarrowCard) 8.dp else 11.dp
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
                        // QUY TẮC 1: Tên Bàn / Tên Sân hiển thị to, đậm, rõ nét nhất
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
                        Text(
                            text = buildString {
                                if (san.isMangVe == 1) append("Mang đi • ")
                                append(san.tenKvuc.ifBlank { san.loaiSan.tenHienThi })
                            },
                            style = PosText.caption,
                            color = PosColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                StatusPill(
                    text = effectiveStatusLabel,
                    color = statusColor,
                    filled = isDangThue || isDatTruoc,
                    fontSize = if (simpleMode || isNarrowCard) 9f else 10.5f
                )
            }

            // Phần Thân Thẻ (weight 1f cố định giúp mọi trạng thái có chiều cao thẻ bằng hệt nhau)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = if (simpleMode || isCompact) 8.dp else 12.dp)
                    .padding(bottom = if (simpleMode) 4.dp else if (isCompact) 6.dp else 8.dp),
                verticalArrangement = if (!simpleMode && isDangThue) Arrangement.SpaceBetween else Arrangement.Center
            ) {
                if (simpleMode) {
                    // CHẾ ĐỘ BÀN ĐƠN GIẢN: Gọn tối đa, ẩn "Sẵn sàng..." & "Sức chứa" để hiển thị nhiều bàn hơn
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
                                        san.thoiGianDaChoi.ifBlank { "Đang mở" }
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
                                text = "📅 ${san.tgBatDau} • ${san.khachDangThue}",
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
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (san.daChotTinhTien == 1) PosColors.AmberBg.copy(alpha = 0.55f) else PosColors.EmeraldBg.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = if (isCompact) 4.dp else 5.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "👤 ${san.khachDangThue.ifBlank { "Khách tại bàn" }}${if (san.sdtKhach.isNotBlank()) " • ${san.sdtKhach}" else ""}",
                                fontSize = if (isCompact) 12.sp else 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "⏱️ Vào ${san.tgBatDau} • ${san.thoiGianDaChoi}",
                                fontSize = if (isCompact) 10.5.sp else 11.sp,
                                color = PosColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusPill(
                                text = if (san.soLuongMon > 0) {
                                    if (AppConfig.isShopMode) "🛍️ ${san.soLuongMon} SP" else "🥤 ${san.soLuongMon} món"
                                } else {
                                    if (AppConfig.isShopMode) "Chưa chọn hàng" else "Chưa gọi món"
                                },
                                color = if (san.soLuongMon > 0) PosColors.Blue else PosColors.Slate
                            )
                            Text(
                                text = formatMoney(san.tongTienTamTinh),
                                style = PosText.moneyValue,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (san.daChotTinhTien == 1) PosColors.Orange else PosColors.EmeraldDark,
                                maxLines = 1
                            )
                        }
                        if (san.daTamThu > 0L) {
                            val conLai = (san.tongTienTamTinh - san.daTamThu).coerceAtLeast(0L)
                            Text(
                                text = "💵 Tạm thu: ${formatMoney(san.daTamThu)} • Còn: ${formatMoney(conLai)}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = PosColors.Orange,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else if (isDatTruoc) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = PosColors.AmberBg.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "👤 ${san.khachDangThue}${if (san.sdtKhach.isNotBlank()) " (${san.sdtKhach})" else ""}",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF92400E),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "📅 Giờ hẹn: ${san.tgBatDau}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(0xFFB45309),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (!isBanTinhGio) {
                                    Text(
                                        text = if (san.isMangVe == 1) "🥡 Sẵn sàng tạo đơn mang đi" else if (AppConfig.isShopMode) "🛍️ Sẵn sàng lên đơn mới" else "☕ Sẵn sàng phục vụ khách",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = PosColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                } else {
                                    Text(
                                        text = if (isHourlyDefault) "Giá giờ (theo ca):" else "Giá giờ:",
                                        fontSize = 12.sp,
                                        color = PosColors.TextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatMoney(effDonGiaGio)}/h",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            if (isHourlyDefault && defaultMon != null) {
                                Text(
                                    text = "⏱️ Theo món: ${defaultMon.tenFood}",
                                    fontSize = 11.sp,
                                    color = PosColors.EmeraldDark,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else if (san.monMacDinh.isNotBlank()) {
                                Text(
                                    text = "🥤 Mặc định: ${san.monMacDinh}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF7C3AED),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Text(
                                    text = if (san.soCho > 0 && !isBanTinhGio && san.isMangVe != 1) "🪑 Sức chứa: ${san.soCho} chỗ • Nhấn mở ngay" else "✨ Chưa có khách • Nhấn mở ngay",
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f), thickness = 0.8.dp)

            // Phần Chân Thẻ: Nút Thao tác cảm ứng rộng rãi trên Điện thoại, gọn sắc trên PC
            val btnHeight = when {
                simpleMode -> 32.dp
                isCompact -> 34.dp
                windowInfo.isPhone -> 40.dp
                else -> 36.dp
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
                    .padding(horizontal = if (isNarrowCard) 6.dp else 10.dp, vertical = if (isNarrowCard) 5.dp else 8.dp),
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
