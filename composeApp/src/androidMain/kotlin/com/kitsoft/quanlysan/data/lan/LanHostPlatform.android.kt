package com.kitsoft.quanlysan.data.lan

import androidx.compose.ui.graphics.ImageBitmap
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.kitsoft.quanlysan.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap

actual object LanHostPlatform {
    actual val canHostServer: Boolean = false
    actual val canScanQr: Boolean = true

    private val _isRunning = MutableStateFlow(false)
    actual val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _runningPort = MutableStateFlow(8686)
    actual val runningPortFlow: StateFlow<Int> = _runningPort.asStateFlow()

    private val _localIps = MutableStateFlow(detectPhoneIpv4())
    actual val localIpsFlow: StateFlow<List<String>> = _localIps.asStateFlow()

    private val _connectedClients = MutableStateFlow<List<ConnectedClientInfo>>(emptyList())
    actual val connectedClientsFlow: StateFlow<List<ConnectedClientInfo>> = _connectedClients.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    actual val serverErrorFlow: StateFlow<String?> = _serverError.asStateFlow()

    private val _isSwitching = MutableStateFlow(false)
    actual val isSwitchingFlow: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _switchingMessage = MutableStateFlow("")
    actual val switchingMessageFlow: StateFlow<String> = _switchingMessage.asStateFlow()

    actual fun syncServerState() {
        refreshLocalIps()
    }

    actual suspend fun syncServerStateAwait(): Result<String> {
        refreshLocalIps()
        return Result.success("Đã làm mới địa chỉ mạng trên điện thoại.")
    }

    actual fun startOrRestartServer(port: Int) {}
    actual fun stopServer() {}

    actual fun refreshLocalIps(): List<String> {
        val ips = detectPhoneIpv4()
        _localIps.value = ips
        return ips
    }

    actual fun generateQrImageBitmap(content: String, sizePx: Int): ImageBitmap? = null

    actual suspend fun discoverServersOnLan(
        fallbackPort: Int,
        timeoutMs: Long
    ): List<DiscoveredLanServer> = withContext(Dispatchers.IO) {
        val found = ConcurrentHashMap<String, DiscoveredLanServer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350
                val payload = PosLan.DISCOVERY_REQUEST.toByteArray(Charsets.UTF_8)
                val targets = LinkedHashSet<InetAddress>()
                runCatching { targets.add(InetAddress.getByName("255.255.255.255")) }
                runCatching {
                    val nifs = NetworkInterface.getNetworkInterfaces()
                    while (nifs != null && nifs.hasMoreElements()) {
                        val nif = nifs.nextElement()
                        if (!nif.isUp || nif.isLoopback) continue
                        nif.interfaceAddresses.forEach { ia ->
                            ia.broadcast?.let { targets.add(it) }
                        }
                    }
                }
                targets.forEach { target ->
                    runCatching {
                        socket.send(DatagramPacket(payload, payload.size, target, PosLan.DISCOVERY_PORT))
                    }
                }
                val deadline = System.currentTimeMillis() + timeoutMs
                val buf = ByteArray(512)
                while (System.currentTimeMillis() < deadline) {
                    val pkt = DatagramPacket(buf, buf.size)
                    val ok = runCatching { socket.receive(pkt); true }.getOrDefault(false)
                    if (!ok) continue
                    val text = String(pkt.data, 0, pkt.length, Charsets.UTF_8).trim()
                    if (text.startsWith(PosLan.DISCOVERY_REPLY_PREFIX)) {
                        val parts = text.removePrefix(PosLan.DISCOVERY_REPLY_PREFIX).split("|")
                        val host = pkt.address.hostAddress ?: continue
                        val port = parts.getOrNull(0)?.toIntOrNull() ?: fallbackPort
                        val name = parts.getOrNull(1).orEmpty().ifBlank { "Máy quầy $host" }
                        val shop = parts.getOrNull(2).orEmpty()
                        found["$host:$port"] = DiscoveredLanServer(host, port, name, shop)
                    }
                }
            }
        }

        // Dự phòng nếu Router Wi-Fi chặn gói UDP broadcast: quét nhanh HTTP /pos/info trên cùng lớp mạng /24
        if (found.isEmpty()) {
            val myIp = detectPhoneIpv4().firstOrNull()
            val prefix = myIp?.substringBeforeLast(".", "").orEmpty()
            if (prefix.isNotBlank()) {
                val sem = Semaphore(32)
                coroutineScope {
                    (1..254).map { lastOctet ->
                        val candidate = "$prefix.$lastOctet"
                        async {
                            sem.withPermit {
                                withTimeoutOrNull(650L) {
                                    PosLanClient.fetchInfo(candidate, fallbackPort).onSuccess { info ->
                                        found["$candidate:$fallbackPort"] = DiscoveredLanServer(
                                            host = candidate,
                                            port = fallbackPort,
                                            name = info.name.ifBlank { "Máy quầy $candidate" },
                                            shop = info.shop
                                        )
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }

        found.values.toList()
    }

    actual fun startQrScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = MainActivity.currentActivity?.get()
        if (activity == null) {
            onError("Không mở được bộ quét QR. Bạn vui lòng nhập địa chỉ IP bên dưới.")
            return
        }
        try {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_QR_CODE,
                    Barcode.FORMAT_CODE_128,
                    Barcode.FORMAT_CODE_39,
                    Barcode.FORMAT_CODE_93,
                    Barcode.FORMAT_DATA_MATRIX,
                    Barcode.FORMAT_AZTEC
                )
                .enableAutoZoom()
                .build()
            val scanner = GmsBarcodeScanning.getClient(activity, options)
            scanner.startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isNotEmpty()) {
                        onResult(raw)
                    } else {
                        onError("Mã QR trống hoặc không đọc được, vui lòng thử lại hoặc nhập IP.")
                    }
                }
                .addOnFailureListener { e ->
                    onError("Chưa quét được mã QR (${e.localizedMessage ?: "thiếu dịch vụ Google Scanner"}). Bạn có thể bấm \"Tự tìm\" hoặc nhập IP trực tiếp.")
                }
        } catch (e: Exception) {
            onError("Thiết bị không hỗ trợ quét QR trực tiếp. Vui lòng nhập IP hoặc bấm \"Tự tìm\".")
        }
    }

    actual fun startBarcodeScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        val activity = MainActivity.currentActivity?.get()
        if (activity == null) {
            onError("Không mở được Camera quét mã vạch. Vui lòng gõ mã hàng thủ công.")
            return
        }
        try {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_CODE_128,
                    Barcode.FORMAT_CODE_39,
                    Barcode.FORMAT_CODE_93,
                    Barcode.FORMAT_ITF,
                    Barcode.FORMAT_QR_CODE,
                    Barcode.FORMAT_DATA_MATRIX
                )
                .enableAutoZoom()
                .build()
            GmsBarcodeScanning.getClient(activity, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isNotEmpty()) onResult(raw) else onError("Không đọc được mã vạch, vui lòng thử lại hoặc gõ mã thủ công.")
                }
                .addOnFailureListener { e ->
                    onError("Chưa quét được mã (${e.localizedMessage ?: "thiếu dịch vụ Google Scanner"}). Bạn có thể gõ mã thủ công.")
                }
        } catch (e: Exception) {
            onError("Thiết bị không hỗ trợ quét mã vạch bằng Camera. Vui lòng gõ mã thủ công.")
        }
    }

    private fun detectPhoneIpv4(): List<String> {
        val result = mutableListOf<String>()
        runCatching {
            val nifs = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (nifs.hasMoreElements()) {
                val nif = nifs.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        addr.hostAddress?.let { result.add(it) }
                    }
                }
            }
        }
        return result.distinct()
    }
}
