package com.kitsoft.quanlysan

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.LocalWindowExceptionHandlerFactory
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowExceptionHandler
import androidx.compose.ui.window.WindowExceptionHandlerFactory
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kitsoft.quanlysan.config.AppConfig
import com.kitsoft.quanlysan.config.BusinessModel
import com.kitsoft.quanlysan.config.LanServerConfig
import com.kitsoft.quanlysan.config.ServerType
import com.kitsoft.quanlysan.config.ShopPreferences
import com.kitsoft.quanlysan.data.lan.LanHostPlatform
import com.kitsoft.quanlysan.data.local.LocalSqliteService
import com.kitsoft.quanlysan.theme.AppTheme
import com.kitsoft.quanlysan.theme.GridColumnCount
import com.kitsoft.quanlysan.theme.PosColors
import com.kitsoft.quanlysan.theme.TableLayoutMode
import com.kitsoft.quanlysan.theme.ThemePreferences
import com.kitsoft.quanlysan.utils.AppDiagnosticLogger
import com.kitsoft.quanlysan.utils.DesktopRuntimeEnv
import com.kitsoft.quanlysan.utils.KitStorage
import com.kitsoft.quanlysan.utils.LogFilePlatform
import com.kitsoft.quanlysan.utils.SingleInstanceGuard

private fun installSafeGlobalExceptionHandler() {
    val safeHandler = Thread.UncaughtExceptionHandler { thread, throwable ->
        AppDiagnosticLogger.fatal(
            source = "UNCAUGHT_THREAD",
            msg = "Bắt được lỗi chưa xử lý trên luồng '${thread.name}': ${AppDiagnosticLogger.rootCauseMessage(throwable)}",
            tr = throwable,
            showRecoverableBanner = true
        )
    }
    Thread.setDefaultUncaughtExceptionHandler(safeHandler)
}

