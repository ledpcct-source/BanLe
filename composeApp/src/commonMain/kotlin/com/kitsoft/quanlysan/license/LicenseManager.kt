package com.kitsoft.quanlysan.license

import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.KitStorage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.head
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.math.ceil

/**
 * Trung tâm quản lý Bản quyền Pro, Mã hóa HWID/CPU, Chống làm giả (ECDSA P-256) & Chống chỉnh lùi giờ hệ thống:
 *  - Mới cài đặt lần đầu: Tự động kích hoạt Dùng thử Pro 14 ngày (1 Máy chủ + 2 Máy con, không QC, không giới hạn HĐ).
 *  - Sau 14 ngày (hoặc hết hạn sau thời gian ân hạn): Tự động chuyển về Bản Free (1 Máy chủ + 1 Máy con, tối đa 20 HĐ/ngày, kèm Quảng cáo).
 *  - Gói trả phí (Tháng / 6 Tháng / Năm / Vĩnh viễn): Mặc định 1 Máy chủ + 2 Máy con (hoặc nâng cấp N máy con theo key), không QC, không giới hạn HĐ.
 */
@OptIn(ExperimentalEncodingApi::class)
object LicenseManager {
    const val TRIAL_DURATION_DAYS = 14
    /** Bản phát hành Public: Thiết bị mới vào thẳng Gói Free (10 hóa đơn/ngày) */
    const val ENABLE_AUTO_TRIAL_ON_INSTALL = false
    const val FREE_MAX_CLIENTS = 0
    const val TRIAL_DEFAULT_CLIENTS = 2
    const val PAID_DEFAULT_CLIENTS = 2
    const val FREE_MAX_INVOICES_PER_DAY = 10
    /** Thời hạn chứng chỉ thuê bao Offline cho mỗi thiết bị đăng nhập tài khoản (tự gia hạn ngầm khi có mạng) */
    const val OFFLINE_LEASE_DAYS = 7
    /** Số lần khách hàng tự chuyển bản quyền sang thiết bị mới tối đa trong 1 tháng */
    const val MAX_DEVICE_TRANSFERS_PER_MONTH = 3

    private const val DAY_MS = 86_400_000L
    private const val CLOCK_ROLLBACK_TOLERANCE_MS = 10 * 60_000L // Cho phép trôi pin CMOS tối đa 10 phút

    private const val KEY_LICENSE_TOKEN = "KS_LIC_TOKEN_V1"
    private const val KEY_TIME_GUARD = "KS_TIME_GUARD_V1"
    private const val KEY_REGISTERED_CLIENTS = "KS_REG_CLIENTS_V1"
    private const val KEY_LOCAL_CLIENT_UUID = "KS_LOCAL_CLIENT_UUID_V1"
    private const val KEY_ACTIVE_ACCOUNT_SLOT = "KS_ACTIVE_ACC_SLOT_V2"

