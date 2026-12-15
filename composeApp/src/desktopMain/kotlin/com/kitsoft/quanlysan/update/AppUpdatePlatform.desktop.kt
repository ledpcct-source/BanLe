package com.kitsoft.quanlysan.update

import java.awt.Desktop
import java.net.URI

actual object AppUpdatePlatform {
    actual fun openExternalUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isBlank()) return false

        val os = System.getProperty("os.name").orEmpty().lowercase()
        val isUriProtocol = clean.startsWith("ms-windows-store://", ignoreCase = true)

        if (!isUriProtocol && Desktop.isDesktopSupported()) {
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.BROWSE)) {
                val browsed = runCatching {
                    desktop.browse(URI(clean))
                    true
                }.getOrDefault(false)
                if (browsed) return true
            }
        }

        return runCatching {
            when {
                os.contains("win") -> {
                    ProcessBuilder("cmd", "/c", "start", "", clean).start()
                    true
                }
                os.contains("mac") -> {
                    ProcessBuilder("open", clean).start()
                    true
                }
                else -> {
                    ProcessBuilder("xdg-open", clean).start()
                    true
                }
            }
        }.getOrDefault(false)
    }
}
