package com.kitsoft.quanlysan.license

import kotlinx.serialization.Serializable

/**
 * Các gói bản quyền của hệ thống POS:
 * - TRIAL_PRO: Dùng thử Pro 14 ngày (mặc định khi mới cài máy lần đầu: 1 Máy chủ + 2 Máy con, không QC, không giới hạn HĐ)
 * - FREE: Bản Miễn phí sau 14 ngày dùng thử (1 Máy chủ + 1 Máy con, tối đa 20 HĐ/ngày, kèm Quảng cáo)
 * - MONTHLY / SIX_MONTHS / YEARLY / LIFETIME: Bản Pro trả phí (mặc định 1 Máy chủ + 2 Máy con hoặc tùy chỉnh N máy con, không QC, không giới hạn HĐ)
 */
enum class LicensePlan(
    val code: String,
    val title: String,
    val shortTitle: String,
    val emoji: String
) {
    TRIAL_PRO("TRIAL_PRO", "Dùng thử Pro (14 ngày)", "Trial Pro", "🚀"),
    FREE("FREE", "Bản Miễn phí (10 hóa đơn/ngày)", "Free", "🌱"),
    MONTHLY("MONTHLY", "Bản Pro Theo Tháng", "Pro Tháng", "📅"),
    SIX_MONTHS("SIX_MONTHS", "Bản Pro 6 Tháng", "Pro 6 Tháng", "🗓️"),
    YEARLY("YEARLY", "Bản Pro Theo Năm", "Pro Năm", "⭐"),
    LIFETIME("LIFETIME", "Bản Pro Vĩnh Viễn", "Pro Vĩnh Viễn", "👑");

    companion object {
        fun fromCode(code: String): LicensePlan =
            entries.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: MONTHLY
    }
}

enum class LicenseAddon(val code: String, val title: String) {
    KHO_XNT("KHO_XNT", "Quản lý Kho Xuất - Nhập - Tồn & Định lượng"),
    CHI_PHI_LOI_NHUAN("CHI_PHI_LOI_NHUAN", "Giá vốn, Chi phí & Báo cáo Lợi nhuận"),
    CLOUD_SYNC("CLOUD_SYNC", "Đồng bộ Cloud / Quản lý từ xa");

    companion object {
        val ALL_CODES: List<String> = entries.map { it.code }
    }
}

/**
 * Nội dung bên trong chứng chỉ bản quyền được ký số bất đối xứng ECDSA P-256 (KSL1.<payloadB64>.<sigB64>).
 */
@Serializable
data class LicensePayload(
    val v: Int = 1,
    val licId: String,
    val customer: String = "",
    val phone: String = "",
    /** 3 đoạn băm phần cứng [CPU_HEX8, BOARD_HEX8, OS_HEX8]; khớp >= 2/3 là hợp lệ */
    val hwid: List<String> = emptyList(),
    val plan: String = LicensePlan.YEARLY.code,
    val issuedAt: Long = 0L,
    /** -1L = Vĩnh viễn (LIFETIME), > 0 = thời điểm hết hạn (epoch ms) */
    val expiresAt: Long = -1L,
    val graceDays: Int = 3,
    val proServer: Boolean = true,
    /** Số lượng máy con tối đa kết nối vào Máy chủ (Gói chuẩn = 2, Gói mở rộng = 3..999) */
    val maxClients: Int = 2,
    /** Danh sách mô hình được cấp phép: ["ALL"] hoặc ["SHOP_BAN_HANG", "CAFE_QUAN_AN", "SAN_THE_THAO"] */
    val models: List<String> = listOf("ALL"),
    /** Các phân hệ nâng cao đi kèm */
    val addons: List<String> = listOf("KHO_XNT", "CHI_PHI_LOI_NHUAN"),
    val gen: Int = 1,
    val note: String = ""
)

/**
 * File / chuỗi yêu cầu cấp bản quyền (.kreq) xuất từ máy khách gửi cho Admin KitSoft.
 */
@Serializable
data class DeviceActivationRequest(
    val requestCode: String,
    val hwidParts: List<String>,
    val shopName: String = "",
    val phone: String = "",
    val businessModel: String = "",
    val platform: String = "",
    val createdAt: Long = 0L
)

/**
 * Biên nhận hủy bản quyền trên máy cũ (KSD1.<payloadB64>.<hmacB64>) để chuyển sang máy mới.
 */
@Serializable
data class DeactivationReceipt(
    val licId: String,
    val customer: String,
    val plan: String,
    val oldRequestCode: String,
    val deactivatedAt: Long,
    val originalExpiresAt: Long,
    val remainingDays: Int,
    val maxClients: Int
)

/**
 * Thông tin thiết bị máy con đã đăng ký slot vào Máy chủ LAN.
 */
@Serializable
data class RegisteredClientDevice(
    val clientId: String,
    val deviceName: String,
    val firstSeenMs: Long,
    val lastSeenMs: Long,
    val lastIp: String = ""
)

