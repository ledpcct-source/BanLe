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

/** Trả về màu nền Header từ bảng màu trung tâm theo chủ đề đang chọn */
fun headerGradientColors(
    preset: ThemePreset = ThemePreferences.currentPreset,
    dark: Boolean = ThemePreferences.isDarkMode
): List<Color> {
    val palette = resolvePosThemePalette(preset, isEffectiveDarkTheme(preset, dark))
    return listOf(palette.headerBg, palette.heroEnd)
}

fun headerGradientBrush(): Brush = SolidColor(PosColors.HeaderBg)

@Composable
fun AppTheme(
    darkTheme: Boolean = isEffectiveDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = resolvePosThemePalette(ThemePreferences.currentPreset, darkTheme)

    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.accentLight,
            onSecondaryContainer = palette.onAccentContainer,
            tertiary = PosColors.Emerald,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.border,
            error = PosColors.Rose
        )
    } else {
        lightColorScheme(
            primary = palette.primary,
            onPrimary = palette.onPrimary,
            primaryContainer = palette.primaryContainer,
            onPrimaryContainer = palette.onPrimaryContainer,
            secondary = palette.accent,
            onSecondary = palette.onAccent,
            secondaryContainer = palette.accentLight,
            onSecondaryContainer = palette.onAccentContainer,
            tertiary = PosColors.Emerald,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceVariant,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            outlineVariant = palette.border,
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
