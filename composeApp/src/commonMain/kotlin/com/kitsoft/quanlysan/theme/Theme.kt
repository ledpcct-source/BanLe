package com.kitsoft.quanlysan.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

private val PosTypography = Typography(
    titleLarge = TextStyle(fontSize = 19.5.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 14.sp),
    bodySmall = TextStyle(fontSize = 12.sp),
    labelLarge = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium)
)

/** Màu nền phẳng dịu nhẹ theo chủ đề (giữ hàm tương thích nhưng trả màu đồng nhất không còn dải gradient đậm) */
fun headerGradientColors(preset: ThemePreset = ThemePreferences.currentPreset, dark: Boolean = ThemePreferences.isDarkMode): List<Color> {
    val flatColor = if (dark || preset == ThemePreset.MIDNIGHT) Slate800
    else when (preset) {
        ThemePreset.NAVY -> NavyPrimary
        ThemePreset.EMERALD -> EmeraldPrimary
        ThemePreset.OCEAN -> OceanPrimary
        ThemePreset.SUNSET -> SunsetPrimary
        ThemePreset.MIDNIGHT -> Slate800
    }
    return listOf(flatColor, flatColor)
}

fun headerGradientBrush(): Brush = SolidColor(headerGradientColors().first())

@Composable
fun AppTheme(
    darkTheme: Boolean = ThemePreferences.isDarkMode || (ThemePreferences.currentPreset == ThemePreset.MIDNIGHT),
    content: @Composable () -> Unit
) {
    val primary = when (ThemePreferences.currentPreset) {
        ThemePreset.NAVY -> if (darkTheme) NavyLight else NavyPrimary
        ThemePreset.EMERALD -> if (darkTheme) EmeraldLight else EmeraldPrimary
        ThemePreset.OCEAN -> if (darkTheme) OceanLight else OceanPrimary
        ThemePreset.SUNSET -> if (darkTheme) SunsetLight else SunsetPrimary
        ThemePreset.MIDNIGHT -> NeonGreen
    }

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = Slate900,
            primaryContainer = Slate700,
            onPrimaryContainer = primary,
            secondary = NavyAccent,
            background = Slate900,
            onBackground = Color(0xFFF1F5F9),
            surface = Slate800,
            onSurface = Color(0xFFE9EFF6),
            surfaceVariant = Slate700,
            onSurfaceVariant = Slate400,
            outline = Slate600,
            outlineVariant = Slate700,
            error = PosColors.Rose
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = when (ThemePreferences.currentPreset) {
                ThemePreset.NAVY -> NavyContainer
                ThemePreset.EMERALD -> EmeraldContainer
                ThemePreset.OCEAN -> OceanContainer
                ThemePreset.SUNSET -> SunsetContainer
                ThemePreset.MIDNIGHT -> Slate100
            },
            onPrimaryContainer = when (ThemePreferences.currentPreset) {
                ThemePreset.NAVY -> NavyDeep
                ThemePreset.EMERALD -> EmeraldOnContainer
                ThemePreset.OCEAN -> OceanDark
                ThemePreset.SUNSET -> SunsetDark
                ThemePreset.MIDNIGHT -> Slate700
            },
            secondary = NavyAccent,
            onSecondary = Color.White,
            background = if (ThemePreferences.currentPreset == ThemePreset.NAVY) NavyBackground else Slate50,
            onBackground = PosColors.TextPrimary,
            surface = Color.White,
            onSurface = PosColors.TextPrimary,
            surfaceVariant = Slate100,
            onSurfaceVariant = PosColors.TextSecondary,
            outline = Slate200,
            outlineVariant = Slate200,
            error = PosColors.Rose
        )
    }

    val currentDensity = LocalDensity.current
    val customDensity = remember(currentDensity, ThemePreferences.fontScale) {
        Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale * ThemePreferences.fontScale
        )
    }

    CompositionLocalProvider(LocalDensity provides customDensity) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PosTypography,
            content = content
        )
    }
}
