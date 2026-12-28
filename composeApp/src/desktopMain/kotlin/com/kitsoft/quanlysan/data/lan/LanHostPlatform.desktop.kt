package com.kitsoft.quanlysan.data.lan

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import com.kitsoft.quanlysan.utils.KitLog
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.awt.image.BufferedImage
import java.net.BindException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap

actual object LanHostPlatform {
    actual val canHostServer: Boolean
        get() = !DesktopRuntimeEnv.isAndroidSimulatorMode && !DesktopRuntimeEnv.isIosSimulatorMode

    actual val canScanQr: Boolean = false

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + AppDiagnosticLogger.coroutineExceptionHandler("LanHostPlatform")
    )
    private val serverMutex = Mutex()

    private val _isRunning = MutableStateFlow(false)
    actual val isRunningFlow: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _runningPort = MutableStateFlow(LanServerConfig.port)
    actual val runningPortFlow: StateFlow<Int> = _runningPort.asStateFlow()

    private val _localIps = MutableStateFlow(detectLanIpv4Addresses())
    actual val localIpsFlow: StateFlow<List<String>> = _localIps.asStateFlow()

    private val clientsMap = ConcurrentHashMap<String, ConnectedClientInfo>()
    private val _connectedClients = MutableStateFlow<List<ConnectedClientInfo>>(emptyList())
    actual val connectedClientsFlow: StateFlow<List<ConnectedClientInfo>> = _connectedClients.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    actual val serverErrorFlow: StateFlow<String?> = _serverError.asStateFlow()

    private val _isSwitching = MutableStateFlow(false)
    actual val isSwitchingFlow: StateFlow<Boolean> = _isSwitching.asStateFlow()

    private val _switchingMessage = MutableStateFlow("")
    actual val switchingMessageFlow: StateFlow<String> = _switchingMessage.asStateFlow()

    @Volatile
    private var serverEngine: EmbeddedServer<CIOApplicationEngine, CIOApplicationEngine.Configuration>? = null
    private var udpResponderJob: Job? = null

    actual fun refreshLocalIps(): List<String> {
        val ips = detectLanIpv4Addresses()
        _localIps.value = ips
        return ips
    }

    actual fun syncServerState() {
        if (!canHostServer) return
        scope.launch {
            syncServerStateAwait()
        }
    }

    actual suspend fun syncServerStateAwait(): Result<String> {
        if (!canHostServer) {
            return Result.failure(IllegalStateException("Chế độ mô phỏng điện thoại không chạy Máy chủ LAN."))
        }
        return if (LanServerConfig.enabled) {
            if (!_isRunning.value || _runningPort.value != LanServerConfig.port) {
                startOrRestartServerSuspend(LanServerConfig.port)
            } else {
                refreshLocalIps()
                val ip = _localIps.value.firstOrNull().orEmpty().ifBlank { "127.0.0.1" }
                AppDiagnosticLogger.connection(
                    action = "Cập nhật cấu hình Máy chủ nội bộ",
                    detail = "Đang chạy tại $ip:${_runningPort.value} • PIN=${LanServerConfig.pin}"
                )
                Result.success("Máy chủ đang hoạt động tại $ip:${_runningPort.value} (PIN: ${LanServerConfig.pin})")
            }
        } else {
            stopServerSuspend()
            Result.success("Đã tắt Máy chủ nội bộ.")
        }
    }

    actual fun startOrRestartServer(port: Int) {
        if (!canHostServer) return
        scope.launch {
            startOrRestartServerSuspend(port)
        }
    }

    actual fun stopServer() {
        // Dừng trực tiếp đồng bộ không sinh anonymous coroutine class ($1.class),
        // tránh lỗi NoClassDefFoundError khi đóng cửa sổ sau lúc Gradle biên dịch đè thư mục build/classes
        try {
            val wasRunning = _isRunning.value
            val prevPort = _runningPort.value
            stopServerInternal()
            if (wasRunning) {
                runCatching { AppDiagnosticLogger.connection("Đã dừng Máy chủ nội bộ", "Cổng $prevPort") }
            }
        } catch (_: Throwable) {
        } finally {
            _isSwitching.value = false
            _switchingMessage.value = ""
        }
    }

    private fun verifyPortAvailableWithRetry(port: Int, maxAttempts: Int = 6) {
        var lastEx: Throwable? = null
        repeat(maxAttempts) { attempt ->
            try {
                ServerSocket().use { probe ->
                    probe.reuseAddress = true
                    probe.bind(InetSocketAddress("0.0.0.0", port))
                }
                return
            } catch (t: Throwable) {
                lastEx = t
                if (attempt < maxAttempts - 1) {
                    runCatching { Thread.sleep(120L) }
                }
            }
        }
        throw (lastEx ?: BindException("Cổng $port đang được sử dụng bởi ứng dụng khác"))
    }

    private suspend fun startOrRestartServerSuspend(port: Int): Result<String> = withContext(Dispatchers.IO) {
        serverMutex.withLock {
            val cleanPort = if (port in 1024..65535) port else 8686
            _isSwitching.value = true
            _switchingMessage.value = "Đang khởi tạo Máy chủ nội bộ trên cổng $cleanPort..."
            try {
                stopServerInternal()
                refreshLocalIps()

                // Kiểm tra trước cổng mạng để chặn đứng lỗi BindException bất đồng bộ của Ktor CIO
                verifyPortAvailableWithRetry(cleanPort)

                val ktorHandler = CoroutineExceptionHandler { _, tr ->
                    val rootMsg = AppDiagnosticLogger.rootCauseMessage(tr)
                    _serverError.value = "Lỗi mạng trên Máy chủ cổng $cleanPort: $rootMsg"
                    AppDiagnosticLogger.error("LAN_SERVER_CIO", "Ngoại lệ luồng Ktor CIO cổng $cleanPort: $rootMsg", tr)
                }

                val appConfig = serverConfig {
                    parentCoroutineContext = SupervisorJob() + Dispatchers.IO + ktorHandler
                    module {
                        configurePosRoutes(cleanPort)
                    }
                }
                val engine = embeddedServer(CIO, appConfig) {
                    connector {
                        host = "0.0.0.0"
                        this.port = cleanPort
                    }
                }
                engine.start(wait = false)
                // Đợi ngắn cho accept socket của CIO ổn định hoàn toàn
                delay(180)

                serverEngine = engine
                _runningPort.value = cleanPort
                _isRunning.value = true
                _serverError.value = null
                startUdpDiscoveryResponder(cleanPort)

                val ipSummary = _localIps.value.joinToString(", ").ifBlank { "127.0.0.1" }
                AppDiagnosticLogger.connection(
                    action = "Đã bật Máy chủ nội bộ (SQLite Host)",
                    detail = "IPs=[$ipSummary] • Port=$cleanPort • PIN=${LanServerConfig.pin}"
                )
                Result.success("Đã bật Máy chủ tại ${_localIps.value.firstOrNull() ?: "127.0.0.1"}:$cleanPort")
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                val root = AppDiagnosticLogger.rootCauseOf(t)
                val friendly = when (root) {
                    is BindException -> "Cổng $cleanPort đang bận (có thể đang mở 1 cửa sổ Máy chủ khác). Hãy đổi sang cổng khác như 8688!"
                    else -> "Không mở được cổng $cleanPort: ${AppDiagnosticLogger.rootCauseMessage(t)}"
                }
                _isRunning.value = false
                _serverError.value = friendly
                AppDiagnosticLogger.connection(
                    action = "Khởi động Máy chủ nội bộ thất bại",
                    detail = friendly,
                    isError = true,
                    tr = t
                )
                Result.failure(Exception(friendly, t))
            } finally {
                _isSwitching.value = false
                _switchingMessage.value = ""
            }
        }
    }

    private suspend fun stopServerSuspend() = withContext(Dispatchers.IO) {
        serverMutex.withLock {
            if (_isRunning.value || serverEngine != null) {
                _isSwitching.value = true
                _switchingMessage.value = "Đang đóng kết nối Máy chủ nội bộ..."
            }
            try {
                val wasRunning = _isRunning.value
                val prevPort = _runningPort.value
                stopServerInternal()
                if (wasRunning) {
                    AppDiagnosticLogger.connection("Đã dừng Máy chủ nội bộ", "Cổng $prevPort")
                }
            } finally {
                _isSwitching.value = false
                _switchingMessage.value = ""
            }
        }
    }

    private fun stopServerInternal() {
        runCatching { udpResponderJob?.cancel() }
        udpResponderJob = null
        val eng = serverEngine
        serverEngine = null
        if (eng != null) {
            runCatching { eng.stop(250, 700) }
                .onFailure { AppDiagnosticLogger.warn("LAN_SERVER", "Cảnh báo khi dừng Ktor Server: ${it.message}", it) }
        }
        clientsMap.clear()
        _connectedClients.value = emptyList()
        _isRunning.value = false
    }

    private fun recordClient(ip: String, rawDeviceHeader: String?, sseActiveDelta: Boolean? = null) {
        val now = System.currentTimeMillis()
        val decodedName = rawDeviceHeader?.takeIf { it.isNotBlank() }?.let {
            runCatching { it.decodeURLQueryComponent() }.getOrDefault(it)
        } ?: "Thiết bị $ip"
        val key = "$ip|$decodedName"
        val prev = clientsMap[key]
        val sseNow = sseActiveDelta ?: (prev?.sseConnected ?: false)
        val isNewClient = prev == null
        clientsMap[key] = ConnectedClientInfo(
            key = key,
            ip = ip,
            deviceName = decodedName,
            lastSeenMs = now,
            sseConnected = sseNow
        )
        if (isNewClient) {
            AppDiagnosticLogger.connection("Thiết bị mới kết nối vào Máy quầy", "$decodedName ($ip)")
        }
        publishClientsSnapshot(now)
    }

    private fun publishClientsSnapshot(now: Long = System.currentTimeMillis()) {
        val staleKeys = clientsMap.entries
            .filter { !it.value.sseConnected && (now - it.value.lastSeenMs) > 180_000L }
            .map { it.key }
        staleKeys.forEach { clientsMap.remove(it) }
        _connectedClients.value = clientsMap.values.sortedByDescending { it.lastSeenMs }
    }

    private fun verifyClientSlotOrError(call: ApplicationCall, ip: String): String? {
        val rawDev = call.request.headers[PosLan.HEADER_DEVICE]
        val decodedName = rawDev?.takeIf { it.isNotBlank() }?.let {
            runCatching { it.decodeURLQueryComponent() }.getOrDefault(it)
        }
        val clientId = call.request.headers[PosLan.HEADER_CLIENT_ID]
        return LicenseManager.checkAndRegisterClientDevice(clientId, decodedName, ip)
    }

    private fun checkPinValid(call: ApplicationCall): Boolean {
        val requiredPin = LanServerConfig.pin.trim()
        if (requiredPin.isEmpty()) return true
        val provided = call.request.headers[PosLan.HEADER_PIN].orEmpty().trim()
        val a = provided.encodeToByteArray()
        val b = requiredPin.encodeToByteArray()
        var diff = a.size xor b.size
        val maxLen = maxOf(a.size, b.size)
        for (i in 0 until maxLen) {
            val ba = if (i < a.size) a[i].toInt() else 0
            val bb = if (i < b.size) b[i].toInt() else 0
            diff = diff or (ba xor bb)
        }
        return diff == 0
    }

    private fun Application.configurePosRoutes(port: Int) {
        routing {
            // 1. Thông tin Máy quầy (không cần PIN để điện thoại dò tìm & kiểm tra tên quán)
            get(PosLan.PATH_INFO) {
                runCatching {
                    val info = PosServerInfo(
                        app = "KitPOS",
                        name = LanServerConfig.displayName,
                        port = port,
                        version = PosChangeBus.version.value,
                        requirePin = LanServerConfig.pin.isNotBlank(),
                        ips = _localIps.value,
                        shop = ShopPreferences.shopName
                    )
                    call.respondText(
                        PosJson.encodeToString(PosServerInfo.serializer(), info),
                        ContentType.Application.Json
                    )
                }.onFailure { err ->
                    AppDiagnosticLogger.error("LAN_HTTP", "Lỗi xử lý /pos/info", err)
                }
            }

            // 2. Kiểm tra kết nối + xác thực mã PIN + lấy version hiện hành
            get(PosLan.PATH_PING) {
                try {
                    val ip = call.request.local.remoteAddress
                    if (!checkPinValid(call)) {
                        AppDiagnosticLogger.warn("LAN_AUTH", "Từ chối kết nối từ $ip do nhập sai mã PIN")
                        call.respondText(
                            """{"ok":false,"e":"Sai mã PIN"}""",
                            ContentType.Application.Json,
                            HttpStatusCode.Unauthorized
                        )
                        return@get
                    }
                    val slotErr = verifyClientSlotOrError(call, ip)
                    if (slotErr != null) {
                        val denied = PosRpcResponse(ok = false, e = slotErr, v = PosChangeBus.version.value)
                        call.respondText(
                            PosJson.encodeToString(PosRpcResponse.serializer(), denied),
                            ContentType.Application.Json,
                            HttpStatusCode.Forbidden
                        )
                        return@get
                    }
                    recordClient(ip, call.request.headers[PosLan.HEADER_DEVICE])
                    call.respondText(
                        """{"ok":true,"v":${PosChangeBus.version.value}}""",
                        ContentType.Application.Json
                    )
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    AppDiagnosticLogger.error("LAN_HTTP", "Lỗi xử lý /pos/ping", t)
                }
            }

            // 3. Điểm cuối RPC duy nhất cho mọi thao tác Đọc / Ghi SQLite từ điện thoại
            post(PosLan.PATH_RPC) {
                try {
                    val ip = call.request.local.remoteAddress
                    if (!checkPinValid(call)) {
                        AppDiagnosticLogger.warn("LAN_AUTH", "Từ chối RPC từ $ip do sai mã PIN")
                        val unauth = PosRpcResponse(ok = false, e = "Sai mã PIN Máy quầy!", v = PosChangeBus.version.value)
                        call.respondText(
                            PosJson.encodeToString(PosRpcResponse.serializer(), unauth),
                            ContentType.Application.Json,
                            HttpStatusCode.Unauthorized
                        )
                        return@post
                    }
                    val slotErr = verifyClientSlotOrError(call, ip)
                    if (slotErr != null) {
                        val denied = PosRpcResponse(ok = false, e = slotErr, v = PosChangeBus.version.value)
                        call.respondText(
                            PosJson.encodeToString(PosRpcResponse.serializer(), denied),
                            ContentType.Application.Json,
                            HttpStatusCode.Forbidden
                        )
                        return@post
                    }
                    recordClient(ip, call.request.headers[PosLan.HEADER_DEVICE])

                    val rawBody = call.receiveText()
                    val req = runCatching { PosJson.decodeFromString(PosRpcRequest.serializer(), rawBody) }.getOrNull()
                    if (req == null) {
                        val bad = PosRpcResponse(ok = false, e = "Yêu cầu JSON không hợp lệ", v = PosChangeBus.version.value)
                        call.respondText(
                            PosJson.encodeToString(PosRpcResponse.serializer(), bad),
                            ContentType.Application.Json,
                            HttpStatusCode.BadRequest
                        )
                        return@post
                    }

                    val rawDevHeader = call.request.headers[PosLan.HEADER_DEVICE]
                    val decodedDevName = rawDevHeader?.takeIf { it.isNotBlank() }?.let {
                        runCatching { it.decodeURLQueryComponent() }.getOrDefault(it)
                    }.orEmpty()
                    val clientIdHeader = call.request.headers[PosLan.HEADER_CLIENT_ID].orEmpty()
                    val resp = PosLanRpcDispatcher.dispatch(
                        req = req,
                        clientDeviceId = clientIdHeader,
                        clientDeviceName = decodedDevName,
                        clientIp = ip
                    )
                    call.respondText(
                        PosJson.encodeToString(PosRpcResponse.serializer(), resp),
                        ContentType.Application.Json
                    )
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    AppDiagnosticLogger.error("LAN_RPC_ROUTE", "Ngoại lệ tại endpoint /pos/rpc: ${t.message}", t)
                    runCatching {
                        val fallback = PosRpcResponse(
                            ok = false,
                            e = AppDiagnosticLogger.rootCauseMessage(t),
                            v = PosChangeBus.version.value
                        )
                        call.respondText(
                            PosJson.encodeToString(PosRpcResponse.serializer(), fallback),
                            ContentType.Application.Json,
                            HttpStatusCode.InternalServerError
                        )
                    }
                }
            }

            // 4. Luồng SSE đẩy tín hiệu thay đổi tức thời (< 50ms) + Heartbeat 25 giây siêu tiết kiệm pin
            get(PosLan.PATH_MIGRATION_EXPORT) {
                try {
                    if (!checkPinValid(call)) {
                        call.respondText("Sai mã PIN Máy cũ!", ContentType.Text.Plain, HttpStatusCode.Unauthorized)
                        return@get
                    }
                    val snap = com.kitsoft.quanlysan.data.local.LocalSqliteService.exportFullSnapshot(ShopPreferences.shopName)
                    val jsonBody = PosJson.encodeToString(
                        com.kitsoft.quanlysan.data.local.SqliteFullBackupSnapshot.serializer(),
                        snap
                    )
                    call.respondText(jsonBody, ContentType.Application.Json)
                } catch (t: Throwable) {
                    if (t is CancellationException) throw t
                    AppDiagnosticLogger.error("LAN_MIGRATION", "Lỗi xuất gói chuyển máy qua LAN", t)
                    call.respondText(
                        t.message ?: "Lỗi xuất dữ liệu chuyển máy",
                        ContentType.Text.Plain,
                        HttpStatusCode.InternalServerError
                    )
                }
            }

            get(PosLan.PATH_EVENTS) {
                if (!checkPinValid(call)) {
                    call.respond(HttpStatusCode.Unauthorized)
                    return@get
                }
                val ip = call.request.local.remoteAddress
                val slotErr = verifyClientSlotOrError(call, ip)
                if (slotErr != null) {
                    call.respondText(slotErr, ContentType.Text.Plain, HttpStatusCode.Forbidden)
                    return@get
                }
                val devHeader = call.request.headers[PosLan.HEADER_DEVICE]
                recordClient(ip, devHeader, sseActiveDelta = true)

                call.response.cacheControl(CacheControl.NoCache(null))
                call.response.headers.append("X-Accel-Buffering", "no")

                val outChannel = Channel<PosChangeEvent>(Channel.BUFFERED)
                val collectorJob = scope.launch {
                    PosChangeBus.events.collect { ev ->
                        outChannel.trySend(ev)
                    }
                }

                try {
                    call.respondTextWriter(contentType = ContentType.Text.EventStream) {
                        val initJson = PosJson.encodeToString(
                            PosChangeEvent.serializer(),
                            PosChangeEvent(v = PosChangeBus.version.value, s = "INIT")
                        )
                        write("data: $initJson\n\n")
                        flush()

                        while (currentCoroutineContext().isActive) {
                            val event = withTimeoutOrNull(PosLan.HEARTBEAT_SECONDS * 1000L) {
                                outChannel.receive()
                            }
                            if (event != null) {
                                val payload = PosJson.encodeToString(PosChangeEvent.serializer(), event)
                                write("data: $payload\n\n")
                                flush()
                            } else {
                                write(": ping\n\n")
                                flush()
                            }
                            recordClient(ip, devHeader, sseActiveDelta = true)
                        }
                    }
                } catch (_: Throwable) {
                    // Điện thoại ngắt kết nối hoặc tắt màn hình
                } finally {
                    collectorJob.cancel()
                    outChannel.close()
                    recordClient(ip, devHeader, sseActiveDelta = false)
                }
            }
        }
    }

    private fun startUdpDiscoveryResponder(httpPort: Int) {
        udpResponderJob?.cancel()
        udpResponderJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                socket = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(PosLan.DISCOVERY_PORT))
                }
                val buf = ByteArray(512)
                while (isActive) {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                    if (msg.startsWith(PosLan.DISCOVERY_REQUEST)) {
                        val safeName = LanServerConfig.displayName.replace("|", " ")
                        val safeShop = ShopPreferences.shopName.replace("|", " ")
                        val replyText = "${PosLan.DISCOVERY_REPLY_PREFIX}$httpPort|$safeName|$safeShop"
                        val replyBytes = replyText.toByteArray(Charsets.UTF_8)
                        val replyPacket = DatagramPacket(replyBytes, replyBytes.size, packet.address, packet.port)
                        runCatching { socket.send(replyPacket) }
                    }
                }
            } catch (t: Throwable) {
                if (isActive && t !is CancellationException) {
                    KitLog.w("LanHostPlatform", "Không mở được cổng UDP tự tìm ${PosLan.DISCOVERY_PORT}: ${t.message}")
                }
            } finally {
                runCatching { socket?.close() }
            }
        }
    }

    private fun detectLanIpv4Addresses(): List<String> {
        val candidates = mutableListOf<Pair<Int, String>>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val nameLower = (nif.name + " " + nif.displayName).lowercase()
                val isVirtual = listOf("wsl", "vethernet", "hyper-v", "virtualbox", "vmware", "docker", "vbox", "loopback", "tun", "tap")
                    .any { nameLower.contains(it) }

                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                        val ip = addr.hostAddress ?: continue
                        val priority = when {
                            isVirtual -> 90
                            ip.startsWith("192.168.") -> 1
                            ip.startsWith("10.") -> 2
                            ip.startsWith("172.") -> 3
                            else -> 10
                        }
                        candidates.add(priority to ip)
                    }
                }
            }
        }
        return candidates
            .sortedBy { it.first }
            .map { it.second }
            .distinct()
    }

    actual fun generateQrImageBitmap(content: String, sizePx: Int): ImageBitmap? {
        if (content.isBlank()) return null
        return runCatching {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val img = BufferedImage(sizePx, sizePx, BufferedImage.TYPE_INT_RGB)
            val dark = 0xFF1E3C72.toInt() // Navy POS
            val light = 0xFFFFFFFF.toInt()
            for (x in 0 until sizePx) {
                for (y in 0 until sizePx) {
                    img.setRGB(x, y, if (matrix.get(x, y)) dark else light)
                }
            }
            img.toComposeImageBitmap()
        }.onFailure { err ->
            AppDiagnosticLogger.warn("QR_GEN", "Không tạo được ảnh QR: ${err.message}", err)
        }.getOrNull()
    }

    actual suspend fun discoverServersOnLan(
        fallbackPort: Int,
        timeoutMs: Long
    ): List<DiscoveredLanServer> = withContext(Dispatchers.IO) {
        AppDiagnosticLogger.connection("Bắt đầu dò tìm Máy quầy trong mạng Wi-Fi", "Cổng dự phòng $fallbackPort")
        val found = ConcurrentHashMap<String, DiscoveredLanServer>()
        runCatching {
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.soTimeout = 350
                val payload = PosLan.DISCOVERY_REQUEST.toByteArray(Charsets.UTF_8)
                val targets = collectBroadcastAddresses()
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
        // Đồng thời thử localhost nếu đang chạy mô phỏng trên cùng máy tính
        if (found.isEmpty() && DesktopRuntimeEnv.isAndroidSimulatorMode) {
            PosLanClient.fetchInfo("127.0.0.1", fallbackPort).onSuccess { info ->
                val preferredHost = info.ips.firstOrNull().orEmpty().ifBlank { "127.0.0.1" }
                found["$preferredHost:$fallbackPort"] = DiscoveredLanServer(
                    host = preferredHost,
                    port = fallbackPort,
                    name = info.name.ifBlank { "Máy quầy $preferredHost" },
                    shop = info.shop
                )
            }
        }
        if (found.isEmpty()) {
            probeSubnetHttp(fallbackPort, found)
        }
        AppDiagnosticLogger.connection("Kết quả dò tìm Máy quầy", "Tìm thấy ${found.size} máy chủ")
        found.values.toList()
    }

    private fun collectBroadcastAddresses(): Set<InetAddress> {
        val set = LinkedHashSet<InetAddress>()
        runCatching { set.add(InetAddress.getByName("255.255.255.255")) }
        runCatching { set.add(InetAddress.getByName("127.0.0.1")) }
        runCatching {
            val nifs = NetworkInterface.getNetworkInterfaces() ?: return set
            while (nifs.hasMoreElements()) {
                val nif = nifs.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                nif.interfaceAddresses.forEach { ia ->
                    ia.broadcast?.let { set.add(it) }
                }
            }
        }
        return set
    }

    private suspend fun probeSubnetHttp(port: Int, out: ConcurrentHashMap<String, DiscoveredLanServer>) {
        val myIp = detectLanIpv4Addresses().firstOrNull() ?: return
        val prefix = myIp.substringBeforeLast(".", "")
        if (prefix.isBlank()) return
        val sem = Semaphore(32)
        coroutineScope {
            (1..254).map { lastOctet ->
                val candidate = "$prefix.$lastOctet"
                async {
                    sem.withPermit {
                        withTimeoutOrNull(650L) {
                            PosLanClient.fetchInfo(candidate, port).onSuccess { info ->
                                out["$candidate:$port"] = DiscoveredLanServer(
                                    host = candidate,
                                    port = port,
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

    actual fun startQrScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        onError("Quét mã QR bằng Camera chỉ dùng trên Điện thoại Android. Trên máy tính bạn có thể bấm \"Tự tìm IP\" hoặc nhập IP.")
    }

    actual fun startBarcodeScan(
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        onError("Trên máy tính, hãy cắm súng quét mã vạch USB và quét trực tiếp vào ô tìm kiếm (máy quét sẽ tự gõ mã + Enter).")
    }
}
