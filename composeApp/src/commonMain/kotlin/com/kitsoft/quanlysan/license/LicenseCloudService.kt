package com.kitsoft.quanlysan.license

import com.kitsoft.quanlysan.AppBuildVersion
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.utils.KitStorage
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.datetime.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class CloudAccountAuthNode(
    val v: Int = 2,
    val verifierHex: String = "",
    val encryptedProfile: String = "",
    val adminPwdResetGen: Int = 0,
    val mustChangePassword: Boolean = false,
    val prevChangeTokenHex: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

@Serializable
data class CloudAccountChangeTokenNode(
    val v: Int = 2,
    val tokenHex: String = "",
    val prevTokenHex: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class EncryptedAccountProfileData(
    val identifierDisplay: String = "",
    val shopName: String = "",
    val contactPhone: String = "",
    val businessModelCode: String = "",
    val businessModelTitle: String = ""
)

@Serializable
data class CloudAccountLeaseNode(
    val v: Int = 2,
    val activeInstallCode: String = "",
    val activeDeviceLabel: String = "",
    val leaseGeneration: Int = 1,
    val transferMonthYm: Int = 0,
    val transferCountInMonth: Int = 0,
    /** Hạn mức lượt đổi máy tối đa trong tháng do Admin cấu hình (0 = mặc định 3 lượt/tháng) */
    val maxTransfersPerMonth: Int = 0,
    val adminResetQuotaGen: Int = 0,
    val updatedAt: Long = 0L,
    val ownerProofHex: String = ""
)

@Serializable
data class CloudEncryptedRequestRecord(
    val v: Int = 2,
    val envelope: String = "",
    val platform: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class CloudWrappedLicenseNode(
    val v: Int = 2,
    val wrappedToken: String = "",
    val licId: String = "",
    val plan: String = "",
    val updatedAt: Long = 0L
)

@Serializable
data class LocalLoggedInAccountState(
    val normalizedIdentifier: String = "",
    val displayIdentifier: String = "",
    val accountSlotId: String = "",
    val shopName: String = "",
    val contactPhone: String = "",
    val assignedBusinessCode: String = "",
    val assignedBusinessTitle: String = "",
    val cachedVerifierHex: String = "",
    val cachedLeaseProofKeyHex: String = "",
    val mustChangePassword: Boolean = false,
    val autoLoginEnabled: Boolean = false,
    val hasSubmittedProRequest: Boolean = false,
    val preferredPlan: String = "YEARLY",
    val activeRemoteDeviceLabel: String = "",
    val transferCountThisMonth: Int = 0,
    val maxTransfersPerMonth: Int = LicenseManager.MAX_DEVICE_TRANSFERS_PER_MONTH,
    val loggedInAt: Long = 0L
)

sealed class AccountAuthSyncOutcome {
    data class ActivatedProOnThisDevice(val planTitle: String) : AccountAuthSyncOutcome()
    data class LoggedInFreeTier(val displayIdentifier: String) : AccountAuthSyncOutcome()
    data class NeedsDeviceTransferConfirmation(
        val displayIdentifier: String,
        val currentActiveDeviceLabel: String,
        val usedTransfersThisMonth: Int,
        val maxTransfersPerMonth: Int
    ) : AccountAuthSyncOutcome()
}

/**
 * Dịch vụ Tài khoản (Email / Số điện thoại + Mật khẩu PBKDF2) & Quản lý Chuyển Máy Bản quyền Pro trên Firebase:
 *  - Không dùng bất kỳ ID phần cứng nào (tuân thủ 100% Google Play & App Store).
 *  - Gỡ app cài lại hoặc đổi điện thoại mới: chỉ cần đăng nhập lại Email/SĐT + Mật khẩu để tự chuyển Key sang máy mới.
 *  - Chống chia sẻ tài khoản dùng chùa nhiều máy: mỗi thời điểm chỉ 1 phiên cài đặt giữ Slot + Offline Lease 7 ngày + giới hạn 3 lần chuyển máy/tháng.
 */
@OptIn(ExperimentalEncodingApi::class)
object LicenseCloudService {
    private const val KEY_LOCAL_ACCOUNT_V2 = "KS_LOGGED_ACCOUNT_STATE_V2"
    private const val NODE_ACCOUNTS = "pos_accounts"
    private const val NODE_ACCOUNT_TOKENS = "pos_account_tokens"
    private const val NODE_LEASES = "pos_account_leases"
    private const val NODE_REQUESTS = "pos_lic_requests"
    private const val NODE_VAULT = "pos_lic_vault"

    private val cloudJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    private val _accountStateFlow = MutableStateFlow(loadLocalAccountState())
    val accountStateFlow: StateFlow<LocalLoggedInAccountState?> = _accountStateFlow.asStateFlow()

    val currentAccount: LocalLoggedInAccountState?
        get() = _accountStateFlow.value

    init {
        _accountStateFlow.value?.accountSlotId?.takeIf { it.isNotBlank() }?.let { slot ->
            if (LicenseManager.getActiveAccountSlotId().isBlank()) {
                LicenseManager.setActiveAccountSlotId(slot)
            }
        }
    }

    private fun resolveFirebaseRootUrl(): String {
        return AppConfig.firebaseUrl.trim().trimEnd('/').takeIf { it.startsWith("https://", ignoreCase = true) }
            ?: AppConfig.DEFAULT_FIREBASE_URL.trimEnd('/')
    }

    private fun loadLocalAccountState(): LocalLoggedInAccountState? {
        val raw = KitStorage.getString(KEY_LOCAL_ACCOUNT_V2, "").trim()
        if (raw.isBlank()) return null
        return runCatching {
            cloudJson.decodeFromString(LocalLoggedInAccountState.serializer(), raw)
        }.getOrNull()?.takeIf { it.accountSlotId.isNotBlank() && it.normalizedIdentifier.isNotBlank() }
    }

    private fun saveLocalAccountState(state: LocalLoggedInAccountState?) {
        _accountStateFlow.value = state
        if (state == null) {
            KitStorage.putString(KEY_LOCAL_ACCOUNT_V2, "")
            LicenseManager.setActiveAccountSlotId("")
        } else {
            LicenseManager.setActiveAccountSlotId(state.accountSlotId)
            KitStorage.putString(
                KEY_LOCAL_ACCOUNT_V2,
                cloudJson.encodeToString(LocalLoggedInAccountState.serializer(), state)
            )
        }
    }

    fun logoutCloudAccount() {
        LicenseManager.revokeAccountOfflineLeaseLocally()
        saveLocalAccountState(null)
    }

    fun setAutoLoginEnabled(enabled: Boolean) {
        val cur = _accountStateFlow.value ?: return
        saveLocalAccountState(cur.copy(autoLoginEnabled = enabled))
    }

    fun dismissMustChangePasswordLocally() {
        val cur = _accountStateFlow.value ?: return
        saveLocalAccountState(cur.copy(mustChangePassword = false))
    }

    private fun buildHttpClient(): HttpClient = HttpClient {
        install(ContentNegotiation) { json(cloudJson) }
        install(HttpTimeout) {
            connectTimeoutMillis = 7_000
            requestTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        expectSuccess = false
    }

    private data class DerivedAccountSecrets(
        val normalizedId: String,
        val displayId: String,
        val accountSlotId: String,
        val verifierHex: String,
        val pwdChangeTokenHex: String,
        val profileAesKey32: ByteArray,
        val leaseProofKey32: ByteArray,
        val leaseProofKeyHex: String
    )

    private fun deriveSecrets(rawIdentifier: String, password: String): DerivedAccountSecrets {
        val norm = LicenseManager.normalizeAccountIdentifier(rawIdentifier)
            ?: throw IllegalArgumentException("Vui lòng nhập đúng Số điện thoại (VD: 0909123456) hoặc Email hợp lệ!")
        val cleanPwd = password.trim()
        require(cleanPwd.length >= 6) { "Mật khẩu phải từ 6 ký tự trở lên!" }

        val slotId = LicenseManager.computeAccountSlotId(norm)
        val salt = LicensePlatform.hmacSha256("KS_PBKDF2_SALT_V2|$norm".encodeToByteArray(), LicenseKeyShards.reconstructPepper(7))
        val masterKey = LicensePlatform.derivePbkdf2HmacSha256(cleanPwd, salt, iterations = 60_000)

        val verifierHex = bytesToHex(LicensePlatform.sha256("KS_PWD_VERIFY_V2|".encodeToByteArray() + masterKey))
        val pwdChangeTokenHex = bytesToHex(LicensePlatform.sha256("KS_PWD_CHANGE_TOK_V2|".encodeToByteArray() + masterKey))
        val profileKey32 = LicensePlatform.sha256("KS_PROF_AES_V2|".encodeToByteArray() + masterKey)
        val leaseProofKey32 = LicensePlatform.sha256("KS_LEASE_PROOF_V2|".encodeToByteArray() + masterKey)
        return DerivedAccountSecrets(
            normalizedId = norm,
            displayId = LicenseManager.formatAccountDisplay(norm),
            accountSlotId = slotId,
            verifierHex = verifierHex,
            pwdChangeTokenHex = pwdChangeTokenHex,
            profileAesKey32 = profileKey32,
            leaseProofKey32 = leaseProofKey32,
            leaseProofKeyHex = bytesToHex(leaseProofKey32)
        )
    }

    private fun encryptProfile(profile: EncryptedAccountProfileData, key32: ByteArray, slotId: String): String {
        val plain = cloudJson.encodeToString(EncryptedAccountProfileData.serializer(), profile).encodeToByteArray()
        val aad = "KS_PROF_AAD|$slotId".encodeToByteArray()
        val (iv, cipher) = LicensePlatform.encryptAes256Gcm(plain, key32, aad) ?: return ""
        return "KSP2.${b64UrlEncode(iv)}.${b64UrlEncode(cipher)}"
    }

    private fun decryptProfile(enc: String, key32: ByteArray, slotId: String): EncryptedAccountProfileData? {
        if (!enc.startsWith("KSP2.")) return null
        val parts = enc.removePrefix("KSP2.").split(".")
        if (parts.size != 2) return null
        val iv = runCatching { b64UrlDecode(parts[0]) }.getOrNull() ?: return null
        val cipher = runCatching { b64UrlDecode(parts[1]) }.getOrNull() ?: return null
        val aad = "KS_PROF_AAD|$slotId".encodeToByteArray()
        val plain = LicensePlatform.decryptAes256Gcm(iv, cipher, key32, aad) ?: return null
        return runCatching {
            cloudJson.decodeFromString(EncryptedAccountProfileData.serializer(), plain.decodeToString())
        }.getOrNull()
    }

    private fun currentYearMonth(): Int {
        val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
        return now.year * 100 + now.monthNumber
    }

    private fun resolveEffectiveMaxTransfers(lease: CloudAccountLeaseNode?): Int {
        val custom = lease?.maxTransfersPerMonth ?: 0
        return if (custom > 0) custom else LicenseManager.MAX_DEVICE_TRANSFERS_PER_MONTH
    }

    private fun computeLeaseOwnerProofHex(
        leaseProofKey32: ByteArray,
        slotId: String,
        installCode: String,
        generation: Int,
        ym: Int,
        count: Int
    ): String {
        val msg = "$slotId|$installCode|$generation|$ym|$count".encodeToByteArray()
        return bytesToHex(LicensePlatform.hmacSha256(msg, leaseProofKey32)).take(40)
    }

    /**
     * Đăng ký tài khoản mới hoặc Đăng nhập tài khoản đã có bằng Số điện thoại / Email + Mật khẩu.
     * Tự động hỗ trợ đăng nhập Offline nếu tài khoản này đã từng xác thực trên thiết bị.
     */
    suspend fun authenticateOrRegisterAccount(
        rawIdentifier: String,
        password: String,
        shopNameInput: String = "",
        isRegisterMode: Boolean
    ): Result<AccountAuthSyncOutcome> = withContext(Dispatchers.Default) {
        runCatching {
            val secrets = deriveSecrets(rawIdentifier, password)
            val root = resolveFirebaseRootUrl()
            val accountUrl = "$root/$NODE_ACCOUNTS/${secrets.accountSlotId}.json"
            val nowMs = Clock.System.now().toEpochMilliseconds()

            val client = buildHttpClient()
            try {
                val getAttempt = runCatching { client.get(accountUrl) }
                val remoteResp = getAttempt.getOrNull()
                if (remoteResp == null || !remoteResp.status.isSuccess()) {
                    // Fallback Offline nếu máy từng đăng nhập đúng tài khoản & mật khẩu này
                    val cached = _accountStateFlow.value
                    if (!isRegisterMode && cached != null &&
                        cached.accountSlotId == secrets.accountSlotId &&
                        cached.cachedVerifierHex.equals(secrets.verifierHex, ignoreCase = true)
                    ) {
                        val st = LicenseManager.refreshStatus()
                        return@runCatching if (st.isPaidActive) {
                            AccountAuthSyncOutcome.ActivatedProOnThisDevice(st.effectivePlan.title)
                        } else {
                            AccountAuthSyncOutcome.LoggedInFreeTier(secrets.displayId)
                        }
                    }
                    if (remoteResp == null) {
                        val netReason = getAttempt.exceptionOrNull()?.message?.take(90).orEmpty()
                        throw IllegalStateException(
                            "Không kết nối được máy chủ tài khoản" +
                                (if (netReason.isNotBlank()) " ($netReason)" else "") +
                                ". Vui lòng kiểm tra kết nối Wi-Fi / 4G!"
                        )
                    }
                    val code = remoteResp.status.value
                    val errBody = runCatching { remoteResp.bodyAsText().trim().take(120) }.getOrDefault("")
                    if (code == 401 || code == 403) {
                        throw IllegalStateException(
                            "Máy chủ Firebase từ chối quyền truy cập nhánh tài khoản (HTTP $code - Permission denied). " +
                                "Quản trị viên cần mở Security Rules cho nhánh 'pos_accounts' trên Firebase Console!"
                        )
                    }
                    throw IllegalStateException(
                        "Máy chủ tài khoản phản hồi lỗi HTTP $code" +
                            if (errBody.isNotBlank()) ": $errBody" else ""
                    )
                }

                val bodyText = remoteResp.bodyAsText().trim()
                val existingNode = if (bodyText.isNotBlank() && bodyText != "null") {
                    runCatching { cloudJson.decodeFromString(CloudAccountAuthNode.serializer(), bodyText) }.getOrNull()
                } else null

                var resolvedShopName = shopNameInput.trim().ifBlank {
                    if (ShopPreferences.hasCustomShopName) ShopPreferences.shopName.trim() else ""
                }
                var resolvedPhone = if (secrets.normalizedId.startsWith("phone:")) secrets.displayId else ShopPreferences.shopHotline.trim()
                var resolvedBizCode = ""
                var resolvedBizTitle = ""

                if (existingNode == null || existingNode.verifierHex.isBlank()) {
                    if (!isRegisterMode) {
                        throw IllegalArgumentException("Tài khoản '${secrets.displayId}' chưa tồn tại hoặc chưa được kích hoạt. Vui lòng kiểm tra lại Số điện thoại / Email!")
                    }
                    val profile = EncryptedAccountProfileData(
                        identifierDisplay = secrets.displayId,
                        shopName = resolvedShopName,
                        contactPhone = resolvedPhone
                    )
                    val newNode = CloudAccountAuthNode(
                        v = 2,
                        verifierHex = secrets.verifierHex,
                        encryptedProfile = encryptProfile(profile, secrets.profileAesKey32, secrets.accountSlotId),
                        createdAt = nowMs,
                        updatedAt = nowMs
                    )
                    val putResp = client.put(accountUrl) {
                        contentType(ContentType.Application.Json)
                        setBody(cloudJson.encodeToString(CloudAccountAuthNode.serializer(), newNode))
                    }
                    if (!putResp.status.isSuccess()) {
                        val code = putResp.status.value
                        if (code == 401 || code == 403) {
                            throw IllegalStateException(
                                "Máy chủ Firebase chặn quyền ghi tài khoản mới (HTTP $code - Permission denied). " +
                                    "Quản trị viên cần cập nhật Security Rules nhánh 'pos_accounts' trên Firebase!"
                            )
                        }
                        throw IllegalStateException("Không thể tạo tài khoản trên Cloud (HTTP $code).")
                    }
                } else {
                    if (!existingNode.verifierHex.equals(secrets.verifierHex, ignoreCase = true)) {
                        throw IllegalArgumentException(
                            if (isRegisterMode) "Số điện thoại / Email '${secrets.displayId}' đã được đăng ký với mật khẩu khác! Vui lòng chuyển sang Đăng nhập."
                            else "Mật khẩu không chính xác! Vui lòng kiểm tra lại."
                        )
                    }
                    val decProf = decryptProfile(existingNode.encryptedProfile, secrets.profileAesKey32, secrets.accountSlotId)
                    if (decProf != null) {
                        if (resolvedShopName.isBlank() && decProf.shopName.isNotBlank()) {
                            resolvedShopName = decProf.shopName
                        }
                        if (decProf.contactPhone.isNotBlank()) {
                            resolvedPhone = decProf.contactPhone
                        }
                        if (decProf.businessModelCode.isNotBlank()) {
                            resolvedBizCode = decProf.businessModelCode.trim().uppercase()
                        }
                        if (decProf.businessModelTitle.isNotBlank()) {
                            resolvedBizTitle = decProf.businessModelTitle.trim()
                        }
                    }
                }

                if (resolvedShopName.isNotBlank() && !ShopPreferences.hasCustomShopName) {
                    ShopPreferences.updateInvoiceShopHeader(
                        name = resolvedShopName,
                        address = ShopPreferences.shopAddress,
                        hotline = resolvedPhone
                    )
                }

                val prevLocal = _accountStateFlow.value?.takeIf { it.accountSlotId == secrets.accountSlotId }
                val savedLocal = LocalLoggedInAccountState(
                    normalizedIdentifier = secrets.normalizedId,
                    displayIdentifier = secrets.displayId,
                    accountSlotId = secrets.accountSlotId,
                    shopName = resolvedShopName,
                    contactPhone = resolvedPhone,
                    assignedBusinessCode = resolvedBizCode.ifBlank { prevLocal?.assignedBusinessCode.orEmpty() },
                    assignedBusinessTitle = resolvedBizTitle.ifBlank { prevLocal?.assignedBusinessTitle.orEmpty() },
                    cachedVerifierHex = secrets.verifierHex,
                    cachedLeaseProofKeyHex = secrets.leaseProofKeyHex,
                    mustChangePassword = existingNode?.mustChangePassword ?: false,
                    autoLoginEnabled = prevLocal?.autoLoginEnabled ?: false,
                    hasSubmittedProRequest = prevLocal?.hasSubmittedProRequest ?: false,
                    loggedInAt = nowMs
                )
                saveLocalAccountState(savedLocal)

                // Khởi tạo token đổi mật khẩu nếu tài khoản cũ chưa có nhánh pos_account_tokens
                runCatching {
                    val initTok = CloudAccountChangeTokenNode(v = 2, tokenHex = secrets.pwdChangeTokenHex, updatedAt = nowMs)
                    client.put("$root/$NODE_ACCOUNT_TOKENS/${secrets.accountSlotId}.json") {
                        contentType(ContentType.Application.Json)
                        setBody(cloudJson.encodeToString(CloudAccountChangeTokenNode.serializer(), initTok))
                    }
                }

                // Kiểm tra chứng chỉ Pro & Slot thiết bị đang hoạt động của Tài khoản
                evaluateAndSyncLeaseInternal(client, root, savedLocal, secrets.leaseProofKey32, allowAutoTransferIfOccupied = false)
            } finally {
                runCatching { client.close() }
            }
        }
    }

    /**
     * Đăng nhập B2B dành cho tài khoản đã được cấp từ hệ thống Quản trị (tuân thủ App Store & Google Play).
     */
    suspend fun loginB2bAccount(
        rawIdentifier: String,
        password: String,
        rememberAutoLogin: Boolean = true
    ): Result<AccountAuthSyncOutcome> = withContext(Dispatchers.Default) {
        authenticateOrRegisterAccount(
            rawIdentifier = rawIdentifier,
            password = password,
            shopNameInput = "",
            isRegisterMode = false
        ).mapCatching { outcome ->
            when (outcome) {
                is AccountAuthSyncOutcome.LoggedInFreeTier -> {
                    logoutCloudAccount()
                    throw IllegalStateException("Tài khoản '${outcome.displayIdentifier}' hiện chưa có gói sử dụng đang hoạt động hoặc đã hết thời hạn.")
                }
                is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                    setAutoLoginEnabled(rememberAutoLogin)
                    outcome
                }
                is AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation -> {
                    setAutoLoginEnabled(rememberAutoLogin)
                    outcome
                }
            }
        }
    }

    /**
     * Đổi mật khẩu tài khoản trực tiếp trong ứng dụng (lần đầu sau khi nhận mật khẩu cấp phát hoặc đổi định kỳ).
     */
    suspend fun changeAccountPassword(
        currentPassword: String,
        newPassword: String
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            val acc = _accountStateFlow.value
                ?: throw IllegalStateException("Chưa có tài khoản đang đăng nhập!")
            val cleanOld = currentPassword.trim()
            val cleanNew = newPassword.trim()
            require(cleanOld.length >= 6) { "Mật khẩu hiện tại phải từ 6 ký tự trở lên!" }
            require(cleanNew.length >= 6) { "Mật khẩu mới phải từ 6 ký tự trở lên!" }
            require(cleanNew != cleanOld) { "Mật khẩu mới phải khác mật khẩu hiện tại!" }

            val oldSecrets = deriveSecrets(acc.displayIdentifier, cleanOld)
            val newSecrets = deriveSecrets(acc.displayIdentifier, cleanNew)
            val slotId = oldSecrets.accountSlotId
            val root = resolveFirebaseRootUrl()
            val accountUrl = "$root/$NODE_ACCOUNTS/$slotId.json"
            val tokenUrl = "$root/$NODE_ACCOUNT_TOKENS/$slotId.json"
            val nowMs = Clock.System.now().toEpochMilliseconds()

            val client = buildHttpClient()
            try {
                val getResp = client.get(accountUrl)
                if (!getResp.status.isSuccess()) {
                    throw IllegalStateException("Không kết nối được máy chủ tài khoản (HTTP ${getResp.status.value}). Vui lòng kiểm tra mạng!")
                }
                val body = getResp.bodyAsText().trim()
                val existingNode = if (body.isNotBlank() && body != "null") {
                    runCatching { cloudJson.decodeFromString(CloudAccountAuthNode.serializer(), body) }.getOrNull()
                } else null
                if (existingNode == null || existingNode.verifierHex.isBlank()) {
                    throw IllegalStateException("Không tìm thấy hồ sơ tài khoản trên máy chủ!")
                }
                if (!existingNode.verifierHex.equals(oldSecrets.verifierHex, ignoreCase = true)) {
                    throw IllegalArgumentException("Mật khẩu hiện tại không chính xác!")
                }

                val oldProfile = decryptProfile(existingNode.encryptedProfile, oldSecrets.profileAesKey32, slotId)
                val profileToSave = EncryptedAccountProfileData(
                    identifierDisplay = oldProfile?.identifierDisplay?.ifBlank { acc.displayIdentifier } ?: acc.displayIdentifier,
                    shopName = oldProfile?.shopName?.ifBlank { acc.shopName } ?: acc.shopName,
                    contactPhone = oldProfile?.contactPhone?.ifBlank { acc.contactPhone } ?: acc.contactPhone,
                    businessModelCode = oldProfile?.businessModelCode?.ifBlank { acc.assignedBusinessCode } ?: acc.assignedBusinessCode,
                    businessModelTitle = oldProfile?.businessModelTitle?.ifBlank { acc.assignedBusinessTitle } ?: acc.assignedBusinessTitle
                )

                // Bước 1: Đảm bảo nhánh pos_account_tokens tồn tại cho các tài khoản tạo trước đó
                runCatching {
                    val initTok = CloudAccountChangeTokenNode(v = 2, tokenHex = oldSecrets.pwdChangeTokenHex, updatedAt = nowMs)
                    client.put(tokenUrl) {
                        contentType(ContentType.Application.Json)
                        setBody(cloudJson.encodeToString(CloudAccountChangeTokenNode.serializer(), initTok))
                    }
                }

                // Bước 2: Cập nhật verifierHex + encryptedProfile + tắt cờ mustChangePassword trên pos_accounts
                val updatedNode = existingNode.copy(
                    v = 2,
                    verifierHex = newSecrets.verifierHex,
                    encryptedProfile = encryptProfile(profileToSave, newSecrets.profileAesKey32, slotId),
                    mustChangePassword = false,
                    prevChangeTokenHex = oldSecrets.pwdChangeTokenHex,
                    updatedAt = nowMs
                )
                val putAccResp = client.put(accountUrl) {
                    contentType(ContentType.Application.Json)
                    setBody(cloudJson.encodeToString(CloudAccountAuthNode.serializer(), updatedNode))
                }
                if (!putAccResp.status.isSuccess()) {
                    throw IllegalStateException("Máy chủ từ chối cập nhật mật khẩu mới (HTTP ${putAccResp.status.value}).")
                }

                // Bước 3: Xoay khóa token đổi mật khẩu sang mật khẩu mới
                val rotatedTok = CloudAccountChangeTokenNode(
                    v = 2,
                    tokenHex = newSecrets.pwdChangeTokenHex,
                    prevTokenHex = oldSecrets.pwdChangeTokenHex,
                    updatedAt = nowMs
                )
                client.put(tokenUrl) {
                    contentType(ContentType.Application.Json)
                    setBody(cloudJson.encodeToString(CloudAccountChangeTokenNode.serializer(), rotatedTok))
                }

                // Cập nhật lại ownerProofHex cho phiên thiết bị hiện tại
                runCatching {
                    val leaseUrl = "$root/$NODE_LEASES/$slotId.json"
                    val leaseResp = client.get(leaseUrl)
                    val leaseText = if (leaseResp.status.isSuccess()) leaseResp.bodyAsText().trim() else ""
                    val curLease = if (leaseText.isNotBlank() && leaseText != "null") {
                        runCatching { cloudJson.decodeFromString(CloudAccountLeaseNode.serializer(), leaseText) }.getOrNull()
                    } else null
                    if (curLease != null && curLease.activeInstallCode == LicenseManager.deviceRequestCode) {
                        val newProof = computeLeaseOwnerProofHex(
                            newSecrets.leaseProofKey32,
                            slotId,
                            curLease.activeInstallCode,
                            curLease.leaseGeneration,
                            curLease.transferMonthYm,
                            curLease.transferCountInMonth
                        )
                        client.put(leaseUrl) {
                            contentType(ContentType.Application.Json)
                            setBody(cloudJson.encodeToString(CloudAccountLeaseNode.serializer(), curLease.copy(ownerProofHex = newProof, updatedAt = nowMs)))
                        }
                    }
                }

                saveLocalAccountState(
                    acc.copy(
                        cachedVerifierHex = newSecrets.verifierHex,
                        cachedLeaseProofKeyHex = newSecrets.leaseProofKeyHex,
                        mustChangePassword = false,
                        loggedInAt = nowMs
                    )
                )
            } finally {
                runCatching { client.close() }
            }
        }
    }

    /**
     * Người dùng xác nhận bấm "Chuyển Bản quyền Pro sang thiết bị này" (tự thu hồi thiết bị cũ, giới hạn 3 lượt/tháng).
     */
    suspend fun confirmTransferLicenseToThisDevice(): Result<LicensePayload> = withContext(Dispatchers.Default) {
        runCatching {
            val acc = _accountStateFlow.value
                ?: throw IllegalStateException("Vui lòng đăng nhập tài khoản trước khi chuyển thiết bị!")
            val proofKey = hexToBytes(acc.cachedLeaseProofKeyHex)
            require(proofKey.size == 32) { "Phiên xác thực đã hết hạn, vui lòng đăng nhập lại tài khoản!" }

            val root = resolveFirebaseRootUrl()
            val client = buildHttpClient()
            try {
                val outcome = evaluateAndSyncLeaseInternal(
                    client = client,
                    root = root,
                    acc = acc,
                    leaseProofKey32 = proofKey,
                    allowAutoTransferIfOccupied = true
                )
                when (outcome) {
                    is AccountAuthSyncOutcome.ActivatedProOnThisDevice -> {
                        LicenseManager.currentStatus.activePayload
                            ?: throw IllegalStateException("Đã chuyển thiết bị nhưng chưa nạp được chứng chỉ!")
                    }
                    else -> throw IllegalStateException("Tài khoản chưa có gói Bản quyền Pro đang hoạt động để chuyển máy.")
                }
            } finally {
                runCatching { client.close() }
            }
        }
    }

    private suspend fun evaluateAndSyncLeaseInternal(
        client: HttpClient,
        root: String,
        acc: LocalLoggedInAccountState,
        leaseProofKey32: ByteArray,
        allowAutoTransferIfOccupied: Boolean
    ): AccountAuthSyncOutcome {
        val slotId = acc.accountSlotId
        val vaultResp = client.get("$root/$NODE_VAULT/$slotId.json")
        if (!vaultResp.status.isSuccess()) {
            return AccountAuthSyncOutcome.LoggedInFreeTier(acc.displayIdentifier)
        }
        val vaultText = vaultResp.bodyAsText().trim()
        if (vaultText.isBlank() || vaultText == "null") {
            // Tài khoản chưa mua Pro -> đảm bảo hạ về Free
            if (LicenseManager.currentStatus.isPaidActive) {
                LicenseManager.revokeAccountOfflineLeaseLocally()
            }
            return AccountAuthSyncOutcome.LoggedInFreeTier(acc.displayIdentifier)
        }

        val vaultNode = runCatching {
            cloudJson.decodeFromString(CloudWrappedLicenseNode.serializer(), vaultText)
        }.getOrNull()
        val wrappedToken = vaultNode?.wrappedToken?.takeIf { it.isNotBlank() }
            ?: return AccountAuthSyncOutcome.LoggedInFreeTier(acc.displayIdentifier)

        // Kiểm tra Slot thiết bị đang giữ bản quyền của tài khoản này
        val leaseUrl = "$root/$NODE_LEASES/$slotId.json"
        val leaseResp = client.get(leaseUrl)
        val leaseText = if (leaseResp.status.isSuccess()) leaseResp.bodyAsText().trim() else ""
        val existingLease = if (leaseText.isNotBlank() && leaseText != "null") {
            runCatching { cloudJson.decodeFromString(CloudAccountLeaseNode.serializer(), leaseText) }.getOrNull()
        } else null

        val myInstallCode = LicenseManager.deviceRequestCode
        val myLabel = LicensePlatform.deviceDisplayLabel
        val ym = currentYearMonth()
        val nowMs = Clock.System.now().toEpochMilliseconds()
        val customMaxToPersist = existingLease?.maxTransfersPerMonth?.coerceAtLeast(0) ?: 0
        val effectiveMaxPerMonth = resolveEffectiveMaxTransfers(existingLease)

        if (existingLease == null || existingLease.activeInstallCode.isBlank() || existingLease.activeInstallCode == myInstallCode) {
            // Chưa có máy nào giữ hoặc chính là máy này -> Cấp / Gia hạn 7 ngày Offline Lease
            val nextGen = existingLease?.leaseGeneration?.coerceAtLeast(1) ?: 1
            val monthCount = if (existingLease?.transferMonthYm == ym) existingLease.transferCountInMonth else 0
            val proof = computeLeaseOwnerProofHex(leaseProofKey32, slotId, myInstallCode, nextGen, ym, monthCount)
            val updatedLease = CloudAccountLeaseNode(
                v = 2,
                activeInstallCode = myInstallCode,
                activeDeviceLabel = myLabel,
                leaseGeneration = nextGen,
                transferMonthYm = ym,
                transferCountInMonth = monthCount,
                maxTransfersPerMonth = customMaxToPersist,
                adminResetQuotaGen = existingLease?.adminResetQuotaGen ?: 0,
                updatedAt = nowMs,
                ownerProofHex = proof
            )
            client.put(leaseUrl) {
                contentType(ContentType.Application.Json)
                setBody(cloudJson.encodeToString(CloudAccountLeaseNode.serializer(), updatedLease))
            }

            val payload = LicenseManager.activateAccountCloudWrappedLicense(slotId, wrappedToken).getOrThrow()
            val licModelCode = payload.models.firstOrNull { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) }?.uppercase().orEmpty()
            saveLocalAccountState(
                acc.copy(
                    assignedBusinessCode = licModelCode.ifBlank { acc.assignedBusinessCode },
                    activeRemoteDeviceLabel = myLabel,
                    transferCountThisMonth = monthCount,
                    maxTransfersPerMonth = effectiveMaxPerMonth
                )
            )
            return AccountAuthSyncOutcome.ActivatedProOnThisDevice(LicensePlan.fromCode(payload.plan).title)
        }

        // Đang có thiết bị khác giữ Slot của tài khoản này!
        val usedInMonth = if (existingLease.transferMonthYm == ym) existingLease.transferCountInMonth else 0
        val maxPerMonth = effectiveMaxPerMonth

        if (!allowAutoTransferIfOccupied) {
            // Máy hiện tại chưa giữ slot -> thu hồi nếu máy này là máy cũ vừa bị chuyển đi
            if (LicenseManager.currentStatus.isPaidActive) {
                LicenseManager.revokeAccountOfflineLeaseLocally()
            }
            saveLocalAccountState(
                acc.copy(
                    activeRemoteDeviceLabel = existingLease.activeDeviceLabel.ifBlank { "Thiết bị khác" },
                    transferCountThisMonth = usedInMonth,
                    maxTransfersPerMonth = maxPerMonth
                )
            )
            return AccountAuthSyncOutcome.NeedsDeviceTransferConfirmation(
                displayIdentifier = acc.displayIdentifier,
                currentActiveDeviceLabel = existingLease.activeDeviceLabel.ifBlank { "Thiết bị khác" },
                usedTransfersThisMonth = usedInMonth,
                maxTransfersPerMonth = maxPerMonth
            )
        }

        // Thực hiện chuyển bản quyền sang máy hiện tại (kiểm tra giới hạn lượt đổi/tháng)
        if (usedInMonth >= maxPerMonth) {
            throw IllegalStateException(
                "Tài khoản '${acc.displayIdentifier}' đã dùng hết $usedInMonth/$maxPerMonth lượt tự chuyển thiết bị trong tháng này! " +
                    "Vui lòng liên hệ Quản trị viên để được hỗ trợ mở thêm lượt đổi máy."
            )
        }

        val nextCount = usedInMonth + 1
        val nextGen = existingLease.leaseGeneration + 1
        val proof = computeLeaseOwnerProofHex(leaseProofKey32, slotId, myInstallCode, nextGen, ym, nextCount)
        val transferredLease = CloudAccountLeaseNode(
            v = 2,
            activeInstallCode = myInstallCode,
            activeDeviceLabel = myLabel,
            leaseGeneration = nextGen,
            transferMonthYm = ym,
            transferCountInMonth = nextCount,
            maxTransfersPerMonth = customMaxToPersist,
            adminResetQuotaGen = existingLease.adminResetQuotaGen,
            updatedAt = nowMs,
            ownerProofHex = proof
        )
        val putResp = client.put(leaseUrl) {
            contentType(ContentType.Application.Json)
            setBody(cloudJson.encodeToString(CloudAccountLeaseNode.serializer(), transferredLease))
        }
        if (!putResp.status.isSuccess()) {
            throw IllegalStateException("Không thể chuyển thiết bị trên Cloud (HTTP ${putResp.status.value}).")
        }

        val payload = LicenseManager.activateAccountCloudWrappedLicense(slotId, wrappedToken).getOrThrow()
        val licModelCode = payload.models.firstOrNull { it.isNotBlank() && !it.equals("ALL", ignoreCase = true) }?.uppercase().orEmpty()
        saveLocalAccountState(
            acc.copy(
                assignedBusinessCode = licModelCode.ifBlank { acc.assignedBusinessCode },
                activeRemoteDeviceLabel = myLabel,
                transferCountThisMonth = nextCount,
                maxTransfersPerMonth = maxPerMonth
            )
        )
        return AccountAuthSyncOutcome.ActivatedProOnThisDevice(LicensePlan.fromCode(payload.plan).title)
    }

    /**
     * Gửi yêu cầu nâng cấp Bản Pro gắn theo Tài khoản (Email / Số điện thoại) mã hóa ECIES P-256 lên Firebase.
     */
    suspend fun submitProRegistrationForCurrentAccount(
        customerName: String,
        contactPhone: String = "",
        preferredPlan: String = "YEARLY"
    ): Result<Unit> = withContext(Dispatchers.Default) {
        runCatching {
            val acc = _accountStateFlow.value
                ?: throw IllegalStateException("Vui lòng đăng nhập hoặc tạo Tài khoản (Email / Số điện thoại) trước khi gửi đăng ký Pro!")
            val cleanName = customerName.trim().ifBlank { acc.shopName }.ifBlank { acc.displayIdentifier }
            require(cleanName.length >= 2) { "Vui lòng nhập Tên cửa hàng / Người đăng ký!" }

            val cleanPhone = contactPhone.trim().ifBlank { acc.contactPhone }
            val envelope = LicenseManager.buildEncryptedCloudRegistrationEnvelope(
                accountSlotId = acc.accountSlotId,
                accountIdentifierDisplay = acc.displayIdentifier,
                customerName = cleanName,
                phone = cleanPhone,
                preferredPlan = preferredPlan,
                appVersion = AppBuildVersion.VERSION_NAME
            ).getOrThrow()

            val nowMs = Clock.System.now().toEpochMilliseconds()
            val record = CloudEncryptedRequestRecord(
                v = 2,
                envelope = envelope,
                platform = LicensePlatform.platformCode,
                updatedAt = nowMs
            )

            val root = resolveFirebaseRootUrl()
            val client = buildHttpClient()
            try {
                val putAttempt = runCatching {
                    client.put("$root/$NODE_REQUESTS/${acc.accountSlotId}.json") {
                        contentType(ContentType.Application.Json)
                        setBody(cloudJson.encodeToString(CloudEncryptedRequestRecord.serializer(), record))
                    }
                }
                val resp = putAttempt.getOrElse { netErr ->
                    throw IllegalStateException("Lỗi mạng khi gửi đăng ký (${netErr.message?.take(80) ?: "Mất kết nối"}). Vui lòng kiểm tra Wi-Fi / 4G!")
                }
                if (!resp.status.isSuccess()) {
                    val code = resp.status.value
                    if (code == 401 || code == 403) {
                        throw IllegalStateException(
                            "Firebase từ chối quyền ghi yêu cầu đăng ký Pro (HTTP $code - Permission denied). " +
                                "Quản trị viên cần mở Security Rules cho nhánh 'pos_lic_requests' trên Firebase!"
                        )
                    }
                    throw IllegalStateException("Không gửi được yêu cầu đăng ký (HTTP $code).")
                }
            } finally {
                runCatching { client.close() }
            }

            saveLocalAccountState(
                acc.copy(
                    shopName = cleanName,
                    contactPhone = cleanPhone,
                    hasSubmittedProRequest = true,
                    preferredPlan = preferredPlan
                )
            )
        }
    }

    /**
     * Kiểm tra kích hoạt / đồng bộ lại trạng thái Pro & Slot thiết bị cho Tài khoản đang đăng nhập.
     */
    suspend fun refreshCurrentAccountLicenseStatus(): Result<AccountAuthSyncOutcome> = withContext(Dispatchers.Default) {
        runCatching {
            val acc = _accountStateFlow.value
                ?: throw IllegalStateException("Bạn chưa đăng nhập Tài khoản (Email / Số điện thoại)!")
            val proofKey = hexToBytes(acc.cachedLeaseProofKeyHex)
            require(proofKey.size == 32) { "Vui lòng đăng nhập lại tài khoản!" }
            val root = resolveFirebaseRootUrl()
            val client = buildHttpClient()
            try {
                evaluateAndSyncLeaseInternal(
                    client = client,
                    root = root,
                    acc = acc,
                    leaseProofKey32 = proofKey,
                    allowAutoTransferIfOccupied = false
                )
            } finally {
                runCatching { client.close() }
            }
        }
    }

    /**
     * Đồng bộ ngầm mỗi 3 phút hoặc khi mở ứng dụng:
     *  - Gia hạn chứng chỉ Offline Lease 7 ngày nếu máy này vẫn là thiết bị chính.
     *  - Tự động thu hồi về Free nếu người dùng đã chuyển Bản quyền sang thiết bị mới.
     */
    suspend fun syncLoggedInAccountLeaseSilently() {
        runCatching {
            if (_accountStateFlow.value != null) {
                refreshCurrentAccountLicenseStatus()
            }
        }
    }

    private fun b64UrlEncode(bytes: ByteArray): String = Base64.UrlSafe.encode(bytes).trimEnd('=')

    private fun b64UrlDecode(str: String): ByteArray {
        val pad = (4 - str.length % 4) % 4
        return Base64.UrlSafe.decode(str + "=".repeat(pad))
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

    private fun hexToBytes(hex: String): ByteArray {
        val clean = hex.trim()
        if (clean.length % 2 != 0) return ByteArray(0)
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toIntOrNull(16)?.toByte() ?: 0
        }
    }
}
