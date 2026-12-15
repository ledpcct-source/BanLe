package com.kitsoft.quanlysan

import platform.Foundation.NSBundle
import platform.UIKit.UIDevice

class IOSPlatform : Platform {
    override val name: String = UIDevice.currentDevice.systemName() + " " + UIDevice.currentDevice.systemVersion

    override val appVersion: String =
        (NSBundle.mainBundle.infoDictionary?.get("CFBundleShortVersionString") as? String)
            ?.takeIf { it.isNotBlank() } ?: AppBuildVersion.VERSION_NAME

    override val appBuildCode: Long =
        (NSBundle.mainBundle.infoDictionary?.get("CFBundleVersion") as? String)
            ?.toLongOrNull() ?: AppBuildVersion.VERSION_CODE

    override val distributionPlatform: AppDistributionPlatform = AppDistributionPlatform.IOS
}

actual fun getPlatform(): Platform = IOSPlatform()
