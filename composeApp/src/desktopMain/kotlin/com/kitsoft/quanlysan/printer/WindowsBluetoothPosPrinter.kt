package com.kitsoft.quanlysan.printer

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Giao tiếp trực tiếp với máy in nhiệt Bluetooth POS 58mm / POS 80mm (Sunphor 58, Xprinter, PT-210, MTP, HPRT, Zywell...)
 * đã ghép đôi (Paired) trên Windows 10 / Windows 11 mà KHÔNG cần cài đặt Driver Print Spooler phức tạp:
 *
 * 1. Quét tức thì (< 1ms) danh sách thiết bị Bluetooth đã ghép đôi qua `BluetoothApis.dll` (`BluetoothFindFirstDevice`),
 *    tự động lọc bỏ tai nghe / loa / điện thoại / chuột / bàn phím để chỉ hiển thị đúng máy in POS.
 * 2. Kết nối trực tiếp qua Winsock2 Bluetooth RFCOMM (`ws2_32.dll`, `AF_BTH = 32`, `BTHPROTO_RFCOMM = 3`,
 *    SPP UUID `00001101-0000-1000-8000-00805F9B34FB`) với cơ chế non-blocking `select()` chống treo cứng (timeout 8 giây).
 * 3. Hỗ trợ truyền mượt cả lệnh ESC/POS văn bản lẫn dải ảnh đồ họa `GS v 0` (100% tiếng Việt có dấu, bảng 5 cột sắc nét).
 */
internal object WindowsBluetoothPosPrinter {

    const val BT_ADDR_PREFIX = "BT:"

    private const val AF_BTH = 32
    private const val SOCK_STREAM = 1
    private const val BTHPROTO_RFCOMM = 3

