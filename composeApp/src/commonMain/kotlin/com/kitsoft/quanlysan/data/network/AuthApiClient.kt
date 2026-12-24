package com.kitsoft.quanlysan.data.network

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.model.D_NHANVIEN
import com.kitsoft.quanlysan.security.KitCrypto
import com.kitsoft.quanlysan.security.PasswordHasher
import io.ktor.client.*
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.*

import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.PosJson
import com.kitsoft.quanlysan.data.lan.PosLanClient
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.theme.ThemePreferences
import kotlinx.datetime.Clock

class AuthApiClient(
    var baseUrl: String = AppConfig.baseUrl
) {
    private val jsonParser = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
        encodeDefaults = true
    }

    private val client = HttpClient {
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        install(ContentNegotiation) {
            json(jsonParser)
        }
    }

    /**
     * Xác thực đăng nhập nhân viên với mã hóa bảo mật AES-128
     * Tự động tương thích cả máy chủ nội bộ LAN (Spring Boot) và Firebase Realtime Database.
     */
    suspend fun login(maQuan: String, taiKhoan: String, matKhau: String): Result<D_NHANVIEN> {
        return runCatching {
            if (AppConfig.serverType == ServerType.SQLITE_LOCAL) {
                val localUser = LocalSqliteService.login(maQuan, taiKhoan, matKhau)
                SessionManager.apiToken = null
                SessionManager.loginSuccess(localUser, localUser.maQuan)
                return@runCatching localUser
            }
            if (AppConfig.serverType == ServerType.MAY_QUAY) {
                val elem = PosLanClient.call(
                    "login",
                    buildJsonObject {
                        put("maQuan", maQuan)
                        put("taiKhoan", taiKhoan)
                        put("matKhau", matKhau)
                    }
                )
                val user = PosJson.decodeFromJsonElement(D_NHANVIEN.serializer(), elem)
                val issuedLanToken = (elem as? JsonObject)
                    ?.get("lanSessionToken")
                    ?.jsonPrimitive
                    ?.contentOrNull
                    .orEmpty()
                SessionManager.updateLanSessionToken(issuedLanToken)
                // Tự động đồng bộ Mô hình kinh doanh, đơn vị hiển thị & Chế độ vận hành (Đơn giản / Chuyên nghiệp) theo Máy quầy chủ
                runCatching {
                    val cfgObj = PosLanClient.call("getServerBusinessConfig", buildJsonObject {}).jsonObject
                    com.kitsoft.quanlysan.data.ServerConfigSync.applyServerConfig(cfgObj)
                }
                SessionManager.apiToken = null
                SessionManager.loginSuccess(user.copy(matKhau = ""), user.maQuan)
                return@runCatching user.copy(matKhau = "")
            }
            if (AppConfig.serverType == ServerType.FIREBASE) {
                return@runCatching loginFirebase(maQuan, taiKhoan, matKhau)
            }
            val rawJson = buildJsonObject {
                put("maQuan", maQuan)
                put("taiKhoan", taiKhoan)
                put("matKhau", matKhau)
            }.toString()

            val encryptedPayload = KitCrypto.encrypt(rawJson)

            // Gửi cả các trường gốc và trường mã hóa 'data' để tương thích 100%
            val requestBody = buildJsonObject {
                put("maQuan", maQuan)
                put("taiKhoan", taiKhoan)
                put("matKhau", matKhau)
                put("encrypted", true)
                put("data", encryptedPayload)
            }

            val httpResponse = client.post(AppConfig.Endpoints.login(baseUrl)) {
                contentType(ContentType.Application.Json)
                setBody(requestBody)
            }

            if (!httpResponse.status.isSuccess()) {
                val errText = httpResponse.bodyAsText()
                val errObj = runCatching { jsonParser.parseToJsonElement(errText).jsonObject }.getOrNull()
                val msg = errObj?.get("message")?.jsonPrimitive?.contentOrNull
                    ?: errObj?.get("error")?.jsonPrimitive?.contentOrNull
                    ?: "Đăng nhập thất bại (${httpResponse.status.value})"
                throw Exception(msg)
            }

            val responseText = httpResponse.bodyAsText()
            val respObj = jsonParser.parseToJsonElement(responseText).jsonObject

            val dataElem = respObj["data"]
            val dataObj: JsonObject = if (respObj["encrypted"]?.jsonPrimitive?.booleanOrNull == true && dataElem is JsonPrimitive) {
                val cipher = dataElem.content
                val decrypted = KitCrypto.decrypt(cipher)
                jsonParser.parseToJsonElement(decrypted).jsonObject
            } else if (dataElem is JsonObject) {
                dataElem
            } else {
                respObj
            }

            val nhanVienElem = dataObj["nhanVien"]?.jsonObject ?: dataObj
            val user = jsonParser.decodeFromJsonElement<D_NHANVIEN>(nhanVienElem)

            // Lưu token đăng nhập để gửi kèm các request tiếp theo (Authorization: Bearer ...)
            SessionManager.apiToken = dataObj["token"]?.jsonPrimitive?.contentOrNull

            SessionManager.loginSuccess(user, maQuan)
            user
        }
    }

    /**
     * Đăng nhập và xác thực nhân viên trực tiếp trên Firebase Realtime Database
     */
    private suspend fun loginFirebase(maQuan: String, taiKhoan: String, matKhau: String): D_NHANVIEN {
        val cleanMaQuan = maQuan.trim().uppercase().ifBlank { AppConfig.maQuan.uppercase() }
        val cleanTaiKhoan = taiKhoan.trim()
        if (cleanTaiKhoan.isBlank() || matKhau.isBlank()) {
            throw Exception("Vui lòng nhập đầy đủ tên đăng nhập và mật khẩu!")
        }
        val encMaQuan = cleanMaQuan.encodeURLParameter()
        val encTaiKhoan = cleanTaiKhoan.encodeURLParameter()
        val root = baseUrl.trimEnd('/')
        val authParam = if (AppConfig.firebaseAuth.isNotBlank()) "?auth=${AppConfig.firebaseAuth.encodeURLParameter()}" else ""
        val url = "$root/shops/$encMaQuan/nhan_vien/$encTaiKhoan.json$authParam"

        val httpResponse = client.get(url)
        if (!httpResponse.status.isSuccess()) {
            throw Exception("Lỗi kết nối Firebase (${httpResponse.status.value})")
        }

        val bodyText = httpResponse.bodyAsText().trim()
        val now = Clock.System.now().toEpochMilliseconds()

        if (bodyText.isEmpty() || bodyText == "null") {
            // Chỉ cho phép khởi tạo ADMIN đầu tiên khi toàn bộ node nhan_vien của cửa hàng chưa có tài khoản nào
            val allStaffUrl = "$root/shops/$encMaQuan/nhan_vien.json$authParam"
            val allStaffResp = client.get(allStaffUrl)
            val allStaffBody = if (allStaffResp.status.isSuccess()) allStaffResp.bodyAsText().trim() else ""
            if (allStaffBody.isNotEmpty() && allStaffBody != "null" && allStaffBody != "{}") {
                throw Exception("Tài khoản '$cleanTaiKhoan' không tồn tại hoặc mật khẩu không chính xác!")
            }

            val registerShopUrl = "$root/shops/$encMaQuan/info.json$authParam"
            client.put(registerShopUrl) {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("maQuan", cleanMaQuan)
                    put("tenQuan", "Cửa hàng $cleanMaQuan")
                    put("createdAt", now)
                })
            }

            val registerStaffUrl = "$root/shops/$encMaQuan/nhan_vien/$encTaiKhoan.json$authParam"
            client.put(registerStaffUrl) {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("taiKhoan", cleanTaiKhoan)
                    put("matKhau", PasswordHasher.hash(matKhau))
                    put("tenNhanVien", "Quản Lý $cleanTaiKhoan")
                    put("maQuan", cleanMaQuan)
                    put("vaiTro", "ADMIN")
                    put("trangThai", 1)
                    put("lastLogin", now)
                })
            }

            val newUser = D_NHANVIEN(
                idNhanVien = 1L,
                tenDangNhap = cleanTaiKhoan,
                tenNhanVien = "Quản Lý $cleanTaiKhoan",
                loaiNhanVien = "ADMIN",
                maQuan = cleanMaQuan
            )
            SessionManager.apiToken = null
            SessionManager.updateLanSessionToken("")
            SessionManager.loginSuccess(newUser, cleanMaQuan)
            return newUser
        }

        val staffObj = jsonParser.parseToJsonElement(bodyText).jsonObject
        val trangThai = staffObj["trangThai"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 1
        if (trangThai == 0) {
            throw Exception("Tài khoản '$cleanTaiKhoan' đã bị khóa!")
        }
        val savedPass = staffObj["matKhau"]?.jsonPrimitive?.contentOrNull ?: ""
        val tenNv = staffObj["tenNhanVien"]?.jsonPrimitive?.contentOrNull ?: "Nhân viên $cleanTaiKhoan"
        val vaiTro = staffObj["vaiTro"]?.jsonPrimitive?.contentOrNull ?: "NHAN_VIEN"
        val idNv = staffObj["idNhanVien"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        val quyenHan = staffObj["quyenHan"]?.jsonPrimitive?.contentOrNull.orEmpty()

        // Fail-closed: từ chối ENC: không giải mã được thay vì cho đăng nhập với mọi mật khẩu
        val isMatch = when {
            savedPass.isBlank() -> false
            savedPass.startsWith("ENC:") -> {
                throw Exception("Tài khoản đang dùng mật khẩu cũ (ENC:). Vui lòng đặt lại mật khẩu trên ứng dụng quản lý!")
            }
            else -> PasswordHasher.verify(matKhau, savedPass)
        }

        if (!isMatch) {
            throw Exception("Mật khẩu không chính xác!")
        }

        // Cập nhật lastLogin lên Firebase
        runCatching {
            client.patch(url) {
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject {
                    put("lastLogin", now)
                })
            }
        }

        val user = D_NHANVIEN(
            idNhanVien = idNv,
            tenDangNhap = cleanTaiKhoan,
            tenNhanVien = tenNv,
            loaiNhanVien = vaiTro,
            maQuan = cleanMaQuan,
            trangThai = trangThai,
            quyenHan = quyenHan
        )
        SessionManager.apiToken = null
        SessionManager.updateLanSessionToken("")
        SessionManager.loginSuccess(user, cleanMaQuan)
        return user
    }
}
