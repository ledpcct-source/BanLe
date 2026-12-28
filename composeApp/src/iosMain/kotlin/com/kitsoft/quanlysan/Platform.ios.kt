package com.kitsoft.quanlysan

import platform.Foundation.NSBundle
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSThread
import platform.UIKit.UIDevice

class IOSPlatform : Platform {
    override val name: String = cachedOsName

    override val appVersion: String = cachedAppVersion

    override val appBuildCode: Long = cachedAppBuildCode

    override val distributionPlatform: AppDistributionPlatform = AppDistributionPlatform.IOS

    companion object {
        @kotlin.concurrent.Volatile
        private var cachedOsName: String =
            "iOS ${NSProcessInfo.processInfo.operatingSystemVersionString}"

        @kotlin.concurrent.Volatile
        private var cachedAppVersion: String =
            (NSBundle.mainBundle.infoDictionary?.get("CFBundleShortVersionString") as? String)
                ?.takeIf { it.isNotBlank() } ?: AppBuildVersion.VERSION_NAME

        @kotlin.concurrent.Volatile
        private var cachedAppBuildCode: Long =
            (NSBundle.mainBundle.infoDictionary?.get("CFBundleVersion") as? String)
                ?.toLongOrNull() ?: AppBuildVersion.VERSION_CODE

        val shared: IOSPlatform by lazy {
            if (NSThread.isMainThread) {
                ensureInitializedOnMain()
            }
            IOSPlatform()
        }

        fun ensureInitializedOnMain() {
            if (!NSThread.isMainThread) return
            runCatching {
                val dev = UIDevice.currentDevice
                cachedOsName = "${dev.systemName()} ${dev.systemVersion}"
            }
            runCatching {
                val ver = (NSBundle.mainBundle.infoDictionary?.get("CFBundleShortVersionString") as? String)
                    ?.takeIf { it.isNotBlank() }
                if (ver != null) cachedAppVersion = ver
                val code = (NSBundle.mainBundle.infoDictionary?.get("CFBundleVersion") as? String)
                    ?.toLongOrNull()
                if (code != null) cachedAppBuildCode = code
            }
        }
    }
}

actual fun getPlatform(): Platform = IOSPlatform.shared