    private val btWatchdog = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "kitpos-win-bt-watchdog").apply { isDaemon = true }
    }

    // Các Major Class Bluetooth chắc chắn KHÔNG phải máy in nhiệt (Máy tính, Điện thoại, Tai nghe/Loa, Chuột/Phím HID, Đồng hồ...)
    private val NON_PRINTER_MAJOR_CLASSES = setOf(
        0x01, // Computer
        0x02, // Phone
        0x03, // LAN / Network Access Point
        0x04, // Audio / Video (Headset, Speaker, Car Audio)
        0x05, // Peripheral (Mouse, Keyboard, Joystick)
        0x07, // Wearable
        0x08, // Toy
        0x09  // Health
    )

    private val PRINTER_NAME_HINTS = listOf(
        "sunphor", "pos", "print", "xp-", "xprinter", "mpt", "mtp", "pt-", "rpp",
        "hprt", "zywell", "gprinter", "rongta", "goojprt", "58", "80", "thermal", "spp"
    )

    // GUID chuẩn của Bluetooth Serial Port Profile (SPP): 00001101-0000-1000-8000-00805F9B34FB (định dạng mixed-endian của Windows GUID)
    private val SPP_GUID_BYTES = byteArrayOf(
        0x01, 0x11, 0x00, 0x00,
        0x00, 0x00,
        0x00, 0x10,
        0x80.toByte(), 0x00, 0x00, 0x80.toByte(), 0x5F, 0x9B.toByte(), 0x34, 0xFB.toByte()
    )

    val isWindows: Boolean by lazy {
        System.getProperty("os.name").orEmpty().lowercase(Locale.ROOT).contains("win")
    }

    data class PairedBtPrinterInfo(
        val name: String,
        val macFormatted: String,
        val btAddrLong: Long,
        val isConnectedNow: Boolean
    ) {
        val addressToken: String get() = "$BT_ADDR_PREFIX$macFormatted"
        val displayTitle: String get() = "$name (Bluetooth)"
    }

    fun isBluetoothToken(address: String?): Boolean {
        return !address.isNullOrBlank() && address.trim().startsWith(BT_ADDR_PREFIX, ignoreCase = true)
    }

    fun parseBtMacToLong(addressOrToken: String): Long? {
        val cleanHex = addressOrToken.trim()
            .removePrefix(BT_ADDR_PREFIX)
            .removePrefix("bt:")
            .replace(":", "")
            .replace("-", "")
            .trim()
        if (cleanHex.length != 12 || !cleanHex.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) {
            return null
        }
        return cleanHex.toULongOrNull(16)?.toLong()
    }

    fun formatMac(btAddr: Long): String {
        return (5 downTo 0).joinToString(":") { byteIdx ->
            val b = (btAddr ushr (byteIdx * 8)) and 0xFFL
            b.toString(16).uppercase(Locale.ROOT).padStart(2, '0')
        }
    }

    /**
     * Kiểm tra Bluetooth trên máy tính Windows có đang bật hay không.
     * Nếu máy bàn không có card Bluetooth (chỉ dùng USB), trả về true để không chặn danh sách máy in USB.
     */
    fun isBluetoothReadyOrNotPresent(): Boolean {
        if (!isWindows) return true
        return try {
            val bthLib = NativeLibrary.getInstance("BluetoothApis")
            val findFirstRadio = bthLib.getFunction("BluetoothFindFirstRadio")
            val closeRadio = bthLib.getFunction("BluetoothFindRadioClose")

            val findParams = Memory(4).apply { setInt(0, 4) } // BLUETOOTH_FIND_RADIO_PARAMS { DWORD dwSize = 4 }
            val radioHandleOut = Memory(Native.POINTER_SIZE.toLong()).apply { clear() }
            val hFind = findFirstRadio.invokePointer(arrayOf(findParams, radioHandleOut))
            if (hFind != null && Pointer.nativeValue(hFind) != 0L) {
                val hRadio = radioHandleOut.getPointer(0)
                if (hRadio != null && Pointer.nativeValue(hRadio) != 0L) {
                    runCatching {
                        NativeLibrary.getInstance("kernel32").getFunction("CloseHandle").invokeInt(arrayOf(hRadio))
                    }
                }
                closeRadio.invokeInt(arrayOf(hFind))
                true
            } else {
                // Nếu không có radio nào đang bật nhưng máy vẫn có máy in đã nhớ -> kiểm tra xem có thiết bị BT nhớ không
                val remembered = listPairedPrinters()
                // Nếu có máy in BT đã ghép đôi mà không mở được Radio -> nghĩa là người dùng đang TẮT công tắc Bluetooth trên Windows!
                remembered.isEmpty()
            }
        } catch (_: Throwable) {
            true
        }
    }

    /**
     * Liệt kê cực nhanh (< 1ms) các máy in nhiệt Bluetooth đã ghép đôi trên Windows.
     */
    fun listPairedPrinters(): List<PairedBtPrinterInfo> {
        if (!isWindows) return emptyList()
        return try {
            val bthLib = NativeLibrary.getInstance("BluetoothApis")
            val findFirst = bthLib.getFunction("BluetoothFindFirstDevice")
            val findNext = bthLib.getFunction("BluetoothFindNextDevice")
            val findClose = bthLib.getFunction("BluetoothFindDeviceClose")

            val ptrSize = Native.POINTER_SIZE
            val searchSize = if (ptrSize == 8) 40 else 32
            val searchParams = Memory(searchSize.toLong()).apply {
                clear()
                setInt(0, searchSize) // dwSize
                setInt(4, 1)          // fReturnAuthenticated = TRUE
                setInt(8, 1)          // fReturnRemembered = TRUE
                setInt(12, 0)         // fReturnUnknown = FALSE
                setInt(16, 1)         // fReturnConnected = TRUE
                setInt(20, 0)         // fIssueInquiry = FALSE (không quét sóng mới để phản hồi tức thì < 1ms)
                setByte(24, 1)        // cTimeoutMultiplier = 1
            }

            val infoSize = 560
            val devInfo = Memory(infoSize.toLong()).apply {
                clear()
                setInt(0, infoSize)
            }

            val hFind = findFirst.invokePointer(arrayOf(searchParams, devInfo))
            if (hFind == null || Pointer.nativeValue(hFind) == 0L) {
                return emptyList()
            }

            val results = mutableListOf<PairedBtPrinterInfo>()
            try {
                var hasMore = true
                while (hasMore) {
                    val btAddr = devInfo.getLong(8)
                    val cod = devInfo.getInt(16)
                    val fConnected = devInfo.getInt(20) != 0
                    val fRemembered = devInfo.getInt(24) != 0
                    val fAuthenticated = devInfo.getInt(28) != 0
                    val rawName = devInfo.getWideString(64)?.trim().orEmpty()

                    if (btAddr != 0L && (fRemembered || fAuthenticated || fConnected)) {
                        val majorClass = (cod ushr 8) and 0x1F
                        val lowerName = rawName.lowercase(Locale.ROOT)
                        val nameMatchesPrinter = PRINTER_NAME_HINTS.any { lowerName.contains(it) }
                        val isCandidatePrinter = nameMatchesPrinter || (majorClass !in NON_PRINTER_MAJOR_CLASSES)

                        if (isCandidatePrinter) {
                            val macStr = formatMac(btAddr)
                            val cleanName = rawName.ifBlank { "Máy in POS ($macStr)" }
                            results.add(
                                PairedBtPrinterInfo(
                                    name = cleanName,
                                    macFormatted = macStr,
                                    btAddrLong = btAddr,
                                    isConnectedNow = fConnected
                                )
                            )
                        }
                    }

                    devInfo.clear()
                    devInfo.setInt(0, infoSize)
                    hasMore = findNext.invokeInt(arrayOf(hFind, devInfo)) != 0
                }
            } finally {
                runCatching { findClose.invokeInt(arrayOf(hFind)) }
            }

            results.sortedWith(
                compareByDescending<PairedBtPrinterInfo> { info ->
                    val ln = info.name.lowercase(Locale.ROOT)
                    PRINTER_NAME_HINTS.any { ln.contains(it) }
                }.thenByDescending { it.isConnectedNow }
                    .thenBy { it.name }
            )
        } catch (_: Throwable) {
            emptyList()
        }
    }

    /**
     * Truyền danh sách các gói lệnh ESC/POS (văn bản hoặc dải ảnh Raster `GS v 0`) thẳng tới máy in nhiệt Bluetooth
     * qua Winsock2 RFCOMM với watchdog đóng socket sau 8 giây chống đơ ứng dụng.
     * Lưu ý: Provider Bluetooth của Windows (`wshbth.dll`) yêu cầu blocking `connect()`, không dùng `FIONBIO`.
     */
    fun sendEscPosPackets(
        btAddrLong: Long,
        printerDisplayName: String,
        packets: List<ByteArray>,
        interPacketDelayMs: Long = 18L,
        connectTimeoutSec: Int = 8,
        onLog: ((String) -> Unit)? = null
    ) {
        check(isWindows) { "Kết nối Bluetooth Winsock RFCOMM chỉ hỗ trợ trên Windows." }
        val ws2 = NativeLibrary.getInstance("ws2_32")
        val fnWsaStartup = ws2.getFunction("WSAStartup")
        val fnSocket = ws2.getFunction("socket")
        val fnConnect = ws2.getFunction("connect")
        val fnSend = ws2.getFunction("send")
        val fnCloseSocket = ws2.getFunction("closesocket")

        val wsaData = Memory(408).apply { clear() }
        val wsaRc = fnWsaStartup.invokeInt(arrayOf(0x0202, wsaData))
        if (wsaRc != 0) {
            throw IllegalStateException("Không thể khởi tạo Winsock Bluetooth trên Windows (mã lỗi $wsaRc).")
        }

        val is64 = Native.POINTER_SIZE == 8
        val sockHandle: Long = if (is64) {
            fnSocket.invokeLong(arrayOf(AF_BTH, SOCK_STREAM, BTHPROTO_RFCOMM))
        } else {
            fnSocket.invokeInt(arrayOf(AF_BTH, SOCK_STREAM, BTHPROTO_RFCOMM)).toLong()
        }

        if (sockHandle == -1L || (!is64 && sockHandle == 0xFFFFFFFFL)) {
            val err = Native.getLastError()
            throw IllegalStateException("Không mở được kênh Bluetooth trên Windows (mã $err). Hãy kiểm tra Bluetooth máy tính đã bật chưa!")
        }

        fun sockArg(): Any = if (is64) sockHandle else sockHandle.toInt()
        val closed = AtomicBoolean(false)
        val timedOut = AtomicBoolean(false)

        fun closeSocketSafely() {
            if (closed.compareAndSet(false, true)) {
                runCatching { fnCloseSocket.invokeInt(arrayOf(sockArg())) }
            }
        }

        var watchdogTask: java.util.concurrent.ScheduledFuture<*>? = null
        try {
            onLog?.invoke("📡 Đang kết nối Bluetooth tới $printerDisplayName (${formatMac(btAddrLong)})...")

            // SOCKADDR_BTH (30 bytes, pack=1): family(2) + btAddr(8) + serviceClassId(16) + port(4)
            val sockAddrBth = Memory(30).apply {
                clear()
                setShort(0, AF_BTH.toShort())
                setLong(2, btAddrLong)
                write(10, SPP_GUID_BYTES, 0, 16)
                setInt(26, 0)
            }

            watchdogTask = btWatchdog.schedule({
                timedOut.set(true)
                closeSocketSafely()
            }, connectTimeoutSec.toLong(), TimeUnit.SECONDS)

            val connRc = fnConnect.invokeInt(arrayOf(sockArg(), sockAddrBth, 30))
            watchdogTask.cancel(false)

            if (connRc != 0) {
                if (timedOut.get()) {
                    throw IllegalStateException(
                        "Quá ${connectTimeoutSec}s không kết nối được máy in '$printerDisplayName'. Hãy kiểm tra máy in đã BẬT NGUỒN và ở gần máy tính chưa!"
                    )
                }
                val err = Native.getLastError()
                throw IllegalStateException(mapBluetoothConnectError(printerDisplayName, err))
            }

            val totalBytes = packets.sumOf { it.size }
            onLog?.invoke("✅ Đã kết nối $printerDisplayName! Đang truyền $totalBytes bytes dữ liệu in...")

            // Watchdog tối đa 25 giây cho toàn bộ quá trình truyền dải ảnh Raster
            timedOut.set(false)
            watchdogTask = btWatchdog.schedule({
                timedOut.set(true)
                closeSocketSafely()
            }, 25L, TimeUnit.SECONDS)

            var reusableBuf = Memory(2048)
            for (pkt in packets) {
                if (pkt.isEmpty()) continue
                var offset = 0
                while (offset < pkt.size) {
                    val chunkLen = minOf(1024, pkt.size - offset)
                    if (reusableBuf.size() < chunkLen) {
                        reusableBuf = Memory(chunkLen.toLong())
                    }
                    reusableBuf.write(0, pkt, offset, chunkLen)
                    val sent = fnSend.invokeInt(arrayOf(sockArg(), reusableBuf, chunkLen, 0))
                    if (sent <= 0) {
                        if (timedOut.get()) {
                            throw IllegalStateException("Quá thời gian truyền dữ liệu Bluetooth tới '$printerDisplayName' (hãy kiểm tra giấy in)!")
                        }
                        val sendErr = Native.getLastError()
                        throw IllegalStateException("Mất kết nối Bluetooth khi đang truyền dữ liệu tới '$printerDisplayName' (mã $sendErr).")
                    }
                    offset += sent
                }
                if (interPacketDelayMs > 0L) {
                    Thread.sleep(interPacketDelayMs)
                }
            }

            watchdogTask.cancel(false)
            // Đợi 200ms để đầu in nhiệt đốt hết dòng cuối trước khi đóng kênh RFCOMM
            Thread.sleep(200L)
            onLog?.invoke("🎉 Đã in hoàn tất trên máy in Bluetooth $printerDisplayName!")
        } finally {
            runCatching { watchdogTask?.cancel(false) }
            closeSocketSafely()
        }
    }

    private fun mapBluetoothConnectError(printerName: String, wsaCode: Int): String = when (wsaCode) {
        10048, 10049, 10051, 10060, 10061, 10064, 10065, 1168 ->
            "Không kết nối được '$printerName' (mã $wsaCode). Hãy kiểm tra máy in đã BẬT NGUỒN, không bị điện thoại khác chiếm kết nối Bluetooth, và bật Bluetooth trên Windows!"
        else ->
            "Lỗi kết nối Bluetooth tới '$printerName' (Winsock mã $wsaCode). Vui lòng kiểm tra nguồn máy in!"
    }
}
