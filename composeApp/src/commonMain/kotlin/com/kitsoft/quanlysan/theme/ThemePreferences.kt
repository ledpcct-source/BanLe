package com.kitsoft.quanlysan.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.CheDoVanHanh
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.utils.KitStorage

enum class ThemePreset(val displayName: String, val primaryColorHex: Long, val accentColorHex: Long) {
    NAVY("Vinschool Navy & Đỏ Đô (Mặc định)", 0xFF202744, 0xFFCF2E2E),
    EMERALD("Xanh Ngọc Emerald", 0xFF1F8A68, 0xFF0F766E),
    OCEAN("Xanh Sky Dịu", 0xFF3678A8, 0xFF0284C7),
    SUNSET("Cam Đất Ấm", 0xFFC46435, 0xFFD9531E),
    MIDNIGHT("Đêm Dịu Mắt (Dark)", 0xFF267D62, 0xFF329677)
}

enum class GridColumnCount(val count: Int, val label: String) {
    ONE(1, "1 Cột (Màn hình hẹp/dọc)"),
    TWO(2, "2 Cột (Tiêu chuẩn Mobile)"),
    THREE(3, "3 Cột (Tablet / POS)"),
    FOUR(4, "4 Cột (Màn hình rộng Desktop)")
}

/**
 * Bố cục sắp xếp bàn / sân theo hàng ngang hoặc lưới cột giống sơ đồ quán
 */
enum class TableLayoutMode(
    val label: String,
    val shortLabel: String,
    val isHorizontalRows: Boolean,
    val rowCount: Int,
    val description: String
) {
    ROW_1("1 Hàng", "1 Hàng", true, 1, "Xếp bàn thành 1 hàng ngang liên tiếp"),
    ROW_2("2 Hàng", "2 Hàng", true, 2, "Chia bàn thành 2 hàng ngang giống sơ đồ quán"),
    ROW_3("3 Hàng", "3 Hàng", true, 3, "Chia bàn thành 3 hàng ngang tối ưu màn hình rộng"),
    GRID_COLUMN("Lưới cột", "Lưới cột", false, 0, "Xếp lưới / danh sách cuộn dọc theo số cột đã chọn"),
    FREEFORM_MAP("Sơ đồ tự do", "Sơ đồ tự do", false, 0, "Mặt bằng 2D kéo thả tự do kèm cây xanh, hàng rào, lối đi")
}

/**
 * Quy ước bảng màu trạng thái bàn / sân (áp dụng đồng bộ cho cả Sơ đồ tự do và Danh sách / Lưới)
 */
enum class TableStatusColorScheme(
    val label: String,
    val shortLabel: String,
    val description: String
) {
    CLASSIC("Mặc định POS", "Mặc định", "Trống xám • Có khách xanh lá • Chờ thu cam • Đặt trước vàng"),
    VIVID("Trực quan (Quán)", "Trực quan", "Trống xanh lá • Có khách đỏ • Đặt trước cam • Chờ thu tím")
}

/**
 * Tùy chọn cỡ chữ toàn hệ thống áp dụng cho tất cả textview / văn bản ở mọi màn hình
 */
enum class AppFontSize(val label: String, val scale: Float, val description: String) {
    NHO("Nhỏ (-15%)", 0.85f, "Hiển thị nhiều thông tin, phù hợp màn hình nhỏ"),
    VUA("Vừa (Chuẩn)", 1.0f, "Kích cỡ chuẩn mặc định tối ưu cho thiết bị"),
    LON("Lớn (+15%)", 1.15f, "Chữ to rõ ràng, dễ nhìn cho quầy POS"),
    RAT_LON("Rất lớn (+30%)", 1.30f, "Phóng to tối đa giúp nhìn rõ từ xa")
}

/**
 * Chế độ hiển thị bố cục theo thiết bị (Tự động nhận biết hoặc ép cố định)
 */
