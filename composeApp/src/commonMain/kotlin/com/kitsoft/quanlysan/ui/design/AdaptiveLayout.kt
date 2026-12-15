package com.kitsoft.quanlysan.ui.design

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import com.kitsoft.quanlysan.getPlatform
import com.kitsoft.quanlysan.theme.DisplayMode
import com.kitsoft.quanlysan.theme.ThemePreferences

/**
 * Phân loại kích thước màn hình chuẩn Material 3 (đồng bộ AdaptiveLayout.kt của QuanlyhocsinhMobile):
 * - COMPACT (< 600.dp): Điện thoại
 * - MEDIUM (600..839.dp): Máy tính bảng dọc / điện thoại gập mở
 * - EXPANDED (>= 840.dp): Máy tính bảng ngang / Máy tính
 */
enum class WindowWidthClass { COMPACT, MEDIUM, EXPANDED }

/** Hồ sơ thiết bị quyết định bố cục điều hướng & mật độ hiển thị */
enum class DeviceProfile { PHONE, TABLET, DESKTOP }

data class WindowSizeInfo(
    val widthDp: Dp,
    val heightDp: Dp,
    val widthClass: WindowWidthClass,
    val profile: DeviceProfile,
    val isDesktopPlatform: Boolean
) {
    val isPhone: Boolean get() = profile == DeviceProfile.PHONE
    val isTablet: Boolean get() = profile == DeviceProfile.TABLET
    val isDesktop: Boolean get() = profile == DeviceProfile.DESKTOP

    /** Màn hình lớn (máy tính bảng hoặc máy tính) */
    val isLarge: Boolean get() = profile != DeviceProfile.PHONE

    /** Màn hình phụ siêu hẹp của điện thoại gập (Galaxy Z Fold cover ~280–355dp, Flip hẹp) */
    val isFoldableCover: Boolean get() = widthDp < 360.dp

    /** Điện thoại cầm tay hẹp / dọc tiêu chuẩn (< 440dp) */
    val isNarrowPhone: Boolean get() = widthDp < 440.dp

    /** Màn hình nhỏ gọn cần ưu tiên bố cục 1 cột hoặc tab tách biệt (< 600dp) */
    val isCompactScreen: Boolean get() = isPhone || widthDp < 600.dp

    /** Điện thoại gập mở màn hình trong (Galaxy Z Fold / Pixel Fold ~600–839dp vuông vức) hoặc tablet dọc */
    val isFoldableUnfolded: Boolean get() = widthDp in 600.dp..839.dp && !isDesktopPlatform

    /** Đủ rộng để chia 2 khung song song thoải mái (gồm cả màn hình gập mở >= 640dp) */
    val canSplitTwoPanes: Boolean get() = !isPhone && widthDp >= 640.dp

    /** Số cột gợi ý cho lưới thẻ */
    val adaptiveGridColumns: Int
        get() = when {
            isFoldableCover -> 1
            profile == DeviceProfile.PHONE -> 2
            profile == DeviceProfile.TABLET -> if (widthDp >= 720.dp) 3 else 2
            else -> if (widthDp >= 1300.dp) 5 else 4
        }

    /** Chiều cao vùng chạm tối thiểu cho nút chính (Quy tắc R5) */
    val touchTarget: Dp get() = if (isPhone) 46.dp else if (isTablet) 44.dp else 38.dp
    val primaryButtonHeight: Dp get() = when {
        isFoldableCover -> 46.dp
        isPhone -> 48.dp
        else -> 44.dp
    }
    val screenPadding: Dp get() = when {
        isFoldableCover -> 8.dp
        isPhone -> 10.dp
        isFoldableUnfolded -> 12.dp
        else -> 16.dp
    }
}

val LocalWindowSizeInfo = compositionLocalOf {
    WindowSizeInfo(412.dp, 860.dp, WindowWidthClass.COMPACT, DeviceProfile.PHONE, false)
}

