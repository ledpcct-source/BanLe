package com.kitsoft.quanlysan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.data.ServerConfigSync
import com.kitsoft.quanlysan.data.SessionManager
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.license.LicenseManager
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.ui.components.ConnectionLoadingDialog
import com.kitsoft.quanlysan.ui.components.ModeSwitchErrorDialog
import com.kitsoft.quanlysan.ui.components.RecoverableErrorDialog
import com.kitsoft.quanlysan.ui.components.SystemLogViewerDialog
import com.kitsoft.quanlysan.ui.design.ProvideWindowSizeInfo
import com.kitsoft.quanlysan.ui.design.dismissKeyboardOnUnhandledTap
import com.kitsoft.quanlysan.ui.screens.DashboardScreen
import com.kitsoft.quanlysan.ui.screens.LoginScreen
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger

@Composable
fun App() {
    val licStatus by LicenseManager.statusFlow.collectAsState()
    val isHostSwitching by LanHostPlatform.isSwitchingFlow.collectAsState()
    val hostSwitchingMsg by LanHostPlatform.switchingMessageFlow.collectAsState()
    val isModeSwitching by ServerConfigSync.isSwitchingFlow.collectAsState()
    val modeSwitchingTitle by ServerConfigSync.switchingTitleFlow.collectAsState()
    val modeSwitchingMsg by ServerConfigSync.switchingMessageFlow.collectAsState()
    val modeSwitchTimeoutSec by ServerConfigSync.switchingTimeoutSecFlow.collectAsState()
    val modeSwitchError by ServerConfigSync.lastSwitchErrorFlow.collectAsState()
    val criticalError by AppDiagnosticLogger.lastCriticalErrorFlow.collectAsState()
    var showGlobalLogDialog by remember { mutableStateOf(false) }

    // Khi không có quyền Máy chủ trên thiết bị độc lập, khóa về SQLite cục bộ; giữ nguyên kết nối nếu đang là Máy con (MAY_QUAY)
    LaunchedEffect(licStatus.canSelectServer) {
        if (!licStatus.canSelectServer) {
            if (AppConfig.serverType != ServerType.SQLITE_LOCAL && AppConfig.serverType != ServerType.MAY_QUAY) {
                AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
                ThemePreferences.serverBaseUrl = AppConfig.baseUrl
            }
            if (LanServerConfig.enabled) {
                LanServerConfig.save(false, LanServerConfig.port, LanServerConfig.pin, LanServerConfig.serverName)
                runCatching { LanHostPlatform.stopServer() }
            }
        }
    }

    AppTheme {
        ProvideWindowSizeInfo {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .dismissKeyboardOnUnhandledTap()
            ) {
                if (!SessionManager.isLoggedIn) {
                    LoginScreen(
                        onLoginSuccess = {
                            SessionManager.isLoggedIn = true
                        }
                    )
                } else {
                    DashboardScreen()
                }
            }

            ConnectionLoadingDialog(
                visible = isHostSwitching,
                title = "Đang thiết lập Máy chủ nội bộ",
                message = hostSwitchingMsg.ifBlank { "Đang khởi tạo cổng kết nối mạng nội bộ..." }
            )

            ConnectionLoadingDialog(
                visible = isModeSwitching && !isHostSwitching,
                title = modeSwitchingTitle.ifBlank { "Đang chuyển chế độ..." },
                message = modeSwitchingMsg.ifBlank { "Đang lưu cấu hình và cập nhật giao diện an toàn..." },
                timeoutSeconds = modeSwitchTimeoutSec,
                onCancel = { ServerConfigSync.cancelCurrentSwitch() }
            )

            ModeSwitchErrorDialog(
                errorMessage = modeSwitchError,
                onDismiss = { ServerConfigSync.dismissSwitchError() },
                onOpenLogViewer = if (!AppConfig.HIDE_DEV_DIAGNOSTICS_UI) ({ showGlobalLogDialog = true }) else null
            )

            RecoverableErrorDialog(
                entry = criticalError,
                onDismiss = { AppDiagnosticLogger.dismissCriticalErrorBanner() },
                onOpenLogViewer = if (!AppConfig.HIDE_DEV_DIAGNOSTICS_UI) ({ showGlobalLogDialog = true }) else null
            )

            if (!AppConfig.HIDE_DEV_DIAGNOSTICS_UI && showGlobalLogDialog) {
                SystemLogViewerDialog(
                    onDismissRequest = { showGlobalLogDialog = false }
                )
            }
        }
    }
}