enum class DisplayMode(val label: String, val icon: String, val description: String) {
    TU_DONG("Tự động", "✨", "Tự nhận biết điện thoại / máy tính bảng / máy tính theo kích thước màn hình"),
    DIEN_THOAI("Điện thoại", "📱", "Thanh menu dưới, lưới 2 cột, form trượt từ dưới lên"),
    MAY_TINH_BANG("Máy tính bảng", "📟", "Thanh menu dọc bên trái, lưới 3 cột"),
    MAY_TINH("Máy tính", "🖥️", "Menu trái mở rộng, chia nhiều cột, hộp thoại 2 cột")
}

/**
 * Kích thước hiển thị tên đối tượng (Tên bàn, Tên món, Tên vật liệu, Tên khách) - Quy tắc 1
 */
enum class EntityNameSize(val label: String, val deltaSp: Float, val description: String) {
    VUA("Vừa", 0f, "17sp trên điện thoại • 18sp trên máy tính (tiêu chuẩn)"),
    LON("Lớn", 2f, "19sp trên điện thoại • 20sp trên máy tính"),
    RAT_LON("Rất lớn", 4f, "21sp trên điện thoại • 22sp trên máy tính"),
    QUAY_POS("Quầy POS", 7f, "24sp trên điện thoại • 25sp trên máy tính - nhìn rõ từ xa")
}

object ThemePreferences {
    private const val KEY_APP_FONT_SIZE = "KEY_APP_FONT_SIZE"
    private const val KEY_THEME_PRESET = "KEY_THEME_PRESET"
    private const val KEY_DARK_MODE = "KEY_DARK_MODE"
    private const val KEY_GRID_COLUMNS = "KEY_GRID_COLUMNS"
    private const val KEY_TABLE_LAYOUT_MODE = "KEY_TABLE_LAYOUT_MODE"
    private const val KEY_TEN_DON_VI = "KEY_TEN_DON_VI"
    private const val KEY_TEN_DON_VI_THUONG = "KEY_TEN_DON_VI_THUONG"
    private const val KEY_DISPLAY_MODE = "KEY_DISPLAY_MODE"
    private const val KEY_ENTITY_NAME_SIZE = "KEY_ENTITY_NAME_SIZE"
    private const val KEY_NAVY_MIGRATED = "KEY_THEME_VINSCHOOL_A_MIGRATED_V1"
    private const val KEY_HIDDEN_MENU_TABS = "KEY_HIDDEN_MENU_TABS_V1"
    private const val KEY_HIDDEN_MENU_TABS_BY_MODE = "KEY_HIDDEN_MENU_TABS_BY_MODE_V2"
    private const val KEY_HIDDEN_BOTTOM_TABS_BY_MODE = "KEY_HIDDEN_BOTTOM_TABS_BY_MODE_V2"
    private const val KEY_CUSTOM_MENU_LABELS = "KEY_CUSTOM_MENU_LABELS_V1"
    private const val KEY_SIMPLE_TABLE_CARD_MODE = "KEY_SIMPLE_TABLE_CARD_MODE_V1"
    private const val KEY_ENABLE_VOICE_ORDER_INPUT = "KEY_ENABLE_VOICE_ORDER_INPUT_V1"
    private const val KEY_ENABLE_BARCODE_ORDER_INPUT = "KEY_ENABLE_BARCODE_ORDER_INPUT_V1"
    private const val KEY_TABLE_COLOR_SCHEME = "KEY_TABLE_COLOR_SCHEME_V1"
    private const val KEY_USER_LAYOUT_PREFIX = "KEY_USER_LAYOUT_MODE_V1_"
    private const val KEY_USER_GRID_PREFIX = "KEY_USER_GRID_COLS_V1_"
    private const val KEY_USER_COLOR_PREFIX = "KEY_USER_COLOR_SCHEME_V1_"

