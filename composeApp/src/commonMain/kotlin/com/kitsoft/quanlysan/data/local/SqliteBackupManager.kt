package com.kitsoft.quanlysan.data.local

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.OperatingMode
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.PosLan
import com.kitsoft.quanlysan.model.*
import com.kitsoft.quanlysan.security.KitCrypto
import com.kitsoft.quanlysan.theme.ThemePreferences
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

data class BackupOperationResult(
    val title: String,
    val message: String,
    val savedFilePath: String = "",
    val sanCount: Int = 0,
    val menuCount: Int = 0,
    val invoiceCount: Int = 0
)

/**
 * Quản lý Sao lưu & Khôi phục dữ liệu SQLite:
 * 1. Sao lưu trực tiếp thành file (.db & .json) trên bộ nhớ máy (không cần mạng).
 * 2. Kết nối tạm thời tới Máy chủ (Firebase Cloud hoặc Máy chủ LAN Spring Boot) để đẩy bản sao lưu lên máy chủ.
 * 3. Đồng bộ chiều về: Tải danh sách Bàn/Sân & Thực đơn từ Máy chủ về SQLite để chạy Offline.
 */
object SqliteBackupManager {

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    private val compactJson = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    /**
     * 1. Sao lưu dữ liệu SQLite ra tệp trong máy (.db + .json)
     */
    suspend fun backupToLocalDevice(): Result<BackupOperationResult> = runCatching {
        val snapshot = LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
        val jsonStr = prettyJson.encodeToString(snapshot)
        val maQuan = AppConfig.maQuan.ifBlank { "QUAN01" }
        val ts = LocalSqliteService.currentTimestampCompact()
        val fileBaseName = "pos_sqlite_${maQuan}_$ts"

        val savedInfo = LocalDbPlatform.saveLocalBackupFile(
            backupNameWithoutExt = fileBaseName,
            jsonSnapshot = jsonStr,
            sourceDbFileName = LocalSqliteService.DB_FILE_NAME
        ).getOrThrow()

        val label = "${LocalSqliteService.currentDateTimeDisplay()} (Trong máy)"
        LocalSqliteService.recordBackupTimestamp(label)

        BackupOperationResult(
            title = "Đã sao lưu vào máy thành công!",
            message = "Đã lưu ${snapshot.danhSachSan.size} bàn/sân, ${snapshot.monDichVu.size} món, ${snapshot.lichSuHoaDon.size} hóa đơn.\nThư mục: ${savedInfo.publicDownloadPath}",
            savedFilePath = savedInfo.filePath,
            sanCount = snapshot.danhSachSan.size,
            menuCount = snapshot.monDichVu.size,
            invoiceCount = snapshot.lichSuHoaDon.size
        )
    }

    /**
     * 2. Khôi phục dữ liệu SQLite từ tệp sao lưu trên máy
     */
    suspend fun restoreFromLocalDevice(filePath: String? = null): Result<BackupOperationResult> = runCatching {
        val rawJson = LocalDbPlatform.readBackupJson(filePath).getOrThrow()
        val snapshot = compactJson.decodeFromString<SqliteFullBackupSnapshot>(rawJson)
        val stats = LocalSqliteService.importSnapshot(snapshot, replaceExisting = true)
        applySnapshotMetadataToLocalConfig(snapshot)

        BackupOperationResult(
            title = "Khôi phục dữ liệu thành công!",
            message = "Đã nạp lại ${stats.sanCount} bàn/sân, ${stats.menuCount} món, ${stats.paidInvoiceCount} hóa đơn và ${snapshot.chiPhiVanHanh.size} phiếu chi phí (Bản sao lưu lúc ${snapshot.exportedAt}).",
            sanCount = stats.sanCount,
            menuCount = stats.menuCount,
            invoiceCount = stats.paidInvoiceCount
        )
    }

