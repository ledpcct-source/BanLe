package com.kitsoft.quanlysan

import android.os.Build
import com.kitsoft.quanlysan.utils.KitStorage

class AndroidPlatform : Platform {
    override val name: String = "Android ${Build.VERSION.SDK_INT}"

    private val pkgInfo by lazy {
        runCatching {
            val ctx = KitStorage.appContext ?: return@runCatching null
            @Suppress("DEPRECATION")
            ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        }.getOrNull()
    }

    override val appVersion: String
        get() = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: AppBuildVersion.VERSION_NAME

    override val appBuildCode: Long
        get() {
            val info = pkgInfo ?: return AppBuildVersion.VERSION_CODE
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
        }

    override val distributionPlatform: AppDistributionPlatform = AppDistributionPlatform.ANDROID
}

actual fun getPlatform(): Platform = AndroidPlatform()