    var isDarkMode by mutableStateOf(false)
    var currentPreset by mutableStateOf(ThemePreset.NAVY)
    var displayMode by mutableStateOf(DisplayMode.TU_DONG)
    var entityNameSize by mutableStateOf(EntityNameSize.VUA)
    var gridColumns by mutableStateOf(GridColumnCount.TWO)
    var tableLayoutMode by mutableStateOf(TableLayoutMode.GRID_COLUMN)
    var tableColorScheme by mutableStateOf(TableStatusColorScheme.CLASSIC)
    private var activeUserPrefKey by mutableStateOf("default")
    private var userLayoutModeOverride by mutableStateOf<TableLayoutMode?>(null)
    private var userGridColumnsOverride by mutableStateOf<GridColumnCount?>(null)
    private var userColorSchemeOverride by mutableStateOf<TableStatusColorScheme?>(null)
    var simpleTableCardMode by mutableStateOf(false)
    var enableVoiceOrderInput by mutableStateOf(true)
    var enableBarcodeOrderInput by mutableStateOf(false)
    var tenDonVi by mutableStateOf("Sân")
    var tenDonViThuong by mutableStateOf("sân")
    var showFlashOverlay by mutableStateOf(true)

    /** Tập mã tab ẩn khỏi Menu điều hướng lưu riêng theo từng Chế độ vận hành (CheDoVanHanh.code -> Set<TabCode>) */
    var hiddenMenuTabsByMode by mutableStateOf<Map<String, Set<String>>>(emptyMap())
        private set

    /** Tập mã tab ẩn khỏi Thanh đáy Điện thoại (BottomBar) lưu riêng theo từng Chế độ vận hành (CheDoVanHanh.code -> Set<TabCode>) */
    var hiddenBottomBarTabsByMode by mutableStateOf<Map<String, Set<String>>>(emptyMap())
        private set

    /** Tập mã tab (DashboardTab.name) đang ẩn khỏi Menu ở chế độ hiện tại */
    val hiddenMenuTabs: Set<String>
        get() = getHiddenMenuTabs(OperatingMode.cheDo)

    /** Tập mã tab (DashboardTab.name) đang ẩn khỏi BottomBar Điện thoại ở chế độ hiện tại */
    val hiddenBottomBarTabs: Set<String>
        get() = getHiddenBottomBarTabs(OperatingMode.cheDo)

    /** Nhãn menu tùy chỉnh do người dùng tự đặt (DashboardTab.name -> Nhãn hiển thị) */
    var customMenuLabels by mutableStateOf<Map<String, String>>(emptyMap())
        private set

    // Cỡ chữ toàn hệ thống (lưu bền vững vào bộ nhớ máy, tự động áp dụng khi khởi động / đăng nhập lại)
    private var _appFontSize by mutableStateOf(AppFontSize.VUA)
    var appFontSize: AppFontSize
        get() = _appFontSize
        set(value) {
            _appFontSize = value
            KitStorage.putString(KEY_APP_FONT_SIZE, value.name)
        }
    val fontScale: Float get() = appFontSize.scale

    // Liên kết trực tiếp tới cấu hình chung AppConfig
    var serverBaseUrl: String
        get() = AppConfig.baseUrl
        set(value) { AppConfig.baseUrl = value }

    fun saveThemeAndFont(preset: ThemePreset, darkMode: Boolean, fontSize: AppFontSize) {
        currentPreset = preset
        isDarkMode = darkMode
        appFontSize = fontSize
        KitStorage.putString(KEY_THEME_PRESET, preset.name)
        KitStorage.putBoolean(KEY_DARK_MODE, darkMode)
        KitStorage.putString(KEY_APP_FONT_SIZE, fontSize.name)
    }

    private fun sanitizeUserKey(rawUsername: String): String {
        val clean = rawUsername.trim().lowercase()
        if (clean.isEmpty()) return "default"
        return buildString {
            for (ch in clean) {
                if (ch.isLetterOrDigit() || ch == '_' || ch == '-') append(ch) else append('_')
            }
        }.take(48).ifEmpty { "default" }
    }

