package com.kitsoft.quanlysan.update

import android.content.Intent
import android.net.Uri
import com.kitsoft.quanlysan.utils.KitStorage

actual object AppUpdatePlatform {
    actual fun openExternalUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isBlank()) return false
        val ctx = KitStorage.appContext ?: return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(clean)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
