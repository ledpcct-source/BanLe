package com.kitsoft.quanlysan

class DesktopPlatform : Platform {
    private val osNameRaw: String = System.getProperty("os.name").orEmpty()

    override val name: String =
        "Desktop $osNameRaw (${System.getProperty("os.arch")}) • JVM ${System.getProperty("java.version")}"
    override val isDesktop: Boolean = true

    override val appVersion: String =
        System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() }
            ?: DesktopPlatform::class.java.`package`?.implementationVersion?.takeIf { it.isNotBlank() }
            ?: AppBuildVersion.VERSION_NAME

    override val appBuildCode: Long = AppBuildVersion.VERSION_CODE

    override val distributionPlatform: AppDistributionPlatform = when {
        osNameRaw.contains("win", ignoreCase = true) -> AppDistributionPlatform.WINDOWS
        osNameRaw.contains("mac", ignoreCase = true) -> AppDistributionPlatform.MACOS
        else -> AppDistributionPlatform.LINUX
    }
}

actual fun getPlatform(): Platform = DesktopPlatform()