    /** Nạp tùy chọn bố cục & bảng màu bàn riêng của từng tài khoản nhân viên. */
    fun loadUserLayoutPreferences(username: String) {
        val key = sanitizeUserKey(username)
        activeUserPrefKey = key
        val savedMode = KitStorage.getString(KEY_USER_LAYOUT_PREFIX + key, "")
        userLayoutModeOverride = runCatching {
            if (savedMode.isNotBlank()) TableLayoutMode.valueOf(savedMode) else null
        }.getOrNull()
        val savedCols = KitStorage.getString(KEY_USER_GRID_PREFIX + key, "")
        userGridColumnsOverride = runCatching {
            if (savedCols.isNotBlank()) GridColumnCount.valueOf(savedCols) else null
        }.getOrNull()
        val savedColor = KitStorage.getString(KEY_USER_COLOR_PREFIX + key, "")
        userColorSchemeOverride = runCatching {
            if (savedColor.isNotBlank()) TableStatusColorScheme.valueOf(savedColor) else null
        }.getOrNull()
    }

    /**
     * Bố cục bàn hiệu lực của user đang đăng nhập:
     * - Ưu tiên lựa chọn cá nhân user đã lưu
     * - Nếu chưa chọn: trên điện thoại mặc định kiểu danh sách/lưới (`GRID_COLUMN`), trên máy tính dùng mặc định chung.
     */
    fun effectiveTableLayoutMode(isPhone: Boolean): TableLayoutMode {
        return userLayoutModeOverride ?: if (isPhone) TableLayoutMode.GRID_COLUMN else tableLayoutMode
    }

    fun effectiveGridColumns(isPhone: Boolean): GridColumnCount {
        return userGridColumnsOverride ?: if (isPhone) GridColumnCount.ONE else gridColumns
    }

    val effectiveTableColorScheme: TableStatusColorScheme
        get() = userColorSchemeOverride ?: tableColorScheme

    fun saveLayoutAndUnit(columns: GridColumnCount, unitTitle: String, unitLower: String) {
        gridColumns = columns
        userGridColumnsOverride = columns
        tenDonVi = unitTitle
        tenDonViThuong = unitLower
        KitStorage.putString(KEY_GRID_COLUMNS, columns.name)
        KitStorage.putString(KEY_USER_GRID_PREFIX + activeUserPrefKey, columns.name)
        KitStorage.putString(KEY_TEN_DON_VI, unitTitle)
        KitStorage.putString(KEY_TEN_DON_VI_THUONG, unitLower)
    }

    fun saveUserGridColumns(columns: GridColumnCount) {
        userGridColumnsOverride = columns
        KitStorage.putString(KEY_USER_GRID_PREFIX + activeUserPrefKey, columns.name)
        if (activeUserPrefKey == "default" || activeUserPrefKey == "admin") {
            gridColumns = columns
            KitStorage.putString(KEY_GRID_COLUMNS, columns.name)
        }
    }

    fun saveTableLayoutMode(mode: TableLayoutMode) {
        userLayoutModeOverride = mode
        KitStorage.putString(KEY_USER_LAYOUT_PREFIX + activeUserPrefKey, mode.name)
        if (activeUserPrefKey == "default" || activeUserPrefKey == "admin") {
            tableLayoutMode = mode
            KitStorage.putString(KEY_TABLE_LAYOUT_MODE, mode.name)
        }
    }

    fun saveTableColorScheme(scheme: TableStatusColorScheme) {
        userColorSchemeOverride = scheme
        KitStorage.putString(KEY_USER_COLOR_PREFIX + activeUserPrefKey, scheme.name)
        if (activeUserPrefKey == "default" || activeUserPrefKey == "admin") {
            tableColorScheme = scheme
            KitStorage.putString(KEY_TABLE_COLOR_SCHEME, scheme.name)
        }
    }

