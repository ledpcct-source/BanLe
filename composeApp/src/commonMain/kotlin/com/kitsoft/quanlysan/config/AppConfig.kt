package com.kitsoft.quanlysan.config

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Loại kết nối dữ liệu: Máy chủ nội bộ (LAN), Firebase Cloud, hoặc SQLite Cục bộ (Offline)
 */
enum class ServerType(val title: String, val shortLabel: String, val icon: String, val description: String) {
    NOI_BO("Máy chủ nội bộ (LAN)", "Nội bộ LAN", "🏢", "Máy tính thu ngân / Spring Boot trong mạng Wi-Fi quán"),
    MAY_QUAY("Kết nối Máy quầy (Wi-Fi)", "Máy quầy", "📡", "Điện thoại kết nối máy tính quầy cùng Wi-Fi, dữ liệu lưu SQLite trên máy quầy"),
    FIREBASE("Firebase / Đám mây", "Firebase", "🔥", "Firebase Cloud API quản lý từ xa qua 4G/Internet"),
    SQLITE_LOCAL("SQLite Cục bộ (Offline)", "SQLite Máy", "💾", "Lưu trực tiếp SQLite trong máy, ổn định 100% không cần mạng")
}

/**
 * Mô hình kinh doanh: Tối ưu sẵn cho Quán Cà phê / Quán ăn (0đ/giờ) hoặc Sân thể thao / Bida (tính giờ)
 */
enum class BusinessModel(
    val title: String,
    val icon: String,
    val unitTitle: String,
    val unitLower: String,
    val description: String,
    val isRetailShop: Boolean,
    val presetJsonFile: String
) {
    CAFE_QUAN_AN(
        title = "Quán Cà phê / Giải khát",
        icon = "☕",
        unitTitle = "Bàn",
        unitLower = "bàn",
        description = "Gọi món tại bàn & Mang về, trừ kho nguyên liệu theo định lượng (0đ/h)",
        isRetailShop = false,
        presetJsonFile = "ca_phe.json"
    ),
    SHOP_QUAN_AO(
        title = "Shop Quần áo / Thời trang",
        icon = "👕",
        unitTitle = "Đơn",
        unitLower = "đơn",
        description = "Bán lẻ tại quầy, phòng thử đồ, đơn Ship COD & quản lý tồn kho áo quần, phụ kiện",
        isRetailShop = true,
        presetJsonFile = "shop_quan_ao.json"
    ),
    VUA_TRAI_CAY(
        title = "Vựa Trái cây / Nông sản",
        icon = "🍎",
        unitTitle = "Đơn",
        unitLower = "đơn",
        description = "Cân ký bán lẻ, đóng giỏ quà giá linh hoạt & quản lý xuất nhập tồn trái cây",
        isRetailShop = true,
        presetJsonFile = "vua_trai_cay.json"
    ),
    CUA_HANG_MAY_TINH(
        title = "Cửa hàng Máy tính / Linh kiện",
        icon = "💻",
        unitTitle = "Đơn",
        unitLower = "đơn",
        description = "Bán lẻ linh kiện, Build PC, dịch vụ kỹ thuật & quản lý hạn bảo hành theo tháng",
        isRetailShop = true,
        presetJsonFile = "cua_hang_may_tinh.json"
    ),
    SAN_THE_THAO(
        title = "Sân thể thao / Bida",
        icon = "🏟️",
        unitTitle = "Sân",
        unitLower = "sân",
        description = "Tính tiền giờ tự động (hỗ trợ giá theo ca) + Gọi nước uống & phụ kiện",
        isRetailShop = false,
        presetJsonFile = "san_the_thao.json"
    ),
    SHOP_BAN_HANG(
        title = "Shop / Cửa hàng bán lẻ",
        icon = "🛍️",
        unitTitle = "Đơn",
        unitLower = "đơn",
        description = "Quản lý Xuất - Nhập - Tồn trực tiếp theo mặt hàng bán lẻ tổng hợp",
        isRetailShop = true,
        presetJsonFile = "shop_ban_hang.json"
    )
}