/**
 * Dữ liệu điểm neo chống vặn lùi giờ hệ thống & lưu vết dùng thử / thu hồi license.
 */
@Serializable
data class TimeGuardState(
    val firstSeenMs: Long = 0L,
    val maxObservedMs: Long = 0L,
    val verifiedNetworkMs: Long = 0L,
    val accumulatedRuntimeMs: Long = 0L,
    val revokedLicenseIds: List<String> = emptyList(),
    val quotaDayYmd: Int = 0,
    val quotaDayCount: Int = 0,
    val leaseAccountSlotId: String = "",
    val leaseInstallCode: String = "",
    val leaseValidUntilMs: Long = 0L,
    val sig: String = ""
)

/**
 * Nội dung yêu cầu đăng ký Bản Pro theo Tài khoản (Email / SĐT) gửi lên Firebase
 * (được mã hóa đầu-cuối ECIES bằng Khóa công khai EC P-256 của Admin trước khi rời thiết bị).
 */
@Serializable
data class CloudProRegistrationPayload(
    val v: Int = 2,
    val cloudSlotId: String,
    val accountIdentifier: String = "",
    val requestCode: String,
    val hwidParts: List<String>,
    val customerName: String,
    val phone: String = "",
    val preferredPlan: String = "YEARLY",
    val deviceLabel: String = "",
    val platform: String = "",
    val appVersion: String = "",
    val createdAt: Long = 0L,
    val deviceProofHmac: String = ""
)

/**
 * Trạng thái bản quyền thực tế tại thời điểm chạy của ứng dụng.
 */
data class LicenseRuntimeStatus(
    val effectivePlan: LicensePlan,
    val deviceRequestCode: String,
    val hwidParts: List<String>,
    val isPaidActive: Boolean,
    val isInGracePeriod: Boolean,
    val isTrialActive: Boolean,
    val isFreeFallback: Boolean,
    val isExpiredPaid: Boolean,
    val isClockTampered: Boolean,
    val clockTamperReason: String = "",
    /** -1 nếu Vĩnh viễn */
    val daysRemaining: Int = 0,
    val graceDaysRemaining: Int = 0,
    val trialDaysRemaining: Int = 0,
    val proServerAllowed: Boolean = true,
    val maxClientDevices: Int = 2,
    /** 0 = Không giới hạn, >0 = Giới hạn số hóa đơn thanh toán/ngày (Bản Free = 20 HĐ/ngày) */
    val maxPaidInvoicesPerDay: Int = 0,
    val todayPaidInvoices: Int = 0,
    val showAds: Boolean = false,
    val allowedModels: List<String> = listOf("ALL"),
    val allowedAddons: Set<String> = LicenseAddon.ALL_CODES.toSet(),
    val activePayload: LicensePayload? = null
) {
    val canCreateNewInvoiceToday: Boolean
        get() = !isClockTampered && (maxPaidInvoicesPerDay <= 0 || todayPaidInvoices < maxPaidInvoicesPerDay)

    /** Có đang ở Phiên bản Pro hợp lệ (đã kích hoạt Key Pro trả phí hoặc đang trong 14 ngày Dùng thử Pro) không */
    val isProVersionActive: Boolean
        get() = !isClockTampered && (isPaidActive || isTrialActive)

    /** Chỉ cho phép chọn Máy chủ (Máy quầy Wi-Fi, Nội bộ LAN, Firebase) & bật Máy chủ LAN khi đang ở Phiên bản Pro */
    val canSelectServer: Boolean
        get() = isProVersionActive && proServerAllowed

    val remainingFreeInvoicesToday: Int
        get() = if (maxPaidInvoicesPerDay <= 0) Int.MAX_VALUE else (maxPaidInvoicesPerDay - todayPaidInvoices).coerceAtLeast(0)

    val summaryBadgeText: String
        get() = when {
            isClockTampered -> "⛔ Sai lệch giờ hệ thống"
            isPaidActive && effectivePlan == LicensePlan.LIFETIME -> "👑 Pro Vĩnh Viễn (1 Chủ + ${formatClientCap(maxClientDevices)})"
            isPaidActive && isInGracePeriod -> "⚠️ ${effectivePlan.shortTitle} • Ân hạn còn $graceDaysRemaining ngày"
            isPaidActive -> "${effectivePlan.emoji} ${effectivePlan.shortTitle} (còn $daysRemaining ngày • 1 Chủ + ${formatClientCap(maxClientDevices)})"
            isTrialActive -> "🚀 Dùng thử Pro (còn $trialDaysRemaining/14 ngày • 1 Chủ + $maxClientDevices Con)"
            else -> "🌱 Bản Free ($todayPaidInvoices/$maxPaidInvoicesPerDay HĐ hôm nay)"
        }

    companion object {
        fun formatClientCap(cap: Int): String = when {
            cap >= 999 -> "Không giới hạn máy con"
            cap <= 0 -> "0 máy con"
            else -> "$cap Con"
        }
    }
}
