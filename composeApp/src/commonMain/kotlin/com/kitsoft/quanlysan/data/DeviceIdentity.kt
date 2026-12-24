package com.kitsoft.quanlysan.data

import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.license.LicensePlatform
import com.kitsoft.quanlysan.utils.KitStorage

/**
 * Quản lý mã thiết bị tự cấp cho bản cài đặt hiện tại (tuân thủ chính sách App Store / Google Play:
 * KHÔNG thu thập IMEI, MAC, Serial hay ANDROID_ID).
 * Dùng chung gốc định danh `LicenseManager.getOrCreateClientDeviceId()` rút gọn thành mã dễ đọc `TB-XXXX-XXXX`.
 */
object DeviceIdentity {
    private const val KEY_DEVICE_CUSTOM_NAME = "STAFF_DEVICE_CUSTOM_NAME_V1"

    /** Mã thiết bị cố định dạng `TB-XXXX-XXXX` (không đổi khi đổi Wi-Fi hay khởi động lại). */
    val code: String
        get() = normalizeCode(LicenseManager.getOrCreateClientDeviceId())

    /** Tên hiển thị của thiết bị (tên tự đặt nếu có, mặc định theo model thiết bị). */
    val displayName: String
        get() {
            val saved = KitStorage.getString(KEY_DEVICE_CUSTOM_NAME, "").trim()
            return saved.ifBlank { LicensePlatform.deviceDisplayLabel.trim().ifBlank { "Thiết bị POS" } }
        }

    fun saveCustomDisplayName(name: String) {
        KitStorage.putString(KEY_DEVICE_CUSTOM_NAME, name.trim().take(48))
    }

    /** Chuẩn hóa mã thiết bị từ `CL-...` hoặc `TB-...` về dạng thống nhất `TB-XXXX-XXXX`. */
    fun normalizeCode(raw: String): String {
        val cleaned = raw.trim().uppercase()
        if (cleaned.isEmpty()) return ""
        val alnum = cleaned
            .removePrefix("TB-")
            .removePrefix("CL-")
            .filter { it.isLetterOrDigit() }
        if (alnum.isEmpty()) return ""
        val core = if (alnum.length >= 8) alnum.take(8) else alnum
        return if (core.length > 4) "TB-${core.substring(0, 4)}-${core.substring(4)}" else "TB-$core"
    }
}