/**
 * Cấu hình mạng và hệ thống dùng chung cho ứng dụng Mobile POS Quản Lý Sân.
 * Giúp quản lý tập trung địa chỉ máy chủ IP, cổng (port), base URL và các endpoint API.
 */
object AppConfig {
    const val DEFAULT_HOST = "192.168.1.100"
    const val DEFAULT_PORT = 80
    const val DEFAULT_LAN_URL = "http://$DEFAULT_HOST:$DEFAULT_PORT"
    const val DEFAULT_FIREBASE_URL = "https://emenupic-default-rtdb.asia-southeast1.firebasedatabase.app"

    private const val KEY_SERVER_TYPE = "APP_CONFIG_SERVER_TYPE"
    private const val KEY_LAN_HOST = "APP_CONFIG_LAN_HOST"
    private const val KEY_LAN_PORT = "APP_CONFIG_LAN_PORT"
    private const val KEY_LAN_PROTOCOL = "APP_CONFIG_LAN_PROTOCOL"
    private const val KEY_FIREBASE_URL = "APP_CONFIG_FIREBASE_URL"
    private const val KEY_FIREBASE_PROJECT_ID = "APP_CONFIG_FIREBASE_PROJECT_ID"
    private const val KEY_MA_QUAN = "APP_CONFIG_MA_QUAN"
    private const val KEY_FIREBASE_AUTH = "APP_CONFIG_FIREBASE_AUTH"
    private const val KEY_BUSINESS_MODEL = "APP_CONFIG_BUSINESS_MODEL"
    private const val KEY_MAY_QUAY_HOST = "APP_CONFIG_MAY_QUAY_HOST"
    private const val KEY_MAY_QUAY_PORT = "APP_CONFIG_MAY_QUAY_PORT"
    private const val KEY_MAY_QUAY_PIN = "APP_CONFIG_MAY_QUAY_PIN"
    private const val KEY_MAY_QUAY_NAME = "APP_CONFIG_MAY_QUAY_NAME"
    private const val KEY_QUICK_SELECT_COLS = "APP_CONFIG_QUICK_SELECT_COLS"
    private const val KEY_PRO_ORDER_COLS = "APP_CONFIG_PRO_ORDER_COLS"

    /** Cổng mặc định của Máy quầy (có thể đổi trong Cài đặt máy chủ) */
    const val DEFAULT_MAY_QUAY_PORT = 8686

    // Cấu hình điện thoại kết nối tới Máy quầy (máy tính thu ngân chạy chế độ máy chủ)
    var mayQuayHost: String by mutableStateOf("")
    var mayQuayPort: Int by mutableStateOf(DEFAULT_MAY_QUAY_PORT)
    var mayQuayPin: String by mutableStateOf("")
    var mayQuayName: String by mutableStateOf("")

    val mayQuayUrl: String
        get() = "http://${mayQuayHost.trim().removePrefix("http://").trimEnd('/')}:$mayQuayPort"

    fun updateMayQuayConfig(host: String, port: Int, pin: String, name: String = mayQuayName) {
        mayQuayHost = host.trim().removePrefix("http://").removePrefix("https://").substringBefore("/").substringBefore(":")
        mayQuayPort = if (port in 1..65535) port else DEFAULT_MAY_QUAY_PORT
        mayQuayPin = pin.trim()
        mayQuayName = name.trim()
        customBaseUrl = null
        KitStorage.putString(KEY_MAY_QUAY_HOST, mayQuayHost)
        KitStorage.putInt(KEY_MAY_QUAY_PORT, mayQuayPort)
        KitStorage.putString(KEY_MAY_QUAY_PIN, mayQuayPin)
        KitStorage.putString(KEY_MAY_QUAY_NAME, mayQuayName)
    }

