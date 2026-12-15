package com.kitsoft.quanlysan.data.lan

import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

actual object LanHostPlatform {
    actual val canHostServer: Boolean = false
    actual val canScanQr: Boolean = false

    private val _isRunning = MutableStateFlow(false)
    actual val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _runningPort = MutableStateFlow(8686)
    actual val runningPortFlow: StateFlow<Int> = _runningPort.asStateFlow()

    private val _localIps = MutableStateFlow<List<String>>(emptyList())
    actual val localIpsFlow: StateFlow<List<String>> = _localIps.asStateFlow()

    private val _connectedClients = MutableStateFlow<List<ConnectedClientInfo>>(emptyList())
    actual val connectedClientsFlow: StateFlow<List<ConnectedClientInfo>> = _connectedClients.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    actual val serverErrorFlow: StateFlow<String?> = _serverError.asStateFlow()

    private val _isSwitching = MutableStateFlow(false)
    actual val isSwitchingFlow: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _switchingMessage = MutableStateFlow("")
    actual val switchingMessageFlow: StateFlow<String> = _switchingMessage.asStateFlow()

    actual fun syncServerState() {}
    actual suspend fun syncServerStateAwait(): Result<String> = Result.success("")
    actual fun startOrRestartServer(port: Int) {}
    actual fun stopServer() {}
    actual fun refreshLocalIps(): List<String> = emptyList()
    actual fun generateQrImageBitmap(content: String, sizePx: Int): ImageBitmap? = null
    actual suspend fun discoverServersOnLan(fallbackPort: Int, timeoutMs: Long): List<DiscoveredLanServer> = emptyList()
    actual fun startQrScan(onResult: (String) -> Unit, onError: (String) -> Unit) {
        onError("Thiết bị này chưa hỗ trợ quét QR, vui lòng nhập địa chỉ IP và mã PIN.")
    }

    actual fun startBarcodeScan(onResult: (String) -> Unit, onError: (String) -> Unit) {
        onError("Thiết bị này chưa hỗ trợ quét mã vạch bằng Camera, vui lòng gõ mã hàng.")
    }
}
