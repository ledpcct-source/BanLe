package com.kitsoft.quanlysan.ui.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.PosColors

/**
 * Quy chuẩn chiều ngang thống nhất cho mọi hộp thoại (Dialog) trên Desktop / Tablet.
 * Luôn áp dụng `Modifier.widthIn(max = size.desktopMaxWidth).fillMaxWidth(size.widthFraction)`
 * (cap kích thước tối đa TRƯỚC khi fill) để tránh lỗi hộp thoại tràn toàn màn hình trên Desktop.
 */
enum class PosDialogSize(
    val desktopMaxWidth: Dp,
    val widthFraction: Float = 0.94f
) {
    /** Cảnh báo, xác nhận, thông báo khóa thao tác, đổi giá nhanh (440dp) */
    COMPACT(desktopMaxWidth = 440.dp, widthFraction = 0.92f),
    /** Form nhập liệu chính: Thêm món, Thêm bàn, Thu tiền, Nhập/Xuất kho, Sao lưu (560dp) */
    STANDARD(desktopMaxWidth = 560.dp, widthFraction = 0.94f),
    /** Bảng dữ liệu, xem log, danh sách nhiều cột, thiết lập chuyên sâu (780dp) */
    WIDE(desktopMaxWidth = 780.dp, widthFraction = 0.95f),
    /** Màn hình chọn chế độ vận hành / wizard lớn (960dp) */
    EXTRA_WIDE(desktopMaxWidth = 960.dp, widthFraction = 0.96f)
}

/**
 * Modifier chuẩn hóa khung Dialog cho Desktop & Di động (AGENTS.md Rule 3).
 * Luôn đặt `.widthIn(max = ...)` TRƯỚC `.fillMaxWidth(...)` để Compose không bỏ qua giới hạn tối đa.
 */
@Composable
fun Modifier.posDialogFrame(
    size: PosDialogSize = PosDialogSize.STANDARD,
    maxHeightFraction: Float = 0.95f,
    minHeight: Dp = 220.dp
): Modifier {
    val windowInfo = LocalWindowSizeInfo.current
    val maxDialogHeight = (windowInfo.heightDp * maxHeightFraction).coerceAtLeast(minHeight)
    return this
        .systemBarsPadding()
        .imePadding()
        .widthIn(max = size.desktopMaxWidth)
        .fillMaxWidth(size.widthFraction)
        .heightIn(max = maxDialogHeight)
        .padding(vertical = 12.dp)
}

/**
 * Interface bắt sự kiện dùng chung cho mọi hộp thoại chuẩn `PosStandardDialog`.
 * Nơi gọi chỉ cần truyền implementation của `PosDialogListener` để xử lý nút chính / nút phụ / đóng.
 */
interface PosDialogListener {
    /** Gọi khi người dùng bấm nút hành động chính (Xác nhận / Mở ngay / Lưu...) */
    fun onConfirm() {}

    /** Gọi khi người dùng bấm Đóng / Hủy / nút × / chạm ra ngoài / nhấn ESC */
    fun onDismiss() {}

    /** Gọi khi người dùng bấm nút phụ thứ ba (nếu có) */
    fun onSecondaryAction() {}
}

/**
 * Hộp thoại chuẩn thống nhất toàn ứng dụng `BanLe`:
 *  - Đồng bộ kích thước theo 4 bậc `PosDialogSize` (không còn cái quá hẹp, cái tràn toàn màn hình)
 *  - Hỗ trợ `PosDialogListener` interface để bắt toàn bộ sự kiện tập trung
 *  - Icon squircle đồng trục ngay hàng tiêu đề, hỗ trợ kéo vuốt như điện thoại (`smartphoneVerticalScroll`)
 *  - Nút bấm 1 dòng (`maxLines = 1, softWrap = false`) và đồng bộ mã màu chủ đề động (`PosColors` / `MaterialTheme`)
 */