    // Chế độ kết nối máy chủ hiện tại (mặc định lưu SQLite cục bộ trong máy; chọn máy chủ đặt trong Cài đặt cho bản Pro)
    var serverType: ServerType by mutableStateOf(ServerType.SQLITE_LOCAL)

    // Mô hình kinh doanh (Quán Cà phê / Quán ăn, Sân thể thao hoặc Shop bán lẻ)
    var businessModel: BusinessModel by mutableStateOf(BusinessModel.CAFE_QUAN_AN)

    val isShopMode: Boolean
        get() = businessModel.isRetailShop

    // Cấu hình máy chủ nội bộ (LAN)
    var lanProtocol: String by mutableStateOf("http")
    var lanHost: String by mutableStateOf(DEFAULT_HOST)
    var lanPort: Int by mutableStateOf(DEFAULT_PORT)
    var lanUrl: String by mutableStateOf(DEFAULT_LAN_URL)

    // Cấu hình máy chủ Firebase / Cloud
    var firebaseUrl: String by mutableStateOf(DEFAULT_FIREBASE_URL)
    var firebaseProjectId: String by mutableStateOf("emenupic")
    var maQuan: String by mutableStateOf("QUAN01")
    var firebaseAuth: String by mutableStateOf("")

    /**
     * BIẾN DUY NHẤT ĐẶT CHẾ ĐỘ BUILD PRODUCTION HAY BUILD TEST:
     * - Đặt `true` khi Build Production (phát hành Store / TestFlight chính thức):
     *   + Chỉ cho phép duy nhất chế độ cực đơn giản "Bán hàng đơn (Phiếu Hóa Đơn)" (`BAN_HANG_DON`).
     *   + Ẩn hộp thoại chọn chế độ, khóa chuyển sang chế độ khác và ẩn toàn bộ giao diện xem Log / Debug.
     * - Đặt `false` khi tạm Build APK / Bản Test nội bộ:
     *   + Mở đầy đủ cả 4 chế độ vận hành (Bán hàng đơn, Chỉ bán hàng, Đơn giản, Chuyên nghiệp) để chọn và test.
     *
     * Có thể đổi trực tiếp biến `IS_PRODUCTION_BUILD` tại đây, hoặc ghi đè lúc build Gradle bằng `-PproductionBuild=true` / `-PproductionBuild=false`.
     */
    const val IS_PRODUCTION_BUILD: Boolean = false

    val IS_PRODUCTION_MODE: Boolean
        get() = if (com.kitsoft.quanlysan.AppBuildVersion.HAS_PRODUCTION_OVERRIDE) {
            com.kitsoft.quanlysan.AppBuildVersion.PRODUCTION_OVERRIDE_VALUE
        } else {
            IS_PRODUCTION_BUILD
        }

    /**
     * Ẩn toàn bộ công cụ chẩn đoán kỹ thuật / xem Log / nạp tệp .klic thủ công trên bản phát hành Store và toàn bộ thiết bị iOS.
     */
    val HIDE_DEV_DIAGNOSTICS_UI: Boolean
        get() = IS_PRODUCTION_MODE ||
            com.kitsoft.quanlysan.getPlatform().distributionPlatform == com.kitsoft.quanlysan.AppDistributionPlatform.IOS

    /**
     * Che các chữ số ở giữa của Số điện thoại (VD: 0907531389 -> 090xxx1389) khi hiển thị trên thanh tiêu đề hoặc nhãn công khai.
     */
    fun maskSensitivePhoneForDisplay(raw: String): String {
        val trimmed = raw.trim()
        val digitsOnly = trimmed.filter { it.isDigit() }
        if (!trimmed.contains("@") && digitsOnly.length in 9..13 && trimmed.all { it.isDigit() || it == '+' || it == ' ' || it == '.' || it == '-' }) {
            val head = digitsOnly.take(3)
            val tail = digitsOnly.takeLast(4)
            return "${head}xxx$tail"
        }
        return trimmed
    }

