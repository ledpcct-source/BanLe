package com.kitsoft.quanlysan.data.network

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.lan.*
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.model.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*

@Serializable
data class MoSanRequest(
    val tenKhach: String = "",
    val sdt: String = "",
    val gioBd: String = "",
    val idKhang: Long = 0,
    val ghiChu: String = "",
    val username: String = "MobilePOS"
)

@Serializable
data class ThemMonRequest(
    val idHdon: Long,
    val idFood: Long = 0,
    val idHanghoa: Long = idFood,
    val tenFood: String = "",
    val tenHanghoa: String = tenFood,
    val dviTinh: String = "",
    val dvt: String = dviTinh,
    val donGia: Double = 0.0,
    val soLuong: Double = 1.0,
    val ghiChu: String = ""
)

@Serializable
data class XoaMonRequest(
    val idHdCt: Long,
    val idChitiet: Long = idHdCt,
    val idHdon: Long,
    val thanhTien: Long = 0
)

@Serializable
data class ThayDoiSoLuongRequest(
    val idHdCt: Long,
    val idChitiet: Long = idHdCt,
    val idHdon: Long,
    val delta: Int,
    val thanhTien: Long = 0
)

@Serializable
data class DatSanRequest(
    val idBan: Long,
    val tenKhach: String,
    val sdt: String = "",
    val ngay: String = "",
    val gioBd: String = "",
    val gioKt: String = "",
    val ghiChu: String = "",
    val username: String = "MobilePOS"
)