    /** Màu chủ đạo của trạng thái bàn theo bảng màu cá nhân đang chọn. */
    fun tableStatusColor(isDangThue: Boolean, daChotTinhTien: Int, isDatTruoc: Boolean): androidx.compose.ui.graphics.Color {
        return when (effectiveTableColorScheme) {
            TableStatusColorScheme.VIVID -> when {
                isDangThue && daChotTinhTien == 1 -> androidx.compose.ui.graphics.Color(0xFF7C3AED) // Tím: chờ thu
                isDangThue -> androidx.compose.ui.graphics.Color(0xFFDC2626)                        // Đỏ: có khách
                isDatTruoc -> androidx.compose.ui.graphics.Color(0xFFEA580C)                        // Cam: đặt trước
                else -> androidx.compose.ui.graphics.Color(0xFF16A34A)                              // Xanh lá: bàn trống
            }
            TableStatusColorScheme.CLASSIC -> when {
                isDangThue && daChotTinhTien == 1 -> PosColors.Orange
                isDangThue -> PosColors.Emerald
                isDatTruoc -> PosColors.Amber
                else -> PosColors.Slate
            }
        }
    }

    fun saveSimpleTableCardMode(enabled: Boolean) {
        simpleTableCardMode = enabled
        KitStorage.putBoolean(KEY_SIMPLE_TABLE_CARD_MODE, enabled)
    }

    fun saveVoiceOrderInput(enabled: Boolean) {
        enableVoiceOrderInput = enabled
        KitStorage.putBoolean(KEY_ENABLE_VOICE_ORDER_INPUT, enabled)
    }

    fun saveBarcodeOrderInput(enabled: Boolean) {
        enableBarcodeOrderInput = enabled
        KitStorage.putBoolean(KEY_ENABLE_BARCODE_ORDER_INPUT, enabled)
    }

    fun saveDisplayOptions(mode: DisplayMode, nameSize: EntityNameSize) {
        displayMode = mode
        entityNameSize = nameSize
        KitStorage.putString(KEY_DISPLAY_MODE, mode.name)
        KitStorage.putString(KEY_ENTITY_NAME_SIZE, nameSize.name)
    }

    fun defaultHiddenBottomBarTabs(mode: CheDoVanHanh): Set<String> = when (mode) {
        CheDoVanHanh.BAN_HANG_DON -> setOf("CHI_PHI", "NHAN_SU", "KHO_VAT_LIEU", "DAT_TRUOC", "CAI_DAT")
        CheDoVanHanh.CHI_BAN_HANG -> setOf("CHI_PHI", "NHAN_SU", "KHO_VAT_LIEU", "DAT_TRUOC", "CAI_DAT")
        CheDoVanHanh.DON_GIAN -> setOf("CHI_PHI", "DAT_TRUOC", "CAI_DAT")
        CheDoVanHanh.CHUYEN_NGHIEP -> setOf("CAI_DAT")
    }

    fun defaultHiddenMenuTabs(mode: CheDoVanHanh): Set<String> = when (mode) {
        CheDoVanHanh.BAN_HANG_DON -> setOf("KHO_VAT_LIEU", "DAT_TRUOC")
        CheDoVanHanh.CHI_BAN_HANG -> setOf("KHO_VAT_LIEU", "DAT_TRUOC")
        CheDoVanHanh.DON_GIAN -> setOf("DAT_TRUOC")
        CheDoVanHanh.CHUYEN_NGHIEP -> emptySet()
    }

    fun getHiddenMenuTabs(mode: CheDoVanHanh = OperatingMode.cheDo): Set<String> {
        return hiddenMenuTabsByMode[mode.code] ?: defaultHiddenMenuTabs(mode)
    }

    fun getHiddenBottomBarTabs(mode: CheDoVanHanh = OperatingMode.cheDo): Set<String> {
        return hiddenBottomBarTabsByMode[mode.code] ?: defaultHiddenBottomBarTabs(mode)
    }

