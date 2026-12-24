package com.kitsoft.quanlysan.data.lan

import com.kitsoft.quanlysan.utils.kmpSynchronized
import io.ktor.http.decodeURLQueryComponent
import io.ktor.http.encodeURLParameter
import kotlinx.datetime.Clock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

/**
 * Giao thức Máy quầy (LAN nội bộ):
 *  - Ghi / đọc dữ liệu: HTTP POST /pos/rpc (JSON, mỗi thao tác 1 request, có mã requestId chống trùng)
 *  - Báo thay đổi tức thời: SSE GET /pos/events (1 kết nối mở lâu, máy chủ chỉ đẩy tín hiệu nhỏ {v, s})
 *  - Giữ kết nối: dòng chú thích ": ping" mỗi 25 giây trong luồng SSE
 *  - Tìm máy chủ: UDP broadcast cổng 8687 (chỉ chạy khi bấm "Tự tìm")
 */
object PosLan {
    const val HEADER_PIN = "X-Pos-Pin"
    const val HEADER_DEVICE = "X-Pos-Device"
    const val HEADER_CLIENT_ID = "X-Pos-Client-Id"

    const val PATH_INFO = "/pos/info"
    const val PATH_PING = "/pos/ping"
    const val PATH_RPC = "/pos/rpc"
    const val PATH_EVENTS = "/pos/events"
    const val PATH_MIGRATION_EXPORT = "/pos/migration-export"

    const val DISCOVERY_PORT = 8687
    const val DISCOVERY_REQUEST = "KITPOS_DISCOVER_V1"
    const val DISCOVERY_REPLY_PREFIX = "KITPOS_SERVER_V1|"

    /** Khoảng gửi heartbeat của máy chủ (giây). Client coi mất kết nối nếu quá 70 giây không nhận được gì. */
    const val HEARTBEAT_SECONDS = 25L
    const val CLIENT_IDLE_TIMEOUT_MS = 70_000L

    private val ridLock = Any()
    private var ridCounter = 0L

    fun newRequestId(): String {
        val next = kmpSynchronized(ridLock) { ++ridCounter }
        return "${Clock.System.now().toEpochMilliseconds()}-$next-${(1000..9999).random()}"
    }
}

val PosJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
}

@Serializable
data class PosRpcRequest(
    val m: String,
    val a: JsonObject = JsonObject(emptyMap()),
    val rid: String = "",
    val st: String = "",
    val q: Boolean = false
)

@Serializable
data class PosRpcResponse(
    val ok: Boolean,
    val r: JsonElement = JsonNull,
    val e: String = "",
    val v: Long = 0
)

@Serializable
data class PosServerInfo(
    val app: String = "KitPOS",
    val name: String = "",
    val port: Int = 0,
    val version: Long = 0,
    val requirePin: Boolean = true,
    val ips: List<String> = emptyList(),
    val shop: String = ""
)

@Serializable
data class PosChangeEvent(
    val v: Long,
    val s: String,
    val remote: Boolean = false
)

/**
 * Thông tin kết nối Máy quầy (dùng cho mã QR và kết quả tự tìm)
 */
data class PosConnectInfo(
    val host: String,
    val port: Int,
    val pin: String = "",
    val name: String = ""
) {
    fun toQrString(): String = buildString {
        append("kitpos://connect?h=").append(host.encodeURLParameter())
        append("&p=").append(port)
        if (pin.isNotBlank()) append("&k=").append(pin.encodeURLParameter())
        if (name.isNotBlank()) append("&n=").append(name.encodeURLParameter())
    }

    companion object {
        /** Đọc mã QR "kitpos://connect?h=..&p=..&k=..&n=.." hoặc chuỗi "192.168.1.5:8686" */
        fun parse(raw: String?, defaultPort: Int = 8686): PosConnectInfo? {
            val text = raw?.trim().orEmpty()
            if (text.isBlank()) return null
            if (text.startsWith("kitpos://", ignoreCase = true)) {
                val query = text.substringAfter("?", "")
                val params = query.split("&").mapNotNull { part ->
                    val k = part.substringBefore("=", "")
                    val v = part.substringAfter("=", "")
                    if (k.isBlank()) null else k to runCatching { v.decodeURLQueryComponent() }.getOrDefault(v)
                }.toMap()
                val host = params["h"].orEmpty()
                if (host.isBlank()) return null
                return PosConnectInfo(
                    host = host,
                    port = params["p"]?.toIntOrNull() ?: defaultPort,
                    pin = params["k"].orEmpty(),
                    name = params["n"].orEmpty()
                )
            }
            val clean = text.removePrefix("http://").removePrefix("https://").substringBefore("/")
            val host = clean.substringBefore(":")
            val port = clean.substringAfter(":", "").toIntOrNull() ?: defaultPort
            val looksLikeHost = host.isNotBlank() && host.all { it.isLetterOrDigit() || it == '.' || it == '-' }
            return if (looksLikeHost) PosConnectInfo(host = host, port = port) else null
        }
    }
}

class PosOfflineException(message: String) : Exception(message)
class PosServerException(message: String, val isRetryable: Boolean = false) : Exception(message)