class SanApiClient(
    var baseUrl: String = AppConfig.baseUrl
) {
    @kotlin.concurrent.Volatile
    var lastDebugResponse: String = ""

    private val jsonParser = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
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
            com.kitsoft.quanlysan.data.SessionManager.applyAuthHeader(this)
        }
    }

    suspend fun getDanhSachSan(
        loaiSan: String = "TAT_CA",
        tinhTrang: String = "TAT_CA",
        sort: String = "STT",
        search: String = ""
    ): Result<List<D_FOOD_BAN>> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val localList = LocalSqliteService.getDanhSachSan(loaiSan, tinhTrang, search)
                lastDebugResponse = "[SQLite Cục bộ] Đã đọc ${localList.size} bàn/sân từ quanlysan_offline.db"
                return@runCatching localList
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                if (PosOutbox.count > 0) PosOutbox.flush()
                return@runCatching try {
                    val elem = PosLanClient.call(
                        "getDanhSachSan",
                        buildJsonObject {
                            put("loaiSan", loaiSan)
                            put("tinhTrang", tinhTrang)
                            put("search", search)
                        }
                    )
                    val list = PosJson.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(D_FOOD_BANSerializer),
                        elem
                    )
                    if (loaiSan == "TAT_CA" && tinhTrang == "TAT_CA" && search.isBlank()) {
                        PosLanOfflineCache.saveSans(list)
                    }
                    runCatching {
                        val paidObj = PosLanClient.call("getTodayPaidSummary", buildJsonObject {}).jsonObject
                        PosLanOfflineCache.savePaidSummary(
                            paidObj["paidGio"]?.jsonPrimitive?.longOrNull ?: 0L,
                            paidObj["paidDv"]?.jsonPrimitive?.longOrNull ?: 0L,
                            paidObj["paidCount"]?.jsonPrimitive?.intOrNull ?: 0
                        )
                    }
                    lastDebugResponse = "[Máy quầy ${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}] Đã nhận ${list.size} bàn/sân"
                    list
                } catch (e: PosOfflineException) {
                    val cached = PosLanOfflineCache.loadSans().filter { san ->
                        val matchLoai = (loaiSan == "TAT_CA") || san.loaiSanStr.equals(loaiSan, ignoreCase = true)
                        val matchStatus = (tinhTrang == "TAT_CA") || san.tinhTrangStr.equals(tinhTrang, ignoreCase = true)
                        val matchSearch = search.isBlank() ||
                            san.tenBan.contains(search, ignoreCase = true) ||
                            san.khachDangThue.contains(search, ignoreCase = true) ||
                            san.tenKvuc.contains(search, ignoreCase = true)
                        matchLoai && matchStatus && matchSearch
                    }
                    lastDebugResponse = "[Mất kết nối Máy quầy] Đang hiển thị ${cached.size} bàn từ bộ nhớ tạm"
                    if (cached.isEmpty()) throw e else cached
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.danhSachSan(baseUrl)
                val httpResponse = client.get(url)
                val rawText = httpResponse.bodyAsText().trim()
                lastDebugResponse = "[GET Firebase danh-sach-san] (HTTP ${httpResponse.status.value})\n$rawText"
                if (!httpResponse.status.isSuccess()) {
                    throw Exception("Lỗi kết nối Firebase (${httpResponse.status.value})")
                }
                if (rawText.isEmpty() || rawText == "null") {
                    return@runCatching emptyList()
                }

                val jsonElement = jsonParser.parseToJsonElement(rawText)
                val list = mutableListOf<D_FOOD_BAN>()
                when (jsonElement) {
                    is JsonArray -> {
                        jsonElement.forEach { item ->
                            if (item !is JsonNull) {
                                runCatching {
                                    list.add(jsonParser.decodeFromJsonElement(D_FOOD_BANSerializer, item))
                                }
                            }
                        }
                    }
                    is JsonObject -> {
                        jsonElement.values.forEach { item ->
                            if (item !is JsonNull) {
                                runCatching {
                                    list.add(jsonParser.decodeFromJsonElement(D_FOOD_BANSerializer, item))
                                }
                            }
                        }
                    }
                    else -> {}
                }

                list.filter { san ->
                    val matchLoai = (loaiSan == "TAT_CA") || san.loaiSanStr.equals(loaiSan, ignoreCase = true)
                    val matchStatus = (tinhTrang == "TAT_CA") || san.tinhTrangStr.equals(tinhTrang, ignoreCase = true)
                    val matchSearch = search.isBlank() ||
                            san.tenBan.contains(search, ignoreCase = true) ||
                            san.khachDangThue.contains(search, ignoreCase = true) ||
                            san.tenKvuc.contains(search, ignoreCase = true)
                    matchLoai && matchStatus && matchSearch
                }.sortedWith(compareBy({ it.stt }, { it.idBan }))
            } else {
                val fullUrl = AppConfig.Endpoints.danhSachSan(baseUrl)
                val response: List<D_FOOD_BAN> = client.get(fullUrl) {
                    parameter("loaiSan", loaiSan)
                    parameter("tinhTrang", tinhTrang)
                    parameter("sort", sort)
                    if (search.isNotBlank()) parameter("search", search)
                }.body()
                lastDebugResponse = "[GET LAN danh-sach-san]\nURL: $fullUrl\nTrạng thái: 200 OK | Đã nhận: ${response.size} sân"
                response
            }
        }.onFailure { err ->
            lastDebugResponse = "[GET danh-sach-san LỖI]: ${err.message}"
        }
    }

    suspend fun themSan(
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = ""
    ): Result<Boolean> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.themSan(
                    tenBan = tenBan,
                    loaiSan = loaiSan,
                    kichThuoc = kichThuoc,
                    soCho = soCho,
                    donGiaGio = donGiaGio,
                    idMonMdinh = idMonMdinh,
                    tenMonMdinh = tenMonMdinh,
                    tenKvuc = tenKvuc,
                    viTri = viTri,
                    stt = stt,
                    isMangVe = isMangVe,
                    ghiChu = ghiChu
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite INSERT danh_sach_san] Đã lưu '$tenBan' vào máy cục bộ"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("tenBan", tenBan)
                    put("loaiSan", loaiSan)
                    put("kichThuoc", kichThuoc)
                    put("soCho", soCho)
                    put("donGiaGio", donGiaGio)
                    put("idMonMdinh", idMonMdinh)
                    put("tenMonMdinh", tenMonMdinh)
                    put("tenKvuc", tenKvuc)
                    put("viTri", viTri)
                    put("stt", stt)
                    put("isMangVe", isMangVe)
                    put("ghiChu", ghiChu)
                }
                return@runCatching try {
                    PosLanClient.call("themSan", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    PosOutbox.enqueue(PosOutboxItem(rid, "themSan", args, 0L, Clock.System.now().toEpochMilliseconds(), "Thêm $tenBan"))
                    true
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val cleanMaQuan = (com.kitsoft.quanlysan.data.SessionManager.savedMaQuan.ifBlank { AppConfig.maQuan }).uppercase().ifBlank { "QUAN01" }
                val newIdBan = Clock.System.now().toEpochMilliseconds()
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san/$newIdBan", baseUrl)
                val courtPayload = buildJsonObject {
                    put("idBan", newIdBan)
                    put("id_BAN", newIdBan)
                    put("ID_BAN", newIdBan)
                    put("tenBan", tenBan)
                    put("ten_BAN", tenBan)
                    put("TEN_BAN", tenBan)
                    put("loaiSan", loaiSan)
                    put("loai_SAN", loaiSan)
                    put("LOAI_SAN", loaiSan)
                    put("kichThuoc", kichThuoc)
                    put("soCho", soCho)
                    put("donGiaGio", donGiaGio)
                    put("don_GIA_GIO", donGiaGio)
                    put("DON_GIA_GIO", donGiaGio)
                    put("tinhTrang", "TRONG")
                    put("tinh_TRANG", "TRONG")
                    put("TINH_TRANG", "TRONG")
                    put("idHdonHienTai", 0L)
                    put("id_HDON_HIEN_TAI", 0L)
                    put("khachDangThue", "")
                    put("khach_DANG_THUE", "")
                    put("sdtKhach", "")
                    put("sdt_KHACH_HIEN_TAI", "")
                    put("tgBatDau", "")
                    put("tg_BAT_DAU_HIEN_TAI", "")
                    put("thoiGianDaChoi", "")
                    put("thoi_GIAN_DA_CHOI", "")
                    put("soLuongMon", 0)
                    put("so_LUONG_MON", 0)
                    put("tongTienTamTinh", 0L)
                    put("tong_TIEN_TAM_TINH", 0L)
                    put("idMonMdinh", idMonMdinh)
                    put("tenMonMdinh", tenMonMdinh)
                    put("monMacDinh", tenMonMdinh)
                    put("ten_MON_MDINH", tenMonMdinh)
                    put("tenKvuc", tenKvuc)
                    put("ten_KVUC", tenKvuc)
                    put("viTri", viTri)
                    put("stt", stt)
                    put("isMangVe", isMangVe)
                    put("is_MANGVE", isMangVe)
                    put("IS_MANGVE", isMangVe)
                    put("ghiChu", ghiChu)
                    put("maQuan", cleanMaQuan)
                }
                val response = client.put(url) {
                    contentType(ContentType.Application.Json)
                    setBody(courtPayload)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[PUT Firebase them-san] (HTTP ${response.status.value})\n$rawText"
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi lưu Firebase (HTTP ${response.status.value}): $rawText")
                }
                true
            } else {
                val payload = buildJsonObject {
                    put("tenBan", JsonPrimitive(tenBan))
                    put("loaiSan", JsonPrimitive(loaiSan))
                    put("kichThuoc", JsonPrimitive(kichThuoc))
                    put("soCho", JsonPrimitive(soCho))
                    put("donGiaGio", JsonPrimitive(donGiaGio))
                    put("idMonMdinh", JsonPrimitive(idMonMdinh))
                    put("tenMonMdinh", JsonPrimitive(tenMonMdinh))
                    put("tenKvuc", JsonPrimitive(tenKvuc))
                    put("viTri", JsonPrimitive(viTri))
                    put("stt", JsonPrimitive(stt))
                    put("isMangVe", JsonPrimitive(isMangVe))
                    put("ghiChu", JsonPrimitive(ghiChu))
                }
                val response = client.post(AppConfig.Endpoints.themSan(baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[POST them-san] (HTTP ${response.status.value})\n$rawText"
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi lưu sân máy chủ (HTTP ${response.status.value}): $rawText")
                }
                true
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST them-san LỖI]: ${err.message}"
        }
    }

    suspend fun suaSan(
        idBan: Long,
        tenBan: String,
        loaiSan: String,
        kichThuoc: String = "",
        soCho: Int = 4,
        donGiaGio: Long = 0,
        idMonMdinh: Long = 0,
        tenMonMdinh: String = "",
        tenKvuc: String = "",
        viTri: String = "",
        stt: Int = 0,
        isMangVe: Int = 0,
        ghiChu: String = ""
    ): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.suaSan(
                    idBan = idBan,
                    tenBan = tenBan,
                    loaiSan = loaiSan,
                    kichThuoc = kichThuoc,
                    soCho = soCho,
                    donGiaGio = donGiaGio,
                    idMonMdinh = idMonMdinh,
                    tenMonMdinh = tenMonMdinh,
                    tenKvuc = tenKvuc,
                    viTri = viTri,
                    stt = stt,
                    isMangVe = isMangVe,
                    ghiChu = ghiChu,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite UPDATE danh_sach_san] Đã cập nhật bàn #$idBan ('$tenBan')"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "suaSan",
                    buildJsonObject {
                        put("idBan", idBan)
                        put("tenBan", tenBan)
                        put("loaiSan", loaiSan)
                        put("kichThuoc", kichThuoc)
                        put("soCho", soCho)
                        put("donGiaGio", donGiaGio)
                        put("idMonMdinh", idMonMdinh)
                        put("tenMonMdinh", tenMonMdinh)
                        put("tenKvuc", tenKvuc)
                        put("viTri", viTri)
                        put("stt", stt)
                        put("isMangVe", isMangVe)
                        put("ghiChu", ghiChu)
                    }
                )
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.suaSan(idBan, baseUrl)
                val patchPayload = buildJsonObject {
                    put("tenBan", tenBan)
                    put("ten_BAN", tenBan)
                    put("TEN_BAN", tenBan)
                    put("loaiSan", loaiSan)
                    put("loai_SAN", loaiSan)
                    put("LOAI_SAN", loaiSan)
                    put("kichThuoc", kichThuoc)
                    put("soCho", soCho)
                    put("donGiaGio", donGiaGio)
                    put("don_GIA_GIO", donGiaGio)
                    put("DON_GIA_GIO", donGiaGio)
                    put("idMonMdinh", idMonMdinh)
                    put("id_MON_MDINH", idMonMdinh)
                    put("tenMonMdinh", tenMonMdinh)
                    put("monMacDinh", tenMonMdinh)
                    put("ten_MON_MDINH", tenMonMdinh)
                    put("tenKvuc", tenKvuc)
                    put("ten_KVUC", tenKvuc)
                    put("viTri", viTri)
                    put("stt", stt)
                    put("isMangVe", isMangVe)
                    put("is_MANGVE", isMangVe)
                    put("IS_MANGVE", isMangVe)
                    put("ghiChu", ghiChu)
                }
                val response = client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(patchPayload)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[PATCH Firebase sua-san] (HTTP ${response.status.value})\n$rawText"
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi cập nhật bàn trên Firebase (HTTP ${response.status.value}): $rawText")
                }
                true
            } else {
                val payload = buildJsonObject {
                    put("idBan", JsonPrimitive(idBan))
                    put("tenBan", JsonPrimitive(tenBan))
                    put("loaiSan", JsonPrimitive(loaiSan))
                    put("kichThuoc", JsonPrimitive(kichThuoc))
                    put("soCho", JsonPrimitive(soCho))
                    put("donGiaGio", JsonPrimitive(donGiaGio))
                    put("idMonMdinh", JsonPrimitive(idMonMdinh))
                    put("tenMonMdinh", JsonPrimitive(tenMonMdinh))
                    put("tenKvuc", JsonPrimitive(tenKvuc))
                    put("viTri", JsonPrimitive(viTri))
                    put("stt", JsonPrimitive(stt))
                    put("isMangVe", JsonPrimitive(isMangVe))
                    put("ghiChu", JsonPrimitive(ghiChu))
                }
                val response = client.post(AppConfig.Endpoints.suaSan(idBan, baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(payload)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[POST sua-san] (HTTP ${response.status.value})\n$rawText"
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi cập nhật bàn trên máy chủ (HTTP ${response.status.value}): $rawText")
                }
                true
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST sua-san LỖI]: ${err.message}"
        }
    }

    suspend fun xoaSan(idBan: Long): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.xoaSan(
                    idBan = idBan,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite DELETE danh_sach_san] Đã xóa bàn #$idBan"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call("xoaSan", buildJsonObject { put("idBan", idBan) })
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val courtUrl = AppConfig.Endpoints.xoaSan(idBan, baseUrl)
                val courtRaw = client.get(courtUrl).bodyAsText().trim()
                if (courtRaw.isNotEmpty() && courtRaw != "null") {
                    val existing = runCatching { jsonParser.decodeFromString(D_FOOD_BANSerializer, courtRaw) }.getOrNull()
                    if (existing != null && existing.tinhTrangStr == "DANG_THUE") {
                        throw Exception("[${existing.tenBan}] đang mở phục vụ khách, tuyệt đối không thể xóa!")
                    }
                    if (existing != null && existing.tinhTrangStr == "DAT_TRUOC") {
                        throw Exception("[${existing.tenBan}] đang có lịch khách đặt trước, không thể xóa!")
                    }
                }
                val ctRaw = client.get(AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan", baseUrl)).bodyAsText().trim()
                if (ctRaw.isNotEmpty() && ctRaw != "null" && ctRaw != "{}" && ctRaw != "[]") {
                    throw Exception("Bàn/sân này đã có dữ liệu món phát sinh, không thể xóa!")
                }
                val delRes = client.delete(courtUrl)
                if (!delRes.status.isSuccess()) {
                    throw Exception("Lỗi xóa bàn trên Firebase (HTTP ${delRes.status.value})")
                }
                true
            } else {
                val response = client.post(AppConfig.Endpoints.xoaSan(idBan, baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("idBan", idBan) })
                }
                val rawText = response.bodyAsText()
                if (!response.status.isSuccess()) {
                    val errMsg = runCatching {
                        jsonParser.parseToJsonElement(rawText).jsonObject["error"]?.jsonPrimitive?.content
                    }.getOrNull() ?: "Không thể xóa bàn/sân (HTTP ${response.status.value})"
                    throw Exception(errMsg)
                }
                true
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST xoa-san LỖI]: ${err.message}"
        }
    }

    suspend fun getListMonDichVu(): Result<List<D_FOOD_MON>> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                return@runCatching LocalSqliteService.getListMonDichVu()
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                return@runCatching try {
                    val elem = PosLanClient.call("getListMonDichVu", buildJsonObject {})
                    val list = PosJson.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(D_FOOD_MONSerializer),
                        elem
                    )
                    PosLanOfflineCache.saveMenus(list)
                    list
                } catch (e: PosOfflineException) {
                    PosLanOfflineCache.loadMenus()
                }
            }
            val response: List<D_FOOD_MON> = client.get(AppConfig.Endpoints.monDichVu(baseUrl)).body()
            response
        }
    }

    suspend fun moSan(
        idBan: Long,
        tenKhach: String,
        sdt: String,
        gioBd: String = ""
    ): Result<Long> {
        return runCatching {
            KitLog.d("SanApiClient", "[moSan] Bắt đầu mở sân idBan=$idBan, tenKhach='$tenKhach', sdt='$sdt', gioBd='$gioBd', serverType=${AppConfig.serverType}")
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val hdonId = LocalSqliteService.moSan(
                    idBan = idBan,
                    tenKhach = tenKhach,
                    sdt = sdt,
                    gioBd = gioBd,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    actorName = actor?.tenNhanVien.orEmpty()
                )
                PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite moSan] idBan=$idBan -> idHdon=$hdonId"
                return@runCatching hdonId
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idBan", idBan)
                    put("tenKhach", tenKhach)
                    put("sdt", sdt)
                    put("gioBd", gioBd)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                    put("actorName", actor?.tenNhanVien.orEmpty())
                }
                return@runCatching try {
                    PosLanClient.call("moSan", args, rid).jsonPrimitive.longOrNull ?: idBan
                } catch (e: PosOfflineException) {
                    if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)) {
                        throw Exception("Tài khoản của bạn không có quyền mở bàn/đơn!")
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "moSan", args, idBan, Clock.System.now().toEpochMilliseconds(), "Mở bàn #$idBan"))
                    PosLanOfflineCache.applyOfflineMoSan(idBan, tenKhach, sdt, gioBd)
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.moSan(idBan, baseUrl)
                val newHdonId = Clock.System.now().toEpochMilliseconds()
                val updateObj = buildJsonObject {
                    put("trangThai", 1)
                    put("tinhTrang", "DANG_THUE")
                    put("tinh_TRANG", "DANG_THUE")
                    put("TINH_TRANG", "DANG_THUE")
                    put("idHdonHienTai", newHdonId)
                    put("id_HDON_HIEN_TAI", newHdonId)
                    put("ID_HDON_HIEN_TAI", newHdonId)
                    put("thoiGianBatDau", gioBd)
                    put("tgBatDau", gioBd)
                    put("tg_BAT_DAU_HIEN_TAI", gioBd)
                    put("thoiGianDaChoi", "00:01")
                    put("thoi_GIAN_DA_CHOI", "00:01")
                    put("tenKhach", tenKhach)
                    put("khachDangThue", tenKhach)
                    put("khach_DANG_THUE", tenKhach)
                    put("sdtKhach", sdt)
                    put("sdt_KHACH_HIEN_TAI", sdt)
                }
                val response = client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(updateObj)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[PATCH Firebase mo-san] (HTTP ${response.status.value})\n$rawText"
                KitLog.i("SanApiClient", "[Firebase moSan] Thành công: idBan=$idBan -> newHdonId=$newHdonId (HTTP ${response.status.value})")
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi mở sân Firebase (${response.status.value}): $rawText")
                }
                newHdonId
            } else {
                val response = client.post(AppConfig.Endpoints.moSan(idBan, baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(MoSanRequest(tenKhach = tenKhach, sdt = sdt, gioBd = gioBd))
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[POST mo-san] (HTTP ${response.status.value})\n$rawText"
                KitLog.i("SanApiClient", "[Spring moSan] (HTTP ${response.status.value}): $rawText")
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi mở sân máy chủ (HTTP ${response.status.value}): $rawText")
                }
                var parsedHdon = 0L
                runCatching {
                    val elem = jsonParser.parseToJsonElement(rawText)
                    if (elem is JsonObject) {
                        parsedHdon = elem["idHdon"]?.jsonPrimitive?.longOrNull
                            ?: elem["idHdonHienTai"]?.jsonPrimitive?.longOrNull
                            ?: elem["data"]?.let {
                                if (it is JsonObject) {
                                    it["idHdonHienTai"]?.jsonPrimitive?.longOrNull ?: it["idHdon"]?.jsonPrimitive?.longOrNull
                                } else null
                            } ?: 0L
                    }
                }
                if (parsedHdon <= 0L) parsedHdon = idBan
                KitLog.i("SanApiClient", "[Spring moSan] idBan=$idBan -> parsed idHdon=$parsedHdon")
                parsedHdon
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST mo-san LỖI]: ${err.message}"
            KitLog.e("SanApiClient", "[moSan] Thất bại bàn $idBan", err)
        }
    }

    suspend fun themMon(
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Int,
        idBan: Long = 0L,
        ghiChu: String = "",
        soLuongDouble: Double = soLuong.toDouble()
    ): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.MAY_QUAY) {
                val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
                if (idBan <= 0L && idHdon <= 0L) {
                    throw IllegalStateException("Chưa mở $unitLabel (thiếu mã hóa đơn) — không thể thêm món!")
                }
            }
            val targetHdon = if (idHdon > 0L) idHdon else if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.MAY_QUAY) 0L else if (idBan > 0L) idBan else Clock.System.now().toEpochMilliseconds()
            val targetBan = if (idBan > 0L) idBan else if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.MAY_QUAY) 0L else targetHdon
            KitLog.d("SanApiClient", "[themMon] Bắt đầu: idBan=$targetBan, idHdon=$targetHdon, idFood=$idFood, tenFood='$tenFood', soLuong=$soLuong, donGia=$donGia")
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.themMon(
                    idHdon = targetHdon,
                    idFood = idFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = donGia,
                    soLuong = soLuong,
                    idBan = targetBan,
                    ghiChu = ghiChu,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    soLuongDouble = soLuongDouble
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite themMon] Đã lưu '$tenFood' x$soLuong cho bàn $targetBan"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idHdon", targetHdon)
                    put("idFood", idFood)
                    put("tenFood", tenFood)
                    put("dviTinh", dviTinh)
                    put("donGia", donGia)
                    put("soLuong", soLuong)
                    put("soLuongDouble", soLuongDouble)
                    put("idBan", targetBan)
                    put("ghiChu", ghiChu)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                    put("actorName", actor?.tenNhanVien.orEmpty())
                }
                return@runCatching try {
                    PosLanClient.call("themMon", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.MO_BAN_GOI_MON)) {
                        throw Exception("Tài khoản của bạn không có quyền gọi thêm món/hàng!")
                    }
                    val cachedSan = PosLanOfflineCache.loadSans().firstOrNull { it.idBan == targetBan }
                    if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) {
                        val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
                        throw IllegalStateException("${cachedSan?.tenBan ?: unitLabel} chưa mở! Vui lòng mở $unitLabel trước khi chọn món.")
                    }
                    if (AppConfig.isShopMode &&
                        com.kitsoft.quanlysan.config.OperatingMode.demTon &&
                        com.kitsoft.quanlysan.config.OperatingMode.chanBanHetHang
                    ) {
                        val cachedMon = PosLanOfflineCache.loadMenus().firstOrNull { it.idFood == idFood }
                        if (cachedMon != null && cachedMon.coQuanLyTon && cachedMon.slTon <= 0.0) {
                            throw Exception("Mặt hàng '$tenFood' đã HẾT HÀNG, không thể bán!")
                        }
                    }
                    val offlineHdon = cachedSan.idHdonHienTai
                    val safeArgs = buildJsonObject {
                        args.forEach { (k, v) -> put(k, if (k == "idHdon") JsonPrimitive(offlineHdon) else v) }
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "themMon", safeArgs, targetBan, Clock.System.now().toEpochMilliseconds(), "+$soLuong $tenFood"))
                    PosLanOfflineCache.applyOfflineThemMon(targetBan, offlineHdon, idFood, tenFood, dviTinh, donGia, soLuong, ghiChu)
                    true
                }
            }

            if (AppConfig.serverType == ServerType.FIREBASE) {
                val idChitiet = Clock.System.now().toEpochMilliseconds()
                val item = buildJsonObject {
                    put("idHdCt", idChitiet)
                    put("id_HDON_CTIET", idChitiet)
                    put("idChitiet", idChitiet)
                    put("id_chitiet", idChitiet)
                    put("idHdon", targetHdon)
                    put("id_HDON", targetHdon)
                    put("idFood", idFood)
                    put("id_FOOD", idFood)
                    put("idHanghoa", idFood)
                    put("id_hanghoa", idFood)
                    put("tenFood", tenFood)
                    put("ten_FOOD", tenFood)
                    put("tenHanghoa", tenFood)
                    put("dviTinh", dviTinh)
                    put("dvi_TINH", dviTinh)
                    put("dvt", dviTinh)
                    put("soLuong", soLuong)
                    put("so_LUONG", soLuong)
                    put("donGia", donGia)
                    put("don_GIA", donGia)
                    put("thanhTien", soLuong * donGia)
                    put("thanh_TIEN", soLuong * donGia)
                    put("ghiChu", ghiChu)
                }

                // Lưu vào đường dẫn theo targetHdon (idFood làm key để tránh trùng lặp)
                val urlHdon = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$idFood", baseUrl)
                val responseHdon = client.put(urlHdon) {
                    contentType(ContentType.Application.Json)
                    setBody(item)
                }
                val rawTextHdon = responseHdon.bodyAsText()
                KitLog.d("SanApiClient", "[Firebase themMon] PUT $urlHdon -> HTTP ${responseHdon.status.value}: $rawTextHdon")

                // Nếu targetBan khác targetHdon, lưu đồng thời vào đường dẫn theo targetBan
                if (targetBan > 0 && targetBan != targetHdon) {
                    val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetBan/$idFood", baseUrl)
                    client.put(urlBan) {
                        contentType(ContentType.Application.Json)
                        setBody(item)
                    }
                }

                // Cập nhật tóm tắt số lượng món và tiền tạm tính trên sân ở Firebase
                runCatching {
                    val courtUrl = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san/$targetBan", baseUrl)
                    val allItemsRes = client.get(AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon", baseUrl))
                    val allText = allItemsRes.bodyAsText().trim()
                    var sumQty = soLuong
                    var sumMoney = soLuong * donGia
                    if (allText.isNotEmpty() && allText != "null") {
                        val elem = jsonParser.parseToJsonElement(allText)
                        if (elem is JsonObject) {
                            var tempQty = 0
                            var tempMoney = 0L
                            elem.values.forEach { v ->
                                if (v is JsonObject) {
                                    val q = v["soLuong"]?.jsonPrimitive?.doubleOrNull ?: v["so_LUONG"]?.jsonPrimitive?.doubleOrNull ?: 1.0
                                    val dg = v["donGia"]?.jsonPrimitive?.longOrNull ?: v["don_GIA"]?.jsonPrimitive?.longOrNull ?: 0L
                                    val tt = v["thanhTien"]?.jsonPrimitive?.longOrNull ?: v["thanh_TIEN"]?.jsonPrimitive?.longOrNull ?: (q * dg).toLong()
                                    tempQty += q.toInt()
                                    tempMoney += tt
                                }
                            }
                            if (tempQty > 0) {
                                sumQty = tempQty
                                sumMoney = tempMoney
                            }
                        }
                    }
                    client.patch(courtUrl) {
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject {
                            put("soLuongMon", sumQty)
                            put("so_LUONG_MON", sumQty)
                            put("tongTienTamTinh", sumMoney)
                            put("tong_TIEN_TAM_TINH", sumMoney)
                        })
                    }
                }

                if (!responseHdon.status.isSuccess()) {
                    throw Exception("Lỗi thêm món Firebase (${responseHdon.status.value}): $rawTextHdon")
                }
                true
            } else {
                val reqBody = ThemMonRequest(
                    idHdon = targetHdon,
                    idFood = idFood,
                    idHanghoa = idFood,
                    tenFood = tenFood,
                    tenHanghoa = tenFood,
                    dviTinh = dviTinh,
                    dvt = dviTinh,
                    donGia = donGia.toDouble(),
                    soLuong = soLuong.toDouble(),
                    ghiChu = ghiChu
                )
                val url = AppConfig.Endpoints.themMon(baseUrl)
                val response = client.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(reqBody)
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[POST them-mon] (HTTP ${response.status.value})\n$rawText"
                KitLog.i("SanApiClient", "[Spring themMon] POST $url -> HTTP ${response.status.value}: $rawText")
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi thêm món máy chủ (HTTP ${response.status.value}): $rawText")
                }
                true
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST them-mon LỖI]: ${err.message}"
            KitLog.e("SanApiClient", "[themMon] Thất bại món $tenFood (idFood=$idFood)", err)
        }
    }

    suspend fun getChiTietSan(idBan: Long): Result<ChiTietSanResponse> {
        return runCatching {
            KitLog.d("SanApiClient", "[getChiTietSan] Bắt đầu tải chi tiết cho idBan=$idBan, serverType=${AppConfig.serverType}")
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val detail = LocalSqliteService.getChiTietSan(idBan)
                lastDebugResponse = "[SQLite getChiTietSan] idBan=$idBan: ${detail.chiTietMon.size} món, tổng=${detail.tongTien}đ"
                return@runCatching detail
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                if (PosOutbox.count > 0) PosOutbox.flush()
                return@runCatching try {
                    val elem = PosLanClient.call("getChiTietSan", buildJsonObject { put("idBan", idBan) })
                    val detail = PosJson.decodeFromJsonElement(ChiTietSanResponseSerializer, elem)
                    PosLanOfflineCache.saveChiTiet(idBan, detail)
                    lastDebugResponse = "[Máy quầy getChiTietSan] idBan=$idBan: ${detail.chiTietMon.size} món"
                    detail
                } catch (e: PosOfflineException) {
                    val cached = PosLanOfflineCache.loadChiTiet(idBan)
                        ?: ChiTietSanResponse(san = PosLanOfflineCache.loadSans().firstOrNull { it.idBan == idBan })
                    lastDebugResponse = "[Mất kết nối Máy quầy] Hiển thị chi tiết tạm của bàn $idBan"
                    cached
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                // 1. Lấy thông tin sân từ Firebase để biết idHdonHienTai chính xác
                val courtUrl = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san/$idBan", baseUrl)
                val courtRes = client.get(courtUrl)
                val courtText = courtRes.bodyAsText().trim()
                var courtObj: D_FOOD_BAN? = null
                var idHdonCourt = 0L

                if (courtText.isNotEmpty() && courtText != "null") {
                    runCatching {
                        courtObj = jsonParser.decodeFromString(D_FOOD_BANSerializer, courtText)
                        idHdonCourt = courtObj?.idHdonHienTai ?: 0L
                    }
                }
                if (courtObj == null) {
                    courtObj = D_FOOD_BAN(idBan = idBan)
                }

                val itemsMap = mutableMapOf<Long, D_FOOD_HDON_CTIET>()

                // Helper để parse items từ json string
                fun parseItemsIntoMap(rawText: String) {
                    if (rawText.isBlank() || rawText == "null") return
                    runCatching {
                        val jsonElem = jsonParser.parseToJsonElement(rawText)
                        if (jsonElem is JsonObject) {
                            jsonElem.values.forEach { v ->
                                if (v !is JsonNull && v is JsonObject) {
                                    runCatching {
                                        val item = jsonParser.decodeFromJsonElement(D_FOOD_HDON_CTIETSerializer, v)
                                        val key = if (item.idFood > 0) item.idFood else item.idHdct
                                        if (key > 0 && !item.isDaHuy) itemsMap[key] = item
                                    }
                                }
                            }
                        } else if (jsonElem is JsonArray) {
                            jsonElem.forEach { v ->
                                if (v !is JsonNull && v is JsonObject) {
                                    runCatching {
                                        val item = jsonParser.decodeFromJsonElement(D_FOOD_HDON_CTIETSerializer, v)
                                        val key = if (item.idFood > 0) item.idFood else item.idHdct
                                        if (key > 0 && !item.isDaHuy) itemsMap[key] = item
                                    }
                                }
                            }
                        }
                    }
                }

                // 2. Tra cứu chi_tiet_mon/$idBan
                val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan", baseUrl)
                val resBan = client.get(urlBan)
                val rawBan = resBan.bodyAsText().trim()
                parseItemsIntoMap(rawBan)

                // 3. Tra cứu chi_tiet_mon/$idHdon nếu có idHdon khác idBan
                if (idHdonCourt > 0 && idHdonCourt != idBan) {
                    val urlHdon = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idHdonCourt", baseUrl)
                    val resHdon = client.get(urlHdon)
                    val rawHdon = resHdon.bodyAsText().trim()
                    parseItemsIntoMap(rawHdon)
                }

                val items = itemsMap.values.toList()
                val tienDichVu = items.sumOf { it.thanhTien }
                val tienGio = courtObj?.donGiaGio ?: 0L
                val tongTien = tienGio + tienDichVu

                KitLog.i("SanApiClient", "[Firebase getChiTietSan] idBan=$idBan (idHdon=$idHdonCourt): tìm thấy ${items.size} món, tổng tiền=$tongTien")
                ChiTietSanResponse(
                    san = courtObj,
                    chiTietMon = items,
                    tienDichVu = tienDichVu,
                    tienGio = tienGio,
                    tongTien = tongTien
                )
            } else {
                val url = AppConfig.Endpoints.chiTietSan(idBan, baseUrl)
                val httpResponse = client.get(url)
                val rawText = httpResponse.bodyAsText()
                lastDebugResponse = "[GET $url] (HTTP ${httpResponse.status.value})\n$rawText"
                KitLog.i("SanApiClient", "[Spring getChiTietSan] idBan=$idBan -> HTTP ${httpResponse.status.value}: $rawText")
                val parsed = jsonParser.decodeFromString<ChiTietSanResponse>(rawText)
                KitLog.i("SanApiClient", "[Spring getChiTietSan] Parse thành công: ${parsed.chiTietMon.size} món")
                parsed
            }
        }.onFailure { err ->
            lastDebugResponse = "[GET chi-tiet LỖI]: ${err.message}\n$lastDebugResponse"
            KitLog.e("SanApiClient", "[getChiTietSan] Thất bại cho idBan=$idBan", err)
        }
    }

    suspend fun thayDoiSoLuong(
        idHdCt: Long,
        idHdon: Long,
        delta: Int,
        thanhTien: Long = 0,
        idBan: Long = 0L,
        idFood: Long = 0L,
        newSoLuong: Double = -1.0,
        donGia: Long = -1L
    ): Result<Boolean> {
        return runCatching {
            KitLog.d("SanApiClient", "[thayDoiSoLuong] idHdCt=$idHdCt, idHdon=$idHdon, idBan=$idBan, idFood=$idFood, delta=$delta, newSoLuong=$newSoLuong, thanhTien=$thanhTien, donGia=$donGia")
            val targetHdon = if (idHdon > 0L) idHdon else if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.MAY_QUAY) 0L else if (idBan > 0L) idBan else 0L
            val itemKey = if (idFood > 0) idFood.toString() else idHdCt.toString()

            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.thayDoiSoLuong(
                    idHdCt = idHdCt,
                    idHdon = targetHdon,
                    delta = delta,
                    thanhTien = thanhTien,
                    idBan = idBan,
                    idFood = idFood,
                    newSoLuong = newSoLuong,
                    donGia = donGia,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite thayDoiSoLuong] idBan=$idBan, idFood=$idFood, sl=$newSoLuong"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idHdCt", idHdCt)
                    put("idHdon", targetHdon)
                    put("delta", delta)
                    put("thanhTien", thanhTien)
                    put("idBan", idBan)
                    put("idFood", idFood)
                    put("newSoLuong", newSoLuong)
                    put("donGia", donGia)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                }
                return@runCatching try {
                    PosLanClient.call("thayDoiSoLuong", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    if (delta < 0 && !com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                        throw Exception("Tài khoản của bạn không được cấp quyền giảm/xóa món đã gọi!")
                    }
                    if (idBan > 0L) {
                        val cachedSan = PosLanOfflineCache.loadSans().firstOrNull { it.idBan == idBan }
                        if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) {
                            val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
                            throw IllegalStateException("${cachedSan?.tenBan ?: unitLabel} chưa mở! Không thể thay đổi số lượng món.")
                        }
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "thayDoiSoLuong", args, idBan, Clock.System.now().toEpochMilliseconds(), "Đổi SL món #$idFood"))
                    PosLanOfflineCache.applyOfflineThayDoiSoLuong(idBan, idHdCt, idFood, delta, newSoLuong, donGia)
                    true
                }
            }

            if (AppConfig.serverType == ServerType.FIREBASE) {
                if (newSoLuong == 0.0) {
                    // Xóa món vì số lượng về 0
                    if (targetHdon > 0) {
                        val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                        client.delete(url)
                    }
                    if (idBan > 0 && idBan != targetHdon) {
                        val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                        client.delete(urlBan)
                    }
                    true
                } else {
                    val patchObj = buildJsonObject {
                        if (newSoLuong > 0.0) {
                            put("soLuong", newSoLuong)
                            put("so_LUONG", newSoLuong)
                        }
                        if (donGia >= 0L) {
                            put("donGia", donGia)
                            put("don_GIA", donGia)
                        }
                        put("delta", delta)
                        put("thanhTien", thanhTien)
                        put("thanh_TIEN", thanhTien)
                    }
                    if (targetHdon > 0) {
                        val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                        client.patch(url) {
                            contentType(ContentType.Application.Json)
                            setBody(patchObj)
                        }
                    }
                    if (idBan > 0 && idBan != targetHdon) {
                        val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                        client.patch(urlBan) {
                            contentType(ContentType.Application.Json)
                            setBody(patchObj)
                        }
                    }
                    true
                }
            } else {
                val url = AppConfig.Endpoints.thayDoiSoLuong(baseUrl)
                val response = client.post(url) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        ThayDoiSoLuongRequest(
                            idHdCt = idHdCt,
                            idChitiet = idHdCt,
                            idHdon = targetHdon,
                            delta = delta,
                            thanhTien = thanhTien
                        )
                    )
                }
                val rawText = response.bodyAsText()
                lastDebugResponse = "[POST $url] (HTTP ${response.status.value})\nPayload: idHdCt=$idHdCt, delta=$delta\nResponse: $rawText"
                KitLog.i("SanApiClient", "[Spring thayDoiSoLuong] (HTTP ${response.status.value}): $rawText")
                response.status.isSuccess()
            }
        }.onFailure { err ->
            lastDebugResponse = "[POST thay-doi-so-luong LỖI]: ${err.message}"
            KitLog.e("SanApiClient", "[thayDoiSoLuong] Thất bại", err)
        }
    }

    suspend fun capNhatGiaMon(
        idHdCt: Long,
        idHdon: Long,
        donGia: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        tenFood: String = "",
        dviTinh: String = "",
        soLuong: Double = 1.0
    ): Result<Boolean> {
        return runCatching {
            val cleanGia = donGia.coerceAtLeast(0L)
            val targetHdon = if (idHdon > 0L) idHdon else if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.MAY_QUAY) 0L else if (idBan > 0L) idBan else 0L
            val itemKey = if (idFood > 0) idFood.toString() else idHdCt.toString()
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser

            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.capNhatGiaMon(
                    idHdCt = idHdCt,
                    idHdon = targetHdon,
                    donGia = cleanGia,
                    idBan = idBan,
                    idFood = idFood,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite capNhatGiaMon] idBan=$idBan, idFood=$idFood, donGia=$cleanGia"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idHdCt", idHdCt)
                    put("idHdon", targetHdon)
                    put("donGia", cleanGia)
                    put("idBan", idBan)
                    put("idFood", idFood)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                }
                return@runCatching try {
                    PosLanClient.call("capNhatGiaMon", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    if (idBan > 0L) {
                        val cachedSan = PosLanOfflineCache.loadSans().firstOrNull { it.idBan == idBan }
                        if (cachedSan == null || cachedSan.tinhTrangStr != "DANG_THUE" || cachedSan.idHdonHienTai <= 0L) {
                            val unitLabel = com.kitsoft.quanlysan.theme.ThemePreferences.tenDonViThuong
                            throw IllegalStateException("${cachedSan?.tenBan ?: unitLabel} chưa mở! Không thể cập nhật giá món.")
                        }
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "capNhatGiaMon", args, idBan, Clock.System.now().toEpochMilliseconds(), "Đổi giá món #$idFood"))
                    PosLanOfflineCache.applyOfflineCapNhatGiaMon(idBan, idHdCt, idFood, cleanGia)
                    true
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val calcThanhTien = (cleanGia * soLuong).toLong()
                val patchObj = buildJsonObject {
                    put("donGia", cleanGia)
                    put("don_GIA", cleanGia)
                    put("thanhTien", calcThanhTien)
                    put("thanh_TIEN", calcThanhTien)
                }
                if (targetHdon > 0) {
                    val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                    client.patch(url) {
                        contentType(ContentType.Application.Json)
                        setBody(patchObj)
                    }
                }
                if (idBan > 0 && idBan != targetHdon) {
                    val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                    client.patch(urlBan) {
                        contentType(ContentType.Application.Json)
                        setBody(patchObj)
                    }
                }
                true
            } else {
                // Spring Boot fallback: xóa dòng cũ rồi thêm lại với đơn giá mới
                xoaMon(idHdCt = idHdCt, idHdon = targetHdon, thanhTien = 0L, idBan = idBan, idFood = idFood).getOrThrow()
                themMon(
                    idHdon = targetHdon,
                    idFood = idFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = cleanGia,
                    soLuong = soLuong.toInt().coerceAtLeast(1),
                    idBan = idBan
                ).getOrThrow()
            }
        }.onFailure { err ->
            lastDebugResponse = "[capNhatGiaMon LỖI]: ${err.message}"
            KitLog.e("SanApiClient", "[capNhatGiaMon] Thất bại", err)
        }
    }

    suspend fun xoaMon(
        idHdCt: Long,
        idHdon: Long,
        thanhTien: Long = 0,
        idBan: Long = 0L,
        idFood: Long = 0L
    ): Result<Boolean> {
        return runCatching {
            KitLog.d("SanApiClient", "[xoaMon] idHdCt=$idHdCt, idHdon=$idHdon, idBan=$idBan, idFood=$idFood, thanhTien=$thanhTien")
            val targetHdon = if (idHdon > 0) idHdon else if (idBan > 0) idBan else 0L
            val itemKey = if (idFood > 0) idFood.toString() else idHdCt.toString()

            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.xoaMon(
                    idHdCt = idHdCt,
                    idHdon = targetHdon,
                    idBan = idBan,
                    idFood = idFood,
                    actorUsername = actor?.tenDangNhap.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite xoaMon] idBan=$idBan, idFood=$idFood"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idHdCt", idHdCt)
                    put("idHdon", targetHdon)
                    put("idBan", idBan)
                    put("idFood", idFood)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                }
                return@runCatching try {
                    PosLanClient.call("xoaMon", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                        throw Exception("Tài khoản của bạn không được cấp quyền xóa món đã gọi!")
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "xoaMon", args, idBan, Clock.System.now().toEpochMilliseconds(), "Xóa món #$idFood"))
                    PosLanOfflineCache.applyOfflineXoaMon(idBan, idHdCt, idFood)
                    true
                }
            }

            if (AppConfig.serverType == ServerType.FIREBASE) {
                if (targetHdon > 0) {
                    val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                    client.delete(url)
                }
                if (idBan > 0 && idBan != targetHdon) {
                    val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                    client.delete(urlBan)
                }
                true
            } else {
                val response = client.post(AppConfig.Endpoints.xoaMon(baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        XoaMonRequest(
                            idHdCt = idHdCt,
                            idChitiet = idHdCt,
                            idHdon = targetHdon,
                            thanhTien = thanhTien
                        )
                    )
                }
                val rawText = response.bodyAsText()
                KitLog.i("SanApiClient", "[Spring xoaMon] (HTTP ${response.status.value}): $rawText")
                response.status.isSuccess()
            }
        }.onFailure { err ->
            KitLog.e("SanApiClient", "[xoaMon] Thất bại", err)
        }
    }

    suspend fun huyMon(
        idHdCt: Long,
        idHdon: Long,
        idBan: Long = 0L,
        idFood: Long = 0L,
        lyDoHuy: String = "",
        soLuongHuy: Double = -1.0,
        tenFood: String = "",
        dviTinh: String = "",
        donGia: Long = 0L,
        soLuong: Double = 1.0,
        tenBan: String = ""
    ): Result<Boolean> {
        return runCatching {
            if (lyDoHuy.trim().isBlank()) {
                throw Exception("Vui lòng nhập lý do hủy món!")
            }
            val targetHdon = if (idHdon > 0) idHdon else if (idBan > 0) idBan else 0L
            val itemKey = if (idFood > 0) idFood.toString() else idHdCt.toString()
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            val nvId = actor?.idNhanVien ?: 1L
            val nvTk = actor?.tenDangNhap.orEmpty()
            val nvTen = actor?.tenNhanVien.orEmpty()
            val cancelQty = if (soLuongHuy > 0.0 && soLuongHuy < soLuong - 1e-6) soLuongHuy else soLuong

            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.huyMon(
                    idHdCt = idHdCt,
                    idHdon = targetHdon,
                    idBan = idBan,
                    idFood = idFood,
                    lyDoHuy = lyDoHuy,
                    soLuongHuy = soLuongHuy,
                    actorId = nvId,
                    actorUsername = nvTk,
                    actorName = nvTen
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                lastDebugResponse = "[SQLite huyMon] idBan=$idBan, idFood=$idFood, idNvienHuy=$nvId, ok=$ok"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idHdCt", idHdCt)
                    put("idHdon", targetHdon)
                    put("idBan", idBan)
                    put("idFood", idFood)
                    put("lyDoHuy", lyDoHuy)
                    put("soLuongHuy", soLuongHuy)
                    put("actorId", nvId)
                    put("actorUsername", nvTk)
                    put("actorName", nvTen)
                }
                return@runCatching try {
                    PosLanClient.call("huyMon", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.GIAM_XOA_MON)) {
                        throw Exception("Tài khoản của bạn không được cấp quyền hủy món đã gọi!")
                    }
                    PosOutbox.enqueue(PosOutboxItem(rid, "huyMon", args, idBan, Clock.System.now().toEpochMilliseconds(), "Hủy món #$idFood"))
                    if (cancelQty < soLuong - 1e-6) {
                        PosLanOfflineCache.applyOfflineThayDoiSoLuong(idBan, idHdCt, idFood, 0, soLuong - cancelQty)
                    } else {
                        PosLanOfflineCache.applyOfflineXoaMon(idBan, idHdCt, idFood)
                    }
                    true
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val nowMs = Clock.System.now().toEpochMilliseconds()
                val tgHuyStr = LocalSqliteService.currentDateTimeDisplay()
                if (cancelQty < soLuong - 1e-6) {
                    val remainQty = soLuong - cancelQty
                    val remainMoney = (remainQty * donGia).toLong()
                    val patchRemain = buildJsonObject {
                        put("soLuong", remainQty)
                        put("so_LUONG", remainQty)
                        put("thanhTien", remainMoney)
                        put("thanh_TIEN", remainMoney)
                    }
                    if (targetHdon > 0) {
                        val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                        client.patch(url) { contentType(ContentType.Application.Json); setBody(patchRemain) }
                    }
                    if (idBan > 0 && idBan != targetHdon) {
                        val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                        client.patch(urlBan) { contentType(ContentType.Application.Json); setBody(patchRemain) }
                    }
                } else {
                    val patchObj = buildJsonObject {
                        put("id_NVIEN_HUY", nvId)
                        put("ID_NVIEN_HUY", nvId)
                        put("idNvienHuy", nvId)
                        put("tenNvienHuy", nvTen)
                        put("tgHuy", tgHuyStr)
                        put("huyLucMs", nowMs)
                        put("lyDoHuy", lyDoHuy)
                    }
                    if (targetHdon > 0) {
                        val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$targetHdon/$itemKey", baseUrl)
                        client.patch(url) { contentType(ContentType.Application.Json); setBody(patchObj) }
                    }
                    if (idBan > 0 && idBan != targetHdon) {
                        val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan/$itemKey", baseUrl)
                        client.patch(urlBan) { contentType(ContentType.Application.Json); setBody(patchObj) }
                    }
                }
                runCatching {
                    val logId = nowMs
                    val huyUrl = AppConfig.Endpoints.firebaseShopPath("san_the_thao/huy_mon/$logId", baseUrl)
                    val logRow = CancelledItemReportRow(
                        idHdct = logId,
                        idHdon = targetHdon,
                        idBan = idBan,
                        tenBan = tenBan.ifBlank { "Bàn #$idBan" },
                        tinhTrangHdon = "DANG_PHUC_VU",
                        idFood = idFood,
                        tenFood = tenFood.ifBlank { "Món #$idFood" },
                        dviTinh = dviTinh,
                        donGia = donGia,
                        soLuong = cancelQty,
                        thanhTien = (donGia * cancelQty).toLong(),
                        idNvienHuy = nvId,
                        tenNvienHuy = nvTen.ifBlank { "Nhân viên" },
                        vaiTroHuy = actor?.loaiNhanVien.orEmpty(),
                        tgHuy = tgHuyStr,
                        huyLucMs = nowMs,
                        lyDoHuy = lyDoHuy
                    )
                    client.put(huyUrl) {
                        contentType(ContentType.Application.Json)
                        setBody(logRow)
                    }
                }
                true
            } else {
                // NOI_BO / Spring Boot: ghi cục bộ vào SQLite để lưu thống kê hủy
                runCatching {
                    LocalSqliteService.ghiNhanHuyMonNhanh(
                        idBan = idBan,
                        idHdon = targetHdon,
                        idFood = idFood,
                        tenFood = tenFood.ifBlank { "Món #$idFood" },
                        dviTinh = dviTinh,
                        donGia = donGia,
                        soLuong = cancelQty,
                        lyDoHuy = lyDoHuy,
                        actorId = nvId,
                        actorUsername = nvTk,
                        actorName = nvTen
                    )
                }
                if (cancelQty < soLuong - 1e-6) {
                    val remainQty = soLuong - cancelQty
                    thayDoiSoLuong(
                        idHdCt = idHdCt,
                        idHdon = targetHdon,
                        delta = -cancelQty.toInt().coerceAtLeast(1),
                        thanhTien = (remainQty * donGia).toLong(),
                        idBan = idBan,
                        idFood = idFood,
                        newSoLuong = remainQty
                    ).getOrThrow()
                } else {
                    xoaMon(idHdCt = idHdCt, idHdon = targetHdon, idBan = idBan, idFood = idFood).getOrThrow()
                }
            }
        }.onFailure { err ->
            lastDebugResponse = "[huyMon LỖI]: ${err.message}"
            KitLog.e("SanApiClient", "[huyMon] Thất bại", err)
        }
    }

    suspend fun ghiNhanHuyMonNhanh(
        idBan: Long,
        idHdon: Long,
        idFood: Long,
        tenFood: String,
        dviTinh: String,
        donGia: Long,
        soLuong: Double,
        lyDoHuy: String = "",
        tenBan: String = ""
    ): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            val nvId = actor?.idNhanVien ?: 1L
            val nvTk = actor?.tenDangNhap.orEmpty()
            val nvTen = actor?.tenNhanVien.orEmpty()

            if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.NOI_BO) {
                val ok = LocalSqliteService.ghiNhanHuyMonNhanh(
                    idBan = idBan,
                    idHdon = idHdon,
                    idFood = idFood,
                    tenFood = tenFood,
                    dviTinh = dviTinh,
                    donGia = donGia,
                    soLuong = soLuong,
                    lyDoHuy = lyDoHuy,
                    actorId = nvId,
                    actorUsername = nvTk,
                    actorName = nvTen
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idBan", idBan)
                    put("idHdon", idHdon)
                    put("idFood", idFood)
                    put("tenFood", tenFood)
                    put("dviTinh", dviTinh)
                    put("donGia", donGia)
                    put("soLuong", soLuong)
                    put("lyDoHuy", lyDoHuy)
                    put("actorId", nvId)
                    put("actorUsername", nvTk)
                    put("actorName", nvTen)
                }
                return@runCatching try {
                    PosLanClient.call("ghiNhanHuyMonNhanh", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    PosOutbox.enqueue(PosOutboxItem(rid, "ghiNhanHuyMonNhanh", args, idBan, Clock.System.now().toEpochMilliseconds(), "Hủy món $tenFood"))
                    true
                }
            }
            val nowMs = Clock.System.now().toEpochMilliseconds()
            val tgHuyStr = LocalSqliteService.currentDateTimeDisplay()
            val huyUrl = AppConfig.Endpoints.firebaseShopPath("san_the_thao/huy_mon/$nowMs", baseUrl)
            val logRow = CancelledItemReportRow(
                idHdct = nowMs,
                idHdon = idHdon,
                idBan = idBan,
                tenBan = tenBan.ifBlank { "Đơn #$idBan" },
                tinhTrangHdon = "DANG_PHUC_VU",
                idFood = idFood,
                tenFood = tenFood,
                dviTinh = dviTinh,
                donGia = donGia,
                soLuong = soLuong,
                thanhTien = (donGia * soLuong).toLong(),
                idNvienHuy = nvId,
                tenNvienHuy = nvTen.ifBlank { "Nhân viên" },
                vaiTroHuy = actor?.loaiNhanVien.orEmpty(),
                tgHuy = tgHuyStr,
                huyLucMs = nowMs,
                lyDoHuy = lyDoHuy
            )
            client.put(huyUrl) {
                contentType(ContentType.Application.Json)
                setBody(logRow)
            }
            true
        }
    }

    suspend fun getThongKeHuyMonReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): Result<ThongKeHuyMonReport> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.NOI_BO) {
                return@runCatching LocalSqliteService.getThongKeHuyMonReport(fromEpochMs, toEpochMs)
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "getThongKeHuyMonReport",
                    buildJsonObject {
                        put("fromEpochMs", fromEpochMs)
                        put("toEpochMs", toEpochMs)
                    }
                )
                return@runCatching PosJson.decodeFromJsonElement(ThongKeHuyMonReport.serializer(), elem)
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/huy_mon", baseUrl)
                val raw = client.get(url).bodyAsText().trim()
                val rows = mutableListOf<CancelledItemReportRow>()
                if (raw.isNotBlank() && raw != "null") {
                    val elem = jsonParser.parseToJsonElement(raw)
                    val values = when (elem) {
                        is JsonObject -> elem.values.toList()
                        is JsonArray -> elem.toList()
                        else -> emptyList()
                    }
                    values.forEach { v ->
                        if (v is JsonObject) {
                            runCatching {
                                val r = jsonParser.decodeFromJsonElement(CancelledItemReportRow.serializer(), v)
                                if (r.idNvienHuy > 0L && r.huyLucMs in fromEpochMs..toEpochMs) {
                                    rows.add(r)
                                }
                            }
                        }
                    }
                }
                val sorted = rows.sortedByDescending { it.huyLucMs }
                val byStaff = sorted.groupBy { it.idNvienHuy }.map { (nvId, list) ->
                    val first = list.first()
                    CancelledByStaffSummary(
                        idNvienHuy = nvId,
                        tenNvienHuy = first.tenNvienHuy,
                        vaiTro = first.vaiTroHuy,
                        soLanHuy = list.size,
                        tongSoLuongHuy = list.sumOf { it.soLuong },
                        tongTienHuy = list.sumOf { it.thanhTien }
                    )
                }.sortedByDescending { it.tongTienHuy }
                return@runCatching ThongKeHuyMonReport(
                    fromEpochMs = fromEpochMs,
                    toEpochMs = toEpochMs,
                    tongSoLanHuy = sorted.size,
                    tongSoLuongHuy = sorted.sumOf { it.soLuong },
                    tongTienHuy = sorted.sumOf { it.thanhTien },
                    theoNhanVien = byStaff,
                    danhSachHuy = sorted
                )
            }
            ThongKeHuyMonReport(fromEpochMs = fromEpochMs, toEpochMs = toEpochMs)
        }
    }

    /**
     * Tạm thu trên bàn/sân đang mở: bắt buộc phải có kết nối Online với Máy quầy khi chạy trên điện thoại client
     */
    suspend fun tamThu(
        idBan: Long,
        soTien: Long,
        hinhThuc: String = "TIEN_MAT",
        ghiChu: String = ""
    ): Result<D_PHIEU_THU> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.TAM_THU)) {
                throw Exception("Tài khoản của bạn không được cấp quyền Tạm thu!")
            }
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val pt = LocalSqliteService.tamThu(
                    idBan = idBan,
                    soTien = soTien,
                    hinhThuc = hinhThuc,
                    ghiChu = ghiChu,
                    actorId = actor?.idNhanVien ?: 0L,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    actorName = actor?.tenNhanVien.orEmpty()
                )
                PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
                return@runCatching pt
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                if (PosOutbox.count > 0) {
                    PosOutbox.flush().getOrElse {
                        throw PosOfflineException("Cần kết nối Wi-Fi tới Máy quầy trước khi thực hiện Tạm thu!")
                    }
                    if (PosOutbox.lastBatchHadRejections) {
                        throw Exception("Có thao tác lưu tạm offline bị Máy quầy từ chối (${PosOutbox.lastFlushError}). Vui lòng kiểm tra lại đơn trước khi Tạm thu!")
                    }
                }
                val elem = PosLanClient.call("tamThu", buildJsonObject {
                    put("idBan", idBan)
                    put("soTien", soTien)
                    put("hinhThuc", hinhThuc)
                    put("ghiChu", ghiChu)
                    put("actorId", actor?.idNhanVien ?: 0L)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                    put("actorName", actor?.tenNhanVien.orEmpty())
                })
                return@runCatching PosJson.decodeFromJsonElement(D_PHIEU_THU.serializer(), elem)
            }
            throw Exception("Chức năng Tạm thu hiện hỗ trợ trên Máy chủ SQLite và Kết nối Máy quầy Wi-Fi!")
        }
    }

    suspend fun chotTinhTien(
        idBan: Long,
        printCopiesOverride: Int? = null,
        skipHostAutoPrint: Boolean? = null
    ): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.TINH_TIEN) &&
                !com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.THU_TIEN)
            ) {
                throw Exception("Tài khoản của bạn không được cấp quyền Tính tiền!")
            }
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.chotTinhTien(
                    idBan = idBan,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    actorName = actor?.tenNhanVien.orEmpty()
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                if (PosOutbox.count > 0) {
                    PosOutbox.flush().getOrElse {
                        throw PosOfflineException("Còn ${PosOutbox.count} món lưu tạm chưa đồng bộ lên Máy quầy. Vui lòng kiểm tra Wi-Fi trước khi bấm Tạm tính!")
                    }
                    if (PosOutbox.lastBatchHadRejections) {
                        throw Exception("Có thao tác lưu tạm offline bị Máy quầy từ chối (${PosOutbox.lastFlushError}). Vui lòng kiểm tra lại đơn trước khi Tạm tính!")
                    }
                }
                val safeCopies = printCopiesOverride?.coerceIn(0, 5)
                val effectiveSkipHostPrint = when {
                    skipHostAutoPrint != null -> skipHostAutoPrint
                    safeCopies != null && safeCopies <= 0 -> true
                    else -> com.kitsoft.quanlysan.config.ShopPreferences.hasChosenClientPrintTarget &&
                        com.kitsoft.quanlysan.config.ShopPreferences.clientPrintTarget == com.kitsoft.quanlysan.printer.ClientPrintTarget.LOCAL_BLUETOOTH
                }
                val elem = PosLanClient.call("chotTinhTien", buildJsonObject {
                    put("idBan", idBan)
                    put("actorUsername", actor?.tenDangNhap.orEmpty())
                    put("actorName", actor?.tenNhanVien.orEmpty())
                    put("skipHostAutoPrint", effectiveSkipHostPrint)
                    if (safeCopies != null) {
                        put("printCopies", safeCopies)
                    }
                })
                return@runCatching elem.jsonPrimitive.booleanOrNull ?: true
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san/$idBan", baseUrl)
                client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(buildJsonObject { put("daChotTinhTien", 1) })
                }
            }
            true
        }
    }

    suspend fun ensureWalkInTable(): Result<D_FOOD_BAN> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.ensureWalkInTableChiBanHang()
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("ensureWalkInTable", buildJsonObject {})
            return@runCatching PosJson.decodeFromJsonElement(D_FOOD_BANSerializer, elem)
        }
        D_FOOD_BAN(idBan = 900L, tenBan = LocalSqliteService.getWalkInDefaultName(), loaiSanStr = "SHOP_BAN_LE", isMangVe = 1)
    }

    suspend fun renameSan(idBan: Long, newName: String): Result<Boolean> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.renameSan(idBan, newName)
            if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("renameSan", buildJsonObject {
                put("idBan", idBan)
                put("newName", newName)
            }).jsonPrimitive.booleanOrNull ?: true
        }
        LocalSqliteService.saveWalkInDefaultName(newName)
        true
    }

    suspend fun huyMoSan(idBan: Long): Result<Boolean> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.huyMoSan(idBan)
            if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("huyMoSan", buildJsonObject {
                put("idBan", idBan)
            }).jsonPrimitive.booleanOrNull ?: true
        }
        true
    }

    suspend fun getLastPaidReceipt(idBan: Long = 0L): Result<LastPaidReceiptInfo?> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.getLastPaidReceipt(idBan)
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getLastPaidReceipt", buildJsonObject { put("idBan", idBan) })
            if (elem == JsonNull) return@runCatching null
            return@runCatching PosJson.decodeFromJsonElement(LastPaidReceiptInfo.serializer(), elem)
        }
        null
    }

    suspend fun getKhuyenMaiList(): Result<List<D_KHUYEN_MAI>> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.getKhuyenMaiList()
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getKhuyenMaiList", buildJsonObject {})
            return@runCatching PosJson.decodeFromJsonElement(kotlinx.serialization.builtins.ListSerializer(D_KHUYEN_MAI.serializer()), elem)
        }
        emptyList()
    }

    suspend fun saveKhuyenMai(km: D_KHUYEN_MAI): Result<D_KHUYEN_MAI> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val saved = LocalSqliteService.saveKhuyenMai(km, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching saved
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("saveKhuyenMai", buildJsonObject {
                put("km", PosJson.encodeToJsonElement(D_KHUYEN_MAI.serializer(), km))
                put("actorUsername", actor)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), elem)
        }
        km
    }

    suspend fun toggleKhuyenMai(idKm: Long, active: Boolean): Result<Boolean> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.toggleKhuyenMai(idKm, active, actor)
            if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("toggleKhuyenMai", buildJsonObject {
                put("idKm", idKm)
                put("active", active)
                put("actorUsername", actor)
            }).jsonPrimitive.booleanOrNull ?: true
        }
        true
    }

    suspend fun deleteKhuyenMai(idKm: Long): Result<Boolean> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.deleteKhuyenMai(idKm, actor)
            if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("deleteKhuyenMai", buildJsonObject {
                put("idKm", idKm)
                put("actorUsername", actor)
            }).jsonPrimitive.booleanOrNull ?: true
        }
        true
    }

    suspend fun ganMonVaoKhuyenMai(idKm: Long, idFoods: List<Long>, phanTram: Double, ghiChu: String = ""): Result<D_KHUYEN_MAI> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val updated = LocalSqliteService.ganMonVaoKhuyenMai(idKm, idFoods, phanTram, ghiChu, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching updated
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("ganMonVaoKhuyenMai", buildJsonObject {
                put("idKm", idKm)
                put("idFoods", buildJsonArray { idFoods.forEach { add(JsonPrimitive(it)) } })
                put("phanTram", phanTram)
                put("ghiChu", ghiChu)
                put("actorUsername", actor)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), elem)
        }
        throw Exception("Chỉ hỗ trợ gán món KM trên Máy chủ SQLite / Máy quầy!")
    }

    suspend fun capNhatPhanTramMonKm(idKm: Long, idFood: Long, phanTram: Double): Result<D_KHUYEN_MAI> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val updated = LocalSqliteService.capNhatPhanTramMonKm(idKm, idFood, phanTram, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching updated
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("capNhatPhanTramMonKm", buildJsonObject {
                put("idKm", idKm)
                put("idFood", idFood)
                put("phanTram", phanTram)
                put("actorUsername", actor)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), elem)
        }
        throw Exception("Chỉ hỗ trợ cập nhật % món KM trên Máy chủ SQLite / Máy quầy!")
    }

    suspend fun capNhatPhanTramTatCaMonKm(idKm: Long, phanTram: Double): Result<D_KHUYEN_MAI> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val updated = LocalSqliteService.capNhatPhanTramTatCaMonKm(idKm, phanTram, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching updated
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("capNhatPhanTramTatCaMonKm", buildJsonObject {
                put("idKm", idKm)
                put("phanTram", phanTram)
                put("actorUsername", actor)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), elem)
        }
        throw Exception("Chỉ hỗ trợ cập nhật % món KM trên Máy chủ SQLite / Máy quầy!")
    }

    suspend fun xoaMonKhoiKhuyenMai(idKm: Long, idFoods: List<Long>): Result<D_KHUYEN_MAI> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val updated = LocalSqliteService.xoaMonKhoiKhuyenMai(idKm, idFoods, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_MENU, remote = false)
            return@runCatching updated
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("xoaMonKhoiKhuyenMai", buildJsonObject {
                put("idKm", idKm)
                put("idFoods", buildJsonArray { idFoods.forEach { add(JsonPrimitive(it)) } })
                put("actorUsername", actor)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_KHUYEN_MAI.serializer(), elem)
        }
        throw Exception("Chỉ hỗ trợ xóa món KM trên Máy chủ SQLite / Máy quầy!")
    }

    suspend fun apKhuyenMaiChoBan(idBan: Long, idKm: Long): Result<ChiTietSanResponse> =
        apNhieuKhuyenMaiChoBan(idBan, if (idKm > 0L) listOf(idKm) else emptyList())

    suspend fun apNhieuKhuyenMaiChoBan(idBan: Long, idKms: List<Long>): Result<ChiTietSanResponse> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        val cleanIds = idKms.filter { it > 0L }.distinct()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val detail = LocalSqliteService.apNhieuKhuyenMaiChoBan(idBan, cleanIds, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
            return@runCatching detail
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            if (PosOutbox.count > 0) PosOutbox.flush()
            val elem = PosLanClient.call("apKhuyenMaiChoBan", buildJsonObject {
                put("idBan", idBan)
                put("idKm", cleanIds.firstOrNull() ?: 0L)
                put("idKms", buildJsonArray { cleanIds.forEach { add(JsonPrimitive(it)) } })
                put("actorUsername", actor)
            })
            val detail = PosJson.decodeFromJsonElement(ChiTietSanResponseSerializer, elem)
            PosLanOfflineCache.saveChiTiet(idBan, detail)
            return@runCatching detail
        }
        throw Exception("Chức năng tách dòng khuyến mãi hỗ trợ trên Máy chủ SQLite và Máy quầy!")
    }

    suspend fun huyKhuyenMaiBan(idBan: Long): Result<ChiTietSanResponse> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenDangNhap.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val detail = LocalSqliteService.huyKhuyenMaiBan(idBan, actor)
            PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
            return@runCatching detail
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            if (PosOutbox.count > 0) PosOutbox.flush()
            val elem = PosLanClient.call("huyKhuyenMaiBan", buildJsonObject {
                put("idBan", idBan)
                put("actorUsername", actor)
            })
            val detail = PosJson.decodeFromJsonElement(ChiTietSanResponseSerializer, elem)
            PosLanOfflineCache.saveChiTiet(idBan, detail)
            return@runCatching detail
        }
        throw Exception("Chức năng gỡ khuyến mãi hỗ trợ trên Máy chủ SQLite và Máy quầy!")
    }

    suspend fun getDoanhThuVaKhuyenMaiReport(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): Result<DoanhThuKhuyenMaiReport> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.getDoanhThuVaKhuyenMaiReport(fromEpochMs, toEpochMs)
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getDoanhThuVaKhuyenMaiReport", buildJsonObject {
                put("fromEpochMs", fromEpochMs)
                put("toEpochMs", toEpochMs)
            })
            return@runCatching PosJson.decodeFromJsonElement(DoanhThuKhuyenMaiReport.serializer(), elem)
        }
        DoanhThuKhuyenMaiReport(fromEpochMs = fromEpochMs, toEpochMs = toEpochMs)
    }

    suspend fun getLichSuInHoaDon(
        idHdon: Long = 0L,
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE,
        limit: Int = 300
    ): Result<List<HoaDonPrintLogRow>> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL || AppConfig.serverType == ServerType.NOI_BO) {
            return@runCatching LocalSqliteService.getLichSuInHoaDon(idHdon, fromEpochMs, toEpochMs, limit)
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getLichSuInHoaDon", buildJsonObject {
                put("idHdon", idHdon)
                put("fromEpochMs", fromEpochMs)
                put("toEpochMs", toEpochMs)
                put("limit", limit)
            })
            return@runCatching PosJson.decodeFromJsonElement(
                kotlinx.serialization.builtins.ListSerializer(HoaDonPrintLogRow.serializer()),
                elem
            )
        }
        emptyList()
    }

    suspend fun traSan(
        idBan: Long,
        hinhThuc: String = "TIEN_MAT",
        ghiChu: String = "",
        giamGia: Long = 0L,
        tenKhuyenMai: String = "",
        idKm: Long = 0L,
        tienKhachDua: Long = 0L
    ): Result<Boolean> {
        return runCatching {
            val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
            if (!com.kitsoft.quanlysan.data.SessionManager.hasPermission(StaffPermission.THU_TIEN)) {
                throw Exception("Tài khoản của bạn không được cấp quyền Thu tiền & Hoàn tất hóa đơn!")
            }
            KitLog.d("SanApiClient", "[traSan] Bắt đầu trả sân cho idBan=$idBan, hinhThuc=$hinhThuc, giamGia=$giamGia, idKm=$idKm")
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.traSan(
                    idBan = idBan,
                    hinhThuc = hinhThuc,
                    actorId = actor?.idNhanVien ?: 0L,
                    actorUsername = actor?.tenDangNhap.orEmpty(),
                    actorName = actor?.tenNhanVien.orEmpty(),
                    ghiChu = ghiChu,
                    giamGia = giamGia,
                    tenKhuyenMai = tenKhuyenMai,
                    idKm = idKm,
                    tienKhachDua = tienKhachDua
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
                lastDebugResponse = "[SQLite traSan] Đã lưu hóa đơn thanh toán và đóng bàn $idBan"
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                // QUY TẮC CHỐNG GIAN LẬN: Tính tiền bắt buộc phải đồng bộ hết hàng đợi và có kết nối trực tiếp tới Máy quầy
                if (PosOutbox.count > 0) {
                    PosOutbox.flush().getOrElse {
                        throw PosOfflineException("Còn ${PosOutbox.count} món lưu tạm chưa đồng bộ được lên Máy quầy. Vui lòng kết nối Wi-Fi trước khi thu tiền!")
                    }
                    if (PosOutbox.lastBatchHadRejections) {
                        throw Exception("Có thao tác lưu tạm offline bị Máy quầy từ chối (${PosOutbox.lastFlushError}). Vui lòng kiểm tra lại hóa đơn trước khi Thu tiền!")
                    }
                }
                val skipHostAutoPrint = com.kitsoft.quanlysan.config.ShopPreferences.hasChosenClientPrintTarget &&
                    com.kitsoft.quanlysan.config.ShopPreferences.clientPrintTarget == com.kitsoft.quanlysan.printer.ClientPrintTarget.LOCAL_BLUETOOTH
                val ok = PosLanClient.call(
                    "traSan",
                    buildJsonObject {
                        put("idBan", idBan)
                        put("hinhThuc", hinhThuc)
                        put("actorId", actor?.idNhanVien ?: 0L)
                        put("actorUsername", actor?.tenDangNhap.orEmpty())
                        put("actorName", actor?.tenNhanVien.orEmpty())
                        put("ghiChu", ghiChu)
                        put("giamGia", giamGia)
                        put("tenKhuyenMai", tenKhuyenMai)
                        put("idKm", idKm)
                        put("tienKhachDua", tienKhachDua)
                        put("skipHostAutoPrint", skipHostAutoPrint)
                    }
                ).jsonPrimitive.booleanOrNull ?: true
                if (ok) PosLanOfflineCache.clearChiTiet(idBan)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.traSan(idBan, baseUrl)
                val updateObj = buildJsonObject {
                    put("trangThai", 0)
                    put("tinhTrang", "TRONG")
                    put("tinh_TRANG", "TRONG")
                    put("TINH_TRANG", "TRONG")
                    put("idHdonHienTai", 0L)
                    put("id_HDON_HIEN_TAI", 0L)
                    put("ID_HDON_HIEN_TAI", 0L)
                    put("thoiGianBatDau", "")
                    put("tgBatDau", "")
                    put("tg_BAT_DAU_HIEN_TAI", "")
                    put("thoiGianDaChoi", "")
                    put("thoi_GIAN_DA_CHOI", "")
                    put("tenKhach", "")
                    put("khachDangThue", "")
                    put("khach_DANG_THUE", "")
                    put("sdtKhach", "")
                    put("sdt_KHACH_HIEN_TAI", "")
                    put("soLuongMon", 0)
                    put("so_LUONG_MON", 0)
                    put("tongTienTamTinh", 0L)
                    put("tong_TIEN_TAM_TINH", 0L)
                    put("daChotTinhTien", 0)
                    put("da_CHOT_TINH_TIEN", 0)
                }
                val response = client.patch(url) {
                    contentType(ContentType.Application.Json)
                    setBody(updateObj)
                }
                // Xóa danh sách món đã gọi của bàn này trên Firebase
                runCatching {
                    val urlBan = AppConfig.Endpoints.firebaseShopPath("san_the_thao/chi_tiet_mon/$idBan", baseUrl)
                    client.delete(urlBan)
                }
                if (!response.status.isSuccess()) {
                    throw Exception("Lỗi trả sân Firebase (${response.status.value})")
                }
                true
            } else {
                val response = client.post(AppConfig.Endpoints.traSan(idBan, baseUrl))
                response.status.isSuccess()
            }
        }
    }

    suspend fun getLichDatSan(idBan: Long = 0, ngay: String = ""): Result<List<D_FOOD_HDON>> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                return@runCatching LocalSqliteService.getLichDatSan(idBan, ngay)
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                return@runCatching try {
                    val elem = PosLanClient.call(
                        "getLichDatSan",
                        buildJsonObject {
                            put("idBan", idBan)
                            put("ngay", ngay)
                        }
                    )
                    val list = PosJson.decodeFromJsonElement(
                        kotlinx.serialization.builtins.ListSerializer(D_FOOD_HDONSerializer),
                        elem
                    )
                    PosLanOfflineCache.saveLichDat(list)
                    list
                } catch (e: PosOfflineException) {
                    PosLanOfflineCache.loadLichDat()
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val url = AppConfig.Endpoints.lichDatSan(baseUrl)
                val httpResponse = client.get(url)
                val rawText = httpResponse.bodyAsText().trim()
                if (rawText.isEmpty() || rawText == "null") {
                    emptyList()
                } else {
                    val elem = jsonParser.parseToJsonElement(rawText)
                    val list = mutableListOf<D_FOOD_HDON>()
                    if (elem is JsonObject) {
                        elem.values.forEach { v ->
                            if (v !is JsonNull) runCatching { list.add(jsonParser.decodeFromJsonElement(D_FOOD_HDONSerializer, v)) }
                        }
                    } else if (elem is JsonArray) {
                        elem.forEach { v ->
                            if (v !is JsonNull) runCatching { list.add(jsonParser.decodeFromJsonElement(D_FOOD_HDONSerializer, v)) }
                        }
                    }
                    list.filter { item ->
                        (idBan <= 0 || item.idBan == idBan) && (ngay.isBlank() || item.ngayDat == ngay)
                    }
                }
            } else {
                val response: List<D_FOOD_HDON> = client.get(AppConfig.Endpoints.lichDatSan(baseUrl)) {
                    if (idBan > 0) parameter("idBan", idBan)
                    if (ngay.isNotBlank()) parameter("ngay", ngay)
                }.body()
                response
            }
        }
    }

    suspend fun datSanTruoc(
        idBan: Long,
        tenKhach: String,
        sdt: String,
        ngay: String,
        gioBd: String,
        gioKt: String,
        ghiChu: String = ""
    ): Result<Boolean> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.datSanTruoc(
                    idBan = idBan,
                    tenKhach = tenKhach,
                    sdt = sdt,
                    ngay = ngay,
                    gioBd = gioBd,
                    gioKt = gioKt,
                    ghiChu = ghiChu
                )
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("idBan", idBan)
                    put("tenKhach", tenKhach)
                    put("sdt", sdt)
                    put("ngay", ngay)
                    put("gioBd", gioBd)
                    put("gioKt", gioKt)
                    put("ghiChu", ghiChu)
                }
                return@runCatching try {
                    PosLanClient.call("datSanTruoc", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    PosOutbox.enqueue(PosOutboxItem(rid, "datSanTruoc", args, idBan, Clock.System.now().toEpochMilliseconds(), "Đặt trước $tenKhach"))
                    true
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                val newId = Clock.System.now().toEpochMilliseconds()
                val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/lich_dat/$newId", baseUrl)
                val item = buildJsonObject {
                    put("idHdon", newId)
                    put("idBan", idBan)
                    put("tenKhach", tenKhach)
                    put("sdt", sdt)
                    put("ngay", ngay)
                    put("gioBd", gioBd)
                    put("gioKt", gioKt)
                    put("ghiChu", ghiChu)
                    put("username", "MobilePOS")
                }
                val response = client.put(url) {
                    contentType(ContentType.Application.Json)
                    setBody(item)
                }
                response.status.isSuccess()
            } else {
                val response = client.post(AppConfig.Endpoints.datSan(baseUrl)) {
                    contentType(ContentType.Application.Json)
                    setBody(
                        DatSanRequest(
                            idBan = idBan,
                            tenKhach = tenKhach,
                            sdt = sdt,
                            ngay = ngay,
                            gioBd = gioBd,
                            gioKt = gioKt,
                            ghiChu = ghiChu
                        )
                    )
                }
                response.status.isSuccess()
            }
        }
    }

    suspend fun updateSanOrder(orderedIds: List<Long>): Result<Boolean> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val ok = LocalSqliteService.updateSanOrder(orderedIds)
                if (ok) PosChangeBus.bump(PosChangeBus.SCOPE_SAN, remote = false)
                return@runCatching ok
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val rid = PosLan.newRequestId()
                val args = buildJsonObject {
                    put("orderedIds", buildJsonArray { orderedIds.forEach { add(JsonPrimitive(it)) } })
                }
                return@runCatching try {
                    PosLanClient.call("updateSanOrder", args, rid).jsonPrimitive.booleanOrNull ?: true
                } catch (e: PosOfflineException) {
                    PosOutbox.enqueue(PosOutboxItem(rid, "updateSanOrder", args, 0L, Clock.System.now().toEpochMilliseconds(), "Sắp xếp vị trí bàn"))
                    true
                }
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                orderedIds.forEachIndexed { index, idBan ->
                    val url = AppConfig.Endpoints.firebaseShopPath("san_the_thao/danh_sach_san/$idBan", baseUrl)
                    client.patch(url) {
                        contentType(ContentType.Application.Json)
                        setBody(buildJsonObject {
                            put("stt", index)
                            put("STT", index)
                        })
                    }
                }
                true
            } else {
                // Máy chủ LAN: lưu thứ tự cục bộ nếu chưa có endpoint riêng
                LocalSqliteService.updateSanOrder(orderedIds)
            }
        }
    }

    suspend fun getDanhSachChiPhiVanHanh(): Result<List<D_CHI_PHI_VAN_HANH>> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.getDanhSachChiPhiVanHanh()
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getDanhSachChiPhiVanHanh", buildJsonObject {})
            return@runCatching PosJson.decodeFromJsonElement(
                kotlinx.serialization.builtins.ListSerializer(D_CHI_PHI_VAN_HANH.serializer()),
                elem
            )
        }
        LocalSqliteService.getDanhSachChiPhiVanHanh()
    }

    suspend fun getBaoCaoLoiNhuanRong(
        fromEpochMs: Long = 0L,
        toEpochMs: Long = Long.MAX_VALUE
    ): Result<LoiNhuanRongReport> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            return@runCatching LocalSqliteService.getBaoCaoLoiNhuanRong(fromEpochMs, toEpochMs)
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("getBaoCaoLoiNhuanRong", buildJsonObject {
                put("fromEpochMs", fromEpochMs)
                put("toEpochMs", toEpochMs)
            })
            return@runCatching PosJson.decodeFromJsonElement(LoiNhuanRongReport.serializer(), elem)
        }
        LocalSqliteService.getBaoCaoLoiNhuanRong(fromEpochMs, toEpochMs)
    }

    suspend fun themChiPhiVanHanh(
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "MOT_LAN",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 0,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = ""
    ): Result<D_CHI_PHI_VAN_HANH> = runCatching {
        val actorName = com.kitsoft.quanlysan.data.SessionManager.currentUser?.tenNhanVien.orEmpty()
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val res = LocalSqliteService.themChiPhiVanHanh(
                loaiChiPhi = loaiChiPhi,
                tenKhoanChi = tenKhoanChi,
                soTien = soTien,
                chuKyPhanBo = chuKyPhanBo,
                kyThangNam = kyThangNam,
                idNhanVienNhan = idNhanVienNhan,
                tenNhanVienNhan = tenNhanVienNhan,
                hinhThucChi = hinhThucChi,
                ghiChu = ghiChu,
                soNgayPhanBo = soNgayPhanBo,
                tuNgayEpochDay = tuNgayEpochDay,
                nhanKhoangThoiGian = nhanKhoangThoiGian,
                actorName = actorName
            )
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching res
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("themChiPhiVanHanh", buildJsonObject {
                put("loaiChiPhi", loaiChiPhi)
                put("tenKhoanChi", tenKhoanChi)
                put("soTien", soTien)
                put("chuKyPhanBo", chuKyPhanBo)
                put("kyThangNam", kyThangNam)
                put("idNhanVienNhan", idNhanVienNhan)
                put("tenNhanVienNhan", tenNhanVienNhan)
                put("hinhThucChi", hinhThucChi)
                put("ghiChu", ghiChu)
                put("soNgayPhanBo", soNgayPhanBo)
                put("tuNgayEpochDay", tuNgayEpochDay)
                put("nhanKhoangThoiGian", nhanKhoangThoiGian)
                put("actorName", actorName)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_CHI_PHI_VAN_HANH.serializer(), elem)
        }
        LocalSqliteService.themChiPhiVanHanh(
            loaiChiPhi = loaiChiPhi,
            tenKhoanChi = tenKhoanChi,
            soTien = soTien,
            chuKyPhanBo = chuKyPhanBo,
            kyThangNam = kyThangNam,
            idNhanVienNhan = idNhanVienNhan,
            tenNhanVienNhan = tenNhanVienNhan,
            hinhThucChi = hinhThucChi,
            ghiChu = ghiChu,
            soNgayPhanBo = soNgayPhanBo,
            tuNgayEpochDay = tuNgayEpochDay,
            nhanKhoangThoiGian = nhanKhoangThoiGian,
            actorName = actorName
        )
    }

    suspend fun capNhatChiPhiVanHanh(
        idChiPhi: Long,
        loaiChiPhi: String,
        tenKhoanChi: String,
        soTien: Long,
        chuKyPhanBo: String = "PHAN_BO_NGAY",
        kyThangNam: String = "",
        idNhanVienNhan: Long = 0L,
        tenNhanVienNhan: String = "",
        hinhThucChi: String = "TIEN_MAT",
        ghiChu: String = "",
        soNgayPhanBo: Int = 1,
        tuNgayEpochDay: Int = 0,
        nhanKhoangThoiGian: String = ""
    ): Result<D_CHI_PHI_VAN_HANH> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val res = LocalSqliteService.capNhatChiPhiVanHanh(
                idChiPhi = idChiPhi,
                loaiChiPhi = loaiChiPhi,
                tenKhoanChi = tenKhoanChi,
                soTien = soTien,
                chuKyPhanBo = chuKyPhanBo,
                kyThangNam = kyThangNam,
                idNhanVienNhan = idNhanVienNhan,
                tenNhanVienNhan = tenNhanVienNhan,
                hinhThucChi = hinhThucChi,
                ghiChu = ghiChu,
                soNgayPhanBo = soNgayPhanBo,
                tuNgayEpochDay = tuNgayEpochDay,
                nhanKhoangThoiGian = nhanKhoangThoiGian
            )
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching res
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            val elem = PosLanClient.call("capNhatChiPhiVanHanh", buildJsonObject {
                put("idChiPhi", idChiPhi)
                put("loaiChiPhi", loaiChiPhi)
                put("tenKhoanChi", tenKhoanChi)
                put("soTien", soTien)
                put("chuKyPhanBo", chuKyPhanBo)
                put("kyThangNam", kyThangNam)
                put("idNhanVienNhan", idNhanVienNhan)
                put("tenNhanVienNhan", tenNhanVienNhan)
                put("hinhThucChi", hinhThucChi)
                put("ghiChu", ghiChu)
                put("soNgayPhanBo", soNgayPhanBo)
                put("tuNgayEpochDay", tuNgayEpochDay)
                put("nhanKhoangThoiGian", nhanKhoangThoiGian)
            })
            return@runCatching PosJson.decodeFromJsonElement(D_CHI_PHI_VAN_HANH.serializer(), elem)
        }
        LocalSqliteService.capNhatChiPhiVanHanh(
            idChiPhi = idChiPhi,
            loaiChiPhi = loaiChiPhi,
            tenKhoanChi = tenKhoanChi,
            soTien = soTien,
            chuKyPhanBo = chuKyPhanBo,
            kyThangNam = kyThangNam,
            idNhanVienNhan = idNhanVienNhan,
            tenNhanVienNhan = tenNhanVienNhan,
            hinhThucChi = hinhThucChi,
            ghiChu = ghiChu,
            soNgayPhanBo = soNgayPhanBo,
            tuNgayEpochDay = tuNgayEpochDay,
            nhanKhoangThoiGian = nhanKhoangThoiGian
        )
    }

    suspend fun xoaChiPhiVanHanh(idChiPhi: Long): Result<Boolean> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.xoaChiPhiVanHanh(idChiPhi)
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("xoaChiPhiVanHanh", buildJsonObject {
                put("idChiPhi", idChiPhi)
            }).jsonPrimitive.booleanOrNull ?: true
        }
        LocalSqliteService.xoaChiPhiVanHanh(idChiPhi)
    }

    suspend fun dongBoGiaVonHoiTo(): Result<Int> = runCatching {
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val cnt = LocalSqliteService.dongBoGiaVonHoiTo()
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching cnt
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("dongBoGiaVonHoiTo", buildJsonObject {}).jsonPrimitive.intOrNull ?: 0
        }
        LocalSqliteService.dongBoGiaVonHoiTo()
    }

    suspend fun doiHinhThucThanhToanHoaDon(
        idHdon: Long,
        hinhThucMoi: String
    ): Result<Boolean> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.doiHinhThucThanhToanHoaDon(
                idHdon = idHdon,
                hinhThucMoi = hinhThucMoi,
                actorUsername = actor?.tenDangNhap.orEmpty()
            )
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("doiHinhThucThanhToanHoaDon", buildJsonObject {
                put("idHdon", idHdon)
                put("hinhThucMoi", hinhThucMoi)
                put("actorUsername", actor?.tenDangNhap.orEmpty())
            }).jsonPrimitive.booleanOrNull ?: true
        }
        LocalSqliteService.doiHinhThucThanhToanHoaDon(idHdon, hinhThucMoi, actor?.tenDangNhap.orEmpty())
    }

    suspend fun huyHoaDonDaThu(
        idHdon: Long,
        lyDo: String
    ): Result<Boolean> = runCatching {
        val actor = com.kitsoft.quanlysan.data.SessionManager.currentUser
        if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
            val ok = LocalSqliteService.huyHoaDonDaThu(
                idHdon = idHdon,
                lyDo = lyDo,
                actorId = actor?.idNhanVien ?: 0L,
                actorUsername = actor?.tenDangNhap.orEmpty(),
                actorName = actor?.tenNhanVien.orEmpty()
            )
            PosChangeBus.bump(PosChangeBus.SCOPE_ALL, remote = false)
            return@runCatching ok
        }
        if (AppConfig.serverType == ServerType.MAY_QUAY) {
            return@runCatching PosLanClient.call("huyHoaDonDaThu", buildJsonObject {
                put("idHdon", idHdon)
                put("lyDo", lyDo)
                put("actorId", actor?.idNhanVien ?: 0L)
                put("actorUsername", actor?.tenDangNhap.orEmpty())
                put("actorName", actor?.tenNhanVien.orEmpty())
            }).jsonPrimitive.booleanOrNull ?: true
        }
        LocalSqliteService.huyHoaDonDaThu(
            idHdon = idHdon,
            lyDo = lyDo,
            actorId = actor?.idNhanVien ?: 0L,
            actorUsername = actor?.tenDangNhap.orEmpty(),
            actorName = actor?.tenNhanVien.orEmpty()
        )
    }
}