    /** Kiểm tra 1 menu tab có được bật hiển thị hay không (riêng SAN_BAI & CAI_DAT luôn hiển thị trong Menu để không bị khóa cấu hình) */
    fun isMenuTabVisible(tabCode: String, mode: CheDoVanHanh = OperatingMode.cheDo): Boolean {
        val code = tabCode.trim().uppercase()
        if (code == "CAI_DAT" || code == "SAN_BAI") return true
        return code !in getHiddenMenuTabs(mode)
    }

    fun setMenuTabVisible(tabCode: String, visible: Boolean, mode: CheDoVanHanh = OperatingMode.cheDo) {
        val code = tabCode.trim().uppercase()
        if (code.isEmpty() || code == "CAI_DAT" || code == "SAN_BAI") return
        val currentSet = getHiddenMenuTabs(mode)
        val nextSet = if (visible) currentSet - code else currentSet + code
        val updatedMap = hiddenMenuTabsByMode.toMutableMap().apply {
            put(mode.code, nextSet)
        }
        hiddenMenuTabsByMode = updatedMap
        persistHiddenTabsByMode(KEY_HIDDEN_MENU_TABS_BY_MODE, updatedMap)
        // Nếu tắt hẳn khỏi Menu thì cũng tự ẩn trên BottomBar của chế độ đó để đồng bộ
        if (!visible && isBottomBarTabVisible(code, mode)) {
            setBottomBarTabVisible(code, false, mode)
        }
    }

    /** Kiểm tra 1 tab có được ghim hiển thị trên Thanh đáy Điện thoại (BottomBar) theo chế độ hay không */
    fun isBottomBarTabVisible(tabCode: String, mode: CheDoVanHanh = OperatingMode.cheDo): Boolean {
        val code = tabCode.trim().uppercase()
        if (code == "SAN_BAI") return true
        return code !in getHiddenBottomBarTabs(mode)
    }

    fun setBottomBarTabVisible(tabCode: String, visible: Boolean, mode: CheDoVanHanh = OperatingMode.cheDo) {
        val code = tabCode.trim().uppercase()
        if (code.isEmpty() || code == "SAN_BAI") return
        val currentSet = getHiddenBottomBarTabs(mode)
        val nextSet = if (visible) currentSet - code else currentSet + code
        val updatedMap = hiddenBottomBarTabsByMode.toMutableMap().apply {
            put(mode.code, nextSet)
        }
        hiddenBottomBarTabsByMode = updatedMap
        persistHiddenTabsByMode(KEY_HIDDEN_BOTTOM_TABS_BY_MODE, updatedMap)
        // Nếu bật hiển thị trên BottomBar thì đảm bảo phân hệ đó cũng được bật trong Menu của chế độ đó
        if (visible && code != "CAI_DAT" && !isMenuTabVisible(code, mode)) {
            setMenuTabVisible(code, true, mode)
        }
    }

