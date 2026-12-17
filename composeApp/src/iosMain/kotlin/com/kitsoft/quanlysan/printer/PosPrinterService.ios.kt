@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.kitsoft.quanlysan.printer

import com.kitsoft.quanlysan.utils.KitLog
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.useContents
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import platform.CoreBluetooth.*
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.UIKit.*
import platform.darwin.NSObject
import kotlin.coroutines.resume

/**
 * Triển khai máy in nhiệt Bluetooth POS 58mm / POS 80mm (CoreBluetooth BLE ESC/POS)
 * và in A4 / A5 / AirPrint / PDF gốc (`UIPrintInteractionController`) trên iOS (iPhone & iPad).
 *
 * Cơ chế hoạt động:
 * 1. Lần đầu in hoặc bấm quét: khởi tạo `CBCentralManager` với `CBCentralManagerOptionShowPowerAlertKey = true`
 *    để iOS tự hỏi quyền Bluetooth và nhắc bật Bluetooth nếu đang tắt, đồng thời quét danh sách máy in BLE ở gần.
 * 2. Khi người dùng chọn kết nối 1 máy in: lưu bền vững UUID + Tên máy in vào `NSUserDefaults` làm mặc định.
 * 3. Các lần in sau: tự động dùng `retrievePeripheralsWithIdentifiers` kết nối thẳng vào máy in mặc định và in ngay
 *    mà không hỏi lại (trừ khi máy in tắt nguồn hoặc người dùng chủ động đổi máy in trong Cài đặt).
 */
