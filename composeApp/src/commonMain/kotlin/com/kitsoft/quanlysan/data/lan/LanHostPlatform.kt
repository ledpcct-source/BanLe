package com.kitsoft.quanlysan.data.lan

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.StateFlow

data class ConnectedClientInfo(
    val key: String,
    val ip: String,
    val deviceName: String,
    val lastSeenMs: Long,
    val sseConnected: Boolean = false
)

data class DiscoveredLanServer(
    val host: String,
    val port: Int,
    val name: String,
    val shop: String = ""
)

/**
 * Cầu nối đa nền tảng cho tính năng Máy quầy nội bộ (LAN):
 *  - Desktop: chạy Ktor Server (REST + SSE), phản hồi UDP tự tìm, lấy IP mạng LAN, tạo ảnh mã QR
 *  - Android: quét mã QR bằng Google Code Scanner, gửi UDP broadcast + quét dải mạng tìm Máy quầy
 *  - iOS: hỗ trợ nhập IP/PIN và đồng bộ SSE tiết kiệm pin
 */
expect object LanHostPlatform {
    val canHostServer: Boolean
    val canScanQr: Boolean

    val isRunningFlow: StateFlow<Boolean>
    val runningPortFlow: StateFlow<Int>
    val localIpsFlow: StateFlow<List<String>>
    val connectedClientsFlow: StateFlow<List<ConnectedClientInfo>>
    val serverErrorFlow: StateFlow<String?>
    val isSwitchingFlow: StateFlow<Boolean>
    val switchingMessageFlow: StateFlow<String>

    fun syncServerState()
    suspend fun syncServerStateAwait(): Result<String>
    fun startOrRestartServer(port: Int)
    fun stopServer()
    fun refreshLocalIps(): List<String>

    fun generateQrImageBitmap(content: String, sizePx: Int = 512): ImageBitmap?

    suspend fun discoverServersOnLan(
        fallbackPort: Int = 8686,
        timeoutMs: Long = 1400L
    ): List<DiscoveredLanServer>

    fun startQrScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    )

    /** Quét mã vạch sản phẩm (EAN-13, EAN-8, UPC, Code128, Code39, QR...) bằng Camera - dùng khi nhập & bán hàng */
    fun startBarcodeScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    )
}