@Composable
fun PosStandardDialog(
    title: String,
    listener: PosDialogListener,
    size: PosDialogSize = PosDialogSize.COMPACT,
    subtitle: String? = null,
    icon: ImageVector? = null,
    emoji: String? = null,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    confirmText: String? = null,
    confirmIcon: ImageVector? = null,
    confirmEnabled: Boolean = true,
    dismissText: String = "Đóng",
    secondaryText: String? = null,
    showCloseButton: Boolean = true,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    isBusy: Boolean = false,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val bodyScroll = rememberScrollState()
    val hasFooter = !dismissText.isBlank() || !confirmText.isNullOrBlank() || !secondaryText.isNullOrBlank()

    Dialog(
        onDismissRequest = { if (!isBusy) listener.onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = dismissOnBackPress && !isBusy,
            dismissOnClickOutside = dismissOnClickOutside && !isBusy
        )
    ) {
        AppTheme {
            Card(
                modifier = Modifier.posDialogFrame(size = size),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Dải nhấn mảnh trên cùng nhận diện mức độ thông báo / hành động
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.5.dp)
                            .background(accentColor)
                    )

                    // Phần Đầu hộp thoại: Icon squircle + Tiêu đề & phụ đề + nút ×
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (icon != null || !emoji.isNullOrBlank()) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(accentColor.copy(alpha = 0.13f))
                                    .border(1.dp, accentColor.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (icon != null) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = accentColor,
                                        modifier = Modifier.size(21.dp)
                                    )
                                } else {
                                    Text(emoji.orEmpty(), fontSize = 19.sp)
                                }
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = title,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!subtitle.isNullOrBlank()) {
                                Text(
                                    text = subtitle,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = PosColors.TextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (showCloseButton) {
                            IconButton(
                                onClick = { if (!isBusy) listener.onDismiss() },
                                enabled = !isBusy,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Đóng",
                                    tint = PosColors.TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    )

                    // Nội dung chính (hỗ trợ kéo vuốt mượt trên Desktop & di động)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .then(if (scrollable) Modifier.smartphoneVerticalScroll(bodyScroll) else Modifier)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        content = content
                    )

                    // Chân hộp thoại chuẩn hóa các nút hành động
                    if (hasFooter) {
                        HorizontalDivider(
                            thickness = 0.8.dp,
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.30f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dismissText.isNotBlank()) {
                                OutlinedButton(
                                    onClick = { if (!isBusy) listener.onDismiss() },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(11.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier
                                        .weight(if (!confirmText.isNullOrBlank()) 1f else 1f)
                                        .height(42.dp)
                                ) {
                                    Text(
                                        text = dismissText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (!secondaryText.isNullOrBlank()) {
                                OutlinedButton(
                                    onClick = { if (!isBusy) listener.onSecondaryAction() },
                                    enabled = !isBusy,
                                    shape = RoundedCornerShape(11.dp),
                                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier.weight(1f).height(42.dp)
                                ) {
                                    Text(
                                        text = secondaryText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = accentColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (!confirmText.isNullOrBlank()) {
                                Button(
                                    onClick = { if (!isBusy && confirmEnabled) listener.onConfirm() },
                                    enabled = !isBusy && confirmEnabled,
                                    shape = RoundedCornerShape(11.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accentColor,
                                        contentColor = Color.White
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier
                                        .weight(if (dismissText.isNotBlank()) 1.25f else 1f)
                                        .height(42.dp)
                                ) {
                                    if (isBusy) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            color = Color.White,
                                            strokeWidth = 2.dp
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    } else if (confirmIcon != null) {
                                        Icon(
                                            imageVector = confirmIcon,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = confirmText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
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

/**
 * Hộp thoại thông báo / cảnh báo / xác nhận nhanh gọn dùng chung `PosDialogListener`.
 */
@Composable
fun PosAlertDialog(
    title: String,
    message: String,
    listener: PosDialogListener,
    subtitle: String? = null,
    icon: ImageVector? = null,
    emoji: String? = null,
    accentColor: Color = PosColors.Orange,
    highlights: List<String> = emptyList(),
    note: String? = null,
    noteColor: Color = PosColors.Rose,
    confirmText: String? = "Đồng ý",
    confirmIcon: ImageVector? = null,
    confirmEnabled: Boolean = true,
    dismissText: String = "Đóng",
    size: PosDialogSize = PosDialogSize.COMPACT,
    isBusy: Boolean = false
) {
    PosStandardDialog(
        title = title,
        subtitle = subtitle,
        icon = icon,
        emoji = emoji,
        accentColor = accentColor,
        size = size,
        listener = listener,
        confirmText = confirmText,
        confirmIcon = confirmIcon,
        confirmEnabled = confirmEnabled,
        dismissText = dismissText,
        isBusy = isBusy
    ) {
        Text(
            text = message,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (highlights.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(11.dp),
                color = accentColor.copy(alpha = 0.08f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.22f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    highlights.forEach { bullet ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                            Text(
                                text = bullet,
                                fontSize = 12.5.sp,
                                lineHeight = 18.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        if (!note.isNullOrBlank()) {
            Text(
                text = note,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = noteColor
            )
        }
    }
}
