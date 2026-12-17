package com.kitsoft.quanlysan.data.network

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.PosChangeBus
import com.kitsoft.quanlysan.data.lan.PosJson
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.lan.PosLanOfflineCache
import com.kitsoft.quanlysan.data.lan.PosOfflineException
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.D_FOOD_MON
import com.kitsoft.quanlysan.model.D_FOOD_MON_CA
import com.kitsoft.quanlysan.model.D_NHANVIEN
import com.kitsoft.quanlysan.model.ObjectClientPayload
import com.kitsoft.quanlysan.security.KitCrypto
import com.kitsoft.quanlysan.utils.KitLog
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

@Serializable
data class ThemSuaMonRequest(
    val idFood: Long = 0,
    val maFood: String = "",
    val tenFood: String,
    val dviTinh: String,
    val donGia: Long,
    val loai: String = "Nước uống / Giải khát",
    val ghiChu: String = "",
    val khungGio: Boolean = false,
    val giaDong: Boolean = false,
    val danhSachCa: List<D_FOOD_MON_CA> = emptyList()
)

/**
 * API Client chuyên trách giao tiếp dữ liệu Thực đơn & Món dịch vụ cho điện thoại
 * Hỗ trợ in câu lệnh SQL debug máy chủ trả về phục vụ kiểm tra đối soát.
 */