    private fun applySnapshotMetadataToLocalConfig(snapshot: SqliteFullBackupSnapshot) {
        runCatching {
            val bm = BusinessModel.entries.firstOrNull { it.name.equals(snapshot.businessModel, ignoreCase = true) }
            if (bm != null) {
                AppConfig.updateBusinessModel(bm)
                ThemePreferences.saveLayoutAndUnit(ThemePreferences.gridColumns, bm.unitTitle, bm.unitLower)
            }
            if (snapshot.operatingModeCode.isNotBlank()) {
                OperatingMode.applyFromServer(snapshot.operatingModeCode, snapshot.operatingFlagsRaw)
            }
            if (snapshot.shopName.isNotBlank() && ShopPreferences.shopName.isBlank()) {
                ShopPreferences.save(
                    name = snapshot.shopName,
                    address = ShopPreferences.shopAddress,
                    hotline = ShopPreferences.shopHotline,
                    wifi = ShopPreferences.wifiName,
                    pass = ShopPreferences.wifiPass,
                    greet = ShopPreferences.greeting,
                    printerEnabled = ShopPreferences.usePrinter
                )
            }
        }
    }

    /**
     * 3. Kết nối tới Firebase Cloud để sao lưu toàn bộ dữ liệu SQLite
     */
    suspend fun backupToFirebaseServer(
        firebaseUrl: String,
        maQuan: String,
        firebaseAuth: String = AppConfig.firebaseAuth
    ): Result<BackupOperationResult> = runCatching {
        val cleanRoot = firebaseUrl.trim().trimEnd('/')
        if (cleanRoot.isBlank() || !cleanRoot.startsWith("http")) {
            throw Exception("Vui lòng nhập URL Firebase hợp lệ (bắt đầu bằng https://)!")
        }
        val cleanQuan = maQuan.trim().uppercase().ifBlank { "QUAN01" }
        val authParam = if (firebaseAuth.isNotBlank()) "?auth=$firebaseAuth" else ""

        val snapshot = LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
        val snapshotJson = compactJson.encodeToString(snapshot)
        val ts = LocalSqliteService.currentTimestampCompact()

        val client = HttpClient {
            install(ContentNegotiation) { json(compactJson) }
        }
        try {
            // 3.1. Lưu gói Snapshot đầy đủ vào nhánh sqlite_backups/latest và theo thời điểm
            val latestUrl = "$cleanRoot/shops/$cleanQuan/sqlite_backups/latest.json$authParam"
            val respLatest = client.put(latestUrl) {
                contentType(ContentType.Application.Json)
                setBody(snapshotJson)
            }
            if (!respLatest.status.isSuccess()) {
                throw Exception("Firebase từ chối kết nối (HTTP ${respLatest.status.value}): ${respLatest.bodyAsText()}")
            }

            val historyUrl = "$cleanRoot/shops/$cleanQuan/sqlite_backups/bk_$ts.json$authParam"
            client.put(historyUrl) {
                contentType(ContentType.Application.Json)
                setBody(snapshotJson)
            }

            // 3.2. Đồng bộ trực tiếp sang nhánh san_the_thao để xem báo cáo / quản lý từ xa
            val sanMap = buildJsonObject {
                snapshot.danhSachSan.forEach { san ->
                    put(san.idBan.toString(), compactJson.encodeToJsonElement(D_FOOD_BANSerializer, san))
                }
            }
            client.put("$cleanRoot/shops/$cleanQuan/san_the_thao/danh_sach_san.json$authParam") {
                contentType(ContentType.Application.Json)
                setBody(sanMap)
            }

            val monMap = buildJsonObject {
                snapshot.monDichVu.forEach { mon ->
                    put(mon.idFood.toString(), compactJson.encodeToJsonElement(D_FOOD_MONSerializer, mon))
                }
            }
            client.put("$cleanRoot/shops/$cleanQuan/san_the_thao/mon_dich_vu.json$authParam") {
                contentType(ContentType.Application.Json)
                setBody(monMap)
            }

            if (snapshot.lichDatSan.isNotEmpty()) {
                val datMap = buildJsonObject {
                    snapshot.lichDatSan.forEach { dat ->
                        put(dat.idHdon.toString(), compactJson.encodeToJsonElement(D_FOOD_HDONSerializer, dat))
                    }
                }
                client.put("$cleanRoot/shops/$cleanQuan/san_the_thao/lich_dat.json$authParam") {
                    contentType(ContentType.Application.Json)
                    setBody(datMap)
                }
            }

            LocalSqliteService.recordBackupTimestamp("${LocalSqliteService.currentDateTimeDisplay()} (Firebase Cloud)")

            BackupOperationResult(
                title = "Đã sao lưu lên Firebase Cloud!",
                message = "Đã đồng bộ ${snapshot.danhSachSan.size} bàn/sân, ${snapshot.monDichVu.size} món và ${snapshot.lichSuHoaDon.size} hóa đơn lên nhánh quán '$cleanQuan'.",
                sanCount = snapshot.danhSachSan.size,
                menuCount = snapshot.monDichVu.size,
                invoiceCount = snapshot.lichSuHoaDon.size
            )
        } finally {
            client.close()
        }
    }