fun resolveDeviceProfile(width: Dp, isDesktopPlatform: Boolean, mode: DisplayMode): DeviceProfile = when (mode) {
    DisplayMode.DIEN_THOAI -> DeviceProfile.PHONE
    DisplayMode.MAY_TINH_BANG -> DeviceProfile.TABLET
    DisplayMode.MAY_TINH -> DeviceProfile.DESKTOP
    DisplayMode.TU_DONG -> when {
        width < 600.dp -> DeviceProfile.PHONE
        width < 840.dp -> DeviceProfile.TABLET
        isDesktopPlatform -> DeviceProfile.DESKTOP
        width >= 1100.dp -> DeviceProfile.DESKTOP
        else -> DeviceProfile.TABLET
    }
}

@Composable
fun ProvideWindowSizeInfo(content: @Composable () -> Unit) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val w = maxWidth
        val h = maxHeight
        val isDesktopPlatform = remember { runCatching { getPlatform().isDesktop }.getOrDefault(false) }
        val mode = ThemePreferences.displayMode
        val info = remember(w, h, mode, isDesktopPlatform) {
            val widthClass = when {
                w < 600.dp -> WindowWidthClass.COMPACT
                w < 840.dp -> WindowWidthClass.MEDIUM
                else -> WindowWidthClass.EXPANDED
            }
            WindowSizeInfo(w, h, widthClass, resolveDeviceProfile(w, isDesktopPlatform, mode), isDesktopPlatform)
        }
        CompositionLocalProvider(LocalWindowSizeInfo provides info) {
            content()
        }
    }
}

/**
 * Token chữ chuẩn (Quy tắc 1 - Tên đối tượng là trọng tâm).
 * Cỡ chữ tên tự cộng theo thiết bị (máy tính +1sp) và tùy chọn "Kích thước tên" trong Cài đặt.
 */
object PosText {
    private val deviceBonus: Float
        @Composable get() = if (LocalWindowSizeInfo.current.isDesktop) 1f else 0f

    private val nameDelta: Float
        @Composable get() = ThemePreferences.entityNameSize.deltaSp

    /** Tiêu đề tên đối tượng ở màn hình chi tiết (Tên bàn khi thanh toán, Tên món khi định lượng) */
    val entityHeader: TextStyle
        @Composable get() {
            val size = 20f + deviceBonus * 2 + nameDelta
            return TextStyle(
                fontSize = size.sp,
                lineHeight = (size + 6).sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
        }

    /** Tên bàn / tên món / tên vật liệu / tên khách trong thẻ & danh sách */
    val entityName: TextStyle
        @Composable get() {
            val size = 17f + deviceBonus + nameDelta
            return TextStyle(
                fontSize = size.sp,
                lineHeight = (size + 5).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

    /** Tên trong ô nhỏ (lưới chọn món nhiều cột) */
    val entityNameCompact: TextStyle
        @Composable get() {
            val size = 15f + deviceBonus + nameDelta * 0.6f
            return TextStyle(
                fontSize = size.sp,
                lineHeight = (size + 4).sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

    /** Thông tin phụ dưới tên: khu vực, ĐVT, giờ vào, nhóm (Quy tắc R4) */
    val entitySub: TextStyle
        @Composable get() = TextStyle(
            fontSize = (13f + deviceBonus * 0.5f).sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

    /** Tiền tổng lớn (Tổng thanh toán, Doanh thu) - Quy tắc R2 */
    val moneyLarge: TextStyle
        @Composable get() = TextStyle(
            fontSize = (24f + deviceBonus * 2).sp,
            fontWeight = FontWeight.ExtraBold
        )

    /** Giá món, tạm tính trên thẻ */
    val moneyValue: TextStyle
        @Composable get() = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold)

    /** Tiêu đề khối / section */
    val sectionTitle: TextStyle
        @Composable get() = TextStyle(
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )

    val caption: TextStyle
        @Composable get() = TextStyle(fontSize = (11.5f + deviceBonus * 0.5f).sp, fontWeight = FontWeight.Medium)
}