    fun getCustomMenuLabel(tabCode: String): String? {
        val code = tabCode.trim().uppercase()
        return customMenuLabels[code]?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun setCustomMenuLabel(tabCode: String, label: String) {
        val code = tabCode.trim().uppercase()
        if (code.isEmpty()) return
        val clean = label.trim().replace("\r", "").replace("\n", " ")
        val updated = customMenuLabels.toMutableMap()
        if (clean.isEmpty()) {
            updated.remove(code)
        } else {
            updated[code] = clean
        }
        customMenuLabels = updated.toMap()
        persistCustomMenuLabels(customMenuLabels)
    }

    fun saveAllCustomMenuLabels(labels: Map<String, String>) {
        val cleaned = buildMap {
            labels.forEach { (rawCode, rawVal) ->
                val code = rawCode.trim().uppercase()
                val clean = rawVal.trim().replace("\r", "").replace("\n", " ")
                if (code.isNotEmpty() && clean.isNotEmpty()) {
                    put(code, clean)
                }
            }
        }
        customMenuLabels = cleaned
        persistCustomMenuLabels(cleaned)
    }

    fun resetModeNavigationCustomizations(mode: CheDoVanHanh) {
        val nextMenu = hiddenMenuTabsByMode.toMutableMap().apply { remove(mode.code) }
        val nextBottom = hiddenBottomBarTabsByMode.toMutableMap().apply { remove(mode.code) }
        hiddenMenuTabsByMode = nextMenu
        hiddenBottomBarTabsByMode = nextBottom
        persistHiddenTabsByMode(KEY_HIDDEN_MENU_TABS_BY_MODE, nextMenu)
        persistHiddenTabsByMode(KEY_HIDDEN_BOTTOM_TABS_BY_MODE, nextBottom)
    }

    fun resetMenuCustomizations() {
        hiddenMenuTabsByMode = emptyMap()
        hiddenBottomBarTabsByMode = emptyMap()
        customMenuLabels = emptyMap()
        KitStorage.putString(KEY_HIDDEN_MENU_TABS, "")
        KitStorage.putString(KEY_HIDDEN_MENU_TABS_BY_MODE, "")
        KitStorage.putString(KEY_HIDDEN_BOTTOM_TABS_BY_MODE, "")
        KitStorage.putString(KEY_CUSTOM_MENU_LABELS, "")
    }

    private fun persistHiddenTabsByMode(storageKey: String, map: Map<String, Set<String>>) {
        val encoded = map.entries
            .sortedBy { it.key }
            .joinToString("\n") { (modeCode, tabs) ->
                "$modeCode:${tabs.sorted().joinToString(",")}"
            }
        KitStorage.putString(storageKey, encoded)
    }

    private fun decodeHiddenTabsByMode(raw: String, alwaysVisible: Set<String>): Map<String, Set<String>> {
        if (raw.isBlank()) return emptyMap()
        return buildMap {
            raw.lines().forEach { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val modeCode = line.substring(0, idx).trim().uppercase()
                    if (CheDoVanHanh.entries.any { it.code == modeCode }) {
                        val tabsPart = line.substring(idx + 1).trim()
                        val tabSet = if (tabsPart.isEmpty()) {
                            emptySet()
                        } else {
                            tabsPart.split(",")
                                .map { it.trim().uppercase() }
                                .filter { it.isNotEmpty() && it !in alwaysVisible }
                                .toSet()
                        }
                        put(modeCode, tabSet)
                    }
                }
            }
        }
    }

    private fun persistCustomMenuLabels(map: Map<String, String>) {
        val encoded = map.entries
            .sortedBy { it.key }
            .joinToString("\n") { "${it.key}=${it.value}" }
        KitStorage.putString(KEY_CUSTOM_MENU_LABELS, encoded)
    }