    // Cấu hình ghi Logcat / Debug (Đặt false khi xuất xưởng Production)
    var isDebugLog: Boolean
        get() = com.kitsoft.quanlysan.utils.KitLog.isEnabled
        set(value) {
            com.kitsoft.quanlysan.utils.KitLog.isEnabled = value
        }

    // Biến cờ Debug / Test (Tự động tắt khi ở chế độ Production hoặc trên iOS Store)
    var isDebugMode: Boolean by mutableStateOf(!HIDE_DEV_DIAGNOSTICS_UI)

    // Cấu hình ghi nhớ giao diện chọn món nhanh (MenuQuickSelectScreen) — dùng chung thống nhất cho cả Chế độ Đơn giản & Chuyên nghiệp (mặc định 1 = DS)
    var quickSelectColumnCount: Int by mutableStateOf(1)
    /** Dùng chung hiển thị chọn món (1 = DS Danh sách bảng gọn, 2..4 = Lưới) cho cả Đơn giản & Chuyên nghiệp */
    var proQuickOrderColumnCount: Int by mutableStateOf(1)
    var quickSelectFontSize: String by mutableStateOf("VUA") // "NHO", "VUA", "LON"

    fun saveQuickOrderColumns(cols: Int, isProMode: Boolean = true) {
        val clamped = cols.coerceIn(1, 4)
        proQuickOrderColumnCount = clamped
        quickSelectColumnCount = clamped
        KitStorage.putInt(KEY_PRO_ORDER_COLS, clamped)
        KitStorage.putInt(KEY_QUICK_SELECT_COLS, clamped)
    }

    private var customBaseUrl: String? by mutableStateOf(null)

    /**
     * URL máy chủ hiện hành (tự động theo ServerType hoặc ghi đè tùy biến)
     */
    var baseUrl: String
        get() = customBaseUrl ?: when (serverType) {
            ServerType.NOI_BO -> lanUrl
            ServerType.MAY_QUAY -> mayQuayUrl
            ServerType.FIREBASE -> firebaseUrl
            ServerType.SQLITE_LOCAL -> "sqlite://local/quanlysan_offline.db"
        }
        set(value) {
            if (serverType == ServerType.SQLITE_LOCAL || serverType == ServerType.MAY_QUAY) return
            val trimmed = value.trimEnd('/')
            customBaseUrl = trimmed
            if (serverType == ServerType.NOI_BO) {
                lanUrl = trimmed
            } else if (serverType == ServerType.FIREBASE) {
                firebaseUrl = trimmed
            }
        }

    fun switchServerType(type: ServerType) {
        serverType = type
        customBaseUrl = null
        KitStorage.putString(KEY_SERVER_TYPE, type.name)
    }

    fun updateBusinessModel(model: BusinessModel) {
        businessModel = model
        KitStorage.putString(KEY_BUSINESS_MODEL, model.name)
    }

    /**
     * Hàm dùng chung chuẩn hóa và tạo URL kết nối LAN.
     * Tự động xử lý: nếu port <= 0, rỗng hoặc null thì không ghép chuỗi ":port"
     */
    fun buildLanUrl(
        host: String = lanHost,
        port: Int? = lanPort,
        protocol: String = lanProtocol
    ): String {
        val cleanHost = host.trim().removePrefix("http://").removePrefix("https://").trimEnd('/')
        val cleanProtocol = if (protocol.trim().lowercase() == "https") "https" else "http"
        return if (port != null && port > 0) {
            "$cleanProtocol://$cleanHost:$port"
        } else {
            "$cleanProtocol://$cleanHost"
        }
    }

    /**
     * Overload hỗ trợ port dạng String (hoặc rỗng/null từ UI TextField)
     */
    fun buildLanUrl(
        host: String,
        portStr: String?,
        protocol: String = lanProtocol
    ): String {
        val port = portStr?.trim()?.toIntOrNull()
        return buildLanUrl(host, port, protocol)
    }

