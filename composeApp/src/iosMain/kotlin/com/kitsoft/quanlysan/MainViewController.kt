package com.kitsoft.quanlysan

import androidx.compose.ui.window.ComposeUIViewController
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.license.LicensePlatform
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.LogFilePlatform
import platform.UIKit.UIViewController

@kotlin.concurrent.Volatile
private var iosStartupInitialized: Boolean = false

private fun initializeIosStartupSafely() {
    if (iosStartupInitialized) return
    iosStartupInitialized = true
    runCatching { IOSPlatform.ensureInitializedOnMain() }
    runCatching { LicensePlatform.ensureInitializedOnMain() }
    runCatching { LocalSqliteService.registerDiagnosticSinkOnce() }
    runCatching { AppConfig.loadFromStorage() }
    runCatching { ShopPreferences.loadFromStorage() }
    runCatching { ThemePreferences.loadFromStorage() }
    runCatching {
        val plat = getPlatform()
        AppDiagnosticLogger.startup(
            step = "Khởi động iOS MainViewController",
            detail = "OS=${plat.name} | Version=${plat.appVersion} (${plat.appBuildCode}) | ServerType=${AppConfig.serverType.name} | LogsDir=${LogFilePlatform.getLogsDirPath()}"
        )
    }
    runCatching { LocalSqliteService.warmUpOnStartupAsync() }
}

fun MainViewController(): UIViewController {
    initializeIosStartupSafely()
    return ComposeUIViewController { App() }
}
