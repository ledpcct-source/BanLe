package com.kitsoft.quanlysan.theme

import androidx.compose.ui.graphics.Color

// =============================================================================
// HỆ THỐNG MÃ MÀU TRUNG TÂM (SINGLE SOURCE OF TRUTH CHO TOÀN BỘ THIẾT KẾ)
// Tự động đồng bộ thời gian thực theo Cài đặt chung:
//   - ThemePreferences.currentPreset (NAVY, EMERALD, OCEAN, SUNSET, MIDNIGHT)
//   - ThemePreferences.isDarkMode (Chế độ Sáng / Tối)
// =============================================================================

data class PosThemePalette(
    val headerBg: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val primary: Color,
    val onPrimary: Color,
    val primarySolid: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val accent: Color,
    val onAccent: Color,
    val accentLight: Color,
    val onAccentContainer: Color,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

fun isEffectiveDarkTheme(
    preset: ThemePreset = ThemePreferences.currentPreset,
    darkMode: Boolean = ThemePreferences.isDarkMode
): Boolean = darkMode || preset == ThemePreset.MIDNIGHT

fun resolvePosThemePalette(
    preset: ThemePreset = ThemePreferences.currentPreset,
    dark: Boolean = isEffectiveDarkTheme(preset, ThemePreferences.isDarkMode)
): PosThemePalette {
    if (dark) {
        val darkBg = Color(0xFF0F1424)
        val darkSurface = Color(0xFF182036)
        val darkSurfaceVar = Color(0xFF232D48)
        val darkBorder = Color(0xFF2B3654)
        val darkTextPrimary = Color(0xFFF1F5F9)
        val darkTextSecondary = Color(0xFFCBD5E1)
        val darkTextMuted = Color(0xFF94A3B8)

        return when (preset) {
            ThemePreset.NAVY -> PosThemePalette(
                headerBg = Color(0xFF161C33),
                heroStart = Color(0xFF1C2442),
                heroEnd = Color(0xFF2C3863),
                primary = Color(0xFF8FA4E3),
                onPrimary = Color(0xFF11172B),
                primarySolid = Color(0xFF35487E),
                primaryContainer = Color(0xFF232E4D),
                onPrimaryContainer = Color(0xFFD3DDFB),
                accent = Color(0xFFE04848),
                onAccent = Color.White,
                accentLight = Color(0xFF3B1A23),
                onAccentContainer = Color(0xFFFECACA),
                background = darkBg,
                surface = darkSurface,
                surfaceVariant = darkSurfaceVar,
                border = darkBorder,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                textMuted = darkTextMuted
            )
            ThemePreset.EMERALD -> PosThemePalette(
                headerBg = Color(0xFF113B2D),
                heroStart = Color(0xFF144736),
                heroEnd = Color(0xFF1E6B52),
                primary = Color(0xFF55C29E),
                onPrimary = Color(0xFF0A261D),
                primarySolid = Color(0xFF1F8A68),
                primaryContainer = Color(0xFF193B30),
                onPrimaryContainer = Color(0xFFA7ECD4),
                accent = Color(0xFF149B8E),
                onAccent = Color.White,
                accentLight = Color(0xFF143837),
                onAccentContainer = Color(0xFF99F6E4),
                background = darkBg,
                surface = darkSurface,
                surfaceVariant = darkSurfaceVar,
                border = darkBorder,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                textMuted = darkTextMuted
            )
            ThemePreset.OCEAN -> PosThemePalette(
                headerBg = Color(0xFF17364F),
                heroStart = Color(0xFF1C4361),
                heroEnd = Color(0xFF2C6894),
                primary = Color(0xFF76B7E5),
                onPrimary = Color(0xFF0D2336),
                primarySolid = Color(0xFF2F72A3),
                primaryContainer = Color(0xFF1B354B),
                onPrimaryContainer = Color(0xFFC3E4FC),
                accent = Color(0xFF0EA5E9),
                onAccent = Color.White,
                accentLight = Color(0xFF14334A),
                onAccentContainer = Color(0xFFBAE6FD),
                background = darkBg,
                surface = darkSurface,
                surfaceVariant = darkSurfaceVar,
                border = darkBorder,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                textMuted = darkTextMuted
            )
            ThemePreset.SUNSET -> PosThemePalette(
                headerBg = Color(0xFF3E1F11),
                heroStart = Color(0xFF4F2715),
                heroEnd = Color(0xFF7D3E22),
                primary = Color(0xFFEBA07A),
                onPrimary = Color(0xFF2B1308),
                primarySolid = Color(0xFFB8592B),
                primaryContainer = Color(0xFF3D241A),
                onPrimaryContainer = Color(0xFFFBD7C4),
                accent = Color(0xFFE86835),
                onAccent = Color.White,
                accentLight = Color(0xFF402118),
                onAccentContainer = Color(0xFFFED7AA),
                background = darkBg,
                surface = darkSurface,
                surfaceVariant = darkSurfaceVar,
                border = darkBorder,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                textMuted = darkTextMuted
            )
            ThemePreset.MIDNIGHT -> PosThemePalette(
                headerBg = Color(0xFF141D30),
                heroStart = Color(0xFF18253D),
                heroEnd = Color(0xFF223B57),
                primary = Color(0xFF48AE8E),
                onPrimary = Color(0xFF0A241C),
                primarySolid = Color(0xFF267D62),
                primaryContainer = Color(0xFF1B3435),
                onPrimaryContainer = Color(0xFFA7ECD4),
                accent = Color(0xFF329677),
                onAccent = Color.White,
                accentLight = Color(0xFF173630),
                onAccentContainer = Color(0xFFA7F3D0),
                background = darkBg,
                surface = darkSurface,
                surfaceVariant = darkSurfaceVar,
                border = darkBorder,
                textPrimary = darkTextPrimary,
                textSecondary = darkTextSecondary,
                textMuted = darkTextMuted
            )
        }
    }

    val lightSurface = Color(0xFFFFFFFF)
    val lightSurfaceVar = Color(0xFFEEF1F6)
    val lightBorder = Color(0xFFE5E9F0)
    val lightTextPrimary = Color(0xFF182038)
    val lightTextSecondary = Color(0xFF475569)
    val lightTextMuted = Color(0xFF64748B)

    return when (preset) {
        ThemePreset.NAVY -> PosThemePalette(
            headerBg = Color(0xFF202744),
            heroStart = Color(0xFF202744),
            heroEnd = Color(0xFF2E3863),
            primary = Color(0xFF202744),
            onPrimary = Color.White,
            primarySolid = Color(0xFF202744),
            primaryContainer = Color(0xFFE8ECF6),
            onPrimaryContainer = Color(0xFF202744),
            accent = Color(0xFFCF2E2E),
            onAccent = Color.White,
            accentLight = Color(0xFFFDF2F2),
            onAccentContainer = Color(0xFF991B1B),
            background = Color(0xFFF5F7FA),
            surface = lightSurface,
            surfaceVariant = lightSurfaceVar,
            border = lightBorder,
            textPrimary = lightTextPrimary,
            textSecondary = lightTextSecondary,
            textMuted = lightTextMuted
        )
        ThemePreset.EMERALD -> PosThemePalette(
            headerBg = Color(0xFF155D45),
            heroStart = Color(0xFF155D45),
            heroEnd = Color(0xFF238464),
            primary = Color(0xFF1F8A68),
            onPrimary = Color.White,
            primarySolid = Color(0xFF1F8A68),
            primaryContainer = Color(0xFFEAF6F1),
            onPrimaryContainer = Color(0xFF155D45),
            accent = Color(0xFF0F766E),
            onAccent = Color.White,
            accentLight = Color(0xFFE6F7F5),
            onAccentContainer = Color(0xFF115E59),
            background = Color(0xFFF4F8F6),
            surface = lightSurface,
            surfaceVariant = Color(0xFFEAF2EE),
            border = Color(0xFFDCE7E2),
            textPrimary = lightTextPrimary,
            textSecondary = lightTextSecondary,
            textMuted = lightTextMuted
        )
        ThemePreset.OCEAN -> PosThemePalette(
            headerBg = Color(0xFF265982),
            heroStart = Color(0xFF265982),
            heroEnd = Color(0xFF3E82B3),
            primary = Color(0xFF3678A8),
            onPrimary = Color.White,
            primarySolid = Color(0xFF3678A8),
            primaryContainer = Color(0xFFEBF4FA),
            onPrimaryContainer = Color(0xFF1F4E73),
            accent = Color(0xFF0284C7),
            onAccent = Color.White,
            accentLight = Color(0xFFEAF6FE),
            onAccentContainer = Color(0xFF075985),
            background = Color(0xFFF4F8FB),
            surface = lightSurface,
            surfaceVariant = Color(0xFFEAF1F7),
            border = Color(0xFFDCE6F0),
            textPrimary = lightTextPrimary,
            textSecondary = lightTextSecondary,
            textMuted = lightTextMuted
        )
        ThemePreset.SUNSET -> PosThemePalette(
            headerBg = Color(0xFF853F1F),
            heroStart = Color(0xFF853F1F),
            heroEnd = Color(0xFFC46435),
            primary = Color(0xFFC46435),
            onPrimary = Color.White,
            primarySolid = Color(0xFFC46435),
            primaryContainer = Color(0xFFFCF2EC),
            onPrimaryContainer = Color(0xFF7A3819),
            accent = Color(0xFFD9531E),
            onAccent = Color.White,
            accentLight = Color(0xFFFEF1EB),
            onAccentContainer = Color(0xFF9A3412),
            background = Color(0xFFFAF7F5),
            surface = lightSurface,
            surfaceVariant = Color(0xFFF5EDE8),
            border = Color(0xFFEADFD8),
            textPrimary = lightTextPrimary,
            textSecondary = lightTextSecondary,
            textMuted = lightTextMuted
        )
        ThemePreset.MIDNIGHT -> resolvePosThemePalette(ThemePreset.MIDNIGHT, dark = true)
    }
}

/**
 * Bảng mã màu dùng chung toàn hệ thống (`PosColors`):
 * Mọi thành phần giao diện truy xuất qua `PosColors` sẽ tự động đồng bộ 100% theo
 * Chủ đề màu sắc & Chế độ Sáng/Tối trong Cài đặt chung mà không bị cứng mã màu.
 */
object PosColors {
    private val active: PosThemePalette
        get() = resolvePosThemePalette()

    private val isDark: Boolean
        get() = isEffectiveDarkTheme()

    // --- Token Chủ đạo & Hành động theo Cài đặt chung ---
    val HeaderBg: Color get() = active.headerBg
    val HeroGradient: List<Color> get() = listOf(active.heroStart, active.heroEnd)

    val Primary: Color get() = active.primarySolid
    val PrimaryText: Color get() = active.primary
    val PrimarySoft: Color get() = active.primaryContainer

    val Accent: Color get() = active.accent
    val AccentLight: Color get() = active.accentLight

    // Alias tương thích toàn bộ màn hình: tự động đổi theo Chủ đề người dùng chọn
    val Navy: Color get() = Primary
    val Crimson: Color get() = Accent
    val CrimsonLight: Color get() = AccentLight

    val Blue: Color get() = PrimaryText
    val BlueLight: Color get() = PrimarySoft
    val BlueBg: Color get() = PrimarySoft

    // --- Token Ngữ nghĩa Nghiệp vụ (Trạng thái bàn / Tồn kho / Cảnh báo) ---
    val Emerald: Color get() = if (isDark) Color(0xFF34D399) else Color(0xFF1F8A68)
    val EmeraldDark: Color get() = if (isDark) Color(0xFF6EE7B7) else Color(0xFF176B50)
    val EmeraldLight: Color get() = if (isDark) Color(0xFF14352B) else Color(0xFFEAF6F1)
    val EmeraldBg: Color get() = EmeraldLight

    val Rose: Color get() = if (isDark) Color(0xFFF87171) else Color(0xFFCF2E2E)
    val RoseLight: Color get() = if (isDark) Color(0xFF3B1A22) else Color(0xFFFDF2F2)
    val RoseBg: Color get() = RoseLight

    val Amber: Color get() = if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    val AmberLight: Color get() = if (isDark) Color(0xFF3A2A14) else Color(0xFFFEF7EC)
    val AmberBg: Color get() = AmberLight

    val Orange: Color get() = Amber
    val OrangeLight: Color get() = AmberLight

    val Teal: Color get() = if (isDark) Color(0xFF2DD4BF) else Color(0xFF287D78)
    val TealLight: Color get() = if (isDark) Color(0xFF133635) else Color(0xFFEEF8F7)

    val Violet: Color get() = if (isDark) Color(0xFFA78BFA) else Color(0xFF5A549E)
    val VioletLight: Color get() = if (isDark) Color(0xFF292347) else Color(0xFFF3F2FA)

    val Sky: Color get() = PrimaryText
    val SkyLight: Color get() = PrimarySoft

    val Indigo: Color get() = PrimaryText
    val IndigoLight: Color get() = PrimarySoft

    val Slate: Color get() = if (isDark) Color(0xFF94A3B8) else Color(0xFF64748B)

    // --- Token Nền, Đường viền & Chữ đồng bộ Sáng / Tối ---
    val Border: Color get() = active.border
    val TextPrimary: Color get() = active.textPrimary
    val TextSecondary: Color get() = active.textSecondary
    val TextMuted: Color get() = active.textMuted
}

// Hằng màu nền tảng cho các preset (giữ tương thích)
val NavyDeep = Color(0xFF171D34)
val NavyPrimary = Color(0xFF202744)
val NavySecondary = Color(0xFF2E3863)
val NavyAccent = Color(0xFFCF2E2E)
val NavyLight = Color(0xFF8FA4E3)
val NavyContainer = Color(0xFFE8ECF6)
val NavySoft = Color(0xFFF1F4FA)
val NavyBackground = Color(0xFFF5F7FA)

val EmeraldPrimary = Color(0xFF1F8A68)
val EmeraldLight = Color(0xFF55C29E)
val EmeraldDark = Color(0xFF176B50)
val EmeraldContainer = Color(0xFFEAF6F1)
val EmeraldOnContainer = Color(0xFF155D45)

val OceanPrimary = Color(0xFF3678A8)
val OceanLight = Color(0xFF76B7E5)
val OceanDark = Color(0xFF265982)
val OceanContainer = Color(0xFFEBF4FA)

val SunsetPrimary = Color(0xFFC46435)
val SunsetLight = Color(0xFFEBA07A)
val SunsetDark = Color(0xFF853F1F)
val SunsetContainer = Color(0xFFFCF2EC)

val NeonGreen = Color(0xFF48AE8E)
val NeonCyan = Color(0xFF4BA6BD)
val NeonAmber = Color(0xFFDDA14B)

val Slate900 = Color(0xFF16202E)
val Slate800 = Color(0xFF202C3D)
val Slate700 = Color(0xFF2F3E53)
val Slate600 = Color(0xFF4A5A70)
val Slate500 = Color(0xFF6B7B91)
val Slate400 = Color(0xFF96A4B8)
val Slate200 = Color(0xFFE5EAF1)
val Slate100 = Color(0xFFF1F4F8)
val Slate50 = Color(0xFFF7F9FC)

val StatusTrongBg = Color(0xFFF7F9FC)
val StatusTrongBorder = Color(0xFFE2E8F0)
val StatusTrongText = Color(0xFF5A697D)

val StatusDangChoiBg = Color(0xFFEFF8F4)
val StatusDangChoiBorder = Color(0xFF8CCAB5)
val StatusDangChoiText = Color(0xFF24735B)

val StatusDatTruocBg = Color(0xFFFCF6E9)
val StatusDatTruocBorder = Color(0xFFE3BE82)
val StatusDatTruocText = Color(0xFF8C6223)