    fun updateLanConfig(host: String, port: Int, protocol: String = lanProtocol) {
        lanHost = host.trim()
        lanPort = if (port < 0) 0 else port
        lanProtocol = if (protocol.trim().lowercase() == "https") "https" else "http"
        lanUrl = buildLanUrl(lanHost, lanPort, lanProtocol)
        customBaseUrl = null
        KitStorage.putString(KEY_LAN_HOST, lanHost)
        KitStorage.putInt(KEY_LAN_PORT, lanPort)
        KitStorage.putString(KEY_LAN_PROTOCOL, lanProtocol)
    }

    fun updateFirebaseConfig(url: String, projectId: String = "") {
        firebaseUrl = url.trim().trimEnd('/')
        if (projectId.isNotBlank()) {
            firebaseProjectId = projectId.trim()
            KitStorage.putString(KEY_FIREBASE_PROJECT_ID, firebaseProjectId)
        }
        customBaseUrl = null
        KitStorage.putString(KEY_FIREBASE_URL, firebaseUrl)
    }

    fun updateMaQuan(newMaQuan: String) {
        maQuan = newMaQuan.trim().uppercase()
        KitStorage.putString(KEY_MA_QUAN, maQuan)
    }

    fun loadFromStorage() {
        val savedType = KitStorage.getString(KEY_SERVER_TYPE, "")
        if (savedType.isNotBlank()) {
            try {
                serverType = ServerType.valueOf(savedType)
            } catch (_: Exception) {}
        }
        val savedProtocol = KitStorage.getString(KEY_LAN_PROTOCOL, "http")
        if (savedProtocol.isNotBlank()) {
            lanProtocol = if (savedProtocol.trim().lowercase() == "https") "https" else "http"
        }
        val savedLanHost = KitStorage.getString(KEY_LAN_HOST, "")
        if (savedLanHost.isNotBlank()) {
            lanHost = savedLanHost
        }
        val savedLanPort = KitStorage.getInt(KEY_LAN_PORT, 0)
        lanPort = if (savedLanPort > 0) savedLanPort else 0
        lanUrl = buildLanUrl(lanHost, lanPort, lanProtocol)
        

        val savedFirebaseUrl = KitStorage.getString(KEY_FIREBASE_URL, "")
        if (savedFirebaseUrl.isNotBlank()) {
            firebaseUrl = savedFirebaseUrl
        }
        val savedProjectId = KitStorage.getString(KEY_FIREBASE_PROJECT_ID, "")
        if (savedProjectId.isNotBlank()) {
            firebaseProjectId = savedProjectId
        }
        val savedMaQuan = KitStorage.getString(KEY_MA_QUAN, "")
        if (savedMaQuan.isNotBlank()) {
            maQuan = savedMaQuan
        }
        val savedAuth = KitStorage.getString(KEY_FIREBASE_AUTH, "")
        if (savedAuth.isNotBlank()) {
            firebaseAuth = savedAuth
        }
        val savedModel = KitStorage.getString(KEY_BUSINESS_MODEL, "")
        if (savedModel.isNotBlank()) {
            try {
                businessModel = BusinessModel.valueOf(savedModel)
            } catch (_: Exception) {}
        }
        mayQuayHost = KitStorage.getString(KEY_MAY_QUAY_HOST, "")
        mayQuayPort = KitStorage.getInt(KEY_MAY_QUAY_PORT, DEFAULT_MAY_QUAY_PORT).let { if (it in 1..65535) it else DEFAULT_MAY_QUAY_PORT }
        mayQuayPin = KitStorage.getString(KEY_MAY_QUAY_PIN, "")
        mayQuayName = KitStorage.getString(KEY_MAY_QUAY_NAME, "")
        proQuickOrderColumnCount = KitStorage.getInt(KEY_PRO_ORDER_COLS, 1).coerceIn(1, 4)
        quickSelectColumnCount = proQuickOrderColumnCount
    }