    const val TOKEN_PREFIX = "KSL1."
    const val REQ_PREFIX = "KSR1."
    const val DEACTIVATE_PREFIX = "KSD1."
    const val ECIES_REQ_PREFIX = "KSE1."
    const val CLOUD_WRAPPED_LIC_PREFIX = "KSLW1."

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + AppDiagnosticLogger.coroutineExceptionHandler("LicenseManager")
    )

    // Callback kết nối với SQLite (_sys_meta_guard & bằng chứng thời gian hóa đơn) mà không gây vòng lặp khởi tạo
    @kotlin.concurrent.Volatile
    private var dbAnchorReader: (() -> String?)? = null
    @kotlin.concurrent.Volatile
    private var dbAnchorWriter: ((String) -> Unit)? = null
    @kotlin.concurrent.Volatile
    private var dbTokenReader: (() -> String?)? = null
    @kotlin.concurrent.Volatile
    private var dbTokenWriter: ((String) -> Unit)? = null

    @kotlin.concurrent.Volatile
    private var maxDbEvidenceEpochMs: Long = 0L
    @kotlin.concurrent.Volatile
    private var todayPaidInvoicesCount: Int = 0

    private var lastMonotonicMarkMs: Long = LicensePlatform.monotonicElapsedMs()

    val hwidParts: List<String> by lazy { computeHardwareHexParts() }
    val deviceRequestCode: String by lazy { buildRequestCodeFromParts(hwidParts) }
    /** Khóa tra cứu mù 1 chiều (64 ký tự hex) dùng làm đường dẫn trên Firebase — không thể giải mã ngược ra thông tin thiết bị */
    val cloudSlotId: String by lazy { computeCloudSlotIdFromParts(hwidParts) }

    private val _registeredClients = MutableStateFlow<List<RegisteredClientDevice>>(loadRegisteredClientsFromStorage())
    val registeredClientsFlow: StateFlow<List<RegisteredClientDevice>> = _registeredClients.asStateFlow()

    private val _statusFlow = MutableStateFlow(evaluateStatusInternal())
    val statusFlow: StateFlow<LicenseRuntimeStatus> = _statusFlow.asStateFlow()

    val currentStatus: LicenseRuntimeStatus
        get() = _statusFlow.value

    init {
        startBackgroundTimeGuardAndNetSync()
    }

    /**
     * Mã định danh cố định của máy con khi kết nối vào Máy chủ LAN (không đổi khi đổi IP Wi-Fi).
     */
    fun getOrCreateClientDeviceId(): String {
        val existing = KitStorage.getString(KEY_LOCAL_CLIENT_UUID, "").trim()
        if (existing.length >= 12) return existing
        val raw = "${deviceRequestCode}|${Clock.System.now().toEpochMilliseconds()}|${(100000..999999).random()}"
        val hashHex = bytesToHex(LicensePlatform.sha256(raw.encodeToByteArray())).take(16)
        val generated = "CL-$hashHex"
        KitStorage.putString(KEY_LOCAL_CLIENT_UUID, generated)
        return generated
    }

    /**
     * Gắn kết SQLite làm điểm neo thứ 4 chống xóa cấu hình & cung cấp bằng chứng thời gian giao dịch thực tế.
     */
    fun attachDatabaseHooks(
        readAnchor: () -> String?,
        writeAnchor: (String) -> Unit,
        readToken: () -> String?,
        writeToken: (String) -> Unit,
        initialMaxDbTimestampMs: Long,
        initialTodayPaidCount: Int
    ) {
        dbAnchorReader = readAnchor
        dbAnchorWriter = writeAnchor
        dbTokenReader = readToken
        dbTokenWriter = writeToken
        if (initialMaxDbTimestampMs > maxDbEvidenceEpochMs) {
            maxDbEvidenceEpochMs = initialMaxDbTimestampMs
        }
        todayPaidInvoicesCount = initialTodayPaidCount.coerceAtLeast(0)

        // Khôi phục tự động license từ DB nếu người dùng cài lại app trên cùng máy tính và mở lại DB cũ
        val localToken = KitStorage.getString(KEY_LICENSE_TOKEN, "").trim()
        if (localToken.isBlank()) {
            val fromDb = runCatching { readToken()?.trim().orEmpty() }.getOrDefault("")
            if (fromDb.isNotBlank()) {
                KitStorage.putString(KEY_LICENSE_TOKEN, fromDb)
            }
        }
        refreshStatus()
    }

    /**
     * Cập nhật bằng chứng thời gian giao dịch & số hóa đơn đã thu hôm nay từ LocalSqliteService.
     */
    fun updateDatabaseRuntimeMetrics(latestDbTimestampMs: Long, todayPaidCount: Int) {
        if (latestDbTimestampMs > maxDbEvidenceEpochMs) {
            maxDbEvidenceEpochMs = latestDbTimestampMs
        }
        val cleanCount = todayPaidCount.coerceAtLeast(0)
        todayPaidInvoicesCount = cleanCount
        if (cleanCount > 0) {
            syncDailyQuotaAnchor(observedCount = cleanCount, incrementByOne = false)
        }
        refreshStatus()
    }

    /**
     * Ghi nhận tăng +1 hóa đơn đã chốt/lưu hôm nay vào đa điểm neo ký HMAC
     * (chống xóa hóa đơn hoặc xóa file SQLite để quay vòng lại 10 hóa đơn miễn phí/ngày).
     */
    fun recordPaidInvoiceCreatedNow() {
        syncDailyQuotaAnchor(observedCount = todayPaidInvoicesCount + 1, incrementByOne = true)
        refreshStatus()
    }

    private fun computeDayYmd(epochMs: Long): Int {
        return runCatching {
            val dt = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(TimeZone.currentSystemDefault())
            dt.year * 10000 + dt.monthNumber * 100 + dt.dayOfMonth
        }.getOrDefault(20260101)
    }

    private fun syncDailyQuotaAnchor(observedCount: Int, incrementByOne: Boolean) {
        val sysNow = Clock.System.now().toEpochMilliseconds()
        val guard = loadMergedTimeGuard(sysNow)
        val effectiveNow = maxOf(sysNow, guard.maxObservedMs, guard.verifiedNetworkMs, maxDbEvidenceEpochMs)
        val todayYmd = computeDayYmd(effectiveNow)
        val prevForToday = if (guard.quotaDayYmd == todayYmd) guard.quotaDayCount else 0
        val nextCount = if (incrementByOne) {
            maxOf(prevForToday + 1, observedCount)
        } else {
            maxOf(prevForToday, observedCount)
        }
        todayPaidInvoicesCount = maxOf(todayPaidInvoicesCount, nextCount)
        if (guard.quotaDayYmd != todayYmd || nextCount > guard.quotaDayCount || effectiveNow > guard.maxObservedMs) {
            saveTimeGuardAllAnchors(
                guard.copy(
                    maxObservedMs = maxOf(guard.maxObservedMs, effectiveNow),
                    quotaDayYmd = todayYmd,
                    quotaDayCount = nextCount
                )
            )
        }
    }

    fun refreshStatus(): LicenseRuntimeStatus {
        val next = evaluateStatusInternal()
        _statusFlow.value = next
        return next
    }

    // =========================================================================
    // 1. MÃ HÓA HWID / CPU & GÓI YÊU CẦU CẤP KEY (.kreq)
    // =========================================================================

    private fun computeHardwareHexParts(): List<String> {
        val (cpuRaw, boardRaw, osRaw) = LicensePlatform.collectRawHardwareParts()
        val pepper = LicenseKeyShards.reconstructPepper(1)
        val h0 = bytesToHex(LicensePlatform.hmacSha256("CPU:$cpuRaw".encodeToByteArray(), pepper)).take(8)
        val h1 = bytesToHex(LicensePlatform.hmacSha256("BRD:$boardRaw".encodeToByteArray(), pepper)).take(8)
        val h2 = bytesToHex(LicensePlatform.hmacSha256("OSI:$osRaw".encodeToByteArray(), pepper)).take(8)
        return listOf(h0, h1, h2)
    }

    fun buildRequestCodeFromParts(parts: List<String>): String {
        val p0 = parts.getOrNull(0)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p1 = parts.getOrNull(1)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p2 = parts.getOrNull(2)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val crc = crc16Hex("$p0-$p1-$p2")
        return "KSPOS-$p0-$p1-$p2-$crc"
    }

    fun computeCloudSlotIdFromParts(parts: List<String>): String {
        val p0 = parts.getOrNull(0)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p1 = parts.getOrNull(1)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p2 = parts.getOrNull(2)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val slotPepper = LicenseKeyShards.reconstructPepper(4)
        val digest = LicensePlatform.hmacSha256("KS_CLOUD_SLOT_V1|$p0|$p1|$p2".encodeToByteArray(), slotPepper)
        return bytesToHex(digest)
    }

    /**
     * Chuẩn hóa Số điện thoại hoặc Email thành định danh tài khoản thống nhất:
     *  - Email: "email:ten@domain.com"
     *  - Số điện thoại: "phone:09xxxxxxxx" (tự quy đổi +84 / 84 đầu về 0)
     */
    fun normalizeAccountIdentifier(raw: String): String? {
        val trimmed = raw.trim().lowercase()
        if (trimmed.isBlank()) return null
        return if (trimmed.contains("@")) {
            val parts = trimmed.split("@")
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].contains(".") && parts[1].length >= 4) {
                "email:$trimmed"
            } else null
        } else {
            var digits = trimmed.filter { it.isDigit() }
            if (digits.startsWith("84") && digits.length in 10..12) {
                digits = "0" + digits.removePrefix("84")
            }
            if (digits.length in 9..13) "phone:$digits" else null
        }
    }

    fun formatAccountDisplay(normalizedOrRaw: String): String {
        return normalizedOrRaw.removePrefix("email:").removePrefix("phone:").trim()
    }

    /** Khóa băm 1 chiều 64-hex của Tài khoản (Email / SĐT) dùng làm định danh trên Firebase */
    fun computeAccountSlotId(normalizedIdentifier: String): String {
        val slotPepper = LicenseKeyShards.reconstructPepper(4)
        val digest = LicensePlatform.hmacSha256("KS_ACCOUNT_SLOT_V2|$normalizedIdentifier".encodeToByteArray(), slotPepper)
        return bytesToHex(digest)
    }

    /** Bộ 3 mã định danh gắn vào bên trong chứng chỉ ECDSA P-256 `KSL1` của Tài khoản */
    fun buildAccountHwidTag(accountSlotId: String): List<String> {
        val clean = accountSlotId.trim().uppercase().padEnd(16, '0')
        return listOf("ACC", clean.substring(0, 8), clean.substring(8, 16))
    }

    fun deriveAccountVaultWrapKey32(accountSlotId: String): ByteArray {
        val wrapPepper = LicenseKeyShards.reconstructPepper(5)
        return LicensePlatform.hmacSha256("KS_ACC_VAULT_WRAP_V2|${accountSlotId.trim().uppercase()}".encodeToByteArray(), wrapPepper)
    }

    fun getActiveAccountSlotId(): String = KitStorage.getString(KEY_ACTIVE_ACCOUNT_SLOT, "").trim().uppercase()

    fun setActiveAccountSlotId(accountSlotId: String) {
        KitStorage.putString(KEY_ACTIVE_ACCOUNT_SLOT, accountSlotId.trim().uppercase())
        refreshStatus()
    }

    /**
     * Cấp hoặc gia hạn chứng chỉ thuê bao Offline (7 ngày) cho phiên cài đặt hiện tại khi thiết bị này đang giữ Slot hợp lệ trên Cloud.
     */
    fun grantOrRenewAccountOfflineLease(accountSlotId: String, leaseDays: Int = OFFLINE_LEASE_DAYS) {
        val cleanSlot = accountSlotId.trim().uppercase()
        if (cleanSlot.isBlank()) return
        KitStorage.putString(KEY_ACTIVE_ACCOUNT_SLOT, cleanSlot)
        val sysNow = Clock.System.now().toEpochMilliseconds()
        val guard = loadMergedTimeGuard(sysNow)
        val effectiveNow = maxOf(sysNow, guard.maxObservedMs, guard.verifiedNetworkMs, maxDbEvidenceEpochMs)
        val leaseUntil = effectiveNow + leaseDays.coerceIn(1, 30) * DAY_MS
        saveTimeGuardAllAnchors(
            guard.copy(
                maxObservedMs = maxOf(guard.maxObservedMs, effectiveNow),
                leaseAccountSlotId = cleanSlot,
                leaseInstallCode = deviceRequestCode,
                leaseValidUntilMs = leaseUntil
            )
        )
        refreshStatus()
    }

    /**
     * Thu hồi ngay chứng chỉ Offline Lease trên thiết bị cũ khi người dùng đã chuyển Bản quyền sang thiết bị mới.
     */
    fun revokeAccountOfflineLeaseLocally() {
        val sysNow = Clock.System.now().toEpochMilliseconds()
        val guard = loadMergedTimeGuard(sysNow)
        saveTimeGuardAllAnchors(
            guard.copy(
                leaseAccountSlotId = "",
                leaseInstallCode = "",
                leaseValidUntilMs = 0L
            )
        )
        KitStorage.putString(KEY_LICENSE_TOKEN, "")
        runCatching { dbTokenWriter?.invoke("") }
        refreshStatus()
    }

    private fun deriveDeviceCloudWrapKey32(parts: List<String> = hwidParts): ByteArray {
        val p0 = parts.getOrNull(0)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p1 = parts.getOrNull(1)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val p2 = parts.getOrNull(2)?.uppercase()?.padEnd(8, '0')?.take(8) ?: "00000000"
        val wrapPepper = LicenseKeyShards.reconstructPepper(5)
        return LicensePlatform.hmacSha256("KS_CLOUD_WRAP_V1|$p0|$p1|$p2".encodeToByteArray(), wrapPepper)
    }

    /**
     * Mã hóa đầu-cuối thông tin đăng ký Pro của thiết bị bằng Khóa công khai Admin (ECIES P-256 + AES-256-GCM).
     * Chỉ Admin sở hữu Khóa bí mật trong Master Vault mới giải mã được.
     */
    fun buildEncryptedCloudRegistrationEnvelope(
        accountSlotId: String,
        accountIdentifierDisplay: String,
        customerName: String,
        phone: String,
        preferredPlan: String,
        appVersion: String
    ): Result<String> = runCatching {
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val cleanCustomer = customerName.trim()
        require(cleanCustomer.isNotBlank()) { "Vui lòng nhập Tên cửa hàng / Người đăng ký!" }
        val cleanSlot = accountSlotId.trim().uppercase().ifBlank { cloudSlotId }
        val targetHwidForCert = if (accountIdentifierDisplay.isNotBlank()) {
            buildAccountHwidTag(cleanSlot)
        } else {
            hwidParts
        }

        val proofPepper = LicenseKeyShards.reconstructPepper(6)
        val proofData = "$cleanSlot|$accountIdentifierDisplay|$cleanCustomer|$nowMs".encodeToByteArray()
        val proofHmac = bytesToHex(LicensePlatform.hmacSha256(proofData, proofPepper)).take(32)

        val payload = CloudProRegistrationPayload(
            v = 2,
            cloudSlotId = cleanSlot,
            accountIdentifier = accountIdentifierDisplay.trim(),
            requestCode = deviceRequestCode,
            hwidParts = targetHwidForCert,
            customerName = cleanCustomer,
            phone = phone.trim(),
            preferredPlan = preferredPlan.trim().ifBlank { "YEARLY" },
            deviceLabel = LicensePlatform.deviceDisplayLabel,
            platform = LicensePlatform.platformCode,
            appVersion = appVersion,
            createdAt = nowMs,
            deviceProofHmac = proofHmac
        )
        val plainBytes = json.encodeToString(CloudProRegistrationPayload.serializer(), payload).encodeToByteArray()
        val pubKeyX509 = LicenseKeyShards.reconstructPublicKeyX509()
        val packed = LicensePlatform.encryptEciesP256(plainBytes, pubKeyX509)
            ?: throw IllegalStateException("Thiết bị không hỗ trợ mã hóa bảo mật ECIES P-256!")
        "$ECIES_REQ_PREFIX${b64UrlEncode(packed)}"
    }

    /**
     * Giải mã gói bản quyền bọc theo Tài khoản hoặc Phiên máy (`KSLW1.<iv>.<cipher>`) tải từ Firebase
     * và xác thực chữ ký số bất đối xứng ECDSA P-256 của Admin.
     */
    fun activateAccountCloudWrappedLicense(
        accountSlotId: String,
        wrappedOrRawToken: String
    ): Result<LicensePayload> = runCatching {
        val cleanSlot = accountSlotId.trim().uppercase()
        val trimmed = wrappedOrRawToken.trim()
        require(trimmed.isNotBlank()) { "Tài khoản này chưa được kích hoạt gói Pro." }

        val unwrappedToken = if (trimmed.startsWith(CLOUD_WRAPPED_LIC_PREFIX)) {
            val parts = trimmed.removePrefix(CLOUD_WRAPPED_LIC_PREFIX).split(".")
            require(parts.size == 2) { "Định dạng gói bản quyền Cloud không hợp lệ!" }
            val iv = b64UrlDecode(parts[0])
            val cipherBytes = b64UrlDecode(parts[1])
            val aad = "KS_WRAP_AAD_V1|$cleanSlot".encodeToByteArray()
            val plain = LicensePlatform.decryptAes256Gcm(iv, cipherBytes, deriveAccountVaultWrapKey32(cleanSlot), aad)
                ?: LicensePlatform.decryptAes256Gcm(iv, cipherBytes, deriveDeviceCloudWrapKey32(), aad)
                ?: throw IllegalArgumentException("Gói bản quyền Cloud không khớp với tài khoản hiện tại!")
            plain.decodeToString()
        } else {
            trimmed
        }

        // Cấp lease 7 ngày trước khi gọi activateLicense để matchesCurrentDevice chấp nhận chứng chỉ ACC
        grantOrRenewAccountOfflineLease(cleanSlot, OFFLINE_LEASE_DAYS)
        activateLicense(unwrappedToken).onFailure {
            revokeAccountOfflineLeaseLocally()
        }.getOrThrow()
    }

    fun parseAndVerifyRequestCode(rawCode: String): List<String>? {
        val clean = rawCode.trim().uppercase()
        if (!clean.startsWith("KSPOS-")) return null
        val tokens = clean.removePrefix("KSPOS-").split("-")
        if (tokens.size != 4) return null
        val (p0, p1, p2, crcGiven) = tokens
        if (p0.length != 8 || p1.length != 8 || p2.length != 8 || crcGiven.length != 4) return null
        val expected = crc16Hex("$p0-$p1-$p2")
        if (expected != crcGiven) return null
        return listOf(p0, p1, p2)
    }

    fun buildActivationRequestToken(phone: String = ""): String {
        val req = DeviceActivationRequest(
            requestCode = deviceRequestCode,
            hwidParts = hwidParts,
            shopName = ShopPreferences.shopName.ifBlank { "Quán POS" },
            phone = phone.trim().ifBlank { ShopPreferences.shopHotline },
            businessModel = AppConfig.businessModel.name,
            platform = LicensePlatform.platformCode,
            createdAt = Clock.System.now().toEpochMilliseconds()
        )
        val encoded = b64UrlEncode(json.encodeToString(DeviceActivationRequest.serializer(), req).encodeToByteArray())
        return "$REQ_PREFIX$encoded"
    }

    // =========================================================================
    // 2. KÍCH HOẠT / IMPORT LICENSE & CHỐNG LÀM GIẢ (ECDSA P-256)
    // =========================================================================

    fun activateLicense(rawInput: String): Result<LicensePayload> = runCatching {
        val token = extractTokenFromRawContent(rawInput)
            ?: throw IllegalArgumentException("Không tìm thấy mã bản quyền hợp lệ (KSL1....) trong nội dung vừa nhập!")
        val payload = verifyAndDecodeToken(token)
            ?: throw IllegalArgumentException("Chữ ký số bản quyền không hợp lệ hoặc đã bị chỉnh sửa (Anti-Forgery)!")

        // Kiểm tra khớp thiết bị (ít nhất 2/3 thành phần phần cứng CPU / Mainboard / OS)
        if (!matchesCurrentDevice(payload.hwid)) {
            throw IllegalArgumentException(
                "Mã bản quyền này được cấp cho thiết bị khác (không khớp ID CPU/Mainboard của máy này: $deviceRequestCode)!"
            )
        }

        val guard = loadMergedTimeGuard(Clock.System.now().toEpochMilliseconds())
        if (payload.licId in guard.revokedLicenseIds) {
            throw IllegalArgumentException(
                "Mã bản quyền '${payload.licId}' đã được hủy trên máy này để chuyển sang máy khác, không thể kích hoạt lại!"
            )
        }

        val effectiveNow = maxOf(Clock.System.now().toEpochMilliseconds(), guard.maxObservedMs, maxDbEvidenceEpochMs)
        if (payload.expiresAt > 0L && effectiveNow > payload.expiresAt + payload.graceDays * DAY_MS) {
            throw IllegalArgumentException("Mã bản quyền này đã hết hạn sử dụng! Vui lòng nhập mã gia hạn mới.")
        }

        KitStorage.putString(KEY_LICENSE_TOKEN, token)
        runCatching { dbTokenWriter?.invoke(token) }

        // Cập nhật mốc thời gian nếu issuedAt mới hơn
        if (payload.issuedAt > guard.maxObservedMs) {
            saveTimeGuardAllAnchors(guard.copy(maxObservedMs = payload.issuedAt))
        }

        refreshStatus()
        payload
    }

    /**
     * Hủy kích hoạt bản quyền trên máy hiện tại để chuyển sang máy mới (sinh Mã Thu Hồi KSD1...).
     */
    fun deactivateForMachineTransfer(): Result<String> = runCatching {
        val current = currentStatus.activePayload
            ?: throw IllegalStateException("Máy hiện tại chưa có gói Bản quyền trả phí nào để chuyển máy!")
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val guard = loadMergedTimeGuard(nowMs)
        val effectiveNow = maxOf(nowMs, guard.maxObservedMs, maxDbEvidenceEpochMs)
        val remainDays = if (current.expiresAt <= 0L) {
            -1
        } else {
            ceil((current.expiresAt - effectiveNow).toDouble() / DAY_MS.toDouble()).toInt().coerceAtLeast(0)
        }

        val receipt = DeactivationReceipt(
            licId = current.licId,
            customer = current.customer,
            plan = current.plan,
            oldRequestCode = deviceRequestCode,
            deactivatedAt = effectiveNow,
            originalExpiresAt = current.expiresAt,
            remainingDays = remainDays,
            maxClients = current.maxClients
        )
        val receiptJsonBytes = json.encodeToString(DeactivationReceipt.serializer(), receipt).encodeToByteArray()
        val payloadB64 = b64UrlEncode(receiptJsonBytes)
        val transferKey = LicenseKeyShards.reconstructPepper(2)
        val macBytes = LicensePlatform.hmacSha256("$DEACTIVATE_PREFIX$payloadB64".encodeToByteArray(), transferKey)
        val receiptToken = "$DEACTIVATE_PREFIX$payloadB64.${b64UrlEncode(macBytes)}"

        // Ghi vết đã thu hồi vĩnh viễn licId này vào cả 4 điểm neo trên máy cũ
        val updatedRevoked = (guard.revokedLicenseIds + current.licId).distinct()
        saveTimeGuardAllAnchors(
            guard.copy(
                maxObservedMs = effectiveNow,
                revokedLicenseIds = updatedRevoked
            )
        )
        KitStorage.putString(KEY_LICENSE_TOKEN, "")
        runCatching { dbTokenWriter?.invoke("") }
        refreshStatus()
        receiptToken
    }

    private fun extractTokenFromRawContent(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val regex = Regex("KSL1\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+")
        return regex.find(trimmed)?.value
    }

    private fun verifyAndDecodeToken(token: String): LicensePayload? {
        if (!token.startsWith(TOKEN_PREFIX)) return null
        val body = token.removePrefix(TOKEN_PREFIX)
        val dotIdx = body.indexOf('.')
        if (dotIdx <= 0 || dotIdx >= body.length - 1) return null
        val payloadB64 = body.substring(0, dotIdx)
        val sigB64 = body.substring(dotIdx + 1)

        val signedBytes = "$TOKEN_PREFIX$payloadB64".encodeToByteArray()
        val sigBytes = runCatching { b64UrlDecode(sigB64) }.getOrNull() ?: return null
        val pubKey = LicenseKeyShards.reconstructPublicKeyX509()

        if (!LicensePlatform.verifyEcdsaP256(signedBytes, sigBytes, pubKey)) {
            return null
        }

        val payloadJson = runCatching { b64UrlDecode(payloadB64).decodeToString() }.getOrNull() ?: return null
        return runCatching { json.decodeFromString(LicensePayload.serializer(), payloadJson) }.getOrNull()
    }

    private fun matchesCurrentDevice(targetHwid: List<String>, guardForCheck: TimeGuardState? = null, effectiveNowForCheck: Long = 0L): Boolean {
        if (targetHwid.isEmpty()) return false
        if (targetHwid.size == 1 && targetHwid[0].equals("ANY_DEVICE", ignoreCase = true)) return true

        // Chứng chỉ gắn theo Tài khoản (Email / Số điện thoại) + Kiểm tra phiên Offline Lease 7 ngày trên thiết bị này
        if (targetHwid[0].equals("ACC", ignoreCase = true) && targetHwid.size >= 3) {
            val activeAccSlot = getActiveAccountSlotId()
            if (activeAccSlot.length < 16) return false
            val expectedAccTag = buildAccountHwidTag(activeAccSlot)
            val accountMatches = targetHwid[1].equals(expectedAccTag[1], ignoreCase = true) &&
                targetHwid[2].equals(expectedAccTag[2], ignoreCase = true)
            if (!accountMatches) return false

            val g = guardForCheck ?: loadMergedTimeGuard(Clock.System.now().toEpochMilliseconds())
            val nowRef = if (effectiveNowForCheck > 0L) effectiveNowForCheck else maxOf(Clock.System.now().toEpochMilliseconds(), g.maxObservedMs, maxDbEvidenceEpochMs)
            return g.leaseAccountSlotId.equals(activeAccSlot, ignoreCase = true) &&
                g.leaseInstallCode.equals(deviceRequestCode, ignoreCase = true) &&
                g.leaseValidUntilMs >= nowRef
        }

        val local = hwidParts
        var matches = 0
        for (i in 0 until minOf(3, targetHwid.size, local.size)) {
            if (targetHwid[i].equals(local[i], ignoreCase = true)) {
                matches++
            }
        }
        return matches >= 2
    }

    // =========================================================================
    // 3. QUẢN LÝ SLOT MÁY CON TRÊN MÁY CHỦ LAN (1 CHỦ + N MÁY CON)
    // =========================================================================

    /**
     * Kiểm tra và ghi nhận máy con kết nối vào Máy chủ LAN.
     * Trả về null nếu hợp lệ, hoặc chuỗi thông báo lỗi nếu vượt số lượng máy con của gói hiện tại.
     */
    fun checkAndRegisterClientDevice(clientIdRaw: String?, deviceNameRaw: String?, ip: String): String? {
        val st = currentStatus
        if (st.isClockTampered) {
            return "Máy chủ đang bị sai lệch thời gian hệ thống! Vui lòng chỉnh lại đúng ngày giờ trên Máy chủ."
        }
        if (!st.proServerAllowed) {
            return "Gói bản quyền hiện tại không bao gồm tính năng Máy chủ nội bộ."
        }
        val maxCap = st.maxClientDevices
        if (maxCap <= 0) {
            return "Gói bản quyền hiện tại chỉ cho phép sử dụng 1 máy độc lập (0 máy con). Vui lòng nâng cấp thêm máy con!"
        }
        if (maxCap >= 999) {
            // Không giới hạn máy con, chỉ cập nhật danh sách theo dõi
            upsertRegisteredClient(clientIdRaw, deviceNameRaw, ip, maxCap)
            return null
        }

        val cleanId = clientIdRaw?.trim()?.takeIf { it.isNotBlank() } ?: "IP-$ip"
        val cleanName = deviceNameRaw?.trim()?.ifBlank { "Máy nhân viên ($ip)" } ?: "Máy nhân viên ($ip)"
        val nowMs = Clock.System.now().toEpochMilliseconds()

        return com.kitsoft.quanlysan.utils.kmpSynchronized(this) {
            val currentList = _registeredClients.value.toMutableList()
            val existingIdx = currentList.indexOfFirst { it.clientId == cleanId }
            if (existingIdx >= 0) {
                val old = currentList[existingIdx]
                currentList[existingIdx] = old.copy(
                    deviceName = cleanName,
                    lastSeenMs = nowMs,
                    lastIp = ip
                )
                persistRegisteredClients(currentList)
                return@kmpSynchronized null
            }
            if (currentList.size >= maxCap) {
                val planLabel = st.effectivePlan.shortTitle
                return@kmpSynchronized "Máy chủ đã đủ ${currentList.size}/$maxCap máy con theo gói $planLabel! " +
                    "Chủ quán có thể vào Cài đặt -> Bản quyền trên Máy chủ để gỡ máy cũ hoặc nâng cấp thêm máy con."
            }
            currentList.add(
                RegisteredClientDevice(
                    clientId = cleanId,
                    deviceName = cleanName,
                    firstSeenMs = nowMs,
                    lastSeenMs = nowMs,
                    lastIp = ip
                )
            )
            persistRegisteredClients(currentList)
            null
        }
    }

    private fun upsertRegisteredClient(clientIdRaw: String?, deviceNameRaw: String?, ip: String, maxCap: Int) {
        val cleanId = clientIdRaw?.trim()?.takeIf { it.isNotBlank() } ?: "IP-$ip"
        val cleanName = deviceNameRaw?.trim()?.ifBlank { "Máy nhân viên ($ip)" } ?: "Máy nhân viên ($ip)"
        val nowMs = Clock.System.now().toEpochMilliseconds()
        com.kitsoft.quanlysan.utils.kmpSynchronized(this) {
            val currentList = _registeredClients.value.toMutableList()
            val idx = currentList.indexOfFirst { it.clientId == cleanId }
            if (idx >= 0) {
                currentList[idx] = currentList[idx].copy(deviceName = cleanName, lastSeenMs = nowMs, lastIp = ip)
            } else if (currentList.size < maxCap) {
                currentList.add(RegisteredClientDevice(cleanId, cleanName, nowMs, nowMs, ip))
            }
            persistRegisteredClients(currentList)
        }
    }

    fun removeRegisteredClient(clientId: String) {
        com.kitsoft.quanlysan.utils.kmpSynchronized(this) {
            val next = _registeredClients.value.filterNot { it.clientId == clientId }
            persistRegisteredClients(next)
        }
    }

    fun clearAllRegisteredClients() {
        com.kitsoft.quanlysan.utils.kmpSynchronized(this) {
            persistRegisteredClients(emptyList())
        }
    }

    private fun loadRegisteredClientsFromStorage(): List<RegisteredClientDevice> {
        val raw = KitStorage.getString(KEY_REGISTERED_CLIENTS, "").trim()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(RegisteredClientDevice.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun persistRegisteredClients(list: List<RegisteredClientDevice>) {
        _registeredClients.value = list
        runCatching {
            KitStorage.putString(
                KEY_REGISTERED_CLIENTS,
                json.encodeToString(ListSerializer(RegisteredClientDevice.serializer()), list)
            )
        }
    }

    // =========================================================================
    // 4. KIỂM TRA QUYỀN HÓA ĐƠN MỚI (CHẶN LÙI GIỜ & GIỚI HẠN 20 HĐ/NGÀY BẢN FREE)
    // =========================================================================

    fun ensureCanProcessSale(currentTodayPaidCount: Int = todayPaidInvoicesCount) {
        todayPaidInvoicesCount = currentTodayPaidCount.coerceAtLeast(todayPaidInvoicesCount)
        val st = refreshStatus()
        if (st.isClockTampered) {
            throw IllegalStateException(
                "⛔ PHÁT HIỆN SAI LỆCH THỜI GIAN HỆ THỐNG: ${st.clockTamperReason} " +
                    "Vui lòng chỉnh lại đúng Ngày/Giờ thực tế trên máy tính để tiếp tục bán hàng!"
            )
        }
        if (st.maxPaidInvoicesPerDay > 0 && st.todayPaidInvoices >= st.maxPaidInvoicesPerDay) {
            throw IllegalStateException(
                "🔒 ĐÃ ĐẠT GIỚI HẠN BẢN FREE (${st.maxPaidInvoicesPerDay}/${st.maxPaidInvoicesPerDay} hóa đơn hôm nay)! " +
                    "Vui lòng đăng ký Bản Pro để bán hàng không giới hạn."
            )
        }
    }

    // =========================================================================
    // 5. ĐÁNH GIÁ TRẠNG THÁI BẢN QUYỀN & CHỐNG LÙI GIỜ (MONOTONIC TIME GUARD)
    // =========================================================================

    private fun evaluateStatusInternal(): LicenseRuntimeStatus {
        val sysNowMs = Clock.System.now().toEpochMilliseconds()
        val nowMono = LicensePlatform.monotonicElapsedMs()
        val deltaMono = (nowMono - lastMonotonicMarkMs).coerceIn(0L, 6 * 3600_000L)
        lastMonotonicMarkMs = nowMono

        var guard = loadMergedTimeGuard(sysNowMs)
        if (deltaMono > 0L) {
            guard = guard.copy(accumulatedRuntimeMs = guard.accumulatedRuntimeMs + deltaMono)
        }

        val rawToken = KitStorage.getString(KEY_LICENSE_TOKEN, "").trim()
        val preliminaryNowMs = maxOf(
            sysNowMs,
            guard.firstSeenMs,
            guard.maxObservedMs,
            guard.verifiedNetworkMs,
            maxDbEvidenceEpochMs,
            guard.firstSeenMs + guard.accumulatedRuntimeMs
        )
        val verifiedPayload = if (rawToken.isNotBlank()) {
            verifyAndDecodeToken(rawToken)?.takeIf {
                matchesCurrentDevice(it.hwid, guardForCheck = guard, effectiveNowForCheck = preliminaryNowMs) &&
                    it.licId !in guard.revokedLicenseIds
            }
        } else null

        val trustedFloorMs = maxOf(
            guard.firstSeenMs,
            guard.maxObservedMs,
            guard.verifiedNetworkMs,
            maxDbEvidenceEpochMs,
            verifiedPayload?.issuedAt ?: 0L
        )

        val clockRollbackDetected = sysNowMs + CLOCK_ROLLBACK_TOLERANCE_MS < trustedFloorMs
        val clockReason = if (clockRollbackDetected) {
            val diffMin = ((trustedFloorMs - sysNowMs) / 60_000L).coerceAtLeast(1L)
            "Đồng hồ thiết bị đang lùi về quá khứ khoảng ${formatDurationMinutes(diffMin)} so với mốc giao dịch gần nhất."
        } else ""

        val effectiveNowMs = maxOf(sysNowMs, trustedFloorMs, guard.firstSeenMs + guard.accumulatedRuntimeMs)
        val todayYmd = computeDayYmd(effectiveNowMs)
        val anchoredTodayCount = if (guard.quotaDayYmd == todayYmd) guard.quotaDayCount else 0
        val effectiveTodayPaidCount = maxOf(todayPaidInvoicesCount, anchoredTodayCount)
        if (!clockRollbackDetected && effectiveNowMs > guard.maxObservedMs + 30_000L) {
            guard = guard.copy(maxObservedMs = effectiveNowMs)
            saveTimeGuardAllAnchors(guard)
        }

        // Trường hợp 1: Có License Trả phí hợp lệ
        if (verifiedPayload != null) {
            val planEnum = LicensePlan.fromCode(verifiedPayload.plan)
            if (verifiedPayload.expiresAt <= 0L || planEnum == LicensePlan.LIFETIME) {
                return LicenseRuntimeStatus(
                    effectivePlan = LicensePlan.LIFETIME,
                    deviceRequestCode = deviceRequestCode,
                    hwidParts = hwidParts,
                    isPaidActive = true,
                    isInGracePeriod = false,
                    isTrialActive = false,
                    isFreeFallback = false,
                    isExpiredPaid = false,
                    isClockTampered = clockRollbackDetected,
                    clockTamperReason = clockReason,
                    daysRemaining = -1,
                    proServerAllowed = verifiedPayload.proServer,
                    maxClientDevices = verifiedPayload.maxClients.coerceAtLeast(0),
                    maxPaidInvoicesPerDay = 0,
                    todayPaidInvoices = effectiveTodayPaidCount,
                    showAds = false,
                    allowedModels = verifiedPayload.models.ifEmpty { listOf("ALL") },
                    allowedAddons = verifiedPayload.addons.toSet(),
                    activePayload = verifiedPayload
                )
            }

            val graceEndMs = verifiedPayload.expiresAt + verifiedPayload.graceDays.coerceAtLeast(0) * DAY_MS
            if (effectiveNowMs <= verifiedPayload.expiresAt) {
                val remainDays = ceil((verifiedPayload.expiresAt - effectiveNowMs).toDouble() / DAY_MS.toDouble()).toInt().coerceAtLeast(1)
                return LicenseRuntimeStatus(
                    effectivePlan = planEnum,
                    deviceRequestCode = deviceRequestCode,
                    hwidParts = hwidParts,
                    isPaidActive = true,
                    isInGracePeriod = false,
                    isTrialActive = false,
                    isFreeFallback = false,
                    isExpiredPaid = false,
                    isClockTampered = clockRollbackDetected,
                    clockTamperReason = clockReason,
                    daysRemaining = remainDays,
                    proServerAllowed = verifiedPayload.proServer,
                    maxClientDevices = verifiedPayload.maxClients.coerceAtLeast(0),
                    maxPaidInvoicesPerDay = 0,
                    todayPaidInvoices = effectiveTodayPaidCount,
                    showAds = false,
                    allowedModels = verifiedPayload.models.ifEmpty { listOf("ALL") },
                    allowedAddons = verifiedPayload.addons.toSet(),
                    activePayload = verifiedPayload
                )
            } else if (effectiveNowMs <= graceEndMs) {
                val graceRemain = ceil((graceEndMs - effectiveNowMs).toDouble() / DAY_MS.toDouble()).toInt().coerceAtLeast(1)
                return LicenseRuntimeStatus(
                    effectivePlan = planEnum,
                    deviceRequestCode = deviceRequestCode,
                    hwidParts = hwidParts,
                    isPaidActive = true,
                    isInGracePeriod = true,
                    isTrialActive = false,
                    isFreeFallback = false,
                    isExpiredPaid = false,
                    isClockTampered = clockRollbackDetected,
                    clockTamperReason = clockReason,
                    daysRemaining = 0,
                    graceDaysRemaining = graceRemain,
                    proServerAllowed = verifiedPayload.proServer,
                    maxClientDevices = verifiedPayload.maxClients.coerceAtLeast(0),
                    maxPaidInvoicesPerDay = 0,
                    todayPaidInvoices = effectiveTodayPaidCount,
                    showAds = false,
                    allowedModels = verifiedPayload.models.ifEmpty { listOf("ALL") },
                    allowedAddons = verifiedPayload.addons.toSet(),
                    activePayload = verifiedPayload
                )
            } else {
                // Đã hết hạn gói trả phí và quá thời gian ân hạn -> Hạ về Bản FREE (10 HĐ/ngày, có Quảng cáo)
                return LicenseRuntimeStatus(
                    effectivePlan = LicensePlan.FREE,
                    deviceRequestCode = deviceRequestCode,
                    hwidParts = hwidParts,
                    isPaidActive = false,
                    isInGracePeriod = false,
                    isTrialActive = false,
                    isFreeFallback = true,
                    isExpiredPaid = true,
                    isClockTampered = clockRollbackDetected,
                    clockTamperReason = clockReason,
                    proServerAllowed = false,
                    maxClientDevices = FREE_MAX_CLIENTS,
                    maxPaidInvoicesPerDay = FREE_MAX_INVOICES_PER_DAY,
                    todayPaidInvoices = effectiveTodayPaidCount,
                    showAds = true,
                    allowedModels = listOf("ALL"),
                    allowedAddons = LicenseAddon.ALL_CODES.toSet(),
                    activePayload = verifiedPayload
                )
            }
        }

        // Trường hợp 2: Chưa nhập License -> Kiểm tra 14 ngày Dùng thử Pro (chỉ bật nếu ENABLE_AUTO_TRIAL_ON_INSTALL == true)
        if (ENABLE_AUTO_TRIAL_ON_INSTALL) {
            val trialEndMs = guard.firstSeenMs + TRIAL_DURATION_DAYS * DAY_MS
            val elapsedRuntime = maxOf(effectiveNowMs - guard.firstSeenMs, guard.accumulatedRuntimeMs)
            if (effectiveNowMs < trialEndMs && elapsedRuntime < TRIAL_DURATION_DAYS * DAY_MS) {
                val remainTrialDays = ceil(((TRIAL_DURATION_DAYS * DAY_MS) - elapsedRuntime).toDouble() / DAY_MS.toDouble())
                    .toInt().coerceIn(1, TRIAL_DURATION_DAYS)
                return LicenseRuntimeStatus(
                    effectivePlan = LicensePlan.TRIAL_PRO,
                    deviceRequestCode = deviceRequestCode,
                    hwidParts = hwidParts,
                    isPaidActive = false,
                    isInGracePeriod = false,
                    isTrialActive = true,
                    isFreeFallback = false,
                    isExpiredPaid = false,
                    isClockTampered = clockRollbackDetected,
                    clockTamperReason = clockReason,
                    trialDaysRemaining = remainTrialDays,
                    proServerAllowed = true,
                    maxClientDevices = TRIAL_DEFAULT_CLIENTS,
                    maxPaidInvoicesPerDay = 0,
                    todayPaidInvoices = effectiveTodayPaidCount,
                    showAds = false,
                    allowedModels = listOf("ALL"),
                    allowedAddons = LicenseAddon.ALL_CODES.toSet(),
                    activePayload = null
                )
            }
        }

        // Trường hợp 3: Bản FREE mặc định (10 HĐ/ngày, kèm Quảng cáo)
        return LicenseRuntimeStatus(
            effectivePlan = LicensePlan.FREE,
            deviceRequestCode = deviceRequestCode,
            hwidParts = hwidParts,
            isPaidActive = false,
            isInGracePeriod = false,
            isTrialActive = false,
            isFreeFallback = true,
            isExpiredPaid = false,
            isClockTampered = clockRollbackDetected,
            clockTamperReason = clockReason,
            proServerAllowed = false,
            maxClientDevices = FREE_MAX_CLIENTS,
            maxPaidInvoicesPerDay = FREE_MAX_INVOICES_PER_DAY,
            todayPaidInvoices = effectiveTodayPaidCount,
            showAds = true,
            allowedModels = listOf("ALL"),
            allowedAddons = LicenseAddon.ALL_CODES.toSet(),
            activePayload = null
        )
    }

    private fun signTimeGuard(state: TimeGuardState): TimeGuardState {
        val baseRaw = "${state.firstSeenMs}|${state.maxObservedMs}|${state.verifiedNetworkMs}|${state.accumulatedRuntimeMs}|${state.revokedLicenseIds.sorted().joinToString(",")}"
        val withQuota = if (state.quotaDayYmd > 0 || state.quotaDayCount > 0) {
            "$baseRaw|${state.quotaDayYmd}:${state.quotaDayCount}"
        } else {
            baseRaw
        }
        val raw = if (state.leaseAccountSlotId.isNotBlank() || state.leaseValidUntilMs > 0L) {
            "$withQuota|${state.leaseAccountSlotId}:${state.leaseInstallCode}:${state.leaseValidUntilMs}"
        } else {
            withQuota
        }
        val key = LicensePlatform.hmacSha256(deviceRequestCode.encodeToByteArray(), LicenseKeyShards.reconstructPepper(3))
        val sig = bytesToHex(LicensePlatform.hmacSha256(raw.encodeToByteArray(), key)).take(32)
        return state.copy(sig = sig)
    }

    private fun parseVerifiedTimeGuard(encoded: String): TimeGuardState? {
        if (encoded.isBlank()) return null
        val parsed = runCatching {
            val decoded = b64UrlDecode(encoded.trim()).decodeToString()
            json.decodeFromString(TimeGuardState.serializer(), decoded)
        }.getOrNull() ?: return null
        val expected = signTimeGuard(parsed).sig
        return if (parsed.sig.equals(expected, ignoreCase = true)) parsed else null
    }

    private fun loadMergedTimeGuard(fallbackNowMs: Long): TimeGuardState {
        val candidates = mutableListOf<TimeGuardState>()
        parseVerifiedTimeGuard(KitStorage.getString(KEY_TIME_GUARD, ""))?.let { candidates.add(it) }
        LicensePlatform.readHiddenAnchors().forEach { raw ->
            parseVerifiedTimeGuard(raw)?.let { candidates.add(it) }
        }
        runCatching { dbAnchorReader?.invoke() }.getOrNull()?.let { raw ->
            parseVerifiedTimeGuard(raw)?.let { candidates.add(it) }
        }

        if (candidates.isEmpty()) {
            val initial = signTimeGuard(
                TimeGuardState(
                    firstSeenMs = fallbackNowMs,
                    maxObservedMs = maxOf(fallbackNowMs, maxDbEvidenceEpochMs),
                    verifiedNetworkMs = 0L,
                    accumulatedRuntimeMs = 0L,
                    revokedLicenseIds = emptyList()
                )
            )
            saveTimeGuardAllAnchors(initial)
            return initial
        }

        val earliestFirstSeen = candidates.map { it.firstSeenMs }.filter { it > 0L }.minOrNull() ?: fallbackNowMs
        val maxObs = candidates.maxOf { it.maxObservedMs }
        val maxNet = candidates.maxOf { it.verifiedNetworkMs }
        val maxRuntime = candidates.maxOf { it.accumulatedRuntimeMs }
        val allRevoked = candidates.flatMap { it.revokedLicenseIds }.distinct()
        val latestQuotaDay = candidates.maxOf { it.quotaDayYmd }
        val maxQuotaCountForLatestDay = if (latestQuotaDay > 0) {
            candidates.filter { it.quotaDayYmd == latestQuotaDay }.maxOfOrNull { it.quotaDayCount } ?: 0
        } else 0
        val bestLeaseCandidate = candidates.maxByOrNull { it.leaseValidUntilMs }

        return signTimeGuard(
            TimeGuardState(
                firstSeenMs = earliestFirstSeen,
                maxObservedMs = maxObs,
                verifiedNetworkMs = maxNet,
                accumulatedRuntimeMs = maxRuntime,
                revokedLicenseIds = allRevoked,
                quotaDayYmd = latestQuotaDay,
                quotaDayCount = maxQuotaCountForLatestDay,
                leaseAccountSlotId = bestLeaseCandidate?.leaseAccountSlotId.orEmpty(),
                leaseInstallCode = bestLeaseCandidate?.leaseInstallCode.orEmpty(),
                leaseValidUntilMs = bestLeaseCandidate?.leaseValidUntilMs ?: 0L
            )
        )
    }

    private fun saveTimeGuardAllAnchors(state: TimeGuardState) {
        val signed = signTimeGuard(state)
        val encoded = b64UrlEncode(json.encodeToString(TimeGuardState.serializer(), signed).encodeToByteArray())
        KitStorage.putString(KEY_TIME_GUARD, encoded)
        LicensePlatform.writeHiddenAnchor(encoded)
        runCatching { dbAnchorWriter?.invoke(encoded) }
    }

    private fun startBackgroundTimeGuardAndNetSync() {
        scope.launch {
            syncHttpsNetworkTimeSilently()
            // Tự động đồng bộ & gia hạn ngầm chứng chỉ thuê bao theo Tài khoản đã đăng nhập (hoặc thu hồi nếu đã chuyển sang máy khác)
            LicenseCloudService.syncLoggedInAccountLeaseSilently()
            while (isActive) {
                delay(180_000L)
                refreshStatus()
                LicenseCloudService.syncLoggedInAccountLeaseSilently()
            }
        }
    }

    suspend fun syncHttpsNetworkTimeSilently(): Long? {
        val client = HttpClient {
            install(HttpTimeout) {
                connectTimeoutMillis = 3_500
                requestTimeoutMillis = 4_500
            }
            expectSuccess = false
        }
        val urls = listOf("https://www.cloudflare.com", "https://www.google.com")
        try {
            for (url in urls) {
                val epoch = runCatching {
                    val resp = client.head(url)
                    val dateHdr = resp.headers["Date"] ?: return@runCatching null
                    parseHttpDateToEpochMs(dateHdr)
                }.getOrNull()
                if (epoch != null && epoch > 1_700_000_000_000L) {
                    val guard = loadMergedTimeGuard(epoch)
                    if (epoch > guard.verifiedNetworkMs) {
                        saveTimeGuardAllAnchors(
                            guard.copy(
                                maxObservedMs = maxOf(guard.maxObservedMs, epoch),
                                verifiedNetworkMs = epoch
                            )
                        )
                    }
                    refreshStatus()
                    return epoch
                }
            }
        } finally {
            runCatching { client.close() }
        }
        return null
    }

    private fun parseHttpDateToEpochMs(rfc1123: String): Long? {
        // Ví dụ: "Sun, 06 Dec 2026 06:37:26 GMT"
        return runCatching {
            val parts = rfc1123.trim().split(Regex("\\s+"))
            if (parts.size < 5) return null
            val day = parts[1].padStart(2, '0')
            val monthMap = mapOf(
                "jan" to "01", "feb" to "02", "mar" to "03", "apr" to "04",
                "may" to "05", "jun" to "06", "jul" to "07", "aug" to "08",
                "sep" to "09", "oct" to "10", "nov" to "11", "dec" to "12"
            )
            val mon = monthMap[parts[2].lowercase()] ?: return null
            val year = parts[3]
            val time = parts[4]
            Instant.parse("$year-$mon-${day}T${time}Z").toEpochMilliseconds()
        }.getOrNull()
    }

    // =========================================================================
    // TIỆN ÍCH MÃ HÓA / CHECKSUM DÙNG CHUNG
    // =========================================================================

    private fun b64UrlEncode(bytes: ByteArray): String =
        Base64.UrlSafe.encode(bytes).trimEnd('=')

    private fun b64UrlDecode(str: String): ByteArray {
        val pad = (4 - str.length % 4) % 4
        val padded = str + "=".repeat(pad)
        return Base64.UrlSafe.decode(padded)
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val hexChars = "0123456789ABCDEF"
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            sb.append(hexChars[v ushr 4])
            sb.append(hexChars[v and 0x0F])
        }
        return sb.toString()
    }

    private fun crc16Hex(text: String): String {
        var crc = 0xFFFF
        for (b in text.encodeToByteArray()) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            repeat(8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x1021) else (crc shl 1)
                crc = crc and 0xFFFF
            }
        }
        return crc.toString(16).uppercase().padStart(4, '0')
    }

    private fun formatDurationMinutes(totalMin: Long): String {
        return when {
            totalMin >= 1440L -> "${totalMin / 1440L} ngày ${(totalMin % 1440L) / 60L} giờ"
            totalMin >= 60L -> "${totalMin / 60L} giờ ${totalMin % 60L} phút"
            else -> "$totalMin phút"
        }
    }
}
