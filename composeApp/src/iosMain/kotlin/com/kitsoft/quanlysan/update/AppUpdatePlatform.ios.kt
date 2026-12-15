package com.kitsoft.quanlysan.update

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

actual object AppUpdatePlatform {
    actual fun openExternalUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isBlank()) return false
        val nsUrl = NSURL.URLWithString(clean) ?: return false
        return UIApplication.sharedApplication.openURL(nsUrl)
    }
}