class MenuApiClient(
    var baseUrl: String = AppConfig.baseUrl
) {
    // Thông tin debug từ máy chủ phản hồi (dùng @Volatile thay vì mutableStateOf để an toàn trên luồng nền)
    @kotlin.concurrent.Volatile
    var lastDebugSql: String = ""
    @kotlin.concurrent.Volatile
    var lastCbResult: String = ""
    @kotlin.concurrent.Volatile
    var lastCount: Int = 0

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    val client = HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        install(ContentNegotiation) {
            json(jsonParser)
        }
        // Gửi kèm token đăng nhập cho mọi request tới máy chủ LAN
        defaultRequest {
            SessionManager.applyAuthHeader(this)
        }
    }

    /**
     * Lấy danh sách thực đơn & món dịch vụ từ máy chủ
     * Sử dụng cấu trúc ObjectClient mã hóa bảo mật AES-128 theo chuẩn IoData_D_FOOD_MON.get_list_D_FOOD_MON_by_USER
     * @param filter Đối tượng lọc D_FOOD_MON (mặc định tagNhom = "CAFE")
     */
    suspend fun getListMonDichVu(
        filter: D_FOOD_MON = D_FOOD_MON(tagNhom = "CAFE")
    ): Result<List<D_FOOD_MON>> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val list = LocalSqliteService.getListMonDichVu(filter.tenFood)
                lastDebugSql = "SELECT * FROM mon_dich_vu ORDER BY favourite DESC, ten_food ASC"
                lastCbResult = "SQLITE_OK"
                lastCount = list.size
                return@runCatching list
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                return@runCatching try {
                    val elem = PosLanClient.call(
                        "getListMonDichVu",
                        buildJsonObject { put("search", filter.tenFood) }
                    )
                    val list = PosJson.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(com.kitsoft.quanlysan.model.D_FOOD_MONSerializer),
                        elem
                    )
                    if (filter.tenFood.isBlank()) PosLanOfflineCache.saveMenus(list)
                    lastCbResult = "MAY_QUAY_OK"
                    lastCount = list.size
                    list
                } catch (e: PosOfflineException) {
                    val cached = PosLanOfflineCache.loadMenus()
                    lastCbResult = "MAY_QUAY_CACHE"
                    lastCount = cached.size
                    cached
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.monDichVu(baseUrl)
                val httpResponse = client.get(url)
                val rawText = httpResponse.bodyAsText().trim()
                if (rawText.isEmpty() || rawText == "null") {
                    return@runCatching emptyList()
                }
                val parsedElement = jsonParser.parseToJsonElement(rawText)
                val list = mutableListOf<D_FOOD_MON>()
                if (parsedElement is JsonObject) {
                    parsedElement.values.forEach { v ->
                        if (v !is JsonNull) runCatching { list.add(jsonParser.decodeFromJsonElement(v)) }
                    }
                } else if (parsedElement is JsonArray) {
                    parsedElement.forEach { v ->
                        if (v !is JsonNull) runCatching { list.add(jsonParser.decodeFromJsonElement(v)) }
                    }
                }
                val filtered = if (filter.tenFood.isNotBlank()) {
                    list.filter { it.tenFood.contains(filter.tenFood, ignoreCase = true) }
                } else {
                    list
                }
                lastCount = filtered.size
                return@runCatching filtered
            }

            val user = SessionManager.currentUser ?: D_NHANVIEN(1, "admin", "Admin", "ADMIN")
            // Ưu tiên tagNhom truyền vào, nếu trống thì mặc định là CAFE
            val monFilter = if (filter.tagNhom.isNullOrBlank()) filter.copy(tagNhom = "CAFE") else filter
            val payload = ObjectClientPayload(oUS = user, oD_FOOD_MON = monFilter)

            val jsonStr = jsonParser.encodeToString(payload)
            val encryptedData = KitCrypto.encrypt(jsonStr)

            val requestBody = buildJsonObject {
                put("oUS", jsonParser.encodeToJsonElement(user))
                put("oD_FOOD_MON", jsonParser.encodeToJsonElement(monFilter))
                put("encrypted", true)
                put("data", encryptedData)
            }

            val url = AppConfig.Endpoints.monDichVu(baseUrl)
            KitLog.d("MenuApiClient", "POST $url | Filter: tagNhom=${monFilter.tagNhom}, tenFood=${monFilter.tenFood}")

            val httpResponse = client.post(url) {
                if (monFilter.tenFood.isNotBlank()) parameter("search", monFilter.tenFood)
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            val bodyString = httpResponse.bodyAsText()
            KitLog.d("MenuApiClient", "HTTP Status: ${httpResponse.status}, body length: ${bodyString.length}")
            val parsedElement = jsonParser.parseToJsonElement(bodyString)

            val resultList = if (parsedElement is JsonObject) {
                // Đọc debug info nếu có từ máy chủ
                parsedElement["sql"]?.jsonPrimitive?.contentOrNull?.let { lastDebugSql = it }
                parsedElement["cbResult"]?.jsonPrimitive?.contentOrNull?.let { lastCbResult = it }
                parsedElement["count"]?.jsonPrimitive?.intOrNull?.let { lastCount = it }

                if (parsedElement["encrypted"]?.jsonPrimitive?.booleanOrNull == true) {
                    val cipher = parsedElement["data"]?.jsonPrimitive?.content ?: ""
                    val decrypted = KitCrypto.decrypt(cipher)
                    val decElem = jsonParser.parseToJsonElement(decrypted)
                    if (decElem is JsonObject) {
                        decElem["sql"]?.jsonPrimitive?.contentOrNull?.let { lastDebugSql = it }
                        decElem["cbResult"]?.jsonPrimitive?.contentOrNull?.let { lastCbResult = it }
                        decElem["count"]?.jsonPrimitive?.intOrNull?.let { lastCount = it }
                        val listElem = decElem["list"] ?: decElem["data"]
                        if (listElem != null) {
                            jsonParser.decodeFromJsonElement<List<D_FOOD_MON>>(listElem)
                        } else {
                            emptyList()
                        }
                    } else if (decElem is JsonArray) {
                        jsonParser.decodeFromJsonElement<List<D_FOOD_MON>>(decElem)
                    } else {
                        emptyList()
                    }
                } else if (parsedElement.containsKey("list")) {
                    jsonParser.decodeFromJsonElement<List<D_FOOD_MON>>(parsedElement["list"]!!)
                } else {
                    emptyList()
                }
            } else if (parsedElement is JsonArray) {
                jsonParser.decodeFromJsonElement<List<D_FOOD_MON>>(parsedElement)
            } else {
                emptyList()
            }

            KitLog.i("MenuApiClient", "Loaded ${resultList.size} dishes | SQL: $lastDebugSql | cbResult: $lastCbResult")
            resultList
        }.onFailure { err ->
            KitLog.e("MenuApiClient", "Failed to getListMonDichVu: ${err.message}", err)
        }
    }

    /**
     * Nạp chồng tìm kiếm theo tên món tiện lợi
     */
    suspend fun getListMonDichVu(search: String): Result<List<D_FOOD_MON>> =
        getListMonDichVu(D_FOOD_MON(tenFood = search, tagNhom = "CAFE"))

    /**
     * Thêm món / dịch vụ mới lên máy chủ từ điện thoại
     */
    suspend fun themMonDichVu(
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = 0L,
        slTonDauKy: Double = 0.0,
        slToiThieu: Double = 0.0,
        tenNcc: String = "",
        quanLyTon: Int = 1,
        giaDong: Boolean = false,
        hinhAnh: String = "",
        danhSachCa: List<D_FOOD_MON_CA> = emptyList()
    ): Result<Boolean> {
        return runCatching {
            val actor = SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.themMonDichVu(
                    maFood = maFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = donGia,
                    loai = loai,
                    ghiChu = ghiChu,
                    khungGio = khungGio,
                    giaVon = giaVon,
                    slTonDauKy = slTonDauKy,
                    slToiThieu = slToiThieu,
                    tenNcc = tenNcc,
                    quanLyTon = quanLyTon,
                    giaDong = giaDong,
                    hinhAnh = hinhAnh,
                    danhSachCa = danhSachCa,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    actorName = actor?.tenNhanVien.orEmpty()
                )
                if (ok) {
                    PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
                    if (AppConfig.isShopMode) PosChangeBus.bump(PosChangeBus.SCOPE_KHO, remote = false)
                }
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "themMonDichVu",
                    buildJsonObject {
                        put("maFood", maFood)
                        put("tenFood", tenFood)
                        put("dviTinh", dviTinh)
                        put("donGia", donGia)
                        put("loai", loai)
                        put("ghiChu", ghiChu)
                        put("khungGio", khungGio)
                        put("giaVon", giaVon)
                        put("slTonDauKy", slTonDauKy)
                        put("slToiThieu", slToiThieu)
                        put("tenNcc", tenNcc)
                        put("quanLyTon", quanLyTon)
                        put("giaDong", giaDong)
                        put("hinhAnh", hinhAnh)
                        if (danhSachCa.isNotEmpty()) {
                            put("danhSachCa", PosJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(D_FOOD_MON_CA.serializer()), danhSachCa))
                        }
                        put("actorUsername", actor?.tenDangNhap.orEmpty())
                        put("actorName", actor?.tenNhanVien.orEmpty())
                    }
                )
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val idFood = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/mon_dich_vu/$idFood", baseUrl)
                val payload = buildJsonObject {
                    put("idFood", idFood)
                    put("ID_FOOD", idFood)
                    put("maFood", maFood.ifBlank { "M$idFood" })
                    put("MA_FOOD", maFood.ifBlank { "M$idFood" })
                    put("tenFood", tenFood)
                    put("TEN_FOOD", tenFood)
                    put("dviTinh", dviTinh)
                    put("DVI_TINH", dviTinh)
                    put("donGia", donGia)
                    put("DON_GIA", donGia)
                    put("loai", loai)
                    put("LOAI", loai)
                    put("ghiChu", ghiChu)
                    put("GHI_CHU", ghiChu)
                    put("tagNhom", "CAFE")
                    put("TAG_NHOM", "CAFE")
                    put("favourite", 0)
                    put("khungGio", if (khungGio) 1 else 0)
                    put("KHUNG_GIO", if (khungGio) 1 else 0)
                    put("giaDong", if (giaDong) 1 else 0)
                    put("GIA_DONG", if (giaDong) 1 else 0)
                    if (khungGio && danhSachCa.isNotEmpty()) {
                        put("danhSachCa", jsonParser.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(D_FOOD_MON_CA.serializer()), danhSachCa))
                    }
                }
                val response = client.put(url) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
                response.status.isSuccess()
            } else {
                val response = client.post(AppConfig.Endpoints.themMonDichVu(baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        ThemSuaMonRequest(
                            maFood = maFood,
                            tenFood = tenFood,
                            dviTinh = dviTinh,
                            donGia = donGia,
                            loai = loai,
                            ghiChu = ghiChu,
                            khungGio = khungGio,
                            giaDong = giaDong,
                            danhSachCa = if (khungGio) danhSachCa else emptyList()
                        )
                    )
                }
                response.status.isSuccess()
            }
        }
    }

    /**
     * Sửa món / dịch vụ đã có trên máy chủ
     */
    suspend fun suaMonDichVu(
        idFood: Long,
        maFood: String = "",
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        loai: String = "Nước uống / Giải khát",
        ghiChu: String = "",
        khungGio: Boolean = false,
        giaVon: Long = -1L,
        slToiThieu: Double = -1.0,
        tenNcc: String? = null,
        quanLyTon: Int = -1,
        giaDong: Boolean = false,
        hinhAnh: String? = null,
        danhSachCa: List<D_FOOD_MON_CA>? = null
    ): Result<Boolean> {
        return runCatching {
            val actor = SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.suaMonDichVu(
                    idFood = idFood,
                    maFood = maFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = donGia,
                    loai = loai,
                    ghiChu = ghiChu,
                    khungGio = khungGio,
                    giaVon = giaVon,
                    slToiThieu = slToiThieu,
                    tenNcc = tenNcc,
                    quanLyTon = quanLyTon,
                    giaDong = giaDong,
                    hinhAnh = hinhAnh,
                    danhSachCa = danhSachCa,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "suaMonDichVu",
                    buildJsonObject {
                        put("idFood", idFood)
                        put("maFood", maFood)
                        put("tenFood", tenFood)
                        put("dviTinh", dviTinh)
                        put("donGia", donGia)
                        put("loai", loai)
                        put("ghiChu", ghiChu)
                        put("khungGio", khungGio)
                        put("giaVon", giaVon)
                        put("slToiThieu", slToiThieu)
                        if (tenNcc != null) put("tenNcc", tenNcc)
                        put("quanLyTon", quanLyTon)
                        put("giaDong", giaDong)
                        if (hinhAnh != null) put("hinhAnh", hinhAnh)
                        if (danhSachCa != null) {
                            put("danhSachCa", PosJson.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(D_FOOD_MON_CA.serializer()), danhSachCa))
                        }
                        put("actorUsername", actor?.tenDangNhap.orEmpty())
                    }
                )
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/mon_dich_vu/$idFood", baseUrl)
                val payload = buildJsonObject {
                    put("idFood", idFood)
                    put("ID_FOOD", idFood)
                    put("maFood", maFood.ifBlank { "M$idFood" })
                    put("MA_FOOD", maFood.ifBlank { "M$idFood" })
                    put("tenFood", tenFood)
                    put("TEN_FOOD", tenFood)
                    put("dviTinh", dviTinh)
                    put("DVI_TINH", dviTinh)
                    put("donGia", donGia)
                    put("DON_GIA", donGia)
                    put("loai", loai)
                    put("LOAI", loai)
                    put("ghiChu", ghiChu)
                    put("GHI_CHU", ghiChu)
                    put("khungGio", if (khungGio) 1 else 0)
                    put("KHUNG_GIO", if (khungGio) 1 else 0)
                    put("giaDong", if (giaDong) 1 else 0)
                    put("GIA_DONG", if (giaDong) 1 else 0)
                    if (!khungGio) {
                        put("danhSachCa", buildJsonArray {})
                    } else if (danhSachCa != null) {
                        put("danhSachCa", jsonParser.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(D_FOOD_MON_CA.serializer()), danhSachCa))
                    }
                }
                val response = client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
                response.status.isSuccess()
            } else {
                val response = client.post(AppConfig.Endpoints.suaMonDichVu(baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        ThemSuaMonRequest(
                            idFood = idFood,
                            maFood = maFood,
                            tenFood = tenFood,
                            dviTinh = dviTinh,
                            donGia = donGia,
                            loai = loai,
                            ghiChu = ghiChu,
                            khungGio = khungGio,
                            giaDong = giaDong,
                            danhSachCa = if (khungGio) (danhSachCa ?: emptyList()) else emptyList()
                        )
                    )
                }
                val raw = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    val errorMsg = runCatching {
                        jsonParser.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.content
                    }.getOrNull() ?: "Không thể cập nhật món!"
                    throw Exception(errorMsg)
                }
                true
            }
        }
    }

    /**
     * Xóa món / dịch vụ:
     * - Trên Firebase: Kiểm tra món có đang được gọi trong bàn/sân hoặc là món mặc định không trước khi xóa.
     * - Trên Spring Boot: Máy chủ sẽ kiểm tra ràng buộc D_FOOD_HDON_CTIET và D_FOOD_KHOACH_CTIET.
     */
    suspend fun xoaMonDichVu(idFood: Long): Result<Boolean> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.xoaMonDichVu(idFood)
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "xoaMonDichVu",
                    buildJsonObject { put("idFood", idFood) }
                )
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                // 1. Kiểm tra xem món có đang được sử dụng trong bất kỳ bàn / sân / hóa đơn nào trên Firebase không
                val urlChiTiet = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon", baseUrl)
                val respChiTiet = client.get(urlChiTiet)
                val rawChiTiet = respChiTiet.bodyAsText().trim()
                if (rawChiTiet.isNotEmpty() && rawChiTiet != "null") {
                    val element = jsonParser.parseToJsonElement(rawChiTiet)
                    if (isFoodInJsonObject(element, idFood)) {
                        throw Exception("Món này đã được gọi và đang sử dụng trong bàn/sân hoặc hóa đơn, không thể xóa!")
                    }
                }

                // 2. Kiểm tra lịch sử hóa đơn / hủy món trên Firebase
                for (historyPath in listOf("san_the_thao/lich_su_hoa_don", "san_the_thao/hoa_don", "san_the_thao/huy_mon")) {
                    val rawHist = runCatching {
                        client.get(AppConfig.Endpoints.firebaseShopPath(historyPath, baseUrl)).bodyAsText().trim()
                    }.getOrDefault("")
                    if (rawHist.isNotEmpty() && rawHist != "null") {
                        val elem = runCatching { jsonParser.parseToJsonElement(rawHist) }.getOrNull()
                        if (elem != null && isFoodInJsonObject(elem, idFood)) {
                            throw Exception("Món này đã phát sinh trong lịch sử hóa đơn bán hàng nên tuyệt đối không thể xóa!")
                        }
                    }
                }

                // 3. Kiểm tra xem món có đang được cài làm món mặc định của sân nào không
                val urlDanhSachSan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san", baseUrl)
                val respSan = client.get(urlDanhSachSan)
                val rawSan = respSan.bodyAsText().trim()
                if (rawSan.isNotEmpty() && rawSan != "null") {
                    val element = jsonParser.parseToJsonElement(rawSan)
                    if (isFoodDefaultInCourts(element, idFood)) {
                        throw Exception("Món này đang được cài đặt làm món mặc định của bàn/sân, không thể xóa!")
                    }
                }

                // 4. Nếu chưa từng sử dụng, tiến hành xóa trên Firebase
                val urlDel = AppConfig.Endpoints.xoaMonDichVu(idFood, baseUrl)
                val delResponse = client.delete(urlDel)
                if (!delResponse.status.isSuccess()) {
                    throw Exception("Lỗi xóa món trên Firebase (${delResponse.status.value})")
                }
                true
            } else {
                val urlDel = AppConfig.Endpoints.xoaMonDichVu(idFood, baseUrl)
                val delResponse = client.post(urlDel) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject {
                        put("idFood", idFood)
                    })
                }
                val raw = delResponse.bodyAsText()
                if (!delResponse.status.isSuccess()) {
                    val errorMsg = runCatching {
                        jsonParser.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.content
                    }.getOrNull() ?: "Không thể xóa món!"
                    throw Exception(errorMsg)
                }
                true
            }
        }
    }

    private fun isFoodInJsonObject(element: JsonElement, targetId: Long): Boolean {
        when (element) {
            is JsonObject -> {
                val idVal = element["idFood"]?.jsonPrimitive?.longOrNull
                    ?: element["ID_FOOD"]?.jsonPrimitive?.longOrNull
                    ?: element["id_food"]?.jsonPrimitive?.longOrNull
                if (idVal == targetId) return true

                for ((_, child) in element) {
                    if (isFoodInJsonObject(child, targetId)) return true
                }
            }
            is JsonArray -> {
                for (child in element) {
                    if (isFoodInJsonObject(child, targetId)) return true
                }
            }
            else -> {}
        }
        return false
    }

    private fun isFoodDefaultInCourts(element: JsonElement, targetId: Long): Boolean {
        when (element) {
            is JsonObject -> {
                val idMd = element["idMonMdinh"]?.jsonPrimitive?.longOrNull
                    ?: element["ID_MON_MDINH"]?.jsonPrimitive?.longOrNull
                    ?: element["id_mon_mdinh"]?.jsonPrimitive?.longOrNull
                if (idMd == targetId) return true

                for ((_, child) in element) {
                    if (isFoodDefaultInCourts(child, targetId)) return true
                }
            }
            is JsonArray -> {
                for (child in element) {
                    if (isFoodDefaultInCourts(child, targetId)) return true
                }
            }
            else -> {}
        }
        return false
    }

    /**
     * Cập nhật trạng thái FAVOURITE (ghim/bỏ ghim món yêu thích lên đầu)
     */
    suspend fun updateMonFavourite(idFood: Long, favourite: Int): Result<Boolean> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.updateMonFavourite(idFood, favourite)
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "updateMonFavourite",
                    buildJsonObject {
                        put("idFood", idFood)
                        put("favourite", favourite)
                    }
                )
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/mon_dich_vu/$idFood", baseUrl)
                val response = client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject {
                        put("favourite", favourite)
                        put("FAVOURITE", favourite)
                    })
                }
                response.status.isSuccess()
            } else {
                val url = AppConfig.Endpoints.updateMonFavourite(idFood, baseUrl)
                val response = client.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject {
                        put("favourite", favourite)
                    })
                }
                response.status.isSuccess()
            }
        }
    }
}
