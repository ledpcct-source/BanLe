package com.kitsoft.quanlysan

enum class AppDistributionPlatform(
    val code: String,
    val displayName: String,
    val storeName: String,
    val shortBadge: String
) {
    WINDOWS("WINDOWS", "Windows Desktop", "Microsoft Store", "Win"),
    MACOS("MACOS", "macOS Desktop", "Trang phát hành macOS", "Mac"),
    LINUX("LINUX", "Linux Desktop", "Trang phát hành Linux", "Linux"),
    ANDROID("ANDROID", "Android", "Google Play", "Android"),
    IOS("IOS", "iOS", "Apple App Store", "iOS")
}

interface Platform {
    val name: String

    /** True khi chạy trên máy tính (Compose Desktop - Windows / macOS / Linux) */
    val isDesktop: Boolean get() = false

    val appVersion: String get() = AppBuildVersion.VERSION_NAME
    val appBuildCode: Long get() = AppBuildVersion.VERSION_CODE
    val distributionPlatform: AppDistributionPlatform
}

expect fun getPlatform(): Platform