    /**
     * 4. Kết nối tới Máy chủ Nội bộ LAN (Spring Boot) để sao lưu danh mục Bàn/Sân, Thực đơn & Lịch đặt
     */
    suspend fun backupToLanServer(
        lanBaseUrl: String,
        maQuan: String,
        taiKhoan: String,
        matKhau: String
    ): Result<BackupOperationResult> = runCatching {
        val cleanBase = lanBaseUrl.trim().trimEnd('/')
        if (cleanBase.isBlank()) {
            throw Exception("Vui lòng nhập địa chỉ IP máy chủ nội bộ!")
        }

        val snapshot = LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
        val client = HttpClient {
            install(ContentNegotiation) { json(compactJson) }
        }

        try {
            // 4.1. Thử đăng nhập lấy token xác thực máy chủ LAN
            var bearerToken: String? = null
            runCatching {
                val rawLogin = buildJsonObject {
                    put("maQuan", maQuan.trim().uppercase().ifBlank { "QUAN01" })
                    put("taiKhoan", taiKhoan.trim().ifBlank { "admin" })
                    put("matKhau", matKhau.trim().ifBlank { "123456" })
                }.toString()
                val loginBody = buildJsonObject {
                    put("maQuan", maQuan.trim().uppercase().ifBlank { "QUAN01" })
                    put("taiKhoan", taiKhoan.trim().ifBlank { "admin" })
                    put("matKhau", matKhau.trim().ifBlank { "123456" })
                    put("encrypted", true)
                    put("data", KitCrypto.encrypt(rawLogin))
                }
                val loginResp = client.post("$cleanBase/api/san/auth/login") {
                    contentType(ContentType.Application.Json)
                    setBody(loginBody)
                }
                if (loginResp.status.isSuccess()) {
                    val obj = compactJson.parseToJsonElement(loginResp.bodyAsText()).jsonObject
                    val dataElem = obj["data"]
                    val dataObj = if (obj["encrypted"]?.jsonPrimitive?.booleanOrNull == true && dataElem is JsonPrimitive) {
                        compactJson.parseToJsonElement(KitCrypto.decrypt(dataElem.content)).jsonObject
                    } else if (dataElem is JsonObject) {
                        dataElem
                    } else obj
                    bearerToken = dataObj["token"]?.jsonPrimitive?.contentOrNull
                }
            }

            // Kiểm tra kết nối tới danh sách sân trên máy chủ LAN
            val checkResp = client.get("$cleanBase/api/san/danh-sach") {
                if (!bearerToken.isNullOrBlank()) {
                    header(HttpHeaders.Authorization, "Bearer $bearerToken")
                }
            }
            if (!checkResp.status.isSuccess()) {
                throw Exception("Không thể truy cập máy chủ LAN tại $cleanBase (HTTP ${checkResp.status.value})")
            }

            val remoteSans = runCatching {
                compactJson.decodeFromString<List<D_FOOD_BAN>>(checkResp.bodyAsText())
            }.getOrDefault(emptyList())
            val existingSanNames = remoteSans.map { it.tenBan.trim().lowercase() }.toSet()

            // 4.2. Đẩy các bàn / sân chưa có lên máy chủ LAN
            var pushedSans = 0
            for (san in snapshot.danhSachSan) {
                if (san.tenBan.trim().lowercase() !in existingSanNames) {
                    val payload = buildJsonObject {
                        put("tenBan", san.tenBan)
                        put("loaiSan", san.loaiSanStr)
                        put("kichThuoc", san.kichThuoc)
                        put("soCho", san.soCho)
                        put("donGiaGio", san.donGiaGio)
                        put("tenMonMdinh", san.monMacDinh)
                        put("tenKvuc", san.tenKvuc)
                        put("viTri", san.viTri)
                        put("stt", san.stt)
                        put("isMangVe", san.isMangVe)
                        put("ghiChu", san.ghiChu)
                    }
                    val r = client.post("$cleanBase/api/san/them-san") {
                        if (!bearerToken.isNullOrBlank()) header(HttpHeaders.Authorization, "Bearer $bearerToken")
                        contentType(ContentType.Application.Json)
                        setBody(payload)
                    }
                    if (r.status.isSuccess()) pushedSans++
                }
            }

            // 4.3. Đẩy các món thực đơn chưa có lên máy chủ LAN
            var pushedMenus = 0
            for (mon in snapshot.monDichVu) {
                val payload = buildJsonObject {
                    put("maFood", "M${mon.idFood}")
                    put("tenFood", mon.tenFood)
                    put("dviTinh", mon.dviTinh)
                    put("donGia", mon.donGia)
                    put("loai", mon.loai)
                    put("ghiChu", mon.ghiChu)
                    put("khungGio", mon.khungGio == 1)
                }
                val r = client.post("$cleanBase/api/san/them-mon-dich-vu") {
                    if (!bearerToken.isNullOrBlank()) header(HttpHeaders.Authorization, "Bearer $bearerToken")
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
                if (r.status.isSuccess()) pushedMenus++
            }

            LocalSqliteService.recordBackupTimestamp("${LocalSqliteService.currentDateTimeDisplay()} (Máy chủ LAN)")

            BackupOperationResult(
                title = "Đã đồng bộ sao lưu lên Máy chủ LAN!",
                message = "Kết nối $cleanBase thành công: Đã đồng bộ $pushedSans bàn/sân mới và $pushedMenus món thực đơn lên máy chủ.",
                sanCount = snapshot.danhSachSan.size,
                menuCount = snapshot.monDichVu.size,
                invoiceCount = snapshot.lichSuHoaDon.size
            )
        } finally {
            client.close()
        }
    }

    /**
     * 5. Tải dữ liệu (Bàn/Sân & Thực đơn) từ Máy chủ (Firebase hoặc LAN) về SQLite để dùng Offline
     */
    suspend fun pullServerDataIntoSqlite(
        sourceType: ServerType,
        targetUrl: String,
        maQuan: String,
        firebaseAuth: String = AppConfig.firebaseAuth
    ): Result<BackupOperationResult> = runCatching {
        val cleanUrl = targetUrl.trim().trimEnd('/')
        val cleanQuan = maQuan.trim().uppercase().ifBlank { "QUAN01" }
        val client = HttpClient {
            install(ContentNegotiation) { json(compactJson) }
        }

        try {
            if (sourceType == ServerType.FIREBASE) {
                val authParam = if (firebaseAuth.isNotBlank()) "?auth=$firebaseAuth" else ""
                // Ưu tiên kiểm tra bản sao lưu đầy đủ sqlite_backups/latest trước
                val latestBackupResp = client.get("$cleanUrl/shops/$cleanQuan/sqlite_backups/latest.json$authParam")
                val latestText = latestBackupResp.bodyAsText().trim()
                if (latestBackupResp.status.isSuccess() && latestText.isNotBlank() && latestText != "null") {
                    val snap = runCatching { compactJson.decodeFromString<SqliteFullBackupSnapshot>(latestText) }.getOrNull()
                    if (snap != null && (snap.danhSachSan.isNotEmpty() || snap.monDichVu.isNotEmpty())) {
                        val stats = LocalSqliteService.importSnapshot(snap, replaceExisting = true)
                        return@runCatching BackupOperationResult(
                            title = "Đã tải bản sao lưu từ Firebase về SQLite!",
                            message = "Đã nạp ${stats.sanCount} bàn/sân, ${stats.menuCount} món và ${stats.paidInvoiceCount} hóa đơn vào máy.",
                            sanCount = stats.sanCount,
                            menuCount = stats.menuCount,
                            invoiceCount = stats.paidInvoiceCount
                        )
                    }
                }

                // Nếu chưa có sqlite_backups, đọc trực tiếp danh_sach_san & mon_dich_vu
                val sanResp = client.get("$cleanUrl/shops/$cleanQuan/san_the_thao/danh_sach_san.json$authParam")
                val sanText = sanResp.bodyAsText().trim()
                val sans = mutableListOf<D_FOOD_BAN>()
                if (sanResp.status.isSuccess() && sanText.isNotBlank() && sanText != "null") {
                    val elem = compactJson.parseToJsonElement(sanText)
                    if (elem is JsonObject) {
                        elem.values.forEach { v -> if (v !is JsonNull) runCatching { sans.add(compactJson.decodeFromJsonElement(D_FOOD_BANSerializer, v)) } }
                    } else if (elem is JsonArray) {
                        elem.forEach { v -> if (v !is JsonNull) runCatching { sans.add(compactJson.decodeFromJsonElement(D_FOOD_BANSerializer, v)) } }
                    }
                }

                val monResp = client.get("$cleanUrl/shops/$cleanQuan/san_the_thao/mon_dich_vu.json$authParam")
                val monText = monResp.bodyAsText().trim()
                val mons = mutableListOf<D_FOOD_MON>()
                if (monResp.status.isSuccess() && monText.isNotBlank() && monText != "null") {
                    val elem = compactJson.parseToJsonElement(monText)
                    if (elem is JsonObject) {
                        elem.values.forEach { v -> if (v !is JsonNull) runCatching { mons.add(compactJson.decodeFromJsonElement(D_FOOD_MONSerializer, v)) } }
                    } else if (elem is JsonArray) {
                        elem.forEach { v -> if (v !is JsonNull) runCatching { mons.add(compactJson.decodeFromJsonElement(D_FOOD_MONSerializer, v)) } }
                    }
                }

                if (sans.isEmpty() && mons.isEmpty()) {
                    throw Exception("Không tìm thấy dữ liệu của mã quán '$cleanQuan' trên Firebase!")
                }

                val currentSnap = LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
                val merged = currentSnap.copy(
                    danhSachSan = if (sans.isNotEmpty()) sans else currentSnap.danhSachSan,
                    monDichVu = if (mons.isNotEmpty()) mons else currentSnap.monDichVu
                )
                val stats = LocalSqliteService.importSnapshot(merged, replaceExisting = true)
                BackupOperationResult(
                    title = "Đã tải dữ liệu Firebase về SQLite!",
                    message = "Đã lưu ${stats.sanCount} bàn/sân và ${stats.menuCount} món vào cơ sở dữ liệu máy.",
                    sanCount = stats.sanCount,
                    menuCount = stats.menuCount
                )
            } else {
                // Tải từ máy chủ LAN
                val sanResp = client.get("$cleanUrl/api/san/danh-sach")
                if (!sanResp.status.isSuccess()) {
                    throw Exception("Không thể kết nối máy chủ LAN tại $cleanUrl (HTTP ${sanResp.status.value})")
                }
                val sans = compactJson.decodeFromString<List<D_FOOD_BAN>>(sanResp.bodyAsText())

                val user = D_NHANVIEN(1, "admin", "Admin", "ADMIN", cleanQuan)
                val payload = ObjectClientPayload(oUS = user, oD_FOOD_MON = D_FOOD_MON(tagNhom = "CAFE"))
                val encrypted = KitCrypto.encrypt(compactJson.encodeToString(payload))
                val reqBody = buildJsonObject {
                    put("oUS", compactJson.encodeToJsonElement(user))
                    put("oD_FOOD_MON", compactJson.encodeToJsonElement(D_FOOD_MON(tagNhom = "CAFE")))
                    put("encrypted", true)
                    put("data", encrypted)
                }
                val monResp = client.post("$cleanUrl/api/san/mon-dich-vu") {
                    contentType(ContentType.Application.Json)
                    setBody(reqBody)
                }
                val mons = runCatching {
                    val parsed = compactJson.parseToJsonElement(monResp.bodyAsText())
                    if (parsed is JsonArray) compactJson.decodeFromJsonElement<List<D_FOOD_MON>>(parsed)
                    else if (parsed is JsonObject && parsed["list"] != null) compactJson.decodeFromJsonElement<List<D_FOOD_MON>>(parsed["list"]!!)
                    else emptyList()
                }.getOrDefault(emptyList())

                val currentSnap = LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
                val merged = currentSnap.copy(
                    danhSachSan = if (sans.isNotEmpty()) sans else currentSnap.danhSachSan,
                    monDichVu = if (mons.isNotEmpty()) mons else currentSnap.monDichVu
                )
                val stats = LocalSqliteService.importSnapshot(merged, replaceExisting = true)
                BackupOperationResult(
                    title = "Đã tải dữ liệu Máy chủ LAN về SQLite!",
                    message = "Đã nạp ${stats.sanCount} bàn/sân và ${stats.menuCount} món từ máy chủ về máy cục bộ.",
                    sanCount = stats.sanCount,
                    menuCount = stats.menuCount
                )
            }
        } finally {
            client.close()
        }
    }

    /**
     * 5. Chuyển toàn bộ dữ liệu trực tiếp từ Máy Cũ sang Máy Mới qua Wi-Fi LAN (bảo vệ bằng mã PIN 6 số của Máy cũ)
     */
    suspend fun pullFullMigrationFromOldMachine(
        oldHost: String,
        oldPort: Int = AppConfig.DEFAULT_MAY_QUAY_PORT,
        oldPin: String
    ): Result<BackupOperationResult> = runCatching {
        val cleanHost = oldHost.trim().removePrefix("http://").removePrefix("https://").substringBefore("/").substringBefore(":")
        if (cleanHost.isBlank()) throw IllegalArgumentException("Vui lòng nhập địa chỉ IP của Máy tính cũ (VD: 192.168.1.15)!")
        val cleanPort = if (oldPort in 1..65535) oldPort else AppConfig.DEFAULT_MAY_QUAY_PORT

        val client = HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 60_000
                socketTimeoutMillis = 60_000
            }
            expectSuccess = false
        }
        try {
            val url = "http://$cleanHost:$cleanPort${PosLan.PATH_MIGRATION_EXPORT}"
            val resp = client.get(url) {
                header(PosLan.HEADER_PIN, oldPin.trim())
            }
            if (resp.status == HttpStatusCode.Unauthorized) {
                throw Exception("Sai mã PIN 6 số của Máy cũ! Hãy kiểm tra mã PIN trong mục Máy chủ nội bộ trên Máy cũ.")
            }
            if (!resp.status.isSuccess()) {
                throw Exception("Máy cũ phản hồi lỗi HTTP ${resp.status.value}: ${resp.bodyAsText()}")
            }
            val rawJson = resp.bodyAsText()
            val snapshot = compactJson.decodeFromString<SqliteFullBackupSnapshot>(rawJson)

            // Tự tạo bản sao lưu phòng hờ trên máy mới trước khi ghi đè
            runCatching { backupToLocalDevice() }

            val stats = LocalSqliteService.importSnapshot(snapshot, replaceExisting = true)
            applySnapshotMetadataToLocalConfig(snapshot)
            LocalSqliteService.recordBackupTimestamp("${LocalSqliteService.currentDateTimeDisplay()} (Nhận từ máy $cleanHost)")

            BackupOperationResult(
                title = "Chuyển dữ liệu sang máy mới thành công!",
                message = "Đã nhận trọn vẹn từ quán '${snapshot.shopName.ifBlank { snapshot.maQuan }}':\n" +
                    "• ${stats.sanCount} bàn/sân, ${stats.menuCount} món, ${stats.paidInvoiceCount} hóa đơn lịch sử\n" +
                    "• ${snapshot.vatTu.size} vật tư kho, ${snapshot.nhanVien.size} nhân viên, ${snapshot.chiPhiVanHanh.size} phiếu chi phí vận hành.",
                sanCount = stats.sanCount,
                menuCount = stats.menuCount,
                invoiceCount = stats.paidInvoiceCount
            )
        } finally {
            client.close()
        }
    }
}
