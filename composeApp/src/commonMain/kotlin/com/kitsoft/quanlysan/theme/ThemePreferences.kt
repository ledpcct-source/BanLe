package com.kitsoft.quanlysan.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.utils.KitStorage

enum class ThemePreset(val displayName: String, val primaryColorHex: Long) {
    NAVY("Xanh Slate Dịu (Mặc định)", 0xFF426D9C),
    EMERALD("Xanh Mint Nhẹ", 0xFF2F8F72),
    OCEAN("Xanh Sky Dịu", 0xFF4388B8),
    SUNSET("Cam Đất Ấm", 0xFFD47844),
    MIDNIGHT("Đêm Dịu Mắt (Dark)", 0xFF48AE8E)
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
    GRID_COLUMN("Lưới cột", "Lưới cột", false, 0, "Xếp lưới cuộn dọc theo số cột đã chọn")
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
    VUA("Vừa", 0f, "17sp trên điện thoại • 18sp trên máy tính (chuẩn QuanlyhocsinhMobile)"),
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
    private const val KEY_NAVY_MIGRATED = "KEY_THEME_NAVY_MIGRATED_V1"
    private const val KEY_HIDDEN_MENU_TABS = "KEY_HIDDEN_MENU_TABS_V1"
    private const val KEY_CUSTOM_MENU_LABELS = "KEY_CUSTOM_MENU_LABELS_V1"
    private const val KEY_SIMPLE_TABLE_CARD_MODE = "KEY_SIMPLE_TABLE_CARD_MODE_V1"
    private const val KEY_ENABLE_VOICE_ORDER_INPUT = "KEY_ENABLE_VOICE_ORDER_INPUT_V1"
    private const val KEY_ENABLE_BARCODE_ORDER_INPUT = "KEY_ENABLE_BARCODE_ORDER_INPUT_V1"

    var isDarkMode by mutableStateOf(false)
    var currentPreset by mutableStateOf(ThemePreset.NAVY)
    var displayMode by mutableStateOf(DisplayMode.TU_DONG)
    var entityNameSize by mutableStateOf(EntityNameSize.VUA)
    var gridColumns by mutableStateOf(GridColumnCount.TWO)
    var tableLayoutMode by mutableStateOf(TableLayoutMode.GRID_COLUMN)
    var simpleTableCardMode by mutableStateOf(false)
    var enableVoiceOrderInput by mutableStateOf(true)
    var enableBarcodeOrderInput by mutableStateOf(false)
    var tenDonVi by mutableStateOf("Sân")
    var tenDonViThuong by mutableStateOf("sân")
    var showFlashOverlay by mutableStateOf(true)

    /** Tập mã tab (DashboardTab.name) đang được người dùng tắt ẩn khỏi menu điều hướng */
    var hiddenMenuTabs by mutableStateOf<Set<String>>(emptySet())
        private set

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

    fun saveLayoutAndUnit(columns: GridColumnCount, unitTitle: String, unitLower: String) {
        gridColumns = columns
        tenDonVi = unitTitle
        tenDonViThuong = unitLower
        KitStorage.putString(KEY_GRID_COLUMNS, columns.name)
        KitStorage.putString(KEY_TEN_DON_VI, unitTitle)
        KitStorage.putString(KEY_TEN_DON_VI_THUONG, unitLower)
    }

    fun saveTableLayoutMode(mode: TableLayoutMode) {
        tableLayoutMode = mode
        KitStorage.putString(KEY_TABLE_LAYOUT_MODE, mode.name)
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

    /** Kiểm tra 1 menu tab có được bật hiển thị hay không (riêng Cài đặt luôn hiển thị để không bị khóa cấu hình) */
    fun isMenuTabVisible(tabCode: String): Boolean {
        val code = tabCode.trim().uppercase()
        if (code == "CAI_DAT") return true
        return code !in hiddenMenuTabs
    }

    fun setMenuTabVisible(tabCode: String, visible: Boolean) {
        val code = tabCode.trim().uppercase()
        if (code.isEmpty() || code == "CAI_DAT") return
        val updated = if (visible) hiddenMenuTabs - code else hiddenMenuTabs + code
        hiddenMenuTabs = updated
        KitStorage.putString(KEY_HIDDEN_MENU_TABS, updated.sorted().joinToString(","))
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

    fun resetMenuCustomizations() {
        hiddenMenuTabs = emptySet()
        customMenuLabels = emptyMap()
        KitStorage.putString(KEY_HIDDEN_MENU_TABS, "")
        KitStorage.putString(KEY_CUSTOM_MENU_LABELS, "")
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
        // Chuyển toàn bộ sang theme Navy POS mặc định (đồng bộ QuanlyhocsinhMobile) - chỉ chạy 1 lần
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

        val savedUnit = KitStorage.getString(KEY_TEN_DON_VI, "")
        if (savedUnit.isNotBlank()) {
            tenDonVi = savedUnit
        }
        val savedUnitLower = KitStorage.getString(KEY_TEN_DON_VI_THUONG, "")
        if (savedUnitLower.isNotBlank()) {
            tenDonViThuong = savedUnitLower
        }

        val savedHiddenMenus = KitStorage.getString(KEY_HIDDEN_MENU_TABS, "")
        hiddenMenuTabs = if (savedHiddenMenus.isBlank()) {
            emptySet()
        } else {
            savedHiddenMenus
                .split(",")
                .map { it.trim().uppercase() }
                .filter { it.isNotEmpty() && it != "CAI_DAT" }
                .toSet()
        }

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