actual object PosPrinterService {

    private const val KEY_DEFAULT_PRINTER_UUID = "KS_IOS_DEFAULT_BT_PRINTER_UUID_V1"
    private const val KEY_DEFAULT_PRINTER_NAME = "KS_IOS_DEFAULT_BT_PRINTER_NAME_V1"

    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val printJobMutex = Mutex()

    // Các Service UUID phổ biến trên hầu hết máy in nhiệt Bluetooth POS 58mm / 80mm (Xprinter, Zywell, HPRT, PT-210, MTP, Rongta, Gprinter...)
    private val KNOWN_PRINTER_SERVICE_UUIDS = listOf(
        "18F0",
        "E7810A71-73AE-499D-8C15-FAA9AEF0C3F2",
        "49535343-FE7D-4AE5-8FA9-9FAFD205E455",
        "FFE0",
        "FF00",
        "AE30",
        "FFF0"
    )

    // Các Characteristic UUID ghi lệnh ESC/POS ưu tiên cao nhất
    private val PREFERRED_WRITE_CHAR_UUIDS = setOf(
        "2AF1",
        "BEF8D6C9-9C21-4C9E-B632-BD58C1009F9F",
        "49535343-8841-43F4-A8D4-ECBE34729BB3",
        "49535343-1E4D-4BD9-BA61-23C647249616",
        "FFE1",
        "FF02",
        "AE01",
        "FFF2",
        "FFF1"
    )

    private val IGNORED_SYSTEM_SERVICE_UUIDS = setOf(
        "1800", "1801", "180A", "180F", "1805", "1812"
    )

    private val PRINTER_NAME_KEYWORDS = listOf(
        "pos", "print", "mpt", "mtp", "xp-", "xprinter", "rpp", "pt-", "hprt",
        "zywell", "gprinter", "thermal", "inner", "58", "80", "ble", "bt", "spp", "rongta", "goojprt"
    )

    private data class DiscoveredBleEntry(
        val peripheral: CBPeripheral,
        val name: String,
        val rssi: Int,
        val isLikelyPrinter: Boolean
    )

    private var centralManager: CBCentralManager? = null
    private var scanAutoStopJob: Job? = null
    private var isCurrentlyScanning: Boolean = false
    private val discoveredMap = linkedMapOf<String, DiscoveredBleEntry>()

    // Giữ tham chiếu mạnh (strong reference) cho Peripheral đang kết nối & các chờ bất đồng bộ để ARC không thu hồi giữa chừng
    private var activePeripheral: CBPeripheral? = null
    private var pendingPoweredOnWaiter: CompletableDeferred<Long>? = null
    private var pendingConnectWaiter: CompletableDeferred<Result<CBPeripheral>>? = null
    private var pendingCharacteristicWaiter: CompletableDeferred<Result<CBCharacteristic>>? = null
    private var pendingChunkWriteWaiter: CompletableDeferred<Result<Unit>>? = null
    private var remainingServicesToInspect: Int = 0
    private val candidateWriteChars = mutableListOf<CBCharacteristic>()

    private fun looksLikePrinterName(name: String): Boolean {
        val lower = name.lowercase()
        return PRINTER_NAME_KEYWORDS.any { lower.contains(it) }
    }

    private val peripheralDelegate = object : NSObject(), CBPeripheralDelegateProtocol {
        override fun peripheral(peripheral: CBPeripheral, didDiscoverServices: NSError?) {
            val waiter = pendingCharacteristicWaiter ?: return
            if (didDiscoverServices != null) {
                pendingCharacteristicWaiter = null
                waiter.complete(Result.failure(Exception("Lỗi đọc dịch vụ máy in: ${didDiscoverServices.localizedDescription}")))
                return
            }
            val services = peripheral.services()?.filterIsInstance<CBService>()
                ?.filter { svc -> svc.UUID.UUIDString().uppercase() !in IGNORED_SYSTEM_SERVICE_UUIDS }
                .orEmpty()

            if (services.isEmpty()) {
                pendingCharacteristicWaiter = null
                waiter.complete(Result.failure(Exception("Thiết bị Bluetooth này không hỗ trợ cổng in nhiệt ESC/POS.")))
                return
            }

            candidateWriteChars.clear()
            remainingServicesToInspect = services.size
            for (service in services) {
                peripheral.discoverCharacteristics(null, forService = service)
            }
        }

        override fun peripheral(
            peripheral: CBPeripheral,
            didDiscoverCharacteristicsForService: CBService,
            error: NSError?
        ) {
            val waiter = pendingCharacteristicWaiter ?: return
            if (error == null) {
                val chars = didDiscoverCharacteristicsForService.characteristics()
                    ?.filterIsInstance<CBCharacteristic>()
                    .orEmpty()
                for (ch in chars) {
                    val props = ch.properties()
                    val writable = (props and CBCharacteristicPropertyWriteWithoutResponse) != 0uL ||
                        (props and CBCharacteristicPropertyWrite) != 0uL
                    if (writable) {
                        candidateWriteChars.add(ch)
                    }
                }
            }

            remainingServicesToInspect = (remainingServicesToInspect - 1).coerceAtLeast(0)
            if (remainingServicesToInspect == 0) {
                pendingCharacteristicWaiter = null
                val bestChar = selectBestWriteCharacteristic(candidateWriteChars)
                if (bestChar != null) {
                    waiter.complete(Result.success(bestChar))
                } else {
                    waiter.complete(Result.failure(Exception("Không tìm thấy kênh truyền dữ liệu in trên thiết bị Bluetooth này.")))
                }
            }
        }

        override fun peripheral(
            peripheral: CBPeripheral,
            didWriteValueForCharacteristic: CBCharacteristic,
            error: NSError?
        ) {
            val chunkWaiter = pendingChunkWriteWaiter ?: return
            pendingChunkWriteWaiter = null
            if (error != null) {
                chunkWaiter.complete(Result.failure(Exception(error.localizedDescription)))
            } else {
                chunkWaiter.complete(Result.success(Unit))
            }
        }
    }

    private val centralDelegate = object : NSObject(), CBCentralManagerDelegateProtocol {
        override fun centralManagerDidUpdateState(central: CBCentralManager) {
            val st = central.state()
            if (st != CBCentralManagerStateUnknown && st != CBCentralManagerStateResetting) {
                pendingPoweredOnWaiter?.complete(st)
                pendingPoweredOnWaiter = null
            }
            if (st == CBCentralManagerStatePoweredOn) {
                refreshSystemConnectedAndSavedPeripherals(central)
                startBleScanWindow(central, durationMs = 12_000L)
            } else {
                isCurrentlyScanning = false
            }
        }

        override fun centralManager(
            central: CBCentralManager,
            didDiscoverPeripheral: CBPeripheral,
            advertisementData: Map<Any?, *>,
            RSSI: NSNumber
        ) {
            val uuid = didDiscoverPeripheral.identifier().UUIDString()
            val advName = (advertisementData[CBAdvertisementDataLocalNameKey] as? String)?.trim().orEmpty()
            val periphName = didDiscoverPeripheral.name()?.trim().orEmpty()
            val advServices = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? List<*>)
                ?.filterIsInstance<CBUUID>()
                ?.map { it.UUIDString().uppercase() }
                .orEmpty()
            val hasKnownPrinterService = advServices.any { svcUuid ->
                KNOWN_PRINTER_SERVICE_UUIDS.any { it.equals(svcUuid, ignoreCase = true) }
            }
            val connectableNum = advertisementData[CBAdvertisementDataIsConnectable] as? NSNumber
            val isConnectable = connectableNum == null || connectableNum.boolValue

            val resolvedName = when {
                advName.isNotBlank() -> advName
                periphName.isNotBlank() -> periphName
                hasKnownPrinterService -> "Máy in POS (${uuid.takeLast(6)})"
                else -> ""
            }
            // Bỏ qua các beacon ẩn không tên & không phải dịch vụ máy in để danh sách sạch, dễ chọn
            if (resolvedName.isBlank() || !isConnectable) return

            val rssiVal = RSSI.intValue.let { if (it == 127 || it == 0) -65 else it }
            val likelyPrinter = hasKnownPrinterService || looksLikePrinterName(resolvedName)
            val prev = discoveredMap[uuid]
            discoveredMap[uuid] = DiscoveredBleEntry(
                peripheral = didDiscoverPeripheral,
                name = if (advName.isNotBlank()) advName else (prev?.name?.ifBlank { resolvedName } ?: resolvedName),
                rssi = rssiVal,
                isLikelyPrinter = likelyPrinter || (prev?.isLikelyPrinter == true)
            )

            // Nếu đúng là máy in mặc định đã lưu nhưng trước đó chưa có tên đẹp thì cập nhật luôn tên
            if (uuid == getLastConnectedPrinterAddress() && resolvedName.isNotBlank()) {
                NSUserDefaults.standardUserDefaults.setObject(resolvedName, forKey = KEY_DEFAULT_PRINTER_NAME)
            }
        }

        override fun centralManager(central: CBCentralManager, didConnectPeripheral: CBPeripheral) {
            val waiter = pendingConnectWaiter ?: return
            pendingConnectWaiter = null
            waiter.complete(Result.success(didConnectPeripheral))
        }

        @ObjCSignatureOverride
        override fun centralManager(
            central: CBCentralManager,
            didFailToConnectPeripheral: CBPeripheral,
            error: NSError?
        ) {
            val waiter = pendingConnectWaiter ?: return
            pendingConnectWaiter = null
            waiter.complete(
                Result.failure(
                    Exception(error?.localizedDescription ?: "Không thể kết nối tới máy in Bluetooth.")
                )
            )
        }

        @ObjCSignatureOverride
        override fun centralManager(
            central: CBCentralManager,
            didDisconnectPeripheral: CBPeripheral,
            error: NSError?
        ) {
            pendingChunkWriteWaiter?.let { w ->
                pendingChunkWriteWaiter = null
                w.complete(Result.failure(Exception(error?.localizedDescription ?: "Máy in Bluetooth đã ngắt kết nối.")))
            }
            pendingCharacteristicWaiter?.let { w ->
                pendingCharacteristicWaiter = null
                w.complete(Result.failure(Exception(error?.localizedDescription ?: "Máy in Bluetooth đã ngắt kết nối.")))
            }
        }
    }

    private fun selectBestWriteCharacteristic(candidates: List<CBCharacteristic>): CBCharacteristic? {
        if (candidates.isEmpty()) return null
        // 1. Ưu tiên characteristic nằm trong bảng UUID máy in POS tiêu chuẩn
        val preferred = candidates.firstOrNull { ch ->
            ch.UUID.UUIDString().uppercase() in PREFERRED_WRITE_CHAR_UUIDS
        }
        if (preferred != null) return preferred

        // 2. Ưu tiên characteristic thuộc Service máy in POS tiêu chuẩn
        val inKnownService = candidates.firstOrNull { ch ->
            val svcUuid = ch.service()?.UUID?.UUIDString()?.uppercase().orEmpty()
            KNOWN_PRINTER_SERVICE_UUIDS.any { it.equals(svcUuid, ignoreCase = true) }
        }
        if (inKnownService != null) return inKnownService

        // 3. Ưu tiên WriteWithoutResponse (tốc độ cao cho ESC/POS), sau đó tới Write có phản hồi
        return candidates.firstOrNull { ch ->
            (ch.properties() and CBCharacteristicPropertyWriteWithoutResponse) != 0uL
        } ?: candidates.first()
    }

    private fun ensureCentralInitializedOnMain(showPowerAlert: Boolean): CBCentralManager {
        val existing = centralManager
        if (existing != null) {
            // Nếu Bluetooth đang tắt mà người dùng chủ động yêu cầu bật lại -> khởi tạo lại với ShowPowerAlertKey = true để iOS bật thông báo hệ thống
            if (showPowerAlert && existing.state() == CBCentralManagerStatePoweredOff) {
                val recreated = CBCentralManager(
                    delegate = centralDelegate,
                    queue = null,
                    options = mapOf<Any?, Any>(CBCentralManagerOptionShowPowerAlertKey to true)
                )
                centralManager = recreated
                return recreated
            }
            return existing
        }
        val created = CBCentralManager(
            delegate = centralDelegate,
            queue = null,
            options = mapOf<Any?, Any>(CBCentralManagerOptionShowPowerAlertKey to showPowerAlert)
        )
        centralManager = created
        return created
    }

    private fun refreshSystemConnectedAndSavedPeripherals(central: CBCentralManager) {
        if (central.state() != CBCentralManagerStatePoweredOn) return
        // 1. Nạp các máy in BLE đang kết nối sẵn ở tầng hệ thống iOS
        runCatching {
            val cbuuids = KNOWN_PRINTER_SERVICE_UUIDS.map { CBUUID.UUIDWithString(it) }
            val connectedList = central.retrieveConnectedPeripheralsWithServices(cbuuids)
                .filterIsInstance<CBPeripheral>()
            for (p in connectedList) {
                val id = p.identifier().UUIDString()
                val name = p.name()?.trim().orEmpty().ifBlank { "Máy in POS (${id.takeLast(6)})" }
                discoveredMap[id] = DiscoveredBleEntry(
                    peripheral = p,
                    name = name,
                    rssi = -40,
                    isLikelyPrinter = true
                )
            }
        }

        // 2. Khôi phục máy in mặc định đã lưu lần trước qua NSUUID
        val savedUuidStr = getLastConnectedPrinterAddress()
        if (!savedUuidStr.isNullOrBlank()) {
            runCatching {
                val nsUuid = NSUUID(uUIDString = savedUuidStr)
                val retrieved = central.retrievePeripheralsWithIdentifiers(listOf(nsUuid))
                    .filterIsInstance<CBPeripheral>()
                    .firstOrNull()
                if (retrieved != null) {
                    val savedName = NSUserDefaults.standardUserDefaults.stringForKey(KEY_DEFAULT_PRINTER_NAME)
                        ?.trim().orEmpty()
                    val resolvedName = retrieved.name()?.trim()?.takeIf { it.isNotEmpty() }
                        ?: savedName.ifBlank { "Máy in mặc định (${savedUuidStr.takeLast(6)})" }
                    val prev = discoveredMap[savedUuidStr]
                    discoveredMap[savedUuidStr] = DiscoveredBleEntry(
                        peripheral = retrieved,
                        name = resolvedName,
                        rssi = prev?.rssi ?: -50,
                        isLikelyPrinter = true
                    )
                }
            }
        }
    }

    private fun startBleScanWindow(central: CBCentralManager, durationMs: Long = 12_000L) {
        if (central.state() != CBCentralManagerStatePoweredOn) return
        if (!isCurrentlyScanning) {
            isCurrentlyScanning = true
            central.scanForPeripheralsWithServices(
                serviceUUIDs = null,
                options = mapOf<Any?, Any>(CBCentralManagerScanOptionAllowDuplicatesKey to false)
            )
        }
        scanAutoStopJob?.cancel()
        scanAutoStopJob = mainScope.launch {
            delay(durationMs)
            runCatching {
                if (isCurrentlyScanning) {
                    centralManager?.stopScan()
                    isCurrentlyScanning = false
                }
            }
        }
    }

    private fun stopBleScanNow() {
        scanAutoStopJob?.cancel()
        scanAutoStopJob = null
        if (isCurrentlyScanning) {
            runCatching { centralManager?.stopScan() }
            isCurrentlyScanning = false
        }
    }

    actual fun hasBluetoothPermission(): Boolean {
        return CBManager.authorization == CBManagerAuthorizationAllowedAlways
    }

    actual fun isBluetoothEnabled(): Boolean {
        val auth = CBManager.authorization
        if (auth != CBManagerAuthorizationAllowedAlways) return false
        val mgr = centralManager
        if (mgr != null) {
            val st = mgr.state()
            // Khi mới khởi tạo tức thì (Unknown/Resetting), tạm coi là đang sẵn sàng để không nháy cảnh báo sai
            return st == CBCentralManagerStatePoweredOn ||
                st == CBCentralManagerStateUnknown ||
                st == CBCentralManagerStateResetting
        }
        mainScope.launch {
            ensureCentralInitializedOnMain(showPowerAlert = false)
        }
        return true
    }

    actual fun requestBluetoothPermission() {
        mainScope.launch {
            val mgr = ensureCentralInitializedOnMain(showPowerAlert = true)
            if (mgr.state() == CBCentralManagerStatePoweredOn) {
                refreshSystemConnectedAndSavedPeripherals(mgr)
                startBleScanWindow(mgr, durationMs = 14_000L)
            }
        }
    }

    actual fun openBluetoothSettings() {
        mainScope.launch {
            val mgr = centralManager
            if (mgr != null && mgr.state() == CBCentralManagerStatePoweredOff) {
                // Kích hoạt hộp thoại bật Bluetooth gốc của iOS (có nút chuyển thẳng vào Cài đặt Bluetooth)
                ensureCentralInitializedOnMain(showPowerAlert = true)
            } else {
                openAppSettings()
            }
        }
    }

    actual fun openAppSettings() {
        mainScope.launch {
            val url = NSURL.URLWithString(UIApplicationOpenSettingsURLString) ?: return@launch
            UIApplication.sharedApplication.openURL(
                url,
                options = emptyMap<Any?, Any>(),
                completionHandler = null
            )
        }
    }

    actual fun getLastConnectedPrinterAddress(): String? {
        return NSUserDefaults.standardUserDefaults.stringForKey(KEY_DEFAULT_PRINTER_UUID)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun getLastConnectedPrinterName(): String? {
        return NSUserDefaults.standardUserDefaults.stringForKey(KEY_DEFAULT_PRINTER_NAME)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    actual fun saveLastConnectedPrinterAddress(address: String) {
        val clean = address.trim()
        val defaults = NSUserDefaults.standardUserDefaults
        if (clean.isEmpty()) {
            defaults.removeObjectForKey(KEY_DEFAULT_PRINTER_UUID)
            defaults.removeObjectForKey(KEY_DEFAULT_PRINTER_NAME)
        } else {
            defaults.setObject(clean, forKey = KEY_DEFAULT_PRINTER_UUID)
            val knownName = discoveredMap[clean]?.name?.trim().orEmpty()
            if (knownName.isNotEmpty()) {
                defaults.setObject(knownName, forKey = KEY_DEFAULT_PRINTER_NAME)
            }
        }
        defaults.synchronize()
    }

    actual fun getPairedPrinters(): List<BluetoothPrinter> {
        val savedAddr = getLastConnectedPrinterAddress()
        val savedName = getLastConnectedPrinterName()

        if (hasBluetoothPermission()) {
            mainScope.launch {
                val mgr = ensureCentralInitializedOnMain(showPowerAlert = false)
                if (mgr.state() == CBCentralManagerStatePoweredOn) {
                    refreshSystemConnectedAndSavedPeripherals(mgr)
                    if (!printJobMutex.isLocked) {
                        startBleScanWindow(mgr, durationMs = 10_000L)
                    }
                }
            }
        }

        val snapshot = discoveredMap.entries.map { (uuid, entry) ->
            val isDefaultOrConnected = (uuid == savedAddr) || (entry.peripheral.state() == CBPeripheralStateConnected)
            Triple(
                BluetoothPrinter(
                    name = entry.name,
                    address = uuid,
                    isConnected = isDefaultOrConnected
                ),
                entry.isLikelyPrinter,
                entry.rssi
            )
        }.toMutableList()

        // Đảm bảo máy in mặc định đã lưu luôn xuất hiện đầu danh sách ngay cả khi mới mở app
        if (!savedAddr.isNullOrBlank() && snapshot.none { it.first.address == savedAddr }) {
            snapshot.add(
                0,
                Triple(
                    BluetoothPrinter(
                        name = savedName ?: "Máy in mặc định (${savedAddr.takeLast(6)})",
                        address = savedAddr,
                        isConnected = true
                    ),
                    true,
                    0
                )
            )
        }

        return snapshot
            .sortedWith(
                compareByDescending<Triple<BluetoothPrinter, Boolean, Int>> { it.first.address == savedAddr }
                    .thenByDescending { it.second }
                    .thenByDescending { it.third }
                    .thenBy { it.first.name }
            )
            .map { it.first }
    }

    private fun ByteArray.toNSDataSlice(offset: Int, length: Int): NSData {
        if (length <= 0) return NSData()
        return this.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(offset), length = length.toULong())
        }
    }

    private suspend fun sendBytesToBlePrinter(
        deviceAddress: String,
        payload: ByteArray,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> = printJobMutex.withLock {
        withContext(Dispatchers.Main) {
            fun log(msg: String) {
                KitLog.i("PosPrinterService.iOS", msg)
                onLog?.invoke(msg)
            }

            val cleanAddr = deviceAddress.trim()
            if (cleanAddr.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Chưa chọn máy in Bluetooth!"))
            }

            val auth = CBManager.authorization
            if (auth == CBManagerAuthorizationDenied || auth == CBManagerAuthorizationRestricted) {
                return@withContext Result.failure(
                    IllegalStateException("Chưa cấp quyền Bluetooth cho BanLe. Vui lòng bật quyền Bluetooth trong Cài đặt iOS!")
                )
            }

            val central = ensureCentralInitializedOnMain(showPowerAlert = true)
            var state = central.state()
            if (state == CBCentralManagerStateUnknown || state == CBCentralManagerStateResetting) {
                log("⏳ Đang khởi động Bluetooth trên iOS...")
                val waiter = CompletableDeferred<Long>()
                pendingPoweredOnWaiter = waiter
                state = withTimeoutOrNull(4_000L) { waiter.await() } ?: central.state()
                pendingPoweredOnWaiter = null
            }

            when (state) {
                CBCentralManagerStateUnauthorized -> {
                    return@withContext Result.failure(
                        IllegalStateException("Quyền Bluetooth chưa được cấp. Vui lòng cho phép Bluetooth để kết nối máy in!")
                    )
                }
                CBCentralManagerStatePoweredOff -> {
                    return@withContext Result.failure(
                        IllegalStateException("Bluetooth trên iPhone/iPad đang tắt. Vui lòng bật Bluetooth để in hóa đơn!")
                    )
                }
                CBCentralManagerStateUnsupported -> {
                    return@withContext Result.failure(
                        IllegalStateException("Thiết bị này không hỗ trợ kết nối Bluetooth BLE.")
                    )
                }
            }

            refreshSystemConnectedAndSavedPeripherals(central)

            var targetPeripheral: CBPeripheral? = discoveredMap[cleanAddr]?.peripheral
            if (targetPeripheral == null) {
                runCatching {
                    val nsUuid = NSUUID(uUIDString = cleanAddr)
                    targetPeripheral = central.retrievePeripheralsWithIdentifiers(listOf(nsUuid))
                        .filterIsInstance<CBPeripheral>()
                        .firstOrNull()
                }
            }

            if (targetPeripheral == null) {
                log("🔍 Đang tìm máy in đã lưu ở gần...")
                startBleScanWindow(central, durationMs = 4_000L)
                var waited = 0L
                while (targetPeripheral == null && waited < 3_600L) {
                    delay(300L)
                    waited += 300L
                    targetPeripheral = discoveredMap[cleanAddr]?.peripheral
                }
            }

            val peripheral = targetPeripheral
                ?: return@withContext Result.failure(
                    IllegalStateException("Không tìm thấy máy in Bluetooth. Hãy kiểm tra máy in đã bật nguồn và đặt ở gần!")
                )

            stopBleScanNow()
            activePeripheral = peripheral
            peripheral.delegate = peripheralDelegate

            try {
                if (peripheral.state() != CBPeripheralStateConnected) {
                    log("📡 Đang kết nối tới ${peripheral.name() ?: "máy in"}...")
                    val connWaiter = CompletableDeferred<Result<CBPeripheral>>()
                    pendingConnectWaiter = connWaiter
                    central.connectPeripheral(peripheral, options = null)
                    val connRes = withTimeoutOrNull(8_000L) { connWaiter.await() }
                    pendingConnectWaiter = null
                    if (connRes == null) {
                        runCatching { central.cancelPeripheralConnection(peripheral) }
                        return@withContext Result.failure(
                            Exception("Quá 8 giây không kết nối được máy in. Vui lòng kiểm tra máy in đã bật nguồn chưa!")
                        )
                    }
                    if (connRes.isFailure) {
                        return@withContext Result.failure(
                            connRes.exceptionOrNull() ?: Exception("Kết nối máy in Bluetooth thất bại.")
                        )
                    }
                }

                log("🔎 Đang mở kênh truyền lệnh ESC/POS...")
                val charWaiter = CompletableDeferred<Result<CBCharacteristic>>()
                pendingCharacteristicWaiter = charWaiter
                peripheral.discoverServices(null)
                val charRes = withTimeoutOrNull(6_000L) { charWaiter.await() }
                pendingCharacteristicWaiter = null
                if (charRes == null) {
                    return@withContext Result.failure(Exception("Quá thời gian dò kênh in trên máy in Bluetooth."))
                }
                val writeChar = charRes.getOrElse { err ->
                    return@withContext Result.failure(err)
                }

                val props = writeChar.properties()
                val useWithoutResponse = (props and CBCharacteristicPropertyWriteWithoutResponse) != 0uL
                val writeType = if (useWithoutResponse) {
                    CBCharacteristicWriteWithoutResponse
                } else {
                    CBCharacteristicWriteWithResponse
                }
                val maxBleLen = peripheral.maximumWriteValueLengthForType(writeType).toInt()
                val chunkSize = if (useWithoutResponse) {
                    maxBleLen.coerceIn(20, 120)
                } else {
                    maxBleLen.coerceIn(20, 160)
                }

                log("🖨️ Đang truyền ${payload.size} bytes (gói $chunkSize bytes)...")
                var offset = 0
                while (offset < payload.size) {
                    val len = minOf(chunkSize, payload.size - offset)
                    val sliceData = payload.toNSDataSlice(offset, len)
                    if (useWithoutResponse) {
                        peripheral.writeValue(sliceData, forCharacteristic = writeChar, type = CBCharacteristicWriteWithoutResponse)
                        delay(18L)
                    } else {
                        val ackWaiter = CompletableDeferred<Result<Unit>>()
                        pendingChunkWriteWaiter = ackWaiter
                        peripheral.writeValue(sliceData, forCharacteristic = writeChar, type = CBCharacteristicWriteWithResponse)
                        val ackRes = withTimeoutOrNull(3_500L) { ackWaiter.await() }
                        pendingChunkWriteWaiter = null
                        if (ackRes == null) {
                            return@withContext Result.failure(Exception("Máy in ngừng phản hồi khi đang nhận dữ liệu."))
                        }
                        ackRes.getOrElse { err ->
                            return@withContext Result.failure(err)
                        }
                    }
                    offset += len
                }

                delay(180L)
                saveLastConnectedPrinterAddress(cleanAddr)
                log("✅ Đã in thành công và ghi nhớ máy in mặc định!")
                Result.success(true)
            } finally {
                pendingConnectWaiter = null
                pendingCharacteristicWaiter = null
                pendingChunkWriteWaiter = null
                runCatching { central.cancelPeripheralConnection(peripheral) }
                activePeripheral = null
            }
        }
    }

    actual suspend fun printReceipt(
        deviceAddress: String,
        receipt: ReceiptData,
        printMode: PrintMode,
        copies: Int,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> {
        if (copies <= 0) return Result.success(true)
        val safeCopies = copies.coerceIn(1, 10)
        val explicitFmt = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
        val printerName = discoveredMap[deviceAddress.trim()]?.name ?: getLastConnectedPrinterName()
        val format = when {
            explicitFmt.isThermalRoll -> explicitFmt
            com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat.isThermalRoll ->
                com.kitsoft.quanlysan.config.ShopPreferences.invoicePaperFormat
            else -> InvoicePaperFormat.suggestFromPrinterName(printerName) ?: InvoicePaperFormat.POS_58
        }
        val cols = if (format == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
        val withAccents = (printMode == PrintMode.TEXT_WITH_ACCENTS)
        val copyReceipts = ReceiptPrintTracker.prepareCopiesAndLog(
            receipt = receipt,
            copies = safeCopies,
            hinhThucIn = "${format.code}_BLE",
            targetLabel = printerName ?: deviceAddress
        )
        val chunks = copyReceipts.map { copyReceipt ->
            CommonEscPosBuilder.buildReceiptTextBytes(
                receipt = copyReceipt,
                withAccents = withAccents,
                columns = cols
            )
        }
        val escPosBytes = ByteArray(chunks.sumOf { it.size }).also { combined ->
            var offset = 0
            for (b in chunks) {
                b.copyInto(combined, destinationOffset = offset)
                offset += b.size
            }
        }
        return sendBytesToBlePrinter(
            deviceAddress = deviceAddress,
            payload = escPosBytes,
            onLog = onLog
        )
    }

    actual suspend fun printQuickTest(
        deviceAddress: String,
        printMode: PrintMode,
        paperFormat: InvoicePaperFormat,
        onLog: ((String) -> Unit)?
    ): Result<Boolean> {
        val devName = discoveredMap[deviceAddress.trim()]?.name
            ?: getLastConnectedPrinterName()
            ?: "POS Printer"
        val effectiveFmt = if (paperFormat.isThermalRoll) {
            paperFormat
        } else {
            InvoicePaperFormat.suggestFromPrinterName(devName) ?: InvoicePaperFormat.POS_58
        }
        val testCols = if (effectiveFmt == InvoicePaperFormat.POS_80) CommonEscPosBuilder.COLUMNS_K80 else CommonEscPosBuilder.COLUMNS_K58
        val withAccents = (printMode == PrintMode.TEXT_WITH_ACCENTS)
        val testBytes = CommonEscPosBuilder.buildQuickTestBytes(
            deviceName = devName,
            address = deviceAddress,
            withAccents = withAccents,
            columns = testCols
        )
        return sendBytesToBlePrinter(
            deviceAddress = deviceAddress,
            payload = testBytes,
            onLog = onLog
        )
    }

    actual fun supportsSystemPdfPrint(): Boolean = true

    actual suspend fun printOrExportPdf(receipt: ReceiptData, copies: Int): Result<String> = withContext(Dispatchers.Main) {
        runCatching {
            if (copies <= 0) return@runCatching "Không in (số lượng phiếu = 0)"
            val safeCopies = copies.coerceIn(1, 10)
            val format = InvoicePaperFormat.fromCode(receipt.paperFormatCode)
            val copyReceipts = ReceiptPrintTracker.prepareCopiesAndLog(
                receipt = receipt,
                copies = safeCopies,
                hinhThucIn = format.code,
                targetLabel = "iOS AirPrint/PDF"
            )
            val html = if (copyReceipts.size == 1) {
                CommonEscPosBuilder.buildReceiptHtml(copyReceipts.first(), format)
            } else {
                val firstHtml = CommonEscPosBuilder.buildReceiptHtml(copyReceipts.first(), format)
                val headPart = firstHtml.substringBefore("<body", "")
                val bodyOpenTag = "<body" + firstHtml.substringAfter("<body", "").substringBefore(">") + ">"
                buildString {
                    append(headPart)
                    append(bodyOpenTag)
                    copyReceipts.forEachIndexed { i, cp ->
                        val cpHtml = CommonEscPosBuilder.buildReceiptHtml(cp, format)
                        val bodyContent = cpHtml.substringAfter("<body", "")
                            .substringAfter(">", cpHtml)
                            .substringBeforeLast("</body>", cpHtml)
                        append(bodyContent)
                        if (i < copyReceipts.lastIndex) {
                            append("<div style=\"page-break-after: always;\"></div>")
                        }
                    }
                    append("</body></html>")
                }
            }
            val formatter = UIMarkupTextPrintFormatter(markupText = html)
            val info = UIPrintInfo.printInfo()
            val safeCode = receipt.soHoaDonText.ifBlank { receipt.tenSan }.ifBlank { "HoaDon" }
            info.jobName = "BanLe_${format.code}_$safeCode"
            info.outputType = UIPrintInfoOutputType.UIPrintInfoOutputGeneral

            val controller = UIPrintInteractionController.sharedPrintController
            controller.printInfo = info
            controller.printFormatter = formatter

            suspendCancellableCoroutine<String> { cont ->
                val completion: (UIPrintInteractionController?, Boolean, NSError?) -> Unit = { _, completed, err ->
                    if (cont.isActive) {
                        when {
                            err != null -> cont.resumeWith(Result.failure(Exception(err.localizedDescription)))
                            completed -> cont.resume("Đã in hóa đơn ${format.badgeLabel} qua trình in iOS!")
                            else -> cont.resume("Đã đóng hộp thoại in ${format.badgeLabel}.")
                        }
                    }
                }

                val isPad = UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad
                val rootView = UIApplication.sharedApplication.keyWindow?.rootViewController?.view
                val presented = if (isPad && rootView != null) {
                    val centerX = rootView.bounds.useContents { size.width / 2.0 }
                    controller.presentFromRect(
                        rect = CGRectMake(centerX, 60.0, 1.0, 1.0),
                        inView = rootView,
                        animated = true,
                        completionHandler = completion
                    )
                } else {
                    controller.presentAnimated(animated = true, completionHandler = completion)
                }

                if (!presented && cont.isActive) {
                    cont.resumeWith(Result.failure(Exception("Không thể mở hộp thoại In hệ thống trên thiết bị iOS này.")))
                }
            }
        }
    }

    // Giữ tham chiếu mạnh cho bảng chia sẻ ảnh hóa đơn khi đang mở trên iPhone / iPad
    private var activeShareController: UIActivityViewController? = null

    actual suspend fun printByPaperFormat(
        receipt: ReceiptData,
        paperFormat: InvoicePaperFormat,
        printMode: PrintMode,
        copies: Int
    ): Result<String> {
        if (copies <= 0) {
            return Result.success("Không in (số lượng phiếu = 0)")
        }
        val safeCopies = copies.coerceIn(1, 10)
        val taggedReceipt = receipt.copy(
            paperFormatCode = paperFormat.code,
            isTabularInvoiceLayout = receipt.isTabularInvoiceLayout || com.kitsoft.quanlysan.config.ShopPreferences.isTabularLayoutPreferred()
        )
        if (!paperFormat.isThermalRoll) {
            return printOrExportPdf(taggedReceipt, copies = safeCopies)
        }

        val savedAddr = getLastConnectedPrinterAddress()
        if (savedAddr.isNullOrBlank()) {
            return Result.failure(
                IllegalStateException("Chưa chọn máy in Bluetooth mặc định. Vui lòng chọn máy in để kết nối!")
            )
        }
        val btRes = printReceipt(savedAddr, taggedReceipt, printMode, copies = safeCopies)
        return if (btRes.isSuccess) {
            val savedName = getLastConnectedPrinterName()
            val suffix = if (!savedName.isNullOrBlank()) " ($savedName)" else ""
            val copyText = if (safeCopies > 1) " • $safeCopies phiếu" else ""
            Result.success("Đã in hóa đơn ${paperFormat.badgeLabel}$copyText$suffix thành công!")
        } else {
            Result.failure(
                btRes.exceptionOrNull() ?: Exception("Không kết nối được máy in Bluetooth ${paperFormat.badgeLabel}.")
            )
        }
    }

    actual suspend fun shareReceiptAsImage(receipt: ReceiptData): Result<String> = withContext(Dispatchers.Main) {
        runCatching {
            val renderedImage = IosReceiptShareRenderer.renderReceiptImage(receipt)
                ?: throw IllegalStateException("Không thể kết xuất ảnh hóa đơn để chia sẻ.")
            val presenter = com.kitsoft.quanlysan.data.local.LocalImagePlatform.findTopViewController()
                ?: throw IllegalStateException("Không tìm thấy cửa sổ hiển thị iOS để mở bảng Chia sẻ.")

            val activityVC = UIActivityViewController(
                activityItems = listOf(renderedImage),
                applicationActivities = null
            )
            activityVC.setCompletionWithItemsHandler { _, _, _, _ ->
                activeShareController = null
            }

            if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) {
                activityVC.popoverPresentationController?.let { pop ->
                    pop.sourceView = presenter.view
                    val (midX, midY) = presenter.view.bounds.useContents {
                        (size.width / 2.0) to (size.height / 2.0)
                    }
                    pop.sourceRect = CGRectMake(midX, midY, 1.0, 1.0)
                    pop.permittedArrowDirections = 0uL
                }
            }

            activeShareController = activityVC
            presenter.presentViewController(activityVC, animated = true, completion = null)
            "Đã mở bảng chia sẻ ảnh hóa đơn!"
        }
    }

    actual suspend fun printSilentlyOnLocalHost(
        receipt: ReceiptData,
        clientPaperFormatCode: String,
        copies: Int
    ): Result<String> = Result.failure(
        IllegalStateException("Thiết bị iOS không đóng vai trò Máy chủ in nội bộ.")
    )
}