    init {
        loadFromStorage()
    }

    /**
     * Tập hợp các Endpoint kết nối API đồng bộ với máy chủ (hỗ trợ cả Spring Boot LAN và Firebase Realtime Database)
     */
    object Endpoints {
        fun firebaseShopPath(subPath: String, base: String = baseUrl): String {
            val root = base.trimEnd('/')
            val cleanMaQuan = (com.kitsoft.quanlysan.data.SessionManager.savedMaQuan.ifBlank { maQuan }).uppercase().ifBlank { "QUAN01" }
            val authParam = if (firebaseAuth.isNotBlank()) "?auth=$firebaseAuth" else ""
            return "$root/shops/$cleanMaQuan/$subPath.json$authParam"
        }

        fun login(base: String = baseUrl): String {
            return if (serverType == ServerType.FIREBASE) {
                val root = base.trimEnd('/')
                val cleanMaQuan = (com.kitsoft.quanlysan.data.SessionManager.savedMaQuan.ifBlank { maQuan }).uppercase().ifBlank { "QUAN01" }
                val authParam = if (firebaseAuth.isNotBlank()) "?auth=$firebaseAuth" else ""
                "$root/shops/$cleanMaQuan/nhan_vien.json$authParam"
            } else {
                "$base/api/san/auth/login"
            }
        }
        fun danhSachSan(base: String = baseUrl): String =
            when (serverType) {
                ServerType.FIREBASE -> firebaseShopPath("san_the_thao/danh_sach_san", base)
                ServerType.SQLITE_LOCAL -> "sqlite://local/danh_sach_san"
                ServerType.MAY_QUAY -> "$base/pos/rpc"
                ServerType.NOI_BO -> "$base/api/san/danh-sach"
            }

        fun themSan(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/danh_sach_san", base)
            else "$base/api/san/them-san"

        fun suaSan(idBan: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/danh_sach_san/$idBan", base)
            else "$base/api/san/$idBan/sua-san"

        fun xoaSan(idBan: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/danh_sach_san/$idBan", base)
            else "$base/api/san/$idBan/xoa-san"

        fun monDichVu(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/mon_dich_vu", base)
            else "$base/api/san/mon-dich-vu"

        fun themMonDichVu(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/mon_dich_vu", base)
            else "$base/api/san/them-mon-dich-vu"

        fun suaMonDichVu(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/mon_dich_vu", base)
            else "$base/api/san/sua-mon-dich-vu"

        fun xoaMonDichVu(idFood: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/mon_dich_vu/$idFood", base)
            else "$base/api/san/xoa-mon-dich-vu"

        fun updateMonFavourite(idFood: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/mon_dich_vu/$idFood/favourite", base)
            else "$base/api/san/mon-dich-vu/$idFood/favourite"

        fun moSan(idBan: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/danh_sach_san/$idBan", base)
            else "$base/api/san/$idBan/mo-san"

        fun traSan(idBan: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/danh_sach_san/$idBan", base)
            else "$base/api/san/$idBan/tra-san"

        fun chiTietSan(idBan: Long, base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan", base)
            else "$base/api/san/$idBan/chi-tiet"

        fun themMon(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/chi_tiet_mon", base)
            else "$base/api/san/them-mon"

        fun xoaMon(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/chi_tiet_mon", base)
            else "$base/api/san/xoa-mon"

        fun thayDoiSoLuong(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/chi_tiet_mon", base)
            else "$base/api/san/thay-doi-so-luong"

        fun lichDatSan(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/lich_dat", base)
            else "$base/api/san/lich-dat"

        fun datSan(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/lich_dat", base)
            else "$base/api/san/dat-san"

        fun streamEvents(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao", base)
            else "$base/api/san/stream-events"

        fun version(base: String = baseUrl): String =
            if (serverType == ServerType.FIREBASE) firebaseShopPath("san_the_thao/version", base)
            else "$base/api/san/version"
    }
}