@OptIn(ExperimentalComposeUiApi::class)
fun main(args: Array<String>) {
    // 1. Phân tích tham số khởi chạy, gắn bộ bắt lỗi & kiểm tra khóa chống mở nhiều cửa sổ ngay mili-giây đầu tiên
    DesktopRuntimeEnv.parseArgs(args)
    installSafeGlobalExceptionHandler()
    SingleInstanceGuard.acquireOrFocusExistingAndExit()

    val isAndroidSim = DesktopRuntimeEnv.isAndroidSimulatorMode
    val dataDirPath = DesktopRuntimeEnv.resolveAppDataDir().absolutePath
    val osInfo = "${System.getProperty("os.name")} ${System.getProperty("os.version")} (${System.getProperty("os.arch")})"
    val jvmInfo = "Java ${System.getProperty("java.version")} (${System.getProperty("java.vendor")})"

    AppDiagnosticLogger.startup(
        step = "Khởi động tiến trình ứng dụng (Single-Instance OK)",
        detail = "Mode=${if (isAndroidSim) "ANDROID_SIM_CLIENT" else "DESKTOP_HOST"} | OS=$osInfo | $jvmInfo | DataDir=$dataDirPath | LogsDir=${LogFilePlatform.getLogsDirPath()}"
    )

    // 2. Đăng ký sink ghi log vào bảng SQLite `system_logs` & khởi tạo cấu hình an toàn
    LocalSqliteService.registerDiagnosticSinkOnce()

    runCatching {
        if (isAndroidSim) {
            AppConfig.loadFromStorage()
            AppConfig.switchServerType(ServerType.MAY_QUAY)
            if (DesktopRuntimeEnv.initialConnectHost.isNotBlank()) {
                val port = if (DesktopRuntimeEnv.initialConnectPort > 0) {
                    DesktopRuntimeEnv.initialConnectPort
                } else {
                    AppConfig.mayQuayPort
                }
                val pin = DesktopRuntimeEnv.initialConnectPin.ifBlank { AppConfig.mayQuayPin }
                AppConfig.updateMayQuayConfig(
                    host = DesktopRuntimeEnv.initialConnectHost,
                    port = port,
                    pin = pin,
                    name = "Máy quầy PC"
                )
            }
        } else if (KitStorage.getString("APP_CONFIG_SERVER_TYPE", "").isBlank()) {
            AppConfig.switchServerType(ServerType.SQLITE_LOCAL)
            AppConfig.updateBusinessModel(BusinessModel.CAFE_QUAN_AN)
        } else {
            AppConfig.loadFromStorage()
        }

        if (KitStorage.getString("KEY_GRID_COLUMNS", "").isBlank()) {
            ThemePreferences.saveLayoutAndUnit(
                if (isAndroidSim) GridColumnCount.TWO else GridColumnCount.FOUR,
                AppConfig.businessModel.unitTitle,
                AppConfig.businessModel.unitLower
            )
        } else {
            ThemePreferences.loadFromStorage()
        }
        if (!isAndroidSim && KitStorage.getString("KEY_TABLE_LAYOUT_MODE", "").isBlank()) {
            ThemePreferences.saveTableLayoutMode(TableLayoutMode.ROW_2)
        }
        ShopPreferences.loadFromStorage()
        LanServerConfig.loadFromStorage()

        AppDiagnosticLogger.startup(
            step = "Đã nạp cấu hình lưu trữ",
            detail = "ServerType=${AppConfig.serverType.name}, BusinessModel=${AppConfig.businessModel.name}, LanHostEnabled=${LanServerConfig.enabled}, LanPort=${LanServerConfig.port}"
        )
    }.onFailure { err ->
        AppDiagnosticLogger.fatal("STARTUP_CONFIG", "Lỗi khi nạp cấu hình khởi tạo", err)
    }

    // 3. Khởi tạo sớm SQLite ở luồng nền an toàn và đồng bộ trạng thái Máy chủ nội bộ (chỉ khi không phải chế độ mô phỏng Android)
    LocalSqliteService.warmUpOnStartupAsync()
    if (!isAndroidSim) {
        runCatching {
            if (!com.kitsoft.quanlysan.license.LicenseManager.currentStatus.canSelectServer && LanServerConfig.enabled) {
                LanServerConfig.save(false, LanServerConfig.port, LanServerConfig.pin, LanServerConfig.serverName)
            }
            LanHostPlatform.syncServerState()
        }.onFailure { err ->
            AppDiagnosticLogger.error("STARTUP_LAN", "Lỗi khi đồng bộ trạng thái Máy chủ LAN lúc khởi động", err)
        }
    }

    val safeWindowExceptionFactory = WindowExceptionHandlerFactory { _ ->
        WindowExceptionHandler { throwable ->
            AppDiagnosticLogger.fatal(
                source = "UI_WINDOW",
                msg = "Đã chặn lỗi giao diện tránh văng ứng dụng: ${AppDiagnosticLogger.rootCauseMessage(throwable)}",
                tr = throwable,
                showRecoverableBanner = true
            )
        }
    }

    application(exitProcessOnExit = true) {
        // Ghi đè lại UncaughtExceptionHandler sau khi Compose `application {}` thiết lập handler mặc định
        LaunchedEffect(Unit) {
            installSafeGlobalExceptionHandler()
        }

        val windowState = rememberWindowState(
            size = if (isAndroidSim) DpSize(420.dp, 880.dp) else DpSize(1240.dp, 820.dp),
            position = if (isAndroidSim) WindowPosition(Alignment.CenterEnd) else WindowPosition(Alignment.Center)
        )
        val duplicateNotice by SingleInstanceGuard.duplicateLaunchNoticeFlow.collectAsState()

        val appWindowIcon = androidx.compose.runtime.remember {
            runCatching {
                Thread.currentThread().contextClassLoader
                    ?.getResourceAsStream("icon.png")
                    ?.use { javax.imageio.ImageIO.read(it)?.toComposeImageBitmap() }
                    ?.let { BitmapPainter(it) }
            }.getOrNull()
        }

        var showExitConfirmDialog by remember { mutableStateOf(false) }

        fun performSafeExit() {
            showExitConfirmDialog = false
            try {
                try {
                    AppDiagnosticLogger.startup("Người dùng xác nhận đóng cửa sổ ứng dụng — Đang dừng Máy chủ nội bộ & giải phóng khóa phiên")
                } catch (_: Throwable) {
                }
                if (!isAndroidSim) {
                    try {
                        LanHostPlatform.stopServer()
                    } catch (_: Throwable) {
                        // Bảo vệ an toàn tuyệt đối: kể cả khi Gradle vừa build đè file .class lúc đang mở app, vẫn không bao giờ kẹt nút đóng [X]
                    }
                }
            } finally {
                try {
                    SingleInstanceGuard.release()
                } catch (_: Throwable) {
                }
                try {
                    exitApplication()
                } catch (_: Throwable) {
                    kotlin.system.exitProcess(0)
                }
            }
        }

        CompositionLocalProvider(LocalWindowExceptionHandlerFactory provides safeWindowExceptionFactory) {
            Window(
                icon = appWindowIcon,
                onCloseRequest = {
                    showExitConfirmDialog = true
                },
                state = windowState,
                title = if (isAndroidSim) {
                    "📱 Mô phỏng Android POS — Kết nối Máy quầy Wi-Fi (${AppConfig.mayQuayHost.ifBlank { "Chưa nối" }})"
                } else {
                    "Quản Lý Quán • Sân • Shop POS — Máy chủ Desktop (SQLite & LAN Server)"
                }
            ) {
                LaunchedEffect(window) {
                    SingleInstanceGuard.attachMainWindow(window, windowState)
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    App()

                    if (showExitConfirmDialog) {
                        AppTheme {
                            AlertDialog(
                                onDismissRequest = { showExitConfirmDialog = false },
                                icon = {
                                    Icon(
                                        imageVector = Icons.Default.ExitToApp,
                                        contentDescription = null,
                                        tint = PosColors.Rose,
                                        modifier = Modifier.size(28.dp)
                                    )
                                },
                                title = {
                                    Text(
                                        text = "Thoát phần mềm?",
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp
                                    )
                                },
                                text = {
                                    Text(
                                        text = if (!isAndroidSim) {
                                            "Bạn có chắc chắn muốn thoát phần mềm không? Máy chủ nội bộ (LAN Server) sẽ dừng hoạt động và các máy con đang kết nối sẽ tạm ngắt."
                                        } else {
                                            "Bạn có chắc chắn muốn thoát phần mềm không?"
                                        },
                                        fontSize = 13.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                confirmButton = {
                                    Button(
                                        onClick = { performSafeExit() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = PosColors.Rose,
                                            contentColor = Color.White
                                        ),
                                        shape = RoundedCornerShape(9.dp)
                                    ) {
                                        Text("Thoát phần mềm", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                },
                                dismissButton = {
                                    OutlinedButton(
                                        onClick = { showExitConfirmDialog = false },
                                        shape = RoundedCornerShape(9.dp)
                                    ) {
                                        Text("Ở lại", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                                    }
                                }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = !duplicateNotice.isNullOrBlank(),
                        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 14.dp, start = 16.dp, end = 16.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0F172A).copy(alpha = 0.96f),
                            border = BorderStroke(1.5.dp, PosColors.Emerald),
                            shadowElevation = 10.dp,
                            modifier = Modifier.widthIn(max = 640.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Shield,
                                    contentDescription = null,
                                    tint = PosColors.Emerald,
                                    modifier = Modifier.size(22.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "🛡️ Đã chặn mở thêm cửa sổ trùng lặp",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = duplicateNotice.orEmpty(),
                                        fontSize = 11.5.sp,
                                        color = Color.White.copy(alpha = 0.86f)
                                    )
                                }
                                IconButton(
                                    onClick = { SingleInstanceGuard.dismissDuplicateNotice() },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Đóng thông báo",
                                        tint = Color.White.copy(alpha = 0.8f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
