package com.kitsoft.quanlysan.data.lan

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.getPlatform
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * Client HTTP gọi Máy quầy (điện thoại -> máy tính quầy). Mọi request đều kèm mã PIN.
 */
object PosLanClient {

    internal val http: HttpClient by lazy {
        HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 4_000
                requestTimeoutMillis = 12_000
                socketTimeoutMillis = 12_000
            }
            expectSuccess = false
        }
    }

    /** Tên thiết bị gửi lên máy chủ để hiển thị danh sách máy đang kết nối (mã hóa URL vì header chỉ nhận ASCII) */
    fun deviceLabel(): String {
        val staff = SessionManager.currentUser?.tenNhanVien.orEmpty()
        val devName = com.kitsoft.quanlysan.data.DeviceIdentity.displayName
        val raw = if (staff.isBlank()) devName else "$devName • $staff"
        return raw.encodeURLParameter()
    }

    fun HttpRequestBuilder.applyPosHeaders(pin: String = AppConfig.mayQuayPin) {
        header(PosLan.HEADER_PIN, pin)
        header(PosLan.HEADER_DEVICE, deviceLabel())
        header(PosLan.HEADER_CLIENT_ID, LicenseManager.getOrCreateClientDeviceId())
    }

    private fun baseUrl(host: String = AppConfig.mayQuayHost, port: Int = AppConfig.mayQuayPort): String {
        if (host.isBlank()) throw PosOfflineException("Chưa nhập địa chỉ IP Máy quầy! Vào Cài đặt hoặc màn hình đăng nhập để kết nối.")
        return "http://$host:$port"
    }

    /**
     * Gọi 1 thao tác trên Máy quầy.
     * @throws PosOfflineException khi không kết nối được (mất Wi-Fi, máy quầy tắt...)
     * @throws PosServerException khi máy quầy từ chối (sai PIN, dữ liệu không hợp lệ...)
     */
    suspend fun call(
        method: String,
        args: JsonObject,
        rid: String = PosLan.newRequestId(),
        fromOutbox: Boolean = false
    ): JsonElement {
        val url = baseUrl() + PosLan.PATH_RPC
        val sessionToken = if (method == "login") "" else SessionManager.lanSessionToken
        val body = PosJson.encodeToString(
            PosRpcRequest.serializer(),
            PosRpcRequest(m = method, a = args, rid = rid, st = sessionToken, q = fromOutbox)
        )
        val response = try {
            http.post(url) {
                applyPosHeaders()
                contentType(ContentType.Application.Json)
                setBody(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            LanConnectionState.markOffline(t.message)
            AppDiagnosticLogger.connection(
                action = "Mất kết nối RPC tới Máy quầy ($method)",
                detail = "${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort} — ${AppDiagnosticLogger.rootCauseMessage(t)}",
                isError = true,
                tr = t
            )
            throw PosOfflineException("Mất kết nối Máy quầy ${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}")
        }

        val text = response.bodyAsText()
        if (response.status == HttpStatusCode.Unauthorized) {
            LanConnectionState.markOffline("Sai mã PIN")
            AppDiagnosticLogger.connection("Máy quầy từ chối xác thực PIN", "${AppConfig.mayQuayHost}:${AppConfig.mayQuayPort}", isError = true)
            throw PosServerException("Sai mã PIN Máy quầy! Vui lòng kiểm tra lại mã PIN trên máy tính quầy.", isRetryable = true)
        }
        val parsed = runCatching { PosJson.decodeFromString(PosRpcResponse.serializer(), text) }.getOrNull()
            ?: throw PosServerException(
                "Máy quầy phản hồi không hợp lệ (HTTP ${response.status.value})",
                isRetryable = response.status.value >= 500 || response.status == HttpStatusCode.Forbidden || response.status.value in 200..299
            )
        LanConnectionState.markOnline(parsed.v)
        if (!parsed.ok) {
            throw PosServerException(
                parsed.e.ifBlank { "Máy quầy từ chối thao tác $method" },
                isRetryable = response.status.value >= 500 || response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.Forbidden
            )
        }
        return parsed.r
    }

    /** Đọc thông tin máy chủ (không cần PIN) - dùng để kiểm tra đúng là Máy quầy KitPOS */
    suspend fun fetchInfo(host: String, port: Int): Result<PosServerInfo> = runCatching {
        val response = try {
            http.get(baseUrl(host, port) + PosLan.PATH_INFO)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw PosOfflineException("Không tìm thấy Máy quầy tại $host:$port. Kiểm tra cùng Wi-Fi và máy quầy đã bật chế độ máy chủ.")
        }
        if (!response.status.isSuccess()) throw PosServerException("Địa chỉ $host:$port không phải Máy quầy KitPOS")
        PosJson.decodeFromString(PosServerInfo.serializer(), response.bodyAsText())
    }

    /** Kiểm tra kết nối + mã PIN */
    suspend fun testConnection(host: String, port: Int, pin: String): Result<PosServerInfo> = runCatching {
        AppDiagnosticLogger.connection("Kiểm tra kết nối & PIN Máy quầy", "$host:$port")
        val info = fetchInfo(host, port).getOrThrow()
        val response = try {
            http.get(baseUrl(host, port) + PosLan.PATH_PING) { applyPosHeaders(pin) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            AppDiagnosticLogger.connection("Mất kết nối khi ping Máy quầy", "$host:$port", isError = true, tr = t)
            throw PosOfflineException("Mất kết nối khi kiểm tra mã PIN")
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            AppDiagnosticLogger.connection("Sai mã PIN khi thử kết nối Máy quầy", "$host:$port", isError = true)
            throw PosServerException("Sai mã PIN! Xem mã PIN trong Cài đặt của máy quầy.")
        }
        if (response.status == HttpStatusCode.Forbidden) {
            val bodyTxt = runCatching { response.bodyAsText() }.getOrDefault("")
            val parsedErr = runCatching { PosJson.decodeFromString(PosRpcResponse.serializer(), bodyTxt).e }.getOrDefault("")
            val msg = parsedErr.ifBlank { "Máy chủ đã đạt tối đa số lượng máy con theo gói bản quyền hiện tại!" }
            AppDiagnosticLogger.connection("Vượt hạn mức máy con khi thử kết nối Máy quầy", "$host:$port -> $msg", isError = true)
            throw PosServerException(msg)
        }
        if (!response.status.isSuccess()) {
            AppDiagnosticLogger.connection("Máy quầy phản hồi HTTP lỗi", "$host:$port -> HTTP ${response.status.value}", isError = true)
            throw PosServerException("Máy quầy lỗi (HTTP ${response.status.value})")
        }
        AppDiagnosticLogger.connection("Kết nối Máy quầy hợp lệ", "${info.name} ($host:$port)")
        info
    }

    /** Gửi lệnh chốt Tính tiền từ Máy con về Máy chủ (Máy chủ tự động in nếu số lượng phiếu > 0) */
    suspend fun sendTinhTienCommandToHost(idBan: Long, copies: Int? = null): Result<String> = runCatching {
        require(idBan > 0L) { "Đã lưu lựa chọn In trên Máy chủ cho các đơn tiếp theo!" }
        val actor = SessionManager.currentUser
        val safeCopies = copies?.coerceIn(0, 5)
        call(
            method = "chotTinhTien",
            args = kotlinx.serialization.json.buildJsonObject {
                put("idBan", kotlinx.serialization.json.JsonPrimitive(idBan))
                put("actorUsername", kotlinx.serialization.json.JsonPrimitive(actor?.tenDangNhap.orEmpty()))
                put("actorName", kotlinx.serialization.json.JsonPrimitive(actor?.tenNhanVien.orEmpty()))
                put("skipHostAutoPrint", kotlinx.serialization.json.JsonPrimitive(safeCopies == 0))
                if (safeCopies != null) {
                    put("printCopies", kotlinx.serialization.json.JsonPrimitive(safeCopies))
                }
            }
        )
        if (safeCopies != null && safeCopies > 0) {
            "Đã gửi lệnh Tạm tính về Máy chủ (tự in $safeCopies phiếu)!"
        } else {
            "Đã gửi lệnh Tạm tính về Máy chủ (Máy chủ tự in khi số lượng phiếu > 0)!"
        }
    }

    /** Gửi lệnh in lại hóa đơn đã thanh toán về Máy chủ (khi Máy con chọn In trên Máy chủ) */
    suspend fun reprintReceiptOnHost(
        receipt: com.kitsoft.quanlysan.printer.ReceiptData,
        copies: Int,
        paperFormatCode: String
    ): Result<String> = runCatching {
        val safeCopies = copies.coerceIn(1, 5)
        val encoded = PosJson.encodeToString(
            com.kitsoft.quanlysan.printer.ReceiptData.serializer(),
            receipt
        )
        val res = call(
            method = "printReceiptOnHost",
            args = kotlinx.serialization.json.buildJsonObject {
                put("receiptJson", kotlinx.serialization.json.JsonPrimitive(encoded))
                put("copies", kotlinx.serialization.json.JsonPrimitive(safeCopies))
                put("paperFormatCode", kotlinx.serialization.json.JsonPrimitive(paperFormatCode))
            }
        )
        res.toString().trim('"').ifBlank { "Đã gửi lệnh in $safeCopies phiếu về Máy chủ!" }
    }
}
