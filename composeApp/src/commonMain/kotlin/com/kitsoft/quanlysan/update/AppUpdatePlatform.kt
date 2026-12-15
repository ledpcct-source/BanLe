package com.kitsoft.quanlysan.update

/**
 * Trình mở liên kết bên ngoài theo từng nền tảng (Microsoft Store, trình duyệt web, Google Play, App Store).
 */
expect object AppUpdatePlatform {
    fun openExternalUrl(url: String): Boolean
}