    private fun decodeCustomMenuLabels(raw: String): Map<String, String> {
        if (raw.isBlank()) return emptyMap()
        return buildMap {
            raw.lines().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    val code = line.substring(0, idx).trim().uppercase()
                    val label = line.substring(idx + 1).trim()
                    if (code.isNotEmpty() && label.isNotEmpty()) {
                        put(code, label)
                    }
                }
            }
        }
    }

    fun loadFromStorage() {
        val savedSize = KitStorage.getString(KEY_APP_FONT_SIZE, "")
        if (savedSize.isNotBlank()) {
            try {
                _appFontSize = AppFontSize.valueOf(savedSize)
            } catch (_: Exception) {}
        }

        val savedPreset = KitStorage.getString(KEY_THEME_PRESET, "")
        if (savedPreset.isNotBlank()) {
            try {
                currentPreset = ThemePreset.valueOf(savedPreset)
            } catch (_: Exception) {}
        }
        // Chuyển toàn bộ sang theme Navy POS mặc định - chỉ chạy 1 lần
        if (!KitStorage.getBoolean(KEY_NAVY_MIGRATED, false)) {
            currentPreset = ThemePreset.NAVY
            KitStorage.putString(KEY_THEME_PRESET, ThemePreset.NAVY.name)
            KitStorage.putBoolean(KEY_NAVY_MIGRATED, true)
        }

        val savedMode = KitStorage.getString(KEY_DISPLAY_MODE, "")
        if (savedMode.isNotBlank()) {
            try {
                displayMode = DisplayMode.valueOf(savedMode)
            } catch (_: Exception) {}
        }
        val savedNameSize = KitStorage.getString(KEY_ENTITY_NAME_SIZE, "")
        if (savedNameSize.isNotBlank()) {
            try {
                entityNameSize = EntityNameSize.valueOf(savedNameSize)
            } catch (_: Exception) {}
        }

        isDarkMode = KitStorage.getBoolean(KEY_DARK_MODE, false)

        val savedGrid = KitStorage.getString(KEY_GRID_COLUMNS, "")
        if (savedGrid.isNotBlank()) {
            try {
                gridColumns = GridColumnCount.valueOf(savedGrid)
            } catch (_: Exception) {}
        }

        val savedTableMode = KitStorage.getString(KEY_TABLE_LAYOUT_MODE, "")
        if (savedTableMode.isNotBlank()) {
            try {
                tableLayoutMode = TableLayoutMode.valueOf(savedTableMode)
            } catch (_: Exception) {}
        }

        val savedColorScheme = KitStorage.getString(KEY_TABLE_COLOR_SCHEME, "")
        if (savedColorScheme.isNotBlank()) {
            try {
                tableColorScheme = TableStatusColorScheme.valueOf(savedColorScheme)
            } catch (_: Exception) {}
        }

        val savedUnit = KitStorage.getString(KEY_TEN_DON_VI, "")
        if (savedUnit.isNotBlank()) {
            tenDonVi = savedUnit
        }
        val savedUnitLower = KitStorage.getString(KEY_TEN_DON_VI_THUONG, "")
        if (savedUnitLower.isNotBlank()) {
            tenDonViThuong = savedUnitLower
        }

        val savedMenuByMode = KitStorage.getString(KEY_HIDDEN_MENU_TABS_BY_MODE, "")
        val decodedMenuByMode = decodeHiddenTabsByMode(savedMenuByMode, setOf("SAN_BAI", "CAI_DAT")).toMutableMap()
        val legacyHiddenMenus = KitStorage.getString(KEY_HIDDEN_MENU_TABS, "")
        if (decodedMenuByMode.isEmpty() && legacyHiddenMenus.isNotBlank()) {
            val legacySet = legacyHiddenMenus
                .split(",")
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() && it != "CAI_DAT" && it != "SAN_BAI" }
                .toSet()
            if (legacySet.isNotEmpty()) {
                CheDoVanHanh.entries.forEach { m ->
                    decodedMenuByMode[m.code] = (defaultHiddenMenuTabs(m) + legacySet)
                }
            }
        }
        hiddenMenuTabsByMode = decodedMenuByMode.toMap()

        val savedBottomByMode = KitStorage.getString(KEY_HIDDEN_BOTTOM_TABS_BY_MODE, "")
        hiddenBottomBarTabsByMode = decodeHiddenTabsByMode(savedBottomByMode, setOf("SAN_BAI"))

        val savedCustomLabels = KitStorage.getString(KEY_CUSTOM_MENU_LABELS, "")
        customMenuLabels = decodeCustomMenuLabels(savedCustomLabels)

        simpleTableCardMode = KitStorage.getBoolean(KEY_SIMPLE_TABLE_CARD_MODE, false)
        enableVoiceOrderInput = KitStorage.getBoolean(KEY_ENABLE_VOICE_ORDER_INPUT, true)
        enableBarcodeOrderInput = KitStorage.getBoolean(KEY_ENABLE_BARCODE_ORDER_INPUT, false)
    }

    init {
        loadFromStorage()
    }
}
